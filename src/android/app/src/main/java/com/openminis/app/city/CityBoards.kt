@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4.5 — 12 · İş panosu, toplantı, kamera, görünüm
//  Kural: bu dosya SAF Kotlin. Android/Compose bilmez. Test edilebilir.
//  Panolar CityState'ten TÜRETİLİR — ikinci bir kayıt tutulmaz (tek kaynak).
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.filter
import kotlinx.serialization.Serializable
import java.time.Instant

// ─────────────────────────────────────────────────────────── iş kaydı ──────

@Serializable
enum class WorkState { QUEUED, ASSIGNED, IN_PROGRESS, REVIEW, BLOCKED, DONE }

@Serializable
data class WorkItem(
    val id: TaskId,
    val title: String,
    val state: WorkState = WorkState.QUEUED,
    val teamId: TeamId? = null,
    val citizenId: CitizenId? = null,
    val skill: SkillId? = null,
    val priority: Priority = Priority.NORMAL,
    val createdAt: Instant = Instant.now(),
    val startedAt: Instant? = null,
    val finishedAt: Instant? = null,
    val note: String? = null,
    /** Bu işten ÖNCE DONE olması gereken işler (bağımlılık grafiği; v5 analizi bunu okur). */
    val dependsOn: Set<TaskId> = emptySet(),
) {
    val open: Boolean get() = state != WorkState.DONE
}

// ─────────────────────────────────────────────────────────── panolar ───────

data class BoardColumn(
    val id: String,
    val title: String,
    val state: WorkState? = null,
    val items: List<WorkItem>,
)

data class Board(
    val id: String,
    val title: String,
    val subtitle: String,
    val columns: List<BoardColumn>,
) {
    val itemCount: Int get() = columns.sumOf { it.items.size }
}

/** Panolar state'ten türetilir: ayrı tablo yok, çift kayıt yok. */
object BoardViews {

    private val STATUS_ORDER = listOf(
        WorkState.QUEUED, WorkState.ASSIGNED, WorkState.IN_PROGRESS, WorkState.REVIEW, WorkState.BLOCKED, WorkState.DONE,
    )

    private fun label(s: WorkState): String = when (s) {
        WorkState.QUEUED -> "Kuyruk"
        WorkState.ASSIGNED -> "Atandı"
        WorkState.IN_PROGRESS -> "İşlemde"
        WorkState.REVIEW -> "İnceleme"
        WorkState.BLOCKED -> "Engelli"
        WorkState.DONE -> "Bitti"
    }

    /** İş panosu: tüm işler durum sütunlarında. */
    fun statusBoard(work: Map<TaskId, WorkItem>): Board = Board(
        id = "status",
        title = "İş Panosu",
        subtitle = "${work.size} iş · durum sütunları",
        columns = STATUS_ORDER.map { st ->
            BoardColumn(st.name, label(st), st, work.values.filter { it.state == st }.sortedByDescending { it.priority.rank })
        },
    )

    /** Ekip panosu: tek ekibin işleri. */
    fun teamBoard(work: Map<TaskId, WorkItem>, team: Team): Board = Board(
        id = "team-${team.id.value}",
        title = "${team.name} Panosu",
        subtitle = "${team.size} kişi · ${team.status.name}",
        columns = STATUS_ORDER.map { st ->
            BoardColumn(st.name, label(st), st, work.values.filter { it.teamId == team.id && it.state == st })
        },
    )

    /** Dağıtım panosu: kime ne verildi (atanmamış dahil). */
    fun dispatchBoard(work: Map<TaskId, WorkItem>, citizens: Map<CitizenId, Citizen>): Board {
        val unassigned = work.values.filter { it.citizenId == null }.sortedByDescending { it.priority.rank }
        val byCitizen = work.values.filter { it.citizenId != null }
            .groupBy { it.citizenId!! }
            .map { (cid, items) ->
                val name = citizens[cid]?.name ?: cid.value
                BoardColumn(cid.value, name, null, items.sortedByDescending { it.priority.rank })
            }
            .sortedBy { it.title }
        return Board(
            id = "dispatch",
            title = "Dağıtım Panosu",
            subtitle = "${byCitizen.size} kişide iş var · ${unassigned.size} atanmamış",
            columns = listOf(BoardColumn("unassigned", "Atanmamış", null, unassigned)) + byCitizen,
        )
    }

