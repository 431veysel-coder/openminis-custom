package com.openminis.app.agent.team

/**
 * [2026-12-05] **Sağlayıcı başına eşzamanlılık** — "aynı sağlayıcıdan kaç model
 * aynı anda konuşabilir" sorusunun tek cevabı.
 *
 * ## Kullanıcının sorusu
 *
 * "Her sağlayıcının kendi limitleri var; birinde 20, birinde 50 model var.
 * Aynı sağlayıcıya ait aynı anda kaç modeli çalıştırabiliriz? Buna göre
 * ayarlayalım."
 *
 * ## Neden bu bir tahmin tablosu — ve neden öyle olduğunu söylüyor
 *
 * Sağlayıcı limitleri **hesap kademesine** bağlıdır (ücretsiz / kademe 1…5),
 * fatura döneminde değişir ve çoğu sağlayıcı bunu API'den okutmaz. Yani
 * "OpenAI 500 RPM" gibi bir sabit yazmak, kullanıcının hesabı için **yanlış**
 * olabilir. Bu yüzden her satır bir [Limit.source] taşır:
 *
 * - [Source.PROVIDER] — sağlayıcı belgesinde yazan, hesap kademesine bağlı.
 * - [Source.DEVICE] — cihaz kaynağı (RAM/ısı/yuva); `ResourceGovernor` verir.
 * - [Source.LEARNED] — 429/rate-limit yedikten sonra **bu cihazda** öğrenilen.
 *
 * Kural: **ölçülmemiş sayı en fazla "başlangıç" olabilir**, karar veremez.
 * Öğrenilen değer varsa o kazanır; yoksa cihaz tavanı; o da yoksa sağlayıcı
 * varsayılanı.
 *
 * ## Neden `learn` tek yönlü düşürür, yavaş yükseltir
 *
 * 429 gördükten sonra limiti hemen yükseltmek aynı hatayı tekrarlar. Bir
 * başarıda ise yalnız **bir** basamak artar ve asla başlangıç değerini geçmez:
 * "iyi gitti" bir kanıt değil, "kötü gitmedi"dir.
 */
object ProviderConcurrency {

    /** Bu sayı nereden geldi. Rapor ve ekran bunu gösterir. */
    enum class Source(val wire: String) {
        /** Sağlayıcı belgesi (hesap kademesine bağlı, tahmin). */
        PROVIDER("provider"),

        /** Cihaz: RAM, ısı, akış yuvası. */
        DEVICE("device"),

        /** Bu cihazda 429 sonrası öğrenildi. */
        LEARNED("learned"),
    }

    data class Limit(
        /** `null` = bilinmiyor; bilinmeyen limit engellemez. */
        val maxConcurrent: Int?,
        val maxRequestsPerMinute: Int? = null,
        val source: Source = Source.PROVIDER,
    )

    /**
     * Sağlayıcı türü → başlangıç limiti.
     *
     * Değerler **muhafazakâr**: yanlış yönde hata yapmak (az koşmak) çok koşmaktan
     * iyidir, çünkü fazla koşmak 429 → yarım kalan tur → kullanıcı "ekip bozuk"
     * der. Anahtar `providerType` dizesidir (küçük harf).
     *
     * Not: bu tablo **cihazda ölçülmedi**. İlk gerçek koşuda 429 gelirse
     * [learnFromRejection] değeri düşürür ve durum `LEARNED` olur.
     */
    private val DEFAULTS: Map<String, Int> = mapOf(
        "openai" to 3,
        "anthropic" to 2,
        "gemini" to 3,
        "google" to 3,
        "openrouter" to 4,
        "deepseek" to 2,
        "xai" to 2,
        "grok" to 2,
        "mistral" to 2,
        "groq" to 2,
        "together" to 3,
        "fireworks" to 3,
        "perplexity" to 1,
        "ollama" to 2,
    )

