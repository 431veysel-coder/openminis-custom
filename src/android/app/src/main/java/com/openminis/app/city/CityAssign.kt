// ============================================================================
//  OpenMinis City v5 — 19 · Görev dağıtım motoru (rol + yetenek + yük)
//  Kural: dağıtım TAHMİN değil, gerekçeli bir sıralamadır. Her adayın
//  "neden" (reasons) ve "neden olmadı" (blockers) listesi vardır.
//  Aynı girdi → aynı sıralama (deterministik; eşitlikte kimlik sırası).
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

// ─────────────────────────────────────────────────────────── istek ─────────

@Serializable
enum class AssignmentPolicy { BALANCED, SKILLS_FIRST, ROLE_FIRST, LEAST_LOADED;
    companion object {
        fun of(key: String): AssignmentPolicy = when (key.lowercase()) {
            "skills_first" -> SKILLS_FIRST
            "role_first" -> ROLE_FIRST
            "least_loaded" -> LEAST_LOADED
            else -> BALANCED
        }
    }
}

@Serializable
data class AssignRequest(
    val id: String,
    val title: String,
    /** Bu becerilerin HEPSİ gereklidir (boş = beceri şartı yok). */
    val requiredSkills: Set<SkillId> = emptySet(),
    val minLevel: SkillLevel = SkillLevel.NOVICE,
    /** Doluysa yalnız bu roldeki vatandaş uygundur. */
    val roleId: RoleId? = null,
    /** Doluysa aynı ekipteki üye öncelik kazanır. */
    val teamId: TeamId? = null,
    val priority: Priority = Priority.NORMAL,
    /** Aynı anda kaç kişiye verilecek (çoklu atama). */
    val slots: Int = 1,
    /** Aynı kaynağı iki kişi aynı anda kullanamaz (ör. tek sunucu, tek kamera). */
    val resourceKey: String? = null,
    /** Bu işten ÖNCE bitmesi gereken işlerin id'leri (bağımlılık grafiği). */
    val dependsOn: Set<String> = emptySet(),
) {
    init { require(slots >= 1) { "slots en az 1 olmalı: $slots" } }
}

@Serializable
data class CandidateScore(
    val citizenId: CitizenId,
    val score: Int,
    val eligible: Boolean,
    val reasons: List<String> = emptyList(),
    val blockers: List<String> = emptyList(),
)

@Serializable
data class AssignDecision(
    val requestId: String,
    val assignees: List<CitizenId>,
    val ranked: List<CandidateScore>,
    val unfilled: Int,
    val note: String,
)

@Serializable
data class LoadRow(
    val citizenId: CitizenId,
    val name: String,
    val roleId: RoleId,
    val openTasks: Int,
    val capacity: Int,
    val status: CitizenStatus,
) {
    val ratio: Double? get() = if (capacity <= 0) null else openTasks.toDouble() / capacity
    val full: Boolean get() = openTasks >= capacity
}

object AssignEngine {

    const val ROLE_MATCH = 30
    const val TEAM_MATCH = 20
    const val SKILL_BASE = 10
    const val PER_LEVEL = 5
    const val IDLE_BONUS = 10
    const val ACTIVE_BONUS = 5
    const val ENERGY_HIGH = 10
    const val ENERGY_MID = 5
    const val LOAD_PENALTY = 10
    const val DISTRICT_BONUS = 5
    const val MIN_ENERGY = 20

