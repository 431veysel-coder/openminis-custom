package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F19 · 2026-12-02] Münazaranın iki ölçülmüş kusuru.
 *
 * ## D1 — Tahmin, kanıtla eşit oy taşıyordu
 *
 * Şema her üyeden `basis: evidence|reasoning|guess` istiyor; `Basis`
 * ayrıştırılıyor ve **karneye** giriyordu. Ama `Claim.stances` yalnız duruş
 * taşıdığı için **oy sayımına hiç girmiyordu**: "tahmin" diyen üye, kaynak
 * gösteren üyeyle birebir aynı ağırlıktaydı.
 *
 * ## D2 — Başkanın düşürdüğü iddia görünmezdi
 *
 * `ClaimMatrix.dropped` vardı ve rapora yazılıyordu, ama `converged` onu
 * okumuyordu. Başkan tartışmalı iddiayı düşürdüğünde koşu **yanlış bir
 * anlaşmayla** duruyordu.
 */
class CouncilDebateDefectsTest {

    private fun puan(stance: Stance, basis: Basis) =
        Point(ref = "p1", text = "argüman", stance = stance, basis = basis)

    private fun pozisyon(ad: String, stance: Stance, basis: Basis) = Position(
        member = ad,
        claim = "bir cevap",
        points = listOf(puan(stance, basis)),
        falsifier = "şu kanıt beni yanlışlar",
    )

    /** 3 kişilik konsey: hepsi aynı iddiayı destekliyor. */
    private fun matris(vararg adlar: String) = ClaimMatrix(
        claims = listOf(
            Claim(
                id = "C1",
                text = "aynı iddia",
                stances = adlar.associateWith { Stance.SUPPORT },
            ),
        ),
    )

    // ── D1 ────────────────────────────────────────────────────────────────

    @Test
    fun `hepsi tahminse karar sayilmaz`() {
        val m = matris("a", "b", "c")
        val pozisyonlar = listOf(
            pozisyon("a", Stance.SUPPORT, Basis.GUESS),
            pozisyon("b", Stance.SUPPORT, Basis.GUESS),
            pozisyon("c", Stance.SUPPORT, Basis.GUESS),
        )
        val isaretli = StanceMath.markGuesses(m, pozisyonlar)
        val c = StanceMath.evaluate(matrix = isaretli, attendees = 3)
        assertEquals(
            "üç tahmin karar değildir",
            Verdict.UNRESOLVED,
            c.verdicts.first().verdict,
        )
    }

    @Test
    fun `tek zeminli oy cogunluga yeter`() {
        val m = matris("a", "b", "c")
        val pozisyonlar = listOf(
            pozisyon("a", Stance.SUPPORT, Basis.EVIDENCE),
            pozisyon("b", Stance.SUPPORT, Basis.GUESS),
            pozisyon("c", Stance.SUPPORT, Basis.GUESS),
        )
        val c = StanceMath.evaluate(
            matrix = StanceMath.markGuesses(m, pozisyonlar), attendees = 3,
        )
        assertEquals(Verdict.UNANIMOUS, c.verdicts.first().verdict)
    }

    @Test
    fun `akis muhakeme de zeminli sayilir`() {
        // `reasoning` kaynak değil ama tahmin de değil: mantık yürütmek geçerli
        // bir dayanaktır, yoksa yalnız kaynak gösterenler karar verebilirdi.
        val m = matris("a", "b", "c")
        val pozisyonlar = listOf(
            pozisyon("a", Stance.SUPPORT, Basis.REASONING),
            pozisyon("b", Stance.SUPPORT, Basis.REASONING),
            pozisyon("c", Stance.SUPPORT, Basis.REASONING),
        )
        val c = StanceMath.evaluate(
            matrix = StanceMath.markGuesses(m, pozisyonlar), attendees = 3,
        )
        assertEquals(Verdict.UNANIMOUS, c.verdicts.first().verdict)
    }

