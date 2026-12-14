package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Lider incelemesi — kabul, gerekçeli red, tur tavanı.**
 *
 * Korunan sözleşmeler:
 * 1. **Gerekçesiz red imkânsız** — "tekrar yap" tek başına turu boşa atar.
 * 2. Lider karar vermediyse **kabul edilmez** (`Exhausted`, "karar vermedi").
 * 3. Tur tavanı aşılırsa kabul gibi görünmez; "tur tükendi" yazar.
 */
class TeamReworkTest {

    @Test
    fun `an explicit KABUL is accepted`() {
        val p = TeamRework.parse("KABUL")
        assertNotNull(p)
        assertTrue(p!!.accept)
    }

    @Test
    fun `RED carries the reason that follows the marker`() {
        val p = TeamRework.parse("RED: app/X.kt:12 satırı yanlış, sayı uydurulmuş")
        assertNotNull(p)
        assertFalse(p!!.accept)
        assertTrue(p.reason.contains("satırı yanlış"))
    }

    @Test
    fun `a reply with no decision marker yields no decision, not a silent accept`() {
        assertNull(TeamRework.parse("Güzel görünüyor ama emin değilim."))
        assertNull(TeamRework.parse(""))
    }

    @Test
    fun `a decision without a reason cannot produce a reject`() {
        val p = TeamRework.parse("RED:   ")
        assertNotNull(p)
        assertFalse(p!!.accept)
        // Boş gerekçe: require fırlatır — gerekçesiz red kurulamaz.
        var firlatti = false
        try {
            TeamRework.decide("A", "teslim", p)
        } catch (e: IllegalArgumentException) {
            firlatti = true
        }
        assertTrue("gerekçesiz red reddedilmeli", firlatti)
    }

    @Test
    fun `a reject with a reason continues to the next round`() {
        val d = TeamRework.decide("A", "teslim", TeamRework.parse("RED: hatalı satır"), round = 0)
        assertTrue(d is TeamRework.Decision.Reject)
        assertEquals(1, (d as TeamRework.Decision.Reject).round)
    }

    @Test
    fun `the rework ceiling stops without pretending acceptance`() {
        val d = TeamRework.decide(
            "A", "teslim", TeamRework.parse("RED: hâlâ hatalı"),
            round = TeamRework.MAX_REWORK_ROUNDS,
        )
        assertTrue("tavan aşılınca tur açılmaz", d is TeamRework.Decision.Exhausted)
        // Kabul gibi görünmemeli.
        assertFalse(d is TeamRework.Decision.Accept)
    }

    @Test
    fun `no leader decision is exhausted with an explicit message`() {
        val d = TeamRework.decide("A", "teslim", parsed = null)
        assertTrue(d is TeamRework.Decision.Exhausted)
        assertTrue((d as TeamRework.Decision.Exhausted).lastReason.contains("karar vermedi"))
    }

    @Test
    fun `the rework instruction repeats the task and demands evidence`() {
        val s = TeamRework.reworkInstruction("kapi.py çalıştır", "12. satırda tip hatası")
        assertTrue(s.contains("kapi.py çalıştır"))
        assertTrue(s.contains("12. satırda tip hatası"))
        assertTrue("kanıt istenmeli", s.contains("Kanıt"))
    }

    @Test
    fun `summary counts every outcome`() {
        val d = listOf(
            TeamRework.Decision.Accept("A", "x"),
            TeamRework.Decision.Reject("B", "y", 1),
            TeamRework.Decision.Exhausted("C", "z", 2),
        )
        val s = TeamRework.summary(d)
        assertTrue(s.contains("1 kabul"))
        assertTrue(s.contains("1 geri gönderildi"))
        assertTrue(s.contains("1 tur tükendi"))
    }
}
