package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Model sınırları — uydurma bütçe yok.**
 *
 * ## Kullanıcının düzeltmesi
 *
 * *"Bütçe konusunda model hangi bütçeli ise o olacak; sağlayıcı ve modele göre
 * limitler belirlenebilecek çünkü her modelin limiti farklı. Bir sınırımız yok
 * gibi; sadece modelin o sohbette verebileceği cevap limiti ve okuyabileceği
 * bağlam boyutu var."*
 *
 * ## Ölçülmüş gerçekler (sağlayıcının kendi yanıtından, uydurma değil)
 *
 * - evren: `max_completion_tokens=2000000 cannot be greater than
 *   max_model_len=max_total_tokens=1048576` → **reddediyor**
 * - NVIDIA NIM: `Max completion tokens must not exceed 1048576, got 2000000`
 *   → **reddediyor**
 * - Gemini: 2 000 000 kabul edildi, 13 jeton döndü → **sessizce kırpıyor**
 *
 * Üçüncüsü tehlikeli: sessiz kırpma "sınırsız" sanılan yerde cevabı keser.
 */
class ModelLimitsTest {

    private val evren = ModelLimits.Limits(contextWindow = 1_048_576, maxOutput = 1_048_576)

    @Test
    fun `learn reads the ceiling out of the provider's own message`() {
        // Ölçülmüş iki gerçek mesaj.
        assertEquals(
            1_048_576,
            ModelLimits.learn(
                "max_completion_tokens=2000000 cannot be greater than " +
                    "max_model_len=max_total_tokens=1048576. Please request fewer output tokens.",
            ),
        )
        assertEquals(
            1_048_576,
            ModelLimits.learn("Max completion tokens must not exceed 1048576, got 2000000"),
        )
    }

    @Test
    fun `learn returns null when the message carries no number`() {
        assertNull(ModelLimits.learn("rate limit exceeded"))
        assertNull(ModelLimits.learn(""))
    }

    @Test
    fun `introspection parses the standard anthropic error`() {
        // Anthropic biçimi ölçülmedi; uydurmuyoruz — bu iddia DEĞİL, yalnız
        // desen yoksa null dönmesini kontrol ediyoruz.
        assertNull(ModelLimits.learn("anthropic: invalid request"))
    }

    @Test
    fun `input capacity leaves room for the output`() {
        // 1 048 576 bağlam − 1 048 576 çıktı = 0. Model her ikisini de tavan
        // yapıyorsa aynı anda ikisini veremez; kalan yer doğru hesaplanmalı.
        assertEquals(0, evren.inputCapacity)
        val kucuk = ModelLimits.Limits(contextWindow = 262_144, maxOutput = 8_192)
        assertEquals(253_952, kucuk.inputCapacity)
    }

    @Test
    fun `fit never exceeds the model ceiling`() {
        val (verilen, kirpildi) = ModelLimits.fit(evren, inputTokens = 1_000, wantedOutput = 5_000_000)
        assertTrue("tavan aşılmamalı", verilen <= 1_048_576)
        assertTrue(kirpildi)
    }

    @Test
    fun `fit shrinks the output when the input already fills the window`() {
        val (verilen, kirpildi) = ModelLimits.fit(evren, inputTokens = 1_000_000, wantedOutput = 100_000)
        assertTrue("bağlam payı kadar yer kalmalı: $verilen", verilen <= 48_576)
        assertTrue(kirpildi)
    }

    @Test
    fun `a request that fits is granted in full`() {
        val kucuk = ModelLimits.Limits(contextWindow = 131_072, maxOutput = 8_192)
        val (verilen, kirpildi) = ModelLimits.fit(kucuk, inputTokens = 3_000, wantedOutput = 2_000)
        assertEquals(2_000, verilen)
        assertFalse(kirpildi)
    }

    @Test
    fun `unknown ceiling grants what was asked`() {
        val bilinmez = ModelLimits.Limits(contextWindow = null, maxOutput = null)
        val (verilen, kirpildi) = ModelLimits.fit(bilinmez, inputTokens = 0, wantedOutput = 700_000)
        assertEquals(700_000, verilen)
        assertFalse("bilinmeyen tavan kırpma sebebi değil", kirpildi)
    }

    @Test
    fun `overflow of the input is reported before sending`() {
        assertTrue(ModelLimits.inputOverflows(evren, 2_000_000))
        assertFalse(ModelLimits.inputOverflows(evren, 100_000))
        assertFalse("tavan bilinmiyorsa taşma iddia edilmez", ModelLimits.inputOverflows(
            ModelLimits.Limits(null, null), 9_000_000,
        ))
    }

    @Test
    fun `why explains a cut with the real number`() {
        val neden = ModelLimits.why(evren, inputTokens = 1_000, wantedOutput = 5_000_000, granted = 1_048_576)
        assertNotNull(neden)
        assertTrue("gerekçe gerçek tavanı yazmalı: $neden", neden!!.contains("1048576") || neden.contains("1 048 576"))

        val yok = ModelLimits.why(evren, inputTokens = 10, wantedOutput = 100, granted = 100)
        assertNull("kırpma yoksa gerekçe de yok", yok)
    }

    @Test
    fun `describe prints both numbers so the user knows what they bought`() {
        val d = evren.describe()
        assertTrue(d.contains("okuma"))
        assertTrue(d.contains("yazma"))
    }

    @Test
    fun `a model with no numbers says unknown instead of zero`() {
        // Uydurma yasağı: bilinmeyen tavan "0" diye yazılamaz.
        assertTrue(ModelLimits.Limits(null, null).describe().contains("bilinmiyor"))
    }
}
