package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/**
 * [g56 · 2026-12-06] İki kök dizin — 9 vaka.
 *
 * Kilitlenen sözler: iki kök **yan yana** durabilir · "dizin var" **kurulu
 * değildir** (işaret gerekir) · ölçülmemiş süre `0` değil `null`'dır.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class GuestRootsTest {

    private lateinit var ctx: android.content.Context

    @Before
    fun setUp() {
        ctx = RuntimeEnvironment.getApplication()
        // Her test temiz başlasın.
        Distros.available().forEach { d ->
            GuestRoots.rootDirFor(ctx, d).deleteRecursively()
        }
    }

    @Test
    fun `kök dizin dağıtımın adıyla`() {
        val dir = GuestRoots.rootDirFor(ctx, AlpineDistro)
        assertEquals("alpine-rootfs", dir.name)
        assertTrue(dir.parentFile.absolutePath == ctx.filesDir.absolutePath)
    }

    @Test
    fun `bos dizin kurulu degildir`() {
        GuestRoots.rootDirFor(ctx, AlpineDistro).mkdirs()
        assertFalse("işaret yoksa kurulu sayılmaz", GuestRoots.installed(ctx, AlpineDistro))
    }

    @Test
    fun `isaret yazilinca kurulu`() {
        assertTrue(GuestRoots.markInstalled(ctx, AlpineDistro))
        assertTrue(GuestRoots.installed(ctx, AlpineDistro))
    }

    @Test
    fun `iki kok yan yana durabilir`() {
        GuestRoots.markInstalled(ctx, AlpineDistro)
        GuestRoots.markInstalled(ctx, UbuntuDistro)
        assertTrue(GuestRoots.installed(ctx, AlpineDistro))
        assertTrue(GuestRoots.installed(ctx, UbuntuDistro))
        // Farklı dizinler: biri silinince diğeri etkilenmez.
        assertTrue(
            GuestRoots.rootDirFor(ctx, AlpineDistro).absolutePath !=
                GuestRoots.rootDirFor(ctx, UbuntuDistro).absolutePath,
        )
        GuestRoots.rootDirFor(ctx, UbuntuDistro).deleteRecursively()
        assertTrue("Alpine sağ kalmalı", GuestRoots.installed(ctx, AlpineDistro))
    }

    @Test
    fun `boyut dosyalardan hesaplanir`() {
        val dir = GuestRoots.rootDirFor(ctx, AlpineDistro)
        GuestRoots.markInstalled(ctx, AlpineDistro)
        File(dir, "a.bin").writeBytes(ByteArray(1024))
        assertTrue("boyut 1 KB'tan büyük olmalı", GuestRoots.sizeBytes(ctx, AlpineDistro) >= 1024L)
    }

    @Test
    fun `olculmemis sure null`() {
        assertNull("hiç ölçülmediyse 0 değil null", GuestRoots.extractMs(ctx, AlpineDistro))
    }

    @Test
    fun `olculen sure okunur`() {
        GuestRoots.recordExtractMs(ctx, AlpineDistro, 5_000L)
        assertEquals(5_000L, GuestRoots.extractMs(ctx, AlpineDistro))
    }

    @Test
    fun `ozet kurulu degilse tire gosterir`() {
        val s = GuestRoots.summaries(ctx).first { it.distro.id == "alpine" }
        assertFalse(s.installed)
        assertEquals("—", s.sizeLabel)
        assertNull(s.timeLabel)
    }

    @Test
    fun `ozet kuruluysa boyut ve sure`() {
        GuestRoots.markInstalled(ctx, AlpineDistro)
        GuestRoots.recordExtractMs(ctx, AlpineDistro, 5_000L)
        val s = GuestRoots.summaries(ctx).first { it.distro.id == "alpine" }
        assertTrue(s.installed)
        assertNotNull(s.timeLabel)
        assertTrue("5 saniye görünmeli", s.timeLabel!!.startsWith("5"))
    }
}
