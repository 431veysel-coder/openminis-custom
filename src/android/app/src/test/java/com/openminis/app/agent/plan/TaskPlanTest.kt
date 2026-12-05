package com.openminis.app.agent.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Görev sırası çekirdeği — 14 vaka.
 *
 * Testlerin hepsi **davranışı** sabitliyor, alan listesini değil: yeni bir sayaç
 * eklemek bu testi kırmamalı, davranışı değiştirmek kırmalı.
 */
class TaskPlanTest {

    private fun leaf(id: String, title: String = id, kind: PlanKind = PlanKind.MAIN, group: String = "") =
        PlanNode(id = id, title = title, kind = kind, variantGroup = group)

    // ── Sayaçlar ────────────────────────────────────────────────────────────

    @Test
    fun `progress yalniz yapraklari sayar`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode(
                    id = "a", title = "Ana",
                    children = listOf(leaf("a1"), leaf("a2")),
                ),
                leaf("b"),
            ),
        )
        // 3 yaprak: a1, a2, b. Ana düğüm 'a' sayılmaz.
        assertEquals(TaskPlan.Progress(done = 0, total = 3, skipped = 0), plan.progress())
    }

    @Test
    fun `skipped paydaya girmez`() {
        val plan = TaskPlan(
            roots = listOf(
                leaf("a").copy(state = PlanState.DONE),
                leaf("b").copy(state = PlanState.SKIPPED),
            ),
        )
        val p = plan.progress()
        assertEquals(1, p.done)
        assertEquals(1, p.total)
        assertEquals(1, p.skipped)
        assertEquals(100, p.percent)
    }

    @Test
    fun `bos plan yuzde 100 demez`() {
        val p = TaskPlan().progress()
        assertEquals(0, p.percent)
        assertFalse(p.allDone)
    }

    // ── Sıradaki iş ─────────────────────────────────────────────────────────

    @Test
    fun `sirali ana gorev yan gorevden once gelir`() {
        val plan = TaskPlan(
            roots = listOf(
                leaf("yan", kind = PlanKind.SIDE),
                leaf("ana"),
            ),
        )
        assertEquals("ana", plan.next()?.id)
    }

    @Test
    fun `yan gorevler ana gorevler bitince kosar`() {
        val plan = TaskPlan(
            roots = listOf(
                leaf("yan", kind = PlanKind.SIDE),
                leaf("ana").copy(state = PlanState.DONE),
            ),
        )
        assertEquals("yan", plan.next()?.id)
    }

    @Test
    fun `derin once alt gorev once gelir`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode(id = "a", title = "Ana", children = listOf(leaf("a1"), leaf("a2"))),
                leaf("b"),
            ),
        )
        assertEquals("a1", plan.next()?.id)
    }

    @Test
    fun `hepsi bitince next null`() {
        val plan = TaskPlan(roots = listOf(leaf("a").copy(state = PlanState.DONE)))
        assertNull(plan.next())
    }

    // ── Kanıt kuralı ────────────────────────────────────────────────────────

    @Test
    fun `kanitsiz gorev bitmez`() {
        val plan = TaskPlan(roots = listOf(leaf("a")))
        val (next, ok) = plan.complete("a", "   ")
        assertFalse("boş kanıt DONE üretmemeli", ok)
        assertEquals(PlanState.DOING, next.find("a")?.state)
    }

    @Test
    fun `kanitli gorev biter ve kaniti saklar`() {
        val plan = TaskPlan(roots = listOf(leaf("a")))
        val (next, ok) = plan.complete("a", "CI yeşil")
        assertTrue(ok)
        val node = next.find("a")!!
        assertEquals(PlanState.DONE, node.state)
        assertEquals("CI yeşil", node.proof)
    }

    @Test
    fun `alt gorev guncellemesi kardesleri bozmaz`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode(id = "a", title = "Ana", children = listOf(leaf("a1"), leaf("a2"))),
                leaf("b").copy(state = PlanState.DOING),
            ),
        )
        val next = plan.update("a1") { it.copy(state = PlanState.DONE, proof = "x") }
        assertEquals(PlanState.DONE, next.find("a1")?.state)
        assertEquals(PlanState.PENDING, next.find("a2")?.state)
        assertEquals(PlanState.DOING, next.find("b")?.state)
    }

    // ── Varyantlar ──────────────────────────────────────────────────────────

    @Test
    fun `varyant secilince ayni gruptaki digerleri atlanir`() {
        val plan = TaskPlan(
            roots = listOf(
                leaf("v1", kind = PlanKind.VARIANT, group = "yol"),
                leaf("v2", kind = PlanKind.VARIANT, group = "yol"),
                leaf("v3", kind = PlanKind.VARIANT, group = "baska"),
            ),
        )
        val next = plan.pickVariant("v1")
        assertEquals(PlanState.DOING, next.find("v1")?.state)
        assertEquals(PlanState.SKIPPED, next.find("v2")?.state)
        assertEquals("farklı grup kapanmamalı", PlanState.PENDING, next.find("v3")?.state)
    }

    @Test
    fun `grupsuz varyant kardes kapatmaz`() {
        val plan = TaskPlan(
            roots = listOf(
                leaf("v1", kind = PlanKind.VARIANT),
                leaf("v2", kind = PlanKind.VARIANT),
            ),
        )
        val next = plan.pickVariant("v1")
        assertEquals(PlanState.PENDING, next.find("v2")?.state)
    }

    @Test
    fun `farkli dallardaki ayni grup birlikte kapanir`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode(
                    id = "a", title = "A yolu",
                    children = listOf(leaf("v1", kind = PlanKind.VARIANT, group = "g")),
                ),
                PlanNode(
                    id = "b", title = "B yolu",
                    children = listOf(leaf("v2", kind = PlanKind.VARIANT, group = "g")),
                ),
            ),
        )
        val next = plan.pickVariant("v1")
        assertEquals(PlanState.SKIPPED, next.find("v2")?.state)
    }

    // ── Kodlama ─────────────────────────────────────────────────────────────

    @Test
    fun `json turu agaci ve kaniti korur`() {
        val plan = TaskPlan(
            title = "Sürüm",
            roots = listOf(
                PlanNode(
                    id = "a", title = "Ana", state = PlanState.DOING,
                    children = listOf(leaf("a1").copy(state = PlanState.DONE, proof = "test")),
                ),
                leaf("v", kind = PlanKind.VARIANT, group = "g"),
            ),
        )
        val back = TaskPlan.fromJson(plan.toJson())
        assertEquals("Sürüm", back.title)
        assertEquals(plan.progress(), back.progress())
        assertEquals("test", back.find("a1")?.proof)
        assertEquals(PlanKind.VARIANT, back.find("v")?.kind)
        assertEquals("g", back.find("v")?.variantGroup)
    }

    @Test
    fun `bozuk json bos plan doner ve istisna atmaz`() {
        assertEquals(TaskPlan(), TaskPlan.fromJson("{bozuk"))
        assertEquals(TaskPlan(), TaskPlan.fromJson(null))
        assertEquals(TaskPlan(), TaskPlan.fromJson(""))
    }

    @Test
    fun `kimliksiz veya basliksiz dugum atlanir`() {
        val raw = """{"v":1,"roots":[{"id":"","title":"x"},{"id":"a","title":""},{"id":"ok","title":"iyi"}]}"""
        val plan = TaskPlan.fromJson(raw)
        assertEquals(1, plan.leaves().size)
        assertEquals("ok", plan.leaves().first().first.id)
    }

    // ── Sıra değiştirme ─────────────────────────────────────────────────────

    @Test
    fun `move kardesler arasinda yer degistirir`() {
        val plan = TaskPlan(roots = listOf(leaf("a"), leaf("b"), leaf("c")))
        assertEquals(listOf("b", "a", "c"), plan.move("a", 1).roots.map { it.id })
        assertEquals(listOf("a", "c", "b"), plan.move("c", -1).roots.map { it.id })
    }

    @Test
    fun `kenardaki dugum yerinde kalir`() {
        val plan = TaskPlan(roots = listOf(leaf("a"), leaf("b")))
        assertEquals(listOf("a", "b"), plan.move("a", -1).roots.map { it.id })
        assertEquals(listOf("a", "b"), plan.move("b", 1).roots.map { it.id })
    }

    @Test
    fun `alt gorev kendi kardesleri arasinda hareket eder`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode(id = "p", title = "Üst", children = listOf(leaf("x"), leaf("y"))),
                leaf("q"),
            ),
        )
        val moved = plan.move("y", -1)
        assertEquals(listOf("y", "x"), moved.find("p")!!.children.map { it.id })
        assertEquals("q", moved.roots[1].id)
    }

    @Test
    fun `ilk ve son sorgusu dogru`() {
        val plan = TaskPlan(roots = listOf(leaf("a"), leaf("b"), leaf("c")))
        assertTrue(plan.isFirst("a"))
        assertFalse(plan.isFirst("b"))
        assertTrue(plan.isLast("c"))
        assertFalse(plan.isLast("a"))
    }

    @Test
    fun `childId cakismayan kimlik uretir`() {
        val ids = TaskPlan.allIds(listOf(leaf("t1"), PlanNode(id = "t2", title = "x", children = listOf(leaf("t3")))))
        assertEquals(setOf("t1", "t2", "t3"), ids)
        val fresh = TaskPlan.childId(ids)
        assertFalse(ids.contains(fresh))
        assertNotNull(fresh)
    }
}
