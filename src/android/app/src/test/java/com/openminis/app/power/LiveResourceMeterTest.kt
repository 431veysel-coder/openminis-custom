package com.openminis.app.power

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [2026-12-05] Canlı kaynak ölçeri — 6 vaka.
 *
 * Sabitlenen: **ölçülemeyen satır sıfır göstermez, -1 / "ölçülemiyor" der.**
 */
class LiveResourceMeterTest {

    private fun stat(utime: Long, stime: Long, threads: Int = 12): String =
        "1234 (WebView Helper) S 1 1234 1234 0 -1 4194560 100 0 0 0 $utime $stime 0 0 20 0 $threads 0"

    @Test
    fun `cpu iki okumanin farkidir`() {
        var now = 1_000L
        val m = LiveResourceMeter { now }
        // 100 tik + 100 tik = 200 tik = 2000 ms
        m.sample({ path -> if (path.endsWith("stat")) stat(100, 100) else "1000 500" }, 4000, 8000, nowMs = now)
        now += 1_000L
        val s = m.sample({ path -> if (path.endsWith("stat")) stat(150, 150) else "1000 500" }, 4000, 8000, nowMs = now)
        // 100 tik = 1000 ms CPU / 1000 ms duvar = %100
        assertEquals(100, s.cpuPercent)
    }

    @Test
    fun `ilk ornekte yuzde yok`() {
        val m = LiveResourceMeter { 5_000L }
        val s = m.sample({ "1 2 3" }, 1000, 2000, nowMs = 5_000L)
        assertEquals(-1, s.cpuPercent)
    }

    @Test
    fun `okunamayan proc sifir degil eksi bir`() {
        val m = LiveResourceMeter { 1L }
        val s = m.sample({ null }, 1000, 2000, nowMs = 1L)
        assertEquals(-1, s.rssMb)
        assertEquals(-1, s.cpuTotalMs)
    }

    @Test
    fun `parantezli surec adi alanlari kaydirmaz`() {
        val ms = LiveResourceMeter.parseCpuMs(stat(100, 50))
        assertEquals(1500L, ms)
    }

    @Test
    fun `bozuk stat eksi bir doner`() {
        assertEquals(-1L, LiveResourceMeter.parseCpuMs("bozuk"))
        assertEquals(-1L, LiveResourceMeter.parseCpuMs("1234 (x) S"))
    }

    @Test
    fun `rss sayfadan mb hesaplanir`() {
        val m = LiveResourceMeter { 1L }
        // 2. alan sayfa sayısı: 300 000 sayfa × 4 KB = 1 171 MB
        val s = m.sample({ path -> if (path.endsWith("statm")) "600000 300000 100 0 0 0 0" else stat(0, 0) }, 1, 2, nowMs = 1L)
        assertEquals(1171, s.rssMb)
    }

    @Test
    fun `olculemeyenler acikca listelenir`() {
        val s = LiveResourceMeter { 1L }.sample({ null }, 0, 0, nowMs = 1L)
        assertEquals(listOf("üye başına CPU", "GPU kullanımı"), s.unmeasurable)
    }
}
