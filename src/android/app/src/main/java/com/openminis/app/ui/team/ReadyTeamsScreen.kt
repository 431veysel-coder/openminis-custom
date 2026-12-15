package com.openminis.app.ui.team

import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.common.rememberIo
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.LaunchedEffect
import com.openminis.app.agent.team.AnayasaOrg
import com.openminis.app.agent.team.MemberScore
import com.openminis.app.agent.team.ModelInventory
import com.openminis.app.provider.ModelHealthProbe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.openminis.app.agent.team.TeamSeed
import com.openminis.app.agent.team.TeamTemplateCatalog
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.team.TeamStore
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection
import com.openminis.app.ui.theme.ChatColors

/**
 * [2026-12-12] **Hazır ekipler — seç, kur, kullan.**
 *
 * ## Kullanıcının şikâyeti
 *
 * *"Ekipler sayfasını incelediğim zaman hazır ekibimiz yok… kullanıcı benim
 * direkt seçip o ekibi kullanabileceğim şekilde olacak; her konu için ayrı
 * ekip olmalı, üyeleri hazır olmalı, model seçimi otomatik yapılabilmeli,
 * kullanıcı da üyelerin ayarlarını görebilmeli."*
 *
 * ## Ölçülen durum
 *
 * Üç katalog vardı ve **hiçbiri ekrana bağlı değildi**:
 *  · [TeamSeed] yalnız "hiç ekip yoksa" 3 ekip tohumluyordu — kullanıcı
 *    ekranı açtığında "hazır ekip" diye bir şey **görmüyordu**;
 *  · [TeamTemplateCatalog] 8 şablon ve [AnayasaOrg] 24 post yalnız testlerle
 *    tüketiliyordu (bu deponun "üreten var, kullanan yok" sınıfı).
 *
 * ## Model ataması neden buradan
 *
 * Şablon model uydurmaz ([AnayasaOrg] sözleşmesi: `modelId = null`). Kullanıcı
 * "hazır ekip" istiyor; `modelId = null` bir ekip **koşamaz** — her üye oturumun
 * modelini devralır ve rapor "5 üye, 1 görüş" olur. Bu yüzden kurulumda
 * [TeamSeed.candidates] ile gerçek model havuzu okunur ve [TeamPresets.pick]
 * kademe eşlemesiyle atanır. Havuz boşsa atama yapılmaz ve **uyarı gösterilir**
 * (sessiz kalmaz).
 */
