package com.openminis.app.agent.team

/**
 * Team 2.0 ekipler-arası sonuç karşılaştırma için saf Kotlin modelleri.
 * Bu sınıflar UI veya kalıcı JSON codec değildir; uygulama entegrasyonunda
 * mevcut TeamRunStore/rapor modellerine adapter yazılmalıdır.
 */
data class ComparisonMetric(
    val key: String,
    val label: String,
    val weight: Double,
    val score: Double?,
    val evidence: String? = null,
) {
    init {
        require(key.isNotBlank())
        require(weight >= 0.0)
        require(score == null || score in 0.0..100.0)
    }
}

data class TeamResultSnapshot(
    val teamId: String,
    val teamName: String,
    val runId: String,
    val taskFingerprint: String,
    val taskScope: String,
    val summary: String,
    val claims: List<String> = emptyList(),
    val evidenceRefs: List<String> = emptyList(),
    val metrics: List<ComparisonMetric> = emptyList(),
    val durationMs: Long? = null,
    val reportedInputTokens: Long? = null,
    val reportedOutputTokens: Long? = null,
    val completed: Boolean = false,
)

enum class ComparisonIssueType {
    DIRECT_CONFLICT,
    SCOPE_MISMATCH,
    EVIDENCE_MISMATCH,
    UNSUPPORTED,
    PARTIAL_OVERLAP,
    UNRESOLVED,
}

data class ComparisonIssue(
    val type: ComparisonIssueType,
    val title: String,
    val detail: String,
    val affectedRunIds: List<String>,
)

data class TeamResultScore(
    val teamId: String,
    val teamName: String,
    val normalizedScore: Double?,
    val measuredWeight: Double,
    val missingMetrics: List<String>,
)

data class TeamComparisonReport(
    val comparisonGroupId: String,
    val taskFingerprint: String,
    val results: List<TeamResultSnapshot>,
    val issues: List<ComparisonIssue>,
    val scores: List<TeamResultScore>,
    val comparable: Boolean,
    val comparabilityReason: String?,
)

object TeamResultComparison {
    private val defaultWeights = mapOf(
        "evidence" to 0.35,
        "coverage" to 0.25,
        "execution" to 0.20,
        "clarity" to 0.10,
        "efficiency" to 0.10,
    )

    fun score(result: TeamResultSnapshot, weights: Map<String, Double> = defaultWeights): TeamResultScore {
        require(weights.values.all { it >= 0.0 })
        val metrics = result.metrics.associateBy { it.key }
        val measured = weights.mapNotNull { (key, weight) ->
            val value = metrics[key]?.score
            if (value == null) null else (value to weight)
        }
        val totalWeight = measured.sumOf { it.second }
        val normalized = if (totalWeight <= 0.0) null else
            measured.sumOf { (value, weight) -> value * weight } / totalWeight
        return TeamResultScore(
            teamId = result.teamId,
            teamName = result.teamName,
            normalizedScore = normalized,
            measuredWeight = totalWeight,
            missingMetrics = weights.keys.filter { metrics[it]?.score == null },
        )
    }

    fun compare(
        comparisonGroupId: String,
        results: List<TeamResultSnapshot>,
        issues: List<ComparisonIssue> = emptyList(),
        weights: Map<String, Double> = defaultWeights,
    ): TeamComparisonReport {
        require(comparisonGroupId.isNotBlank())
        val fingerprints = results.map { it.taskFingerprint }.distinct()
        val scopes = results.map { it.taskScope.trim() }.distinct()
        val sameTask = fingerprints.size <= 1 && fingerprints.none { it.isBlank() }
        val sameScope = scopes.size <= 1
        val comparable = results.size >= 2 && sameTask && sameScope
        val reason = when {
            results.size < 2 -> "Karşılaştırma için en az iki ekip sonucu gerekir."
            !sameTask -> "Görev parmak izi farklı; sonuçlar doğrudan sıralanamaz."
            !sameScope -> "Görev kapsamları farklı; önce kapsam eşitlenmelidir."
            else -> null
        }
        return TeamComparisonReport(
            comparisonGroupId = comparisonGroupId,
            taskFingerprint = fingerprints.singleOrNull().orEmpty(),
            results = results,
            issues = issues,
            scores = results.map { score(it, weights) },
            comparable = comparable,
            comparabilityReason = reason,
        )
    }
}
