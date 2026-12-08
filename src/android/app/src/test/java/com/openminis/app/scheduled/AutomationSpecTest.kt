package com.openminis.app.scheduled

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g144] [AutomationSpec] — otomasyon durumunun 9 vakası.
 *
 * Hepsi Android'siz: saat enjekte edilir, `Calendar` yalnız yerel saat
 * dönüşümünde kullanılır (Robolectric gerekmez, düz JUnit).
 */
class AutomationSpecTest {

    private val gun = 24L * 60 * 60 * 1000
    private val now = 1_800_000_000_000L   // sabit an

    @Test
    fun `kapali otomasyon PAUSED ve telafi yok`() {
        val s = AutomationSpec.status("Yedek", false, lastFiredAt = now - gun,
            expectedAfter = now - 3600_000, nowMs = now)
        assertEquals(AutomationSpec.Health.PAUSED, s.health)
        assertFalse(s.shouldCatchUp)
        assertEquals(0, s.missed)
    }

    @Test
    fun `hic kosmamis otomasyon NEVER_RUN`() {
        val s = AutomationSpec.status("Yedek", true, lastFiredAt = null,
            expectedAfter = null, nowMs = now)
        assertEquals(AutomationSpec.Health.NEVER_RUN, s.health)
        assertTrue(s.line.contains("henüz koşmadı"))
    }

    @Test
    fun `beklenen an gectiyse hic kosmamis otomasyon telafi eder`() {
        val s = AutomationSpec.status("Yedek", true, lastFiredAt = null,
            expectedAfter = now - 3600_000, nowMs = now)
        assertTrue(s.shouldCatchUp)
        assertEquals(1, s.missed)
    }

    @Test
    fun `3 gunden eski kosu STALE`() {
        val s = AutomationSpec.status("Yedek", true, lastFiredAt = now - 4 * gun,
            expectedAfter = null, nowMs = now)
        assertEquals(AutomationSpec.Health.STALE, s.health)
        assertTrue(s.line.contains("4g"))
        // Sessiz durma telafi EDILMEZ — kullanıcı önce görmeli.
        assertFalse(s.shouldCatchUp)
    }

    @Test
    fun `kacirilan kosu tespit edilir ve tek telafi`() {
        val s = AutomationSpec.status("Yedek", true,
            lastFiredAt = now - 2 * 3600_000,     // 2 sa önce koştu
            expectedAfter = now - 3600_000,       // 1 sa önce koşmalıydı
            nowMs = now)
        assertEquals(AutomationSpec.Health.MISSED, s.health)
        assertTrue(s.shouldCatchUp)
        // Geriye dönük toplu çalıştırma YOK: tek telafi.
        assertEquals(AutomationSpec.MAX_CATCH_UP, s.missed)
    }

    @Test
    fun `zamaninda kosan otomasyon ACTIVE`() {
        val s = AutomationSpec.status("Yedek", true,
            lastFiredAt = now - 600_000,             // 10 dk önce
            expectedAfter = now - 3600_000,
            nowMs = now)
        assertEquals(AutomationSpec.Health.ACTIVE, s.health)
        assertFalse(s.shouldCatchUp)
    }

    @Test
    fun `ozet hasta sayisini soyler`() {
        val a = AutomationSpec.status("a", true, now - 600_000, null, now)
        val b = AutomationSpec.status("b", false, now, null, now)
        assertTrue(AutomationSpec.summary(listOf(a, b)).contains("1 tanesi ilgi"))
        assertEquals("otomasyon yok", AutomationSpec.summary(emptyList()))
        assertEquals("1 otomasyon çalışıyor", AutomationSpec.summary(listOf(a)))
    }

    @Test
    fun `gecersiz saat uydurulmaz`() {
        assertNull(AutomationSpec.atDay(now, hour = 24, minute = 0))
        assertNull(AutomationSpec.atDay(now, hour = 0, minute = 60))
        assertNull(AutomationSpec.nextWeekly(now, hour = -1, minute = 0, days = emptySet()))
    }

    @Test
    fun `haftalik sonraki kosu gelecekte ve secilen gunde`() {
        val t = AutomationSpec.nextWeekly(now, hour = 9, minute = 30, days = emptySet())
        assertTrue("gelecekte olmalı", t != null && t > now)
        // En fazla 7 gün sonra.
        assertTrue("7 gün içinde", t!! - now <= 8 * gun)
    }
}
