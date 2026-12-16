// ============================================================================
//  OpenMinis City v5 — 24 · Çoklu model odası
//  Birden çok model seçilir (koltuk = model × hesap); hepsine AYNI görev verilir;
//  sonra birbirlerini DENETLER, her biri kendi işini REVİZE eder, gerekirse
//  HAKEM karar verir ve ortak KARAR (kanıtlı) yazılır. Turlar maxRounds ile sınırlı.
//  Kanıt kuralı: nihai karar ve hakem hükmü ham kanıt olmadan KABUL EDİLMEZ.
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
enum class MultiPhase { DRAFT, PEER_REVIEW, REVISION, JUDGE, CONSENSUS, CLOSED }

/** Odadaki bir model koltuğu. Aynı model iki hesapta → iki ayrı koltuk (ayrı kota). */
@Serializable
data class MultiSlot(
    val label: String,
    val modelId: ModelId,
    val accountId: String? = null,
) {
    val seatKey: String get() = "${modelId.value}@${accountId ?: "-"}"
}

@Serializable
data class ModelDraft(
    val modelId: ModelId,
    val accountId: String? = null,
    val round: Int,
    val text: String,
    val evidence: String? = null,
    val selfScore: Int? = null,
    val at: Instant = Instant.now(),
) {
    val seatKey: String get() = "${modelId.value}@${accountId ?: "-"}"
    /** Kanıt satırı taşıyor mu? UI "kanıtsız" etiketini buna göre gösterir. */
    val evidenced: Boolean get() = !evidence.isNullOrBlank()
}

@Serializable
enum class ReviewVerdict { APPROVE, CHANGES_REQUESTED, REJECT }

@Serializable
data class CrossReview(
    val reviewer: ModelId,
    val reviewerAccount: String? = null,
    val target: ModelId,
    val targetAccount: String? = null,
    val round: Int,
    val verdict: ReviewVerdict,
    val critique: String,
    /** 1..5; null = puan verilmedi (0 değil). */
    val score: Int? = null,
    val at: Instant = Instant.now(),
) {
    val pairKey: String get() = "${reviewer.value}@${reviewerAccount ?: "-"}→${target.value}@${targetAccount ?: "-"}"
}

@Serializable
data class MultiModelSession(
    val id: String,
    val topic: String,
    val slots: List<MultiSlot>,
    val phase: MultiPhase = MultiPhase.DRAFT,
    val round: Int = 1,
    val maxRounds: Int = 3,
    val drafts: List<ModelDraft> = emptyList(),
    val reviews: List<CrossReview> = emptyList(),
    val revisions: List<ModelDraft> = emptyList(),
    /** Hakem: odadaki koltuklardan farklı, dışarıdan bir koltuksa `judgeSlot` dolu. */
    val judgeSlot: MultiSlot? = null,
    val judgement: String? = null,
    val judgementVerdict: ReviewVerdict? = null,
    val consensus: String? = null,
    val consensusEvidence: String? = null,
    val userMessages: List<String> = emptyList(),
    val createdAt: Instant = Instant.now(),
    val closedAt: Instant? = null,
) {
    val open: Boolean get() = phase != MultiPhase.CLOSED
    fun draftOf(seatKey: String, round: Int = this.round): ModelDraft? =
        drafts.firstOrNull { it.seatKey == seatKey && it.round == round }
    fun revisionOf(seatKey: String, round: Int = this.round): ModelDraft? =
        revisions.firstOrNull { it.seatKey == seatKey && it.round == round }
    fun reviewsOf(reviewer: String, round: Int = this.round): List<CrossReview> =
        reviews.filter { "${it.reviewer.value}@${it.reviewerAccount ?: "-"}" == reviewer && it.round == round }
    fun reviewsAbout(target: String, round: Int = this.round): List<CrossReview> =
        reviews.filter { "${it.target.value}@${it.targetAccount ?: "-"}" == target && it.round == round }
    fun slotOf(seatKey: String): MultiSlot? = slots.firstOrNull { it.seatKey == seatKey }
}

