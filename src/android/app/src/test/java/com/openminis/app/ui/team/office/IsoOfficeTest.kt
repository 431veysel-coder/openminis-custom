package com.openminis.app.ui.team.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [İzometrik ofis · 2026-12-04] Projeksiyonun **tersinir** olduğunun kanıtı.
 *
 * Neden bu test var: ekranda yanlış masa açılması, "çalışıyor gibi görünen"
 * en sinsi kusur türü — kullanıcı Ada'ya dokunur, Bor açılır, kimse hata
 * görmez. Dokunma, pikselden üyeye giden bir fonksiyondur; tersinirliği
 * test edilebilir olduğu sürece kanıtlanabilir.
 */
class IsoOfficeTest {

    private val names = listOf("Ada", "Bor", "Cem", "Deniz", "Ece", "Fatih")

    @Test
    fun `her masaya dokunus kendi uyesini acar`() {
        val seats = IsoOffice.seats(names, columns = 3)
        val halfW = 100f
        for (s in seats) {
            val c = IsoOffice.project(s.col, s.row, halfW)
            val hit = IsoOffice.hit(c.x, c.y, seats, halfW)
            assertEquals("merkeze dokunuş ${s.member} açmalı", s.member, hit?.member)
        }
    }

    @Test
    fun `izgara disina dokunus kimseyi acmaz`() {
        val seats = IsoOffice.seats(names, columns = 3)
        val halfW = 100f
        // Masaların çok dışında bir nokta.
        assertNull(IsoOffice.hit(5_000f, 5_000f, seats, halfW))
        assertNull(IsoOffice.hit(-5_000f, -5_000f, seats, halfW))
    }

    @Test
    fun `bos ofise dokunus bos doner`() {
        assertNull(IsoOffice.hit(0f, 0f, emptyList(), 100f))
    }

    @Test
    fun `sifir genislikte bolme yapilmaz`() {
        val seats = IsoOffice.seats(names, columns = 3)
        assertNull(IsoOffice.hit(0f, 0f, seats, 0f))
    }

    @Test
    fun `cizim sirasi arkadan one gider`() {
        val seats = IsoOffice.seats(names, columns = 3)
        val order = IsoOffice.drawOrder(seats)
        // Derinlik anahtarı monoton: ekranda daha aşağıdaki masa daha sonra çizilir.
        val depths = order.map { it.col + it.row }
        assertEquals(depths.sorted(), depths)
        assertEquals(seats.size, order.size)
    }

    @Test
    fun `ayni uye listesi ayni masalari verir`() {
        val a = IsoOffice.seats(names, columns = 3)
        val b = IsoOffice.seats(names, columns = 3)
        assertEquals(a, b)
        // İlk üye sol üstte, sütun sınırında alt satıra geçilir.
        assertEquals(0 to 0, a[0].col to a[0].row)
        assertEquals(2 to 0, a[2].col to a[2].row)
        assertEquals(0 to 1, a[3].col to a[3].row)
    }

    @Test
    fun `sifir sutun bir sutuna cevrilir`() {
        val seats = IsoOffice.seats(names, columns = 0)
        assertTrue("sütun en az 1 olmalı", seats.all { it.col == 0 })
    }

    @Test
    fun `sinirlar tum masalari kapsar`() {
        val seats = IsoOffice.seats(names, columns = 3)
        val halfW = 100f
        val b = IsoOffice.bounds(seats, halfW)
        assertNotNull(b)
        b!!
        for (s in seats) {
            val c = IsoOffice.project(s.col, s.row, halfW)
            assertTrue("${s.member} solda kalmamalı", c.x >= b.minX)
            assertTrue("${s.member} sağda taşmamalı", c.x <= b.maxX)
            assertTrue("${s.member} üstte kalmamalı", c.y >= b.minY)
            assertTrue("${s.member} altta taşmamalı", c.y <= b.maxY)
        }
    }

    @Test
    fun `eskenar dortgen dort kose verir`() {
        val corners = IsoOffice.tileCorners(IsoOffice.Pt(0f, 0f), halfW = 100f)
        assertEquals(4, corners.size)
        assertEquals(IsoOffice.Pt(0f, -50f), corners[0]) // üst
        assertEquals(IsoOffice.Pt(100f, 0f), corners[1]) // sağ
        assertEquals(IsoOffice.Pt(0f, 50f), corners[2]) // alt
        assertEquals(IsoOffice.Pt(-100f, 0f), corners[3]) // sol
    }
}
