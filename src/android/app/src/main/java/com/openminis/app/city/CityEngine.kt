@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 06 · Motor (TEK simülasyon)
//  Kural: simülasyon mantığı YALNIZ burada. Başka dosya tick hesaplamaz.
//  tickOnce(now) saf fonksiyon → test edilebilir, saat enjekte edilebilir.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.*
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

// ─────────────────────────────────────────────────────────── durum ─────────

/** Şehrin tam anlık görüntüsü. Immutable — kalıcılığa doğrudan yazılır. */
@kotlinx.serialization.Serializable
data class CityState(
    val map: CityMap,
    val citizens: Map<CitizenId, Citizen> = emptyMap(),
    val teams: Map<TeamId, Team> = emptyMap(),
    val ledger: Ledger = Ledger.EMPTY,
    val work: Map<TaskId, WorkItem> = emptyMap(),
    val mcpHealthy: Map<McpServerId, Boolean> = emptyMap(),
    val tick: Long = 0,
    val savedAt: Instant? = null,
) {
    fun citizen(id: CitizenId): Citizen? = citizens[id]
    fun team(id: TeamId): Team? = teams[id]
    fun citizensOf(team: TeamId): List<Citizen> = citizens.values.filter { it.teamId == team }
    fun memberCount(): Int = citizens.size
}

enum class EngineStatus { STOPPED, RUNNING, PAUSED, FAILED }

@kotlinx.serialization.Serializable
data class StatusReport(
    val status: String,
    val tick: Long,
    val citizens: Int,
    val active: Int,
    val busy: Int,
    val offline: Int,
    val teams: Int,
    val activeTeams: Int,
    val mcpHealthy: Int,
    val mcpTotal: Int,
    val spentUsd: Double,
    val savedAt: Instant?,
) {
    fun markdown(): String = buildString {
        appendLine("## Şehir Durumu")
        appendLine()
        appendLine("| Ölçüm | Değer |")
        appendLine("|---|---|")
        appendLine("| Durum | $status |")
        appendLine("| Tick | $tick |")
        appendLine("| Vatandaş | $citizens (aktif $active · meşgul $busy · çevrimdışı $offline) |")
        appendLine("| Ekip | $teams (aktif $activeTeams) |")
        appendLine("| MCP sağlıklı | $mcpHealthy / $mcpTotal |")
        appendLine("| Harcama | $spentUsd USD |")
        appendLine("| Son kayıt | ${savedAt ?: "—"} |")
    }
}

// ─────────────────────────────────────────────────────────── motor ─────────