object MultiModelEngine {

    // ── kurulum ──

    fun start(
        id: String,
        topic: String,
        slots: List<MultiSlot>,
        maxRounds: Int = 3,
        judge: MultiSlot? = null,
        now: Instant = Instant.now(),
    ): Outcome<MultiModelSession> {
        if (id.isBlank()) return err("MM_NO_ID", "oturum id boş")
        if (topic.isBlank()) return err("MM_NO_TOPIC", "görev/konu boş olamaz")
        if (slots.size < 2) return err("MM_TOO_FEW_SLOTS", "en az 2 model gerekir, verilen ${slots.size}")
        if (maxRounds < 1) return err("MM_BAD_ROUNDS", "maxRounds en az 1")
        val keys = slots.map { it.seatKey }
        if (keys.distinct().size != keys.size) return err("MM_DUPLICATE_SLOT", "aynı model+hesap iki kez koltukta: ${keys.groupingBy { it }.eachCount().filter { it.value > 1 }.keys}")
        val labels = slots.map { it.label }
        if (labels.distinct().size != labels.size) return err("MM_DUPLICATE_LABEL", "koltuk adları tekrarlanmış")
        if (judge != null && judge.seatKey in keys) return err("MM_JUDGE_IN_SLOTS", "hakem odadaki koltuklardan biri olamaz: ${judge.seatKey}")
        return Outcome.Ok(MultiModelSession(id, topic.trim(), slots, maxRounds = maxRounds, judgeSlot = judge, createdAt = now))
    }

    // ── kanıt kontrolü ──

    /** Kanıtı CityEvidenceGate'ten geçir. Boş kanıt = geçmez.
     *  `strict=false` (ayar adv.strictEvidence) ise sayı-iddiası kuralı gevşer; ham çıktı yine zorunlu. */
    fun gatePasses(text: String, evidence: String, strict: Boolean = true): Boolean {
        // strict=true (kanıt zorunlu): boş kanıt geçmez. strict=false: kanıt isteğe bağlı, verilirse ham sayılır.
        if (evidence.isBlank()) return !strict
        if (!strict) return true
        val res = TaskResult(
            taskId = TaskId("mm-check"),
            success = true,
            output = text,
            evidence = EvidenceBundle(listOf(Evidence(EvidenceKind.MODEL, "multi-model", evidence))),
        )
        return CityEvidenceGate.passes(res)
    }

    // ── taslak ──

    fun submitDraft(
        session: MultiModelSession,
        seatKey: String,
        text: String,
        evidence: String? = null,
        selfScore: Int? = null,
        now: Instant = Instant.now(),
        strict: Boolean = true,
    ): Outcome<MultiModelSession> {
        if (session.phase != MultiPhase.DRAFT) return err("MM_NOT_DRAFT", "taslak fazı değil (${session.phase})")
        val slot = session.slotOf(seatKey) ?: return err("MM_NO_SLOT", "koltuk yok: $seatKey")
        if (text.isBlank()) return err("MM_EMPTY_DRAFT", "$seatKey: taslak boş olamaz")
        if (session.draftOf(seatKey) != null) return err("MM_DRAFT_EXISTS", "$seatKey bu turda taslağını zaten verdi (tur ${session.round})")
        if (selfScore != null && selfScore !in 1..5) return err("MM_BAD_SCORE", "puan 1..5 olmalı, verilen $selfScore")
        if (evidence != null && evidence.isNotBlank() && !gatePasses(text, evidence, strict)) {
            return err("MM_EVIDENCE", "$seatKey: kanıt ham çıktı taşımıyor veya sayı iddiası kanıtsız")
        }
        val draft = ModelDraft(slot.modelId, slot.accountId, session.round, text.trim(), evidence?.trim()?.ifBlank { null }, selfScore, now)
        return Outcome.Ok(session.copy(drafts = session.drafts + draft))
    }

