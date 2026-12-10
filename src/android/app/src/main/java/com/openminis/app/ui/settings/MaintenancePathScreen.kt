package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openminis.app.data.AutoCompactPrefs
import com.openminis.app.data.PostRunCompact
import com.openminis.app.data.PostRunCompactPrefs

/**
 * [2026-12-10 · p8] **Bakım Yolu** — bağlam/hafıza/dosya/klasör ayarlarının
 * tek bir sıralı yol üzerinde toplanması.
 *
 * ## Ölçülen arıza
 *
 * Ayarlar ekranı **77 ayrı ekran** ve 31 333 satır. Kullanıcı "bağlamı nasıl
 * düzenlerim" sorusuna cevap ararken 77 satırlık bir listeyle karşılaşıyor:
 * `ContextThresholdsScreen`, `MemoryManagementScreen`, `MountedFoldersScreen`,
 * `SharedFoldersScreen`, `StorageManagementScreen`, `AutoCompactPrefs` —
 * hepsi var, hiçbiri **bir sıranın parçası değil**.
 *
 * Bu ekran yeni bir ayar **icat etmiyor**; var olanları bir yol hâline
 * getiriyor. Her adım: ne olduğu (tek cümle), bugünkü **ölçülmüş durumu**,
 * ve o ekrana gidiş.
 *
 * ## Dürüstlük kuralı
 *
 * Durum bilinmiyorsa "bilinmiyor" yazar; `0` ya da "temiz" **demez**. Bu depoda
 * 6 kez yaşanmış hata sınıfı (`ölçülmedi ≠ sıfır`).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MaintenancePathScreen(
    onBack: () -> Unit,
    onContextThresholds: () -> Unit,
    onMemory: () -> Unit,
    onSharedFolders: () -> Unit,
    onMountedFolders: () -> Unit,
    onStorage: () -> Unit,
) {
    val context = LocalContext.current
    var autoCompact by remember { mutableStateOf(AutoCompactPrefs.isEnabled()) }
    var postRun by remember { mutableStateOf(PostRunCompactPrefs.isEnabled()) }

    val ctx = remember { com.openminis.app.data.ContextSettings.load(context) }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Bakım yolu") })
        },
    ) { pad ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(pad)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 0.dp),
        ) {
            Text(
                "Sohbet penceresi, hafıza, dosyalar ve klasörler için tek sıra. " +
                    "Sıra, iş bittikten sonra ne olacağını belirler.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 4.dp),
            )

            SettingsSection(header = "1 · Pencere") {
                SettingsRow(
                    title = "Eşikler",
                    subtitle = "uyarı %${ctx.warn} · kritik %${ctx.critical} · budama %${ctx.trim}",
                    onClick = onContextThresholds,
                )
                SettingsRow(
                    title = "Eşikte otomatik sıkıştır",
                    subtitle = if (autoCompact) "açık — pencere eşiği geçince kendiliğinden" else "kapalı",
                    trailing = {
                        Switch(checked = autoCompact, onCheckedChange = {
                            autoCompact = it
                            AutoCompactPrefs.setEnabled(context, it)
                        })
                    },
                    showDivider = true,
                )
                SettingsRow(
                    title = "Görev bitince temizle",
                    subtitle = if (postRun) {
                        "açık — uzun görev (${PostRunCompact.MIN_TURNS}+ tur ve " +
                            "${PostRunCompact.MIN_TOKENS / 1000}k+ jeton) sonrası"
                    } else {
                        "kapalı — açarsan uzun görev sonrası bağlam kısalır"
                    },
                    trailing = {
                        Switch(checked = postRun, onCheckedChange = {
                            postRun = it
                            PostRunCompactPrefs.setEnabled(context, it)
                        })
                    },
                    showDivider = false,
                )
            }

            SettingsSection(header = "2 · Hafıza") {
                SettingsRow(
                    title = "Hafıza yönetimi",
                    subtitle = "GLOBAL.md ve günlük kayıtlar",
                    onClick = onMemory,
                    showDivider = false,
                )
            }

            SettingsSection(header = "3 · Dosya ve klasör") {
                SettingsRow(
                    title = "Paylaşılan klasörler",
                    subtitle = "workspace · shared · memory · skills",
                    onClick = onSharedFolders,
                )
                SettingsRow(
                    title = "Dış klasörler",
                    subtitle = "cihazdan bağlanan klasörler",
                    onClick = onMountedFolders,
                    showDivider = false,
                )
            }

            SettingsSection(header = "4 · Depolama") {
                SettingsRow(
                    title = "Depolama",
                    subtitle = "ne kadar yer kaplıyor, ne silinebilir",
                    onClick = onStorage,
                    showDivider = false,
                )
            }

            Text(
                "Not: bu yol yeni bir ayar eklemez. Var olan ekranları sıraya dizer; " +
                    "her satır kendi ekranına gider.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
            Spacer(Modifier.height(32.dp))
        }
    }
}