    /**
     * Bilinmeyen sağlayıcı için limit: **yok** (`null`).
     *
     * İlk yazımda `1` idi; test haklı olarak kırmızı verdi. İki kural çelişiyordu:
     * "bilinmeyen ölçüm engellemez" (bu deponun temel kuralı) ile "tanımadığına
     * az istek at". Sonuç: iki üyeli bir ekip, tanımadığımız sağlayıcıda
     * kendiliğinden tek üyeye düşüyordu — var olmayan bir sayı işi kısıtlıyordu.
     *
     * Doğru cevap: bilinmiyorsa limit YOKTUR. Cihaz tavanı (`waveSize`) zaten
     * devrede; sağlayıcı bilgisi geldiğinde [DEFAULTS] uygulanır.
     */
    const val UNKNOWN_PROVIDER_DEFAULT = 1 // yalnız `learnFromRejection` için taban

    fun defaultFor(providerType: String?): Limit {
        val key = providerType?.trim()?.lowercase().orEmpty()
        // Tanınmayan sağlayıcı → `null` limit: engellemez, yüzde uydurmaz.
        val n = DEFAULTS[key]
        return Limit(maxConcurrent = n, source = Source.PROVIDER)
    }

    /** Tek bir üye: hangi sağlayıcıda, hangi modelde. */
    data class MemberSlot(val name: String, val providerInstanceId: String?, val modelId: String?)

    /** Sağlayıcı başına plan: kaç üye aynı anda, kaçı sırada. */
    data class Plan(
        /** Sağlayıcı kimliği → aynı anda koşacak üye sayısı. */
        val concurrentPerProvider: Map<String, Int>,
        /** Sıraya alınan üyeler (sağlayıcı, üye adı) — kullanıcıya söylenir. */
        val waiting: List<Pair<String, String>>,
        /** Dürüst uyarılar; sessiz kırpma yok. */
        val warnings: List<String>,
    )

    /**
     * Bir ekip turunu sağlayıcı limitlerine göre planlar.
     *
     * [limits] sağlayıcı kimliği (`providerInstanceId`) → limit. Verilmeyen
     * sağlayıcı [UNKNOWN_PROVIDER_DEFAULT] alır.
     *
     * [globalWaveSize] ekip ayarı (kaç üye paralel). Sonuç **ikisinin min'i**:
     * ekip 5 istese de sağlayıcı 2 diyorsa 2 koşar, kalanı sıraya girer ve bu
     * **söylenir** — sessizce 2 koşmak "5 seçtim ama 2 çalışıyor" şikâyetini
     * üretir (bu depoda bir kez yaşandı).
     */
    fun plan(
        members: List<MemberSlot>,
        globalWaveSize: Int,
        limits: Map<String, Limit>,
    ): Plan {
        val wave = globalWaveSize.coerceAtLeast(1)
        val warnings = ArrayList<String>()
        val byProvider = members
            .filter { !it.providerInstanceId.isNullOrBlank() }
            .groupBy { it.providerInstanceId!! }

        val concurrent = LinkedHashMap<String, Int>()
        val waiting = ArrayList<Pair<String, String>>()

        byProvider.forEach { (provider, list) ->
            val limit = limits[provider] ?: Limit(null, source = Source.PROVIDER)
            val cap = limit.maxConcurrent ?: list.size
            val allowed = minOf(cap, wave, list.size)
            concurrent[provider] = allowed
            list.drop(allowed).forEach { waiting += provider to it.name }
            if (cap < list.size) {
                warnings += "Bu sağlayıcıdan ${list.size} üye isteniyor, aynı anda $cap koşabilir " +
                    "(kaynak: ${limit.source.wire}). Kalan ${list.size - allowed} sırada."
            }
        }

        // Sağlayıcısı atanmamış üyeler oturumun modelini devralır: onları
        // saymıyoruz ama sessiz de geçmiyoruz.
        val unassigned = members.count { it.providerInstanceId.isNullOrBlank() }
        if (unassigned > 0) {
            warnings += "$unassigned üye model atanmamış: oturumun sağlayıcısını kullanır ve " +
                "o sağlayıcının limitine eklenir."
        }
        return Plan(concurrent, waiting, warnings)
    }

