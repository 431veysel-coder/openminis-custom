// ============================================================================
//  OpenMinis City — Ekran (uygulama arayüzü)
//  Kural: ekran yalnız CityV5 durumunu okur, saf işlevleri çağırır; hesap yapmaz.
//  Tasarım: CityTheme (vurgu · tema · avatar · kart · rozet). Kartlar
//  SectionCard/SectionHeader (uygulamanın kendi ayar dili) üzerine kurulur.
//  Veri: TeamStore + ProviderConfig + TaskStore (CityApp.build).
// ============================================================================
@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.city

import kotlin.OptIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.openminis.app.R
import com.openminis.app.ui.common.rememberIo
import com.openminis.app.ui.common.statusLine
import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.components.SectionCard
import com.openminis.app.ui.components.SectionDivider
import com.openminis.app.ui.components.SectionFooter
import com.openminis.app.ui.components.SectionHeader
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.theme.LocalChatPalette

/**
 * Şehir ekranı: üst sayı tahtası, sekmeli gezinme ve 11 sekme —
 * vatandaşlar, gez, şikâyet, dağıtım, modeller, eşzamanlılık, odalar, çoklu model, analiz, ayarlar, kılavuz.
 */
private const val TAB_COUNT = 12

// Sekme ikonları — sıra `tabLabel` ile aynı.
private val TAB_ICONS: List<String> = listOf("🧑", "🏙", "📮", "📋", "🔌", "⚡", "🏛", "🧠", "🔍", "⚙", "📖", "🎯")

@Composable
private fun CityHint(text: String, modifier: Modifier = Modifier, maxLines: Int = Int.MAX_VALUE) {
    if (text.isNotBlank()) {
        Text(
            text = text,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = modifier,
        )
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
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator()
                Spacer(Modifier.height(12.dp))
                Text(
                    text = yuk.statusLine() ?: "",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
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
    val settings by v5.settings.collectAsState()
    val appDark = LocalChatPalette.current.isDark

    CityLookProvider(settings, appDark) {
        SettingsScaffold(title = stringResource(R.string.city_title), onBack = onBack, scrollable = false) {
            Column(modifier = Modifier.fillMaxSize()) {
                CityOverview(state, view)
                CityTabBar(tab, onOpenClassic) { tab = it }
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        0 -> CityAvatarsTab(state, view, avatars, settings)
                        1 -> CityExploreTab(state, view, settings)
                        2 -> CityComplaintsTab(state, view, settings)
                        3 -> CityAssignTab(state, view)
                        4 -> CityProvidersTab(state, view)
                        5 -> CityConcurrencyTab(state)
                        6 -> CityRoomsTab(state, view)
                        7 -> CityMultiTab(state)
                        8 -> CityAuditTab(state)
                        9 -> CitySettingsTab(state)
                        10 -> CityGuideTab()
                        else -> CityExpertiseTab(state, view)
                    }
                }
            }
        }
    }
}

/** Üstteki sayı tahtası: ekip · üye · vatandaş · açık iş. */
@Composable
private fun CityOverview(state: CityAppState, view: CityView) {
    val open = view.state.work.values.count { it.open }
    val accent = MaterialTheme.colorScheme.primary
    val workTint = if (open > 0) CityLook.severityColor(ComplaintSeverity.HIGH) else MaterialTheme.colorScheme.onSurfaceVariant
    SectionCard(modifier = Modifier.padding(top = 8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            CityStat(state.appTeamCount.toString(), stringResource(R.string.city_stat_teams), accent)
            CityStat(state.appMemberCount.toString(), stringResource(R.string.city_stat_members), accent)
            CityStat(view.state.citizens.size.toString(), stringResource(R.string.city_stat_citizens), accent)
            CityStat(open.toString(), stringResource(R.string.city_stat_work), workTint)
        }
    }
}

/** Sekme çubuğu: ikonlu çipler + klasik ekran köprüsü. */
@Composable
private fun CityTabBar(tab: Int, onOpenClassic: (() -> Unit)?, onPick: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
        items(TAB_COUNT) { i ->
            CityChip(tabLabel(i), selected = tab == i, icon = TAB_ICONS.getOrNull(i)) { onPick(i) }
        }
        if (onOpenClassic != null) {
            item { CityChip(stringResource(R.string.city_open_classic), icon = "↩") { onOpenClassic() } }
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
        10 -> R.string.city_tab_guide
        else -> R.string.city_tab_expertise
    }
)

// ─────────────────────────────────────────────────────────── 1 · avatarlar ─

