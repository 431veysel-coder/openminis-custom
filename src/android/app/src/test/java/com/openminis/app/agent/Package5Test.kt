package com.openminis.app.agent.screen

import com.openminis.app.agent.team.Pipeline
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Paket 5 · 2026-12-06] g5/g44 — 16 vaka.
 *
 * Kilitlenen sözler: ekran varsayılan kapalı · sır maskesi · okuma ≠ dokunma ·
 * test kodsuz koşmaz · atlanan adım nedeniyle yazılır.
 */
class Package5Test {

    private fun nodes(vararg s: String) = s.map { ScreenSnapshot.Node(it) }

    // ── g5: canlı ekran ───────────────────────────────────────────────────

    @Test
    fun `izin yoksa hicbir sey donmez`() {
        assertNull(ScreenSnapshot.build("Ayarlar", nodes("Ağ", "Pil"), enabled = false))
    }

    @Test
    fun `izin varsa ozet doner`() {
        val s = ScreenSnapshot.build("Ayarlar", nodes("Ağ", "Pil"), enabled = true)!!
        assertEquals("Ayarlar", s.screen)
        assertTrue(s.render().contains("Pil"))
    }

    @Test
    fun `sir alani maskelenir`() {
        val s = ScreenSnapshot.build(
            "Giriş",
            listOf(
                ScreenSnapshot.Node("API anahtarı"),
                ScreenSnapshot.Node("sk-abcdef123456789012"),
            ),
            enabled = true,
        )!!
        assertFalse(s.render().contains("sk-abcdef123456789012"))
        assertTrue(s.render().contains("***"))
    }

    @Test
    fun `anahtar benzeri dizge desenden yakalanir`() {
        assertTrue(ScreenSnapshot.looksSensitive("abc123def456ghi789jkl012"))
        assertFalse(ScreenSnapshot.looksSensitive("Kaydet"))
    }

    @Test
    fun `kirpma sayilir`() {
        val many = (1..200).map { ScreenSnapshot.Node("öğe $it") }
        val s = ScreenSnapshot.build("Uzun", many, enabled = true)!!
        assertTrue(s.nodes.size <= ScreenSnapshot.MAX_NODES)
        assertTrue(s.truncated > 0)
        assertTrue(s.render().contains("kırpıldı"))
    }

    @Test
    fun `yalniz soru sorulunca okunur`() {
        assertTrue(ScreenSnapshot.shouldRead(true, enabled = true))
        assertFalse(ScreenSnapshot.shouldRead(false, enabled = true))
        assertFalse(ScreenSnapshot.shouldRead(true, enabled = false))
    }

    @Test
    fun `dokunulabilir oge isaretlenir`() {
        val s = ScreenSnapshot.build(
            "Ana",
            listOf(ScreenSnapshot.Node("Gönder", role = "button", clickable = true)),
            enabled = true,
        )!!
        assertTrue(s.render().contains("[button]"))
    }

    // ── g44: PIPELINE ─────────────────────────────────────────────────────

    @Test
    fun `pipeline bes adimla baslar`() {
        val r = Pipeline.start("özellik ekle")
        assertEquals(5, r.steps.size)
        assertEquals("0/5 · araştırma", r.line())
        assertNotNull(r.next())
    }

    @Test
    fun `test kodsuz kosmaz`() {
        val r = Pipeline.start("x")
        val u = Pipeline.finish(r, Pipeline.Stage.TEST, "geçti")
        assertTrue(u is Pipeline.Update.Refused)
        assertTrue((u as Pipeline.Update.Refused).why.contains("kodsuz"))
    }

    @Test
    fun `kod bitince test kosar`() {
        var r = Pipeline.start("x")
        r = (Pipeline.finish(r, Pipeline.Stage.RESEARCH, "bulgular") as Pipeline.Update.Ok).run
        r = (Pipeline.finish(r, Pipeline.Stage.PLAN, "3 adım") as Pipeline.Update.Ok).run
        r = (Pipeline.finish(r, Pipeline.Stage.CODE, "Patch.kt") as Pipeline.Update.Ok).run
        val u = Pipeline.finish(r, Pipeline.Stage.TEST, "12 test geçti")
        assertTrue(u is Pipeline.Update.Ok)
        assertTrue((u as Pipeline.Update.Ok).run.line().startsWith("4/5"))
    }

    @Test
    fun `atlanan adim nedeni ister`() {
        val r = Pipeline.start("küçük iş")
        assertTrue(Pipeline.finish(r, Pipeline.Stage.RESEARCH, "", skip = true) is Pipeline.Update.Refused)
        val ok = Pipeline.finish(r, Pipeline.Stage.RESEARCH, "", note = "araştırma gerekmiyor", skip = true)
        assertTrue(ok is Pipeline.Update.Ok)
    }

    @Test
    fun `ayni adim iki kez kapanmaz`() {
        var r = Pipeline.start("x")
        r = (Pipeline.finish(r, Pipeline.Stage.RESEARCH, "a") as Pipeline.Update.Ok).run
        assertTrue(Pipeline.finish(r, Pipeline.Stage.RESEARCH, "b") is Pipeline.Update.Refused)
    }

    @Test
    fun `kirmizi adim sonrasini bloke eder`() {
        var r = Pipeline.start("x")
        r = Pipeline.fail(r, Pipeline.Stage.CODE, "derleme kırmızı")
        assertFalse(Pipeline.canAdvance(r))
        assertEquals(Pipeline.Status.BLOCKED, r.step(Pipeline.Stage.TEST).status)
        assertTrue(r.step(Pipeline.Stage.TEST).note.contains("kırmızı"))
    }

    @Test
    fun `baslangic isareti gorunur`() {
        val r = Pipeline.begin(Pipeline.start("x"), Pipeline.Stage.PLAN)
        assertEquals(Pipeline.Status.RUNNING, r.step(Pipeline.Stage.PLAN).status)
    }

    @Test
    fun `uzun cikti kirpilir ve soylenir`() {
        val long = "z".repeat(5_000)
        val r = (Pipeline.finish(Pipeline.start("x"), Pipeline.Stage.RESEARCH,
            long,
        ) as Pipeline.Update.Ok).run
        val out = r.step(Pipeline.Stage.RESEARCH).output
        assertTrue(out.length < long.length)
        assertTrue(out.contains("kırpıldı"))
    }

    @Test
    fun `rapor tum adimlari yazar`() {
        val r = Pipeline.start("raporla")
        val txt = Pipeline.render(r)
        Pipeline.Stage.entries.forEach { assertTrue(txt.contains(it.label)) }
    }
}
