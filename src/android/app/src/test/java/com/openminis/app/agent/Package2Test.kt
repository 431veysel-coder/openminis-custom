package com.openminis.app.agent

import com.openminis.app.agent.context.ProgressiveTrim
import com.openminis.app.agent.goal.Goal
import com.openminis.app.agent.usage.UsageAttribution
import com.openminis.app.data.ContextSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Paket 2 · 2026-12-06] g30/g61/g62/g63 — 24 vaka.
 *
 * Kilitlenen sözler: eşik sırası zorunlu · ölçülmeyen jeton yazılmaz ·
 * kanıtsız "bitti" yok · budama kademeli ve her kademede durur.
 */
class Package2Test {

    // ── g30: eşikler ──────────────────────────────────────────────────────

    private val ok = ContextSettings.Values(warn = 60, critical = 75, trim = 90, reserveTokens = 4000)

    @Test
    fun `varsayilan esikler gecerli`() {
        assertNull(ContextSettings.validate(ContextSettings.Values()))
    }

    @Test
    fun `sira bozulursa reddedilir`() {
        assertNotNull(ContextSettings.validate(ok.copy(critical = 55)))
        assertNotNull(ContextSettings.validate(ok.copy(trim = 70)))
        assertTrue(ContextSettings.validate(ok.copy(trim = 70))!!.contains("budama"))
    }

    @Test
    fun `aralik disi reddedilir`() {
        assertNotNull(ContextSettings.validate(ok.copy(warn = 5)))
        assertNotNull(ContextSettings.validate(ok.copy(trim = 100)))
        assertNotNull(ContextSettings.validate(ok.copy(reserveTokens = -1)))
        assertNotNull(ContextSettings.validate(ok.copy(reserveTokens = 500_000)))
    }

    @Test
    fun `yuzde rahat ama rezerv yoksa budama gerekir`() {
        // 128k pencere, 27k rezerv, 100k kullanım: oran %78 < %90 ama
        // kalan 28k > 27k → budama YOK.
        assertFalse(ContextSettings.needsTrim(100_000, 128_000, 27_000, ok))
        // 110k kullanım: kalan 18k < 27k → rezerv yüzünden budama VAR.
        assertTrue(ContextSettings.needsTrim(110_000, 128_000, 27_000, ok))
    }

    @Test
    fun `bilinmeyen pencere engellemez`() {
        assertFalse(ContextSettings.needsTrim(50_000, 0, 4000, ok))
    }

    // ── g61: jeton atfı ───────────────────────────────────────────────────

    @Test
    fun `atıf kime kac jeton verir`() {
        val r = UsageAttribution.report(
            listOf(
                UsageAttribution.Call("Ayşe", "m1", 300),
                UsageAttribution.Call("Mehmet", "m1", 100),
                UsageAttribution.Call(UsageAttribution.MAIN, "m2", 600),
            ),
        )
        assertEquals(1000, r.totalTokens)
        assertEquals(UsageAttribution.MAIN, r.shares.first().who)
        assertEquals(60.0, r.shares.first().percent!!, 0.01)
    }

    @Test
    fun `olculmeyen jeton sifir gibi gorunmez`() {
        val r = UsageAttribution.report(
            listOf(
                UsageAttribution.Call("A", tokens = null),
                UsageAttribution.Call("A", tokens = 100),
            ),
        )
        assertEquals(100, r.totalTokens)
        assertEquals(1, r.unmeasured)
        assertTrue(r.line().contains("ölçülmedi"))
    }

    @Test
    fun `bos kayit uydurma yuzde vermez`() {
        val r = UsageAttribution.report(emptyList())
        assertEquals("kayıt yok", r.line())
        val only = UsageAttribution.report(listOf(UsageAttribution.Call("A", tokens = null)))
        assertTrue(only.shares.isEmpty())
        assertNull(only.shares.firstOrNull()?.percent)
    }

