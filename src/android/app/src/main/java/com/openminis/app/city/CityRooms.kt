// ============================================================================
//  OpenMinis City v5 — 23 · Odalar: Konsey · Tartışma · Planlama · Çift Beyin
//  Kural: her odanın bir PROTOKOLÜ vardır (faz sırası, konuşmacı, karar kuralı).
//  Fazlar tek tablodan ilerler; "olmayan sıçrama" yok. Karar olmadan kapanmaz.
//  Çoklu model odası ayrı dosyada (24-multimodel.kt) — aynı sözlüğü kullanır.
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class RoomKind { COUNCIL, DEBATE, PLANNING, DUAL_BRAIN }

@Serializable
enum class RoomPhase {
    PREPARING, OPENING, DISCUSSION, CROSS_EXAMINATION,
    PROPOSAL, CRITIQUE, REVISION, VOTING, SYNTHESIS, DECISION, CLOSED,
}

/** Odadaki tek koltuk. `label` konuşmacı adıdır ("Başkan", "Olumlu", "Öneren"...). */
@Serializable
data class RoomSeat(
    val label: String,
    val citizenId: CitizenId? = null,
    val modelId: ModelId? = null,
    /** Tartışma odasında taraf: "olumlu" / "olumsuz". Diğer odalarda null. */
    val stance: String? = null,
)

@Serializable
data class RoomTurn(
    val index: Int,
    val speaker: String,
    val phase: RoomPhase,
    val text: String,
    val evidence: String? = null,
    val at: Instant = Instant.now(),
)

@Serializable
enum class VoteChoice { YES, NO, ABSTAIN }

@Serializable
data class RoomVote(val voter: String, val choice: VoteChoice, val reason: String = "")

data class VoteTally(
    val yes: Int,
    val no: Int,
    val abstain: Int,
    val eligible: Int,
    val quorumMet: Boolean,
    /** Oylama yoksa null — 0 oy "reddedildi" değildir. */
    val passed: Boolean?,
) {
    val totalVotes: Int get() = yes + no + abstain
}

@Serializable
data class DeliberationRoom(
    val id: String,
    val kind: RoomKind,
    val title: String,
    val topic: String,
    val seats: List<RoomSeat>,
    val phase: RoomPhase = RoomPhase.PREPARING,
    val round: Int = 0,
    val maxRounds: Int = 3,
    val transcript: List<RoomTurn> = emptyList(),
    val votes: List<RoomVote> = emptyList(),
    val decision: String? = null,
    val createdAt: Instant = Instant.now(),
    val closedAt: Instant? = null,
) {
    val open: Boolean get() = phase != RoomPhase.CLOSED
    val seatLabels: List<String> get() = seats.map { it.label }
    fun hasSeat(label: String): Boolean = seats.any { it.label == label }
    fun turnsIn(phase: RoomPhase): List<RoomTurn> = transcript.filter { it.phase == phase }
    fun turnsOf(speaker: String, phase: RoomPhase): List<RoomTurn> = transcript.filter { it.speaker == speaker && it.phase == phase }
}

object RoomProtocol {

    fun kindTitle(kind: RoomKind): String = when (kind) {
        RoomKind.COUNCIL -> "Konsey Odası"
        RoomKind.DEBATE -> "Tartışma Odası"
        RoomKind.PLANNING -> "Planlama Odası"
        RoomKind.DUAL_BRAIN -> "Çift Beyin Odası"
    }

    fun minSeats(kind: RoomKind): Int = when (kind) {
        RoomKind.COUNCIL -> 2
        RoomKind.DEBATE -> 2
        RoomKind.PLANNING -> 1
        RoomKind.DUAL_BRAIN -> 2
    }

    /** Faz sırası — odanın protokolü. İleri atlama yok, tablo tek kaynak. */
    fun phases(kind: RoomKind): List<RoomPhase> = when (kind) {
        RoomKind.COUNCIL -> listOf(RoomPhase.OPENING, RoomPhase.DISCUSSION, RoomPhase.VOTING, RoomPhase.SYNTHESIS, RoomPhase.DECISION, RoomPhase.CLOSED)
        RoomKind.DEBATE -> listOf(RoomPhase.OPENING, RoomPhase.DISCUSSION, RoomPhase.CROSS_EXAMINATION, RoomPhase.SYNTHESIS, RoomPhase.DECISION, RoomPhase.CLOSED)
        RoomKind.PLANNING -> listOf(RoomPhase.OPENING, RoomPhase.DISCUSSION, RoomPhase.CROSS_EXAMINATION, RoomPhase.SYNTHESIS, RoomPhase.DECISION, RoomPhase.CLOSED)
        RoomKind.DUAL_BRAIN -> listOf(RoomPhase.OPENING, RoomPhase.PROPOSAL, RoomPhase.CRITIQUE, RoomPhase.REVISION, RoomPhase.DECISION, RoomPhase.CLOSED)
    }

