package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Bağlam göstergesi — her yüzeyde tek hesap.**
 *
 * Kullanıcının isteği: *"'mini düşünüyor' yazısının hemen yanında yüzdelik işareti
 * ile görülmesi. %100 olunca model cevap veriyor; buranın takipli, korunaklı,
 * bekçili olması."*
 *
 * Korunan sözleşmeler:
 * 1. Pencere bilinmiyorsa yüzde `null` — `%0` demek "yer var" gibi okunur.
 * 2. Eşikler `ContextThresholds`'tan; ikinci bir set yok.
 * 3. Bant bir **tavsiye** taşır: "neden durdu" sorusu sorulmadan cevaplanır.
 */
class ContextGaugeTest {

    @Test
    fun `an unknown window yields no percentage`() {
        assertNull(ContextGauge.Reading(500, 0).percent)
        assertNull(ContextGauge.of(inputTokens = 100, outputTokens = 100, windowTokens = null))
        assertEquals("bağlam ölçülmedi", ContextGauge.Reading(500, 0).label())
    }

    @Test
    fun `no usage at all is unmeasured, not zero`() {
        assertNull(ContextGauge.of(null, null, 200_000))
    }

    @Test
    fun `the percentage matches the shared thresholds`() {
        // 70% uyarı, 80% dar, 90% kritik — ContextThresholds ile aynı.
        assertEquals(ContextGauge.Band.NORMAL, ContextGauge.Reading(100_000, 200_000).band)
        assertEquals(ContextGauge.Band.WARNING, ContextGauge.Reading(140_000, 200_000).band)
        assertEquals(ContextGauge.Band.TIGHT, ContextGauge.Reading(162_000, 200_000).band)
        assertEquals(ContextGauge.Band.CRITICAL, ContextGauge.Reading(185_000, 200_000).band)
    }

    @Test
    fun `the percent number is what the user sees next to the thinking line`() {
        assertEquals(72, ContextGauge.Reading(144_000, 200_000).percent)
        assertEquals("%72 · 144k/200k", ContextGauge.Reading(144_000, 200_000).label())
    }

    @Test
    fun `millions are shortened so the row does not overflow`() {
        assertEquals("1.0M", ContextGauge.Reading(0, 0).kisa(1_048_576))
        assertEquals("200k", ContextGauge.Reading(0, 0).kisa(200_000))
    }

    @Test
    fun `every band carries advice so the user never has to ask why it stopped`() {
        ContextGauge.Band.entries.forEach {
            val r = when (it) {
                ContextGauge.Band.CRITICAL -> ContextGauge.Reading(195_000, 200_000)
                ContextGauge.Band.TIGHT -> ContextGauge.Reading(170_000, 200_000)
                ContextGauge.Band.WARNING -> ContextGauge.Reading(150_000, 200_000)
                else -> ContextGauge.Reading(10_000, 200_000)
            }
            assertTrue("tavsiye boş: $it", r.advice().isNotBlank())
        }
        assertTrue(ContextGauge.Reading(199_000, 200_000).advice().contains("devir"))
    }

    @Test
    fun `of sums input and output because the window holds both`() {
        val r = ContextGauge.of(inputTokens = 1_000, outputTokens = 500, windowTokens = 10_000)
        assertNotNull(r)
        assertEquals(1_500, r!!.usedTokens)
    }

    @Test
    fun `a team reports its worst context, not its average`() {
        // Ortalama %40, bir üye %95'teyse ekip durur — ortalama bunu gizler.
        val en = ContextGauge.worst(
            listOf(
                ContextGauge.Reading(20_000, 200_000),
                ContextGauge.Reading(190_000, 200_000),
                ContextGauge.Reading(30_000, 200_000),
            ),
        )
        assertEquals(190_000, en!!.usedTokens)
        assertEquals(ContextGauge.Band.CRITICAL, en.band)
    }

    @Test
    fun `line is honest when nothing was measured`() {
        assertEquals("bağlam ölçülmedi", ContextGauge.line(null))
        assertTrue(ContextGauge.line(ContextGauge.Reading(150_000, 200_000)).contains("uyarı"))
    }

    @Test
    fun `worst of an empty list is null, not a fabricated reading`() {
        assertNull(ContextGauge.worst(emptyList()))
    }
}
