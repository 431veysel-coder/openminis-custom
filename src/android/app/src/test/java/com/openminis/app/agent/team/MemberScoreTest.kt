package com.openminis.app.agent.team

import com.openminis.app.agent.jobs.AgentJob
import com.openminis.app.agent.jobs.AgentJobOrigin
import com.openminis.app.agent.jobs.AgentJobState
import com.openminis.app.agent.jobs.AgentJobTarget
import com.openminis.app.agent.jobs.AgentJobThen
import com.openminis.app.agent.jobs.AgentJobTrigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] **Puan şeması.** Kullanıcının kuralı: her başarılı iş **+1**,
 * her yanlış biten iş **−1**; ve görev, başarıya göre dağıtılır — rastgele değil.
 *
 * Korunan asıl şey: **iptal edilen iş üyeye yazılmaz.** Kullanıcı durdurduysa
 * bu üyenin hatası değildir; −1 yazmak karneyi yanlış yönde şişirir.
 */
class MemberScoreTest {

    private fun job(baslik: String, state: AgentJobState) = AgentJob(
        id = "j-$baslik",
        label = null,
        title = baslik,
        origin = AgentJobOrigin.TOOL,
        trigger = AgentJobTrigger.Immediate,
        target = AgentJobTarget.New,
        prompt = null,
        then = AgentJobThen.None,
        state = state,
    )

    private fun satir(uye: String, gorev: String, st: AgentJobState, model: String? = null) =
        MemberScore.entryFor(job(gorev, st), uye, modelId = model)

    @Test
    fun `done is plus one, failed and timeout are minus one`() {
        assertEquals(1, MemberScore.deltaOf(AgentJobState.DONE))
        assertEquals(-1, MemberScore.deltaOf(AgentJobState.FAILED))
        assertEquals(-1, MemberScore.deltaOf(AgentJobState.TIMEOUT))
    }

    @Test
    fun `cancel is zero because the user stopped it, not the member`() {
        assertEquals(0, MemberScore.deltaOf(AgentJobState.CANCELLED))
    }

    @Test
    fun `running and pending are not results yet`() {
        assertEquals(0, MemberScore.deltaOf(AgentJobState.RUNNING))
        assertEquals(0, MemberScore.deltaOf(AgentJobState.PENDING))
    }

    @Test
    fun `member tally sums wins and losses`() {
        val kayitlar = listOf(
            satir("A", "derleme", AgentJobState.DONE),
            satir("A", "test", AgentJobState.DONE),
            satir("A", "göç", AgentJobState.FAILED),
            satir("B", "rapor", AgentJobState.DONE),
        )
        val t = MemberScore.byMember(kayitlar)
        val a = t.first { it.name == "A" }
        assertEquals(1, a.score)          // +1 +1 -1
        assertEquals(2, a.wins)
        assertEquals(1, a.losses)
        assertEquals(0, t.first { it.name == "B" }.losses)
    }

    @Test
    fun `ratio is null when nothing was decided, never zero`() {
        val t = MemberScore.byMember(listOf(satir("A", "x", AgentJobState.CANCELLED)))
        assertNull("iptal edilen iş oranı sıfır yapmamalı", t.single().ratio)
        assertEquals(0, t.single().score)
    }

    @Test
    fun `model tally separates models`() {
        val kayitlar = listOf(
            satir("A", "x", AgentJobState.DONE, model = "m1"),
            satir("B", "y", AgentJobState.FAILED, model = "m2"),
        )
        val t = MemberScore.byModel(kayitlar)
        assertEquals("m1", t.first().name)   // puan büyük önce
        assertEquals(1, t.first().score)
    }

    @Test
    fun `assignment prefers a member with a good record on the same topic`() {
        val kayitlar = listOf(
            satir("Uzman", "veritabanı göçü", AgentJobState.DONE),
            satir("Uzman", "veritabanı göçü 2", AgentJobState.DONE),
            satir("Acemi", "veritabanı göçü", AgentJobState.FAILED),
        )
        val secim = MemberScore.choose(kayitlar, listOf("Uzman", "Acemi"), setOf("göç"))
        assertEquals("Uzman", secim)
    }

    @Test
    fun `assignment falls back to overall score when no topic matches`() {
        val kayitlar = listOf(
            satir("İyi", "a", AgentJobState.DONE),
            satir("Kötü", "b", AgentJobState.FAILED),
        )
        assertEquals("İyi", MemberScore.choose(kayitlar, listOf("İyi", "Kötü"), setOf("konu-yok")))
    }

    @Test
    fun `assignment prefers the untested member on a tie so it is not starved`() {
        // İkisinin de puanı 0; hiç iş yapmamış olan öne geçer (keşif).
        val kayitlar = listOf(satir("Denenmiş", "a", AgentJobState.CANCELLED))
        assertEquals("Yeni", MemberScore.choose(kayitlar, listOf("Denenmiş", "Yeni")))
    }

    @Test
    fun `no eligible member means no assignment`() {
        assertNull(MemberScore.choose(emptyList(), emptyList()))
    }

    @Test
    fun `summary never prints a percentage without data`() {
        val t = MemberScore.Tally("A", 0, 0, 0, 3)
        assertTrue(MemberScore.summary(t).contains("ölçülmedi"))
    }

    @Test
    fun `entry carries the task title so where it succeeded is answerable`() {
        val e = MemberScore.entryFor(job("şema göçü", AgentJobState.DONE), "A", modelId = "m")
        assertNotNull(e.member)
        assertEquals("şema göçü", e.task)
        assertEquals(1, e.delta)
    }
}
