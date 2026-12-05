package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [g45 · 2026-12-05] Konuk `TMPDIR` sabitlemesi — 4 vaka.
 *
 * Kaynak: aynı atadan gelen `tall-1997/OpenMinis-Linux` (`LINUX.md`): misafir
 * Android'in `TMPDIR`'ını (uygulama cache dizini) devralınca `dpkg`/`apt`
 * kendi dizinini açamıyor ve kurulum yarıda kalıyor.
 */
class GuestTempPinTest {

    @Test
    fun `uc anahtar da konuk tmp`() {
        val env = mutableMapOf<String, String>()
        PRootKernel.pinGuestTmp(env)
        assertEquals("/tmp", env["TMPDIR"])
        assertEquals("/tmp", env["TMP"])
        assertEquals("/tmp", env["TEMP"])
    }

    @Test
    fun `host cache degeri ezer`() {
        val env = mutableMapOf("TMPDIR" to "/data/user/0/com.minis.x/cache")
        PRootKernel.pinGuestTmp(env)
        assertEquals("/tmp", env["TMPDIR"])
    }

    @Test
    fun `proot kendi gecici dizinine dokunmaz`() {
        // PROOT_TMP_DIR host yoludur; konuğunkine karıştırmak proot'u kırar.
        val env = mutableMapOf("PROOT_TMP_DIR" to "/data/local/tmp/proot")
        PRootKernel.pinGuestTmp(env)
        assertEquals("/data/local/tmp/proot", env["PROOT_TMP_DIR"])
    }

    @Test
    fun `diger degiskenler korunur`() {
        val env = mutableMapOf("PATH" to "/usr/bin", "HOME" to "/root")
        PRootKernel.pinGuestTmp(env)
        assertEquals("/usr/bin", env["PATH"])
        assertEquals("/root", env["HOME"])
        assertEquals(5, env.size)
    }
}
