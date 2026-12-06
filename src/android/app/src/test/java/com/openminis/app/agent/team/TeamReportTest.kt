package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g79 · 2026-12-06] Ekip karşılaştırma raporu — 9 vaka.
 *
 * Kilitlenen sözler: her üye **ayrı blok** · kanıtsız görüş **dayanağa katılmaz** ·
 * ölçülmeyenler **kendiliğinden** listelenir · "planlanan model" ile "kullanılan
 * model" farkı görünür.
 */
class TeamReportTest {

    private fun spec(name: String, evidence: EvidenceRule = EvidenceRule.FileLine) =
        MemberSpec(name = name, role = "Denetçi", rules = listOf("kanıt ver"),
            evidence = evidence, format = ReplyFormat.Lines, modelId = "model-a")

    private fun outcome(
        name: String,
        parsed: Boolean = true,
        evidenceCount: Int = 2,
        tokens: Int? = 1200,
        elapsedMs: Long? = 8000,
        usedModel: String? = "model-a",
        health: MemberHealth.Condition = MemberHealth.Condition.HEALTHY,
        evidence: EvidenceRule = EvidenceRule.FileLine,
    ) = TeamReport.MemberOutcome(
        spec = spec(name, evidence),
        usedModelId = usedModel,
        usedProviderId = "prov-a",
        parsed = parsed,
        position = "$name pozisyonu",
        evidenceCount = evidenceCount,
        claimCount = 3,
        tokens = tokens,
        elapsedMs = elapsedMs,
        formatRespected = parsed,
        health = health,
    )

    private fun report(members: List<TeamReport.MemberOutcome>) = TeamReport.Report(
        title = "Koşu özeti",
        members = members,
        agreement = listOf("Alpine gömülü"),
        disagreement = listOf("Termux imzalı mı"),
        decision = "Öneri: Termux imzası eklenmeli",
        decisionBasis = TeamReport.basis(members),
        unmeasured = TeamReport.unmeasured(members),
        nextSteps = listOf("imza doğrulaması ekle"),
    )

    @Test
    fun `her uye ayri blok`() {
        val md = report(listOf(outcome("Ayşe"), outcome("Mehmet"))).toMarkdown()
        assertTrue(md.contains("**Ayşe** — Denetçi"))
        assertTrue(md.contains("**Mehmet** — Denetçi"))
        // \w ASCII'dir: "Ayşe" gibi adlarda ş eşleşmez. [^*] kullan.
        assertEquals("iki blok başlığı", 2, Regex("\\*\\*[^*]+\\*\\* —").findAll(md).count())
    }

    @Test
    fun `kanit istendi ama verilmedi yazilir`() {
        val md = report(listOf(outcome("Ali", evidenceCount = 0))).toMarkdown()
        assertTrue(md.contains("İSTENDİ, VERİLMEDİ"))
    }

    @Test
    fun `kanit istenmemisse bu da yazilir`() {
        val md = report(listOf(outcome("Ali", evidence = EvidenceRule.None, evidenceCount = 0))).toMarkdown()
        assertTrue(md.contains("istenmemişti"))
        assertFalse(md.contains("VERİLMEDİ"))
    }

    @Test
    fun `planlanan model ile kullanilan farkliysa gorunur`() {
        val md = report(listOf(outcome("Ayşe", usedModel = "model-yedek"))).toMarkdown()
        assertTrue(md.contains("model-yedek"))
        assertTrue(md.contains("planlanan: model-a"))
    }

    @Test
    fun `saglik sorunu blokta gorunur`() {
        val md = report(listOf(outcome("Ayşe", parsed = false, health = MemberHealth.Condition.MALFORMED))).toMarkdown()
        assertTrue(md.contains("cevap bozuk"))
        assertTrue(md.contains("AYRIŞTIRILAMADI"))
    }

    @Test
    fun `olculmeyenler kendiliginden listelenir`() {
        val u = TeamReport.unmeasured(
            listOf(
                outcome("a", tokens = null),
                outcome("b", elapsedMs = null),
                outcome("c", evidenceCount = 0),
                outcome("d", parsed = false),
            ),
        )
        assertEquals(4, u.size)
        assertTrue(u.any { it.startsWith("jeton") })
        assertTrue(u.any { it.startsWith("süre") })
        assertTrue(u.any { it.startsWith("kanıt") })
        assertTrue(u.any { it.startsWith("ayrıştırma") })
    }

    @Test
    fun `hepsi olculduyse liste bos`() {
        assertTrue(TeamReport.unmeasured(listOf(outcome("a"), outcome("b"))).isEmpty())
    }

    @Test
    fun `kanitsiz gorus dayanaga katilmaz`() {
        val basis = TeamReport.basis(
            listOf(
                outcome("a", evidenceCount = 2),
                outcome("b", evidenceCount = 0),
                outcome("c", parsed = false),
            ),
        )
        assertTrue("2/3 ayrıştırıldı", basis.contains("2/3"))
        assertTrue("1 kanıtlı", basis.contains("1 kanıtlı görüş"))
        assertTrue("kanıtsız katılmadı", basis.contains("kanıtsız 1 görüş dayanağa katılmadı"))
    }

    @Test
    fun `rapor karar ve sonraki adimi tasir`() {
        val md = report(listOf(outcome("a"))).toMarkdown()
        assertTrue(md.contains("### Karar"))
        assertTrue(md.contains("_Dayanak:_"))
        assertTrue(md.contains("### Sonraki adımlar"))
        assertTrue(md.contains("1. imza doğrulaması ekle"))
    }
}
