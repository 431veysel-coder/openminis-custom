package com.openminis.app.agent

/**
 * [2026-12-14] **Bağlam göstergesi — her yüzeyde aynı dil.**
 *
 * ## Kullanıcının isteği
 *
 * *"Sohbetin bağlam boyutu, modelin ne kadarını hafızasına aldı canlı olarak
 * görebilmemiz; 'mini düşünüyor' yazısının hemen yanında yüzdelik işareti ile
 * görülmesi. %100 olunca model cevap veriyor; buranın takipli, korunaklı,
 * bekçili olması."*
 *
 * ## Neden ayrı dosya
 *
 * `ContextMeterChip` **sohbette** var (ölçüldü). Eksik olan diğer yüzeyler:
 * alt ajan şeridi, ekip kartı, çalışan ekipler ekranı. Her birine ayrı yüzde
 * hesabı yazmak — yuvarlama farkı, eşik farkı, "neden burada %72, orada %71"
 * sorusu demek. Burada **tek hesap**, yüzeyler yalnız okur.
 *
 * ## Bekçi tarafı
 *
 * %100 bir **durak** değil, bir **kural**: model o noktada artık cevap
 * üretemez. Bu yüzden gösterge yalnız bilgi vermez; `advice()` ne yapılacağını
 * söyler (devir / sıkıştır / yeni pencere). Kullanıcı "neden durdu" diye
 * sormak zorunda kalmamalı.
 *
 * ## Ölçümle uyum
 *
 * Eşikler `ContextThresholds`'tan gelir (sarı %70, kırmızı %80, sıkıştırma
 * %90). İkinci bir eşik seti **yok** — uydurma yasak.
 */
object ContextGauge {

    /** Göstergenin tüm yüzeylerde paylaştığı tek hesap. */
    data class Reading(
        /** Kullanılan jeton (girdi + üretilen). */
        val usedTokens: Int,
        /** Modelin bağlam penceresi. */
        val windowTokens: Int,
    ) {
        /** Pencere bilinmiyorsa `null` — sıfır yazmak "%0" der, yanlış. */
        val fraction: Double? get() = if (windowTokens > 0) usedTokens.toDouble() / windowTokens else null

        /** Ekranda `%72` için; bilinmiyorsa `null`. */
        val percent: Int? get() = fraction?.let { com.openminis.app.data.ContextThresholds.percent(it) }

        /** Tek satır: `%72 · 144k/200k`. Bilinmiyorsa "ölçülmedi". */
        fun label(): String {
            val p = percent ?: return "bağlam ölçülmedi"
            return "%$p · ${kisa(usedTokens)}/${kisa(windowTokens)}"
        }

        /** Kısa sayı: 144000 → "144k". */
        fun kisa(n: Int): String =
            if (n >= 1_000_000) "%.1fM".format(n / 1_000_000.0)
            else if (n >= 1_000) "${n / 1_000}k"
            else "$n"

        /** Bant — renk ve sözcük tek yerden. */
        val band: Band
            get() {
                val f = fraction ?: return Band.UNKNOWN
                val t = com.openminis.app.data.ContextThresholds
                return when {
                    f >= t.TRIM_TRIGGER -> Band.CRITICAL
                    f >= t.METER_CRITICAL -> Band.TIGHT
                    f >= t.METER_WARNING -> Band.WARNING
                    else -> Band.NORMAL
                }
            }

        /**
         * Ne yapılmalı — "neden durdu" sorusunun cevabı, kullanıcı sormadan.
         */
        fun advice(): String = when (band) {
            Band.NORMAL -> "yer var"
            Band.WARNING -> "yer azalıyor — uzun iş için yeni pencere düşün"
            Band.TIGHT -> "sıkıştırma yakın — eski turlar budanacak"
            Band.CRITICAL -> "sınırda: model artık cevap üretemez; devir ya da yeni pencere"
            Band.UNKNOWN -> "pencere boyu bilinmiyor — model verisinden okunmalı"
        }
    }

    enum class Band(val label: String) {
        NORMAL("normal"),
        WARNING("uyarı"),
        TIGHT("dar"),
        CRITICAL("kritik"),
        UNKNOWN("bilinmiyor"),
    }

    /**
     * Bir işin okuma + üretim toplamı.
     *
     * `usedTokens` **tahmin değil**: kullanım raporundan gelir. Bilinmiyorsa
     * çağıran `Reading(0, window)` **vermemeli** — bunun yerine `null` döndürüp
     * "ölçülmedi" göstermeli. Bu yüzden yardımcı `of` fonksiyonu `null` kabul eder.
     */
    fun of(inputTokens: Int?, outputTokens: Int?, windowTokens: Int?): Reading? {
        if (inputTokens == null && outputTokens == null) return null
        if (windowTokens == null || windowTokens <= 0) return null
        return Reading((inputTokens ?: 0) + (outputTokens ?: 0), windowTokens)
    }

    /**
     * Bir ekip kartı için: üyelerin **en dolu** bağlamı.
     *
     * Neden en dolu: ekipte biri %95'teyse ekip durur; ortalama %40 bunu
     * gizler. Karar mercii en kötü durumdur.
     */
    fun worst(readings: List<Reading>): Reading? =
        readings.maxByOrNull { it.fraction ?: 0.0 }

    /** Bir satırda tüm yüzey için: "bağlam %72 · 144k/200k (uyarı)". */
    fun line(r: Reading?): String =
        if (r == null) "bağlam ölçülmedi" else "${r.label()} (${r.band.label})"
}
