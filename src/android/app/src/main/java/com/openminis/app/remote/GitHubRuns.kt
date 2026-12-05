package com.openminis.app.remote

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * [urun-v2 · 13] GitHub Actions koşuları — saf ayrıştırıcı.
 *
 * Ağ burada yok: JSON metni girer, liste çıkar. Sebep test edilebilirlik —
 * bu cihazda JVM yok, ağ gerektiren bir sınıf CI'da bile sınanamaz.
 *
 * Ayrıştırıcı **istisna atmaz**: GitHub bir alanı kaldırır ya da tipini
 * değiştirirse ekran boş kalmaz, o satır atlanır. Sessiz atlama yerine
 * [ParsedRuns.skipped] sayısı döner; arayüz "3 koşu okunamadı" diyebilir.
 */
object GitHubRuns {

    /** Bu uygulamanın kendi deposu — panel başka depoyu göstermiyor. */
    const val REPO_PATH = "431veysel-coder/openminis-custom"
    const val RUNS_URL = "https://api.github.com/repos/$REPO_PATH/actions/runs?per_page=20"

    data class WorkflowRun(
        val id: Long,
        val name: String,
        val branch: String,
        val event: String,
        /** queued | in_progress | completed | waiting … */
        val status: String,
        /** success | failure | cancelled | skipped | "" (henüz bitmedi). */
        val conclusion: String,
        val createdAt: String,
        val startedAt: String,
        val updatedAt: String,
        val url: String,
    ) {
        val finished: Boolean get() = status == "completed"

        /** Bitmişse sonuç, bitmemişse durum; ikisi de boşsa "bilinmiyor". */
        val stateKey: String
            get() = when {
                finished && conclusion.isNotEmpty() -> conclusion
                status.isNotEmpty() -> status
                else -> "unknown"
            }
    }

    data class ParsedRuns(val runs: List<WorkflowRun>, val skipped: Int)

    fun parse(body: String): ParsedRuns {
        val root = runCatching { Json.parseToJsonElement(body).jsonObject }.getOrNull()
            ?: return ParsedRuns(emptyList(), 0)
        val array = runCatching { root["workflow_runs"]?.jsonArray }.getOrNull()
            ?: return ParsedRuns(emptyList(), 0)
        val runs = ArrayList<WorkflowRun>(array.size)
        var skipped = 0
        array.forEach { element ->
            val obj = element as? JsonObject
            val run = obj?.let(::toRun)
            if (run == null) skipped++ else runs.add(run)
        }
        return ParsedRuns(runs, skipped)
    }

    private fun toRun(obj: JsonObject): WorkflowRun? {
        val id = obj.str("id")?.toLongOrNull() ?: return null
        val name = obj.str("name")?.takeIf { it.isNotBlank() } ?: return null
        return WorkflowRun(
            id = id,
            name = name,
            branch = obj.str("head_branch").orEmpty(),
            event = obj.str("event").orEmpty(),
            status = obj.str("status").orEmpty(),
            conclusion = obj.str("conclusion").orEmpty(),
            createdAt = obj.str("created_at").orEmpty(),
            startedAt = obj.str("run_started_at").orEmpty(),
            updatedAt = obj.str("updated_at").orEmpty(),
            url = obj.str("html_url").orEmpty(),
        )
    }

    private fun JsonObject.str(key: String): String? =
        runCatching { this[key]?.jsonPrimitive?.content }.getOrNull()

    /**
     * Koşu süresi (ms). Bitmemiş koşuda `run_started_at → updated_at` yine
     * anlamlıdır: GitHub `updated_at`'i ilerledikçe tazeler, yani "şu ana
     * kadar geçen". İki zaman damgası da okunamazsa null.
     */
    fun durationMs(run: WorkflowRun): Long? {
        val start = isoToEpochMs(run.startedAt.ifEmpty { run.createdAt }) ?: return null
        val end = isoToEpochMs(run.updatedAt) ?: return null
        return (end - start).coerceAtLeast(0L)
    }

    /** ISO-8601 (`2026-12-05T03:14:07Z`) → epoch ms; okunamazsa null. */
    fun isoToEpochMs(iso: String): Long? = runCatching {
        java.time.Instant.parse(iso).toEpochMilli()
    }.getOrNull()

    /** 95_400 → "1d 2h 30m"; 3_600_000 → "1h"; 42_000 → "42s". */
    fun humanDuration(ms: Long?): String {
        if (ms == null || ms < 0) return "—"
        val totalSeconds = ms / 1000
        if (totalSeconds < 60) return "${totalSeconds}s"
        val minutes = totalSeconds / 60
        val hours = minutes / 60
        val days = hours / 24
        return when {
            days > 0 -> "${days}d ${hours % 24}h"
            hours > 0 -> "${hours}h ${minutes % 60}m"
            else -> "${minutes}m ${totalSeconds % 60}s"
        }
    }
}
