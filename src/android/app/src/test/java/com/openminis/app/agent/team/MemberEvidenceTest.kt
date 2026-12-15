package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-15] **Üye kanıt denetimi.**
 *
 * Gerçek arıza: üye `shell_execute` çalıştırdı, çıktıyı aldı, sonra
 * `Command 2: 9` yazdı (doğrusu 101) ve "pipeline is ready for release" dedi.
 * Bu testler o sınıfı kilitler.
 */
class MemberEvidenceTest {

    @Test
    fun `number without raw output is flagged`() {
        val v = MemberEvidence.check("Command 2: 9\nKomut başarılıydı.", round = 1)
        assertTrue("sayı iddiası görülmeli", v.hasNumberClaim)
        assertFalse("ham kanıt yok", v.hasRawEvidence)
        assertTrue("şüpheli olmalı", v.suspicious)
        assertTrue("uyarı satırı olmalı", v.warningLine() != null)
    }

    @Test
    fun `number with raw output block is not flagged`() {
        val metin = """
            Komut çalıştı:
            ```
            101
            ```
            Yani 101 model var.
        """.trimIndent()
        val v = MemberEvidence.check(metin, round = 1)
        assertTrue("sayı var", v.hasNumberClaim)
        assertTrue("ham kanıt var", v.hasRawEvidence)
        assertFalse("şüpheli olmamalı", v.suspicious)
        assertNull(v.warningLine())
    }

    @Test
    fun `a bare number line counts as raw evidence`() {
        // rg/wc çıktısı tam olarak budur: tek satır, sayı.
        val v = MemberEvidence.check("101", round = 2)
        assertTrue(v.hasRawEvidence)
        assertFalse(v.suspicious)
    }

    @Test
    fun `file path counts as evidence`() {
        val v = MemberEvidence.check(
            "Kod: src/android/app/src/main/java/X.kt satırında 42 bulgu var.",
            round = 3,
        )
        assertTrue("dosya yolu kanıt sayılmalı", v.hasRawEvidence)
        assertFalse(v.suspicious)
    }

    @Test
    fun `verdict without numbers passes`() {
        val v = MemberEvidence.check("Dosyayı okudum, tasarım uygun görünüyor.", round = 1)
        assertFalse("sayı iddiası yok", v.hasNumberClaim)
        assertFalse("şüpheli değil", v.suspicious)
    }

    @Test
    fun `blank result is reported not silently accepted`() {
        val v = MemberEvidence.check("", round = 4)
        assertTrue("boş sonuç uyarı taşımalı", v.warnings.isNotEmpty())
    }

    @Test
    fun `stamp keeps the original text and appends the warning`() {
        val metin = "Command 2: 9"
        val damgali = MemberEvidence.stamp(metin, round = 5)
        assertTrue("özgün metin korunmalı", damgali.startsWith(metin))
        assertTrue("uyarı eklenmeli", damgali.contains("KANITSIZ"))
    }

    @Test
    fun `stamp leaves clean text untouched`() {
        val metin = "```\n101\n```"
        assertEquals(metin, MemberEvidence.stamp(metin, round = 1))
    }
}