    /** Tek adayın puanı ve engelleri. Saf fonksiyon. */
    fun evaluate(
        citizen: Citizen,
        request: AssignRequest,
        role: Role?,
        team: Team?,
        load: Int,
        maxConcurrent: Int,
        minEnergy: Int = MIN_ENERGY,
        policy: AssignmentPolicy = AssignmentPolicy.BALANCED,
    ): CandidateScore {
        val reasons = mutableListOf<String>()
        val blockers = mutableListOf<String>()
        var score = 0

        // ── engeller ──
        when (citizen.status) {
            CitizenStatus.OFFLINE -> blockers += "çevrimdışı"
            CitizenStatus.ON_LEAVE -> blockers += "izinli"
            CitizenStatus.EMERGENCY -> blockers += "acil durumda"
            else -> {}
        }
        if (citizen.energy.level < minEnergy) blockers += "enerji düşük (${citizen.energy.level} < $minEnergy)"
        if (load >= maxConcurrent) blockers += "yük tavanında ($load/$maxConcurrent)"

        // ── rol ──
        if (request.roleId != null) {
            if (citizen.roleId == request.roleId) {
                val pts = if (policy == AssignmentPolicy.ROLE_FIRST) ROLE_MATCH * 2 else ROLE_MATCH
                score += pts
                reasons += "rol eşleşti: ${request.roleId.value} (+$pts)"
            } else {
                blockers += "rol uyuşmuyor (${citizen.roleId.value} ≠ ${request.roleId.value})"
            }
        }

        // ── beceri ──
        if (request.requiredSkills.isNotEmpty()) {
            var covered = 0
            request.requiredSkills.forEach { skill ->
                val holding = citizen.skills[skill]
                when {
                    holding == null -> blockers += "beceri yok: ${skill.value}"
                    holding.level.rank < request.minLevel.rank ->
                        blockers += "beceri seviyesi düşük: ${skill.value} (${holding.level.name} < ${request.minLevel.name})"
                    else -> {
                        covered++
                        val base = SKILL_BASE + holding.level.rank * PER_LEVEL
                        val pts = if (policy == AssignmentPolicy.SKILLS_FIRST) base * 2 else base
                        score += pts
                        reasons += "beceri ${skill.value}=${holding.level.name} (+$pts)"
                    }
                }
            }
            if (covered == request.requiredSkills.size) reasons += "tüm beceriler karşılandı (${covered}/${request.requiredSkills.size})"
        }

        // ── ekip ──
        if (request.teamId != null && citizen.teamId == request.teamId) {
            score += TEAM_MATCH
            reasons += "aynı ekipte: ${request.teamId.value}"
        }

        // ── durum ve enerji ──
        when (citizen.status) {
            CitizenStatus.IDLE -> { score += IDLE_BONUS; reasons += "boşta (+$IDLE_BONUS)" }
            CitizenStatus.ACTIVE -> { score += ACTIVE_BONUS; reasons += "aktif (+$ACTIVE_BONUS)" }
            else -> {}
        }
        when {
            citizen.energy.level >= 60 -> { score += ENERGY_HIGH; reasons += "enerji yüksek (+$ENERGY_HIGH)" }
            citizen.energy.level >= 30 -> { score += ENERGY_MID; reasons += "enerji yeterli (+$ENERGY_MID)" }
        }

        // ── yük cezası: iş yükü arttıkça puan düşer (adil dağıtım) ──
        if (load > 0) {
            val penalty = load * LOAD_PENALTY * (if (policy == AssignmentPolicy.LEAST_LOADED) 2 else 1)
            score -= penalty
            reasons += "açık iş $load (−$penalty)"
        }

        // ── mahalle yakınlığı ──
        if (team != null && citizen.homeDistrict == team.districtId) {
            score += DISTRICT_BONUS
            reasons += "ekip mahallesinde (+$DISTRICT_BONUS)"
        }

        return CandidateScore(
            citizenId = citizen.id,
            score = score,
            eligible = blockers.isEmpty(),
            reasons = reasons,
            blockers = blockers,
        )
    }

    /**
     * Bütün nüfusu sırala. Sıra: uygunlar önce, puan yüksek önce, eşitlikte kimlik.
     * `loads`: açık iş sayısı (verilmezse 0).
     */
    fun rank(
        request: AssignRequest,
        citizens: Collection<Citizen>,
        roles: Map<RoleId, Role>,
        teams: Map<TeamId, Team>,
        loads: Map<CitizenId, Int> = emptyMap(),
        minEnergy: Int = MIN_ENERGY,
        policy: AssignmentPolicy = AssignmentPolicy.BALANCED,
        defaultMaxParallel: Int = 1,
    ): List<CandidateScore> {
        val team = request.teamId?.let { teams[it] }
        return citizens.map { c ->
            val role = roles[c.roleId]
            val max = role?.maxParallelTasks ?: defaultMaxParallel
            evaluate(c, request, role, team, loads[c.id] ?: 0, max, minEnergy, policy)
        }.sortedWith(
            compareByDescending<CandidateScore> { it.eligible }
                .thenByDescending { it.score }
                .thenBy { it.citizenId.value }
        )
    }

