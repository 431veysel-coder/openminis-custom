package com.openminis.app.agent.team

import com.openminis.app.data.ContextSizeMeter

/**
 * [EYS · §6.4-6.6] **Bağlam bütçesi** — saf hesap, tek kaynak.
 *
 * ## Neden ayrı sınıf
 *
 * "Bu istem modele sığar mı" sorusu üç yerde soruluyor: üye turu, başkan turu,
 * sentez. Kural her çağrı yerinde yazılırsa üç farklı cevap doğar. Bu depoda
 * o sınıf bir kez yaşandı (iki ayrı özet, `.56`) — tekrar etmemesi için karar
 * burada.
 *
 * ## Üç sayı, üç farklı iş
 *
 * 1. **Kapasite** — modelin/sağlayıcının izin verdiği üst sınır. Bilinmiyorsa
 *    `null`: bilinmeyen kapasiteye göre kesmek, olmayan bir sayıya göre
 *    davranmak olurdu (§27 "ölçülemeyen veri uydurulmaz").
 * 2. **Yanıt rezervi** — cevap için ayrılan alan. Rezervsiz dolu bir istem,
 *    modelin cevabı **ortada kesmesi** demek: kullanıcı yarım cümle görür ve
 *    nedeni hiçbir yerde yazmaz.
 * 3. **Güvenlik payı** — tokenizer sapması. `ContextSizeMeter` cl100k_base'e
 *    göre 0.66–1.18x aralığında; pay olmadan %90 doluluk gerçekte %106 olabilir.
 *
 * ## Ölçüm etiketi
 *
 * Token sayısı çoğu zaman **tahmindir**. Sınıf bunu saklamaz: [Usage.source]
 * `REPORTED` (sağlayıcı söyledi), `ESTIMATED` (ölçer tahmin etti) veya
 * `UNAVAILABLE`. Ekranda "1 250 token" yazarken hangisi olduğunu söylemek,
 * tahmini ölçüm gibi göstermemek için şart (§12.2).
 */
class TeamContextBudget(
    /** Modelin izin verdiği toplam bağlam. `null` = bilinmiyor. */
    val capacity: Int?,
    /** Cevap için ayrılan alan. */
    val replyReserve: Int = DEFAULT_REPLY_RESERVE,
    /** Tokenizer sapması için pay. */
    val safetyMargin: Int = DEFAULT_SAFETY_MARGIN,
) {

    enum class Level {
        /** %0–59: normal. */
        NORMAL,

        /** %60–74: izlenir. */
        WATCH,

        /** %75–84: tekrar ve gereksiz içerik ayıklanır. */
        TRIM,

        /** %85–94: özetleme / seçici getirme. */
        SUMMARIZE,

        /** %95+: yeni içerik sınırlanır. */
        CRITICAL,

        /** Kapasite bilinmiyor — karar verilemez. */
        UNKNOWN,
    }

    enum class Source { REPORTED, ESTIMATED, UNAVAILABLE }

    data class Usage(
        val usedTokens: Int,
        val capacity: Int?,
        val level: Level,
        val source: Source,
    ) {
        /** 0..1; kapasite bilinmiyorsa `null` — uydurulmuş yüzde yok. */
        val ratio: Double? get() = capacity?.takeIf { it > 0 }?.let { usedTokens.toDouble() / it }

        /** Kapasite bilinmiyorsa engelleme yok — bilinmeyen sayı karar vermez. */
        val fits: Boolean get() = level != Level.CRITICAL
    }

    /** Kullanılabilir alan: kapasite − rezerv − pay. Bilinmiyorsa `null`. */
    val usable: Int?
        get() = capacity?.let { (it - replyReserve - safetyMargin).coerceAtLeast(0) }

    /**
     * Bağlamı değerlendir. [usedTokens] bir istemin toplam tokenı.
     *
     * Yüzdeler kullanılabilir alana göre değil **kapasiteye** göredir: kullanıcı
     * "modelin %90'ı doldu" cümlesini bekler, "kullanılabilir alanın %130'u"
     * gibi bir cümleyi değil. Rezerv ve pay [fits]/[usable] ile ayrıca korunur.
     */
    fun evaluate(usedTokens: Int, source: Source = Source.ESTIMATED): Usage {
        val cap = capacity
            ?: return Usage(usedTokens, null, Level.UNKNOWN, source)
        if (cap <= 0) return Usage(usedTokens, null, Level.UNKNOWN, source)
        val ratio = usedTokens.toDouble() / cap
        val level = when {
            ratio >= 0.95 -> Level.CRITICAL
            ratio >= 0.85 -> Level.SUMMARIZE
            ratio >= 0.75 -> Level.TRIM
            ratio >= 0.60 -> Level.WATCH
            else -> Level.NORMAL
        }
        return Usage(usedTokens, cap, level, source)
    }

    /**
     * İstem **sığar mı**: hem kapasiteye hem rezerve bakılır.
     *
     * Tek başına yüzde yetmez: %80 dolu bir istem, 12 000 rezervli 16 000'lik
     * pencerede cevaba yalnız 3 200 bırakır. Cevap 4 000 isteniyorsa istem
     * "yüzdeye göre rahat", gerçekte kesik.
     */
    fun fits(usedTokens: Int): Boolean {
        val room = usable ?: return true // bilinmiyorsa engelleme (yanlış kırmızı yok)
        return usedTokens <= room
    }

    /** Eksik kalan token: 0 = sığıyor. */
    fun overflowBy(usedTokens: Int): Int {
        val room = usable ?: return 0
        return (usedTokens - room).coerceAtLeast(0)
    }

    companion object {
        /** Varsayılan cevap rezervi — modelin çıktı sınırı bilinmediğinde. */
        const val DEFAULT_REPLY_RESERVE = 4_000

        /** Tokenizer sapması payı (%5). */
        const val DEFAULT_SAFETY_MARGIN = 2_000

        /**
         * Modelden gelen değerlerle bütçe kur.
         *
         * Rezerv **modelin kendi çıktı sınırından** alınır ama en az
         * [DEFAULT_REPLY_RESERVE]: 512 tokenlık küçük bir modelde "1 024 rezerv"
         * demek, pencerenin yarısını boş bırakmak olurdu; tersine sınırsız bir
         * modelde 4 000 rezerv, cevabı gereksiz kısa keser.
         */
        fun of(capacity: Int?, maxOutputTokens: Int? = null): TeamContextBudget {
            val reserve = when {
                maxOutputTokens == null || maxOutputTokens <= 0 -> DEFAULT_REPLY_RESERVE
                maxOutputTokens < 512 -> 512
                maxOutputTokens > 16_000 -> 16_000
                else -> maxOutputTokens
            }
            return TeamContextBudget(capacity = capacity, replyReserve = reserve)
        }

        /** Metin için tahmini token — gerçek tokenizer değil, ölçer. */
        fun estimateTokens(text: String): Int = ContextSizeMeter.estimateTokens(text)

    }
}
