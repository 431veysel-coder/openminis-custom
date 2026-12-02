package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F21 · 2026-12-02] **Soru-cevap kanalı.**
 *
 * ## Ölçülen kusur
 *
 * Şemada `questions` vardı, `answers` yoktu. Sistem cevabı **tahmin ediyordu**:
 * o turda soru sorulmuş bir üyenin **genel iddiasını** cevap diye kaydediyordu.
 * Üye soruyu hiç ele almasa bile arayüzde "cevaplandı" görünüyor, tartışma
 * kapanmış sanılıyordu.
 *
 * Bu dosya iki şeyi korur: (1) eşleştirme yalnız **açık** cevapla ve **doğru**
 * soruyla yapılır; (2) eşleşme yoksa cevap **boş kalır** — uydurulmuş cevap,
 * cevapsızlıktan kötüdür.
 */
class CouncilAnswersTest {

    // ── Answer.matches ────────────────────────────────────────────────────

    @Test
    fun `ayni soru eslesir`() {
        val a = Answer(to = "b", q = "Hangi sürümde düzeltildi?", a = "0.9.2")
        assertTrue(a.matches("Hangi sürümde düzeltildi?"))
    }

    @Test
    fun `farkli soru eslesmez`() {
        val a = Answer(to = "b", q = "Hangi sürümde düzeltildi?", a = "0.9.2")
        assertFalse("başka soruya cevap bağlanmamalı", a.matches("Testler geçiyor mu?"))
    }

    @Test
    fun `uzun soruda onek eslesmesi yeter`() {
        // Model soruyu kısaltabilir; ilk 40 karakter aynıysa aynı sorudur.
        val uzun = "Bu değişiklik üretimdeki kullanıcıları etkiler mi ve geri alma planı var mı"
        val a = Answer(to = "b", q = uzun.take(50), a = "Hayır")
        assertTrue(a.matches(uzun))
    }

    @Test
    fun `uzun soruda onek farkliysa eslesmez`() {
        val a = Answer(
            to = "b",
            q = "Bu değişiklik üretimdeki kullanıcıları etkiler mi",
            a = "Hayır",
        )
        assertFalse(a.matches("Tamamen başka bir konu hakkında uzunca bir soru cümlesi burada"))
    }

    @Test
    fun `bos metin guvenli`() {
        assertFalse(Answer("b", "", "x").matches("soru"))
        assertFalse(Answer("b", "soru", "x").matches(""))
    }

    // ── Parser ────────────────────────────────────────────────────────────

    private fun parse(cevaplar: String): Position? =
        PositionParser.parse("""{"claim":"c","falsifier":"f","points":[{"text":"p"}],$cevaplar}""", "a")

    @Test
    fun `parser acik cevabi okur`() {
        val p = parse(""""answers":[{"to":"b","q":"soru metni","a":"cevap metni"}]""")
        assertEquals(1, p?.answers?.size)
        assertEquals("cevap metni", p?.answers?.first()?.a)
    }

    @Test
    fun `eksik alanli cevap dusurulur`() {
        // Hedefsiz / sorusuz / metinsiz satır uydurulmuş cevaptır.
        val p = parse(""""answers":[{"to":"","q":"s","a":"x"},{"to":"b","q":"","a":"x"},{"to":"b","q":"s","a":""}]""")
        assertEquals(0, p?.answers?.size)
    }

    @Test
    fun `cevap yoksa bos liste`() {
        val p = parse(""""answers":[]""")
        assertEquals(0, p?.answers?.size)
    }

    // ── Kayıt defteri eşleştirmesi ───────────────────────────────────────

    @Test
    fun `acik cevap soruya baglanir`() {
        val soru = Question(to = "b", q = "Testler geçiyor mu?")
        val eslesen = listOf(Answer(to = "b", q = "Testler geçiyor mu?", a = "Evet, 12/12"))
            .firstOrNull { it.matches(soru.q) }
        assertEquals("Evet, 12/12", eslesen?.a)
    }

    @Test
    fun `cevap yoksa hicbir sey baglanmaz`() {
        val soru = Question(to = "b", q = "Testler geçiyor mu?")
        // Üye cevap vermedi (boş liste): eskiden genel iddiası buraya yazılıyordu.
        assertNull(listOf<Answer>().firstOrNull { it.matches(soru.q) })
    }

    @Test
    fun `yanlis soruya verilen cevap baglanmaz`() {
        val soru = Question(to = "b", q = "Testler geçiyor mu?")
        val cevaplar = listOf(Answer(to = "b", q = "Derleme süresi ne kadar?", a = "4 dakika"))
        assertNull("yanlış eşleşme yok", cevaplar.firstOrNull { it.matches(soru.q) })
    }
}
