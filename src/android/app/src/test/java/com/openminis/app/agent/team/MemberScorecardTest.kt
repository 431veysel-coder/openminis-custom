package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F4 · 2026-11-30] Üye karnesi.
 *
 * Neden test: karne **karar vermemeli** (İ1). Bir gün biri "şu üye kötü" diye
 * buradan eşik koyarsa, raporla karne çelişir. Testler sayımın doğruluğunu ve
 * "veri yoksa sıfır değil, null" kuralını (İ4) çiviliyor.
 */
class MemberScorecardTest {

    private fun claim(id: String, vararg stances: Pair<String, Stance>) =
        Claim(id = id, text = "iddia $id", stances = stances.toMap())

    @Test
    fun tek_uye_duruslari_sayilir() {
        val m = ClaimMatrix(
            claims = listOf(
                claim("C1", "Ayşe" to Stance.SUPPORT),
                claim("C2", "Ayşe" to Stance.OPPOSE),
                claim("C3", "Ayşe" to Stance.UNCERTAIN),
            ),
        )
        val row = MemberScorecard.of(m).single()
        assertEquals("Ayşe", row.member)
        assertEquals(3, row.claims)
        assertEquals(1, row.support)
        assertEquals(1, row.oppose)
        assertEquals(1, row.uncertain)
        assertEquals(1.0 / 3.0, row.uncertainRate, 0.0001)
        assertTrue(row.meaningful)
    }

    @Test
    fun bos_matris_bos_liste_doner() {
        assertEquals(0, MemberScorecard.of(ClaimMatrix()).size)
        assertEquals(0, MemberScorecard.ofLines(emptyList()).size)
    }

    @Test
    fun hepsi_belirsiz_ise_oran_birdir_ve_satir_gorunur() {
        val m = ClaimMatrix(
            claims = listOf(
                claim("C1", "Bora" to Stance.UNCERTAIN),
                claim("C2", "Bora" to Stance.UNCERTAIN),
            ),
        )
        val row = MemberScorecard.of(m).single()
        assertEquals(1.0, row.uncertainRate, 0.0001)
        assertEquals(2, row.uncertain)
        assertEquals(0, row.support + row.oppose)
    }

    @Test
    fun susan_uye_kaybolmaz_sifir_durus_ile_gorunur() {
        // Pozisyon verdi ama hiçbir iddiaya duruş yazmadı (ya da turu kaçırdı):
        // kadroda olduğu için listede olmalı, yoksa "kimse fark etmedi" olur.
        val m = ClaimMatrix(claims = listOf(claim("C1", "Ayşe" to Stance.SUPPORT)))
        val rows = MemberScorecard.of(
            m,
            positions = listOf(Position(member = "Cem", claim = "C1", absent = true)),
        )
        val cem = rows.first { it.member == "Cem" }
        assertEquals(0, cem.claims)
        assertEquals(1, cem.absentRounds)
        assertTrue("gelmeyen üye de satır açar", cem.meaningful)
    }

    @Test
    fun kaynaksiz_kanit_sayilir_pozisyon_yoksa_null() {
        val m = ClaimMatrix(claims = listOf(claim("C1", "Ayşe" to Stance.SUPPORT)))
        val withPositions = MemberScorecard.of(
            m,
            positions = listOf(
                Position(
                    member = "Ayşe",
                    claim = "C1",
                    points = listOf(
                        // EVIDENCE deyip kaynak vermedi: modelde vardı, hiç sayılmıyordu
                        Point(ref = "p1", text = "ölçtüm", stance = Stance.SUPPORT, basis = Basis.EVIDENCE),
                        // EVIDENCE + kaynak: temiz
                        Point(
                            ref = "p2", text = "ölçtüm", stance = Stance.SUPPORT,
                            basis = Basis.EVIDENCE, evidence = listOf("E3"),
                        ),
                        // REASONING: kaynak beklemez
                        Point(ref = "p3", text = "bence", stance = Stance.SUPPORT, basis = Basis.REASONING),
                    ),
                ),
            ),
        ).single()
        assertEquals(1, withPositions.sourcelessEvidence)
        assertEquals(3, withPositions.points)

        // Pozisyon verisi olmayan yol: sıfır DEĞİL, null (İ4).
        val without = MemberScorecard.of(m).single()
        assertNull(without.sourcelessEvidence)
        assertNull(without.points)
    }

    @Test
    fun canli_satirlardan_karne_pozisyon_alanlari_bilinmiyor() {
        val lines = listOf(
            CouncilLiveRegistry.ClaimLine(
                id = "C1", text = "bir", support = 2, oppose = 0, uncertain = 0,
                verdict = "unanimous",
                stances = mapOf("Ayşe" to "support", "Bora" to "support"),
            ),
            CouncilLiveRegistry.ClaimLine(
                id = "C2", text = "iki", support = 1, oppose = 1, uncertain = 0,
                verdict = "contested",
                stances = mapOf("Ayşe" to "support", "Bora" to "oppose"),
            ),
        )
        val rows = MemberScorecard.ofLines(lines)
        assertEquals(listOf("Ayşe", "Bora"), rows.map { it.member })
        assertEquals(listOf(2, 2), rows.map { it.claims })
        // Ayşe: C1 destek, C2 destek -> 2 destek. Bora: C1 destek, C2 karşı -> 1/1.
        // (İlk yazımda Bora'nın C1 desteğini atlamıştım; CI yakaladı.)
        assertEquals(listOf(2, 1), rows.map { it.support })
        assertEquals(listOf(0, 1), rows.map { it.oppose })
        rows.forEach { assertNull("canlı yolda pozisyon verisi yok", it.sourcelessEvidence) }
    }

    @Test
    fun karne_karar_vermez_sadece_sayar() {
        // Aynı matris, farklı sıralama: satırlar duruş sayısına göre sıralanır,
        // hiçbir yerde "kazandı/kaybetti" alanı yok.
        val m = ClaimMatrix(
            claims = listOf(
                claim("C1", "Ayşe" to Stance.SUPPORT, "Bora" to Stance.OPPOSE),
                claim("C2", "Ayşe" to Stance.SUPPORT),
            ),
        )
        val rows = MemberScorecard.of(m)
        assertEquals("Ayşe", rows.first().member)
        assertEquals(2, rows.first().claims)
        assertEquals(1, rows.last().claims)
        // Karar alanı yok: Row'da kazanan/kaybeden diye bir şey bulunmuyor.
        val fields = MemberScorecard.Row::class.java.declaredFields
            .map { it.name }
            .filterNot { it.startsWith("$") }      // derleyici üretimi alanlar
            .sorted()
        // [EYS · §12.9] reportedTokens eklendi: bir SAYI, karar değil —
        // testin kuralı ("kazanan/kaybeden alanı yok") aynen geçerli, liste
        // yeni sayacı da taşıyor.
        assertEquals(
            "karne yalnız sayar",
            listOf("absentRounds", "claims", "member", "oppose", "points",
                   "reportedTokens", "sourcelessEvidence", "support", "uncertain"),
            fields,
        )
    }
}
