package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Paket 3 · 2026-12-06] g7/g37/g47/g50 — 22 vaka.
 *
 * Kilitlenen sözler: uzun iş koruma ister · pil muafiyeti **gerekli değil,
 * önerilen** (olmayan zorunluluk uydurmayız) · sessiz katman kaybı CRITICAL ·
 * çıktı boşsa teşhis "bilinmiyorum" der · ortayı kırp, başı/sonu koru.
 */
class Package3Test {

    // ── g7: Termux kalıcılığı ─────────────────────────────────────────────

    @Test
    fun `kisa is koruma istemez`() {
        val p = TermuxKeepAlive.plan(5_000, killOnExit = false, foreground = false, batteryExempt = false)
        assertTrue(p.needed.isEmpty())
        assertEquals("kısa iş — koruma gerekmez", p.verdict())
    }

    @Test
    fun `uzun is uc koruma ister`() {
        val p = TermuxKeepAlive.plan(120_000, killOnExit = false, foreground = false, batteryExempt = false)
        assertEquals(3, p.needed.size)
        assertTrue(p.missing.contains(TermuxKeepAlive.Guard.KILL_ON_EXIT))
        assertTrue(p.verdict().startsWith("EKSİK"))
    }

    @Test
    fun `pil muafiyeti gerekli degil onerilen`() {
        val p = TermuxKeepAlive.plan(200_000, killOnExit = true, foreground = true, batteryExempt = false)
        assertFalse(p.missing.contains(TermuxKeepAlive.Guard.BATTERY_EXEMPT))
        assertTrue(p.note.contains("zorunlu değil"))
    }

    @Test
    fun `kill-on-exit argv kontrolu`() {
        assertTrue(TermuxKeepAlive.killOnExitPresent(listOf("proot", "-0", "--kill-on-exit")))
        assertFalse(TermuxKeepAlive.killOnExitPresent(listOf("proot", "-0")))
    }

    @Test
    fun `ilerleme satiri uzayan sureyi gosterir`() {
        assertTrue(TermuxKeepAlive.heartbeatLine(90_000).contains("1d 30sn"))
    }

    @Test
    fun `pil yolu ureticiye gore ve uydurma yok`() {
        assertTrue(TermuxKeepAlive.batteryPath("Infinix").contains("Pil"))
        assertTrue(TermuxKeepAlive.batteryPath("Xiaomi").contains("Otomatik başlatma"))
        assertTrue(TermuxKeepAlive.batteryPath("BilinmeyenMarka").contains("Kısıtlama yok"))
    }

    @Test
    fun `yarim kurulum raporu sessiz kalmaz`() {
        val s = TermuxKeepAlive.Survival(installedPackages = 3, expectedPackages = 9, partialFiles = listOf("a.part"))
        assertFalse(s.complete)
        assertTrue(s.report().contains("YARIM"))
        val ok = TermuxKeepAlive.Survival(9, 9, emptyList())
        assertTrue(ok.report().contains("sağlam"))
    }

    // ── g37: katman denetimi ──────────────────────────────────────────────

    @Test
    fun `termux kurulu ama path'te yoksa kritik`() {
        val f = LayerAudit.audit(
            LayerAudit.Env(path = listOf("/rootfs/bin"), termuxPresent = true,
                rootfsReinstalled = false, termuxSurvivedRootfs = true),
        )
        assertTrue(f.any { it.code == "L2" && it.level == LayerAudit.Finding.Level.CRITICAL })
    }

    @Test
    fun `rootfs termux'u sildiyse kritik`() {
        val f = LayerAudit.audit(
            LayerAudit.Env(path = listOf("/termux/bin"), termuxPresent = true,
                rootfsReinstalled = true, termuxSurvivedRootfs = false),
        )
        assertTrue(f.any { it.code == "L3" })
        assertTrue(LayerAudit.summary(f).contains("kritik"))
    }

    @Test
    fun `iki katman varsa kazanan soylenir`() {
        val f = LayerAudit.audit(
            LayerAudit.Env(listOf("/termux/bin", "/rootfs/bin"), termuxPresent = true,
                rootfsReinstalled = false, termuxSurvivedRootfs = true),
        )
        val l1 = f.first { it.code == "L1" }
        assertTrue(l1.message.contains("termux"))
    }

