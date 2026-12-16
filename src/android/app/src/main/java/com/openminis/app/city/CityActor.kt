@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 03 · Aktörler (DİNAMİK)
//  Vatandaş, rol, beceri, ekip, aktivite.
//  Kural: bu tiplerin hepsi immutable. Değişiklik = `withXxx(...)` kopyası.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

// ─────────────────────────────────────────────────────────── rol ───────────

@Serializable
enum class RoleFamily { GOVERNANCE, ENGINEERING, SECURITY, DATA, DESIGN, CONTENT, OPERATIONS, WELLBEING, COMMUNITY }

@Serializable
data class Role(
    val id: RoleId,
    val name: String,
    val family: RoleFamily,
    val seniority: Seniority,
    val can: PermissionSet = PermissionSet.WORKER,
    val canDelegateTo: Set<RoleId> = emptySet(),
    val maxParallelTasks: Int = 1,
    val preferredZones: Set<ZoneType> = emptySet(),
    val mustHaveSkills: Set<SkillId> = emptySet(),
) {
    fun mayLead(other: Role): Boolean = seniority.canLead(other.seniority) && other.id in canDelegateTo
}

// ─────────────────────────────────────────────────────────── beceri ────────

@Serializable
enum class SkillCategory { ENGINEERING, TESTING, SECURITY, DATA, DESIGN, CONTENT, OPERATIONS, WELLBEING, COMMUNITY, GOVERNANCE }

@Serializable
data class Skill(
    val id: SkillId,
    val name: String,
    val category: SkillCategory,
    /** MCP sunucusu + çağrılacak capability adı. Yerel beceri ise null. */
    val mcpServer: McpServerId? = null,
    val capability: String? = null,
    val needs: Set<Permission> = emptySet(),
    val complexity: Int = 1,
) {
    val callable: Boolean get() = mcpServer != null && capability != null
}

// ─────────────────────────────────────────────────────────── MCP ───────────

@Serializable
enum class McpTransport { STDIO, HTTP_SSE, WEBSOCKET }

@Serializable
enum class AuthKind { NONE, ENV_API_KEY, ENV_BEARER, ENV_OAUTH }

/** Sır taşımaz: yalnız ortam değişkeninin ADINI tutar. Değeri çalışma anında okunur. */
@Serializable
data class McpAuth(val kind: AuthKind = AuthKind.NONE, val envVar: String? = null)

@Serializable
data class McpCapability(
    val name: String,
    val description: String,
    val requiredArgs: List<String> = emptyList(),
    val returnsEvidence: Boolean = true,
)

@Serializable
data class McpServer(
    val id: McpServerId,
    val name: String,
    val transport: McpTransport,
    val endpoint: String,
    val capabilities: List<McpCapability>,
    val auth: McpAuth = McpAuth(),
    val healthy: Boolean = true,
    val timeoutMillis: Long = 30_000,
) {
    fun capability(name: String): McpCapability? = capabilities.firstOrNull { it.name == name }
}

// ─────────────────────────────────────────────────────────── enerji ────────

@Serializable
data class EnergyLevel(val level: Int = 100, val max: Int = 100) {
    init { require(level in 0..max) { "enerji 0..$max dışında: $level" } }

    fun drained(hours: Double, cfg: EnergyConfig): EnergyLevel =
        of(level - (cfg.workDrainPerHour * hours).toInt(), max)

    fun recovered(hours: Double, cfg: EnergyConfig, sleeping: Boolean): EnergyLevel {
        val rate = cfg.restRecoveryPerHour * (if (sleeping) cfg.sleepMultiplier else 1.0)
        return of(level + (rate * hours).toInt(), max)
    }

    companion object {
        fun of(value: Int, max: Int = 100) = EnergyLevel(value.coerceIn(0, max), max)
    }
}

// ─────────────────────────────────────────────────────────── aktivite ──────

@Serializable
enum class ActivityType {
    WORK, CODE, REVIEW, RESEARCH, MEETING, TRAINING,
    REST, SLEEP, MEAL, SOCIAL, COMMUTE, MAINTENANCE, EMERGENCY,
}

    /** Çalışma sayılır mı? Enerji ve bütçe buna göre düşer. */
fun ActivityType.isWork(): Boolean = this in setOf(
    ActivityType.WORK, ActivityType.CODE, ActivityType.REVIEW, ActivityType.RESEARCH, ActivityType.MEETING, ActivityType.TRAINING,
)

fun ActivityType.isRecovery(): Boolean = this in setOf(ActivityType.REST, ActivityType.SLEEP, ActivityType.MEAL)

@Serializable
data class Activity(
    val id: TaskId,
    val type: ActivityType,
    val description: String,
    val targetRoom: RoomId? = null,
    val priority: Priority = Priority.NORMAL,
    val startedAt: Instant = Instant.now(),
    val deadline: Instant? = null,
    val needs: Set<Requirement> = emptySet(),
    val teamId: TeamId? = null,
) {
    fun overdue(now: Instant = Instant.now()): Boolean = deadline != null && now.isAfter(deadline)
}

