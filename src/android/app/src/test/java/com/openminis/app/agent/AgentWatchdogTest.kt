package com.openminis.app.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Bekçi — "çalışıyor gibi" dört arızası.**
 *
 * Kullanıcının saydığı: boş laf, projeden kaçma, donma, sahte çalışma.
 * Uydurma yasağı gereği **ölçülemeyen** şey "kaymış" sayılmaz: görev anahtarı
 * boşsa konu ölçülmez (`drifted` false döner).
 */
class AgentWatchdogTest {

    private fun f(
        turn: Int = 1,
        text: String = "",
        tools: List<String> = emptyList(),
        hb: Long = 1000,
        kw: Set<String> = emptySet(),
    ) = AgentWatchdog.Frame(turn, text, tools, hb, kw)

    @Test
    fun `a normal turn passes`() {
        assertEquals(
            AgentWatchdog.Verdict.OK,
            AgentWatchdog.judge(f(tools = listOf("file_read"), text = "app/X.kt:12 satırı okundu")),
        )
    }

    @Test
    fun `no heartbeat beyond the threshold is frozen`() {
        assertEquals(AgentWatchdog.Verdict.FROZEN, AgentWatchdog.judge(f(hb = 200_000)))
    }

    @Test
    fun `long text with no tool and no evidence is empty talk`() {
        val metin = "İnceledim ve genel olarak iyi görünüyor. ".repeat(20)
        assertEquals(AgentWatchdog.Verdict.EMPTY_TALK, AgentWatchdog.judge(f(text = metin)))
    }

    @Test
    fun `long text with a real command is not empty talk`() {
        val metin = ("Durum: ok. " + "python3 scripts/ozel/kapi.py --seri import çıktısı: 12/12 geçti. ").repeat(12)
        val v = AgentWatchdog.judge(f(tools = listOf("shell_execute"), text = metin))
        assertFalse("kanıt izi olan metin boş laf sayılmamalı", v == AgentWatchdog.Verdict.EMPTY_TALK)
    }

    @Test
    fun `drifting is measured only when the task has keywords`() {
        val uzak = f(text = "Bugün hava güzel, yarın pikniğe gidelim.", kw = setOf("kapi", "import"))
        assertEquals(AgentWatchdog.Verdict.DRIFTED, AgentWatchdog.judge(uzak))
        // Anahtar yoksa ölçüm YAPILMAZ — uydurma yasağı.
        assertFalse(AgentWatchdog.drifted(f(text = "alakasız metin", kw = emptySet())))
    }

    @Test
    fun `a task keyword keeps it on topic`() {
        assertFalse(AgentWatchdog.drifted(f(text = "kapi.py 12/12 geçti", kw = setOf("kapi"))))
    }

    @Test
    fun `three identical answers is a loop`() {
        val ayni = "Aynı cevap metni burada duruyor ve hiç değişmiyor."
        val v = AgentWatchdog.judge(f(text = ayni, tools = listOf("file_read")), previous = listOf(ayni, ayni))
        assertEquals(AgentWatchdog.Verdict.LOOPING, v)
    }

    @Test
    fun `different answers are not a loop`() {
        val v = AgentWatchdog.judge(
            f(text = "tamamen farklı bir cevap", tools = listOf("file_read")),
            previous = listOf("birinci cevap", "ikinci cevap"),
        )
        assertEquals(AgentWatchdog.Verdict.OK, v)
    }

    @Test
    fun `evidence detection looks for numbers files commands`() {
        assertTrue(AgentWatchdog.hasEvidence("12/12 geçti"))
        assertTrue(AgentWatchdog.hasEvidence("src/app/X.kt"))
        assertTrue(AgentWatchdog.hasEvidence("python3 kapi.py"))
        assertFalse(AgentWatchdog.hasEvidence("iyi görünüyor"))
    }

    @Test
    fun `every verdict carries an advice`() {
        AgentWatchdog.Verdict.entries.forEach {
            assertTrue("tavsiye boş: $it", AgentWatchdog.advice(it).isNotBlank())
        }
    }

    @Test
    fun `scan reports only non ok turns`() {
        val ayni = "aynı metin tekrar tekrar aynı metin"
        val frames = listOf(
            f(turn = 1, tools = listOf("file_read"), text = "a.kt:1 okundu"),
            f(turn = 2, text = ayni),
            f(turn = 3, text = ayni),
            f(turn = 4, text = ayni),
            f(turn = 5, hb = 500_000),
        )
        val v = AgentWatchdog.scan(frames)
        assertTrue("hatalı tur bildirilmeli", v.isNotEmpty())
        assertTrue("donma yakalanmalı", v.any { it.second == AgentWatchdog.Verdict.FROZEN })
    }

    @Test
    fun `similarity is symmetric and bounded`() {
        val a = "bir iki üç dört"
        val b = "bir iki üç dört"
        assertEquals(1.0, AgentWatchdog.benzer(a, b), 0.001)
        assertTrue(AgentWatchdog.benzer(a, "beş altı") <= 0.01)
    }
}
