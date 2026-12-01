package com.openminis.app.agent.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F12 · 2026-12-02] Plan koşullu araç yükleme.
 *
 * Korunanlar: (1) gizli araç yoksa ipucu **hiç** yazılmaz (boş satır jeton
 * israfı ve "bir şey eksik" yanılgısı); (2) katalog sırası kararlı — önbellek
 * isabetini bozmasın; (3) olmayan bir ad **sessizce yutulmaz**.
 */
class ToolCatalogTest {

    private val katalog = listOf("shell_execute", "file_read", "browser_use", "memory_get")

    @Test
    fun `yuklu araclar katalogdan cikarilir`() {
        val gizli = ToolCatalog.hidden(listOf("shell_execute", "file_read"), katalog)
        assertEquals(listOf("browser_use", "memory_get"), gizli)
    }

    @Test
    fun `sira katalogla ayni kalir`() {
        // Kararlı sıra: aynı girdi aynı çıktı. Rastgele sıra istem önbelleğini
        // bozar ve modelin gördüğü liste her turda değişir.
        val a = ToolCatalog.hidden(emptyList(), katalog)
        val b = ToolCatalog.hidden(emptyList(), katalog)
        assertEquals(a, b)
        assertEquals(katalog, a)
    }

    @Test
    fun `gizli yoksa ipucu bos`() {
        assertEquals("", ToolCatalog.promptHint(0))
        assertEquals("", ToolCatalog.promptHint(-1))
    }

    @Test
    fun `gizli varsa ipucu sayiyi yazar`() {
        val ipucu = ToolCatalog.promptHint(3)
        assertTrue(ipucu.contains("tool_catalog"))
        assertTrue(ipucu.contains("3 hidden"))
    }

    @Test
    fun `liste ciktisi isim ve tek satir tasir`() {
        val metin = ToolCatalog.listText(
            listOf("browser_use"),
            mapOf("browser_use" to "Web browsing"),
        )
        assertTrue(metin.contains("browser_use — Web browsing"))
        assertTrue(metin.contains("1 tool(s)"))
    }

    @Test
    fun `aciklamasiz arac yine listelenir`() {
        // Açıklama yoksa isim yine görünmeli: gizlemek "yok" dedirtir.
        val metin = ToolCatalog.listText(listOf("x_tool"), emptyMap())
        assertTrue(metin.contains("x_tool"))
        assertTrue(metin.contains("no description"))
    }

    @Test
    fun `bos katalog acikca soyler`() {
        assertEquals("All tools are already loaded.", ToolCatalog.listText(emptyList(), emptyMap()))
    }

    @Test
    fun `bilinmeyen ad sessizce yutulmaz`() {
        val metin = ToolCatalog.loadText(listOf("known_tool", "missing_tool"), listOf("known_tool", "other_tool"))
        assertTrue("geçerli yüklendi", metin.contains("Loaded: known_tool"))
        assertTrue("geçersiz bildirildi", metin.contains("Unknown name(s): missing_tool"))
    }

    @Test
    fun `hicbiri gecerli degilse yuklenmedi der`() {
        val metin = ToolCatalog.loadText(listOf("yok"), listOf("var"))
        assertTrue(metin.contains("Nothing was loaded"))
    }

    @Test
    fun `tekrarlanan ad bir kez yuklenir`() {
        val metin = ToolCatalog.loadText(listOf("dup", "dup"), listOf("dup"))
        assertEquals(1, Regex("\\bdup\\b").findAll(metin.substringAfter("Loaded:")).count())
    }
}
