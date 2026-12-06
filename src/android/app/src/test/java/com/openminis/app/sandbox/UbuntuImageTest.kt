package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g55 · 2026-12-06] Ubuntu kök imajı — 10 vaka.
 *
 * Kilitlenen sözler: yarım indirme **devam eder**, bozuk/büyük dosya **baştan**
 * başlar, boyut tam olmalı, SHA256 tutmazsa kurulum **reddedilir**.
 */
class UbuntuImageTest {

    @Test
    fun `olculen boyut ve sha sabitlendi`() {
        assertEquals(29_865_086L, UbuntuImage.EXPECTED_BYTES)
        assertEquals(64, UbuntuImage.SHA256.length)
        assertTrue("doğrulanabilir olmalı", UbuntuImage.verifiable)
    }

    @Test
    fun `uc url sirayla ve hepsi kanonik`() {
        val urls = UbuntuImage.urls()
        assertEquals(3, urls.size)
        urls.forEach { assertTrue(it.startsWith("https://cdimage.ubuntu.com/")) }
        assertTrue(urls.first().contains(UbuntuImage.VERSION))
    }

    @Test
    fun `dosya yoksa bastan`() {
        assertEquals(0L, UbuntuImage.resumeFrom(0L))
    }

    @Test
    fun `yarim indirme devam eder`() {
        val half = UbuntuImage.EXPECTED_BYTES / 2
        assertEquals(half, UbuntuImage.resumeFrom(half))
    }

    @Test
    fun `tam boyut bastan baslar`() {
        // Eşit dosya "bitti" demektir; ona Range atıp 416 almak anlamsız.
        assertEquals(0L, UbuntuImage.resumeFrom(UbuntuImage.EXPECTED_BYTES))
    }

    @Test
    fun `beklenenden buyuk dosya bastan`() {
        assertEquals(0L, UbuntuImage.resumeFrom(UbuntuImage.EXPECTED_BYTES + 1))
    }

    @Test
    fun `boyut kontrolu toleranssiz`() {
        assertTrue(UbuntuImage.sizeOk(UbuntuImage.EXPECTED_BYTES))
        assertFalse(UbuntuImage.sizeOk(UbuntuImage.EXPECTED_BYTES - 1))
        assertFalse(UbuntuImage.sizeOk(UbuntuImage.EXPECTED_BYTES + 1))
    }

    @Test
    fun `dogru dosya kabul`() {
        assertNull(UbuntuImage.verdict(UbuntuImage.EXPECTED_BYTES, UbuntuImage.SHA256))
    }

    @Test
    fun `yanlis sha reddedilir ve neden yazilir`() {
        val why = UbuntuImage.verdict(UbuntuImage.EXPECTED_BYTES, "0".repeat(64))
        assertNotNull(why)
        assertTrue("mesaj SHA'dan söz etmeli", why!!.contains("SHA256"))
    }

    @Test
    fun `kesik indirme reddedilir ve boyut yazilir`() {
        val why = UbuntuImage.verdict(1_000_000L, UbuntuImage.SHA256)
        assertNotNull(why)
        assertTrue("sayı görünmeli", why!!.contains("1000000"))
    }
}
