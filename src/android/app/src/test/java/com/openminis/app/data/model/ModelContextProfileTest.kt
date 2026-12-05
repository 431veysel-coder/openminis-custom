package com.openminis.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Üç sayı ayrımı — 10 vaka.
 *
 * Kullanıcının tespiti: "okuma boyutu farklı, yazma boyutu farklı". Bu testler
 * o farkı sabitler; hepsi tek bir cümleyi kanıtlar:
 * **gösterge, pencerenin tamamına değil gönderilebilir bütçeye bölmelidir.**
 */
class ModelContextProfileTest {

    @Test
    fun `cikti rezervi dusulur — eski gosterge fazla iyimserdi`() {
        // 128k pencere, 32k çıktı → 96k istem bütçesi.
        val p = ModelContextProfile(windowTokens = 128_000, maxOutputTokens = 32_768)
        assertEquals(96_000, p.usableInputTokens)

        // 100k jeton: pencerenin %78'i ama BÜTÇENİN %104'ü → sığmaz.
        val oldPercent = Math.round(100_000 * 100.0 / 128_000).toInt()
        assertEquals(78, oldPercent)
        assertEquals(104, p.percentUsed(100_000))
        assertFalse(p.fits(100_000)!!)
    }

    @Test
    fun `varsayilan rezerv model tavani yokken de uygulanir`() {
        val p = ModelContextProfile(windowTokens = 200_000, maxOutputTokens = null)
        assertEquals(ModelContextProfile.DEFAULT_OUTPUT_RESERVE, p.outputReserve)
        assertEquals(200_000 - ModelContextProfile.DEFAULT_OUTPUT_RESERVE, p.usableInputTokens)
    }

    @Test
    fun `kucuk cikti tavani buyuk rezerve cevrilmez`() {
        val p = ModelContextProfile(windowTokens = 128_000, maxOutputTokens = 1024)
        assertEquals(1024, p.outputReserve)
    }

    @Test
    fun `rezerv alt ve ust sinira sikisir`() {
        val tiny = ModelContextProfile(windowTokens = 32_000, maxOutputTokens = 16)
        assertEquals(ModelContextProfile.MIN_OUTPUT_RESERVE, tiny.outputReserve)

        val huge = ModelContextProfile(windowTokens = 1_000_000, maxOutputTokens = 500_000)
        assertEquals(ModelContextProfile.MAX_OUTPUT_RESERVE, huge.outputReserve)
    }

    @Test
    fun `bilinmeyen pencere yuzde uydurmaz`() {
        val p = ModelContextProfile(windowTokens = null, maxOutputTokens = 8_000)
        assertNull(p.usableInputTokens)
        assertNull(p.percentUsed(50_000))
        assertNull(p.fits(50_000))
    }

    @Test
    fun `sifir kullanim yuzde degildir`() {
        val p = ModelContextProfile(windowTokens = 128_000, maxOutputTokens = 16_384)
        assertNull(p.percentUsed(0))
    }

    @Test
    fun `kullanici tavani pencereyi buyutemez`() {
        val capped = ModelContextProfile.resolve(
            modelWindow = 128_000, modelMaxOutput = 16_384,
            providerDefaultOutput = 16_384, userGroupCap = 64_000,
        )
        assertEquals(64_000, capped.windowTokens)

        // Tavan modelin penceresinden büyükse "pratikte sınırsız" demektir,
        // olmayan pencereyi vaat etmek değil.
        val loose = ModelContextProfile.resolve(
            modelWindow = 128_000, modelMaxOutput = 16_384,
            providerDefaultOutput = 16_384, userGroupCap = 400_000,
        )
        assertEquals(128_000, loose.windowTokens)
    }

    @Test
    fun `cikti tavani modelindir saglayici varsayilani onu ezmez`() {
        val p = ModelContextProfile.resolve(
            modelWindow = 200_000, modelMaxOutput = 64_000,
            providerDefaultOutput = 8_192,
        )
        assertEquals(64_000, p.maxOutputTokens)

        val fallback = ModelContextProfile.resolve(
            modelWindow = 200_000, modelMaxOutput = null,
            providerDefaultOutput = 8_192,
        )
        assertEquals(8_192, fallback.maxOutputTokens)
    }

    @Test
    fun `kalibrasyon orani 1_0 altinda da kullanilir`() {
        val p = ModelContextProfile(windowTokens = 100_000, maxOutputTokens = 10_000, calibrationRatio = 0.5)
        // 90k bütçe, tahmin 40k × 0.5 = 20k → sığar.
        assertEquals(20_000, p.calibrated(40_000))
        assertTrue(p.fits(40_000)!!)
    }

    @Test
    fun `ters kalibrasyon sifir veya negatifse tahmin degismez`() {
        val p = ModelContextProfile(windowTokens = 100_000, maxOutputTokens = 10_000, calibrationRatio = 0.0)
        assertEquals(40_000, p.calibrated(40_000))
    }
}
