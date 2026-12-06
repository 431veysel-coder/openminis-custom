package com.openminis.app.agent.team

/**
 * [2026-12-06 · g74] **Üye kimliği: ad, davranış kuralları, kanıt, cevap biçimi.**
 *
 * ## Neden gerekti
 *
 * Kullanıcının sorusu tek cümleydi: *"ekip üyeleri için isimleri olmalı, davranış
 * şekilleri kurallar olmalı kanıtlar olmalı, cevaplama formatları"*. Bugün üyede
 * yalnız `name` + `role` + model var. Sonuç: iki üye aynı işi aynı biçimde yapar,
 * rapor "kim neyi nasıl yaptı"yı ayırt edemez — ölçülen arıza buydu (koşuda 5
 * üye aynı şeyi söyledi, `unanimous 5`, hiçbiri kanıt vermedi).
 *
 * ## Tasarım kuralı: kural **denetlenebilir** olmalı
 *
 * "Kanıt ver" demek yetmiyor; kanıtın **neye benzeyeceği** yazılmalı. Bu yüzden
 * [EvidenceRule] bir tür taahhüdü: dosya:satır, komut çıktısı, sayı ya da
 * kaynak bağlantısı. Serbest metin "bence öyle" kanıt sayılmaz.
 *
 * ## İsim neden zorunlu ve neden tek
 *
 * Karne, görev defteri ve ara-not satırları üyeyi **adına** bağlıyor
 * (`TeamStore` dersi: eşsiz ad olmadan iki "Ayşe" aynı satırı paylaşır).
 * Ad boşsa rapor "üye" der; iki üye aynı adı taşırsa istatistik karışır.
 */
data class MemberSpec(
    /** Görünen ad. Boş olamaz, ekip içinde eşsiz olmalı. */
    val name: String,
    /** Kısa rol etiketi ("Eleştirmen", "Araştırmacı"). */
    val role: String = "",
    /**
     * Davranış kuralları — **her biri tek cümle, emir kipi**.
     *
     * Boş liste kabul edilir (üye "kuralsız" çalışır) ama o zaman rapor bunu
     * açıkça yazar: kural yokluğu sessiz kalmamalı.
     */
    val rules: List<String> = emptyList(),
    /** Kanıt zorunlu mu, hangi türden? */
    val evidence: EvidenceRule = EvidenceRule.None,
    /** Cevap biçimi — raporun ayrıştırılabilmesi için. */
    val format: ReplyFormat = ReplyFormat.Free,
    /** Model bağlama: sağlayıcı örneği + model kimliği. */
    val providerInstanceId: String? = null,
    val modelId: String? = null,
) {

    /** Kanıt isteniyor mu. */
    val requiresEvidence: Boolean get() = evidence != EvidenceRule.None

    /**
     * İstemde bu üyeye verilecek blok.
     *
     * Neden burada: üç ayrı yerde (konsey, handoff, tek ajan) aynı metni
     * kurmak, birinde kuralı unutmak demekti (g35 sınıfı). Metin tek yerde.
     */
    fun promptBlock(): String = buildString {
        append("AD: ").append(if (name.isBlank()) "(adsız)" else name).append('\n')
        if (role.isNotBlank()) append("ROL: ").append(role).append('\n')
        if (rules.isNotEmpty()) {
            append("KURALLAR:\n")
            rules.forEach { append("- ").append(it.trim()).append('\n') }
        } else {
            append("KURALLAR: (tanımlı değil — genel davranış)\n")
        }
        when (evidence) {
            EvidenceRule.None -> append("KANIT: istenmiyor\n")
            EvidenceRule.FileLine -> append("KANIT: zorunlu — dosya:satır biçiminde\n")
            EvidenceRule.CommandOutput -> append("KANIT: zorunlu — komut ve çıktısı\n")
            EvidenceRule.Number -> append("KANIT: zorunlu — ölçülmüş sayı (tahmin değil)\n")
            EvidenceRule.Source -> append("KANIT: zorunlu — kaynak bağlantısı\n")
        }
        append("CEVAP BİÇİMİ: ").append(format.describe()).append('\n')
    }
}

/** Kanıt türü. Serbest metin bilerek yok: "bence" kanıt değildir. */
enum class EvidenceRule {
    None,
    FileLine,
    CommandOutput,
    Number,
    Source,
}

/**
 * Cevap biçimi.
 *
 * [Lines] ve [Json] **ayrıştırılabilir**; [Free] değil. Koşu raporu ayrıştırma
 * gerektirdiğinde [Free] seçilirse rapor bunu "biçim yok — metin olarak
 * saklandı" diye yazmalı, sessizce başarısız olmamalı.
 */
enum class ReplyFormat {
    Free,
    /** `- iddia | kanıt` satırları. */
    Lines,
    /** `{"position":..,"claims":[..],"evidence":[..]}` */
    Json;

    fun describe(): String = when (this) {
        Free -> "serbest metin"
        Lines -> "her satır `- iddia | kanıt`"
        Json -> """JSON: {"position":"…","claims":[…],"evidence":[…]}"""
    }

    val parseable: Boolean get() = this != Free
}

/** Doğrulama sonucu — sebep taşır, "geçersiz" demez. */
sealed class SpecCheck {
    object Ok : SpecCheck()
    data class Problem(val field: String, val why: String) : SpecCheck()

    val ok: Boolean get() = this is Ok
}

object MemberSpecs {

    /** Tek üyeyi denetler. */
    fun check(spec: MemberSpec): SpecCheck = when {
        spec.name.isBlank() ->
            SpecCheck.Problem("name", "ad boş olamaz — karne ve görev satırları ada bağlı")
        spec.name.trim().length < 2 ->
            SpecCheck.Problem("name", "ad en az 2 karakter olmalı ('A' ayırt etmez)")
        spec.rules.any { it.isBlank() } ->
            SpecCheck.Problem("rules", "boş kural satırı var — ya silinmeli ya yazılmalı")
        spec.rules.size > MAX_RULES ->
            SpecCheck.Problem("rules", "en fazla $MAX_RULES kural (istemi şişirmemek için)")
        spec.modelId.isNullOrBlank() && spec.providerInstanceId.isNullOrBlank() ->
            SpecCheck.Problem("model", "model seçilmemiş — üye koşuda neyi çağıracak?")
        else -> SpecCheck.Ok
    }

    /**
     * Tüm ekibi denetler: her üye geçerli **ve adlar eşsiz**.
     *
     * Eşsizlik neden burada: `TeamStore.uniqueMemberName` tek üye eklerken
     * bakıyor; ama toplu içe aktarma/çoğaltma bu kapıyı atlayabiliyor.
     */
    fun checkAll(specs: List<MemberSpec>): List<SpecCheck.Problem> {
        val out = ArrayList<SpecCheck.Problem>()
        specs.forEach { s -> (check(s) as? SpecCheck.Problem)?.let { out += it } }
        specs.groupBy { it.name.trim().lowercase() }
            .filter { it.value.size > 1 }
            .forEach { (n, group) ->
                out += SpecCheck.Problem("name", "'$n' adı ${group.size} üyede — adlar eşsiz olmalı")
            }
        return out
    }

    const val MAX_RULES = 6
}
