package com.openminis.app.agent.plan

import android.content.Context
import com.openminis.app.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * [2026-12-05] Plan belgelerinin diskteki yeri — **oturum başına**.
 *
 * Görev sırasıyla aynı kapsam kuralı: bir sohbetin planı başka sohbetin
 * planına karışmaz. Dosya adı kapsamdan türetilir ve temizlenir (`../` ile
 * başka dosyaya yazma yolu kapalı).
 *
 * ## Belge → görev türetme
 *
 * [export] bir belgenin maddelerini görev ağacına çevirir. **İlerleme korunur**:
 * aynı başlıklı görev varsa kimliği, durumu ve kanıtı taşınır (modelin `set`
 * davranışıyla aynı kural). Böylece belgeyi düzenleyip yeniden aktarmak,
 * bitirilmiş işleri sıfırlamaz — kullanıcının en çok kızacağı şey bu olurdu.
 */
class PlanDocStore(private val context: Context) {

    companion object {
        private const val TAG = "PlanDocStore"
        private const val DIR = "plans"
        private const val MAX_BYTES = 512 * 1024
    }

    private val _docs = MutableStateFlow<List<PlanDoc>>(emptyList())
    val docs: StateFlow<List<PlanDoc>> = _docs.asStateFlow()

    private var scope = ""
    private var loaded = false

    private fun fileFor(sid: String): File {
        val safe = sid.replace(Regex("[^A-Za-z0-9._-]"), "_").take(96).ifEmpty { "default" }
        return File(File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }, "$safe.json")
    }

    suspend fun load(sid: String) = withContext(Dispatchers.IO) {
        if (loaded && sid == scope) return@withContext
        scope = sid
        loaded = true
        val f = fileFor(sid)
        val text = if (f.exists() && f.length() <= MAX_BYTES) {
            runCatching { f.readText() }.getOrNull()
        } else {
            null
        }
        _docs.value = PlanDoc.fromJson(text)
    }

    /** Yazar; başarısızsa bellek geri alınır (g18 dersi: sessiz yazma yok). */
    suspend fun save(next: List<PlanDoc>): Boolean = withContext(Dispatchers.IO) {
        val previous = _docs.value
        val stamped = next.map { it.copy(updatedAtMs = if (it.updatedAtMs > 0L) it.updatedAtMs else System.currentTimeMillis()) }
        _docs.value = stamped
        val target = fileFor(scope)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        runCatching {
            tmp.writeText(PlanDoc.toJson(stamped))
            if (target.exists() && !target.delete()) error("hedef silinemedi")
            if (!tmp.renameTo(target)) error("renameTo false döndü")
            true
        }.getOrElse { e ->
            AppLogger.warning(TAG, "[doc] yazılamadı: ${e.message}")
            tmp.delete()
            _docs.value = previous
            false
        }
    }

    suspend fun create(title: String, body: String): Pair<List<PlanDoc>, PlanDoc?> {
        val clean = title.trim().ifEmpty { "Plan" }
        val now = System.currentTimeMillis()
        val doc = PlanDoc(
            id = UUID.randomUUID().toString().take(8),
            title = clean,
            body = body.trim(),
            createdAtMs = now,
            updatedAtMs = now,
        )
        val next = _docs.value + doc
        return if (save(next)) next to doc else _docs.value to null
    }

    suspend fun update(doc: PlanDoc): List<PlanDoc> {
        val next = _docs.value.map { if (it.id == doc.id) doc else it }
        return if (save(next)) next else _docs.value
    }

    suspend fun delete(id: String): List<PlanDoc> {
        val next = _docs.value.filterNot { it.id == id }
        return if (save(next)) next else _docs.value
    }

    /**
     * Belgenin maddelerini görev ağacına aktarır ve **belgeye bağı yazar**.
     *
     * Ağacın başlığı belgenin başlığı olur; her madde bir kök görev. Model
     * sonradan `plan set` ile alt görev ekleyebilir — bu aktarım bir başlangıç,
     * son söz değil.
     */
    suspend fun export(doc: PlanDoc, current: TaskPlan, currentTasks: PlanStore): Pair<TaskPlan, String> {
        val steps = doc.steps
        if (steps.isEmpty()) {
            return current to "Belgede madde bulunamadı: `- [ ] adım` biçiminde satır yaz."
        }
        val used = TaskPlan.allIds(current.roots).toMutableSet()
        val roots = steps.map { step ->
            val old = current.roots.firstOrNull { it.title.equals(step, ignoreCase = true) }
                ?: current.leaves().map { it.first }.firstOrNull { it.title.equals(step, ignoreCase = true) }
            PlanNode(
                id = old?.id ?: TaskPlan.childId(used).also { used += it },
                title = step,
                // Kanıt/durum korunur: belgeyi yeniden aktarmak ilerlemeyi
                // sıfırlamaz (bu, kullanıcının en çok kızacağı şey olurdu).
                state = old?.state ?: PlanState.PENDING,
                proof = old?.proof.orEmpty(),
                detail = old?.detail.orEmpty(),
                startedAtMs = old?.startedAtMs ?: 0L,
                closedAtMs = old?.closedAtMs ?: 0L,
            )
        }
        val next = TaskPlan(title = doc.title, roots = roots)
        val ok = currentTasks.save(next)
        if (!ok) return current to "Görev sırası yazılamadı (disk/izin)."
        update(doc.copy(lastExport = next.toJson().take(4096), status = PlanStatus.fromPlan(next)))
        return next to "${roots.size} adım görev sırasına aktarıldı."
    }
}