@Composable
private fun CityAvatarsTab(
    state: CityAppState,
    view: CityView,
    avatars: Map<CitizenId, Avatar>,
    settings: Map<String, SettingEntry>,
) {
    var query by remember { mutableStateOf("") }
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    val shown = people.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    val sizeDp: Dp = CityLook.avatarSizeDp(SettingsBook.get(settings, "members.avatarSize")).dp
    val showRing = SettingsRuntime.avatarShowRing(settings)
    val showEmblem = SettingsRuntime.avatarShowEmblem(settings)
    val teams = view.state.teams
    val groups: List<Pair<String, List<Citizen>>> = remember(shown, teams) {
        val byTeam = shown.groupBy { it.teamId }
        byTeam.entries
            .sortedBy { (id, _) -> teams[id]?.name ?: "" }
            .map { (id, list) -> (teams[id]?.name ?: "Ekip dışı") to list.sortedBy { it.name } }
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.city_search_people)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
        }
        if (shown.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_people_filtered)) }
        groups.forEach { (teamName, members) ->
            item {
                SectionHeader(teamName, modifier = Modifier.padding(top = 10.dp))
                SectionCard {
                    members.forEachIndexed { i, c ->
                        CityPersonRow(c, avatars[c.id], state.catalog.roles[c.roleId]?.name, sizeDp, showRing, showEmblem)
                        if (i < members.lastIndex) SectionDivider()
                    }
                }
            }
        }
    }
}

@Composable
private fun CityPersonRow(
    c: Citizen,
    a: Avatar?,
    roleName: String?,
    avatarDp: Dp,
    showRing: Boolean,
    showEmblem: Boolean,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (a != null) CityAvatarBadge(a, avatarDp, showRing, showEmblem)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = c.name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                CityPill(CityLook.statusLabel(c.status), CityLook.statusColor(c.status))
            }
            CityHint(roleName ?: c.roleId.value.removePrefix("role-"))
            Spacer(Modifier.height(4.dp))
            CityEnergyBar(c.energy.level, c.energy.max, Modifier.fillMaxWidth())
        }
    }
}

// ─────────────────────────────────────────────────────────── 2 · gez ───────