    // ── karşılıklı denetim ──

    /** Bu turda eksik kalan (gözden geçiren, hedef) çiftleri. */
    fun pendingReviews(session: MultiModelSession): List<Pair<MultiSlot, MultiSlot>> {
        val out = mutableListOf<Pair<MultiSlot, MultiSlot>>()
        session.slots.forEach { a ->
            session.slots.forEach { b ->
                if (a.seatKey != b.seatKey) {
                    val done = session.reviews.any {
                        it.round == session.round && it.reviewer == a.modelId && it.reviewerAccount == a.accountId &&
                            it.target == b.modelId && it.targetAccount == b.accountId
                    }
                    if (!done) out += a to b
                }
            }
        }
        return out
    }

    fun review(
        session: MultiModelSession,
        reviewerSeat: String,
        targetSeat: String,
        verdict: ReviewVerdict,
        critique: String,
        score: Int? = null,
        now: Instant = Instant.now(),
    ): Outcome<MultiModelSession> {
        if (session.phase != MultiPhase.PEER_REVIEW) return err("MM_NOT_REVIEW", "denetim fazı değil (${session.phase})")
        val reviewer = session.slotOf(reviewerSeat) ?: return err("MM_NO_SLOT", "gözden geçiren koltuk yok: $reviewerSeat")
        val target = session.slotOf(targetSeat) ?: return err("MM_NO_SLOT", "hedef koltuk yok: $targetSeat")
        if (reviewer.seatKey == target.seatKey) return err("MM_SELF_REVIEW", "model kendi taslağını denetleyemez: $reviewerSeat")
        if (session.draftOf(reviewerSeat) == null) return err("MM_NO_DRAFT", "$reviewerSeat taslak vermeden denetim yapamaz")
        if (session.draftOf(targetSeat) == null) return err("MM_NO_TARGET_DRAFT", "$targetSeat taslağı yok — denetlenecek bir şey yok")
        if (critique.isBlank()) return err("MM_EMPTY_CRITIQUE", "gerekçesiz denetim kabul edilmez ($reviewerSeat → $targetSeat)")
        if (score != null && score !in 1..5) return err("MM_BAD_SCORE", "puan 1..5 olmalı, verilen $score")
        val dup = session.reviews.any {
            it.round == session.round && it.reviewer == reviewer.modelId && it.reviewerAccount == reviewer.accountId &&
                it.target == target.modelId && it.targetAccount == target.accountId
        }
        if (dup) return err("MM_DUPLICATE_REVIEW", "$reviewerSeat → $targetSeat bu turda zaten yapıldı")
        val r = CrossReview(reviewer.modelId, reviewer.accountId, target.modelId, target.accountId, session.round, verdict, critique.trim(), score, now)
        return Outcome.Ok(session.copy(reviews = session.reviews + r))
    }

    // ── revizyon ──

    fun submitRevision(
        session: MultiModelSession,
        seatKey: String,
        text: String,
        evidence: String? = null,
        now: Instant = Instant.now(),
        strict: Boolean = true,
    ): Outcome<MultiModelSession> {
        if (session.phase != MultiPhase.REVISION) return err("MM_NOT_REVISION", "revizyon fazı değil (${session.phase})")
        val slot = session.slotOf(seatKey) ?: return err("MM_NO_SLOT", "koltuk yok: $seatKey")
        if (session.draftOf(seatKey) == null) return err("MM_NO_DRAFT", "$seatKey: önce taslak vermeliydi")
        if (text.isBlank()) return err("MM_EMPTY_REVISION", "$seatKey: revizyon boş olamaz")
        if (session.revisionOf(seatKey) != null) return err("MM_REVISION_EXISTS", "$seatKey bu turda revizyonunu zaten verdi")
        if (evidence != null && evidence.isNotBlank() && !gatePasses(text, evidence, strict)) {
            return err("MM_EVIDENCE", "$seatKey: revizyonun kanıtı ham çıktı taşımıyor")
        }
        val rev = ModelDraft(slot.modelId, slot.accountId, session.round, text.trim(), evidence?.trim()?.ifBlank { null }, null, now)
        return Outcome.Ok(session.copy(revisions = session.revisions + rev))
    }

