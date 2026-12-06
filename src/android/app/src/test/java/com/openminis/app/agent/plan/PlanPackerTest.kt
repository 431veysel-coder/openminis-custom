package com.openminis.app.agent.plan

import com.openminis.app.agent.team.TaskProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g86 · 2026-12-06] Otomatik paketleme — 9 vaka.
 *
 * Kullanıcının kuralı: *"her yeni görev geldiğinde bölme/paketleme elle değil."*
 * Kilitlenen sözler: kapasite aşılırsa bölünür · döngü varsa **kurulmaz** ·
 * hiçbir iş sahipsiz kalmaz · aynı girdi aynı çıktı · risk sırası korunur.
 */
class PlanPackerTest {

    private fun task(
        id: String,
        need: TaskProfile.Need = TaskProfile.Need.CODE,
        risk: TaskProfile.Risk = TaskProfile.Risk.WRITE,
        size: TaskProfile.Size = TaskProfile.Size.M,
        paket: String? = null,
        dependsOn: Set<String> = emptySet(),
    ) = PlanPacker.PackTask(
        profile = TaskProfile(id, "iş $id", size, setOf(need), risk, 0),
        dependsOn = dependsOn,
        paket = paket,
    )

    @Test
    fun `bos girdi bos cikti`() {
        val r = PlanPacker.pack(emptyList())
        assertTrue(r is PlanPacker.Result.Ok)
        assertTrue((r as PlanPacker.Result.Ok).packages.isEmpty())
    }

    @Test
    fun `etiket paketi korunur`() {
        val r = PlanPacker.pack(
            listOf(task("g1", paket = "Paket 1 — Ekip"), task("g2", paket = "Paket 1 — Ekip")),
        ) as PlanPacker.Result.Ok
        assertEquals(1, r.packages.size)
        assertEquals(2, r.packages.first().tasks.size)
        assertEquals("Paket 1 — Ekip", r.packages.first().name)
    }

    @Test
    fun `etiketsiz is gereksinim ailesine duser`() {
        val r = PlanPacker.pack(
            listOf(task("g1", TaskProfile.Need.UI), task("g2", TaskProfile.Need.RESEARCH)),
        ) as PlanPacker.Result.Ok
        assertEquals(setOf("Arayüz", "Araştırma"), r.packages.map { it.name }.toSet())
    }

    @Test
    fun `tavani asan paket esit bolunur`() {
        val tasks = (1..25).map { task("g$it", paket = "Paket X") }
        val r = PlanPacker.pack(tasks, maxPer = 12) as PlanPacker.Result.Ok
        assertTrue("birden çok paket", r.packages.size >= 3)
        assertTrue("hiçbiri tavanı aşmaz", r.packages.all { it.tasks.size <= 12 })
        assertEquals(25, r.packages.sumOf { it.tasks.size })
    }

    @Test
    fun `bagimlilik once gelir`() {
        val r = PlanPacker.pack(
            listOf(task("g2", dependsOn = setOf("g1")), task("g1")),
        ) as PlanPacker.Result.Ok
        assertEquals(listOf("g1", "g2"), r.order)
    }

    @Test
    fun `dongu varsa paket kurulmaz`() {
        val r = PlanPacker.pack(
            listOf(task("g1", dependsOn = setOf("g2")), task("g2", dependsOn = setOf("g1"))),
        )
        assertTrue(r is PlanPacker.Result.Failed)
        assertTrue((r as PlanPacker.Result.Failed).why.contains("döngü"))
    }

    @Test
    fun `risk sirasi korunur`() {
        val r = PlanPacker.pack(
            listOf(
                task("g3", risk = TaskProfile.Risk.IRREVERSIBLE),
                task("g1", risk = TaskProfile.Risk.SAFE),
                task("g2", risk = TaskProfile.Risk.WRITE),
            ),
        ) as PlanPacker.Result.Ok
        assertEquals(listOf("g1", "g2", "g3"), r.order)
    }

    @Test
    fun `ayni girdi ayni cikti`() {
        val tasks = listOf(task("g3"), task("g1", TaskProfile.Need.UI), task("g2", TaskProfile.Need.RESEARCH))
        val a = PlanPacker.explain(PlanPacker.pack(tasks))
        val b = PlanPacker.explain(PlanPacker.pack(tasks.reversed()))
        assertEquals(a, b)
    }

    @Test
    fun `sahipsiz is kalmaz`() {
        val tasks = (1..30).map { i ->
            task("g$i", if (i % 2 == 0) TaskProfile.Need.DOC else TaskProfile.Need.UI)
        }
        val r = PlanPacker.pack(tasks, maxPer = 12, maxPackages = 4) as PlanPacker.Result.Ok
        assertEquals(30, r.packages.sumOf { it.tasks.size })
        assertTrue("paket tavanı aşılmaz", r.packages.size <= 4)
    }
}
