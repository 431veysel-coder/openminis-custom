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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.Timelapse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.agent.plan.PlanDoc
import com.openminis.app.agent.plan.PlanKind
import com.openminis.app.agent.plan.PlanNode
import com.openminis.app.agent.plan.PlanState
import com.openminis.app.agent.plan.PlanStatus
import com.openminis.app.agent.plan.TaskPlan
import kotlinx.coroutines.launch

/**
 * [2026-12-05] **Görev sırası çipi** — bestenin sağ alt köşesi.
 *
 * ## Kullanıcının şikâyeti ve bu dosyanın cevabı
 *
 * "Görevler görünüyor ama bitti mi devam mı ediyor, hangi işlemde, belli
 * değil." Üç ayrı bilgi eksikti ve üçü de **veri modelinde vardı**, ekranda
 * yoktu:
 *
 * | Eksik | Nereden geliyor |
 * |---|---|
 * | hangi aşamada | `PlanState` (açık / çalışıyor / bitti / atlandı) |
 * | hangi işlemde | `PlanNode.detail` (`plan start --detail`) |
 * | ne zamandır | `PlanNode.startedAtMs` → "12 dk" |
 *
 * ## Neden çipler birbirinin yanında
 *
 * Solda bağlam ("ne kadar doluyum"), ortada ekip, sağda sıra + plan belgeleri.
 * Plan belgesi düğmesi sıranın **hemen yanında** çünkü ikisi tek bir işin iki
 * yüzü: belge "neden", sıra "şimdi".
 */
