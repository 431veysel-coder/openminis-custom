package com.openminis.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [urun-v2 · 10] Editör çekirdeği testleri.
 *
 * Asıl sınanan şey "yaz/oku" değil, **veri kaybı kapıları**: kaydedilmemiş
 * değişiklik bayrağı, geri al yığınının sınırı ve CRLF'in korunması. Bu üçü
 * yanlış olduğunda kullanıcı dosyasını kaybeder ya da git'te 400 satır
 * değişmiş görür — ikisi de sessiz.
 */
class EditorBufferTest {

    @Test
    fun `temiz dosyada degisiklik yok`() {
        val b = EditorBuffer("/a.txt", "merhaba")
        assertFalse(b.dirty)
        assertFalse(b.hasUnsavedChanges())
        assertFalse(b.canUndo)
    }

    @Test
    fun `ayni metni yazmak geri al adimi acmaz`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.setText("abc")
        assertFalse(b.canUndo)
        assertFalse(b.dirty)
    }

    @Test
    fun `degisiklik ve geri al`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.setText("abcd")
        assertTrue(b.dirty)
        assertTrue(b.canUndo)
        assertEquals("abc", b.undo())
        assertFalse(b.dirty)
        assertEquals("abcd", b.redo())
        assertTrue(b.dirty)
    }

    @Test
    fun `yeni degisiklik redo yiginini temizler`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.setText("abcd")
        b.undo()
        assertTrue(b.canRedo)
        b.setText("xyz")
        assertFalse(b.canRedo)
    }

    @Test
    fun `imlece ekleme yeni konumu doner`() {
        val b = EditorBuffer("/a.txt", "")
        val ile = b.insert(0, "merhaba")
        assertEquals(7, ile)
        val son = b.insert(ile, " dünya")
        assertEquals("merhaba dünya", b.text)
        assertEquals(13, son)
    }

    @Test
    fun `aralik silme imleci basta birakir`() {
        val b = EditorBuffer("/a.txt", "0123456789")
        val at = b.deleteRange(2, 5)
        assertEquals(2, at)
        assertEquals("0156789", b.text)
    }

    @Test
    fun `ters aralik da siler`() {
        val b = EditorBuffer("/a.txt", "0123456789")
        b.deleteRange(5, 2)
        assertEquals("0156789", b.text)
    }

    @Test
    fun `bos aralik hicbir sey yapmaz`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.deleteRange(1, 1)
        assertFalse(b.canUndo)
    }

    @Test
    fun `sinir disi konum kirpilir`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.insert(99, "x")
        assertEquals("abcx", b.text)
        b.deleteRange(-10, 1)
        assertEquals("bcx", b.text)
    }

    @Test
    fun `geri al adimi sinirlidir`() {
        val b = EditorBuffer("/a.txt", "")
        repeat(EditorBuffer.MAX_UNDO + 50) { b.setText("x".repeat(it + 1)) }
        var steps = 0
        while (b.undo() != null) steps++
        assertEquals(EditorBuffer.MAX_UNDO, steps)
    }

    @Test
    fun `kaydet sonrasi temiz ve gecmis bos`() {
        val b = EditorBuffer("/a.txt", "abc")
        b.setText("abcd")
        b.markSaved()
        assertFalse(b.dirty)
        assertFalse(b.canUndo)
        b.setText("abcde")
        assertTrue(b.dirty)
    }

    @Test
    fun `crlf algilanir ve korunur`() {
        val (body, eol) = EditorBuffer.detect("a\r\nb\r\nc")
        assertEquals("a\nb\nc", body)
        assertEquals("CRLF", eol)
        assertEquals("a\r\nb\r\nc", EditorBuffer.toDisk(body, eol))
    }

    @Test
    fun `lf oldugu gibi kalir`() {
        val (body, eol) = EditorBuffer.detect("a\nb\nc")
        assertEquals("LF", eol)
        assertEquals("a\nb\nc", EditorBuffer.toDisk(body, eol))
    }

    @Test
    fun `bos dosya lf sayilir ve okunur`() {
        val (body, eol) = EditorBuffer.detect("")
        assertEquals("", body)
        assertEquals("LF", eol)
        assertNull(EditorBuffer("/a", "").undo())
    }
}
