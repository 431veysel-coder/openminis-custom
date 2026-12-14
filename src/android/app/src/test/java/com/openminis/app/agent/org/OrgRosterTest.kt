package com.openminis.app.agent.org

import com.openminis.app.agent.team.MemberToolBelt
import com.openminis.app.agent.team.TeamRoles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Kadro — her alan için ekip, her ekibe lider, her üyeye rol/kural/araç.**
 *
 * Kullanıcı: *"her alan için üye her alan için ekip olmalı; her ekip kendi
 * alanında üyeler beslenmeli, rolleri kuralları buna göre olmalı, araçları buna
 * göre olmalı. Planlayıcı ekibi için roller belirleyelim, üyeler belirleyelim.
 * Ekipler arası sinerji, her ekibe özel lideri, tüm ekiplerin lideri. Alt
 * ajanlar ile ilişkileri üyelerin."*
 *
 * Korunan sözleşmeler:
 * 1. **Uydurma rol yok** — her rol `TeamRoles` kataloğunda var.
 * 2. **Uydurma araç yok** — her araç `MemberToolBelt.MEMBER_ALLOWED` içinde.
 * 3. Her ekibin **lideri** var ve lider kadroda.
 * 4. Her üyenin **en az bir kuralı** var; kuralsız üye "tanımsız" demektir.
 * 5. Sinerji hedefi gerçek bir ekip; kırık kimlik sessizce geçmez.
 */
class OrgRosterTest {

    @Test
    fun `every role key exists in the TeamRoles catalog`() {
        // Uydurma rol anahtarı üyeyi "genel" kemere düşürür: güvenlik üyesi
        // tam yetkiyle çalışır. Bu depoda ölçülmüş hata sınıfı.
        val bilinmeyen = OrgRoster.teams
            .flatMap { t -> t.roster.map { it.role } }
            .filter { TeamRoles.byKey(it) == null }
            .distinct()
        assertEquals("katalogda olmayan rol", emptyList<String>(), bilinmeyen)
    }

    @Test
    fun `every tool is in the member allow list`() {
        val izinsiz = OrgRoster.teams
            .flatMap { t -> t.roster.flatMap { it.tools } }
            .filter { it !in MemberToolBelt.MEMBER_ALLOWED }
            .distinct()
        assertEquals("üye kullanamayacağı araç taşıyor", emptyList<String>(), izinsiz)
    }

    @Test
    fun `every team has a leader who is part of the roster`() {
        OrgRoster.teams.forEach { t ->
            assertTrue("${t.id}: lider adı boş", t.leader.name.isNotBlank())
            assertTrue("${t.id}: lider kadroda değil", t.roster.any { it.name == t.leader.name })
            assertTrue("${t.id}: lider rolü boş", t.leader.role.isNotBlank())
        }
    }

    @Test
    fun `the leader is counted exactly once`() {
        OrgRoster.teams.forEach { t ->
            assertEquals(
                "${t.id}: lider iki kez sayılmış",
                t.members.map { it.name }.distinct().size,
                t.members.size,
            )
            assertEquals("${t.id}: kadro boyu", t.members.size, t.roster.size)
        }
    }

    @Test
    fun `every member carries at least one rule`() {
        // Kuralsız üye "tanımsız" demek; prompt'ta "tanımlı değil" yazar.
        val kuralsiz = OrgRoster.teams
            .flatMap { t -> t.roster.filter { it.rules.isEmpty() }.map { "${t.id}/${it.name}" } }
        assertEquals("kuralsız üye", emptyList<String>(), kuralsiz)
    }

    @Test
    fun `every team declares its field and no field is empty`() {
        OrgRoster.teams.forEach { t ->
            assertTrue("${t.id}: alan boş", t.field.isNotBlank())
        }
        assertTrue("alan çeşitliliği yok", OrgRoster.fields().size >= 5)
    }

    @Test
    fun `the planner team exists with a leader and the four stages`() {
        // Kullanıcı: "planlayıcı ekibi için roller belirleyelim, üyeler belirleyelim."
        val p = OrgRoster.byId("planlayici")
        assertNotNull("planlayıcı kadrosu yok", p)
        assertEquals("planlama", p!!.field)
        val adlar = p.roster.map { it.name }
        listOf("İş Çözümleyici", "Görev Bölücü", "Ekip Eşleştirici", "Plan Eleştirmeni")
            .forEach { assertTrue("$it eksik", adlar.contains(it)) }
        assertTrue("lider yok", adlar.contains("Plan Lideri"))
        assertTrue("planlayıcı alt ajan kullanmalı", p.subagentCount >= 2)
    }

    @Test
    fun `the critic never holds a write tool`() {
        // Eleştirmen sonucu yazarsa çekişme kaybolur (Team 2.0 dersi).
        OrgRoster.teams.forEach { t ->
            t.roster.filter { it.role == "critic" }.forEach { c ->
                assertFalse(
                    "${t.id}/${c.name}: eleştirmen yazma aracı taşıyor",
                    c.tools.any { it == "file_write" || it == "file_edit" },
                )
            }
        }
    }

    @Test
    fun `no synergy points at a team that does not exist`() {
        assertEquals(emptyList<String>(), OrgRoster.brokenSynergy())
    }

    @Test
    fun `synergy is deduplicated so the diagram does not draw two lines`() {
        val ciftler = OrgRoster.synergyPairs()
        assertEquals("tekrar eden sinerji", ciftler.size, ciftler.toSet().size)
    }

    @Test
    fun `at least one member delegates and at least one does not`() {
        // Delege etmemek eksik değil, tercih — ama ikisi de olmalı ki ekran
        // "delege etmiyor" satırını gerçekten gösterebilsin.
        val delege = OrgRoster.teams.flatMap { it.roster }.count { it.delegates }
        val delegeYok = OrgRoster.teams.flatMap { it.roster }.count { !it.delegates }
        assertTrue("hiç alt ajan kullanan yok", delege > 0)
        assertTrue("herkes delege ediyor — denetim izi kaybolur", delegeYok > 0)
    }

    @Test
    fun `subagent roles are real roles too`() {
        val bilinmeyen = OrgRoster.teams
            .flatMap { t -> t.roster.flatMap { it.subagents } }
            .map { it.role }
            .filter { TeamRoles.byKey(it) == null }
            .distinct()
        assertEquals("alt ajan rolü katalogda yok", emptyList<String>(), bilinmeyen)
    }

    @Test
    fun `team ids are unique and total members is not zero`() {
        val idler = OrgRoster.teams.map { it.id }
        assertEquals("tekrarlanan ekip kimliği", idler.size, idler.toSet().size)
        assertTrue("kadro boş", OrgRoster.totalMembers() > 0)
    }

    @Test
    fun `every wide-mode field target is a real anayasa group`() {
        OrgRoster.teams.filter { it.wideOf != null }.forEach { t ->
            assertTrue(
                "${t.id}: uydurma grup '${t.wideOf}'",
                OrgSchema.anayasaGroups.contains(t.wideOf),
            )
        }
    }

    @Test
    fun `a member never appears twice inside one team`() {
        OrgRoster.teams.forEach { t ->
            val adlar = t.roster.map { it.name }
            assertEquals("${t.id}: aynı ad iki kez", adlar.size, adlar.distinct().size)
        }
    }
}
