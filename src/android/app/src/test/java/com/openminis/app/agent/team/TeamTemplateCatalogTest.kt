package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] Şablon kataloğunun **sessiz dönüşüm** yapmadığını kanıtlar.
 *
 * Kırmızı olması gereken üç sınıf:
 *  - çevrilmemiş rol anahtarı (üye "genel" kemere düşer),
 *  - katalogda olmayan rol anahtarı (arayüzde ham anahtar görünür),
 *  - kemeri olmayan rol (izinler sessizce genişler).
 */
class TeamTemplateCatalogTest {

    @Test
    fun `every template has slots and all are selected by default`() {
        assertTrue(TeamTemplateCatalog.templates.size >= 8)
        TeamTemplateCatalog.templates.forEach { t ->
            assertTrue("${t.id} boş", t.slots.isNotEmpty())
            assertTrue("${t.id} varsayılan seçim yok", t.slots.all { it.selectedByDefault })
        }
    }

    @Test
    fun `every slot role exists in TeamRoles catalog`() {
        val unknown = TeamTemplateCatalog.roleKeys().filter { TeamRoles.byKey(it) == null }
        assertEquals("katalogda olmayan rol anahtarı", emptyList<String>(), unknown)
    }

    @Test
    fun `every slot role has a tool belt`() {
        val beltsiz = TeamTemplateCatalog.roleKeys().filter { MemberToolBelt.rolePreset(it) == null }
        assertEquals("kemersiz rol", emptyList<String>(), beltsiz)
    }

    @Test
    fun `alias resolves every package role key and targets a real role`() {
        assertTrue(TeamRoleAlias.map.size >= 54)
        val kotuHedef = TeamRoleAlias.map.values.filter { TeamRoles.byKey(it) == null }
        assertEquals("çeviri hedefi katalogda yok", emptyList<String>(), kotuHedef.distinct())
        assertEquals(emptyList<String>(), TeamRoleAlias.unmapped(TeamRoleAlias.map.keys))
    }

    @Test
    fun `createTeam selects every slot when no selection is given`() {
        TeamTemplateCatalog.templates.forEach { t ->
            val a = TeamTemplateCatalog.createTeam(t.id)
            assertNotNull(a)
            assertEquals(t.slots.size, a!!.team.members.size)
            assertEquals(t.slots.size, a.team.roleAssignments.size)
            assertEquals(t.defaultMode, a.team.mode)
        }
    }

    @Test
    fun `createTeam never invents a provider or model`() {
        val team = TeamTemplateCatalog.createTeam("general_council")!!.team
        assertTrue(team.members.all { it.modelId == null && it.providerInstanceId == null })
    }

    @Test
    fun `user can deselect slots`() {
        val t = TeamTemplateCatalog.find("general_council")!!
        val secili = t.slots.take(3).map { it.slotId }.toSet()
        val a = TeamTemplateCatalog.createTeam(t.id, secili)!!
        assertEquals(3, a.team.members.size)
    }

    @Test
    fun `unknown slot id is reported, not swallowed`() {
        val a = TeamTemplateCatalog.createTeam("general_council", setOf("yok-boyle-yuva"))!!
        assertTrue(a.team.members.isEmpty())
        assertTrue(a.warnings.any { it.contains("Bilinmeyen yuva") })
    }

    @Test
    fun `oversize roster is announced before the run`() {
        val buyuk = TeamTemplateCatalog.templates.first { it.slots.size > TeamRoles.HARD_MAX_PARALLEL }
        val a = TeamTemplateCatalog.createTeam(buyuk.id)!!
        assertTrue(a.warnings.any { it.contains("eşzamanlı tavan") })
        assertTrue(a.team.members.size > TeamRoles.HARD_MAX_PARALLEL)
    }

    @Test
    fun `unknown template returns null`() {
        assertNull(TeamTemplateCatalog.createTeam("yok"))
    }
}
