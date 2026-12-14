package com.openminis.app.agent.provider

import com.openminis.app.provider.ModelsDevApi

/**
 * [2026-12-14] **Sağlayıcı radarı — hangi model var, hangisi bedava, hangisi kullanılabilir.**
 *
 * ## Kullanıcının isteği
 *
 * *"Sağlayıcılar için kullanılabilir olan modelleri listeleyebilen radar sistemi
 * gibi bir şey yapmamız gerek; her sağlayıcının kendi radar sistemi olmalı.
 * Aynı zamanda internette araştırma yap, bazı sağlayıcıların sistemleri var,
 * bunları kullanabiliriz."* + *"Hibrit yapalım ama canlı çekim çok daha önemli."*
 *
 * ## Mevcut altyapı — yeniden yazmadım
 *
 * `ModelsDevApi` **zaten var** ve tam olarak istenen şeyi yapıyor:
 * üç katmanlı önbellek (bellek → disk → gömülü `assets/models-dev-api.json`),
 * 48 saat TTL, `fetchModels(baseURL, fresh)` ve `enrichModels()`.
 *
 * Bu turda ilk denemem ikinci bir indirme katmanı yazmaktı — **gereksizdi**.
 * Radar, o altyapının üzerine **birleştirme ve kategori** ekler; indirmeyi
 * yeniden yazmaz.
 *
 * ## Üç kaynak, tek tablo
 *
 * | Kaynak | Ne söyler | Bayatlar mı |
 * |---|---|---|
 * | `models.dev` kataloğu | model var, bağlam, yetenek | 48 saatte |
 * | sağlayıcı `/models` (canlı) | hesabında gerçekten listeli mi | her taramada |
 * | yerel tanım | kullanıcı kullanıyor mu | hiç |
 *
 * Bir model **kullanılabilir** sayılır ancak:
 *   · katalogda **ve** canlı listede varsa (canlı liste alınamazsa yalnız katalog), ve
 *   · yerel tanımda **ya da** eklenebilir havuzda duruyorsa.
 *
 * ## Uydurma yasası
 *
 * `models.dev` bir modeli bilmiyorsa `contextWindow = null` kalır —
 * ekranda "bilinmiyor" yazar, `0` yazılmaz. Ücretsizlik **iki değerli
 * değil, üç değerli**: `true` / `false` / `null` (katalog söylemiyor).
 */
object ModelRadar {

    /**
     * Modelin kullanılabilirlik durumu — üç değerli, iki değil.
     *
     * `UNKNOWN` ile `GONE` aynı şey değil: biri "bakmadım", diğeri "baktım, yok".
     */
    enum class Availability(val label: String) {
        /** Katalogda var, canlı listede var → çağrılabilir. */
        AVAILABLE("kullanılabilir"),

        /** Katalogda var, canlı listede **yok** → hesabında kapalı olabilir. */
        CATALOG_ONLY("katalogda var, listede yok"),

        /** Canlı listede var, katalog bilmiyor → yeni model olabilir. */
        LISTED_ONLY("listede var, katalog bilmiyor"),

        /** Yerelde tanımlı ama hiçbir listede yok → ölü kayıt. */
        GONE("hiçbir listede yok"),

        /** Hiçbir kaynak okunamadı — **ölçülmedi**, "yok" değil. */
        UNKNOWN("ölçülmedi"),
    }

    /** Bir modelin radar satırı. */
    data class RadarRow(
        val modelId: String,
        val displayName: String,
        val availability: Availability,
        /** Katalogda bağlam penceresi; bilinmiyorsa `null`. */
        val contextWindow: Int?,
        /** Katalog "ücretsiz" diyor mu; söylemiyorsa `null`. */
        val free: Boolean?,
        val supportsReasoning: Boolean?,
        val supportsTools: Boolean?,
        val supportsVision: Boolean?,
        /** Yerelde tanımlı mı (kullanıcı kullanıyor mu). */
        val definedLocally: Boolean,
    ) {
        /** Bağlam insan dilinde; ölçülmemişse "bilinmiyor" — `0` değil. */
        fun contextLabel(): String = contextWindow?.let {
            if (it >= 1_000_000) "${it / 1_000_000}M" else "${it / 1000}K"
        } ?: "bilinmiyor"

        /** Ücretsizlik etiketi — üç değerli. */
        fun freeLabel(): String = when (free) {
            true -> "ücretsiz"
            false -> "ücretli"
            null -> "ücretsizlik bilinmiyor"
        }

        /** Kategori çipleri. */
        fun badges(): List<String> = buildList {
            if (supportsReasoning == true) add("akıl yürütme")
            if (supportsTools == true) add("araç")
            if (supportsVision == true) add("görüntü")
            if (free == true) add("ücretsiz")
            if (contextWindow != null && contextWindow >= 200_000) add("uzun bağlam")
        }
    }

    /** Model kategorisi — kullanıcının istediği "kategori kategori" ayrım. */
    enum class Category(val label: String) {
        FREE("ücretsiz"),
        REASONING("akıl yürütme"),
        TOOLS("araç kullanır"),
        VISION("görüntü anlar"),
        LONG_CONTEXT("uzun bağlam (200K+)"),
        ALL("tümü"),
    }

