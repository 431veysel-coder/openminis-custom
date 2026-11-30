package com.openminis.app.ui.team.office

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * F8 · 2026-11-30 — Ofis ölçeği: **24 kutu tek ekranda taşmaz**.
 *
 * Kural: ızgara sabit sayıda satır gösterir, kalanı **katlanır grup** olarak
 * sayılır. Katlanmış üyeyi gizlemek (hiç göstermemek) yasak: kullanıcı 24
 * üyenin nerede olduğunu bilmeli. Bu yüzden her katlama dilimi
 * `13–24 üye (12)` gibi **sayıyla** etiketlenir.
 */
class OfficeGridScaleTest {

    @Test
    fun `24 uye iki sutunda katlanir - ilk sayfa dolu`() {
        val folds = OfficeGrid.folds(memberCount = 24, columns = 2, maxRows = 4)
        assertEquals(3, folds.size)
        assertEquals(OfficeGrid.Fold(start = 0, count = 8), folds[0])
        assertEquals(OfficeGrid.Fold(start = 8, count = 8), folds[1])
        assertEquals(OfficeGrid.Fold(start = 16, count = 8), folds[2])
    }

    @Test
    fun `katlanan dilimler uye sayisini kaybetmez`() {
        for (n in 1..24) {
            val total = OfficeGrid.folds(n, columns = 2, maxRows = 4).sumOf { it.count }
            assertEquals("n=$n", n, total)
        }
    }

    @Test
    fun `sigiyorsa tek dilim`() {
        val folds = OfficeGrid.folds(memberCount = 6, columns = 2, maxRows = 4)
        assertEquals(1, folds.size)
        assertEquals(6, folds[0].count)
    }

    @Test
    fun `katlama etiketi 1 tabanli ve kapsayici`() {
        val fold = OfficeGrid.Fold(start = 12, count = 12)
        val label = OfficeGrid.foldLabel(fold)
        assertTrue(label.startsWith("13–24"))
        assertTrue(label.contains("12"))
    }

    @Test
    fun `bos kadro bos liste`() {
        assertTrue(OfficeGrid.folds(0, columns = 2).isEmpty())
    }

    @Test
    fun `iki sutun 24 uyede de korunur`() {
        assertEquals(2, OfficeGrid.columns(availableDp = 360, memberCount = 24))
        // Kutu genişliği asgari sınırın altına düşmez.
        val w = OfficeGrid.columnWidthDp(availableDp = 360, columns = 2)
        assertTrue(w >= 150)
    }

    @Test
    fun `suru basligi biten ve suren iscileri birlikte soyler`() {
        val line = OfficeGrid.swarmHeader(leader = "Lider A", workers = 4, done = 3, failed = 1)
        assertEquals("Lider A · 4 işçi · 3 bitti · 1 hata", line)
    }

    @Test
    fun `sifir hata yazilmaz ama hata gizlenmez`() {
        assertEquals(
            "Lider B · 4 işçi · 4 bitti",
            OfficeGrid.swarmHeader("Lider B", workers = 4, done = 4, failed = 0),
        )
        // Bir tek hata varsa satır onu MUTLAKA söyler.
        assertTrue(
            OfficeGrid.swarmHeader("Lider C", workers = 4, done = 0, failed = 1).contains("1 hata"),
        )
    }

    @Test
    fun `suren isci sayisi negatife dusmez`() {
        val line = OfficeGrid.swarmHeader("Lider D", workers = 2, done = 2, failed = 2)
        assertTrue(!line.contains("sürüyor"))
    }
}