    /** İşlem panosu: şu an yürüyen işler. */
    fun activeBoard(work: Map<TaskId, WorkItem>): Board = Board(
        id = "active",
        title = "İşlem Panosu",
        subtitle = "şu an yürüyen",
        columns = listOf(BoardColumn("running", "İşlemde", WorkState.IN_PROGRESS,
            work.values.filter { it.state == WorkState.IN_PROGRESS }.sortedByDescending { it.priority.rank })),
    )

    /** Bitiş panosu: tamamlananlar (en yeni üstte). */
    fun doneBoard(work: Map<TaskId, WorkItem>): Board = Board(
        id = "done",
        title = "Bitiş Panosu",
        subtitle = "${work.values.count { it.state == WorkState.DONE }} tamamlandı",
        columns = listOf(BoardColumn("done", "Bitti", WorkState.DONE,
            work.values.filter { it.state == WorkState.DONE }.sortedByDescending { it.finishedAt })),
    )

    /** Engelli + inceleme: dikkat isteyenler. */
    fun attentionBoard(work: Map<TaskId, WorkItem>): Board = Board(
        id = "attention",
        title = "Dikkat Panosu",
        subtitle = "engelli veya incelemede",
        columns = listOf(
            BoardColumn("blocked", "Engelli", WorkState.BLOCKED, work.values.filter { it.state == WorkState.BLOCKED }),
            BoardColumn("review", "İnceleme", WorkState.REVIEW, work.values.filter { it.state == WorkState.REVIEW }),
        ),
    )

    fun allBoards(state: CityState): List<Board> = listOf(
        statusBoard(state.work),
        activeBoard(state.work),
        doneBoard(state.work),
        attentionBoard(state.work),
        dispatchBoard(state.work, state.citizens),
    ) + state.teams.values.sortedBy { it.name }.map { teamBoard(state.work, it) }
}

// ─────────────────────────────────────────────────────────── toplantı ──────

data class Meeting(
    val roomId: RoomId,
    val roomName: String,
    val title: String,
    val participants: List<Citizen>,
    val startedAt: Instant?,
    val isLive: Boolean,
)

/** Canlı toplantılar: toplantı/salon odalarındaki mevcut oturumlar. */
object Meetings {

    fun live(state: CityState): List<Meeting> = state.map.rooms.values
        .filter { it.type == RoomType.HALL || it.type == RoomType.MEETING }
        .map { room ->
            val people = state.citizens.values.filter { it.room == room.id }
            val sitting = people.filter { it.activity?.type == ActivityType.MEETING }
            Meeting(
                roomId = room.id,
                roomName = room.name,
                title = sitting.firstOrNull()?.activity?.description ?: "${room.name} oturumu",
                participants = sitting.ifEmpty { people },
                startedAt = sitting.mapNotNull { it.activity?.startedAt }.minOrNull(),
                isLive = sitting.isNotEmpty(),
            )
        }
        .sortedWith(compareByDescending<Meeting> { it.isLive }.thenByDescending { it.participants.size })
}

// ─────────────────────────────────────────────────────────── kamera ────────

/**
 * Harita kamerası. Dünya koordinatı = odanın Point'i (metre).
 * `zoom` 1.0 = tüm harita ekrana sığar; sınırlar clamp edilir.
 */
@Serializable
data class Camera(
    val cx: Double = 0.0,
    val cy: Double = 0.0,
    val zoom: Float = 1f,
    val floor: Int? = null,
) {
    fun panned(dx: Double, dy: Double, bounds: WorldBounds) = copy(
        cx = (cx + dx).coerceIn(bounds.minX, bounds.maxX),
        cy = (cy + dy).coerceIn(bounds.minY, bounds.maxY),
    )

    fun zoomed(factor: Float) = copy(zoom = (zoom * factor).coerceIn(MIN_ZOOM, MAX_ZOOM))

    companion object {
        const val MIN_ZOOM = 0.5f
        const val MAX_ZOOM = 4.0f
    }
}

