package com.openminis.app.ui.settings

import com.openminis.app.ui.util.ModelBrandResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g32/g64 · 2026-12-06] Durum defteri + model markası — 11 vaka.
 */
class DurumAndBrandTest {

    private val sample = """
    {
      "sema": 1,
      "uretim": "2026-12-06 23:10",
      "kimlik": {"surum": "1.15-ozel.148"},
      "amac": ["Depoyu yeşil tut"],
      "kisitlar": ["JVM yok"],
      "bitti": ["g1", "g2", "g3"],
      "siradaki": ["g32", "g42"],
      "riskler": ["yedek yok"],
      "yeni_bolum": ["bilinmeyen ama görünmeli"]
    }
    """.trimIndent()

    @Test
    fun `durum bolumleri sirayla okunur`() {
        val d = DurumModel.parse(sample)
        assertNull(d.rawError)
        assertEquals("1.15-ozel.148", d.version)
        assertEquals("Amaç", d.sections.first().title)
        assertEquals(listOf("g1", "g2", "g3"), d.sections.first { it.key == "bitti" }.lines)
    }

    @Test
    fun `bilinmeyen bolum atilmaz`() {
        val d = DurumModel.parse(sample)
        assertTrue(d.sections.any { it.key == "yeni_bolum" })
    }

    @Test
    fun `ozet surum ve sayilari verir`() {
        val s = DurumModel.summary(DurumModel.parse(sample))
        assertTrue(s.contains("1.15-ozel.148"))
        assertTrue(s.contains("3 bitti"))
        assertTrue(s.contains("2 sıradaki"))
    }

    @Test
    fun `bozuk json patlatmaz`() {
        val d = DurumModel.parse("{bozuk")
        assertNotNull(d.rawError)
        assertTrue(d.sections.isEmpty())
    }

    @Test
    fun `uzun bolum kirpilir ve kirpma gorunur`() {
        val many = (1..60).joinToString(",") { i -> "\"i$i\"" }
        val d = DurumModel.parse("""{"testler":[$many]}""", maxLines = 5)
        val s = d.sections.first { it.key == "testler" }
        assertEquals(60, s.total)
        assertEquals(5, s.lines.size)
        assertTrue(s.truncated)
    }

    @Test
    fun `ilk bes bolum daha az kirpilir`() {
        val many = (1..60).joinToString(",") { i -> "\"i$i\"" }
        val d = DurumModel.parse("""{"bitti":[$many]}""", maxLines = 5)
        val s = d.sections.first { it.key == "bitti" }
        assertTrue("bitti asla 5 satıra inmez", s.lines.size >= 40)
    }

    // ── g64: model markası ────────────────────────────────────────────────

    @Test
    fun `saglayici kimligi modelden guclu`() {
        // OpenRouter üzerinden gelen GPT, yine OpenAI markası taşır.
        assertEquals(ModelBrandResolver.Brand.OPENAI, ModelBrandResolver.of("openrouter-openai", "gpt-4o"))
        assertEquals(ModelBrandResolver.Brand.ANTHROPIC, ModelBrandResolver.of(null, "claude-sonnet-4-5"))
    }

    @Test
    fun `bilinmeyen model notr doner`() {
        assertEquals(ModelBrandResolver.Brand.NEUTRAL, ModelBrandResolver.of(null, "bilinmeyen-model"))
        assertEquals(ModelBrandResolver.Brand.NEUTRAL, ModelBrandResolver.of(null, null))
    }

    @Test
    fun `bilinmeyen saglayici model kimligine duser`() {
        assertNull(ModelBrandResolver.resolveProvider("baska-saglayici"))
        assertEquals(ModelBrandResolver.Brand.GOOGLE, ModelBrandResolver.of("baska-saglayici", "gemini-2.5-pro"))
    }

    @Test
    fun `gorunen ad bilinmeyeni degistirmez`() {
        assertEquals("GPT-4o mini", ModelBrandResolver.displayName("gpt-4o-mini"))
        assertEquals("bilinmeyen-v9", ModelBrandResolver.displayName("bilinmeyen-v9"))
        assertFalse(ModelBrandResolver.displayName("").isBlank())
    }

    @Test
    fun `rozet tek satir ve marka tasir`() {
        val b = ModelBrandResolver.badge("openai", "gpt-4o-mini")
        assertTrue(b.contains("OpenAI"))
        assertTrue(b.contains("GPT-4o mini"))
    }
}

/**
 * [g33 · 2026-12-06] Oturum başında defter bloğu — 4 vaka.
 */
class DurumPromptBlockTest {

    private val json = """
    {"uretim":"2026-12-06 23:10","kimlik":{"surum":"1.15-ozel.152"},
     "amac":["Yeşil tut"],"siradaki":["g61","g62","g30"],"riskler":["yedek yok"]}
    """.trimIndent()

    @Test
    fun `izin kapaliysa hic girmez`() {
        assertNull(DurumModel.promptBlock(json, enabled = false))
    }

    @Test
    fun `amac siradaki risk girer`() {
        val b = DurumModel.promptBlock(json, enabled = true)!!
        assertTrue(b.contains("AMAÇ: Yeşil tut"))
        assertTrue(b.contains("SIRADAKİ (3)"))
        assertTrue(b.contains("g61"))
        assertTrue(b.contains("RİSK: yedek yok"))
        assertTrue(b.contains("2026-12-06 23:10"))
    }

    @Test
    fun `siradaki kirpilir ve sayi yazilir`() {
        val many = (1..30).joinToString(",") { "\"i$it\"" }
        val b = DurumModel.promptBlock("""{"siradaki":[$many]}""", enabled = true, maxNext = 5)!!
        assertTrue(b.contains("SIRADAKİ (30)"))
        assertTrue(b.lines().count { it.startsWith("- ") } <= 5)
    }

    @Test
    fun `bos defter sessiz kalir`() {
        assertNull(DurumModel.promptBlock("{}", enabled = true))
    }
}