// ─────────────────────────────────────────────────────────── vatandaş ──────

@Serializable
enum class CitizenKind { RESIDENT, WORKER, VISITOR, SERVICE, ADMIN }

@Serializable
enum class CitizenStatus { ACTIVE, BUSY, IDLE, OFFLINE, ON_LEAVE, EMERGENCY }

@Serializable
enum class Mood { FOCUSED, CONTENT, NEUTRAL, TIRED, STRESSED, EXCITED }

@Serializable
data class Citizen(
    val id: CitizenId,
    val name: String,
    val kind: CitizenKind = CitizenKind.WORKER,
    val roleId: RoleId,
    val homeDistrict: DistrictId,
    val homeRoom: RoomId,
    val room: RoomId,
    val activity: Activity? = null,
    val status: CitizenStatus = CitizenStatus.IDLE,
    val energy: EnergyLevel = EnergyLevel(),
    val mood: Mood = Mood.NEUTRAL,
    val skills: Map<SkillId, SkillHolding> = emptyMap(),
    val teamId: TeamId? = null,
    val workStartHour: Int = 9,
    val workEndHour: Int = 17,
    val movedAt: Instant = Instant.now(),
) {
    fun hasSkill(skill: SkillId, minLevel: SkillLevel = SkillLevel.NOVICE): Boolean =
        skills[skill]?.let { it.level.rank >= minLevel.rank } ?: false

    fun satisfies(req: Requirement): Boolean = hasSkill(req.skill, SkillLevel.of(req.minLevel))

    fun meetsAll(reqs: Set<Requirement>): Boolean = reqs.all { satisfies(it) }

    val atHome: Boolean get() = room == homeRoom
    val busy: Boolean get() = status == CitizenStatus.BUSY
    val canWork: Boolean get() = status == CitizenStatus.ACTIVE || status == CitizenStatus.IDLE

    // ── immutable değişiklikler ──
    fun withStatus(s: CitizenStatus) = if (s == status) this else copy(status = s)
    fun withActivity(a: Activity?) = copy(activity = a)
    fun withEnergy(e: EnergyLevel) = if (e == energy) this else copy(energy = e)
    fun withRoom(r: RoomId, at: Instant = Instant.now()) =
        if (r == room) this else copy(room = r, movedAt = at)

    fun withSkill(skill: SkillId, level: SkillLevel, certified: Boolean = false, at: Instant = Instant.now()): Citizen {
        val old = skills[skill]
        val merged = (old ?: SkillHolding(skill)).withPractice(level, at).copy(certified = certified || old?.certified == true)
        return copy(skills = skills + (skill to merged))
    }
}

// ─────────────────────────────────────────────────────────── ekip ──────────

@Serializable
enum class TeamStatus { FORMING, ACTIVE, PAUSED, ARCHIVED }

@Serializable
enum class ModelPurpose { REASONING, CODING, ANALYSIS, PLANNING, COMMUNICATION, VISION, TOOL_USE }

@Serializable
data class TeamPerformance(
    val completed: Int = 0,
    val failed: Int = 0,
    val qualitySum: Double = 0.0,
    val costMicroUsd: Long = 0,
    val tokens: Long = 0,
) {
    /** Ölçülmüş oran; hiç iş yoksa null (0 değil). */
    val qualityAvg: Double? get() = if (completed == 0) null else qualitySum / completed
    val successRate: Double? get() = if (completed + failed == 0) null else completed.toDouble() / (completed + failed)

    fun record(success: Boolean, quality: Double, cost: Cost): TeamPerformance = copy(
        completed = if (success) completed + 1 else completed,
        failed = if (success) failed else failed + 1,
        qualitySum = qualitySum + (if (success) quality else 0.0),
        costMicroUsd = costMicroUsd + cost.microUsd,
        tokens = tokens + cost.tokens,
    )
}

@Serializable
data class Team(
    val id: TeamId,
    val name: String,
    val purpose: String,
    val districtId: DistrictId,
    val hqRoom: RoomId,
    val leaderId: CitizenId?,
    val memberIds: Set<CitizenId> = emptySet(),
    val skills: Set<SkillId> = emptySet(),
    val mcpServers: Set<McpServerId> = emptySet(),
    val models: Map<ModelPurpose, ModelId> = emptyMap(),
    val budget: Budget = Budget.TASK,
    val status: TeamStatus = TeamStatus.FORMING,
    val performance: TeamPerformance = TeamPerformance(),
) {
    val size: Int get() = memberIds.size
    fun withMember(c: CitizenId) = copy(memberIds = memberIds + c, status = TeamStatus.ACTIVE)
    fun withoutMember(c: CitizenId) = copy(memberIds = memberIds - c)
    fun withStatus(s: TeamStatus) = copy(status = s)
    fun withPerformance(p: TeamPerformance) = copy(performance = p)
}
