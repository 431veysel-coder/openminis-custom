package com.openminis.app.ui.team

import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.MinisApp
import com.openminis.app.agent.team.MemberToolBelt
import com.openminis.app.agent.team.TeamRoles
import com.openminis.app.R
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.OzelFeatures
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import com.openminis.app.data.team.TeamStore
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [MINIS-OZEL 11.4 S2] One team: its name and its roster.
 *
 * [37060] The screen now also carries the team's MODE and each member's BELT.
 *
 * 11.4 deliberately showed no tools: "a per-member checkbox would be a promise
 * the runner does not yet honour". That was true — `TeamMember.tools` was stored
 * and read by nobody. 37060 makes the belt real at three layers (schema, tool
 * dispatcher, `team_run` guard), so the setting can be shown without lying. The
 * role comes first and the checkboxes are the exception, because the user's
 * model is "this member is a researcher", not "this member has nine tools".
 *
 * The model picker lists only ENABLED providers' visible models, and each row
 * shows its provider — the two things a user needs to avoid picking a
 * credential-less instance and wondering why the team is silent.
 */
@Composable
fun TeamEditorScreen(
    teamId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var team by remember(teamId) { mutableStateOf(TeamStore.get(context, teamId)) }
    var dirty by remember(teamId) { mutableStateOf(false) }
    var memberDialog by remember { mutableStateOf<TeamMember?>(null) }
    // [g104 · 2026-12-07] Üye ayrıntısı. Veri vardı (model, kural, araç,
    // karne) ama yalnız konsey ekranında çiziliyordu; handoff modunda hiçbir
    // yerde görünmüyordu.
    var detailMember by remember { mutableStateOf<TeamMember?>(null) }
    var editingMemberIndex by remember { mutableStateOf(-1) }
    // [37060] The mode picker. A dialog rather than a dropdown because each mode
    // needs a sentence of explanation — a row that says only "Council" leaves the
    // user guessing whether it costs ten times the tokens.
    var modeDialog by remember { mutableStateOf(false) }
    // [CONCURRENCY] Dalga boyutu ve max tur diyalogları
    var waveSizeDialog by remember { mutableStateOf(false) }
    var maxRoundsDialog by remember { mutableStateOf(false) }
    // [F6 · 2026-11-30] Kadro tavanı artık **sessiz kırpmıyor**.
    // `onConfirm` `members.take(MAX_MEMBERS)` yapıyordu: 25. üye eklenince
    // liste sessizce 24'e düşüyor, kullanıcı "ekledim ama yok" diyordu.
    // Reddin cümlesi `CouncilScaling.teamSizeRefusal`'dan geliyor ve o sabit
    // artık `Team.MAX_MEMBERS`'a bağlı: "24" tek yerde yaşıyor.
    var capNotice by remember(teamId) { mutableStateOf<String?>(null) }
    val councilEnabled = remember {
        OzelFeatures.isEnabled(context, OzelFeatures.Feature.COUNCIL)
    }

    val current = team
    if (current == null) {
        SettingsScaffold(title = stringResource(R.string.teams_title), onBack = onBack) {
            SettingsSection {
                SettingsRow(
                    title = stringResource(R.string.teams_missing),
                    subtitle = stringResource(R.string.teams_missing_subtitle),
                    showDivider = false,
                )
            }
        }
        return
    }

    fun persist(next: Team) {
        team = TeamStore.save(context, next)
        dirty = true
    }

    detailMember?.let { m ->
        com.openminis.app.ui.team.MemberDetailSheet(
            member = m,
            score = null,
            onDismiss = { detailMember = null },
        )
    }

    SettingsScaffold(
        title = current.name,
        onBack = onBack,
        actions = {
            if (dirty) {
                TextButton(onClick = {
                    TeamStore.save(context, team ?: current)
                    dirty = false
                }) { Text(stringResource(R.string.teams_save)) }
            }
        },
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsSection(header = stringResource(R.string.teams_section_identity)) {
                NameField(
                    value = current.name,
                    label = stringResource(R.string.teams_name_label),
                    onValueChange = { persist(current.copy(name = it.take(Team.MAX_NAME_CHARS))) },
                )
            }

            SettingsSection(
                header = stringResource(R.string.teams_section_rules),
                footer = stringResource(R.string.teams_rules_footer),
            ) {
                RulesEditor(
                    rules = current.rules,
                    onChange = { persist(current.copy(rules = it)) },
                )
            }

            // [37060] The mode is the most expensive decision on this screen, so
            // it sits above the roster: a user who picks "council" and five
            // members should meet the cost question before the roster, not after.
            SettingsSection(
                header = stringResource(R.string.teams_section_mode),
                footer = when (current.mode) {
                    TeamMode.HANDOFF -> stringResource(R.string.teams_mode_handoff_desc)
                    TeamMode.FANOUT -> stringResource(R.string.teams_mode_fanout_desc)
                    TeamMode.COUNCIL -> stringResource(R.string.teams_mode_council_desc)
                },
            ) {
                SettingsRow(
                    title = stringResource(R.string.teams_mode_label),
                    subtitle = when (current.mode) {
                        TeamMode.HANDOFF -> stringResource(R.string.teams_mode_handoff)
                        TeamMode.FANOUT -> stringResource(R.string.teams_mode_fanout)
                        TeamMode.COUNCIL -> stringResource(R.string.teams_mode_council)
                    },
                    showDivider = false,
                    onClick = { modeDialog = true },
                )
            }

            // [CONCURRENCY] Eşzamanlılık ayarları — ekip başına dalga boyutu ve tur.
            // Cihaz politikası (RAM, ağ, ısı) varsayılan verir; ekip ayarlarsa üstüne yazar.
            // Tavan: Team.MAX_WAVE_SIZE (5) ve süreç-genel MAX_CONCURRENT (6, bir tane rezerve).
            SettingsSection(
                header = stringResource(R.string.teams_section_concurrency),
                footer = stringResource(R.string.teams_concurrency_footer),
            ) {
                // Wave size: kaç üye aynı anda konuşur
                SettingsRow(
                    title = stringResource(R.string.teams_wave_size_label),
                    subtitle = current.waveSize?.let {
                        stringResource(R.string.teams_wave_size_value, it)
                    } ?: stringResource(R.string.teams_wave_size_auto),
                    showDivider = true,
                    onClick = { waveSizeDialog = true },
                )
                // Max rounds: en fazla kaç tur
                SettingsRow(
                    title = stringResource(R.string.teams_max_rounds_label),
                    subtitle = current.maxRounds?.let {
                        stringResource(R.string.teams_max_rounds_value, it)
                    } ?: stringResource(R.string.teams_max_rounds_auto),
                    showDivider = false,
                    onClick = { maxRoundsDialog = true },
                )
            }

            // [g103 · 2026-12-07] Kadro denetimi. Ölçülen arıza: RosterAudit
            // çekirdeği yazıldı (rol çakışması, model yok, kural yok) ama
            // HİÇBİR yerden çağrılmadı — R8 attı. Ölçülen koşuda üç üye aynı
            // roldeydi ve `unanimous 5` tek görüşü fikir birliği gibi gösterdi.
            run {
                val findings = remember(current.members) {
                    com.openminis.app.agent.team.RosterAudit(current.members).run()
                }
                if (findings.isNotEmpty()) {
                    SettingsSection(
                        header = stringResource(R.string.teams_section_members),
                    ) {
                        findings.forEachIndexed { i, f ->
                            SettingsRow(
                                title = f.message,
                                subtitle = f.suggestion,
                                showDivider = i != findings.lastIndex,
                            )
                        }
                    }
                }
            }

            // [p21] İkinci ortak: kural varsa ama seçilemiyorsa kullanıcı için yoktur.
            CoLeaderSection(
                team = current,
                onPick = { pi, mi ->
                    persist(current.copy(
                        coOrchestratorProviderInstanceId = pi,
                        coOrchestratorModelId = mi,
                    ))
                },
            )
            SettingsSection(
                header = stringResource(R.string.teams_section_members),
                footer = if (current.members.size < Team.MIN_MEMBERS) {
                    stringResource(R.string.teams_need_members, Team.MIN_MEMBERS)
                } else {
                    stringResource(R.string.teams_members_footer)
                },
            ) {
                if (current.members.isEmpty()) {
                    SettingsRow(
                        title = stringResource(R.string.teams_row_no_members),
                        subtitle = stringResource(R.string.teams_add_member_hint),
                        showDivider = false,
                    )
                } else {
                    current.members.forEachIndexed { index, member ->
                        SettingsRow(
                            // [EYS §22.1] Arşivli üye listede kalır (soluk,
                            // "arşiv" etiketli) — silinmiş görünürse kullanıcı
                            // yeniden ekler ve iki kayıt doğar.
                            title = if (member.archived) {
                                stringResource(R.string.teams_member_archived_title, member.name)
                            } else {
                                member.name
                            },
                            titleColor = if (member.archived) {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f)
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            subtitle = memberSubtitle(
                                context = context,
                                member = member,
                                roleText = roleLabel(member.role),
                                toolCountLabel = stringResource(
                                    R.string.teams_member_tool_count,
                                    com.openminis.app.agent.team.MemberToolBelt.resolve(
                                        com.openminis.app.agent.AgentKind.MEMBER,
                                        member.role,
                                        member.tools,
                                    ).size,
                                ),
                            ),
                            minHeight = 64.dp,
                            onClick = {
                                editingMemberIndex = index
                                memberDialog = member
                            },
                            showDivider = index < current.members.lastIndex,
                            trailing = {
                                Row {
                                    // [g104] Ayrıntı: düzenlemeye girmeden
                                    // "bu kim, neyle çalışıyor" cevabı.
                                    IconButton(onClick = { detailMember = member }) {
                                        Icon(
                                            Icons.Outlined.Info,
                                            contentDescription = stringResource(R.string.team_member_detail),
                                        )
                                    }
                                    // [EYS · §22.1] Arşivle / geri al: kayıt
                                    // korunur, kadro dışına çıkar.
                                    IconButton(onClick = {
                                        persist(
                                            current.copy(
                                                members = current.members.mapIndexed { i, m ->
                                                    if (i == index) m.copy(archived = !m.archived) else m
                                                },
                                            ),
                                        )
                                    }) {
                                        Icon(
                                            if (member.archived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                            contentDescription = stringResource(
                                                if (member.archived) R.string.teams_member_unarchive
                                                else R.string.teams_member_archive,
                                            ),
                                        )
                                    }
                                    // [EYS · §22.1] Çoğalt: aynı rol/model/araç.
                                    IconButton(
                                        enabled = current.members.size < Team.MAX_MEMBERS,
                                        onClick = {
                                            persist(
                                                current.copy(
                                                    members = current.members + TeamStore.duplicateMember(
                                                        member,
                                                        current.members,
                                                    ),
                                                ),
                                            )
                                        },
                                    ) {
                                        Icon(
                                            Icons.Outlined.ContentCopy,
                                            contentDescription = stringResource(R.string.teams_member_duplicate),
                                        )
                                    }
                                    IconButton(onClick = {
                                        persist(current.copy(members = current.members.filterIndexed { i, _ -> i != index }))
                                    }) {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = stringResource(R.string.teams_remove_member),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
                SettingsRow(
                    title = stringResource(R.string.teams_add_member),
                    icon = Icons.Default.Add,
                    showDivider = false,
                    titleColor = MaterialTheme.colorScheme.primary,
                    onClick = {
                        // [F6] Tavan: sessiz `take()` yerine sebep, cümle
                        // `CouncilScaling`'den. Yalnız TAVAN: `teamSizeRefusal`
                        // "en az 2 üye" de diyor ve ilk üyeyi engellerdi.
                        if (current.members.size >= Team.MAX_MEMBERS) {
                            capNotice = com.openminis.app.agent.team.CouncilScaling
                                .teamSizeRefusal(current.members.size + 1)
                            memberDialog = null
                        } else {
                            capNotice = null
                            editingMemberIndex = -1
                            memberDialog = TeamMember(name = "")
                        }
                    },
                )
                capNotice?.let { line ->
                    Text(
                        text = line,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    if (modeDialog) {
        TeamModeDialog(
            current = current.mode,
            councilEnabled = councilEnabled,
            onDismiss = { modeDialog = false },
            onPick = { mode ->
                persist(current.copy(mode = mode))
                modeDialog = false
            },
        )
    }

    // [CONCURRENCY] Diyaloglar composable gövdesinde olmalı: dosya sonunda
    // top-level durunca CI "Expecting a top level declaration" veriyordu.
    if (waveSizeDialog) {
        WaveSizeDialog(
            currentValue = current.waveSize,
            onDismiss = { waveSizeDialog = false },
            onConfirm = { value ->
                persist(current.copy(waveSize = value))
                waveSizeDialog = false
            },
        )
    }
    if (maxRoundsDialog) {
        MaxRoundsDialog(
            currentValue = current.maxRounds,
            onDismiss = { maxRoundsDialog = false },
            onConfirm = { value ->
                persist(current.copy(maxRounds = value))
                maxRoundsDialog = false
            },
        )
    }

    memberDialog?.let { draft ->
        MemberDialog(
            initial = draft,
            existingNames = current.members.map { it.name },
            onDismiss = { memberDialog = null },
            onConfirm = { member ->
                val members = current.members.toMutableList()
                if (editingMemberIndex in members.indices) {
                    members[editingMemberIndex] = member
                } else {
                    members += member
                }
                persist(current.copy(members = members.take(Team.MAX_MEMBERS)))
                memberDialog = null
            },
        )
    }
}

@Composable
private fun NameField(value: String, label: String, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    )
}

@Composable
private fun memberSubtitle(
    context: android.content.Context,
    member: TeamMember,
    /** [37060] Already-resolved tool count, formatted by the caller: this is not
     *  a @Composable, so it cannot call stringResource itself. */
    toolCountLabel: String,
    /** [Rol etiketi] Görünen rol adı, `roleLabel`'dan. Slug ("critic") satırda
     *  gösterilmiyordu: kullanıcı Türkçe seçip İngilizce anahtar okuyordu. */
    roleText: String,
): String {
    val parts = mutableListOf<String>()
    if (roleText.isNotBlank()) parts += roleText
    val label = modelLabel(context, member)
    if (label != null) parts += label
    // The tool count, because a member with no shell and a member with a shell
    // look identical on this row otherwise — and that difference is the one that
    // decides whether a run can install something.
    parts += toolCountLabel
    return parts.joinToString(" · ")
}

/** "DeepSeek V4.1 Flash · Evren API 2" — or a warning when the pin is stale. */
@Composable
private fun modelLabel(context: android.content.Context, member: TeamMember): String? {
    val app = context.applicationContext as? MinisApp ?: return null
    val repository = app.providerRepositoryOrNull ?: return null
    val instanceId = member.providerInstanceId
    val modelId = member.modelId
    if (instanceId.isNullOrBlank() || modelId.isNullOrBlank()) return null
    val entry = repository.entriesFor(instanceId).firstOrNull { it.baseModel.id == modelId }
    val instance = repository.instance(instanceId)
    return when {
        entry == null -> stringResource(R.string.teams_model_missing)
        instance == null -> stringResource(R.string.teams_model_missing)
        else -> "${entry.model.displayName} · ${instance.label}"
    }
}

@Composable
private fun MemberDialog(
    initial: TeamMember,
    existingNames: List<String>,
    onDismiss: () -> Unit,
    onConfirm: (TeamMember) -> Unit,
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(initial.name) }
    var role by remember { mutableStateOf(initial.role) }
    // [Rol etiketi] Ekranda görünen ad; anahtar `role`'de durur.
    val roleDisplay = roleLabel(role)
    var providerInstanceId by remember { mutableStateOf(initial.providerInstanceId) }
    var modelId by remember { mutableStateOf(initial.modelId) }
    // [37060] Empty = "the role decides". That is the same convention
    // `TeamMember.tools` already documented, so a team saved by 11.4 opens with
    // its role's belt rather than "no tools at all".
    var tools by remember { mutableStateOf(initial.tools) }
    var picking by remember { mutableStateOf(false) }
    // [p22] Karşıt üyeler — virgülle ayrılmış ad metni olarak düzenlenir.
    // Saklanan biçim liste; giriş biçimi metin. Doğrulama (kendine karşıtlık,
    // kadroda var olma, tavan) Rivalry.resolve'ta — burada yalnız ayrıştırma.
    var rivalsText by remember { mutableStateOf(initial.rivals.joinToString(", ")) }

    val app = context.applicationContext as? MinisApp
    val entries: List<ModelEntry> = remember(picking) {
        if (!picking) emptyList() else app?.providerRepositoryOrNull?.allVisibleEntries().orEmpty()
    }
    val chosenLabel = remember(providerInstanceId, modelId) {
        val repo = app?.providerRepositoryOrNull
        val entry = repo?.entriesFor(providerInstanceId.orEmpty())
            ?.firstOrNull { it.baseModel.id == modelId }
        val instance = providerInstanceId?.let { repo?.instance(it) }
        if (entry != null && instance != null) "${entry.model.displayName} · ${instance.label}" else null
    }

    // A duplicate name breaks the ledger: the orchestrator assigns work by name
    // and the parser resolves the speaker by it, so two "Araştırmacı" rows make
    // every assignment ambiguous.
    val duplicate = existingNames.any { it.equals(name.trim(), ignoreCase = true) && it != initial.name }
    val canSave = name.isNotBlank() && !duplicate

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initial.name.isBlank()) stringResource(R.string.teams_add_member)
                else stringResource(R.string.teams_edit_member),
            )
        },
        text = {
            // verticalScroll: with the belt section the dialog is taller than a
            // short screen, and a clipped dialog with no scroll is a dead end
            // (the Save button is still outside, but the last tool row is gone).
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(40) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.teams_member_name)) },
                    isError = duplicate,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (duplicate) {
                    Text(
                        stringResource(R.string.teams_member_duplicate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                // [Rol etiketi] Alan artık **görünen** adı taşır ("Eleştirmen"),
                // anahtarı değil ("critic"). Yazılan metin geri anahtara çevrilir:
                // kullanıcı "Eleştirmen" yazarsa kemer yine çözülür, serbest
                // cümle yazarsa olduğu gibi rol olur.
                //
                // Eşleme burada, **composable gövdesinde** kurulur: `onValueChange`
                // saklanan bir lambda olduğu için içinde `roleLabel` çağrılamaz
                // (CI: "invocations can only happen from the context of a
                // @Composable function"). Harita bir kez kurulur, lambda okur.
                val roleLabels = MemberToolBelt.KNOWN_ROLES.associateWith { roleLabel(it) }
                OutlinedTextField(
                    value = roleDisplay,
                    onValueChange = { typed ->
                        role = MemberToolBelt.roleKeyFromText(typed, roleLabels)
                            .take(Team.MAX_ROLE_CHARS)
                    },
                    label = { Text(stringResource(R.string.teams_member_role)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
                Text(
                    stringResource(R.string.teams_member_role_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                // [37127 · Roller] Rolun NE VERDIGI gorunur olsun. Onceden
                // kullanici "arastirmaci" yazip shell_execute bekliyor, aracin
                // neden yok oldugunu anlamiyordu; taninmayan bir rol ise
                // sessizce GENEL seti veriyordu.
                val roleResolved = RoleHint.of(role, tools)
                val roleLine = when (roleResolved.kind) {
                    RoleHint.Kind.NO_ROLE ->
                        stringResource(R.string.teams_role_tools_general)
                    RoleHint.Kind.EXPLICIT_TOOLS ->
                        stringResource(
                            R.string.teams_role_tools_explicit,
                            RoleHint.toolSummary(roleResolved.tools),
                        )
                    RoleHint.Kind.PRESET ->
                        stringResource(
                            R.string.teams_role_tools_preset,
                            RoleHint.toolSummary(roleResolved.tools),
                        )
                    RoleHint.Kind.UNKNOWN ->
                        stringResource(R.string.teams_role_tools_unknown)
                }
                Text(
                    roleLine,
                    style = MaterialTheme.typography.bodySmall,
                    // Taninmayan rol uyari renginde: sessiz davranis degil.
                    color = if (roleResolved.kind == RoleHint.Kind.UNKNOWN) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(top = 2.dp),
                )
                MemberRivalsField(
                    value = rivalsText,
                    onValueChange = { rivalsText = it },
                    otherNames = existingNames,
                    selfName = name.trim(),
                )
                TextButton(
                    onClick = { picking = true },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(
                        chosenLabel ?: stringResource(R.string.teams_pick_model),
                    )
                }
                // [37060] The belt, finally honest. Role first (the user's mental
                // model), checkboxes as the exception.
                MemberBeltSection(
                    role = role,
                    tools = tools,
                    onRoleChange = { picked ->
                        role = picked
                        // Picking a role resets a custom belt: a stale custom set
                        // from "engineer" silently becoming a "researcher"'s belt
                        // is how a reviewer ends up with a shell.
                        tools = emptyList()
                    },
                    onToolsChange = { tools = it },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    onConfirm(
                        initial.copy(
                            name = name.trim(),
                            role = role.trim(),
                            providerInstanceId = providerInstanceId,
                            modelId = modelId,
                            tools = tools,
                            rivals = parseRivals(rivalsText),
                        ),
                    )
                },
            ) { Text(stringResource(R.string.teams_save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text(stringResource(R.string.teams_pick_model)) },
            text = {
                if (entries.isEmpty()) {
                    Text(stringResource(R.string.teams_no_models))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(entries) { entry ->
                            val instance = app?.providerRepositoryOrNull?.instance(entry.providerInstanceId)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        providerInstanceId = entry.providerInstanceId
                                        modelId = entry.baseModel.id
                                        picking = false
                                    }
                                    .padding(horizontal = 4.dp, vertical = 10.dp),
                            ) {
                                Text(
                                    entry.model.displayName,
                                    style = MaterialTheme.typography.bodyLarge,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    instance?.label ?: entry.baseModel.id,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { picking = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

// [CONCURRENCY] Dalga boyutu (eşzamanlı üye) seçici
@Composable
private fun WaveSizeDialog(
    currentValue: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(currentValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.teams_wave_size_label)) },
        text = {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.teams_wave_size_dialog_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                // Auto option
                // RadioButton içerik LAMBDA'sı almıyor (Material3): etiket ayrı
                // satırda, tıklama da satırın tamamında. CI Compile bunu
                // yakaladı: "@Composable invocations can only happen from…".
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selected = null }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(
                        selected = selected == null,
                        onClick = null, // satırın kendisi tıklanabilir
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.teams_wave_size_auto))
                }
                // 1-5 options (capped by Team.MAX_WAVE_SIZE)
                (1..Team.MAX_WAVE_SIZE).forEach { i ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selected = i }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = selected == i,
                            onClick = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.teams_wave_size_value, i))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected); onDismiss() }) {
                Text(stringResource(R.string.teams_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel)) }
        },
    )
}

// [CONCURRENCY] Maksimum tur sayısı seçici
@Composable
private fun MaxRoundsDialog(
    currentValue: Int?,
    onDismiss: () -> Unit,
    onConfirm: (Int?) -> Unit,
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(currentValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.teams_max_rounds_label)) },
        text = {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    stringResource(R.string.teams_max_rounds_dialog_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(bottom = 12.dp),
                )
                // Auto option
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { selected = null }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.RadioButton(
                        selected = selected == null, onClick = null,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.teams_max_rounds_auto))
                }
                // 2-20 options
                listOf(2, 3, 4, 5, 6, 8, 10, 12, 15, 20).forEach { i ->
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { selected = i }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(
                            selected = selected == i, onClick = null,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.teams_max_rounds_value, i))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected); onDismiss() }) {
                Text(stringResource(R.string.teams_save))
            }
        },
        dismissButton = {
            TextButton(onClick = { onDismiss() }) { Text(stringResource(R.string.cancel)) }
        },
    )
}



