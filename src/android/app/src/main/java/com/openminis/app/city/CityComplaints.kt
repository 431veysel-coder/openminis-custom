// ============================================================================
//  OpenMinis City v5 — 18 · Şikayet masası (başvuru → triyaj → çözüm)
//  Kural: her şikayetin bir ZAMAN ÇİZELGESİ vardır (kim, ne zaman, ne yaptı).
//  Durum geçişi kurallıdır: olmayan geçiş sessizce kabul edilmez.
//  Ölçülmemiş süre null'dır (0 değil) — uydurma yasağı.
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class ComplaintCategory {
    WORKLOAD, BEHAVIOR, TOOL_FAILURE, MODEL_QUALITY, SAFETY, ENVIRONMENT, PROCESS, OTHER,
}

@Serializable
enum class ComplaintSeverity { LOW, MEDIUM, HIGH, CRITICAL }

@Serializable
enum class ComplaintStatus { NEW, TRIAGED, ASSIGNED, IN_REVIEW, ESCALATED, RESOLVED, REJECTED }

/** Zaman çizelgesindeki tek adım. `by` = yapan kişi/sistem adı (vatandaş id'si ya da "sistem"). */
@Serializable
data class ComplaintStep(
    val at: Instant,
    val status: ComplaintStatus,
    val note: String,
    val by: String,
)

/**
 * Şikayet başvurusu.
 * `against`: şikayet edilen — vatandaş kimliği ya da "ekip:..." / "ortam:..." gibi serbest hedef.
 */
@Serializable
data class Complaint(
    val id: String,
    val reporter: CitizenId,
    val against: String? = null,
    val category: ComplaintCategory,
    val severity: ComplaintSeverity,
    val title: String,
    val detail: String,
    val roomId: RoomId? = null,
    val status: ComplaintStatus = ComplaintStatus.NEW,
    val assignedTo: CitizenId? = null,
    val resolution: String? = null,
    val createdAt: Instant,
    val updatedAt: Instant = createdAt,
    val timeline: List<ComplaintStep> = listOf(
        ComplaintStep(createdAt, ComplaintStatus.NEW, "başvuru alındı", reporter.value),
    ),
) {
    val open: Boolean get() = status != ComplaintStatus.RESOLVED && status != ComplaintStatus.REJECTED
    val closed: Boolean get() = !open
    fun ageMillis(now: Instant = Instant.now()): Long = (now.toEpochMilli() - createdAt.toEpochMilli()).coerceAtLeast(0)
    fun resolveMillis(): Long? =
        if (status == ComplaintStatus.RESOLVED || status == ComplaintStatus.REJECTED)
            (updatedAt.toEpochMilli() - createdAt.toEpochMilli()).coerceAtLeast(0) else null
}

data class ComplaintStats(
    val total: Int,
    val open: Int,
    val byStatus: Map<ComplaintStatus, Int>,
    val byCategory: Map<ComplaintCategory, Int>,
    val bySeverity: Map<ComplaintSeverity, Int>,
    /** Çözülmüş/reddedilmiş şikayetlerin ortalama kapanma süresi (ms). Hiç kapanan yoksa null. */
    val avgCloseMillis: Long?,
)

object ComplaintDesk {

    /** İzinli durum geçişleri — tek tablo. */
    private val transitions: Map<ComplaintStatus, Set<ComplaintStatus>> = mapOf(
        ComplaintStatus.NEW to setOf(ComplaintStatus.TRIAGED, ComplaintStatus.REJECTED),
        ComplaintStatus.TRIAGED to setOf(ComplaintStatus.ASSIGNED, ComplaintStatus.REJECTED),
        ComplaintStatus.ASSIGNED to setOf(ComplaintStatus.IN_REVIEW, ComplaintStatus.REJECTED),
        ComplaintStatus.IN_REVIEW to setOf(ComplaintStatus.ESCALATED, ComplaintStatus.RESOLVED),
        ComplaintStatus.ESCALATED to setOf(ComplaintStatus.IN_REVIEW, ComplaintStatus.RESOLVED, ComplaintStatus.REJECTED),
        ComplaintStatus.RESOLVED to emptySet(),
        ComplaintStatus.REJECTED to emptySet(),
    )

    fun canTransition(from: ComplaintStatus, to: ComplaintStatus): Boolean =
        to in (transitions[from] ?: emptySet())

    /** Sıradaki numara: "S-0001", "S-0002"... (sayıdan türetilir; silme sonrası çakışmaz). */
    fun nextId(existingCount: Int): String = "S-" + (existingCount + 1).toString().padStart(4, '0')

    /**
     * Mevcut şikayetlerden sıradaki numarayı türet: EN BÜYÜK sayı + 1.
     * `nextId(size)` silme sonrası var olan bir numarayı tekrar üretiyordu.
     */
    fun nextId(existing: Collection<Complaint>): String {
        val max = existing.mapNotNull { it.id.removePrefix("S-").toIntOrNull() }.maxOrNull() ?: existing.size
        return "S-" + (max + 1).toString().padStart(4, '0')
    }

