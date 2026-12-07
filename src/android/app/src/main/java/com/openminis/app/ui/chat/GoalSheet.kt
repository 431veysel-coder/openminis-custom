package com.openminis.app.ui.chat

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.agent.goal.Goal

/**
 * [2026-12-06 · g62] **Hedef çipi + sayfası** — hedef koy, duraklat, devam.
 *
 * Kural: **kanıtsız "bitti" yok.** `Bitti` düğmesi kanıt sorar; boş bırakılırsa
 * düğme pasif. Bu, bu depoda ölçülmüş sınıfın (kanıtsız işaret yalan söyler)
 * arayüz tarafı.
 */
@Composable
internal fun GoalChip(
    goal: Goal.Item?,
    onSet: (String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDone: (String) -> Unit,
    onAbandon: (String) -> Unit,
) {
    var sheet by remember { mutableStateOf(false) }
    AssistChip(
        onClick = { sheet = true },
        label = {
            Text(
                goal?.chip() ?: stringResource(R.string.goal_title),
                style = MaterialTheme.typography.labelMedium,
            )
        },
    )
    if (sheet) {
        GoalSheet(
            goal = goal,
            onDismiss = { sheet = false },
            onSet = {
                onSet(it)
                sheet = false
            },
            onPause = onPause,
            onResume = onResume,
            onDone = {
                onDone(it)
                sheet = false
            },
            onAbandon = {
                onAbandon(it)
                sheet = false
            },
        )
    }
}

@Composable
private fun GoalSheet(
    goal: Goal.Item?,
    onDismiss: () -> Unit,
    onSet: (String) -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onDone: (String) -> Unit,
    onAbandon: (String) -> Unit,
) {
    var draft by remember { mutableStateOf(goal?.text ?: "") }
    var proof by remember { mutableStateOf("") }
    var reason by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("set") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.goal_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (goal != null) {
                    Text(
                        "${goal.text} · ${stateText(goal.state)}" +
                            if (goal.note.isNotBlank()) "\n${goal.note}" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                when (mode) {
                    "done" -> OutlinedTextField(
                        value = proof,
                        onValueChange = { proof = it },
                        label = { Text(stringResource(R.string.goal_proof)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    "abandon" -> OutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text(stringResource(R.string.goal_reason)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    else -> OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        label = { Text(stringResource(R.string.goal_placeholder)) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Text(
                    stringResource(R.string.goal_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            when (mode) {
                "done" -> TextButton(enabled = proof.isNotBlank(), onClick = { onDone(proof) }) {
                    Text(stringResource(R.string.goal_done))
                }
                "abandon" -> TextButton(enabled = reason.isNotBlank(), onClick = { onAbandon(reason) }) {
                    Text(stringResource(R.string.goal_abandon))
                }
                else -> TextButton(enabled = draft.isNotBlank(), onClick = { onSet(draft) }) {
                    Text(stringResource(R.string.goal_set))
                }
            }
        },
        dismissButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (goal != null && (goal.state == Goal.State.ACTIVE || goal.state == Goal.State.PAUSED)) {
                    if (goal.state == Goal.State.PAUSED) {
                        TextButton(onClick = { onResume(); onDismiss() }) {
                            Text(stringResource(R.string.goal_resume))
                        }
                    } else {
                        TextButton(onClick = { onPause(); onDismiss() }) {
                            Text(stringResource(R.string.goal_pause))
                        }
                    }
                    TextButton(onClick = { mode = "done" }) { Text(stringResource(R.string.goal_done)) }
                    TextButton(onClick = { mode = "abandon" }) { Text(stringResource(R.string.goal_abandon)) }
                }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.common_cancel)) }
            }
        },
    )
}

private fun stateText(s: Goal.State): String = when (s) {
    Goal.State.ACTIVE -> "çalışıyor"
    Goal.State.PAUSED -> "duraklatıldı"
    Goal.State.DONE -> "bitti"
    Goal.State.ABANDONED -> "bırakıldı"
}
