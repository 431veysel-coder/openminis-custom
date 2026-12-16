// ============================================================================
//  OpenMinis City — Arayüz tasarım sistemi (kişiselleştirme katmanı)
//  Tek kaynak: vurgu rengi, tema, yazı ölçeği, yoğunluk, avatar çizimi,
//  durum/önem/oda/nesne renkleri. Ekranlar buradan okur, kendi rengini
//  uydurmaz.
//  Kural: durum anlamı taşıyan renkler (meşgul/uyarı/acil) sabit ve anlamlı;
//  geri kalan her renk MaterialTheme'den türetilir.
// ============================================================================
@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.city

import kotlin.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.ui.theme.MinisAppearance

/**
 * Arayüz tasarım sistemi: vurgu rengi, tema, avatar çizimi, kart satırı, rozet,
 * enerji çubuğu ve durum renkleri — şehir ekranlarının tek görsel kaynağı.
 */
// Vurgu rengi seçenekleri. `default` = uygulamanın kendi mavi vurgusu.
enum class CityAccent(val key: String, val light: Long, val dark: Long) {
    DEFAULT("default", 0xFF528AD2, 0xFF6A94CE),
    VIOLET("violet", 0xFF7A5AD1, 0xFF9A7FE6),
    GREEN("green", 0xFF2E9E5B, 0xFF4CC07D),
    AMBER("amber", 0xFFC97A0A, 0xFFE0A23A),
    ROSE("rose", 0xFFC93A6A, 0xFFE06A93),
    TEAL("teal", 0xFF0F8C8C, 0xFF35B0B0),
}

/**
 * Kişiselleştirme ve görsel dil sabitleri.
 * Saf fonksiyonlar: aynı ayar → aynı renk, ekran durumundan bağımsız.
 */
object CityLook {

    val accents: List<CityAccent> = CityAccent.entries

    fun accentOf(key: String): CityAccent = accents.firstOrNull { it.key == key } ?: CityAccent.DEFAULT

    fun accentColor(accent: CityAccent, dark: Boolean): Color =
        Color(if (dark) accent.dark else accent.light)

    /** `gen.theme` ayarı: light / dark / system. */
    fun darkFor(theme: String, appDark: Boolean): Boolean = when (theme.trim().lowercase()) {
        "light" -> false
        "dark" -> true
        else -> appDark
    }

    /** `members.avatarSize` ayarı → çap (dp). Bilinmeyen değer orta boya düşer. */
    fun avatarSizeDp(choice: String): Int = when (choice.trim().lowercase()) {
        "sm" -> 34
        "lg" -> 60
        else -> 46
    }

    /** Yoğunluk: `gen.compact` açıkken satır boşluğu azalır. */
    fun rowPadding(compact: Boolean): Dp = if (compact) 6.dp else 10.dp

    // ── anlam taşıyan renkler (açık/koyu ikisinde de okunur) ──────────────

    fun ringColor(ring: AvatarRing): Color = when (ring) {
        AvatarRing.ACTIVE -> Color(0xFF34C759)
        AvatarRing.BUSY -> Color(0xFFFF9F0A)
        AvatarRing.IDLE -> Color(0xFF64D2FF)
        AvatarRing.ALERT -> Color(0xFFFF3B30)
        AvatarRing.OFFLINE -> Color(0xFF8E8E93)
        AvatarRing.LEAVE -> Color(0xFFBF5AF2)
        AvatarRing.NONE -> Color.Transparent
    }

    fun statusColor(status: CitizenStatus): Color = when (status) {
        CitizenStatus.ACTIVE -> Color(0xFF34C759)
        CitizenStatus.BUSY -> Color(0xFFFF9F0A)
        CitizenStatus.IDLE -> Color(0xFF64D2FF)
        CitizenStatus.OFFLINE -> Color(0xFF8E8E93)
        CitizenStatus.ON_LEAVE -> Color(0xFFBF5AF2)
        CitizenStatus.EMERGENCY -> Color(0xFFFF3B30)
    }