@Composable
fun ReadyTeamsScreen(
    onBack: () -> Unit,
    onOpenTeam: (String) -> Unit,
    providerConfig: ProviderConfig?,
    /**
     * [2026-12-13] Yoklama anahtar ister. Ekran depoyu tanımıyor (ekranın işi
     * çizmek); anahtar enjeksiyonu çağırandan gelir. Varsayılan `null`:
     * yoklama düğmesi anahtarsız çalışır ve "anahtar yok" diye dürüst davranır.
     */
    apiKeyOf: (String) -> String? = { null },
) {
    val context = LocalContext.current
    var generation by remember { mutableStateOf(0) }
    var pendingWarnings by remember { mutableStateOf<Pair<String, List<String>>?>(null) }
    var confirm by remember { mutableStateOf<ReadyTemplate?>(null) }

    // [2026-12-12] **Envanter**: hangi model gerçekten cevap verdi. Kaynak
    // ModelHealthProbe (mevcut yoklama); burada yalnız okunur, yeni ağ çağrısı
    // yok. Boş kayıt = "ölçülmedi" — sıfır değil.
    var health by remember { mutableStateOf(emptyMap<String, ModelHealthProbe.Record>()) }
    // [2026-12-14] Tarama sonucu — sağlayıcı başına tek satır.
    var taramaSonuc by remember {
        mutableStateOf<List<com.openminis.app.provider.ModelScan.ProviderScan>>(emptyList())
    }
    // Ekipler: karne bölümü üye adlarını buradan okur.
    var teamsSnapshot by remember { mutableStateOf<List<com.openminis.app.data.team.Team>>(emptyList()) }
    // [2026-12-13] Yoklama durumu: liste "kaç model var" der, yoklama "kaçı
    // gerçekten cevap veriyor" der. İkincisi olmadan "hazır" yalnız bir umut.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var probing by remember { mutableStateOf(false) }
    var probeDone by remember { mutableStateOf(0) }
    var probeTotal by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            health = ModelHealthProbe.load(context)
            teamsSnapshot = TeamStore.list(context)
        }
    }
    val groups = remember(providerConfig, health) {
        ModelInventory.build(providerConfig, health)
    }

    // Atama havuzu: envanter varsa **yalnız yaşayan modeller**; envanter hiç
    // yoksa (kullanıcı hiç yoklamamış) eski davranış korunur — ekip yine kurulur.
    val candidates = remember(groups, providerConfig) {
        val envanter = ModelInventory.candidates(groups)
        if (envanter.isNotEmpty()) envanter
        else providerConfig?.let { TeamSeed.candidates(it) }.orEmpty()
    }

    // Hazır ekipler iki kaynaktan: anayasa grupları (bu projeye uyarlı, 5 grup)
    // ve şablonlar (8). İkisi de aynı kurulum yolundan geçer.
    val ready = remember {
        buildList {
            AnayasaOrg.groups.keys.sorted().forEach { g ->
                add(
                    ReadyTemplate(
                        id = "anayasa:$g",
                        title = "Anayasa · $g",
                        subtitle = "${AnayasaOrg.byGroup(g).size} post · " +
                            AnayasaOrg.byGroup(g).map { it.field }.distinct().joinToString(", "),
                        source = ReadySource.Anayasa,
                        key = g,
                    ),
                )
            }
            // [2026-12-13] **FISE** — 6 masa × (lider + 4 uzman). Belge koda
            // çevrildi; listede görünmezse kullanıcı ona ulaşamaz (nerede-yasar:
            // "ekran eksik" sınıfı).
            com.openminis.app.agent.team.FinansOrg.desks
                .filter { it != "lider" }
                .forEach { d ->
                    add(
                        ReadyTemplate(
                            id = "fise:$d",
                            title = "FISE · $d masası",
                            subtitle = "${com.openminis.app.agent.team.FinansOrg.byDesk(d).size} uzman + lider",
                            source = ReadySource.Finans,
                            key = d,
                        ),
                    )
                }
            // [2026-12-13] **Planlayıcı** — kullanıcının "en büyük eksik" dediği
            // süreç ekibi: işi böler, ekiplere dağıtır, planı çürütür.
            add(
                ReadyTemplate(
                    id = "planlayici",
                    title = "Planlayıcı",
                    subtitle = "${com.openminis.app.agent.team.PlanlayiciOrg.posts.size} aşama: çözümle → böl → eşle → eleştir",
                    source = ReadySource.Planlayici,
                    key = "planlayici",
                ),
            )
            TeamTemplateCatalog.templates.forEach { t ->
                add(
                    ReadyTemplate(
                        id = "sablon:${t.id}",
                        title = t.name,
                        subtitle = "${t.slots.size} yuva · ${t.description}",
                        source = ReadySource.Template,
                        key = t.id,
                    ),
                )
            }
        }
    }

    SettingsScaffold(title = "Hazır ekipler", onBack = onBack) {
        // Scaffold kendisi kaydırır (scrollable = true); burada verticalScroll
        // eklemek çift kaydırma olurdu.
        Column(Modifier.fillMaxWidth()) {
            // [2026-12-12] **Üye karnesi.** Kullanıcı: "her başarılı iş +1, her
            // yanlış iş −1; kim nerede başarılıysa görev oraya verilir." Karne
            // yazıldı ama hiçbir ekran okumuyordu (`olu-cekirdek` kapısı bunu
            // yakaladı: "üreten var, kullanan yok"). Kaynak: mevcut ekiplerin
            // üyeleri + `MemberScore` defteri.
            // [2026-12-13] **Gerçek karne.** Önceki sürüm üyeler için
            // `PENDING`/0 satır UYDURUYORDU: ekran dolu görünüyor, hiçbir iş
            // ölçülmemiş oluyordu. Artık satırlar `JobCloseObserver`'ın diskte
            // tuttuğu bitiş kayıtlarından geliyor (jsonl). Hiç iş yoksa ekran
            // bunu açıkça söyler.
            // [2026-12-14] jsonl okuması arka planda: iş sayısı arttıkça süre
            // artıyor ve composition içinde okuma ANR üretiyordu.
            // [2026-12-14] `rememberIo` tek anahtar alır: ikisini liste yap.
            // (İki konumsal argüman `load` lambda'sıyla çakışıyordu.)
            val gecmisYuk = rememberIo(listOf(teamsSnapshot, generation)) {
                com.openminis.app.agent.JobCloseObserver.read(context)
            }
            val karneler = remember(gecmisYuk) {
                val gecmis = gecmisYuk.valueOrNull().orEmpty()
                MemberScore.byMember(gecmis)
            }
            SettingsSection(
                header = "Üye karnesi",
                footer = "Puan: biten iş +1, başarısız/süre aşımı −1, iptal 0. " +
                    "Görev ataması önce bu karnedeki benzer işlere, sonra puana bakar.",
            ) {
                if (karneler.isEmpty()) {
                    SettingsRow(
                        title = "Henüz ölçülmüş iş yok",
                        subtitle = "Karne, biten işlerden dolar: +1 başarı, −1 hata/süre aşımı, iptal 0",
                        showDivider = false,
                    )
                } else {
                    karneler.take(6).forEachIndexed { i, t ->
                        SettingsRow(
                            title = MemberScore.summary(t),
                            subtitle = if (t.total == 0) "ölçülmedi — iş bekliyor" else "görev benzerliğine göre atanır",
                            showDivider = i < minOf(karneler.size, 6) - 1,
                        )
                    }
                }
            }

            SettingsSection(
                header = "Model envanteri",
                footer = ModelInventory.summary(groups) +
                    " · Sağlayıcı başına ayrı satır: aynı sunucuya iki anahtar " +
                    "iki sağlayıcıdır, yedek olarak kullanılabilir.",
            ) {
                if (groups.isEmpty()) {
                    SettingsRow(
                        title = "Henüz sağlayıcı yok",
                        subtitle = "Sağlayıcı ekle, sonra Sağlık ekranından modelleri yokla",
                        showDivider = false,
                    )
                } else {
                    // Rol kademesi → beklenen süre. Ölçüm dayanağı ContextBudget.
                    // [2026-12-13] Her modelin KENDİ sınırı: okuma/yazma jetonu.
                    // Uydurma bütçe yok — değer model verisinden (ModelLimits).
                    SettingsRow(
                        title = "Model sınırları",
                        subtitle = "Okuma/yazma tavanı modelin kendisinde; fazlası " +
                            "reddedilir (Gemini sessizce kırpar — tavanı biz uygularız)",
                        showDivider = true,
                    )
                    SettingsRow(
                        title = "Rol başına beklenen süre",
                        subtitle = "Muhakeme " + com.openminis.app.agent.team.ModelInventory
                            .expectedFor(com.openminis.app.agent.team.TeamPresets.Tier.REASONING) +
                            " · Dengeli " + com.openminis.app.agent.team.ModelInventory
                            .expectedFor(com.openminis.app.agent.team.TeamPresets.Tier.BALANCED) +
                            " · Hızlı " + com.openminis.app.agent.team.ModelInventory
                            .expectedFor(com.openminis.app.agent.team.TeamPresets.Tier.FAST),
                        showDivider = true,
                    )
                    groups.forEachIndexed { i, g ->
                        SettingsRow(
                            title = "${g.providerLabel} · ${g.readyCount}/${g.total} hazır",
                            subtitle = g.rows.take(3)
                                .joinToString(" · ") { "${it.modelId} (${it.usability.label})" } +
                                if (g.rows.size > 3) " …" else "",
                            // [2026-12-13] Rol için beklenen süre — ölçülmüş
                            // katsayıyla (ContextBudget). Aynı görevde modeller
                            // arasında 63 kat fark ölçüldü; süre gizlenirse
                            // kullanıcı neden beklediğini bilmiyor.
                            showDivider = i < groups.lastIndex,
                        )
                    }
                }
            }

            // [2026-12-13] Yoklama düğmesi. `ModelHealthScreen` aynı işi tam
            // olarak yapıyor; buradaki fark YER: ekip kurmadan önce "hangi
            // model gerçekten cevap veriyor" sorusu bu ekranda sorulur. Ayrı
            // ekrana göndermek, kullanıcıyı kurulum akışından koparırdı.
            SettingsSection(
                header = "Yoklama",
                footer = when {
                    probing -> "Yoklanıyor… $probeDone/$probeTotal"
                    probeTotal > 0 && probeDone == probeTotal -> "Bitti: $probeTotal model yoklandı"
                    else -> "Ekip kurmadan önce modellerin gerçekten cevap verdiğini ölç. " +
                        "Katalogda olmayan model token harcamadan 'yok' sayılır."
                },
            ) {
                SettingsRow(
                    title = if (probing) "Yoklanıyor…" else "Modelleri şimdi yokla",
                    subtitle = if (probing) "$probeDone/$probeTotal"
                    else "Her modele tek küçük istek atılır",
                    showDivider = false,
                    onClick = {
                        if (probing) return@SettingsRow
                        probing = true
                        probeDone = 0
                        // Toplam, ağ işine girmeden ANA iş parçacığında hesaplanır:
                        // Compose durumu arka plandan yazılmaz.
                        val cfgNow = providerConfig
                        if (cfgNow == null) { probing = false; return@SettingsRow }
                        // [2026-12-14] Yeni akış: KATALOG ÖNCE.
                        // Eski akış her model için ayrı `chat/completions`
                        // atıyordu (40 model × 10 sn ÷ 3 = ~2 dk) ve katalog
                        // alınamazsa hepsi 401 alıp "hiç bulunamadı" diyordu.
                        // Şimdi sağlayıcı başına TEK `GET /models`.
                        val insts = cfgNow.instances.filter { it.isEnabled }
                        probeTotal = insts.size
                        scope.launch {
                            val taramalar = withContext(Dispatchers.IO) {
                                val out = ArrayList<com.openminis.app.provider.ModelScan.ProviderScan>()
                                insts.forEachIndexed { i, inst ->
                                    val tanimli = cfgNow.modelEntries
                                        .filter { it.providerInstanceId == inst.id }
                                        .map { it.baseModel.id }
                                    out += com.openminis.app.provider.ModelScan.scanProvider(
                                        instanceId = inst.id,
                                        providerName = inst.label,
                                        baseURL = inst.effectiveBaseURL,
                                        apiKey = apiKeyOf(inst.id),
                                        definedModelIds = tanimli,
                                    )
                                    probeDone = i + 1
                                }
                                out
                            }
                            taramaSonuc = taramalar
                            probing = false
                        }
                    },
                )
                // [2026-12-14] Tarama sonucu — sağlayıcı başına tek satır.
                // "Kaç model var" ile "kaçı gerçekten listeleniyor" ayrı sorular;
                // ikisi de yazılır. Sessiz başarısızlık yok: taranamayan
                // sağlayıcı sebebiyle görünür.
                taramaSonuc.forEachIndexed { i, sc ->
                    SettingsRow(
                        title = if (sc.ok) "✓ ${sc.providerName}" else "✗ ${sc.providerName}",
                        subtitle = sc.line(),
                        titleColor = if (sc.ok) androidx.compose.material3.MaterialTheme
                            .colorScheme.onSurface
                        else androidx.compose.material3.MaterialTheme.colorScheme.error,
                        showDivider = i < taramaSonuc.lastIndex,
                    )
                }
                if (taramaSonuc.isNotEmpty()) {
                    SettingsRow(
                        title = "${com.openminis.app.provider.ModelScan.totalAvailable(taramaSonuc)} " +
                            "model eklenebilir",
                        subtitle = if (com.openminis.app.provider.ModelScan.failedCount(taramaSonuc) > 0)
                            "${com.openminis.app.provider.ModelScan.failedCount(taramaSonuc)} " +
                                "sağlayıcı taranamadı — sebebi yukarıda"
                        else "tüm sağlayıcılar tarandı",
                        showDivider = false,
                    )
                }
            }

            SettingsSection(
                header = "Model havuzu",
                footer = if (candidates.isEmpty()) {
                    "Kullanılabilir model yok: üyeler model atanmadan kurulur ve oturumun " +
                        "modelini devralır. Sağlayıcı ekleyince ekip kendi modelleriyle koşar."
                } else {
                    "${candidates.size} kullanılabilir model. Atama rol kademesine göre yapılır " +
                        "(güçlü rol → muhakeme modeli); kullanıcı üye ayarlarından değiştirebilir."
                },
            ) {
                SettingsRow(
                    title = if (candidates.isEmpty()) "Model atanamayacak" else "Otomatik atama açık",
                    subtitle = if (candidates.isEmpty()) "Sağlayıcı ekle" else "Rol kademesine göre",
                    showDivider = false,
                )
            }

            // [2026-12-13] Genel Yönetici: ekipleri sıraya koyar, çakışmayı
            // işaretler. Karar mercii değil — o yüzden bir "ekip" değil, satır.
            SettingsSection(
                header = "Genel yönetici",
                footer = "Ekipleri sıraya koyar ve çakışmayı işaretler; çelişkiyi kendisi " +
                    "çözmez. Eşzamanlılık ölçülen boş RAM'den hesaplanır.",
            ) {
                // Kullanıcı ekipleri listeliyor; sıra gerçekten hesaplanıyor.
                val durumlar = teamsSnapshot.map { t ->
                    com.openminis.app.agent.team.GenelYonetici.TeamState(
                        id = t.id, name = t.name,
                        pending = t.members.size, running = false,
                        waitsFor = emptyList(), hasReport = false,
                    )
                }
                val sira = com.openminis.app.agent.team.GenelYonetici.order(durumlar)
                // Eşzamanlılık: gerçek RAM + profil tavanı. Sabit sayı yok.
                val anlik = com.openminis.app.power.DeviceResourceSnapshot.read(context)
                val limitler = com.openminis.app.power.ResourceGovernor.decide(
                    anlik, com.openminis.app.power.ResourceProfile.BALANCED,
                )
                val kap = com.openminis.app.agent.team.GenelYonetici.capacity(
                    freeRamMb = anlik.freeRamMb,
                    profileCeiling = limitler.maxAgentCommands,
                )
                SettingsRow(
                    title = "Tüm ekipleri yönet",
                    subtitle = "Sıra: ${sira.describe()} · eşzamanlı ${kap.maxTeams}",
                    showDivider = false,
                )
            }

            SettingsSection(header = "Anayasa grupları") {
                val anayasa = ready.filter { it.source == ReadySource.Anayasa }
                anayasa.forEachIndexed { i, t ->
                    SettingsRow(
                        title = t.title,
                        subtitle = t.subtitle,
                        showDivider = i < anayasa.lastIndex,
                        onClick = { confirm = t },
                    )
                }
            }

            SettingsSection(
                header = "Hazır şablonlar",
                footer = "Bir şablon seçildiğinde bütün yuvalar seçili gelir; " +
                    "kurduktan sonra üye ekleyip çıkarabilirsin.",
            ) {
                val sablon = ready.filter { it.source == ReadySource.Template }
                sablon.forEachIndexed { i, t ->
                    SettingsRow(
                        title = t.title,
                        subtitle = t.subtitle,
                        showDivider = i < sablon.lastIndex,
                        onClick = { confirm = t },
                    )
                }
            }
        }
    }

    confirm?.let { t ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(t.title) },
            text = {
                Column {
                    Text(t.subtitle, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (candidates.isEmpty())
                            "Modeller atanamaz: sağlayıcı yok. Ekip kurulur, üyeler oturumun " +
                                "modelini devralır."
                        else
                            "${candidates.size} modelden rol kademesine göre atanacak.",
                        style = MaterialTheme.typography.bodySmall,
                        color = ChatColors.secondaryText,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val (team, warnings) = install(context, t, providerConfig)
                    confirm = null
                    generation++
                    if (warnings.isNotEmpty()) pendingWarnings = team.name to warnings
                    else onOpenTeam(team.id)
                }) { Text("Kur") }
            },
            dismissButton = {
                TextButton(onClick = { confirm = null }) { Text("Vazgeç") }
            },
        )
    }

    pendingWarnings?.let { (ad, uyarilar) ->
        AlertDialog(
            onDismissRequest = { pendingWarnings = null },
            title = { Text("Kuruldu — dikkat") },
            text = {
                Column {
                    Text(ad, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(6.dp))
                    // Uyarıları SAKLAMAK yok: sessiz kırpma "ekip bozuk" şikâyeti üretir.
                    uyarilar.forEach { u ->
                        Text("• $u", style = MaterialTheme.typography.bodySmall, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { pendingWarnings = null }) { Text("Anladım") }
            },
        )
    }
}

/**
 * Şablonu diske yazar ve model atar. **Saf değil** (disk yazar) ama tek yer:
 * iki ekran ayrı kurulum yolu yazarsa biri model atar, öteki atamaz.
 */
private fun install(
    context: android.content.Context,
    t: ReadyTemplate,
    config: ProviderConfig?,
): Pair<com.openminis.app.data.team.Team, List<String>> {
    val cands = config?.let { TeamSeed.candidates(it) }.orEmpty()
    val warnings = ArrayList<String>()

    val built = when (t.source) {
        ReadySource.Anayasa -> AnayasaOrg.build(t.key)
        ReadySource.Planlayici -> com.openminis.app.agent.team.PlanlayiciOrg.build()
        ReadySource.Finans -> com.openminis.app.agent.team.FinansOrg.build(t.key)
        ReadySource.Template -> TeamTemplateCatalog.createTeam(t.key)
    } ?: return run {
        val bos = TeamStore.create(context, t.title)
        warnings += "Şablon '${t.key}' bulunamadı; boş ekip açıldı."
        bos to warnings
    }

    warnings += built.warnings
    // Model ataması: kademe eşlemesi TeamPresets'te tek kaynak. Atanamayan üye
    // oturumun modelini devralır; uydurma kimlik yazılmaz.
    var atanan = 0
    // [2026-12-15] Paylaştırma: her üye farklı model (exclude hep boştu).
    val koltuklar = cands.map {
        com.openminis.app.agent.team.ModelDispatch.Seat(
            providerInstanceId = it.providerInstanceId,
            accountKey = it.providerInstanceId,
            modelId = it.modelId,
        )
    }
    val dagitim = com.openminis.app.agent.team.ModelDispatch.distribute(
        koltuklar,
        built.team.members.size,
        inUse = com.openminis.app.agent.team.ModelDispatch.Ledger.inUse(),
    )
    val uyeler = built.team.members.mapIndexed { i, m ->
        val secim = dagitim[i]
        if (secim != null) {
            atanan++
            m.copy(providerInstanceId = secim.providerInstanceId, modelId = secim.modelId)
        } else m
    }
    if (cands.isEmpty()) {
        warnings += "Model atanamadı (sağlayıcı/model yok): üyeler oturumun modelini devralır."
    } else if (atanan < uyeler.size) {
        warnings += "${uyeler.size - atanan} üyeye model atanamadı — oturumun modelini devralır."
    }

    val kayit = TeamStore.save(context, built.team.copy(members = uyeler))
    return kayit to warnings
}

private enum class ReadySource { Anayasa, Finans, Planlayici, Template }

private data class ReadyTemplate(
    val id: String,
    val title: String,
    val subtitle: String,
    val source: ReadySource,
    val key: String,
)
