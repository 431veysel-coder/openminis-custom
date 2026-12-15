package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember
import org.json.JSONObject

/** A run event, in the order it happened. This is what the panel renders. */
sealed class TeamEvent {
    data class Planned(val ledger: TaskLedger, val round: Int) : TeamEvent()
    data class Asked(val speaker: String, val instruction: String, val round: Int) : TeamEvent()
    data class Answered(val speaker: String, val result: String, val round: Int) : TeamEvent()
    data class Stalled(val stalls: Int, val why: String, val round: Int) : TeamEvent()
    data class Replanned(val round: Int) : TeamEvent()
    data class Verification(val verified: Boolean, val missing: List<String>) : TeamEvent()

    /**
     * [p21] İkinci ortağın plan denetimi. `valid = false` → gerekçesiz veto,
     * onay sayıldı ama günlüğe "geçersiz denetim" olarak yazıldı.
     */
    data class CoLeadReviewed(val reason: String, val valid: Boolean) : TeamEvent()
    data class Finished(val answer: String, val rejected: Boolean) : TeamEvent()
}

/** What a member produced. [artifacts] are paths/URLs the orchestrator may pass on. */
data class MemberResult(
    val summary: String,
    val artifacts: List<String> = emptyList(),
    val failed: Boolean = false,
)

/** A completed run. */
data class TeamOutcome(
    val answer: String,
    val satisfied: Boolean,
    val verified: Boolean,
    val rounds: Int,
    val stalls: Int,
    val replans: Int,
    val events: List<TeamEvent>,
    /** Set when the loop stopped on a limit rather than on success. */
    val stoppedBy: StopReason? = null,
) {
    enum class StopReason { ROUNDS, TIME, STALLS, NO_PLAN, ABORTED, BUDGET }
}

/**
 * The two seams the loop needs. Both are interfaces so the loop can be tested
 * with fakes, and so the Android implementations (an orchestrator model call, a
 * child agent job) can be swapped without touching the control flow.
 */
interface TeamOrchestrator {
    /** One orchestrator request. [json] asks for a JSON-shaped reply. */
    suspend fun ask(prompt: String, json: Boolean): String
}

interface TeamWorkerRunner {
    /** Runs [member] on [instruction]; must not throw — failures come back as [MemberResult.failed]. */
    suspend fun run(member: TeamMember, instruction: String, round: Int): MemberResult
}

/**
 * [MINIS-OZEL 11.4 S2] The run loop: Magentic-One's outer/inner split, with a
 * mandatory verification step and a hard budget.
 *
 * The shape, in one paragraph: fill the task ledger → inner loop asks the
 * orchestrator for a progress ledger → if satisfied, VERIFY, and if verification
 * fails feed the gaps back and continue → if stalled three times, rewrite the
 * task ledger → otherwise hand the instruction to the named member and put its
 * report where the next ledger can see it. Nothing else. Every "smart" addition
 * tried in the reference implementations (dynamic speaker weighting, learned
 * topologies) buys accuracy at a token cost this app cannot pay on a phone.
 *
 * The loop never throws for an orchestrator's bad reply: an unusable ledger is
 * retried [TeamBudget.maxLedgerRetries] times and then treated as a stall, which
 * re-plans. Failing the whole run because a model wrote prose around its JSON
 * would make a cheap orchestrator unusable; failing to notice would make a
 * looping run unbounded.
 */
