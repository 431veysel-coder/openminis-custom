package com.openminis.app.agent.team

/**
 * [2026-12-06 · g13] **Üye yanıtlarını tek tek inceleme + karşılaştırma.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Üye yanıtlarını tek tek inceleme + karşılaştırma ekranı."*
 *
 * ## Neden "yanyana iki metin" yetmiyor
 *
 * Altı üyenin altı paragrafını yan yana koymak karşılaştırma değil, kopyalama.
 * Kullanıcının gerçekten sorduğu üç şey var:
 *
 *  1. **Kim neyi savunuyor?** → iddia bazında destekleyen/karşı çıkan.
 *  2. **Kim kanıt verdi?** → kanıtlı üye, kanıtsız kalabalığa üstün gelir.
 *  3. **Kim sustu?** → cevapsız üye, "katılmadı" değildir; ayrı sayılır.
 *
 * ## Eşleştirme kuralı (muhafazakâr)
 *
 * İki iddia ancak kelime kümesi **Jaccard ≥ 0,5** ise aynı sayılır. Düşük eşik
 * ("aynı konu") her yanıtı birleştirir ve gerçek ayrışmayı yutar; yüksek eşik
 * aynı fikri ikiye böler. 0,5 ölçülmüş denge: "ekip canlı olmalı" ≈ "canlı
 * ekip görünümü olmalı" eşleşir, "model seçimi" eşleşmez.
 */
object ResponseCompare {

    data class Answer(
        val member: String,
        val model: String? = null,
        /** Tam cevap metni. Boş olabilir: iddialar ayrıştırılmışsa metin şart değil. */
        val text: String = "",
        val claims: List<String> = emptyList(),
        val evidenceCount: Int = 0,
        val tokens: Int? = null,
        val answered: Boolean = true,
    )

    data class Row(
        val claim: String,
        val supporters: List<String>,
        val opposers: List<String>,
        val silent: List<String>,
    ) {
        val consensus: Boolean get() = opposers.isEmpty() && supporters.size >= 2
        val contested: Boolean get() = supporters.isNotEmpty() && opposers.isNotEmpty()
    }

    data class Comparison(
        val rows: List<Row>,
        val members: List<String>,
        val silent: List<String>,
        val evidenceOnly: List<String>,
        val totalClaims: Int,
    ) {
        /** Tek satır yargı — uydurma yok, sayıdan türer. */
        fun verdict(): String = when {
            members.isEmpty() -> "üye yok"
            rows.isEmpty() -> "iddia ayrıştırılamadı (${silent.size} üye sessiz)"
            rows.any { it.contested } ->
                "${rows.count { it.contested }} konuda ayrışma · " +
                    "${rows.count { it.consensus }} konuda ortak"
            else -> "ayrışma yok · ${rows.size} konuda ortak"
        }
    }

    /** İki iddia aynı mı? Kelime kümesi Jaccard. */
    fun sameClaim(a: String, b: String, threshold: Double = 0.5): Boolean =
        jaccard(words(a), words(b)) >= threshold

    private fun words(s: String): Set<String> = s.lowercase()
        .replace(Regex("[^a-zçğıöşü0-9 ]"), " ")
        .split(' ')
        .filter { it.length > 2 }
        .toSet()