    fun statusLabel(status: CitizenStatus): String = when (status) {
        CitizenStatus.ACTIVE -> "etkin"
        CitizenStatus.BUSY -> "meşgul"
        CitizenStatus.IDLE -> "boşta"
        CitizenStatus.OFFLINE -> "çevrimdışı"
        CitizenStatus.ON_LEAVE -> "izinli"
        CitizenStatus.EMERGENCY -> "acil"
    }

    fun severityColor(severity: ComplaintSeverity): Color = when (severity) {
        ComplaintSeverity.LOW -> Color(0xFF8E8E93)
        ComplaintSeverity.MEDIUM -> Color(0xFF4C8DFF)
        ComplaintSeverity.HIGH -> Color(0xFFFF9F0A)
        ComplaintSeverity.CRITICAL -> Color(0xFFFF3B30)
    }

    fun severityLabel(severity: ComplaintSeverity): String = when (severity) {
        ComplaintSeverity.LOW -> "düşük"
        ComplaintSeverity.MEDIUM -> "orta"
        ComplaintSeverity.HIGH -> "yüksek"
        ComplaintSeverity.CRITICAL -> "kritik"
    }

    fun complaintStatusColor(status: ComplaintStatus): Color = when (status) {
        ComplaintStatus.NEW -> Color(0xFF4C8DFF)
        ComplaintStatus.TRIAGED -> Color(0xFF0FB5A6)
        ComplaintStatus.ASSIGNED -> Color(0xFF9B7BE8)
        ComplaintStatus.IN_REVIEW -> Color(0xFFFF9F0A)
        ComplaintStatus.ESCALATED -> Color(0xFFFF3B30)
        ComplaintStatus.RESOLVED -> Color(0xFF34C759)
        ComplaintStatus.REJECTED -> Color(0xFF8E8E93)
    }

    fun complaintStatusLabel(status: ComplaintStatus): String = when (status) {
        ComplaintStatus.NEW -> "yeni"
        ComplaintStatus.TRIAGED -> "triyaj"
        ComplaintStatus.ASSIGNED -> "atanmış"
        ComplaintStatus.IN_REVIEW -> "incelemede"
        ComplaintStatus.ESCALATED -> "tırmanmış"
        ComplaintStatus.RESOLVED -> "çözüldü"
        ComplaintStatus.REJECTED -> "reddedildi"
    }

    /** Enerji 0..max → renk. 60 üstü yeşil, 30 üstü amber, altı kırmızı. */
    fun energyColor(level: Int, max: Int = 100): Color {
        val pct = if (max <= 0) 0 else level * 100 / max
        return when {
            pct >= 60 -> Color(0xFF34C759)
            pct >= 30 -> Color(0xFFFF9F0A)
            else -> Color(0xFFFF3B30)
        }
    }

    /** Ayarlar bölümünün ekranda görünen adı. */
    fun sectionLabel(section: SettingSection): String = when (section) {
        SettingSection.GENERAL -> "Genel"
        SettingSection.CITY -> "Şehir"
        SettingSection.SIMULATION -> "Simülasyon"
        SettingSection.MEMBERS -> "Üyeler"
        SettingSection.MODELS -> "Modeller"
        SettingSection.CONCURRENCY -> "Eşzamanlılık"
        SettingSection.ROOMS -> "Odalar"
        SettingSection.COMPLAINTS -> "Şikâyet"
        SettingSection.NOTIFICATIONS -> "Bildirim"
        SettingSection.DATA -> "Veri"
        SettingSection.ADVANCED -> "Gelişmiş"
    }

    /** Oda türü ikonu. */
    fun roomIcon(type: RoomType): String = when (type) {
        RoomType.WORKSTATION -> "🖥"
        RoomType.FOCUS_BOOTH -> "🎧"
        RoomType.MEETING -> "🗣"
        RoomType.HALL -> "🏛"
        RoomType.LOUNGE -> "🛋"
        RoomType.KITCHEN -> "☕"
        RoomType.GYM -> "🏋"
        RoomType.LIBRARY -> "📚"
        RoomType.SERVER -> "🗄"
        RoomType.BEDROOM -> "🛏"
        RoomType.BATH -> "🛁"
        RoomType.GARDEN -> "🌿"
        RoomType.CORRIDOR -> "🚶"
        RoomType.STAIR -> "🪜"
        RoomType.LIFT -> "🛗"
        RoomType.ENTRANCE -> "🚪"
        RoomType.PARKING -> "🅿"
    }

