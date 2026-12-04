package com.openminis.app.ui.team.office

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.agent.team.CouncilLiveRegistry
import kotlin.math.min

/**
 * [İzometrik ofis · 2026-12-04] **Mekânsal ofis** — eğik ızgara, sabit masalar.
 *
 * ## Ne ekliyor, ne eklemiyor
 *
 * Eklenen: üyelerin **sabit bir yeri** olması. Ada hep sol önde oturur; koşu
 * boyunca yer değiştirmez. "Kim nerede takıldı" sorusu bir listeye bakmadan,
 * bakışla cevaplanır — ofis metaforunun tek gerçek getirisi bu.
 *
 * Eklenmeyen: WebGL, 3B motor, kuvvet grafiği. Ölçüm (`.94` APK'sı):
 * paketin %49'u zaten native `.so`, %12'si dex. Tarayıcı tabanlı bir 3B motor
 * eklemek APK'yı büyütür, çevrimdışı çalışmayı zorlaştırır ve **bilgi
 * eklemez**: kuvvet grafiği her koşuda yeniden yerleşir, kullanıcı öğrenemez.
 * Bu ekranın matematiği `IsoOffice`'te ve testli.
 *
 * ## Dürüst sınır
 *
 * Bu bir **temsil**, simülasyon değil: masa, üyenin durumunu gösterir; üye
 * gerçekten "orada" değil. Durumun tek kaynağı yine `OfficeGrid.stateOf`.
 */