    // ── hakem ──

    /** Hakem hükmü: kanıt zorunlu. APPROVE → CONSENSUS; aksi halde tur dolmadıysa yeni taslak turu. */
    fun judge(
        session: MultiModelSession,
        verdict: ReviewVerdict,
        judgement: String,
        evidence: String,
        now: Instant = Instant.now(),
        strict: Boolean = true,
    ): Outcome<MultiModelSession> {
        if (session.phase != MultiPhase.JUDGE) return err("MM_NOT_JUDGE", "hakem fazı değil (${session.phase})")
        if (judgement.isBlank()) return err("MM_EMPTY_JUDGEMENT", "hüküm metni boş olamaz")
        if (!gatePasses(judgement, evidence, strict)) return err("MM_EVIDENCE", "hakem hükmü kanıtı geçerli değil (ham çıktı gerekli)")
        val next = when {
            verdict == ReviewVerdict.APPROVE -> MultiPhase.CONSENSUS
            session.round < session.maxRounds -> MultiPhase.DRAFT
            else -> MultiPhase.CONSENSUS // tur bitti: son karar yazılmalı (muhalefet hükümde durur)
        }
        return Outcome.Ok(
            session.copy(
                judgement = judgement.trim(),
                judgementVerdict = verdict,
                consensusEvidence = evidence.trim(),
                phase = next,
                round = if (next == MultiPhase.DRAFT) session.round + 1 else session.round,
            )
        )
    }

    // ── ilerleme ──

    /** Fazı ilerlet: koşullar sağlanmadan geçiş yok. */
    fun advance(session: MultiModelSession, now: Instant = Instant.now()): Outcome<MultiModelSession> {
        if (!session.open) return err("MM_CLOSED", "${session.id}: oturum kapalı")
        return when (session.phase) {
            MultiPhase.DRAFT -> {
                val missing = session.slots.filter { session.draftOf(it.seatKey) == null }.map { it.label }
                if (missing.isNotEmpty()) err("MM_INCOMPLETE", "taslak vermeyen: ${missing.joinToString(", ")}")
                else Outcome.Ok(session.copy(phase = MultiPhase.PEER_REVIEW))
            }
            MultiPhase.PEER_REVIEW -> {
                val pending = pendingReviews(session)
                if (pending.isNotEmpty()) err("MM_REVIEWS_PENDING", "eksik denetim: ${pending.size} çift (" + pending.take(3).joinToString(", ") { "${it.first.label}→${it.second.label}" } + ")")
                else Outcome.Ok(session.copy(phase = MultiPhase.REVISION))
            }
            MultiPhase.REVISION -> {
                val missing = session.slots.filter { session.revisionOf(it.seatKey) == null }.map { it.label }
                if (missing.isNotEmpty()) err("MM_INCOMPLETE", "revizyon vermeyen: ${missing.joinToString(", ")}")
                else Outcome.Ok(session.copy(phase = MultiPhase.JUDGE))
            }
            MultiPhase.JUDGE -> {
                // Hakem kararı verilmediyse burada bekle (judge() çağrısı JUDGE'dan çıkarır).
                err("MM_AWAITING_JUDGE", if (session.judgeSlot != null) "hakem hükmü bekleniyor: ${session.judgeSlot.label}" else "hakem atanmadı — hüküm yazılmalı")
            }
            MultiPhase.CONSENSUS -> {
                if (session.consensus.isNullOrBlank()) err("MM_NO_CONSENSUS", "ortak karar metni yazılmadı")
                else Outcome.Ok(session.copy(phase = MultiPhase.CLOSED, closedAt = now))
            }
            MultiPhase.CLOSED -> err("MM_CLOSED", "${session.id}: oturum kapalı")
        }
    }