    /** Oda kurulumunu doğrula. */
    fun validate(room: DeliberationRoom): List<String> {
        val bad = mutableListOf<String>()
        if (room.id.isBlank()) bad += "oda id boş"
        if (room.topic.isBlank()) bad += "${room.id}: konu boş"
        if (room.seats.size < minSeats(room.kind)) bad += "${room.id}: ${kindTitle(room.kind)} en az ${minSeats(room.kind)} koltuk ister, ${room.seats.size} var"
        val labels = room.seats.map { it.label }
        if (labels.distinct().size != labels.size) bad += "${room.id}: koltuk adları tekrarlanmış"
        if (room.kind == RoomKind.DEBATE) {
            val stances = room.seats.mapNotNull { it.stance }.toSet()
            if ("olumlu" !in stances || "olumsuz" !in stances) bad += "${room.id}: tartışma odası 'olumlu' ve 'olumsuz' taraf ister"
        }
        if (room.kind == RoomKind.DUAL_BRAIN && room.seats.size != 2) bad += "${room.id}: çift beyin tam 2 koltuk ister, ${room.seats.size} var"
        if (room.kind == RoomKind.COUNCIL && room.seats.none { it.label == "Başkan" }) bad += "${room.id}: konsey odasında 'Başkan' koltuğu yok"
        if (room.round < 0) bad += "${room.id}: tur negatif"
        if (room.maxRounds < 1) bad += "${room.id}: maxRounds en az 1"
        return bad
    }

    // ── oda kurma kısayolları ──

    fun council(id: String, title: String, topic: String, members: List<RoomSeat>, chair: RoomSeat, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val seats = listOf(chair) + members.filter { it.label != chair.label }
        val room = DeliberationRoom(id, RoomKind.COUNCIL, title, topic, seats, phase = RoomPhase.PREPARING, createdAt = now)
        val bad = validate(room)
        return if (bad.isEmpty()) Outcome.Ok(room) else err("ROOM_INVALID", bad.joinToString("; "))
    }

    fun debate(id: String, title: String, topic: String, affirmative: RoomSeat, negative: RoomSeat, judge: RoomSeat? = null, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val seats = listOf(affirmative.copy(stance = "olumlu"), negative.copy(stance = "olumsuz")) + listOfNotNull(judge)
        val room = DeliberationRoom(id, RoomKind.DEBATE, title, topic, seats, phase = RoomPhase.PREPARING, createdAt = now)
        val bad = validate(room)
        return if (bad.isEmpty()) Outcome.Ok(room) else err("ROOM_INVALID", bad.joinToString("; "))
    }

    fun planning(id: String, title: String, topic: String, planner: RoomSeat, reviewers: List<RoomSeat> = emptyList(), now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val seats = listOf(planner) + reviewers.filter { it.label != planner.label }
        val room = DeliberationRoom(id, RoomKind.PLANNING, title, topic, seats, phase = RoomPhase.PREPARING, createdAt = now)
        val bad = validate(room)
        return if (bad.isEmpty()) Outcome.Ok(room) else err("ROOM_INVALID", bad.joinToString("; "))
    }

    fun dualBrain(id: String, title: String, topic: String, proposer: RoomSeat, critic: RoomSeat, maxRounds: Int = 3, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val seats = listOf(proposer.copy(label = proposer.label.ifBlank { "Öneren" }), critic.copy(label = critic.label.ifBlank { "Eleştiren" }))
        val room = DeliberationRoom(id, RoomKind.DUAL_BRAIN, title, topic, seats, phase = RoomPhase.PREPARING, maxRounds = maxRounds, createdAt = now)
        val bad = validate(room)
        return if (bad.isEmpty()) Outcome.Ok(room) else err("ROOM_INVALID", bad.joinToString("; "))
    }

