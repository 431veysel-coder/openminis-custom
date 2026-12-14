package com.openminis.app.ui.team

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.agent.org.OrgRoutes
import com.openminis.app.agent.org.OrgSchema
import com.openminis.app.ui.settings.SettingsRow
import com.openminis.app.ui.settings.SettingsScaffold
import com.openminis.app.ui.settings.SettingsSection

/**
 * [2026-12-14] **Kurum şeması ekranı — tıklanabilir ızgara.**
 *
 * ## Kullanıcının isteği
 *
 * *"bana göre bir diyagramda yapmamız gerek, şema yani; hem görsel olarak hem
 * iletişimleri, bağları, bağlantıları bilgileri sabitleyelim."*
 *
 * ## Neden Canvas, neden kutu listesi değil
 *
 * Bağlantıları (atama omurgası, rapor okları, yasak bağı) listede gösteremezsin.
 * Şemanın işi **ilişkiyi** göstermek; ilişki ancak çizgiyle görünür.
 *
 * ## Dokunma → hangi düğüm
 *
 * `detectTapGestures` ile dokunuş **hücreye** çevrilir, sonra düğüm aranır.
 * Tahmin yok: konum `OrgSchema.Node.seat`'ten okunur, `IsoOffice.hit` dersi.
 *
 * ## Dürüstlük
 *
 * Üstteki sayılar `OrgSchema`'dan gelir — sabit yazılmaz. Izgaraya sığmayan 5
 * ekip açıkça yazılır ("üst katta"), yoksa "15 ekip" iddiası eksik görünür.
 */
