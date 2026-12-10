package com.openminis.app.ui.chat.state

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g105] [ComposerState] — gönder/durdur kararının 8 vakası.
 *
 * Hepsi Android'siz: sınıfın hiçbir Android bağımlılığı yok (bu yüzden `state/`).
 * Ölçülen arıza: "gönder" etkinliği 3 yerde ayrı hesaplanıyordu ve boş mesaj
 * gönderilebiliyordu.
 */
class ComposerStateTest {

    private fun s(
        text: String = "",
        ek: Int = 0,
        akis: Boolean = false,
        hazir: Boolean = true,
        durduruyor: Boolean = false,
    ) = ComposerState(text, ek, akis, hazir, durduruyor)

    @Test
    fun `bos metin gonderilemez`() {
        assertFalse(s().canSend)
        assertEquals("Bir şey yaz ya da dosya ekle", s().blockerHint)
    }

    @Test
    fun `sadece bosluk gonderilemez`() {
        assertFalse(s(text = "   \n\t ").canSend)
        assertFalse(s(text = "   ").hasText)
    }

    @Test
    fun `metin varsa gonderilir`() {
        assertTrue(s(text = "merhaba").canSend)
        assertEquals("", s(text = "merhaba").blockerHint)
    }

    @Test
    fun `ek varsa metin olmadan gonderilir`() {
        assertTrue(s(ek = 1).canSend)
    }

    @Test
    fun `akis surerken gonderilemez ama durdurulabilir`() {
        val d = s(text = "x", akis = true)
        assertFalse(d.canSend)
        assertTrue(d.canStop)
        assertEquals("Cevap sürüyor", d.blockerHint)
    }

    @Test
    fun `durdurma istegi iki kez gonderilmez`() {
        assertFalse(s(akis = true, durduruyor = true).canStop)
    }

    @Test
    fun `saglayici hazir degilse metin olsa da gonderilemez`() {
        val d = s(text = "merhaba", hazir = false)
        assertFalse(d.canSend)
        // Eski hata: bu durumda "bir şey yaz" diyordu; yanlış yönlendirme.
        assertEquals("Model ya da anahtar seçili değil", d.blockerHint)
    }

    @Test
    fun `bosluk kirpilir ama ek korunur`() {
        val d = s(text = "  selam  ", ek = 2)
        assertEquals("selam", d.trimmed)
        assertTrue(d.canSend)
    }
}
