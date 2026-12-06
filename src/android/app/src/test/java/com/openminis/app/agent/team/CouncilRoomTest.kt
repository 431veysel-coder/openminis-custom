package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [g77 · 2026-12-06] Konsey odası — 12 vaka.
 *
 * Sözler: adsız mesaj yok · bilinmeyen üyeye yazmak hata · bir üyeye yazılan
 * mesaj **başkasının** istemine girmez · oda sınırlı ve kayıp **sayılır**.
 */
class CouncilRoomTest {

    private fun room(vararg names: String) = CouncilRoom(listOf(*names))

    @Test
    fun `kullanici herkese yazar`() {
        val r = room("Ayşe", "Mehmet")
        assertNull(r.userSays("kısa yazın"))
        assertEquals(1, r.messages().size)
        assertTrue(r.messages().first().fromUser)
    }

    @Test
    fun `bos mesaj reddedilir`() {
        assertTrue(room("Ayşe").userSays("   ") is CouncilRoom.Refusal.Blank)
    }

    @Test
    fun `olmayan uyeye yazmak hata ve adlar sayilir`() {
        val r = room("Ayşe")
        val e = r.userSays("selam", to = "Zeynep") as CouncilRoom.Refusal.UnknownMember
        assertTrue(e.message().contains("Ayşe"))
        assertTrue(r.messages().isEmpty())
    }

    @Test
    fun `uyeyi hedefleyen mesaj yalniz ona gider`() {
        val r = room("Ayşe", "Mehmet")
        r.userSays("Ayşe kaynak ver", to = "Ayşe")
        assertEquals(1, r.pendingFor("Ayşe").size)
        assertEquals(0, r.pendingFor("Mehmet").size)
    }

    @Test
    fun `herkese yazilan her uyeye gider`() {
        val r = room("Ayşe", "Mehmet")
        r.userSays("daha kısa")
        assertEquals(1, r.pendingFor("Ayşe").size)
        assertEquals(1, r.pendingFor("Mehmet").size)
    }

    @Test
    fun `cevap verenin bekleyeni temizlenir`() {
        val r = room("Ayşe", "Mehmet")
        r.userSays("daha kısa")
        r.memberSays("Ayşe", "tamam")
        assertEquals(0, r.pendingFor("Ayşe").size)
        assertEquals(1, r.pendingFor("Mehmet").size)
    }

    @Test
    fun `bekleyen sayilari dogru`() {
        val r = room("Ayşe", "Mehmet")
        r.userSays("bir")
        r.userSays("iki")
        assertEquals(mapOf("Ayşe" to 2, "Mehmet" to 2), r.pendingCounts())
        r.memberSays("Mehmet", "cevap")
        assertEquals(0, r.pendingCounts()["Mehmet"])
        assertEquals(2, r.pendingCounts()["Ayşe"])
    }

    @Test
    fun `adsiz uye mesaji yok`() {
        val r = room("Ayşe")
        assertTrue(r.memberSays("Zeynep", "ben de varım") is CouncilRoom.Refusal.UnknownMember)
        assertTrue(r.messages().isEmpty())
    }

    @Test
    fun `buyuk kucuk harf esit`() {
        val r = room("Ayşe")
        assertNull(r.memberSays("ayşe", "tamam"))
        assertEquals("Ayşe", r.lastAnswerOf("AYŞE")?.author)
    }

    @Test
    fun `kapasite asilinca eski duser ve sayilir`() {
        val r = CouncilRoom(listOf("Ayşe"), capacity = 3)
        repeat(5) { r.systemSays("olay $it") }
        assertEquals(3, r.messages().size)
        assertEquals(2, r.droppedCount())
        assertTrue(r.transcript().first().contains("2 eski mesaj düştü"))
    }

    @Test
    fun `susan uyeler bulunur`() {
        val r = room("Ayşe", "Mehmet", "Zeynep")
        r.memberSays("Ayşe", "konuştum")
        assertEquals(listOf("Mehmet", "Zeynep"), r.silentMembers())
        assertEquals(1, r.speakCounts()["Ayşe"])
    }

    @Test
    fun `istem blogu yalniz o uyenin mesajlarini tasir`() {
        val r = room("Ayşe", "Mehmet")
        r.userSays("Ayşe sen kaynak ver", to = "Ayşe")
        r.userSays("herkes kısa yazsın")
        val ayse = r.promptBlock("Ayşe")
        val mehmet = r.promptBlock("Mehmet")
        assertTrue(ayse.contains("kaynak ver"))
        assertTrue(ayse.contains("kısa yazsın"))
        assertTrue(mehmet.contains("kısa yazsın"))
        assertTrue("Ayşe'ye özel talimat Mehmet'e girmemeli", !mehmet.contains("kaynak ver"))
        // Mesaj yoksa blok boş: istem şişmez.
        assertEquals("", r.promptBlock("Ayşe", limit = 0))
    }
}