    /** Başvuru oluştur. Boş başlık/ayrıntı reddedilir. */
    fun submit(
        reporter: CitizenId,
        category: ComplaintCategory,
        severity: ComplaintSeverity,
        title: String,
        detail: String,
        against: String? = null,
        roomId: RoomId? = null,
        now: Instant = Instant.now(),
        id: String? = null,
        requireDetail: Boolean = true,
    ): Outcome<Complaint> {
        if (title.isBlank()) return err("COMPLAINT_NO_TITLE", "şikayet başlığı boş olamaz")
        if (requireDetail && detail.isBlank()) return err("COMPLAINT_NO_DETAIL", "şikayet ayrıntısı boş olamaz (ne oldu, nerede, ne zaman)")
        val c = Complaint(
            id = id ?: "S-${now.toEpochMilli()}",
            reporter = reporter,
            against = against,
            category = category,
            severity = severity,
            title = title.trim(),
            detail = detail.trim(),
            roomId = roomId,
            createdAt = now,
        )
        return Outcome.Ok(c)
    }

    private fun move(c: Complaint, to: ComplaintStatus, by: String, note: String, now: Instant): Outcome<Complaint> {
        if (!canTransition(c.status, to)) {
            return err("COMPLAINT_BAD_TRANSITION", "${c.id}: ${c.status} → $to geçişi yok")
        }
        if (note.isBlank()) return err("COMPLAINT_NO_NOTE", "${c.id}: geçiş notu boş olamaz")
        return Outcome.Ok(
            c.copy(
                status = to,
                updatedAt = now,
                timeline = c.timeline + ComplaintStep(now, to, note.trim(), by),
            )
        )
    }

    fun triage(c: Complaint, by: String, note: String, newSeverity: ComplaintSeverity? = null, now: Instant = Instant.now()): Outcome<Complaint> {
        val r = move(c, ComplaintStatus.TRIAGED, by, note, now)
        return if (r is Outcome.Ok && newSeverity != null) Outcome.Ok(r.value.copy(severity = newSeverity)) else r
    }

    fun assign(c: Complaint, assignee: CitizenId, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> {
        val r = move(c, ComplaintStatus.ASSIGNED, by, note, now)
        return if (r is Outcome.Ok) Outcome.Ok(r.value.copy(assignedTo = assignee)) else r
    }

    fun startReview(c: Complaint, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> =
        move(c, ComplaintStatus.IN_REVIEW, by, note, now)

    fun escalate(c: Complaint, by: String, note: String, now: Instant = Instant.now()): Outcome<Complaint> =
        move(c, ComplaintStatus.ESCALATED, by, note, now)

    /** Çözüm: `resolution` zorunlu ve boş olamaz. */
    fun resolve(c: Complaint, by: String, resolution: String, now: Instant = Instant.now()): Outcome<Complaint> {
        if (resolution.isBlank()) return err("COMPLAINT_NO_RESOLUTION", "${c.id}: çözüm metni boş olamaz")
        val r = move(c, ComplaintStatus.RESOLVED, by, "çözüldü: ${resolution.trim()}", now)
        return if (r is Outcome.Ok) Outcome.Ok(r.value.copy(resolution = resolution.trim())) else r
    }

    fun reject(c: Complaint, by: String, reason: String, now: Instant = Instant.now()): Outcome<Complaint> {
        if (reason.isBlank()) return err("COMPLAINT_NO_REASON", "${c.id}: ret gerekçesi boş olamaz")
        val r = move(c, ComplaintStatus.REJECTED, by, "reddedildi: ${reason.trim()}", now)
        return if (r is Outcome.Ok) Outcome.Ok(r.value.copy(resolution = reason.trim())) else r
    }

    fun filter(list: List<Complaint>, status: ComplaintStatus? = null, category: ComplaintCategory? = null, reporter: CitizenId? = null): List<Complaint> =
        list.filter {
            (status == null || it.status == status) &&
                (category == null || it.category == category) &&
                (reporter == null || it.reporter == reporter)
        }

    fun stats(list: List<Complaint>, now: Instant = Instant.now()): ComplaintStats {
        val closed = list.mapNotNull { it.resolveMillis() }
        return ComplaintStats(
            total = list.size,
            open = list.count { it.open },
            byStatus = ComplaintStatus.entries.associateWith { s -> list.count { it.status == s } }.filterValues { it > 0 },
            byCategory = ComplaintCategory.entries.associateWith { cat -> list.count { it.category == cat } }.filterValues { it > 0 },
            bySeverity = ComplaintSeverity.entries.associateWith { sev -> list.count { it.severity == sev } }.filterValues { it > 0 },
            avgCloseMillis = if (closed.isEmpty()) null else closed.sum() / closed.size,
        )
    }

    /** Uzun süre açık kalan şikayetler (eşik aşıldı). Süre ölçülebilir, tahmin yok. */
    fun overdue(list: List<Complaint>, thresholdMillis: Long = 48L * 3600_000, now: Instant = Instant.now()): List<Complaint> =
        list.filter { it.open && it.ageMillis(now) > thresholdMillis }

    fun validate(c: Complaint): List<String> {
        val bad = mutableListOf<String>()
        if (c.id.isBlank()) bad += "şikayet id boş"
        if (c.title.isBlank()) bad += "${c.id}: başlık boş"
        if (c.detail.isBlank()) bad += "${c.id}: ayrıntı boş"
        if (c.timeline.isEmpty()) bad += "${c.id}: zaman çizelgesi boş"
        if (c.timeline.lastOrNull()?.status != c.status) bad += "${c.id}: son adımın durumu (${c.timeline.lastOrNull()?.status}) kayıtla (${c.status}) uyuşmuyor"
        if (c.status == ComplaintStatus.RESOLVED && c.resolution.isNullOrBlank()) bad += "${c.id}: çözülmüş ama çözüm metni yok"
        if (c.status == ComplaintStatus.ASSIGNED && c.assignedTo == null) bad += "${c.id}: atanmış ama sorumlu yok"
        return bad
    }
}
