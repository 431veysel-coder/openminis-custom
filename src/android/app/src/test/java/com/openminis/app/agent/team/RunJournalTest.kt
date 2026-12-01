package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F8 · 2026-12-01] **Açılışta "nerede kaldım" izi.**
 *
 * Neden bu kadar küçük bir sınıfın testi var: bu kodek, süreç öldükten sonra
 * kurtarma yolunda çalışan **tek** şey. Burada atılan bir istisna, kurtarmaya
 * çalıştığı koşudan daha çok zarar verir — o yüzden "bozuk girdi → null,
 * istisna yok" kuralı teste bağlı.
 */
class RunJournalTest {

    private fun ornek(atMs: Long = 1_000_000L) = RunJournal.Entry(
        runId = "ab12cd34",
        teamId = "t1",
        teamName = "Konsey",
        round = 3,
        roundsPlanned = 5,
        tokensUsed = 42_000,
        atMs = atMs,
        phase = "RUNNING",
    )

    @Test
    fun `yaz ve oku ayni degeri verir`() {
        val e = ornek()
        assertEquals(e, RunJournal.decode(RunJournal.encode(e)))
    }

    @Test
    fun `bos veya bozuk girdi null doner, istisna atmaz`() {
        assertNull(RunJournal.decode(null))
        assertNull(RunJournal.decode(""))
        assertNull(RunJournal.decode("   "))
        assertNull(RunJournal.decode("{bozuk"))
        assertNull(RunJournal.decode("[]"))
        assertNull(RunJournal.decode("""{"v":1}"""))          // runId yok
        assertNull(RunJournal.decode("""{"v":9,"runId":"x"}""")) // bilinmeyen surum
    }

    @Test
    fun `bilinmeyen alan ileride eklenirse eski surum yine okunur`() {
        // Ileri uyumluluk: yeni alan eklemek eski kaydi okunamaz yapmamali.
        val s = """{"v":1,"runId":"x","teamName":"T","newField":{"a":1}}"""
        val e = RunJournal.decode(s)
        assertEquals("x", e?.runId)
        assertEquals("T", e?.teamName)
    }

    @Test
    fun `yedi gunden eski iz bayattir`() {
        val simdi = 10L * 24 * 60 * 60 * 1000
        assertTrue(ornek(atMs = simdi - RunJournal.MAX_AGE_MS - 1).isStale(simdi))
        assertFalse(ornek(atMs = simdi - 60_000).isStale(simdi))
    }

    @Test
    fun `zaman damgasi olmayan iz bayattir`() {
        // atMs=0 => yazim yarim kalmis; "ne zaman" bilinmiyor, guvenilmez.
        assertTrue(ornek(atMs = 0L).isStale(System.currentTimeMillis()))
    }
}
