@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 01 · Foundation
//  Tek paket kuralı: bu ağaçtaki HER dosya `package com.openminis.app.city` der.
//  Import yok → import kayması yok. Tek sözlük → isim çakışması yok.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.Duration
import java.time.Instant

// ─────────────────────────────────────────────────────────── kimlikler ──────
// Hepsi @Serializable + @JvmInline: tip karışması derleyicide biter.

@Serializable @JvmInline value class CityId(val value: String)
@Serializable @JvmInline value class DistrictId(val value: String)
@Serializable @JvmInline value class BuildingId(val value: String)
@Serializable @JvmInline value class RoomId(val value: String)
@Serializable @JvmInline value class RouteId(val value: String)
@Serializable @JvmInline value class ZoneId(val value: String)
@Serializable @JvmInline value class CitizenId(val value: String)
@Serializable @JvmInline value class TeamId(val value: String)
@Serializable @JvmInline value class RoleId(val value: String)
@Serializable @JvmInline value class SkillId(val value: String)
@Serializable @JvmInline value class McpServerId(val value: String)
@Serializable @JvmInline value class ModelId(val value: String)
@Serializable @JvmInline value class ToolId(val value: String)
@Serializable @JvmInline value class TaskId(val value: String)

// ─────────────────────────────────────────────────────────── zaman ──────────

@Serializable
data class Span(
    val start: Instant,
    val endExclusive: Instant,
) {
    val duration: Duration get() = Duration.between(start, endExclusive)
    fun overlaps(other: Span): Boolean = start < other.endExclusive && other.start < endExclusive
    companion object { fun of(from: Instant, d: Duration) = Span(from, from.plus(d)) }
}

object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = Instant.parse(decoder.decodeString())
}

object DurationSerializer : KSerializer<Duration> {
    override val descriptor = PrimitiveSerialDescriptor("Duration", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Duration) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Duration = Duration.parse(decoder.decodeString())
}

// ─────────────────────────────────────────────────────────── sıralama ───────

@Serializable
enum class Priority(val rank: Int) {
    LOW(1), NORMAL(2), HIGH(3), CRITICAL(4), EMERGENCY(5);
    fun atLeast(other: Priority) = rank >= other.rank
}

@Serializable
enum class Seniority(val rank: Int) {
    JUNIOR(1), MID(2), SENIOR(3), LEAD(4), PRINCIPAL(5), ARCHITECT(6);
    fun canLead(other: Seniority) = rank >= other.rank
}

@Serializable
enum class Severity { INFO, WARNING, ERROR, CRITICAL }

// ─────────────────────────────────────────────────────────── yetki ──────────

@Serializable
enum class Permission {
    WORK_IN_ZONE,          // bölgeye girip çalışma
    USE_TOOL,              // araç çalıştırma
    CALL_MCP,              // MCP capability çağırma
    SPEND_BUDGET,          // bütçe harcama
    OVERRIDE_BUDGET,       // bütçe tavanını aşma
    ASSIGN_TASK,           // başkasına görev verme
    MODIFY_TEAM,           // ekip kurma/dağıtma
    MODIFY_MAP,            // altyapı değişikliği (yalnız mimar)
    ACCESS_ALL_ZONES,      // mahalle sınırı tanımama
    APPROVE_RELEASE,
    DECLARE_EMERGENCY,
    READ_AUDIT,            // denetim kaydı okuma
}

@Serializable
data class PermissionSet(
    val granted: Set<Permission> = emptySet(),
) {
    fun has(p: Permission) = p in granted
    fun hasAll(ps: Set<Permission>) = granted.containsAll(ps)
    fun plus(p: Permission) = PermissionSet(granted + p)
    fun minus(p: Permission) = PermissionSet(granted - p)

    companion object {
        val NONE = PermissionSet()
        val WORKER = PermissionSet(setOf(Permission.WORK_IN_ZONE, Permission.USE_TOOL, Permission.CALL_MCP, Permission.SPEND_BUDGET))
        val LEAD = WORKER.plus(Permission.ASSIGN_TASK).plus(Permission.MODIFY_TEAM)
        val ADMIN = PermissionSet(Permission.entries.toSet())
    }
}

// ─────────────────────────────────────────────────────────── yetenek ────────

