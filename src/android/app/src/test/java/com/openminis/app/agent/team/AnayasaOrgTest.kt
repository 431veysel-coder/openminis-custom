package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] **Uygulama anayasası** — belgenin koda uyduğunu kanıtlar.
 *
 * Testin koruduğu şey "24 üye var mı" değil; belgenin **altı mantık hatasının**
 * geri gelmemesi:
 *  1. rol çözülemezse üye tam kemer alır → her rol katalogda olmalı,
 *  2. bilinmeyen araç sessizce düşer → her araç `MEMBER_ALLOWED` içinde,
 *  3. yasak maddesi olmayan post, negatif kuralı olmayan üyedir,
 *  4. grup eşzamanlı tavanı aşarsa sessiz kırpma olur,
 *  5. ad tekrarı karneyi bozar,
 *  6. belge üreten post yazamıyorsa çıktının yeri yoktur.
 */
class AnayasaOrgTest {

    @Test
    fun `catalog has the expected size and unique names`() {
        assertEquals(24, AnayasaOrg.posts.size)
        val adlar = AnayasaOrg.posts.map { it.name }
        assertEquals(adlar.size, adlar.toSet().size)
    }

    @Test
    fun `ten fields and five groups`() {
        assertEquals(10, AnayasaOrg.fields.size)
        assertEquals(5, AnayasaOrg.groups.size)
    }

    @Test
    fun `every post role resolves in the role catalog`() {
        val cozulemeyen = AnayasaOrg.posts.map { it.role }.distinct()
            .filter { TeamRoles.byKey(it) == null }
        assertEquals(emptyList<String>(), cozulemeyen)
    }

    @Test
    fun `every declared tool survives the member allow-list`() {
        // resolve() bilinmeyen adı sessizce atar; belgede 5 üye sıfır araca
        // düşmüştü. Burada hiçbir araç düşmemeli.
        AnayasaOrg.posts.forEach { p ->
            val kalan = p.tools.toSet() intersect MemberToolBelt.MEMBER_ALLOWED
            assertEquals("${p.name}: araç düşüyor", p.tools.toSet(), kalan)
        }
    }

    @Test
    fun `every post has a positive rule and a forbidden rule`() {
        AnayasaOrg.posts.forEach { p ->
            assertTrue("${p.name}: olumlu kural yok", p.kurallar().isNotEmpty())
            assertTrue("${p.name}: YAPMA: maddesi yok", p.yasaklar().isNotEmpty())
        }
    }

    @Test
    fun `rule count stays under the prompt budget`() {
        AnayasaOrg.posts.forEach { p ->
            assertTrue("${p.name}: ${p.rules.size} kural > ${MemberSpecs.MAX_RULES}",
                p.rules.size <= MemberSpecs.MAX_RULES)
        }
    }

    @Test
    fun `no group exceeds the parallel ceiling`() {
        AnayasaOrg.groups.forEach { (g, uyeler) ->
            assertTrue("$g: ${uyeler.size} > ${TeamRoles.HARD_MAX_PARALLEL}",
                uyeler.size <= TeamRoles.HARD_MAX_PARALLEL)
        }
    }

    @Test
    fun `document posts can actually write the document`() {
        val yazamayan = AnayasaOrg.byField("belge").filterNot { it.yazabiliyor() }
        assertEquals("belge alanında yazamayan post", emptyList<AnayasaOrg.Post>(), yazamayan)
    }

    @Test
    fun `build produces a team that keeps every member`() {
        AnayasaOrg.groups.keys.forEach { g ->
            val a = AnayasaOrg.build(g)
            assertNotNull(a)
            assertEquals(AnayasaOrg.groups.getValue(g).size, a!!.team.members.size)
            assertTrue(a.team.waveSize!! <= TeamRoles.HARD_MAX_PARALLEL)
            assertTrue(a.team.waveSize!! >= 1)
            assertEquals(TeamMode.HANDOFF, a.team.mode)
        }
    }

    @Test
    fun `build never invents a model or provider`() {
        val team = AnayasaOrg.build("yazilim")!!.team
        assertTrue(team.members.all { it.modelId == null && it.providerInstanceId == null })
    }

    @Test
    fun `build maps every post to its department topic`() {
        val team = AnayasaOrg.build("risk")!!.team
        assertEquals(AnayasaOrg.byGroup("risk").size, team.roleAssignments.size)
        assertTrue(team.roleAssignments.all { it.topic.isNotBlank() })
    }

    @Test
    fun `selection narrows the roster and unknown group returns null`() {
        val secili = setOf("Yazılım Mimarı", "Test Mühendisi")
        val a = AnayasaOrg.build("yazilim", selectedNames = secili)!!
        assertEquals(2, a.team.members.size)
        assertNull(AnayasaOrg.build("olmayan-grup"))
    }

    @Test
    fun `post lookup is case insensitive`() {
        assertNotNull(AnayasaOrg.post("güvenlik sorumlusu"))
        assertNull(AnayasaOrg.post("olmayan post"))
    }

    @Test
    fun `forbidden rules never leak into the positive rule list`() {
        AnayasaOrg.posts.forEach { p ->
            assertFalse("${p.name}: YAPMA maddesi olumlu kurallar arasında",
                p.kurallar().any { it.startsWith(AnayasaOrg.YASAK_ONEKI) })
        }
    }
}
