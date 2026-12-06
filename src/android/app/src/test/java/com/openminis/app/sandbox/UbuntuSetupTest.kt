package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g57 · 2026-12-06] Ubuntu apt yolu — 12 vaka.
 *
 * Üç klasik arıza burada kilitleniyor: **yanlış ayna** (archive), **CA yok**
 * (https ile başlamak), "dev/pts yok" (dpkg postinst ölür). Her biri gerçek
 * çıktı metniyle sınanıyor — kurgu değil, bu depoda görülmüş metinler.
 */
class UbuntuSetupTest {

    // ── sources.list ────────────────────────────────────────────────────────

    @Test
    fun `ports aynasi kullanilir varsayilan http`() {
        val list = UbuntuSetup.sourcesList()
        assertTrue(list.contains("ports.ubuntu.com"))
        assertFalse("archive arm64'te boş — asla kullanılmamalı", list.contains("archive.ubuntu.com"))
        assertTrue(list.startsWith("deb http://"))
    }

    @Test
    fun `uc bilesen satiri var`() {
        val lines = UbuntuSetup.sourcesList().trim().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].contains(" noble main universe"))
        assertTrue(lines[1].contains("noble-updates"))
        assertTrue(lines[2].contains("noble-security"))
    }

    @Test
    fun `https secenegi CA kurulduktan sonra`() {
        val https = UbuntuSetup.sourcesList(https = true)
        assertTrue(https.contains("https://ports.ubuntu.com"))
        // Ana bilgisayar aynı kalmalı; yalnız şema değişir.
        assertTrue(https.replace("https://", "").contains("ports.ubuntu.com/ubuntu-ports noble main"))
    }

    // ── Adımlar ─────────────────────────────────────────────────────────────

    @Test
    fun `adimlar baglayici sirada`() {
        val ids = UbuntuSetup.steps().map { it.id }
        assertEquals(
            listOf("pts", "sources", "update", "ca", "dpkg-repair", "user", "tz"),
            ids,
        )
    }

    @Test
    fun `her adim neden onemli oldugunu yazar`() {
        UbuntuSetup.steps().forEach { step ->
            assertTrue("${step.id} gerekçesiz", step.whyItMatters.length > 15)
            assertTrue("${step.id} komutsuz", step.command.isNotBlank())
        }
    }

    @Test
    fun `apt komutlari soru sormaz`() {
        UbuntuSetup.steps().filter { it.command.contains("apt-get") }.forEach {
            assertTrue("${it.id}: DEBIAN_FRONTEND gerekli", it.command.contains("DEBIAN_FRONTEND=noninteractive"))
        }
    }

    @Test
    fun `kullanici adimi kok olmayan kimligi acar`() {
        val user = UbuntuSetup.steps().first { it.id == "user" }
        assertTrue(user.command.contains(UbuntuDistro.nonRootUser))
        assertTrue("zaten varsa hata vermemeli", user.command.contains("||"))
    }

    @Test
    fun `apt komutlari pty kullanmaz`() {
        // Ölçüldü: Android'de devpts mode=600, apt pty açamıyor -> kurulum ölüyor.
        UbuntuSetup.steps().filter { it.command.contains("apt-get") }.forEach {
            assertTrue("${it.id}: No-Pty bayrağı gerekli", it.command.contains("No-Pty=true"))
        }
        assertTrue(UbuntuDistro.installCmd(listOf("jq")).contains("No-Pty=true"))
        assertTrue(UbuntuDistro.removeCmd(listOf("jq")).contains("No-Pty=true"))
    }

    @Test
    fun `proc arizasi java kurulumunu adlandirir`() {
        val why = UbuntuSetup.diagnose(
            "the java command requires a mounted proc fs (/proc).",
        )
        assertNotNull(why)
        assertTrue(why!!.contains("/proc"))
        assertTrue("çözüm söylenmeli", why.contains("-b /proc"))
    }

    // ── Teşhis ──────────────────────────────────────────────────────────────

    @Test
    fun `pts arizasi adlandirilir`() {
        val out = "E: Can not write log (Is /dev/pts mounted?) - posix_openpt (2: No such file or directory)"
        val why = UbuntuSetup.diagnose(out)
        assertNotNull(why)
        assertTrue(why!!.contains("/dev/pts"))
    }

    @Test
    fun `yanlis ayna adlandirilir`() {
        val out = "Err:1 http://archive.ubuntu.com/ubuntu noble/main arm64 Packages 404 Not Found"
        val why = UbuntuSetup.diagnose(out)
        assertNotNull(why)
        assertTrue(why!!.contains("ports.ubuntu.com"))
    }

    @Test
    fun `ca arizasi adlandirilir`() {
        val why = UbuntuSetup.diagnose("E: Failed to fetch https://... Certificate verification failed")
        assertNotNull(why)
        assertTrue(why!!.contains("CA"))
    }

    @Test
    fun `dns ve kilit ayri adlandirilir`() {
        assertTrue(
            UbuntuSetup.diagnose("Temporary failure resolving 'ports.ubuntu.com'")!!.contains("resolv"),
        )
        assertTrue(
            UbuntuSetup.diagnose("E: Could not get lock /var/lib/dpkg/lock-frontend")!!.contains("kilit"),
        )
    }

    @Test
    fun `temiz cikti basarili`() {
        val clean = "Get:1 http://ports.ubuntu.com noble InRelease [118 kB]\nReading package lists... Done"
        assertNull(UbuntuSetup.diagnose(clean))
        assertTrue(UbuntuSetup.succeeded(clean))
    }

    @Test
    fun `hata ciktisi basarisiz`() {
        assertFalse(UbuntuSetup.succeeded("E: Unable to locate package foo"))
    }
}
