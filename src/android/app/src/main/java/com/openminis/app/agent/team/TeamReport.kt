package com.openminis.app.agent.team

/**
 * [2026-12-06 · g79] **Ekip karşılaştırma raporu — geniş kapsamlı ayrıntı.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Ekip sonuç, karşılaştırma bölümünü detaylandırıp ayrıntılar verelim, geniş
 * kapsamlı geniş çaplı olacak."*
 *
 * ## Bugünkü raporun ölçülen zayıflığı
 *
 * Koşu raporu "unanimous 5 · decided 0" gibi **tek satır** veriyor. Bu satır
 * üç soruyu cevaplamıyor: *kim ne dedi*, *kim kanıt verdi*, *nerede
 * ayrıştılar*. Kullanıcı beş modeli çalıştırıp tek satır okuyorsa, beş modelin
 * bedelini ödeyip bir modelin bilgisini alıyor.
 *
 * ## Tasarım: her üye için **ayrı blok**, sonra karşılaştırma
 *
 * Raporda üç katman var ve **birbirine karışmaz**:
 *  1. **Üye blokları** — kim, hangi model, biçim uydu mu, kanıt verdi mi,
 *     kaç jeton, ne kadar sürdü, kısa pozisyon.
 *  2. **Karşılaştırma** — hemfikir / ayrışan / kanıtlı olan tek başına.
 *  3. **Karar** — öneri + gerekçe + **neyin ölçülmediği**.
 *
 * Üçüncü katman kritik: "karar" bölümü olmayan rapor, kullanıcıyı beş cevapla
 * baş başa bırakır. Ama uydurma karar da yasak — gerekçe kanıta dayanmalı.
 */
object TeamReport {

    /** Rapordaki tek üye kaydı — ham girdi. */
    data class MemberOutcome(
        val spec: MemberSpec,
        /** Koşuda kullanılan model (spec'ten farklı olabilir: yedek model). */
        val usedModelId: String?,
        val usedProviderId: String?,
        /** Ayrıştırılabilir cevap geldi mi. */
        val parsed: Boolean,
        /** Kısa pozisyon/özet (ilk 200 karakter). */
        val position: String,
        val evidenceCount: Int,
        val claimCount: Int,
        val tokens: Int?,
        val elapsedMs: Long?,
        /** Biçim kuralına uydu mu. */
        val formatRespected: Boolean,
        /** Koşu sırasında sağlık teşhisi. */
        val health: MemberHealth.Condition = MemberHealth.Condition.HEALTHY,
    )

