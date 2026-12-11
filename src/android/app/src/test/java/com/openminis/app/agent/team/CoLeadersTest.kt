package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [p21] İki ortak — 8 vaka, saf (ağ yok).
 *
 * Kullanıcının tarifi: "lider tek başına yetişmiyor; ikinci ortak lazım;
 * görevleri denetlemeli ve aralarında bölüşmeli."
 */
class CoLeadersTest {

    @Test
    fun `ikinci ortak yoksa hepsi liderde`() {
        assertEquals(CoLeaders.Role.LEAD, CoLeaders.ownerOf(0, hasCoLead = false))
        assertEquals(CoLeaders.Role.LEAD, CoLeaders.ownerOf(7, hasCoLead = false))
    }

    @Test
    fun `iki ortak sirayla yurutur`() {
        assertEquals(CoLeaders.Role.LEAD, CoLeaders.ownerOf(0, hasCoLead = true))
        assertEquals(CoLeaders.Role.CO_LEAD, CoLeaders.ownerOf(1, hasCoLead = true))
        assertEquals(CoLeaders.Role.LEAD, CoLeaders.ownerOf(2, hasCoLead = true))
    }

    @Test
    fun `bolusum dengeli`() {
        val d = CoLeaders.divide(6, hasCoLead = true)
        assertEquals(6, d.size)
        assertEquals(3, d.values.count { it == CoLeaders.Role.LEAD })
        assertEquals(3, d.values.count { it == CoLeaders.Role.CO_LEAD })
    }

    @Test
    fun `tek adimda bile bolusum coker degil`() {
        val d = CoLeaders.divide(1, hasCoLead = true)
        assertEquals(mapOf(0 to CoLeaders.Role.LEAD), d)
        // Boş plan: kimse yok, çökme yok.
        assertTrue(CoLeaders.divide(0, hasCoLead = true).isEmpty())
    }

    @Test
    fun `onay yurur`() {
        val r = CoLeaders.Review(approved = true)
        assertTrue(r.valid())
        assertEquals(CoLeaders.Action.PROCEED, CoLeaders.nextAction(r, round = 0))
    }

    @Test
    fun `gerekcesiz veto GECERSIZ`() {
        // Sessiz veto = sessiz kayıp. Onay sayılır ve günlüğe yazılır.
        val r = CoLeaders.Review(approved = false, reason = "  ")
        assertFalse(r.valid())
        assertEquals(CoLeaders.Action.PROCEED_INVALID_REVIEW,
            CoLeaders.nextAction(r, round = 0))
    }

    @Test
    fun `gerekceli veto yeniden planlatir sonra yurur`() {
        val r = CoLeaders.Review(approved = false, reason = "2. adım ölçülemez")
        assertTrue(r.valid())
        assertEquals(CoLeaders.Action.REPLAN, CoLeaders.nextAction(r, round = 0))
        assertEquals(CoLeaders.Action.REPLAN, CoLeaders.nextAction(r, round = 1))
        // Tavan aşıldı: plan yürür ama anlaşmazlık rapora girer. Sonsuz tur yok.
        assertEquals(CoLeaders.Action.PROCEED_WITH_DISSENT,
            CoLeaders.nextAction(r, round = CoLeaders.MAX_REVIEW_ROUNDS))
    }
}
