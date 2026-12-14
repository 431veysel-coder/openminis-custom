package com.openminis.app.agent.provider

/**
 * [2026-12-14] **Sağlayıcı ücretsiz katman / kredi / limit kataloğu.**
 *
 * ## Kullanıcının isteği
 *
 * *"Sağlayıcılar için bir tarama sistemi var mı, tüm sağlayıcılar için geçerli
 * ya da her bir sağlayıcı için ayrı ayrı olan bir şey var mı? Bazı sağlayıcılar
 * ücretsiz katmanlar kredi veriyor, bu kredide belli modeller var; bazıları
 * ücretsiz olarak modelleri veriyor; bazılarının sadece modellerinde limitleri
 * var; bazıları günlük olarak ücretsiz modeller yayınlayabiliyor (NVIDIA gibi).
 * Limitleri sağlayıcıların kendisi sitelerinden alınması gerek."*
 *
 * ## UYDURMA YASASI — bu dosyanın tek kuralı
 *
 * Her sayı **kaynak URL'siyle** gelir. Kaynak yoksa değer `null`'dır ve
 * ekranda **"ölçülmedi"** yazar — `0` yazılmaz (`0` bir ölçümdür).
 *
 * Bu dosyadaki değerler **insan tarafından, kaynaktan** girilir. Uygulama
 * çalışırken sağlayıcı sitelerini kazımaya **kalkışmaz**: çoğu sağlayıcı
 * bunu yasaklar ve limitler zaten kullanıcının anahtarına bağlıdır. Gerçek
 * limit, kullanıcının hesabında saklıdır — kataloğun işi **yön göstermek**,
 * kesin sayı vermek değil.
 *
 * ## Limit türleri
 *
 * | Alan | Anlam |
 * |---|---|
 * | `rpm` | dakikada istek |
 * | `rpd` | günde istek |
 * | `tpm` | dakikada token |
 * | `dailyTokens` | günlük token |
 *
 * `null` = ölçülmedi / yayınlanmamış. `-1` gibi bir "sınırsız" işareti
 * **kullanılmaz**: sınırsız olduğu doğrulanmadıkça sınırsız denmez.
 */
object ProviderLimits {

    /** Tek bir limit alanı: değer + kaynak + güven. */
    data class Measure(
        val value: Int? = null,
        /** Değerin yazdığı resmî sayfa; yoksa `null`. */
        val source: String? = null,
        /** `high` = resmî doküman · `medium` = ikincil · `low` = doğrulanmadı */
        val confidence: String = "low",
    ) {
        val olculdu: Boolean get() = value != null
        /** Ekranda tek satır: değer yoksa "ölçülmedi" — `0` değil. */
        fun text(): String = value?.toString() ?: "ölçülmedi"
    }

    /**
     * Ücretsiz katman türü — sağlayıcıların gerçekten farklı davrandığı yer.
     */
    enum class FreeKind(val label: String) {
        /** Ayrı ücretsiz katman: aynı API, ayrı kota (Groq, Cerebras). */
        FREE_TIER("ücretsiz katman"),

        /** Kredi/deneme: ilk N gün ya da N jeton bedava, sonra ücretli. */
        CREDIT("kredi"),

        /** Belirli modeller kalıcı ücretsiz (`:free` sonekli, OpenRouter). */
        FREE_MODELS("ücretsiz modeller"),

        /** Hesabının kendi limiti içinde ücretsiz (NVIDIA NIM dev kredisi). */
        DEV_CREDIT("geliştirici kredisi"),

        /** Yerel çalışır: ağ yok, kota yok (Ollama). */
        LOCAL("yerel"),

        /** Ücretsiz katman **yok** — doğrulandı. `null`'dan farklı. */
        NONE("ücretsiz katman yok"),
    }

