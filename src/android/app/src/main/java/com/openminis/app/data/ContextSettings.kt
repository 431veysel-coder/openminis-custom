package com.openminis.app.data

import android.content.Context

/**
 * [2026-12-06 · g30] **Bağlam eşikleri artık ayarlanabilir** — tek okuma noktası.
 *
 * ## Ölçülen arıza
 *
 * `ContextThresholds` beş ayrı tablo tutuyordu (metre %70/%80, devir %70/%90,
 * ekip %60/%75/%85). Hepsi `const val` — kullanıcı **hiçbirini değiştiremiyordu**.
 * Cihaz 128k pencereli modelde %90 budama çok geç, 8k modelde çok erken.
 *
 * ## Çözüm: sabit **varsayılan**, ayar **üstte**
 *
 * `const val` silinmedi (derleme zamanı kullanımları var). Üstüne [ContextSettings]
 * eklendi: kullanıcı değeri varsa o, yoksa varsayılan. Sıra tek yönlü:
 * ayar → sabit. Ters yön yok, yoksa iki kaynak yeniden doğar.
 *
 * ## Üç kural
 *
 * 1. **Sıra zorunlu**: uyarı < kritik < budama. Ters giriş reddedilir — yoksa
 *    "kritik" hiç görünmez ve kullanıcı neden uyarı almadığını anlamaz.
 * 2. **Cevap rezervi ayrı**: yüzde rahat olsa da cevaba yer yoksa budama gerekir
 *    (128k/32k modelde ölçülmüş hata).
 * 3. **Bozuk ayar sessizce yutulmaz**: geçersiz giriş `null` döner, çağıran
 *    varsayılana düşer ve ekran nedeni yazar.
 */
object ContextSettings {

    private const val PREFS = "context_settings"

    /** Kullanıcının girebileceği eşikler (yüzde olarak 0–100). */
    data class Values(
        val warn: Int = (ContextThresholds.METER_WARNING * 100).toInt(),
        val critical: Int = (ContextThresholds.METER_CRITICAL * 100).toInt(),
        val trim: Int = (ContextThresholds.TRIM_TRIGGER * 100).toInt(),
        /** Cevap için ayrılan rezerv (jeton). 0 = yok. */
        val reserveTokens: Int = 0,
    ) {
        fun warnF(): Double = warn / 100.0
        fun criticalF(): Double = critical / 100.0
        fun trimF(): Double = trim / 100.0
    }

    fun load(c: Context): Values {
        val p = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val d = Values()
        return Values(
            warn = p.getInt("warn", d.warn),
            critical = p.getInt("critical", d.critical),
            trim = p.getInt("trim", d.trim),
            reserveTokens = p.getInt("reserve", d.reserveTokens),
        )
    }

    fun save(c: Context, v: Values) {
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt("warn", v.warn).putInt("critical", v.critical)
            .putInt("trim", v.trim).putInt("reserve", v.reserveTokens)
            .apply()
    }

    fun reset(c: Context) {
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
    }

    /**
     * Girişi doğrula.
     *
     * @return hata metni ya da `null` (geçerli)
     */
    fun validate(v: Values): String? = when {
        v.warn < 10 || v.warn > 95 -> "uyarı eşiği %10–95 arasında olmalı"
        v.critical < 20 || v.critical > 98 -> "kritik eşik %20–98 arasında olmalı"
        v.trim < 30 || v.trim > 99 -> "budama eşiği %30–99 arasında olmalı"
        v.critical <= v.warn -> "kritik, uyarıdan büyük olmalı (%${v.critical} ≤ %${v.warn})"
        v.trim <= v.critical -> "budama, kritikten büyük olmalı (%${v.trim} ≤ %${v.critical})"
        v.reserveTokens < 0 -> "rezerv negatif olamaz"
        v.reserveTokens > 200_000 -> "rezerv 200 000 jetonu aşamaz"
        else -> null
    }

    /**
     * Budama **gerçekten** gerekli mi?
     *
     * Yüzde tek başına yetmez: 128k pencerede %85 dolu ama cevaba 4k kalıyorsa
     * budama gerekir. Bu, [ModelContextProfile] ile ölçülmüş hatanın aynısı.
     */
    fun needsTrim(usedTokens: Int, windowTokens: Int, reserve: Int, v: Values): Boolean {
        if (windowTokens <= 0) return false
        val usable = (windowTokens - reserve).coerceAtLeast(1)
        val frac = usedTokens.toDouble() / usable
        return frac >= v.trimF() || (windowTokens - usedTokens) < reserve
    }
}
