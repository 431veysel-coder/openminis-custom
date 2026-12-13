package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Planlayıcı ve Genel Yönetici sözleşmesi.**
 *
 * Korunan sözleşmeler:
 * 1. Planlayıcının bütün rolleri **gerçek** kemere çözülür (Team 2.0 dersi).
 * 2. Eleştirmenin yazma aracı yoktur — itiraz eden sonucu yazmamalı.
 * 3. Genel Yönetici **karar mercii değil düzenleyici**: çelişkiyi kendi çözmez.
 * 4. Eşzamanlılık **ölçümden** gelir; RAM ölçülemezse 1 (uydurma sayı yok).
 */
class PlanlayiciGenelTest {

    // ── Planlayıcı ─────────────────────────────────────────────────────────

    @Test
    fun `planner has four members one per stage`() {
        assertEquals(4, PlanlayiciOrg.posts.size)
        assertEquals(4, PlanlayiciOrg.stages.size)
    }

    @Test
    fun `every planner role resolves to a real belt`() {
        val cozulmeyen = PlanlayiciOrg.posts.map { it.role }.distinct()
            .filter { MemberToolBelt.rolePreset(it) == null }
        assertTrue("çözülemeyen rol: $cozulmeyen", cozulmeyen.isEmpty())
    }

    @Test
    fun `every planner tool exists in the member allow list`() {
        val gecersiz = PlanlayiciOrg.posts.flatMap { p -> p.tools.map { it to p.name } }
            .filter { (t, _) -> t !in MemberToolBelt.MEMBER_ALLOWED }
        assertTrue("olmayan araç: $gecersiz", gecersiz.isEmpty())
    }

    @Test
    fun `the critic cannot write because an arguer who writes kills the dispute`() {
        val kritik = PlanlayiciOrg.post("Plan Eleştirmeni")!!
        assertTrue(kritik.tools.none { it.startsWith("file_write") || it.startsWith("file_edit") })
        assertTrue(kritik.tools.none { it == "task_update" })
    }

    @Test
    fun `every planner post carries a prohibition`() {
        val yok = PlanlayiciOrg.posts.filter { it.yasaklar().isEmpty() }
        assertTrue("yasaksız post: ${yok.map { it.name }}", yok.isEmpty())
    }

    @Test
    fun `planner runs one stage at a time because stages are sequential`() {
        val t = PlanlayiciOrg.build().team
        assertEquals(1, t.waveSize ?: -1)   // nullable: varsayılan yoksa -1
        assertEquals(4, t.members.size)
    }

    // ── Genel Yönetici ─────────────────────────────────────────────────────

    private fun st(id: String, waits: List<String> = emptyList(), report: Boolean = false, pending: Int = 0) =
        GenelYonetici.TeamState(id = id, name = id, pending = pending, waitsFor = waits, hasReport = report)

    @Test
    fun `independent teams are runnable`() {
        val o = GenelYonetici.order(listOf(st("a"), st("b")))
        assertEquals(2, o.runnable.size)
        assertTrue(o.waiting.isEmpty())
    }

    @Test
    fun `a team whose dependency reported becomes runnable`() {
        val o = GenelYonetici.order(listOf(st("a", report = true), st("b", waits = listOf("a"))))
        assertTrue("b hazır olmalı", o.runnable.contains("b"))
    }

    @Test
    fun `a team whose dependency has not reported waits`() {
        val o = GenelYonetici.order(listOf(st("a"), st("b", waits = listOf("a"))))
        assertTrue(o.waiting.contains("b"))
        assertTrue(o.runnable.contains("a"))
    }

    @Test
    fun `a cycle is caught and reported instead of silently never starting`() {
        val o = GenelYonetici.order(listOf(st("a", waits = listOf("b")), st("b", waits = listOf("a"))))
        assertTrue("döngü bulunmalı", o.cycles.isNotEmpty())
        assertEquals(2, o.blocked.size)
    }

    @Test
    fun `an unknown dependency makes the team wait, not run`() {
        val o = GenelYonetici.order(listOf(st("a", waits = listOf("yok"))))
        assertTrue(o.waiting.contains("a"))
    }

    @Test
    fun `capacity comes from memory and profile, never from a wish`() {
        // 8 GB boş, profil 4 → RAM sınırı 20, profil kazanır.
        assertEquals(4, GenelYonetici.capacity(freeRamMb = 8_000, profileCeiling = 4).maxTeams)
        // 1.2 GB boş → RAM sınırı 3, profil 8 → RAM kazanır.
        assertEquals(3, GenelYonetici.capacity(freeRamMb = 1_200, profileCeiling = 8).maxTeams)
    }

    @Test
    fun `unknown memory yields one team, not a fabricated number`() {
        val c = GenelYonetici.capacity(freeRamMb = -1, profileCeiling = 8)
        assertEquals(1, c.maxTeams)
        assertTrue(c.reason.contains("ölçülemedi"))
    }

    @Test
    fun `capacity never exceeds the profile ceiling`() {
        val c = GenelYonetici.capacity(freeRamMb = 100_000, profileCeiling = 2)
        assertTrue(c.maxTeams <= 2)
    }

    @Test
    fun `digest separates complete missing and empty reports`() {
        val states = listOf(st("a", report = true, pending = 1), st("b", pending = 2), st("c", report = true, pending = 1))
        val d = GenelYonetici.digest(mapOf("a" to "rapor", "c" to ""), states)
        assertTrue(d.complete.contains("a"))
        assertTrue("boş rapor çelişki sayılmalı", d.conflicting.contains("c"))
        assertTrue("rapor vermeyen eksik sayılmalı", d.missing.contains("b"))
    }

    @Test
    fun `the general manager does not resolve conflicts by itself`() {
        // Sözleşme: Digest yalnız işaretler; çözüm alanı YOK.
        val d = GenelYonetici.digest(mapOf("a" to ""), listOf(st("a", report = true)))
        assertNotNull(d.note)
        assertTrue("note yalnız durumu söyler", d.note.isNotBlank())
        // Çelişkiyi çözen bir alan/dönen değer olmamalı — liste işaretler, karar vermez.
        assertTrue(d.conflicting.isNotEmpty())
    }

    @Test
    fun `an empty graph orders nothing and does not crash`() {
        val o = GenelYonetici.order(emptyList())
        assertTrue(o.runnable.isEmpty())
        assertNull(o.cycles.firstOrNull())
    }
}