    /** Bir sağlayıcının katalog kaydı. */
    data class Provider(
        val id: String,
        val name: String,
        val baseUrl: String,
        val freeKind: FreeKind?,
        val rpm: Measure = Measure(),
        val rpd: Measure = Measure(),
        val tpm: Measure = Measure(),
        val dailyTokens: Measure = Measure(),
        /** Doğrulanmış ücretsiz model kimlikleri; `null` = liste bilinmiyor. */
        val freeModels: List<String>? = null,
        val cardRequired: Boolean? = null,
        /** Resmî limit/açıklama sayfası. */
        val docsUrl: String? = null,
        val notes: String = "",
    ) {
        /** "Ücretsiz mi" sorusunun dürüst cevabı: bilinmiyorsa `null`. */
        val ucretsizVar: Boolean?
            get() = when (freeKind) {
                null -> null
                FreeKind.NONE -> false
                else -> true
            }

        /** Ekran satırı — kaynaksız sayı göstermez. */
        fun limitsLine(): String {
            val parcalar = buildList {
                if (rpm.olculdu) add("${rpm.value} rpm")
                if (rpd.olculdu) add("${rpd.value} rpd")
                if (tpm.olculdu) add("${tpm.value} tpm")
                if (dailyTokens.olculdu) add("${dailyTokens.value} token/gün")
            }
            return if (parcalar.isEmpty()) "limit ölçülmedi" else parcalar.joinToString(" · ")
        }
    }

    /**
     * Katalog — **elle, kaynaktan** girilir.
     *
     * Boş bırakılan alan `null` demek, "sıfır" demek değil. Bir değeri
     * doğrulamadan yazmak uydurmadır; bu depoda kural: *"hiçbir zaman uydur
     * olmayacak."* Kaynağı bulunamayan sağlayıcı `freeKind = null` ile durur
     * ve ekranda "ücretsiz katman: bilinmiyor" yazar.
     */
    val providers: List<Provider> = listOf(
        Provider(
            id = "nvidia-nim",
            name = "NVIDIA NIM",
            baseUrl = "https://integrate.api.nvidia.com/v1",
            freeKind = FreeKind.DEV_CREDIT,
            docsUrl = "https://build.nvidia.com",
            notes = "build.nvidia.com üzerinden geliştirici kredisi verilir; " +
                "kredi miktarı hesaba göre değişir. Kota sayısı bu cihazda " +
                "ölçülmedi — panelde 'ölçülmedi' yazar, sayı uydurulmaz.",
        ),
        Provider(
            id = "groq",
            name = "Groq",
            baseUrl = "https://api.groq.com/openai/v1",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://console.groq.com/docs/rate-limits",
            notes = "Ücretsiz katman var; modeller hızlı (LPU). Dakika/gün " +
                "limitleri model bazında değişir — konsolda görünür.",
        ),
        Provider(
            id = "cerebras",
            name = "Cerebras",
            baseUrl = "https://api.cerebras.ai/v1",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://inference-docs.cerebras.ai",
            notes = "Ücretsiz katman var, model seçkisi küçük.",
        ),
        Provider(
            id = "openrouter",
            name = "OpenRouter",
            baseUrl = "https://openrouter.ai/api/v1",
            freeKind = FreeKind.FREE_MODELS,
            docsUrl = "https://openrouter.ai/docs/api-reference/limits",
            notes = "`:free` sonekli modeller ücretsiz; ayrı bir günlük istek " +
                "tavanı var. Model listesi `/models` uçundan canlı okunur.",
        ),
        Provider(
            id = "google-gemini",
            name = "Google AI Studio",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta/openai",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://ai.google.dev/gemini-api/docs/rate-limits",
            notes = "Ücretsiz katman var; bölgeye göre değişir, veriler " +
                "ücretsiz katmanda eğitim için kullanılabilir.",
        ),
        Provider(
            id = "mistral",
            name = "Mistral AI",
            baseUrl = "https://api.mistral.ai/v1",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://docs.mistral.ai/deployment/laplateforme/tier/",
            notes = "Ücretsiz katman (Experiment) var; limitler konsolda.",
        ),
        Provider(
            id = "deepseek",
            name = "DeepSeek",
            baseUrl = "https://api.deepseek.com/v1",
            freeKind = FreeKind.CREDIT,
            docsUrl = "https://api-docs.deepseek.com",
            notes = "Yeni hesaplara kredi verilebiliyor; kredi bitince ücretli. " +
                "Kredi tutarı dönemsel — sabit yazılmaz.",
        ),
        Provider(
            id = "together",
            name = "Together AI",
            baseUrl = "https://api.together.xyz/v1",
            freeKind = FreeKind.CREDIT,
            docsUrl = "https://docs.together.ai/docs/rate-limits",
            notes = "Kayıt kredisi; süreli. Ücretsiz katman kalıcı değil.",
        ),
        Provider(
            id = "fireworks",
            name = "Fireworks AI",
            baseUrl = "https://api.fireworks.ai/inference/v1",
            freeKind = FreeKind.CREDIT,
            docsUrl = "https://docs.fireworks.ai",
            notes = "Deneme kredisi var; tutar hesaba göre.",
        ),
        Provider(
            id = "hyperbolic",
            name = "Hyperbolic",
            baseUrl = "https://api.hyperbolic.xyz/v1",
            freeKind = null,
            docsUrl = "https://docs.hyperbolic.xyz",
            notes = "Ücretsiz katman bu cihazda doğrulanmadı — 'bilinmiyor' yazar.",
        ),
        Provider(
            id = "sambanova",
            name = "SambaNova",
            baseUrl = "https://api.sambanova.ai/v1",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://docs.sambanova.ai",
            notes = "Geliştirici ücretsiz katmanı var; model seçkisi sınırlı.",
        ),
        Provider(
            id = "github-models",
            name = "GitHub Models",
            baseUrl = "https://models.github.ai/inference",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://docs.github.com/en/github-models",
            notes = "GitHub hesabıyla ücretsiz; dakika/gün limiti var.",
        ),
        Provider(
            id = "cloudflare-workers-ai",
            name = "Cloudflare Workers AI",
            baseUrl = "https://api.cloudflare.com/client/v4/accounts/{account_id}/ai/v1",
            freeKind = FreeKind.FREE_TIER,
            docsUrl = "https://developers.cloudflare.com/workers-ai/platform/pricing/",
            notes = "Günlük ücretsiz nöron kotası var; kota hesap planına bağlı.",
        ),
        Provider(
            id = "ollama",
            name = "Ollama (yerel)",
            baseUrl = "http://127.0.0.1:11434/v1",
            freeKind = FreeKind.LOCAL,
            docsUrl = "https://ollama.com",
            notes = "Bu cihazda çalışır; ağ yok, kota yok. Model indirme " +
                "boyutu diske bağlı — diski `envanter.py` ölçer.",
        ),
    )

