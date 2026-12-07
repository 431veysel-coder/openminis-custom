package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.data.ContextSettings

/**
 * [2026-12-06 · g30] **Bağlam eşikleri ekranı** — %60/75/85/90 + rezerv.
 *
 * Neden kaydırıcı: kullanıcı "biraz daha geç" demek istiyor, 87 yazmak değil.
 * Ama **sıra kuralı** görünür olmalı: kritik uyarıyı geçemez, budama kritiği
 * geçemez. Kaydırıcı bunu kendiliğinden uygular, hata mesajı bekletmez.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextThresholdsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var v by remember { mutableStateOf(ContextSettings.load(context)) }
    var saved by remember { mutableStateOf(false) }
    val error = ContextSettings.validate(v)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ctx_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
                actions = {
                    TextButton(
                        enabled = error == null,
                        onClick = {
                            ContextSettings.save(context, v)
                            saved = true
                        },
                    ) { Text(stringResource(R.string.common_save)) }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(stringResource(R.string.ctx_intro), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            Pct("Uyarı", v.warn) { v = v.copy(warn = it.coerceAtMost(v.critical - 1)) }
            Pct("Kritik", v.critical) {
                v = v.copy(
                    critical = it.coerceIn(v.warn + 1, v.trim - 1),
                )
            }
            Pct("Budama", v.trim) { v = v.copy(trim = it.coerceAtLeast(v.critical + 1)) }

            HorizontalDivider(Modifier.padding(vertical = 12.dp))
            Text(stringResource(R.string.ctx_reserve_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.ctx_reserve_hint), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = v.reserveTokens.toString(),
                onValueChange = { s -> s.toIntOrNull()?.let { v = v.copy(reserveTokens = it) } },
                label = { Text(stringResource(R.string.ctx_reserve_label)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )

            error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            if (saved && error == null) {
                Text(
                    stringResource(R.string.soul_editor_saved),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            TextButton(onClick = {
                ContextSettings.reset(context)
                v = ContextSettings.load(context)
                saved = false
            }) { Text(stringResource(R.string.ctx_reset)) }

            Text(
                stringResource(R.string.ctx_effect, v.warn, v.critical, v.trim),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

@Composable
private fun Pct(label: String, value: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Text("$label · %$value", style = MaterialTheme.typography.titleSmall)
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = 10f..99f,
            steps = 88,
        )
    }
}
