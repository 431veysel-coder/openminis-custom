package com.openminis.app.agent.plan

import androidx.test.core.app.ApplicationProvider
import com.openminis.app.tools.PlanTool
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * [2026-12-06 · g73] **Plan kimlikleri ağaç genelinde eşsiz olmalı.**
 *
 * ## Ölçülen arıza
 *
 * 47 maddelik plan kuruldu; tek bir `done` çağrısı çipte **9/47 bitti**
 * gösterdi. Kök neden: `buildRoots` her özyinelemede `used` kümesini
 * `allIds(existing)`ten yeniden kuruyordu. Kökler `t1..t9` aldıktan sonra her
 * grubun çocukları da `t1..tN` alıyordu — yani **her grubun ilk çocuğu birinci
 * kökle aynı kimliği** taşıyordu. `update(id)` o kimliğe sahip her düğümü
 * değiştirdiği için yapılmayan işler "bitti" göründü.
 *
 * Kilitlenen iki söz:
 *  1. Ağaçtaki tüm kimlikler eşsiz.
 *  2. `done` **tam olarak bir** yaprağı kapatır.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], manifest = Config.NONE)
class PlanIdUniquenessTest {

    private lateinit var store: PlanStore

    private val tree = """
        [{"title":"A","children":[{"title":"A1"},{"title":"A2"}]},
         {"title":"B","children":[{"title":"B1"},{"title":"B2"}]},
         {"title":"C","children":[{"title":"C1","children":[{"title":"C1a"}]},{"title":"C2"}]}]
    """.trimIndent()

    @Before
    fun setUp() {
        store = PlanStore(ApplicationProvider.getApplicationContext())
    }

    private fun setPlan() = runBlocking {
        PlanTool.execute("""{"action":"set","tasks":$tree}""", store)
    }

    @Test
    fun `agactaki tum kimlikler eşsiz`() = runBlocking {
        val r = setPlan()
        assertTrue("plan kurulmalı: ${r.output}", r.success)
        val roots = store.plan.value.roots
        val ids = TaskPlan.allIds(roots)
        val nodes = countNodes(roots)
        assertEquals("düğüm sayısı", 10, nodes)
        assertEquals("her düğümün kimliği farklı", nodes, ids.toList().distinct().size)
    }

    @Test
    fun `tek done tek yaprak kapatir`() = runBlocking {
        setPlan()
        val before = store.plan.value.progress()
        val r = PlanTool.execute(
            """{"action":"done","title":"A1","proof":"test: A1 tamam"}""",
            store,
        )
        assertTrue("done kabul edilmeli: ${r.output}", r.success)
        val after = store.plan.value.progress()
        assertEquals("tam olarak bir yaprak kapanmalı", before.done + 1, after.done)

        // Arızanın tam imzası: diğer grupların İLK çocukları etkilenmemeli.
        listOf("B1", "C1").forEach { title ->
            val node = store.plan.value.leaves().map { it.first }.first { it.title == title }
            assertEquals("$title kapanmamalı", PlanState.PENDING, node.state)
        }
    }

    @Test
    fun `derin cocuk da essiz kimlik alir`() = runBlocking {
        setPlan()
        val r = PlanTool.execute(
            """{"action":"done","title":"C1a","proof":"derin düğüm"}""",
            store,
        )
        assertTrue(r.success)
        // Yalnız C1a kapanır; C1 (ebeveyn, yaprak değil) ilerlemeye girmez.
        val c1a = store.plan.value.leaves().map { it.first }.first { it.title == "C1a" }
        assertEquals(PlanState.DONE, c1a.state)
        val a1 = store.plan.value.leaves().map { it.first }.first { it.title == "A1" }
        assertEquals(PlanState.PENDING, a1.state)
    }

    @Test
    fun `ayni plan yeniden gonderilince ilerleme korunur`() = runBlocking {
        setPlan()
        PlanTool.execute("""{"action":"done","title":"B1","proof":"kanıt"}""", store)
        setPlan()
        val b1 = store.plan.value.leaves().map { it.first }.first { it.title == "B1" }
        assertEquals(PlanState.DONE, b1.state)
        assertEquals("kanıt", b1.proof)
    }

    private fun countNodes(nodes: List<PlanNode>): Int =
        nodes.sumOf { 1 + countNodes(it.children) }
}
