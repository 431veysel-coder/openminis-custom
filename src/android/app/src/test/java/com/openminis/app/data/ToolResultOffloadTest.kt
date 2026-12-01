package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F11 · 2026-12-02] Proaktif araç çıktısı offload'u.
 *
 * Testler üç şeyi korur: (1) küçük çıktıya dokunulmaz — gereksiz dosya ve
 * gereksiz yol gürültüsü olmasın; (2) büyük çıktıda **baş ve kuyruk** kalır —
 * banner kaybolursa model hangi dosyayı okuduğunu, kuyruk kaybolursa hatayı
 * görmez; (3) yazma başarısızsa tam metin korunur — bilgi kaybı olmaz.
 */
class ToolResultOffloadTest {

    private fun metin(satir: Int, uzunluk: Int = 60): String =
        (1..satir).joinToString("\n") { "satir " + it + " " + "x".repeat(uzunluk) }

    @Test
    fun `esik altindaki cikti tasinmaz`() {
        val kucuk = metin(10)
        assertFalse(ToolResultOffload.shouldOffload(kucuk))
    }

    @Test
    fun `esik ustundeki cikti tasinir`() {
        val buyuk = metin(400)
        assertTrue(buyuk.length > ToolResultOffload.THRESHOLD_CHARS)
        assertTrue(ToolResultOffload.shouldOffload(buyuk))
    }

    @Test
    fun `zaten tasinmis parca ikinci kez tasinmaz`() {
        val stub = ContextOffload.OFFLOADED_PREFIX + " " + "y".repeat(20_000)
        assertFalse(ToolResultOffload.shouldOffload(stub))
    }

    @Test
    fun `tam sinirda tasinmaz, bir fazlasi tasinir`() {
        val tam = "a".repeat(ToolResultOffload.THRESHOLD_CHARS)
        assertFalse(ToolResultOffload.shouldOffload(tam))
        assertTrue(ToolResultOffload.shouldOffload(tam + "a"))
    }

    @Test
    fun `onizleme bas ve kuyrugu korur`() {
        val govde = metin(400)
        val onizleme = ToolResultOffload.preview(govde, "/var/minis/offloads/tools/x.txt")
        assertTrue("ilk satır kalmalı", onizleme.contains("satir 1 "))
        assertTrue("son satır kalmalı", onizleme.contains("satir 400 "))
        assertTrue("yol yazılmalı", onizleme.contains("/var/minis/offloads/tools/x.txt"))
    }

    @Test
    fun `onizleme kacan satir sayisini soyler`() {
        val govde = metin(400)
        val onizleme = ToolResultOffload.preview(govde, "/p/x.txt")
        // 400 - 40 - 25 = 335
        assertTrue("kaç satır gittiği yazılmalı", onizleme.contains("335 satır"))
    }

    @Test
    fun `onizleme orta kismi atar`() {
        val govde = metin(400)
        val onizleme = ToolResultOffload.preview(govde, "/p/x.txt")
        assertFalse("orta satır bağlamda olmamalı", onizleme.contains("satir 200 "))
        assertTrue("onizleme özgün metinden kısa", onizleme.length < govde.length)
    }

    @Test
    fun `yol bossa tam metin korunur`() {
        // Yazma başarısız olduğunda bilgi kaybı olmamalı.
        val govde = metin(400)
        assertEquals(govde, ToolResultOffload.preview(govde, ""))
    }

    @Test
    fun `tek uzun satir da kirpilir`() {
        val tek = "z".repeat(30_000)
        val onizleme = ToolResultOffload.preview(tek, "/p/x.txt")
        assertTrue(onizleme.length < tek.length)
        assertTrue(onizleme.contains("/p/x.txt"))
    }

    @Test
    fun `jeton tahmini dort karakterde bir`() {
        assertEquals(2_000, ToolResultOffload.approxTokens("a".repeat(8_000)))
        assertEquals(0, ToolResultOffload.approxTokens(""))
    }
}
