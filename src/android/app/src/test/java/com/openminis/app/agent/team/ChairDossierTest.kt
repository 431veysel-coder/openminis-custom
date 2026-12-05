package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Başkan dosyası + devir kararı — 14 vaka.
 */
class ChairDossierTest {

    private fun entry(member: String, kind: ChairDossier.Kind, text: String, round: Int = 1) =
        ChairDossier.Entry(member = member, kind = kind, text = text, round = round)

    // ── Kayıt ───────────────────────────────────────────────────────────────

    @Test
    fun `ayni turdaki ayni cumle iki kez yazilmaz`() {
        val d = ChairDossier("run-1")
        d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "testler geçiyor"))
        d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "testler geçiyor"))
        assertEquals(1, d.size)
    }

    @Test
    fun `farkli turda ayni cumle kaydedilir`() {
        val d = ChairDossier("run-1")
        d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "durum aynı", round = 1))
        d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "durum aynı", round = 2))
        assertEquals(2, d.size)
    }

    @Test
    fun `bos metin yazilmaz`() {
        val d = ChairDossier("run-1")
        d.record(entry("Ayşe", ChairDossier.Kind.STATUS, "   "))
        assertEquals(0, d.size)
    }

    @Test
    fun `tek uye defteri kaplayamaz`() {
        val d = ChairDossier("run-1")
        repeat(30) { d.record(entry("Konuşkan", ChairDossier.Kind.FINDING, "bulgu $it")) }
        assertTrue("üye payı aşılmamalı", d.size <= ChairDossier.MAX_PER_MEMBER)
        assertTrue("düşen sayılmalı", d.droppedCount > 0)
    }

    @Test
    fun `tum uyeler adil pay alir`() {
        val d = ChairDossier("run-1")
        (1..5).forEach { m ->
            repeat(20) { i -> d.record(entry("Üye$m", ChairDossier.Kind.CLAIM, "iddia $i")) }
        }
        val perMember = d.all.groupBy { it.member }.mapValues { it.value.size }
        // Tür tavanı ÜYE BAŞINA: ilk üyeler defteri doldurup sonrakileri
        // sessiz bırakamaz. Bu satır, global tavan hatasını kalıcı kapatır.
        assertEquals("her üye defterde görünmeli", 5, perMember.size)
        assertTrue(perMember.values.all { it <= ChairDossier.MAX_PER_MEMBER })
    }

    // ── Render ──────────────────────────────────────────────────────────────

    @Test
    fun `render uye bazinda gruplar`() {
        val d = ChairDossier("run-1")
        d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "A"))
        d.record(entry("Bor", ChairDossier.Kind.FINDING, "B", round = 2))
        val text = d.render()
        assertTrue(text.contains("• Ayşe"))
        assertTrue(text.contains("• Bor"))
        assertTrue(text.contains("[finding r2] B"))
    }

    @Test
    fun `butce asilirsa kirpma soylenir`() {
        val d = ChairDossier("run-1")
        (1..5).forEach { m ->
            repeat(6) { i -> d.record(entry("Üye$m", ChairDossier.Kind.FINDING, "uzun bulgu metni $i " + "x".repeat(80))) }
        }
        val text = d.render(budgetChars = 400)
        assertTrue("kırpma açıkça yazılmalı", text.contains("kept in the full dossier file"))
    }

    @Test
    fun `kararlar ve uyusmazliklar render'a girer`() {
        val d = ChairDossier("run-1")
        d.decide("Postgres kullanılacak")
        d.dispute("Şema göçü mü, yeniden kurulum mu")
        val text = d.render()
        assertTrue(text.contains("DECIDED"))
        assertTrue(text.contains("Postgres kullanılacak"))
        assertTrue(text.contains("OPEN DISPUTES"))
    }

    @Test
    fun `bos defter acikca bos der`() {
        assertTrue(ChairDossier("run-1").render().contains("no member entries yet"))
    }

    // ── Devir ───────────────────────────────────────────────────────────────

    @Test
    fun `devir nesli artirir ve ham satirlari tasimaz`() {
        val d = ChairDossier("run-1")
        repeat(5) { d.record(entry("Ayşe", ChairDossier.Kind.CLAIM, "iddia $it")) }
        d.decide("karar")
        val next = d.carryOver()
        assertEquals(2, next.generationNumber)
        assertEquals(1, next.size)
        assertEquals(ChairDossier.Kind.STATUS, next.all.first().kind)
        assertTrue(next.all.first().text.contains("carried from g1"))
        assertNotEquals("ham satırlar taşınmamalı", d.size, next.size)
    }

    @Test
    fun `devir kararlari korur`() {
        val d = ChairDossier("run-1")
        d.decide("A yolu seçildi")
        val next = d.carryOver()
        assertTrue(next.render().contains("A yolu seçildi"))
    }

    // ── Devir kararı ────────────────────────────────────────────────────────

    @Test
    fun `esikler dogru karar verir`() {
        assertEquals(ChairContinuation.Decision.KEEP,
            ChairContinuation.decide(usedTokens = 5_000, usableTokens = 100_000, handoffsLeft = 2).decision)
        assertEquals(ChairContinuation.Decision.COMPACT,
            ChairContinuation.decide(usedTokens = 75_000, usableTokens = 100_000, handoffsLeft = 2).decision)
        assertEquals(ChairContinuation.Decision.HANDOFF,
            ChairContinuation.decide(usedTokens = 95_000, usableTokens = 100_000, handoffsLeft = 2).decision)
        assertEquals(ChairContinuation.Decision.STOP,
            ChairContinuation.decide(usedTokens = 95_000, usableTokens = 100_000, handoffsLeft = 0).decision)
    }

    @Test
    fun `bilinmeyen pencere engellemez`() {
        val v = ChairContinuation.decide(usedTokens = 500_000, usableTokens = null, handoffsLeft = 2)
        assertEquals(ChairContinuation.Decision.KEEP, v.decision)
        assertTrue(v.reason.contains("bilinmiyor"))
    }

    @Test
    fun `defter butcesi yuzde yirmiyi asmaz`() {
        val chars = ChairDossier.budgetChars(usableInputTokens = 100_000)
        val tokens = chars / 3.5
        assertTrue("defter %20'yi aşmamalı", tokens <= 100_000 * ChairDossier.BUDGET_FRACTION + 1)
        // Bilinmeyen bütçe: en az okunabilir bir defter.
        assertTrue(ChairDossier.budgetChars(0) >= 1_500)
    }
}