    /** Nesne türü ikonu. */
    fun objectIcon(kind: ObjectKind): String = when (kind) {
        ObjectKind.FURNITURE -> "🪑"
        ObjectKind.DEVICE -> "📱"
        ObjectKind.APPLIANCE -> "🔌"
        ObjectKind.STORAGE -> "🗄"
        ObjectKind.DECOR -> "🖼"
        ObjectKind.PLANT -> "🪴"
        ObjectKind.TOOL -> "🔧"
        ObjectKind.DOOR -> "🚪"
        ObjectKind.NOTICEBOARD -> "📌"
        ObjectKind.TERMINAL -> "💻"
        ObjectKind.SEAT -> "💺"
        ObjectKind.LAMP -> "💡"
        ObjectKind.VEHICLE -> "🚗"
    }
}

// ─────────────────────────────────────────────────────────── şekiller ──────

private val HexShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w * 0.25f, 0f)
    lineTo(w * 0.75f, 0f)
    lineTo(w, h * 0.5f)
    lineTo(w * 0.75f, h)
    lineTo(w * 0.25f, h)
    lineTo(0f, h * 0.5f)
    close()
}

private val ShieldShape: Shape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w * 0.08f, 0f)
    lineTo(w * 0.92f, 0f)
    lineTo(w * 0.92f, h * 0.5f)
    quadraticTo(w * 0.9f, h * 0.86f, w * 0.5f, h)
    quadraticTo(w * 0.1f, h * 0.86f, w * 0.08f, h * 0.5f)
    close()
}

private fun shapeOf(shape: AvatarShape): Shape = when (shape) {
    AvatarShape.CIRCLE -> CircleShape
    AvatarShape.ROUNDED -> RoundedCornerShape(percent = 30)
    AvatarShape.HEX -> HexShape
    AvatarShape.SHIELD -> ShieldShape
}

// ─────────────────────────────────────────────────────────── tema ──────────

/**
 * Şehir ekranının görünümünü ayarlara bağlar: tema (açık/koyu/sistem),
 * vurgu rengi, yazı ölçeği. Yalnız bu ağacı etkiler; uygulamanın geri
 * kalanına dokunmaz.
 */
