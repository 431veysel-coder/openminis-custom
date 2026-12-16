@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 04 · Kanıt, görev sonucu, olay
//  Evidence-first: kanıtsız sonuç YOK. Gate bunu makinede zorlar.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

// ─────────────────────────────────────────────────────────── kanıt ─────────

@Serializable
enum class EvidenceKind { TOOL, MODEL, MCP, FILE }

/**
 * Tek kanıt parçası. `raw` ZORUNLU: özet/çıkarım değil, ham çıktı.
 * `source` ne çağrıldığını söyler (komut / model / capability / dosya yolu).
 */
@Serializable
data class Evidence(
    val kind: EvidenceKind,
    val source: String,
    val raw: String,
    val ok: Boolean = true,
    val cost: Cost = Cost.ZERO,
    val at: Instant = Instant.now(),
    val detail: String? = null,
) {
    val valid: Boolean get() = raw.isNotBlank() && source.isNotBlank()
}

@Serializable
data class EvidenceBundle(
    val items: List<Evidence> = emptyList(),
) {
    val complete: Boolean get() = items.isNotEmpty() && items.all { it.valid }
    val totalCost: Cost get() = items.fold(Cost.ZERO) { a, e -> a + e.cost }

    fun plus(e: Evidence) = EvidenceBundle(items + e)
    fun of(kind: EvidenceKind) = items.filter { it.kind == kind }

    companion object {
        val EMPTY = EvidenceBundle()
    }
}

/** Kanıt kapısı: ihlalleri döndürür; boş liste = geçer. */
object CityEvidenceGate {

    fun violations(result: TaskResult): List<String> {
        val out = mutableListOf<String>()
        val b = result.evidence
        if (b.items.isEmpty()) {
            out += "hiç kanıt yok (${result.taskId})"
            return out
        }
        b.items.forEachIndexed { i, e ->
            if (!e.valid) out += "kanıt #$i: ham çıktı veya kaynak boş (${e.kind} ${e.source})"
        }
        // Sayı iddiası var ama hiçbir kanıt ham sayı/çıktı taşımıyor → uydurma riski
        if (claimsNumber(result.output) && b.items.none { it.raw.any(Char::isDigit) }) {
            out += "sonuç sayı iddia ediyor ama hiçbir kanıt sayı içermiyor (${result.taskId})"
        }
        if (result.success && !result.evidence.complete) {
            out += "başarı iddiası kanıt tam olmadan verilmiş (${result.taskId})"
        }
        return out
    }

    fun passes(result: TaskResult): Boolean = violations(result).isEmpty()

    // Yalnız "ölçüm gibi görünen" sayıları yakalar; sıradan sıra sayılarını değil.
    private val numberClaim = Regex(
        """(?i)\b(\d[\d.,]*)\s*(adet|satır|dosya|test|hata|oran|%|ms|sn|saniye|dakika|token|üye|rol|ekip|kayıt|kez)\b|""".trim() +
        """\b(count|total|found|matches|passed|failed|exit)\s*[:=]?\s*\d+""",
    )

    private fun claimsNumber(text: String): Boolean = numberClaim.containsMatchIn(text)
}

// ─────────────────────────────────────────────────────────── görev ─────────

@Serializable
data class Task(
    val id: TaskId,
    val title: String,
    val description: String,
    val needs: Set<Requirement> = emptySet(),
    val priority: Priority = Priority.NORMAL,
    val budget: Budget = Budget.TASK,
    val acceptance: List<String> = emptyList(),
    val deadline: Instant? = null,
    val dependsOn: Set<TaskId> = emptySet(),
)

@Serializable
data class TaskResult(
    val taskId: TaskId,
    val citizenId: CitizenId? = null,
    val success: Boolean,
    val output: String = "",
    val evidence: EvidenceBundle = EvidenceBundle.EMPTY,
    val quality: Double? = null,
    val cost: Cost = Cost.ZERO,
    val startedAt: Instant = Instant.now(),
    val finishedAt: Instant = Instant.now(),
    val error: String? = null,
) {
    val verified: Boolean get() = CityEvidenceGate.passes(this)
    val durationMillis: Long get() = finishedAt.toEpochMilli() - startedAt.toEpochMilli()
}

// ─────────────────────────────────────────────────────────── olay ──────────

/**
 * Olayın tamamı TEK yerde. (v3'te core + security ikiye bölünmüştü — kapandı.)
 */
sealed interface CityEvent {
    val at: Instant