    @Test
    fun `egilim pencereye sigar ve disarida kalan soylenir`() {
        val calls = (1..40).map { UsageAttribution.Call("A", tokens = it, atMs = it.toLong()) }
        val (kept, dropped) = UsageAttribution.trend(calls, window = 30)
        assertEquals(30, kept.size)
        assertEquals(10, dropped)
        assertEquals(40, kept.last())
    }

    @Test
    fun `tek uye toplamin yarisini gecerse uyari`() {
        val r = UsageAttribution.report(
            listOf(UsageAttribution.Call("Ayşe", tokens = 800), UsageAttribution.Call("B", tokens = 200)),
        )
        assertNotNull(UsageAttribution.outlier(r))
        val balanced = UsageAttribution.report(
            listOf(UsageAttribution.Call("A", tokens = 500), UsageAttribution.Call("B", tokens = 500)),
        )
        assertNull(UsageAttribution.outlier(balanced))
    }

    @Test
    fun `model kirilimi toplami korur`() {
        val rows = UsageAttribution.byModel(
            listOf(
                UsageAttribution.Call("A", "m1", 10), UsageAttribution.Call("A", "m1", 5),
                UsageAttribution.Call("B", "m2", 100),
            ),
        )
        assertEquals(100, rows.first().third)
        assertEquals(15, rows.first { it.second == "m1" }.third)
    }

    // ── g62: hedef ────────────────────────────────────────────────────────

    @Test
    fun `bos hedef reddedilir`() {
        assertTrue(Goal.set("   ", 1) is Goal.Result.Rejected)
    }

    @Test
    fun `duraklat ve devam`() {
        val g = (Goal.set("22 işi bitir", 100) as Goal.Result.Ok).goal
        val p = (Goal.pause(g, 200) as Goal.Result.Ok).goal
        assertEquals(Goal.State.PAUSED, p.state)
        assertEquals(1, p.pauses)
        assertTrue(Goal.pause(p, 300) is Goal.Result.Rejected)
        assertEquals(Goal.State.ACTIVE, (Goal.resume(p, 400) as Goal.Result.Ok).goal.state)
        assertTrue(Goal.resume(p, 500) is Goal.Result.Rejected)
    }

    @Test
    fun `kanitsiz bitti yok`() {
        val g = (Goal.set("x", 1) as Goal.Result.Ok).goal
        assertTrue(Goal.done(g, "  ", 2) is Goal.Result.Rejected)
        assertEquals(Goal.State.DONE, (Goal.done(g, "27 test geçti", 2) as Goal.Result.Ok).goal.state)
    }

    @Test
    fun `birakma nedeni zorunlu ve kapali hedefe dokunulmaz`() {
        val g = (Goal.set("x", 1) as Goal.Result.Ok).goal
        assertTrue(Goal.abandon(g, "", 2) is Goal.Result.Rejected)
        val a = (Goal.abandon(g, "öncelik değişti", 2) as Goal.Result.Ok).goal
        assertTrue(Goal.pause(a, 3) is Goal.Result.Rejected)
        assertTrue(Goal.done(a, "kanıt", 4) is Goal.Result.Rejected)
    }

    @Test
    fun `kapali hedef isteme girmez`() {
        val g = (Goal.set("x", 1) as Goal.Result.Ok).goal
        assertTrue(Goal.promptLine(g)!!.startsWith("HEDEF:"))
        val p = (Goal.pause(g, 2) as Goal.Result.Ok).goal
        assertTrue(Goal.promptLine(p)!!.contains("duraklatıldı"))
        assertNull(Goal.promptLine(null))
        val d = (Goal.done(g, "bitti", 3) as Goal.Result.Ok).goal
        assertNull(Goal.promptLine(d))
    }

