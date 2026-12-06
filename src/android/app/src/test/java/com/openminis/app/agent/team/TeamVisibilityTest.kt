package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g4/g6/g8/g13 · 2026-12-06] Ekip görünürlüğü — 18 vaka.
 *
 * Kullanıcının tarifi: *"her üyenin ne yaptığı, hata izi, araç çağrıları"* ·
 * *"lider üye eklesin, rol/model seçsin"* · *"canlı konuşma, görev verme, sıraya
 * alma"* · *"yanıtları tek tek inceleme + karşılaştırma"*.
 */
class TeamVisibilityTest {

    // ── g4: üye izi ────────────────────────────────────────────────────────

    @Test
    fun `iz uye bazinda ayrilir ve zaman sirali`() {
        val ev = listOf(
            MemberTrace.Event(300, "Ayşe", MemberTrace.Kind.REPLY, "cevap"),
            MemberTrace.Event(100, "Mehmet", MemberTrace.Kind.TOOL, "rg çağrısı"),
            MemberTrace.Event(200, "Ayşe", MemberTrace.Kind.TOOL, "oku"),
        )
        assertEquals(listOf("oku", "cevap"), MemberTrace.of(ev, "Ayşe").map { it.text })
        assertEquals(1, MemberTrace.of(ev, "Mehmet").size)
    }

    @Test
    fun `iz sirri maskelemez`() {
        val masked = MemberTrace.mask("API_KEY=abcdef123456 çalıştı")
        assertFalse("anahtar sızmaz", masked.contains("abcdef123456"))
        assertTrue(masked.contains("API_KEY="))
        // Uzunluk korunur: kaç karakterin maskelendiği görünür.
        assertTrue(masked.contains("*"))

        val sk = MemberTrace.mask("curl -H 'x: sk-ABCDEFGHIJKLMNOP'")
        assertFalse(sk.contains("ABCDEFGHIJKLMNOP"))
    }

    @Test
    fun `duran uye sebebiyle soylenir`() {
        val ev = listOf(MemberTrace.Event(10, "Zeynep", MemberTrace.Kind.ERROR, "model 410"))
        assertTrue(MemberTrace.stuck(ev, "Zeynep")!!.contains("410"))
        assertNull(MemberTrace.stuck(ev + MemberTrace.Event(20, "Zeynep", MemberTrace.Kind.REPLY, "tamam"), "Zeynep"))
        assertEquals("hiç çalışmadı", MemberTrace.stuck(ev, "Ali"))
    }

    @Test
    fun `iz ozeti sayi verir`() {
        val ev = listOf(
            MemberTrace.Event(1, "A", MemberTrace.Kind.TOOL, "x"),
            MemberTrace.Event(2, "A", MemberTrace.Kind.TOOL, "y"),
            MemberTrace.Event(3, "A", MemberTrace.Kind.ERROR, "z"),
        )
        val s = MemberTrace.summary(ev)
        assertTrue(s.contains("2 araç"))
        assertTrue(s.contains("1 hata"))
    }

    @Test
    fun `cagrilmayan uye sessiz kalmaz`() {
        val text = MemberTrace.section(emptyList(), "Boş")
        assertTrue(text.contains("kayıt yok"))
    }

    // ── g13: yanıt karşılaştırma ───────────────────────────────────────────

    @Test
    fun `benzer iddia eslesir`() {
        assertTrue(ResponseCompare.sameClaim("ekip canlı olmalı", "canlı ekip görünümü olmalı"))
        assertFalse(ResponseCompare.sameClaim("model seçimi", "belge yazımı"))
    }

    @Test
    fun `karsi oy ayri sayilir`() {
        val c = ResponseCompare.compare(
            listOf(
                ResponseCompare.Answer("A", claims = listOf("canlı ekip görünümü olmalı")),
                ResponseCompare.Answer("B", claims = listOf("canlı ekip görünümü olmasın")),
                ResponseCompare.Answer("C", claims = listOf("canlı ekip görünümü olmalı")),
            ),
        )
        val row = c.rows.first()
        assertEquals(listOf("A", "C"), row.supporters)
        assertEquals(listOf("B"), row.opposers)
        assertTrue(row.contested)
        assertTrue(c.verdict().contains("ayrışma"))
    }

    @Test
    fun `sessiz uye katilmayan sayilmaz`() {
        val c = ResponseCompare.compare(
            listOf(
                ResponseCompare.Answer("A", claims = listOf("X yapılmalı")),
                ResponseCompare.Answer("B", text = "", answered = false),
            ),
        )
        assertEquals(listOf("B"), c.silent)
        assertEquals(listOf("B"), c.rows.first().silent)
    }

