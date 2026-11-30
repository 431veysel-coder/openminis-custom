package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F3 · 2026-11-30] Zaman çizgisinin disk biçimi.
 *
 * ## Neden test
 *
 * Bu kodek bozulursa hata **sessizdir**: kayıt sekmesi boş çizilir, kimse fark
 * etmez — `ClaimMatrixCodecTest`'teki gerekçenin aynısı. Ayrıca iki kural burada
 * çivileniyor:
 *
 *  1. **Kırpma sayılır.** Tavan aşılırsa düşen satır sayısı `dropped`'a eklenir;
 *     sıfırlanırsa yeniden açılışta kayıt "tam" görünür (İ3 ihlali).
 *  2. **Bozuk dosya istisna fırlatmaz.** `null` döner, çağıran `.bad` adına taşır.
 */
class CouncilTimelineCodecTest {

    private fun state(vararg pairs: Pair<Long, String>) = CouncilTimeline.State(
        lines = pairs.map { (t, who) ->
            CouncilTimeline.Line(atMs = t, who = who, kind = "position", detail = "iddia $who")
        },
    )

    @Test
    fun gidis_donus_ayni_satirlar() {
        val s = state(100L to "Ayşe", 200L to "Mehmet", 300L to "")
        val back = CouncilTimelineCodec.decode(CouncilTimelineCodec.encode(s))
        assertEquals(3, back?.lines?.size)
        assertEquals(listOf("Ayşe", "Mehmet", ""), back?.lines?.map { it.who })
        assertEquals(listOf(100L, 200L, 300L), back?.lines?.map { it.atMs })
        assertEquals(listOf("position", "position", "position"), back?.lines?.map { it.kind })
    }

    @Test
    fun kirpma_sayisi_dosyada_yasar() {
        val s = CouncilTimeline.State(lines = state(100L to "A").lines, dropped = 7)
        val back = CouncilTimelineCodec.decode(CouncilTimelineCodec.encode(s))
        assertEquals(7, back?.dropped)
        assertTrue(back?.truncated == true)
    }

    @Test
    fun bozuk_metin_istisna_firlatmaz() {
        assertNull(CouncilTimelineCodec.decode("{ değil json"))
        assertNull(CouncilTimelineCodec.decode(""))
        assertNull(CouncilTimelineCodec.decode("""{"lines":[]}"""))          // sürüm yok
        assertNull(CouncilTimelineCodec.decode("""{"version":99,"lines":[]}"""))
    }

    @Test
    fun damgasiz_satir_kaydi_bozar_cunku_saati_uydurulamaz() {
        // Bellekteki `append` damgasız olayı yazmıyor. Diskte de yazılmamalı:
        // yanlış saat, eksik satırdan kötüdür.
        val bad = """{"version":1,"dropped":0,"lines":[[0,"A","position","x"]]}"""
        assertNull(CouncilTimelineCodec.decode(bad))
    }

    @Test
    fun uzun_detay_kirpilir_ve_kirpildigi_gorunur() {
        val s = CouncilTimeline.State(
            lines = listOf(
                CouncilTimeline.Line(
                    atMs = 5L, who = "A", kind = "position",
                    detail = "x".repeat(CouncilTimelineCodec.DETAIL_LIMIT * 3),
                ),
            ),
        )
        val back = CouncilTimelineCodec.decode(CouncilTimelineCodec.encode(s))
        val detail = back!!.lines.single().detail
        assertEquals(CouncilTimelineCodec.DETAIL_LIMIT, detail.length)
        assertTrue("kırpma görünür olmalı", detail.endsWith("…"))
    }

    @Test
    fun tavan_asilirsa_en_yeni_satirlar_kalir_ve_dropped_artar() {
        // 64 KB'ı aşacak kadar satır: her biri 80 karakter detay + JSON kabuğu.
        val many = (1..900).map { i ->
            CouncilTimeline.Line(
                atMs = i.toLong(),
                who = "üye-$i",
                kind = "position",
                detail = "d".repeat(CouncilTimelineCodec.DETAIL_LIMIT),
            )
        }
        val s = CouncilTimeline.State(lines = many, dropped = 0)
        val text = CouncilTimelineCodec.encode(s)
        assertTrue(
            "boyut tavanı aşıldı: ${text.toByteArray(Charsets.UTF_8).size}",
            text.toByteArray(Charsets.UTF_8).size <= CouncilTimelineCodec.MAX_BYTES,
        )
        val back = CouncilTimelineCodec.decode(text)!!
        assertTrue("en yeni satır korunmalı", back.lines.last().who == "üye-900")
        assertTrue("düşen satır sayılmalı", back.dropped > 0)
        assertEquals(
            "korunan + düşen = girdi",
            900,
            back.lines.size + back.dropped,
        )
    }

    @Test
    fun bos_kayit_bos_state_doner() {
        val back = CouncilTimelineCodec.decode(CouncilTimelineCodec.encode(CouncilTimeline.State()))
        assertEquals(0, back?.lines?.size)
        assertEquals(0, back?.dropped)
    }
}
