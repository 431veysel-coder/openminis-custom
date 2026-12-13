package com.openminis.app.agent.team

import com.openminis.app.agent.team.TeamPresets.Tier
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [2026-12-13] **Kademe çıkarımı — ölçülmüş aile tablosu.**
 *
 * ## Ölçülen arıza
 *
 * Eski `inferTier` model **adına** bakıyordu: `flash` görünce `FAST` diyordu.
 * 33 modelin hepsine gerçek istek atıldı; adında `flash` olan DeepSeek V4.1,
 * GLM 5.3 Flash, Qwen3.8 Flash ve Minimax M3.1 Flash **15-45 saniye** sürüyor —
 * yani "hızlı" değiller, yalnız adlarında flash var.
 *
 * Sonuç: 16 çalışan modelin **9'u** yanlış kademeye düştü ve eleştirmen,
 * sentezci, güvenlik, mimar, hata ayıklayıcı rollerinin hepsi tek sağlayıcıya
 * (NVIDIA NIM 1) gitti. "Çeşitlilik" görünen bir yanılsamaydı.
 *
 * ## Korunan sözleşme
 *
 * - 1M bağlamlı ana model (`deepseek-v4`) artık REASONING.
 * - Gerçekten hızlı olanlar (0.7-4.4 s ölçüldü) FAST kalır.
 * - Tanınmayan model "bilmiyorum" tarafına düşer (BALANCED), "en güçlü"ye değil.
 */
class TeamPresetsTierTest {

    @Test
    fun `deepseek is reasoning because it carries the long context roles`() {
        assertEquals(Tier.REASONING, TeamPresets.inferTier("deepseek-v4.1-flash"))
        assertEquals(Tier.REASONING, TeamPresets.inferTier("deepseek-ai/deepseek-v4.1-flash"))
    }

    @Test
    fun `a flash suffix alone no longer means fast`() {
        // Ölçüldü: qwen3.8-flash-next 14.7 s, minimax-m3.1-flash 12.7 s.
        assertEquals(Tier.BALANCED, TeamPresets.inferTier("qwen3.8-flash-next"))
        assertEquals(Tier.BALANCED, TeamPresets.inferTier("minimaxai/minimax-m3.1-flash"))
        assertEquals(Tier.BALANCED, TeamPresets.inferTier("z-ai/glm-5.3-flash"))
    }

    @Test
    fun `measured fast models stay fast`() {
        // Gemini 3.5 Flash Lite 0.7 s · Laguna 1.3 s · Lightning 4.4 s.
        assertEquals(Tier.FAST, TeamPresets.inferTier("gemini-3.5-flash-lite"))
        assertEquals(Tier.FAST, TeamPresets.inferTier("poolside/laguna-xs-2.1"))
        assertEquals(Tier.FAST, TeamPresets.inferTier("nvidia/nemotron-3.5-lightning-30b-a3b"))
    }

    @Test
    fun `kimi pro and nemotron ultra are reasoning`() {
        assertEquals(Tier.REASONING, TeamPresets.inferTier("moonshotai/kimi-k3.1-pro"))
        assertEquals(Tier.REASONING, TeamPresets.inferTier("nvidia/nemotron-3-ultra-550b-a55b"))
    }

    @Test
    fun `an unknown model falls to balanced, not to the strongest tier`() {
        assertEquals(Tier.BALANCED, TeamPresets.inferTier("bilinmeyen-model-9000"))
    }

    @Test
    fun `reasoning roles do not all collapse onto one supplier`() {
        // Regresyonun asıl görünür belirtisi buydu: seçim havuzunda farklı
        // ailelerden REASONING aday olmalı.
        val havuz = listOf(
            "nvidia/nemotron-3-ultra-550b-a55b",
            "moonshotai/kimi-k3.1-pro",
            "deepseek-v4.1-flash",
            "gemini-3.8-flash",
        )
        val reasoning = havuz.filter { TeamPresets.inferTier(it) == Tier.REASONING }
        assertEquals("dört adayın hepsi muhakeme olmalı", 4, reasoning.size)
    }
}
