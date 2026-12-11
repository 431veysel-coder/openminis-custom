package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [p22] Karşıtlık — 8 vaka.
 *
 * Kullanıcının tarifi: "üyeler için düşmanları, karşıt üyeler, rakip üyeler
 * olmalı." Bugün çekişme yalnız roldeydi; kim kime karşı olduğu yazılı değildi.
 */
class RivalryTest {

    private fun m(name: String, vararg rivals: String) =
        TeamMember(name = name, rivals = rivals.toList())

    @Test
    fun `cift yonlu karsitlik uyari uretmez`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Veli"), m("Veli", "Ali")))
        assertEquals(2, r.pairs.size)
        assertTrue(r.warnings.isEmpty())
        assertTrue(Rivalry.isRivalPair("Ali", "Veli", r))
        assertTrue(Rivalry.isRivalPair("Veli", "Ali", r))
    }

    @Test
    fun `tek yonlu karsitlik uyari uretir`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Veli"), m("Veli")))
        assertEquals(1, r.pairs.size)
        assertTrue(r.warnings.any { it.contains("tek yönlü") })
    }

    @Test
    fun `kendine karsitlik yok sayilir`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Ali")))
        assertTrue(r.pairs.isEmpty())
        assertTrue(r.warnings.any { it.contains("kendini karşıt") })
    }

    @Test
    fun `kadroda olmayan karsit uyari uretir ve yok sayilir`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Hayalet")))
        assertTrue(r.pairs.isEmpty())
        assertTrue(r.warnings.any { it.contains("kadroda yok") })
    }

    @Test
    fun `tavan asilirsa uyari, fazlasi kesilir`() {
        val adlar = (1..6).map { "U$it" }
        val r = Rivalry.resolve(listOf(m("Ali", *adlar.toTypedArray())) +
            adlar.map { m(it, "Ali") })
        // Ali'nin karşıtları tavanda kalır (4), ama diğerleri Ali'yi gösterir.
        assertTrue(r.warnings.any { it.contains("tavan") })
        assertTrue(r.pairs.count { it.challenger == "Ali" } <= Rivalry.MAX_RIVALS)
    }

    @Test
    fun `bos ad ve bos karsit sessizce atlanir`() {
        val r = Rivalry.resolve(listOf(TeamMember(name = ""), m("Ali", "", "  ")))
        assertTrue(r.pairs.isEmpty())
        assertTrue(r.warnings.isEmpty())
    }

    @Test
    fun `challengersOf hedefe karsi olanlari verir`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Veli"), m("Veli"), m("Can", "Veli")))
        assertEquals(listOf("Ali", "Can"), Rivalry.challengersOf("Veli", r))
    }

    @Test
    fun `ayni cift iki kez yazilirsa bir kez sayilir`() {
        val r = Rivalry.resolve(listOf(m("Ali", "Veli", "veli"), m("Veli", "Ali")))
        assertFalse(r.pairs.count { it.challenger == "Ali" && it.target == "Veli" } > 1)
    }
}
