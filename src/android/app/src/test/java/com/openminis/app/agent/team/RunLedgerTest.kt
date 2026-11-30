package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8 · 2026-11-30 — `RunLedger`: **tavan aşılınca durur ve nedenini yazar**.
 *
 * Dokuz vaka; üçü asıl sözleşmeyi kilitliyor:
 *  - tavan **sonradan** tespit edilir (çağrı yapılmadan jeton bilinmez),
 *    ama bir **sonraki** çağrı engellenir;
 *  - uyarı **bir kez** döner (her turda tekrar eden uyarı gürültüdür);
 *  - durduktan sonra `charge` yine `STOP` der ve **harcamayı artırmaz**.
 */
class RunLedgerTest {

    private fun ledger(ceiling: Int = 1000) = RunLedger(ceiling = ceiling)

    @Test
    fun `bos defter sifirdan baslar`() {
        val l = ledger()
        assertEquals(0, l.spent)
        assertEquals(1000, l.remaining())
        assertFalse(l.stopped)
        assertEquals(RunLedger.State.OK, l.charge(RunLedger.Spend(100)).state)
        assertEquals(100, l.spent)
    }

    @Test
    fun `esik altinda uyari yok`() {
        val l = ledger()
        l.charge(RunLedger.Spend(500))
        assertEquals(RunLedger.State.OK, l.charge(RunLedger.Spend(100)).state)
    }

    @Test
    fun `esik gecildiginde bir kez uyarir`() {
        val l = ledger()
        val first = l.charge(RunLedger.Spend(850, by = "Bora"))
        assertEquals(RunLedger.State.WARN, first.state)
        assertTrue(first.reason.contains("85"))
        assertTrue(first.reason.contains("Bora"))
        // İkinci harcama uyarıyı TEKRAR etmez.
        val second = l.charge(RunLedger.Spend(50))
        assertEquals(RunLedger.State.OK, second.state)
        assertEquals("", second.reason)
    }

    @Test
    fun `tavan asilinca durur ve sebep bos kalmiyor`() {
        val l = ledger()
        val d = l.charge(RunLedger.Spend(1000))
        assertEquals(RunLedger.State.STOP, d.state)
        assertTrue(d.reason.isNotBlank())
        assertTrue(l.stopped)
        assertEquals(0, l.remaining())
    }

    @Test
    fun `durduktan sonra harcama artmaz`() {
        val l = ledger()
        l.charge(RunLedger.Spend(1000))
        val d = l.charge(RunLedger.Spend(500))
        assertEquals(RunLedger.State.STOP, d.state)
        assertEquals(1000, l.spent)
    }

    @Test
    fun `tavani asan tek cagri sonradan tespit edilir`() {
        val l = ledger()
        // Gerçek hayat: bir çağrının maliyeti tavanı aşabilir; o çağrı geri
        // alınamaz, o yüzden aşım sonradan görülür ve SONRAKİ çağrı engellenir.
        val d = l.charge(RunLedger.Spend(1500))
        assertEquals(RunLedger.State.STOP, d.state)
        assertEquals(1500, l.spent)
        assertFalse(l.canSpend(1))
    }

    @Test
    fun `on kontrol tahmini harcamayi dogrular`() {
        val l = ledger()
        l.charge(RunLedger.Spend(700))
        assertTrue(l.canSpend(300))
        assertFalse(l.canSpend(301))
    }

    @Test
    fun `sifir ya da negatif harcama sayaci bozmaz`() {
        val l = ledger()
        l.charge(RunLedger.Spend(0))
        l.charge(RunLedger.Spend(-50))
        assertEquals(0, l.spent)
    }

    @Test
    fun `tavani olmayan defter kurulamaz`() {
        val err = runCatching { RunLedger(ceiling = 0) }.exceptionOrNull()
        assertTrue(err is IllegalArgumentException)
    }
}
