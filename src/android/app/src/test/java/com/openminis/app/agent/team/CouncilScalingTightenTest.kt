package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F6 · 2026-11-30] `CouncilScaling.tighten` — **kararı üretim yoluna bağlayan**
 * halka.
 *
 * Neden ayrı test: `decide` bir tablo döndürüyor ama tek başına hiçbir şeyi
 * değiştirmiyordu (ölü kod). Buradaki 6 vaka, birleştirmenin üç özelliğini
 * kilitliyor:
 *
 *  1. yalnız **küçültür** (cihaz sınıfı + anlık sinyal arasından en kısıtlayıcı);
 *  2. küçültme olmadığında **aynı nesneyi** döndürür (gerekçe metni şişmez);
 *  3. küçültme olduğunda **sebep eklenir**, sessiz kalmaz (İ4 ruhu).
 */
class CouncilScalingTightenTest {

    private fun base(wave: Int, rounds: Int) = CouncilPolicy.Preset(
        budget = CouncilBudget(maxRounds = rounds, waveSize = wave),
        label = "Derin",
        reason = "Cihaz 12000 MB RAM → 4 üye, 4 tur.",
    )

    @Test
    fun `wifi buyuk cihaz dokunulmaz - ayni nesne doner`() {
        val b = base(wave = 4, rounds = 4)
        val out = CouncilScaling.tighten(
            b,
            CouncilScaling.Signals(totalRamMb = 12000, network = CouncilScaling.Network.WIFI),
        )
        assertEquals(b, out)
        assertTrue(out.reason == b.reason)
    }

    @Test
    fun `mobil ag turu 3e indirir, dalgayi degil`() {
        val b = base(wave = 4, rounds = 4)
        val out = CouncilScaling.tighten(
            b,
            CouncilScaling.Signals(totalRamMb = 12000, network = CouncilScaling.Network.CELLULAR),
        )
        assertEquals(4, out.budget.waveSize)
        assertEquals(3, out.budget.maxRounds)
        assertTrue(out.reason.contains("Mobil"))
    }

    @Test
    fun `bilinmeyen tasima mobil gibi sayilir`() {
        val out = CouncilScaling.tighten(
            base(wave = 4, rounds = 4),
            CouncilScaling.Signals(totalRamMb = 12000, network = CouncilScaling.Network.OTHER),
        )
        assertEquals(3, out.budget.maxRounds)
    }

    @Test
    fun `bos ram 600 esiginin altinda uyeler siraya girer`() {
        val out = CouncilScaling.tighten(
            base(wave = 4, rounds = 4),
            CouncilScaling.Signals(totalRamMb = 12000, freeRamMb = 400),
        )
        assertEquals(1, out.budget.waveSize)
        assertEquals("ram:floor", CouncilScaling.decide(
            CouncilScaling.Signals(totalRamMb = 12000, freeRamMb = 400),
        ).cappedBy)
        assertTrue(out.reason.contains("eşik"))
    }

    @Test
    fun `taban zaten kucukse buyutmez`() {
        // Isı yüzünden taban 1'e inmiş; Wi-Fi + bol RAM onu GERİ BÜYÜTEMEZ.
        val b = base(wave = 1, rounds = 2)
        val out = CouncilScaling.tighten(
            b,
            CouncilScaling.Signals(totalRamMb = 16000, freeRamMb = 8000),
        )
        assertEquals(1, out.budget.waveSize)
        assertEquals(2, out.budget.maxRounds)
        assertEquals(b, out)
    }

    @Test
    fun `etiket iki sebebi birden tasir - kullanici hangi sinyal kesti gorur`() {
        val out = CouncilScaling.tighten(
            base(wave = 4, rounds = 4),
            CouncilScaling.Signals(totalRamMb = 12000, network = CouncilScaling.Network.CELLULAR),
        )
        assertTrue(out.label.contains("Derin"))
        assertTrue(out.label.contains("Mobil"))
    }
}