@Serializable
data class WorldBounds(val minX: Double, val minY: Double, val maxX: Double, val maxY: Double) {
    val width: Double get() = (maxX - minX).coerceAtLeast(1.0)
    val height: Double get() = (maxY - minY).coerceAtLeast(1.0)

    companion object {
        fun of(map: CityMap): WorldBounds {
            val pts = map.rooms.values.map { it.point }
            if (pts.isEmpty()) return WorldBounds(0.0, 0.0, 1.0, 1.0)
            return WorldBounds(
                pts.minOf { it.x } - 10.0, pts.minOf { it.y } - 10.0,
                pts.maxOf { it.x } + 10.0, pts.maxOf { it.y } + 10.0,
            )
        }
    }
}

/** Dünya → ekran dönüşümü. Tek yerde; test edilebilir (px yok, sadece normalize). */
class MapProjection(
    private val bounds: WorldBounds,
    private val viewWidth: Float,
    private val viewHeight: Float,
    private val camera: Camera,
) {
    private val baseScale = minOf(viewWidth / bounds.width.toFloat(), viewHeight / bounds.height.toFloat())
    val scale: Float get() = baseScale * camera.zoom

    fun toScreen(x: Double, y: Double): Pair<Float, Float> {
        val sx = viewWidth / 2f + ((x - camera.cx).toFloat() * scale)
        val sy = viewHeight / 2f + ((y - camera.cy).toFloat() * scale)
        return sx to sy
    }

    fun toScreen(p: Point): Pair<Float, Float> = toScreen(p.x, p.y)

    fun visible(point: Point): Boolean {
        val (sx, sy) = toScreen(point)
        return sx in -200f..(viewWidth + 200f) && sy in -200f..(viewHeight + 200f)
    }
}

// ─────────────────────────────────────────────────────────── görünüm ──────

data class Selection(
    val citizenId: CitizenId? = null,
    val roomId: RoomId? = null,
    val teamId: TeamId? = null,
)

/** UI'nin tek okuduğu anlık görüntü. Immutable. */
data class CityView(
    val state: CityState,
    val events: List<EventRecord>,
    val report: StatusReport,
    val selection: Selection = Selection(),
    val camera: Camera = Camera(),
    val presentRoom: RoomId? = null,
    val boards: List<Board> = emptyList(),
    val meetings: List<Meeting> = emptyList(),
) {
    val selectedCitizen: Citizen? get() = selection.citizenId?.let { state.citizens[it] }
    val selectedTeam: Team? get() = selection.teamId?.let { state.teams[it] }
    val selectedRoom: Room? get() = selection.roomId?.let { state.map.rooms[it] }

    /** Seçili vatandaşın olay geçmişi (son 20). */
    fun historyOf(citizen: CitizenId, limit: Int = 20): List<EventRecord> =
        events.filter { it.actor == citizen.value }.takeLast(limit)
}

/**
 * Denetleyici: motor + seçim + kamera + canlı görünüm.
 * UI yalnız bunu çağırır; motor API'sine dokunmaz.
 */
