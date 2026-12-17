// ============================================================================
//  OpenMinis City v5 — 27 · v5 durumu (tek yerden erişim + kalıcı anlık görüntü)
//  Kural: saf mantık 16–26'da; bu dosya yalnız DURUM tutar ve saf işlevlere
//  devreder. Aynı kural iki yerde yazılmaz. Anlık görüntü tek dosyaya atomik yazılır.
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.Serializable
import java.io.File
import java.time.Instant

// ─────────────────────────────────────────────────────────── anlık görüntü ──

/** Bir vatandaşla canlı konuşma satırı. `from` = "kullanıcı" ya da vatandaş id'si. */
@Serializable
data class ChatLine(val from: String, val text: String, val at: Instant)

@Serializable
data class V5Snapshot(
    val complaints: List<Complaint> = emptyList(),
    val settings: Map<String, SettingEntry> = emptyMap(),
    val concurrency: ConcurrencySettings = ConcurrencySettings.DEFAULT,
    val board: ProviderBoard = ProviderBoard(),
    val rooms: List<DeliberationRoom> = emptyList(),
    val multi: List<MultiModelSession> = emptyList(),
    /** Anahtar = vatandaş id'si (metin); değer = o üyeyle konuşma satırları. */
    val chats: Map<String, List<ChatLine>> = emptyMap(),
    val savedAt: Instant? = null,
)

interface V5Store {
    fun save(snapshot: V5Snapshot): Outcome<Unit>
    fun load(): Outcome<V5Snapshot>
}

/** Dosya deposu: tmp → rename atomik; bozuk dosya sessizce boş DÖNMEZ (Err). */
class FileV5Store(private val dir: File) : V5Store {
    init { dir.mkdirs() }
    private val file get() = File(dir, "v5.json")
    private val tmp get() = File(dir, "v5.json.tmp")

    override fun save(snapshot: V5Snapshot): Outcome<Unit> = runCatching {
        val text = cityJson.encodeToString(snapshot)
        tmp.writeText(text)
        if (!tmp.renameTo(file)) {
            file.delete()
            if (!tmp.renameTo(file)) error("rename başarısız: ${tmp.absolutePath} → ${file.absolutePath}")
        }
    }.fold({ Outcome.Ok(Unit) }, { e -> err("V5_SAVE_FAILED", "v5 durumu yazılamadı: ${e.message}", e) })

    override fun load(): Outcome<V5Snapshot> {
        if (!file.exists()) return Outcome.Ok(V5Snapshot())
        return runCatching { cityJson.decodeFromString<V5Snapshot>(file.readText()) }
            .fold({ Outcome.Ok(it) }, { e -> err("V5_LOAD_FAILED", "v5 durumu okunamadı (bozuk dosya): ${e.message}", e) })
    }
}

class MemoryV5Store(private var snap: V5Snapshot = V5Snapshot()) : V5Store {
    override fun save(snapshot: V5Snapshot): Outcome<Unit> { snap = snapshot; return Outcome.Ok(Unit) }
    override fun load(): Outcome<V5Snapshot> = Outcome.Ok(snap)
}

// ─────────────────────────────────────────────────────────── v5 durumu ─────

/**
 * v5 ekranlarının tek okuma/yazma noktası.
 * Motor/denetleyici v4'te; buradaki her eylem saf işlevi çağırır ve sonucu akışa yazar.
 */
