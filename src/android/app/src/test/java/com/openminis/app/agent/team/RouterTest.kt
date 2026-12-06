package com.openminis.app.agent.team

import com.openminis.app.agent.plan.PlanNode
import com.openminis.app.agent.plan.PlanState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g85 · 2026-12-06] Yönlendirme + WorkerSpec — 14 vaka.
 *
 * Kullanıcının sorusu: *"her şeyi sen tek başına üstleniyorsun… görevin
 * ihtiyacı neyse ona göre ekip üyesine/alt ajana vermek."* Kilitlenen sözler:
 * yıkıcı iş devredilmez · S iş brifing maliyeti yüzünden bende · L iş alt ajanda
 * · bütçe tek yerden · brifing eksiksiz (alt ajan sohbeti görmez).
 */
class RouterTest {

    private fun node(
        id: String = "g1",
        title: String,
        children: Int = 0,
        state: PlanState = PlanState.PENDING,
    ) = PlanNode(
        id = id,
        title = title,
        state = state,
        children = (1..children).map {
            PlanNode(id = "$id-$it", title = "alt $it", state = PlanState.PENDING)
        },
    )

    private fun profile(title: String, children: Int = 0, state: PlanState = PlanState.PENDING) =
        TaskProfile.of(node(title = title, children = children, state = state))

    @Test
    fun `yikici is devredilmez`() {
        val d = Router.decide(profile("eski dalı sil ve yayınla"), members = listOf("a", "b"))
        assertEquals(Router.Who.ME, d.who)
        assertTrue(d.why.contains("onay"))
    }

    @Test
    fun `hazir betik varsa modele gitmez`() {
        val d = Router.decide(profile("CI logunu tara"), scriptAvailable = true)
        assertEquals(Router.Who.SCRIPT, d.who)
    }

    @Test
    fun `kucuk is bende kalir`() {
        // Dikkat: 'düzelt' sözcüğü M boyut işareti; S için nötr başlık.
        val d = Router.decide(profile("oku"))
        assertEquals(Router.Who.ME, d.who)
        assertEquals(0, d.budgetMinutes)
        assertTrue(d.why.contains("S boyut"))
    }

    @Test
    fun `orta is bende kalir`() {
        val d = Router.decide(profile("ekle ve yaz"))
        assertEquals(Router.Who.ME, d.who)
    }

    @Test
    fun `buyuk arastirma alt ajana gider ve butce alir`() {
        val d = Router.decide(profile("tüm depoyu incele ve denetim raporu çıkar", children = 5))
        assertEquals(Router.Who.SUBAGENT, d.who)
        assertEquals(20, d.budgetMinutes)
        assertTrue(d.why.contains("bağlam"))
    }

    @Test
    fun `buyuk ama arastirma degilse de alt ajan`() {
        val d = Router.decide(profile("böl ve ayır: motor", children = 5))
        assertEquals(Router.Who.SUBAGENT, d.who)
    }

    @Test
    fun `iki uye varsa arastirma ekibe gidebilir`() {
        val d = Router.decide(profile("kaynaklardan karşılaştır ve incele"), members = listOf("Ayşe", "Mehmet"))
        // Kural tablosu: "farklı görüş gerekiyor" + 2 üye -> EKİP ÜYESİ.
        // Alt ajan dalı yalnız S OLMAYAN araştırmada devreye girer; bu iş S.
        assertEquals(Router.Who.MEMBER, d.who)
        assertEquals("Ayşe", d.member)
        // Araştırma + alt görev = L/M -> alt ajan (bağlam koruması önce gelir);
        // ekip ancak arastirma işareti olup alt ajan dalına düşmediğinde seçilir.
        val big = Router.decide(
            profile("araştır: rakip analizi", children = 1),
            members = listOf("Ayşe", "Mehmet"),
        )
        assertEquals(Router.Who.SUBAGENT, big.who)
        assertTrue(Router.Who.MEMBER != big.who)
    }

    @Test
    fun `butce boyuta gore olcekli`() {
        assertEquals(6, Router.budgetFor(profile("a"))) // S
        assertEquals(12, Router.budgetFor(profile("ekle"))) // M
        assertEquals(20, Router.budgetFor(profile("böl ve ayır", children = 5))) // L
    }

    @Test
    fun `cizelge risk sirasina dizilir`() {
        val list = listOf(
            profile("yayınla"),          // IRREVERSIBLE
            profile("ekle ve yaz"),      // WRITE M
            profile("oku"),              // WRITE S
        )
        val s = Router.schedule(list)
        assertEquals(3, s.steps.size)
        // Son adım yıkıcı olmalı.
        assertTrue(s.steps.last().first.risk == TaskProfile.Risk.IRREVERSIBLE)
        // Özet tek satır ve sayı taşır.
        assertTrue(s.summary().contains("3 iş"))
    }

    @Test
    fun `bos cizelge`() {
        assertEquals("çizelge boş", Router.schedule(emptyList()).summary())
    }

    @Test
    fun `worker spec sarmalama orani tek yerden`() {
        // 20 dk: %15 pay -> 17. dk'da sarmalama; ek süre %20 = 4 dk.
        assertEquals(1_020_000L, WorkerSpec.wrapUpAt(20))
        assertEquals(240_000L, WorkerSpec.grace(20))
        assertEquals(1_440_000L, WorkerSpec(name = "a", budgetMinutes = 20).hardStopMs)
    }

    @Test
    fun `kucuk butcede taban korunur`() {
        // 2 dk = 120 sn; sarmalama 102 sn ama taban 90 sn -> 90'ı aşmamalı.
        val w = WorkerSpec.wrapUpAt(2)
        assertTrue("en az 90 sn", w >= 90_000L)
        assertTrue("bütçeyi yemez", w <= 120_000L)
    }

    @Test
    fun `brifing alt ajanin gormedigi her seyi tasir`() {
        val spec = WorkerSpec(
            name = "Ayşe", role = "Denetçi", rules = listOf("kanıt ver"),
            evidence = EvidenceRule.FileLine, format = ReplyFormat.Lines,
            budgetMinutes = 12, writableRoots = listOf("/var/minis/workspace"),
        )
        val brief = spec.brief(goal = "g40'ı denetle", context = "depo: /var/minis/shared/mxrepo")
        assertTrue(brief.contains("GÖREV: g40'ı denetle"))
        assertTrue(brief.contains("ROL: Denetçi"))
        assertTrue(brief.contains("depo: /var/minis/shared/mxrepo"))
        assertTrue(brief.contains("kanıt ver"))
        assertTrue(brief.contains("dosya:satır"))
        assertTrue(brief.contains("/var/minis/workspace"))
        assertTrue(brief.contains("SÜRE: 12 dk"))
        assertTrue(brief.contains("açıkta yap"))
    }

    @Test
    fun `uye worker spec'e cevrilir ve bilinmeyen metin guvenli`() {
        val m = com.openminis.app.data.team.TeamMember(
            name = "Mehmet", role = "Araştırmacı", modelId = "model-b",
            rules = listOf("kaynak ver"), evidence = "source", replyFormat = "json",
        )
        val w = WorkerSpec.of(m, budgetMinutes = 12)
        assertEquals(EvidenceRule.Source, w.evidence)
        assertEquals(ReplyFormat.Json, w.format)
        assertEquals("model-b", w.modelId)
        // Bilinmeyen metin patlamaz, güvenli varsayılana düşer.
        assertEquals(EvidenceRule.None, MemberHealth.parseEvidence("saçma"))
        assertEquals(ReplyFormat.Free, MemberHealth.parseFormat(""))
    }
}