class TeamLoop(
    private val orchestrator: TeamOrchestrator,
    private val runner: TeamWorkerRunner,
    private val budget: TeamBudget = TeamBudget(),
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * [g102 · 2026-12-07] Jeton tavanı. Ölçülen arıza: `RunLedger` konsey
     * yolunda vardı ama **handoff yolunda yoktu** — beş üyeli bir handoff
     * koşusu tavan olmadan istediği kadar jeton harcayabiliyordu.
     *
     * Ölçüm dürüst: `MemberResult` jeton taşımıyor, bu yüzden harcama
     * **tahmin** edilir (karakter/4). Tahmin olduğu raporda yazar;
     * ölçülmüş sayı gibi sunulmaz.
     */
    private val tokenCeiling: Int = com.openminis.app.agent.team.RunLedger.DEFAULT_CEILING,
    /**
     * [p21 · 2026-12-11] İkinci ortak. `null` = tek ortak (bugünkü davranış).
     *
     * **Sıra bilinçli olarak SONDA**: varsayılan değerli olsa bile araya
     * girmek, mevcut pozisyonel çağrıları kaydırır ve testler derlenmez
     * (yaşandı: CI `compileGithubDebugUnitTestKotlin` kırmızı, 12 hata).
     * Yeni parametre daima sona eklenir.
     */
    private val coOrchestrator: TeamOrchestrator? = null,
) {

    suspend fun run(
        teamName: String,
        members: List<TeamMember>,
        task: String,
        onEvent: (TeamEvent) -> Unit = {},
    ): TeamOutcome {
        val events = mutableListOf<TeamEvent>()
        fun emit(e: TeamEvent) {
            events += e
            onEvent(e)
        }

        if (members.isEmpty()) {
            val answer = "No members in this team, nothing was run."
            emit(TeamEvent.Finished(answer, rejected = true))
            return TeamOutcome(answer, false, false, 0, 0, 0, events, TeamOutcome.StopReason.NO_PLAN)
        }

        // [g101 · 2026-12-07] Aşama takibi — gerçek kontrol noktalarından.
        var pipe = com.openminis.app.agent.team.PipelineStore.begin(teamName, task)
        val startedAt = clock()
        val stallTracker = StallTracker(budget.maxStalls)
        val names = members.map { it.name }

        // ── Outer loop: the task ledger ───────────────────────────────────
        // [2026-12-14] Sebep taşınır: NO_PLAN tek başına teşhis değil.
        var planReason = ""
        val ilkDeneme = planTask(teamName, members, task)
        if (ilkDeneme.reason.isNotBlank()) planReason = ilkDeneme.reason
        var ledger = ilkDeneme.ledger ?: TaskLedger()
        // [p21] İkinci ortak planı denetler: gerekçeli veto yeniden planlatır,
        // gerekçesiz veto GEÇERSİZ sayılır (CoLeaders.Review.valid), tavan
        // aşılırsa plan yürür ama anlaşmazlık günlüğe düşer. Sonsuz tur yok.
        var dissent: String? = null
        if (coOrchestrator != null && ledger.plan.isNotEmpty()) {
            var reviewRound = 0
            while (true) {
                val review = reviewPlan(task, ledger)
                when (CoLeaders.nextAction(review, reviewRound)) {
                    CoLeaders.Action.PROCEED -> break
                    CoLeaders.Action.PROCEED_INVALID_REVIEW -> {
                        // Sessiz veto kayıp olmasın: "geçersiz denetim" yazılır.
                        emit(TeamEvent.CoLeadReviewed("", valid = false))
                        break
                    }
                    CoLeaders.Action.PROCEED_WITH_DISSENT -> {
                        dissent = review.reason
                        emit(TeamEvent.CoLeadReviewed(review.reason, valid = true))
                        break
                    }
                    CoLeaders.Action.REPLAN -> {
                        emit(TeamEvent.CoLeadReviewed(review.reason, valid = true))
                        val deneme = planTask(teamName, members, task)
                        val yeniden = deneme.ledger ?: break
                        if (deneme.reason.isNotBlank()) planReason = deneme.reason
                        if (yeniden.plan.isNotEmpty()) ledger = yeniden
                        reviewRound++
                    }
                }
            }
        }
        emit(TeamEvent.Planned(ledger, 0))
        if (ledger.plan.isEmpty()) {
            // A plan is not optional: without one the inner loop has nothing to
            // execute and every turn would be a fresh guess.
            // [2026-12-14] Sebep YAZILIR — "NO_PLAN" tek başına teşhis değil.
            val answer = "Plan üretilemedi: ${planReason.ifBlank { "sebep yazılmadı" }}.\n" +
                "Ekip kurulunda orkestratör modeli atanmış mı, sağlayıcı silinmiş mi " +
                "kontrol edin (Ekipler → ekip → Orkestratör)."
            emit(TeamEvent.Finished(answer, rejected = true))
            return TeamOutcome(answer, false, false, 0, 0, 0, events, TeamOutcome.StopReason.NO_PLAN)
        }

        pipe = com.openminis.app.agent.team.PipelineStore.plan(
            teamName, pipe, "plan: ${ledger.plan.size} adım",
        )

        val tokenLedger = com.openminis.app.agent.team.RunLedger(ceiling = tokenCeiling)

        var lastInstruction: String? = null
        var lastResult: String? = null
        var round = 0
        var stalls = 0
        var replans = 0
        var pendingVerification: List<String> = emptyList()

        while (round < budget.maxRounds) {
            if (clock() - startedAt > budget.maxMinutes * 60_000L) {
                val answer = lastResult ?: "Time budget reached before the task was finished."
                emit(TeamEvent.Finished(answer, rejected = true))
                return TeamOutcome(
                    answer, false, false, round, stalls, replans, events, TeamOutcome.StopReason.TIME,
                )
            }
            round++

            val prompt = TeamPrompts.progressLedger(
                task = task,
                ledger = ledger,
                members = members,
                lastInstruction = lastInstruction,
                lastResult = lastResult,
            )

            var progress: ProgressLedger? = null
            for (attempt in 1..budget.maxLedgerRetries) {
                val raw = runCatching { orchestrator.ask(prompt, json = true) }.getOrNull()
                progress = ProgressLedgerParser.parse(raw, names)
                if (progress != null) break
                if (attempt == budget.maxLedgerRetries) break
            }

            if (progress == null) {
                // Unusable ledger == no progress. Count it as a stall so the run
                // re-plans instead of repeating the same failed request forever.
                stalls++
                emit(TeamEvent.Stalled(stalls, "unusable progress ledger", round))
                if (stalls >= budget.maxStalls) {
                    replans++
                    ledger = replan(teamName, members, task, ledger, lastResult) ?: ledger
                    emit(TeamEvent.Replanned(round))
                    stalls = 0
                }
                continue
            }

            if (progress.satisfied.answer) {
                val deliverable = lastResult.orEmpty()
                val verification = verify(task, deliverable)
                emit(TeamEvent.Verification(verification.verified, verification.missing))
                // [g101] TEST aşaması = gerçek doğrulama. Doğrulanmadıysa FAILED
                // ve gerekçesi yazılır (Pipeline kuralı: gerekçesiz kırmızı yok).
                pipe = com.openminis.app.agent.team.PipelineStore.test(
                    teamName, pipe, verification.verified, verification.missing,
                )
                if (verification.verified) {
                    pipe = com.openminis.app.agent.team.PipelineStore.report(teamName, pipe, deliverable)
                    emit(TeamEvent.Finished(deliverable, rejected = false))
                    return TeamOutcome(
                        deliverable, true, true, round, stalls, replans, events,
                    )
                }
                // Verification failed: this is not a stall yet — the team gets a
                // targeted turn to close the named gaps (MAST FC3).
                pendingVerification = verification.missing
                lastInstruction = TeamPrompts.verificationFailure(verification.missing)
                lastResult = deliverable
                val next = progress.nextSpeaker.ifBlank {
                    ledger.plan.lastOrNull()?.assignee ?: names.first()
                }
                val member = members.firstOrNull { it.name.equals(next, ignoreCase = true) }
                    ?: members.first()
                val result = runner.run(member, lastInstruction.orEmpty(), round)
                // [2026-12-15] SERT SAVUNMA: sayı iddiası olup ham kanıtı
                // olmayan sonuç "kanıtsız" damgalanır. Ölçülen arıza:
                // gerçek 101 iken üye "Command 2: 9" yazdı ve
                // "pipeline is ready for release" dedi. Prompt kuralı
                // yumuşak savunmaydı; bu kapı sert.
                lastResult = MemberEvidence.stamp(
                    result.summary.ifBlank { "(no output)" }, round,
                )
                emit(TeamEvent.Answered(member.name, lastResult, round))
                continue
            }

            val replanNow = stallTracker.after(progress)
            stalls = maxOf(stalls, stallTracker.lastDecisionCount)
            if (replanNow) {
                emit(
                    TeamEvent.Stalled(
                        stallTracker.lastDecisionCount,
                        progress.progress.reason.ifBlank { progress.inLoop.reason },
                        round,
                    ),
                )
                replans++
                ledger = replan(teamName, members, task, ledger, lastResult) ?: ledger
                if (ledger.plan.isEmpty()) {
                    val answer = lastResult ?: "Re-planning produced no steps; stopping."
                    emit(TeamEvent.Finished(answer, rejected = true))
                    return TeamOutcome(
                        answer, false, false, round, budget.maxStalls, replans, events,
                        TeamOutcome.StopReason.NO_PLAN,
                    )
                }
                emit(TeamEvent.Replanned(round))
                lastInstruction = null
                continue
            }
            val instruction = progress.instruction
            val member = members.first { it.name.equals(progress.nextSpeaker, ignoreCase = true) }
            // Give the member the verification gaps when there are any: repeating
            // the original instruction after a failed check produces the same
            // answer that just failed it.
            val effective = if (pendingVerification.isEmpty()) {
                instruction
            } else {
                instruction + "\n\n" + TeamPrompts.verificationFailure(pendingVerification)
            }
            pendingVerification = emptyList()

            emit(TeamEvent.Asked(member.name, effective, round))
            val result = runner.run(member, effective, round)
            lastInstruction = effective
            // [2026-12-15] Aynı denetim ana yürütme yolunda da geçerli.
            lastResult = MemberEvidence.stamp(
                result.summary.ifBlank { "(no output)" }, round,
            )
            emit(TeamEvent.Answered(member.name, lastResult, round))
            // [g101] Gerçek kontrol noktası: bir üye turu çalıştı ve çıktı verdi.
            if (pipe.step(Pipeline.Stage.RESEARCH).status == Pipeline.Status.PENDING) {
                pipe = com.openminis.app.agent.team.PipelineStore.research(
                    teamName, pipe, "${member.name}: ${lastResult.take(80)}",
                )
            }
            pipe = com.openminis.app.agent.team.PipelineStore.code(
                teamName, pipe, "${member.name} · tur $round",
                skipped = false,
            )
            // [g102] Turun TAHMİNİ harcaması (girdi + çıktı, karakter/4):
            // MemberResult jeton taşımıyor, ölçülmüş sayı gibi sunulmaz.
            val decision = tokenLedger.charge(
                com.openminis.app.agent.team.RunLedger.Spend(
                    (effective.length + lastResult.length) / 4,
                    by = "${member.name} · tur $round",
                ),
            )
            if (decision.state == com.openminis.app.agent.team.RunLedger.State.WARN) {
                emit(TeamEvent.Stalled(0, "jeton uyarısı: ${tokenLedger.spent}/$tokenCeiling", round))
            }
            if (decision.state == com.openminis.app.agent.team.RunLedger.State.STOP) {
                emit(TeamEvent.Finished(lastResult, rejected = true))
                return TeamOutcome(
                    lastResult, false, false, round, stalls, replans, events, TeamOutcome.StopReason.BUDGET,
                )
            }
        }

        val answer = lastResult ?: "Round budget reached before the task was finished."
        emit(TeamEvent.Finished(answer, rejected = true))
        return TeamOutcome(
            answer, false, false, round, stalls, replans, events, TeamOutcome.StopReason.ROUNDS,
        )
    }

    // ── Outer loop ─────────────────────────────────────────────────────────

    /**
     * [p21] Ortak denetimi: plan maddelerini tek tek okur.
     *
     * Model "ONAY" ya da "RET: <gerekçe>" döner. Anlaşılamayan cevap **onay
     * değil** — `valid()` false olur ve geçersiz denetim olarak işaretlenir;
     * böylece sessiz Onay, okunmamış bir denetimi örtmez.
     */
    private suspend fun reviewPlan(task: String, ledger: TaskLedger): CoLeaders.Review {
        val co = coOrchestrator ?: return CoLeaders.Review(approved = true)
        val plan = ledger.plan.mapIndexed { i, step -> "${i + 1}. $step" }.joinToString("\n")
        val prompt = "GÖREV: $task\n\nPLAN:\n$plan\n\n" +
            "Bu plan görevi bitirir mi? Ölçülebilir mi? Eksikse RET yaz.\n" +
            "Yalnız şu iki biçimden biri: \"ONAY\" ya da \"RET: <tek cümle gerekçe>\""
        val raw = runCatching { co.ask(prompt, json = false) }.getOrNull()?.trim().orEmpty()
        val buyuk = raw.uppercase()
        return when {
            buyuk.startsWith("ONAY") || buyuk.contains("APPROVED") ->
                CoLeaders.Review(approved = true)
            buyuk.startsWith("RET") || buyuk.contains("REJECT") -> {
                val gerekce = raw.substringAfter(":", "").trim().ifBlank {
                    raw.removePrefix("RET").trim()
                }
                CoLeaders.Review(approved = false, reason = gerekce)
            }
            // Anlaşılamayan cevap onay SAYILMAZ ama veto da değil: geçersiz.
            else -> CoLeaders.Review(approved = false, reason = "")
        }
    }

    /** [2026-12-14] Plan eşleştirmesi için üye adı + rol anahtarı. */
    private fun uyeAdaylari(members: List<TeamMember>): List<PlanAssignee.Candidate> =
        members.map { PlanAssignee.Candidate(name = it.name, role = it.role) }

    /**
     * [2026-12-14] **Plan girişimi — sebebiyle.**
     *
     * ## Ölçülen arıza
     *
     * `runCatching { orchestrator.ask(...) }.getOrNull()` istisnayı **yutuyordu**.
     * Orkestratör modeli atanmamışsa, sağlayıcı silinmişse ya da anahtar
     * yoksa kullanıcı yalnız `NO_PLAN` görüyordu — hangi eksiklik olduğu
     * yazmıyordu. Kullanıcının şikâyeti tam bu: *"bazıları belli bir
     * eksiklikten dolayı hata görüyor"* — **hangi** eksiklik, görünmüyordu.
     *
     * Artık üç ayrı sebep ayrı yazılır:
     *   · model çağrısı patladı → istisna metni (`no usable model for…`)
     *   · model cevap verdi ama plan ayrıştırılamadı → ham cevabın ilk satırı
     *   · plan ayrıştı ama **boş** → "plan boş"
     */
    data class PlanAttempt(val ledger: TaskLedger?, val reason: String)

    private suspend fun planTask(teamName: String, members: List<TeamMember>, task: String): PlanAttempt {
        val prompt = TeamPrompts.taskLedger(teamName, members, task)
        var son = "plan üretilemedi"
        repeat(2) {
            val sonuc = runCatching { orchestrator.ask(prompt, json = true) }
            val raw = sonuc.getOrNull()
            if (raw == null) {
                // İstisna sebebi KORUNUR: "no usable model for the orchestrator",
                // "no credential for …" gibi metinler kullanıcıya lazım.
                son = "model çağrısı başarısız: " +
                    (sonuc.exceptionOrNull()?.message ?: "bilinmeyen hata")
                return@repeat
            }
            val parsed = TaskLedgerParser.parse(raw, members.map { it.name }, uyeAdaylari(members))
            if (parsed != null) {
                if (parsed.plan.isEmpty()) {
                    son = "model cevap verdi ama plan boş (0 adım)"
                }
                return PlanAttempt(parsed, if (parsed.plan.isEmpty()) son else "")
            }
            son = "plan ayrıştırılamadı — ham cevap: " +
                raw.trim().take(120).replace('\n', ' ')
        }
        return PlanAttempt(null, son)
    }

    private suspend fun replan(
        teamName: String,
        members: List<TeamMember>,
        task: String,
        previous: TaskLedger,
        lastResult: String?,
    ): TaskLedger? {
        val prompt = buildString {
            appendLine(TeamPrompts.taskLedger(teamName, members, task))
            appendLine()
            appendLine("The team is stuck. Previous plan:")
            previous.plan.forEach { appendLine("- [${it.assignee}] ${it.step}") }
            if (!lastResult.isNullOrBlank()) {
                appendLine("Last result: ${lastResult.take(2000)}")
            }
            appendLine()
            appendLine("Write a DIFFERENT plan that avoids what just failed. Keep known facts, correct wrong ones.")
        }
        repeat(2) {
            val raw = runCatching { orchestrator.ask(prompt, json = true) }.getOrNull()
            val parsed = TaskLedgerParser.parse(raw, members.map { it.name }, uyeAdaylari(members))
            if (parsed != null) return parsed
        }
        return null
    }

    private suspend fun verify(task: String, deliverable: String): Verification {
        if (deliverable.isBlank()) {
            return Verification(false, listOf("The team produced no deliverable."))
        }
        val raw = runCatching { orchestrator.ask(TeamPrompts.verification(task, deliverable), json = true) }
            .getOrNull()
        val json = ProgressLedgerParser.extractJsonObject(raw)
        val obj = json?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: return Verification(false, listOf("Verification answer was unreadable."))
        val verified = obj.optBoolean("verified", false)
        val missing = obj.optJSONArray("missing")?.let { arr ->
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        }.orEmpty()
        return Verification(verified, missing)
    }

    data class Verification(val verified: Boolean, val missing: List<String>)
}

