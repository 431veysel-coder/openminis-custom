package com.openminis.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
internal fun ChatSubAgentBar(
    parentSessionId: String,
    /**
     * [2026-12-13] **Süre dolduğunda tek dokunuşla uzat.**
     *
     * Kullanıcının şikâyeti: alt ajan "süreden dolayı durdu" ve yapılacak bir
     * şey yoktu — iş bitti sayılıyor, kısmi çıktı kalıyordu. Yeniden denemek
     * için görevi elle yeniden yazmak gerekiyordu.
     *
     * `null` verilirse düğme çizilmez (eski çağrı yerleri bozulmaz).
     */
    onExtend: ((jobId: String, extraMinutes: Int) -> Unit)? = null,
) {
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
            // Süresi dolan iş varsa düğme: durumu okumak yetmez, düzeltmek gerek.
            val dolmus = children.firstOrNull { it.state == AgentJobState.TIMEOUT }
            if (dolmus != null && onExtend != null) {
                TextButton(
                    onClick = { onExtend(dolmus.id, EXTEND_MINUTES) },
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                ) {
                    Text("+${EXTEND_MINUTES} dk", style = MaterialTheme.typography.labelMedium)
                }
            }
            val first = children.first()
            Text(
                text = buildString {
                    append("Alt ajan ${children.size}")
                    append(" · ")
                    // [2026-12-13] Uygulama geneli süre çizelgesi: verilen bütçe,
                    // geçen süre, alınan ek süre ve "yetişir/riskli/süre doldu"
                    // bandı tek satırda. Kullanıcı "görev bitti mi, ne kadar
                    // kaldı" sorusunun cevabını buradan okur.
                    append(
                        com.openminis.app.agent.TaskTimeline.Snapshot(
                            budgetMs = first.budgetMinutes * 60_000L,
                            extendedMs = 0L,
                            elapsedMs = first.elapsedMs ?: 0L,
                            owner = "",
                            modelId = null,
                            role = "",
                            finished = first.state == AgentJobState.DONE,
                            failed = first.state == AgentJobState.FAILED ||
                                first.state == AgentJobState.TIMEOUT,
                        ).outlook.label,
                    )
                    append(" · ")
                    append(com.openminis.app.agent.TaskTimeline.clock(first.elapsedMs ?: 0L))
                    if (first.budgetMinutes > 0) {
                        append("/")
                        append(com.openminis.app.agent.TaskTimeline.clock(first.budgetMinutes * 60_000L))
                    }
                    append(" · ")
                    append(stateLabel(first.state))
                    append(" · ")
                    append((first.title.ifBlank { first.label ?: "görev" }).take(30))
                    // [2026-12-13] Hangi model konuşuyor — kullanıcının isteği.
                    append(" · ")
                    append(com.openminis.app.agent.jobs.JobModelLabel.short(first, max = 22))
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

/**
 * Tek dokunuşluk uzatma süresi.
 *
 * 5 dakika: kısa bir kuyruk işi (derleme beklemesi, tek dosya düzeltmesi) için
 * yeter; 15 dakika vermek "tekrar dene" düğmesini gizli bir yarım saat yapar.
 * Kullanıcı tekrar basabilir — bu yüzden uzatma birikimlidir.
 */
private const val EXTEND_MINUTES = 5

private fun stateLabel(state: AgentJobState): String = when (state) {
    AgentJobState.PENDING -> "sırada"
    AgentJobState.RUNNING -> "çalışıyor"
    AgentJobState.DONE -> "bitti"
    AgentJobState.FAILED -> "hata"
    AgentJobState.CANCELLED -> "iptal"
    // "Süre doldu" bir hata değil bir DURAK: iş yarıda, uzatılabilir.
    AgentJobState.TIMEOUT -> "süre doldu — uzatılabilir"
}
