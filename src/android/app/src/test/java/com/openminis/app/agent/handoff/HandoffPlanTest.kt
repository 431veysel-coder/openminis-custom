package com.openminis.app.agent.handoff

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F9 · 2026-12-01] Devir kararı ve belgesi.
 *
 * Bu sınıf kullanıcının "bağlam dolunca sıkıştırma yerine temiz sayfa" isteğinin
 * çekirdeği. Testler üç şeyi korur: eşik yanlış hesaplanmasın, numara
 * çakışmasın, belge beş bölümden şaşmasın.
 */
class HandoffPlanTest {

    private fun girdi(
        mesajlar: List<String> = listOf("bağlam devrini kur"),
        araclar: List<Pair<String, Int>> = listOf("shell_execute" to 12, "file_read" to 3),
        dosyalar: List<String> = listOf("/var/minis/shared/araclar/devret.py"),
        acikUclar: List<String> = listOf("çip UI eklenmedi"),
    ) = HandoffPlan.Input(
        sessionTitle = "Bağlam devri",
        model = "gpt-x",
        usedTokens = 140_000,
        windowTokens = 200_000,
        turns = 42,
        lastUserMessages = mesajlar,
        tools = araclar,
        filesTouched = dosyalar,
        openEnds = acikUclar,
    )

    @Test
    fun `yuzde yetmis esikte onerir`() {
        assertTrue(HandoffPlan.shouldSuggest(140_000, 200_000, false))
        assertFalse("eşiğin altı", HandoffPlan.shouldSuggest(139_000, 200_000, false))
        assertTrue("tam eşik", HandoffPlan.shouldSuggest(140_000, 200_000, false))
    }

    @Test
    fun `ayni nesilde ikinci kez sormaz`() {
        assertFalse(HandoffPlan.shouldSuggest(190_000, 200_000, true))
    }

    @Test
    fun `pencere bilinmiyorsa onermez`() {
        // windowTokens = 0 → oran tanımsız. Uydurma yüzde göstermek, olmayan
        // bir ölçümü raporlamak olurdu.
        assertFalse(HandoffPlan.shouldSuggest(1_000, 0, false))
        assertFalse(HandoffPlan.shouldSuggest(0, 200_000, false))
    }

    @Test
    fun `numara bos listede birdir`() {
        assertEquals(1, HandoffPlan.nextNumber(emptyList()))
    }

    @Test
    fun `numara en buyukten devam eder ve bozuk adi yok sayar`() {
        assertEquals(4, HandoffPlan.nextNumber(listOf("g01-baglam", "g03-baglam")))
        assertEquals(2, HandoffPlan.nextNumber(listOf("g01-baglam", "notlar", "true")))
        // 'g9x' gibi adlar numara saymaz
        assertEquals(1, HandoffPlan.nextNumber(listOf("g9x-baglam")))
    }

    @Test
    fun `klasor adi iki haneli ve ascii`() {
        assertEquals("g01-baglam", HandoffPlan.dirName(1))
        assertEquals("g12-baglam", HandoffPlan.dirName(12))
    }

    @Test
    fun `belge bes bolumu tasir`() {
        val metin = HandoffPlan.render(girdi(), 2, 1_700_000_000_000L, "2026-12-01")
        listOf("## Amaç", "## Kararlar ve gerekçe", "## Açık uçlar",
               "## Ölçümler", "## Yanlış varsayımlar").forEach {
            assertTrue("eksik bölüm: $it", metin.contains(it))
        }
        assertTrue("başlık numarası", metin.startsWith("# Bağlam 02"))
        assertTrue("değişmezlik notu", metin.contains("Bu dosya değişmez"))
    }

    @Test
    fun `olcum yuzdesi hesaplanir, sifir pencereye bolunmez`() {
        val metin = HandoffPlan.render(girdi(), 1, 0L, "2026-12-01")
        assertTrue("%70", metin.contains("(%70)"))
        val sifir = HandoffPlan.Input(
            sessionTitle = "", model = "", usedTokens = 10, windowTokens = 0,
            turns = 1, lastUserMessages = emptyList(), tools = emptyList(),
            filesTouched = emptyList(), openEnds = emptyList(),
        )
        assertTrue("sıfıra bölme yok", HandoffPlan.render(sifir, 1, 0L, "x").contains("(%0)"))
    }

    @Test
    fun `yollar aynen yazilir`() {
        val yol = "/var/minis/shared/bolumler/kripto/g01-baglam/OZET.md"
        val metin = HandoffPlan.render(girdi(dosyalar = listOf(yol)), 1, 0L, "2026-12-01")
        assertTrue(metin.contains("`$yol`"))
    }

    @Test
    fun `acik uc yoksa uydurmaz`() {
        val metin = HandoffPlan.render(girdi(acikUclar = emptyList()), 1, 0L, "2026-12-01")
        assertTrue(metin.contains("kayıtlı açık uç yok"))
    }

    @Test
    fun `uzun mesaj kirpilir ama ilk istek korunur`() {
        val uzun = "a".repeat(1200)
        val metin = HandoffPlan.render(girdi(mesajlar = listOf(uzun)), 1, 0L, "2026-12-01")
        // ilk 400 karakter taşınır, tamamı taşınmaz (devir dosyası özet olmasın)
        assertTrue("ilk 400 karakter kalır", metin.contains("a".repeat(400)))
        assertFalse("401 karakterlik dizi yok", metin.contains("a".repeat(401)))
    }
}
