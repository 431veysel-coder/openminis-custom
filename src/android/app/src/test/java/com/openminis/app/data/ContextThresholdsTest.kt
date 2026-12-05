package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05 · g35] Eşikler tek kaynak — 8 vaka (10 doğrulama).
 *
 * Bu test **sayıyı değil ilişkiyi** kilitler: sıralama bozulursa (ör. devir
 * önerisi ıskartadan sonra gelirse) kullanıcı "önce kaybet sonra yedekle"
 * durumuna düşer.
 */
class ContextThresholdsTest {

    @Test
    fun `gosterge bantlari artan`() {
        assertTrue(ContextThresholds.METER_WARNING < ContextThresholds.METER_CRITICAL)
    }

    @Test
    fun `devir onerisi uyari bandiyla ayni`() {
        // Bilinçli: kullanıcı sarıyı gördüğü an devri de görsün.
        assertEquals(ContextThresholds.METER_WARNING, ContextThresholds.HANDOFF_SUGGEST)
    }

    @Test
    fun `iskartaci devirden sonra`() {
        assertTrue(ContextThresholds.TRIM_TRIGGER > ContextThresholds.HANDOFF_SUGGEST)
    }

    @Test
    fun `baskan dosyasi gostergeyle ayni dili konusur`() {
        assertEquals(ContextThresholds.METER_WARNING, ContextThresholds.DOSSIER_COMPACT)
        assertEquals(ContextThresholds.TRIM_TRIGGER, ContextThresholds.DOSSIER_HANDOFF)
    }

    @Test
    fun `sarmalama iskartadan once`() {
        // Zaman bütçesi: "yaz" talimatı, geçmiş budanmadan verilmeli.
        assertTrue(ContextThresholds.WRAPUP < ContextThresholds.TRIM_TRIGGER)
    }

    @Test
    fun `uye kademeleri artan ve tek kaynakta`() {
        val l = listOf(
            ContextThresholds.MEMBER_NOTICE,
            ContextThresholds.MEMBER_TIGHT,
            ContextThresholds.MEMBER_RESERVE_CHECK,
            ContextThresholds.MEMBER_PRESSURE,
        )
        assertEquals(l.sorted(), l)
        assertEquals(4, l.distinct().size)
    }

    @Test
    fun `esik dahil`() {
        // Tam eşikte davranış tek: `>=`. `>` kullanılsaydı iki dosya iki cevap verirdi.
        assertTrue(ContextThresholds.atLeast(0.70, 0.70))
        assertFalse(ContextThresholds.atLeast(0.6999, 0.70))
    }

    @Test
    fun `yuzde yuvarlamasi tek`() {
        assertEquals(70, ContextThresholds.percent(0.70))
        // 0.949 → %95 (yuvarlama yukarı); 0.944 → %94. Tek yerden.
        assertEquals(95, ContextThresholds.percent(0.949))
        assertEquals(94, ContextThresholds.percent(0.944))
    }
}
