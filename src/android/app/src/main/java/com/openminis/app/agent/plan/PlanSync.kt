package com.openminis.app.agent.plan

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * [2026-12-06 · P1] **Plan belgesi ↔ görev sırası eşlemesi (tek kaynak).**
 *
 * ## Ölçülen arıza — kullanıcının sözü
 *
 * *"Planlar bölümü 0 olarak görünüyor, yani yaptığımız hiçbir şey buraya
 * yansımıyor."* Doğru: `PlanDoc` yalnız **elle** oluşturuluyordu (çipteki "yeni
 * plan" düğmesi) ya da belge ekranından. `plan` aracı `TaskPlan`'a yazıyor,
 * `PlanDoc`'a hiç dokunmuyordu. İki liste, iki kaynak, biri hep boş.
 *
 * ## Karar: belge **türetilir**, ikinci gerçek kaynak değil
 *
 * Görev ağacı gerçek kaynaktır (canlı, kanıtlı, kimlikli). Belge ondan üretilir:
 * başlık + markdown gövde + ilerleme satırı. Ters yön (belgeden ağaca) yalnız
 * **kullanıcı** istediğinde çalışır ([PlanDoc.export]) — otomatik ters yazma iki
 * kaynağı çelişkiye sokar (kural 14).
 *
 * ## Neden aynı başlıkla tekrar yaratmıyoruz
 *
 * Her `set` çağrısında yeni belge açsaydık, 10 turda 10 belge olur ve liste
 * çöplüğe dönerdi. Otomatik belgenin **sabit kimliği** var: `auto` öneki. Yeni
 * plan aynı belgeyi günceller; kullanıcı belgeyi silerse `auto` yeniden doğar.
 */
object PlanSync {

    /** Otomatik belgenin kimlik öneki — kullanıcı belgelerinden ayırır. */
    const val AUTO_PREFIX = "auto"

    /** Otomatik belge kimliği (oturum başına tek). */
    fun autoId(): String = AUTO_PREFIX

    /**
     * Görev ağacından belge üretir.
     *
     * Ağaç boşsa `null` — boş belge listeye eklenmez ("0 görevli plan" gürültü).
     */
    fun render(plan: TaskPlan, previous: PlanDoc?, nowMs: Long): PlanDoc? {
        if (plan.roots.isEmpty()) return null
        val p = plan.progress()
        val body = buildString {
            append("_Kaynak: görev sırası (otomatik). İlerleme: ")
            append(p.done).append("/").append(p.total).append(" · %").append(p.percent)
            append("_\n\n")
            plan.roots.forEach { root -> write(root, depth = 0) }
        }
        val title = if (plan.title.isNotBlank()) plan.title else defaultTitle(nowMs)
        return PlanDoc(
            id = previous?.id ?: autoId(),
            title = title,
            // Durum: hepsi bittiyse CLOSED, değilse OPEN. Belge "kapandı" bilgisi
            // kullanıcının listede hangi planın iş olduğunu ayırt etmesini sağlar.
            status = if (p.allDone) PlanStatus.CLOSED else PlanStatus.OPEN,
            createdAtMs = previous?.createdAtMs?.takeIf { it > 0L } ?: nowMs,
            updatedAtMs = nowMs,
            body = body,
            // Son türetilen ağaç: belge ekranındaki "göreve dönüştür" için değil,
            // "bu belge hangi sıradan doğdu" sorusunun cevabı olarak duruyor.
            lastExport = runCatching { plan.toJson() }.getOrDefault(""),
        )
    }

    private fun StringBuilder.write(node: PlanNode, depth: Int) {
        val indent = "  ".repeat(depth)
        val box = if (node.state == PlanState.DONE) "x" else " "
        // Kanıt varsa satıra yazılır: belge "neden bitti" sorusunu da taşısın.
        val proof = node.proof.takeIf { it.isNotBlank() }?.let { " — kanıt: $it" } ?: ""
        val mark = when (node.kind) {
            PlanKind.SIDE -> " (yan)"
            PlanKind.VARIANT -> " (alternatif)"
            PlanKind.MAIN -> ""
        }
        append(indent).append("- [").append(box).append("] ").append(node.title).append(mark)
        if (node.detail.isNotBlank() && node.state != PlanState.DONE) {
            append(" — _").append(node.detail.replace("\n", " ")).append('_')
        }
        append(proof).append('\n')
        node.children.forEach { write(it, depth + 1) }
    }

    private fun defaultTitle(nowMs: Long): String {
        val f = SimpleDateFormat("d MMM HH:mm", Locale.forLanguageTag("tr-TR"))
        return "Görev sırası — ${f.format(Date(nowMs))}"
    }

    /**
     * Belge listesine otomatik belgeyi yerleştirir.
     *
     * Kurallar:
     *  - `auto` kimliği varsa **yerinde** güncellenir (sıra korunur, liste
     *    zıplamaz — kullanıcı listenin ortasında bir satırın yer değiştirmesini
     *    istemez).
     *  - Yoksa **başa** eklenir (en güncel plan en üstte).
     *  - `next == null` ise `auto` belgesi **silinmez**: kullanıcı görev sırasını
     *    temizlediğinde planı kaybetmek istemez; belge `CLOSED` kalır.
     */
    fun merge(docs: List<PlanDoc>, next: PlanDoc?): List<PlanDoc> {
        if (next == null) return docs
        val idx = docs.indexOfFirst { it.id == next.id }
        return if (idx >= 0) {
            docs.toMutableList().also { it[idx] = next }
        } else {
            listOf(next) + docs
        }
    }

    /**
     * Belgenin gövdesinden ilerleme okur — belge ekranında ilerleme çubuğu için.
     *
     * Neden gövdeden: belge kullanıcı tarafından elle düzenlenebilir; kutucuklar
     * gerçeği taşır. `[x]` sayısı / toplam madde.
     */
    fun progressOf(doc: PlanDoc): Pair<Int, Int> {
        var done = 0
        var total = 0
        doc.body.lineSequence().forEach { raw ->
            val line = raw.trim()
            when {
                line.startsWith("- [x]") || line.startsWith("- [X]") -> { done++; total++ }
                line.startsWith("- [ ]") -> total++
            }
        }
        return done to total
    }
}
