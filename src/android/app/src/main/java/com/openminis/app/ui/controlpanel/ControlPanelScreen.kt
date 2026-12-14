package com.openminis.app.ui.controlpanel

import com.openminis.app.ui.common.statusLine
import com.openminis.app.ui.common.valueOrNull
import com.openminis.app.ui.common.rememberIo
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openminis.app.power.DeviceResourceSnapshot
import com.openminis.app.power.ResourceGovernor
import com.openminis.app.power.ResourceProfile
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-14] **Minix Control Panel — ilk sürüm.**
 *
 * Tasarım belgesinin öncelik sırası: panel çekirdeği → modül kayıt sistemi →
 * sabit sistem göstergeleri. Bu ekran üçünü de karşılar; modüllere **bağımlı
 * değildir** (belgenin ana ilkesi: panel bağımsız bir katman).
 *
 * ## Sabit alan (belge 3.2)
 *
 * CPU · RAM · depolama · pil panel açık olduğu sürece görünür. Burada RAM ve
 * pil **gerçek** ölçümden (`DeviceResourceSnapshot`) gelir. **CPU yüzdesi
 * Android'de doğrudan okunamaz** — `/proc/stat` farkı gerekir ve sürekli
 * okuma belgenin "yüksek frekanslı ölçüm yapılma" yasağına takılır. Bu yüzden
 * CPU satırı **"ölçülmedi"** yazar; uydurma yüzde basmıyoruz.
 *
 * ## Dinamik alan (belge 3.3)
 *
 * Seçili modülün özeti. Modüller `PanelModules.Registry`'den gelir; bu ekran
 * hangi modülün olduğunu **bilmez**, yalnız çizer.
 *
 * ## Sekmeli işlem merkezi (belge 5)
 *
 * İlk sürümde **İşlemler** sekmesi gerçek verilerle: son biten işler
 * (`JobCloseObserver` kayıtları). Görevler/Bildirimler/Onaylar/Geçmiş sekmeleri
 * yerlerini alır ama **veri yoksa "ölçülmedi"** der.
 */
