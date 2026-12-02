package com.openminis.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.data.model.ModelGroup
import com.openminis.app.data.model.ProviderInstance
import com.openminis.app.data.repository.ProviderRepository
import com.openminis.app.provider.ModelHealth
import com.openminis.app.provider.ModelHealthProbe
import com.openminis.app.provider.ModelsDevApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [F0.5 · 37139] **Model sağlığı** — hangi model yaşıyor, hangisi ücretli.
 *
 * ## Neden bu ekran var
 *
 * Ölçüldü: kullanıcının 26 modellik listesinden **5'i 410 Gone** (son iki
 * haftada emekliye ayrılmış), **1'i hesapta tanımlı değil**, **2'si asılıyor**.
 * Konsey üyesi olsalardı her turda "gelmedi" olurlardı ve sebebi görünmezdi.
 * Bu ekran o körlüğü kapatır: her giriş için **ölçülmüş** bir durum.
 *
 * ## Neden iki düğme, neden otomatik değil
 *
 * Yoklama ağ kullanır ve sağlayıcının kotasını tüketir (NVIDIA'da kredi).
 * Kullanıcı istemeden onlarca istek atmak, "ajan kendi kendine fatura üretti"
 * demektir. İkinci düğme (Free grubu) **yalnız ölçümden sonra** anlamlı
 * olduğu için ayrı: kurma kararı, ölçümün sonucuna bakılarak verilir.
 *
 * ## Neden "free" grubu silmez, günceller
 *
 * Aynı adlı grup varsa üyeleri **değiştirilir**, yeni grup açılmaz. Her
 * yoklamada yeni grup açmak, ayarlar ekranını çöple doldurur.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelHealthScreen(
    providerRepository: ProviderRepository,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val config by providerRepository.config.collectAsState()

    var records by remember { mutableStateOf(ModelHealthProbe.load(context)) }
    var running by remember { mutableStateOf(false) }
    var done by remember { mutableStateOf(0) }
    var total by remember { mutableStateOf(0) }
    var note by remember { mutableStateOf("") }

    val instances = config.instances.filter { it.isEnabled }
    val entriesByInstance = remember(config) {
        config.modelEntries.groupBy { it.providerInstanceId }
    }

    fun freeResolver(instance: ProviderInstance): (String) -> Boolean? {
        val snapshot = runCatching { ModelsDevApi.registrySnapshot() }.getOrDefault(emptyMap())
        val host = runCatching { java.net.URI(instance.effectiveBaseURL ?: "").host }.getOrNull()
        val providerEntry = snapshot.values.firstOrNull { p ->
            val apiHost = runCatching { java.net.URI(p.api ?: "").host }.getOrNull()
            host != null && apiHost == host
        }
        return { modelId ->
            ModelHealth.freeFromId(modelId)
                ?: ModelHealth.freeFromCost(providerEntry?.models?.get(modelId)?.outputCost)
        }
    }

    fun probeAll() {
        if (running) return
        running = true
        done = 0
        total = entriesByInstance.values.sumOf { it.size }
        note = ""
        scope.launch {
            val merged = withContext(Dispatchers.IO) {
                var acc = records.toMutableMap()
                var offset = 0
                instances.forEach { inst ->
                    val entries = entriesByInstance[inst.id].orEmpty()
                    if (entries.isEmpty()) return@forEach
                    val listed = ModelHealthProbe.listedModelIds(
                        baseURL = inst.effectiveBaseURL,
                        apiKey = providerRepository.loadApiKey(inst.id),
                    )
                    val fresh = ModelHealthProbe.probeEntries(
                        ctx = context,
                        baseURL = inst.effectiveBaseURL,
                        apiKey = providerRepository.loadApiKey(inst.id),
                        entries = entries.map { it.id to it.model.id },
                        catalogueIds = listed,
                        // `done` her sağlayıcıda sıfırdan başlar; toplam çubuk
                        // için önceki sağlayıcıların sayısı eklenir.
                        onProgress = { d, _ -> done = offset + d },
                    )
                    acc = ModelHealthProbe.merge(context, fresh).toMutableMap()
                    offset += entries.size
                }
                acc
            }
            records = merged
            running = false
            val t = ModelHealth.tally(records.values.map { it.toHealth() })
            note = context.getString(R.string.model_health_done, t.alive, t.gone, t.blocked)
        }
    }

    fun buildFreeGroup() {
        val freeIds = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        instances.forEach { inst ->
            val entries = entriesByInstance[inst.id].orEmpty()
            val free = freeResolver(inst)
            val candidates = entries.map { e ->
                ModelHealth.Candidate(
                    entryId = e.id,
                    modelId = e.model.id,
                    instanceLabel = inst.label,
                    displayName = e.model.displayName,
                    health = records[e.id]?.toHealth() ?: ModelHealth.Health.UNPROBED,
                    free = free(e.model.id),
                )
            }
            ModelHealth.freeMemberIds(candidates).forEach { id ->
                if (seen.add(id)) freeIds.add(id)
            }
        }
        if (freeIds.isEmpty()) {
            note = context.getString(R.string.model_health_free_empty)
            return
        }
        val name = context.getString(R.string.model_health_free_group)
        val existing = config.modelGroups.firstOrNull { it.name == name }
        if (existing != null) {
            providerRepository.updateGroup(
                existing.copy(memberEntryIds = freeIds.toMutableList()),
            )
        } else {
            providerRepository.addGroup(
                ModelGroup(name = name, memberEntryIds = freeIds.toMutableList()),
            )
        }
        note = context.getString(R.string.model_health_free_built, freeIds.size)
    }

    val tally = remember(records) { ModelHealth.tally(records.values.map { it.toHealth() }) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.model_health_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
            // [F16 · 2026-12-02] **Sağlayıcı durumu** — "kim beklemede, neden".
            // Yoklama (bu ekranın geri kalanı) *canlılığı* ölçer; bu bölüm
            // *yakın geçmişte ne oldu*yu gösterir. İkisi farklı sorular:
            // model yaşıyor olabilir ama dakikalık limiti dolmuş olabilir.
            item("provider-health") {
                val health by com.openminis.app.provider.ProviderHealthRegistry.health.collectAsState()
                val simdi = remember(health) { System.currentTimeMillis() }
                val soguk = com.openminis.app.provider.ProviderPool
                    .order(config.modelEntries.map { it.id }, health, simdi)
                    .filter { id ->
                        (health[id]?.untilMs ?: 0L) > simdi
                    }
                if (soguk.isNotEmpty()) {
                    SettingsSection(
                        header = stringResource(R.string.provider_health_header),
                        footer = stringResource(R.string.provider_health_footer),
                    ) {
                        soguk.forEachIndexed { i, entryId ->
                            val entry = config.modelEntries.find { it.id == entryId }
                            val inst = entry?.let { e ->
                                config.instances.find { it.id == e.providerInstanceId }
                            }
                            val ad = listOfNotNull(
                                inst?.label?.ifEmpty { null },
                                entry?.model?.displayName,
                            ).joinToString(" · ").ifBlank { entryId.take(8) }
                            val durum = com.openminis.app.provider.ProviderPool
                                .describe(entryId, health, simdi).orEmpty()
                            SettingsRow(
                                title = ad,
                                subtitle = durum,
                                showDivider = i < soguk.lastIndex,
                            )
                        }
                    }
                }
            }
            item("summary") {
                SettingsSection(
                    header = stringResource(R.string.model_health_summary),
                    footer = stringResource(R.string.model_health_footer),
                ) {
                    SettingsRow(
                        title = stringResource(
                            R.string.model_health_counts,
                            tally.alive, tally.gone, tally.blocked, tally.unprobed,
                        ),
                        showDivider = true,
                    )
                    SettingsRow(
                        title = stringResource(R.string.model_health_probe),
                        subtitle = if (running) {
                            stringResource(R.string.model_health_probing, done, total)
                        } else {
                            stringResource(R.string.model_health_probe_sub)
                        },
                        onClick = { probeAll() },
                    )
                    SettingsRow(
                        title = stringResource(R.string.model_health_build_free),
                        subtitle = stringResource(R.string.model_health_build_free_sub),
                        onClick = { buildFreeGroup() },
                        showDivider = note.isBlank(),
                    )
                    if (note.isNotBlank()) {
                        SettingsRow(title = note, showDivider = false)
                    }
                    if (running) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            instances.forEach { inst ->
                val entries = entriesByInstance[inst.id].orEmpty()
                if (entries.isEmpty()) return@forEach
                item("hdr_${inst.id}") {
                    SettingsSection(header = inst.label) {
                        entries.forEachIndexed { i, e ->
                            val health = records[e.id]?.toHealth() ?: ModelHealth.Health.UNPROBED
                            val free = freeResolver(inst)(e.model.id)
                            SettingsRow(
                                title = ModelHealth.entryLabel(e.model.displayName, null),
                                subtitle = listOfNotNull(
                                    healthWord(health),
                                    when (free) {
                                        true -> stringResource(R.string.model_health_free)
                                        false -> stringResource(R.string.model_health_paid)
                                        null -> null
                                    },
                                    e.model.id.take(48),
                                ).joinToString(" · "),
                                icon = null,
                                trailing = {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .background(healthColor(health), CircleShape),
                                    )
                                },
                                showDivider = i < entries.lastIndex,
                                showChevron = false,
                            )
                        }
                    }
                }
            }

            item("gap") { Spacer(Modifier.height(24.dp)) }
        }
    }
}

/** Durum → renk. Renk **anlam** taşır: yeşil çağrılabilir, kırmızı ölü. */
@Composable
private fun healthColor(h: ModelHealth.Health): Color = when (h) {
    ModelHealth.Health.ALIVE -> Color(0xFF34C759)
    ModelHealth.Health.GONE -> MaterialTheme.colorScheme.error
    ModelHealth.Health.UNAUTHORIZED -> Color(0xFFFF9500)
    ModelHealth.Health.RATE_LIMITED -> Color(0xFFFFCC00)
    ModelHealth.Health.TRANSIENT -> MaterialTheme.colorScheme.outline
    ModelHealth.Health.TIMEOUT -> MaterialTheme.colorScheme.outline
    ModelHealth.Health.UNPROBED -> MaterialTheme.colorScheme.outlineVariant
}

/** Durum → tek kelime. Cümle değil: satır zaten dolu. */
@Composable
private fun healthWord(h: ModelHealth.Health): String = stringResource(
    when (h) {
        ModelHealth.Health.ALIVE -> R.string.model_health_alive
        ModelHealth.Health.GONE -> R.string.model_health_gone
        ModelHealth.Health.UNAUTHORIZED -> R.string.model_health_unauthorized
        ModelHealth.Health.RATE_LIMITED -> R.string.model_health_limited
        ModelHealth.Health.TRANSIENT -> R.string.model_health_transient
        ModelHealth.Health.TIMEOUT -> R.string.model_health_timeout
        ModelHealth.Health.UNPROBED -> R.string.model_health_unprobed
    },
)
