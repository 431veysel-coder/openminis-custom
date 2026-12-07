package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.agent.SoulStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [2026-12-06 · g66] **SOUL gövde düzenleyicisi** — istem satırlarını göster.
 *
 * ## Neden ayrı ekran
 *
 * `SoulSettingsScreen` gövdeyi tek satırlık bir alanda düzenliyordu; 40 satırlık
 * bir kişilik metnini orada yazmak işkence. Ayrıca kullanıcı **ne yazdığının
 * isteme nasıl girdiğini** göremiyordu.
 *
 * ## Üç şey gösterilir
 *
 * 1. **Gövde** (düzenlenebilir, monospace, satır sayısı görünür).
 * 2. **İstem önizlemesi**: gövdenin isteme giren ilk satırları — kullanıcı
 *    "bu metin nereye gidiyor" sorusunun cevabını görsün.
 * 3. **Sınır uyarısı**: [WARN_CHARS] üstünde jeton maliyeti artar; uyarı
 *    sessiz kalmaz ama engellemez (kişilik uzun olabilir).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoulPromptEditorScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var body by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    var metadata by remember { mutableStateOf(SoulStore.load(context)?.metadata ?: com.openminis.app.agent.SoulMetadata.DEFAULT) }
    var status by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val f = withContext(Dispatchers.IO) { SoulStore.load(context) }
        if (f != null) {
            body = f.body
            saved = f.body
            metadata = f.metadata
        }
    }

    val dirty = body != saved
    val lines = body.count { it == '\n' } + 1

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.soul_editor_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(
                        enabled = dirty,
                        onClick = {
                            SoulStore.save(context, com.openminis.app.agent.SoulFile(metadata, body))
                            saved = body
                            status = 1
                        },
                    ) { Text(stringResource(R.string.common_save)) }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(12.dp)) {
            Text(
                stringResource(R.string.soul_editor_counts, lines, body.length),
                style = MaterialTheme.typography.bodySmall,
            )
            if (body.length > WARN_CHARS) {
                Text(
                    stringResource(R.string.soul_editor_long, body.length - WARN_CHARS),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (status == 1 && !dirty) {
                Text(
                    stringResource(R.string.soul_editor_saved),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            OutlinedTextField(
                value = body,
                onValueChange = {
                    body = it
                    status = 0
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 240.dp).padding(top = 8.dp),
                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                label = { Text(stringResource(R.string.soul_editor_body)) },
            )
            Text(
                stringResource(R.string.soul_editor_preview),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 12.dp),
            )
            Text(
                // Önizleme kırpılır ama kaç satırın gösterildiği yazılır.
                preview(body),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace,
            )
        }
    }
}

private const val WARN_CHARS = 2_000
private const val PREVIEW_LINES = 8

/** İsteme giren ilk satırlar — boş satırlar atlanır, sayı yazılır. */
internal fun preview(body: String): String {
    val all = body.lines().filter { it.isNotBlank() }
    if (all.isEmpty()) return "—"
    val head = all.take(PREVIEW_LINES)
    return head.joinToString("\n") + if (all.size > head.size) {
        "\n… ${all.size - head.size} satır daha"
    } else {
        ""
    }
}
