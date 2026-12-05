package com.openminis.app.agent.plan

import android.content.Context
import com.openminis.app.logging.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/**
 * [2026-12-05] Görev sırasının diskteki yeri — **oturum başına bir dosya**.
 *
 * ## Neden `plan/<sid>.json` ve neden her sohbet ayrı
 *
 * Sohbetler birbirinden bağımsız işlerdir: bir sohbetteki "sürüm çıkar" listesi
 * başka bir sohbetteki "vergi raporunu bitir" listesine karışırsa ikisi de
 * anlamsızlaşır. Oturum kimliği dosya adıdır ([scope]), silinen sohbetin
 * dosyası kalır ama kimse okumaz — `TaskRunStore`'daki gibi "silme" değil
 * "sahipsizleşme" davranışı, çünkü pano geçmişi kaybolmasın.
 *
 * ## Neden yazma atomik
 *
 * `File.writeText` yarıda kesilirse dosya **yarım JSON** olur; `fromJson` bunu
 * boş plan sayar ve kullanıcının listesi bir anda kaybolur. Geçici dosya +
 * `renameTo` ile eski dosya ya tamamen kalır ya tamamen yenisi olur. (Aynı
 * ders `TaskStore`'da H-018 olarak duruyor — orada `renameTo` sonucu
 * yutuluyordu; burada sonuç **kontrol ediliyor** ve başarısızsa istisna
 * yükseliyor, sessiz "yazıldı" yok.)
 *
 * ## Neden burada `StateFlow`
 *
 * Ekran (sağ alt çip) ve model aynı nesneyi okur. İki kopya tutmak, "model
 * güncelledi ama çip eskisini gösteriyor" sınıfını üretirdi — bu depoda bir kez
 * yaşandı (koşu listesi).
 */
class PlanStore(private val context: Context) {

    companion object {
        private const val TAG = "PlanStore"
        private const val DIR = "plan"
        private const val MAX_FILE_BYTES = 256 * 1024
    }

    private val _plan = MutableStateFlow<TaskPlan>(TaskPlan())
    /** O anki kapsamın planı. Kapsam değişince [load] ile tazelenir. */
    val plan: StateFlow<TaskPlan> = _plan.asStateFlow()

    private var scope: String = ""
    private var loaded = false

    private fun dir(): File = File(context.filesDir, DIR).apply { if (!exists()) mkdirs() }

    private fun fileFor(sid: String): File {
        // Kapsam dosya adı olduğu için yol ayırıcıları ve boşluklar temizlenir:
        // `../` içeren bir kimlik planı başka bir dosyaya yazdırabilirdi.
        val safe = sid.replace(Regex("[^A-Za-z0-9._-]"), "_").take(96).ifEmpty { "default" }
        return File(dir(), "$safe.json")
    }

    /** Kapsamı değiştirir ve o kapsamın planını okur. Aynı kapsam tekrar yüklenmez. */
    suspend fun load(sid: String) = withContext(Dispatchers.IO) {
        if (loaded && sid == scope) return@withContext
        scope = sid
        loaded = true
        val f = fileFor(sid)
        val text = if (f.exists() && f.length() <= MAX_FILE_BYTES) {
            runCatching { f.readText() }.getOrElse {
                AppLogger.warning(TAG, "[plan] okunamadı ${f.name}: ${it.message}")
                null
            }
        } else {
            null
        }
        _plan.value = TaskPlan.fromJson(text)
    }

    /**
     * Planı değiştirir ve yazar.
     *
     * Dönüş: yazma başarılı mı. **Başarısızsa bellek de geri alınır** — çipte
     * görünen ama diskte olmayan bir plan, uygulama kapanınca kaybolan bir
     * plandır; kullanıcıya "kaydettim" demek yalan olurdu.
     */
    suspend fun save(next: TaskPlan): Boolean = withContext(Dispatchers.IO) {
        val previous = _plan.value
        val stamped = next.copy(updatedAtMs = System.currentTimeMillis())
        _plan.value = stamped
        val target = fileFor(scope)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        val ok = runCatching {
            tmp.writeText(stamped.toJson())
            if (tmp.length() > MAX_FILE_BYTES) error("plan dosyası çok büyük: ${tmp.length()} bayt")
            // Önce eskiyi sil, sonra taşı: bazı Android dosya sistemlerinde
            // renameTo hedef varsa sessizce false döner.
            if (target.exists() && !target.delete()) error("eski plan silinemedi")
            if (!tmp.renameTo(target)) error("renameTo false döndü")
            true
        }.getOrElse {
            AppLogger.warning(TAG, "[plan] YAZILAMADI ${target.name}: ${it.message}")
            tmp.delete()
            _plan.value = previous
            false
        }
        ok
    }

    suspend fun clear(): Boolean = save(TaskPlan())
}
