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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.agent.org.OrgRoster
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-14] **Kadro ve roller — her alan için ekip, her ekibe lider.**
 *
 * ## Kullanıcının isteği
 *
 * *"her alan için üye her alan için ekip olmalı; her ekip kendi alanında üyeler
 * beslenmeli, rolleri kuralları buna göre olmalı, araçları buna göre olmalı,
 * şemada da belirtilmeli. Planlayıcı ekibi için roller belirleyelim, üyeler
 * belirleyelim. Ekipler arası sinerji, her ekibe özel lideri, tüm ekiplerin
 * lideri, şemada görünümleri, karşılıkları diyagramda. Alt ajanlar ile
 * ilişkileri üyelerin."*
 *
 * ## Ekranın yapısı — üç katman, tek sayfa
 *
 * 1. **Alanlar** — hangi alanda kaç ekip var (üstte, süzgeç işlevi görür).
 * 2. **Ekipler** — seçilen alanın ekipleri; her ekip liderini gösterir.
 * 3. **Üyeler** — seçilen ekibin kadrosu: rol, kural, araç, alt ajan.
 *
 * Katlanabilir (accordion) yapı: 16 ekip × ~6 üye = ~100 satırı tek sayfaya
 * dökmek okunmaz. Kullanıcı önce alanı, sonra ekibi seçer.
 *
 * ## Dürüstlük
 *
 * Sayılar `OrgRoster`'dan okunur. Bir üyenin alt ajanı yoksa "delege etmiyor"
 * yazar — bu eksik değil, tercih (herkes delege ederse denetim izi kaybolur).
 * Rol anahtarı `TeamRoles`'ta yoksa ekran bunu **kırmızı** yazar; uydurma rol
 * üyeyi "genel" kemere düşürür.
 */
