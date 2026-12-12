package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] Ekipler-arası karşılaştırma — Team 2.0 paketinden alınan saf model.
 *
 * Testin koruduğu asıl kural: **ölçülemeyen ölçüt sıfır sayılmaz.** Sıfır
 * sayılsaydı kanıt vermeyen ekip, maliyeti düşük olduğu için kazanırdı.
 */
class TeamResultComparisonTest {

    private fun result(
        id: String,
        fingerprint: String = "task-v1",
        scope: String = "full",
        metrics: List<ComparisonMetric> = listOf(
            ComparisonMetric("evidence", "Kanıt", .35, 90.0),
            ComparisonMetric("coverage", "Kapsam", .25, 80.0),
        ),
    ) = TeamResultSnapshot(
        teamId = id,
        teamName = "Team $id",
        runId = "run-$id",
        taskFingerprint = fingerprint,
        taskScope = scope,
        summary = "özet",
        metrics = metrics,
    )

    @Test
    fun `same task and scope are comparable`() {
        val report = TeamResultComparison.compare("g1", listOf(result("a"), result("b")))
        assertTrue(report.comparable)
        assertEquals(2, report.scores.size)
        assertNull(report.comparabilityReason)
    }

    @Test
    fun `different task fingerprint is not comparable`() {
        val report = TeamResultComparison.compare("g1", listOf(result("a"), result("b", "task-v2")))
        assertFalse(report.comparable)
        assertNotNull(report.comparabilityReason)
    }

    @Test
    fun `different scope is not comparable`() {
        val report = TeamResultComparison.compare("g1", listOf(result("a"), result("b", scope = "partial")))
        assertFalse(report.comparable)
    }

    @Test
    fun `single result is not a comparison`() {
        val report = TeamResultComparison.compare("g1", listOf(result("a")))
        assertFalse(report.comparable)
        assertEquals(1, report.scores.size)
    }

    @Test
    fun `missing metric is not treated as zero`() {
        val score = TeamResultComparison.score(result("a"))
        assertEquals(listOf("execution", "clarity", "efficiency"), score.missingMetrics)
        assertTrue(score.measuredWeight < 1.0)
        assertNotNull(score.normalizedScore)
        // Ölçülen iki ölçütün ağırlığı 0,60; puan normalize edilir → 90/80 karışımı.
        assertEquals(90.0 * .35 + 80.0 * .25, score.normalizedScore!! * .60, 0.001)
    }

    @Test
    fun `no measured metric has no score`() {
        val empty = result("a", metrics = emptyList())
        assertNull(TeamResultComparison.score(empty).normalizedScore)
        assertEquals(0.0, TeamResultComparison.score(empty).measuredWeight, 0.0)
    }

    @Test
    fun `weights change the score but never invent a missing metric`() {
        val sadeceKanit = result("a", metrics = listOf(ComparisonMetric("evidence", "Kanıt", .35, 90.0)))
        val s = TeamResultComparison.score(
            sadeceKanit,
            mapOf("evidence" to 1.0, "coverage" to 1.0),
        )
        // Ölçülen tek ölçüt kanıt: puan 90, ağırlık 1,0 — kapsam UYDURULMAZ.
        assertEquals(90.0, s.normalizedScore!!, 0.001)
        assertEquals(1.0, s.measuredWeight, 0.001)
        assertEquals(listOf("coverage"), s.missingMetrics)
    }
}
