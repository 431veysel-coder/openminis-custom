package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g74 · 2026-12-06] Üye kimliği — 11 vaka.
 *
 * Kullanıcının istediği üç şey kilitleniyor: **ad**, **davranış kuralları**,
 * **kanıt** ve **cevap biçimi**. Hepsi istem bloğunda görünmeli; boş kurallı üye
 * sessiz kalmamalı.
 */
class MemberSpecTest {

    private fun spec(
        name: String = "Ayşe",
        role: String = "Eleştirmen",
        rules: List<String> = listOf("Kanıt olmadan iddia etme"),
        evidence: EvidenceRule = EvidenceRule.FileLine,
        format: ReplyFormat = ReplyFormat.Lines,
        modelId: String? = "claude-sonnet",
    ) = MemberSpec(
        name = name,
        role = role,
        rules = rules,
        evidence = evidence,
        format = format,
        modelId = modelId,
    )

    @Test
    fun `gecerli uye kabul`() {
        assertTrue(MemberSpecs.check(spec()).ok)
    }

    @Test
    fun `adsiz uye reddedilir ve neden yazilir`() {
        val p = MemberSpecs.check(spec(name = " ")) as SpecCheck.Problem
        assertEquals("name", p.field)
        assertTrue(p.why.contains("karne"))
    }

    @Test
    fun `tek harflik ad reddedilir`() {
        assertFalse(MemberSpecs.check(spec(name = "A")).ok)
    }

    @Test
    fun `modelsiz uye reddedilir`() {
        val p = MemberSpecs.check(spec(modelId = null)) as SpecCheck.Problem
        assertEquals("model", p.field)
    }

    @Test
    fun `bos kural satiri reddedilir`() {
        val p = MemberSpecs.check(spec(rules = listOf("iyi ol", "  "))) as SpecCheck.Problem
        assertEquals("rules", p.field)
    }

    @Test
    fun `kural tavani var`() {
        val many = List(MemberSpecs.MAX_RULES + 1) { "kural $it" }
        assertFalse(MemberSpecs.check(spec(rules = many)).ok)
    }

    @Test
    fun `ayni ad iki uyede cakisma uretir`() {
        val problems = MemberSpecs.checkAll(listOf(spec(name = "Ayşe"), spec(name = "ayşe")))
        assertTrue("büyük/küçük harf aynı sayılmalı", problems.any { it.why.contains("eşsiz") })
    }

    @Test
    fun `farkli adlar gecer`() {
        assertTrue(MemberSpecs.checkAll(listOf(spec(name = "Ayşe"), spec(name = "Mehmet"))).isEmpty())
    }

    @Test
    fun `istem blogu kural ve kanit tasir`() {
        val block = spec().promptBlock()
        assertTrue(block.contains("AD: Ayşe"))
        assertTrue(block.contains("ROL: Eleştirmen"))
        assertTrue(block.contains("Kanıt olmadan iddia etme"))
        assertTrue(block.contains("dosya:satır"))
        assertTrue(block.contains("iddia | kanıt"))
    }

    @Test
    fun `kuralsiz uye bunu acikca yazar`() {
        val block = spec(rules = emptyList()).promptBlock()
        assertTrue("sessiz kalmamalı", block.contains("tanımlı değil"))
    }

    @Test
    fun `kanitsiz istek acikca yazilir ve json bicimi ayristirilabilir`() {
        val block = spec(evidence = EvidenceRule.None, format = ReplyFormat.Json).promptBlock()
        assertTrue(block.contains("KANIT: istenmiyor"))
        assertTrue(ReplyFormat.Json.parseable)
        assertFalse(ReplyFormat.Free.parseable)
    }
}
