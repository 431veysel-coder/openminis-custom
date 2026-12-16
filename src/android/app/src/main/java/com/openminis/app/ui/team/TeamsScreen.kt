package com.openminis.app.ui.team

import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.common.rememberIo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamStore
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [MINIS-OZEL 11.4] Home toolbar › Ekip.
 *
 * Slice 1 owns the entry point and the roster storage: creating, naming and
 * deleting a team works and survives a restart, because a team is a plain JSON
 * file (see [TeamStore]). What a team can DO — the orchestrator loop, member
 * tool belts, peer questions — arrives on top of this store, so the screen
 * never has to be redesigned to accept it.
 *
 * Deliberately no member editor here yet: adding members without a run loop
 * would produce teams that look finished and do nothing.
 */
@Composable
fun TeamsScreen(
    onBack: () -> Unit,
    onOpenTeam: (String) -> Unit,
    /** [MINIS-OZEL 11.5 · 37064] Open the council runs list. Null hides the row. */
    onOpenRuns: (() -> Unit)? = null,
    /** [37055] Open the task hall. */
    onOpenTasks: () -> Unit = {},
    /** [g87/g88 · 2026-12-06] Üye izleri + ekip sohbeti panosu. */
    onOpenBoard: () -> Unit = {},
    /**
     * [2026-12-12] Hazır ekipler: şablon seç, model ata, kur.
     *
     * Neden ayrı ekran: `TeamsScreen` bir **liste**; şablon seçimi ise bir
     * **kurulum akışı** (kadro önizlemesi + uyarılar + model ataması). İkisini
     * tek ekrana sıkıştırmak, listeyi 12 şablonla doldurur ve "ekibim nerede"
     * sorusunu kaybettirirdi. Boş liste durumunda zaten bir davet var; bu satır
     * her durumda görünür çünkü kullanıcı ikinci, üçüncü ekibi de kurabilir.
     */
    onOpenReady: () -> Unit = {},
    /** [2026-12-13] Çalışan ekipler: canlı yük + sıra + durdur/sürdür. */
    onOpenRunning: () -> Unit = {},
    /** [2026-12-14] Minix Control Panel — sistem/modeller/hafıza/işlemler. */
    onOpenPanel: () -> Unit = {},
    /** [2026-12-14] Kurum şeması — diyagram. */
    onOpenSchema: () -> Unit = {},
    /** [2026-12-14] Kadro ve roller — alan/lider/üye/kural/araç/alt ajan. */
    onOpenRoster: () -> Unit = {},
    /** [2026-12-14] Sağlayıcı tarama — ücretsiz katman, limit, model listesi. */
    onOpenScan: () -> Unit = {},
    /** [2026-12-14] Model radarı — sağlayıcı başına model/kategori/ücretsiz. */
    onOpenRadar: () -> Unit = {},
    /** [City] Şehir — avatarlar, şikayet, dağıtım, odalar, çoklu model, analiz. */
    onOpenCity: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    // Re-read on every mutation: the list is a handful of small files, and a
    // cached copy would go stale the moment another screen writes one.
    var generation by remember { mutableStateOf(0) }
    // [2026-12-05] Hazır ekipler. Liste BOŞSA tohumlanır; dolu ise hiçbir şeye
    // dokunulmaz (kullanıcı ekibini sildiyse geri gelmemeli).
    //
    // Model listesi buradan okunur: tohumlama üyeleri **gerçekten var olan**
    // modellere bağlar. Sağlayıcı deposu yoksa aday havuzu boş kalır ve üyeler
    // oturumun modelini devralır — uydurma model kimliği yazılmaz.
    val providerConfig = (context.applicationContext as? com.openminis.app.MinisApp)
        ?.providerRepositoryOrNull
        ?.config
        ?.collectAsState()
        ?.value
    // Liste önce diskten okunur (ilk kare boş görünmesin), tohumlama
    // `LaunchedEffect` içinde: composable gövdesinde disk yazmak, yeniden
    // çizimde tekrar çalışabilecek bir yan etkidir.
    // [2026-12-14] Disk okuması arka planda — composition içinde okumak ANR.
    val teamsYuk = rememberIo(generation) { TeamStore.list(context) }
    var teams by remember { mutableStateOf(emptyList<com.openminis.app.data.team.Team>()) }
    androidx.compose.runtime.LaunchedEffect(teamsYuk) {
        teamsYuk.valueOrNull()?.let { teams = it }
    }
    var seededNames by remember { mutableStateOf<List<String>>(emptyList()) }
    androidx.compose.runtime.LaunchedEffect(generation, providerConfig) {
        val (list, wrote) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val (l, w) = com.openminis.app.agent.team.TeamSeed.seedIfEmpty(context, providerConfig)
            // [2026-12-14] Planlayıcı **her zaman** kurulu: işi bölen katman.
            // Yoksa kullanıcı elle bölmek zorunda kalıyor ve lider incelemesi
            // (TeamRework) çağıransız kalıyordu.
            val yeni = com.openminis.app.agent.team.TeamSeed.ensurePlanner(context, providerConfig)
            if (yeni != null) {
                (com.openminis.app.data.team.TeamStore.list(context)) to (w + yeni.name)
            } else l to w
        }
        teams = list
        if (wrote.isNotEmpty()) seededNames = wrote
    }

    var showCreate by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }
    var pendingDelete by remember { mutableStateOf<Team?>(null) }

    SettingsScaffold(
        title = stringResource(R.string.teams_title),
        onBack = onBack,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    newName = ""
                    showCreate = true
                },
                icon = { Icon(Icons.Default.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.teams_new)) },
            )
        },
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(bottom = 96.dp),
        ) {
            // ── 1 · GENEL ────────────────────────────────────────────────
            // Kontrol paneli tek satır: uygulamanın bütün modülleri orada.
            // Bellek katmanları da panelin içinde — burada tekrar etmiyoruz.
            SettingsSection(header = "Genel") {
                SettingsRow(
                    title = "Kontrol paneli",
                    subtitle = "Sistem · modeller · ekipler · hafıza · işlemler",
                    showDivider = false,
                    onClick = onOpenPanel,
                )
            }

            // ── 2 · CANLI ────────────────────────────────────────────────
            // "Şu an ne oluyor" — hangi ekip çalışıyor, kaç üye, ne kadar RAM.
            if (onOpenRuns != null) {
                val live = com.openminis.app.agent.team.CouncilLiveRegistry
                    .runs.collectAsState().value
                SettingsSection(
                    header = "Canlı",
                    footer = "Çalışan ve sırada bekleyen ekipler. Eşzamanlı tavan " +
                        "ölçülen boş RAM'den hesaplanır.",
                ) {
                    SettingsRow(
                        title = "Çalışan ekipler",
                        subtitle = "Kim çalışıyor, kaç üye, ne kadar RAM, sırada ne var",
                        showDivider = true,
                        onClick = onOpenRunning,
                    )
                    SettingsRow(
                        title = stringResource(R.string.council_section_running),
                        subtitle = if (live.isEmpty()) {
                            stringResource(R.string.council_empty_title)
                        } else {
                            live.values.sortedByDescending { it.startedAtMs }
                                .joinToString(" · ") { it.teamName }
                        },
                        showDivider = false,
                        onClick = onOpenRuns,
                    )
                }
            }

            // ── 3 · YAPI ─────────────────────────────────────────────────
            // Kurumun kendisi: şema, kadro, hazır ekipler. Hepsi "neyimiz var".
            SettingsSection(
                header = "Yapı",
                footer = "Kurum şeması bağları ve konumları gösterir; kadro " +
                    "rolleri, kuralları, araçları ve alt ajanları.",
            ) {
                SettingsRow(
                    title = "Kurum şeması",
                    subtitle = com.openminis.app.agent.org.OrgSchema.summary() + " · güzergâhlar",
                    showDivider = true,
                    onClick = onOpenSchema,
                )
                SettingsRow(
                    title = "Kadro ve roller",
                    subtitle = com.openminis.app.agent.org.OrgRoster.teams.size.toString() +
                        " ekip · " + com.openminis.app.agent.org.OrgRoster.totalMembers() +
                        " üye · alan, lider, kural, araç, alt ajan",
                    showDivider = true,
                    onClick = onOpenRoster,
                )
                SettingsRow(
                    title = "Hazır ekipler",
                    subtitle = "Kadrosu ve modeli hazır şablonlardan seç, tek dokunuşla kur",
                    showDivider = true,
                    onClick = onOpenReady,
                )
                // [2026-12-14] Tarama — "hangi model var, hangisi ücretsiz,
                // limiti ne". Ayrı ekran: sonuç listesi uzun ve sayfa
                // yığınını bozuyordu.
                SettingsRow(
                    title = "Model radarı",
                    subtitle = "Sağlayıcı başına: kaç model · kaçı kullanılabilir · " +
                        "kaçı ücretsiz · kategori kategori",
                    showDivider = true,
                    onClick = onOpenRadar,
                )
                SettingsRow(
                    title = "Sağlayıcı tarama",
                    subtitle = "Hangi model var · hangisi ücretsiz · limit ne · kaynaklı",
                    showDivider = onOpenCity != null,
                    onClick = onOpenScan,
                )
                if (onOpenCity != null) {
                    SettingsRow(
                        title = stringResource(R.string.city_entry_title),
                        subtitle = stringResource(R.string.city_entry_subtitle),
                        showDivider = false,
                        onClick = onOpenCity,
                    )
                }
            }

            // ── 4 · İŞLER ────────────────────────────────────────────────
            SettingsSection(header = "İşler") {
                SettingsRow(
                    title = stringResource(R.string.task_hall_title),
                    subtitle = stringResource(R.string.task_hall_hint),
                    showDivider = true,
                    onClick = onOpenTasks,
                )
                SettingsRow(
                    title = stringResource(R.string.team_board_title),
                    subtitle = stringResource(R.string.team_board_hint),
                    showDivider = false,
                    onClick = onOpenBoard,
                )
            }

            // ── 5 · EKİPLERİM ────────────────────────────────────────────
            SettingsSection(
                header = stringResource(R.string.teams_section_rosters),
                footer = stringResource(R.string.teams_footer),
            ) {
                if (teams.isEmpty()) {
                    SettingsRow(
                        title = stringResource(R.string.teams_empty_title),
                        subtitle = stringResource(R.string.teams_empty_subtitle),
                        showDivider = false,
                    )
                } else {
                    teams.forEachIndexed { index, team ->
                        SettingsRow(
                            title = team.name,
                            subtitle = memberSummary(team),
                            onClick = { onOpenTeam(team.id) },
                            showDivider = index < teams.lastIndex,
                            trailing = {
                                Row {
                                    // [EYS · §22.1] Kopyala: aynı kadro, yeni
                                    // kimlik ve boş pano (eski pano eski ekibin
                                    // geçmişidir).
                                    IconButton(onClick = {
                                        TeamStore.duplicate(context, team.id)
                                        generation++
                                    }) {
                                        Icon(
                                            Icons.Outlined.ContentCopy,
                                            contentDescription = stringResource(R.string.teams_duplicate),
                                        )
                                    }
                                    IconButton(onClick = { pendingDelete = team }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.teams_delete),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    if (showCreate) {
        AlertDialog(
            onDismissRequest = { showCreate = false },
            title = { Text(stringResource(R.string.teams_new)) },
            text = {
                Column {
                    Text(
                        stringResource(R.string.teams_name_hint),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it.take(Team.MAX_NAME_CHARS) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        placeholder = { Text(stringResource(R.string.teams_name_placeholder)) },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newName.isNotBlank(),
                    onClick = {
                        TeamStore.create(context, newName)
                        showCreate = false
                        generation++
                    },
                ) { Text(stringResource(R.string.teams_create)) }
            },
            dismissButton = {
                TextButton(onClick = { showCreate = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    pendingDelete?.let { team ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.teams_delete)) },
            text = { Text(stringResource(R.string.teams_delete_confirm, team.name)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        // [g20 · 2026-12-05] Ekip silinince **panosu da** silinir.
                        // Eskiden yalnız ekip dosyası gidiyordu: panosu ve
                        // görevleri sahipsiz kalıyor, bir sonraki aynı kimlikli
                        // ekip onları miras alıyordu. `delete` yazılmış ama
                        // hiç çağrılmamıştı (üreten var, kullanan yok).
                        com.openminis.app.agent.team.TaskStore.delete(context, team.id)
                        TeamStore.delete(context, team.id)
                        pendingDelete = null
                        generation++
                    },
                ) { Text(stringResource(R.string.delete)) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

/**
 * One line under a team's name. Until the run loop exists a roster holds no
 * members, so the honest subtitle says what the team IS rather than pretending
 * to a state it has not reached.
 */
@Composable
private fun memberSummary(team: Team): String =
    if (team.members.isEmpty()) {
        stringResource(R.string.teams_row_no_members)
    } else {
        stringResource(R.string.teams_row_members, team.members.size)
    }
