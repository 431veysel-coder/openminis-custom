package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Zaman çizelgesi ve bitiş tetiklemesi — uygulama geneli.**
 *
 * Kullanıcının isteği: verilen süre, geçen süre, alınan ek süre, görev bitti mi,
 * hangi model/rol görünmeli; görev bitince **tetikleme** olmalı, rapor liderin
 * önüne düşmeli, lider gerekçesiyle geri gönderebilmeli.
 *
 * Korunan sözleşmeler:
 * 1. Bütçe bilinmiyorsa oran `null` — sıfır yazmak "hemen bitti" der.
 * 2. "Bitti" + kanıt yok → lider onayı bekler (sessiz kabul yok).
 * 3. Red gerekçesiz olamaz — gerekçesiz "tekrar yap" turu boşa atar.
 */
class TaskTimelineTest {

    private fun snap(
        budgetMs: Long = 600_000,
        extendedMs: Long = 0,
        elapsedMs: Long = 0,
        finished: Boolean = false,
        failed: Boolean = false,
    ) = TaskTimeline.Snapshot(
        budgetMs = budgetMs,
        extendedMs = extendedMs,
        elapsedMs = elapsedMs,
        owner = "Araştırmacı",
        modelId = "deepseek-v4.1-flash",
        role = "researcher",
        finished = finished,
        failed = failed,
    )

    @Test
    fun `clock renders mm ss and h mm ss`() {
        assertEquals("0:00", TaskTimeline.clock(0))
        assertEquals("1:05", TaskTimeline.clock(65_000))
        assertEquals("1:00:00", TaskTimeline.clock(3_600_000))
    }

    @Test
    fun `outlook walks from on track to over`() {
        assertEquals(TaskTimeline.Outlook.ON_TRACK, snap(elapsedMs = 60_000).outlook)
        assertEquals(TaskTimeline.Outlook.RISKY, snap(elapsedMs = 450_000).outlook)
        assertEquals(TaskTimeline.Outlook.TIGHT, snap(elapsedMs = 550_000).outlook)
        assertEquals(TaskTimeline.Outlook.OVER, snap(elapsedMs = 700_000).outlook)
    }

    @Test
    fun `a finished job is DONE whatever the clock says`() {
        assertEquals(TaskTimeline.Outlook.DONE, snap(elapsedMs = 999_000, finished = true).outlook)
        assertEquals(TaskTimeline.Outlook.FAILED, snap(finished = true, failed = true).outlook)
    }

    @Test
    fun `unknown budget yields no fraction instead of zero`() {
        assertNull(snap(budgetMs = 0).fraction)
        assertEquals(TaskTimeline.Outlook.UNKNOWN, snap(budgetMs = 0).outlook)
        assertFalse(snap(budgetMs = 0).exhausted)
    }

    @Test
    fun `extension is visible in the total and in the line`() {
        val s = TaskTimeline.extended(snap(), 5)
        assertEquals(300_000, s.extendedMs)
        assertEquals(900_000, s.totalMs)
        assertTrue("ek süre satırda görünmeli", s.line().contains("+5:00 ek"))
    }

    @Test
    fun `overrun is reported not hidden`() {
        val s = snap(elapsedMs = 720_000)
        assertEquals(120_000, s.overMs)
        assertTrue(s.line().contains("aştı"))
    }

    @Test
    fun `line names the owner the role and the model`() {
        val l = snap(elapsedMs = 30_000).line()
        assertTrue(l.contains("Araştırmacı"))
        assertTrue(l.contains("researcher"))
        assertTrue(l.contains("deepseek-v4.1-flash"))
    }

    @Test
    fun `no completion signal before the job finishes`() {
        assertNull(TaskTimeline.completionSignal(snap(), hasEvidence = true, deliverable = "x"))
    }

    @Test
    fun `finished with evidence signals the leader with the deliverable`() {
        val s = TaskTimeline.completionSignal(
            snap(finished = true), hasEvidence = true, deliverable = "rapor.md",
        )
        assertNotNull(s)
        assertEquals("rapor.md", s!!.deliverable)
    }

    @Test
    fun `finished without evidence is flagged for leader approval, not accepted`() {
        val s = TaskTimeline.completionSignal(
            snap(finished = true), hasEvidence = false, deliverable = null,
        )
        assertNotNull(s)
        assertEquals("", s!!.deliverable)
        assertTrue(s.message.contains("kanıt yok"))
    }

    @Test
    fun `a failed job still notifies the leader`() {
        val s = TaskTimeline.completionSignal(
            snap(finished = true, failed = true), hasEvidence = false, deliverable = null,
        )
        assertTrue(s!!.message.contains("başarısız"))
    }

    @Test
    fun `rework cannot be sent back without a reason`() {
        assertNotNull(TaskTimeline.validateRework(accepted = false, reason = "", target = "A"))
        assertNull(TaskTimeline.validateRework(accepted = false, reason = "şu satır hatalı", target = "A"))
    }

    @Test
    fun `rework must name a target member`() {
        assertNotNull(TaskTimeline.validateRework(accepted = true, reason = "", target = ""))
    }

    @Test
    fun `an accepted result needs no reason`() {
        assertNull(TaskTimeline.validateRework(accepted = true, reason = "", target = "A"))
    }
}
