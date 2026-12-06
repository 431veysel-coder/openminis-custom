package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g38 · 2026-12-06] Kadro denetimi — 6 vaka.
 *
 * Ölçülen arıza: üç üye "Eleştirmen" rolünde, hepsi aynı şeyi söyledi,
 * `unanimous 5` "fikir birliği" gibi göründü — oysa tekrardı.
 */
class RosterAuditTest {

    private fun m(
        name: String,
        role: String = "Denetçi",
        model: String? = "model-a",
        rules: List<String> = listOf("kanıt ver"),
        archived: Boolean = false,
        paused: Boolean = false,
    ) = TeamMember(
        name = name, role = role, modelId = model, rules = rules,
        archived = archived, paused = paused,
    )

    @Test
    fun `saglikli kadro bos bulgu`() {
        val f = RosterAudit(listOf(m("Ayşe"), m("Mehmet", role = "Araştırmacı"))).run()
        assertTrue(f.isEmpty())
        assertEquals("", RosterAudit(listOf(m("Ayşe"), m("b", role = "Araştırmacı"))).summary())
    }

    @Test
    fun `ayni rol uyarisi adlari ve oneriyi tasir`() {
        val f = RosterAudit(
            listOf(m("Ayşe", role = "Eleştirmen"), m("Mehmet", role = "Eleştirmen")),
        ).run()
        val dup = f.first { it.code == "dup-role" }
        assertEquals(listOf("Ayşe", "Mehmet"), dup.members)
        assertTrue(dup.message.contains("tekrar"))
        assertTrue("öneri idari olmalı", dup.suggestion.contains("set_rules"))
    }

    @Test
    fun `modelsiz uye engel`() {
        val a = RosterAudit(listOf(m("Ayşe", model = null)))
        assertTrue(a.run().any { it.code == "no-model" })
        assertEquals(RosterAudit.Severity.BLOCK, a.severityOf("no-model"))
    }

    @Test
    fun `kuralsiz uye bilgi`() {
        val f = RosterAudit(listOf(m("Ayşe", rules = emptyList()))).run()
        val noRules = f.first { it.code == "no-rules" }
        assertEquals(RosterAudit.Severity.INFO, RosterAudit(listOf(m("a"))).severityOf(noRules.code))
        assertTrue(noRules.suggestion.isNotBlank())
        assertTrue(noRules.message.contains("kural"))
    }

    @Test
    fun `tek rol herkeste blok`() {
        val f = RosterAudit(
            listOf(m("a", role = "Denetçi"), m("b", role = "Denetçi"), m("c", role = "Denetçi")),
        ).run()
        assertTrue(f.any { it.code == "mono-role" })
    }

    @Test
    fun `arsiv ve duraklatilan denetime girmez`() {
        val f = RosterAudit(
            listOf(
                m("a"), m("b", role = "Araştırmacı"),
                m("c", role = "Eleştirmen", model = null, archived = true),
                m("d", role = "Eleştirmen", model = null, paused = true),
            ),
        ).run()
        assertTrue("arsiv/duraklatilan sayilmaz", f.isEmpty())
    }
}
