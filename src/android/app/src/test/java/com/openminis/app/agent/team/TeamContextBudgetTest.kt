package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [EYS · §6.4-6.6] Bağlam bütçesi testleri.
 *
 * Sınanan üç iddia:
 *  1. **Bilinmeyen kapasite engellemez** — ölçülemeyen sayı yüzünden iş durdurmak,
 *     ölçüm hatasını kullanıcının hatasına çevirir.
 *  2. **Rezerv ayrı korunur** — %80 dolu istem "yüzdeye göre rahat" görünse de
 *     cevaba yer bırakmıyorsa kesik olur.
 *  3. **Eşikler §6.6 tablosuyla birebir** (%60/75/85/95).
 */
class TeamContextBudgetTest {

    @Test
    fun `esikler belgeyle ayni`() {
        val b = TeamContextBudget(capacity = 100_000, replyReserve = 0, safetyMargin = 0)
        assertEquals(TeamContextBudget.Level.NORMAL, b.evaluate(59_000).level)
        assertEquals(TeamContextBudget.Level.WATCH, b.evaluate(60_000).level)
        assertEquals(TeamContextBudget.Level.TRIM, b.evaluate(75_000).level)
        assertEquals(TeamContextBudget.Level.SUMMARIZE, b.evaluate(85_000).level)
        assertEquals(TeamContextBudget.Level.CRITICAL, b.evaluate(95_000).level)
    }

    @Test
    fun `bilinmeyen kapasite engellemez ve yuzde uydurmaz`() {
        val b = TeamContextBudget(capacity = null)
        val usage = b.evaluate(999_999)
        assertEquals(TeamContextBudget.Level.UNKNOWN, usage.level)
        assertNull(usage.ratio)
        assertTrue(b.fits(999_999))
        assertEquals(0, b.overflowBy(999_999))
    }

    @Test
    fun `rezerv ve pay kullanilabilir alandan dusulur`() {
        val b = TeamContextBudget(capacity = 128_000, replyReserve = 12_000, safetyMargin = 4_000)
        assertEquals(112_000, b.usable)
        assertTrue(b.fits(112_000))
        assertFalse(b.fits(112_001))
        assertEquals(1, b.overflowBy(112_001))
    }

    @Test
    fun `yuzde rahat ama cevaba yer yok`() {
        // 16 000 pencere, 12 000 rezerv: %80 dolu istem "TRIM" görünür ama
        // cevaba 2 000 kalır — istem sığmaz.
        val b = TeamContextBudget(capacity = 16_000, replyReserve = 12_000, safetyMargin = 0)
        val usage = b.evaluate(12_800)
        assertEquals(TeamContextBudget.Level.TRIM, usage.level)
        assertFalse(b.fits(12_800))
    }

    @Test
    fun `kucuk modelde rezerv pencereyi yutmaz`() {
        val b = TeamContextBudget.of(capacity = 8_000, maxOutputTokens = 128)
        assertEquals(512, b.replyReserve)
        assertEquals(TeamContextBudget.DEFAULT_SAFETY_MARGIN, b.safetyMargin)
    }

    @Test
    fun `cikti siniri bilinmiyorsa varsayilan rezerv`() {
        assertEquals(TeamContextBudget.DEFAULT_REPLY_RESERVE, TeamContextBudget.of(32_000).replyReserve)
        val huge = TeamContextBudget.of(2_000_000, maxOutputTokens = 200_000)
        assertEquals(16_000, huge.replyReserve)
    }

    @Test
    fun `kaynak etiketi tahmini olcumden ayirir`() {
        val b = TeamContextBudget(100_000)
        assertEquals(
            TeamContextBudget.Source.REPORTED,
            b.evaluate(1_000, TeamContextBudget.Source.REPORTED).source,
        )
        assertEquals(
            TeamContextBudget.Source.ESTIMATED,
            b.evaluate(1_000).source,
        )
    }

    @Test
    fun `sifir veya negatif kapasite bilinmiyor sayilir`() {
        assertEquals(TeamContextBudget.Level.UNKNOWN, TeamContextBudget(0).evaluate(10).level)
        assertEquals(TeamContextBudget.Level.UNKNOWN, TeamContextBudget(-5).evaluate(10).level)
    }

    @Test
    fun `usability asla negatif degil`() {
        assertEquals(0, TeamContextBudget(capacity = 1_000, replyReserve = 4_000).usable)
    }

    @Test
    fun `token tahmini metinle artar ve bos metinde sifir`() {
        assertEquals(0, TeamContextBudget.estimateTokens(""))
        val short = TeamContextBudget.estimateTokens("merhaba dünya")
        val long = TeamContextBudget.estimateTokens("merhaba dünya ".repeat(50))
        assertTrue(long > short)
    }

    @Test
    fun `kullanilan orani kapasiteye gore`() {
        val usage = TeamContextBudget(100_000).evaluate(25_000)
        assertEquals(0.25, usage.ratio!!, 0.0001)
    }
}