@Composable
fun OrgSchemaScreen(onBack: () -> Unit) {
    var secili by remember { mutableStateOf<OrgSchema.Node?>(null) }
    val olcer = rememberTextMeasurer()

    val NODE_W = 116f
    val NODE_H = 52f
    val GAP_X = 130f
    val GAP_Y = 72f
    val PAD = 12f

    SettingsScaffold(title = "Kurum şeması", onBack = onBack) {
        SettingsSection(
            header = "Ölçüm",
            footer = "Sayılar OrgSchema'dan okunur, sabit yazılmaz. " +
                "Geniş mod düğümleri ayrı ekip değil — departmanın büyük kadrosu, " +
                "o yüzden masa sayısına eklenmez.",
        ) {
            SettingsRow(
                title = "${OrgSchema.teamCount()} ekip · ${OrgSchema.totalSeats()} masa",
                subtitle = "ızgara ${OrgSchema.gridVisibleCount()} düğüm · " +
                    "${OrgSchema.teamCount() - OrgSchema.gridVisibleCount()} ekip üst katta",
                showDivider = true,
            )
            SettingsRow(
                title = "${OrgSchema.edges().size} bağ",
                subtitle = "atama · rapor · inceleme · yasak (ekip↔ekip)",
                showDivider = false,
            )
        }

        // ── Diyagram ───────────────────────────────────────────────────
        SettingsSection(
            header = "Şema",
            footer = "Bir kutuya dokun — kimlik, katman, sabit konum ve masa sayısı. " +
                "Kesikli çizgi yasak bağdır: ekipler birbirini doğrudan çağıramaz.",
        ) {
            val kolon = OrgSchema.columns()
            val satir = OrgSchema.rows()
            val genislik = PAD * 2 + kolon * GAP_X
            val yukseklik = PAD * 2 + satir * GAP_Y

            Canvas(
                Modifier
                    .fillMaxWidth()
                    .height((yukseklik / 2.2f).dp)
                    .pointerInput(Unit) {
                        detectTapGestures { ofs ->
                            // Dokunuşu hücreye çevir, sonra düğüm ara — tahmin yok.
                            val olcek = size.width / genislik
                            val cx = ofs.x / olcek
                            val cy = ofs.y / olcek
                            val col = ((cx - PAD) / GAP_X).toInt()
                            val row = ((cy - PAD) / GAP_Y).toInt()
                            secili = OrgSchema.all().firstOrNull {
                                it.seat.col == col && it.seat.row == row
                            }
                        }
                    },
            ) {
                val olc = this.size.width / genislik

                fun px(col: Int, row: Int): Offset = Offset(
                    (PAD + col * GAP_X) * olc,
                    (PAD + row * GAP_Y) * olc,
                )

                // 1) atama omurgası: planlayıcıdan her düğüme
                val plan = OrgSchema.nodes.firstOrNull { it.group == OrgSchema.Group.PLAN }
                if (plan != null) {
                    val p = px(plan.seat.col, plan.seat.row)
                    OrgSchema.nodes.filter { it.group != OrgSchema.Group.PLAN }.forEach { n ->
                        val q = px(n.seat.col, n.seat.row)
                        drawLine(
                            Color(0xFF4DC3FF).copy(alpha = 0.13f),
                            Offset(p.x + NODE_W * olc / 2, p.y + NODE_H * olc / 2),
                            Offset(q.x + NODE_W * olc / 2, q.y + NODE_H * olc / 2),
                            strokeWidth = 1.2f * olc,
                        )
                    }
                }

                // 2) düğümler
                OrgSchema.all().forEach { n ->
                    val o = px(n.seat.col, n.seat.row)
                    val renk = when (n.group) {
                        OrgSchema.Group.PLAN -> Color(0xFFB48CFF)
                        OrgSchema.Group.ANAYASA -> Color(0xFF4DC3FF)
                        OrgSchema.Group.FISE -> Color(0xFF33D69F)
                        OrgSchema.Group.OZGUN -> Color(0xFFFFB020)
                    }
                    val sec = secili?.id == n.id
                    val kutuW = NODE_W * olc
                    val kutuH = NODE_H * olc
                    drawRoundRect(
                        color = if (n.group == OrgSchema.Group.PLAN)
                            Color(0xFF1A1430) else Color(0xFF111823),
                        topLeft = o,
                        size = Size(kutuW, kutuH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * olc),
                    )
                    drawRoundRect(
                        color = renk.copy(alpha = if (sec) 1f else 0.55f),
                        topLeft = o,
                        size = Size(kutuW, kutuH),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f * olc),
                        style = Stroke(width = (if (sec) 2.2f else 1.1f) * olc),
                    )
                    // sol renk şeridi
                    drawRect(
                        color = renk,
                        topLeft = Offset(o.x + 1f * olc, o.y + 6f * olc),
                        size = Size(2.5f * olc, kutuH - 12f * olc),
                    )
                    // ad
                    listOfNotNull(
                        Triple(n.title.take(16), o.y + 15f * olc, 8.5f),
                        Triple(
                            (n.memberCount?.toString() ?: "?") + " masa",
                            o.y + 28f * olc, 7f,
                        ),
                        Triple(
                            when {
                                n.layer == 0 -> "katman 0"
                                n.wideOf != null -> "geniş mod"
                                n.group == OrgSchema.Group.FISE -> "alan"
                                n.group == OrgSchema.Group.OZGUN -> "özgün"
                                else -> "departman"
                            },
                            o.y + kutuH - 6f * olc, 6.5f,
                        ),
                    ).forEach { (yazi, y, boyut) ->
                        drawText(
                            textMeasurer = olcer,
                            text = yazi,
                            topLeft = Offset(o.x + 7f * olc, y),
                            style = TextStyle(
                                fontSize = (boyut * olc / density).sp,
                                color = if (boyut > 8f) Color(0xFFE8EEF8)
                                else Color(0xFF7F8FA6),
                            ),
                        )
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }

        // ── Seçili düğüm ───────────────────────────────────────────────
        val n = secili
        SettingsSection(
            header = n?.title ?: "Düğüm seçilmedi",
            footer = n?.let {
                if (it.wideOf != null) {
                    "Geniş mod: `${it.wideOf}` departmanının büyük kadrosu. Ayrı ekip " +
                        "sayılmaz — masa sayısına eklenmez."
                } else "Konum sabittir: aynı ekip her açılışta aynı odada."
            } ?: "Bir kutuya dokun.",
        ) {
            if (n == null) {
                SettingsRow(
                    title = "Dokun",
                    subtitle = "şemadaki herhangi bir kutu",
                    showDivider = false,
                )
            } else {
                DegerSatiri("Kimlik", n.id, showDivider = true)
                DegerSatiri("Katman", n.layer.toString(), showDivider = true)
                SettingsRow(
                    "Konum",
                    "kolon ${n.seat.col} · satır ${n.seat.row} (sabit)",
                    showDivider = true,
                )
                SettingsRow(
                    "Masa",
                    n.memberCount?.toString() ?: "ölçülmedi",
                    showDivider = true,
                )
                SettingsRow(
                    "Gidiş yolu",
                    "${OrgRoutes.assignPath(n).size} adım · " +
                        "${OrgRoutes.durationMs(OrgRoutes.assignPath(n))} ms",
                    showDivider = false,
                )
            }
        }

        // ── Yollar ─────────────────────────────────────────────────────
        SettingsSection(
            header = "Güzergâhlar",
            footer = "Yol tablodan okunur, arama yapılmaz — aynı atama her zaman " +
                "aynı animasyonu üretir. Bozuk güzergâh: ${OrgRoutes.validate().size}.",
        ) {
            val hatalar = OrgRoutes.validate()
            if (hatalar.isEmpty()) {
                SettingsRow(
                    title = "${OrgRoutes.all().size} güzergâh geçerli",
                    subtitle = "hiçbiri ızgara dışına çıkmıyor",
                    showDivider = false,
                )
            } else {
                hatalar.take(3).forEachIndexed { i, h ->
                    SettingsRow("Güzergâh hatası", h, showDivider = i < 2)
                }
            }
        }
    }
}

/** Kısa yardımcı: satır üçlüsünü tek yerde kurar. SettingsRow @Composable. */
@Composable
private fun DegerSatiri(baslik: String, deger: String, showDivider: Boolean) {
    SettingsRow(
        title = baslik,
        subtitle = deger,
        showDivider = showDivider,
        onClick = null,
    )
}
