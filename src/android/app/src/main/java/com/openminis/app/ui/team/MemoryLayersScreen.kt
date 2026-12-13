package com.openminis.app.ui.team

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.openminis.app.data.memory.MemoryLayers
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-13] **Bellek katmanları — profil · grup · proje · oturum.**
 *
 * Kullanıcının isteği: *"A grubu tek bir hafıza, B grubu ayrı dosyalar; yeni grup
 * ve grup içindeki sohbet sıfır hafızayla açılabilmeli. Aynı şey proje için de
 * geçerli."*
 *
 * ## Bu ekran ne yapar (ve ne yapmaz)
 *
 * **Yapar:** hangi katmanın var olduğunu, okuma zincirini ve yazma hedefini
 * gösterir; bellek katmanı başına jeton kotasını yazar; bellek kapalıysa bunu
 * açıkça söyler.
 *
 * **Yapmaz:** yeni profil/grup oluşturmaz — o, oturum ve klasör depolarının işi
 * (`ChatRepository.createFolder`). Burada ikinci bir oluşturma yolu açmak,
 * aynı olgunun iki tanımı olurdu.
 *
 * ## Dürüstlük
 *
 * Katman yoksa "yok" der, sahte satır basmaz. Kota toplamı bütçeyi aşarsa
 * kesilen katman **adıyla** yazılır (`MemoryLayers.describe` semantiği).
 */
@Composable
fun MemoryLayersScreen(
    onBack: () -> Unit,
    /** Üst katman kimlikleri — çağıran oturumdan besler; yoksa katman yok. */
    profileId: String? = null,
    groupId: String? = null,
    projectId: String? = null,
    sessionId: String? = null,
    memoryEnabled: Boolean = true,
) {
    var toplamJeton by remember { mutableStateOf(8_000) }

    val kapsam = MemoryLayers.Scope(
        profileId = profileId,
        groupId = groupId,
        projectId = projectId,
        sessionId = sessionId,
        memoryEnabled = memoryEnabled,
    )
    val plan = MemoryLayers.plan(kapsam, toplamJeton)

    SettingsScaffold(title = "Bellek katmanları", onBack = onBack) {
        SettingsSection(
            header = "Zincir",
            footer = "Okuma yukarı, yazma aşağı: bir oturum atalarının belleğini " +
                "okur, yalnız kendi katmanına yazar. Aksi hâlde geçici bir not " +
                "bütün profilin kalıcı belleğine sızar.",
        ) {
            SettingsRow(
                title = MemoryLayers.describe(kapsam),
                subtitle = if (!memoryEnabled) {
                    "Bu sohbette bellek kapalı — hiçbir katman okunmaz/yazılmaz"
                } else {
                    "yazma hedefi: ${kapsam.writeLayer?.label ?: "yok"}"
                },
                showDivider = false,
            )
        }

        SettingsSection(
            header = "Katmanlar",
            footer = "Katman yoksa satır çizilmez — sahte satır basmıyoruz.",
        ) {
            val mevcut = kapsam.present
            if (mevcut.isEmpty()) {
                SettingsRow(
                    title = "Bellek katmanı yok",
                    subtitle = if (!memoryEnabled) "bellek kapalı" else "bu sohbet hiçbir profile/gruba bağlı değil",
                    showDivider = false,
                )
            } else {
                mevcut.forEachIndexed { i, l ->
                    val kimlik = kapsam.idOf(l) ?: ""
                    val kota = plan.budgetOf(l)
                    SettingsRow(
                        title = "${l.label} · $kimlik",
                        subtitle = "okuma kotası ${"%,d".format(kota).replace(',', ' ')} jeton" +
                            if (l == kapsam.writeLayer) " · YAZMA HEDEFİ" else "",
                        showDivider = i < mevcut.lastIndex,
                    )
                }
            }
        }

        if (plan.dropped.isNotEmpty()) {
            SettingsSection(
                header = "Kesilen katmanlar",
                footer = "Kesme sessiz değil: hangi katmanın düştüğü burada yazılı.",
            ) {
                SettingsRow(
                    title = plan.dropped.joinToString { it.label },
                    subtitle = "jeton bütçesi ${"%,d".format(toplamJeton).replace(',', ' ')} — bu katmanlara yer kalmadı",
                    showDivider = false,
                )
            }
        }

        SettingsSection(
            header = "Bütçe",
            footer = "Toplam bellek kotası. Dört katman sınırsız enjekte edilirse " +
                "bağlam şişer ve yanıt süresi uzar (ölçüldü: 0.45 ms/jeton girdi, " +
                "120 ms/jeton çıktı).",
        ) {
            listOf(4_000, 8_000, 16_000).forEachIndexed { i, n ->
                SettingsRow(
                    title = "${"%,d".format(n).replace(',', ' ')} jeton",
                    subtitle = if (n == toplamJeton) "seçili" else null,
                    showDivider = i < 2,
                    onClick = { toplamJeton = n },
                )
            }
        }

        SettingsSection(
            header = "Disk",
            footer = "Her katman ayrı dizinde: profiller, gruplar, projeler ve oturumlar " +
                "birbirinin dosyasını görmez.",
        ) {
            SettingsRow(
                title = "Konumlar",
                subtitle = "minis-profiles/<id>/memory · minis-groups/<id>/memory · " +
                    "minis-spaces/<id>/memory · minis-sessions/<id>",
                showDivider = false,
            )
        }
    }
}
