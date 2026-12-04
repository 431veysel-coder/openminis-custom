package com.openminis.app.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * [Koşu · 2026-12-04] Konsey üyesinin metni **turun içinde** aranmalı.
 *
 * ## Ölçülen arıza
 *
 * `run_e11d2930` (6 üye) → 5 üye "boş cevap: finished with no report".
 * Üye transkripti ise modelin çalıştığını gösterdi:
 *
 * ```
 * assistant : "I'll investigate the team module code directly."
 * user      : [Tool result: ...]
 * assistant : shell_execute, shell_execute   ← yalnız araç çağrısı (metin yok)
 * user      : [Tool result: Error: ... empty arguments {}]
 * ```
 *
 * Son asistan satırı metin içermediği için `extractText` null dönüyordu ve
 * koşu "hiç cevap vermedi" diye raporlanıyordu. Model çalıştı, kayıt onu
 * yok saydı — "sessizce yanlış" sınıfının en pahalı örneği: kullanıcı modeli
 * bozuk sanıp değiştirir, oysa kusur kayıt katmanındaydı.
 */
class HeadlessResponseTextTest {

    private fun text(s: String) = """[{"type":"text","value":"$s"}]"""
    private val toolOnly = """[{"type":"tool_call","name":"shell_execute","arguments":"{}"}]"""
    private val toolResult = """[{"type":"tool_result","value":"x"}]"""

    /** Üretim yolu: planlanmış görev işareti yok, `fromIndex` = -1. */
    private fun responseText(rows: List<Pair<String, String>>): String? =
        HeadlessChatRunner.responseTextFor("herhangi bir istem", rows, -1)

    @Test
    fun `son satir arac cagrisiysa onceki metin doner`() {
        val rows = listOf(
            "user" to text("görev"),
            "assistant" to text("Önce kodu okuyacağım."),
            "user" to toolResult,
            "assistant" to toolOnly,
            "user" to toolResult,
        )
        assertEquals("turdaki son metin dönmeli", "Önce kodu okuyacağım.", responseText(rows))
    }

    @Test
    fun `onceki turun metni bu turun cevabi sanilmaz`() {
        // TEHLİKELİ VAKA: yeni tur hiç metin üretmedi. Eski turun cevabını
        // döndürmek, modele ait olmayan bir cevabı raporlamak olurdu.
        val rows = listOf(
            "user" to text("birinci istek"),
            "assistant" to text("Birinci cevap."),
            "user" to text("ikinci istek"),
            "assistant" to toolOnly,
        )
        assertNull("yeni turda metin yoksa null olmalı", responseText(rows))
    }

    @Test
    fun `normal turda son metin doner`() {
        assertEquals(
            "cevap",
            responseText(listOf("user" to text("soru"), "assistant" to text("cevap"))),
        )
    }

    @Test
    fun `bos metin parcasi atlanir`() {
        val rows = listOf(
            "user" to text("soru"),
            "assistant" to text(""),
            "user" to toolResult,
            "assistant" to text("gerçek cevap"),
        )
        assertEquals("gerçek cevap", responseText(rows))
    }

    @Test
    fun `hic asistan yoksa null`() {
        assertNull(responseText(listOf("user" to text("soru"))))
    }

    @Test
    fun `arac cagrisindan sonra metin varsa o doner`() {
        val rows = listOf(
            "user" to text("soru"),
            "assistant" to toolOnly,
            "user" to toolResult,
            "assistant" to text("sonuç: üç kusur buldum"),
        )
        assertEquals("sonuç: üç kusur buldum", responseText(rows))
    }
}
