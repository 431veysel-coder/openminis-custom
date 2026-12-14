package com.openminis.app.ui.team

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Modifier
import androidx.compose.material3.Slider
import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.common.rememberIo
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.openminis.app.agent.team.RunningTeams
import com.openminis.app.agent.team.TeamOrder
import com.openminis.app.data.team.TeamStore
import com.openminis.app.power.DeviceResourceSnapshot
import com.openminis.app.power.ResourceGovernor
import com.openminis.app.power.ResourceProfile
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-13] **Çalışan ekipler — canlı yük ve sıra.**
 *
 * Kullanıcının isteği: *"hangi ekip çalışıyorsa o ekibin ne kadarlık RAM/CPU
 * kullandığı görünebilmeli; sıradaki ekipler de görünebilmeli; toplam kaç üye
 * çalışıyor görebilmek; istediğimiz zaman ekibi devreye sokabilmek,
 * durdurabilmek, sıraya alabilmek."*
 *
 * ## Dürüstlük kuralı (bu ekranın asıl işi)
 *
 * Android ekip düzeyinde bellek vermez. Ekran **cihaz** belleğini gerçek
 * gösterir, ekip başına değeri **"(tahmin)"** etiketiyle verir. Ölçülmeyen bir
 * sayıyı ölçüm gibi göstermek yasak — bu yüzden etiket kaldırılamaz.
 *
 * Niyet değişiklikleri (`TeamOrder.start/stop/queue`) burada yalnız **görünür**;
 * kalıcı saklama uygulama katmanının işi. Ekran kendi kendine ekip başlatmaz.
 */
