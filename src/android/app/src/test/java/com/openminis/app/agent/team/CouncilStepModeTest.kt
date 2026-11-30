package com.openminis.app.agent.team

import kotlinx.coroutines.async
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F6 · 2026-11-30] Adım modu.
 *
 * Planın kabul ölçütü üç şey istiyor ve üçü de burada:
 *  (1) adım modunda koşu **tek başına ilerlemez** (10 dakika beklense aynı yerde),
 *  (2) her ▶ **tam bir adım** ilerletir,
 *  (3) "tümünü bitir" bekleyen adımı uyandırır ve otomatiğe geçer.
 */
class CouncilStepModeTest {

    @Test
    fun otomatik_modda_kapi_BEKLEMEZ() = runTest {
        val c = StepController(CouncilMode.AUTO)
        // Askıda kalmamalı: dönerse geçti. `withTimeout` yerine doğrudan çağrı,
        // çünkü bekleyen bir süspansiyon testi zaman aşımına düşürür.
        val n = c.gate()
        assertNull("otomatik modda adım numarası yok", n)
        assertEquals(0, c.stepsTaken)
    }

    @Test
    fun adim_modunda_kapi_KENDILIGINDEN_ILERLEMEZ() = runTest {
        val c = StepController(CouncilMode.STEP)
        val job = async { c.gate() }
        advanceUntilIdle()
        assertTrue("izin verilmeden adım tamamlanmamalı", job.isActive)
        // ▶
        c.next()
        advanceUntilIdle()
        assertTrue("izin sonrası tamamlanmalı", job.isCompleted)
        assertEquals(1, c.stepsTaken)
        assertEquals(1, job.await())
    }

    @Test
    fun her_iz_bir_TAM_adim() = runTest {
        val c = StepController(CouncilMode.STEP)
        repeat(3) { i ->
            val job = async { c.gate() }
            advanceUntilIdle()
            assertTrue("adım ${i + 1} beklemede olmalı", job.isActive)
            c.next()
            advanceUntilIdle()
            assertEquals(i + 1, job.await())
        }
        assertEquals(3, c.stepsTaken)
    }

    @Test
    fun tumunu_bitir_bekleyen_adimi_UYANDIRIR_ve_otomatiğe_doner() = runTest {
        val c = StepController(CouncilMode.STEP)
        val waiting = async { c.gate() }
        advanceUntilIdle()
        assertTrue(waiting.isActive)
        c.runAll()
        advanceUntilIdle()
        // Bekleyen adım uyanır ama "tümünü bitir" geldiği için numaralanmaz.
        assertNull("otomatikleşen adım numaralanmaz", waiting.await())
        assertEquals(0, c.stepsTaken)
        // Sonraki adımlar hiç beklemez.
        assertNull(c.gate())
        assertEquals(CouncilMode.AUTO, c.mode)
    }

    @Test
    fun duraklat_otomotigi_adima_cevirir_ve_iz_adimi_sayar() = runTest {
        val c = StepController(CouncilMode.AUTO)
        c.pause()
        assertEquals(CouncilMode.STEP, c.mode)
        val job = async { c.gate() }
        advanceUntilIdle()
        assertTrue("duraklatıldıktan sonra beklemeli", job.isActive)
        // ▶ duraklatılmış koşuyu BİR adım ilerletir ve numaralar.
        c.next()
        advanceUntilIdle()
        assertEquals(1, job.await())
    }

    @Test
    fun resume_bekleyeni_acmaz_sonraki_adimlari_ise_bekletmez() = runTest {
        val c = StepController(CouncilMode.STEP)
        val stuck = async { c.gate() }
        advanceUntilIdle()
        assertTrue(stuck.isActive)
        // `resume()` yalnız modu çevirir: askıdaki adım kendi iznini bekler.
        // Bu bilinçli: modu çevirmek, o an bekleyen işi "yaptı" saymamalı.
        c.resume()
        advanceUntilIdle()
        assertTrue("resume tek başına bekleyeni açmamalı", stuck.isActive)
        c.next()
        advanceUntilIdle()   // otomatiğe dönmüş → numaralanmaz
        assertNull(stuck.await())
        // Ve sonraki adımlar hiç beklemez.
        assertNull(c.gate())
        assertEquals(CouncilMode.AUTO, c.mode)
    }

    @Test
    fun iki_iz_iki_adim_acar() = runTest {
        val c = StepController(CouncilMode.STEP)
        // Ekran iki kez basıldı diyelim: iki iz birikir, iki adım açılır.
        c.next()
        c.next()
        assertEquals(1, c.gate())
        assertEquals(2, c.gate())
        assertEquals(2, c.stepsTaken)
        // Üçüncü adım izin yok: bekler.
        val third = async { c.gate() }
        advanceUntilIdle()
        assertTrue("üçüncü adım izinsiz geçmemeli", third.isActive)
        // runTest, bitmemiş coroutine bırakırsa hata verir (UncompletedCoroutines
        // Error). Bekleyen adımı kapatmak testin sorumluluğu.
        third.cancel()
    }
}