/**
 * Parses the task ledger. Tolerant of the same sloppiness as the progress
 * ledger, plus one extra rule: a step assigned to a name that is not a member is
 * DROPPED rather than renamed. Silently reassigning work to whoever is first is
 * how a research step ends up executed by the shell agent.
 */
object TaskLedgerParser {

    /**
     * @param participants üye ADLARI (geriye uyum)
     * @param members tam üye listesi — [PlanAssignee] rol eşleştirmesi için.
     *   Verilmezse yalnız ada göre eşleşir (eski davranış).
     */
    fun parse(
        raw: String?,
        participants: List<String>,
        members: List<PlanAssignee.Candidate> = participants.map { PlanAssignee.Candidate(it) },
    ): TaskLedger? {
        val jsonText = ProgressLedgerParser.extractJsonObject(raw) ?: return null
        val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
        val plan = obj.optJSONArray("plan")?.let { arr ->
            (0 until arr.length()).mapNotNull { i ->
                val step = arr.optJSONObject(i) ?: return@mapNotNull null
                val text = step.optString("step").trim()
                if (text.isEmpty()) return@mapNotNull null
                val assignee = step.optString("assignee").trim()
                // [2026-12-14] Dört kademeli eşleştirme: ad → ad-içinde → rol →
                // tek-üye. Ölçülen arıza: model "engineer"/"A" yazınca eski
                // tek-kademeli eşleştirme hiçbir satırı bağlamıyordu ve plan
                // boş kalıp ekip NO_PLAN ile hiç başlamıyordu.
                val member = PlanAssignee.resolve(assignee, members)?.name
                    ?: return@mapNotNull null
                TaskLedger.PlanStep(step = text, assignee = member)
            }
        }.orEmpty()
        return TaskLedger(
            facts = strings(obj, "facts"),
            toLookUp = strings(obj, "to_look_up"),
            toDerive = strings(obj, "to_derive"),
            guesses = strings(obj, "guesses"),
            plan = plan.take(TaskLedger.maxSteps(participants.size)),
        )
    }

    private fun strings(obj: JSONObject, key: String): List<String> {
        val arr = obj.optJSONArray(key) ?: return emptyList()
        return (0 until arr.length()).mapNotNull { arr.optString(it).trim().takeIf { s -> s.isNotEmpty() } }
    }
}
