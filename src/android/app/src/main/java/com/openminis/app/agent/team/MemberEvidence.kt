package com.openminis.app.agent.team

/**
 * [2026-12-15] **Üye sonucunda kanıt denetimi — uydurma sayıyı yakalar.**
 *
 * ## Ölçülen arıza
 *
 * Görev: *"şu üç komutu çalıştır, ham çıktısını kopyala."*
 * Gerçek: `rg -o 'name = …' | wc -l` → **101**
 * Ekip raporu: **`Command 2: 9`** ve *"pipeline is ready for release"*
 *
 * Üye `shell_execute`'i **çalıştırdı**, çıktıyı aldı, sonra raporunda
 * özetledi/uydurdu. Prompt kuralı ("ham çıktıyı aynen kopyala") **yumuşak**
 * savunmadır; model yine uydurabilir.
 *
 * `EvidenceGate` ve `AgentWatchdog.NO_EVIDENCE` kodda **vardı** ama ekip üye
 * sonuçlarında **kullanılmıyordu** — "üreten var, kullanan yok".
 *
 * ## Bu dosyanın kuralı
 *
 * Bir üye sonucunda **sayı iddiası** varsa, o sayının **ham kanıtı** da
 * olmalı: ya komut çıktısı satırı, ya dosya yolu, ya `verify` sonucu.
 * Yoksa sonuç **"kanıtsız"** işaretlenir — silinmez, işaretlenir: kullanıcı
 * ne yazıldığını görmeli, sadece "uydurma" damgasını değil.
 *
 * ## Neden ayrı dosya
 *
 * `TeamLoop` 500 satır ve üç sorumluluk taşıyor (plan, yürütme, doğrulama).
 * Kanıt denetimi dördüncü olur. Ayrı dosya = ayrı test = ölçülebilir.
 */
object MemberEvidence {

    /**
     * Sonuç denetimi.
     *
     * @param text üyenin raporu
     * @param round kaçıncı tur (kanıt tazeliği için değil, kayıt için)
     */
    data class Verdict(
        /** Sonuçta sayı iddiası var mı. */
        val hasNumberClaim: Boolean,
        /** Sayının ham kanıtı var mı. */
        val hasRawEvidence: Boolean,
        /** Ölçünün dışında kalan uyarılar. */
        val warnings: List<String>,
    ) {
        /** Uydurma riski: sayı var, kanıt yok. */
        val suspicious: Boolean get() = hasNumberClaim && !hasRawEvidence

        /** Rapora eklenecek tek satır; temizse `null`. */
        fun warningLine(): String? = if (!suspicious) null else
            "⚠️ KANITSIZ: bu raporda sayı iddiası var ama ham çıktı satırı yok. " +
                "Sayıyı ya komut çıktısıyla doğrula ya 'ölçülmedi' yaz."
    }

    /**
     * Sayı iddiası kalıpları.
     *
     * Dar tutuldu: sıradan metin içindeki sayılar ("3 adım", "1. madde")
     * yakalanmasın. Yalnız **ölçüm gibi görünen** ifadeler.
     */
    private val SAYI_KALIPLARI = listOf(
        Regex("""(?i)\b(count|sayı|adet|toplam|total|satır|line)\w*\s*[:=]?\s*\d"""),
        Regex("""(?i)\bcommand\s*\d+\s*:\s*\d+"""),
        Regex("""(?i)\b\d+\s*(model|üye|uye|ekip|dosya|test|hata|kural|araç|arac)\b"""),
        Regex("""(?i)\b(rg|wc|grep|find|git)\b[^\n]*\d{2,}"""),
    )

    /**
     * Ham kanıt kalıpları: komut çıktısı bloğu, dosya yolu, doğrulama sonucu.
     */
    private val KANIT_KALIPLARI = listOf(
        // Üçlü ters tırnak bloğu — ham çıktı.
        Regex("""```[\s\S]{8,}?```"""),
        // Satır başındaki bir sayı + boşluk (rg/wc çıktısı biçimi).
        Regex("""(?m)^\s*\d+\s*$"""),
        Regex("""(?m)^\s*\d+\s+\S+"""),
        // Dosya yolu.
        Regex("""[/\w.-]+\.(kt|py|kts|md|json|yml|yaml|xml)\b"""),
        // Doğrulama/çıkış kodu.
        Regex("""(?i)\b(exit(?:_status|code)?|PASS|FAIL|BUILD SUCCESSFUL)\b"""),
    )

    /**
     * Sonucu denetle.
     *
     * @param text üyenin ham raporu
     * @param round tur numarası — kayda geçer
     */
    fun check(text: String, round: Int): Verdict {
        if (text.isBlank()) {
            return Verdict(hasNumberClaim = false, hasRawEvidence = false,
                warnings = listOf("tur $round: sonuç boş"))
        }
        val sayi = SAYI_KALIPLARI.any { it.containsMatchIn(text) }
        val kanit = KANIT_KALIPLARI.any { it.containsMatchIn(text) }
        val uyarilar = ArrayList<String>()
        if (sayi && !kanit) {
            uyarilar += "tur $round: sayı iddiası var, ham kanıt yok"
        }
        return Verdict(hasNumberClaim = sayi, hasRawEvidence = kanit, warnings = uyarilar)
    }

    /**
     * Sonucu **damgala**: metni değiştirmez, uyarı satırı **ekler**.
     *
     * Metni değiştirmek yanlış olurdu: kullanıcı üyenin gerçekte ne yazdığını
     * görmeli. Kanıtsız sonucu silmek de yanlış — "neden kanıtsız" bilgisi
     * kaybolur.
     */
    fun stamp(text: String, round: Int): String {
        val v = check(text, round)
        val satir = v.warningLine() ?: return text
        return "$text\n\n$satir"
    }
}