@Composable
fun RunningTeamsScreen(
    onBack: () -> Unit,
    onOpenTeam: (String) -> Unit = {},
) {
    val context = LocalContext.current
    // [2026-12-14] Disk okuması arka planda — composition içi okuma ANR üretir.
    val ekiplerYuk = rememberIo { runCatching { TeamStore.list(context) }.getOrDefault(emptyList()) }
    val ekipler = ekiplerYuk.valueOrNull().orEmpty()

    // Niyetler bu oturumda tutulur; disk'e yazmak ayrı bir sorumluluk.
    var niyetler by remember { mutableStateOf<Map<String, TeamOrder.Intent>>(emptyMap()) }

    // [2026-12-14] Eşzamanlılık ayarı — kullanıcı artırıp azaltabilsin.
    // Kayıtlı ayar yoksa yürürlükteki varsayılan gösterilir.
    var tavan by remember {
        mutableStateOf(com.openminis.app.service.SessionConcurrencyManager.maxConcurrent)
    }
    var etki by remember { mutableStateOf<String?>(null) }
    val bekleyen = com.openminis.app.service.SessionConcurrencyManager.suspendedSessions
        .collectAsState().value.size

    val slotlar = ekipler.map { t ->
        TeamOrder.Slot(
            teamId = t.id,
            name = t.name,
            intent = niyetler[t.id] ?: TeamOrder.Intent.IDLE,
            pending = t.members.size,
        )
    }
    val anlikYuk = rememberIo { DeviceResourceSnapshot.read(context) }
    val anlik = anlikYuk.valueOrNull()
    // [2026-12-14] `anlik` artık nullable (okuma arka planda). Ölçüm yoksa
    // karar da yok: `remember` bloğu nullable sonucu taşır.
    val limitler = remember(anlik) {
        anlik?.let { ResourceGovernor.decide(it, ResourceProfile.BALANCED) }
    }
    // Üye başına çalışan sayısı: kayıtlı kadro kadar (gerçek alt ajan sayısı
    // registry'den gelmeli; burada ekip "çalışıyor" ise kadrosu kadar sayılır).
    val calisanUye = slotlar.filter { it.intent == TeamOrder.Intent.RUNNING }
        .associate { it.teamId to ekipler.first { t -> t.id == it.teamId }.members.size }
    val kadro = ekipler.associate { it.id to it.members.size }

    // [2026-12-14] Ölçüm gelmeden rapor üretilmez: `report` cihaz ölçümü
    // ister. Uydurma sıfırla rapor basmak yerine "ölçülüyor" deriz.
    val rapor = if (anlik != null && limitler != null) {
        RunningTeams.report(
            device = anlik,
            limits = limitler,
            teams = slotlar,
            runningMembers = calisanUye,
            membersTotal = kadro,
        )
    } else null

    SettingsScaffold(title = "Çalışan ekipler", onBack = onBack) {
        // ── Eşzamanlılık ayarı ─────────────────────────────────────────
        //
        // Kullanıcı: *"sayıları arttırabileceğimiz, arttırdığımız zaman
        // direkt faaliyete geçebilecek, düşürdüğümüz zaman direkt düşebilecek."*
        //
        // Sıra: önce yürürlüğe, sonra diske. Kaydedip uygulamamak
        // "kaydettim ama değişmedi" derdi.
        SettingsSection(
            header = "Eşzamanlılık",
            footer = "Artırınca bekleyen turlar HEMEN başlar. Azaltınca çalışanlar " +
                "kesilmez (yarım iş bırakmamak için) — yalnız yeni tur kabul edilmez. " +
                "Bir yuva uygulamanın kendisi için ayrılır: dalga tavanı = yuva − 1.",
        ) {
            androidx.compose.material3.Slider(
                value = tavan.toFloat(),
                onValueChange = { tavan = it.toInt() },
                onValueChangeFinished = {
                    val onceki = com.openminis.app.service.SessionConcurrencyManager.maxConcurrent
                    val yeni = com.openminis.app.service.ConcurrencyPrefs.set(context, tavan)
                    tavan = yeni
                    etki = com.openminis.app.service.ConcurrencyPrefs.effect(onceki, yeni, bekleyen)
                },
                valueRange = 1f..com.openminis.app.service.ConcurrencyPrefs.CEILING.toFloat(),
                steps = com.openminis.app.service.ConcurrencyPrefs.CEILING - 2,
                modifier = Modifier.fillMaxWidth(),
            )
            SettingsRow(
                title = "Eşzamanlı tur: $tavan",
                subtitle = etki ?: ("dalga tavanı ${tavan - 1} · " +
                    "sırada $bekleyen tur · varsayılan 6"),
                showDivider = true,
            )
            SettingsRow(
                title = "Varsayılana dön",
                subtitle = "tavan 6 · kayıt silinir",
                showDivider = false,
                onClick = {
                    val onceki = com.openminis.app.service.SessionConcurrencyManager.maxConcurrent
                    val yeni = com.openminis.app.service.ConcurrencyPrefs.reset(context)
                    tavan = yeni
                    etki = com.openminis.app.service.ConcurrencyPrefs.effect(onceki, yeni, bekleyen)
                },
            )
        }

        SettingsSection(
            header = "Cihaz",
            footer = "Boş RAM ve eşzamanlı limit gerçek ölçümden gelir. " +
                "Ekip başına bellek değeri Android'de süreç düzeyinde ölçüldüğü için " +
                "TAHMİNDİR ve öyle etiketlenir.",
        ) {
            SettingsRow(
                title = rapor?.headline() ?: "Cihaz ölçümü yükleniyor…",
                subtitle = rapor?.let {
                    "${it.ramLabel()} · limit ${it.capacity.maxTeams} ekip " +
                        "(${it.capacity.reason})"
                } ?: "RAM ve pil arka planda okunuyor; gelmeden sayı yazılmaz",
                showDivider = false,
            )
        }

        // [2026-12-14] Lider incelemesi özeti — bu turda karar verilmediyse
        // "inceleme yok" der; sahte kabul satırı basmaz.
        SettingsSection(
            header = "Lider incelemesi",
            footer = "Biten iş liderin önüne düşer; gerekçesiz 'tekrar yap' imkânsız " +
                "(üyeyi aynı sonuca götürür). Tur tavanı ${com.openminis.app.agent.team.TeamRework.MAX_REWORK_ROUNDS}.",
        ) {
            SettingsRow(
                title = "Bu turda inceleme yok",
                subtitle = "iş bitince lidere düşer",
                showDivider = false,
            )
        }

        SettingsSection(header = "Ekipler", footer = TeamOrder.summary(slotlar)) {
            val sirali = RunningTeams.sorted(rapor?.teams.orEmpty())
            if (sirali.isEmpty()) {
                SettingsRow(
                    title = "Ekip yok",
                    subtitle = "Önce bir ekip kur",
                    showDivider = false,
                )
            } else {
                sirali.forEachIndexed { i, l ->
                    Column {
                        SettingsRow(
                            title = l.line(),
                            subtitle = when (l.intent) {
                                TeamOrder.Intent.RUNNING -> "dokun: durdur"
                                TeamOrder.Intent.STOPPED -> "dokun: kaldığı yerden sürdür"
                                TeamOrder.Intent.QUEUED -> "dokun: sıradan çıkar"
                                else -> "dokun: sıraya al"
                            },
                            showDivider = i < sirali.lastIndex,
                            onClick = {
                                val mevcut = niyetler[l.teamId] ?: TeamOrder.Intent.IDLE
                                val yeni = when (mevcut) {
                                    TeamOrder.Intent.RUNNING -> TeamOrder.Intent.STOPPED
                                    TeamOrder.Intent.STOPPED -> TeamOrder.Intent.RUNNING
                                    TeamOrder.Intent.QUEUED -> TeamOrder.Intent.IDLE
                                    else -> TeamOrder.Intent.QUEUED
                                }
                                niyetler = niyetler + (l.teamId to yeni)
                            },
                        )
                    }
                }
            }
        }

        if (rapor?.teams?.any { it.intent == TeamOrder.Intent.QUEUED } == true) {
            val kabul = TeamOrder.admit(slotlar, rapor?.capacity?.maxTeams ?: 1)
            SettingsSection(
                header = "Sıra",
                footer = if (kabul.isEmpty()) {
                    "Limit dolu — sıradakiler bir ekip bitince başlar."
                } else {
                    "${kabul.size} ekip başlayabilir (limit ${rapor?.capacity?.maxTeams ?: "ölçülmedi"})"
                },
            ) {
                SettingsRow(
                    title = if (kabul.isEmpty()) "Yer yok" else "Başlatılabilir: ${kabul.size}",
                    subtitle = kabul.joinToString { id -> ekipler.firstOrNull { it.id == id }?.name ?: id },
                    showDivider = false,
                )
            }
        }
    }
}
