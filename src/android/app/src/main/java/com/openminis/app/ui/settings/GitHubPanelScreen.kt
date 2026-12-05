package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.remote.GitHubRuns
import com.openminis.app.ui.components.MinisButton
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [urun-v2 · 13] Settings › Minis X › CI runs.
 *
 * Son 20 GitHub Actions koşusu. Okuma **ağ gerektirir**; bu yüzden ekran
 * açıkken bir kez okur, kullanıcı "Yenile"ye basınca tekrar.
 *
 * Neden token yok: public depo, anonim API 60 istek/saat veriyor. Kullanıcının
 * token'ı olsa da bu ekran onu okumuyor — bir ayar ekranının gizli anahtar
 * istemesi, göstermediği bir şeyi kullanmak olurdu.
 *
 * Ağ hatası **boş liste değil**, ayrı bir durumdur: "koşu yok" ile "GitHub'a
 * ulaşılamadı" farklı şeyler söyler ve ikisini aynı boş ekranla göstermek
 * kullanıcıya yanlış bilgi verir.
 */
@Composable
fun GitHubPanelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<PanelState>(PanelState.Loading) }

    suspend fun load() {
        state = PanelState.Loading
        state = withContext(Dispatchers.IO) { fetch() }
    }

    LaunchedEffect(Unit) { load() }

    SettingsScaffold(
        title = stringResource(R.string.gh_panel_title),
        onBack = onBack,
        actions = {
            TextButton(onClick = { scope.launch { load() } }) {
                Icon(Icons.Outlined.Refresh, contentDescription = null)
            }
        },
    ) {
        when (val current = state) {
            PanelState.Loading -> SettingsSection {
                SettingsCardBlock { Text(stringResource(R.string.gh_panel_loading)) }
            }
            is PanelState.Failed -> SettingsSection(
                header = stringResource(R.string.gh_panel_section_error),
                footer = current.detail,
            ) {
                SettingsCardBlock {
                    Text(stringResource(R.string.gh_panel_error_line, current.httpCode))
                }
            }
            is PanelState.Loaded -> {
                if (current.runs.isEmpty()) {
                    SettingsSection(footer = stringResource(R.string.gh_panel_empty_footer)) {
                        SettingsCardBlock { Text(stringResource(R.string.gh_panel_empty)) }
                    }
                } else {
                    SettingsSection(
                        header = stringResource(R.string.gh_panel_section_runs),
                        footer = if (current.skipped > 0) {
                            stringResource(R.string.gh_panel_skipped, current.skipped)
                        } else {
                            null
                        },
                    ) {
                        current.runs.forEachIndexed { index, run ->
                            SettingsRow(
                                title = run.name,
                                subtitle = buildString {
                                    append(run.branch.ifEmpty { "—" })
                                    append(" · ")
                                    append(GitHubRuns.humanDuration(GitHubRuns.durationMs(run)))
                                },
                                showDivider = index != current.runs.lastIndex,
                                minHeight = 64.dp,
                                trailing = {
                                    Text(
                                        text = stateLabel(run.stateKey),
                                        color = stateColor(run.stateKey),
                                        style = MaterialTheme.typography.labelMedium,
                                    )
                                },
                                onClick = null,
                            )
                        }
                    }
                }
            }
        }

        SettingsSection(footer = stringResource(R.string.gh_panel_footer)) {
            SettingsCardBlock {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = GitHubRuns.REPO_PATH,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                    MinisButton(onClick = {
                        com.openminis.app.ui.browser.BrowserExternalSchemeHandler.handle(
                            context,
                            "https://github.com/${GitHubRuns.REPO_PATH}/actions",
                            com.openminis.app.ui.browser.BrowserExternalSchemeHandler.Origin.USER_INITIATED,
                        )
                    }) {
                        Text(stringResource(R.string.gh_panel_open_web))
                    }
                }
            }
        }
    }
}

private sealed interface PanelState {
    data object Loading : PanelState
    data class Loaded(val runs: List<GitHubRuns.WorkflowRun>, val skipped: Int) : PanelState
    data class Failed(val httpCode: Int, val detail: String) : PanelState
}

private fun fetch(): PanelState = runCatching {
    val connection = (URL(GitHubRuns.RUNS_URL).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 10_000
        readTimeout = 15_000
        setRequestProperty("Accept", "application/vnd.github+json")
        setRequestProperty("User-Agent", "minis-x-android")
    }
    try {
        val code = connection.responseCode
        if (code != 200) {
            PanelState.Failed(code, connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty().take(300))
        } else {
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            val parsed = GitHubRuns.parse(body)
            PanelState.Loaded(parsed.runs, parsed.skipped)
        }
    } finally {
        connection.disconnect()
    }
}.getOrElse { PanelState.Failed(-1, it.message.orEmpty()) }

@Composable
private fun stateLabel(key: String): String = when (key) {
    "success" -> stringResource(R.string.gh_state_success)
    "failure" -> stringResource(R.string.gh_state_failure)
    "cancelled" -> stringResource(R.string.gh_state_cancelled)
    "in_progress" -> stringResource(R.string.gh_state_running)
    "queued", "waiting", "pending" -> stringResource(R.string.gh_state_queued)
    "skipped" -> stringResource(R.string.gh_state_skipped)
    else -> key
}

@Composable
private fun stateColor(key: String) = when (key) {
    "success" -> MaterialTheme.colorScheme.primary
    "failure" -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
}