    /** Sıralamadan `slots` kişi seç. `unavailable` (şu an meşgul) atlanır. */
    fun decide(
        request: AssignRequest,
        ranked: List<CandidateScore>,
        unavailable: Set<CitizenId> = emptySet(),
    ): AssignDecision {
        val picked = ranked.asSequence()
            .filter { it.eligible && it.citizenId !in unavailable }
            .map { it.citizenId }
            .take(request.slots)
            .toList()
        val unfilled = request.slots - picked.size
        val note = when {
            picked.isEmpty() && ranked.isEmpty() -> "nüfus boş — aday yok"
            picked.isEmpty() -> "uygun aday yok: " + topBlockers(ranked)
            unfilled > 0 -> "${picked.size}/${request.slots} dolduruldu ($unfilled açık): " +
                if (ranked.any { it.blockers.isNotEmpty() }) topBlockers(ranked) else "yeterli uygun aday yok (nüfus ${ranked.size})"
            else -> "${picked.size} atama yapıldı"
        }
        return AssignDecision(request.id, picked, ranked, unfilled, note)
    }

    /** En sık engelleyici neden — "neden kimse uygun değil" sorusunun cevabı. */
    fun topBlockers(ranked: List<CandidateScore>, limit: Int = 3): String {
        val counts = mutableMapOf<String, Int>()
        ranked.forEach { sc -> sc.blockers.forEach { b -> counts[b] = (counts[b] ?: 0) + 1 } }
        if (counts.isEmpty()) return "engel kaydı yok"
        return counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit).joinToString("; ") { "${it.key} ×${it.value}" }
    }

    /**
     * Bir parti isteği TEK seferde dağıt: öncelik sırasıyla ilerler, her atama
     * yükü ve kaynağı günceller. Aynı `resourceKey` yalnız bir kişiye verilir.
     */
    fun assignAll(
        requests: List<AssignRequest>,
        citizens: Collection<Citizen>,
        roles: Map<RoleId, Role>,
        teams: Map<TeamId, Team>,
        initialLoads: Map<CitizenId, Int> = emptyMap(),
        minEnergy: Int = MIN_ENERGY,
        policy: AssignmentPolicy = AssignmentPolicy.BALANCED,
        defaultMaxParallel: Int = 1,
    ): List<AssignDecision> {
        val loads = initialLoads.toMutableMap()
        val takenResources = mutableSetOf<String>()
        val decisions = mutableListOf<AssignDecision>()
        requests.sortedWith(compareByDescending<AssignRequest> { it.priority.rank }.thenBy { it.id }).forEach { req ->
            val resourceBlocked = req.resourceKey != null && req.resourceKey in takenResources
            val ranked = rank(req, citizens, roles, teams, loads, minEnergy, policy, defaultMaxParallel)
            if (resourceBlocked) {
                decisions += AssignDecision(req.id, emptyList(), ranked, req.slots, "kaynak meşgul: ${req.resourceKey}")
                return@forEach
            }
            val decision = decide(req, ranked)
            decisions += decision
            decision.assignees.forEach { id -> loads[id] = (loads[id] ?: 0) + 1 }
            if (req.resourceKey != null && decision.assignees.isNotEmpty()) takenResources += req.resourceKey
        }
        return decisions
    }

    /** İş dağılımı tablosu: kimin kaç açık işi var, kapasitesi ne (yük dengesi). */
    fun distribution(
        citizens: Collection<Citizen>,
        roles: Map<RoleId, Role>,
        loads: Map<CitizenId, Int>,
        defaultMaxParallel: Int = 1,
    ): List<LoadRow> = citizens.map { c ->
        LoadRow(
            citizenId = c.id,
            name = c.name,
            roleId = c.roleId,
            openTasks = loads[c.id] ?: 0,
            capacity = roles[c.roleId]?.maxParallelTasks ?: defaultMaxParallel,
            status = c.status,
        )
    }.sortedWith(compareByDescending<LoadRow> { it.openTasks }.thenBy { it.citizenId.value })

    /** Bir beceriyi elinde tutan vatandaşlar (yedeklilik kontrolü için). */
    fun holders(skill: SkillId, citizens: Collection<Citizen>, minLevel: SkillLevel = SkillLevel.NOVICE): List<Citizen> =
        citizens.filter { it.hasSkill(skill, minLevel) }
}
