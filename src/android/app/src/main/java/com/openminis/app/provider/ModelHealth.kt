package com.openminis.app.provider

/**
 * [F0.5 · 37139] **Model sağlığı** — hangi model gerçekten var, hangisi öldü.
 *
 * ## Neden "merhaba mesajı" yanlış yöntem (ölçüldü)
 *
 * İlk yoklamada her modele "OK yaz" diye bir sohbet mesajı attım. Sonuç:
 * 17 modelin 11'i **boş metin** döndü. Hepsi sağlıklıydı — reasoning modelleri
 * `max_tokens: 16` bütçesinin **tamamını** görünmez düşünmeye harcıyor, cevap
 * metnine hiç sıra gelmiyor. Yani metne bakmak, modelin canlılığı hakkında
 * yanlış sinyal veriyor. Üstelik her deneme para (NVIDIA'da kredi) yakıyor.
 *
 * ## Doğru yöntem: üç katman, ucuzdan pahalıya
 *
 * 1. **KATMAN 0 — katalog (bedava).** `GET /v1/models` model listesini verir.
 *    Listede olmayan model **kesinlikle** ölmüştür; tek token harcamadan
 *    elenir. Ölçüldü: NVIDIA'da bu uç nokta anahtarsız HTTP 200 dönüyor ve
 *    gömülü katalogdaki 103 modele karşılık **30** model listeliyor.
 * 2. **KATMAN 1 — 1 token'lık çağrı (en ucuz gerçek kanıt).** `max_tokens: 1`
 *    ile `POST /v1/chat/completions`. Yanıtın **metnine bakılmaz**, yalnız
 *    HTTP durum kodu okunur. 200 = model çağrılabilir. Böylece "boş metin"
 *    yanlış negatifi tamamen ortadan kalkar.
 * 3. **KATMAN 2 — maliyet sınıflandırması (bedava).** Katalogda `cost.input`
 *    ve `cost.output` ikisi de 0 ise model ücretsizdir; değilse ücretli.
 *    Gruba yalnız ücretsiz + canlı olanlar girer.
 *
 * ## Neden bu dosya saf
 *
 * HTTP yok, `Context` yok, saat yok. Durum kodu → [Health] eşlemesi ve
 * "hangi girişler gruba girer" kararı, gerçek bir yoklama yapmadan test
 * edilebilsin. Android tarafı [ModelHealthProbe].
 *
 * ## Neden `UNPROBED` ayrı bir değer
 *
 * "Sağlıklı" ile "henüz denenmedi" aynı şey değil. İkisini birleştirmek,
 * denenmemiş bir modeli gruba sokmak demek (İ4: ölçülmemişi ölçülmüş sayma).
 */
object ModelHealth {

    /** Tek bir model için ölçülmüş durum. */
    enum class Health {
        /** Katalogda var VE 1 token'lık çağrı 200 döndü. */
        ALIVE,

        /** Katalogda yok, ya da çağrı 404/410 döndü — model yayından kalkmış. */
        GONE,

        /** Anahtar bu sağlayıcıda geçersiz (401/403). Model ölü değil, erişim yok. */
        UNAUTHORIZED,

        /** 429 — model yaşıyor ama şu an kotada. "Ölü" saymak yanlış olur. */
        RATE_LIMITED,

        /** 5xx — geçici sunucu hatası; ölü saymak için kanıt yok. */
        TRANSIENT,

        /** Zaman aşımı / ağ hatası. Ölü saymak için kanıt yok. */
        TIMEOUT,

        /** Henüz denenmedi. */
        UNPROBED,
    }

    /**
     * HTTP durum kodunu sağlığa çevir. `null` = yanıt yok (zaman aşımı / IO).
     *
     * 429 neden [Health.RATE_LIMITED] ve neden "ölü" değil: yoklama yapan bir
     * kullanıcının en sık göreceği şey budur, ve kotayı ölüm saymak çalışan
     * modelleri listeden silmek demektir.
     */
    fun classify(status: Int?): Health = when {
        status == null -> Health.TIMEOUT
        status in 200..299 -> Health.ALIVE
        status == 404 || status == 410 -> Health.GONE
        status == 401 || status == 403 -> Health.UNAUTHORIZED
        status == 429 -> Health.RATE_LIMITED
        status in 500..599 -> Health.TRANSIENT
        // 400/422 gibi "istek biçimi" hataları: model VAR, istek yanlış.
        // Bu bir sağlık kanıtı değil; ölçülmemiş sayılır.
        else -> Health.UNPROBED
    }

