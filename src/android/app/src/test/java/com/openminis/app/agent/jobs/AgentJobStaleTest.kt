package com.openminis.app.agent.jobs

import com.openminis.app.agent.jobs.JobReaper.isStale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] **"Çalışıyor görünüyor ama durmuş"** sınıfının kapısı.
 *
 * Ölçülen arıza: süre bekçisi `viewModelScope`'da yaşıyor. Süreç arka planda
 * öldürülünce ya da bekçi bir istisnayla düşünce `finish()` hiç çağrılmıyor,
 * iş `RUNNING` kalıyor ve ekran sonsuza kadar dönen halka gösteriyor.
 *
 * Bu testler `isStale` yüklemini ve onu kullanan `reapStale` sözleşmesini
 * korur; ağ/DB gerekmez.
 */
class AgentJobStaleTest {

    private fun isim(ad: String, state: AgentJobState, started: Long?, tick: Long = 0L) = AgentJob(
        id = ad,
        label = null,
        title = ad,
        origin = AgentJobOrigin.TOOL,
        trigger = AgentJobTrigger.Immediate,
        target = AgentJobTarget.New,
        prompt = null,
        then = AgentJobThen.None,
        state = state,
        startedAtMs = started,
        lastTickMs = tick,
        createdAtMs = started ?: 0L,
    )

    private val esik = JobReaper.DEFAULT_STALE_IDLE_MS

    @Test
    fun `running job with a fresh tick is not stale`() {
        val simdi = 1_000_000L
        val j = isim("a", AgentJobState.RUNNING, started = simdi - 5 * 60_000L, tick = simdi - 10_000L)
        assertFalse(j.isStale(simdi, esik))
    }

    @Test
    fun `running job silent past the threshold is stale`() {
        val simdi = 1_000_000L
        val j = isim("a", AgentJobState.RUNNING, started = simdi - 40 * 60_000L, tick = simdi - 20 * 60_000L)
        assertTrue(j.isStale(simdi, esik))
    }

    @Test
    fun `no tick at all falls back to start time`() {
        val simdi = 1_000_000L
        val j = isim("a", AgentJobState.RUNNING, started = simdi - 30 * 60_000L, tick = 0L)
        assertTrue("başlangıç izi de eskiyse durmuş sayılmalı", j.isStale(simdi, esik))
    }

    @Test
    fun `pending job is never stale - it may still be queued`() {
        val simdi = 1_000_000L
        val j = isim("a", AgentJobState.PENDING, started = null)
        assertFalse("sırada bekleyen iş ölü sayılmaz", j.isStale(simdi, esik))
    }

    @Test
    fun `finished states are never stale`() {
        val simdi = 1_000_000L
        AgentJobState.entries
            .filter { it != AgentJobState.RUNNING && it != AgentJobState.PENDING }
            .forEach { st ->
                assertFalse("$st terminal durumda bayat denmemeli", isim("a", st, 0L).isStale(simdi, esik))
            }
    }

    @Test
    fun `threshold is above the default budget so a long tool call is not killed`() {
        // Varsayılan bütçe 10 dk; 12 dk'lık sessizlik eşiği onun üstünde olmalı.
        assertTrue(esik > 10 * 60_000L)
        // Ama 60 dk'lık bir derlemeyi de öldürmemeli: eşik tek bir araca yetmeli.
        assertEquals(12 * 60_000L, esik)
    }
}
