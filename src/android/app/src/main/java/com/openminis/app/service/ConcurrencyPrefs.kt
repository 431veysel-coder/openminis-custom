package com.openminis.app.service

import android.content.Context
import android.content.SharedPreferences

/**
 * [2026-12-14] **Eşzamanlılık ayarının kalıcılığı.**
 *
 * ## Neden ayrı dosya
 *
 * `SessionConcurrencyManager.setMaxConcurrent()` yalnız bellekte tutuyordu:
 * uygulama kapanınca ayar **kaybolur**. Kullanıcı 12'ye çıkarır, ertesi gün
 * 6 görür — ve "ayar çalışmıyor" der. Ayarın kalıcı olduğu söyleniyorsa
 * diskte durmalı.
 *
 * ## Üç değer, üç sorumluluk
 *
 * | Yer | Ne tutar | Neden |
 * |---|---|---|
 * | `SharedPreferences` | kullanıcının seçimi | süreç ölürse yaşasın |
 * | `SessionConcurrencyManager.maxConcurrent` | yürürlükteki değer | hızlı okuma |
 * | `TeamRoles.effectiveMaxParallel()` | türetilen dalga tavanı | tek kaynak |
 *
 * `null` = "kullanıcı seçmedi" → varsayılan. `0` gibi bir değer **yazılmaz**:
 * sıfır yuva ekip çalıştıramaz, bu bir ölçüm değil hatadır.
 */
object ConcurrencyPrefs {

    private const val FILE = "concurrency"
    private const val KEY_MAX = "max_concurrent"

    /** Sert üst sınır — `SessionConcurrencyManager.HARD_CEILING` ile aynı olmalı. */
    val CEILING: Int get() = SessionConcurrencyManager.HARD_CEILING
    val FLOOR: Int = 1

    private fun prefs(ctx: Context): SharedPreferences =
        ctx.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Kullanıcının kaydettiği değer; hiç seçmediyse `null`. */
    fun saved(ctx: Context): Int? =
        prefs(ctx).getInt(KEY_MAX, 0).takeIf { it in FLOOR..CEILING }

    /**
     * Uygulama açılışında çağrılır: kaydedilmiş ayarı yürürlüğe koyar.
     *
     * Kayıt yoksa **dokunmaz** — varsayılan (`MAX_CONCURRENT`) kalır.
     * @return yürürlükteki tavan
     */
    fun apply(ctx: Context): Int {
        val v = saved(ctx)
        return if (v != null) SessionConcurrencyManager.setMaxConcurrent(v)
        else SessionConcurrencyManager.maxConcurrent
    }

    /**
     * Kullanıcı seçimi: **hem** kaydeder **hem** yürürlüğe koyar.
     *
     * Sıra önemli: önce yürürlüğe, sonra diske. Diske yazıp yürürlüğe
     * koymamak "kaydettim ama değişmedi" derdi.
     *
     * @return yürürlükteki tavan (kırpılmış olabilir)
     */
    fun set(ctx: Context, n: Int): Int {
        val uygulanan = SessionConcurrencyManager.setMaxConcurrent(n)
        prefs(ctx).edit().putInt(KEY_MAX, uygulanan).apply()
        return uygulanan
    }

    /** Varsayılana döner — kaydı da siler, yoksa sonraki açılış geri yükler. */
    fun reset(ctx: Context): Int {
        prefs(ctx).edit().remove(KEY_MAX).apply()
        return SessionConcurrencyManager.setMaxConcurrent(null)
    }

    /**
     * Seçimin **etkisi** — "artırdım, ne oldu" sorusunun cevabı.
     *
     * @param onceki değişiklikten önceki tavan
     * @param sonraki değişiklikten sonraki tavan
     * @param bekleyen sıradaki tur sayısı
     */
    fun effect(onceki: Int, sonraki: Int, bekleyen: Int): String = when {
        sonraki > onceki -> {
            val yeni = (sonraki - onceki).coerceAtMost(bekleyen)
            if (bekleyen == 0) "tavan $onceki → $sonraki · sırada bekleyen yok"
            else "tavan $onceki → $sonraki · $yeni bekleyen tur hemen başladı" +
                (if (bekleyen > yeni) ", ${bekleyen - yeni} hâlâ sırada" else "")
        }
        sonraki < onceki ->
            "tavan $onceki → $sonraki · çalışanlar kesilmedi, " +
                "yeni tur $sonraki'ye düşene kadar kabul edilmez"
        else -> "tavan değişmedi ($sonraki)"
    }
}
