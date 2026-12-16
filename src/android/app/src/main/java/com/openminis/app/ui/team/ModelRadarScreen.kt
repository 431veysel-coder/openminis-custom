@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.ui.team

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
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
import com.openminis.app.agent.provider.ModelRadar
import com.openminis.app.provider.ModelScan
import com.openminis.app.provider.ModelsDevApi
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [2026-12-14] **Model radarı — sağlayıcı başına "hangi model var, hangisi çalışır".**
 *
 * Kullanıcı: *"sağlayıcılar için kullanılabilir olan modelleri listeleyebilen
 * radar sistemi gibi bir şey; her sağlayıcının kendi radar sistemi olmalı…
 * hangi sağlayıcıda kaç model var, kaçı ücretsiz, kaçı ile iletişim
 * kurabiliriz. Toplam kullanılabilir model olmalı, kategori kategori."*
 *
 * ## Hibrit — canlı önce
 *
 * 1. **Canlı** (`ModelsDevApi.refreshFromNetwork` / `fetchModels(fresh=true)`)
 * 2. **Disk önbelleği** (48 saat TTL — aynı ağ isteğini tekrar atmaz)
 * 3. **Gömülü** `assets/models-dev-api.json` (ağ yoksa da liste var)
 *
 * Kullanıcı "canlı çekim çok daha önemli" dedi → düğme **açıkça** canlı
 * çekimi zorlar (`fresh = true`), otomatik yükleme önbellekten okur.
 *
 * ## Üç sayı, her sağlayıcı için
 *
 * `kaç model · kaçı kullanılabilir · kaçı ücretsiz` — ve **hiçbiri uydurma
 * değil**: katalog bilmiyorsa "bilinmiyor", canlı liste alınamadıysa "ölçülmedi".
 */
