package com.openminis.app.agent.team

import com.openminis.app.agent.jobs.AgentJob
import com.openminis.app.agent.jobs.AgentJobOrigin
import com.openminis.app.agent.jobs.AgentJobState
import com.openminis.app.agent.jobs.AgentJobTarget
import com.openminis.app.agent.jobs.AgentJobThen
import com.openminis.app.agent.jobs.AgentJobTrigger
import com.openminis.app.agent.jobs.JobModelLabel
import com.openminis.app.power.ResourceLimits
import com.openminis.app.power.ResourceProfile
import com.openminis.app.power.ResourceSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Sıra, çalışan ekipler ve model etiketi.**
 *
 * Kullanıcının isteği: *"istediğimiz zaman ekibi devreye sokabilmek,
 * durdurabilmek, sıraya alabilmek; çalışan ekiplerin RAM/üye sayısını görmek;
 * hangi üye hangi modeli kullandı görebilmek."*
 *
 * Korunan sözleşmeler:
 * 1. **Durdur sıradakini başlatmaz** — yoksa "durdur" hiçbir şey ifade etmez.
 * 2. Döngüdeki ekip **başlamaz**, gerekçesiyle reddedilir.
 * 3. Bellek **ölçülemezse** tahmin `null` ve etiket "ölçülmedi" (uydurma yok).
 * 4. Model bilinmiyorsa "bilinmiyor" — sağlayıcı adı uydurulmaz.
 */
class TeamOrderRunningTest {

    private fun slot(
        id: String = "a",
        intent: TeamOrder.Intent = TeamOrder.Intent.IDLE,
        waits: List<String> = emptyList(),
        pending: Int = 2,
    ) = TeamOrder.Slot(teamId = id, name = id, intent = intent, waitsFor = waits, pending = pending)

    // ── B10 · sıra ─────────────────────────────────────────────────────────

    @Test
    fun `a team with no work cannot start`() {
        val o = TeamOrder.start(slot(pending = 0), listOf(slot(pending = 0)))
        assertFalse(o.ok)
        assertTrue(o.refused.contains("iş yok"))
    }

    @Test
    fun `a team waiting on an unfinished team is queued with the reason`() {
        val all = listOf(slot("a"), slot("b", waits = listOf("a")))
        val o = TeamOrder.start(all[1], all)
        assertEquals(TeamOrder.Intent.QUEUED, o.intent)
        assertTrue(o.refused.contains("a"))
    }

    @Test
    fun `a team whose dependency finished starts`() {
        val all = listOf(slot("a", intent = TeamOrder.Intent.DONE), slot("b", waits = listOf("a")))
        assertTrue(TeamOrder.start(all[1], all).ok)
    }

    @Test
    fun `a team in a cycle never starts and says why`() {
        val all = listOf(slot("a", waits = listOf("b")), slot("b", waits = listOf("a")))
        val o = TeamOrder.start(all[0], all, cycles = listOf(listOf("a", "b", "a")))
        assertFalse(o.ok)
        assertTrue(o.refused.contains("döngü"))
    }

    @Test
    fun `stop does not silently start the next team`() {
        // Kullanıcının "durdur"u başka bir şeyin başlaması demek olmamalı.
        val o = TeamOrder.stop(slot(intent = TeamOrder.Intent.RUNNING))
        assertEquals(TeamOrder.Intent.STOPPED, o.intent)
        assertTrue(o.ok)
    }

    @Test
    fun `stopping an idle team is refused`() {
        assertFalse(TeamOrder.stop(slot()).ok)
    }

    @Test
    fun `admit never exceeds the capacity`() {
        val all = (1..5).map { slot("t$it", intent = TeamOrder.Intent.QUEUED) }
        assertEquals(2, TeamOrder.admit(all, capacity = 2).size)
    }

    @Test
    fun `admit counts already running teams against the capacity`() {
        val all = listOf(slot("a", intent = TeamOrder.Intent.RUNNING)) +
            (1..3).map { slot("q$it", intent = TeamOrder.Intent.QUEUED) }
        assertEquals(1, TeamOrder.admit(all, capacity = 2).size)
    }

    @Test
    fun `summary counts every intent`() {
        val s = TeamOrder.summary(
            listOf(
                slot("a", intent = TeamOrder.Intent.RUNNING),
                slot("b", intent = TeamOrder.Intent.QUEUED),
                slot("c", intent = TeamOrder.Intent.QUEUED),
            ),
        )
        assertTrue(s.contains("1 çalışıyor"))
        assertTrue(s.contains("2 sırada"))
    }

    // ── B9 · çalışan ekipler ───────────────────────────────────────────────

