package com.openminis.app.agent.org

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Güzergâhlar — hareket tekrarlanabilir olmalı.**
 *
 * Kullanıcı: *"canlı olarak hareket etmeleri gibi şeyler... birçoğunun yeri
 * sabit, güzergahları belli, hareketleri belli."*
 *
 * Korunan sözleşmeler:
 * 1. Her ekip için yol **var** — yolu olmayan üye hareket edemez.
 * 2. Yol ızgara **dışına çıkmaz** — ekran dışına yürüyen üye olmaz.
 * 3. Yol **tekrarlanabilir**: aynı hedef → aynı yol (A* yok).
 */
class OrgRoutesTest {

    @Test
    fun `every team has a route so no member is stuck`() {
        val yollar = OrgRoutes.all().map { it.to }.toSet()
        OrgSchema.all()
            .filter { it.group != OrgSchema.Group.PLAN }
            .forEach { assertTrue("${it.id}: güzergâh yok", yollar.contains(it.id)) }
    }

    @Test
    fun `no route is empty`() {
        assertEquals(emptyList<String>(), OrgRoutes.validate())
    }

    @Test
    fun `the same target always yields the same path - no A star`() {
        val hedef = OrgSchema.nodes.first { it.id == "fise:borsa" }
        val a = OrgRoutes.assignPath(hedef)
        val b = OrgRoutes.assignPath(hedef)
        assertEquals("yol tekrarlanabilir olmalı", a, b)
    }

    @Test
    fun `a route starts on the planner row so every trip begins at the planner`() {
        OrgSchema.nodes.filter { it.group != OrgSchema.Group.PLAN }.forEach { n ->
            val yol = OrgRoutes.assignPath(n)
            assertEquals("${n.id}: yol planlayıcı satırında başlamalı",
                OrgRoutes.SPINE_ROW, yol.first().row)
        }
    }

    @Test
    fun `a route ends at the target column`() {
        OrgSchema.nodes.filter { it.group != OrgSchema.Group.PLAN }.forEach { n ->
            assertEquals("${n.id}: yanlış kolonda bitiyor",
                n.seat.col, OrgRoutes.assignPath(n).last().col)
        }
    }

    @Test
    fun `a route never leaves the grid`() {
        val hatalar = OrgRoutes.validate().filter { it.contains("dışı") }
        assertEquals("ızgara dışına çıkan yol", emptyList<String>(), hatalar)
    }

    @Test
    fun `duration grows with distance so far targets do not look teleported`() {
        val yakin = OrgRoutes.assignPath(OrgSchema.nodes.first { it.id == "anayasa:yazilim" })
        val uzak = OrgRoutes.assignPath(OrgSchema.nodes.first { it.id == "sablon:android_app" })
        assertTrue("uzak yol daha uzun sürmeli",
            OrgRoutes.durationMs(uzak) > OrgRoutes.durationMs(yakin))
    }

    @Test
    fun `duration is clamped so no step freezes the frame`() {
        val cok = List(100) { OrgRoutes.Cell(it % 5, it / 5) }
        val tek = listOf(OrgRoutes.Cell(0, 0))
        assertTrue("tavan aşıldı", OrgRoutes.durationMs(cok) <= 2200)
        assertTrue("taban altı", OrgRoutes.durationMs(tek) >= 300)
    }

    @Test
    fun `report path goes downward, not through the spine`() {
        // Rapor merkeze değil aşağıya gider; atama ile karışmamalı.
        val n = OrgSchema.nodes.first { it.id == "anayasa:karar" }
        val yol = OrgRoutes.reportPath(n, bandRow = 5)
        assertEquals(OrgRoutes.SPINE_ROW, yol.first().row)
        assertEquals(5, yol.last().row)
        assertTrue("rapor yolu kolon değiştirmemeli", yol.all { it.col == n.seat.col })
    }

    @Test
    fun `a node already on the spine row still gets a path`() {
        // (1,0) gibi omurga satırındaki düğüm: aşağı inme adımı yok ama yol boş olmamalı.
        val n = OrgSchema.nodes.first { it.id == "anayasa:yazilim" }
        assertEquals(0, n.seat.row)
        assertTrue("omurga satırındaki düğümün yolu boş", OrgRoutes.assignPath(n).isNotEmpty())
    }

    @Test
    fun `the review path equals the assign path - the same road is used both ways`() {
        val n = OrgSchema.nodes.first { it.id == "anayasa:olcum" }
        assertEquals(OrgRoutes.assignPath(n), OrgRoutes.reviewPath(n))
    }
}