    /** Odanın toplantısını aç: PREPARING → OPENING. */
    fun open(room: DeliberationRoom, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        if (room.phase != RoomPhase.PREPARING) return err("ROOM_NOT_PREPARING", "${room.id}: oda zaten ${room.phase}")
        val bad = validate(room)
        if (bad.isNotEmpty()) return err("ROOM_INVALID", bad.joinToString("; "))
        return Outcome.Ok(room.copy(phase = RoomPhase.OPENING, round = maxOf(room.round, 1)))
    }

    /** Konuşma ekle: açık odada, boş olmayan metin, koltuğu olan konuşmacı. */
    fun speak(room: DeliberationRoom, speaker: String, text: String, evidence: String? = null, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        if (room.phase == RoomPhase.PREPARING) return err("ROOM_NOT_OPEN", "${room.id}: önce toplantı açılmalı")
        if (room.phase == RoomPhase.CLOSED) return err("ROOM_CLOSED", "${room.id}: oda kapalı")
        if (!room.hasSeat(speaker)) return err("ROOM_NO_SEAT", "${room.id}: '$speaker' koltuğu yok (koltuklar: ${room.seatLabels.joinToString(",")})")
        if (text.isBlank()) return err("ROOM_EMPTY_TURN", "${room.id}: boş konuşma kabul edilmez")
        val turn = RoomTurn(room.transcript.size, speaker, room.phase, text.trim(), evidence, now)
        return Outcome.Ok(room.copy(transcript = room.transcript + turn))
    }

    /** Bir fazı bitirebilmek için gereken koşul sağlandı mı? */
    fun phaseComplete(room: DeliberationRoom, quorumPercent: Int = 50): Pair<Boolean, String> {
        val seats = room.seats.size
        return when (room.phase) {
            RoomPhase.PREPARING -> true to ""
            RoomPhase.OPENING -> if (room.turnsIn(RoomPhase.OPENING).isNotEmpty()) true to "" else false to "açılış konuşması yok"
            RoomPhase.DISCUSSION -> {
                val missing = room.seats.filter { room.turnsOf(it.label, RoomPhase.DISCUSSION).isEmpty() }.map { it.label }
                if (missing.isEmpty()) true to "" else false to "henüz konuşmayan: ${missing.joinToString(", ")}"
            }
            RoomPhase.CROSS_EXAMINATION -> {
                val missing = room.seats.filter { room.turnsOf(it.label, RoomPhase.CROSS_EXAMINATION).isEmpty() }.map { it.label }
                if (missing.isEmpty()) true to "" else false to "çapraz sorguda konuşmayan: ${missing.joinToString(", ")}"
            }
            RoomPhase.PROPOSAL -> {
                val proposer = room.seats.first().label
                if (room.turnsOf(proposer, RoomPhase.PROPOSAL).isNotEmpty()) true to "" else false to "öneri ($proposer) henüz sunulmadı"
            }
            RoomPhase.CRITIQUE -> {
                val critic = room.seats.getOrNull(1)?.label ?: return false to "eleştiren koltuğu yok"
                if (room.turnsOf(critic, RoomPhase.CRITIQUE).isNotEmpty()) true to "" else false to "eleştiri ($critic) henüz yapılmadı"
            }
            RoomPhase.REVISION -> {
                val proposer = room.seats.first().label
                if (room.turnsOf(proposer, RoomPhase.REVISION).isNotEmpty()) true to "" else false to "gözden geçirilmiş öneri ($proposer) henüz sunulmadı"
            }
            RoomPhase.VOTING -> {
                val t = tally(room, quorumPercent)
                if (t.quorumMet) true to "" else false to "yetersayı yok: ${t.totalVotes}/${t.eligible} oy (eşik %$quorumPercent)"
            }
            RoomPhase.SYNTHESIS -> if (room.turnsIn(RoomPhase.SYNTHESIS).isNotEmpty()) true to "" else false to "sentez konuşması yok"
            RoomPhase.DECISION -> if (!room.decision.isNullOrBlank()) true to "" else false to "karar metni yok"
            RoomPhase.CLOSED -> true to ""
        }
    }