    @Test
    fun `cip metni durumu tasir`() {
        val g = (Goal.set("uzun bir hedef metni", 1) as Goal.Result.Ok).goal
        assertTrue(g.chip().startsWith("🎯"))
        assertTrue((Goal.pause(g, 2) as Goal.Result.Ok).goal.chip().startsWith("⏸"))
    }

    // ── g63: kademeli budama ──────────────────────────────────────────────

    private fun msgs(n: Int, len: Int = 400, kind: ProgressiveTrim.Kind = ProgressiveTrim.Kind.TOOL_OUTPUT) =
        (1..n).map { ProgressiveTrim.Msg("m$it", kind, "x".repeat(len), turn = it) }

    @Test
    fun `hedef zaten kucukse hicbir sey yapilmaz`() {
        val r = ProgressiveTrim.trim(msgs(3, 100), targetChars = 10_000)
        assertTrue(r.reached)
        assertTrue(r.steps.all { it.changed == 0 })
        assertEquals(r.charsBefore, r.charsAfter)
    }

    @Test
    fun `ilk kademe cogu zaman yeter ve sonraki kademeler kosmaz`() {
        // 10 x 4000 = 40k; hedef 20k → kademe 1 (gövdeler 200+200) yeter.
        val r = ProgressiveTrim.trim(msgs(10, 4000), targetChars = 20_000, headKeep = 200)
        assertTrue(r.reached)
        assertTrue("kademe 1 uygulandı", r.steps.any { it.level == 1 && it.changed > 0 })
        assertFalse("kademe 3 gereksiz koşmamalı", r.steps.any { it.level == 3 && it.changed > 0 })
    }

    @Test
    fun `tekrar eden arac sonucu ayni anahtarla kirpilir`() {
        val m = (1..6).map { ProgressiveTrim.Msg("t$it", ProgressiveTrim.Kind.TOOL_OUTPUT, "y".repeat(2000), toolKey = "read_file") }
        val r = ProgressiveTrim.trim(m, targetChars = 5_000, headKeep = 3000)
        assertTrue(r.reached)
        assertTrue(r.steps.any { it.level >= 2 })
    }

    @Test
    fun `akil yurutme blogu sonucu korur`() {
        val m = listOf(
            ProgressiveTrim.Msg("a", ProgressiveTrim.Kind.REASONING, "d".repeat(5000)),
            ProgressiveTrim.Msg("b", ProgressiveTrim.Kind.ASSISTANT, "sonuç"),
        )
        val r = ProgressiveTrim.trim(m, targetChars = 1000)
        assertEquals("[akıl yürütme özetlendi]", r.messages.first().text)
        assertEquals("sonuç", r.messages.last().text)
    }

    @Test
    fun `son kademe eski kapanmis turlari ozetler ve kullaniciyi korur`() {
        val m = listOf(
            ProgressiveTrim.Msg("u", ProgressiveTrim.Kind.USER, "soru", turn = 1, closed = true),
            ProgressiveTrim.Msg("a", ProgressiveTrim.Kind.ASSISTANT, "z".repeat(9000), turn = 1, closed = true),
        )
        val r = ProgressiveTrim.trim(m, targetChars = 100)
        assertEquals("soru", r.messages.first().text)
        assertTrue(r.messages.last().text.contains("özetlendi"))
    }

    @Test
    fun `ulasilamayan hedef soylenir`() {
        val m = (1..3).map { ProgressiveTrim.Msg("u$it", ProgressiveTrim.Kind.USER, "u".repeat(2000), turn = it) }
        val r = ProgressiveTrim.trim(m, targetChars = 10)
        assertFalse(r.reached)
        assertTrue(r.summary().contains("ULAŞILMADI"))
    }

    @Test
    fun `ayni girdi ayni cikti`() {
        val m = msgs(8, 1000)
        val a = ProgressiveTrim.trim(m, 5000).charsAfter
        val b = ProgressiveTrim.trim(m, 5000).charsAfter
        assertEquals(a, b)
    }
}