class CityV5(
    val catalog: Catalog,
    val controller: CityController,
    val engine: CityEngine,
    private val scope: CoroutineScope,
    private val store: V5Store? = null,
) {
    val structure: CityStructure = InteriorBook.builtin(catalog.map)

    /** Bütün nüfusun avatarları — motor durumundan türetilir, ayrı tablo yok. */
    val avatars: StateFlow<Map<CitizenId, Avatar>> = engine.state
        .map { st -> AvatarBook.all(st.citizens.values, catalog.roles, st.teams) }
        .stateIn(scope, SharingStarted.WhileSubscribed(5_000), AvatarBook.all(engine.state.value.citizens.values, catalog.roles, engine.state.value.teams))

    private val _complaints = MutableStateFlow<List<Complaint>>(emptyList())
    val complaints: StateFlow<List<Complaint>> = _complaints.asStateFlow()

    private val _settings = MutableStateFlow<Map<String, SettingEntry>>(emptyMap())
    val settings: StateFlow<Map<String, SettingEntry>> = _settings.asStateFlow()

    private val _concurrency = MutableStateFlow(ConcurrencySettings.DEFAULT)
    val concurrency: StateFlow<ConcurrencySettings> = _concurrency.asStateFlow()

    private val _concurrencyNote = MutableStateFlow("")
    /** Son tavan değişikliğinin etki cümlesi (ekranda gösterilir). */
    val concurrencyNote: StateFlow<String> = _concurrencyNote.asStateFlow()

    private val _board = MutableStateFlow(ProviderBoard(models = ProviderBoardOps.seedModels()))
    val board: StateFlow<ProviderBoard> = _board.asStateFlow()

    private val _rooms = MutableStateFlow<List<DeliberationRoom>>(emptyList())
    val rooms: StateFlow<List<DeliberationRoom>> = _rooms.asStateFlow()

    private val _multi = MutableStateFlow<List<MultiModelSession>>(emptyList())
    val multi: StateFlow<List<MultiModelSession>> = _multi.asStateFlow()

    private val _report = MutableStateFlow<AnalysisReport?>(null)
    val report: StateFlow<AnalysisReport?> = _report.asStateFlow()

    /** Sohbet her vatandaş için en fazla bu kadar satır tutar (sınırsız büyüme yok). */
    private val chatLimit: Int = 200

    /** Her değişiklikten sonra diske yazar (depo varsa). Yazma hatası sessiz yutulmaz — son hata kaydında. */
    private val _lastPersistError = MutableStateFlow<String?>(null)
    val lastPersistError: StateFlow<String?> = _lastPersistError.asStateFlow()

    private fun autoPersist() {
        if (store == null) return
        if (!SettingsRuntime.autoSave(_settings.value)) return
        when (val r = persist()) {
            is Outcome.Ok -> _lastPersistError.value = null
            is Outcome.Err -> _lastPersistError.value = "${r.code}: ${r.message}"
        }
    }

    private val _chats = MutableStateFlow<Map<String, List<ChatLine>>>(emptyMap())
    /** Üye başına konuşma kaydı. Cevap uydurulmaz: yalnız `replyFrom` ile eklenir. */
    val chats: StateFlow<Map<String, List<ChatLine>>> = _chats.asStateFlow()

    private var seq = 0L
    private fun nextId(prefix: String): String = "$prefix-${System.currentTimeMillis()}-${seq++}"

    // ── kalıcılık ──

    fun snapshot(now: Instant = Instant.now()): V5Snapshot = V5Snapshot(
        complaints = _complaints.value,
        settings = _settings.value,
        concurrency = _concurrency.value,
        board = _board.value,
        rooms = _rooms.value,
        multi = _multi.value,
        chats = _chats.value,
        savedAt = now,
    )

    fun restore(s: V5Snapshot) {
        _complaints.value = s.complaints
        _settings.value = s.settings
        _concurrency.value = s.concurrency
        _board.value = s.board
        _rooms.value = s.rooms
        _multi.value = s.multi
        _chats.value = s.chats
    }

    fun loadFromStore(): Outcome<V5Snapshot> {
        val st = store ?: return Outcome.Ok(snapshot())
        return when (val r = st.load()) {
            is Outcome.Err -> r
            is Outcome.Ok -> { restore(r.value); applyRuntime(); r }
        }
    }

    fun persist(now: Instant = Instant.now()): Outcome<Unit> = store?.save(snapshot(now)) ?: Outcome.Ok(Unit)

    /** Ayarları motora/denetime uygular: config, çalışma saatleri, eşzamanlılık. */
    private fun applyRuntime() {
        engine.config = SettingsRuntime.toCityConfig(_settings.value, engine.config)
        engine.state.value = SettingsRuntime.withWorkHours(engine.state.value, _settings.value)
        _concurrency.value = SettingsRuntime.concurrencyFrom(_settings.value, _concurrency.value)
    }

    // ── şikayet masası ──

    fun submitComplaint(
        reporter: CitizenId, category: ComplaintCategory, severity: ComplaintSeverity,
        title: String, detail: String, against: String? = null, roomId: RoomId? = null,
        now: Instant = Instant.now(),
    ): Outcome<Complaint> {
        val anonymous = reporter.value == "anonim" && SettingsBook.bool(_settings.value, "complaints.allowAnonymous")
        if (!anonymous && engine.state.value.citizen(reporter) == null) return err("CITIZEN_NOT_FOUND", "başvuran vatandaş yok: ${reporter.value}")
        val requireDetail = if (_settings.value.containsKey("complaints.requireDetail")) SettingsBook.bool(_settings.value, "complaints.requireDetail") else true
        val r = ComplaintDesk.submit(reporter, category, severity, title, detail, against, roomId, now,
            ComplaintDesk.nextId(_complaints.value), requireDetail = requireDetail)
        if (r is Outcome.Ok) { _complaints.value = _complaints.value + r.value; log(3, "şikayet açıldı: ${r.value.id}"); autoPersist() }
        return r
    }

    private fun updateComplaint(id: String, now: Instant = Instant.now(), change: (Complaint) -> Outcome<Complaint>): Outcome<Complaint> {
        val current = _complaints.value.firstOrNull { it.id == id } ?: return err("COMPLAINT_NOT_FOUND", "şikayet yok: $id")
        val r = change(current)
        if (r is Outcome.Ok) { _complaints.value = _complaints.value.map { if (it.id == id) r.value else it }; autoPersist() }
        return r
    }

    fun triageComplaint(id: String, by: String, note: String, severity: ComplaintSeverity? = null, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.triage(it, by, note, severity, now) }

    fun assignComplaint(id: String, assignee: CitizenId, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.assign(it, assignee, by, note, now) }

    fun reviewComplaint(id: String, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.startReview(it, by, note, now) }

    fun escalateComplaint(id: String, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.escalate(it, by, note, now) }

    fun resolveComplaint(id: String, by: String, resolution: String, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.resolve(it, by, resolution, now) }

    fun rejectComplaint(id: String, by: String, reason: String, now: Instant = Instant.now()): Outcome<Complaint> =
        updateComplaint(id, now) { ComplaintDesk.reject(it, by, reason, now) }

    fun complaintStats(now: Instant = Instant.now()): ComplaintStats = ComplaintDesk.stats(_complaints.value, now)

    // ── ayarlar ──

    fun setSetting(key: String, raw: String, now: Instant = Instant.now()): Outcome<SettingEntry> =
        when (val r = SettingsBook.put(_settings.value, key, raw, now)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                _settings.value = r.value
                // Ayar değişince çalışma zamanı türetilir (config, çalışma saatleri, eşzamanlılık).
                applyRuntime()
                autoPersist()
                Outcome.Ok(r.value.getValue(key))
            }
        }

    fun resetSetting(key: String): Map<String, SettingEntry> {
        _settings.value = SettingsBook.reset(_settings.value, key)
        applyRuntime()
        autoPersist()
        return _settings.value
    }


    /** ConcurrencySettings → ayar haritası (tek yön: durum → ayar). */
    private fun writeConcurrencySettings(c: ConcurrencySettings) {
        val now = Instant.now()
        fun put(m: Map<String, SettingEntry>, k: String, v: String): Map<String, SettingEntry> =
            when (val r = SettingsBook.put(m, k, v, now)) {
                is Outcome.Ok -> r.value
                is Outcome.Err -> m
            }
        var m = _settings.value
        m = put(m, "concurrency.maxMembers", c.maxConcurrentMembers.toString())
        m = put(m, "concurrency.perTeam", c.maxConcurrentPerTeam.toString())
        m = put(m, "concurrency.perProvider", c.maxConcurrentPerProvider.toString())
        m = put(m, "concurrency.maxQueued", c.maxQueued.toString())
        m = put(m, "concurrency.queuePolicy", c.queuePolicy.name)
        _settings.value = m
    }

    fun setting(key: String): String = SettingsBook.get(_settings.value, key)

    // ── eşzamanlılık ──

    fun setMaxConcurrent(newMax: Int, now: Instant = Instant.now()): Outcome<ConcurrencySettings> {
        val old = _concurrency.value
        return when (val r = ConcurrencyGate.withMax(old, newMax)) {
            is Outcome.Err -> r
            is Outcome.Ok -> {
                val running = engine.state.value.work.values.count { it.state == WorkState.IN_PROGRESS }
                val queued = engine.state.value.work.values.count { it.state == WorkState.QUEUED }
                _concurrencyNote.value = ConcurrencyGate.effect(old, r.value, running, queued)
                _concurrency.value = r.value
                writeConcurrencySettings(r.value)
                engine.config = SettingsRuntime.toCityConfig(_settings.value, engine.config)
                autoPersist()
                r
            }
        }
    }

    fun setQueuePolicy(policy: QueuePolicy): Outcome<ConcurrencySettings> {
        val next = _concurrency.value.copy(queuePolicy = policy)
        val bad = next.validate()
        if (bad.isNotEmpty()) return err("CONCURRENCY_INVALID", bad.joinToString("; "))
        _concurrency.value = next
        writeConcurrencySettings(next)
        engine.config = SettingsRuntime.toCityConfig(_settings.value, engine.config)
        autoPersist()
        return Outcome.Ok(next)
    }

    // ── sağlayıcı panosu ──

    private fun updateBoard(change: (ProviderBoard) -> Outcome<ProviderBoard>): Outcome<ProviderBoard> {
        val r = change(_board.value)
        if (r is Outcome.Ok) { _board.value = r.value; autoPersist() }
        return r
    }

    fun addAccount(account: ProviderAccount): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.addAccount(it, account) }
    fun setAccountEnabled(accountId: String, enabled: Boolean): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.setAccountEnabled(it, accountId, enabled) }
    fun addModel(card: ModelCard): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.addModel(it, card) }
    fun removeModel(id: ModelId): Outcome<ProviderBoard> = updateBoard { Outcome.Ok(ProviderBoardOps.removeModel(it, id)) }
    fun selectModel(accountId: String, modelId: ModelId): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.select(it, accountId, modelId) }
    fun deselectModel(seat: Seat): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.deselect(it, seat) }
    fun assignModel(citizen: CitizenId, seat: Seat): Outcome<ProviderBoard> {
        val single = _settings.value.containsKey("models.requireSingleAccountPerMember") &&
            SettingsBook.bool(_settings.value, "models.requireSingleAccountPerMember")
        return updateBoard { ProviderBoardOps.assign(it, citizen, seat, singlePerMember = single) }
    }

    /** Model listesi: ekran filtreleri ayarlardan gelir (showOnlySelected, useFreeFirst). */
    fun models(query: String = "", provider: ProviderKind? = null, capability: ModelCapability? = null, selectedOnlyOverride: Boolean? = null): List<ModelCard> {
        val selOnly = selectedOnlyOverride ?: (SettingsBook.bool(_settings.value, "models.showOnlySelected"))
        val freeFirst = SettingsBook.bool(_settings.value, "models.useFreeFirst")
        val list = ProviderBoardOps.listModels(_board.value, query, provider, capability, freeOnly = false, selectedOnly = selOnly, freeFirst = freeFirst)
        return list
    }

    fun overloadThreshold(): Int = SettingsBook.int(_settings.value, "models.overloadWarning").takeIf { it > 0 } ?: 3
    fun defaultPurpose(): ModelPurpose =
        runCatching { ModelPurpose.valueOf(SettingsBook.get(_settings.value, "models.defaultPurpose")) }.getOrNull() ?: ModelPurpose.REASONING
    fun probeTimeoutSeconds(): Int = SettingsBook.int(_settings.value, "models.probeTimeoutSeconds").takeIf { it > 0 } ?: 10
    fun minEnergyToWork(): Int = SettingsRuntime.minEnergyToWork(_settings.value)
    fun assignmentPolicy(): AssignmentPolicy = SettingsRuntime.assignmentPolicy(_settings.value)
    fun defaultMaxParallel(): Int = SettingsRuntime.defaultMaxParallel(_settings.value)

    /** Ayar: adv.logLevel — 3=bilgi, 4=ayrıntı; olay defterine "Log" düşer. */
    fun log(level: Int, message: String) {
        if (logLevel() >= level) engine.postUser("Log", message)
    }
    fun unassignModel(citizen: CitizenId, seat: Seat): Outcome<ProviderBoard> = updateBoard { ProviderBoardOps.unassign(it, citizen, seat) }
    fun annotateModel(id: ModelId, healthy: Boolean? = null, contextWindow: Int? = null, freeTier: Tier? = null, source: String? = null): Outcome<ProviderBoard> =
        updateBoard { ProviderBoardOps.annotateModel(it, id, contextWindow = contextWindow, freeTier = freeTier, healthy = healthy, source = source) }

    // ── odalar (konsey, tartışma, planlama, çift beyin) ──

    private fun putRoom(r: Outcome<DeliberationRoom>): Outcome<DeliberationRoom> {
        if (r is Outcome.Ok) {
            val room = r.value
            _rooms.value = _rooms.value.filterNot { it.id == room.id } + room
            autoPersist()
        }
        return r
    }

    private fun updateRoom(id: String, change: (DeliberationRoom) -> Outcome<DeliberationRoom>): Outcome<DeliberationRoom> {
        val current = _rooms.value.firstOrNull { it.id == id } ?: return err("ROOM_NOT_FOUND", "oda yok: $id")
        return putRoom(change(current))
    }

    fun openCouncil(title: String, topic: String, members: List<RoomSeat>, chair: RoomSeat, now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        RoomProtocol.council(nextId("council"), title, topic, members, chair, now).let { r -> putRoom(if (r is Outcome.Ok) RoomProtocol.open(r.value, now) else r) }

    fun openDebate(title: String, topic: String, affirmative: RoomSeat, negative: RoomSeat, judge: RoomSeat? = null, now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        RoomProtocol.debate(nextId("debate"), title, topic, affirmative, negative, judge, now).let { r -> putRoom(if (r is Outcome.Ok) RoomProtocol.open(r.value, now) else r) }

    fun openPlanning(title: String, topic: String, planner: RoomSeat, reviewers: List<RoomSeat> = emptyList(), now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        RoomProtocol.planning(nextId("plan"), title, topic, planner, reviewers, now).let { r -> putRoom(if (r is Outcome.Ok) RoomProtocol.open(r.value, now) else r) }

    fun openDualBrain(title: String, topic: String, proposer: RoomSeat, critic: RoomSeat, maxRounds: Int? = null, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val rounds = maxRounds ?: SettingsBook.int(_settings.value, "rooms.maxRounds").takeIf { it > 0 } ?: 3
        return RoomProtocol.dualBrain(nextId("dual"), title, topic, proposer, critic, rounds, now)
            .let { r -> putRoom(if (r is Outcome.Ok) RoomProtocol.open(r.value, now) else r) }
    }

    fun speakInRoom(roomId: String, speaker: String, text: String, evidence: String? = null, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val r = updateRoom(roomId) { RoomProtocol.speak(it, speaker, text, evidence, now) }
        if (r is Outcome.Ok && SettingsBook.bool(_settings.value, "rooms.saveTranscript")) {
            engine.postUser("RoomTalk", "${r.value.title} · $speaker: ${text.take(120)}")
        }
        return r
    }

    fun advanceRoom(roomId: String, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val q = SettingsBook.int(_settings.value, "rooms.voteQuorumPercent")
        val quorum = if (q > 0) q else 50
        return updateRoom(roomId) { RoomProtocol.advance(it, quorumPercent = quorum, now = now) }
    }

    fun voteInRoom(roomId: String, voter: String, choice: VoteChoice, reason: String = "", now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        updateRoom(roomId) { RoomProtocol.vote(it, voter, choice, reason, now) }

    fun decideRoom(roomId: String, decision: String, now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        updateRoom(roomId) { RoomProtocol.decide(it, decision, now) }

    fun closeRoom(roomId: String, now: Instant = Instant.now()): Outcome<DeliberationRoom> =
        updateRoom(roomId) { RoomProtocol.close(it, now) }

    // ── çoklu model odası ──

    private fun putMulti(r: Outcome<MultiModelSession>): Outcome<MultiModelSession> {
        if (r is Outcome.Ok) {
            val me = r.value
            _multi.value = _multi.value.filterNot { it.id == me.id } + me
            autoPersist()
        }
        return r
    }

    private fun updateMulti(id: String, change: (MultiModelSession) -> Outcome<MultiModelSession>): Outcome<MultiModelSession> {
        val current = _multi.value.firstOrNull { it.id == id } ?: return err("MM_NOT_FOUND", "oturum yok: $id")
        return putMulti(change(current))
    }

    fun startMulti(topic: String, slots: List<MultiSlot>, maxRounds: Int? = null, judge: MultiSlot? = null, now: Instant = Instant.now()): Outcome<MultiModelSession> {
        val rounds = maxRounds ?: SettingsBook.int(_settings.value, "rooms.maxRounds").takeIf { it > 0 } ?: 3
        return putMulti(MultiModelEngine.start(nextId("multi"), topic, slots, rounds, judge, now))
    }

    fun multiDraft(sessionId: String, seatKey: String, text: String, evidence: String? = null, selfScore: Int? = null, now: Instant = Instant.now()): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.submitDraft(it, seatKey, text, evidence, selfScore, now, strict = evidenceStrict()) }

    fun multiReview(sessionId: String, reviewerSeat: String, targetSeat: String, verdict: ReviewVerdict, critique: String, score: Int? = null, now: Instant = Instant.now()): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.review(it, reviewerSeat, targetSeat, verdict, critique, score, now) }

    fun multiRevision(sessionId: String, seatKey: String, text: String, evidence: String? = null, now: Instant = Instant.now()): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.submitRevision(it, seatKey, text, evidence, now, strict = evidenceStrict()) }

    fun multiJudge(sessionId: String, verdict: ReviewVerdict, judgement: String, evidence: String, now: Instant = Instant.now()): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.judge(it, verdict, judgement, evidence, now, strict = evidenceStrict()) }

    fun multiAdvance(sessionId: String, now: Instant = Instant.now()): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.advance(it, now) }

    fun multiFinalize(sessionId: String, consensus: String, evidence: String, now: Instant = Instant.now()): Outcome<MultiModelSession> {
        val r = updateMulti(sessionId) { MultiModelEngine.finalize(it, consensus, evidence, now, strict = evidenceStrict()) }
        // Ayar: rooms.autoCloseOnConsensus → ortak karar yazılınca oturum kendiliğinden kapanır.
        if (r is Outcome.Ok && SettingsBook.bool(_settings.value, "rooms.autoCloseOnConsensus")) {
            return updateMulti(sessionId) { MultiModelEngine.advance(it, now) }
        }
        return r
    }

    fun multiAsk(sessionId: String, text: String): Outcome<MultiModelSession> =
        updateMulti(sessionId) { MultiModelEngine.ask(it, text) }

    // ── analiz ──

    fun runAudit(requests: List<AssignRequest> = emptyList(), now: Instant = Instant.now()): AnalysisReport {
        // Panodaki işlerin dependsOn alanı gerçek bağımlılık grafiğine dönüşür (ekran girişi buradan gelir).
        val derived = engine.state.value.work.values.map { w ->
            AssignRequest(id = w.id.value, title = w.title, priority = w.priority,
                dependsOn = w.dependsOn.map { it.value }.toSet())
        }
        val allRequests = (derived + requests).distinctBy { it.id }
        sweepComplaints(now)
        val sla = SettingsBook.int(_settings.value, "complaints.defaultSla").takeIf { it > 0 } ?: 48
        val rep = SystemAudit.audit(
            AuditInput(
                catalog = catalog,
                state = engine.state.value,
                board = _board.value,
                concurrency = _concurrency.value,
                requests = allRequests,
                complaints = _complaints.value,
                now = now,
                slaHours = sla,
            )
        )
        _report.value = rep
        return rep
    }

    // ── üye sohbeti (canlı konuşma) ──

    fun chatFor(citizen: CitizenId): List<ChatLine> = _chats.value[citizen.value] ?: emptyList()

    /** Kullanıcı üyeye yazar. Kayıt düşer; cevabı model köprüsü `replyFrom` ile ekler. */
    fun sayTo(citizen: CitizenId, text: String, at: Instant = Instant.now()): Outcome<ChatLine> {
        if (text.isBlank()) return err("CHAT_EMPTY", "mesaj boş olamaz")
        if (engine.state.value.citizen(citizen) == null) return err("CITIZEN_NOT_FOUND", "vatandaş yok: ${citizen.value}")
        val line = ChatLine("kullanıcı", text.trim(), at)
        val next = ((_chats.value[citizen.value] ?: emptyList()) + line).takeLast(chatLimit)
        _chats.value = _chats.value + (citizen.value to next)
        log(4, "sohbet: ${citizen.value} ← ${line.text.take(60)}")
        autoPersist()
        return Outcome.Ok(line)
    }

    /** Üyenin cevabı (ModelRouter köprüsü çağırır). Boş cevap kabul edilmez. */
    fun replyFrom(citizen: CitizenId, text: String, at: Instant = Instant.now()): Outcome<ChatLine> {
        if (text.isBlank()) return err("CHAT_EMPTY", "cevap boş olamaz")
        if (engine.state.value.citizen(citizen) == null) return err("CITIZEN_NOT_FOUND", "vatandaş yok: ${citizen.value}")
        val line = ChatLine(citizen.value, text.trim(), at)
        val next = ((_chats.value[citizen.value] ?: emptyList()) + line).takeLast(chatLimit)
        _chats.value = _chats.value + (citizen.value to next)
        autoPersist()
        return Outcome.Ok(line)
    }

    // ── bildirimler (türetilir, kayıt tutulmaz) ──

    fun notifications(now: Instant = Instant.now()): List<CityNotice> = NotificationBook.planWith(
        state = engine.state.value,
        complaints = _complaints.value,
        board = _board.value,
        rooms = _rooms.value,
        multi = _multi.value,
        settings = _settings.value,
        now = now,
    )

    // ── şikayet taraması: escalateAfter ayarına göre otomatik yükseltme ──

    /** Ayar: complaints.escalateAfter (0 = kapalı). Açık kalan şikayeti yükseltir. */
    fun sweepComplaints(now: Instant = Instant.now()): List<Complaint> {
        val afterSec = SettingsBook.int(_settings.value, "complaints.escalateAfter")
        if (afterSec <= 0) return emptyList()
        val escalated = mutableListOf<Complaint>()
        _complaints.value = _complaints.value.map { c ->
            if (c.open && c.status in setOf(ComplaintStatus.NEW, ComplaintStatus.TRIAGED, ComplaintStatus.ASSIGNED, ComplaintStatus.IN_REVIEW) &&
                c.ageMillis(now) > afterSec * 1000L) {
                val r = ComplaintDesk.escalate(c, "sistem", "otomatik yükseltme: ${afterSec} sn eşiği", now)
                if (r is Outcome.Ok) { escalated += r.value; r.value } else c
            } else c
        }
        if (escalated.isNotEmpty()) autoPersist()
        return escalated
    }

    // ── sağlayıcı yoklaması (yerel: ortam değişkeni varlığı) ──

    /** Ayar: models.probeOnStart. Anahtarı tanımsız hesabın modelleri healthy=false olur. */
    fun probeAccounts(envNames: Set<String> = System.getenv().keys): List<String> {
        val (next, missing) = ProviderProbe.probe(_board.value, envNames)
        if (next != _board.value) { _board.value = next; autoPersist() }
        return missing
    }

    // ── ekran bayrakları (ayarlardan) ──

    fun avatarShowEmblem(): Boolean = SettingsRuntime.avatarShowEmblem(_settings.value)
    fun avatarShowRing(): Boolean = SettingsRuntime.avatarShowRing(_settings.value)
    fun motionEnabled(): Boolean = SettingsRuntime.motionEnabled(_settings.value)
    fun strictEvidence(): Boolean = SettingsRuntime.strictEvidence(_settings.value)

    /** Ayar: rooms.requireEvidence — odada kanıt zorunlu mu. */
    fun roomRequiresEvidence(): Boolean =
        if (_settings.value.containsKey("rooms.requireEvidence")) SettingsBook.bool(_settings.value, "rooms.requireEvidence") else true

    /** Odada kanıtın zorunlu olup olmadığı: iki ayarın VE'si (ikisi de açık olmalı). */
    private fun evidenceStrict(): Boolean = strictEvidence() && roomRequiresEvidence()
    fun showInteriors(): Boolean = SettingsRuntime.showInteriors(_settings.value)
    fun showRoomNames(): Boolean = SettingsRuntime.showRoomNames(_settings.value)
    fun showFloorLabels(): Boolean = SettingsRuntime.showFloorLabels(_settings.value)
    fun debugOverlay(): Boolean = SettingsRuntime.debugOverlay(_settings.value)
    fun showOnboarding(): Boolean = SettingsRuntime.showOnboarding(_settings.value)
    fun fontScale(): Float = SettingsRuntime.fontScale(_settings.value)
    fun theme(): String = SettingsRuntime.theme(_settings.value)
    fun dateFormat(): String = SettingsBook.get(_settings.value, "gen.dateFormat")
    fun formatTime(at: Instant): String = SettingsRuntime.formatTime(at, _settings.value)
    fun label(tr: String, en: String): String = SettingsRuntime.t(_settings.value, tr, en)
    fun logLevel(): Int = SettingsRuntime.logLevel(_settings.value)

    /** Ayar: data.exportOnClose → anlık görüntünün dışa aktarım metni (json). */
    fun exportSnapshot(now: Instant = Instant.now()): Outcome<String> =
        runCatching { cityJson.encodeToString(snapshot(now)) }
            .fold({ Outcome.Ok(it) }, { e -> err("EXPORT_FAILED", "dışa aktarım başarısız: ${e.message}", e) })

    // ── iç mekân etkileşimi (motora işler) ──

    /**
     * Nesneyle etkileşim: kural denetimi InteriorBook'ta, sonucun MOTORA işlenmesi burada.
     * Enerji vatandaşın kopyasına yazılır (immutable), olay defterine kullanıcı eylemi düşer.
     */
    fun interact(obj: InteractiveObject, action: ObjectAction, citizen: CitizenId, now: Instant = Instant.now()): Outcome<InteractionResult> {
        val c = engine.state.value.citizen(citizen) ?: return err("CITIZEN_NOT_FOUND", "vatandaş yok: ${citizen.value}")
        val r = InteriorBook.interact(obj, action, c, now)
        if (r is Outcome.Ok) {
            val after = r.value.energyAfter
            val updated = c.withEnergy(EnergyLevel.of(after, c.energy.max))
            val st = engine.state.value
            engine.state.value = st.copy(citizens = st.citizens + (citizen to updated))
            engine.postUser("Interact", "${obj.name}: ${action.name.lowercase()} (${c.name}, enerji ${c.energy.level}→$after)")
        }
        return r
    }

    /** Bir odadaki nesneyi eylemle çalıştır: o odadaki ilk uygun vatandaş. */
    fun interactInRoom(roomId: RoomId, obj: InteractiveObject, action: ObjectAction, now: Instant = Instant.now()): Outcome<InteractionResult> {
        val who = engine.state.value.citizens.values.firstOrNull { it.room == roomId }
            ?: return err("NO_CITIZEN_IN_ROOM", "odada vatandaş yok: ${roomId.value}")
        return interact(obj, action, who.id, now)
    }

    // ── iç mekân (şehirde gezme) ──

    fun objectsIn(roomId: RoomId): List<InteractiveObject> {
        val room = catalog.map.rooms[roomId] ?: return emptyList()
        return InteriorBook.objectsFor(room.type)
    }

    fun homeTemplateOf(lot: HouseLot): HomeTemplate? = structure.homeTemplate(lot.homeTemplateId)

    /** Bir odanın mahalle/blok/arsa bilgisi (bilinmiyorsa null — uydurma adres yok). */
    fun neighborhoodOf(roomId: RoomId): Neighborhood? {
        val room = catalog.map.rooms[roomId] ?: return null
        val building = catalog.map.buildings[room.buildingId] ?: return null
        return structure.neighborhoods.firstOrNull { it.districtId == building.districtId }
    }
}
