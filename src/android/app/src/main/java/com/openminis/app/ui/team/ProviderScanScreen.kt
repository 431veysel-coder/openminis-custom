package com.openminis.app.ui.team

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.agent.provider.ProviderLimits
import com.openminis.app.provider.ModelScan
import com.openminis.app.ui.common.Loaded
import com.openminis.app.ui.common.rememberIo
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [2026-12-14] **Sağlayıcı tarama + ücretsiz katman tablosu.**
 *
 * Kullanıcı: *"model tarama sistemini çalıştırıyorum, tarıyor tekrar başa
 * atıyor, çok ağır ilerliyor, hiçbir modeli de bulamıyor… sağlayıcılar için
 * bir tarama sistemi var mı, ücretsiz katman/kredi/limit… NVIDIA gibi."*
 *
 * ## Üç bölüm, üç ayrı soru
 *
 * 1. **Tarama** — "bu sağlayıcıda hangi modeller var?" → tek `GET /models`
 *    isteği sağlayıcı başına. Model başına istek **yok**; 40 kat daha hafif.
 * 2. **Ücretsiz katman** — "hangisi bedava, nasıl bedava?" → `ProviderLimits`
 *    kataloğu, her satır kaynak URL'siyle.
 * 3. **Limitler** — "kaç istek atabilirim?" → ölçülmüşse sayı, değilse
 *    **"ölçülmedi"**. `0` asla yazılmaz.
 *
 * ## Neden tarama sayacı bu ekranda doğru ilerliyor
 *
 * Sayaç artık **sağlayıcı** sayısını sayıyor (eskiden model sayısıydı ve her
 * model bir ağ isteğiydi). 14 sağlayıcı = 14 istek, gözle görülür hızda biter.
 * Ayrıca yazma tek: sonuç bir kez `ModelScan` ile toplanıyor, `probeEntries`
 * içinde ikinci kez diske yazılmıyor.
 */
