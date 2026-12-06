package com.openminis.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.openminis.app.sandbox.GuestRoots
import com.openminis.app.sandbox.UbuntuImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [2026-12-06 · g56] **Konuk dağıtım seçimi.**
 *
 * ## Ne gösterir
 *
 * Her dağıtım için: ad, libc, kurulu mu, diskte kaç MB, çıkarma kaç saniye
 * sürdü (ölçüldüyse). Ölçülmemiş süre **yazılmaz** — tahmin, ölçüm gibi
 * görünmemeli.
 *
 * ## Neden boyut/süre gösteriliyor
 *
 * Ubuntu 1.1 GB (jdk+gradle ile) ve indirmeli. "Ubuntu kurulsun mu?" sorusuna
 * kullanıcı ancak sayı görürse cevap verebilir. Sayısız bir seçim ekranı,
 * seçim değil sürprizdir.
 *
 * ## Şimdilik yalnız görüntüleme + Alpine seçimi
 *
 * Ubuntu seçimi g57'de (apt yolu + kurulum akışı) açılır; bugün seçilirse
 * shell açılmaz ve kullanıcı boş bir ekranla kalırdı. Bu yüzden Ubuntu satırı
 * "hazır değil" notuyla pasif.
 */
@Composable
fun GuestDistroScreen(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    var rows by remember { mutableStateOf(emptyList<GuestRoots.Summary>()) }

    // Disk taraması ana iş parçacığında yapılmaz: 1 GB'lık bir kök dizinde
    // `walkTopDown` kare düşürür.
    LaunchedEffect(Unit) {
        rows = withContext(Dispatchers.IO) { GuestRoots.summaries(context) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Çalışma ortamı",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            "Ajanın komutları hangi Linux dağıtımında koşacağını seçer. " +
                "Alpine uygulamayla birlikte gelir; Ubuntu indirilir.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        rows.forEach { row ->
            val selected = row.distro.id == "alpine"
            val enabled = selected
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                        shape = RoundedCornerShape(14.dp),
                    )
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                    .clickable(enabled = enabled) { /* seçim g57'de açılır */ }
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(
                        row.distro.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        row.distro.libc,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (selected) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "etkin",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Text(
                    buildString {
                        append(if (row.installed) "kurulu · ${row.sizeLabel}" else "kurulu değil")
                        row.timeLabel?.let { append(" · çıkarma $it") }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!enabled) {
                    Text(
                        if (row.distro.id == "ubuntu") {
                            // Sayı ölçülmüş: 29.87 MB indirme + ~1.1 GB jdk/gradle.
                            "hazır değil — ${UbuntuImage.EXPECTED_BYTES / (1024 * 1024)} MB indirme gerekir; " +
                                "kurulum akışı sonraki adımda açılır"
                        } else {
                            "hazır değil"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        Text(
            "Not: Ubuntu kurulumu uygulama boyutunu değiştirmez — kök dosya çalışma " +
                "anında indirilir (ölçüm: 29.87 MB, yaklaşık 15 sn).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}
