package com.openminis.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import kotlinx.coroutines.launch

/**
 * [F9 · 2026-12-01] **Bağlam ölçeri** — sohbetin sol altında küçük çip.
 *
 * ## Neden bu var
 *
 * Bağlam baskısını gösteren iki yüzey vardı (besteci yer tutucusu ve iç ışıma)
 * ama ikisi de **geçici**: yazmaya başlayınca kaybolurlar. Kullanıcı "şu an ne
 * kadar doluyum" sorusunu, karar vermesi gereken anda cevaplayamıyordu.
 *
 * Bu çip kalıcıdır ve sakindir: oranı iki haneli yüzde + ince bir çubukla verir.
 * Dokununca sayılar ve **devir** eylemi açılır.
 *
 * ## Neden renk tek başına değil
 *
 * Renk körlüğü ve gri tonlamalı ekran için oran **sayıyla** da yazılır; renk
 * yalnızca pekiştirir (depodaki ContextUsageColors kuralının devamı).
 *
 * Eksik ölçümde çip **çizilmez**: sayı uydurmak, olmayan ölçümü raporlamaktır.
 * Devir hedefi verilmemişse düğme çizilmez — hedefi olmayan düğme "vaat"tir.
 */
@Composable
internal fun ContextMeterChip(
    usage: ContextUsage?,
    onExport: (suspend () -> String?)? = null,
    modifier: Modifier = Modifier,
) {
    if (usage == null || usage.windowTokens <= 0) return

    var showSheet by remember { mutableStateOf(false) }
    var written by remember { mutableStateOf<String?>(null) }
    // Hata metni de kaynaktan gelir: gömülü Türkçe cümle 23 dilde yanlış olurdu.
    val failedText = stringResource(R.string.ctx_meter_write_failed)
    val scope = rememberCoroutineScope()
    val tint = when (usage.tier) {
        ContextUsage.Tier.CRITICAL -> MaterialTheme.colorScheme.error
        ContextUsage.Tier.WARNING -> MaterialTheme.colorScheme.tertiary
        ContextUsage.Tier.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = stringResource(R.string.ctx_meter_label, usage.percent)

    Row(
        modifier = modifier
            .semantics { contentDescription = label }
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable { showSheet = true }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(28.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(tint.copy(alpha = 0.22f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(usage.fraction.coerceIn(0.0, 1.0).toFloat())
                    .fillMaxHeight()
                    .background(tint),
            )
        }
        Text(
            text = "${usage.percent}%",
            fontSize = 10.sp,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
        )
    }

    if (showSheet) {
        AlertDialog(
            onDismissRequest = { showSheet = false },
            title = { Text(stringResource(R.string.ctx_meter_title, usage.percent)) },
            text = {
                // [2026-12-05] Üç sayı ayrı gösterilir: kullanılan jeton,
                // pencerenin kendisi ve **cevaba ayrılan**. Tek satırda
                // "kalan" demek, cevap payını gizleyip fazla iyimser olurdu.
                Column {
                    Text(
                        stringResource(
                            R.string.ctx_meter_numbers,
                            kisaSayi(usage.usedTokens),
                            kisaSayi(usage.usableTokens),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text(
                        stringResource(R.string.ctx_meter_of_window, kisaSayi(usage.windowTokens)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (usage.outputReserve > 0) {
                        Text(
                            stringResource(R.string.ctx_meter_output_reserve, kisaSayi(usage.outputReserve)),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Text(
                        stringResource(
                            R.string.ctx_meter_sendable_left,
                            kisaSayi((usage.usableTokens - usage.usedTokens).coerceAtLeast(0)),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = tint,
                    )
                    written?.let {
                        Text(
                            stringResource(R.string.ctx_meter_written, it),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            },
            confirmButton = {
                if (onExport != null) {
                    TextButton(
                        enabled = written == null,
                        onClick = {
                            scope.launch {
                                written = onExport() ?: failedText
                            }
                        },
                    ) { Text(stringResource(R.string.ctx_meter_export)) }
                } else {
                    TextButton(onClick = { showSheet = false }) { Text(stringResource(R.string.ctx_meter_close)) }
                }
            },
            dismissButton = if (onExport != null) {
                { TextButton(onClick = { showSheet = false }) { Text(stringResource(R.string.ctx_meter_close)) } }
            } else null,
        )
    }
}

/** "124k", "1.2M" — yüzde zaten var; jetonda tam sayı gürültü. */
private fun kisaSayi(n: Int): String = when {
    n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
    n >= 1_000 -> String.format("%.0fk", n / 1_000.0)
    else -> n.toString()
}

/**
 * [Ekip girişi · 2026-12-04] **Ekip düğmesi** — besteci satırında, bağlam
 * ölçerinin hemen sağında.
 *
 * ## Neden burada
 *
 * Ekip ekranı yalnız **oturum listesinin** üst çubuğundan açılıyordu
 * (`onTeamsClick`). Sohbetin içindeyken ekip kurmak isteyen kullanıcının iki
 * adım geri gitmesi gerekiyordu; oysa ekip kararı sohbetin içinde veriliyor
 * ("bunu üç ajana bölsek"). Ölçer çipi de aynı satırda ve aynı sıklıkta
 * okunuyor, o yüzden giriş oraya kondu.
 *
 * ## Neden küçük ve sessiz
 *
 * Satır besteci kutusunun en üstünde; burada büyük bir düğme yazı alanını
 * aşağı iter. Ölçerle aynı yükseklikte, aynı köşe yarıçapında bir çip
 * kullanılıyor — iki kontrol tek bir "durum şeridi" gibi okunuyor.
 *
 * Etiket `strings.xml`'den gelir ([R.string.teams_title]); gömülü metin
 * olmadığı için dil değişince kendiliğinden çevrilir.
 */
@Composable
internal fun TeamEntryChip(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.teams_title)
    val tint = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Groups,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(12.dp),
        )
        Text(
            text = label,
            fontSize = 10.sp,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
        )
    }
}
