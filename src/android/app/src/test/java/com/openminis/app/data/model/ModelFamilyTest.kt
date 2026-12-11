package com.openminis.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [p19] Model ailesi — 14 vaka.
 *
 * Ölçülen arıza: aynı soru ("bu model hangi aile") altı dosyada ayrı ayrı
 * prefix kuralıyla cevaplanıyordu ve üçü farklı cevap verebiliyordu.
 */
class ModelFamilyTest {

    @Test
    fun `bilinen aileler taninir`() {
        assertEquals(ModelFamily.Family.ANTHROPIC, ModelFamily.of("claude-sonnet-4-5"))
        assertEquals(ModelFamily.Family.OPENAI, ModelFamily.of("gpt-5.3-codex"))
        assertEquals(ModelFamily.Family.GOOGLE, ModelFamily.of("gemini-2.5-pro"))
        assertEquals(ModelFamily.Family.XAI, ModelFamily.of("grok-4"))
        assertEquals(ModelFamily.Family.DEEPSEEK, ModelFamily.of("deepseek-v4"))
        assertEquals(ModelFamily.Family.QWEN, ModelFamily.of("qwen3-max"))
        assertEquals(ModelFamily.Family.KIMI, ModelFamily.of("kimi-k2"))
        assertEquals(ModelFamily.Family.ZHIPU, ModelFamily.of("glm-4.6"))
        assertEquals(ModelFamily.Family.META, ModelFamily.of("llama-4-70b"))
        assertEquals(ModelFamily.Family.MISTRAL, ModelFamily.of("mistral-large"))
    }

    @Test
    fun `o-serisi openai ama openrouter degil`() {
        // Ölçülen tuzak: eski kural `contains("o3")` idi ve "openrouter/..."
        // gibi bir yolda kazara eşleşebiliyordu.
        assertEquals(ModelFamily.Family.OPENAI, ModelFamily.of("o3-mini"))
        assertEquals(ModelFamily.Family.OPENAI, ModelFamily.of("o4"))
        assertEquals(ModelFamily.Family.OPENAI, ModelFamily.of("o1"))
        assertEquals(ModelFamily.Family.UNKNOWN, ModelFamily.of("openrouter-xyz"))
    }

    @Test
    fun `vendor yolu son parcadan cozulur`() {
        assertEquals(ModelFamily.Family.ANTHROPIC,
            ModelFamily.of("openrouter/anthropic/claude-3.5-sonnet"))
        assertEquals(ModelFamily.Family.GOOGLE,
            ModelFamily.of("google/gemini-2.5-flash"))
    }

    @Test
    fun `taninmayan uydurulmaz`() {
        assertEquals(ModelFamily.Family.UNKNOWN, ModelFamily.of("benim-ozel-modelim"))
        assertEquals(ModelFamily.Family.UNKNOWN, ModelFamily.of(null))
        assertEquals(ModelFamily.Family.UNKNOWN, ModelFamily.of("   "))
    }

    @Test
    fun `saglayici daha guclu sinyal`() {
        // Aynı model farklı sağlayıcıdan gelebilir; sağlayıcı kimliği önce gelir.
        assertEquals(ModelFamily.Family.ANTHROPIC,
            ModelFamily.of("anthropic_main", "gpt-4o"))
        assertEquals(ModelFamily.Family.OPENAI,
            ModelFamily.of("openai_main", "gpt-4o"))
        // Sağlayıcı tanınmıyorsa model kimliğine düşer.
        assertEquals(ModelFamily.Family.OPENAI,
            ModelFamily.of("bilinmeyen", "gpt-4o"))
    }

    @Test
    fun `ayni lehce yalniz ayni ailede`() {
        assertTrue(ModelFamily.sharesDialect("claude-opus-4", "claude-sonnet-4-5"))
        assertFalse(ModelFamily.sharesDialect("claude-opus-4", "gpt-5"))
        // Tanınmayan iki kimlik aynı aile sayılmaz (uydurma yok).
        assertFalse(ModelFamily.sharesDialect("x-model", "y-model"))
    }
}
