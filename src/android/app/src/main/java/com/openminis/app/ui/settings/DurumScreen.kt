package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [2026-12-06 · g32] **Durum ekranı** — `DURUM.json` bölüm bölüm.
 *
 * ## Neden uygulama içinde
 *
 * Defter şu an yalnız depoda ve `/var/minis/shared` altında; kullanıcı APK'yı
 * kurduğunda göremiyor. "Ne bitti, ne kaldı" sorusunun cevabı uygulamanın
 * içinde olmalı — yoksa her seferinde sohbete sorması gerekir.
 *
 * ## Veri nereden
 *
 * **`assets/durum.json`** — derleme sırasında `scripts/ozel/durum-asset.py` ile
 * kopyalanır. Uygulama `/var/minis/shared/...` yolunu **göremez**: o yol PRoot
 * konuğunun içinde. Bu yüzden anlık görüntü taşınır ve ekran **tarihini yazar**:
 * bayat veri, tarihi yazılırsa yalan olmaz.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DurumScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var doc by remember { mutableStateOf<DurumModel.Doc?>(null) }

    LaunchedEffect(Unit) {
        doc = withContext(Dispatchers.IO) {
            runCatching {
                context.assets.open("durum.json").bufferedReader().use { it.readText() }
            }.map { DurumModel.parse(it) }
                .getOrElse { DurumModel.Doc("", "", emptyList(), "${it.message}") }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.durum_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { pad ->
        val d = doc
        if (d == null) {
            Text("…", modifier = Modifier.padding(pad).padding(16.dp))
            return@Scaffold
        }
        Column(Modifier.fillMaxSize().padding(pad)) {
            Text(
                text = if (d.rawError != null) d.rawError!! else stringResource(
                    R.string.durum_summary,
                    d.version.ifBlank { "?" },
                    d.sections.firstOrNull { it.key == "bitti" }?.total ?: 0,
                    d.sections.firstOrNull { it.key == "siradaki" }?.total ?: 0,
                ),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(16.dp),
            )
            if (d.generatedAt.isNotBlank()) {
                Text(
                    stringResource(R.string.durum_generated, d.generatedAt),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                d.sections.forEach { s ->
                    item(key = "h-${s.key}") {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text(
                            "${s.title} (${s.total})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                    }
                    items(s.lines, key = { "${s.key}-$it" }) { line ->
                        Text(
                            "· $line",
                            style = MaterialTheme.typography.bodySmall,
                            fontFamily = FontFamily.Monospace,
                        )
                    }
                    if (s.truncated) {
                        item(key = "t-${s.key}") {
                            Text(
                                stringResource(R.string.durum_truncated, s.total - s.lines.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
