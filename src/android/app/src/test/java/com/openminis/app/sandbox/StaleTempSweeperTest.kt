package com.openminis.app.sandbox

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g46 · 2026-12-06] Bayat /tmp seçimi — 8 vaka.
 *
 * Karar geri alınamaz: yanlış seçim kullanıcının verisini siler. Üç koruma test
 * ediliyor — yaş eşiği, symlink'e inmeme, beyaz liste.
 */
class StaleTempSweeperTest {

    private val now = 1_000_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun entry(
        name: String,
        ageMs: Long? = 2 * day,
        dir: Boolean = true,
        link: Boolean = false,
        inUse: Boolean = false,
    ) = StaleTempSweeper.Entry(
        name = name,
        modifiedAtMs = ageMs?.let { now - it },
        isDirectory = dir,
        isSymlink = link,
        inUse = inUse,
    )

    @Test
    fun `bayat dizin silinir`() {
        val p = StaleTempSweeper.plan(listOf(entry("pip-build-abc")), now)
        assertEquals(1, p.delete.size)
        assertEquals("pip-build-abc", p.delete.first().name)
    }

    @Test
    fun `yeni dizin korunur`() {
        val p = StaleTempSweeper.plan(listOf(entry("gradle9876", ageMs = 60_000)), now)
        assertTrue(p.isEmpty)
        assertTrue(p.keep.first().second.contains("yaş eşiği"))
    }

    @Test
    fun `yasi bilinmeyen silinmez`() {
        val p = StaleTempSweeper.plan(listOf(entry("gizem", ageMs = null)), now)
        assertTrue(p.isEmpty)
        assertTrue(p.keep.first().second.contains("bilinmiyor"))
    }

    @Test
    fun `kullanimdaki dizin korunur`() {
        val p = StaleTempSweeper.plan(listOf(entry("aktif", inUse = true)), now)
        assertTrue(p.isEmpty)
    }

    @Test
    fun `beyaz liste korunur`() {
        val p = StaleTempSweeper.plan(
            listOf(entry(".X11-unix"), entry("tmp"), entry(".ICE-unix")),
            now,
        )
        assertTrue(p.isEmpty)
        assertEquals(3, p.keep.size)
    }

    @Test
    fun `symlink plana girmez ama bayat bag ayri listede`() {
        val link = entry("kacis", link = true)
        assertTrue("hedefe inilmez", StaleTempSweeper.plan(listOf(link), now).isEmpty)
        assertEquals(listOf("kacis"), StaleTempSweeper.staleLinks(listOf(link), now).map { it.name })
    }

    @Test
    fun `yas esigi tam sinirda silinir`() {
        val p = StaleTempSweeper.plan(listOf(entry("sinir", ageMs = StaleTempSweeper.MIN_AGE_MS)), now)
        assertEquals(1, p.delete.size)
    }

    @Test
    fun `tur siniri uygulanir ve digerleri korunur`() {
        val many = (1..5).map { entry("d$it") }
        val p = StaleTempSweeper.plan(many, now, limit = 3)
        assertEquals(3, p.delete.size)
        assertEquals(2, p.keep.size)
        assertTrue(p.keep.all { it.second.contains("tur sınırı") })
        assertFalse(p.summary().isBlank())
        assertTrue(p.summary().contains("3"))
    }
}
