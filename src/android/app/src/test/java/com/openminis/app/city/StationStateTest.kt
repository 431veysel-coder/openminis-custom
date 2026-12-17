// ============================================================================
//  OpenMinis City — İstasyon zaman/geçmiş katmanı testleri (JUnit4, saf)
//  Trail sınırı, snapshot farkı, olay filtresi ve CSV/JSON kaçışı.
// ============================================================================
package com.openminis.app.city

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StationStateTest {

    @Test
    fun `trail limiti asinca eskiden kirpilir ve bos limit bos liste`() {
        val marks = (1..5).map { StationMark(at = it.toLong(), citizenId = "c1", roomId = "r$it") }
        val kept = marks.fold(emptyList<StationMark>()) { acc, m -> StationTrail.append(acc, m, 3) }
        assertEquals(listOf("r3", "r4", "r5"), kept.map { it.roomId })
        assertTrue(StationTrail.append(marks, marks.last(), 0).isEmpty())
        assertEquals(3, StationTrail.pathFor(kept, "c1").size)
        assertTrue(StationTrail.pathFor(kept, "baska").isEmpty())
    }

    @Test
    fun `snapshot farki oda ve durum degisimini yazar`() {
        val a = StationSnapshot("a", 1, mapOf("c1" to "r1"), mapOf("c1" to "IDLE"), mapOf("w1" to "QUEUED"))
        val b = StationSnapshot("b", 2, mapOf("c1" to "r2"), mapOf("c1" to "BUSY"), mapOf("w1" to "IN_PROGRESS"))
        val d = b.diffFrom(a)
        assertTrue(d.any { it.contains("r1") && it.contains("r2") })
        assertTrue(d.any { it.contains("IDLE") && it.contains("BUSY") })
        assertEquals(listOf("değişiklik yok"), b.diffFrom(b))
    }

    @Test
    fun `olay filtresi aktor ve tipi uygular`() {
        val ev = listOf(
            StationEvent(1, "Moved", "c1", "a"),
            StationEvent(2, "Audit", "c2", "b"),
            StationEvent(3, "Audit", "c1", "c"),
        )
        assertEquals(1, StationLog.filter(ev, actor = "c2").size)
        assertEquals(2, StationLog.filter(ev, type = "Audit").size)
        assertEquals(1, StationLog.filter(ev, query = "c", actor = "c1", type = "Audit").size)
        assertEquals(0, StationLog.filter(ev, query = "zzz").size)
    }

    @Test
    fun `csv ve json kacisi virgul ve tirnaklari bozmaz`() {
        val ev = listOf(StationEvent(1, "Audit", "c1", "a,b \"q\""))
        val csv = StationLog.toCsv(ev)
        assertTrue(csv.startsWith("at,type,actor,message"))
        assertTrue(csv.contains("\"a,b \"\"q\"\"\""))
        val json = StationLog.toJson(ev)
        assertTrue(json.startsWith("[{"))
        assertTrue(json.contains("\\\"q\\\""))
    }
}