class CityController(
    val catalog: Catalog,
    val engine: CityEngine,
    scope: CoroutineScope,
) {
    val bounds: WorldBounds = WorldBounds.of(catalog.map)

    private val selection = MutableStateFlow(Selection())
    private val camera = MutableStateFlow(Camera(cx = (bounds.minX + bounds.maxX) / 2, cy = (bounds.minY + bounds.maxY) / 2))
    private val presence = MutableStateFlow<RoomId?>(null)

    val view: StateFlow<CityView> = combine(
        engine.state, engine.events, selection, camera, presence,
    ) { state, events, sel, cam, room ->
        CityView(
            state = state,
            events = events,
            report = snapshotReport(state),
            selection = sel,
            camera = cam,
            presentRoom = room,
            boards = BoardViews.allBoards(state),
            meetings = Meetings.live(state),
        )
    }.stateIn(scope, SharingStarted.WhileSubscribed(3_000), CityView(
        state = engine.state.value,
        events = engine.events.value,
        report = snapshotReport(engine.state.value),
        boards = BoardViews.allBoards(engine.state.value),
        meetings = Meetings.live(engine.state.value),
    ))

    /** Test/başlık için anlık kamera; akış (StateFlow) abonesi gerektirmez. */
    val currentCamera: Camera get() = camera.value
    val currentSelection: Selection get() = selection.value

    // ── seçim ──
    fun selectCitizen(id: CitizenId) { selection.value = Selection(citizenId = id) }
    fun selectRoom(id: RoomId) { selection.value = Selection(roomId = id) }
    fun selectTeam(id: TeamId) { selection.value = Selection(teamId = id) }
    fun clearSelection() { selection.value = Selection() }

    // ── kamera ──
    fun pan(dxWorld: Double, dyWorld: Double) { camera.value = camera.value.panned(-dxWorld, -dyWorld, bounds) }

    /** Sürükleme: ekran pikseli → dünya birimi (zoom'a göre). */
    fun panScreen(panX: Float, panY: Float, viewW: Float, viewH: Float) {
        val base = minOf(viewW / bounds.width.toFloat(), viewH / bounds.height.toFloat())
        val s = base * camera.value.zoom
        if (s <= 0f) return
        camera.value = camera.value.panned(-(panX / s).toDouble(), -(panY / s).toDouble(), bounds)
    }
    fun zoom(factor: Float) { camera.value = camera.value.zoomed(factor) }
    fun focusRoom(roomId: RoomId) {
        val room = catalog.map.rooms[roomId] ?: return
        camera.value = camera.value.copy(cx = room.point.x, cy = room.point.y, zoom = 2.0f, floor = room.floor)
    }
    fun focusCitizen(id: CitizenId) {
        val c = engine.state.value.citizens[id] ?: return
        selectCitizen(id)
        focusRoom(c.room)
    }
    fun setFloor(floor: Int?) { camera.value = camera.value.copy(floor = floor) }
    fun resetCamera() {
        camera.value = Camera(cx = (bounds.minX + bounds.maxX) / 2, cy = (bounds.minY + bounds.maxY) / 2)
    }

    // ── şehirde bulunma ──
    fun enterRoom(roomId: RoomId) {
        presence.value = roomId
        val name = catalog.map.rooms[roomId]?.name ?: roomId.value
        engine.postUser("EnterRoom", name)
    }
    fun leaveRoom() {
        val room = presence.value
        presence.value = null
        if (room != null) engine.postUser("LeaveRoom", room.value)
    }

    // ── eylemler ──
    fun enqueue(
        team: TeamId?, title: String, skill: SkillId? = null,
        priority: Priority = Priority.NORMAL, dependsOn: Set<TaskId> = emptySet(),
    ) {
        engine.enqueue(team, title, skill, priority, dependsOn)
    }

    fun assign(citizenId: CitizenId, title: String): Outcome<Unit> =
        engine.assign(TaskId("ui-${System.currentTimeMillis()}"), citizenId, ActivityType.WORK, title)

    private fun snapshotReport(state: CityState): StatusReport {
        val citizens = state.citizens.values
        return StatusReport(
            status = engine.status.value.name,
            tick = state.tick,
            citizens = citizens.size,
            active = citizens.count { it.status == CitizenStatus.ACTIVE },
            busy = citizens.count { it.status == CitizenStatus.BUSY },
            offline = citizens.count { it.status == CitizenStatus.OFFLINE },
            teams = state.teams.size,
            activeTeams = state.teams.values.count { it.status == TeamStatus.ACTIVE },
            mcpHealthy = state.mcpHealthy.values.count { it },
            mcpTotal = catalog.mcp.size,
            spentUsd = state.ledger.total().usd,
            savedAt = state.savedAt,
        )
    }
}
