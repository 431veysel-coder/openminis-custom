package com.openminis.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F20 · 2026-12-02] Akış sırasında önek-önek çeviri.
 *
 * Korunan: (1) eşik dolmadan istek **atılmaz** — her jeton için çağrı yapmak
 * faturalamayı jeton sayısına çıkarır; (2) parçalar **üst üste binmez ve
 * boşluk bırakmaz** — birleşimleri özgün metin olmalı; (3) akış bitince artık
 * kalan ne varsa çevrilir.
 */
class StreamingTranslationTest {

    private fun metin(n: Int): String = "cümle. ".repeat(n)

    @Test
    fun `esik altinda istek atilmaz`() {
        assertNull(StreamingTranslation.next("kısa metin", 0))
    }

    @Test
    fun `esik dolunca parca doner`() {
        val uzun = metin(80) // ~560 karakter
        val adim = StreamingTranslation.next(uzun, 0)
        assertNotNull("eşik doldu, parça dönmeli", adim)
        assertTrue("parça eşikten büyük", adim!!.chunkToTranslate.length >= 240)
    }

    @Test
    fun `yeni metin yoksa null`() {
        val uzun = metin(80)
        assertNull(StreamingTranslation.next(uzun, uzun.length))
        assertNull(StreamingTranslation.next(uzun, uzun.length + 50))
    }

    @Test
    fun `akis bitince kucuk artik da cevrilir`() {
        val uzun = metin(80)
        val adim = StreamingTranslation.next(uzun, uzun.length - 50, atEnd = true)
        assertNotNull("son artık çevrilmeli", adim)
        assertEquals(50, adim!!.chunkToTranslate.length)
        assertTrue("bitti işareti", adim.done)
    }

    @Test
    fun `parcalar ust uste binmez ve bosluk birakmaz`() {
        val uzun = metin(120)
        val parcalar = mutableListOf<String>()
        var konum = 0
        var adim = StreamingTranslation.next(uzun, konum)
        while (adim != null) {
            parcalar += adim.chunkToTranslate
            konum = adim.consumedChars
            adim = StreamingTranslation.next(uzun, konum)
        }
        // Kalan artık akış sonunda alınır.
        val son = StreamingTranslation.next(uzun, konum, atEnd = true)
        son?.let { parcalar += it.chunkToTranslate }
        assertEquals("parçalar özgün metni birebir vermeli", uzun, StreamingTranslation.join(parcalar))
    }

    @Test
    fun `parca cumle sinirinda kesilir`() {
        val uzun = metin(80)
        val adim = StreamingTranslation.next(uzun, 0)!!
        val kesilen = adim.chunkToTranslate
        assertTrue("cümle sonunda bitmeli", kesilen.endsWith(". ") || kesilen.endsWith("."))
    }

    @Test
    fun `sinir yoksa sert kesim yapilir`() {
        // Hiç nokta yok: sınır beklemek hiç çevirmemek olurdu.
        val duz = "a".repeat(1_000)
        val adim = StreamingTranslation.next(duz, 0)
        assertNotNull(adim)
        assertEquals("sert kesim eşikte", 240, adim!!.chunkToTranslate.length)
    }

    @Test
    fun `ilerleme etiketi yuzde uydurmaz`() {
        assertEquals("100/500", StreamingTranslation.progressLabel(100, 500))
        assertEquals("", StreamingTranslation.progressLabel(0, 0))
    }

    @Test
    fun `bos metin guvenli`() {
        assertNull(StreamingTranslation.next("", 0))
        assertNull(StreamingTranslation.next("", 0, atEnd = true))
    }
}
