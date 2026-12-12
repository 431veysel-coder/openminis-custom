package com.openminis.app.agent.team

import com.openminis.app.data.model.SubAgentLimits
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] **Ekip üyesi = alt ajan** köprüsünün sözleşmesi.
 *
 * Korunan üç şey:
 *  1. Roster sınırı (10) sessiz kırpma değil, **bildirim** üretir.
 *  2. Üye adı telde ASCII olur — Türkçe karakter modelin çıktısında bozulursa
 *     hiçbir ajan çözülemez.
 *  3. Yasak, alt oturumun brief'ine girer: model "ne yapmayacağını" bilmeli.
 */
class TeamAgentBridgeTest {

    private fun uye(
        ad: String,
        rol: String = "engineer",
        kurallar: List<String> = listOf("Kural bir.", AnayasaOrg.YASAK_ONEKI + "yasak bir"),
        araclar: List<String> = listOf("file_read"),
    ) = TeamMember(name = ad, role = rol, rules = kurallar, tools = araclar)

    private fun ekip(vararg uyeler: TeamMember) = Team(
        id = "t1", name = "Deneme", members = uyeler.toList(), mode = TeamMode.HANDOFF,
    )

    @Test
    fun `member becomes a sub agent definition`() {
        val d = TeamAgentBridge.toDefinition(uye("Güvenlik Sorumlusu", "security"))
        assertEquals("guvenlik_sorumlusu", d.name)
        assertTrue(d.description.startsWith("security"))
        assertTrue(d.instructions.contains("Kural bir."))
    }

    @Test
    fun `turkish characters are normalized for the wire`() {
        assertEquals("cagri_sorumlusu", TeamAgentBridge.normalizeName("Çağrı Sorumlusu"))
        assertEquals("is_akisi", TeamAgentBridge.normalizeName("İş Akışı"))
        assertEquals("a_b", TeamAgentBridge.normalizeName("a  -- b"))
    }

    @Test
    fun `forbidden rules reach the child brief and never look like normal rules`() {
        val d = TeamAgentBridge.toDefinition(uye("Deneme"))
        assertTrue(d.instructions.contains("Yapma:"))
        assertTrue(d.instructions.contains("yasak bir"))
        assertFalse("YAPMA öneki brief'e ham yazılmamalı",
            d.instructions.contains(AnayasaOrg.YASAK_ONEKI))
    }

    @Test
    fun `description is bounded by the roster cost limit`() {
        val uzun = uye("Deneme", kurallar = listOf("x".repeat(400), AnayasaOrg.YASAK_ONEKI + "y".repeat(400)))
        val d = TeamAgentBridge.toDefinition(uzun)
        assertTrue(d.description.length <= SubAgentLimits.DESCRIPTION_MAX_LENGTH)
    }

    @Test
    fun `instructions are bounded`() {
        val uzun = uye("Deneme", kurallar = List(6) { "k".repeat(900) })
        val d = TeamAgentBridge.toDefinition(uzun)
        assertTrue(d.instructions.length <= SubAgentLimits.INSTRUCTIONS_MAX_LENGTH)
    }

    @Test
    fun `roster keeps at most the documented maximum and reports the rest`() {
        val uyeler = (1..14).map { uye("Üye $it") }.toTypedArray()
        val c = TeamAgentBridge.toRoster(ekip(*uyeler))
        assertEquals(SubAgentLimits.MAX_COUNT, c.agents.size)
        assertEquals(14 - SubAgentLimits.MAX_COUNT, c.dropped.size)
        assertFalse("düşen varsa ok false olmalı", c.ok)
    }

    @Test
    fun `an anayasa group always fits the roster`() {
        // 5 üyelik grup: 10 sınırına rahat sığar; bu tasarımın gerekçesi.
        AnayasaOrg.groups.keys.forEach { g ->
            val a = AnayasaOrg.build(g)!!
            val c = TeamAgentBridge.toRoster(a.team)
            assertTrue("$g roster'a sığmadı", c.ok)
            assertEquals(a.team.members.size, c.agents.size)
        }
    }

    @Test
    fun `duplicate wire names are dropped with a reason, not silently`() {
        val c = TeamAgentBridge.toRoster(ekip(uye("Aynı Ad"), uye("aynı  ad")))
        assertEquals(1, c.agents.size)
        assertEquals(1, c.dropped.size)
        assertTrue(c.dropped.first().why.contains("çakış"))
    }

    @Test
    fun `archived and paused members never become agents`() {
        val c = TeamAgentBridge.toRoster(
            ekip(uye("Çalışan"), uye("Arşiv").copy(archived = true), uye("Duraklatılan").copy(paused = true)),
        )
        assertEquals(1, c.agents.size)
        assertEquals("calisan", c.agents.single().name)
    }

    @Test
    fun `empty team reports a problem instead of an empty roster`() {
        val c = TeamAgentBridge.toRoster(ekip())
        assertFalse(c.ok)
        assertTrue(c.dropped.single().why.contains("üye yok"))
    }

    @Test
    fun `model group is passed through unchanged`() {
        val c = TeamAgentBridge.toRoster(ekip(uye("A")), groupId = "g-123")
        assertEquals("g-123", c.agents.single().modelGroupId)
        assertNull(TeamAgentBridge.toRoster(ekip(uye("A"))).agents.single().modelGroupId)
    }
}