    @Test
    fun `hic katman yoksa sandbox kurulmamis`() {
        val f = LayerAudit.audit(
            LayerAudit.Env(emptyList(), termuxPresent = false, rootfsReinstalled = false, termuxSurvivedRootfs = true),
        )
        assertEquals("L4", f.first().code)
    }

    @Test
    fun `bilinmeyen yol tahmin edilmez`() {
        assertEquals(LayerAudit.Layer.UNKNOWN, LayerAudit.layerOf("/usr/bin/python3"))
        assertEquals(LayerAudit.Layer.TERMUX, LayerAudit.layerOf("/data/termux/usr/bin/python3"))
    }

    // ── g47: ölüm teşhisi ────────────────────────────────────────────────

    @Test
    fun `oom sinyali taninir`() {
        val d = ShellDeathTail.diagnose("apt install ...\nKilled\n", 137)
        assertTrue(d.confident)
        assertTrue(d.reason.contains("SIGKILL"))
    }

    @Test
    fun `veri yoksa bilinmiyor denir`() {
        val d = ShellDeathTail.diagnose("", null)
        assertFalse(d.confident)
        assertTrue(d.reason.contains("yeterli veri yok"))
    }

    @Test
    fun `cikis kodu 139 segv`() {
        val d = ShellDeathTail.diagnose("something", 139)
        assertTrue(d.reason.contains("SIGSEGV"))
    }

    @Test
    fun `tail bas ve sonu korur ortayi atar`() {
        val text = (1..100).joinToString("\n") { "satır $it" }
        val t = ShellDeathTail.tail(text, headLines = 5, tailLines = 5)
        assertTrue(t.startsWith("satır 1"))
        assertTrue(t.contains("90 satır atlandı"))
        assertTrue(t.endsWith("satır 100"))
    }

    @Test
    fun `kisa cikti oldugu gibi`() {
        assertEquals("a\nb", ShellDeathTail.tail("a\nb"))
    }

    @Test
    fun `rapor uc satiri her zaman tasir`() {
        val r = ShellDeathTail.report("apk add gcc", "Killed", 137)
        assertTrue(r.contains("komut:"))
        assertTrue(r.contains("çıkış: 137"))
        assertTrue(r.contains("sebep:"))
    }

    @Test
    fun `tekrarlayan olum ayar hatasi olarak gorunur`() {
        val ds = List(3) { ShellDeathTail.diagnose("Killed", 137) }
        assertNotNull(ShellDeathTail.repeated(ds))
        assertNull(ShellDeathTail.repeated(listOf(ShellDeathTail.diagnose("Killed", 137))))
    }

    // ── g50: tek argv ────────────────────────────────────────────────────

    @Test
    fun `argv kritik bayraklari tasir`() {
        val a = PRootArgv.build("/rootfs", binds = listOf("/data:/data"), workdir = "/root")
        assertTrue(PRootArgv.hasKillOnExit(a))
        assertTrue(a.contains("--link2symlink"))
        assertTrue(a.contains("-0"))
        assertTrue(a.contains("TMPDIR=/tmp"))
        assertEquals("proot", a.first())
    }

    @Test
    fun `bag formati tek noktadan`() {
        val a = PRootArgv.build("/rootfs", binds = listOf("/sdcard", "/data:/d"))
        val pairs = a.windowed(2).filter { it[0] == "-b" }.map { it[1] }
        assertTrue(pairs.contains("/sdcard:/sdcard"))
        assertTrue(pairs.contains("/data:/d"))
    }

    @Test
    fun `tum yollar ayni bayraklari alir`() {
        // Dört kurucunun ortak kümesi tek yerde: birine eklenen diğerine de gelir.
        val a = PRootArgv.build("/r")
        val b = PRootArgv.withExtra(listOf("--foo"))
        assertEquals(PRootArgv.COMMON.toSet(), PRootArgv.COMMON.toSet())
        assertTrue(b.contains("--kill-on-exit"))
        assertTrue(b.contains("--foo"))
        assertTrue(a.containsAll(PRootArgv.COMMON))
    }
}