@Composable
internal fun TaskPlanChip(
    plan: TaskPlan,
    onToggle: suspend (TaskPlan) -> Boolean,
    onOpenDocs: (() -> Unit)? = null,
    onMove: (suspend (String, Int) -> Boolean)? = null,
    globalMode: Boolean = false,
    onToggleGlobal: (suspend (Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val userProof = stringResource(R.string.plan_user_proof)
    val p = plan.progress()
    val doing = plan.doingCount()
    val hasPlan = plan.roots.isNotEmpty()
    val tint = when {
        !hasPlan -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        p.allDone -> MaterialTheme.colorScheme.primary
        doing > 0 -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = if (hasPlan) {
        stringResource(R.string.plan_chip_label, p.done, p.total, p.percent)
    } else {
        stringResource(R.string.plan_chip_empty)
    }

    Row(
        modifier = modifier
            .semantics { contentDescription = label }
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(role = Role.Button) { open = true }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        if (doing > 0) {
            // Canlı işareti: sayı değişmese bile "şu an çalışıyor" görünsün.
            Icon(
                imageVector = Icons.Outlined.Timelapse,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(11.dp),
            )
        }
        Box(
            modifier = Modifier.width(d(doing > 0)).height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(tint.copy(alpha = 0.22f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(p.fraction.coerceIn(0.0, 1.0).toFloat())
                    .fillMaxHeight()
                    .background(tint),
            )
        }
        Text(
            // [g78] Yüzde: "kaç bitti" tek başına zayıf sinyal — kullanıcı çipe
            // bakınca oranı da görmeli (istediği: "% kaç bitti, kaç kaldı").
            text = if (hasPlan) "${p.done}/${p.total} · %${p.percent}" else "0",
            fontSize = 10.sp,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
        )
    }

    if (!open) return

    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.plan_dialog_title, p.done, p.total, p.percent)) },
        text = {
            if (!hasPlan) {
                Text(stringResource(R.string.plan_empty_hint), style = MaterialTheme.typography.bodySmall)
            } else {
                Column {
                    val nowMs = System.currentTimeMillis()
                    val rows = plan.leaves()
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(rows.size) { index ->
                            val (node, depth) = rows[index]
                            PlanRow(
                                node = node,
                                depth = depth,
                                nowMs = nowMs,
                                canUp = !plan.isFirst(node.id),
                                canDown = !plan.isLast(node.id),
                                onUp = if (onMove != null) {
                                    { scope.launch { onMove(node.id, -1) } }
                                } else null,
                                onDown = if (onMove != null) {
                                    { scope.launch { onMove(node.id, 1) } }
                                } else null,
                                onTap = {
                                    val next = if (node.state == PlanState.DONE || node.state == PlanState.SKIPPED) {
                                        plan.reopen(node.id)
                                    } else {
                                        plan.complete(node.id, userProof, nowMs).first
                                    }
                                    scope.launch { onToggle(next) }
                                },
                            )
                        }
                    }
                    val next = plan.next()
                    Text(
                        text = if (next != null) stringResource(R.string.plan_next, next.title)
                        else stringResource(R.string.plan_no_next),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (onToggleGlobal != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.plan_global_title),
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Text(
                                    stringResource(R.string.plan_global_hint),
                                    fontSize = 9.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            androidx.compose.material3.Switch(
                                checked = globalMode,
                                onCheckedChange = { v -> scope.launch { onToggleGlobal(v) } },
                            )
                        }
                    }
                    Text(
                        stringResource(R.string.plan_tap_to_close),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (onOpenDocs != null) {
                TextButton(onClick = { open = false; onOpenDocs() }) {
                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text(
                        stringResource(R.string.plan_docs_open),
                        modifier = Modifier.padding(start = 6.dp),
                    )
                }
            } else {
                TextButton(onClick = { open = false }) { Text(stringResource(R.string.ctx_meter_close)) }
            }
        },
        dismissButton = if (onOpenDocs != null) {
            { TextButton(onClick = { open = false }) { Text(stringResource(R.string.ctx_meter_close)) } }
        } else null,
    )
}

/** Bar genişliği: canlı işarette ikon kadar yer bırakır. */
private fun d(live: Boolean) = if (live) 20.dp else 28.dp

/** Tek satır: simge + başlık + tür + canlı açıklama + süre. */
@Composable
private fun PlanRow(
    node: PlanNode,
    depth: Int,
    nowMs: Long,
    canUp: Boolean,
    canDown: Boolean,
    onUp: (() -> Unit)?,
    onDown: (() -> Unit)?,
    onTap: () -> Unit,
) {
    val icon = when (node.state) {
        PlanState.DONE -> Icons.Outlined.CheckCircle
        PlanState.DOING -> Icons.Outlined.Timelapse
        PlanState.SKIPPED -> Icons.Outlined.RemoveCircleOutline
        PlanState.PENDING -> Icons.Outlined.RadioButtonUnchecked
    }
    val color: Color = when (node.state) {
        PlanState.DONE -> MaterialTheme.colorScheme.primary
        PlanState.DOING -> MaterialTheme.colorScheme.tertiary
        PlanState.SKIPPED -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        PlanState.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val badge = when (node.kind) {
        PlanKind.SIDE -> stringResource(R.string.plan_kind_side)
        PlanKind.VARIANT -> stringResource(R.string.plan_kind_variant)
        PlanKind.MAIN -> ""
    }
    val minutes = if (node.state == PlanState.DOING && node.startedAtMs > 0L && nowMs > node.startedAtMs) {
        ((nowMs - node.startedAtMs) / 60_000L).toInt()
    } else {
        -1
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(role = Role.Checkbox, onClick = onTap)
            .padding(start = (depth * 14).dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            icon, contentDescription = null, tint = color,
            modifier = Modifier.size(15.dp).padding(top = 1.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = node.title,
                    fontSize = 13.sp,
                    color = color,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (badge.isNotEmpty()) {
                    Text(badge, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
            }
            // Canlı satır: "hangi işlemde". Boşsa hiç çizilmez — uydurma yok.
            if (node.detail.isNotBlank()) {
                Text(
                    text = node.detail,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (minutes >= 0) {
                Text(
                    text = stringResource(R.string.plan_running_for, minutes),
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.tertiary,
                )
            }
            if (node.state == PlanState.DONE && node.proof.isNotBlank()) {
                Text(
                    text = "✓ " + node.proof,
                    fontSize = 9.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // [2026-12-05] Sıra okları. Kullanıcı "önce şu yapılsın" diyebilmeli;
        // sıra yalnız modelin yazdığı bir şey olarak kalırsa kullanıcı
        // plana dokunamaz ve liste bir rapor olur, plan olmaz.
        if (onUp != null || onDown != null) {
            Column {
                if (onUp != null && canUp) {
                    ArrowButton(Icons.Outlined.KeyboardArrowUp, "▲", onUp)
                }
                if (onDown != null && canDown) {
                    ArrowButton(Icons.Outlined.KeyboardArrowDown, "▼", onDown)
                }
            }
        }
    }
}

/** Küçük ok düğmesi: satır yüksekliğini büyütmeyecek kadar sıkı. */
@Composable
private fun ArrowButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Icon(
        imageVector = icon,
        contentDescription = label,
        modifier = Modifier
            .size(17.dp)
            .clip(RoundedCornerShape(4.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(1.dp),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/**
 * [2026-12-05] **Plan belgeleri çipi** — görev sırasının hemen yanında.
 *
 * Belge "neden bu sıra", sıra "şimdi ne". İkisi ayrı çipte ama yan yana:
 * kullanıcı planı okuyup tek dokunuşla göreve çevirebiliyor.
 */
@Composable
internal fun PlanDocsChip(
    docs: List<PlanDoc>,
    onCreate: suspend (String, String) -> Unit,
    onExport: suspend (PlanDoc) -> String,
    onDelete: suspend (PlanDoc) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    var creating by remember { mutableStateOf(false) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val tint = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .clickable(role = Role.Button) { open = true }
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(Icons.Outlined.Description, contentDescription = null, tint = tint, modifier = Modifier.size(11.dp))
        Text(
            text = if (docs.isEmpty()) "0" else docs.size.toString(),
            fontSize = 10.sp,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
        )
    }

    if (!open) return

    AlertDialog(
        onDismissRequest = { open = false; creating = false; message = null },
        title = { Text(stringResource(R.string.plan_docs_title, docs.size)) },
        text = {
            Column {
                if (message != null) {
                    Text(message!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary)
                }
                if (creating) {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text(stringResource(R.string.plan_docs_name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = body,
                        onValueChange = { body = it },
                        label = { Text(stringResource(R.string.plan_docs_body)) },
                        minLines = 4,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                    Text(
                        stringResource(R.string.plan_docs_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else if (docs.isEmpty()) {
                    Text(stringResource(R.string.plan_docs_empty), style = MaterialTheme.typography.bodySmall)
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(docs.size) { i ->
                            val doc = docs[i]
                            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(doc.title, fontSize = 13.sp, style = MaterialTheme.typography.bodyMedium)
                                // [P1 · 2026-12-06] Belgenin GERÇEK ilerlemesi:
                                // gövdedeki `[x]` sayısı. Adım sayısı tek başına
                                // "ne kadar bitti"yi söylemiyordu — kullanıcının
                                // istediği yüzde belgede de görünmeli.
                                val (docDone, docTotal) =
                                    com.openminis.app.agent.plan.PlanSync.progressOf(doc)
                                val docPct = if (docTotal <= 0) 0 else docDone * 100 / docTotal
                                Text(
                                    stringResource(
                                        R.string.plan_docs_line,
                                        doc.steps.size,
                                        stringResource(statusLabel(doc.status)),
                                    ) + if (docTotal > 0) " · %$docPct ($docDone/$docTotal)" else "",
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    TextButton(onClick = {
                                        scope.launch { message = onExport(doc) }
                                    }) { Text(stringResource(R.string.plan_docs_export), fontSize = 11.sp) }
                                    TextButton(onClick = {
                                        scope.launch { onDelete(doc); message = null }
                                    }) { Text(stringResource(R.string.plan_docs_delete), fontSize = 11.sp) }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (creating) {
                TextButton(onClick = {
                    scope.launch {
                        onCreate(title, body)
                        creating = false
                        title = ""
                        body = ""
                    }
                }) { Text(stringResource(R.string.plan_docs_create)) }
            } else {
                TextButton(onClick = { creating = true }) { Text(stringResource(R.string.plan_docs_new)) }
            }
        },
        dismissButton = {
            TextButton(onClick = { open = false; creating = false; message = null }) {
                Text(stringResource(R.string.ctx_meter_close))
            }
        },
    )
}

private fun statusLabel(status: PlanStatus): Int = when (status) {
    PlanStatus.OPEN -> R.string.plan_status_open
    PlanStatus.PARTIAL -> R.string.plan_status_partial
    PlanStatus.DONE -> R.string.plan_status_done
    PlanStatus.DROPPED -> R.string.plan_status_dropped
}
