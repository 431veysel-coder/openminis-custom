package com.openminis.app.agent.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Plan belgesi + istem bölümü — 12 vaka.
 *
 * İki cümleyi sabitler:
 * 1. Belgeden görev **türetilir**, belge değişmeden kalır (tek yönlü).
 * 2. Belgede işaretli adım `DONE` gelmez: `DONE` kanıt ister.
 */
class PlanDocTest {

    // ── Ayrıştırma ──────────────────────────────────────────────────────────

    @Test
    fun `kutucuklu ve duz maddeler adim olur`() {
        val body = """
            # Plan
            Bir paragraf — adım değil.

            - [ ] API taslağı
            - [x] Şema
            * [ ] Testler
            1. Yayın
        """.trimIndent()
        assertEquals(listOf("API taslağı", "Şema", "Testler", "Yayın"), PlanDoc.parseSteps(body))
    }

    @Test
    fun `baslik ve kod blogu adim sayilmaz`() {
        val body = "# Başlık\n```\n- [ ] kod içinde\n```\n- [ ] gerçek"
        assertEquals(listOf("gerçek"), PlanDoc.parseSteps(body))
    }

    @Test
    fun `bos belge bos liste`() {
        assertTrue(PlanDoc.parseSteps("").isEmpty())
        assertTrue(PlanDoc.parseSteps("   \n\n").isEmpty())
    }

    @Test
    fun `adim sayisi tavanli`() {
        val body = (1..100).joinToString("\n") { "- [ ] adım $it" }
        assertEquals(PlanDoc.MAX_STEPS, PlanDoc.parseSteps(body).size)
    }

    @Test
    fun `uzun adim kirpilir`() {
        val body = "- [ ] " + "x".repeat(300)
        assertEquals(120, PlanDoc.parseSteps(body).first().length)
    }

    // ── Durum ───────────────────────────────────────────────────────────────

    @Test
    fun `durum gorev agacindan turetilir`() {
        val empty = TaskPlan()
        assertEquals(PlanStatus.OPEN, PlanStatus.fromPlan(empty))

        val half = TaskPlan(
            roots = listOf(
                PlanNode("t1", "a", PlanState.DONE, proof = "x"),
                PlanNode("t2", "b"),
            ),
        )
        assertEquals(PlanStatus.PARTIAL, PlanStatus.fromPlan(half))

        val done = TaskPlan(roots = listOf(PlanNode("t1", "a", PlanState.DONE, proof = "x")))
        assertEquals(PlanStatus.DONE, PlanStatus.fromPlan(done))
    }

    @Test
    fun `atlanan adim paydaya girmez`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode("t1", "a", PlanState.DONE, proof = "x"),
                PlanNode("t2", "b", PlanState.SKIPPED),
            ),
        )
        assertEquals(PlanStatus.DONE, PlanStatus.fromPlan(plan))
    }

    // ── JSON ────────────────────────────────────────────────────────────────

    @Test
    fun `belge json turu govdeyi ve durumu korur`() {
        val doc = PlanDoc(
            id = "abc", title = "Sürüm", body = "- [ ] a\n- [ ] b",
            status = PlanStatus.PARTIAL, createdAtMs = 5, updatedAtMs = 6,
        )
        val back = PlanDoc.fromJson(PlanDoc.toJson(listOf(doc)))
        assertEquals(1, back.size)
        assertEquals(doc.title, back[0].title)
        assertEquals(doc.body, back[0].body)
        assertEquals(PlanStatus.PARTIAL, back[0].status)
        assertEquals(2, back[0].steps.size)
    }

    @Test
    fun `bozuk json bos liste doner`() {
        assertTrue(PlanDoc.fromJson("{bozuk").isEmpty())
        assertTrue(PlanDoc.fromJson(null).isEmpty())
    }

    @Test
    fun `kimliksiz belge atlanir`() {
        val raw = """[{"id":"","title":"x","body":""},{"id":"ok","title":"iyi","body":""}]"""
        val docs = PlanDoc.fromJson(raw)
        assertEquals(1, docs.size)
        assertEquals("ok", docs[0].id)
    }

    // ── İstem ───────────────────────────────────────────────────────────────

    @Test
    fun `istem bolumu kapaliyken bos`() {
        assertEquals("", PlanPrompt.section(TaskPlan(), enabled = false))
    }

    @Test
    fun `istem bolumu bos planda kural ve cagri tasir`() {
        val text = PlanPrompt.section(TaskPlan(), enabled = true)
        assertTrue(text.contains("plan"))
        assertTrue(text.contains("empty"))
        // Kanıt kuralı istemde açıkça yazılmalı: model onu görmezse
        // "done" der ve liste yalan söyler.
        assertTrue(text.contains("proof"))
    }

    @Test
    fun `istem yalniz acik isleri ve canli satiri yazar`() {
        val plan = TaskPlan(
            roots = listOf(
                PlanNode("t1", "bitti iş", PlanState.DONE, proof = "CI yeşil"),
                PlanNode("t2", "açık iş", PlanState.DOING, detail = "test koşuyor"),
            ),
        )
        val text = PlanPrompt.stateLine(plan)
        assertTrue(text.contains("açık iş"))
        assertTrue(text.contains("test koşuyor"))
        assertFalse("biten iş tekrar yazılmamalı", text.contains("bitti iş"))
    }
}
