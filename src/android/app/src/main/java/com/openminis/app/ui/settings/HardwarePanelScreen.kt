package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.agent.team.CouncilLiveRegistry
import com.openminis.app.power.LiveResourceMeter
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * [2026-12-05] **Donanım paneli** — "ne kadar RAM/CPU harcıyoruz", canlı.
 *
 * ## Neden ayrı ekran
 *
 * Kullanıcının sorusu iki katmanlı: *uygulama* genel olarak ne harcıyor ve
 * *her ekip üyesi* o an ne kadar iş yapıyor. İkincisi **ölçülemez** (üyeler ayrı
 * süreç değil), ama üç gerçek ölçü var: uçuştaki bayt, jeton, geçen süre.
 * Ekran ikisini **ayırır**: üstte süreç ölçümü, altta üye tablosu. Karıştırmak,
 * "üye %12 CPU" gibi olmayan bir sayı üretirdi.
 *
 * ## Neden 2 saniyede bir
 *
 * `/proc` okuması ucuz ama bedava değil; 2 sn, CPU yüzdesinin fark almak için
 * yeterince uzun (1 sn'de yuvarlama gürültüsü baskın), kullanıcı için yeterince
 * canlı. Ekran kapanınca okuma **durur** (`DisposableEffect`): arka planda
 * `/proc` yoklamak pil yakmak olurdu.
 */
@Composable
fun HardwarePanelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val meter = remember { LiveResourceMeter() }
    var freeRam by remember { mutableStateOf(-1) }
    var totalRam by remember { mutableStateOf(-1) }
    var sample by remember { mutableStateOf<LiveResourceMeter.Sample?>(null) }
    var tick by remember { mutableStateOf(0) }
    val runs by CouncilLiveRegistry.runs.collectAsState()

    val am = remember {
        context.getSystemService(android.content.Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
    }

    DisposableEffect(Unit) {
        onDispose { meter.reset() }
    }

    LaunchedEffect(tick) {
        while (true) {
            val info = android.app.ActivityManager.MemoryInfo()
            val ok = runCatching { am?.getMemoryInfo(info); true }.getOrDefault(false)
            if (ok) {
                freeRam = (info.availMem / (1024L * 1024L)).toInt()
                totalRam = (info.totalMem / (1024L * 1024L)).toInt()
            }
            val liveMembers = runs.values.sumOf { r -> r.members.count { it.value.tool != null } }
            sample = withContext(kotlinx.coroutines.Dispatchers.IO) {
                meter.sample(
                    procReader = { path -> runCatching { java.io.File(path).readText() }.getOrNull() },
                    freeRamMb = freeRam,
                    totalRamMb = totalRam,
                    liveMembers = liveMembers,
                )
            }
            delay(2_000L)
        }
    }

    SettingsScaffold(title = stringResource(R.string.hw_title), onBack = onBack) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 32.dp)) {
            SettingsSection(header = stringResource(R.string.hw_app_section)) {
                val s = sample
                RowMetric(
                    label = stringResource(R.string.hw_rss),
                    value = if (s == null || s.rssMb < 0) stringResource(R.string.hw_unknown) else "${s.rssMb} MB",
                )
                RowMetric(
                    label = stringResource(R.string.hw_ram),
                    value = if (s == null || s.freeRamMb < 0) stringResource(R.string.hw_unknown)
                    else "${s.freeRamMb} / ${s.totalRamMb} MB",
                )
                RowMetric(
                    label = stringResource(R.string.hw_cpu),
                    value = when {
                        s == null -> stringResource(R.string.hw_unknown)
                        s.cpuPercent < 0 -> stringResource(R.string.hw_first_sample)
                        else -> "${s.cpuPercent}%"
                    },
                )
                RowMetric(
                    label = stringResource(R.string.hw_threads),
                    value = if (s == null || s.threads < 0) stringResource(R.string.hw_unknown) else s.threads.toString(),
                )
                RowMetric(
                    label = stringResource(R.string.hw_live_members),
                    value = (s?.liveMembers ?: 0).toString(),
                )
            }

            // Ölçülemeyenler AYRI bölümde: sıfır göstermek, "hiç kullanmıyor"
            // demek olurdu — bu depoda en tehlikeli yalan türü.
            SettingsSection(header = stringResource(R.string.hw_unmeasurable_section)) {
                RowMetric(
                    label = stringResource(R.string.hw_member_cpu),
                    value = stringResource(R.string.hw_unmeasurable_why),
                )
                RowMetric(
                    label = stringResource(R.string.hw_gpu),
                    value = stringResource(R.string.hw_gpu_why),
                )
            }

            SettingsSection(header = stringResource(R.string.hw_member_section)) {
                val live = runs.values.sortedByDescending { it.startedAtMs }
                if (live.isEmpty()) {
                    RowMetric(
                        label = stringResource(R.string.hw_no_run),
                        value = "",
                    )
                } else {
                    live.forEach { run ->
                        val working = run.members.values.count { it.tool != null }
                        RowMetric(
                            label = run.teamName,
                            value = stringResource(
                                R.string.hw_run_line,
                                run.round,
                                run.roundsPlanned,
                                working,
                                run.members.size,
                                run.tokensUsed,
                            ),
                        )
                        run.members.forEach { (name, m) ->
                            RowMetric(
                                label = "  • $name",
                                value = m.tool?.let { stringResource(R.string.hw_member_tool, it) }
                                    ?: stringResource(R.string.hw_member_idle),
                            )
                        }
                    }
                }
                // Son satırın ayırıcısını kapatmak için boş satır yok; bölüm
                // zaten kapanıyor.
            }

            Text(
                stringResource(R.string.hw_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                fontSize = 11.sp,
            )
        }
    }
}

/** Sade satır: etiket solda, değer sağda. SettingsRow'un alt görünümü. */
@Composable
private fun RowMetric(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, fontSize = 13.sp)
        if (value.isNotEmpty()) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
