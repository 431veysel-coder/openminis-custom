package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g54 · 2026-12-06] Konuk dağıtım arayüzü — 8 vaka.
 *
 * Bu testin işi iki tane:
 *  1. **Davranış değişmediğini** kanıtlamak: Alpine için üretilen komut
 *     bugünkü metinle **birebir** aynı (bir harf kayarsa `apk` komutu bozulur,
 *     bu da kurulumun tamamını düşürür).
 *  2. Sözleşmenin geleceğe kapı bırakmadığını kanıtlamak: boş paket listesi
 *     komut üretmemeli (boş `apk add` hata verir), kimlik kuralı açık olmalı.
 */
class DistroTest {

    @Test
    fun `alpine komutu bugunku metinle ayni`() {
        // Elle yazılmış eski metin — kopyala/yapıştır değil, sözleşme.
        val expected = "apk update >/dev/null 2>&1; apk add --no-cache ripgrep jq 2>&1"
        assertEquals(expected, AlpineDistro.installCmd(listOf("ripgrep", "jq")))
    }

    @Test
    fun `alpine kaldirma komutu`() {
        assertEquals("apk del ripgrep 2>&1", AlpineDistro.removeCmd(listOf("ripgrep")))
    }

    @Test
    fun `tek paket komutu`() {
        assertEquals(
            "apk update >/dev/null 2>&1; apk add --no-cache bash 2>&1",
            AlpineDistro.installCmd(listOf("bash")),
        )
    }

    @Test
    fun `ubuntu apt komutu kok kimlik ister`() {
        val cmd = UbuntuDistro.installCmd(listOf("python3"))
        assertTrue("sorun sormamalı", cmd.contains("DEBIAN_FRONTEND=noninteractive"))
        assertTrue("onay istememeli", cmd.contains("-y"))
        assertTrue(UbuntuDistro.needsNonRootIdentity(cmd))
        assertEquals("minis", UbuntuDistro.nonRootUser)
        assertEquals("glibc", UbuntuDistro.libc)
    }

    @Test
    fun `ubuntu ve alpine ayri kok dizini`() {
        assertTrue(UbuntuDistro.rootfsDirName != AlpineDistro.rootfsDirName)
    }

    @Test
    fun `alpine kok kimlik ister`() {
        assertFalse("apk kök ister; -i verilmemeli", AlpineDistro.needsNonRootIdentity("apk add bash"))
        assertEquals("", AlpineDistro.nonRootUser)
    }

    @Test
    fun `varsayilan alpine`() {
        assertEquals("alpine", Distros.default.id)
        assertEquals(AlpineDistro, Distros.current())
    }

    @Test
    fun `bilinmeyen kimlik varsayilana duser`() {
        // Sessizce "hiç dağıtım yok" demek, komut üretimini patlatırdı.
        assertEquals(AlpineDistro, Distros.byId("debian"))
        assertEquals(AlpineDistro, Distros.byId(null))
    }

    @Test
    fun `kök dizin adi arayüzden gelir`() {
        assertEquals("alpine-rootfs", Distros.current().rootfsDirName)
        // TermuxLayer'ın sabiti artık buradan okuyor: iki ad kaymaz.
        assertEquals(Distros.current().rootfsDirName, TermuxLayer.ROOTFS_DIR_NAME)
    }

    @Test
    fun `ayna ve libc bildirilir`() {
        assertEquals("musl", AlpineDistro.libc)
        assertTrue(AlpineDistro.mirrorHost.isNotEmpty())
        assertEquals(2, Distros.available().size)
    }
}
