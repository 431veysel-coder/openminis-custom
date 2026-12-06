package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g75 · 2026-12-06] Canlı tur defteri — 13 vaka.
 *
 * Kullanıcının istediği döngü: *kim erken, kim geç, kim hiç gelmedi → buna göre
 * yeni görev çıkar.* Üç söz kilitleniyor:
 *  1. Tur, **çoğunluk gelince** kapanır (en yavaş üye turu belirlemez).
 *  2. Durum → **eylem taşıyan görev** (sorun değil, iş).
 *  3. Her şey yolundaysa **görev uydurulmaz**.
 */
class RoundLedgerTest {

    private val team = listOf("Ayşe", "Mehmet", "Zeynep", "Ali")

    private fun ledger() = RoundLedger(expected = team, quorum = 3, onTimeLimitMs = 45_000L)

    private fun fill(l: RoundLedger, round: Int, arrivals: Map<String, Long>, parseable: Boolean = true) {
        val r = l.round(round)
        r.open(0)
        arrivals.forEach { (m, at) -> r.record(RoundLedger.Answer(m, at, parseable = parseable)) }
    }

    @Test
    fun `cogunluk gelince tur kapanabilir`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 1000L, "Mehmet" to 2000L))
        assertFalse("2/4 çoğunluk değil", l.canClose(0))
        l.round(0).record(RoundLedger.Answer("Zeynep", 3000L))
        assertTrue("3/4 çoğunluk", l.canClose(0))
    }

    @Test
    fun `ilk cevaba yakin gelen erken sayilir`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 10_000L))
        // fast = 45000/3 = 15000
        assertEquals(RoundLedger.Arrival.EARLY, l.arrival(0, "Mehmet"))
    }

    @Test
    fun `sinir icinde gelen zamaninda`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 30_000L))
        assertEquals(RoundLedger.Arrival.ON_TIME, l.arrival(0, "Mehmet"))
    }

    @Test
    fun `sinirdan sonra gelen gec`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 50_000L))
        assertEquals(RoundLedger.Arrival.LATE, l.arrival(0, "Mehmet"))
    }

    @Test
    fun `hic gelmeyen cevapsiz`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L))
        assertEquals(RoundLedger.Arrival.ABSENT, l.arrival(0, "Ali"))
    }

    @Test
    fun `basarisiz cevap cevapsiz sayilir`() {
        val l = ledger()
        val r = l.round(0)
        r.open(0)
        r.record(RoundLedger.Answer("Ayşe", 0L, ok = false))
        assertEquals(RoundLedger.Arrival.ABSENT, l.arrival(0, "Ayşe"))
    }

    @Test
    fun `bekleyenler listelenir`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 100L))
        assertEquals(listOf("Zeynep", "Ali"), l.stillWaiting(0))
    }

    @Test
    fun `ozet yuzdeyi dogru verir`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 100L))
        val s = l.snapshot(0)
        assertEquals(4, s.expected)
        assertEquals(2, s.answered)
        assertEquals(50, s.percent)
        assertEquals(2, s.absent)
    }

    @Test
    fun `bos beklenti sifira bolmez`() {
        val l = RoundLedger(expected = emptyList(), quorum = 1)
        assertEquals(0, l.snapshot(0).percent)
    }

    @Test
    fun `cevapsiz uye icin model degistirme gorevi cikar`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 100L, "Zeynep" to 200L))
        val tasks = l.derive(0)
        val t = tasks.first { it.member == "Ali" }
        assertEquals(RoundLedger.FollowUpKind.RETRY_WITH_OTHER_MODEL, t.kind)
        assertTrue("görev başlığı eylem söylemeli", t.title.contains("tekrar sor"))
        assertTrue(t.why.isNotBlank())
    }

    @Test
    fun `gec gelen icin hizlandirma gorevi`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 60_000L, "Zeynep" to 61_000L))
        val kinds = l.derive(0).map { it.kind to it.member }
        assertTrue(kinds.contains(RoundLedger.FollowUpKind.SPEED_UP_MEMBER to "Mehmet"))
    }

    @Test
    fun `bicim kanit ve celiski gorevleri`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 100L, "Zeynep" to 200L, "Ali" to 300L))
        val tasks = l.derive(
            0,
            unparseableMembers = listOf("Mehmet"),
            contradictory = listOf("Alpine gömülü", "Alpine indiriliyor"),
            evidenceMissing = listOf("Zeynep"),
        )
        val kinds = tasks.map { it.kind }.toSet()
        assertTrue(kinds.containsAll(
            listOf(
                RoundLedger.FollowUpKind.FIX_REPLY_FORMAT,
                RoundLedger.FollowUpKind.DEMAND_EVIDENCE,
                RoundLedger.FollowUpKind.RESOLVE_CONFLICT,
            ),
        ))
        // Çelişki görevi üyeye bağlı değil (ekip işi).
        assertEquals(null, tasks.first { it.kind == RoundLedger.FollowUpKind.RESOLVE_CONFLICT }.member)
    }

    @Test
    fun `her sey yolundaysa gorev uydurulmaz`() {
        val l = ledger()
        fill(l, 0, mapOf("Ayşe" to 0L, "Mehmet" to 100L, "Zeynep" to 200L, "Ali" to 300L))
        assertTrue("boş liste de cevaptır", l.derive(0).isEmpty())
    }
}