@Composable
fun IsoOfficeView(
    live: CouncilLiveRegistry.LiveRun,
    onOpenMember: (String) -> Unit,
) {
    val members = live.members.values.toList()
    if (members.isEmpty()) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.office_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }

    val density = LocalDensity.current
    val scheme = MaterialTheme.colorScheme

    // Durum → renk. Tek kaynak `OfficeGrid.stateOf`; renk yalnız onun çevirisi.
    fun colorOf(state: OfficeGrid.State): Color = when (state) {
        OfficeGrid.State.ABSENT -> scheme.error
        OfficeGrid.State.TOOL -> scheme.tertiary
        OfficeGrid.State.QUEUED -> scheme.outline
        OfficeGrid.State.ANSWERED -> Color(0xFF34C759)
        OfficeGrid.State.IDLE -> scheme.outlineVariant
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val widthPx = with(density) { maxWidth.toPx() }
        val heightPx = with(density) { maxHeight.toPx() }

        // Sütun sayısı: mevcut genişlikte masa sığsın. `OfficeGrid.columns`
        // zaten bu kararı veriyor; ikinci bir formül yazmak iki kaynak olurdu.
        val columns = remember(members.size, widthPx) {
            // `maxWidth` zaten Dp — `.toDp()` yok, `.value` yeter.
            OfficeGrid.columns(maxWidth.value.toInt(), members.size).coerceAtLeast(1)
        }
        val seats = remember(members.map { it.name }, columns) {
            IsoOffice.seats(members.map { it.name }, columns)
        }

        // Masa yarı genişliği: ızgara hem enine hem boyuna sığmalı.
        val halfW = remember(seats, widthPx, heightPx) {
            val b = IsoOffice.bounds(seats, 100f) ?: return@remember 60f
            val byWidth = (widthPx * 0.42f) / (b.width / 100f).coerceAtLeast(1f)
            val byHeight = (heightPx * 0.40f) / (b.height / 100f).coerceAtLeast(1f)
            min(byWidth, byHeight).coerceIn(28f, 96f)
        }

        val bounds = remember(seats, halfW) { IsoOffice.bounds(seats, halfW) }
        val padTopPx = with(density) { 28.dp.toPx() }
        val originX = widthPx / 2f - (bounds?.let { (it.minX + it.maxX) / 2f } ?: 0f)
        val originY = padTopPx + (bounds?.let { -it.minY + it.height * 0.15f } ?: 0f)

        val stateOf: (String, Int) -> OfficeGrid.State = { name, index ->
            val m = live.members[name]
            if (m == null) {
                OfficeGrid.State.IDLE
            } else {
                OfficeGrid.stateOf(
                    member = m,
                    waveIndex = index,
                    waveSize = live.waveSize,
                    roundActive = live.running && live.phase == CouncilLiveRegistry.Phase.POSITIONS,
                )
            }
        }

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(seats, halfW, originX, originY) {
                    detectTapGestures { pos ->
                        val seat = IsoOffice.hit(
                            x = pos.x - originX,
                            y = pos.y - originY,
                            seats = seats,
                            halfW = halfW,
                        )
                        if (seat != null) onOpenMember(seat.member)
                    }
                },
        ) {
            val order = IsoOffice.drawOrder(seats)
            for (seat in order) {
                val c = IsoOffice.project(seat.col, seat.row, halfW)
                val cx = c.x + originX
                val cy = c.y + originY

                // 1) zemin döşemesi
                val corners = IsoOffice.tileCorners(IsoOffice.Pt(cx, cy), halfW)
                val floor = Path().apply {
                    moveTo(corners[0].x, corners[0].y)
                    lineTo(corners[1].x, corners[1].y)
                    lineTo(corners[2].x, corners[2].y)
                    lineTo(corners[3].x, corners[3].y)
                    close()
                }
                drawPath(floor, color = scheme.surfaceVariant.copy(alpha = 0.35f))
                drawPath(
                    floor,
                    color = scheme.outlineVariant.copy(alpha = 0.5f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.2f),
                )

                // 2) masa gövdesi — iki yan yüz + üst yüz (2:1 izometri)
                val state = stateOf(seat.member, seat.index)
                val tint = colorOf(state)
                val deskH = halfW * 0.55f
                val topCy = cy - deskH
                val top = IsoOffice.tileCorners(IsoOffice.Pt(cx, topCy), halfW * 0.62f)
                val topPath = Path().apply {
                    moveTo(top[0].x, top[0].y)
                    lineTo(top[1].x, top[1].y)
                    lineTo(top[2].x, top[2].y)
                    lineTo(top[3].x, top[3].y)
                    close()
                }
                val left = Path().apply {
                    moveTo(top[3].x, top[3].y)
                    lineTo(top[2].x, top[2].y)
                    lineTo(top[2].x, top[2].y + deskH)
                    lineTo(top[3].x, top[3].y + deskH)
                    close()
                }
                val right = Path().apply {
                    moveTo(top[2].x, top[2].y)
                    lineTo(top[1].x, top[1].y)
                    lineTo(top[1].x, top[1].y + deskH)
                    lineTo(top[2].x, top[2].y + deskH)
                    close()
                }
                drawPath(left, color = scheme.surfaceVariant)
                drawPath(right, color = scheme.surfaceVariant.copy(alpha = 0.75f))
                drawPath(topPath, color = scheme.surface)

                // 3) durum noktası — masanın üstünde, rengi tek kaynaktan
                drawCircle(
                    color = tint,
                    radius = (halfW * 0.11f).coerceAtLeast(3f),
                    center = Offset(cx, topCy - halfW * 0.05f),
                )

                // 4) yanıt veren üye: halka. Yalnız bir durum ayrışırsa bakış onu bulur.
                if (state == OfficeGrid.State.ANSWERED || state == OfficeGrid.State.TOOL) {
                    drawCircle(
                        color = tint.copy(alpha = 0.28f),
                        radius = halfW * 0.30f,
                        center = Offset(cx, topCy),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
                    )
                }
            }
        }

        // 5) adlar — Canvas metni yerine hafif Text katmanı: aynı konumlar,
        //    ölçeklenen yazı tipi, erişilebilirlik etiketi bedava.
        for (seat in seats) {
            val c = IsoOffice.project(seat.col, seat.row, halfW)
            val xDp = with(density) { (c.x + originX).toDp() }
            val yDp = with(density) {
                (c.y + originY - halfW * 1.05f).toDp()
            }
            val label = seat.member.take(9)
            Box(
                modifier = Modifier
                    // Etiket masa merkezinin biraz solundan başlar: tam merkeze
                    // koymak adı sağa taşırıp komşu masanın adıyla çakıştırıyordu.
                    .offset(x = xDp - 26.dp, y = yDp)
                    .background(
                        scheme.surface.copy(alpha = 0.72f),
                        RoundedCornerShape(6.dp),
                    )
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        label,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        color = scheme.onSurface,
                    )
                }
            }
        }

    }
}
