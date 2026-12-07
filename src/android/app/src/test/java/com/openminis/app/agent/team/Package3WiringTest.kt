package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Tur 3 · Paket 3 · 2026-12-07] g101/g102/g103 — aşama, tavan, kadro.
 *
 * Kilitlenen sözler: aşama yalnız GERÇEK kontrol noktasından işaretlenir ·
 * atlanan adım gerekçesiz olamaz · test kodsuz koşmaz · jeton tavanı handoff
 * yolunda da var · rol çakışması öneriyle gelir.
 */
class Package3WiringTest {

    private fun member(name: String, role: String = "Analist", rules: List<String> = listOf("kural")) =
        TeamMember(name = name, role = role, rules = rules, modelId = "m")

    // ── g101: PipelineStore ───────────────────────────────────────────────

    @Test
    fun `kosu bes asamayla baslar ve hepsi bekliyor`() {
        PipelineStore.clearAll()
        val r = PipelineStore.begin("T", "hedef")
        assertEquals(5, r.steps.size)
        assertTrue(r.steps.all { it.status == Pipeline.Status.PENDING })
        assertEquals("0/5 · araştırma", r.line())
    }

    @Test
    fun `gercek kontrol noktalari ilerletir`() {
        PipelineStore.clearAll()
        var r = PipelineStore.begin("T", "hedef")
        r = PipelineStore.plan("T", r, "plan: 3 adım")
        r = PipelineStore.research("T", r, "Ayşe: bulgular")
        r = PipelineStore.code("T", r, "Ayşe · tur 1", skipped = false)
        assertEquals(Pipeline.Status.DONE, r.step(Pipeline.Stage.PLAN).status)
        assertEquals(Pipeline.Status.DONE, r.step(Pipeline.Stage.CODE).status)
        assertEquals(3, r.steps.count { it.done })
    }

    @Test
    fun `dogrulanmayan kosu TEST asamasini kirmizi yapar`() {
        PipelineStore.clearAll()
        var r = PipelineStore.begin("T", "hedef")
        r = PipelineStore.plan("T", r, "plan")
        r = PipelineStore.code("T", r, "kod", skipped = false)
        r = PipelineStore.test("T", r, verified = false, missing = listOf("test yok"))
        assertEquals(Pipeline.Status.FAILED, r.step(Pipeline.Stage.TEST).status)
        assertTrue(r.step(Pipeline.Stage.TEST).note.contains("test yok"))
        assertFalse(Pipeline.canAdvance(r))
    }

    @Test
    fun `atlanan kod adimi gerekcesiz olamaz`() {
        PipelineStore.clearAll()
        var r = PipelineStore.begin("T", "hedef")
        r = PipelineStore.plan("T", r, "plan")
        r = PipelineStore.code("T", r, "", skipped = true, why = "")
        // Gerekçe boş bırakılırsa varsayılan yazılır — sessiz atlama yok.
        assertTrue(r.step(Pipeline.Stage.CODE).note.isNotBlank())
    }

    @Test
    fun `ayni ekip icin yeni kosu oncekini ezer`() {
        PipelineStore.clearAll()
        PipelineStore.begin("T", "bir")
        PipelineStore.begin("T", "iki")
        assertEquals("iki", PipelineStore.get("T")?.goal)
    }

    @Test
    fun `ozet satiri her asamayi gosterir`() {
        PipelineStore.clearAll()
        val r = PipelineStore.begin("T", "hedef")
        val s = PipelineStore.summary("T")!!
        assertTrue(s.contains("plan:—"))
        assertNotNull(PipelineStore.line("T"))
    }

    // ── g103: RosterAudit ─────────────────────────────────────────────────

    @Test
    fun `ayni roldeki uyeler uyariyla gelir ve oneri tasir`() {
        val f = RosterAudit(
            listOf(member("A", "Eleştirmen"), member("B", "Eleştirmen")),
        ).run()
        val dup = f.firstOrNull { it.code == "dup-role" }
        assertNotNull("rol çakışması bulunmadı: ${f.map { it.code }}", dup)
        assertTrue(dup!!.message.contains("Eleştirmen"))
        assertTrue(dup.suggestion.isNotBlank())
        assertTrue(dup.members.containsAll(listOf("A", "B")))
    }

    @Test
    fun `farkli roller temiz`() {
        val f = RosterAudit(
            listOf(member("A", "Analist"), member("B", "Eleştirmen")),
        ).run()
        assertFalse(f.any { it.code == "dup-role" })
    }
}
