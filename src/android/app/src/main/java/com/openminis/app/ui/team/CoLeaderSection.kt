package com.openminis.app.ui.team

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openminis.app.MinisApp
import com.openminis.app.R
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.team.Team
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsSection

/**
 * [p21 · 2026-12-11] **İkinci ortak** seçimi.
 *
 * ## Kullanıcının tarifi
 *
 * "Ekip lideri tek başına her şey yetişmeyebilir; ekip lideri için ikinci bir
 * ortak lazım. İki ortak görevleri denetlemeli, işleri kendi aralarında bölüp
 * ortak şekilde yapmalı."
 *
 * ## Ne değişiyor
 *
 * İkinci ortak seçilince: planı Lider yazar, **Ortak denetler** (gerekçeli veto
 * hakkı; gerekçesiz veto geçersiz sayılır), yürütmede adımlar iki ortak
 * arasında dengeli dağıtılır. Kurallar `CoLeaders` içinde, saf ve testli.
 *
 * ## Neden ayrı dosya
 *
 * `TeamEditorScreen` mimari tavanında (907 sınır). Bu dosya ~150 satır.
 */
@Composable
internal fun CoLeaderSection(
    team: Team,
    onPick: (instanceId: String?, modelId: String?) -> Unit,
) {
    val context = LocalContext.current
    val app = context.applicationContext as? MinisApp
    var picking by remember { mutableStateOf(false) }
    val entries: List<ModelEntry> = remember(picking) {
        if (!picking) emptyList()
        else app?.providerRepositoryOrNull?.allVisibleEntries().orEmpty()
    }

    val secili = remember(team.coOrchestratorProviderInstanceId, team.coOrchestratorModelId) {
        val pi = team.coOrchestratorProviderInstanceId
        val mi = team.coOrchestratorModelId
        if (pi == null || mi == null) null
        else {
            val repo = app?.providerRepositoryOrNull
            val entry = repo?.entriesFor(pi)?.firstOrNull { it.baseModel.id == mi }
            val inst = repo?.instance(pi)
            if (entry != null && inst != null) "${entry.model.displayName} · ${inst.label}" else mi
        }
    }

    SettingsSection(
        header = "Ortaklar",
        footer = if (secili == null) {
            "Tek ortak. İkinci ortak eklenirse planı denetler ve işi aralarında bölerler."
        } else {
            "Planı Lider yazar, Ortak denetler; yürütmede adımlar ikisi arasında bölüşülür."
        },
    ) {
        SettingsRow(
            title = "İkinci ortak",
            subtitle = secili ?: "Eklenmedi — tek ortak",
            icon = Icons.Default.PersonAdd,
            onClick = { picking = true },
        )
        if (secili != null) {
            SettingsRow(
                title = "Ortağı kaldır",
                titleColor = MaterialTheme.colorScheme.error,
                showDivider = false,
                onClick = { onPick(null, null) },
            )
        }
    }

    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            title = { Text("İkinci ortağı seç") },
            text = {
                if (entries.isEmpty()) {
                    Text(stringResource(R.string.teams_no_models))
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 420.dp)) {
                        items(entries) { entry ->
                            val inst = app?.providerRepositoryOrNull?.instance(entry.providerInstanceId)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onPick(entry.providerInstanceId, entry.baseModel.id)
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
                                    inst?.label ?: entry.baseModel.id,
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
