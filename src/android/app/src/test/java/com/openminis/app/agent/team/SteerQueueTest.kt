package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F5 · 2026-11-30] Kullanıcı istek kuyruğu (`CouncilLiveRegistry` üzerinden).
 *
 * Neden test: ekranın yazdığı ile koşunun okuduğu **aynı** nesne olmalı.
 * İki kopya tutmak "ekranda yazdım ama koşuya gitmedi" sınıfını üretirdi ve
 * bu hata sessizdir: kullanıcı notunu yazdığını sanar, üyeler hiç görmez.
 */
class SteerQueueTest {

    @Test
    fun ekranin_yazdigi_kosunun_okudugu_AYNI() {
        CouncilLiveRegistry.clearAll()
        CouncilLiveRegistry.start(
            runId = "r1", teamId = "t1", teamName = "Konsey",
            task = "soru", memberNames = listOf("Ayşe" to "chair"),
            roundsPlanned = 3, waveSize = 2,
        )
        CouncilLiveRegistry.steerNote("r1", "  ölçüp   yazın  ")
        val seen = CouncilLiveRegistry.steerOf("r1")
        assertEquals(1, seen.notes.size)
        // Metin tekilleştirilir (çoklu boşluk -> tek), yoksa prompt şişer.
        assertEquals("ölçüp yazın", seen.notes.single().text)
        // Ekranın gördüğü alan da aynı kayıttan gelir.
        assertEquals(1, CouncilLiveRegistry.runs.value["r1"]?.steer?.notes?.size)
        CouncilLiveRegistry.clearAll()
    }

    @Test
    fun bos_metin_kuyruga_girmez() {
        CouncilLiveRegistry.clearAll()
        CouncilLiveRegistry.start("r2", "t", "K", "s", listOf("A" to "r"), 2)
        CouncilLiveRegistry.steerNote("r2", "   ")
        CouncilLiveRegistry.steerOpinion("r2", "")
        assertEquals(0, CouncilLiveRegistry.steerOf("r2").notes.size)
        assertEquals(0, CouncilLiveRegistry.steerOf("r2").opinions.size)
        CouncilLiveRegistry.clearAll()
    }

    @Test
    fun durdurma_ve_tur_artirma_ayri_alanlar() {
        CouncilLiveRegistry.clearAll()
        CouncilLiveRegistry.start("r3", "t", "K", "s", listOf("A" to "r"), 2)
        assertEquals(0, CouncilLiveRegistry.steerOf("r3").extraRounds)
        CouncilLiveRegistry.steerExtraRound("r3")
        CouncilLiveRegistry.steerExtraRound("r3")
        assertEquals(2, CouncilLiveRegistry.steerOf("r3").extraRounds)
        assertFalse("tur artırma durdurma değil", CouncilLiveRegistry.steerOf("r3").stopRequested)
        CouncilLiveRegistry.steerStop("r3")
        assertTrue(CouncilLiveRegistry.steerOf("r3").stopRequested)
        CouncilLiveRegistry.clearAll()
    }

    @Test
    fun bilinmeyen_kosuya_yazmak_patlatmaz_bos_doner() {
        CouncilLiveRegistry.clearAll()
        CouncilLiveRegistry.steerNote("yok", "not")
        CouncilLiveRegistry.steerStop("yok")
        assertTrue(CouncilLiveRegistry.steerOf("yok").isEmpty)
        assertFalse(CouncilLiveRegistry.steerOf("yok").stopRequested)
    }

    @Test
    fun kayit_defteri_steer_alani_varsayilan_bos() {
        // Yeni koşu, müdahalesiz başlar: varsayılan boş State. Koşu `steer()`
        // ile okuduğunda `promptBlock` boş döner ve prompt değişmez.
        CouncilLiveRegistry.clearAll()
        CouncilLiveRegistry.start("r4", "t", "K", "s", listOf("A" to "r"), 2)
        val st = CouncilLiveRegistry.runs.value["r4"]!!.steer
        assertTrue(st.isEmpty)
        assertFalse(st.stopRequested)
        assertEquals(0, st.extraRounds)
        assertEquals("", UserSteer.promptBlock(st, "A"))
        CouncilLiveRegistry.clearAll()
    }
}
