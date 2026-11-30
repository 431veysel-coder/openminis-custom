package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8 · 2026-11-30 — `ShellPool`: **slot ve bellek doluysa sıraya alır, reddetmez**.
 *
 * Neden bu ayrım test ediliyor: reddetmek ajanı boş tur yakmaya iter. Sıraya
 * almak gerçekten çalışır. Yalnız sıra da dolduğunda (`MAX_WAITING`) ret var —
 * o noktada koşu ilerlemiyor demektir ve bunu söylemek gerekir.
 */
class ShellPoolTest {

    private fun pool(slots: Int = 3, mem: Int = 1024) = ShellPool(slots = slots, memoryCeilingMb = mem)

    @Test
    fun `bos havuz kabul eder`() {
        val d = pool().admit(running = 0, usedMemoryMb = 0, requestedMb = 256)
        assertEquals(ShellPool.Admission.ADMIT, d.admission)
        assertEquals("", d.reason)
        assertEquals(1, d.runningAfter)
    }

    @Test
    fun `slot dolunca siraya alir - reddetmez`() {
        val d = pool().admit(running = 3, usedMemoryMb = 300, requestedMb = 200)
        assertEquals(ShellPool.Admission.QUEUE, d.admission)
        assertTrue(d.reason.contains("slot dolu"))
        // Sıradaki kabuk kaybolmadı: kaç çalıştığı döner.
        assertEquals(3, d.runningAfter)
    }

    @Test
    fun `bellek tavani slot bos olsa da siraya alir`() {
        // 3 slot var, 1 çalışıyor ama bellek tavanda: 900 + 256 > 1024.
        val d = pool().admit(running = 1, usedMemoryMb = 900, requestedMb = 256)
        assertEquals(ShellPool.Admission.QUEUE, d.admission)
        assertTrue(d.reason.contains("bellek dolu"))
    }

    @Test
    fun `iki sinir birden dolduysa ikisi de yazilir`() {
        val d = pool().admit(running = 3, usedMemoryMb = 1000, requestedMb = 256)
        assertEquals(ShellPool.Admission.QUEUE, d.admission)
        assertTrue(d.reason.contains("slot ve bellek"))
    }

    @Test
    fun `sira da dolduysa reddeder ve sebebi yazar`() {
        val d = pool().admit(
            running = 3,
            usedMemoryMb = 900,
            requestedMb = 256,
            waiting = ShellPool.MAX_WAITING,
        )
        assertEquals(ShellPool.Admission.REJECT, d.admission)
        assertTrue(d.reason.contains("sırada"))
        assertTrue(d.reason.contains(ShellPool.MAX_WAITING.toString()))
    }

    @Test
    fun `bir kabuk bitince sira bellek tavani kadar bosalir`() {
        val started = pool().drain(
            running = 1,
            usedMemoryMb = 300,
            waitingMemoryMb = listOf(256, 256, 256),
        )
        // 2 slot boş: ilki sığar (556), ikincisi sığar (812), üçüncüsü 1068 > 1024.
        assertEquals(listOf(256, 256), started)
    }

    @Test
    fun `bosa cikan memory negatife dusmez`() {
        val p = pool()
        assertEquals(0, p.freeSlots(running = 5))
        assertEquals(0, p.freeMemoryMb(usedMemoryMb = 2000))
    }

    @Test
    fun `gecersiz slot sayisi kurulamaz`() {
        assertTrue(runCatching { ShellPool(slots = 0) }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { ShellPool(slots = 9) }.exceptionOrNull() is IllegalArgumentException)
    }

    @Test
    fun `cihaz sinifi bellek tavanini buyutmez`() {
        // Plan §2: 1 GB SERT tavan. Büyük cihazda slot artar, tavan artmaz.
        val small = ShellPool.forDevice(isLowRamDevice = true, totalRamMb = 3000)
        val large = ShellPool.forDevice(isLowRamDevice = false, totalRamMb = 12000)
        val mid = ShellPool.forDevice(isLowRamDevice = false, totalRamMb = 6000)

        assertEquals(2, small.slots)
        assertEquals(4, large.slots)
        assertEquals(3, mid.slots)
        assertEquals(ShellPool.DEFAULT_MEMORY_CEILING_MB, large.memoryCeilingMb)
        assertEquals(ShellPool.DEFAULT_MEMORY_CEILING_MB, mid.memoryCeilingMb)
    }
}
