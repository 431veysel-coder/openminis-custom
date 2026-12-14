package com.openminis.app.agent.team

import android.content.Context
import com.openminis.app.MinisApp
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.model.ThinkingLevel
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import com.openminis.app.data.team.TeamStore

import com.openminis.app.debug.HeadlessChatRunner
import com.openminis.app.logging.AppLogger
import com.openminis.app.provider.ProviderFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [MINIS-OZEL 11.4 S2] The Android side of the two seams [TeamLoop] declares.
 *
 * ## Why the orchestrator is NOT a chat session
 *
 * The orchestrator talks in JSON, has no tools and must be cheap: it is called
 * at least once per round, twice on a good turn. Routing it through a full agent
 * session would give it a tool belt it must not use, put every ledger in a
 * transcript nobody reads, and inherit a system prompt written for a
 * conversation. So it goes straight to the provider — one request, no streaming,
 * no history beyond what the loop hands it.
 *
 * ## Why a member IS a chat session
 *
 * The opposite reasoning, and the reason this is worth the ceremony: a member
 * must use the real tool belt — shell, browser, files, MCP — and every one of
 * those is already wired into `ChatViewModel`'s loop, together with the sandbox,
 * the permission gates, the offload prompts, the loop detector and the
 * foreground service. Re-implementing a second mini agent loop for team members
 * would mean a second, less safe copy of all of it.
 *
 * A member therefore gets a hidden child session (`parentSessionId` set, so the
 * session list never shows it and a cascade delete takes it with the parent) and
 * is driven by [HeadlessChatRunner], which is the same path scheduled tasks use.
 * One session per member per run, kept across rounds: a member that has already
 * surveyed a repo should not re-read it on round four.
 */
