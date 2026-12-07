package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.agent.usage.UsageAttribution

/**
 * [2026-12-06 · g61] **Jeton atıf ekranı** — kime kaç jeton.
 *
 * Not: bu ekran **hesap yapmaz**; [UsageAttribution.report] ne diyorsa onu
 * çizer. Ölçülmemiş çağrılar ayrı satırda yazılır (toplama karışmaz).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageAttributionScreen(
    calls: List<UsageAttribution.Call>,
    onBack: () -> Unit,
) {
    val report = UsageAttribution.report(calls)
    val trend = UsageAttribution.trend(calls, window = 30)
    val outlier = UsageAttribution.outlier(report)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.usage_attr_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad).padding(16.dp)) {
            item {
                Text(
                    stringResource(R.string.usage_attr_total, report.totalTokens, report.totalCalls),
                    style = MaterialTheme.typography.titleSmall,
                )
                if (report.unmeasured > 0) {
                    Text(
                        stringResource(R.string.usage_attr_unmeasured, report.unmeasured),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                outlier?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
            }
            items(report.shares) { s ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(s.who, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(
                            "${s.tokens} · %${s.percent?.toInt() ?: "?"} · ${s.calls} çağrı",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    LinearProgressIndicator(
                        progress = { ((s.percent ?: 0.0) / 100.0).toFloat() },
                        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    )
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 10.dp))
                Text(
                    stringResource(R.string.usage_attr_trend, trend.first.size, trend.second),
                    style = MaterialTheme.typography.bodySmall,
                )
                // Eğilim: ham sayı, yüzde değil (küçük örneklemde yüzde yanıltır).
                Text(
                    trend.first.joinToString(" ") { it.toString() },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