    private fun limits() = ResourceLimits(
        profile = ResourceProfile.BALANCED,
        maxAgentCommands = 4,
        backgroundWork = true,
        largeDownloads = false,
        reasons = emptyList(),
    )

    @Test
    fun `memory estimate is null when nothing runs, never zero`() {
        assertNull(RunningTeams.estimateMb(0))
        assertEquals(120, RunningTeams.estimateMb(3))
    }

    @Test
    fun `an unmeasured ram shows as unmeasured, not as zero`() {
        val rapor = RunningTeams.report(
            device = ResourceSnapshot(freeRamMb = -1),
            limits = limits(),
            teams = listOf(slot(intent = TeamOrder.Intent.RUNNING)),
            runningMembers = mapOf("a" to 2),
            membersTotal = mapOf("a" to 5),
        )
        assertTrue(rapor.ramLabel().contains("ölçülmedi"))
        // RAM ölçülemezse kapasite 1 ve gerekçesinde bu yazar.
        assertEquals(1, rapor.capacity.maxTeams)
        assertTrue(rapor.capacity.reason.contains("ölçülemedi"))
    }

    @Test
    fun `the report counts running members — the user asked for the total`() {
        val rapor = RunningTeams.report(
            device = ResourceSnapshot(freeRamMb = 4_000),
            limits = limits(),
            teams = listOf(slot("a", TeamOrder.Intent.RUNNING), slot("b", TeamOrder.Intent.QUEUED)),
            runningMembers = mapOf("a" to 3),
            membersTotal = mapOf("a" to 5, "b" to 5),
        )
        assertEquals(3, rapor.runningMembers)
        assertEquals(10, rapor.totalMembers)
        assertTrue(rapor.headline().contains("3/10"))
    }

    @Test
    fun `estimated memory is labelled as an estimate in the line`() {
        val rapor = RunningTeams.report(
            device = ResourceSnapshot(freeRamMb = 4_000),
            limits = limits(),
            teams = listOf(slot("a", TeamOrder.Intent.RUNNING)),
            runningMembers = mapOf("a" to 2),
            membersTotal = mapOf("a" to 4),
        )
        val satir = rapor.teams.single().line()
        assertTrue("tahmin etiketi zorunlu: $satir", satir.contains("tahmin"))
    }

    @Test
    fun `sorting puts running first and finished last`() {
        val l = listOf(
            RunningTeams.Live("c", "c", TeamOrder.Intent.DONE, 0, 2, 0, 0, null),
            RunningTeams.Live("a", "a", TeamOrder.Intent.RUNNING, 2, 5, 1, 5_000, 80),
            RunningTeams.Live("b", "b", TeamOrder.Intent.QUEUED, 0, 5, 2, 0, null),
        )
        assertEquals(listOf("a", "b", "c"), RunningTeams.sorted(l).map { it.teamId })
    }

    // ── B14 · hangi model ──────────────────────────────────────────────────

    private fun job(model: String?, agent: String? = null) = AgentJob(
        id = "j",
        label = null,
        title = "görev",
        origin = AgentJobOrigin.TOOL,
        trigger = AgentJobTrigger.Immediate,
        target = AgentJobTarget.New,
        prompt = null,
        then = AgentJobThen.None,
        state = AgentJobState.RUNNING,
        modelOrigin = model,
        agentName = agent,
    )

    @Test
    fun `an unknown model says unknown instead of inventing a provider`() {
        assertEquals("model bilinmiyor", JobModelLabel.of(job(null)))
        assertEquals("model bilinmiyor", JobModelLabel.of(job("  ")))
    }

    @Test
    fun `the label carries model and provider`() {
        assertEquals("deepseek-v4.1-flash · evren 1",
            JobModelLabel.of("deepseek-v4.1-flash", "evren 1"))
    }

    @Test
    fun `the label names the member that was called as sub agent`() {
        val l = JobModelLabel.of(job("qwen3.8-flash-next", "Araştırmacı"))
        assertTrue(l.startsWith("Araştırmacı · "))
        assertTrue(l.contains("qwen3.8-flash-next"))
    }

    @Test
    fun `the short label clips instead of stealing the row`() {
        val s = JobModelLabel.short(job("cok-uzun-bir-model-kimligi-burada", "Cok Uzun Uye Adi"))
        assertTrue("kırpılmalı: $s", s.length <= 28)
        assertTrue(s.endsWith("…"))
    }

    @Test
    fun `a summary caps the list and says how many were hidden`() {
        val s = JobModelLabel.summary(
            listOf(job("m1"), job("m2"), job("m3"), job("m4")), max = 3,
        )
        assertTrue("gizlenen sayısı yazmalı: $s", s.contains("+1"))
        assertNotNull(s)
    }
}
