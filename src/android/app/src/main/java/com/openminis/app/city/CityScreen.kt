// ============================================================================
//  OpenMinis City — Ekran (uygulama arayüzü)
//  Kural: ekran yalnız CityV5 durumunu okur, saf işlevleri çağırır; hesap yapmaz.
//  Metinler stringResource (values + values-tr), renkler MaterialTheme'den.
//  Veri: TeamStore + ProviderConfig + TaskStore (CityApp.build).
// ============================================================================
@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.city

import kotlin.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.openminis.app.R
import com.openminis.app.ui.common.rememberIo
import com.openminis.app.ui.common.statusLine
import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.settings.SettingsScaffold

private const val TAB_COUNT = 11

@Composable
private fun CityChip(text: String, selected: Boolean = false, onClick: () -> Unit) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Box(
        modifier = Modifier
            .padding(end = 6.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClickLabel = text, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(text, fontSize = 12.sp, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CityTiny(text: String) {
    if (text.isNotBlank()) Text(text, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun CityRingBox(avatar: Avatar, size: Int = 36) {
    Box(
        modifier = Modifier
            .size(size.dp)
            .clip(CircleShape)
            .background(Color(avatar.primaryArgb)),
        contentAlignment = Alignment.Center,
    ) {
        Text(avatar.glyph, fontSize = (size / 2.5).sp)
    }
}

@Composable
fun CityScreen(onBack: () -> Unit, onOpenClassic: (() -> Unit)? = null) {
    val context = LocalContext.current
    // [2026-12-16] Şehir ekranı Ekip girişi oldu: CityApp.build diskten okur
    // (TeamStore, TaskStore, v5.json). Composition gövdesinde çağırmak ana
    // thread'i bloklar — repo kuralı `rememberIo` (Loading → Ready/Failed).
    val yuk = rememberIo { CityApp.build(context) }
    val state = yuk.valueOrNull()
    if (state == null) {
        SettingsScaffold(title = stringResource(R.string.city_title), onBack = onBack, scrollable = false) {
            Text(
                yuk.statusLine() ?: "",
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
        return
    }
    DisposableEffect(state) { onDispose { state.shutdown() } }
    CityContent(state, onBack, onOpenClassic)
}

@Composable
private fun CityContent(state: CityAppState, onBack: () -> Unit, onOpenClassic: (() -> Unit)?) {
    val v5 = state.v5
    var tab by remember { mutableStateOf(0) }
    val view by state.controller.view.collectAsState()
    val avatars by v5.avatars.collectAsState()

    SettingsScaffold(title = stringResource(R.string.city_title), onBack = onBack, scrollable = false) {
        Text(
            stringResource(R.string.city_summary, state.appTeamCount, state.appMemberCount, view.state.citizens.size),
            fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        LazyRow(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
            items(TAB_COUNT) { i -> CityChip(tabLabel(i), selected = tab == i, onClick = { tab = i }) }
            // Klasik ekip ekranına köprü (eski ekran rafa kaldırıldı, silinmedi).
            if (onOpenClassic != null) item {
                CityChip(stringResource(R.string.city_open_classic), onClick = onOpenClassic)
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            when (tab) {
                0 -> CityAvatarsTab(view, avatars)
                1 -> CityExploreTab(state, view)
                2 -> CityComplaintsTab(state, view)
                3 -> CityAssignTab(state, view)
                4 -> CityProvidersTab(state, view)
                5 -> CityConcurrencyTab(state)
                6 -> CityRoomsTab(state, view)
                7 -> CityMultiTab(state)
                8 -> CityAuditTab(state)
                9 -> CitySettingsTab(state)
                else -> CityGuideTab()
            }
        }
    }
}

@Composable
private fun tabLabel(i: Int): String = stringResource(
    when (i) {
        0 -> R.string.city_tab_avatars
        1 -> R.string.city_tab_explore
        2 -> R.string.city_tab_complaints
        3 -> R.string.city_tab_assign
        4 -> R.string.city_tab_providers
        5 -> R.string.city_tab_concurrency
        6 -> R.string.city_tab_rooms
        7 -> R.string.city_tab_multi
        8 -> R.string.city_tab_audit
        9 -> R.string.city_tab_settings
        else -> R.string.city_tab_guide
    }
)

// ─────────────────────────────────────────────────────────── 1 · avatarlar ─

@Composable
private fun CityAvatarsTab(view: CityView, avatars: Map<CitizenId, Avatar>) {
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    LazyColumn(contentPadding = PaddingValues(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        items(people, key = { it.id.value }) { c ->
            val a = avatars[c.id]
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (a != null) CityRingBox(a, 34) else Spacer(Modifier.size(34.dp))
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(c.name, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    CityTiny("${c.roleId.value.removePrefix("role-")} · ${c.status.name.lowercase()} · ${c.energy.level}")
                }
                if (a != null) Text(a.initials, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 2 · gez ───────

@Composable
private fun CityExploreTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val map = state.catalog.map
    var districtId by remember { mutableStateOf(map.districts.keys.firstOrNull()?.value ?: "") }
    var roomId by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    val district = map.districts[DistrictId(districtId)]

    if (roomId != null) {
        val room = map.rooms[RoomId(roomId!!)]
        val people = view.state.citizens.values.filter { it.room == room?.id }
        val objects = remember(roomId) { room?.let { InteriorBook.objectsFor(it.type) } ?: emptyList() }
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(room?.name ?: roomId!!, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                CityChip(stringResource(R.string.city_leave)) { roomId = null }
            }
            CityTiny(stringResource(R.string.city_people_here, people.size))
            CityTiny(note)
            objects.forEach { obj ->
                Text("${obj.name} · ${obj.kind.name.lowercase()} (${if (obj.energyDelta >= 0) "+" else ""}${obj.energyDelta})", fontSize = 12.sp)
                Row(modifier = Modifier.fillMaxWidth()) {
                    obj.actions.forEach { act ->
                        CityChip(act.name.lowercase()) {
                            val r = v5.interactInRoom(room!!.id, obj, act)
                            note = when (r) {
                                is Outcome.Ok -> r.value.message
                                is Outcome.Err -> r.message
                            }
                        }
                    }
                }
            }
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
            items(map.districts.values.toList(), key = { it.id.value }) { d ->
                CityChip(d.name, selected = d.id.value == districtId, onClick = { districtId = d.id.value })
            }
        }
        val rooms = remember(districtId) { district?.let { map.roomsInDistrict(it.id) } ?: emptyList() }
        LazyColumn(contentPadding = PaddingValues(8.dp)) {
            items(rooms, key = { it.id.value }) { r ->
                val here = view.state.citizens.values.count { it.room == r.id }
                Row(
                    modifier = Modifier.fillMaxWidth().clickable(onClickLabel = r.name) { roomId = r.id.value }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(r.name, fontSize = 13.sp)
                        CityTiny("${r.type.name.lowercase()} · ${stringResource(R.string.city_people_here, here)}")
                    }
                    Text(stringResource(R.string.city_open), fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 3 · şikayet ───

@Composable
private fun CityComplaintsTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val complaints by v5.complaints.collectAsState()
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    var title by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ComplaintCategory.WORKLOAD) }
    var severity by remember { mutableStateOf(ComplaintSeverity.MEDIUM) }
    var note by remember { mutableStateOf("") }
    val noPeopleMsg = stringResource(R.string.city_no_people)

    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.city_complaint_title)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(detail, { detail = it }, label = { Text(stringResource(R.string.city_complaint_detail)) }, modifier = Modifier.fillMaxWidth())
        LazyRow(modifier = Modifier.padding(vertical = 4.dp)) {
            items(ComplaintCategory.entries.toList()) { c -> CityChip(c.name.lowercase(), category == c) { category = c } }
        }
        LazyRow {
            items(ComplaintSeverity.entries.toList()) { s -> CityChip(s.name.lowercase(), severity == s) { severity = s } }
        }
        Row(modifier = Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            CityChip(stringResource(R.string.city_send)) {
                val reporter = people.firstOrNull()?.id
                if (reporter == null) note = noPeopleMsg
                else note = when (val r = v5.submitComplaint(reporter, category, severity, title, detail)) {
                    is Outcome.Ok -> "${r.value.id} ✓"
                    is Outcome.Err -> r.message
                }
                if (note.endsWith("✓")) { title = ""; detail = "" }
            }
            CityTiny(note)
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(complaints.sortedByDescending { it.createdAt }, key = { it.id }) { c ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("${c.id} · ${c.title}", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    CityTiny("${c.status.name.lowercase()} · ${c.severity.name.lowercase()} · ${c.reporter.value}")
                    if (c.open) LazyRow {
                        if (c.status == ComplaintStatus.NEW)
                            item { CityChip(stringResource(R.string.city_triage)) { note = cMsg(v5.triageComplaint(c.id, "user", "ok")) } }
                        if (c.status == ComplaintStatus.TRIAGED) item {
                            CityChip(stringResource(R.string.city_assign)) {
                                val who = people.firstOrNull()?.id
                                note = if (who == null) noPeopleMsg else cMsg(v5.assignComplaint(c.id, who, "user", "ok"))
                            }
                        }
                        if (c.status == ComplaintStatus.ASSIGNED)
                            item { CityChip(stringResource(R.string.city_review)) { note = cMsg(v5.reviewComplaint(c.id, "user", "ok")) } }
                        if (c.status == ComplaintStatus.IN_REVIEW || c.status == ComplaintStatus.ESCALATED)
                            item { CityChip(stringResource(R.string.city_resolve)) { note = cMsg(v5.resolveComplaint(c.id, "user", detail.ifBlank { "ok" })) } }
                        item { CityChip(stringResource(R.string.city_reject)) { note = cMsg(v5.rejectComplaint(c.id, "user", detail.ifBlank { "ok" })) } }
                    }
                    c.resolution?.let { CityTiny(it) }
                }
            }
        }
    }
}

private fun cMsg(r: Outcome<Complaint>): String = when (r) {
    is Outcome.Ok -> "${r.value.status.name.lowercase()}"
    is Outcome.Err -> r.message
}

// ─────────────────────────────────────────────────────────── 4 · dağıtım ───

@Composable
private fun CityAssignTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val catalog = state.catalog
    val skills = remember(catalog) { catalog.skills.values.sortedBy { it.id.value } }
    var skillId by remember { mutableStateOf(skills.firstOrNull()?.id?.value ?: "") }
    var title by remember { mutableStateOf("") }
    var ranked by remember { mutableStateOf<List<CandidateScore>>(emptyList()) }
    var note by remember { mutableStateOf("") }
    val settings by v5.settings.collectAsState()
    val loads = remember(view.state.work) {
        view.state.work.values.filter { it.open && it.citizenId != null }.groupingBy { it.citizenId!! }.eachCount()
    }
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.city_task_title)) }, modifier = Modifier.fillMaxWidth())
        LazyRow(modifier = Modifier.padding(vertical = 4.dp)) {
            items(skills.take(24), key = { it.id.value }) { s ->
                CityChip(s.id.value.removePrefix("skill-"), s.id.value == skillId) { skillId = s.id.value }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CityChip(stringResource(R.string.city_evaluate)) {
                val req = AssignRequest("ui-1", title.ifBlank { "task" }, setOf(SkillId(skillId)), SkillLevel.NOVICE)
                ranked = AssignEngine.rank(
                    req, view.state.citizens.values, catalog.roles, view.state.teams, loads,
                    SettingsRuntime.minEnergyToWork(settings),
                    SettingsRuntime.assignmentPolicy(settings),
                    SettingsRuntime.defaultMaxParallel(settings),
                )
                note = AssignEngine.decide(req, ranked).note
            }
            CityChip(stringResource(R.string.city_enqueue)) {
                state.engine.enqueue(null, title.ifBlank { "task" }, SkillId(skillId).takeIf { it.value.isNotBlank() })
                note = "+1"
            }
            CityTiny(note)
        }
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(ranked.take(8)) { sc ->
                val c = view.state.citizens[sc.citizenId]
                Column(modifier = Modifier.padding(vertical = 3.dp)) {
                    Text("${c?.name ?: sc.citizenId.value} · ${sc.score} · ${if (sc.eligible) "✓" else "✗"}", fontSize = 12.sp)
                    CityTiny((sc.reasons + sc.blockers).take(3).joinToString(" · "))
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 5 · modeller ──

@Composable
private fun CityProvidersTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val board by v5.board.collectAsState()
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    var note by remember { mutableStateOf("") }
    val models = remember(board) { v5.models() }
    val seats = remember(board) { ProviderBoardOps.seatLoads(board) }
    val allAssignedMsg = stringResource(R.string.city_all_assigned)
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        CityTiny(stringResource(R.string.city_providers_summary, board.accounts.size, board.models.size, board.selected.size))
        CityTiny(note)
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(seats, key = { it.seat.accountId + "/" + it.seat.modelId.value }) { sl ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text("${sl.modelName} · ${sl.accountLabel} · ${stringResource(R.string.city_members_n, sl.memberCount)}", fontSize = 12.sp)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        CityChip(stringResource(R.string.city_assign_member)) {
                            val free = people.firstOrNull { sl.seat !in board.seatsOf(it.id) }
                            note = if (free == null) allAssignedMsg else when (val r = v5.assignModel(free.id, sl.seat)) {
                                is Outcome.Ok -> "${free.name} ← ${sl.modelName}"
                                is Outcome.Err -> r.message
                            }
                        }
                    }
                }
            }
            item { Text(stringResource(R.string.city_models_n, models.size), fontSize = 11.sp, fontWeight = FontWeight.Bold) }
            items(models.take(30), key = { it.id.value }) { m ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(m.name, fontSize = 12.sp)
                        CityTiny("${m.provider.name.lowercase()} · ${m.id.value}")
                    }
                    val acc = board.accounts.firstOrNull { it.provider == m.provider && it.enabled }
                    if (acc != null) {
                        val seat = Seat(acc.id, m.id)
                        CityChip(if (seat in board.selected) "✓" else "+", selected = seat in board.selected) {
                            note = when (val r = if (seat in board.selected) v5.deselectModel(seat) else v5.selectModel(acc.id, m.id)) {
                                is Outcome.Ok -> "✓"
                                is Outcome.Err -> r.message
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 6 · eşz. ──────

@Composable
private fun CityConcurrencyTab(state: CityAppState) {
    val v5 = state.v5
    val c by v5.concurrency.collectAsState()
    val note by v5.concurrencyNote.collectAsState()
    var err by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Text(stringResource(R.string.city_concurrency_title, c.maxConcurrentMembers), fontWeight = FontWeight.Bold)
        LazyRow(modifier = Modifier.padding(vertical = 4.dp)) {
            items(listOf(1, 4, 8, 12, 16, 32)) { n ->
                CityChip("$n", c.maxConcurrentMembers == n) {
                    err = when (val r = v5.setMaxConcurrent(n)) {
                        is Outcome.Ok -> ""
                        is Outcome.Err -> r.message
                    }
                }
            }
        }
        CityTiny(note)
        CityTiny(err)
        Text(stringResource(R.string.city_queue_policy), fontWeight = FontWeight.Bold, fontSize = 12.sp)
        LazyRow(modifier = Modifier.padding(vertical = 4.dp)) {
            items(QueuePolicy.entries.toList()) { p ->
                CityChip(p.name.lowercase(), c.queuePolicy == p) {
                    err = when (val r = v5.setQueuePolicy(p)) {
                        is Outcome.Ok -> ""
                        is Outcome.Err -> r.message
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 7 · odalar ─────

@Composable
private fun CityRoomsTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val rooms by v5.rooms.collectAsState()
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    var note by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    val seats2 = people.take(2)
    val needTwoMsg = stringResource(R.string.city_need_two)
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        LazyRow {
            item { CityChip(stringResource(R.string.city_new_council)) {
                if (seats2.size < 2) note = needTwoMsg
                else note = rMsg(v5.openCouncil("Council", "topic", seats2.drop(1).map { RoomSeat(it.name, citizenId = it.id) }, RoomSeat("Chair", citizenId = seats2[0].id)))
            } }
            item { CityChip(stringResource(R.string.city_new_debate)) {
                if (seats2.size < 2) note = needTwoMsg
                else note = rMsg(v5.openDebate("Debate", "topic", RoomSeat("Pro", citizenId = seats2[0].id), RoomSeat("Con", citizenId = seats2[1].id)))
            } }
            item { CityChip(stringResource(R.string.city_new_dual)) {
                if (seats2.size < 2) note = needTwoMsg
                else note = rMsg(v5.openDualBrain("Dual", "topic", RoomSeat("Proposer", citizenId = seats2[0].id), RoomSeat("Critic", citizenId = seats2[1].id)))
            } }
        }
        CityTiny(note)
        OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.city_speech)) }, modifier = Modifier.fillMaxWidth())
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(rooms.sortedByDescending { it.createdAt }, key = { it.id }) { r ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text("${RoomProtocol.kindTitle(r.kind)} · ${r.title}", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    CityTiny(RoomProtocol.summary(r))
                    r.transcript.takeLast(2).forEach { CityTiny("${it.speaker}: ${it.text}") }
                    Row {
                        CityChip(stringResource(R.string.city_speak)) {
                            note = rMsg(v5.speakInRoom(r.id, r.seats.first().label, text.ifBlank { "..." }))
                        }
                        CityChip(stringResource(R.string.city_advance)) { note = rMsg(v5.advanceRoom(r.id)) }
                        if (r.phase == RoomPhase.VOTING) {
                            CityChip(stringResource(R.string.city_vote_yes)) {
                                val next = r.seats.firstOrNull { s -> r.votes.none { it.voter == s.label } }
                                note = if (next == null) "" else rMsg(v5.voteInRoom(r.id, next.label, VoteChoice.YES))
                            }
                        }
                        if (r.decision.isNullOrBlank() && r.phase != RoomPhase.CLOSED)
                            CityChip(stringResource(R.string.city_decide)) { note = rMsg(v5.decideRoom(r.id, text.ifBlank { "decided" })) }
                        CityChip(stringResource(R.string.city_close)) { note = rMsg(v5.closeRoom(r.id)) }
                    }
                }
            }
        }
    }
}

private fun rMsg(r: Outcome<DeliberationRoom>): String = when (r) {
    is Outcome.Ok -> r.value.phase.name.lowercase()
    is Outcome.Err -> r.message
}

// ─────────────────────────────────────────────────────────── 8 · çoklu model ─

@Composable
private fun CityMultiTab(state: CityAppState) {
    val v5 = state.v5
    val board by v5.board.collectAsState()
    val sessions by v5.multi.collectAsState()
    var note by remember { mutableStateOf("") }
    var text by remember { mutableStateOf("") }
    var evidence by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        CityChip(stringResource(R.string.city_start_multi)) {
            val slots = board.selected.take(4).mapIndexed { i, s -> MultiSlot("${s.modelId.value}#${i + 1}", s.modelId, s.accountId) }
            note = when (val r = v5.startMulti(text.ifBlank { "task" }, slots)) {
                is Outcome.Ok -> r.value.id
                is Outcome.Err -> r.message
            }
        }
        CityTiny(note)
        OutlinedTextField(text, { text = it }, label = { Text(stringResource(R.string.city_multi_text)) }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(evidence, { evidence = it }, label = { Text(stringResource(R.string.city_multi_evidence)) }, modifier = Modifier.fillMaxWidth())
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(sessions.sortedByDescending { it.createdAt }, key = { it.id }) { s ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text("${s.topic} · ${s.phase.name.lowercase()}", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    CityTiny(MultiModelEngine.summary(s))
                    Row {
                        when (s.phase) {
                            MultiPhase.DRAFT -> CityChip(stringResource(R.string.city_draft)) {
                                val key = s.slots.firstOrNull { s.draftOf(it.seatKey) == null }?.seatKey
                                if (key != null) {
                                    // Model köprüsü: gerçek model cevabı (istemci yoksa dürüst Err)
                                    scope.launch {
                                        note = mMsg(state.bridge.multiDraft(s.id, key, text))
                                    }
                                }
                            }
                            MultiPhase.PEER_REVIEW -> CityChip(stringResource(R.string.city_review_action)) {
                                val pair = MultiModelEngine.pendingReviews(s).firstOrNull()
                                note = if (pair == null) "" else mMsg(v5.multiReview(s.id, pair.first.seatKey, pair.second.seatKey, ReviewVerdict.APPROVE, "ok"))
                            }
                            MultiPhase.REVISION -> CityChip(stringResource(R.string.city_revise)) {
                                val key = s.slots.firstOrNull { s.revisionOf(it.seatKey) == null }?.seatKey
                                note = if (key == null) "" else mMsg(v5.multiRevision(s.id, key, text.ifBlank { "rev" }, evidence.ifBlank { null }))
                            }
                            MultiPhase.JUDGE -> CityChip(stringResource(R.string.city_judge)) {
                                note = mMsg(v5.multiJudge(s.id, ReviewVerdict.APPROVE, text.ifBlank { "ok" }, evidence.ifBlank { "none" }))
                            }
                            MultiPhase.CONSENSUS -> CityChip(stringResource(R.string.city_finalize)) {
                                note = mMsg(v5.multiFinalize(s.id, text.ifBlank { "agreed" }, evidence.ifBlank { "none" }))
                            }
                            MultiPhase.CLOSED -> Text("✓", fontSize = 12.sp)
                        }
                        CityChip(stringResource(R.string.city_advance)) { note = mMsg(v5.multiAdvance(s.id)) }
                    }
                }
            }
        }
    }
}

private fun mMsg(r: Outcome<MultiModelSession>): String = when (r) {
    is Outcome.Ok -> r.value.phase.name.lowercase()
    is Outcome.Err -> r.message
}

// ─────────────────────────────────────────────────────────── 9 · analiz ────

@Composable
private fun CityAuditTab(state: CityAppState) {
    val v5 = state.v5
    val report by v5.report.collectAsState()
    var note by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CityChip(stringResource(R.string.city_run_audit)) {
                val r = v5.runAudit()
                note = "${r.checksRun} · ${r.findings.size} · ${r.errors}"
            }
            CityTiny(note)
        }
        val r = report
        if (r == null) CityTiny(stringResource(R.string.city_no_audit))
        else {
            CityTiny(if (r.ok) stringResource(R.string.city_audit_ok) else stringResource(R.string.city_audit_err, r.errors))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(r.findings.take(60)) { f ->
                    Column(modifier = Modifier.padding(vertical = 3.dp)) {
                        Text("[${f.severity}] ${f.subject} · ${f.kind.name}", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        CityTiny(f.message + (f.suggestion?.let { " → $it" } ?: ""))
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 10 · ayarlar ───

@Composable
private fun CitySettingsTab(state: CityAppState) {
    val v5 = state.v5
    val settings by v5.settings.collectAsState()
    var note by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<String?>(null) }
    var buffer by remember { mutableStateOf("") }
    Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
        CityTiny(note)
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(SettingsBook.defs, key = { it.key }) { d ->
                val cur = SettingsBook.get(settings, d.key)
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(d.title, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            CityTiny("${d.key} · ${SettingsBook.display(d, cur)}")
                        }
                        when (d.kind) {
                            SettingKind.BOOLEAN -> CityChip(SettingsBook.display(d, cur)) {
                                note = when (val r = v5.setSetting(d.key, if (cur == "true") "false" else "true")) {
                                    is Outcome.Ok -> "✓"
                                    is Outcome.Err -> r.message
                                }
                            }
                            SettingKind.CHOICE -> CityChip(cur) {
                                val idx = d.choices.indexOf(cur)
                                val next = d.choices[(idx + 1) % d.choices.size]
                                note = when (val r = v5.setSetting(d.key, next)) {
                                    is Outcome.Ok -> "✓"
                                    is Outcome.Err -> r.message
                                }
                            }
                            else -> CityChip(if (editing == d.key) "✎" else "…") {
                                editing = if (editing == d.key) null else d.key
                                buffer = cur
                            }
                        }
                    }
                    if (editing == d.key) Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(buffer, { buffer = it }, label = { Text(d.key) }, modifier = Modifier.weight(1f))
                        CityChip(stringResource(R.string.city_save)) {
                            note = when (val r = v5.setSetting(d.key, buffer)) {
                                is Outcome.Ok -> "✓"
                                is Outcome.Err -> r.message
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 11 · kılavuz ───

@Composable
private fun CityGuideTab() {
    var chapterId by remember { mutableStateOf<String?>(null) }
    val chapter = chapterId?.let { CityGuide.chapter(it) }
    if (chapter != null) {
        Column(modifier = Modifier.fillMaxSize().padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CityChip("←") { chapterId = null }
                Text(chapter.title, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            LazyColumn {
                items(chapter.sections) { sec ->
                    Column(modifier = Modifier.padding(vertical = 4.dp)) {
                        Text(sec.heading, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        CityTiny(sec.body)
                        sec.tips.forEach { CityTiny("• $it") }
                    }
                }
            }
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(8.dp)) {
        items(CityGuide.chapters, key = { it.id }) { ch ->
            Row(
                modifier = Modifier.fillMaxWidth().clickable(onClickLabel = ch.title) { chapterId = ch.id }.padding(vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ch.icon, fontSize = 16.sp)
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(ch.title, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    CityTiny(ch.summary)
                }
            }
        }
    }
}
