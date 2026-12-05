package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05 · g39] Başkan JSON üretemediğinde mekanik yedek + kelime kırpma.
 *
 * Gerçek koşu kanıtı: `run_b64ef3d3` → `chair_failed`, üyeler konuştu ama
 * anlaşma "unanimous 0 · decided 0" diye raporlandı.
 */
class ChairFallbackTest {

    private fun pos(member: String, claim: String, absent: Boolean = false) =
        Position(member = member, claim = claim, absent = absent, absentWhy = if (absent) "kota" else "")

    @Test
    fun `benzer iddialar tek claim altinda birlesir`() {
        val m = ClaimMatrix.fromPositions(
            listOf(
                pos("A", "Alpine rootfs APK icine gomulu asset olarak gelir"),
                pos("B", "Alpine rootfs gomulu asset olarak APK icinde"),
                pos("C", "Termux bootstrap calisma aninda indirilir"),
            ),
        )
        assertEquals(2, m.claims.size)
        val merged = m.claims.first { it.stances.size == 2 }
        assertEquals(2, merged.support)
    }

    @Test
    fun `farkli iddialar birlesmez`() {
        val m = ClaimMatrix.fromPositions(
            listOf(
                pos("A", "PATH icinde Termux katmani oncelikli"),
                pos("B", "seccomp fallback hatadan sonra kalici kapaniyor"),
            ),
        )
        assertEquals(2, m.claims.size)
        assertTrue(m.claims.all { it.stances.size == 1 })
    }

    @Test
    fun `konusmayan uye durus kazanmaz`() {
        val m = ClaimMatrix.fromPositions(
            listOf(
                pos("A", "rootfs gomulu"),
                pos("B", "", absent = true),
            ),
        )
        assertTrue(m.claims.none { it.stances.containsKey("B") })
    }

    @Test
    fun `bos pozisyon bos matris`() {
        assertEquals(0, ClaimMatrix.fromPositions(emptyList()).claims.size)
    }

    @Test
    fun `jaccard esigi muhafazakar`() {
        assertEquals(1.0, ClaimMatrix.jaccard(setOf("a", "b"), setOf("a", "b")), 0.001)
        assertEquals(0.0, ClaimMatrix.jaccard(setOf("a"), setOf("b")), 0.001)
        // Boş küme benzerlik değil.
        assertEquals(0.0, ClaimMatrix.jaccard(emptySet(), setOf("a")), 0.001)
    }

    @Test
    fun `kirpma kelime sinirinda ve isaretli`() {
        val text = "Alpine rootfs APK icine gomulu asset olarak gelir ve indirme yoktur imza yoktur"
        val clipped = PositionParser.clip(text, 40)
        assertTrue("tavan korunmalı", clipped.length <= 41)
        assertTrue("kesme görünmeli", clipped.endsWith("…"))
        assertTrue("kelime ortasında kesilmemeli", !clipped.removeSuffix("…").endsWith("g"))
    }

    @Test
    fun `kisa metin degismez`() {
        assertEquals("kisa", PositionParser.clip("kisa", 40))
    }
}
