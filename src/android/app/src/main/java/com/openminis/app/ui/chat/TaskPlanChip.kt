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
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Timelapse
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.agent.plan.PlanKind
import com.openminis.app.agent.plan.PlanNode
import com.openminis.app.agent.plan.PlanState
import com.openminis.app.agent.plan.TaskPlan
import kotlinx.coroutines.launch

/**
 * [2026-12-05] **Görev sırası çipi** — bestenin sağ alt köşesi.
 *
 * ## Neden burada
 *
 * Kullanıcının sözü: "sıradaki işleri görebilmek için sohbetin sağ alt
 * köşesinde görev sırası olmalı". Sol alt köşe zaten bağlam ölçerinin; iki
 * sayıyı yan yana koymak "ne kadar doluyum" ile "ne kadar kaldı"yı tek bakışta
 * okutuyor.
 *
 * ## Neden plan boşken de görünür
 *
 * Boşken gizlenseydi, kullanıcı özelliğin **var olduğunu** hiç öğrenemezdi —
 * bu depoda bir kez oldu ("oluşturmuştuk ama arayüz yok"). Boşken soluk bir
 * çip durur; dokununca ne işe yaradığını söyler.
 *
 * ## Dokunma davranışı
 *
 * Ağaçtaki bir yaprağa dokunmak onu **bitirir** (kanıt: "kullanıcı işaretledi"),
 * bitmişe dokunmak yeniden açar. Modelin aksine kullanıcıdan kanıt cümlesi
 * istenmez: kullanıcının dokunuşu kanıtın kendisidir. Ara düğümler (alt
 * görevliler) dokunulamaz — bir ana görevi "bitti" yapmak, altındaki açık işi
 * görünmez kılardı.
 */
@Composable
internal fun TaskPlanChip(
    plan: TaskPlan,
    onToggle: suspend (TaskPlan) -> Boolean,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // Dize, composable gövdesinde BİR KEZ okunur: saklanan lambdadan
    // `stringResource` çağırmak CI'da "Composable invocations can only happen
    // from the context of a @Composable function" hatası verir (H-039 sınıfı).
    val userProof = stringResource(R.string.plan_user_proof)
    val p = plan.progress()
    val hasPlan = plan.roots.isNotEmpty()
    val tint = when {
        !hasPlan -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
        p.allDone -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = if (hasPlan) {
        stringResource(R.string.plan_chip_label, p.done, p.total)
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
                    .fillMaxWidth(p.fraction.coerceIn(0.0, 1.0).toFloat())
                    .fillMaxHeight()
                    .background(tint),
            )
        }
        Text(
            text = if (hasPlan) "${p.done}/${p.total}" else "0",
            fontSize = 10.sp,
            color = tint,
            style = MaterialTheme.typography.labelSmall,
        )
    }

    if (!open) return

    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.plan_dialog_title, p.done, p.total)) },
        text = {
            if (!hasPlan) {
                Text(
                    stringResource(R.string.plan_empty_hint),
                    style = MaterialTheme.typography.bodySmall,
                )
            } else {
                Column {
                    val rows = plan.leaves()
                    LazyColumn(modifier = Modifier.heightIn(max = 340.dp)) {
                        items(rows.size) { index ->
                            val (node, depth) = rows[index]
                            PlanRow(
                                node = node,
                                depth = depth,
                                onTap = if (node.isLeaf) {
                                    {
                                        val next = if (node.state == PlanState.DONE) {
                                            plan.update(node.id) { it.copy(state = PlanState.PENDING) }
                                        } else {
                                            plan.complete(node.id, userProof).first
                                        }
                                        scope.launch { onToggle(next) }
                                    }
                                } else null,
                            )
                        }
                    }
                    val next = plan.next()
                    Text(
                        text = if (next != null) {
                            stringResource(R.string.plan_next, next.title)
                        } else {
                            stringResource(R.string.plan_no_next)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        stringResource(R.string.plan_tap_to_close),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { open = false }) {
                Text(stringResource(R.string.ctx_meter_close))
            }
        },
    )
}

/** Tek satır: simge + başlık + tür etiketi. */
@Composable
private fun PlanRow(node: PlanNode, depth: Int, onTap: (() -> Unit)?) {
    val icon = when (node.state) {
        PlanState.DONE -> Icons.Outlined.CheckCircle
        PlanState.DOING -> Icons.Outlined.Timelapse
        else -> Icons.Outlined.RadioButtonUnchecked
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
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onTap != null) {
                    Modifier.clickable(role = Role.Checkbox, onClick = onTap)
                } else {
                    Modifier
                },
            )
            .padding(start = (depth * 14).dp, top = 4.dp, bottom = 4.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(15.dp))
        Text(
            text = node.title,
            fontSize = 13.sp,
            color = color,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (badge.isNotEmpty()) {
            Text(
                text = badge,
                fontSize = 9.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }
}
