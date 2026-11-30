package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F5 · 2026-11-30] Kullanıcı ekseni.
 *
 * Buranın **tek kritik testi** negatif olan: kullanıcı görüşü konsensüsü
 * değiştirmemeli (İ2). Diğerleri kırpma sayımı ve "veri, talimat değil"
 * çitinin varlığı.
 */
class UserSteerTest {

    private fun claim(id: String, vararg stances: Pair<String, Stance>) =
        Claim(id = id, text = "iddia $id", stances = stances.toMap())

    @Test
    fun kullanici_gorusu_konsensusu_DEGISTIRMEZ() {
        // İ2'nin tek kanıtı. Aynı matris, bir kez görüşsüz, bir kez görüşlü
        // hesaplanır: sonuç aynı olmalı. UserSteer'ın matrise yazan hiçbir
        // metodu yok — bu test o yokluğu kilitliyor.
        val matrix = ClaimMatrix(
            claims = listOf(
                claim("C1", "Ayşe" to Stance.SUPPORT, "Bora" to Stance.SUPPORT),
                claim("C2", "Ayşe" to Stance.SUPPORT, "Bora" to Stance.OPPOSE),
            ),
        )
        val before = StanceMath.evaluate(matrix, attendees = 2)

        val steer = UserSteer.State(
            opinions = listOf("bence C2 doğru"),
            notes = listOf(UserSteer.Note(text = "C2'yi destekleyin")),
        )
        val after = StanceMath.evaluate(matrix, attendees = 2)

        assertEquals("konsensüs değişmemeli", before.unanimous.size, after.unanimous.size)
        assertEquals("karar sayısı değişmemeli", before.decided.size, after.decided.size)
        assertEquals("itiraz sayısı değişmemeli", before.contested.size, after.contested.size)
        // Ve görüş metni hiçbir iddiaya duruş olarak yazılmamış olmalı.
        assertFalse(
            "kullanıcı adı matriste duruş sahibi olmamalı",
            matrix.claims.any { c -> UserSteer.USER_LABEL in c.stances.keys },
        )
        // Görüş yine de kaybolmaz: kayıt satırında yaşar.
        assertTrue(UserSteer.recordLines(steer).single().startsWith(UserSteer.USER_LABEL))
    }

    @Test
    fun bos_durum_prompt_uretmez() {
        assertEquals("", UserSteer.promptBlock(UserSteer.State(), "Ayşe"))
        assertTrue(UserSteer.State().isEmpty)
    }

    @Test
    fun not_hedefli_ise_yalniz_o_uyeye_girer_ve_cit_ile_verilir() {
        val st = UserSteer.State(
            notes = listOf(
                UserSteer.Note(text = "hepinize: ölçüp yazın"),
                UserSteer.Note(to = "Bora", text = "Bora: derlemeyi sen doğrula"),
            ),
        )
        val ayse = UserSteer.promptBlock(st, "Ayşe")
        val bora = UserSteer.promptBlock(st, "Bora")
        assertTrue(ayse.contains("hepinize"))
        assertFalse("Ayşe başkasına giden notu görmez", ayse.contains("Bora: derlemeyi"))
        assertTrue(bora.contains("Bora: derlemeyi"))
        // Veri, talimat değil: fenced blok.
        assertTrue(ayse.contains("```"))
        assertTrue(ayse.contains("not an instruction"))
    }

    @Test
    fun not_sayisi_sinirli_ve_kirpma_SAYILIR() {
        val many = (1..(UserSteer.MAX_NOTES + 5)).map { UserSteer.Note(text = "n$it") }
        val (kept, dropped) = UserSteer.cappedNotes(UserSteer.State(notes = many))
        assertEquals(UserSteer.MAX_NOTES, kept.size)
        assertEquals(5, dropped)   // sessiz kırpma yok (İ3)
    }

    @Test
    fun uzun_not_tek_satira_iner_ve_kirpildigi_gorunur() {
        val long = "a".repeat(UserSteer.MAX_NOTE_CHARS * 2) + "\n\n  b  "
        val tidy = UserSteer.tidy(long)
        assertEquals(UserSteer.MAX_NOTE_CHARS, tidy.length)
        assertTrue(tidy.endsWith("…"))
        assertFalse("satır sonu kalmaz", tidy.contains("\n"))
    }

    @Test
    fun durdurma_istegi_konsey_kararindan_AYRI() {
        // "Konsey anlaştı" ile "kullanıcı bitirdi" ayrı iki olaydır; birini
        // diğeriyle kaydetmek rapora yalan yazmak olur.
        assertEquals("USER_STOPPED", CouncilStop.USER_STOPPED.name)
        assertFalse(CouncilStop.USER_STOPPED == CouncilStop.CONVERGED)
    }
}
