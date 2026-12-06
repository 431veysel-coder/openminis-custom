package com.openminis.app.ui.team

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.agent.team.MemberTrace
import com.openminis.app.agent.team.TeamBoardStore
import com.openminis.app.agent.team.TeamChat

/**
 * [2026-12-06 · g87/g88] **Ekip panosu** — izler + sohbet + sıra.
 *
 * ## Neden tek ekran, üç sekme
 *
 * Kullanıcının iki isteği (`g87` üye izi/karşılaştırma, `g88` canlı sohbet)
 * aynı soruyu soruyor: *"şu an ekipte ne oluyor?"* İki ayrı ekran, kullanıcıyı
 * ikiye böler; tek ekranda sekmeler arasında geçmek aynı bağlamı korur.
 *
 * ## Kural: çekirdek ne diyorsa o görünür
 *
 * Ekran hesap **yapmaz**. Metinler [MemberTrace] ve [TeamChat]'ten gelir; burada
 * yalnız seçim (hangi üye, hangi sekme) ve giriş kutusu var. Böylece aynı
 * bilgi iki yerde iki türlü hesaplanmaz — bu depoda ölçülmüş hata sınıfı.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamBoardScreen(
    members: List<String>,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var tab by remember { mutableIntStateOf(0) }
    var version by remember { mutableIntStateOf(0) }
    var draft by remember { mutableStateOf("") }
    var to by remember { mutableStateOf(TeamChat.TO_ALL) }
    var textFilter by remember { mutableStateOf("") }

    // Depo dosyadan bir kez yüklenir; sonra bellekten okunur (disk her
    // yeniden çizimde okunmaz — eski LogManagement dersi).
    LaunchedEffect(Unit) {
        TeamBoardStore.load(context.filesDir.resolve("team-board"))
        version = TeamBoardStore.version()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.team_board_title)) },
                navigationIcon = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.common_back)) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }) {
                    Text(
                        stringResource(R.string.team_board_tab_traces),
                        modifier = Modifier.padding(12.dp),
                    )
                }
                Tab(selected = tab == 1, onClick = { tab = 1 }) {
                    Text(
                        stringResource(R.string.team_board_tab_chat),
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }

            when (tab) {
                0 -> TracesTab(members = members, version = version)
                else -> ChatTab(
                    version = version,
                    draft = draft,
                    onDraft = { draft = it },
                    to = to,
                    onTo = { to = it },
                    members = members,
                    textFilter = textFilter,
                    onFilter = { textFilter = it },
                    onSend = {
                        TeamBoardStore.updateChat { s ->
                            TeamChat.post(s, from = "kullanıcı", to = to, text = draft, atMs = System.currentTimeMillis())
                        }
                        draft = ""
                        version = TeamBoardStore.version()
                        TeamBoardStore.save(context.filesDir.resolve("team-board"))
                    },
                    onRefresh = { version = TeamBoardStore.version() },
                )
            }
        }
    }
}

@Composable
private fun TracesTab(members: List<String>, version: Int) {
    val events = remember(version) { TeamBoardStore.events() }
    val shown = if (members.isEmpty()) events.map { it.member }.distinct() else members

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        if (TeamBoardStore.droppedEvents > 0) {
            Text(
                stringResource(R.string.team_board_overflow, TeamBoardStore.droppedEvents),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (shown.isEmpty()) {
            Text(stringResource(R.string.team_board_empty), style = MaterialTheme.typography.bodyMedium)
            return@Column
        }
        shown.forEach { name ->
            Text(
                text = MemberTrace.section(events, name),
                fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            val stuck = MemberTrace.stuck(events, name)
            if (stuck != null) {
                Text(
                    "⚠ $stuck",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun ChatTab(
    version: Int,
    draft: String,
    onDraft: (String) -> Unit,
    to: String,
    onTo: (String) -> Unit,
    members: List<String>,
    textFilter: String,
    onFilter: (String) -> Unit,
    onSend: () -> Unit,
    onRefresh: () -> Unit,
) {
    val state = remember(version) { TeamBoardStore.chat() }
    val problems = remember(version) { TeamChat.problems(state, System.currentTimeMillis()) }
    val targets = listOf(TeamChat.TO_ALL, TeamChat.TO_LEADER) + members

    Column(Modifier.fillMaxSize().padding(12.dp)) {
        if (problems.isNotEmpty()) {
            problems.take(4).forEach {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            targets.take(4).forEach { t ->
                FilterChip(selected = to == t, onClick = { onTo(t) }, label = { Text(t) })
            }
        }

        OutlinedTextField(
            value = textFilter,
            onValueChange = onFilter,
            label = { Text(stringResource(R.string.team_board_filter)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )

        LazyColumn(Modifier.weight(1f).padding(vertical = 8.dp)) {
            val lines = state.messages
                .filter { textFilter.isBlank() || it.text.contains(textFilter, ignoreCase = true) }
                .takeLast(60)
            items(lines) { m ->
                Text(
                    text = "${m.from} → ${m.to}: ${MemberTrace.mask(m.text)}",
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (m.kind == TeamChat.Kind.ERROR) FontWeight.Bold else FontWeight.Normal,
                    color = if (m.kind == TeamChat.Kind.ERROR) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
            val q = state.queue
            if (q.isNotEmpty()) {
                item {
                    Text(
                        "sıra: " + q.joinToString(" · ") { "${it.assignee}:${it.task.take(24)}" },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        OutlinedTextField(
            value = draft,
            onValueChange = onDraft,
            label = { Text(stringResource(R.string.team_board_message)) },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onRefresh) { Text(stringResource(R.string.team_board_refresh)) }
            TextButton(onClick = onSend, enabled = draft.isNotBlank()) {
                Text(stringResource(R.string.send))
            }
        }
    }
}
