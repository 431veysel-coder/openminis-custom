package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g76 · 2026-12-06] Üye sağlığı — 10 vaka.
 *
 * Üç arıza üç eylem: SESSİZ → model değiştir · BOZUK → biçim düzelt ·
 * YAVAŞ → sırala. Bozuk biçimde model değiştirmek sorunu **gizler**; test bunu
 * kilitliyor.
 */
class MemberHealthTest {

    private val fallbacks = listOf("prov-a" to "model-b", "prov-b" to "model-c")

    @Test
    fun `saglikli uye`() {
        val d = MemberHealth.diagnose(MemberHealth.Signal("Ayşe", answered = true, latencyMs = 5_000))
        assertEquals(MemberHealth.Condition.HEALTHY, d.condition)
        assertNull(d.action)
    }

    @Test
    fun `tek tur cevapsiz hemen model degistirmez degistirilecek model varsa onerir`() {
        val d = MemberHealth.diagnose(
            MemberHealth.Signal("Ayşe", answered = false, absentStreak = 1, modelId = "model-a"),
            fallbacks,
        )
        assertEquals(MemberHealth.Condition.SILENT, d.condition)
        val a = d.action as MemberHealth.Action.SwitchModel
        assertEquals("model-b", a.toModelId)
        assertEquals("prov-a", a.toProviderId)
    }

    @Test
    fun `ayni modeli tekrar onermez`() {
        val d = MemberHealth.diagnose(
            MemberHealth.Signal("Ayşe", answered = false, absentStreak = 1, modelId = "model-b"),
            listOf("prov-a" to "model-b", "prov-b" to "model-c"),
        )
        assertEquals("model-c", (d.action as MemberHealth.Action.SwitchModel).toModelId)
    }

    @Test
    fun `ust uste iki tur cevapsiz olu`() {
        val d = MemberHealth.diagnose(
            MemberHealth.Signal("Ali", answered = false, absentStreak = MemberHealth.DEAD_STREAK),
        )
        assertTrue(d.reason.contains("üst üste 2 tur"))
        // Değiştirilecek model bilinmese bile eylem var: kullanıcı seçmeli.
        val a = d.action as MemberHealth.Action.SwitchModel
        assertNull(a.toModelId)
    }

    @Test
    fun `bozuk bicim model degistirmez bicim duzeltir`() {
        val d = MemberHealth.diagnose(
            MemberHealth.Signal("Mehmet", answered = true, unparseable = true, modelId = "model-a"),
            fallbacks,
        )
        assertEquals(MemberHealth.Condition.MALFORMED, d.condition)
        assertEquals(MemberHealth.Action.FixFormat, d.action)
    }

    @Test
    fun `yavas uye siralanir model degismez`() {
        val d = MemberHealth.diagnose(
            MemberHealth.Signal("Zeynep", answered = true, latencyMs = 75_000),
        )
        assertEquals(MemberHealth.Condition.SLOW, d.condition)
        assertEquals(MemberHealth.Action.Reorder, d.action)
        assertTrue("sayı görünmeli", d.reason.contains("75"))
    }

    @Test
    fun `sessiz bozuktan once gelir`() {
        val list = MemberHealth.triage(
            listOf(
                MemberHealth.Signal("bozuk", answered = true, unparseable = true),
                MemberHealth.Signal("sessiz", answered = false, absentStreak = 2),
                MemberHealth.Signal("yavas", answered = true, latencyMs = 90_000),
                MemberHealth.Signal("iyi", answered = true, latencyMs = 1_000),
            ),
        )
        assertEquals(listOf("sessiz", "bozuk", "yavas"), list.map { it.member })
    }

    @Test
    fun `cogunluk dusunce kosu durur ve nedeni yazilir`() {
        val (abort, why) = MemberHealth.shouldAbort(
            listOf(
                MemberHealth.Signal("a", answered = false, absentStreak = 2),
                MemberHealth.Signal("b", answered = false, absentStreak = 2),
                MemberHealth.Signal("c", answered = true, latencyMs = 100),
            ),
        )
        assertTrue(abort)
        assertTrue("sağlıklı sayı görünmeli: $why", why.contains("1/3"))
    }

    @Test
    fun `cogunluk varsa kosu surer`() {
        val (abort, _) = MemberHealth.shouldAbort(
            listOf(
                MemberHealth.Signal("a", answered = true, latencyMs = 100),
                MemberHealth.Signal("b", answered = true, latencyMs = 200),
                MemberHealth.Signal("c", answered = false, absentStreak = 2),
            ),
        )
        assertFalse(abort)
    }

    @Test
    fun `bos ekip durdurmaz`() {
        assertEquals(false to "", MemberHealth.shouldAbort(emptyList()))
    }
}