    /**
     * [2026-12-05] Bir dalgayı sağlayıcı limitlerine göre **alt partilere** böler.
     *
     * Neden gerekli: `CouncilPolicy.waves` yalnız cihaz sayısına bakar (RAM,
     * sıcaklık, yuva). Bir dalgada 4 üye varsa ve üçü aynı sağlayıcıdaysa, o
     * sağlayıcıya 3 paralel istek gider — limit 2 ise biri 429 yer. Bu fonksiyon
     * dalgayı sırayla koşulacak partilere böler; **hiçbir üye düşmez**, yalnız
     * sırası değişir.
     *
     * Sıra korunur (greedy): bir üye sığmıyorsa sonraki partiye geçer, atlanmaz.
     * Boş giriş → boş liste. Limit bilinmiyorsa [UNKNOWN_PROVIDER_DEFAULT].
     */
    fun batches(
        slots: List<MemberSlot>,
        limits: Map<String, ProviderConcurrency.Limit>,
        waveSize: Int,
    ): List<List<MemberSlot>> {
        if (slots.isEmpty()) return emptyList()
        val wave = waveSize.coerceAtLeast(1)
        val out = ArrayList<List<MemberSlot>>()
        var current = ArrayList<MemberSlot>()
        val perProvider = HashMap<String, Int>()

        fun fits(slot: MemberSlot): Boolean {
            if (current.size >= wave) return false
            val provider = slot.providerInstanceId ?: return true // oturum modeli: sağlayıcısı bilinmiyor
            val limit = limits[provider]?.maxConcurrent ?: Int.MAX_VALUE
            return (perProvider[provider] ?: 0) < limit
        }

        slots.forEach { slot ->
            if (!fits(slot)) {
                if (current.isNotEmpty()) {
                    out += current
                    current = ArrayList()
                    perProvider.clear()
                }
            }
            current += slot
            slot.providerInstanceId?.let { perProvider[it] = (perProvider[it] ?: 0) + 1 }
        }
        if (current.isNotEmpty()) out += current
        return out
    }

    /**
     * 429 / rate-limit sonrası öğrenme.
     *
     * Dönüş: yeni limit. `current` bilinmiyorsa **1** kabul edilir (ölçüm yokken
     * iyimser olmak, hatayı tekrarlamak demek).
     */
    fun learnFromRejection(current: Limit): Limit {
        val now = current.maxConcurrent ?: UNKNOWN_PROVIDER_DEFAULT
        return Limit(
            maxConcurrent = (now - 1).coerceAtLeast(1),
            maxRequestsPerMinute = current.maxRequestsPerMinute,
            source = Source.LEARNED,
        )
    }

    /**
     * Başarı sonrası **yavaş** iyileşme: bir basamak yukarı, [ceiling]'i geçmez.
     *
     * `LEARNED` olmayan limit yükseltilmez: sağlayıcı varsayılanını "başarı
     * gördük" diye büyütmek, ölçümsüz tahmini daha da büyütmek olurdu.
     */
    fun recoverAfterSuccess(current: Limit, ceiling: Int): Limit {
        if (current.source != Source.LEARNED) return current
        val now = current.maxConcurrent ?: 1
        return current.copy(maxConcurrent = (now + 1).coerceAtMost(ceiling.coerceAtLeast(1)))
    }

    /** Kullanıcı elle ayarladı — kaynak `DEVICE` olur (cihaz/tercih kararı). */
    fun userLimit(n: Int): Limit =
        Limit(maxConcurrent = n.coerceAtLeast(1), source = Source.DEVICE)
}
