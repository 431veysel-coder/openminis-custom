package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Plan adı eşleştirme — ekibin NO_PLAN ile ölmesini engeller.**
 *
 * ## Ölçülen arıza
 *
 * Kullanıcı "ekiplere görev ver" dedi; ekip `NO_PLAN` ile **hiç başlamadı**.
 * Model JSON'u doğru üretiyordu (üç modelle test edildi) ama `assignee`ya
 * **rol** yazıyordu (`engineer`, `researcher`) — üye **adı** değil. Eski parser
 * yalnız ada bakıyordu; hiçbir satır eşleşmeyince plan boş kaldı.
 *
 * ## Korunan sözleşmeler
 * 1. Rol yazmak **geçerli** bir cevaptır (model doğru davranıyordu).
 * 2. Tek harf (`A`, `B`) ad eşleşmesi sayılmaz — yanlış atama uydurmadır.
 * 3. Eşleşme yoksa `null`; "sıradaki üyeye" atama **yok**.
 */
class PlanAssigneeTest {

    private val ekip = listOf(
        PlanAssignee.Candidate("Teknoloji Sorumlusu", "engineer"),
        PlanAssignee.Candidate("Yazılım Mimarı", "engineer"),
        PlanAssignee.Candidate("Hata Ayıklayıcı", "debugger"),
        PlanAssignee.Candidate("Kod Editörü", "editor"),
    )

    @Test
    fun `an exact name matches`() {
        val m = PlanAssignee.resolve("Teknoloji Sorumlusu", ekip)
        assertNotNull(m)
        assertEquals("Teknoloji Sorumlusu", m!!.name)
        assertEquals("tam-ad", m.how)
    }

    @Test
    fun `a role key matches because that is what the model actually writes`() {
        // Bu satır olmadan ekip NO_PLAN ile ölüyordu.
        val m = PlanAssignee.resolve("engineer", ekip)
        assertNotNull(m)
        assertEquals("Teknoloji Sorumlusu", m!!.name)
        assertEquals("rol", m.how)
    }

    @Test
    fun `a shortened name matches`() {
        val m = PlanAssignee.resolve("Teknoloji", ekip)
        assertEquals("Teknoloji Sorumlusu", m!!.name)
    }

    @Test
    fun `a single letter never matches by containment`() {
        // Ölçüldü: "A", "Yazılım Mimarı" içinde `a` geçtiği için eşleşiyordu.
        assertNull(PlanAssignee.resolve("A", ekip))
        assertNull(PlanAssignee.resolve("B", ekip))
        assertNull(PlanAssignee.resolve("e", ekip))
    }

    @Test
    fun `an unknown assignee yields nothing instead of a random member`() {
        // Kullanıcının kuralı: rastgele görev vermek yok.
        assertNull(PlanAssignee.resolve("researcher", ekip))
        assertNull(PlanAssignee.resolve("", ekip))
    }

    @Test
    fun `a single member team always resolves`() {
        val tek = listOf(PlanAssignee.Candidate("Yalnız Üye", "analyst"))
        assertEquals("Yalnız Üye", PlanAssignee.resolve("kim olursa", tek)!!.name)
    }

    @Test
    fun `unmatched lists exactly the ones that failed`() {
        val kalan = PlanAssignee.unmatched(
            listOf("Teknoloji Sorumlusu", "engineer", "A", "researcher"), ekip,
        )
        assertEquals(listOf("A", "researcher"), kalan)
    }

    @Test
    fun `fallback only for a single member team`() {
        assertNotNull(PlanAssignee.fallbackSingle(listOf(PlanAssignee.Candidate("Tek", "analyst"))))
        assertNull(PlanAssignee.fallbackSingle(ekip))
    }

    @Test
    fun `matching is case insensitive throughout`() {
        assertEquals("Teknoloji Sorumlusu", PlanAssignee.resolve("ENGINEER", ekip)!!.name)
        assertEquals("Teknoloji Sorumlusu", PlanAssignee.resolve("teknoloji sorumlusu", ekip)!!.name)
    }

    @Test
    fun `an empty member list never resolves and never throws`() {
        assertNull(PlanAssignee.resolve("engineer", emptyList()))
        assertTrue(PlanAssignee.unmatched(listOf("x"), emptyList()).contains("x"))
    }
}
