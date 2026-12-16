// ============================================================================
//  OpenMinis City v5 — 16 · Avatar ve ikon sistemi
//  Kural: her vatandaşın (dolayısıyla her üyenin) BİR avatarı vardır.
//  Avatar kimlikten TÜRETİLİR (deterministik): aynı id → aynı avatar.
//  Ayrı tablo yok; rastgelelik yok; kaybolan/kopyalanan avatar yok.
// ============================================================================
@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.Serializable

@Serializable
enum class AvatarShape { CIRCLE, ROUNDED, HEX, SHIELD }

/** Durum halkası: avatar çerçevesi. CitizenStatus → AvatarRing eşlemesi AvatarBook.ringFor'da. */
@Serializable
enum class AvatarRing { NONE, ACTIVE, BUSY, IDLE, ALERT, OFFLINE, LEAVE }

/** Bir vatandaşın görsel kimliği. UI bu alanlarla çizer; başka veri okumaz. */
@Serializable
data class Avatar(
    val citizenId: CitizenId,
    val glyph: String,
    val initials: String,
    val shape: AvatarShape,
    val primaryArgb: Int,
    val secondaryArgb: Int,
    val ring: AvatarRing,
    val teamEmblem: String? = null,
    val roleFamily: RoleFamily? = null,
) {
    /** "Aa" biçiminde iki harf; boş isimde "?" döner (uydurma baş harf üretmez). */
    val label: String get() = initials.ifBlank { "?" }
}

/** Takım arması: ekibin her üyesinin avatarında görünen ortak rozet. */
@Serializable
data class TeamBadge(
    val teamId: TeamId,
    val emblem: String,
    val primaryArgb: Int,
    val label: String,
)

object AvatarBook {

    /** 24 renk çifti (birincil, ikincil). İndeks = hash % boyut → deterministik. */
    private val PALETTE: List<Pair<Int, Int>> = listOf(
        0xFF1565C0.toInt() to 0xFFE3F2FD.toInt(), 0xFF2E7D32.toInt() to 0xFFE8F5E9.toInt(),
        0xFF6A1B9A.toInt() to 0xFFF3E5F5.toInt(), 0xFFC62828.toInt() to 0xFFFFEBEE.toInt(),
        0xFFEF6C00.toInt() to 0xFFFFF3E0.toInt(), 0xFF00838F.toInt() to 0xFFE0F7FA.toInt(),
        0xFF37474F.toInt() to 0xFFECEFF1.toInt(), 0xFFAD1457.toInt() to 0xFFFCE4EC.toInt(),
        0xFF4527A0.toInt() to 0xFFEDE7F6.toInt(), 0xFF00695C.toInt() to 0xFFE0F2F1.toInt(),
        0xFF5D4037.toInt() to 0xFFEFEBE9.toInt(), 0xFF283593.toInt() to 0xFFE8EAF6.toInt(),
        0xFF558B2F.toInt() to 0xFFF1F8E9.toInt(), 0xFFD84315.toInt() to 0xFFFBE9E7.toInt(),
        0xFF4E342E.toInt() to 0xFFD7CCC8.toInt(), 0xFF0277BD.toInt() to 0xFFE1F5FE.toInt(),
        0xFF7B1FA2.toInt() to 0xFFF3E5F5.toInt(), 0xFFAD1457.toInt() to 0xFFF8BBD0.toInt(),
        0xFF2E7D32.toInt() to 0xFFC8E6C9.toInt(), 0xFF1565C0.toInt() to 0xFFBBDEFB.toInt(),
        0xFF6D4C41.toInt() to 0xFFD7CCC8.toInt(), 0xFF00695C.toInt() to 0xFFB2DFDB.toInt(),
        0xFF9E9D24.toInt() to 0xFFF0F4C3.toInt(), 0xFF455A64.toInt() to 0xFFCFD8DC.toInt(),
    )

    private val FAMILY_GLYPHS: Map<RoleFamily, String> = mapOf(
        RoleFamily.GOVERNANCE to "🏛",
        RoleFamily.ENGINEERING to "🛠",
        RoleFamily.SECURITY to "🛡",
        RoleFamily.DATA to "📊",
        RoleFamily.DESIGN to "🎨",
        RoleFamily.CONTENT to "✍",
        RoleFamily.OPERATIONS to "⚙",
        RoleFamily.WELLBEING to "🌿",
        RoleFamily.COMMUNITY to "🤝",
    )

