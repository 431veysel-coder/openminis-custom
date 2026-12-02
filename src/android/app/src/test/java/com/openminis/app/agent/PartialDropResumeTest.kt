package com.openminis.app.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** [H-031] Otomatik devam yalnız kısmi düşmede ve yalnız bir kez. */
class PartialDropResumeTest {

    @Test
    fun `kismi dusmede devam eder`() {
        assertTrue(PartialDropResume.shouldResume("stream-dropped-partial", canResume = true, alreadyTried = false))
    }

    @Test
    fun `kullanici durdurduysa devam ETMEZ`() {
        // canResume true olsa bile: Durdur'a basan kullanıcıya kendiliğinden
        // devam etmek, verdiği komutu hiçe saymak olur.
        assertFalse(PartialDropResume.shouldResume("user-cancel", canResume = true, alreadyTried = false))
    }

    @Test
    fun `tur tavaninda devam ETMEZ`() {
        // Kaçak koşuyu beslememek için: tavan = dur demek.
        assertFalse(PartialDropResume.shouldResume("turn-cap", canResume = true, alreadyTried = false))
    }

    @Test
    fun `ikinci kismi dusmede devam ETMEZ`() {
        assertFalse(PartialDropResume.shouldResume("stream-dropped-partial", canResume = true, alreadyTried = true))
    }

    @Test
    fun `devam edilebilir yanit yoksa devam ETMEZ`() {
        assertFalse(PartialDropResume.shouldResume("stream-dropped-partial", canResume = false, alreadyTried = false))
    }

    @Test
    fun `cikis nedeni bilinmiyorsa susar`() {
        assertFalse(PartialDropResume.shouldResume(null, canResume = true, alreadyTried = false))
    }

    @Test
    fun `sabit ile ayni neden kabul edilir`() {
        // Tek kaynak: sabit değişirse test de onu izler.
        assertTrue(PartialDropResume.shouldResume(PartialDropResume.EXIT_REASON, true, false))
    }
}
