// ============================================================================
//  OpenMinis City — Uzmanlık kataloğu testleri (JUnit4, saf çekirdek)
// ============================================================================
package com.openminis.app.city

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CityExpertiseTest {

    private fun card(id: String, name: String = "", caps: Set<ModelCapability> = emptySet()) =
        ModelCard(id = ModelId(id), provider = ProviderKind.OTHER, name = name.ifBlank { id }, capabilities = caps)

    @Test
    fun `gorsel ve ses modelleri kendi alanina duser`() {
        assertEquals(Domain.IMAGE_GEN, ExpertiseBook.of("black-forest-labs/flux.1-dev").primary)
        assertEquals(Domain.IMAGE_EDIT, ExpertiseBook.of("qwen/qwen-image-edit").primary)
        assertEquals(Domain.IMAGE_GEN, ExpertiseBook.of("qwen/qwen-image").primary)
        assertEquals(Domain.IMAGE_GEN, ExpertiseBook.of("gemini-nano-banana-3").primary)
        assertEquals(Domain.MUSIC, ExpertiseBook.of("lyria-4").primary)
        assertEquals(Domain.TTS, ExpertiseBook.of("gemini-3.8-flash-tts").primary)
        assertEquals(Domain.STT, ExpertiseBook.of("openai/whisper-large-v3").primary)
        assertEquals(Domain.OCR, ExpertiseBook.of("dots-ocr").primary)
        assertEquals(Domain.SEARCH, ExpertiseBook.of("qwen3-embedding-8b").primary)
        assertEquals(Domain.SEARCH, ExpertiseBook.of("qwen3-reranker-8b").primary)
        assertEquals(Domain.SAFETY, ExpertiseBook.of("meta/llama-guard-4-12b").primary)
        assertEquals(Domain.WORLD, ExpertiseBook.of("nvidia/cosmos-reason2-8b").primary)
        assertTrue(ExpertiseBook.of("nvidia/cosmos-transfer2_5-2b").has(Domain.VIDEO))
    }

    @Test
    fun `sohbet ve kod aileleri dogru alanlara duser`() {
        assertEquals(Domain.WRITING, ExpertiseBook.of("claude-opus-5-5").primary)
        assertTrue(ExpertiseBook.of("claude-opus-5-5").has(Domain.CODING))
        assertEquals(Domain.CODING, ExpertiseBook.of("deepseek-v4.1-flash").primary)
        assertEquals(Domain.REASONING, ExpertiseBook.of("kimi-k3.1-pro").primary)
        assertEquals(Domain.CODING, ExpertiseBook.of("bigcode/starcoder2-15b").primary)
        assertEquals(Domain.TRANSLATION, ExpertiseBook.of("nvidia/riva-translate-4b-instruct-v2").primary)
    }

    @Test
    fun `yetenek alani kaniti kimlik yoksa da alan verir`() {
        val ex = ExpertiseBook.of("bilinmeyen-model-x", "Bilinmeyen", setOf(ModelCapability.VISION, ModelCapability.CODING))
        assertTrue(ex.has(Domain.VISION))
        val hit = ex.hits.first { it.domain == Domain.VISION }
        assertEquals(ExpertiseBasis.MODALITY, hit.basis)
        assertTrue(hit.why.contains("vision"))
    }

    @Test
    fun `hic eslesmeyen model bos uzmanlik doner uydurma yok`() {
        val ex = ExpertiseBook.of("mystery-1", "Mystery")
        assertTrue(ex.hits.isEmpty())
        assertNull(ex.primary)
        assertEquals(0, ExpertiseBook.fitScore(ex, RoleFamily.DESIGN))
    }

    @Test
    fun `rol ailesi gorev alanlari dogru`() {
        assertTrue(Domain.IMAGE_GEN in ExpertiseBook.dutyOf(RoleFamily.DESIGN))
        assertEquals(Domain.CODING, ExpertiseBook.dutyOf(RoleFamily.ENGINEERING).first())
        assertEquals(Domain.SAFETY, ExpertiseBook.dutyOf(RoleFamily.SECURITY).first())
        RoleFamily.entries.forEach { assertTrue(ExpertiseBook.dutyOf(it).isNotEmpty()) }
    }

    @Test
    fun `fitScore gorsel modeli tasarim rolunde yuksek muhendislikte dusuk`() {
        val img = ExpertiseBook.of("qwen/qwen-image")
        assertTrue(ExpertiseBook.fitScore(img, RoleFamily.DESIGN) > ExpertiseBook.fitScore(img, RoleFamily.ENGINEERING))
        val claude = ExpertiseBook.of("claude-sonnet-5")
        assertTrue(ExpertiseBook.fitScore(claude, RoleFamily.ENGINEERING) > ExpertiseBook.fitScore(claude, RoleFamily.DESIGN))
    }

    @Test
    fun `modelsIn alana gore suzer ve siraya dizer`() {
        val models = listOf(card("qwen/qwen-image"), card("claude-sonnet-5"), card("dots-ocr"))
        val design = ExpertiseBook.modelsIn(Domain.IMAGE_GEN, models)
        assertEquals(1, design.size)
        assertEquals("qwen/qwen-image", design.first().first.id.value)
        assertTrue(ExpertiseBook.modelsIn(Domain.DESIGN, models).isEmpty() || ExpertiseBook.modelsIn(Domain.DESIGN, models).all { it.second >= 50 })
        val ocr = ExpertiseBook.modelsIn(Domain.OCR, models)
        assertEquals("dots-ocr", ocr.single().first.id.value)
    }

    @Test
    fun `modelsFor rolu olan modelleri puanla listeler`() {
        val models = listOf(card("qwen/qwen-image"), card("claude-sonnet-5"))
        val eng = ExpertiseBook.modelsFor(RoleFamily.ENGINEERING, models)
        assertEquals("claude-sonnet-5", eng.first().first.id.value)
        assertFalse(eng.any { it.first.id.value == "qwen/qwen-image" && it.second > eng.first().second })
    }

    @Test
    fun `oneride ayni modelin iki hesabi sirayla kullanilir`() {
        val design = ModelId("qwen/qwen-image")
        val board = ProviderBoard(
            models = listOf(ModelCard(design, ProviderKind.OTHER, "Qwen Image")),
            accounts = listOf(
                ProviderAccount("acc-1", ProviderKind.OTHER, "Hesap 1", ""),
                ProviderAccount("acc-2", ProviderKind.OTHER, "Hesap 2", ""),
            ),
            selected = setOf(Seat("acc-1", design), Seat("acc-2", design)),
        )
        val roleId = RoleId("role-designer")
        val roles = mapOf(roleId to Role(roleId, "Tasarımcı", RoleFamily.DESIGN, Seniority.MID))
        val c1 = Citizen(id = CitizenId("c1"), name = "Ada", roleId = roleId,
            homeDistrict = DistrictId("d"), homeRoom = RoomId("r"), room = RoomId("r"))
        val c2 = Citizen(id = CitizenId("c2"), name = "Bora", roleId = roleId,
            homeDistrict = DistrictId("d"), homeRoom = RoomId("r"), room = RoomId("r"))
        val s = ExpertiseAssign.suggest(board, listOf(c1, c2), roles)
        assertEquals(2, s.size)
        assertNotNull(s[0].seat)
        assertNotNull(s[1].seat)
        assertTrue("iki hesap farklı kullanılmalı", s[0].seat != s[1].seat)
        assertTrue(s[0].score > 0)
    }
}