/** Bir işin yapılabilmesi için gereken tek parça: beceri seviyesi. */
@Serializable
data class Requirement(
    val skill: SkillId,
    val minLevel: Int = 1,
)

@Serializable
enum class SkillLevel(val rank: Int) {
    NOVICE(1), PRACTICED(2), PROFICIENT(3), EXPERT(4), MASTER(5);

    companion object {
        fun of(rank: Int): SkillLevel = entries.firstOrNull { it.rank >= rank } ?: MASTER
    }
}

/** Vatandaşın bir becerideki durumu. */
@Serializable
data class SkillHolding(
    val skill: SkillId,
    val level: SkillLevel = SkillLevel.NOVICE,
    val certified: Boolean = false,
    val practisedAt: Instant? = null,
) {
    fun withPractice(newLevel: SkillLevel, at: Instant) =
        copy(level = if (newLevel.rank > level.rank) newLevel else level, practisedAt = at)
}

// ─────────────────────────────────────────────────────────── maliyet ────────

@Serializable
data class Cost(
    val tokensIn: Long = 0,
    val tokensOut: Long = 0,
    val millis: Long = 0,
    val microUsd: Long = 0,
) {
    val tokens: Long get() = tokensIn + tokensOut
    val usd: Double get() = microUsd / 1_000_000.0

    operator fun plus(o: Cost) = Cost(tokensIn + o.tokensIn, tokensOut + o.tokensOut, millis + o.millis, microUsd + o.microUsd)

    companion object { val ZERO = Cost() }
}

/** Beş boyutlu bütçe: token, süre, para, eşzamanlılık, tekrar. */
@Serializable
data class Budget(
    val maxTokens: Long = 200_000,
    val maxMillis: Long = 600_000,
    val maxMicroUsd: Long = 2_000_000,
    val maxParallel: Int = 4,
    val maxRetries: Int = 2,
) {
    val maxUsd: Double get() = maxMicroUsd / 1_000_000.0

    fun allows(c: Cost): Boolean = c.tokens <= maxTokens && c.millis <= maxMillis && c.microUsd <= maxMicroUsd

    companion object {
        val TASK = Budget()
        val ROOM = Budget(maxTokens = 50_000, maxMillis = 60_000, maxMicroUsd = 200_000, maxParallel = 2, maxRetries = 1)
        val TEAM_DAY = Budget(maxTokens = 20_000_000, maxMillis = 72_000_000, maxMicroUsd = 60_000_000, maxParallel = 12, maxRetries = 5)
    }
}

@Serializable
data class RetryPolicy(
    val maxAttempts: Int = 2,
    val baseDelayMillis: Long = 800,
    val backoffFactor: Double = 2.0,
    val retryableMarkers: Set<String> = setOf("timeout", "rate", "429", "503", "network"),
) {
    fun shouldRetry(attempt: Int, error: String?): Boolean {
        if (attempt >= maxAttempts) return false
        if (error == null) return false
        return retryableMarkers.any { error.contains(it, ignoreCase = true) }
    }
    fun delayFor(attempt: Int): Long =
        (baseDelayMillis * Math.pow(backoffFactor, (attempt - 1).coerceAtLeast(0).toDouble())).toLong()
}

// ─────────────────────────────────────────────────────────── sonuç ──────────

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Err(val code: String, val message: String, val cause: Throwable? = null) : Outcome<Nothing>

    fun valueOrNull(): T? = (this as? Ok)?.value
    fun errorOrNull(): Err? = this as? Err
    val isOk: Boolean get() = this is Ok
}

inline fun <T, R> Outcome<T>.map(transform: (T) -> R): Outcome<R> = when (this) {
    is Outcome.Ok -> Outcome.Ok(transform(value))
    is Outcome.Err -> this
}

fun ok(vararg nothing: Unit) = Outcome.Ok(Unit)
fun <T> err(code: String, message: String, cause: Throwable? = null): Outcome<T> = Outcome.Err(code, message, cause)

// ─────────────────────────────────────────────────────────── ölçüm ──────────

/** Sayı uydurma yasağı: ölçülmemiş değer null'dır, 0 değil. */
data class Measured(val `value`: Double?, val source: String, val at: Instant = Instant.now()) {
    val measured: Boolean get() = value != null
    override fun toString(): String = value?.let { "$it ($source)" } ?: "ölçülmedi ($source)"
    companion object { fun none(source: String) = Measured(null, source) }
}
