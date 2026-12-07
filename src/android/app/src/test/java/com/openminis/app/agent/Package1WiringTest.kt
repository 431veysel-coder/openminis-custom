package com.openminis.app.agent

import com.openminis.app.agent.context.ProgressiveTrimBridge
import com.openminis.app.agent.usage.UsageAttribution
import com.openminis.app.agent.usage.UsageLedger
import com.openminis.app.data.model.LLMMessage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Tur 3 · Paket 1 · 2026-12-07] g93/g94 — köprü ve defter.
 *
 * Kilitlenen sözler: budama ön elemesi geri dönüşsüz kademeye **dokunmaz** ·
 * yeterliyse planlayıcı atlanır · jeton kaydı ölçülmeyeni sıfır saymaz.
 */
class Package1WiringTest {

    private fun tool(s: String, len: Int) =
        LLMMessage(LLMMessage.Role.ASSISTANT, "<tool_result>" + s + "x".repeat(len))

    // ── g93: ProgressiveTrimBridge ────────────────────────────────────────

    @Test
    fun `hedef zaten tutuyorsa hicbir sey degismez`() {
        val m = listOf(tool("a", 100), tool("b", 100))
        val o = ProgressiveTrimBridge.trim(m, targetChars = 10_000)
        assertEquals(0, o.changed)
        assertTrue(o.reached)
        assertTrue(o.summary.contains("gerekmedi"))
    }

    @Test
    fun `arac govdesi kirpilir ve bas son korunur`() {
        val body = "BAŞ" + "x".repeat(4_000) + "SON"
        val m = listOf(LLMMessage(LLMMessage.Role.ASSISTANT, "<tool_result>" + body))
        val o = ProgressiveTrimBridge.trim(m, targetChars = 1_000, headKeep = 50)
        assertEquals(1, o.changed)
        assertTrue(o.messages[0].content.startsWith("BAŞ"))
        assertTrue(o.messages[0].content.endsWith("SON"))
        assertTrue(o.messages[0].content.contains("kademeli budama"))
    }

    @Test
    fun `ayni arac sonucu tekrari govdesiz kalir`() {
        val head = "ayni-sonuc-" + "y".repeat(500)
        val m = listOf(LLMMessage(LLMMessage.Role.ASSISTANT, "<tool_result>" + head), LLMMessage(LLMMessage.Role.ASSISTANT, "<tool_result>" + head))
        val o = ProgressiveTrimBridge.trim(m, targetChars = 400, headKeep = 300)
        assertEquals(2, o.changed)
        assertTrue(o.messages[1].content.contains("tekrarlandı"))
    }

    @Test
    fun `kullanici mesajina dokunulmaz`() {
        val m = listOf(LLMMessage(LLMMessage.Role.USER, "u".repeat(5_000)))
        val o = ProgressiveTrimBridge.trim(m, targetChars = 100)
        assertEquals(0, o.changed)
        assertEquals(5_000, o.messages[0].content.length)
    }

    @Test
    fun `hedef tokeni karaktere cevrilir`() {
        assertEquals(3_000, ProgressiveTrimBridge.targetCharsFor(1_000))
        assertEquals(0, ProgressiveTrimBridge.targetCharsFor(-5))
    }

    // ── g94: UsageLedger ──────────────────────────────────────────────────

    @Test
    fun `kayit toplami ve atfi verir`() {
        UsageLedger.clear()
        UsageLedger.record("Ayşe", "m1", 300, 1L)
        UsageLedger.record(UsageAttribution.MAIN, "m2", 700, 2L)
        val r = UsageLedger.report()
        assertEquals(1_000, r.totalTokens)
        assertEquals(2, r.totalCalls)
        assertEquals(300, UsageLedger.totalFor("Ayşe"))
    }

    @Test
    fun `olculmeyen jeton toplama girmez`() {
        UsageLedger.clear()
        UsageLedger.record("A", "m", null, 1L)
        UsageLedger.record("A", "m", 50, 2L)
        assertEquals(50, UsageLedger.report().totalTokens)
        assertEquals(1, UsageLedger.report().unmeasured)
    }

    @Test
    fun `halka tampon tasmaz`() {
        UsageLedger.clear()
        repeat(UsageLedger.MAX + 50) { UsageLedger.record("A", "m", 1, it.toLong()) }
        assertEquals(UsageLedger.MAX, UsageLedger.snapshot().size)
    }

    @Test
    fun `bos kimlik ana ajana yazilir`() {
        UsageLedger.clear()
        UsageLedger.record("   ", "m", 10, 1L)
        assertEquals(10, UsageLedger.totalFor(UsageAttribution.MAIN))
    }

    @Test
    fun `temizle sifirlar`() {
        UsageLedger.record("A", "m", 10, 1L)
        UsageLedger.clear()
        assertNull(UsageLedger.snapshot().firstOrNull())
        assertFalse(UsageLedger.report().totalTokens > 0)
    }
}
