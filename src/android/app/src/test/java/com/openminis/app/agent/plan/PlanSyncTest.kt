package com.openminis.app.agent.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [P1+P2 · 2026-12-06] Plan ↔ görev sırası — 10 vaka.
 *
 * Kullanıcının iki şikâyeti kilitleniyor:
 *  1. "Planlar 0 görünüyor" → ağaç yazılınca belge **kendiliğinden** doğar.
 *  2. "Sıradaki göreve otomatik geçiş" → bitti işaretlenince sonraki DOING olur.
 */
class PlanSyncTest {

    private fun node(
        id: String,
        title: String,
        state: PlanState = PlanState.PENDING,
        kind: PlanKind = PlanKind.MAIN,
        proof: String = "",
        detail: String = "",
        children: List<PlanNode> = emptyList(),
    ) = PlanNode(id = id, title = title, state = state, kind = kind, proof = proof,
        detail = detail, children = children)

    private fun plan(vararg roots: PlanNode) = TaskPlan(title = "Ekip paketi", roots = roots.toList())

    // ── P1: belge türetme ───────────────────────────────────────────────────

    @Test
    fun `agac yazilinca belge dogar`() {
        val p = plan(node("t1", "Üye kimliği"), node("t2", "Tur döngüsü"))
        val doc = PlanSync.render(p, previous = null, nowMs = 1_000L)
        assertNotNull("boş plan belgesi üretilmez ama bu plan dolu", doc)
        assertEquals("Ekip paketi", doc!!.title)
        assertTrue(doc.body.contains("- [ ] Üye kimliği"))
        assertTrue(doc.body.contains("0/2"))
    }

    @Test
    fun `bos agac belge uretmez`() {
        assertNull(PlanSync.render(TaskPlan(), null, 1L))
    }

    @Test
    fun `biten gorev kutucuklu ve kanitli yazilir`() {
        val p = plan(node("t1", "Üye kimliği", state = PlanState.DONE, proof = "11 test"))
        val doc = PlanSync.render(p, null, 1L)!!
        assertTrue(doc.body.contains("- [x] Üye kimliği"))
        assertTrue("kanıt belgede görünmeli", doc.body.contains("kanıt: 11 test"))
    }

    @Test
    fun `alt gorevler girintili ve yan isaretli`() {
        val p = plan(
            node(
                "t1", "Ekip",
                children = listOf(
                    node("t1a", "Kimlik"),
                    node("t1b", "Log", kind = PlanKind.SIDE),
                ),
            ),
        )
        val doc = PlanSync.render(p, null, 1L)!!
        assertTrue(doc.body.contains("  - [ ] Kimlik"))
        assertTrue(doc.body.contains("(yan)"))
    }

    @Test
    fun `hepsi bitince belge kapanir`() {
        val p = plan(node("t1", "a", state = PlanState.DONE, proof = "ok"))
        assertEquals(PlanStatus.CLOSED, PlanSync.render(p, null, 1L)!!.status)
        val open = plan(node("t1", "a"))
        assertEquals(PlanStatus.OPEN, PlanSync.render(open, null, 1L)!!.status)
    }

    @Test
    fun `ayni belge yerinde guncellenir, yenisi eklenmez`() {
        val old = PlanDoc(id = "auto", title = "eski", body = "", createdAtMs = 5L)
        val user = PlanDoc(id = "u1", title = "kullanıcı planı", body = "")
        val next = PlanSync.render(plan(node("t1", "yeni iş")), old, 9L)!!
        val merged = PlanSync.merge(listOf(user, old), next)
        assertEquals(2, merged.size)
        assertEquals("auto", merged[1].id)
        assertEquals("kullanıcı planı", merged[0].title)
        assertEquals("createdAt korunur", 5L, merged[1].createdAtMs)
    }

    @Test
    fun `belge yoksa basa eklenir`() {
        val user = PlanDoc(id = "u1", title = "elle", body = "")
        val merged = PlanSync.merge(listOf(user), PlanSync.render(plan(node("t1", "a")), null, 1L)!!)
        assertEquals(2, merged.size)
        assertEquals("auto", merged.first().id)
    }

    @Test
    fun `belge ilerlemesi govdeden okunur`() {
        val doc = PlanDoc(
            id = "x", title = "t",
            body = "- [x] a\n- [ ] b\n  - [X] c\n- [ ] d\n",
        )
        assertEquals(2 to 4, PlanSync.progressOf(doc))
    }

    // ── P2: otomatik geçiş ──────────────────────────────────────────────────

    @Test
    fun `biten gorevden sonra siradaki doing olur`() {
        val p = plan(node("t1", "bir", state = PlanState.DONE, proof = "ok"), node("t2", "iki"))
        val (next, auto) = p.advance(10L)
        assertEquals("iki", auto?.title)
        assertEquals(PlanState.DOING, next.roots[1].state)
        assertEquals("sıradaki", next.roots[1].detail)
    }

    @Test
    fun `hepsi bittiyse gecis yok ve gorev uydurulmaz`() {
        val p = plan(node("t1", "a", state = PlanState.DONE, proof = "ok"))
        val (next, auto) = p.advance(10L)
        assertNull(auto)
        assertEquals(p, next)
    }

    @Test
    fun `yan gorev ana gorevin onune gecmez`() {
        val p = plan(node("t1", "yan", kind = PlanKind.SIDE), node("t2", "ana"))
        val (_, auto) = p.advance()
        assertEquals("ana", auto?.title)
    }

    @Test
    fun `zaten doing olan gorev tekrar yazilmaz`() {
        val p = plan(node("t1", "a", state = PlanState.DOING, detail = "çalışıyor"))
        val (next, auto) = p.advance()
        assertEquals("a", auto?.title)
        assertEquals("çalışıyor", next.roots[0].detail)
    }

    @Test
    fun `advance ilerlemeyi ve yuzdeyi dogru birakir`() {
        val p = plan(
            node("t1", "a", state = PlanState.DONE, proof = "ok"),
            node("t2", "b"),
            node("t3", "c"),
        )
        val (next, _) = p.advance()
        val pr = next.progress()
        assertEquals(1, pr.done)
        assertEquals(3, pr.total)
        assertEquals(33, pr.percent)
        assertTrue(next.toJson().isNotBlank())
    }
}
