package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [2026-12-06 · g65] **Uygulama içi logcat** — kök/shell gerekmez.
 *
 * ## Neden
 *
 * `logcat` şu an yalnız `android-shizuku-cli` / kullanıcının kendi terminaliyle
 * okunabiliyor; Shizuku kapalıyken hiç okunamıyor. Oysa uygulama **kendi**
 * logcat'ini okuyabilir: `Runtime.exec("logcat -d")` uygulamanın kendi uid'iyle
 * çalışır ve yalnız erişebildiği satırları görür — bu tam olarak istediğimiz şey.
 *
 * ## Üç kural
 *
 * 1. **Kırpma sınırlı ve yazılı.** `-t 400` ile son 400 satır; ekran "son N
 *    satır" der. Tüm buffer'ı çekmek 5 MB'lık bir metni UI'a sokar.
 * 2. **Süzme iki eksen**: seviye (E/W/I) ve serbest metin. Süzme Kotlin'de
 *    yapılır; `logcat` süreci yeniden başlatılmaz (her tuşta süreç açmak pahalı).
 * 3. **Süreç sahipsiz kalmaz.** Her okumada `destroy()`; aksi hâlde her
 *    "yenile" bir zombi süreç bırakır.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LogcatPanelScreen(onBack: () -> Unit) {
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var level by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var reload by remember { mutableIntStateOf(0) }

    LaunchedEffect(reload) {
        error = null
        val result = withContext(Dispatchers.IO) { readLogcat(400) }
        result.onSuccess { lines = it }.onFailure { error = it.message ?: "logcat okunamadı" }
    }

    val shown = remember(lines, level, query) {
        lines.filter { l ->
            (level == null || l.contains(" $level/")) &&
                (query.isBlank() || l.contains(query, ignoreCase = true))
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.logcat_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(onClick = { reload++ }) { Text(stringResource(R.string.team_board_refresh)) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text(stringResource(R.string.log_filter_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf(null to "Hepsi", "E" to "Hata", "W" to "Uyarı", "I" to "Bilgi").forEach { (k, label) ->
                    FilterChip(selected = level == k, onClick = { level = k }, label = { Text(label) })
                }
            }
            Text(
                text = if (error != null) {
                    stringResource(R.string.logcat_error, error ?: "")
                } else {
                    stringResource(R.string.logcat_count, shown.size, lines.size)
                },
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
            )
            HorizontalDivider()
            SelectionContainer {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
                    items(shown) { l ->
                        Text(
                            l,
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                }
            }
        }
    }
}

/** `logcat -d` — kısa ömürlü süreç, her yolda kapatılır. */
private fun readLogcat(maxLines: Int): Result<List<String>> = runCatching {
    val p = ProcessBuilder("logcat", "-d", "-v", "time", "-t", maxLines.toString())
        .redirectErrorStream(true)
        .start()
    try {
        p.inputStream.bufferedReader().useLines { seq -> seq.toList() }
    } finally {
        runCatching { p.destroy() }
    }
}
