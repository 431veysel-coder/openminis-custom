package com.openminis.app.agent.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * [2026-12-05 · g34] Ara-not defteri — 8 vaka.
 *
 * Kural: satır **kaynaklı** ve kısa; tavan aşılınca eski satır düşer ama
 * **düştüğü yazılır** (sessiz kırpma yok).
 */
class WorkNoteLogTest {

    private fun tmp(): File = Files.createTempDirectory("worknote").toFile()

    @Test
    fun `shell satiri komutu tasir`() {
        val line = WorkNoteLog.lineFor(
            "shell_execute",
            """{"command":"ls -la /data","tool_title":"x"}""",
            "toplam 12\ndosya1\ndosya2", success = true, turn = 3,
        )!!
        assertTrue(line.contains("T3"))
        assertTrue(line.contains("ls -la /data"))
        assertTrue("satır tek satır olmalı", !line.contains("\n"))
        assertTrue(line.startsWith("T3 ✓"))
    }

    @Test
    fun `basarisiz arac isaretlenir`() {
        val line = WorkNoteLog.lineFor("file_read", """{"path":"a.kt"}""", "hata", false, 2)!!
        assertTrue(line.contains("✗"))
    }

    @Test
    fun `kaydedilmeyen arac satir uretmez`() {
        assertNull(WorkNoteLog.lineFor("plan", "{}", "ok", true, 1))
        assertNull(WorkNoteLog.lineFor("memory_write", "{}", "ok", true, 1))
    }

    @Test
    fun `bos cikti satir uretmez`() {
        assertNull(WorkNoteLog.lineFor("shell_execute", "{}", "   ", true, 1))
    }

    @Test
    fun `uzun cikti kirpilir`() {
        val line = WorkNoteLog.lineFor("shell_execute", """{"command":"x"}""", "y".repeat(2000), true, 1)!!
        assertTrue("satır tavanı aşılmamalı", line.length <= WorkNoteLog.MAX_LINE_CHARS + 8)
    }

    @Test
    fun `dosyaya eklenir ve baslik yazilir`() {
        val dir = tmp()
        assertTrue(WorkNoteLog.append(dir, "- ilk satır", nowMs = 0))
        val text = File(dir, WorkNoteLog.FILE_NAME).readText()
        assertTrue(text.contains("# Ara-not"))
        assertTrue(text.contains("ilk satır"))
    }

    @Test
    fun `tavan asilinca eski satir duser ve sayilir`() {
        val dir = tmp()
        repeat(WorkNoteLog.MAX_LINES + 20) { i -> WorkNoteLog.append(dir, "satır $i", nowMs = 0) }
        val lines = File(dir, WorkNoteLog.FILE_NAME).readLines()
        assertTrue("tavan korunmalı", lines.size <= WorkNoteLog.MAX_LINES + 2)
        assertTrue("düşme yazılmalı", lines.first().contains("düştü"))
        assertTrue("en yeni satır kalmalı", lines.last().contains("satır ${WorkNoteLog.MAX_LINES + 19}"))
    }

    @Test
    fun `bos satir yazilmaz`() {
        val dir = tmp()
        assertFalse(WorkNoteLog.append(dir, "   ", nowMs = 0))
        assertEquals(0, File(dir, WorkNoteLog.FILE_NAME).let { if (it.exists()) it.readLines().size else 0 })
    }
}
