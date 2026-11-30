package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F6 · 2026-11-30] Ölçek kararı: ısı × RAM × ağ → dalga/tur + **gerekçe**.
 *
 * Plan 12 vaka istiyordu; burada 14 var. Asıl sınanan şey sayı değil,
 * **her kararın bir sebep cümlesi taşıması** — sebepsiz küçülme, kullanıcıya
 * "konsey bozuk" dedirtir.
 */
class CouncilScalingTest {

    private fun sig(
        thermal: CouncilScaling.Thermal = CouncilScaling.Thermal.NONE,
        network: CouncilScaling.Network = CouncilScaling.Network.WIFI,
        totalRamMb: Int = 8192,
        freeRamMb: Int = 4096,
        lowRam: Boolean = false,
    ) = CouncilScaling.Signals(
        isLowRamDevice = lowRam,
        totalRamMb = totalRamMb,
        freeRamMb = freeRamMb,
        thermal = thermal,
        network = network,
    )

    @Test
    fun kritik_isi_tek_uyeye_indirir() {
        val d = CouncilScaling.decide(sig(thermal = CouncilScaling.Thermal.CRITICAL))
        assertEquals(1, d.budget.waveSize)
        assertEquals(1, d.budget.maxRounds)
        assertEquals("thermal:critical", d.cappedBy)
        assertTrue(d.reason.isNotBlank())
    }

    @Test
    fun siddetli_isi_ikiliye_indirir_ram_buyuk_olsa_bile() {
        val d = CouncilScaling.decide(sig(thermal = CouncilScaling.Thermal.SEVERE, totalRamMb = 12_288))
        assertEquals(2, d.budget.waveSize)
        assertEquals("thermal:severe", d.cappedBy)
    }

    @Test
    fun orta_isi_tavani_DEGISTIRMEZ() {
        val d = CouncilScaling.decide(sig(thermal = CouncilScaling.Thermal.MODERATE, totalRamMb = 12_288))
        assertEquals("ram:large", d.cappedBy)
    }

    @Test
    fun bos_ram_esigin_altinda_uyeler_sirayla() {
        val d = CouncilScaling.decide(sig(freeRamMb = 450))
        assertEquals(1, d.budget.waveSize)
        assertEquals("ram:floor", d.cappedBy)
        assertTrue("sebep boş RAM'i anmalı", d.reason.contains("450"))
    }

    @Test
    fun tam_esikte_bellek_kurali_devreye_girmez() {
        val d = CouncilScaling.decide(sig(freeRamMb = CouncilScaling.FREE_RAM_FLOOR_MB))
        assertTrue("eşik dahil değil, altı sıkışık", d.cappedBy != "ram:floor")
    }

    @Test
    fun dusuk_ramli_cihaz_iki_serli() {
        val d = CouncilScaling.decide(sig(lowRam = true, totalRamMb = 12_288))
        assertEquals(2, d.budget.waveSize)
        assertEquals("ram:lowdevice", d.cappedBy)
    }

    @Test
    fun kucuk_ram_iki_serli() {
        val d = CouncilScaling.decide(sig(totalRamMb = 3000))
        assertEquals("ram:small", d.cappedBy)
    }

    @Test
    fun mobil_ag_dortlu_ve_uc_tur() {
        val d = CouncilScaling.decide(sig(network = CouncilScaling.Network.CELLULAR, totalRamMb = 12_288))
        assertEquals(4, d.budget.waveSize)
        assertEquals(3, d.budget.maxRounds)
        assertEquals("network:cellular", d.cappedBy)
        assertTrue("429 gerekçesi yazılmalı", d.reason.contains("429"))
    }

    @Test
    fun OTHER_agi_mobil_gibi_ele_alinir() {
        val d = CouncilScaling.decide(sig(network = CouncilScaling.Network.OTHER))
        assertEquals("network:cellular", d.cappedBy)
    }

    @Test
    fun buyuk_cihaz_wifi_derin() {
        val d = CouncilScaling.decide(sig(totalRamMb = 11_200))
        assertEquals(4, d.budget.waveSize)
        assertEquals(4, d.budget.maxRounds)
        assertEquals("ram:large", d.cappedBy)
    }

    @Test
    fun tipik_cihaz_dengeli() {
        val d = CouncilScaling.decide(sig(totalRamMb = 6144))
        assertEquals(3, d.budget.waveSize)
        assertEquals("ram:typical", d.cappedBy)
    }

    @Test
    fun her_karar_sebep_ve_etiket_tasir() {
        val cases = CouncilScaling.Thermal.entries.flatMap { t ->
            listOf(
                sig(thermal = t),
                sig(thermal = t, network = CouncilScaling.Network.CELLULAR),
                sig(thermal = t, lowRam = true),
                sig(thermal = t, freeRamMb = 100),
            )
        }
        cases.forEach { s ->
            val d = CouncilScaling.decide(s)
            assertTrue("sebep boş olamaz: $s", d.reason.isNotBlank())
            assertTrue("etiket boş olamaz: $s", d.label.isNotBlank())
            assertTrue("dalga 1..5", d.budget.waveSize in 1..CouncilBudget.MAX_WAVE)
            assertTrue("tur ≥1", d.budget.maxRounds >= 1)
        }
    }

    @Test
    fun ekip_tavani_24_ve_asim_reddedilir_sebebiyle() {
        assertNull(CouncilScaling.teamSizeRefusal(24))
        assertNull(CouncilScaling.teamSizeRefusal(6))
        val refusal = CouncilScaling.teamSizeRefusal(25)
        assertNotNull(refusal)
        assertTrue(refusal!!.contains("25"))
        assertTrue(refusal.contains("24"))
        assertTrue("tek üye reddedilir", CouncilScaling.teamSizeRefusal(1) != null)
    }

    @Test
    fun suru_isci_tavani_12() {
        assertNull(CouncilScaling.swarmRefusal(12))
        assertNotNull(CouncilScaling.swarmRefusal(13))
        assertNotNull(CouncilScaling.swarmRefusal(0))
        assertTrue(CouncilScaling.swarmRefusal(13)!!.contains("13"))
    }
}