class AndroidTeamRuntime(
    private val context: Context,
    private val team: Team,
    private val parentSessionId: String?,
) {

    private val app: MinisApp? = context.applicationContext as? MinisApp

    /** Resolved once per run; a member with no model falls back, never fails. */
    private val resolvedEntries = mutableMapOf<String, ModelEntry?>()

    /** member name → its child session, created on first use. */
    private val memberSessions = mutableMapOf<String, String>()

    // ── Orchestrator ───────────────────────────────────────────────────────

    /**
     * [p21 · 2026-12-11] **İkinci ortak** — ayrı model, ayrı çağrı.
     *
     * Kullanıcının tarifi: "lider tek başına yetişmiyor; ikinci ortak lazım."
     * Ekip kaydında ikinci ortak modeli tanımlıysa burada kurulur; değilse
     * `null` döner ve [TeamLoop] tek ortakla, bugünkü gibi çalışır (sessizce
     * ikinci bir model çağırıp maliyeti ikiye katlamak yanlış olurdu).
     */
    fun coOrchestrator(): TeamOrchestrator? {
        val repository = app?.providerRepositoryOrNull ?: return null
        val instanceId = team.coOrchestratorProviderInstanceId ?: return null
        val modelId = team.coOrchestratorModelId ?: return null
        val entry = repository.entriesFor(instanceId)
            .firstOrNull { it.baseModel.id == modelId } ?: return null
        return object : TeamOrchestrator {
            override suspend fun ask(prompt: String, json: Boolean): String = withContext(Dispatchers.IO) {
                val instance = repository.instance(entry.providerInstanceId) ?: error("eş model örneği yok")
                val apiKey = repository.requestCredential(instance) ?: error("kimlik bilgisi yok")
                val provider = ProviderFactory.create(
                    instance, apiKey, entry.model, context,
                    sessionId = ProviderFactory.oneOffSessionId(), overrides = entry.overrides,
                )
                val answer = provider.sendMessageClamped(
                    messages = listOf(
                        com.openminis.app.data.model.LLMMessage(
                            role = com.openminis.app.data.model.LLMMessage.Role.USER,
                            content = prompt,
                        ),
                    ),
                    systemPrompt = null,
                    maxTokens = 1_200,
                    temperature = 0.2,
                    imageParts = emptyList(),
                    tools = emptyList(),
                    thinkingLevel = com.openminis.app.data.model.ThinkingLevel.OFF,
                )
                answer.text.orEmpty()
            }
        }
    }

    /**
     * [2026-12-14] **Orkestratör yedek zinciri.**
     *
     * ## Ölçülen arıza
     *
     * `team_run` dört kez denendi, dördü de durdu:
     * `Plan üretilemedi: model çağrısı başarısız: Rate limited`
     *
     * Orkestratöre **tek** model atanıyordu. O model kotaya takılınca,
     * kullanıcının onlarca modeli dururken ekip hiç plan kuramıyordu.
     *
     * ## Zincir kuralı
     *
     * 1. Ekibe **pinlenmiş** model (kullanıcının seçimi, en önce)
     * 2. Aynı model başka sağlayıcıda
     * 3. Görünür diğer modeller
     *
     * Her aday **bir kez** denenir. Biri başarırsa log'a "N model düştü,
     * X ile devam edildi" yazılır. Hepsi düşerse **son hata** fırlatılır —
     * "plan üretilemedi" tek başına teşhis değil.
     */
    private fun resolveOrchestratorCandidates(): List<ModelEntry> {
        val repository = app?.providerRepositoryOrNull ?: return emptyList()
        val gorulen = HashSet<String>()
        val out = ArrayList<ModelEntry>()
        fun ekle(e: ModelEntry) {
            if (gorulen.add("${e.providerInstanceId}#${e.baseModel.id}")) out += e
        }
        val instId = team.orchestratorProviderInstanceId
        val modelId = team.orchestratorModelId
        if (!instId.isNullOrBlank() && !modelId.isNullOrBlank()) {
            repository.entriesFor(instId)
                .firstOrNull { it.baseModel.id == modelId }
                ?.let(::ekle)
        }
        repository.allVisibleEntries().forEach(::ekle)
        return out
    }

    fun orchestrator(): TeamOrchestrator = object : TeamOrchestrator {
        override suspend fun ask(prompt: String, json: Boolean): String = withContext(Dispatchers.IO) {
            val repository = app?.providerRepositoryOrNull
                ?: throw IllegalStateException("provider repository unavailable")
            val adaylar = resolveOrchestratorCandidates()
            if (adaylar.isEmpty()) {
                throw IllegalStateException("no usable model for the orchestrator")
            }
            // No tools, no history, low temperature: a ledger is a structured
            // answer, not a creative one, and a "helpful" orchestrator that
            // starts narrating is exactly what the parser has to reject.
            val systemPrompt = if (json) {
                "You are a precise planning component. You answer with a single JSON object " +
                    "and nothing else. No markdown fences, no explanations."
            } else {
                ""
            }
            // Son hata korunur: hangi modelin neden düştüğü kullanıcıya lazım.
            var sonHata: Throwable? = null
            val denenen = ArrayList<String>()
            for (entry in adaylar) {
                try {
                    val instance = repository.instance(entry.providerInstanceId) ?: continue
                    val apiKey = repository.requestCredential(instance) ?: continue
                    val provider = ProviderFactory.create(
                        instance, apiKey, entry.model, context,
                        sessionId = ProviderFactory.oneOffSessionId(),
                        overrides = entry.overrides,
                    )
                    val response = provider.sendMessage(
                        messages = listOf(LLMMessage(role = LLMMessage.Role.USER, content = prompt)),
                        systemPrompt = systemPrompt,
                        maxTokens = ORCHESTRATOR_MAX_TOKENS,
                        temperature = 0.0,
                        thinkingLevel = ThinkingLevel.OFF,
                    )
                    if (denenen.isNotEmpty()) {
                        AppLogger.info(
                            TAG,
                            "[orkestratör] ${denenen.size} model düştü, " +
                                "'${entry.baseModel.id}' ile devam edildi",
                        )
                    }
                    return@withContext response.text
                } catch (t: Throwable) {
                    denenen += entry.baseModel.id
                    sonHata = t
                }
            }
            throw IllegalStateException(
                "tüm orkestratör modelleri düştü (${denenen.size}): " +
                    (sonHata?.message ?: "bilinmeyen hata"),
                sonHata,
            )
        }
    }
    // ── Members ────────────────────────────────────────────────────────────

    fun worker(): TeamWorkerRunner = object : TeamWorkerRunner {
        override suspend fun run(member: TeamMember, instruction: String, round: Int): MemberResult {
            val repo = app?.chatRepositoryOrNull
                ?: return MemberResult("Team runs need the app to be fully started.", failed = true)
            val entry = resolveEntry(member) ?: run {
                // Falling back keeps the team usable when a model was removed
                // from Providers after the team was saved. The report says so,
                // rather than silently running the wrong model.
                return MemberResult(
                    "No usable model for \"${member.name}\": the pinned model is missing from " +
                        "Providers. Re-pin it in the team, or the run continues without it.",
                    failed = true,
                )
            }
            val childId = try {
                memberSessions.getOrPut(member.name) {
                    val session = withContext(Dispatchers.IO) {
                        repo.createSession(
                            modelId = entry.baseModel.id,
                            title = "${team.name} · ${member.name}",
                            parentSessionId = parentSessionId,
                        )
                    }
                    withContext(Dispatchers.IO) {
                        repo.dao.updateSource(session.id, SOURCE_TEAM)
                        repo.updateSessionBinding(
                            session.id,
                            """{"type":"entry","entryId":"${entry.id}"}""",
                            entry.baseModel.id,
                        )
                    }
                    session.id
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.info(TAG, "member session create failed for ${member.name}: ${e.message}")
                return MemberResult("Could not open a working session for \"${member.name}\".", failed = true)
            }

            val peers = team.members.filter { it.name != member.name }
            val brief = TeamPrompts.member(member, peers, scopeNote = member.scope.ifBlank { null })
            val prompt = buildString {
                appendLine(brief)
                appendLine()
                appendLine("---")
                appendLine("INSTRUCTION (round $round):")
                appendLine(instruction)
            }

            return try {
                val result = HeadlessChatRunner.prompt(
                    context = context,
                    sessionId = childId,
                    text = prompt,
                    wait = true,
                    timeoutMs = MEMBER_TIMEOUT_MS,
                )
                val text = result.responseText?.trim().orEmpty()
                if (result.timedOut) {
                    MemberResult(
                        "Ran out of time. Partial output:\n${text.take(1500)}",
                        failed = true,
                    )
                } else if (text.isEmpty()) {
                    MemberResult("Finished with no report (status ${result.status}).", failed = true)
                } else {
                    MemberResult(text, artifacts = extractArtifacts(text))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.info(TAG, "member ${member.name} failed: ${e.message}")
                MemberResult("Member failed: ${e.message}", failed = true)
            }
        }
    }

    // ── Model resolution ───────────────────────────────────────────────────

    /**
     * The orchestrator's model, in this order: the team's own pin, then the
     * parent session's model, then the user's default primary group. Never a
     * hard-coded model name — the app has no idea which providers a user has.
     */
    private fun resolveOrchestratorEntry(): ModelEntry? {
        val repository = app?.providerRepositoryOrNull ?: return null
        team.orchestratorProviderInstanceId?.let { instanceId ->
            team.orchestratorModelId?.let { modelId ->
                repository.entriesFor(instanceId)
                    .firstOrNull { it.baseModel.id == modelId }
                    ?.let { return it }
            }
        }
        val all = repository.allVisibleEntries()
        return all.firstOrNull() ?: return null
    }

    private fun resolveEntry(member: TeamMember): ModelEntry? {
        val repository = app?.providerRepositoryOrNull ?: return null
        val cacheKey = "${member.providerInstanceId}#${member.modelId}"
        if (resolvedEntries.containsKey(cacheKey)) return resolvedEntries[cacheKey]
        val resolved = run {
            val instanceId = member.providerInstanceId
            val modelId = member.modelId
            if (!instanceId.isNullOrBlank() && !modelId.isNullOrBlank()) {
                // Exact pin first; then the same model id on any other instance
                // (a provider swap keeps the team working).
                repository.entriesFor(instanceId).firstOrNull { it.baseModel.id == modelId }
                    ?: repository.allVisibleEntries().firstOrNull { it.baseModel.id == modelId }
            } else {
                null
            }
        } ?: repository.allVisibleEntries().firstOrNull()
        resolvedEntries[cacheKey] = resolved
        return resolved
    }

    /**
     * Lifts paths and URLs out of a member's report so the orchestrator can cite
     * them without re-reading the whole text every round. Deliberately shallow:
     * this is a citation aid, not extraction.
     */
    private fun extractArtifacts(text: String): List<String> =
        Regex("""(/[\w./-]{3,}|https?://[^\s)]+)""")
            .findAll(text)
            .map { it.value }
            .distinct()
            .take(MAX_ARTIFACTS)
            .toList()

    companion object {
        private const val TAG = "AndroidTeamRuntime"
        const val SOURCE_TEAM = "team"
        private const val ORCHESTRATOR_MAX_TOKENS = 2048
        private const val MEMBER_TIMEOUT_MS = 8 * 60 * 1000L
        private const val MAX_ARTIFACTS = 12
    }
}

/**
 * [MINIS-OZEL 11.4 S2] Entry point for the `team_run` tool.
 *
 * Deliberately thin: resolve the team by id or name, build the runtime, run the
 * loop, format the report. Everything interesting is in [TeamLoop] (what to do)
 * and [AndroidTeamRuntime] (how to do it on this device), so a change to either
 * leaves this file alone.
 */
object TeamRunner {

    data class Outcome(
        val ok: Boolean,
        val output: String,
        val teamOutcome: TeamOutcome?,
    )

    suspend fun run(
        context: Context,
        sessionId: String?,
        teamIdOrName: String,
        task: String,
        budget: TeamBudget = TeamBudget(),
    ): Outcome = withContext(Dispatchers.IO) {
        val team = TeamStore.list(context).firstOrNull {
            it.id == teamIdOrName || it.name.equals(teamIdOrName, ignoreCase = true)
        } ?: return@withContext Outcome(
            ok = false,
            output = buildString {
                append("No team called \"$teamIdOrName\".")
                val names = TeamStore.list(context).map { it.name }
                if (names.isEmpty()) {
                    append(" No teams are defined yet — create one from the Ekip screen.")
                } else {
                    append(" Available teams: ${names.joinToString(", ")}.")
                }
            },
            teamOutcome = null,
        )

        // [EYS · §22.1] Arşivli üye kadroda durur, koşuya çıkmaz. Tek okuma
        // noktası `Team.runMembers()`; sayı ve liste aynı yerden gelmezse
        // "24 üye" ile "22 üye" iki ayrı ekranda yazılır.
        val roster = team.runMembers()
        if (roster.size < Team.MIN_MEMBERS) {
            return@withContext Outcome(
                ok = false,
                output = "Team \"${team.name}\" has ${roster.size} member(s). " +
                    "A team needs at least ${Team.MIN_MEMBERS}; add members on the Ekip screen.",
                teamOutcome = null,
            )
        }

        // [MINIS-OZEL 11.5 · 37060] The council entry point. Refused HERE, not
        // only by hiding the tool, so a saved team plus a switched-off feature
        // cannot start a run the user turned off. The refusal names the setting,
        // because "not available" with no reason is what makes a user file a bug.
        // [37091] FANOUT gets its own path. Before this, Compare fell through to
        // TeamLoop (a sequential orchestrator) while the editor described it as
        // "every member answers independently, side by side". The screen
        // promised one shape and the engine ran another.
        if (team.mode == TeamMode.FANOUT) {
            return@withContext FanoutRunner.run(
                context = context,
                sessionId = sessionId,
                team = team,
                task = task,
            )
        }

        if (team.mode == TeamMode.COUNCIL) {
            val enabled = com.openminis.app.data.OzelFeatures.isEnabled(
                context, com.openminis.app.data.OzelFeatures.Feature.COUNCIL,
            )
            if (!enabled) {
                return@withContext Outcome(
                    ok = false,
                    output = "Team \"${team.name}\" is set to council mode, but council is turned " +
                        "off in Settings › Minis X. Turn it on, or switch the team back to " +
                        "handoff on the Ekip screen.",
                    teamOutcome = null,
                )
            }
            return@withContext CouncilRunner.run(
                context = context,
                sessionId = sessionId,
                team = team,
                task = task,
            )
        }

        val runtime = AndroidTeamRuntime(context, team, parentSessionId = sessionId)
        val loop = TeamLoop(
            orchestrator = runtime.orchestrator(),
            // [p21] İkinci ortak tanımlı değilse null → tek ortak (değişmez).
            coOrchestrator = runtime.coOrchestrator(),
            runner = runtime.worker(),
            budget = budget,
        )
        val outcome = try {
            loop.run(teamName = team.name, members = roster, task = task)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.info("TeamRunner", "run failed: ${e.message}")
            return@withContext Outcome(false, "Team run failed: ${e.message}", null)
        }
        // [g101 · 2026-12-07] Aşama özeti rapora girer: "hangi aşamada kaldı"
        // sorusunun cevabı raporun içinde olsun (kullanıcı ekran açmasın).
        val pipelineLine = com.openminis.app.agent.team.PipelineStore.summary(team.name)
        val body = format(outcome) + if (pipelineLine != null) "\nSTAGES: $pipelineLine" else ""
        Outcome(ok = outcome.satisfied && outcome.verified, output = body, teamOutcome = outcome)
    }

    /**
     * The report the main model reads. Kept short and structured: the caller is
     * a model that must decide what to do next, so the answer, the verdict and
     * the reason for stopping lead, and the per-round trail follows only as far
     * as it is useful.
     */
    fun format(outcome: TeamOutcome): String = buildString {
        appendLine(if (outcome.satisfied && outcome.verified) "STATUS: done" else "STATUS: not finished")
        outcome.stoppedBy?.let { appendLine("Stopped by: $it") }
        appendLine("Rounds: ${outcome.rounds} · re-plans: ${outcome.replans} · stall peak: ${outcome.stalls}")
        appendLine()
        appendLine("RESULT:")
        appendLine(outcome.answer.take(6000))
        val failed = outcome.events.filterIsInstance<TeamEvent.Verification>()
            .lastOrNull { !it.verified }
        if (failed != null && failed.missing.isNotEmpty()) {
            appendLine()
            appendLine("VERIFICATION GAPS:")
            failed.missing.forEach { appendLine("- $it") }
        }
        val trail = outcome.events.filterIsInstance<TeamEvent.Asked>().takeLast(6)
        if (trail.isNotEmpty()) {
            appendLine()
            appendLine("LAST STEPS:")
            trail.forEach { appendLine("- [${it.speaker}] ${it.instruction.take(160)}") }
        }
    }
}