/**
 * [2026-12-05] **Ekip kuralları — madde madde, silinebilir.**
 *
 * Neden serbest metin değil: kural, modelin uyup uymadığının okunabildiği tek
 * biçim. Tek paragrafta hem modelin hangi cümleye uyduğu belirsizleşir hem
 * kullanıcı ne yazdığını hatırlayamaz.
 *
 * Boş liste = [Team.defaultRules] (Türkçe kuralı dahil) uygulanır; ekranda bu
 * **görünür**, çünkü görünmeyen varsayılan "kuralım yok" sanılır.
 */
@Composable
private fun RulesEditor(rules: List<String>, onChange: (List<String>) -> Unit) {
    val effective = rules.ifEmpty { Team.defaultRules }
    var draft by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        effective.forEachIndexed { i, rule ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "• $rule",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                // Varsayılan kurallar silinemez gösterilmez: silmek isteyen
                // önce kendi listesini yazmalı (bkz. alttaki düğme).
                if (rules.isNotEmpty()) {
                    TextButton(onClick = { onChange(rules.filterIndexed { j, _ -> j != i }) }) {
                        Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        if (rules.isEmpty()) {
            Text(
                stringResource(R.string.teams_rules_default_note),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it.take(200) },
            singleLine = true,
            label = { Text(stringResource(R.string.teams_rules_add)) },
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        TextButton(
            enabled = draft.isNotBlank(),
            onClick = {
                onChange(effective + draft.trim())
                draft = ""
            },
        ) { Text(stringResource(R.string.teams_rules_add_button)) }
    }
}