    /** Bir sağlayıcının radar raporu. */
    data class ProviderRadar(
        val instanceId: String,
        val providerName: String,
        val rows: List<RadarRow>,
        /** Canlı liste alındı mı; alınmadıysa `failure` sebebi taşır. */
        val liveListed: Boolean,
        val failure: String?,
    ) {
        val available: List<RadarRow>
            get() = rows.filter { it.availability == Availability.AVAILABLE }

        /** "kaç model var / kaçı çalışır / kaçı ücretsiz" — ekranın üç sayısı. */
        fun total(): Int = rows.size
        fun usable(): Int = available.size
        fun freeCount(): Int = rows.count { it.free == true }

        fun byCategory(c: Category): List<RadarRow> = when (c) {
            Category.ALL -> rows
            Category.FREE -> rows.filter { it.free == true }
            Category.REASONING -> rows.filter { it.supportsReasoning == true }
            Category.TOOLS -> rows.filter { it.supportsTools == true }
            Category.VISION -> rows.filter { it.supportsVision == true }
            Category.LONG_CONTEXT -> rows.filter { (it.contextWindow ?: 0) >= 200_000 }
        }

        /** Tek satır özet — hesaplama tekrar edilmez. */
        fun headline(): String = when {
            failure != null -> "$providerName: $failure"
            rows.isEmpty() -> "$providerName: model listesi boş"
            else -> "$providerName: ${total()} model · ${usable()} kullanılabilir · " +
                "${freeCount()} ücretsiz"
        }
    }

    /**
     * Tek sağlayıcı için radar kur.
     *
     * @param entry `ModelsDevApi.registrySnapshot()[sağlayıcı]`; `null` = katalog
     *   bu sağlayıcıyı bilmiyor (uydurma yok, "katalog bilmiyor" yazılır)
     * @param liveIds sağlayıcının `/models` cevabı; `null` = alınamadı (ölçülmedi)
     * @param definedModelIds yerelde tanımlı model kimlikleri
     */
    fun scan(
        instanceId: String,
        providerName: String,
        entry: ModelsDevApi.ProviderEntry?,
        liveIds: Set<String>?,
        definedModelIds: List<String>,
        failure: String? = null,
    ): ProviderRadar {
        val tanimli = definedModelIds.toSet()
        val catalogue = entry?.models.orEmpty()

        // Katalog + canlı + yerel: üçünün BİRLEŞİMİ. Biri diğerinden yeni olabilir.
        val kimlikler = LinkedHashSet<String>()
        kimlikler += catalogue.keys
        kimlikler += tanimli
        liveIds?.let { kimlikler += it }

        val rows = kimlikler.sorted().map { id ->
            val m = catalogue[id]
            val katVar = m != null
            val canliVar = liveIds?.contains(id)
            // Üç değerli mantık: canlı liste yoksa "yok" DEĞİL "bilinmiyor".
            val availability = when {
                katVar && canliVar == true -> Availability.AVAILABLE
                katVar && canliVar == null -> Availability.AVAILABLE // canlı yok, katalog yeter
                katVar && canliVar == false -> Availability.CATALOG_ONLY
                !katVar && canliVar == true -> Availability.LISTED_ONLY
                !katVar && canliVar == null && id in tanimli -> Availability.UNKNOWN
                else -> Availability.GONE
            }
            RadarRow(
                modelId = id,
                displayName = m?.name ?: id,
                availability = availability,
                contextWindow = m?.contextWindow,
                // Ücretsizlik katalog fiyatından: output 0 ise bedava.
                // Fiyat yoksa `null` — "ücretsizlik bilinmiyor", `false` DEĞİL.
                free = m?.outputCost?.let { it <= 0.0 },
                supportsReasoning = m?.reasoning,
                // models.dev `tool_call` bayrağını ModelDevEntry taşımıyor;
                // uydurmuyoruz → `null` (bilinmiyor).
                supportsTools = null,
                supportsVision = m?.inputModalities?.contains("image"),
                definedLocally = id in tanimli,
            )
        }
        return ProviderRadar(
            instanceId = instanceId,
            providerName = providerName,
            rows = rows,
            liveListed = liveIds != null,
            failure = when {
                failure != null -> failure
                entry == null && liveIds == null -> "ne katalog ne canlı liste okunabildi"
                else -> null
            },
        )
    }

    /**
     * Tüm sağlayıcıların toplamı — "toplam kullanılabilir model" sayısı.
     *
     * Aynı model birden çok sağlayıcıda olabilir (NVIDIA da Gemini de
     * listeler). Burada **benzersiz model kimliği** sayılır; sağlayıcı
     * başına sayım [ProviderRadar.total] ile yapılır.
     */
    fun totalUsable(radars: List<ProviderRadar>): Int =
        radars.flatMap { r -> r.rows.filter { it.availability == Availability.AVAILABLE } }
            .map { it.modelId }
            .distinct()
            .size

    /** Model kimliği birden çok sağlayıcıda — "aynı model nerede var" sorusu. */
    fun crossProvider(radars: List<ProviderRadar>): Map<String, List<String>> =
        radars.flatMap { r -> r.rows.map { it.modelId to r.providerName } }
            .groupBy({ it.first }, { it.second })
            .filterValues { it.distinct().size > 1 }
            .mapValues { (_, v) -> v.distinct() }

    /** Tarama yapılamayan sağlayıcılar — sessiz "0 model" yok. */
    fun failed(radars: List<ProviderRadar>): List<ProviderRadar> =
        radars.filter { it.failure != null }
}
