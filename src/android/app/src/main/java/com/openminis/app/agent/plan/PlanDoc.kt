package com.openminis.app.agent.plan

import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-05] **Plan belgeleri** — görev sırasının kaynağı.
 *
 * ## Fark
 *
 * - **Görev sırası** (`TaskPlan`): "şimdi ne yapılacak", canlı, kısa, sağ altta.
 * - **Plan belgesi** (`PlanDoc`): "neden bu sıra", uzun, markdown, yazılabilir.
 *
 * Kullanıcının isteği tam olarak buydu: "plan belgelerine erişebileceğimiz bölüm
 * olmalı … buradaki planlara göre görevler çıkacaktır". Yani belge **insan
 * tarafından** yazılır/okunur, görevler ondan **türetilir**.
 *
 * ## Neden markdown ve neden kutucuk ayrıştırıcı
 *
 * Plan yazmanın en yaygın biçimi `- [ ] adım` listesidir; kullanıcı zaten öyle
 * yazıyor. Ayrıştırıcı bu satırları **olduğu gibi** görev yapar: yorum satırı,
 * başlık, paragraf çöpe gitmez — belge olduğu gibi saklanır. Türetme **tek
 * yönlüdür**: belge değişince görevler yeniden türetilebilir, ama görevde
 * işaretlenen ilerleme belgeye geri yazılmaz (iki kaynak çelişir).
 *
 * ## `[x]` = bitti mi
 *
 * **Hayır.** Belgede işaretli bir adım, görev sırasında `DONE` olarak gelmez;
 * `PENDING` gelir. Sebep: bu depoda kural net — `DONE` **kanıt** ister ve
 * "belgede kutucuk işaretliydi" kanıt değildir. Belge bir niyet kaydıdır,
 * yürütme kaydı değil.
 */
data class PlanDoc(
    val id: String,
    val title: String,
    val body: String,
    val status: PlanStatus = PlanStatus.OPEN,
    val createdAtMs: Long = 0L,
    val updatedAtMs: Long = 0L,
    /**
     * Bu belgeden en son hangi görev ağacı türetildi (TaskPlan.toJson). Boşsa
     * hiç türetilmemiş. Belge ile sıra arasındaki bağ **açık** tutulur: görev
     * kimlikleri belgeye gömülmez, çünkü kullanıcı sırayı elle de düzenler.
     */
    val lastExport: String = "",
) {
    val steps: List<String> get() = parseSteps(body)

    companion object {
        /**
         * Markdown görev satırlarını çıkarır.
         *
         * Kabul edilen: `- [ ] x`, `- [x] x`, `* [ ] x`, `1. [ ] x`, ayrıca
         * düz `- x` (kutucuk yoksa da madde bir adımdır). En fazla [MAX_STEPS]
         * — bir belge 200 maddelik listeye dönüşürse çip okunmaz olur.
         */
        const val MAX_STEPS = 40

        fun parseSteps(markdown: String): List<String> {
            if (markdown.isBlank()) return emptyList()
            val out = ArrayList<String>()
            markdown.lineSequence().forEach { raw ->
                val line = raw.trim()
                if (line.isEmpty()) return@forEach
                if (line.startsWith("```") || line.startsWith("#")) return@forEach
                val m = BOX.matchEntire(line)
                    ?: PLAIN.matchEntire(line)
                val text = (m?.groupValues?.getOrNull(1) ?: "").trim()
                if (text.isNotEmpty() && out.size < MAX_STEPS) out += text.take(120)
            }
            return out
        }

        /** `- [ ] metin` / `- [x] metin` — kutucuklu madde. */
        private val BOX = Regex("^[-*+]\\s*\\[[ xX]\\]\\s*(.+)$")

        /** `- metin` / `1. metin` — kutucuksuz madde. */
        private val PLAIN = Regex("^(?:[-*+]\\s+|[0-9]+[.)]\\s+)(.+)$")

        fun fromJson(raw: String?): List<PlanDoc> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                (0 until arr.length()).mapNotNull { i ->
                    arr.optJSONObject(i)?.let(::docFrom)
                }
            }.getOrElse { emptyList() }
        }

        fun toJson(docs: List<PlanDoc>): String =
            JSONArray().also { arr -> docs.forEach { arr.put(it.toJson()) } }.toString()

        private fun docFrom(o: JSONObject): PlanDoc? {
            val id = o.optString("id", "").trim()
            val title = o.optString("title", "").trim()
            if (id.isEmpty() || title.isEmpty()) return null
            return PlanDoc(
                id = id,
                title = title,
                body = o.optString("body", ""),
                status = PlanStatus.parse(o.optString("status", null)),
                createdAtMs = o.optLong("createdAt", 0L),
                updatedAtMs = o.optLong("updatedAt", 0L),
                lastExport = o.optString("lastExport", ""),
            )
        }

        private fun PlanDoc.toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("body", body)
            put("status", status.wire)
            put("createdAt", createdAtMs)
            put("updatedAt", updatedAtMs)
            if (lastExport.isNotBlank()) put("lastExport", lastExport)
        }
    }
}

/**
 * Planın durumu — **görev sırasından türetilir**, elle yazılmaz.
 *
 * Neden elle yazılmıyor: iki kaynak ("planı bitirdim" bayrağı + görevlerin
 * durumu) kaçınılmaz olarak çelişir. Bu depoda aynı hata bağlam göstergesinde
 * yaşandı (gösterge pencereye, ıskartacı rezerve bölüyordu).
 */
enum class PlanStatus(val wire: String) {
    /** Hiç göreve çevrilmemiş ya da hiç başlanmamış. */
    OPEN("open"),

    /** Bazı adımlar bitti, bazıları açık — "yarım kalan plan". */
    PARTIAL("partial"),

    /** Tüm adımları bitti. */
    DONE("done"),

    /** Kullanıcı vazgeçti (ya da belge arşivlendi). */
    DROPPED("dropped"),
    ;

    companion object {
        fun parse(raw: String?): PlanStatus =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: OPEN

        /**
         * Görev ağacından durum. `SKIPPED` paydaya girmez; hiç yaprak yoksa
         * `OPEN` — "boş plan bitti" demek yanlış olurdu.
         */
        fun fromPlan(plan: TaskPlan): PlanStatus {
            val p = plan.progress()
            return when {
                p.total <= 0 -> OPEN
                p.done >= p.total -> DONE
                p.done > 0 -> PARTIAL
                else -> OPEN
            }
        }
    }
}