    /**
     * Bir sonraki faza geç. Çift beyin: REVISION'dan sonra tur dolmadıysa
     * CRITIQUE'e döner (round+1); dolduysa DECISION bekler (karar verilmeli).
     */
    fun advance(room: DeliberationRoom, quorumPercent: Int = 50, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        if (!room.open) return err("ROOM_CLOSED", "${room.id}: oda kapalı")
        if (room.phase == RoomPhase.PREPARING) return open(room, now)
        val (done, why) = phaseComplete(room, quorumPercent)
        if (!done) return err("ROOM_PHASE_INCOMPLETE", "${room.id} ${room.phase}: $why")

        if (room.kind == RoomKind.DUAL_BRAIN && room.phase == RoomPhase.REVISION) {
            return when {
                !room.decision.isNullOrBlank() -> Outcome.Ok(room.copy(phase = RoomPhase.DECISION))
                room.round < room.maxRounds -> Outcome.Ok(room.copy(phase = RoomPhase.CRITIQUE, round = room.round + 1))
                else -> err("ROOM_NEEDS_DECISION", "${room.id}: tur tavanı doldu, önce karar metni yazılmalı (decide)")
            }
        }

        val order = phases(room.kind)
        val idx = order.indexOf(room.phase)
        if (idx < 0 || idx >= order.lastIndex) return err("ROOM_TERMINAL", "${room.id}: ${room.phase} son faz")
        return Outcome.Ok(room.copy(phase = order[idx + 1]))
    }

    /** Oy ver: yalnız VOTING fazında, bir kez. */
    fun vote(room: DeliberationRoom, voter: String, choice: VoteChoice, reason: String = "", now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        if (room.phase != RoomPhase.VOTING) return err("ROOM_NOT_VOTING", "${room.id}: oylama fazında değil (${room.phase})")
        if (!room.hasSeat(voter)) return err("ROOM_NO_SEAT", "${room.id}: '$voter' koltuğu yok")
        if (room.votes.any { it.voter == voter }) return err("ROOM_DUPLICATE_VOTE", "${room.id}: '$voter' oyunu zaten vermiş")
        return Outcome.Ok(room.copy(votes = room.votes + RoomVote(voter, choice, reason)))
    }

    /** Oyları say. Yetersayı: oy veren / koltuk sayısı ≥ eşik. */
    fun tally(room: DeliberationRoom, quorumPercent: Int = 50): VoteTally {
        val yes = room.votes.count { it.choice == VoteChoice.YES }
        val no = room.votes.count { it.choice == VoteChoice.NO }
        val abstain = room.votes.count { it.choice == VoteChoice.ABSTAIN }
        val total = yes + no + abstain
        val eligible = room.seats.size
        val quorumMet = eligible > 0 && total * 100 >= quorumPercent * eligible
        val passed = if (total == 0) null else yes > no
        return VoteTally(yes, no, abstain, eligible, quorumMet, passed)
    }

    /** Karar metnini yaz (SYNTHESIS/DECISION; çift beyinde PROPOSAL/CRITIQUE/REVISION'da da uzlaşma için). */
    fun decide(room: DeliberationRoom, decision: String, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        val allowed = room.phase == RoomPhase.SYNTHESIS || room.phase == RoomPhase.DECISION ||
            (room.kind == RoomKind.DUAL_BRAIN && room.phase in setOf(RoomPhase.PROPOSAL, RoomPhase.CRITIQUE, RoomPhase.REVISION))
        if (!allowed) return err("ROOM_NOT_DECIDING", "${room.id}: karar ${room.phase} fazında yazılamaz")
        if (decision.isBlank()) return err("ROOM_EMPTY_DECISION", "${room.id}: karar metni boş olamaz")
        if (room.phase == RoomPhase.DECISION) return Outcome.Ok(room.copy(decision = decision.trim()))
        return Outcome.Ok(room.copy(decision = decision.trim(), phase = RoomPhase.DECISION))
    }

    /** Kapat: karar olmadan kapanmaz. */
    fun close(room: DeliberationRoom, now: Instant = Instant.now()): Outcome<DeliberationRoom> {
        if (!room.open) return err("ROOM_CLOSED", "${room.id}: oda zaten kapalı")
        if (room.phase != RoomPhase.DECISION) return err("ROOM_NOT_DECISION", "${room.id}: kapatmak için DECISION fazı gerekir (${room.phase})")
        if (room.decision.isNullOrBlank()) return err("ROOM_NO_DECISION", "${room.id}: karar metni yok — oda kapanmaz")
        return Outcome.Ok(room.copy(phase = RoomPhase.CLOSED, closedAt = now))
    }

    /** Tek bakışta özet (ekran başlığı için). */
    fun summary(room: DeliberationRoom): String {
        val open = if (room.open) "açık" else "kapalı"
        return "${kindTitle(room.kind)} · ${room.phase} · tur ${room.round}/${room.maxRounds} · $open"
    }
}
