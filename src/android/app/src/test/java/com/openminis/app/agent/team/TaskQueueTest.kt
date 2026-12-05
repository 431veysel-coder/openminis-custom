package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [EYS · §5.7 / §11.3] Kuyruk testleri.
 *
 * Asıl sınanan üç iddia:
 *  1. Bağımlılık, önceliği yener (kritik iş bile hazır olmadan geçmez).
 *  2. Açlık önleniyor: düşük öncelikli iş yaşlanınca öne geliyor.
 *  3. Kapalı döngü "bekliyor" diye değil **döngü** diye adlandırılıyor —
 *     yoksa kullanıcı hiç açılmayacak bir işi bekler.
 */
class TaskQueueTest {

    private val now = 1_000_000_000L

    private fun task(
        id: String,
        priority: TaskPriority = TaskPriority.NORMAL,
        state: TaskState = TaskState.OPEN,
        deps: List<String> = emptyList(),
        ageMinutes: Long = 0,
    ) = TeamTask(
        id = id,
        title = "görev $id",
        state = state,
        priority = priority,
        dependsOn = deps,
        createdAtMs = now - ageMinutes * 60_000L,
    )

    @Test
    fun `oncelik sirasi`() {
        val tasks = listOf(
            task("c", TaskPriority.BACKGROUND),
            task("a", TaskPriority.CRITICAL),
            task("b", TaskPriority.NORMAL),
        )
        assertEquals(listOf("a", "b", "c"), TaskQueue.ready(tasks, now).map { it.id })
    }

    @Test
    fun `bagimlilik oncelikten once gelir`() {
        val tasks = listOf(
            task("kritik", TaskPriority.CRITICAL, deps = listOf("temel")),
            task("temel", TaskPriority.LOW),
        )
        val ready = TaskQueue.ready(tasks, now).map { it.id }
        assertEquals(listOf("temel"), ready)
        val blocked = TaskQueue.blocked(tasks, now)
        assertEquals(1, blocked.size)
        assertEquals("kritik", blocked[0].task.id)
        assertEquals(TaskQueue.BlockReason.WAITING, blocked[0].reason)
    }

    @Test
    fun `bagimlilik kapaninca gorev hazir olur`() {
        val tasks = listOf(
            task("kritik", TaskPriority.CRITICAL, deps = listOf("temel")),
            task("temel", state = TaskState.DONE),
        )
        assertEquals(listOf("kritik"), TaskQueue.ready(tasks, now).map { it.id })
        assertTrue(TaskQueue.blocked(tasks, now).isEmpty())
    }

    @Test
    fun `kapanmis dongu dongu olarak adlandirilir`() {
        val tasks = listOf(
            task("a", deps = listOf("b")),
            task("b", deps = listOf("a")),
        )
        val blocked = TaskQueue.blocked(tasks, now)
        assertEquals(2, blocked.size)
        assertTrue(blocked.all { it.reason == TaskQueue.BlockReason.CYCLE })
        assertEquals(setOf("a", "b"), TaskQueue.findCycleMembers(tasks))
    }

    @Test
    fun `kendine bagimlilik dongudur`() {
        val tasks = listOf(task("a", deps = listOf("a")))
        val blocked = TaskQueue.blocked(tasks, now)
        assertEquals(TaskQueue.BlockReason.CYCLE, blocked.single().reason)
    }

    @Test
    fun `aclik dusuk oncelikli isi one ceker`() {
        // 3 saat bekleyen arka plan işi (yaşlanma tavanı 3 kademe) 4 → 1 olur,
        // yeni gelen NORMAL (2) işin önüne geçer.
        val tasks = listOf(
            task("eski", TaskPriority.BACKGROUND, ageMinutes = 180),
            task("yeni", TaskPriority.NORMAL),
        )
        assertEquals(listOf("eski", "yeni"), TaskQueue.ready(tasks, now).map { it.id })
    }

    @Test
    fun `aclik kritik isi gecemez`() {
        val tasks = listOf(
            task("eski_dusuk", TaskPriority.LOW, ageMinutes = 600),
            task("kritik", TaskPriority.CRITICAL),
        )
        assertEquals(listOf("kritik", "eski_dusuk"), TaskQueue.ready(tasks, now).map { it.id })
    }

    @Test
    fun `biten ve dusen gorevler kuyruga girmez`() {
        val tasks = listOf(
            task("bitti", state = TaskState.DONE),
            task("dustu", state = TaskState.DROPPED),
            task("acik"),
        )
        assertEquals(listOf("acik"), TaskQueue.build(tasks, now).map { it.task.id })
    }

    @Test
    fun `var olmayan bagimlilik sonsuza kadar hazir olmaz`() {
        val tasks = listOf(task("a", deps = listOf("silinmis")))
        val entry = TaskQueue.build(tasks, now).single()
        assertTrue(entry.blocked)
        assertEquals(TaskQueue.BlockReason.WAITING, entry.reason)
    }

    @Test
    fun `dusurulmus bagimlilik ayri gerekceyle raporlanir`() {
        val tasks = listOf(
            task("a", deps = listOf("b")),
            task("b", state = TaskState.DROPPED),
        )
        val entry = TaskQueue.build(tasks, now).single { it.task.id == "a" }
        assertEquals(TaskQueue.BlockReason.DROPPED_DEPENDENCY, entry.reason)
    }

    @Test
    fun `esit oncelikte eski bekleyen once`() {
        val tasks = listOf(
            task("yeni", ageMinutes = 1),
            task("eski", ageMinutes = 50),
        )
        val ready = TaskQueue.ready(tasks, now)
        // "eski" yaşlanmayla bir kademe öne geçer (NORMAL → HIGH).
        assertEquals("eski", ready.first().id)
    }

    @Test
    fun `bos liste bos kuyruk`() {
        assertTrue(TaskQueue.build(emptyList(), now).isEmpty())
    }

    @Test
    fun `hazir gorevde gerekce yok`() {
        val entry = TaskQueue.build(listOf(task("a")), now).single()
        assertFalse(entry.blocked)
        assertNull(entry.reason)
        assertNotNull(TaskQueue.build(listOf(task("a", deps = listOf("b"))), now).single().reason)
    }
}