    data class Moved(override val at: Instant, val citizen: CitizenId, val from: RoomId, val to: RoomId) : CityEvent
    data class StatusChanged(override val at: Instant, val citizen: CitizenId, val from: CitizenStatus, val to: CitizenStatus) : CityEvent
    data class ActivityBegan(override val at: Instant, val citizen: CitizenId, val activity: Activity) : CityEvent
    data class ActivityEnded(override val at: Instant, val citizen: CitizenId, val activityId: TaskId, val success: Boolean) : CityEvent
    data class TeamFormed(override val at: Instant, val team: TeamId, val leader: CitizenId?, val members: Set<CitizenId>) : CityEvent
    data class TeamArchived(override val at: Instant, val team: TeamId, val reason: String) : CityEvent
    data class BudgetAlert(override val at: Instant, val team: TeamId?, val spentMicroUsd: Long, val limitMicroUsd: Long) : CityEvent
    data class McpCalled(override val at: Instant, val citizen: CitizenId, val server: McpServerId, val capability: String, val ok: Boolean, val millis: Long) : CityEvent
    data class SkillRaised(override val at: Instant, val citizen: CitizenId, val skill: SkillId, val level: SkillLevel) : CityEvent
    data class MaintenanceDue(override val at: Instant, val building: BuildingId, val task: String) : CityEvent
    data class Emergency(override val at: Instant, val district: DistrictId, val kind: String, val by: CitizenId) : CityEvent
    data class Audit(override val at: Instant, val actor: CitizenId, val action: String, val outcome: String) : CityEvent
}

@Serializable
data class EventRecord(
    val seq: Long,
    val at: Instant,
    val type: String,
    val actor: String? = null,
    val team: String? = null,
    val message: String,
    val detail: Map<String, String> = emptyMap(),
)

fun CityEvent.toRecord(seq: Long): EventRecord = when (this) {
    is CityEvent.Moved -> EventRecord(seq, at, "Moved", citizen.value, null, "$from → $to")
    is CityEvent.StatusChanged -> EventRecord(seq, at, "StatusChanged", citizen.value, null, "$from → $to")
    is CityEvent.ActivityBegan -> EventRecord(seq, at, "ActivityBegan", citizen.value, activity.teamId?.value, activity.description)
    is CityEvent.ActivityEnded -> EventRecord(seq, at, "ActivityEnded", citizen.value, null, "${activityId.value} success=$success")
    is CityEvent.TeamFormed -> EventRecord(seq, at, "TeamFormed", leader?.value, team.value, "${members.size} üye")
    is CityEvent.TeamArchived -> EventRecord(seq, at, "TeamArchived", null, team.value, reason)
    is CityEvent.BudgetAlert -> EventRecord(seq, at, "BudgetAlert", null, team?.value, "spent=$spentMicroUsd limit=$limitMicroUsd")
    is CityEvent.McpCalled -> EventRecord(seq, at, "McpCalled", citizen.value, null, "$server/$capability ok=$ok ${millis}ms")
    is CityEvent.SkillRaised -> EventRecord(seq, at, "SkillRaised", citizen.value, null, "${skill.value} → ${level.name}")
    is CityEvent.MaintenanceDue -> EventRecord(seq, at, "MaintenanceDue", null, null, "${building.value}: $task")
    is CityEvent.Emergency -> EventRecord(seq, at, "Emergency", by.value, null, "${district.value}: $kind")
    is CityEvent.Audit -> EventRecord(seq, at, "Audit", actor.value, null, "$action → $outcome")
}

// ─────────────────────────────────────────────────────────── defter ───────

/** Harcama defteri: takım/kişi bazında ölçülmüş tüketim. */
@Serializable
data class LedgerEntry(
    val at: Instant,
    val team: TeamId?,
    val citizen: CitizenId?,
    val source: String,
    val cost: Cost,
)

@Serializable
data class Ledger(
    val entries: List<LedgerEntry> = emptyList(),
) {
    fun total(team: TeamId? = null, citizen: CitizenId? = null): Cost =
        entries.asSequence()
            .filter { (team == null || it.team == team) && (citizen == null || it.citizen == citizen) }
            .fold(Cost.ZERO) { a, e -> a + e.cost }

    fun add(entry: LedgerEntry): Ledger =
        if (entries.size > MAX) copy(entries = entries.drop(entries.size - MAX) + entry) else copy(entries = entries + entry)

    fun overBudget(budget: Budget, team: TeamId): Boolean = !budget.allows(total(team = team))

    companion object {
        const val MAX = 5_000
        val EMPTY = Ledger()
    }
}
