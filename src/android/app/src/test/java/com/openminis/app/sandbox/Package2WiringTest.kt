package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Tur 3 · Paket 2 · 2026-12-07] g96/g97 — kabuk koruması ve ölüm belleği.
 *
 * Kilitlenen sözler: uzun iş korumasız bırakılmaz · "komut başarısız" teşhis
 * değildir · başarılı komut son ölümü SİLMEZ (geçmişi yok saymak teşhisi öldürür).
 */
class Package2WiringTest {

    @Test
    fun `uzun iste eksik koruma raporlanir`() {
        val p = TermuxKeepAlive.plan(
            estimatedMs = 600_000,
            killOnExit = true,
            foreground = false,
            batteryExempt = false,
        )
        assertTrue(p.missing.contains(TermuxKeepAlive.Guard.FOREGROUND))
        assertTrue(p.verdict().contains("EKSİK"))
    }

    @Test
    fun `kisa iste koruma istenmez`() {
        val p = TermuxKeepAlive.plan(1_000, killOnExit = false, foreground = false, batteryExempt = false)
        assertTrue(p.needed.isEmpty())
    }

    @Test
    fun `olum kaydi sebep ve tekrar sayar`() {
        ShellDeathTailStore.clear()
        ShellDeathTailStore.record("Killed", 137)
        assertEquals(137, ShellDeathTailStore.lastExit)
        assertNotNull(ShellDeathTailStore.lastOutput)
        assertEquals(1, ShellDeathTailStore.repeatCount)

        ShellDeathTailStore.record("Killed", 137)
        assertEquals(2, ShellDeathTailStore.repeatCount)
        assertTrue(ShellDeathTailStore.line()!!.contains("2 kez"))
    }

    @Test
    fun `farkli sebep tekrari sifirlar`() {
        ShellDeathTailStore.clear()
        ShellDeathTailStore.record("Killed", 137)
        ShellDeathTailStore.record("No space left on device", 1)
        assertEquals(1, ShellDeathTailStore.repeatCount)
    }

    @Test
    fun `basarili komut son olumu silmez`() {
        ShellDeathTailStore.clear()
        ShellDeathTailStore.record("Killed", 137)
        ShellDeathTailStore.record("ok", 0)
        assertEquals(137, ShellDeathTailStore.lastExit)
    }

    @Test
    fun `bos kayitta cizgi yok`() {
        ShellDeathTailStore.clear()
        assertNull(ShellDeathTailStore.line())
    }

    @Test
    fun `katman denetimi doktora bulgu olarak girer`() {
        val r = TermuxDoctor.diagnose(
            TermuxDoctor.Snapshot(
                probe = TermuxLayer.Probe(
                    canInstall = true, loader = "ld-linux.so", runtimeDir = "/data/usr",
                    problems = emptyList(), warnings = emptyList(),
                ),
                rootfsPresent = true,
                layerInstalled = true,
                missingAptDirs = 0,
                freeBytes = 1_000_000_000,
                guestToolsOk = true,
                pathEntries = listOf("/rootfs/usr/bin"),
                termuxPresent = true,
                termuxSurvivedRootfs = true,
            ),
        )
        val codes = r.findings.map { it.code }
        assertTrue("L2 bulgusu yok: $codes", codes.contains("layer_l2"))
        assertFalse(r.usable)   // Termux kurulu ama PATH'te yok → BLOCKING
    }

    @Test
    fun `olum teshisi doktora warning olarak girer`() {
        val r = TermuxDoctor.diagnose(
            TermuxDoctor.Snapshot(
                probe = TermuxLayer.Probe(
                    canInstall = true, loader = "ld-linux.so", runtimeDir = "/data/usr",
                    problems = emptyList(), warnings = emptyList(),
                ),
                rootfsPresent = true,
                layerInstalled = false,
                missingAptDirs = 0,
                freeBytes = 1_000_000_000,
                lastDeathOutput = "Killed",
                lastDeathExit = 137,
            ),
        )
        val death = r.findings.firstOrNull { it.code == "shell_death" }
        assertNotNull(death)
        assertTrue(death!!.detail.contains("SIGKILL"))
    }

    @Test
    fun `katmanlar saglikliysa kritik yok`() {
        val r = TermuxDoctor.diagnose(
            TermuxDoctor.Snapshot(
                probe = TermuxLayer.Probe(
                    canInstall = true, loader = "ld-linux.so", runtimeDir = "/data/usr",
                    problems = emptyList(), warnings = emptyList(),
                ),
                rootfsPresent = true,
                layerInstalled = true,
                missingAptDirs = 0,
                freeBytes = 1_000_000_000,
                guestToolsOk = true,
                pathEntries = listOf("/rootfs/usr/bin"),
                termuxPresent = false,
            ),
        )
        assertTrue(r.usable)
        assertFalse(r.findings.any { it.code.startsWith("layer_l2") })
    }
}
