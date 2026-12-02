package com.openminis.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R

/**
 * [F17 · 2026-12-02] **İzole pencere kompozörü** — üyeyle birebir konuşma.
 *
 * ## Neden var
 *
 * Drill-down (üyeye dokun → kendi oturumu) **zaten kuruluydu** ama ekran
 * *salt-okuma*ydı: kullanıcı üyenin ne yaptığını görebiliyor, soru
 * soramıyordu. Vizyondaki cümle net: *"doğrudan o modelle birebir
 * konuşabilir"*.
 *
 * ## Neden ayrı bileşen
 *
 * `HelperUi.kt` 1 700 satırdan büyük ve `AgentTranscriptScreen` orada
 * yaşıyor. Kompozörü ayrı tutmak, o dosyaya dokunan değişikliğin yüzeyini
 * küçük tutar (yerel derleme yok — her hata 13 dk CI demek).
 *
 * ## Neden mesajı üyenin KENDİ oturumuna gönderiyor
 *
 * Üye `ToolResultOffload`/bağlam devri dahil kendi `ChatViewModel`'iyle
 * çalışıyor. Kullanıcının sorusu ana sohbete yazılsaydı, üye onu hiç görmezdi
 * ve cevabı da ana bağlamı şişirirdi — izolasyonun tam tersi.
 */
@Composable
internal fun MemberComposer(
    hint: String,
    enabled: Boolean,
    onSend: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var text by remember { mutableStateOf("") }
    val gonderilebilir = enabled && text.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.97f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextField(
                value = text,
                onValueChange = { text = it },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 44.dp, max = 120.dp)
                    .clip(RoundedCornerShape(18.dp)),
                placeholder = { Text(hint, style = MaterialTheme.typography.bodySmall) },
                textStyle = MaterialTheme.typography.bodyMedium,
                maxLines = 5,
                enabled = enabled,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
            )
            TextButton(
                enabled = gonderilebilir,
                onClick = {
                    val t = text.trim()
                    if (t.isNotEmpty()) {
                        text = ""
                        onSend(t)
                    }
                },
            ) {
                Text(stringResource(R.string.member_send))
            }
        }
        // Akış sürerken yazmayı engellemiyoruz: model cevabı bitmeden ikinci
        // bir soru kuyruğa girer. Ama gönderme kapalı — çift tur açmamak için.
        if (!enabled) {
            Text(
                stringResource(R.string.member_send_wait),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 6.dp, top = 2.dp),
            )
        }
    }
}
