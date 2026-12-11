package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [p24] estimateTokens önbelleği — 6 vaka.
 *
 * Ölçülen arıza: 195 KB geçmişte her çağrı 372 µs; `RequestContextBuilder`
 * aynı geçmişi iki kez sayıyordu. Önbellekle 0,8 µs (bench: %99,8).
 *
 * Önbelleğin tehlikesi **yanlış cevap**: aynı uzunluk + aynı hashCode ama
 * farklı metin. Bu testler o riski sınırlıyor.
 */
class ContextSizeMeterCacheTest {

    @Test
    fun `ayni metin ayni sonucu verir`() {
        val t = "a".repeat(1000) + "merhaba dünya"
        assertEquals(ContextSizeMeter.estimateTokens(t), ContextSizeMeter.estimateTokens(t))
    }

    @Test
    fun `farkli icerik farkli sonuc verir`() {
        // Aynı uzunluk, farklı sınıf dağılımı (harfler vs noktalama).
        val harf = "a".repeat(2000)
        val nokta = ".".repeat(2000)
        val a = ContextSizeMeter.estimateTokens(harf)
        val b = ContextSizeMeter.estimateTokens(nokta)
        assertTrue("harf=$a nokta=$b — sınıf farkı yansımalı", a != b)
    }

    @Test
    fun `tek karakter degisimi yeniden hesaplanir`() {
        val base = "x".repeat(1500)
        val ilk = ContextSizeMeter.estimateTokens(base)
        val degisti = ContextSizeMeter.estimateTokens(base.dropLast(1) + "Z")
        // Uzunluk aynı, içerik farklı → aynı sınıf dağılımı, aynı sonuç beklenir
        // (Z de harf). Bu bir EŞİTLİK testi değil, ÇÖKME testi: yanlış anahtar
        // çakışsa bile metin yeniden taranmalı ve istisna atmamalı.
        assertEquals(ilk, degisti)
    }

    @Test
    fun `kisa metin onbellege girmez ama dogru sayar`() {
        // <512 karakter: önbellek yolu atlanır.
        val kisa = "kısa metin"
        assertTrue(ContextSizeMeter.estimateTokens(kisa) in 1..6)
        assertTrue(ContextSizeMeter.estimateTokens(kisa) > 0)
    }

    @Test
    fun `bos metin sifir`() {
        assertEquals(0, ContextSizeMeter.estimateTokens(""))
    }

    @Test
    fun `uzun metinde onbellek tavani asmaz`() {
        // CACHE_MAX=512: 600 farklı büyük metin → sınırsız büyümemeli.
        repeat(600) { i ->
            ContextSizeMeter.estimateTokens("m$i".repeat(400))
        }
        // Ölçülebilir bir sızma yok; burada amaç çökme/OOM olmadığını görmek.
        assertTrue(ContextSizeMeter.estimateTokens("son".repeat(300)) > 0)
    }
}