    @Test
    fun `yalniz kanitli savunulan iddia one cikar`() {
        val c = ResponseCompare.compare(
            listOf(
                ResponseCompare.Answer("A", claims = listOf("derleme 8 dakika sürüyor"), evidenceCount = 2),
                ResponseCompare.Answer("B", claims = listOf("belge güncellensin")),
            ),
        )
        assertEquals(listOf("A"), c.evidenceOnly)
    }

    @Test
    fun `uzun metin kirpilinca soylenir`() {
        val a = ResponseCompare.Answer("A", text = "x".repeat(2000))
        val d = ResponseCompare.detail(a, maxChars = 100)
        assertTrue(d.contains("kırpıldı"))
        assertTrue(d.contains("2000"))
    }

    // ── g6: lider yetkisi ──────────────────────────────────────────────────

    @Test
    fun `lider uye ekleyebilir uye ekleyemez`() {
        assertTrue(TeamLeader.check(TeamLeader.Power.ADD_MEMBER, "lider", isLeader = true).ok)
        val no = TeamLeader.check(TeamLeader.Power.ADD_MEMBER, "critic", isLeader = false)
        assertFalse(no.ok)
        assertTrue(no.why.contains("yalnız lider"))
    }

    @Test
    fun `iz okumak herkese acik`() {
        assertTrue(TeamLeader.check(TeamLeader.Power.READ_TRACE, "critic", isLeader = false).ok)
    }

    @Test
    fun `bute bitince gorev verilmez`() {
        val v = TeamLeader.check(TeamLeader.Power.ASSIGN_TASK, "lider", isLeader = true, budgetUsedFraction = 0.93)
        assertFalse(v.ok)
        assertTrue(v.why.contains("93"))
    }

    @Test
    fun `yasak isler gerekcesiyle kapali`() {
        assertNotNull(TeamLeader.whyForbidden("publish"))
        assertNotNull(TeamLeader.whyForbidden("edit_soul"))
        assertNull(TeamLeader.whyForbidden("rol oluştur"))
    }

    @Test
    fun `uye taslagi dogrulanir`() {
        val ok = TeamLeader.validate(TeamLeader.MemberDraft("Deniz", "Araştırmacı"), listOf("Ayşe"))
        assertTrue(ok.ok)
        assertFalse(TeamLeader.validate(TeamLeader.MemberDraft("ayşe", "X"), listOf("Ayşe")).ok)
        assertFalse(TeamLeader.validate(TeamLeader.MemberDraft("Deniz", ""), emptyList()).ok)
        assertFalse(TeamLeader.validate(TeamLeader.MemberDraft("", "X"), emptyList()).ok)
    }

    @Test
    fun `lider denetim satiri yazilir`() {
        val line = TeamLeader.auditLine(TeamLeader.Power.SET_MODEL, "Ayşe→model-b", TeamLeader.Verdict.yes("seçildi"))
        assertTrue(line.startsWith("[lider]"))
        assertTrue(line.contains("ONAY"))
    }

    // ── g8: ekip sohbeti ───────────────────────────────────────────────────

    @Test
    fun `mesaj kutusu ve cevap eslesir`() {
        var s = TeamChat.post(TeamChat.State(), "kullanıcı", "Ayşe", "durum nedir?", 1_000)
        assertEquals(1, TeamChat.inbox(s, "Ayşe").size)
        s = TeamChat.answer(s, "Ayşe", "3 iş bitti", 2_000)
        assertTrue("cevaplanan mesaj kutudan düşer", TeamChat.inbox(s, "Ayşe").isEmpty())
        assertEquals("kullanıcı", s.messages.last().to)
    }

    @Test
    fun `gorev siraya girer ve bagimlilik onceligi yener`() {
        var s = TeamChat.State().let {
            TeamChat.enqueue(it, "kod", "Ayşe", priority = 0, dependsOn = setOf(2))
        }
        s = TeamChat.enqueue(s, "test", "Mehmet", priority = 1)
        // id 1 bağımlı, id 2 hazır → sıradaki test olmalı.
        assertEquals("test", TeamChat.next(s)!!.task)
        s = TeamChat.complete(s, 2)
        assertEquals("kod", TeamChat.next(s)!!.task)
    }

    @Test
    fun `hata ve cevapsizlik sorun olarak gorunur`() {
        var s = TeamChat.post(TeamChat.State(), "kullanıcı", "Ayşe", "rapor?", 0)
        s = TeamChat.error(s, "Mehmet", "model 410", "provider silinmiş", 1_000)
        val p = TeamChat.problems(s, nowMs = 400_000)
        assertTrue(p.any { it.contains("410") })
        assertTrue(p.any { it.contains("cevapsız") })
    }

    @Test
    fun `sohbet sirri sizdirmaz`() {
        val s = TeamChat.post(TeamChat.State(), "Ayşe", "@lider", "token=ABC123456789 gönderdim", 1)
        assertFalse(TeamChat.render(s).contains("ABC123456789"))
    }
}
