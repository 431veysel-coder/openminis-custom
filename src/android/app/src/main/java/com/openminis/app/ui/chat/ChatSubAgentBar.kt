package com.openminis.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openminis.app.agent.jobs.AgentJobRegistry
import com.openminis.app.agent.jobs.AgentJobState

/**
 * [2026-12-06 · g60/g42] **Alt ajan çubuğu** — sohbetin altında canlı şerit.
 *
 * ## Ölçülen eksik (kullanıcının tespiti)
 *
 * Alt ajan çalışırken sohbette **hiçbir iz yoktu**. Kullanıcı "başladı mı,
 * bitti mi, ne yapıyor" bilmiyordu; iş bitince sonuç tek mesaj olarak düşüyordu.
 * Ekip üyeleri görünüyordu (konsey odası), alt ajan görünmüyordu — aynı olgunun
 * iki farklı muamelesi.
 *
 * ## Kural
 *
 * - **Sadece gerçek iş varsa** görünür (`activeChildren` boşsa hiç yer kaplamaz).
 * - Her çocuk için **tek satır**: başlık + durum. Uzun başlık kırpılır.
 * - Dönen halka yalnız `RUNNING` için; `QUEUED` saat, `FAILED` kırmızı.
 * - **Bilgi verir, tıklanmaz.** Ölü dokunma hedefi bırakmıyoruz: buton gibi
 *   görünen ama hiçbir yere gitmeyen satır, olmayan bir özellikten kötüdür.
 *   Detay zaten sohbetin kendi alt ajan kartında (SubAgentRunDetail).
 */
@Composable
internal fun ChatSubAgentBar(parentSessionId: String) {
    val jobs by AgentJobRegistry.jobs.collectAsState()
    if (parentSessionId.isBlank()) return
    // Depodan her değişimde yeniden okunur: iş listesi küçük, önbellek bayatlar.
    val children = AgentJobRegistry.activeChildren(parentSessionId)
    AnimatedVisibility(visible = children.isNotEmpty()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (children.any { it.state == AgentJobState.RUNNING || it.state == AgentJobState.PENDING }) {
                CircularProgressIndicator(modifier = Modifier.size(12.dp), strokeWidth = 2.dp)
            }
            val first = children.first()
            Text(
                text = buildString {
                    append("Alt ajan ${children.size}")
                    append(" · ")
                    append(stateLabel(first.state))
                    append(" · ")
                    append((first.title.ifBlank { first.label ?: "görev" }).take(42))
                    if (children.size > 1) append(" +${children.size - 1}")
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = if (children.any { it.state == AgentJobState.FAILED || it.state == AgentJobState.CANCELLED }) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.weight(1f, fill = false),
            )
            // jobs yalnız abonelik için: liste değişince bu composable yeniden
            // çizilir, `activeChildren` taze listeyi okur.
            @Suppress("UNUSED_EXPRESSION")
            jobs
        }
    }
}

private fun stateLabel(state: AgentJobState): String = when (state) {
    AgentJobState.PENDING -> "sırada"
    AgentJobState.RUNNING -> "çalışıyor"
    AgentJobState.DONE -> "bitti"
    AgentJobState.FAILED -> "hata"
    AgentJobState.CANCELLED -> "iptal"
    AgentJobState.TIMEOUT -> "süre doldu"
}
