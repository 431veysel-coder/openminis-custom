package com.openminis.app.agent.team

/**
 * [F4 · 2026-11-30] **Üye karnesi** — "hangi üye işe yaradı" sorusunun sayıları.
 *
 * ## Karar vermez, sayar (İ1)
 *
 * Bu sınıf hiçbir iddiayı "kapandı/açık" diye **sınıflandırmaz**. Yalnız
 * matriste **zaten yazılı** olan duruşları ve pozisyonlarda **zaten yazılı**
 * olan dayanakları sayar. Karar bir yerde verilir (`StanceMath`), burada
 * tekrarlanırsa iki doğruluk doğar ve rapor karneden farklı konuşur — bu
 * depoda bir kez yaşandı (`.56`, `CouncilDigest`).
 *
 * ## Neden üç alan
 *
 * 1. **Duruş sayısı** — kaç iddiaya dokundu. Sıfır ise üye koşuya katılmadı.
 * 2. **Belirsiz sayısı** — "12 kez bilmiyorum" diyen üye ağırlık taşımıyor.
 *    `Stance.UNCERTAIN` politeness değil, taşıyıcı bilgi; sayılır.
 * 3. **Kaynaksız kanıt** — `Basis.EVIDENCE` deyip hiç kaynak vermemek.
 *    Modelde vardı (`Point.hasSource`), hiçbir yerde sayılmıyordu.
 *
 * ## Veri yoksa `null`, sıfır değil
 *
 * `sourcelessEvidence == null` "bu koşuda pozisyon verisi yok" demek. `0` yazmak
 * "baktım, hiç kaynaksız kanıt yok" demek olurdu — ölçülmemiş sayıyı ekrana
 * yazmama kuralı (İ4) tam olarak bunu yasaklar.
 *
 * ## Metin nötr
 *
 * Satır "12 kez belirsiz dedi" der, "işe yaramaz" demez. Karne bir suçlama
 * aracı değil, bir ölçüm; üye sayısı 24'e çıktığında insanların buna bakacağını
 * varsayarak yazıldı.
 */
object MemberScorecard {

    /** One member's counts. All numbers come from stored data; none is derived. */
    data class Row(
        val member: String,
        /** Claims this member took a stance on. */
        val claims: Int,
        val support: Int,
        val oppose: Int,
        val uncertain: Int,
        /** Sourceless "evidence" points. `null` = no position data for this run. */
        val sourcelessEvidence: Int?,
        /** All points the member raised, or `null` when unknown. */
        val points: Int?,
        /** Rounds where the member returned nothing usable. */
        val absentRounds: Int,
        /**
         * [EYS · §12.9] Bu üyenin **bildirdiği** jeton toplamı.
         *
         * `null` = sağlayıcı hiçbir turda jeton söylemedi (ya da pozisyon verisi
         * yok). `0` yazmak "baktım, hiç jeton harcamadı" demek olurdu — bu
         * depoda ölçülmemiş sayıyı ekrana yazmama kuralı (İ4) tam bunu yasaklar.
         */
        val reportedTokens: Int? = null,
    ) {
        /** Belirsiz oranı, 0..1. Duruş yoksa 0 — "yarı belirsiz" demek yanlış olurdu. */
        val uncertainRate: Double
            get() = if (claims == 0) 0.0 else uncertain.toDouble() / claims

        /** Bir satır gösterilmeye değer mi: hiçbir şey söylememiş üye de görünür. */
        val meaningful: Boolean
            get() = claims > 0 || absentRounds > 0 || (points ?: 0) > 0
    }

    /**
     * Matristen ve (varsa) pozisyonlardan karne üretir.
     *
     * Üye evreni = matriste duruşu olanlar ∪ pozisyon verenler. Böylece her
     * turda susan bir üye kaybolmaz; `claims == 0` ile görünür — bu, "sessiz
     * ama kadroda" durumunun tek görünür hâli.
     */
    fun of(matrix: ClaimMatrix, positions: List<Position> = emptyList()): List<Row> {
        val members = linkedSetOf<String>()
        matrix.claims.forEach { c -> members.addAll(c.stances.keys.filter { it.isNotBlank() }) }
        positions.forEach { p -> if (p.member.isNotBlank()) members.add(p.member) }

        val byMember = positions.groupBy { it.member }

        return members.map { m ->
            var support = 0
            var oppose = 0
            var uncertain = 0
            var claims = 0
            matrix.claims.forEach { c ->
                when (c.stances[m]) {
                    Stance.SUPPORT -> { support++; claims++ }
                    Stance.OPPOSE -> { oppose++; claims++ }
                    Stance.UNCERTAIN -> { uncertain++; claims++ }
                    null -> Unit
                }
            }
            val mine = byMember[m].orEmpty()
            val hasPositionData = mine.isNotEmpty()
            Row(
                member = m,
                claims = claims,
                support = support,
                oppose = oppose,
                uncertain = uncertain,
                sourcelessEvidence = if (!hasPositionData) null
                else mine.sumOf { p -> p.points.count { !it.hasSource } },
                points = if (!hasPositionData) null else mine.sumOf { it.points.size },
                absentRounds = mine.count { it.absent },
                // Yalnız sağlayıcının SÖYLEDİĞİ jeton toplanır. Hiçbiri
                // söylemediyse null: "0" demek ölçüm değil, yokluk.
                reportedTokens = if (mine.none { it.tokens > 0 }) null else mine.sumOf { it.tokens },
            )
        }.sortedWith(
            // Önce en çok duruş alan; eşitlikte ad. Karne bir sıralama değil,
            // ama listenin sabit olması test edilebilirlik için şart.
            compareByDescending<Row> { it.claims }.thenBy { it.member },
        )
    }

    /**
     * Canlı koşunun satırlarından karne. Pozisyon verisi canlı kayıtta
     * **tutulmuyor**, bu yüzden `sourcelessEvidence` / `points` bu yolda
     * `null` döner ve ekran "ölçülemedi" yazar — uydurulmuş sıfır yazmaz.
     */
    fun ofLines(lines: List<CouncilLiveRegistry.ClaimLine>): List<Row> {
        if (lines.isEmpty()) return emptyList()
        val matrix = ClaimMatrix(
            claims = lines.map { l ->
                Claim(
                    id = l.id,
                    text = l.text,
                    stances = l.stances.mapValues { Stance.parse(it.value) },
                )
            },
        )
        return of(matrix)
    }
}
