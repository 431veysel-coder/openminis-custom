package com.openminis.app.provider

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F15 · 2026-12-02] Hesap havuzu — soğuma ve sıralama.
 *
 * Korunan tek kritik özellik: **hiçbir aday kaybolmaz.** Hepsi soğuksa bile
 * liste boş dönmemeli; boş liste "model yok" demek olur ve kullanıcı bunu
 * yapılandırma hatası sanar.
 */
class ProviderPoolTest {

    private val a = "hesap-a"
    private val b = "hesap-b"
    private val c = "hesap-c"

    @Test
    fun `kayit yoksa sira korunur`() {
        assertEquals(listOf(a, b, c), ProviderPool.order(listOf(a, b, c), emptyMap(), 1000L))
    }

    @Test
    fun `soguk hesap sona duser`() {
        val h = mapOf(a to ProviderPool.Health(5_000L, "RATE_LIMIT"))
        assertEquals(listOf(b, c, a), ProviderPool.order(listOf(a, b, c), h, 1_000L))
    }

    @Test
    fun `suresi gecmis soguma yok sayilir`() {
        val h = mapOf(a to ProviderPool.Health(500L, "RATE_LIMIT"))
        assertEquals(listOf(a, b, c), ProviderPool.order(listOf(a, b, c), h, 1_000L))
    }

    @Test
    fun `hepsi soguksa liste bos donmez`() {
        val h = mapOf(
            a to ProviderPool.Health(9_000L, "RATE_LIMIT"),
            b to ProviderPool.Health(9_000L, "RATE_LIMIT"),
            c to ProviderPool.Health(9_000L, "RATE_LIMIT"),
        )
        val sira = ProviderPool.order(listOf(a, b, c), h, 1_000L)
        assertEquals("hiçbir aday kaybolmamalı", 3, sira.size)
    }

    @Test
    fun `soguklar kendi arasinda sirayi korur`() {
        val h = mapOf(
            a to ProviderPool.Health(9_000L, "RATE_LIMIT"),
            c to ProviderPool.Health(9_000L, "AUTH"),
        )
        assertEquals(listOf(b, a, c), ProviderPool.order(listOf(a, b, c), h, 1_000L))
    }

    @Test
    fun `hata sinifi sureyi belirler`() {
        val t = 1_000L
        assertEquals(t + ProviderPool.COOLDOWN_RATE_LIMIT_MS, ProviderPool.afterFailure(ProviderPool.Kind.RATE_LIMIT, t)!!.untilMs)
        assertEquals(t + ProviderPool.COOLDOWN_AUTH_MS, ProviderPool.afterFailure(ProviderPool.Kind.AUTH, t)!!.untilMs)
        assertEquals(t + ProviderPool.COOLDOWN_GONE_MS, ProviderPool.afterFailure(ProviderPool.Kind.GONE, t)!!.untilMs)
    }

    @Test
    fun `bilinmeyen hata sogutmaz`() {
        assertNull("ölçülmemiş arıza cezalandırılmaz", ProviderPool.afterFailure(ProviderPool.Kind.UNKNOWN, 1_000L))
    }

    @Test
    fun `basari sogumayi siler`() {
        assertNull(ProviderPool.afterSuccess())
    }

    @Test
    fun `aciklama kalan sureyi yazar`() {
        val h = mapOf(a to ProviderPool.Health(61_000L, "RATE_LIMIT"))
        val d = ProviderPool.describe(a, h, 1_000L)
        assertTrue(d != null && d.contains("limit") && d.contains("60sn"))
    }

    @Test
    fun `soguk olmayan hesap icin aciklama yok`() {
        val h = mapOf(a to ProviderPool.Health(500L, "RATE_LIMIT"))
        assertNull(ProviderPool.describe(a, h, 1_000L))
    }
}
