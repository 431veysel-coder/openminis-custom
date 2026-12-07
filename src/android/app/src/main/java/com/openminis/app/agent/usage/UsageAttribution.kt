package com.openminis.app.agent.usage

/**
 * [2026-12-06 · g61] **Jeton atfı** — "kime kaç jeton gitti".
 *
 * ## Ölçülen eksik
 *
 * `UsageStatsScreen` toplam jetonu sağlayıcıya göre gösteriyor; **kime**
 * gittiğini (hangi üye/alt ajan) göstermiyordu. Beş kişilik bir ekipte toplam
 * 40k jeton görüp hangi üyenin 25k'sını harcadığını bilmemek, bütçe kararını
 * imkânsız kılıyor.
 *
 * ## Üç kural
 *
 * 1. **Ölçülmeyen yazılmaz.** Sağlayıcı jeton söylemediyse kayıt `null` taşır;
 *    toplamda "0" gibi görünmez, **ayrı** sayılır (`unmeasured`).
 * 2. **Atıf tek sahipli**: bir çağrı ya bir üyeye ya "ana ajan"a aittir.
 *    Çok sahipli atıf toplamı şişirir.
 * 3. **Eğilim ham sayıyla**: yüzde değil, son N çağrının jetonu — küçük
 *    örneklemde yüzde yanıltır.
 */
object UsageAttribution {

    /** Ana ajan için ayrılmış ad — üye adlarıyla çakışmaz. */
    const val MAIN = "(ana)"

    data class Call(
        val who: String = MAIN,
        val modelId: String? = null,
        /** Giriş + çıkış toplamı; bilinmiyorsa null. */
        val tokens: Int? = null,
        val atMs: Long = 0,
    )

    data class Share(
        val who: String,
        val tokens: Int,
        val calls: Int,
        /** Toplamın yüzdesi; toplam 0 ise null (uydurma yüzde yok). */
        val percent: Double?,
    )

    data class Report(
        val shares: List<Share>,
        val totalTokens: Int,
        val totalCalls: Int,
        /** Jetonu bilinmeyen çağrı sayısı — toplamın dışında. */
        val unmeasured: Int,
    ) {
        fun line(): String {
            if (totalCalls == 0) return "kayıt yok"
            val head = shares.take(3).joinToString(" · ") { s ->
                val pct = s.percent?.let { "%${it.toInt()}" } ?: "%?"
                "${s.who} $pct"
            }
            return buildString {
                append(head)
                if (shares.size > 3) append(" · +${shares.size - 3}")
                append(" · toplam $totalTokens")
                if (unmeasured > 0) append(" · $unmeasured ölçülmedi")
            }
        }
    }

    /** En pahalıdan ucuza sıralı atıf tablosu. */
    fun report(calls: List<Call>): Report {
        val measured = calls.filter { it.tokens != null }
        val total = measured.sumOf { it.tokens ?: 0 }
        val byWho = measured.groupBy { it.who.ifBlank { MAIN } }
        val shares = byWho.map { (who, list) ->
            val sum = list.sumOf { it.tokens ?: 0 }
            Share(
                who = who,
                tokens = sum,
                calls = list.size,
                percent = if (total > 0) sum * 100.0 / total else null,
            )
        }.sortedWith(compareByDescending<Share> { it.tokens }.thenBy { it.who })

        return Report(
            shares = shares,
            totalTokens = total,
            totalCalls = calls.size,
            unmeasured = calls.size - measured.size,
        )
    }

    /**
     * Eğilim: son [window] çağrının jeton toplamı, eski→yeni.
     *
     * Neden pencere: tüm geçmişi çizmek ekranı doldurur ve eski veri kararı
     * etkilemez. Pencere dışı atılır ama **sessizce değil** — [buckets] kaç
     * çağrının dışarıda kaldığını söyler.
     */
    fun trend(calls: List<Call>, window: Int = 30): Pair<List<Int>, Int> {
        val measured = calls.filter { it.tokens != null }.sortedBy { it.atMs }
        val kept = measured.takeLast(window).map { it.tokens ?: 0 }
        return kept to (measured.size - kept.size)
    }

    /** Üye × model kırılımı — "hangi üye hangi modelde ne kadar". */
    fun byModel(calls: List<Call>): List<Triple<String, String, Int>> =
        calls.filter { it.tokens != null }
            .groupBy { it.who.ifBlank { MAIN } to (it.modelId ?: "?") }
            .map { (k, v) -> Triple(k.first, k.second, v.sumOf { it.tokens ?: 0 }) }
            .sortedByDescending { it.third }

    /**
     * Bütçe uyarısı — üye, toplamın bu oranını geçtiyse.
     *
     * @return uyarı satırı ya da null
     */
    fun outlier(report: Report, threshold: Double = 0.5): String? {
        if (report.totalTokens <= 0) return null
        val top = report.shares.firstOrNull() ?: return null
        val p = top.percent ?: return null
        return if (p / 100.0 >= threshold) {
            "${top.who} toplamın %${p.toInt()}'ini harcadı (${top.tokens} jeton, ${top.calls} çağrı)"
        } else {
            null
        }
    }
}
