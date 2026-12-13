package com.openminis.app.agent

/**
 * [2026-12-13] **Modelin kendi sınırları — uydurma bütçe yok.**
 *
 * ## Kullanıcının düzeltmesi (haklı)
 *
 * *"Bütçe konusunda model hangi bütçeli ise o olacak; sağlayıcı ve modele göre
 * limitler belirlenebilecek çünkü her modelin limiti farklı. En geniş bütçeyi
 * hesaplayalım, sınır vermeyelim — aslında bir sınırımız yok; sadece modelin o
 * sohbette verebileceği cevap limiti ve okuyabileceği bağlam boyutu var."*
 *
 * ## Kendi hatam
 *
 * `ContextBudget` bir `budgetMs` (duvar saati bütçesi) kavramı **uydurdu** ve
 * sabit `max_tokens` değerlerini ona göre kıstı. Bu, olmayan bir sınırı var
 * saymaktı: kullanıcı 70 saniye beklemeye razıysa "bütçe doldu" demek yanlış.
 *
 * Doğru sınır **modeldedir** ve veri zaten var (`LLMModel.contextWindow`,
 * `LLMModel.maxOutputTokens`). Bu dosya o veriyi okur; ikinci bir kaynak
 * yaratmaz.
 *
 * ## Ölçülmüş tavanlar (2026-12-13, sağlayıcının kendi yanıtından)
 *
 * | Sağlayıcı | Davranış | Kanıt (gerçek yanıt) |
 * |---|---|---|
 * | evren (deepseek) | **reddeder** | `max_completion_tokens=2000000 cannot be greater than max_model_len=max_total_tokens=1048576` |
 * | NVIDIA NIM | **reddeder** | `Max completion tokens must not exceed 1048576, got 2000000` |
 * | Google Gemini | **sessizce kırpar** | 2 000 000 kabul edildi, 13 jeton döndü |
 *
 * Üçüncü satır tehlikeli: sessiz kırpma, "sınırsız" sanılan bir yerde cevabın
 * yarıda kesilmesi demek. Bu yüzden Gemini yolunda tavanı **biz** uygularız.
 *
 * ## Öğrenme
 *
 * Sağlayıcının hata metni kendi tavanını söylüyor. [learn] onu okur: bir kez
 * 400 alındığında tavan öğrenilir ve bir daha o hataya gidilmez. Böylece
 * modele yeni sürüm geldiğinde tablo elle güncellenmek zorunda kalmaz.
 */
object ModelLimits {

    /** Bilinen model sınırı. Değerler **model verisinden**, tavanlar ölçümden. */
    data class Limits(
        /** Okuyabileceği en fazla jeton (modelin bağlam penceresi). */
        val contextWindow: Int?,
        /** Verebileceği en fazla jeton (modelin çıktı tavanı). */
        val maxOutput: Int?,
        /** Sağlayıcı fazlasını reddediyor mu, sessizce kırpıyor mu. */
        val rejectsOverflow: Boolean = true,
    ) {
        /**
         * Girdiye kalan yer: bağlam − çıktı.
         *
         * Neden çıktıyı düşüyoruz: bağlam penceresi **girdi + çıktı** toplamıdır;
         * çıktıya yer bırakmayan bir girdi, cevap üretilemeden hata verir.
         */
        val inputCapacity: Int?
            get() = if (contextWindow != null && maxOutput != null) {
                (contextWindow - maxOutput).coerceAtLeast(0)
            } else {
                contextWindow
            }

        /** Kullanıcıya tek satır: "1 048 576 oku · 1 048 576 yaz". */
        fun describe(): String {
            fun n(v: Int?) = v?.let { "%,d".format(it).replace(',', ' ') } ?: "bilinmiyor"
            return "${n(contextWindow)} okuma · ${n(maxOutput)} yazma"
        }
    }

    /**
     * **Tek kaynak: model verisi.** `LLMModel.contextWindow` / `maxOutputTokens`
     * zaten doldurulmuş (ModelsDevApi, /models yanıtı). Burada ikinci bir
     * sınır tablosu tutmuyoruz — uydurma yasağının doğrudan sonucu.
     */
    fun of(model: com.openminis.app.data.model.LLMModel, providerType: String? = null): Limits =
        Limits(
            contextWindow = model.contextWindow,
            maxOutput = model.maxOutputTokens,
            // Ölçüldü: Gemini fazlasını reddetmiyor, sessizce kırpıyor.
            rejectsOverflow = !(providerType?.contains("gemini", ignoreCase = true) == true),
        )

    /**
     * Sağlayıcının hata metninden tavan öğrenir. `null` = öğrenilecek şey yok.
     *
     * Desenler **ölçülmüş gerçek mesajlardan** alındı; uydurulmadı.
     */
    fun learn(providerMessage: String): Int? {
        val desenler = listOf(
            Regex("""max_total_tokens\s*=\s*(\d+)"""),
            Regex("""must not exceed (\d+)"""),
            Regex("""max_model_len\s*=\s*(\d+)"""),
            Regex("""maximum.*?(\d{4,})""", RegexOption.IGNORE_CASE),
        )
        for (d in desenler) {
            d.find(providerMessage)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        }
        return null
    }

    /**
     * Bir isteğin gerçekten sığacağı yer.
     *
     * @param inputTokens okunacak bağlam
     * @param wantedOutput kullanıcı/rol ne kadar yazmak istiyor
     * @return (kırpılmış çıktı, kırpıldı mı)
     */
    fun fit(limits: Limits, inputTokens: Int, wantedOutput: Int): Pair<Int, Boolean> {
        val tavan = limits.maxOutput ?: return wantedOutput to false
        // Bağlamın da sınırı var: çıktıyı bağlama sığdır.
        val baglamPayi = limits.contextWindow?.let { (it - inputTokens).coerceAtLeast(0) } ?: Int.MAX_VALUE
        val sonuc = minOf(wantedOutput, tavan, baglamPayi).coerceAtLeast(0)
        return sonuc to (sonuc < wantedOutput)
    }

    /** Girdi bağlama sığmıyor mu — göndermeden önce bilinmeli. */
    fun inputOverflows(limits: Limits, inputTokens: Int): Boolean =
        limits.contextWindow?.let { inputTokens > it } ?: false

    /** Kırpma neden oldu — kullanıcıya söylenecek tek cümle. Uydurma yok. */
    fun why(limits: Limits, inputTokens: Int, wantedOutput: Int, granted: Int): String? {
        if (granted >= wantedOutput) return null
        val tavan = limits.maxOutput
        val baglam = limits.contextWindow
        return when {
            tavan != null && granted == tavan ->
                "Modelin çıktı tavanı ${tavan} jeton; istenen ${wantedOutput}."
            baglam != null && inputTokens + granted >= baglam ->
                "Bağlam penceresi ${baglam} jeton; girdi $inputTokens, kalan yalnız $granted."
            else -> "İstenen çıktı $wantedOutput, verilen $granted."
        }
    }
}