@Composable
fun CityLookProvider(
    settings: Map<String, SettingEntry>,
    appDark: Boolean,
    content: @Composable () -> Unit,
) {
    val accent = CityLook.accentOf(SettingsBook.get(settings, "gen.accent"))
    val dark = CityLook.darkFor(SettingsBook.get(settings, "gen.theme"), appDark)
    val scale = SettingsRuntime.fontScale(settings).coerceIn(0.8f, 1.5f)
    val density = LocalDensity.current
    MinisAppearance(darkTheme = dark) {
        val base = MaterialTheme.colorScheme
        val accentColor = CityLook.accentColor(accent, dark)
        MaterialTheme(
            colorScheme = base.copy(
                primary = accentColor,
                onPrimary = Color.White,
                primaryContainer = accentColor.copy(alpha = 0.18f),
                onPrimaryContainer = base.onSurface,
                secondaryContainer = accentColor.copy(alpha = 0.14f),
                onSecondaryContainer = base.onSurface,
            ),
        ) {
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, density.fontScale * scale),
                content = content,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────── avatar ────────

/**
 * Vatandaşın avatarı: şekil (daire/yuvarlak/altıgen/kalkan), renk gradyanı,
 * durum halkası, sağ üstte takım arması. Ayarlar: `members.avatarShowStatusRing`,
 * `members.avatarShowTeamEmblem`.
 */
@Composable
fun CityAvatarBadge(
    avatar: Avatar,
    size: Dp = 46.dp,
    showRing: Boolean = true,
    showEmblem: Boolean = true,
) {
    val shape = shapeOf(avatar.shape)
    val base = Color(avatar.primaryArgb)
    val ring = CityLook.ringColor(avatar.ring)
    val hasRing = showRing && avatar.ring != AvatarRing.NONE
    Box(modifier = Modifier.size(size), contentAlignment = Alignment.Center) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(shape)
                .background(Brush.linearGradient(listOf(lerp(base, Color.White, 0.22f), base)))
                .then(if (hasRing) Modifier.border(BorderStroke(2.dp, ring), shape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = avatar.glyph,
                fontSize = (size.value * 0.42f).sp,
                maxLines = 1,
                overflow = TextOverflow.Clip,
            )
        }
        if (showEmblem && avatar.teamEmblem != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(size * 0.4f)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(BorderStroke(1.dp, base), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = avatar.teamEmblem,
                    fontSize = (size.value * 0.19f).sp,
                    color = base,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Kapsayıcıya girmeden küçük avatar şeridi (bir odada kim var sorusu için).
 */
@Composable
fun CityAvatarStrip(avatars: List<Avatar>, size: Dp = 30.dp, showRing: Boolean = false, showEmblem: Boolean = false) {
    Row {
        avatars.forEach { a ->
            Box(modifier = Modifier.padding(end = 2.dp)) {
                CityAvatarBadge(a, size, showRing, showEmblem)
            }
        }
    }
}

// ─────────────────────────────────────────────────────────── rozet / çip ───

/** Renkli küçük etiket: durum, önem, sayı. Rengin %16'sı zemin, kendisi yazı. */
@Composable
fun CityPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .padding(horizontal = 8.dp, vertical = 2.dp),
    ) {
        Text(
            text = text,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            color = color,
            maxLines = 1,
        )
    }
}

/** Seçilebilir çip: sekme, süzgeç, eylem. `icon` isteğe bağlı (emoji). */
@Composable
fun CityChip(
    text: String,
    selected: Boolean = false,
    icon: String? = null,
    onClick: () -> Unit,
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Box(
        modifier = Modifier
            .padding(end = 6.dp, bottom = 4.dp)
            .clip(RoundedCornerShape(50))
            .background(bg)
            .clickable(onClickLabel = text, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        Text(
            text = if (icon != null) "$icon $text" else text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

// ─────────────────────────────────────────────────────────── kart satırı ───

/** Kart içindeki tek satır: soldan 16dp boşluk, dokunulabilir, altında ayırıcı. */
@Composable
fun CityRow(
    modifier: Modifier = Modifier,
    verticalPadding: Dp = 10.dp,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val base = modifier.fillMaxWidth()
    Row(
        modifier = if (onClick != null) {
            base.clickable(onClickLabel = onClickLabel, onClick = onClick).padding(horizontal = 16.dp, vertical = verticalPadding)
        } else {
            base.padding(horizontal = 16.dp, vertical = verticalPadding)
        },
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/** Enerji çubuğu: 6dp yüksekliğinde, renk seviyeye göre. */
@Composable
fun CityEnergyBar(level: Int, max: Int = 100, modifier: Modifier = Modifier) {
    val fraction = if (max <= 0) 0f else (level.toFloat() / max).coerceIn(0f, 1f)
    val color = CityLook.energyColor(level, max)
    Box(
        modifier = modifier
            .height(6.dp)
            .clip(RoundedCornerShape(50))
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(6.dp)
                .clip(RoundedCornerShape(50))
                .background(color),
        )
    }
}

/** Üstteki sayı tahtası: büyük sayı + altında etiket. */
@Composable
fun CityStat(value: String, label: String, tint: Color, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = tint, maxLines = 1)
        Text(
            text = label,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Boş durum yazısı: "veri yok" değil, "henüz bir şey yok" — ortada, soluk. */
@Composable
fun CityEmpty(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        fontSize = 12.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 20.dp),
    )
}
