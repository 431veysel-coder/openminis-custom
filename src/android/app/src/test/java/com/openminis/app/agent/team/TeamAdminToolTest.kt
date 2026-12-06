package com.openminis.app.agent.team

import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g80 · 2026-12-06] `team_admin` — 12 vaka.
 *
 * Kilitlenen sözler: tek çağrı tek değişiklik · olmayan üyeyi değiştirmek
 * **hata** döner (sessiz no-op yok) · eşsiz ad zorunlu · `pause` arşivden
 * farklı (karne korunur) · her başarılı işlem **ne olduğunu söyler**.
 */
class TeamAdminToolTest {

    private fun team(vararg members: TeamMember) =
        Team(id = "t1", name = "Denetim", members = members.toList())

    private fun member(name: String, model: String? = "model-a") =
        TeamMember(name = name, role = "Denetçi", modelId = model)

    private fun cmd(vararg pairs: Pair<String, Any?>) =
        (TeamAdminTool.parse(mapOf(*pairs)) as TeamAdminTool.Parsed.Ok).command

    @Test
    fun `bilinmeyen islem hata doner`() {
        val p = TeamAdminTool.parse(mapOf("op" to "explode"))
        assertTrue(p is TeamAdminTool.Parsed.Bad)
        assertTrue((p as TeamAdminTool.Parsed.Bad).why.contains("bilinmeyen"))
    }

    @Test
    fun `list uyeleri model ve durumla yazar`() {
        val t = team(member("Ayşe"), member("Mehmet", model = null).copy(paused = true))
        val r = TeamAdminTool.apply(cmd("op" to "list"), t) as TeamAdminTool.Result.Ok
        assertTrue(r.message.contains("Ayşe"))
        assertTrue(r.message.contains("ATANMADI"))
        assertTrue(r.message.contains("duraklatılmış"))
        assertTrue("1/2 çalışıyor", r.message.contains("1/2"))
    }

    @Test
    fun `model degistirir ve eski yeni yazar`() {
        val t = team(member("Ayşe"))
        val r = TeamAdminTool.apply(cmd("op" to "set_model", "member" to "Ayşe", "model_id" to "model-b"),
            t) as TeamAdminTool.Result.Ok
        assertTrue(r.message.contains("model-a → model-b"))
        assertEquals("model-b", r.team.members.first().modelId)
    }

    @Test
    fun `olmayan uye icin hata ve eldeki adlar`() {
        val t = team(member("Ayşe"))
        val r = TeamAdminTool.apply(cmd("op" to "set_model", "member" to "Zeynep", "model_id" to "m"), t)
        assertTrue(r is TeamAdminTool.Result.Failed)
        assertTrue((r as TeamAdminTool.Result.Failed).message.contains("Ayşe"))
        assertTrue(r.message.contains("bulunamadı"))
    }

    @Test
    fun `add essiz ad ister`() {
        val t = team(member("Ayşe"))
        val r = TeamAdminTool.apply(cmd("op" to "add", "name" to "ayşe", "model_id" to "m"), t)
        assertTrue(r is TeamAdminTool.Result.Failed)
        assertTrue((r as TeamAdminTool.Result.Failed).message.contains("eşsiz"))
    }

    @Test
    fun `add modelsiz reddedilir`() {
        val r = TeamAdminTool.apply(cmd("op" to "add", "name" to "Zeynep"), team())
        assertTrue(r is TeamAdminTool.Result.Failed)
        assertTrue((r as TeamAdminTool.Result.Failed).message.contains("model"))
    }

    @Test
    fun `add kural ve kanitla uye olusturur`() {
        val r = TeamAdminTool.apply(
            cmd(
                "op" to "add", "name" to "Zeynep", "model_id" to "model-c",
                "role" to "Araştırmacı", "rules" to listOf("kaynak ver"),
                "evidence" to "source", "format" to "lines",
            ),
            team(),
        ) as TeamAdminTool.Result.Ok
        val m = r.team.members.first()
        assertEquals(listOf("kaynak ver"), m.rules)
        assertEquals("Source", m.evidence)
        assertEquals("Lines", m.replyFormat)
        assertTrue(r.message.contains("Zeynep"))
    }

    @Test
    fun `set_rules tavani uygular`() {
        val many = List(MemberSpecs.MAX_RULES + 1) { "k$it" }
        val r = TeamAdminTool.apply(
            cmd("op" to "set_rules", "member" to "Ayşe", "rules" to many),
            team(member("Ayşe")),
        )
        assertTrue(r is TeamAdminTool.Result.Failed)
    }

    @Test
    fun `pause arsiv degil kadroda kalir`() {
        val r = TeamAdminTool.apply(cmd("op" to "pause", "member" to "Ayşe"), team(member("Ayşe")))
            as TeamAdminTool.Result.Ok
        val m = r.team.members.first()
        assertTrue(m.paused)
        assertFalse("arşivlenmemeli — karne ada bağlı", m.archived)
        assertTrue("koşuya çıkmamalı", r.team.runMembers().isEmpty())
    }

    @Test
    fun `iki kez pause zararsiz ve soyler`() {
        val t = team(member("Ayşe").copy(paused = true))
        val r = TeamAdminTool.apply(cmd("op" to "pause", "member" to "Ayşe"), t) as TeamAdminTool.Result.Ok
        assertTrue(r.message.contains("zaten"))
    }

    @Test
    fun `arsiv ve geri alma`() {
        val t = team(member("Ayşe"))
        val a = TeamAdminTool.apply(cmd("op" to "archive", "member" to "Ayşe"), t) as TeamAdminTool.Result.Ok
        assertTrue(a.team.members.first().archived)
        assertTrue(a.message.contains("silinmedi"))
        val b = TeamAdminTool.apply(cmd("op" to "restore", "member" to "Ayşe"), a.team) as TeamAdminTool.Result.Ok
        assertFalse(b.team.members.first().archived)
    }

    @Test
    fun `kanit ve bicim adlari cozulur`() {
        assertEquals(EvidenceRule.FileLine, TeamAdminTool.evidence("file_line"))
        assertEquals(EvidenceRule.CommandOutput, TeamAdminTool.evidence("command_output"))
        assertEquals(EvidenceRule.Number, TeamAdminTool.evidence("sayi"))
        assertEquals(ReplyFormat.Json, TeamAdminTool.format("JSON"))
        // [g85] Bilinmeyen metin artık None döner (tek kaynak MemberHealth).
        assertEquals(EvidenceRule.None, TeamAdminTool.evidence("saçma"))
        assertEquals(null, TeamAdminTool.format(""))
    }
}