    private val TEAM_EMBLEMS: List<String> = listOf(
        "★", "▲", "◆", "●", "■", "✦", "✚", "✤", "⬢", "☘", "⚡", "♞",
        "✶", "❖", "◈", "▼", "✸", "⬟", "☼", "♜", "✿", "➤", "⚑", "⌘",
    )

    private const val FALLBACK_GLYPH = "🧑"

    /** Kararlı hash (FNV-1a 32). Platformdan bağımsız; testte kanıtlanabilir. */
    fun stableHash(text: String): Int {
        var h = 0x811C9DC5.toInt()
        for (ch in text) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h and 0x7FFFFFFF
    }

    fun paletteFor(key: String): Pair<Int, Int> = PALETTE[stableHash(key) % PALETTE.size]

    fun glyphFor(family: RoleFamily?): String = family?.let { FAMILY_GLYPHS[it] } ?: FALLBACK_GLYPH

    /** "Elif Yılmaz" → "EY"; "Ayşe" → "AY"; boş → "". */
    fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        val first = parts.first().first().uppercaseChar()
        val second = if (parts.size > 1) parts.last().first().uppercaseChar() else
            parts.first().getOrNull(1)?.uppercaseChar() ?: first
        return "$first$second"
    }

    fun ringFor(status: CitizenStatus): AvatarRing = when (status) {
        CitizenStatus.ACTIVE -> AvatarRing.ACTIVE
        CitizenStatus.BUSY -> AvatarRing.BUSY
        CitizenStatus.IDLE -> AvatarRing.IDLE
        CitizenStatus.OFFLINE -> AvatarRing.OFFLINE
        CitizenStatus.ON_LEAVE -> AvatarRing.LEAVE
        CitizenStatus.EMERGENCY -> AvatarRing.ALERT
    }

    fun shapeFor(key: String): AvatarShape = AvatarShape.entries[stableHash(key) % AvatarShape.entries.size]

    fun ofTeam(team: Team): TeamBadge {
        val (p, _) = paletteFor("team:${team.id.value}")
        return TeamBadge(
            teamId = team.id,
            emblem = TEAM_EMBLEMS[stableHash("team:${team.id.value}") % TEAM_EMBLEMS.size],
            primaryArgb = p,
            label = team.name,
        )
    }

    /**
     * Vatandaşın avatarı. Rol verilirse glyph aileden gelir; verilmezse genel glyph.
     * Takım arması yalnız vatandaş bir takımdaysa eklenir.
     */
    fun of(
        citizen: Citizen,
        role: Role? = null,
        team: Team? = null,
    ): Avatar {
        val key = "citizen:${citizen.id.value}"
        val (p, s) = paletteFor(key)
        return Avatar(
            citizenId = citizen.id,
            glyph = glyphFor(role?.family),
            initials = initials(citizen.name),
            shape = shapeFor(key),
            primaryArgb = p,
            secondaryArgb = s,
            ring = ringFor(citizen.status),
            teamEmblem = team?.let { ofTeam(it).emblem },
            roleFamily = role?.family,
        )
    }

    /** Bütün nüfusun avatarları — id → avatar. UI tek çağrıyla tüm ikonları alır. */
    fun all(
        citizens: Collection<Citizen>,
        roles: Map<RoleId, Role>,
        teams: Map<TeamId, Team>,
    ): Map<CitizenId, Avatar> = citizens.associate { c ->
        c.id to of(c, roles[c.roleId], c.teamId?.let { teams[it] })
    }

    /** Avatar listesinde arama: isim ya da baş harf (büyük/küçük harf duyarsız). */
    fun find(avatars: Map<CitizenId, Avatar>, citizens: Collection<Citizen>, query: String): List<Citizen> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return citizens.filter { c ->
            c.name.lowercase().contains(q) || (avatars[c.id]?.initials?.lowercase()?.contains(q) == true)
        }
    }
}
