package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-10 · p7] Görev sonrası temizlik kararı — 7 vaka, Android'siz.
 *
 * Ölçülen arıza: `AutoCompactPrefs` yalnız **eşik** tabanlıydı. Uzun bir görev
 * bitip pencere yarı dolu kaldığında hiçbir şey olmuyordu; bir sonraki görev
 * aynı bağlamı taşıyordu.
 */
class PostRunCompactTest {

    private val win = 200_000

    private fun d(
        used: Int = 10_000,
        turns: Int = 10,
        trimF: Double = 0.80,
        window: Int = win,
        reserve: Int = 0,
    ) = PostRunCompact.decide(used, window, reserve, turns, trimF)

    @Test
    fun `esik gecildiyse sikistir`() {
        assertEquals(PostRunCompact.Decision.OVER_THRESHOLD, d(used = 170_000))
    }

    @Test
    fun `uzun gorev bitti pencere dolu`() {
        assertEquals(PostRunCompact.Decision.AFTER_LONG_TASK, d(used = 60_000, turns = 12))
    }

    @Test
    fun `kisa gorevde temizlik yok`() {
        assertEquals(PostRunCompact.Decision.TASK_TOO_SHORT, d(used = 60_000, turns = 2))
    }

    @Test
    fun `az jeton varsa temizlik kazanc saglamaz`() {
        assertEquals(PostRunCompact.Decision.TASK_TOO_SHORT, d(used = 8_000, turns = 30))
    }

    @Test
    fun `pencere bilinmiyorsa karar uydurulmaz`() {
        assertEquals(PostRunCompact.Decision.UNMEASURED, d(window = 0))
        assertFalse(PostRunCompact.shouldRun(PostRunCompact.Decision.UNMEASURED))
    }

    @Test
    fun `bos pencere temizlik istemez`() {
        assertEquals(PostRunCompact.Decision.WINDOW_EMPTY, d(used = 0, turns = 20))
    }

    @Test
    fun `yalniz iki karar temizligi calistirir`() {
        assertTrue(PostRunCompact.shouldRun(PostRunCompact.Decision.OVER_THRESHOLD))
        assertTrue(PostRunCompact.shouldRun(PostRunCompact.Decision.AFTER_LONG_TASK))
        listOf(
            PostRunCompact.Decision.TASK_TOO_SHORT,
            PostRunCompact.Decision.WINDOW_EMPTY,
            PostRunCompact.Decision.UNMEASURED,
        ).forEach { assertFalse(it.name, PostRunCompact.shouldRun(it)) }
    }
}
