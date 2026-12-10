package com.openminis.app.data

/**
 * [2026-12-10 · p7] **Görev sonrası bağlam temizliği** — kural, motordan ayrı.
 *
 * ## Neden bu dosya var
 *
 * Bugün iki ayrı mekanizma var ama ikisi de *kendiliğinden* çalışmıyor:
 *
 *  - `AutoCompactPrefs` — **eşik** tabanlı (%85 dolu). Kullanıcı açmadıkça kapalı.
 *  - `ContextOffload` / başkan dosyası — **konsey** koşusunda pencere %90'ı
 *    geçince ham satırları dosyaya taşır.
 *
 * Kullanıcının istediği üçüncü şey: **iş bittiğinde** temizlik. Bir görev
 * tamamlandığında pencere çoğu zaman yarı dolu kalıyor, bir sonraki görev
 * aynı bağlamı taşıyor ve model eski işin ayrıntısında boğuluyor.
 *
 * ## Kural — "temizlik gerekli mi" sorusunun tek cevabı
 *
 * Eşik tek başına yetmez: 8 mesajlık kısa bir koşudan sonra pencerenin %12'si
 * doluysa temizlik **gereksiz** (bilgi kaybı, kazanç yok). Bu yüzden iki
 * koşuldan **biri** yeterli:
 *
 *  1. Kullanım, `trimF` eşiğini geçti (eşik yolu — mevcut ayarla aynı).
 *  2. Koşu **uzun** sürdü (≥ [MIN_TURNS] tur) ve pencere en az [MIN_TOKENS]
 *     jeton tutuyor.
 *
 * İkinci koşul "görev bitti" anlamına gelir: iş bitti, bağlam hâlâ dolu.
 *
 * ## Neden `enum` karar, `Boolean` değil
 *
 * Üç sonuç var ve ikisi farklı kullanıcı cümlesi gerektiriyor. `false` tek
 * başına "neden temizlenmedi" sorusunu cevapsız bırakır — bu depoda 6 kez
 * yaşanmış hata sınıfı.
 */
object PostRunCompact {

    /** Uzun koşu eşiği: bundan az turda "görev" sayılmaz. */
    const val MIN_TURNS = 6

    /**
     * Uzun koşu eşiği: pencerede bundan az jeton varsa temizlik kazanç sağlamaz.
     *
     * Ölçülebilir olan bu: `ChatViewModel._lastTurnContextTokens` bugün var.
     * "Bu koşuda harcanan jeton" diye bir sayaç YOK — olmayan sayıyı
     * varsaymak K3'ü çiğnerdi, o yüzden kural pencere doluluğuna bakar.
     */
    const val MIN_TOKENS = 20_000

    enum class Decision(val why: String) {
        /** Eşik geçildi — mevcut otomatik sıkıştırma yolu. */
        OVER_THRESHOLD("Pencere eşiği geçildi"),

        /** Uzun görev bitti, pencere anlamlı ölçüde dolu. */
        AFTER_LONG_TASK("Uzun görev bitti, bağlam hâlâ dolu"),

        /** Kısa görev: temizlik bilgi kaybı, kazanç yok. */
        TASK_TOO_SHORT("Görev kısa — temizlik gereksiz"),

        /** Pencere zaten boş. */
        WINDOW_EMPTY("Pencere boş"),

        /** Ölçüm yok: pencere boyu bilinmiyor. Uydurma karar yok. */
        UNMEASURED("Pencere boyu ölçülmedi"),
    }

    /**
     * @param usedTokens koşu sonunda pencerede duran jeton
     * @param windowTokens modelin penceresi (0 = bilinmiyor)
     * @param reserve cevap için ayrılan jeton
     * @param turns oturumdaki kullanıcı turu sayısı
     * @param trimF budama eşiği (0–1), `ContextSettings.Values.trimF()`
     */
    fun decide(
        usedTokens: Int,
        windowTokens: Int,
        reserve: Int,
        turns: Int,
        trimF: Double,
    ): Decision {
        if (windowTokens <= 0) return Decision.UNMEASURED
        val usable = (windowTokens - reserve).coerceAtLeast(1)
        val frac = usedTokens.toDouble() / usable
        if (frac >= trimF) return Decision.OVER_THRESHOLD
        if (usedTokens <= 0) return Decision.WINDOW_EMPTY
        if (turns < MIN_TURNS || usedTokens < MIN_TOKENS) return Decision.TASK_TOO_SHORT
        return Decision.AFTER_LONG_TASK
    }

    /** Temizlik çalışacak mı — yalnız iki olumlu karar. */
    fun shouldRun(d: Decision): Boolean =
        d == Decision.OVER_THRESHOLD || d == Decision.AFTER_LONG_TASK

    /**
     * Kullanıcıya gösterilecek tek satır. Boş dize → hiçbir şey söyleme.
     *
     * Kapalıyken bile *"neden temizlenmedi"* sorusunun cevabı bu satırdadır;
     * ayar kapalıysa sebep ayarın kendisidir, kural değil.
     */
    fun explain(d: Decision, enabled: Boolean): String = when {
        !enabled -> "Görev sonrası temizlik kapalı"
        shouldRun(d) -> d.why
        else -> d.why
    }
}