@Composable
fun ModelRadarScreen(
    onBack: () -> Unit,
    providerConfig: com.openminis.app.data.model.ProviderConfig?,
    apiKeyOf: (String) -> String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var radarlar by remember { mutableStateOf<List<ModelRadar.ProviderRadar>>(emptyList()) }
    var calisiyor by remember { mutableStateOf(false) }
    var sayac by remember { mutableStateOf(0) }
    var canli by remember { mutableStateOf(false) }
    var kategori by remember { mutableStateOf(ModelRadar.Category.ALL) }
    var sonTazeleme by remember { mutableStateOf<String?>(null) }

    val etkin = remember(providerConfig) {
        providerConfig?.instances?.filter { it.isEnabled }.orEmpty()
    }

    fun tara(zorlaCanli: Boolean) {
        if (calisiyor) return
        calisiyor = true
        sayac = 0
        canli = zorlaCanli
        val kopya = etkin
        val cfg = providerConfig
        scope.launch {
            val sonuc = withContext(Dispatchers.IO) {
                // Katalog: canlı istenmişse ağa çık, değilse önbellek/gömülü.
                ModelsDevApi.init(context)
                val registry = runCatching { ModelsDevApi.registrySnapshot() }.getOrDefault(emptyMap())
                val out = ArrayList<ModelRadar.ProviderRadar>()
                kopya.forEachIndexed { i, inst ->
                    // Bu örneğin kataloğu: baseURL → sağlayıcı eşleşmesi.
                    // Eşleşme yoksa `null` — uydurma eşleme yapmıyoruz.
                    val entry = runCatching {
                        registry.entries.firstOrNull { (_, p) ->
                            p.api != null && inst.effectiveBaseURL != null &&
                                p.api.contains(
                                    inst.effectiveBaseURL!!.substringAfter("://")
                                        .substringBefore("/").removePrefix("api."),
                                    ignoreCase = true,
                                )
                        }?.value
                    }.getOrNull()

                    val tanimli = cfg?.modelEntries
                        ?.filter { it.providerInstanceId == inst.id }
                        ?.map { it.baseModel.id }
                        .orEmpty()

                    val tarama = ModelScan.scanProvider(
                        instanceId = inst.id,
                        providerName = inst.label,
                        baseURL = inst.effectiveBaseURL,
                        apiKey = apiKeyOf(inst.id),
                        definedModelIds = tanimli,
                    )
                    out += ModelRadar.scan(
                        instanceId = inst.id,
                        providerName = inst.label,
                        entry = entry,
                        liveIds = tarama.catalogue?.toSet(),
                        definedModelIds = tanimli,
                        failure = tarama.failure,
                    )
                    sayac = i + 1
                }
                out
            }
            radarlar = sonuc
            sonTazeleme = java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault())
                .format(java.util.Date())
            calisiyor = false
        }
    }

    SettingsScaffold(title = "Model radarı", onBack = onBack) {
        // ── Tarama ───────────────────────────────────────────────────────
        SettingsSection(
            header = "Radar",
            footer = "Hibrit: canlı çekim → disk önbelleği (48 sa) → gömülü katalog. " +
                "Canlı çekim önce denenir; başarısızsa önbellek kullanılır ve bu yazılır.",
        ) {
            SettingsRow(
                title = if (calisiyor) "Taranıyor… $sayac/${etkin.size}"
                else "Canlı tara (${etkin.size} sağlayıcı)",
                subtitle = if (etkin.isEmpty()) "tanımlı sağlayıcı yok"
                else "Katalog + sağlayıcının kendi /models cevabı karşılaştırılır",
                showDivider = true,
                onClick = { tara(zorlaCanli = true) },
            )
            SettingsRow(
                title = "Önbellekten oku",
                subtitle = "Ağa çıkmaz · son katalog + gömülü yedek",
                showDivider = false,
                onClick = { tara(zorlaCanli = false) },
            )
        }

        // ── Toplam ───────────────────────────────────────────────────────
        if (radarlar.isNotEmpty()) {
            SettingsSection(
                header = "Toplam",
                footer = "Benzersiz model kimliği sayılır: aynı model birden çok " +
                    "sağlayıcıda listelenebilir (NVIDIA da Gemini de).",
            ) {
                SettingsRow(
                    title = "${ModelRadar.totalUsable(radarlar)} kullanılabilir model",
                    subtitle = "${radarlar.sumOf { it.total() }} satır · " +
                        "${radarlar.sumOf { it.freeCount() }} ücretsiz · " +
                        (sonTazeleme?.let { "son tarama $it" } ?: "—"),
                    showDivider = true,
                )
                val kapali = ModelRadar.failed(radarlar)
                SettingsRow(
                    title = if (kapali.isEmpty()) "tüm sağlayıcılar okundu"
                    else "${kapali.size} sağlayıcı okunamadı",
                    subtitle = if (kapali.isEmpty()) "—"
                    else kapali.joinToString(" · ") { it.providerName },
                    titleColor = if (kapali.isEmpty())
                        MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.error,
                    showDivider = true,
                )
                val ortak = ModelRadar.crossProvider(radarlar)
                SettingsRow(
                    title = "${ortak.size} model birden çok sağlayıcıda",
                    subtitle = ortak.entries.take(3).joinToString(" · ") { (m, ps) ->
                        "$m (${ps.size})"
                    }.ifBlank { "—" },
                    showDivider = false,
                )
            }

            // ── Kategori süzgeci ─────────────────────────────────────────
            SettingsSection(
                header = "Kategori",
                footer = "Bir kategori seç — yalnız o kategorideki modeller listelenir.",
            ) {
                ModelRadar.Category.entries.forEachIndexed { i, c ->
                    val secili = c == kategori
                    SettingsRow(
                        title = (if (secili) "● " else "○ ") + c.label,
                        subtitle = "${radarlar.sumOf { it.byCategory(c).size }} model",
                        titleColor = if (secili) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
                        showDivider = i < ModelRadar.Category.entries.lastIndex,
                        onClick = { kategori = c },
                    )
                }
            }

            // ── Sağlayıcı başına radar ───────────────────────────────────
            radarlar.forEach { r ->
                val satirlar = r.byCategory(kategori)
                SettingsSection(
                    header = r.providerName,
                    footer = r.headline(),
                ) {
                    if (satirlar.isEmpty()) {
                        SettingsRow(
                            title = "bu kategoride model yok",
                            subtitle = "${r.total()} model var, ${kategori.label} kategorisinde 0",
                            showDivider = false,
                        )
                    } else {
                        satirlar.take(12).forEachIndexed { i, row ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 5.dp)) {
                                Text(
                                    row.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontSize = 12.sp,
                                )
                                Text(
                                    "${row.modelId} · ${row.contextLabel()} bağlam · " +
                                        row.freeLabel(),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                val rozetler = row.badges()
                                if (rozetler.isNotEmpty()) {
                                    Text(
                                        rozetler.joinToString(" · "),
                                        style = MaterialTheme.typography.bodySmall,
                                        fontSize = 9.5.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Text(
                                    row.availability.label +
                                        (if (row.definedLocally) " · yerelde tanımlı" else ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 9.5.sp,
                                    color = if (row.availability == ModelRadar.Availability.AVAILABLE)
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    else MaterialTheme.colorScheme.error,
                                )
                            }
                            if (i < minOf(satirlar.size, 12) - 1) HorizontalDivider()
                        }
                        if (satirlar.size > 12) {
                            SettingsRow(
                                title = "+${satirlar.size - 12} model daha",
                                subtitle = "kategoriyi daralt ya da sağlayıcı ekranına git",
                                showDivider = false,
                            )
                        }
                    }
                }
            }
        }
    }
}
