package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Bağlam bütçesi — ölçülmüş katsayılar.**
 *
 * Kaynak ölçüm (aynı model, çıktı 16 jeton, değişen girdi):
 * 288→3.8 s · 1 591→4.0 s · 6 075→11.1 s · 30 336→25.7 s · 70 064→34.3 s.
 * Çıktı tarafı: 329 jeton üretimi 40.0 s (~120 ms/jeton).
 *
 * Korunan sözleşme: **çıktı jetonu girdiden çok daha pahalı.** Gecikmeyi
 * düşürmenin kolu "daha az üret", "daha az oku" değil.
 */
class ContextBudgetTest {

    @Test
    fun `an output token costs far more than an input token`() {
        assertTrue(
            "ölçüm: çıktı jetonu ~250× pahalı",
            ContextBudget.MS_PER_OUTPUT_TOKEN > ContextBudget.MS_PER_INPUT_TOKEN * 100,
        )
    }

    @Test
    fun `the estimate matches the measured points within tolerance`() {
        // Ölçülen noktalar (girdi jetonu, süre sn). Tolerans %60: kuyruk gürültüsü
        // 7.1 s ↔ 15.2 s arasında salındı, tek sayı zaten yanıltıcı.
        val noktalar = listOf(288 to 3.8, 1591 to 4.0, 6075 to 11.1, 30336 to 25.7, 70064 to 34.3)
        noktalar.forEach { (jeton, sn) ->
            val tahmin = ContextBudget.expectedMs(jeton, 16) / 1000.0
            val oran = tahmin / sn
            assertTrue(
                "girdi $jeton: tahmin %.1f s, ölçüm %.1f s (oran %.2f)".format(tahmin, sn, oran),
                oran in 0.4..1.6,
            )
        }
    }

    @Test
    fun `token estimate uses the measured characters per token`() {
        // Ölçüldü: ~3.4 karakter/jeton. 34 000 karakter ≈ 10 000 jeton.
        assertEquals(10_000, ContextBudget.estimateTokens(34_000))
        assertTrue(ContextBudget.estimateTokens(3_400) == 1_000)
    }

    @Test
    fun `describe is a band, not a single number`() {
        val s = ContextBudget.describe(30_000, 300)
        assertTrue("bant gösterilmeli: $s", s.contains("kötü durumda"))
    }
}