@Composable
private fun CityExploreTab(state: CityAppState, view: CityView, settings: Map<String, SettingEntry>) {
    val v5 = state.v5
    val map = state.catalog.map
    var districtId by remember { mutableStateOf(map.districts.keys.firstOrNull()?.value ?: "") }
    var roomId by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf("") }
    val compact = SettingsBook.bool(settings, "gen.compact")
    val rowPad = CityLook.rowPadding(compact)
    val showRing = SettingsRuntime.avatarShowRing(settings)
    val showEmblem = SettingsRuntime.avatarShowEmblem(settings)
    val avatars by v5.avatars.collectAsState()
    val district = map.districts[DistrictId(districtId)]

    if (roomId != null) {
        val room = map.rooms[RoomId(roomId!!)]
        val people = view.state.citizens.values.filter { it.room == room?.id }
        val objects = remember(roomId) { room?.let { InteriorBook.objectsFor(it.type) } ?: emptyList() }
        Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                CityRow(verticalPadding = rowPad) {
                    Text(if (room != null) CityLook.roomIcon(room.type) else "🚪", fontSize = 22.sp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = room?.name ?: roomId!!,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        CityHint("${stringResource(R.string.city_people_here, people.size)} · ${room?.type?.name?.lowercase() ?: ""}")
                    }
                    CityChip(stringResource(R.string.city_leave), icon = "↩") { roomId = null }
                }
                if (people.isNotEmpty()) {
                    SectionDivider()
                    CityRow(verticalPadding = rowPad) {
                        CityAvatarStrip(people.mapNotNull { avatars[it.id] }.take(8), 30.dp, showRing, showEmblem)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = people.take(4).joinToString(", ") { it.name },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            CityHint(note, Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            if (objects.isNotEmpty()) {
                SectionHeader(stringResource(R.string.city_objects), modifier = Modifier.padding(top = 10.dp))
                objects.forEach { obj ->
                    SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
                        CityRow(verticalPadding = rowPad) {
                            Text(CityLook.objectIcon(obj.kind), fontSize = 20.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(obj.name, style = MaterialTheme.typography.bodyLarge)
                                CityHint(obj.kind.name.lowercase())
                            }
                            val positive = obj.energyDelta >= 0
                            CityPill(
                                if (positive) "+${obj.energyDelta}" else "${obj.energyDelta}",
                                if (positive) CityLook.energyColor(80, 100) else CityLook.severityColor(ComplaintSeverity.HIGH),
                            )
                        }
                        if (obj.actions.isNotEmpty()) {
                            SectionDivider()
                            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                                items(obj.actions.toList()) { act ->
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
                }
            } else if (SettingsRuntime.showInteriors(settings)) {
                CityHint(stringResource(R.string.city_no_objects), Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        return
    }

    val rooms = remember(districtId) { district?.let { map.roomsInDistrict(it.id) } ?: emptyList() }
    Column(modifier = Modifier.fillMaxSize()) {
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
            items(map.districts.values.toList(), key = { it.id.value }) { d ->
                CityChip(d.name, selected = d.id.value == districtId, onClick = { districtId = d.id.value })
            }
        }
        if (district != null && district.purpose.isNotBlank()) SectionFooter(district.purpose)
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            if (rooms.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_rooms)) }
            else item {
                SectionCard {
                    rooms.forEachIndexed { i, r ->
                        val here = view.state.citizens.values.count { it.room == r.id }
                        CityRow(verticalPadding = rowPad, onClick = { roomId = r.id.value }, onClickLabel = r.name) {
                            Text(CityLook.roomIcon(r.type), fontSize = 20.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(r.name, style = MaterialTheme.typography.bodyLarge)
                                CityHint("${r.type.name.lowercase()} · ${stringResource(R.string.city_people_here, here)}")
                            }
                            Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        if (i < rooms.lastIndex) SectionDivider()
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 3 · şikayet ───

@Composable
private fun CityComplaintsTab(state: CityAppState, view: CityView, settings: Map<String, SettingEntry>) {
    val v5 = state.v5
    val complaints by v5.complaints.collectAsState()
    val people = remember(view.state.citizens) { view.state.citizens.values.sortedBy { it.name } }
    var title by remember { mutableStateOf("") }
    var detail by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(ComplaintCategory.WORKLOAD) }
    var severity by remember { mutableStateOf(ComplaintSeverity.MEDIUM) }
    var note by remember { mutableStateOf("") }
    var onlyOpen by remember { mutableStateOf(true) }
    val noPeopleMsg = stringResource(R.string.city_no_people)
    val compact = SettingsBook.bool(settings, "gen.compact")
    val rowPad = CityLook.rowPadding(compact)
    val shown = complaints.filter { !onlyOpen || it.open }.sortedByDescending { it.createdAt }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text(stringResource(R.string.city_complaint_title)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = detail, onValueChange = { detail = it },
                        label = { Text(stringResource(R.string.city_complaint_detail)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyRow {
                        items(ComplaintCategory.entries.toList()) { c ->
                            CityChip(c.name.lowercase(), category == c) { category = c }
                        }
                    }
                    LazyRow {
                        items(ComplaintSeverity.entries.toList()) { s ->
                            CityChip(CityLook.severityLabel(s), severity == s) { severity = s }
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        CityChip(stringResource(R.string.city_send), selected = true, icon = "📨") {
                            val reporter = people.firstOrNull()?.id
                            if (reporter == null) {
                                note = noPeopleMsg
                            } else {
                                note = when (val r = v5.submitComplaint(reporter, category, severity, title, detail)) {
                                    is Outcome.Ok -> "${r.value.id} ✓"
                                    is Outcome.Err -> r.message
                                }
                                if (note.endsWith("✓")) { title = ""; detail = "" }
                            }
                        }
                        CityHint(note)
                    }
                }
            }
        }
        item {
            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CityChip(stringResource(R.string.city_filter_open), selected = onlyOpen) { onlyOpen = true }
                CityChip(stringResource(R.string.city_filter_all), selected = !onlyOpen) { onlyOpen = false }
                Spacer(Modifier.weight(1f))
                CityHint(stringResource(R.string.city_complaints_n, shown.size))
            }
        }
        if (shown.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_complaints)) }
        items(shown, key = { it.id }) { c ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = c.title.ifBlank { c.id },
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(8.dp))
                        CityPill(CityLook.complaintStatusLabel(c.status), CityLook.complaintStatusColor(c.status))
                    }
                    Spacer(Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CityPill(CityLook.severityLabel(c.severity), CityLook.severityColor(c.severity))
                        Spacer(Modifier.width(6.dp))
                        CityHint("${c.reporter.value} · ${SettingsRuntime.formatTime(c.createdAt, settings)}")
                    }
                    if (c.open) {
                        Spacer(Modifier.height(4.dp))
                        LazyRow {
                            if (c.status == ComplaintStatus.NEW) item {
                                CityChip(stringResource(R.string.city_triage)) { note = cMsg(v5.triageComplaint(c.id, "user", "ok")) }
                            }
                            if (c.status == ComplaintStatus.TRIAGED) item {
                                CityChip(stringResource(R.string.city_assign)) {
                                    val who = people.firstOrNull()?.id
                                    note = if (who == null) noPeopleMsg else cMsg(v5.assignComplaint(c.id, who, "user", "ok"))
                                }
                            }
                            if (c.status == ComplaintStatus.ASSIGNED) item {
                                CityChip(stringResource(R.string.city_review)) { note = cMsg(v5.reviewComplaint(c.id, "user", "ok")) }
                            }
                            if (c.status == ComplaintStatus.IN_REVIEW || c.status == ComplaintStatus.ESCALATED) item {
                                CityChip(stringResource(R.string.city_resolve)) { note = cMsg(v5.resolveComplaint(c.id, "user", detail.ifBlank { "ok" })) }
                            }
                            item {
                                CityChip(stringResource(R.string.city_reject)) { note = cMsg(v5.rejectComplaint(c.id, "user", detail.ifBlank { "ok" })) }
                            }
                        }
                    }
                    c.resolution?.let { CityHint(it) }
                }
            }
        }
    }
}

private fun cMsg(r: Outcome<Complaint>): String = when (r) {
    is Outcome.Ok -> CityLook.complaintStatusLabel(r.value.status)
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = title, onValueChange = { title = it },
                        label = { Text(stringResource(R.string.city_task_title)) },
                        singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    LazyRow {
                        items(skills.take(24), key = { it.id.value }) { s ->
                            CityChip(s.id.value.removePrefix("skill-"), s.id.value == skillId) { skillId = s.id.value }
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CityChip(stringResource(R.string.city_evaluate), selected = true, icon = "⚖") {
                            val req = AssignRequest("ui-1", title.ifBlank { "task" }, setOf(SkillId(skillId)), SkillLevel.NOVICE)
                            ranked = AssignEngine.rank(
                                req, view.state.citizens.values, catalog.roles, view.state.teams, loads,
                                SettingsRuntime.minEnergyToWork(settings),
                                SettingsRuntime.assignmentPolicy(settings),
                                SettingsRuntime.defaultMaxParallel(settings),
                            )
                            note = AssignEngine.decide(req, ranked).note
                        }
                        CityChip(stringResource(R.string.city_enqueue), icon = "＋") {
                            state.engine.enqueue(null, title.ifBlank { "task" }, SkillId(skillId).takeIf { it.value.isNotBlank() })
                            note = "+1"
                        }
                        CityHint(note)
                    }
                }
            }
        }
        if (ranked.isNotEmpty()) item {
            SectionHeader(stringResource(R.string.city_candidates), modifier = Modifier.padding(top = 12.dp))
            SectionCard {
                ranked.take(8).forEachIndexed { i, sc ->
                    val c = view.state.citizens[sc.citizenId]
                    CityRow(verticalPadding = CityLook.rowPadding(false)) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c?.name ?: sc.citizenId.value, style = MaterialTheme.typography.bodyLarge)
                                Spacer(Modifier.width(8.dp))
                                CityPill(
                                    sc.score.toString(),
                                    if (sc.eligible) CityLook.statusColor(CitizenStatus.ACTIVE) else CityLook.severityColor(ComplaintSeverity.LOW),
                                )
                            }
                            CityHint((sc.reasons + sc.blockers).take(3).joinToString(" · "))
                        }
                        Text(if (sc.eligible) "✓" else "✗", fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    if (i < minOf(ranked.size, 8) - 1) SectionDivider()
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionFooter(stringResource(R.string.city_providers_summary, board.accounts.size, board.models.size, board.selected.size))
            CityHint(note, Modifier.padding(horizontal = 16.dp))
        }
        if (seats.isNotEmpty()) item {
            SectionHeader(stringResource(R.string.city_seats), modifier = Modifier.padding(top = 4.dp))
            SectionCard {
                seats.forEachIndexed { i, sl ->
                    CityRow(verticalPadding = 8.dp) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(sl.modelName, style = MaterialTheme.typography.bodyLarge)
                            CityHint("${sl.accountLabel} · ${stringResource(R.string.city_members_n, sl.memberCount)}")
                        }
                        CityChip(stringResource(R.string.city_assign_member)) {
                            val free = people.firstOrNull { sl.seat !in board.seatsOf(it.id) }
                            note = if (free == null) allAssignedMsg else when (val r = v5.assignModel(free.id, sl.seat)) {
                                is Outcome.Ok -> "${free.name} ← ${sl.modelName}"
                                is Outcome.Err -> r.message
                            }
                        }
                    }
                    if (i < seats.lastIndex) SectionDivider()
                }
            }
        }
        item {
            SectionHeader(stringResource(R.string.city_models_n, models.size), modifier = Modifier.padding(top = 12.dp))
            SectionCard {
                models.take(30).forEachIndexed { i, m ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.bodyLarge)
                            CityHint("${m.provider.name.lowercase()} · ${m.id.value}")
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
                    if (i < minOf(models.size, 30) - 1) SectionDivider()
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionHeader(stringResource(R.string.city_concurrency_title, c.maxConcurrentMembers), modifier = Modifier.padding(top = 10.dp))
            SectionCard {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    LazyRow {
                        items(listOf(1, 4, 8, 12, 16, 32)) { n ->
                            CityChip("$n", selected = c.maxConcurrentMembers == n) {
                                err = when (val r = v5.setMaxConcurrent(n)) {
                                    is Outcome.Ok -> ""
                                    is Outcome.Err -> r.message
                                }
                            }
                        }
                    }
                    CityHint(note)
                    CityHint(err)
                }
            }
        }
        item {
            SectionHeader(stringResource(R.string.city_queue_policy), modifier = Modifier.padding(top = 14.dp))
            SectionCard {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) {
                    items(QueuePolicy.entries.toList()) { p ->
                        CityChip(p.name.lowercase(), selected = c.queuePolicy == p) {
                            err = when (val r = v5.setQueuePolicy(p)) {
                                is Outcome.Ok -> ""
                                is Outcome.Err -> r.message
                            }
                        }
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    LazyRow {
                        item {
                            CityChip(stringResource(R.string.city_new_council), icon = "🏛") {
                                if (seats2.size < 2) note = needTwoMsg
                                else note = rMsg(v5.openCouncil("Council", "topic", seats2.drop(1).map { RoomSeat(it.name, citizenId = it.id) }, RoomSeat("Chair", citizenId = seats2[0].id)))
                            }
                        }
                        item {
                            CityChip(stringResource(R.string.city_new_debate), icon = "⚔") {
                                if (seats2.size < 2) note = needTwoMsg
                                else note = rMsg(v5.openDebate("Debate", "topic", RoomSeat("Pro", citizenId = seats2[0].id), RoomSeat("Con", citizenId = seats2[1].id)))
                            }
                        }
                        item {
                            CityChip(stringResource(R.string.city_new_dual), icon = "🧠") {
                                if (seats2.size < 2) note = needTwoMsg
                                else note = rMsg(v5.openDualBrain("Dual", "topic", RoomSeat("Proposer", citizenId = seats2[0].id), RoomSeat("Critic", citizenId = seats2[1].id)))
                            }
                        }
                    }
                    CityHint(note)
                    OutlinedTextField(
                        value = text, onValueChange = { text = it },
                        label = { Text(stringResource(R.string.city_speech)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (rooms.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_rooms_yet)) }
        items(rooms.sortedByDescending { it.createdAt }, key = { it.id }) { r ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Text(
                        text = "${RoomProtocol.kindTitle(r.kind)} · ${r.title}",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                    )
                    CityHint(RoomProtocol.summary(r))
                    r.transcript.takeLast(2).forEach { CityHint("${it.speaker}: ${it.text}") }
                    Spacer(Modifier.height(4.dp))
                    LazyRow {
                        item {
                            CityChip(stringResource(R.string.city_speak)) {
                                note = rMsg(v5.speakInRoom(r.id, r.seats.first().label, text.ifBlank { "..." }))
                            }
                        }
                        item { CityChip(stringResource(R.string.city_advance)) { note = rMsg(v5.advanceRoom(r.id)) } }
                        if (r.phase == RoomPhase.VOTING) item {
                            CityChip(stringResource(R.string.city_vote_yes)) {
                                val next = r.seats.firstOrNull { s -> r.votes.none { it.voter == s.label } }
                                note = if (next == null) "" else rMsg(v5.voteInRoom(r.id, next.label, VoteChoice.YES))
                            }
                        }
                        if (r.decision.isNullOrBlank() && r.phase != RoomPhase.CLOSED) item {
                            CityChip(stringResource(R.string.city_decide)) { note = rMsg(v5.decideRoom(r.id, text.ifBlank { "decided" })) }
                        }
                        item { CityChip(stringResource(R.string.city_close)) { note = rMsg(v5.closeRoom(r.id)) } }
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    CityChip(stringResource(R.string.city_start_multi), selected = true, icon = "▶") {
                        val slots = board.selected.take(4).mapIndexed { i, s -> MultiSlot("${s.modelId.value}#${i + 1}", s.modelId, s.accountId) }
                        note = when (val r = v5.startMulti(text.ifBlank { "task" }, slots)) {
                            is Outcome.Ok -> r.value.id
                            is Outcome.Err -> r.message
                        }
                    }
                    CityHint(note)
                    OutlinedTextField(
                        value = text, onValueChange = { text = it },
                        label = { Text(stringResource(R.string.city_multi_text)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = evidence, onValueChange = { evidence = it },
                        label = { Text(stringResource(R.string.city_multi_evidence)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        if (sessions.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_multi)) }
        items(sessions.sortedByDescending { it.createdAt }, key = { it.id }) { s ->
            SectionCard(modifier = Modifier.padding(bottom = 8.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = s.topic,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        CityPill(s.phase.name.lowercase(), MaterialTheme.colorScheme.primary)
                    }
                    CityHint(MultiModelEngine.summary(s))
                    Spacer(Modifier.height(4.dp))
                    LazyRow {
                        when (s.phase) {
                            MultiPhase.DRAFT -> item {
                                CityChip(stringResource(R.string.city_draft)) {
                                    val key = s.slots.firstOrNull { s.draftOf(it.seatKey) == null }?.seatKey
                                    if (key != null) {
                                        // Model köprüsü: gerçek model cevabı (istemci yoksa dürüst Err)
                                        scope.launch {
                                            note = mMsg(state.bridge.multiDraft(s.id, key, text))
                                        }
                                    }
                                }
                            }
                            MultiPhase.PEER_REVIEW -> item {
                                CityChip(stringResource(R.string.city_review_action)) {
                                    val pair = MultiModelEngine.pendingReviews(s).firstOrNull()
                                    note = if (pair == null) "" else mMsg(v5.multiReview(s.id, pair.first.seatKey, pair.second.seatKey, ReviewVerdict.APPROVE, "ok"))
                                }
                            }
                            MultiPhase.REVISION -> item {
                                CityChip(stringResource(R.string.city_revise)) {
                                    val key = s.slots.firstOrNull { s.revisionOf(it.seatKey) == null }?.seatKey
                                    note = if (key == null) "" else mMsg(v5.multiRevision(s.id, key, text.ifBlank { "rev" }, evidence.ifBlank { null }))
                                }
                            }
                            MultiPhase.JUDGE -> item {
                                CityChip(stringResource(R.string.city_judge)) {
                                    note = mMsg(v5.multiJudge(s.id, ReviewVerdict.APPROVE, text.ifBlank { "ok" }, evidence.ifBlank { "none" }))
                                }
                            }
                            MultiPhase.CONSENSUS -> item {
                                CityChip(stringResource(R.string.city_finalize)) {
                                    note = mMsg(v5.multiFinalize(s.id, text.ifBlank { "agreed" }, evidence.ifBlank { "none" }))
                                }
                            }
                            MultiPhase.CLOSED -> item { Text("✓", fontSize = 12.sp) }
                        }
                        item { CityChip(stringResource(R.string.city_advance)) { note = mMsg(v5.multiAdvance(s.id)) } }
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
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                    CityChip(stringResource(R.string.city_run_audit), selected = true, icon = "🔍") {
                        val r = v5.runAudit()
                        note = "${r.checksRun} · ${r.findings.size} · ${r.errors}"
                    }
                    val r = report
                    if (r == null) {
                        CityHint(stringResource(R.string.city_no_audit))
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CityPill(
                                if (r.ok) stringResource(R.string.city_audit_ok) else stringResource(R.string.city_audit_err, r.errors),
                                if (r.ok) CityLook.statusColor(CitizenStatus.ACTIVE) else CityLook.severityColor(ComplaintSeverity.CRITICAL),
                            )
                            Spacer(Modifier.width(6.dp))
                            CityHint(note)
                        }
                    }
                }
            }
        }
        val r = report
        if (r != null && r.findings.isNotEmpty()) item {
            SectionHeader(stringResource(R.string.city_findings), modifier = Modifier.padding(top = 12.dp))
            SectionCard {
                r.findings.take(60).forEachIndexed { i, f ->
                    CityRow(verticalPadding = 8.dp) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CityPill(
                                    f.severity.name.lowercase(),
                                    when (f.severity) {
                                        FindingSeverity.INFO -> CityLook.severityColor(ComplaintSeverity.LOW)
                                        FindingSeverity.WARN -> CityLook.severityColor(ComplaintSeverity.HIGH)
                                        FindingSeverity.ERROR -> CityLook.severityColor(ComplaintSeverity.CRITICAL)
                                    },
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "${f.subject} · ${f.kind.name.lowercase()}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            CityHint(f.message + (f.suggestion?.let { " → $it" } ?: ""))
                        }
                    }
                    if (i < minOf(r.findings.size, 60) - 1) SectionDivider()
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
    var query by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    val sections = remember(query, advanced) {
        val q = query.trim().lowercase()
        SettingsBook.sections().mapNotNull { (sec, list) ->
            val filtered = list.filter { d ->
                (!d.advanced || advanced) &&
                    (q.isEmpty() || d.key.lowercase().contains(q) || d.title.lowercase().contains(q) || d.help.lowercase().contains(q))
            }
            if (filtered.isEmpty()) null else sec to filtered
        }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                label = { Text(stringResource(R.string.city_settings_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            )
            Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CityChip(stringResource(R.string.city_settings_advanced), selected = advanced, icon = "🔧") { advanced = !advanced }
                CityHint(note)
            }
        }
        if (sections.isEmpty()) item { CityEmpty(stringResource(R.string.city_no_result)) }
        sections.forEach { (sec, list) ->
            item {
                SectionHeader(CityLook.sectionLabel(sec), modifier = Modifier.padding(top = 12.dp))
                SectionCard {
                    list.forEachIndexed { i, d ->
                        val cur = SettingsBook.get(settings, d.key)
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(d.title, style = MaterialTheme.typography.bodyLarge)
                                    CityHint(d.help)
                                    CityHint("${d.key} · ${SettingsBook.display(d, cur)}")
                                }
                                Spacer(Modifier.width(8.dp))
                                when (d.kind) {
                                    SettingKind.BOOLEAN -> CityChip(
                                        if (cur == "true") "açık" else "kapalı",
                                        selected = cur == "true",
                                    ) {
                                        note = when (val r = v5.setSetting(d.key, if (cur == "true") "false" else "true")) {
                                            is Outcome.Ok -> "✓ ${d.title}"
                                            is Outcome.Err -> r.message
                                        }
                                    }
                                    SettingKind.CHOICE -> CityChip(cur, selected = true) {
                                        val idx = d.choices.indexOf(cur)
                                        val next = d.choices[(idx + 1) % d.choices.size]
                                        note = when (val r = v5.setSetting(d.key, next)) {
                                            is Outcome.Ok -> "✓ ${d.title}: $next"
                                            is Outcome.Err -> r.message
                                        }
                                    }
                                    else -> CityChip(if (editing == d.key) "✎" else "…") {
                                        editing = if (editing == d.key) null else d.key
                                        buffer = cur
                                    }
                                }
                            }
                            if (editing == d.key) {
                                Spacer(Modifier.height(4.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = buffer, onValueChange = { buffer = it },
                                        label = { Text(d.key) },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    CityChip(stringResource(R.string.city_save), selected = true) {
                                        note = when (val r = v5.setSetting(d.key, buffer)) {
                                            is Outcome.Ok -> "✓ ${d.title}"
                                            is Outcome.Err -> r.message
                                        }
                                        if (note.startsWith("✓")) editing = null
                                    }
                                }
                            }
                        }
                        if (i < list.lastIndex) SectionDivider()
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
        LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CityChip("←", icon = null) { chapterId = null }
                    Text(chapter.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            item {
                SectionCard {
                    chapter.sections.forEachIndexed { i, sec ->
                        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Text(sec.heading, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            CityHint(sec.body)
                            sec.tips.forEach { CityHint("• $it") }
                        }
                        if (i < chapter.sections.lastIndex) SectionDivider()
                    }
                }
            }
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionCard(modifier = Modifier.padding(top = 6.dp)) {
                CityGuide.chapters.forEachIndexed { i, ch ->
                    CityRow(verticalPadding = 10.dp, onClick = { chapterId = ch.id }, onClickLabel = ch.title) {
                        Text(ch.icon, fontSize = 18.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(ch.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                            CityHint(ch.summary)
                        }
                        Text("›", fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    if (i < CityGuide.chapters.lastIndex) SectionDivider()
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── 12 · uzmanlık ──

private fun familyLabel(f: RoleFamily): String = when (f) {
    RoleFamily.GOVERNANCE -> "Yönetim"
    RoleFamily.ENGINEERING -> "Mühendislik"
    RoleFamily.SECURITY -> "Güvenlik"
    RoleFamily.DATA -> "Veri"
    RoleFamily.DESIGN -> "Tasarım"
    RoleFamily.CONTENT -> "İçerik / yazı"
    RoleFamily.OPERATIONS -> "Operasyon"
    RoleFamily.WELLBEING -> "Refah"
    RoleFamily.COMMUNITY -> "Topluluk"
}

/**
 * Uzmanlık sekmesi: alan → model (kanıtıyla), rol ailesi → alan, ve her
 * vatandaş için uzmanlığa göre koltuk önerisi. "Ata" kullanıcıya bağlıdır.
 */
@Composable
private fun CityExpertiseTab(state: CityAppState, view: CityView) {
    val v5 = state.v5
    val board by v5.board.collectAsState()
    val settings by v5.settings.collectAsState()
    var note by remember { mutableStateOf("") }
    var showAll by remember { mutableStateOf(false) }
    val suggestions = remember(board, view.state.citizens, state.catalog.roles) {
        ExpertiseAssign.suggest(board, view.state.citizens.values, state.catalog.roles)
    }
    val visibleDomains = remember(showAll) {
        if (showAll) Domain.entries.toList() else Domain.entries.filter { d ->
            ExpertiseBook.modelsIn(d, board.models, minStrength = 70).isNotEmpty()
        }
    }
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            SectionHeader(stringResource(R.string.city_expertise_roles), modifier = Modifier.padding(top = 6.dp))
            SectionCard {
                RoleFamily.entries.forEachIndexed { i, f ->
                    CityRow(verticalPadding = CityLook.rowPadding(SettingsBook.bool(settings, "gen.compact"))) {
                        Text(familyLabel(f), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                        Text(
                            text = ExpertiseBook.dutyOf(f).joinToString(" · ") { "${it.icon} ${it.label}" },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(2f),
                        )
                    }
                    if (i < RoleFamily.entries.lastIndex) SectionDivider()
                }
            }
        }
        item {
            SectionHeader(stringResource(R.string.city_expertise_suggest), modifier = Modifier.padding(top = 12.dp))
            Row(modifier = Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                CityChip(stringResource(R.string.city_expertise_apply), selected = true, icon = "✨") {
                    var ok = 0
                    var fail = 0
                    suggestions.forEach { s ->
                        val seat = s.seat
                        if (seat != null) {
                            when (v5.assignModel(s.citizenId, seat)) {
                                is Outcome.Ok -> ok++
                                is Outcome.Err -> fail++
                            }
                        }
                    }
                    note = "✓ $ok" + if (fail > 0) " · ✗ $fail" else ""
                }
                CityHint(note)
            }
            SectionCard {
                if (suggestions.none { it.seat != null }) {
                    CityRow { CityHint(stringResource(R.string.city_expertise_empty)) }
                }
                suggestions.forEachIndexed { i, s ->
                    CityRow(verticalPadding = 8.dp) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.citizenName,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            CityHint(s.family?.let { familyLabel(it) } ?: "—")
                            if (s.seat != null) {
                                CityHint("${s.modelName} · ${s.score}")
                                if (s.why.isNotBlank()) CityHint(s.why, maxLines = 2)
                            } else {
                                CityHint(s.why)
                            }
                        }
                        if (s.seat != null) {
                            CityChip(stringResource(R.string.city_assign), icon = "➕") {
                                note = when (val r = v5.assignModel(s.citizenId, s.seat)) {
                                    is Outcome.Ok -> "${s.citizenName} ← ${s.modelName}"
                                    is Outcome.Err -> r.message
                                }
                            }
                        }
                    }
                    if (i < suggestions.lastIndex) SectionDivider()
                }
            }
        }
        item {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CityChip(stringResource(R.string.city_expertise_all), selected = showAll, icon = "🔭") { showAll = !showAll }
                CityHint(stringResource(R.string.city_expertise_models_n, board.models.size))
            }
        }
        visibleDomains.forEach { d ->
            val hits = remember(d, board.models) { ExpertiseBook.modelsIn(d, board.models, minStrength = 50) }
            item {
                SectionHeader("${d.icon} ${d.label} · ${hits.size}", modifier = Modifier.padding(top = 10.dp))
                SectionCard {
                    if (hits.isEmpty()) {
                        CityRow { CityHint(stringResource(R.string.city_expertise_none)) }
                    }
                    hits.take(8).forEachIndexed { i, (m, s) ->
                        val ex = remember(m.id) { ExpertiseBook.of(m.id.value, m.name, m.capabilities) }
                        val hit = ex.hits.firstOrNull { it.domain == d }
                        CityRow(verticalPadding = 8.dp) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = m.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                CityHint(m.id.value)
                                if (hit != null) CityHint("${hit.why} · ${hit.basis.label}")
                            }
                            CityPill(s.toString(), MaterialTheme.colorScheme.primary)
                        }
                        if (i < minOf(hits.size, 8) - 1) SectionDivider()
                    }
                }
            }
        }
    }
}
