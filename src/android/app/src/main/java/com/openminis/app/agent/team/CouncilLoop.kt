package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File

/** What a member's model call actually returned. Parsing happens in the loop, not here. */
data class RawReply(
    val text: String,
    val tokens: Int = 0,
    /** Non-empty when the call failed outright; the member is then `absent`, never `uncertain`. */
    val failure: String = "",
)

/** The two seams the council needs from the device. Both interfaces: testable with fakes. */
interface CouncilModel {
    /** One request. [json] asks for a JSON-shaped reply; [maxTokens] bounds the cost. */
    suspend fun ask(prompt: String, json: Boolean, maxTokens: Int): String
}

interface CouncilMemberRunner {
    /** Runs [member] on [prompt]. Must not throw: failures come back as `RawReply.failure`. */
    suspend fun run(member: TeamMember, prompt: String, round: Int): RawReply
}

/**
 * [MINIS-OZEL 11.5 · 37037] The council loop — independent positions in, argued
 * report out.
 *
 * ## The shape, in one paragraph
 *
 * Every member answers alone. The chair folds those answers into one claim list.
 * [StanceMath] counts whether that list is settled. If it is not, each member
 * gets the condensed board and one more turn, and the loop counts again. When
 * the board settles, or the budget runs out, one model writes the report, and a
 * non-model check verifies the citations. That is all. There is no "should we
 * keep going?" question put to a model anywhere in this file, because that
 * question is the one every multi-agent loop gets wrong: it is answered by
 * whoever is winning.
 *
 * ## What is deliberately NOT here
 *
 * - **No re-planning.** A council has no plan to rewrite; its structure is the
 *   protocol. The handoff loop's stall/re-plan machinery stays in [TeamLoop].
 * - **No per-member retry inside a round.** A member that fails is `absent` and
 *   the round proceeds. Retrying one member while four wait is how a 2-minute
 *   round becomes a 12-minute one.
 * - **No catch of `kotlinx.coroutines.CancellationException`.** Cancellation
 *   propagates: the caller (the screen, or `team_run`) owns "stop and synthesise
 *   what we have", and swallowing it here would make the stop button unreliable.
 *
 * ## Budget accounting
 *
 * Tokens are summed from what providers report. When a provider reports nothing,
 * [estimateTokens] is used and the report says "tahmini" — a made-up precise
 * number is worse than an honest estimate, and the budget still has to work for
 * providers with no usage field.
 */