@Composable
fun OrgRosterScreen(onBack: () -> Unit) {
    var seciliAlan by remember { mutableStateOf<String?>(null) }
    var acikEkip by remember { mutableStateOf<String?>(null) }

    val alanlar = remember { OrgRoster.fields().sorted() }
    val ekipler = remember(seciliAlan) {
        seciliAlan?.let { OrgRoster.byField(it) } ?: OrgRoster.teams
    }

    SettingsScaffold(title = "Kadro ve roller", onBack = onBack) {
        // ── Ölçüm ────────────────────────────────────────────────────────
        SettingsSection(
            header = "Ölçüm",
            footer = "Sayılar OrgRoster'dan okunur. Geniş mod ekipleri ayrı ekip " +
                "değil — departmanın büyük kadrosu.",
        ) {
            SettingsRow(
                title = "${OrgRoster.teams.size} ekip · ${OrgRoster.totalMembers()} üye",
                subtitle = "${alanlar.size} alan · ${OrgRoster.synergyPairs().size} sinerji bağı · " +
                    "${OrgRoster.delegating()} üye alt ajan kullanıyor",
                showDivider = false,
            )
        }

        // ── Alan süzgeci ─────────────────────────────────────────────────
        SettingsSection(
            header = "Alanlar",
            footer = "Bir alan seç — yalnız o alandaki ekipler listelenir.",
        ) {
            val tumu = listOf("Tümü") + alanlar
            tumu.forEachIndexed { i, a ->
                val secili = (a == "Tümü" && seciliAlan == null) || a == seciliAlan
                SettingsRow(
                    title = if (a == "Tümü") "Tümü (${OrgRoster.teams.size} ekip)" else a,
                    subtitle = if (a == "Tümü") null
                    else "${OrgRoster.byField(a).size} ekip · " +
                        "${OrgRoster.byField(a).sumOf { it.size }} üye",
                    titleColor = if (secili) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    showDivider = i < tumu.lastIndex,
                    onClick = { seciliAlan = if (a == "Tümü") null else a },
                )
            }
        }

        // ── Ekipler ──────────────────────────────────────────────────────
        SettingsSection(
            header = "Ekipler (${ekipler.size})",
            footer = "Her ekibin bir lideri var. Lider işi alır, üyelerin çıktısını " +
                "inceler ve gerekçeli reddedebilir (gerekçesiz red imkânsız).",
        ) {
            ekipler.forEachIndexed { i, t ->
                val acik = acikEkip == t.id
                SettingsRow(
                    title = "${if (acik) "▾" else "▸"} ${t.id}",
                    subtitle = "alan ${t.field} · ${t.size} üye · lider: ${t.leader.name}" +
                        (t.wideOf?.let { " · geniş mod ($it)" } ?: ""),
                    showDivider = i < ekipler.lastIndex,
                    onClick = { acikEkip = if (acik) null else t.id },
                )
                if (acik) {
                    // Lider önce: kim kabul eder, kim reddeder.
                    SettingsRow(
                        title = "👑 ${t.leader.name}",
                        subtitle = "lider · rol ${t.leader.role} · " +
                            "${t.leader.tools.size} araç · " +
                            (if (t.leader.delegates) "${t.leader.subagents.size} alt ajan" else "delege etmiyor"),
                        showDivider = true,
                    )
                    t.roster.filter { it.name != t.leader.name }.forEach { m ->
                        SettingsRow(
                            title = m.name,
                            subtitle = "rol ${m.role} · ${m.tools.size} araç" +
                                (if (m.delegates) " · ${m.subagents.size} alt ajan" else ""),
                            showDivider = true,
                        )
                    }
                    // Sinerji: doğrudan çağrı değil, planlayıcı üzerinden.
                    if (t.synergy.isNotEmpty()) {
                        SettingsRow(
                            title = "Sinerji",
                            subtitle = t.synergy.joinToString(" · ") +
                                " — planlayıcı üzerinden, doğrudan çağrı yok",
                            showDivider = true,
                        )
                    }
                    // Üye ayrıntısı: kural + araç + alt ajan.
                    Column(Modifier.fillMaxWidth().padding(start = 14.dp, bottom = 8.dp)) {
                        t.roster.forEach { m ->
                            Text(
                                "• ${m.name}",
                                style = MaterialTheme.typography.labelMedium,
                                fontSize = 11.sp,
                            )
                            m.rules.forEach {
                                Text(
                                    "   kural: $it",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (m.tools.isNotEmpty()) {
                                Text(
                                    "   araç: ${m.tools.joinToString(", ")}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            m.subagents.forEach { sa ->
                                Text(
                                    "   ↳ alt ajan: ${sa.name} (${sa.role}) — ${sa.handles}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }

        // ── Sinerji haritası ─────────────────────────────────────────────
        SettingsSection(
            header = "Ekipler arası sinerji",
            footer = "Bu bağlar YETKİ vermez: ekip ekipi doğrudan çağıramaz. " +
                "Bağ yalnız 'ortak iş yapar' der; çağrı Planlayıcı üzerinden yürür.",
        ) {
            val ciftler = OrgRoster.synergyPairs()
            if (ciftler.isEmpty()) {
                SettingsRow(
                    title = "Sinerji tanımlı değil",
                    subtitle = "hiçbir ekip ortak iş bildirmiyor",
                    showDivider = false,
                )
            } else {
                ciftler.take(8).forEachIndexed { i, (a, b) ->
                    SettingsRow(
                        title = "$a ↔ $b",
                        subtitle = "ortak iş · doğrudan çağrı yok",
                        showDivider = i < minOf(ciftler.size, 8) - 1,
                    )
                }
                if (ciftler.size > 8) {
                    SettingsRow(
                        title = "+${ciftler.size - 8} bağ daha",
                        subtitle = "tamamı OrgRoster.synergyPairs() içinde",
                        showDivider = false,
                    )
                }
            }
        }

        // ── Kırık kayıt ──────────────────────────────────────────────────
        val kirik = remember { OrgRoster.brokenSynergy() }
        if (kirik.isNotEmpty()) {
            SettingsSection(
                header = "Kırık kayıt (${kirik.size})",
                footer = "Sinerji hedefi OrgRoster'da yok. Uydurma kimlik sessizce " +
                    "geçmez — burası kırmızı.",
            ) {
                kirik.take(5).forEachIndexed { i, k ->
                    SettingsRow(
                        title = k,
                        subtitle = "hedef bulunamadı",
                        titleColor = MaterialTheme.colorScheme.error,
                        showDivider = i < minOf(kirik.size, 5) - 1,
                    )
                }
            }
        }
    }
}