class CityEngine(
    val catalog: Catalog,
    /** Canlı yapılandırma: ayarlar değişince `config = ...` ile anında etki eder. */
    @Volatile var config: CityConfig,
    private val store: StateStore,
    private val sink: EventSink,
    private val clock: () -> Instant = { Instant.now() },
) {
    private val zone: ZoneId get() = ZoneId.of(config.timezone)

    val state: MutableStateFlow<CityState> = MutableStateFlow(initialState())

    private var enqueueSeq: Long = 0

    private val _status = MutableStateFlow(EngineStatus.STOPPED)
    val status: StateFlow<EngineStatus> = _status

    private val _events = MutableStateFlow<List<EventRecord>>(emptyList())
    val events: StateFlow<List<EventRecord>> = _events

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var loopJob: Job? = null
    private var backgroundJob: Job? = null
    private var saveJob: Job? = null

    // ── başlat / durdur ──

    suspend fun start(): Outcome<Unit> {
        if (_status.value == EngineStatus.RUNNING) return Outcome.Ok(Unit)
        return try {
            val restored = store.load()
            if (restored != null) {
                state.value = restored
                _events.value = sink.recent(200)
            } else {
                state.value = seedPopulation()
            }
            _status.value = EngineStatus.RUNNING
            loopJob = scope.launch { tickLoop() }
            if (config.backgroundEnabled) backgroundJob = scope.launch { backgroundLoop() }
            saveJob = scope.launch { saveLoop() }
            Outcome.Ok(Unit)
        } catch (e: Throwable) {
            _status.value = EngineStatus.FAILED
            Outcome.Err("START_FAILED", e.message ?: "başlatma hatası", e)
        }
    }

    suspend fun pause() {
        loopJob?.cancel()
        _status.value = EngineStatus.PAUSED
    }

    suspend fun resume() {
        if (_status.value != EngineStatus.PAUSED) return
        _status.value = EngineStatus.RUNNING
        loopJob = scope.launch { tickLoop() }
    }

    suspend fun stop(reason: String) {
        loopJob?.cancel(); backgroundJob?.cancel(); saveJob?.cancel()
        _status.value = EngineStatus.STOPPED
        persist()
        sink.append(listOf(EventRecord(0, clock(), "Stopped", null, null, reason)))
    }

    fun shutdown() { scope.cancel() }

    // ── döngüler ──

    private suspend fun tickLoop() {
        while (currentCoroutineContext().isActive) {
            val began = clock()
            val next = tickOnce(began)
            state.value = next
            val elapsed = Duration.between(began, clock()).toMillis()
            val wait = (config.tickMillis - elapsed).coerceAtLeast(0)
            if (wait > 0) delay(wait)
        }
    }

    private suspend fun backgroundLoop() {
        while (currentCoroutineContext().isActive) {
            delay(config.backgroundTickMillis)
            try {
                backgroundOnce(clock())
            } catch (e: Throwable) {
                push(EventRecord(0, clock(), "BackgroundError", null, null, e.message ?: "?"))
            }
        }
    }

    private suspend fun saveLoop() {
        while (currentCoroutineContext().isActive) {
            delay(config.autosaveMillis)
            persist()
        }
    }

    private suspend fun persist() {
        val snapshot = state.value.copy(savedAt = clock())
        state.value = snapshot
        try { store.save(snapshot) } catch (e: Throwable) { push(EventRecord(0, clock(), "SaveError", null, null, e.message ?: "?")) }
    }

    // ── saf tick: saat parametre, yan etki yok (olaylar yalnız toplanır) ──

    private val pending = mutableListOf<CityEvent>()
    private val workUpdates = mutableListOf<WorkItem>()

    /** Bir adım ilerlet ve yeni durumu döndür. Test buradan girer. */
    fun tickOnce(now: Instant): CityState {
        pending.clear()
        val s0 = state.value
        var citizens = s0.citizens
        var teams = s0.teams
        val ledger = s0.ledger
        var work = s0.work
        val hour = now.atZone(zone).hour

        // 1) aktif vatandaşlar
        citizens = citizens.mapValues { (_, c) -> advanceCitizen(c, now, hour) }

        // 1b) izindeki üyenin açık işi (ayar açıksa) kuyruğa geri konur — iş kaybolmaz
        if (config.reassignOnLeave) {
            citizens.values.filter { it.status == CitizenStatus.ON_LEAVE }.forEach { c ->
                work.values.filter { it.citizenId == c.id && it.open && it.state != WorkState.QUEUED }.forEach { w ->
                    work = work + (w.id to w.copy(state = WorkState.QUEUED, citizenId = null, startedAt = null, note = "izin: kuyruğa döndü"))
                    pending += CityEvent.Audit(now, c.id, "Reassign", w.id.value)
                }
            }
        }

        // 2) boşta olanlara iş ver: önce panodaki kuyruk, sonra üretilmiş iş.
        // Eşzamanlılık tavanı (ayar: concurrency.maxMembers / perTeam) burada gerçekten uygulanır:
        // çalışan (activity != null) sayısı tavana ulaştıysa yeni iş başlamaz — kesintisiz akış için
        // sıra bekleyenler kuyrukta kalır.
        val busyNow = citizens.values.filter { it.activity != null }
        val runningTotal = busyNow.size
        val runningByTeam = busyNow.mapNotNull { it.teamId }.groupingBy { it }.eachCount()
        val capTotal = if (config.maxConcurrentMembers > 0) (config.maxConcurrentMembers - runningTotal).coerceAtLeast(0) else Int.MAX_VALUE
        val idle = citizens.values.filter { it.activity == null && it.canWork && hour in it.workStartHour until it.workEndHour }
            .filter { c ->
                val teamCap = config.maxConcurrentPerTeam
                teamCap <= 0 || c.teamId == null || (runningByTeam[c.teamId] ?: 0) < teamCap
            }
            .take(minOf(config.maxTasksPerTick.coerceAtLeast(0), capTotal))
        val teamRunning = runningByTeam.toMutableMap()
        var globalStart = 0
        idle.forEach { c ->
            // [2026-12-17] Tavan döngü İÇİNDE de uygulanır: bu tick'te başlatılan üye
            // sayacı artırır. Yoksa perTeam=2 iken 3 boşta üye aynı tick'te 3 iş başlatırdı.
            if (config.maxConcurrentMembers > 0 && globalStart >= capTotal) return@forEach
            val tCap = config.maxConcurrentPerTeam
            if (tCap > 0 && c.teamId != null && (teamRunning[c.teamId] ?: 0) >= tCap) return@forEach
            val eligibility = work.values.filter { it.state == WorkState.QUEUED && (it.teamId == null || it.teamId == c.teamId) && (it.skill == null || c.hasSkill(it.skill)) }
            val queued = if (config.queuePolicy == "FIFO") eligibility.minByOrNull { it.createdAt }
                else eligibility.minByOrNull { -it.priority.rank }
            val started = startWork(c, now, queued)
            if (started != null) {
                citizens = citizens + (c.id to started.first)
                work = work + (started.second.id to started.second)
                globalStart++
                if (c.teamId != null) teamRunning[c.teamId] = (teamRunning[c.teamId] ?: 0) + 1
            }
        }

        // 3) ekip bütçesi taştıysa duraklat (ayar kapalıysa yalnız uyarı üretilir)
        teams = teams.mapValues { (_, t) ->
            val spent = ledger.total(team = t.id)
            if (!t.budget.allows(spent) && t.status == TeamStatus.ACTIVE && config.autoPauseOnBudget) {
                pending += CityEvent.BudgetAlert(now, t.id, spent.microUsd, t.budget.maxMicroUsd)
                t.withStatus(TeamStatus.PAUSED)
            } else t
        }

        // 4) yürütülen işlerde yapılan değişiklikler
        workUpdates.forEach { u -> work = work + (u.id to (work[u.id]?.let { old -> u.copy(createdAt = old.createdAt) } ?: u)) }
        workUpdates.clear()

        // 5) olayları kaydet
        pending.forEach { emit(it) }
        state.value = s0.copy(citizens = citizens, teams = teams, ledger = ledger, work = work, tick = s0.tick + 1)
        return state.value
    }

    private fun advanceCitizen(c: Citizen, now: Instant, hour: Int): Citizen {
        val act = c.activity

        // a) hedefe yürü
        val targetRoom = act?.targetRoom
        var moved = c
        if (targetRoom != null && c.room != targetRoom) {
            val walk = catalog.map.walk(c.room, targetRoom, config.movement.preferLift)
            if (walk.reachable && walk.path.size >= 2) {
                val hop = walk.path[1]
                moved = c.withRoom(hop, now).withStatus(CitizenStatus.BUSY)
                pending += CityEvent.Moved(now, c.id, c.room, hop)
            }
        } else if (act != null && c.status != CitizenStatus.BUSY) {
            moved = c.withStatus(CitizenStatus.BUSY)
        }

        // b) enerji
        val hours = config.tickMillis / 3_600_000.0
        val energy = when {
            act == null -> moved.energy.recovered(hours, config.energy, sleeping = false)
            act.type.isWork() && moved.room == act.targetRoom -> moved.energy.drained(hours, config.energy)
            act.type.isRecovery() -> moved.energy.recovered(hours, config.energy, sleeping = act.type == ActivityType.SLEEP)
            else -> moved.energy
        }
        var next = moved.withEnergy(energy)

        // c) iş süresi doldu mu
        if (act != null && act.overdue(now) && moved.room == act.targetRoom) {
            next = finishActivity(next, act, now, success = true)
        }
        // d) enerji bitti mi → dinlenmeye zorla
        if (act != null && act.type.isWork() && next.energy.level < config.energy.workFloor) {
            state.value.work[act.id]?.let { item ->
                workUpdates += item.copy(state = WorkState.BLOCKED, note = "enerji düşük")
            }
            next = next.withActivity(Activity(
                id = TaskId("rest-${next.id.value}-${now.toEpochMilli()}"),
                type = ActivityType.REST,
                description = "enerji düşük — dinlenme",
                targetRoom = next.homeRoom,
                priority = Priority.HIGH,
                startedAt = now,
                deadline = now.plusSeconds(1800),
            )).withStatus(CitizenStatus.IDLE)
            pending += CityEvent.ActivityBegan(now, next.id, next.activity!!)
        }
        return next
    }

    private fun finishActivity(c: Citizen, act: Activity, now: Instant, success: Boolean): Citizen {
        pending += CityEvent.ActivityEnded(now, c.id, act.id, success)
        state.value.work[act.id]?.let { item ->
            workUpdates += item.copy(
                state = if (success) WorkState.DONE else WorkState.BLOCKED,
                finishedAt = now,
                note = if (success) "tamamlandı" else "başarısız",
            )
        }
        return c.withActivity(null).withStatus(CitizenStatus.ACTIVE)
    }

    /** Kuyruğa iş koy ya da boştaki vatandaşa iş başlat. İkisi de aynı WorkItem'ı döndürür. */
    private fun startWork(c: Citizen, now: Instant, queued: WorkItem? = null): Pair<Citizen, WorkItem>? {
        val team = c.teamId?.let { state.value.teams[it] }
        val skill = queued?.skill ?: team?.skills?.firstOrNull { c.hasSkill(it) } ?: return null
        val room = catalog.map.findRoom(c.room, ActivityType.WORK) ?: return null
        val id = queued?.id ?: TaskId("work-${c.id.value}-${now.toEpochMilli()}")
        val act = Activity(
            id = id,
            type = ActivityType.WORK,
            description = queued?.title ?: "${skill.value} işi",
            targetRoom = room,
            priority = queued?.priority ?: Priority.NORMAL,
            startedAt = now,
            deadline = now.plusSeconds(3600),
            teamId = c.teamId,
        )
        pending += CityEvent.ActivityBegan(now, c.id, act)
        val item = (queued ?: WorkItem(
            id = id, title = act.description, state = WorkState.QUEUED,
            teamId = c.teamId, skill = skill, priority = Priority.NORMAL, createdAt = now,
        )).copy(state = WorkState.IN_PROGRESS, citizenId = c.id, startedAt = now)
        return c.withActivity(act).withStatus(CitizenStatus.BUSY) to item
    }

    // ── arka plan adımı: enerji toparlanma, bakım, MCP sağlık ──

    suspend fun backgroundOnce(now: Instant) {
        val s = state.value
        val hour = now.atZone(zone).hour

        // uyuyanlar toparlanır (uyku saati dışında kısa şekerleme)
        val citizens = s.citizens.mapValues { (_, c) ->
            if (c.activity?.type == ActivityType.SLEEP || hour in 23..23 || hour in 0..6) {
                c.withEnergy(c.energy.recovered(1.0, config.energy, sleeping = hour in 0..6))
            } else c
        }

        // bakım: büyük binalar için aylık
        val due = catalog.map.buildings.values.filter { it.kind in setOf(BuildingKind.UTILITY, BuildingKind.LAB) }
        due.forEach { b -> emit(CityEvent.MaintenanceDue(now, b.id, "planlı bakım")) }

        val health = catalog.mcp.filter { it.value.healthy }.keys.associateWith { true }
        state.value = state.value.copy(citizens = citizens, mcpHealthy = health)
        persist()
    }

    // ── dış API ──

    fun assign(taskId: TaskId, citizenId: CitizenId, type: ActivityType, description: String): Outcome<Unit> {
        val s = state.value
        val c = s.citizens[citizenId] ?: return Outcome.Err("NO_CITIZEN", "vatandaş yok: $citizenId")
        if (!c.canWork) return Outcome.Err("BUSY", "vatandaş müsait değil: ${c.status}")
        val room = catalog.map.findRoom(c.room, type) ?: return Outcome.Err("NO_ROOM", "uygun oda yok: $type")
        val act = Activity(taskId, type, description, room, Priority.NORMAL, clock(), null, emptySet(), c.teamId)
        state.value = s.copy(citizens = s.citizens + (citizenId to c.withActivity(act).withStatus(CitizenStatus.BUSY)))
        emit(CityEvent.ActivityBegan(clock(), citizenId, act))
        return Outcome.Ok(Unit)
    }

    /** Panoya yeni iş koy — bir sonraki tick uygun vatandaşa atar. */
    fun enqueue(
        team: TeamId?,
        title: String,
        skill: SkillId? = null,
        priority: Priority = Priority.NORMAL,
        dependsOn: Set<TaskId> = emptySet(),
    ): WorkItem {
        // Aynı milisaniyede art arda ekleme id çakıştırıyordu (ikinci iş birincinin üstüne yazılıyordu).
        enqueueSeq += 1
        val item = WorkItem(
            id = TaskId("user-${clock().toEpochMilli()}-${state.value.tick}-$enqueueSeq"),
            title = title, state = WorkState.QUEUED, teamId = team, skill = skill,
            priority = priority, createdAt = clock(), note = "kullanıcı", dependsOn = dependsOn,
        )
        state.value = state.value.copy(work = state.value.work + (item.id to item))
        emit(CityEvent.Audit(clock(), CitizenId("user"), "Enqueue", item.id.value + ": " + title))
        return item
    }

    /** Kullanıcının şehirde yaptığı eylem — olay defterine düşer. */
    fun postUser(action: String, detail: String) {
        emit(CityEvent.Audit(clock(), CitizenId("user"), action, detail))
    }

    fun report(): StatusReport {
        val s = state.value
        val citizens = s.citizens.values
        return StatusReport(
            status = _status.value.name,
            tick = s.tick,
            citizens = citizens.size,
            active = citizens.count { it.status == CitizenStatus.ACTIVE },
            busy = citizens.count { it.status == CitizenStatus.BUSY },
            offline = citizens.count { it.status == CitizenStatus.OFFLINE },
            teams = s.teams.size,
            activeTeams = s.teams.values.count { it.status == TeamStatus.ACTIVE },
            mcpHealthy = s.mcpHealthy.values.count { it },
            mcpTotal = catalog.mcp.size,
            spentUsd = s.ledger.total().usd,
            savedAt = s.savedAt,
        )
    }

    // ── yardımcılar ──

    private fun initialState() = CityState(
        map = catalog.map,
        mcpHealthy = catalog.mcp.mapValues { it.value.healthy },
    )

    /** Katalogdaki ekip planlarından ilk nüfus. Belirleyici (deterministik) id. */
    private fun seedPopulation(): CityState {
        val citizens = LinkedHashMap<CitizenId, Citizen>()
        val teams = LinkedHashMap<TeamId, Team>()

        catalog.teams.forEachIndexed { ti, plan ->
            val teamId = TeamId("team-${ti}-${plan.name.lowercase().replace(' ', '-')}")
            val memberIds = LinkedHashSet<CitizenId>()
            val rolesInTeam = listOf(plan.leader) + plan.members
            rolesInTeam.forEachIndexed { ri, roleId ->
                val role = catalog.roles[roleId] ?: return@forEachIndexed
                val id = CitizenId("cit-${ti}-${ri}-${role.id.value}")
                val home = catalog.map.districts[plan.district]?.let { d ->
                    catalog.map.roomsInDistrict(d.id).firstOrNull { it.type == RoomType.BEDROOM || it.type == RoomType.WORKSTATION }?.id
                } ?: catalog.map.rooms.keys.first()
                val skills = role.mustHaveSkills.associateWith { sk ->
                    SkillHolding(sk, if (sk in plan.skills) SkillLevel.PROFICIENT else SkillLevel.PRACTICED, certified = true)
                }
                citizens[id] = Citizen(
                    id = id,
                    name = "${role.name} ${ri + 1}",
                    roleId = role.id,
                    homeDistrict = plan.district,
                    homeRoom = home,
                    room = home,
                    skills = skills,
                    teamId = teamId,
                    status = CitizenStatus.ACTIVE,
                )
                memberIds += id
            }
            teams[teamId] = Team(
                id = teamId,
                name = plan.name,
                purpose = plan.purpose,
                districtId = plan.district,
                hqRoom = catalog.map.districts[plan.district]?.centerRoom ?: catalog.map.rooms.keys.first(),
                leaderId = memberIds.firstOrNull(),
                memberIds = memberIds,
                skills = plan.skills,
                mcpServers = plan.mcps,
                models = plan.models,
                budget = plan.budget,
                status = TeamStatus.ACTIVE,
            )
        }

        // Panoda başlangıç işleri: her ekip için 2 kuyruk satırı (kuyruk=QUEUED)
        val work = LinkedHashMap<TaskId, WorkItem>()
        teams.forEach { (teamId, team) ->
            team.skills.take(2).forEachIndexed { si, skill ->
                val id = TaskId("seed-${teamId.value}-$si")
                work[id] = WorkItem(
                    id = id,
                    title = "${skill.value} işi (${team.name})",
                    state = WorkState.QUEUED,
                    teamId = teamId,
                    skill = skill,
                    priority = if (si == 0) Priority.HIGH else Priority.NORMAL,
                    createdAt = clock(),
                )
            }
        }

        return CityState(
            map = catalog.map,
            citizens = citizens,
            teams = teams,
            work = work,
            mcpHealthy = catalog.mcp.mapValues { it.value.healthy },
        )
    }

    private fun emit(event: CityEvent) {
        val rec = event.toRecord(state.value.tick)
        push(rec)
        scope.launch { runCatching { sink.append(listOf(rec)) } }
    }

    private fun push(rec: EventRecord) {
        _events.value = (_events.value + rec).takeLast(config.eventHistoryLimit.coerceAtLeast(10))
    }
}

// ─────────────────────────────────────────────────────────── sözleşmeler ───

/** Kalıcılık sözleşmesi. Uygulaması 08'de. */
interface StateStore {
    suspend fun save(state: CityState)
    suspend fun load(): CityState?
}

/** Olay sözleşmesi. Uygulaması 08'de. */
interface EventSink {
    suspend fun append(records: List<EventRecord>)
    suspend fun recent(limit: Int): List<EventRecord>
    suspend fun find(type: String?, actor: String?, limit: Int): List<EventRecord>
}
