package com.openminis.app.ui.team

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.openminis.app.agent.team.Rivalry
import com.openminis.app.data.team.TeamMember

/**
 * [p22 · 2026-12-11] **Karşıt üyeler** alanı.
 *
 * Ayrı dosyada çünkü `TeamEditorScreen` mimari tavanında (60 satır izin, 847
 * taban) ve büyüyemez. Bu dosya ≤800 kuralına girer: ~90 satır.
 *
 * ## Neden bu alan
 *
 * Rol ("eleştirmen") *ne yaptığını* söyler, **kime karşı** olduğunu söylemez.
 * Konseyde herkes herkesi eleştirince eleştiri dağılır ve hiçbir iddia
 * sistemli sınanmaz. Burada ad yazılınca denetim hedefli olur.
 *
 * ## Uyarılar neden görünür
 *
 * `Rivalry.resolve` kadroda olmayan adı, kendine karşıtlığı ve tek yönlü
 * çekişmeyi yok sayar/uyarır. Sessizce yok sayılan bir "düşman" kullanıcıya
 * **sahte güvence** verir: karşı görüş var sanır, oysa hiç üretilmeyecek.
 */
@Composable
internal fun MemberRivalsField(
    /** Düzenlenen metin ("Ali, Can"). */
    value: String,
    onValueChange: (String) -> Unit,
    /** Diyalogdaki diğer üyelerin adları (kadro doğrulaması için). */
    otherNames: List<String>,
    /** Düzenlenen üyenin adı — kendine karşıtlık denetimi için. */
    selfName: String,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { onValueChange(it.take(200)) },
        label = { Text("Karşıt üyeler") },
        placeholder = { Text("ör. Eleştirmen, Testçi") },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp),
    )

    val preview = remember(value, selfName, otherNames) {
        Rivalry.resolve(
            otherNames.map { TeamMember(name = it) } +
                TeamMember(name = selfName.ifBlank { "?" }, rivals = parseRivals(value)),
        )
    }
    preview.warnings.take(2).forEach { uyari ->
        Text(
            uyari,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

/**
 * Virgül/noktalı virgülle ayrılmış metni listeye çevirir.
 *
 * Saklanan biçim liste, giriş biçimi metin; ayrıştırma tek yerde dursun diye
 * burada — `TeamEditorScreen`'de iki kez yazılmıştı.
 */
internal fun parseRivals(text: String): List<String> =
    text.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