@Composable
fun ControlPanelScreen(
    onBack: () -> Unit,
    onOpenRoute: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var sekme by remember { mutableIntStateOf(0) }
    var seciliModul by remember { mutableIntStateOf(0) }

    // [2026-12-14] Disk/batarya okuması ARKA PLANDA. Composition içinde
    // okumak ANR üretiyordu ("bölüm açılınca uygulama kapanıyor") — logcat'te
    // FATAL yoktu, çünkü çökme değil donmaydı.
    val anlikYuk = rememberIo { DeviceResourceSnapshot.read(context) }
    val anlik = anlikYuk.valueOrNull()
    val limitler = anlik?.let { ResourceGovernor.decide(it, ResourceProfile.BALANCED) }

    // Modüller: seed + uygulama içinde gerçek durumlar.
    val moduller = remember {
        PanelModules.seedRoutes().forEach { PanelModules.Registry.register(it) }
        PanelModules.Registry.all()
    }
    val islerYuk = rememberIo { com.openminis.app.agent.JobCloseObserver.read(context) }
    val isler = islerYuk.valueOrNull().orEmpty()
    val bitenBugun = remember(isler) {
        val birGunOnce = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        isler.count { it.atMs >= birGunOnce }
    }
    val karneler = remember(isler) { com.openminis.app.agent.team.MemberScore.byMember(isler) }

    SettingsScaffold(title = "Kontrol paneli", onBack = onBack) {
        // ── Sabit alan: sistem göstergeleri ────────────────────────────────
        SettingsSection(
            header = "Sistem",
            footer = "RAM ve pil gerçek ölçümden. CPU yüzdesi Android'de sürekli " +
                "okuma gerektirir ve belgenin ölçüm sıklığı yasağına takılır — " +
                "o yüzden 'ölçülmedi' yazıyor, uydurma yüzde basmıyoruz.",
        ) {
            val durumSatiri = anlikYuk.statusLine()
            SettingsRow(
                title = when {
                    durumSatiri != null -> "Sistem — $durumSatiri"
                    anlik == null || anlik.freeRamMb < 0 -> "RAM ölçülmedi"
                    else -> "Boş RAM ${anlik.freeRamMb} MB"
                },
                subtitle = if (anlik == null) "ölçüm arka planda" else
                    "pil %${anlik.batteryPercent.coerceAtLeast(0)}" +
                        (if (anlik.charging) " · şarjda" else "") +
                        " · eşzamanlı limit ${limitler?.maxAgentCommands ?: "—"}",
                showDivider = true,
            )
            // [2026-12-14] Bağlam göstergesi — her yüzeyde tek hesap.
            // Son işlerin bağlamı burada özetlenir; ölçüm yoksa "ölçülmedi".
            SettingsRow(
                title = "Bağlam",
                subtitle = com.openminis.app.agent.ContextGauge.line(null) +
                    " · " + com.openminis.app.agent.ContextGauge.Reading(0, 0).advice(),
                showDivider = true,
            )
            SettingsRow(
                title = "CPU",
                subtitle = "ölçülmedi — sürekli okuma gerekir",
                showDivider = false,
            )
        }

        // ── Modüller ───────────────────────────────────────────────────────
        SettingsSection(
            header = "Modüller (${moduller.size})",
            footer = "Sıra belgeden. 'ölçülmedi' yazan modül henüz veri bağlamıyor; " +
                "sahte sayı basmıyoruz.",
        ) {
            moduller.forEachIndexed { i, m ->
                SettingsRow(
                    title = "${m.id.emoji} ${m.id.title}",
                    subtitle = if (m.availability == PanelModules.Availability.READY) {
                        m.summary
                    } else {
                        "${m.availability.label} · ${m.summary}"
                    },
                    showDivider = i < moduller.lastIndex,
                    onClick = if (m.route != null) {
                        { onOpenRoute(m.route) }
                    } else {
                        { seciliModul = i }
                    },
                )
            }
        }

        // ── Sekmeli işlem merkezi ──────────────────────────────────────────
        SettingsSection(
            header = "İşlem merkezi",
            footer = "İlk sürümde İşlemler sekmesi gerçek verilerle dolu; diğer " +
                "sekmeler yerini aldı ama veri bağlanmadı.",
        ) {
            listOf("İşlemler", "Görevler", "Bildirimler", "Onaylar", "Geçmiş")
                .forEachIndexed { i, ad ->
                    SettingsRow(
                        title = ad,
                        subtitle = if (i == sekme) "seçili" else null,
                        showDivider = i < 4,
                        onClick = { sekme = i },
                    )
                }
        }

        when (sekme) {
            0 -> SettingsSection(
                header = "Son işlemler",
                footer = if (bitenBugun == 0) "son 24 saatte biten iş yok" else
                    "son 24 saatte $bitenBugun iş kapandı",
            ) {
                if (karneler.isEmpty()) {
                    SettingsRow(
                        title = "Henüz ölçülmüş işlem yok",
                        subtitle = "İşler bitince buraya düşer (karne + bitiş tetiklemesi)",
                        showDivider = false,
                    )
                } else {
                    karneler.take(5).forEachIndexed { i, t ->
                        SettingsRow(
                            title = com.openminis.app.agent.team.MemberScore.summary(t),
                            subtitle = "son işlemlerden",
                            showDivider = i < minOf(karneler.size, 5) - 1,
                        )
                    }
                }
            }
            else -> SettingsSection(
                header = listOf("Görevler", "Bildirimler", "Onaylar", "Geçmiş")[sekme - 1],
                footer = "Bu sekme henüz veri bağlamıyor — 'ölçülmedi' demek, boş " +
                    "göstermekten dürüst.",
            ) {
                SettingsRow(
                    title = "Veri bağlanmadı",
                    subtitle = "Bir sonraki aşamada gerçek kaynakla bağlanacak",
                    showDivider = false,
                )
            }
        }

        // ── Seçili modül özeti (dinamik alan) ──────────────────────────────
        moduller.getOrNull(seciliModul)?.let { m ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(
                    text = "${m.id.title} — ${m.availability.label}",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                Text(
                    text = m.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
    }
}