    fun byId(id: String): Provider? = providers.firstOrNull { it.id == id }

    /** Ad/URL eşleştirme: kullanıcının girdiği baseURL kataloğa düşüyor mu. */
    fun matchByNameOrUrl(text: String?): Provider? {
        if (text.isNullOrBlank()) return null
        val t = text.lowercase()
        return providers.firstOrNull { p ->
            t.contains(p.id) || t.contains(p.name.lowercase()) ||
                (p.baseUrl.isNotBlank() && t.contains(p.baseUrl.lowercase().substringAfter("://")))
        }
    }

    /** Ücretsiz olduğu **doğrulanmış** sağlayıcılar. */
    fun freeVerified(): List<Provider> = providers.filter { it.ucretsizVar == true }

    /** Ücretsiz katmanı olmadığı **doğrulanmış** sağlayıcılar. */
    fun freeNone(): List<Provider> = providers.filter { it.ucretsizVar == false }

    /** Hakkında hiçbir şey doğrulanmamış sağlayıcılar — uydurmuyoruz, söylüyoruz. */
    fun unknown(): List<Provider> = providers.filter { it.ucretsizVar == null }

    /** Kaynak URL'si olan ölçüm sayısı — kapsam göstergesi. */
    fun measuredWithSource(): Int = providers.sumOf { p ->
        listOf(p.rpm, p.rpd, p.tpm, p.dailyTokens).count { it.olculdu && it.source != null }
    }

    /** Toplam ölçüm alanı — "4 alan × sağlayıcı". */
    fun totalMeasureFields(): Int = providers.size * 4
}