@Composable
fun ProviderScanScreen(
    onBack: () -> Unit,
    providerConfig: com.openminis.app.data.model.ProviderConfig?,
    apiKeyOf: (String) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tarama by remember { mutableStateOf<List<ModelScan.ProviderScan>>(emptyList()) }
    var calisiyor by remember { mutableStateOf(false) }
    var sayac by remember { mutableStateOf(0) }
    var hata by remember { mutableStateOf<String?>(null) }

    // Katalog okuması diskten — arka planda, composition içinde değil.
    val katalog = rememberIo { ProviderLimits.providers }
    val saglayicilar = (katalog as? Loaded.Ready)?.value.orEmpty()

    val etkin = remember(providerConfig) {
        providerConfig?.instances?.filter { it.isEnabled }.orEmpty()
    }

    SettingsScaffold(title = "Sağlayıcı tarama", onBack = onBack) {
        // ── Tarama ───────────────────────────────────────────────────────
        SettingsSection(
            header = "Tarama",
            footer = "Sağlayıcı başına TEK istek (`GET /models`). Model başına " +
                "istek atılmaz — eski akış 40 model için 40 istek atıyordu ve " +
                "2 dakika sürüyordu.",
        ) {
            SettingsRow(
                title = if (calisiyor) "Taranıyor… $sayac/${etkin.size}"
                else "Şimdi tara (${etkin.size} sağlayıcı)",
                subtitle = if (etkin.isEmpty())
                    "Tanımlı sağlayıcı yok — önce sağlayıcı ekle"
                else "Katalogdan model listesi çekilir; anahtar yoksa atlanır",
                showDivider = false,
                onClick = {
                    if (calisiyor || etkin.isEmpty()) return@SettingsRow
                    calisiyor = true
                    sayac = 0
                    hata = null
                    val kopya = etkin
                    val cfg = providerConfig
                    scope.launch {
                        val sonuc = withContext(Dispatchers.IO) {
                            val out = ArrayList<ModelScan.ProviderScan>()
                            kopya.forEachIndexed { i, inst ->
                                val tanimli = cfg?.modelEntries
                                    ?.filter { it.providerInstanceId == inst.id }
                                    ?.map { it.baseModel.id }
                                    .orEmpty()
                                out += ModelScan.scanProvider(
                                    instanceId = inst.id,
                                    providerName = inst.label,
                                    baseURL = inst.effectiveBaseURL,
                                    apiKey = apiKeyOf(inst.id),
                                    definedModelIds = tanimli,
                                )
                                sayac = i + 1
                            }
                            out
                        }
                        tarama = sonuc
                        calisiyor = false
                    }
                },
            )
            hata?.let {
                SettingsRow(
                    title = "tarama hatası",
                    subtitle = it,
                    titleColor = MaterialTheme.colorScheme.error,
                    showDivider = false,
                )
            }
        }

        // ── Tarama sonucu ────────────────────────────────────────────────
        if (tarama.isNotEmpty()) {
            SettingsSection(
                header = "Sonuç (${tarama.size})",
                footer = "${ModelScan.totalAvailable(tarama)} model eklenebilir · " +
                    if (ModelScan.failedCount(tarama) > 0)
                        "${ModelScan.failedCount(tarama)} sağlayıcı taranamadı"
                    else "hepsi tarandı",
            ) {
                tarama.forEachIndexed { i, sc ->
                    SettingsRow(
                        title = (if (sc.ok) "✓ " else "✗ ") + sc.providerName,
                        subtitle = sc.line(),
                        titleColor = if (sc.ok) MaterialTheme.colorScheme.onSurface
                        else MaterialTheme.colorScheme.error,
                        showDivider = i < tarama.lastIndex,
                    )
                }
            }
            // Eklenebilir modelleri kimlikle göster — ilk 3 sağlayıcı.
            tarama.filter { it.ok && it.available.isNotEmpty() }.take(3).forEach { sc ->
                SettingsSection(header = "${sc.providerName} · eklenebilir") {
                    sc.available.take(6).forEachIndexed { i, m ->
                        SettingsRow(
                            title = m,
                            subtitle = "katalogda var, yerelde tanımlı değil",
                            showDivider = i < minOf(sc.available.size, 6) - 1,
                        )
                    }
                    if (sc.available.size > 6) {
                        SettingsRow(
                            title = "+${sc.available.size - 6} model daha",
                            subtitle = "tamamı tarama sonucunda",
                            showDivider = false,
                        )
                    }
                }
            }
        }

        // ── Ücretsiz katman ──────────────────────────────────────────────
        SettingsSection(
            header = "Ücretsiz katman (${saglayicilar.count { it.ucretsizVar == true }})",
            footer = "Her satır kaynağından girildi. Sabit sayı yok: limit " +
                "kullanıcının hesabında saklı, katalog yalnız yön gösterir.",
        ) {
            val dogrulanmis = saglayicilar.filter { it.ucretsizVar == true }
            if (dogrulanmis.isEmpty()) {
                SettingsRow(
                    title = "katalog yükleniyor…",
                    subtitle = "ölçülmedi",
                    showDivider = false,
                )
            } else {
                dogrulanmis.forEachIndexed { i, p ->
                    SettingsRow(
                        title = "${p.name} · ${p.freeKind?.label ?: "—"}",
                        subtitle = p.limitsLine() +
                            (if (p.cardRequired == true) " · kart gerekir" else ""),
                        showDivider = i < dogrulanmis.lastIndex,
                    )
                }
            }
        }

        // ── Ayrıntı: her sağlayıcı ───────────────────────────────────────
        SettingsSection(
            header = "Sağlayıcı ayrıntısı",
            footer = "Limit sayısı yoksa 'ölçülmedi' yazar — `0` bir ölçümdür, " +
                "bilinmeyen değer değildir.",
        ) {
            saglayicilar.forEachIndexed { i, p ->
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                    Text(
                        p.name,
                        style = MaterialTheme.typography.bodyMedium,
                        fontSize = 13.sp,
                    )
                    Text(
                        "ücretsiz: " + when (p.ucretsizVar) {
                            true -> p.freeKind?.label ?: "var"
                            false -> "yok (doğrulandı)"
                            null -> "bilinmiyor"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        p.limitsLine(),
                        style = MaterialTheme.typography.bodySmall,
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (p.notes.isNotBlank()) {
                        Text(
                            p.notes,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    p.docsUrl?.let { url ->
                        Text(
                            url,
                            style = MaterialTheme.typography.bodySmall,
                            fontSize = 9.5.sp,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }
                if (i < saglayicilar.lastIndex) {
                    androidx.compose.material3.HorizontalDivider()
                }
            }
        }

        // ── Doğrulanmamış ────────────────────────────────────────────────
        if (saglayicilar.isNotEmpty()) {
            SettingsSection(
                header = "Ölçüm kapsamı",
                footer = "Uydurmuyoruz: bilmediğimizi bilmediğimiz olarak yazarız.",
            ) {
                SettingsRow(
                    title = "ücretsiz katman bilinmiyor: ${ProviderLimits.unknown().size}",
                    subtitle = ProviderLimits.unknown().joinToString(" · ") { it.name },
                    showDivider = true,
                )
                SettingsRow(
                    title = "kaynaklı limit ölçümü: ${ProviderLimits.measuredWithSource()}" +
                        " / ${ProviderLimits.totalMeasureFields()}",
                    subtitle = "toplam alan = sağlayıcı × 4 (rpm · rpd · tpm · günlük token)",
                    showDivider = false,
                )
            }
        }
    }
}