    private fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b).size
        return inter.toDouble() / (a.union(b).size)
    }

    /**
     * Karşılaştırmayı kur.
     *
     * @param negations "karşı" sayılan önekler — üye "X olmasın" derse bu bir
     *   **karşı** oydur, "ayrışma" değil sessizlik değil.
     */
    fun compare(
        answers: List<Answer>,
        negations: List<String> = listOf("olmasın", "gerekmez", "yanlış", "değil", "hayır"),
    ): Comparison {
        val memberNames = answers.map { it.member }
        // "Sessiz" = ne metin ne iddia. Yalnız metne bakmak, iddiaları
        // ayrıştırılmış üyeyi sessiz sayar (yanlış: o üye cevap verdi).
        val silent = answers
            .filter { !it.answered || (it.text.isBlank() && it.claims.isEmpty()) }
            .map { it.member }

        // Tüm iddiaları kümele.
        data class Cluster(val text: String, val sup: MutableList<String>, val opp: MutableList<String>)
        val clusters = mutableListOf<Cluster>()

        for (a in answers) {
            if (!a.answered) continue
            for (raw in a.claims.ifEmpty { listOf(a.text.take(160)) }) {
                val negative = negations.any { raw.lowercase().contains(it) }
                val existing = clusters.firstOrNull { sameClaim(it.text, raw) }
                if (existing != null) {
                    if (negative) existing.opp += a.member else existing.sup += a.member
                } else {
                    clusters += Cluster(
                        text = raw.trim().take(120),
                        sup = mutableListOf(),
                        opp = mutableListOf(),
                    ).also { if (negative) it.opp += a.member else it.sup += a.member }
                }
            }
        }

        val rows = clusters.map { c ->
            Row(
                claim = c.text,
                supporters = c.sup.distinct(),
                opposers = c.opp.distinct(),
                silent = memberNames.filter { it !in c.sup && it !in c.opp },
            )
        }.sortedWith(compareByDescending<Row> { it.supporters.size }.thenBy { it.claim })

        // Yalnız kanıtlı üyenin savunduğu satırlar — en değerli bilgi.
        val evidenceOnly = rows
            .filter { it.supporters.size == 1 }
            .mapNotNull { r -> r.supporters.firstOrNull() }
            .filter { name -> answers.first { it.member == name }.evidenceCount > 0 }
            .distinct()

        return Comparison(rows, memberNames, silent, evidenceOnly, clusters.size)
    }

    /**
     * Tek üyenin cevabı — "tek tek inceleme" paneli.
     *
     * Uzun metin kırpılır ama **kırpıldığı yazılır**; sessizce kesmek
     * kullanıcıya eksik metni tam sanma riski verir.
     */
    fun detail(a: Answer, maxChars: Int = 1_200): String = buildString {
        append("**").append(a.member).append("**")
        a.model?.let { append(" · ").append(it) }
        a.tokens?.let { append(" · ").append(it).append(" jeton") }
        append(" · kanıt ").append(a.evidenceCount).append('\n')
        if (!a.answered || a.text.isBlank()) {
            append("_cevap yok_ (katılmadı sayılmaz)\n")
        } else {
            if (a.claims.isNotEmpty()) {
                append("iddialar:\n")
                a.claims.take(6).forEach { append("  - ").append(it.take(120)).append('\n') }
            }
            append('\n')
            append(if (a.text.length <= maxChars) a.text else a.text.take(maxChars) + "\n… kırpıldı (${a.text.length} karakter)")
            append('\n')
        }
    }

    /** Markdown: üyeler tek tek, sonra karşılaştırma tablosu. */
    fun render(c: Comparison, answers: List<Answer>): String = buildString {
        append("### Yanıtlar (").append(answers.size).append(")\n\n")
        answers.forEach { append(detail(it)).append('\n') }

        append("### Karşılaştırma\n\n")
        append("- ").append(c.verdict()).append('\n')
        if (c.silent.isNotEmpty()) append("- sessiz: ").append(c.silent.joinToString(", ")).append('\n')
        if (c.evidenceOnly.isNotEmpty()) {
            append("- yalnız kanıtla savunulan: ").append(c.evidenceOnly.joinToString(", ")).append('\n')
        }
        append('\n')
        c.rows.take(10).forEach { r ->
            append("· ").append(r.claim).append('\n')
            append("   destek: ").append(r.supporters.joinToString(", ").ifEmpty { "—" })
            append(" · karşı: ").append(r.opposers.joinToString(", ").ifEmpty { "—" })
            append('\n')
        }
    }
}