class CouncilLoop(
    private val model: CouncilModel,
    private val members: CouncilMemberRunner,
    private val budget: CouncilBudget = CouncilBudget(),
    private val clock: () -> Long = System::currentTimeMillis,
    /** Root for the report's path check; null in tests. */
    private val auditRoot: File? = null,
    /** Evidence already fetched by tools before the run (url → id map is built here). */
    private val initialEvidence: List<CitationAudit.Evidence> = emptyList(),
    /**
     * [37061] Called after every round's positions are in, before the chair.
     *
     * The loop deliberately knows nothing about browsers, shells or view models —
     * but something has to release the per-round resources, and the END of a
     * round is the only moment where nothing is mid-flight. Doing it here keeps
     * that knowledge out of a file that is otherwise pure control flow, and gives
     * 37062 (sub-agent budget) the same seam.
     */
    private val onRoundEnd: suspend (round: Int) -> Unit = {},
    /**
     * [F5] Kullanıcı ekseni. Her turun **başında** bir kez okunur.
     *
     * Neden tur başında: tur ortasında okunursa aynı turun üyeleri farklı
     * anlardaki notu görür ve "aynı brief, aynı tur" varsayımı bozulur —
     * o zaman "anlaşamadılar" cümlesi bir şey ifade etmez.
     *
     * Varsayılan boş: mevcut çağrı yerleri değişmez, davranış aynı kalır.
     */
    private val steer: () -> UserSteer.State = { UserSteer.State() },
    /**
     * [F6] Adım kapısı. `null` dönerse otomatik mod; sayı dönerse bu adımın
     * numarası (kayıtta "adım 7" yazar).
     *
     * Varsayılan `null` döndüren lambda: mevcut çağrı yerleri hiçbir şey
     * değiştirmeden otomatik modda kalır. Adım kapısı döngünün ORTASINDA bir
     * `suspend` noktası olduğu için ayrı bir parametre: iptal ve süreç ölümü
     * bu noktada doğru davranmalı (askıda kalan koşu, kayıtsız kaybolmamalı).
     */
    private val stepGate: suspend () -> Int? = { null },
) {

    suspend fun run(
        teamName: String,
        memberList: List<TeamMember>,
        task: String,
        deliverable: String = "",
        constraints: String = "",
        successCriteria: String = "",
        language: String? = null,
        /** [2026-12-05] Ekip tanımındaki kurallar; istemde aynen gider. */
        teamRules: List<String> = emptyList(),
        /**
         * [EYS · §6.4-6.7] Üyenin modeli için bağlam bütçesi. `null` = kapasite
         * bilinmiyor (çağıran o üyenin modelini çözemedi). Bilinmeyen değer
         * kısıtlamaz; bu yüzden varsayılan "yok".
         */
        budgetFor: (TeamMember) -> TeamContextBudget? = { null },
        onEvent: (CouncilEvent) -> Unit = {},
        /**
         * [2026-12-05] Sağlayıcı başına eşzamanlılık. Boş = yalnız dalga boyu.
         * Dolu ise dalga alt partilere bölünür: aynı sağlayıcıya limitinden
         * fazla paralel istek gitmez; hiçbir üye düşmez, sırası değişir.
         */
        providerLimits: Map<String, ProviderConcurrency.Limit> = emptyMap(),
        /** [2026-12-05] Başkanın gönderilebilir istem bütçesi (null = bilinmiyor). */
        chairUsableTokens: Int? = null,
    ): CouncilOutcome {
        // Başkan dosyası: üye başına pay + tür payı + toplam tavan. Taşan satır
        // silinmez, sayılır (sessiz kırpma yok). `run()` gövdesinde çünkü
        // başkan çağrısı burada; `runRound` yalnız dalgaları bekler.
        var dossier = ChairDossier(runKey = "kol")
        /**
         * [g39] Başkan üretemediğinde rapora giren **tek cümle**.
         * Sessiz yedek, "anlaşma neden 0" sorusunu cevapsız bırakırdı.
         */
        var chairFailureNote = ""
        var chairHandoffsLeft = MAX_CHAIR_HANDOFFS
        val events = mutableListOf<CouncilEvent>()
        fun emit(e: CouncilEvent) {
            // [37131 · Ofis] Damga TEK yerde basılır. Dokuz olay tipinin her
            // birine `System.currentTimeMillis()` yazmak, birini unutmak
            // demek — bu depoda "dört PRoot kurucusundan birini unutma" hatası
            // üç kez yaşandı. `stamp` ikinci çağrıda ilk damgayı korur.
            e.stamp()
            events += e
            onEvent(e)
        }

        val names = memberList.map { it.name }
        emit(CouncilEvent.Started(task, names, budget.waveSize))
        if (memberList.isEmpty()) {
            return CouncilOutcome(
                answer = "Konseyde üye yok.", verified = false, audit = null,
                consensus = Consensus(), rounds = 0, stoppedBy = CouncilStop.NO_POSITIONS,
                positions = emptyList(), matrix = ClaimMatrix(), tokensUsed = 0, events = events,
            )
        }

        val brief = CouncilPrompts.brief(
            task, deliverable, constraints, successCriteria, language, teamRules,
        )
        val evidence = initialEvidence.toMutableList()
        val usedEvidenceIds = mutableSetOf<String>().apply {
            addAll(initialEvidence.map { it.id })
        }

        val startedAt = clock()
        var tokens = 0
        // F8: koşu muhasebesi. Tavan bütçeden gelir — iki ayrı sayı (bütçe +
        // defter) tutmak "biri 250k dedi, öteki 80k'da uyardı" demek olurdu.
        val ledger = RunLedger(ceiling = budget.maxTokens)
        var tokenStopReason = ""
        var round = 0
        var streak = 0
        var previous: ClaimMatrix? = null
        var consensus = Consensus()
        var stop = CouncilStop.ROUNDS
        val allPositions = mutableListOf<Position>()
        var lastRoundPositions: List<Position> = emptyList()
        // [37051] Hand-overs, deduped: the same (to, title) asked for in round 2
        // and round 4 is one task, not two. A member restating a request is the
        // normal case, not a new one.
        val requestedTasks = LinkedHashMap<String, TaskRequest>()

        while (true) {
            // [F5] Kullanıcı ekseni turun BAŞINDA bir kez okunur: aynı turun
            // bütün üyeleri aynı notu görsün diye (tur ortasında okunursa
            // "aynı brief, aynı tur" varsayımı bozulur).
            val userNow = steer()
            // "Bir tur daha" tur planını büyütür; tavan yine `budget`ın
            // güvenlik sınırından geçer (MAX_ROUNDS_CAP).
            val roundCap = (budget.maxRounds + userNow.extraRounds)
                .coerceAtMost(CouncilBudget.MAX_ROUNDS_CAP)
            if (round >= roundCap) {
                stop = CouncilStop.ROUNDS
                break
            }
            if (clock() - startedAt > budget.maxMinutes * 60_000L) {
                stop = CouncilStop.TIME
                break
            }
            // F8: karar defterden. `tokens >= maxTokens` kontrolü aynı şeyi
            // yapıyordu ama **sebep cümlesi üretmiyordu**; defter cümleyi taşır.
            if (ledger.stopped) {
                stop = CouncilStop.TOKENS
                tokenStopReason = ledger.stopReason()
                break
            }
            // [F5] "Yeter, sentezle": sentezle bitir, "konsensüs" deme.
            // Tur artırılmadan ÖNCE okunur.
            if (userNow.stopRequested) {
                stop = CouncilStop.USER_STOPPED
                break
            }
            round++

            // Questions asked in the previous round, addressed to each member.
            val incoming = allPositions
                .filter { it.round == round - 1 }
                .flatMap { p -> p.questions }
            val byTarget = incoming.groupBy { it.to.lowercase() }
            emit(CouncilEvent.RoundStarted(round, incoming.size))

            val positions = runRound(
                memberList = memberList,
                brief = brief,
                round = round,
                matrix = previous,
                allPositions = allPositions,
                evidence = evidence,
                questionsFor = { member ->
                    byTarget[member.name.lowercase()].orEmpty()
                },
                steer = userNow,
                budgetFor = budgetFor,
                onContextPressure = { pressure -> emit(pressure) },
                providerLimits = providerLimits,
                onPosition = { position ->
                    if (!position.absent) {
                        registerEvidence(position, round, evidence, usedEvidenceIds)
                    }
                    emit(CouncilEvent.Positioned(
                        member = position.member,
                        claim = position.claim,
                        absent = position.absent,
                        // [37099c] Soru ve "bunu sen al" istekleri de yayılır:
                        // modelde vardılar, hiçbir yere yazılmıyorlardı.
                        questions = position.questions,
                        tasks = position.tasks,
                        round = round,
                        // [F21] Açık cevaplar olayla taşınır; yoksa eşleştirme
                        // yine tahmine düşerdi.
                        answers = position.answers,
                    ))
                },
            )
            val roundTokens = positions.sumOf { it.tokens }
            tokens += roundTokens
            // F8: bu turun harcaması deftere yazılır, karar **tek** yerden
            // okunur. Sıra önemli: önce kaydet (pozisyonlar emanet), sonra
            // bak — tavan aşıldıysa turun cevapları yine de kayda geçer.
            val budgetDecision = ledger.charge(RunLedger.Spend(roundTokens, by = "tur $round"))
            positions.forEach { p ->
                p.tasks.forEach { t ->
                    val key = "${t.to.lowercase()}|${t.title.lowercase().trim()}"
                    requestedTasks.putIfAbsent(key, t)
                }
            }
            allPositions += positions
            lastRoundPositions = positions
            if (budgetDecision.state == RunLedger.State.WARN) {
                emit(CouncilEvent.BudgetWarned(budgetDecision.reason))
            }
            if (budgetDecision.state == RunLedger.State.STOP) {
                stop = CouncilStop.TOKENS
                tokenStopReason = ledger.stopReason()
                break
            }

            // Nothing is in flight between rounds: every member has returned and
            // the chair has not started. Release per-round resources here.
            // `runCatching` would also swallow CancellationException, which would
            // make the stop button unreliable during cleanup — so the catch is
            // explicit and cancellation is rethrown.
            try {
                onRoundEnd(round)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                // Cleanup failing must never abort a run that has answers in
                // hand, so this is intentionally not rethrown — but it IS logged,
                // because a cleanup that always fails is a leak nobody would
                // otherwise see.
                com.openminis.app.logging.AppLogger.info(
                    "CouncilLoop", "round $round cleanup failed: ${e.message}",
                )
            }

            val answered = positions.count { !it.absent }
            if (answered == 0) {
                stop = CouncilStop.NO_POSITIONS
                break
            }

            // [2026-12-05] Dosya: bu turun pozisyonları deftere yazılır, sonra
            // başkana bütçeli metin verilir. Basınç %90'ı geçerse dosya yeni
            // nesle taşınır — ham satırlar dosyada kalır, pencere boşalır.
            positions.forEach { p ->
                if (!p.absent) {
                    dossier.record(
                        ChairDossier.Entry(
                            member = p.member,
                            kind = ChairDossier.Kind.CLAIM,
                            text = p.claim,
                            round = round,
                            atMs = System.currentTimeMillis(),
                        ),
                    )
                    p.points.forEach { pt ->
                        dossier.record(
                            ChairDossier.Entry(
                                member = p.member,
                                kind = ChairDossier.Kind.FINDING,
                                text = pt.text,
                                round = round,
                            ),
                        )
                    }
                }
            }
            // Basınç ölçüsü: sağlayıcının bildirdiği jeton (yoksa 0 → karar
            // "ölçüm yok" der, engellemez). Tahmini sayı burada kullanılmaz.
            val lastCtx = positions.mapNotNull { it.tokens.takeIf { t -> t > 0 } }.maxOrNull()
            val verdict = ChairContinuation.decide(
                usedTokens = lastCtx ?: 0,
                usableTokens = chairUsableTokens,
                handoffsLeft = chairHandoffsLeft,
            )
            if (verdict.decision == ChairContinuation.Decision.HANDOFF) {
                dossier = dossier.carryOver()
                chairHandoffsLeft--
                emit(CouncilEvent.DossierCarried(dossier.generationNumber, dossier.size, verdict.reason))
            } else if (verdict.decision == ChairContinuation.Decision.COMPACT) {
                emit(CouncilEvent.DossierTrimmed(dossier.size, dossier.droppedCount, verdict.reason))
            }
            val (chairOut, chairNote) = chair(
                round = round,
                positions = positions,
                previous = previous,
                dossierText = dossier.render(ChairDossier.budgetChars(chairUsableTokens ?: 0)),
            )
            // [g39] "Başkan JSON üretemedi" bilgisi rapora girer: sessiz yedek,
            // anlaşmanın neden düşük göründüğünü açıklamaz.
            if (chairNote.isNotBlank()) chairFailureNote = chairNote
            val matrix = chairOut ?: previous ?: ClaimMatrix()
            emit(CouncilEvent.Canonicalized(matrix.claims.size, matrix.dropped.size))
            if (matrix.claims.isEmpty()) {
                // [g19] Üyeler cevap VERDİ; boş olan başkanın çıktısı.
                // `NO_POSITIONS` demek, beş üyenin konuşmadığını söylemek olurdu.
                stop = CouncilStop.CHAIR_FAILED
                if (chairNote.isNotBlank()) chairFailureNote = chairNote
                break
            }

            consensus = StanceMath.evaluate(
                // [F19] Tahmine dayanan duruşlar işaretlenir: şema `basis`
                // istiyordu, karne okuyordu, ama **oy saymıyordu**. Bir üyenin
                // o iddiadaki bütün puanları tahminse duruşu zeminli değildir.
                matrix = StanceMath.markGuesses(matrix, positions),
                previous = previous,
                attendees = answered,
                stableStreak = streak,
                budget = budget,
            )
            streak = consensus.stableStreak
            previous = matrix
            emit(CouncilEvent.ConsensusReached(consensus.verdicts, consensus.cellsChanged))
            if (streak > 0) emit(CouncilEvent.StableRound(streak))

            if (consensus.converged) {
                stop = CouncilStop.CONVERGED
                break
            }
            if (streak >= budget.maxStableStreak) {
                stop = CouncilStop.SETTLED_STABLE
                break
            }
            // [F1 · .57] Durmadık → bir tur daha var. **Sebebi** yazılmadan
            // geçilen tur, kullanıcı için açıklamasız bekleyiştir: ekranda
            // yalnız "tur 2/3" kalır ve "neden bitmiyor" cevapsız kalır.
            // Gerekçe karar vermez; karar yukarıdaki üç `break`te verildi.
            RoundReason.next(consensus, budget, round + 1, answered)?.let { why ->
                emit(CouncilEvent.RoundAdvanced(why))
            }
            // Tokens were spent up to here; the next round's check at the top of
            // the loop is what actually stops it, so a round is never left
            // half-written on the board.
        }

        val matrix = previous ?: ClaimMatrix()
        val dissent = StanceMath.dissent(consensus, allPositions)

        // ── Synthesis ──────────────────────────────────────────────────────
        // Runs even for a stopped run: a council that spent tokens and produced
        // no report is the worst possible outcome for the user.
        //
        // [F6] Sentez de bir adımdır: adım modunda kullanıcı basmadan
        // sentezlenmez, çünkü sentez koşunun en pahalı tek çağrısıdır ve
        // "buraya kadar yeter" demek isteyebilir.
        stepGate()
        var report = synthesize(
            brief, consensus, evidence, dissent, language, lastRoundPositions,
            plannedMembers = memberList.size,
        )
        emit(CouncilEvent.Synthesized(report.length))

        var audit = CitationAudit.audit(report, evidence, auditRoot)
        if (!audit.passed && report.isNotBlank()) {
            val repaired = runCatching {
                model.ask(
                    CouncilPrompts.repair(report, audit.problems),
                    json = false,
                    maxTokens = SYNTHESIS_MAX_TOKENS,
                )
            }.getOrNull()
            if (!repaired.isNullOrBlank()) {
                val second = CitationAudit.audit(repaired, evidence, auditRoot)
                // Keep the repair only when it actually fixed something; a
                // "repair" that introduces new unknown citations is discarded.
                if (second.problems.size < audit.problems.size) {
                    report = repaired
                    audit = second
                }
            }
        }
        emit(CouncilEvent.Audited(audit.passed, audit.problems))
        emit(CouncilEvent.Finished(stop, audit.passed))

        // [g39] Başkan notu raporun sonunda: okunur, ama sonucun kendisi gibi
        // görünmez (yargı değil, arıza kaydı).
        val reportWithNote = if (chairFailureNote.isBlank()) report else {
            report.trimEnd() + "\n\n— " + chairFailureNote
        }
        return CouncilOutcome(
            answer = reportWithNote,
            verified = audit.passed,
            audit = audit,
            consensus = consensus,
            rounds = round,
            stoppedBy = stop,
            positions = allPositions,
            matrix = matrix,
            tokensUsed = tokens,
            events = events,
            dissent = dissent,
            requestedTasks = requestedTasks.values.toList(),
            stopReason = tokenStopReason,
        )
    }

    // ── One round ──────────────────────────────────────────────────────────

    private suspend fun runRound(
        memberList: List<TeamMember>,
        brief: String,
        round: Int,
        matrix: ClaimMatrix?,
        allPositions: List<Position>,
        evidence: List<CitationAudit.Evidence>,
        questionsFor: (TeamMember) -> List<Question>,
        onPosition: (Position) -> Unit,
        steer: UserSteer.State = UserSteer.State(),
        /**
         * [EYS · §6.4-6.7] Üye → bağlam bütçesi. `runRound` ayrı bir fonksiyon
         * olduğu için `run` gövdesindeki yerel değişkenler buraya görünmez;
         * kanca açıkça geçirilir (saklanan lambdadaki tip hatası dersi).
         */
        budgetFor: (TeamMember) -> TeamContextBudget? = { null },
        /** Bağlam baskısı olayını yaymak için — `emit` de yereldi. */
        onContextPressure: (CouncilEvent.ContextPressure) -> Unit = {},
        /**
         * [2026-12-05] Sağlayıcı başına eşzamanlılık. Boş = mevcut davranış
         * (yalnız dalga boyu). Dolu ise dalga **alt partilere** bölünür:
         * aynı sağlayıcıya limitinden fazla paralel istek gitmez. Hiçbir üye
         * düşmez, yalnız sırası değişir.
         */
        providerLimits: Map<String, ProviderConcurrency.Limit> = emptyMap(),
    ): List<Position> {
        val results = mutableListOf<Position>()
        // Computed ONCE per round, not once per member: the board cannot change
        // during a round (evidence is registered after the wave returns), and
        // rebuilding it five times is five times the string work for one answer.
        val digest = if (round == 1) {
            ""
        } else {
            CouncilPrompts.digest(
                matrix ?: ClaimMatrix(),
                allPositions.filter { it.round == round - 1 },
                evidence,
            )
        }
        // Waves, in a fixed order: see CouncilPolicy.waves for why not a
        // semaphore. Awaiting wave by wave keeps the peak memory bounded to
        // waveSize live members, which is the number the policy is sized on.
        for (wave in CouncilPolicy.waves(memberList.size, budget.waveSize)) {
            // [F6] Adım kapısı: bir adım = bir dalga. Dalga sınırında beklemek
            // "yarım adım" bırakmaz — üyeler ya hep cevaplamıştır ya hiç
            // başlamamıştır. Üye başına beklemek, aynı turun üyelerine farklı
            // anları gösterirdi.
            stepGate()
            val slice = wave.map { memberList[it] }
            // [2026-12-05] Sağlayıcı bölmesi: dalga cihaz sayısına göre
            // kurulmuş; sağlayıcı limiti daha küçükse alt partilere inilir.
            // `providerLimits` boşsa tek parti döner — davranış değişmez.
            val batches = if (providerLimits.isEmpty()) listOf(slice) else {
                ProviderConcurrency.batches(
                    slots = slice.map {
                        ProviderConcurrency.MemberSlot(it.name, it.providerInstanceId, it.modelId)
                    },
                    limits = providerLimits,
                    waveSize = budget.waveSize,
                ).map { batch -> batch.mapNotNull { slot -> slice.firstOrNull { it.name == slot.name } } }
                    .filter { it.isNotEmpty() }
            }
            val positions = batches.flatMap { batch ->
            coroutineScope {
                batch.map { member ->
                    // [F5] Kullanıcı notu üyeye ÖZEL eklenir; `brief` herkese
                    // bayt-bayt aynı kalır (o kural bozulursa "anlaşamadılar"
                    // cümlesi anlamsızlaşır). Boş not → boş metin.
                    val userBlock = UserSteer.promptBlock(steer, member.name)
                    val prompt = if (round == 1) {
                        CouncilPrompts.openingRound(brief) + userBlock
                    } else {
                        CouncilPrompts.nextRound(
                            brief = brief,
                            round = round,
                            ownPrevious = allPositions.lastOrNull { it.member == member.name },
                            digest = digest,
                            incomingQuestions = questionsFor(member),
                            // Live peer answers land in 37038 with `ask_teammate`;
                            // until then a member's questions come back as the
                            // other side's next-round position, which is the
                            // queue path and needs no second channel here.
                            addressedAnswers = emptyList(),
                        ) + userBlock
                    }
                    // [EYS · §6.7] İstem sığıyor mu? Karar `TeamContextBudget`'ta,
                    // burada yalnız **sorulur ve bildirilir**. Sessiz kırpma yok:
                    // belge "kesme değil, söyle" diyor. Aşım varsa tur yine koşar
                    // (model yarım cevap verebilir) ama kullanıcı nedenini görür.
                    val promptTokens = TeamContextBudget.estimateTokens(prompt)
                    budgetFor(member)?.let { ctx ->
                        if (!ctx.fits(promptTokens)) {
                            onContextPressure(
                                CouncilEvent.ContextPressure(
                                    member = member.name,
                                    estimated = promptTokens,
                                    capacity = ctx.capacity ?: 0,
                                    overflow = ctx.overflowBy(promptTokens),
                                ),
                            )
                        }
                    }
                    async {
                        val reply = runCatching {
                            members.run(member, prompt, round)
                        }.getOrElse { e ->
                            // A thrown runner is a broken member, not a broken
                            // run; the same rule the interface documents.
                            RawReply("", 0, e.message ?: "runner hatası")
                        }
                        val position = if (reply.failure.isNotBlank()) {
                            // [37099e · §1.1] gerekçe **ham** saklanır; sınıf
                            // etiketi sunumda eklenir (`MemberFailure.line`).
                            //
                            // Neden böyle: ilk denemede etiketi buraya yazdım
                            // ("kota: rate limited") ve mevcut bir testi
                            // kırdım — haklı olarak. Kayıt, sağlayıcının
                            // söylediğini taşımalı; yorum eklemek onu
                            // sonradan yeniden sınıflandırmayı imkânsız kılar
                            // (etiket metnin içine gömülür).
                            Position(
                                member = member.name,
                                claim = "",
                                absent = true,
                                absentWhy = reply.failure,
                            )
                        } else {
                            PositionParser.parse(reply.text, member.name)
                        }
                        val tokens = if (reply.tokens > 0) reply.tokens else estimateTokens(prompt, reply.text)
                        // Stamped here, once: every later stage reads the round
                        // from the position instead of threading a parallel list
                        // through the chair and the digest.
                        position.copy(tokens = tokens, round = round)
                    }
                }.awaitAll()
            }
            }
            positions.forEach {
                results += it
                onPosition(it)
            }
        }
        return results
    }

    // ── Chair ──────────────────────────────────────────────────────────────

    private suspend fun chair(
        round: Int,
        positions: List<Position>,
        previous: ClaimMatrix?,
        /**
         * [2026-12-05] Başkan dosyasının o tura kadarki **bütçeli** görünümü.
         *
         * Neden: başkan her turda tüm üyelerin tüm metnini okursa pencere
         * dolar (kullanıcının sorusu). Dosya, üye başına pay + tür payı ile
         * sınırlar; taşan satır silinmez, sayılır. Boşsa davranış eskisi gibi.
         */
        dossierText: String = "",
    ): Pair<ClaimMatrix?, String> {
        val prompt = buildString {
            append(CouncilPrompts.chair(round, positions, previous?.claims?.map { it.id }.orEmpty()))
            if (dossierText.isNotBlank()) {
                appendLine()
                appendLine("MEMBER DOSSIER (prior rounds, bounded — use it to keep ids stable):")
                appendLine(dossierText)
            }
        }
        var lastWhy = "denenmedi"
        repeat(budget.maxChairRetries.coerceAtLeast(1)) { attempt ->
            val raw = runCatching {
                model.ask(prompt, json = true, maxTokens = CHAIR_MAX_TOKENS)
            }.getOrElse { e ->
                // [g39] Sağlayıcı hatası ile "JSON bozuk" AYRI şeyler.
                // İkisini tek "başkan başarısız" altında toplamak, hangisinin
                // onarılacağını bilinmez bırakıyordu.
                lastWhy = "model hatası: ${e.message ?: e.javaClass.simpleName}"
                com.openminis.app.logging.AppLogger.warning(
                    "CouncilLoop", "[g39] chair attempt ${attempt + 1} threw: ${e.message}",
                )
                null
            }
            val parsed = ClaimMatrixParser.parse(raw, positions.map { it.member })
            if (parsed != null) return parsed to ""
            lastWhy = "ayrıştırılamadı: ${raw?.length ?: 0} karakter" +
                (if (raw != null && !raw.trimEnd().endsWith("}")) ", JSON yarım (tavan ${CHAIR_MAX_TOKENS})" else "") +
                (if (raw != null && raw.length > 20) ", başı: ${raw.take(80).replace('\n', ' ')}" else "")
            com.openminis.app.logging.AppLogger.warning("CouncilLoop", "[g39] chair attempt ${attempt + 1}: $lastWhy")
        }
        // [g39] Başkan üretemedi → MEKANİK yedek. Üyeler konuştu; anlaşmayı
        // saymamak, raporun en değerli satırını ("kaçı aynı şeyi dedi")
        // kaybetmek olurdu. Yedek muhafazakâr: birleştirme kelime örtüşmesiyle,
        // bu yüzden anlaşma olduğundan AZ görünür.
        val fallback = ClaimMatrix.fromPositions(positions)
        val why = "başkan JSON üretemedi ($lastWhy); matris mekanik kuruldu: " +
            "${fallback.claims.size} iddia"
        com.openminis.app.logging.AppLogger.warning("CouncilLoop", "[g39] $why")
        return fallback to why
    }

    // ── Synthesis ──────────────────────────────────────────────────────────

    private suspend fun synthesize(
        brief: String,
        consensus: Consensus,
        evidence: List<CitationAudit.Evidence>,
        dissent: List<String>,
        language: String?,
        lastPositions: List<Position>,
        /**
         * [37123] Koşuya **planlanan** üye sayısı. `lastPositions.size`'tan
         * farklı olabilir: bir üye hiç çağrılmadan elenmiş olabilir (preflight,
         * dalga sınırı). "5/5 katıldı" ile "5/2 katıldı" arasındaki farkı
         * yazabilmek için ayrı parametre.
         */
        plannedMembers: Int = 0,
    ): String {
        if (consensus.verdicts.isEmpty()) {
            // No chair output at all: fall back to the members' own claims so
            // the user still gets the disagreement instead of an empty screen.
            //
            // [37099d] Ölçülen arıza: hiçbir üye pozisyon üretmediğinde
            // (`answered == 0` → NO_POSITIONS) bu dal **boş string** dönüyordu.
            // Ekranda ne rapor ne gerekçe: kullanıcı "konsey çalıştı, boş
            // döndü" görüyordu ve nedenini hiçbir yerde bulamıyordu. Şimdi her
            // üyenin **neden** yok olduğu yazılıyor; uydurma bir cevap yerine
            // eksikliğin kendisi rapor oluyor.
            val answered = lastPositions.filter { !it.absent }
            if (answered.isEmpty()) {
                return buildString {
                    appendLine("KONSEY SONUÇ ÜRETEMEDİ — hiçbir üye pozisyon vermedi.")
                    appendLine()
                    if (lastPositions.isEmpty()) {
                        appendLine("Üye çağrısı hiç yapılmadı (liste boş ya da tur başlamadı).")
                    } else {
                        lastPositions.forEach { p ->
                            val why = p.absentWhy.ifBlank { "gerekçe bildirilmedi" }
                            // Sunumda sınıf etiketi eklenir; kayıt ham kaldı.
                            appendLine("- ${p.member}: ${MemberFailure.line(why)}")
                            // [37099e · §1.1] Sınıf → yapılacak. Kullanıcı
                            // "neden çalışmadı" sorusunun cevabını buradan alsın.
                            val advice = MemberFailure.classify(why).advice
                            if (advice.isNotBlank()) appendLine("  öneri: $advice")
                        }
                    }
                    appendLine()
                    appendLine("Bu bir sonuç değil, bir arıza kaydıdır. Yapılacak: yukarıdaki gerekçeye göre üye modelini/sağlayıcısını düzelt, sonra yeniden koştur.")
                }
            }
            return answered.joinToString("\n\n") { p -> "${p.member}: ${p.claim}" }
        }
        val prompt = CouncilPrompts.synthesis(brief, consensus, evidence, dissent, language)
        val text = runCatching {
            model.ask(prompt, json = false, maxTokens = SYNTHESIS_MAX_TOKENS)
        }.getOrNull()
        if (!text.isNullOrBlank()) {
            // [37123] Katılım satırı raporun **başına** yazılıyor, sonuna
            // değil: sonradan eklenen bir not, uzun bir raporu okumaya
            // başlamış kullanıcıya ulaşmaz. Hepsi katıldıysa satır yok —
            // `AttendanceLine` bunu kendisi karar veriyor.
            val attendance = AttendanceLine.line(
                total = if (plannedMembers > 0) plannedMembers else lastPositions.size,
                answered = lastPositions.count { !it.absent },
                absent = lastPositions.filter { it.absent }
                    .map { it.member to it.absentWhy.ifBlank { "" } },
            )
            return if (attendance == null) text.trim() else attendance + "\n\n" + text.trim()
        }
        // The synthesiser failed; a deterministic report beats nothing, and it
        // must not pretend to be better than it is.
        return buildString {
            appendLine("SENTEZ ÜRETİLEMEDİ — ham sonuçlar:")
            consensus.verdicts.forEach { v ->
                appendLine("- [${v.verdict.name.lowercase()}] ${v.claim.text}")
            }
            dissent.forEach { appendLine("- itiraz: $it") }
        }
    }

    // ── Evidence board ─────────────────────────────────────────────────────

    /**
     * Adds the sources a member cited.
     *
     * Everything added here is `unverified = true`: it is a URL a model TYPED,
     * not a page a tool FETCHED. The runtime seeds tool-verified rows through
     * [initialEvidence]. The distinction is what [CitationAudit] reports, and it
     * is why a report cannot launder an invented source into a citation.
     */
    private fun registerEvidence(
        position: Position,
        round: Int,
        board: MutableList<CitationAudit.Evidence>,
        usedIds: MutableSet<String>,
    ) {
        for (point in position.points) {
            for (ref in point.evidence) {
                val trimmed = ref.trim()
                if (trimmed.isEmpty()) continue
                if (trimmed.startsWith("E", ignoreCase = true) && trimmed.drop(1).all { it.isDigit() }) {
                    continue // already an id from the board
                }
                if (!trimmed.startsWith("http", ignoreCase = true)) continue
                if (board.any { it.url.equals(trimmed, ignoreCase = true) }) continue
                if (board.size >= MAX_EVIDENCE) return
                var n = board.size + 1
                while (usedIds.contains("E$n")) n++
                val id = "E$n"
                usedIds += id
                board += CitationAudit.Evidence(
                    id = id,
                    url = trimmed,
                    quote = point.text.take(300),
                    member = position.member,
                    round = round,
                    unverified = true,
                )
            }
        }
    }

    // ── Helpers ────────────────────────────────────────────────────────────

    /**
     * Rough fallback when a provider reports no usage. Four characters per token
     * is the usual English rule of thumb; Turkish tokenises worse, so this
     * deliberately over-counts (3 per token) — an estimate that runs the budget
     * out early is recoverable, one that runs it out late is not.
     */
    private fun estimateTokens(prompt: String, reply: String): Int =
        ((prompt.length + reply.length) / 3) + 16

    companion object {
        /**
         * [2026-12-05] Başkan kaç kez yeni nesle geçebilir. Üç: sonrasında durup
         * rapor yazmak dürüst olandır — sonsuz devir sonsuz koşu demek, ve
         * bitmeyen iş "daha çok pencere" sorunu değil **kapsam** sorunudur.
         */
        const val MAX_CHAIR_HANDOFFS = 3
        /**
         * [2026-12-13] **Ölçülmüş bütçeyle sınırlanır.** Ölçüm: çıktı jetonu
         * girdiden ~250× pahalı (120 ms vs 0.45 ms). Sabit 6000 jeton isteği
         * ~12 dakika sürebilir; 10 dakikalık koşu bütçesinde cevap gelmeden
         * süre dolar. `ContextBudget.outputTokenCap` bunu bütçeye göre kısar.
         * Sabitler yalnız **tavan** olarak kalıyor.
         */
        const val CHAIR_MAX_TOKENS = 3000
        const val SYNTHESIS_MAX_TOKENS = 6000

        /**
         * Bütçeye göre gerçek çıktı sınırı. Sarmalama payı `WorkerSpec`'ten
         * gelir — ayrı bir oran yazmak ikinci tanım olurdu.
         */
        fun synthesisTokensFor(budgetMs: Int, inputTokens: Int): Int {
            val hesap = com.openminis.app.agent.ContextBudget.outputTokenCap(
                budgetMs = budgetMs,
                inputTokens = inputTokens,
                reserveFraction = com.openminis.app.agent.team.WorkerSpec.WRAPUP_FRACTION,
            )
            return if (hesap <= 0) SYNTHESIS_MAX_TOKENS else minOf(SYNTHESIS_MAX_TOKENS, hesap)
        }
        const val MAX_EVIDENCE = 120
    }
}
