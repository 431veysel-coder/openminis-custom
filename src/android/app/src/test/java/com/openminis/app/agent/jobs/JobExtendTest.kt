package com.openminis.app.agent.jobs

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Uzatma kararı.** Kullanıcının şikâyeti: alt ajan süre dolunca
 * duruyor ve yapılacak bir şey yok. Korunan asıl şey: uzatma **sınırsız
 * koşuya** dönüşmemeli (konkurans yuvası sonsuza kadar tutulur).
 */
class JobExtendTest {

    private fun job(
        state: AgentJobState,
        runSessionId: String? = "child-1",
        budgetMinutes: Int = HelperRunner.DEFAULT_MINUTES,
    ) = AgentJob(
        id = "j1",
        label = null,
        title = "görev",
        origin = AgentJobOrigin.TOOL,
        trigger = AgentJobTrigger.Immediate,
        target = AgentJobTarget.New,
        prompt = null,
        then = AgentJobThen.None,
        state = state,
        runSessionId = runSessionId,
        budgetMinutes = budgetMinutes,
    )

    @Test
    fun `only a timed out job with a child session can be extended`() {
        assertTrue(JobExtend.canExtend(job(AgentJobState.TIMEOUT)))
        assertFalse(JobExtend.canExtend(job(AgentJobState.RUNNING)))
        assertFalse(JobExtend.canExtend(job(AgentJobState.DONE)))
        assertFalse(JobExtend.canExtend(job(AgentJobState.FAILED)))
    }

    @Test
    fun `a timed out job with no child session cannot be resumed`() {
        // Sürdürülecek oturum yoksa düğme yalan olurdu.
        assertFalse(JobExtend.canExtend(job(AgentJobState.TIMEOUT, runSessionId = null)))
        assertNull(JobExtend.label(job(AgentJobState.TIMEOUT, runSessionId = null)))
    }

    @Test
    fun `budget grows by the default step`() {
        assertEquals(15, JobExtend.extendedBudget(10))
        assertEquals(15, JobExtend.extendedBudget(10, JobExtend.DEFAULT_EXTRA_MINUTES))
    }

    @Test
    fun `the ceiling is never crossed`() {
        assertNull(JobExtend.extendedBudget(60))
        assertNull(JobExtend.extendedBudget(58, 5))
        assertEquals(60, JobExtend.extendedBudget(55, 5))
    }

    @Test
    fun `a non positive step is refused`() {
        assertNull(JobExtend.extendedBudget(10, 0))
        assertNull(JobExtend.extendedBudget(10, -5))
    }

    @Test
    fun `label mentions the new total so the user knows what they get`() {
        val l = JobExtend.label(job(AgentJobState.TIMEOUT, budgetMinutes = 10))
        assertTrue(l != null && l.contains("15"))
    }

    @Test
    fun `label is absent for a job that is still running`() {
        assertNull(JobExtend.label(job(AgentJobState.RUNNING)))
    }
}