    @Test
    fun `puan yoksa cezalandirilmaz`() {
        // Ölçmediğimiz şeyi cezalandırmıyoruz: duruş var ama puan yoksa
        // (boş pozisyon) tahmin sayılmaz.
        val m = matris("a", "b", "c")
        val pozisyonlar = listOf(
            Position(member = "a", claim = "x", points = emptyList(), falsifier = "f"),
            Position(member = "b", claim = "x", points = emptyList(), falsifier = "f"),
            Position(member = "c", claim = "x", points = emptyList(), falsifier = "f"),
        )
        val c = StanceMath.evaluate(
            matrix = StanceMath.markGuesses(m, pozisyonlar), attendees = 3,
        )
        assertEquals(Verdict.UNANIMOUS, c.verdicts.first().verdict)
    }

    @Test
    fun `karisik puan - bir kaynak varsa zeminli`() {
        val m = matris("a")
        val zengin = Position(
            member = "a", claim = "x",
            points = listOf(
                puan(Stance.SUPPORT, Basis.GUESS),
                puan(Stance.SUPPORT, Basis.EVIDENCE),
            ),
            falsifier = "f",
        )
        val isaretli = StanceMath.markGuesses(m, listOf(zengin))
        assertTrue("kaynaklı puan varsa duruş zeminli", isaretli.claims.first().hasGroundedSupport)
    }

    // ── D2 ────────────────────────────────────────────────────────────────

    @Test
    fun `dusurulen iddia yakinsamayi engeller`() {
        // Tartışmalı tek iddia başkan tarafından düşürüldü: geriye kalanlar
        // oybirliği ama TARTIŞMA bitmedi.
        val temiz = Consensus(
            verdicts = listOf(
                ClaimVerdict(Claim("C1", "x", mapOf("a" to Stance.SUPPORT)), Verdict.UNANIMOUS),
            ),
            dropped = listOf("tartışmalı iddia"),
        )
        assertFalse("düşen argüman varken yakınsadı denemez", temiz.converged)
        assertFalse("düşen argüman varken oturdu denemez", temiz.settled)
    }

    @Test
    fun `dusen yoksa yakinsama eskisi gibi`() {
        val temiz = Consensus(
            verdicts = listOf(
                ClaimVerdict(Claim("C1", "x", mapOf("a" to Stance.SUPPORT)), Verdict.UNANIMOUS),
            ),
        )
        assertTrue(temiz.converged)
        assertTrue(temiz.settled)
    }

    @Test
    fun `matrisin dusenleri karara tasinir`() {
        val m = ClaimMatrix(
            claims = listOf(Claim("C1", "x", mapOf("a" to Stance.SUPPORT))),
            dropped = listOf("kayıp argüman"),
        )
        val c = StanceMath.evaluate(matrix = m, attendees = 1)
        assertEquals(listOf("kayıp argüman"), c.dropped)
        assertFalse(c.converged)
    }

    @Test
    fun `tahmin cogunlugu kanitli itirazi ezemez`() {
        // 2 destek (tahmin) + 1 karşıt (kanıtlı): çoğunluk sayıca var ama
        // dayanağı yok. Doğru etiket CONTESTED — "anlaştılar" değil, çünkü
        // dayanaklı bir itiraz var; "kimse bilmiyor" da değil.
        val m = ClaimMatrix(
            claims = listOf(
                Claim(
                    id = "C1",
                    text = "tartışmalı",
                    stances = mapOf(
                        "a" to Stance.SUPPORT,
                        "b" to Stance.SUPPORT,
                        "c" to Stance.OPPOSE,
                    ),
                ),
            ),
        )
        val pozisyonlar = listOf(
            pozisyon("a", Stance.SUPPORT, Basis.GUESS),
            pozisyon("b", Stance.SUPPORT, Basis.GUESS),
            pozisyon("c", Stance.OPPOSE, Basis.EVIDENCE),
        )
        val c = StanceMath.evaluate(matrix = StanceMath.markGuesses(m, pozisyonlar), attendees = 3)
        assertEquals(Verdict.CONTESTED, c.verdicts.first().verdict)
    }
}