    /** Grup kurmaya yetecek kanıt var mı? */
    fun usable(h: Health): Boolean = h == Health.ALIVE

    /** Yoklama sonrası durum özeti — arayüzde tek satır. */
    data class Tally(val alive: Int, val gone: Int, val blocked: Int, val unprobed: Int) {
        val total: Int get() = alive + gone + blocked + unprobed
    }

    fun tally(healths: Collection<Health>): Tally = Tally(
        alive = healths.count { it == Health.ALIVE },
        gone = healths.count { it == Health.GONE },
        // Erişim/kota/geçici: model ölü değil, bugün kullanılamıyor.
        blocked = healths.count {
            it == Health.UNAUTHORIZED || it == Health.RATE_LIMITED ||
                it == Health.TRANSIENT || it == Health.TIMEOUT
        },
        unprobed = healths.count { it == Health.UNPROBED },
    )

    /**
     * Görünen ad **tek listede karışmasın** diye sağlayıcı eklenir.
     *
     * `evren 1` ve `evren 2` aynı adrese gider, aynı model adlarını yayınlar.
     * Tek grupta `GLM 5.3` iki kez görünürse kullanıcı hangisinin hangi kota
     * olduğunu bilemez. Etiket bunu çözer; model kimliği (`uuid`) zaten ayrı,
     * yani seçim tarafında çakışma yok — karışan yalnız **görünen ad**.
     */
    fun entryLabel(displayName: String, instanceLabel: String?): String =
        if (instanceLabel.isNullOrBlank()) displayName else "$displayName · $instanceLabel"

    /** Gruba girecek bir girişin yoklama sonucu. */
    data class Candidate(
        val entryId: String,
        val modelId: String,
        val instanceLabel: String,
        val displayName: String,
        val health: Health,
        /** Katalog "ücretsiz" diyorsa `true`, "ücretli" diyorsa `false`, bilinmiyorsa `null`. */
        val free: Boolean?,
    )

    /**
     * Ücretsiz grubun üyeleri: **canlı** ve **ücretsiz olduğu bilinen**.
     *
     * `free == null` (katalog bu sağlayıcıyı tanımıyor) olan aday **girmez**:
     * "bilinmiyor"u "ücretsiz" saymak, kullanıcıya fatura çıkarabilecek bir
     * grubu "free" diye sunmak olur. Arayüz bu adayları ayrı listeler.
     */
    fun freeMemberIds(candidates: List<Candidate>): List<String> =
        candidates.filter { it.health == Health.ALIVE && it.free == true }
            .map { it.entryId }

    /** Aynı görünen ada sahip uçlar — teşhis için, engellemek için değil. */
    fun labelCollisions(candidates: List<Candidate>): Map<String, List<Candidate>> =
        candidates.groupBy { it.displayName }.filterValues { list ->
            list.map { it.instanceLabel }.distinct().size > 1
        }

    /**
     * Katalog maliyetinden "ücretsiz mi" cevabı.
     *
     * `outputCost` USD / milyon çıktı token'ı. models.dev bu alanı çoğu
     * sağlayıcı için dolduruyor; **0.0 = ücretsiz**, `> 0` = ücretli,
     * `null` = katalog bilmiyor.
     *
     * `null` neden ayrı bir değer: "bilinmiyor"u "ücretsiz" saymak,
     * kullanıcıya `free` diye sunulan ama faturası gelen bir grup kurar.
     * "Ücretli" saymak ise gerçekten ücretsiz modelleri listeden atar.
     * İkisi de yanlış; doğrusu bilmediğini söylemek.
     */
    fun freeFromCost(outputCost: Double?): Boolean? = when {
        outputCost == null -> null
        outputCost <= 0.0 -> true
        else -> false
    }

    /**
     * Model kimliğinin kendisi ücretsiz olduğunu söylüyorsa onu kullanır.
     *
     * OpenRouter `:free` sonekini kullanıyor; bu, katalog maliyetinden daha
     * kesin bir kanıt (aynı modelin ücretli ve ücretsiz iki ucu var).
     */
    fun freeFromId(modelId: String): Boolean? =
        if (modelId.endsWith(":free", ignoreCase = true)) true else null
}