    data class Report(
        val title: String,
        val members: List<MemberOutcome>,
        val agreement: List<String>,
        val disagreement: List<String>,
        val decision: String,
        val decisionBasis: String,
        val unmeasured: List<String>,
        val nextSteps: List<String>,
    ) {
        /** Markdown rapor — sohbette doğrudan gösterilebilir. */
        fun toMarkdown(): String = buildString {
            append("## ").append(title).append("\n\n")

            append("### Üyeler (").append(members.size).append(")\n\n")
            members.forEach { m ->
                val name = m.spec.name.ifBlank { "(adsız)" }
                append("**").append(name).append("**")
                if (m.spec.role.isNotBlank()) append(" — ").append(m.spec.role)
                append('\n')
                append("- model: ").append(m.usedModelId ?: "bilinmiyor")
                if (m.usedModelId != null && m.usedModelId != m.spec.modelId) {
                    append(" (planlanan: ").append(m.spec.modelId ?: "—").append(")")
                }
                append('\n')
                append("- cevap: ")
                append(if (m.parsed) "ayrıştırıldı" else "AYRIŞTIRILAMADI")
                append(" · biçim: ").append(if (m.formatRespected) "uydu" else "uymadı")
                append(" · iddia: ").append(m.claimCount)
                append('\n')
                append("- kanıt: ").append(m.evidenceCount)
                append(if (m.spec.requiresEvidence) {
                    if (m.evidenceCount > 0) " (istendi, verildi)" else " (İSTENDİ, VERİLMEDİ)"
                } else {
                    " (istenmemişti)"
                })
                append('\n')
                append("- ölçüm: ")
                append(m.tokens?.let { "$it jeton" } ?: "jeton bildirilmedi")
                append(" · ")
                append(m.elapsedMs?.let { "${it / 1000.0} sn" } ?: "süre ölçülmedi")
                append('\n')
                if (m.health != MemberHealth.Condition.HEALTHY) {
                    append("- sağlık: **").append(healthLabel(m.health)).append("**\n")
                }
                if (m.position.isNotBlank()) {
                    append("- pozisyon: ").append(m.position.replace("\n", " ").take(200)).append('\n')
                }
                append('\n')
            }

            append("### Karşılaştırma\n\n")
            append("**Hemfikir (").append(agreement.size).append(")**\n")
            if (agreement.isEmpty()) append("- (ortak nokta yok)\n")
            agreement.forEach { append("- ").append(it).append('\n') }
            append("\n**Ayrışan (").append(disagreement.size).append(")**\n")
            if (disagreement.isEmpty()) append("- (ayrışma yok)\n")
            disagreement.forEach { append("- ").append(it).append('\n') }

            append("\n### Karar\n\n").append(decision).append("\n\n")
            append("_Dayanak:_ ").append(decisionBasis).append("\n\n")

            if (unmeasured.isNotEmpty()) {
                append("### Ölçülmeyen\n\n")
                unmeasured.forEach { append("- ").append(it).append('\n') }
                append('\n')
            }
            if (nextSteps.isNotEmpty()) {
                append("### Sonraki adımlar\n\n")
                nextSteps.forEachIndexed { i, s -> append(i + 1).append(". ").append(s).append('\n') }
            }
        }

        private fun healthLabel(c: MemberHealth.Condition): String = when (c) {
            MemberHealth.Condition.HEALTHY -> "normal"
            MemberHealth.Condition.SILENT -> "cevap yok"
            MemberHealth.Condition.MALFORMED -> "cevap bozuk"
            MemberHealth.Condition.SLOW -> "yavaş"
        }
    }

    /**
     * Raporda **ölçülmeyenleri** kendiliğinden toplar.
     *
     * Neden otomatik: elle yazılan "ölçülmedi" listesi unutulur. Bu liste
     * kullanıcının "bu sayı nereden geldi" sorusuna önceden cevap verir.
     */
    fun unmeasured(members: List<MemberOutcome>): List<String> {
        val out = ArrayList<String>()
        if (members.any { it.tokens == null }) {
            out += "jeton: ${members.count { it.tokens == null }} üye miktar bildirmedi"
        }
        if (members.any { it.elapsedMs == null }) {
            out += "süre: ${members.count { it.elapsedMs == null }} üye için ölçülmedi"
        }
        if (members.any { it.evidenceCount == 0 && it.spec.requiresEvidence }) {
            out += "kanıt: ${members.count { it.evidenceCount == 0 && it.spec.requiresEvidence }} üye " +
                "kanıt istendiği hâlde vermedi"
        }
        if (members.any { !it.parsed }) {
            out += "ayrıştırma: ${members.count { !it.parsed }} cevap çözülemedi — metin olarak saklandı"
        }
        return out
    }

    /**
     * Karar dayanağı — **kanıta dayalı tek cümle**.
     *
     * Kural: karar, kanıt vermeyen üyelerin oyunu saymaz. Bu, rapordaki en
     * önemli dürüstlük kuralı: 5 üye "evet" der ama biri kanıt verdiyse,
     * dayanak "1 kanıtlı görüş" demelidir — "5 üye evet dedi" değil.
     */
    fun basis(members: List<MemberOutcome>): String {
        val parseable = members.filter { it.parsed }
        val withEvidence = parseable.filter { it.evidenceCount > 0 }
        return buildString {
            append(parseable.size).append("/").append(members.size).append(" cevap ayrıştırıldı")
            append(" · ").append(withEvidence.size).append(" kanıtlı görüş")
            if (parseable.size - withEvidence.size > 0) {
                append(" (kanıtsız ").append(parseable.size - withEvidence.size).append(" görüş dayanağa katılmadı)")
            }
        }
    }
}
