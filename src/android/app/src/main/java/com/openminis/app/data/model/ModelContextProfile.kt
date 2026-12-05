package com.openminis.app.data.model

/**
 * [2026-12-05] **Model başına üç sayı** — bağlam hesabının tek doğru kaynağı.
 *
 * ## Kullanıcının tespit ettiği hata
 *
 * Bağlam göstergesi tek bir sayı biliyordu: pencerenin kendisi. Oysa bir modelde
 * üç ayrı sınır var ve **üçü farklı**:
 *
 * | Sayı | Ne | Neden farklı |
 * |---|---|---|
 * | [windowTokens] | okuma penceresi | istem + cevap **birlikte** buraya sığar |
 * | [maxOutputTokens] | yazma tavanı | modelin tek cevapta üretebildiği en fazla jeton |
 * | [usableInputTokens] | gerçekten gönderilebilen istem | pencere − çıktı rezervi |
 *
 * 128k pencereli, 32k çıktı tavanlı bir modelde 100k jetonluk istem "78% dolu"
 * görünür ama **gönderilemez**: 100k + 32k > 128k. Gösterge "kalan 28k" derken
 * sağlayıcı 400 döner. Bu depoda `ContextTrimPlanner.watermarks` çıktı rezervini
 * zaten düşüyordu; **gösterge düşmüyordu** — iki hesap iki farklı gerçeği
 * anlatıyordu. Tek kaynak burasıdır.
 *
 * ## Neden `null` serbest
 *
 * Bilinmeyen pencere **engellemez**: `usableInputTokens` null olur, gösterge
 * yüzde uydurmaz, karar "bilinmiyor" olur. Ölçüm eksikliğini kullanıcının
 * hatasına çevirmek, bu depoda yasak (bkz. `TeamContextBudget`).
 *
 * ## Kalibrasyon
 *
 * [calibrationRatio] tahminin gerçeğe oranıdır (sağlayıcı sayısı / bizim
 * tahminimiz). 1.0 = kalibre edilmemiş. Ayrı tutulur çünkü **sayı değil,
 * düzeltme**dir: `used × ratio` istemin gerçek büyüklüğüne yaklaşır.
 */
data class ModelContextProfile(
    val windowTokens: Int?,
    val maxOutputTokens: Int?,
    val calibrationRatio: Double = 1.0,
) {
    /**
     * Rezerve edilecek çıktı. Tavan yoksa bile **bir** rezerv vardır: çıktısız
     * istem diye bir şey yok. Varsayılan [DEFAULT_OUTPUT_RESERVE]; modelin
     * tavanı bundan küçükse tavan kullanılır (büyük rezerv istemi boşa daraltır).
     */
    val outputReserve: Int
        get() = (maxOutputTokens ?: DEFAULT_OUTPUT_RESERVE).coerceIn(MIN_OUTPUT_RESERVE, MAX_OUTPUT_RESERVE)

    /** Gönderilebilir istem bütçesi: pencere − rezerv. Pencere yoksa null. */
    val usableInputTokens: Int?
        get() {
            val w = windowTokens?.takeIf { it > 0 } ?: return null
            return (w - outputReserve).coerceAtLeast(0)
        }

    /**
     * Kullanım oranı **gönderilebilir bütçeye** göre. Eski gösterge pencerenin
     * tamamına bölüyordu; fark tam olarak çıktı rezervi kadardır.
     */
    fun percentUsed(usedTokens: Int): Int? {
        val usable = usableInputTokens?.takeIf { it > 0 } ?: return null
        if (usedTokens <= 0) return null
        return Math.round(usedTokens.toDouble() * 100.0 / usable.toDouble()).toInt()
    }

    /** Tahmini gerçek boyuta çevirir. 1.0 dışındaki değerler kalibrasyondur. */
    fun calibrated(estimatedTokens: Int): Int =
        if (calibrationRatio <= 0.0) estimatedTokens
        else Math.round(estimatedTokens * calibrationRatio).toInt()

    fun fits(usedTokens: Int): Boolean? {
        val usable = usableInputTokens ?: return null
        return calibrated(usedTokens) <= usable
    }

    companion object {
        /** Rezerv tabanı: 16 384 — bu deponun sağlayıcı varsayılanıyla aynı. */
        const val DEFAULT_OUTPUT_RESERVE = 16_384

        /** Alt sınır: 512 jetonun altında cevap zaten kesilir; rezerv anlamsızlaşır. */
        const val MIN_OUTPUT_RESERVE = 512

        /** Üst sınır: 64k'dan fazlasını rezerve etmek istemi boşuna daraltır. */
        const val MAX_OUTPUT_RESERVE = 65_536

        /**
         * Model + sağlayıcı + kullanıcı tavanından profili kurar.
         *
         * Sıra **tek yönlü**: kullanıcının grup tavanı modelin penceresini
         * BÜYÜTEMEZ (yukarı yuvarlamak, olmayan bir pencereyi vaat etmek olur);
         * yalnız küçültebilir. Çıktı tavanı için de aynı: sağlayıcı varsayılanı
         * modelin kendi tavanı varsa onu ezmez.
         */
        fun resolve(
            modelWindow: Int?,
            modelMaxOutput: Int?,
            providerDefaultOutput: Int?,
            userGroupCap: Int? = null,
            calibrationRatio: Double = 1.0,
        ): ModelContextProfile {
            val native = modelWindow?.takeIf { it > 0 }
            val cap = userGroupCap?.takeIf { it > 0 }
            val window = when {
                native == null -> cap
                cap == null -> native
                else -> minOf(native, cap)
            }
            val output = modelMaxOutput?.takeIf { it > 0 }
                ?: providerDefaultOutput?.takeIf { it > 0 }
            return ModelContextProfile(
                windowTokens = window,
                maxOutputTokens = output,
                calibrationRatio = if (calibrationRatio > 0.0) calibrationRatio else 1.0,
            )
        }
    }
}