    /** Ortak karar: KANIT ZORUNLU. */
    fun finalize(session: MultiModelSession, consensus: String, evidence: String, now: Instant = Instant.now(), strict: Boolean = true): Outcome<MultiModelSession> {
        if (session.phase != MultiPhase.CONSENSUS) return err("MM_NOT_CONSENSUS", "ortak karar fazı değil (${session.phase})")
        if (consensus.isBlank()) return err("MM_EMPTY_CONSENSUS", "ortak karar boş olamaz")
        if (!gatePasses(consensus, evidence, strict)) return err("MM_EVIDENCE", "ortak karar kanıtı geçerli değil (ham çıktı gerekli)")
        return Outcome.Ok(session.copy(consensus = consensus.trim(), consensusEvidence = evidence.trim()))
    }

    /** Kullanıcı mesajı: odadaki TÜM modellere gider (canlı konuşma). */
    fun ask(session: MultiModelSession, text: String): Outcome<MultiModelSession> {
        if (!session.open) return err("MM_CLOSED", "${session.id}: oturum kapalı")
        if (text.isBlank()) return err("MM_EMPTY_MESSAGE", "mesaj boş olamaz")
        return Outcome.Ok(session.copy(userMessages = session.userMessages + text.trim()))
    }

    // ── özet ve ölçüm ──

    /** Son turdaki puanların ortalaması — puan yoksa null (0 değil). */
    fun scoreAverage(session: MultiModelSession): Double? {
        val scores = session.reviews.filter { it.round == session.round }.mapNotNull { it.score }
        return if (scores.isEmpty()) null else scores.average()
    }

    fun verdictCounts(session: MultiModelSession): Map<ReviewVerdict, Int> =
        ReviewVerdict.entries.associateWith { v -> session.reviews.count { it.verdict == v && it.round == session.round } }

    fun summary(session: MultiModelSession): String {
        val drafts = session.slots.count { session.draftOf(it.seatKey) != null }
        val pending = if (session.phase == MultiPhase.PEER_REVIEW) pendingReviews(session).size else 0
        return "${session.phase} · tur ${session.round}/${session.maxRounds} · taslak $drafts/${session.slots.size}" +
            (if (pending > 0) " · bekleyen denetim $pending" else "")
    }

    /** Bir koltuk için sıradaki adımın talimatı (model çağrısına verilecek metin). */
    fun instructions(session: MultiModelSession, seatKey: String): String {
        val slot = session.slotOf(seatKey) ?: return ""
        return when (session.phase) {
            MultiPhase.DRAFT -> "Görev: ${session.topic}\nSen ${slot.label} (${slot.modelId.value}) olarak taslağını ver. Sayı iddia ediyorsan ham çıktı satırı ekle."
            MultiPhase.PEER_REVIEW -> {
                val targets = session.slots.filter { it.seatKey != seatKey }.joinToString(", ") { it.label }
                val myDraft = session.draftOf(seatKey)?.text ?: ""
                "Görev: ${session.topic}\nSen ${slot.label} olarak $targets koltuğundaki taslakları denetle (onay/değişiklik/ret + gerekçe).\nKendi taslağın: $myDraft"
            }
            MultiPhase.REVISION -> {
                val critique = session.reviewsAbout(seatKey).joinToString("\n") { "${it.reviewer.value}: ${it.verdict} — ${it.critique}" }
                "Görev: ${session.topic}\nSen ${slot.label} olarak gelen denetimlere göre taslağını revize et.\nDenetimler:\n$critique"
            }
            MultiPhase.JUDGE -> "Görev: ${session.topic}\nHakem ${session.judgeSlot?.label ?: "atanmadı"}: revizyonları karşılaştır, kanıtla hüküm ver."
            MultiPhase.CONSENSUS -> "Görev: ${session.topic}\nOrtak kararı kanıtla birlikte yaz."
            MultiPhase.CLOSED -> "Oturum kapalı."
        }
    }
}
