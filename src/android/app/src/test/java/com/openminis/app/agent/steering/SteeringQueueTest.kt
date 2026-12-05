package com.openminis.app.agent.steering

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g59 · 2026-12-06] Yönlendirme kuyruğu — 10 vaka.
 *
 * Kilitlenen kurallar: tur sınırına kadar bekle, sıra korunur, tavan aşılınca
 * en eski düşer ve **sayılır**, boş/tekrar mesaj kabul edilmez.
 */
class SteeringQueueTest {

    @Test
    fun `tekil mesaj kuyruga girer ve drain edilir`() {
        val q = SteeringQueue()
        assertTrue(q.offer("şunu da ekle"))
        assertEquals(1, q.pendingCount)
        assertEquals(listOf("şunu da ekle"), q.drain())
        assertEquals(0, q.pendingCount)
    }

    @Test
    fun `sira korunur`() {
        val q = SteeringQueue()
        q.offer("bir"); q.offer("iki"); q.offer("üç")
        assertEquals(listOf("bir", "iki", "üç"), q.drain())
    }

    @Test
    fun `bos mesaj kabul edilmez`() {
        val q = SteeringQueue()
        assertFalse(q.offer("   "))
        assertEquals(0, q.pendingCount)
    }

    @Test
    fun `arka arkaya ayni metin tekrar eklenmez`() {
        val q = SteeringQueue()
        assertTrue(q.offer("devam"))
        assertFalse("çift tıklama iki kez iş üretmemeli", q.offer("devam"))
        assertEquals(1, q.pendingCount)
    }

    @Test
    fun `araya baska mesaj girince ayni metin yeniden kabul`() {
        val q = SteeringQueue()
        q.offer("devam"); q.offer("başka"); q.offer("devam")
        assertEquals(3, q.pendingCount)
    }

    @Test
    fun `tavan asilinca en eski duser ve sayilir`() {
        val q = SteeringQueue(capacity = 3)
        repeat(5) { q.offer("m$it") }
        assertEquals(3, q.pendingCount)
        assertEquals(2, q.dropped)
        assertEquals(listOf("m2", "m3", "m4"), q.drain())
    }

    @Test
    fun `drain sonrasi kuyruk bos ve tekrar drain bos`() {
        val q = SteeringQueue()
        q.offer("x")
        q.drain()
        assertEquals(emptyList<String>(), q.drain())
    }

    @Test
    fun `format tek mesaji etiketsiz birakir`() {
        // Tek not, kullanıcının kendi sözü gibi görünmeli: her turda jeton yakmaz.
        assertEquals("not", SteeringQueue().format(listOf("not")))
    }

    @Test
    fun `format cok mesaji numaralar`() {
        val text = SteeringQueue().format(listOf("bir", "iki"))
        assertTrue(text.contains("1. bir"))
        assertTrue(text.contains("2. iki"))
    }

    @Test
    fun `clear bekleyenleri dondurur`() {
        val q = SteeringQueue()
        q.offer("a")
        assertEquals(listOf("a"), q.clear())
        assertEquals(0, q.pendingCount)
    }
}
