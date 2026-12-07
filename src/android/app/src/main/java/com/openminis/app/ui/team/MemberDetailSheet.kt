package com.openminis.app.ui.team

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openminis.app.data.team.TeamMember
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-07 · g104] **Üye ayrıntısı** — veri vardı, gösteren yoktu.
 *
 * ## Ölçülen arıza
 * `MemberScorecard` (üye başına iddia/kanıt/jeton) yalnız **konsey** ekranında
 * çiziliyordu. Handoff modunda üyenin ne yaptığı, kaç kural taşıdığı, hangi
 * modelle koştuğu hiçbir yerde görünmüyordu.
 *
 * ## Dürüstlük
 * Yalnız **saklanan** alanlar gösterilir. Jeton/iddia sayısı koşu verisinden
 * gelmiyorsa satır "ölçülmedi" der — `0` yazmak "baktım, sıfır" demek olurdu.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MemberDetailSheet(
    member: TeamMember,
    /** Konsey koşusundan kalan karne satırı; yoksa null. */
    score: com.openminis.app.agent.team.MemberScorecard.Row? = null,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(bottom = 24.dp)) {
            Text(
                member.name,
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp),
            )
            Text(
                member.role.ifBlank { "rol yok" },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
            )

            SettingsSection(header = "İş") {
                SettingsRow(title = "Model", subtitle = member.modelId ?: "oturumdan devralır")
                SettingsRow(
                    title = "Kurallar",
                    subtitle = if (member.rules.isEmpty()) "kural yok" else member.rules.size.toString(),
                )
                SettingsRow(
                    title = "Araçlar",
                    subtitle = if (member.tools.isEmpty()) "oturumdan devralır" else member.tools.joinToString(", "),
                    showDivider = false,
                )
            }

            SettingsSection(header = "Son koşu") {
                if (score == null) {
                    // Ölçülmemiş ≠ sıfır. Cümle bunu söyler.
                    SettingsRow(
                        title = "Bu üye için koşu verisi yok",
                        subtitle = "Konsey koşusundan sonra karne burada görünür.",
                        showDivider = false,
                    )
                } else {
                    SettingsRow(
                        title = "İddialar",
                        subtitle = "${score.claims} · +${score.support} / −${score.oppose} / ?${score.uncertain}",
                    )
                    SettingsRow(
                        title = "Jeton",
                        subtitle = score.reportedTokens?.toString() ?: "ölçülmedi",
                    )
                    SettingsRow(
                        title = "Cevapsız tur",
                        subtitle = score.absentRounds.toString(),
                        showDivider = false,
                    )
                }
            }
        }
    }
}
