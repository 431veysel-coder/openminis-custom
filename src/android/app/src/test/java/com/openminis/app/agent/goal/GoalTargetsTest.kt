package com.openminis.app.agent.goal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-10 · p9] Hedef ölçütleri — 9 vaka, Android'siz.
 *
 * Ölçülen arıza: `done()` kanıt istiyordu ama **neye göre** olduğu serbest
 * metindi. Ölçüt eklenince kanıtın ölçüsü de hedefin içinde yaşıyor.
 */
class GoalTargetsTest {

    private fun item(t: List<String> = emptyList()): Goal.Item = Goal.Item(text = "sürümü çıkar")
        .let { g -> t.fold(g) { acc, s -> (Goal.addTarget(acc, s) as Goal.Result.Ok).goal } }

    @Test
    fun `olcut eklenir ve siraya girer`() {
        val g = item(listOf("kapı yeşil", "APK yayında"))
        assertEquals(2, g.targets.size)
        assertEquals("kapı yeşil", g.targets[0].text)
        assertFalse(g.targets[0].met)
    }

    @Test
    fun `bos olcut reddedilir`() {
        val r = Goal.addTarget(item(), "   ")
        assertTrue(r is Goal.Result.Rejected)
        assertEquals("ölçüt boş olamaz", (r as Goal.Result.Rejected).why)
    }

    @Test
    fun `tavan asilirsa reddedilir`() {
        val g = item(List(Goal.MAX_TARGETS) { "ölçüt $it" })
        val r = Goal.addTarget(g, "fazla")
        assertTrue(r is Goal.Result.Rejected)
    }

    @Test
    fun `ayni olcut iki kez eklenmez`() {
        val g = item(listOf("kapı yeşil"))
        val r = Goal.addTarget(g, "KAPI YEŞİL")
        assertTrue(r is Goal.Result.Rejected)
    }

    @Test
    fun `isaretleme metni degistirmez`() {
        val g = item(listOf("a", "b"))
        val t = (Goal.toggleTarget(g, 1) as Goal.Result.Ok).goal
        assertTrue(t.targets[1].met)
        assertEquals("b", t.targets[1].text)
        assertFalse(t.targets[0].met)
    }

    @Test
    fun `geri alinabilir`() {
        val g = item(listOf("a"))
        val bir = (Goal.toggleTarget(g, 0) as Goal.Result.Ok).goal
        val iki = (Goal.toggleTarget(bir, 0) as Goal.Result.Ok).goal
        assertFalse(iki.targets[0].met)
    }

    @Test
    fun `olmayan indeks reddedilir`() {
        assertTrue(Goal.toggleTarget(item(), 3) is Goal.Result.Rejected)
    }

    @Test
    fun `istem satiri olcutleri tasir`() {
        val g = item(listOf("kapı yeşil", "APK yayında"))
        val isaretli = (Goal.toggleTarget(g, 0) as Goal.Result.Ok).goal
        val satir = Goal.promptLine(isaretli)!!
        assertTrue(satir.startsWith("HEDEF: sürümü çıkar"))
        assertTrue(satir.contains("kabul ölçütleri"))
        assertTrue(satir.contains("[x] kapı yeşil"))
        assertTrue(satir.contains("[ ] APK yayında"))
    }

    @Test
    fun `olcut yoksa istem satiri sismez`() {
        val satir = Goal.promptLine(item())!!
        assertEquals("HEDEF: sürümü çıkar", satir)
        assertFalse(satir.contains("ölçüt"))
    }

    @Test
    fun `cip ilerleme yazar ama olcutsuz sifir yazmaz`() {
        assertFalse(item().chip().contains("/"))
        val g = item(listOf("a", "b", "c"))
        val iki = (Goal.toggleTarget(
            (Goal.toggleTarget(g, 0) as Goal.Result.Ok).goal, 1
        ) as Goal.Result.Ok).goal
        assertTrue(iki.chip().contains("(2/3)"))
        assertTrue(item(listOf("a")).chip().contains("(0/1)"))
    }
}
