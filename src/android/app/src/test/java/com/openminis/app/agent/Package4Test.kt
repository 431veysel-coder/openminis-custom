package com.openminis.app.agent.context

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Paket 4 · 2026-12-06] g9/g10/g11/g12 — 18 vaka.
 *
 * Kilitlenen sözler: geri alınamaz olana "olur" demeyiz · sonradan değişen
 * dosya geri alınmaz · devir sessizce bir şey kaybetmez · eşik tablosu tek.
 */
class Package4Test {

    // ── g9: geri dönüş ────────────────────────────────────────────────────

    @Test
    fun `yeni dosya geri alinabilir ve silinir`() {
        val e = com.openminis.app.agent.undo.UndoJournal.record("/a.txt", null, "yeni", "write_file", 1)
        assertEquals(com.openminis.app.agent.undo.UndoJournal.Kind.CREATE, e.kind)
        val r = com.openminis.app.agent.undo.UndoJournal.undo(e, "yeni")
        assertTrue(r is com.openminis.app.agent.undo.UndoJournal.Result.Ok)
        assertTrue((r as com.openminis.app.agent.undo.UndoJournal.Result.Ok).action.contains("silinecek"))
    }

    @Test
    fun `uzerine yazma eski icerigi geri koyar`() {
        val e = com.openminis.app.agent.undo.UndoJournal.record("/a.txt", "eski içerik", "yeni", "file_edit", 2)
        val r = com.openminis.app.agent.undo.UndoJournal.undo(e, "yeni") as com.openminis.app.agent.undo.UndoJournal.Result.Ok
        assertTrue(r.action.contains("eski içerik"))
    }

    @Test
    fun `sonradan degisen dosya geri alinmaz`() {
        val e = com.openminis.app.agent.undo.UndoJournal.record("/a.txt", "eski", "yeni", "file_edit", 3)
        val r = com.openminis.app.agent.undo.UndoJournal.undo(e, "kullanıcı değiştirdi")
        assertTrue(r is com.openminis.app.agent.undo.UndoJournal.Result.Refused)
        assertTrue((r as com.openminis.app.agent.undo.UndoJournal.Result.Refused).why.contains("ezerdi"))
    }

    @Test
    fun `silme geri alinamaz ve bunu soyler`() {
        val e = com.openminis.app.agent.undo.UndoJournal.Entry(
            "/a.txt", com.openminis.app.agent.undo.UndoJournal.Kind.DELETE, null, "x", 4, "delete",
        )
        assertFalse(e.undoable)
        val r = com.openminis.app.agent.undo.UndoJournal.undo(e, null) as com.openminis.app.agent.undo.UndoJournal.Result.Refused
        assertTrue(r.why.contains("geri alınamaz"))
    }

    @Test
    fun `geri alma sirasi tersinedir`() {
        val J = com.openminis.app.agent.undo.UndoJournal
        val a = J.record("/a", null, "1", "w", 1)
        val b = J.record("/b", null, "1", "w", 5)
        assertEquals(listOf("/b", "/a"), J.undoableStack(listOf(a, b)).map { it.path })
    }

    @Test
    fun `ozet sayi verir`() {
        val J = com.openminis.app.agent.undo.UndoJournal
        val entries = listOf(
            J.record("/a", null, "x", "w", 1),
            com.openminis.app.agent.undo.UndoJournal.Entry(
                "/b", com.openminis.app.agent.undo.UndoJournal.Kind.DELETE, null, "x", 2, "d",
            ),
        )
        assertTrue(J.summary(entries).contains("1 geri alınabilir"))
        assertEquals("bu turda yazma yok", J.summary(emptyList()))
    }

    @Test
    fun `parmak izi icerik degisimini yakalar`() {
        val J = com.openminis.app.agent.undo.UndoJournal
        assertTrue(J.fingerprint("a") != J.fingerprint("b"))
        assertEquals(J.fingerprint("abc"), J.fingerprint("abc"))
    }

    // ── g10: paylaşılan dizinler ──────────────────────────────────────────

    @Test
    fun `dort kok tanimli ve sira sabit`() {
        assertEquals(listOf("dosyalar", "ekip", "ortamlar", "sohbetler"), SharedDirs.ALL)
        assertEquals("/var/minis/ekip", SharedDirs.path("ekip"))
    }

    @Test
    fun `yol sahibi bulunur`() {
        assertEquals("ekip", SharedDirs.ownerOf("/var/minis/ekip/board.json"))
        assertNull(SharedDirs.ownerOf("/var/minis/workspace/x"))
    }

    @Test
    fun `describe tek satir`() {
        assertTrue(SharedDirs.describe().contains("dosyalar/"))
    }

    // ── g11/g12: bağlam politikası ────────────────────────────────────────

    private val steps = ContextPolicy.steps(warn = 60, critical = 75, trim = 90)

    @Test
    fun `esik tablosu uc adim`() {
        assertEquals(3, steps.size)
        assertEquals(ContextPolicy.Action.WARN, steps[0].action)
        assertEquals(ContextPolicy.Action.TRIM, steps[1].action)
        assertEquals(ContextPolicy.Action.HANDOFF, steps[2].action)
    }

    @Test
    fun `asan en yuksek adim gecerli`() {
        assertEquals(ContextPolicy.Action.NONE, ContextPolicy.current(10, steps))
        assertEquals(ContextPolicy.Action.WARN, ContextPolicy.current(60, steps))
        assertEquals(ContextPolicy.Action.TRIM, ContextPolicy.current(80, steps))
        assertEquals(ContextPolicy.Action.HANDOFF, ContextPolicy.current(95, steps))
    }

    @Test
    fun `satir eylemi soyler`() {
        assertTrue(ContextPolicy.line(95, steps).contains("devir"))
        assertTrue(ContextPolicy.line(80, steps).contains("budama"))
        assertTrue(ContextPolicy.line(10, steps).contains("yer var"))
    }

    @Test
    fun `tasinmayanlar acikca yazilir`() {
        assertTrue(ContextPolicy.NOT_CARRIED.any { it.contains("dosya içerikleri") })
        assertTrue(ContextPolicy.NOT_CARRIED.size >= 4)
    }

    @Test
    fun `devir belgesi dokuz bolum ister`() {
        assertTrue(ContextPolicy.validate(ContextPolicy.REQUIRED).isEmpty())
        val eksik = ContextPolicy.validate(listOf("amaç", "bitti"))
        assertTrue(eksik.size >= 5)
        assertTrue(eksik.first().contains("eksik bölüm"))
    }

    @Test
    fun `bolum eslesmesi buyuk kucuk harf duyarsiz`() {
        assertTrue(ContextPolicy.validate(ContextPolicy.REQUIRED.map { it.uppercase() }).isEmpty())
        assertNotNull(ContextPolicy.REQUIRED)
    }
}
