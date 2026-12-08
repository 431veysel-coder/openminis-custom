package com.openminis.app.ui.chat

import android.content.Context
import android.util.Log
import androidx.lifecycle.viewModelScope
import com.openminis.app.agent.Level
import com.openminis.app.agent.ToolLoopDetector
import androidx.compose.material.icons.outlined.Build
import com.openminis.app.data.ContextOffload
import com.openminis.app.data.ContextOverflowGuard
import com.openminis.app.data.ContextPolicy
import com.openminis.app.data.ContextSizeMeter
import com.openminis.app.logging.AppLogger
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMError
import com.openminis.app.data.ToolResultOffload
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.data.model.LLMStreamChunk
import com.openminis.app.data.model.LLMUsage
import com.openminis.app.data.model.ThinkingLevel
import com.openminis.app.R
import com.openminis.app.provider.DsmlLeak
import com.openminis.app.provider.LLMProvider
import com.openminis.app.tools.BatchToolOrder
import com.openminis.app.tools.ToolExecutionResult
import com.openminis.app.service.SessionActivityTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.json.JSONObject

/**
 * `ChatViewModel` ajan döngüsünün gövdesi — 2026-12-07 (g105/2) ayrıldı.
 *
 * ## Neden uzantı fonksiyonu
 * Dosya 20 453 satırdı; bu fonksiyon tek başına 3278 satır (%16).
 * Ölçüm: sınıfın 301 fonksiyonu 346 private üyeye bağlı, değişim eğrisi düz
 * (~40 satır/üye). En büyük tek parça en iyi oranı veriyordu.
 *
 * ## Görünürlük
 * Uzantı, sınıfın private üyesini göremez; taşınan fonksiyonun dokunduğu
 * 82 bildirim `private` → `internal` yapıldı. `internal` modül içidir:
 * uygulama dışına açılan bir API yüzeyi doğmadı.
 *
 * ## Çağrı
 * Aynı pakette olduğu için çağrı yerleri değişmedi (`runAgentLoopBody(...)`).
 */
internal suspend fun ChatViewModel.runAgentLoopBody(
    provider: LLMProvider,
    systemPrompt: String?,
    fallbackProviders: List<ChatViewModel.FallbackCandidate>,
    fallbackStrategy: com.openminis.app.data.model.FallbackStrategy,
    prefill: List<com.openminis.app.scheduled.PrefilledToolCall>,
    turnGen: Long,
) {
    AppLogger.info(ChatViewModel.TAG_STREAM, "runAgentLoop ENTER provider=${provider.javaClass.simpleName} historySize=${agentHistory.size}")
    // [T-android-mem-probe-trust] Send-path context shape. The existing
    // `messages-shape` probe only runs on session LOAD, so the 2026-08-15
    // log described the session as it was opened, never as it was sent —
    // and the send is where the memory goes. `historySize` alone says
    // nothing about payload: 17 messages carrying a 100 KB tool_result each
    // is a very different request from 1500 short ones. Logged once per
    // agent loop (not per turn) to stay cheap; the walk is O(parts) over
    // already-resident strings.
    runCatching {
        var chars = 0L
        var maxOne = 0
        var toolResults = 0
        var images = 0
        var imageBytes = 0L
        var audioChars = 0L
        var biggestRole = ""
        for (m in agentHistory) {
            var perMsg = m.content.length
            for (p in m.contentParts) {
                when (p) {
                    is AgentContentPart.ToolResult -> {
                        perMsg += p.content.length
                        toolResults++
                        // Inline image bytes never reach the char count, so
                        // track them separately — an image-heavy request is
                        // a different failure shape from a text-heavy one.
                        p.imageData?.let { images++; imageBytes += it.size }
                    }
                    is AgentContentPart.Text -> perMsg += p.text.length
                    is AgentContentPart.ImageData -> { images++; imageBytes += p.data.size }
                    else -> {}
                }
            }
            for (a in m.audioParts) audioChars += a.base64Data.length
            images += m.imageParts.size
            chars += perMsg
            if (perMsg > maxOne) { maxOne = perMsg; biggestRole = m.role.name }
        }
        AppLogger.info(
            ChatViewModel.TAG_STREAM,
            "[CtxShape] historySize=${agentHistory.size} totalChars=$chars " +
                "maxMsgChars=$maxOne maxMsgRole=$biggestRole toolResultParts=$toolResults " +
                "imageParts=$images imageBytes=$imageBytes audioB64Chars=$audioChars " +
                "approxTokens=${chars / 4} " +
                "${com.openminis.app.diagnostics.MemorySnapshot.capture().toLogString()}",
        )
    }
    // [T-android-queued-message-interrupt-on-toolclose] `assistantId` is
    // normally a single message id for the whole agent loop (iOS-parity:
    // multiple tool/text turns folded into one bubble). It is reassigned
    // ONLY when a queued mid-loop prompt is injected as a new turn: the
    // just-finished bubble is sealed and a fresh assistantId starts so the
    // queued user message renders BETWEEN them. `allToolBlocks` and
    // `accumulatedText` are also reset at that point so the new bubble
    // starts empty and `buildTurnParts(allToolBlocks, turnStartBlockIndex,
    // toolInputMap)` continues to slice only the current turn's blocks
    // (turnStartBlockIndex is captured at iteration start to 0 after reset).
    var assistantId = "assistant_${System.currentTimeMillis()}"
    liveTurn.markAssistant(turnGen, assistantId)
    // [T-android-concurrent-tools] Synchronized because the tool-dispatch
    // loop now runs its calls concurrently on Dispatchers.IO, and each of
    // them updates ITS OWN element here (located by tool_use id, set by
    // index — no slot is shared and the list is never resized during the
    // batch). Distinct indices make the writes non-conflicting, but a plain
    // ArrayList still offers no happens-before edge between a write on one
    // IO thread and the read that `updateAssistantMessage` performs on
    // another, so a block could render with a stale status. The wrapper is
    // the cheap, obviously-correct fix at this list's write rate; the
    // alternative (hand-rolled barriers around every mutation site) would
    // be easy to get subtly wrong for no measurable gain.
    val allToolBlocks = java.util.Collections.synchronizedList(mutableListOf<AssistantBlock>())
    // Per-tool ring of the most recent `accumulated` JSON snapshots emitted
    // by `LLMStreamChunk.ToolInputDelta`. Capped at ChatViewModel.TOOL_INPUT_CHUNK_RING_MAX
    // entries per tool id so memory stays bounded even on long streams.
    // The preflight validator below drains this on a blocked call so we
    // can reconstruct how the model assembled (or failed to assemble) the
    // args.
    // [T-android-concurrent-tools] Concurrent: the dispatch loop's slots
    // read and `remove` their own entry from different IO threads. A plain
    // mutableMapOf is a HashMap — concurrent structural modification can
    // corrupt its buckets or surface a null, which is exactly how the
    // ToolLoopDetector's ArrayDeque failed on device. The per-tool ring
    // lists inside stay plain: each is filled during streaming (single
    // thread) and only READ afterwards by the one slot that owns that id.
    val toolInputChunkRings: MutableMap<String, MutableList<String>> =
        java.util.concurrent.ConcurrentHashMap()
    var accumulatedText = ""
    var lastContextTokens = 0  // updated each turn from API usage

    // T94 fix 2: throttle text-delta UI updates to ~20fps (50ms).
    // Pre-T94 the LLMStreamChunk.Text branch hopped to Dispatchers.Main
    // for every chunk — Anthropic SSE on a slow turn fires 50-100 deltas
    // per second, each one triggering a full _messages.value reassignment
    // and a Compose recomposition of the whole chat list. The combined
    // Main-thread cost is what saturated the touch-event queue and
    // produced the "Waited 5001ms for MotionEvent" ANRs we saw on
    // host.example.com. We coalesce deltas in `pendingChunkText` and only
    // flip the UI on a 50ms timer; the per-stream end and per-retry
    // rollback paths flush whatever's pending so no characters are lost.
    // T256: tiered streaming throttle, mirrors iOS AIChatViewModel.swift
    // 6135-6155. The fixed 50ms window saturated the Pixel 4a UI thread
    // (95p frame 77ms / 29% janky). 6-segment ladder lets short replies
    // stay snappy (150ms ≈ 6.5 fps which is fine for <500-char snippets)
    // while long-form output (>32k chars) drops to 0.5-2s gates.
    // Newline fast-path keeps short messages flowing at human-readable
    // pace while still avoiding the per-token recompose storm.
    var lastUiUpdateMs = 0L
    var lastFlushedLen = 0
    // T307: per-delta String += chunk.text on Pixel-class heaps was O(n²)
    // — every SSE chunk allocated a fresh String the size of turnText so
    // far, then GC walked the entire char[]. DeepSeek V4 emitting long
    // multilingual + emoji turns blew past the 256 MB heap on Pixel 4a,
    // showing up as `AbstractStringBuilder.append:548` in
    // `ChatViewModel$runAgentLoop$5.emit`. Switch the three hot per-delta
    // accumulators (`pendingChunkText`, `turnText`, and the trailing
    // text-block's growing `content`) to StringBuilder so growth is
    // amortised O(n). Cross-turn `accumulatedText` is unaffected — it
    // grows per turn, not per delta.
    val pendingChunkSb = StringBuilder()
    // T256 tier 2: per-tool-kind input-delta gates. file_write/file_edit
    // pills churn JSON the user can't read anyway — 1Hz update is plenty;
    // other tools get 5Hz so command/url previews stay legible.
    var lastFileToolInputMs = 0L
    var lastOtherToolInputMs = 0L
    fun textDeltaThrottleMs(len: Int): Long = when {
        len < 500     -> 150L
        len < 2_000   -> 300L
        len < 32_000  -> 500L
        len < 64_000  -> 1_000L
        len < 128_000 -> 1_500L
        else          -> 2_000L
    }

    // [T-android-switch-model-next-request] The prompt this loop sends. A
    // var only for the mid-turn switch: the Claude Code OAuth prefix is
    // the one provider-specific part of it.
    var loopSystemPrompt = systemPrompt
    // A flag left over from a turn that ended before it could be applied
    // is stale once this turn starts on the class-level provider; a switch
    // made after the caller captured `provider` (the class-level provider
    // has already moved on) is kept, and applied before the first request
    // (the iOS d6e475a35 turn-start race).
    withContext(Dispatchers.Main) {
        if (this@runAgentLoopBody.currentProvider === provider) pendingModelSwitch = false
    }

    // Fallback state — mirrors iOS streamWithGroupFallback
    var currentProvider = provider
    // [T-fallback-respects-user-switch] The class-level binding this loop
    // started from. A group fallback below adopts its new member as the
    // session binding ONLY while the class-level provider is still this one;
    // if the user picked another model mid-turn, the fallback must not
    // overwrite that choice (class provider, top bar, persisted binding).
    var classProviderAtSend = this@runAgentLoopBody.currentProvider
    val remainingFallbacks = fallbackProviders.toMutableList()
    // [T-android-switch-model-fallback-rebind] The strategy follows a
    // mid-turn model switch, like the fallback queue (see where the switch
    // is applied below).
    var loopFallbackStrategy = fallbackStrategy
    val fallbackReasons = mutableListOf<String>()
    // [T-android-fallback-chain-refill] `remainingFallbacks` is a ONE-SHOT
    // queue, and it is declared here — outside the turn loop — so every
    // turn of a multi-turn tool run shares it. A long run that spent its
    // candidates on turn 1 therefore reached turn 5 with an empty queue and
    // threw, even though the group still had perfectly usable members that
    // had since recovered (a 503 blip on turn 1 does not make that model
    // dead for the next ten minutes).
    //
    // The fix is to treat the chain as DERIVED state rather than a
    // consumable: remember which entries have already failed *in the
    // current failure streak*, and rebuild the candidate list from the live
    // group each time a fallback is needed, minus that set.
    //
    // Termination is what the tried-set buys: an entry only ever enters it,
    // and rebuilding always excludes it, so the streak can visit each group
    // member at most once before the chain comes back empty and the error
    // is thrown. The set is CLEARED on any successful turn, which is what
    // makes turn 5 able to use a model that failed on turn 1 — a new
    // failure streak starts from the full group.
    val triedEntryIds = mutableSetOf<String>()
    _activeEntryId.value?.let { triedEntryIds.add(it) }
    // [T-b13-empty-fallback] Members that came back EMPTY in the current
    // empty streak. Kept apart from triedEntryIds because an empty turn
    // streams cleanly, and a clean stream resets that set: without this an
    // A-empty / B-empty group would bounce A, B, A, B... Cleared by the
    // first turn with content and by a user model switch.
    val emptyStreakEntryIds = mutableSetOf<String>()
    // [ISS-036, T-provider-live-check] Which entry / provider instance the
    // turn-local `currentProvider` was built for, so every request can ask
    // whether that provider still exists and is enabled. Kept as an
    // identity because removing a provider deletes its entries too.
    var currentIdentity = providerIdentity(_activeEntryId.value)
    // [T-android-context-overflow-selfheal] (GH#352) One self-heal per run.
    // The heal offloads the single biggest part; if the request still
    // overflows after that, retrying the same move would just strip the
    // conversation part by part, so the error surfaces instead.
    var hasAttemptedOverflowSelfHeal = false

    // Accumulate tool inputs across all turns (so persist includes all, not just current turn)
    val allToolInputs = mutableMapOf<String, String>()

    // Add placeholder assistant message (once). Mark as awaiting so the
    // "Minis is thinking" indicator shows during the initial request gap
    // before the first stream chunk arrives. Mirrors iOS isAwaitingModelResponse.
    // T300: snapshot the user's current thinking level at message
    // creation so the renderer can hide Deep Thinking blocks for
    // turns the user explicitly asked not to surface, even when a
    // forced-reasoning model still streams reasoning_content.
    val turnThinkingLevel = _thinkingLevel.value
    withContext(Dispatchers.Main) {
        _messages.value = _messages.value + ChatMessage(
            id = assistantId, role = "assistant", content = "", isStreaming = true,
            isAwaitingModelResponse = true,
            thinkingLevel = turnThinkingLevel,
        )
    }

    // Tracks whether the loop was exited via a `break` (any reason — no
    // tool calls, msgIdx safety, etc.) or fell off the end of the range.
    // Set false by every break path that *isn't* "the model wanted to
    // keep going past ChatViewModel.MAX_AGENT_TURNS". Without this flag the post-loop
    // tail can't tell the runaway path apart from a normal turn ending,
    // which previously slapped a fake "MAX_AGENT_TURNS hit" error on every
    // ordinary completion.
    var loopExitedNormally = false
    // [stop-diag] Why the turn loop ended; set right before each break.
    var stopDiagExit = "turn-cap"
    // [T-android-auto-compact-inloop] How many times the in-loop guard has
    // compacted during THIS runAgentLoop. Bounds compact-thrash: once the
    // cap is hit, a still-over-threshold history stops the turn rather than
    // compacting forever. Mirrors iOS maxInLoopCompactions.
    var inLoopCompactions = 0
    lastInLoopCompactionMadeNoProgress = false
    // [T-ctx-valve-spend-survives-retry] Do NOT re-arm the uncalibrated
    // send-once here. noteContextOverflow spends it when the provider rejects
    // a request as too long; when the self-heal finds nothing to offload the
    // rejection ends the loop, and resetting here made Retry fire the valve
    // and re-send the exact request that was just rejected. It is re-armed
    // only by an accepted response (see the usage handler) or a session change
    // (seedContextCalibration).
    // [T-android-empty-after-toolresult-reminder] One-shot guard for the
    // "<system-reminder> + retry one round" recovery when the server returns
    // an empty response right after a tool result. Fires at most once per
    // runAgentLoop so it can never loop; if the reminder round is also empty
    // we surface a real error instead of a silent blank bubble. Mirrors iOS
    // AIChatViewModel.didInjectEmptyToolReminderThisRun.
    var didInjectEmptyToolReminder = false
    // [T-android-dsml-leak] Resends spent on DeepSeek tool calls that
    // leaked into the reasoning channel (see DsmlLeak). Per run.
    var dsmlLeakRetries = 0
    // [T-android-scheduled-resume-nudge] Set when a scheduled fire was
    // inserted at a tool gap of THIS loop. If the model then answers it and
    // stops while the interrupted task is unfinished, one hidden resume
    // nudge is sent (iOS c9131e862 scheduledResumeNudgeOwed).
    var scheduledResumeNudgeOwed = false
    // [T-android-readaloud-stop-stale] One-shot per REPLY (not per turn):
    // the first text delta stops any Read Aloud still playing from the
    // previous reply. Scoped outside the turn loop so a tool-loop reply
    // that emits text across several turns doesn't re-fire it and cut off
    // its own speech mid-sentence.
    var didStopStaleReadAloud = false
    // [T-p1-delegate-task] Helpers get a much tighter ceiling (design §4.3).
    val turnCap = helperConfig?.maxTurns ?: ChatViewModel.MAX_AGENT_TURNS
    // [T-agent-wrapup-turn] Once true the tool list is withdrawn for the
    // rest of this run: a model with no tools can only answer in text.
    var helperWrapUpInjected = false
    // [T-subagent-turn-countdown] Fired once, a few rounds before the cliff.
    var helperTurnWarningInjected = false
    // [37099b] Saat uyarısı: tur uyarısından bağımsız, bir kez.
    var helperTimeWarningInjected = false
    // [T-subagent-termination] The closing request was sent in this run (once).
    var helperClosingNudgeSent = false
    // [T-scheduled-tool-prefill] One-shot: the next turn that reaches the
    // request point streams these calls instead of asking the provider,
    // then clears it. Local to this run, so it cannot leak into a later
    // loop or survive a cancel. A mid-loop injection that carries its own
    // prefill re-arms it (see the injectQueuedPromptsAsNewTurn call site).
    var pendingScriptedTurn: com.openminis.app.scheduled.ScriptedToolTurn? = scriptedTurnFor(prefill)
    for (turn in 0 until turnCap) {
        // [stop-diag] Every iteration is one model request; turn>0 means the
        // previous turn's tool results were judged worth sending on.
        AppLogger.info(ChatViewModel.TAG_STREAM, "[stop-diag] turn=$turn START sid=$activeSessionId — requesting the model")

        // [g59] TUR SINIRI: bekleyen yönlendirmeleri düz kullanıcı sözü
        // olarak geçmişe ekle. Tur 0'da drain YOK: kuyruk ancak koşu
        // başladıktan sonra dolabilir ve ilk istek zaten atılmış olur.
        if (turn > 0) {
            val steered = steering.drain()
            if (steered.isNotEmpty()) {
                val text = steering.format(steered)
                agentHistory.add(
                    LLMMessage(
                        role = LLMMessage.Role.USER,
                        content = text,
                        contentParts = listOf(AgentContentPart.Text(text)),
                    )
                )
                val sidForSteer = activeSessionId
                AppLogger.info(ChatViewModel.TAG_STREAM, "[g59] steering injected at turn=$turn (${steered.size} not)")
                // Kalıcı: kullanıcının yazdığı söz sohbet geçmişinde de
                // durmalı, yalnız modele giden kopyada değil.
                viewModelScope.launch(Dispatchers.IO) {
                    runCatching {
                        chatRepository.appendMessage(
                            sidForSteer,
                            "user",
                            """[{"type":"text","value":${escapeJson(text)}}]""",
                        )
                    }
                }
            }
        }
        // [T-android-switch-model-next-request] The user picked another
        // model while this turn ran. Apply it HERE, before the next
        // request: the request or tool call that was in flight when they
        // switched finished on the old model, undisturbed. Port of iOS
        // 86a045284. The picker has already rebuilt the class-level
        // provider and updated the entry, name and context window; the
        // loop only has to adopt it. A group fallback that moved this
        // turn meanwhile stayed turn-local (fallbackMayRebindSession), so
        // it cannot overwrite the pick (iOS d6e475a35).
        if (pendingModelSwitch) {
            // [T-android-switch-model-fallback-rebind] The fallback chain and
            // strategy are rebuilt for the pick in the same Main-thread
            // snapshot that reads it. They used to stay the ones built at
            // send time from the group the user just LEFT: the new model's
            // first 429 then popped a member of that old group, and since
            // classProviderAtSend already equals the pick, the fallback was
            // allowed to rebind the session — overwriting the user's choice
            // with a model they had moved away from. iOS 86a045284 moves
            // activeGroupId on the switch for the same reason.
            val switched = withContext(Dispatchers.Main) {
                val c = this@runAgentLoopBody.currentProvider
                if (c != null && ChatViewModel.modelSwitchToApply(pendingModelSwitch, c, currentProvider)) {
                    pendingModelSwitch = false
                    val strategy = _selectedGroupId.value
                        ?.let { gid -> providerRepository.config.value.modelGroups.find { it.id == gid }?.fallbackStrategy }
                        ?: com.openminis.app.data.model.FallbackStrategy.default
                    Triple(c, buildFallbackProviders(c), strategy)
                } else null
            }
            val chosen = switched?.first
            if (switched != null && chosen != null) {
                remainingFallbacks.clear()
                remainingFallbacks.addAll(switched.second)
                loopFallbackStrategy = switched.third
                val from = currentProvider.model.displayName
                currentProvider = chosen
                classProviderAtSend = chosen
                currentIdentity = providerIdentity(_activeEntryId.value)
                // A new model starts a new failure streak.
                triedEntryIds.clear()
                _activeEntryId.value?.let { triedEntryIds.add(it) }
                emptyStreakEntryIds.clear()
                loopSystemPrompt = systemPromptFor(chosen, loopSystemPrompt)
                AppLogger.info(
                    ChatViewModel.TAG_STREAM,
                    "[SwitchModel] applied at next request: $from → ${chosen.model.displayName} turn=${turn + 1}",
                )
            }
        }
        // [T-user-ask-deferred-live-batch] Deferred results delivered
        // mid-run, applied here on the loop's own thread.
        applyPendingHistoryPatches()
        // Sanitize history before each API call (mirrors iOS pre-API validation)
        sanitizeAgentHistory()
        // [T-agent-wrapup-turn] A helper that reaches its last permitted
        // round (or whose budget the parent has called time on) must not
        // end on a tool call: the parent only ever receives the child's
        // final TEXT. Take the tools away for this one turn and ask for
        // the deliverable, the way a person would say "time's up".
        if (helperConfig != null && !helperWrapUpInjected && (helperWrapUpRequested || turn == turnCap - 1)) {
            helperWrapUpInjected = true
            val reason = if (helperWrapUpRequested) com.openminis.app.agent.jobs.HelperWrapUpReason.BUDGET else com.openminis.app.agent.jobs.HelperWrapUpReason.TURNS
            val note = com.openminis.app.agent.jobs.HelperRunner.wrapUpPrompt(reason)
            val lastIdx = agentHistory.lastIndex
            if (lastIdx >= 0 && agentHistory[lastIdx].role == LLMMessage.Role.USER) {
                val last = agentHistory[lastIdx]
                agentHistory[lastIdx] = if (last.contentParts.isEmpty()) last.copy(content = (last.content + "\n\n" + note).trim())
                else last.copy(contentParts = last.contentParts + AgentContentPart.Text(note))
            } else {
                agentHistory.add(LLMMessage(role = LLMMessage.Role.USER, content = note))
            }
            AppLogger.info(ChatViewModel.TAG, "[delegate_task] wrap-up turn injected reason=$reason turn=${turn + 1}/$turnCap")
        }
        // [T-subagent-turn-countdown] Warn BEFORE the tools are gone.
        //
        // The wrap-up block above is a cliff: it fires on the last round,
        // with the tools already withdrawn, so a child that spent its
        // budget investigating learns it is out of rounds at the exact
        // moment it can no longer write anything. That is the reported
        // failure — "it could only reply with a message, it could not save
        // the file". The cap is intentional; being ambushed by it is not.
        //
        // So give it the one fact it cannot work out for itself: how many
        // rounds are actually left. Tools still work on this turn, which is
        // what makes the warning actionable rather than an epitaph.
        // Skipped once the wrap-up has been injected — at that point the
        // count is zero and the wrap-up says so more forcefully.
        if (helperConfig != null && !helperWrapUpInjected && !helperTurnWarningInjected) {
            val remaining = turnCap - 1 - turn
            if (remaining in 1..com.openminis.app.agent.jobs.HelperRunner.TURN_WARNING_LEAD) {
                helperTurnWarningInjected = true
                val note = com.openminis.app.agent.jobs.HelperRunner.turnBudgetWarning(remaining)
                val lastIdx = agentHistory.lastIndex
                if (lastIdx >= 0 && agentHistory[lastIdx].role == LLMMessage.Role.USER) {
                    val last = agentHistory[lastIdx]
                    agentHistory[lastIdx] = if (last.contentParts.isEmpty()) last.copy(content = (last.content + "\n\n" + note).trim())
                    else last.copy(contentParts = last.contentParts + AgentContentPart.Text(note))
                } else {
                    agentHistory.add(LLMMessage(role = LLMMessage.Role.USER, content = note))
                }
                AppLogger.info(ChatViewModel.TAG, "[subagent_task] turn budget warning injected remaining=$remaining turn=${turn + 1}/$turnCap")
            }
        }
        // [37099b] Saat uyarısı — tur uyarısının ikizi.
        //
        // Ölçüm (2026-11-23): üç paralel denetçi 13-28 turda, yani tur
        // sınırına varmadan 11m30s'de süre doldu; hepsi final yazamadı.
        // Run'ı bitiren şey saat olduğu hâlde çocuk saatin varlığını
        // bilmiyordu: istemde tur sayısı vardı, dakika yoktu.
        if (helperConfig != null && !helperWrapUpInjected && !helperTimeWarningInjected) {
            val started = helperStartedAtMs
            val cfgMinutes = helperConfig?.minutes ?: 0
            if (started > 0L && cfgMinutes > 0) {
                val elapsedMs = System.currentTimeMillis() - started
                val remainingMin = cfgMinutes - (elapsedMs / 60_000L).toInt()
                if (remainingMin <= com.openminis.app.agent.jobs.HelperRunner.TIME_WARNING_LEAD_MINUTES) {
                    helperTimeWarningInjected = true
                    val note = com.openminis.app.agent.jobs.HelperRunner.timeBudgetWarning(remainingMin)
                    val lastIdx = agentHistory.lastIndex
                    if (lastIdx >= 0 && agentHistory[lastIdx].role == LLMMessage.Role.USER) {
                        val last = agentHistory[lastIdx]
                        agentHistory[lastIdx] = if (last.contentParts.isEmpty()) last.copy(content = (last.content + "\n\n" + note).trim())
                        else last.copy(contentParts = last.contentParts + AgentContentPart.Text(note))
                    } else {
                        agentHistory.add(LLMMessage(role = LLMMessage.Role.USER, content = note))
                    }
                    AppLogger.info(ChatViewModel.TAG, "[subagent_task] time budget warning injected remainingMin=$remainingMin turn=${turn + 1}/$turnCap")
                }
            }
        }
        // [T-sub-agents-steer] Deliver any course correction the parent
        // sent while this child was working. Placed AFTER the wrap-up
        // block on purpose: when both land in the same turn the "write the
        // deliverable now" instruction must be the last thing read.
        if (helperConfig != null) {
            val steers = synchronized(pendingSteerMessages) {
                val out = pendingSteerMessages.toList()
                pendingSteerMessages.clear()
                out
            }
            if (steers.isNotEmpty()) {
                val note = steers.joinToString("\n") {
                    "[Course correction from the delegating agent] $it"
                }
                // [T-android-subagent-steer-visible] Persist the correction
                // as a real user message in the CHILD's own transcript,
                // instead of only folding it into agentHistory.
                //
                // A steer is the parent doing what a person does when they
                // interject mid-task, so it belongs in the conversation the
                // same way. Appended to agentHistory alone it reached the
                // model and nothing else: opening the sub agent showed it
                // changing direction with nothing to explain why, and a
                // relaunch — which rebuilds agentHistory from the DB — lost
                // the instruction outright. Observed on device: three
                // "supplementary" steers were delivered (status=queued, all
                // consumed) and left no trace in any child transcript.
                //
                // Written as its own message rather than merged into the
                // preceding one, so it keeps its own row, timestamp and cell.
                // [T-android-bubble-anchor] Persisted BEFORE the bubble is
                // made, so the bubble can carry the row's id like every
                // other user bubble; retry / delete / edit find rows by it.
                val steerRow = runCatching {
                    chatRepository.appendMessage(
                        activeSessionId, "user",
                        """[{"type":"text","value":${escapeJson(note)}}]""",
                    )
                }.onFailure {
                    AppLogger.warning(ChatViewModel.TAG, "[subagent_task] steer persist failed: ${it.message}")
                }.getOrNull()
                agentHistory.add(LLMMessage(role = LLMMessage.Role.USER, content = note, dbMessageId = steerRow?.id))
                val steerUi = ChatMessage(
                    id = steerRow?.id ?: "steer_${System.currentTimeMillis()}",
                    role = "user",
                    content = note,
                )
                // Insert BEFORE the assistant bubble this turn streams into,
                // not at the end. runAgentLoop appends that bubble before the
                // loop starts, so `messages` already ends with it — appending
                // would put the correction visually AFTER the reply it was
                // meant to steer, reading as though it arrived too late to
                // matter. It belongs where a person's interjection would go:
                // above the turn that answers it.
                withContext(Dispatchers.Main) {
                    val cur = _messages.value
                    val at = cur.indexOfLast { it.id == assistantId }
                    _messages.value = if (at >= 0) {
                        cur.subList(0, at) + steerUi + cur.subList(at, cur.size)
                    } else {
                        cur + steerUi
                    }
                }
                AppLogger.info(ChatViewModel.TAG, "[subagent_task] steer delivered count=${steers.size} turn=${turn + 1}/$turnCap")
            }
        }

        // Context window management: offload large tool outputs in older
        // messages to disk when the policy threshold for this model's
        // context window is crossed. Stubs in agentHistory still tell the
        // model where to file_read the original content. Mirrors iOS
        // AIChatViewModel.swift:4549.
        // [T-anthropic-context-window] Use contextWindowTokens (heuristic-
        // backed) instead of the raw nullable field, so offload triggers at
        // the correct fraction for heuristic-only Claude/Gemini models (1M)
        // rather than never firing when contextWindow is unset.
        // [T-context-window-live-read] Live read per loop turn — a stale
        // snapshot inside a long-running agent turn is exactly the iOS
        // fcc22b66 item-3 bug.
        // [T-ctx-measure-outbound] System prompt + tool schemas ride on every
        // request; measure them for this iteration (the helper wrap-up path
        // drops the tools) so the guards and the calibration pair see the
        // real fixed share.
        contextFixedTokens = ContextSizeMeter.estimateFixedTokens(
            loopSystemPrompt,
            if (helperWrapUpInjected) emptyList() else agentTools,
        )
        effectiveContextWindowTokens()?.takeIf { it > 0 }?.let { window ->
            offloadContextIfNeeded(
                contextWindow = window,
                // [T-ctx-measure-outbound] Not `lastContextTokens`: after an
                // in-loop compaction that still describes the old request.
                lastContextTokens = measureOutboundContextTokens(),
            )
        }

        // [T-android-auto-compact-inloop] In-loop context guard (iOS
        // f70ac173). checkContextBeforeSend only runs at the SEND entry
        // point, so a single turn that fans out into many tool iterations
        // could blow past the thresholds mid-loop. Offload alone can't
        // recover when the bulk is the model's own text, and the turn would
        // slam into the provider's context ceiling.
        //
        // Runs AFTER offload so it judges the post-offload size.
        when (inLoopContextCheck(inLoopCompactions)) {
            ChatViewModel.InLoopContextAction.PROCEED -> {}
            ChatViewModel.InLoopContextAction.COMPACTED -> {
                // The next API call reads the freshly-compacted
                // effectiveAgentHistory automatically — compaction already
                // re-appends the recent turns, so no resume handoff is
                // needed. A compaction iteration is space management, not
                // task progress, so it must NOT consume a turn slot:
                // decrementing cancels this iteration's advance. The
                // ChatViewModel.MAX_AGENT_TURNS ceiling is never reset, and
                // maxInLoopCompactions bounds compact-thrash within a turn,
                // so a loop that keeps compacting cannot defeat the runaway
                // backstop.
                inLoopCompactions++

                // [T-android-inloop-compact-divider-order / GH#235] Seal the
                // bubble this run has been writing into and continue in a
                // FRESH one below the divider.
                //
                // `assistantId` is normally ONE bubble for the whole agent
                // loop, appended before the loop starts. compactAll() then
                // tail-appends the "N messages compacted" divider, which
                // lands AFTER that still-streaming bubble — and the loop
                // `continue`s and keeps appending thinking / tool blocks
                // into it. So every token produced after the compaction
                // rendered ABOVE the divider, reading as if fresh output had
                // been filed into already-compacted history. That is the
                // reported symptom.
                //
                // Starting a new bubble rather than moving the divider is
                // plan B, matching the iOS fix (e65540b69) so both platforms
                // carry the same semantics: output produced BEFORE the
                // compaction genuinely is pre-compaction history and belongs
                // above the line; output after it belongs below. It also
                // leaves compactAll()/appendSystemInfo untouched, so the
                // user-initiated `/compact` path — which anchors on a
                // finished message and is already correct — takes zero
                // regression risk.
                //
                // Reuses the seal+swap contract the queued-prompt injection
                // path already established (see injectQueuedPromptsAsNewTurn
                // and its call site): flush the finished bubble, clear the
                // per-turn accumulators, and point `assistantId` at a fresh
                // placeholder so subsequent writes target it.
                val sealedId = assistantId
                val freshAssistantId = "assistant_${System.currentTimeMillis()}"
                withContext(Dispatchers.Main) {
                    // Flush whatever the sealed bubble accumulated and stop
                    // it streaming, so it renders as finished history.
                    updateAssistantMessage(
                        sealedId,
                        accumulatedText,
                        false,
                        allToolBlocks,
                        isAwaitingModelResponse = false,
                    )
                    // If compaction fired before the bubble produced
                    // anything, it would render as an empty row stranded
                    // above the divider — drop it. Mirrors the iOS branch.
                    val sealed = _messages.value.firstOrNull { it.id == sealedId }
                    if (sealed != null &&
                        sealed.content.isEmpty() &&
                        sealed.toolBlocks.isEmpty()
                    ) {
                        _messages.value = _messages.value.filterNot { it.id == sealedId }
                        AppLogger.info(
                            ChatViewModel.TAG,
                            "[Compact] in-loop: dropped empty sealed bubble $sealedId",
                        )
                    }
                    _messages.value = _messages.value + ChatMessage(
                        id = freshAssistantId,
                        role = "assistant",
                        content = "",
                        isStreaming = true,
                        isAwaitingModelResponse = true,
                        thinkingLevel = turnThinkingLevel,
                    )
                }
                clearStreamFlushState(sealedId)
                if (_streamingById.value.containsKey(sealedId)) {
                    _streamingById.value = _streamingById.value - sealedId
                }
                // Same loop-scope reset the queued-prompt swap performs, so
                // the new bubble starts empty and buildTurnParts slices only
                // the new turn's blocks.
                assistantId = freshAssistantId
                liveTurn.markAssistant(turnGen, assistantId)
                accumulatedText = ""
                allToolBlocks.clear()
                allToolInputs.clear()
                toolInputChunkRings.clear()
                AppLogger.info(
                    ChatViewModel.TAG,
                    "[Compact] in-loop: sealed $sealedId, continuing in $freshAssistantId below the divider",
                )
                continue
            }
            ChatViewModel.InLoopContextAction.STOP -> {
                // The loop cannot present a modal mid-flight, so stop
                // safely: user-visible notice + resumable, without the
                // turn-limit error overwrite.
                AppLogger.warning(
                    ChatViewModel.TAG,
                    "[AutoCompact] stopping turn: context exhausted and compaction cannot recover",
                )
                // [T-android-inloop-stop-thinking-orphan] Finalize the
                // assistant message before leaving the loop.
                //
                // The placeholder was created with isStreaming = true /
                // isAwaitingModelResponse = true. Only updateAssistantMessage
                // (isStreaming = false) or finalizeAtTurnLimit ever clears
                // those, and this branch reaches NEITHER: appendSystemInfo
                // appends a SEPARATE system row and never touches the
                // placeholder, while `loopExitedNormally = true` below
                // deliberately skips finalizeAtTurnLimit at the loop tail.
                //
                // Without this the bubble stays on "Minis is thinking"
                // forever — the streamJob's finally only clears the GLOBAL
                // _isStreaming, not the per-message flags. Reachable with no
                // failure at all: ContextPolicy gives every model with a
                // context window under 64K `exhaustedOnly = true`, so
                // crossing the exhaust line lands here directly.
                withContext(Dispatchers.Main) {
                    updateAssistantMessage(
                        assistantId, accumulatedText, false, allToolBlocks,
                        isAwaitingModelResponse = false,
                    )
                    // Same orphan guard finalizeAtTurnLimit carries: the loop
                    // ran on IO while this hops to Main, so a late delta can
                    // re-add the side-channel entry after the drain, and
                    // mergeStreamingOverlay would then force isStreaming=true
                    // again with no further writer left to clear it.
                    clearStreamFlushState(assistantId)
                    if (_streamingById.value.containsKey(assistantId)) {
                        _streamingById.value = _streamingById.value - assistantId
                    }
                }
                // No persistAssistantTurn here: this guard runs BEFORE the
                // turn body, so nothing new has been produced yet and the
                // per-turn accumulators it would need
                // (turnStartBlockIndex / lastUsage / turnReasoningContent)
                // are not in scope. Everything from previous turns was
                // already persisted by those turns.
                appendSystemInfo(
                    text = "Context is full and could not be reduced further. " +
                        "Tap Continue to resume, or start a new chat.",
                    iconKind = "compact",
                )
                // [T-android-group-pause-badge-restamp] A LIVE interruption just
                // happened: this is a real entry into the paused state, so the
                // badge's 24h freshness stamp must be refreshed. Cancel any
                // unconsumed re-detection mark left by a prior load so it cannot
                // suppress the re-stamp here.
                markLiveInterruption()
                _canResume.value = true
                // Android's equivalent of iOS's `hitTurnLimit = false`: this
                // is a deliberate stop, NOT the runaway-ceiling path, so the
                // post-loop tail must not slap a fake "hit MAX_AGENT_TURNS" error
                // on it. finalizeAtTurnLimit is skipped; the notice above is
                // the user-visible explanation.
                stopDiagExit = "context-full"
                loopExitedNormally = true
                break
            }
        }

        // Mark where this turn's blocks start in allToolBlocks so we can persist
        // only the NEW parts from this turn (not the full accumulated history).
        // Matches iOS's per-turn RawMessage persistence.
        val turnStartBlockIndex = allToolBlocks.size
        // T307: per-delta StringBuilder for the running turn text + the
        // currently-open trailing text block. `turnText` snapshots are
        // taken (via .toString()) at flush boundaries only, never per
        // delta. `currentTextBlockSb` mirrors the trailing text block's
        // growing content; reset to a fresh builder whenever a new text
        // block opens (which happens after a tool_use / thinking break
        // interrupts the text run).
        val turnTextSb = StringBuilder()
        var currentTextBlockSb: StringBuilder? = null
        // [T-android-tool-splits-reply-fix] Index (into allToolBlocks) of
        // THIS turn's single text block, used only when the provider's
        // streamed content is monolithic (streamTextIsMonolithic — OpenAI
        // Chat Completions). -1 until the turn's first text delta. The
        // merge scope is ONE streamed response: text arriving after a
        // tool RESULT round-trip belongs to the NEXT agent-loop turn,
        // which is a separate assistant message — so genuine
        // multi-segment turns are unaffected by the merge.
        var turnTextBlockIdx = -1
        // One-shot observability: future endpoints that adopt qwen-style
        // post-tool_calls content chunking show up in the log.
        var loggedPostToolTextMerge = false
        // Materialise the active text block's StringBuilder into its
        // immutable content. Monolithic mode targets the tracked turn
        // text block — which may NOT be the last block once trailing
        // content arrived after tool_calls; ordered mode keeps the
        // original trailing-block behaviour.
        fun materializeActiveTextBlock() {
            val sb = currentTextBlockSb ?: return
            val idx = if (currentProvider.streamTextIsMonolithic) turnTextBlockIdx else allToolBlocks.lastIndex
            if (idx >= 0 && idx < allToolBlocks.size && allToolBlocks[idx].kind == "text") {
                allToolBlocks[idx] = allToolBlocks[idx].copy(content = sb.toString())
            }
        }
        val turnThinking = StringBuilder()
        // Opaque reasoning_content blob captured from the provider's
        // ReasoningContent stream chunk. When set (including empty string),
        // takes precedence over turnThinking concatenation so the exact
        // server-emitted value round-trips on the next request — DeepSeek V4
        // emits "" legitimately and fabricated text would be in-context-learned.
        var turnReasoningBlob: String? = null
        // T321: capture finish_reason from LLMStreamChunk.Finished so we can
        // log it at turn-end alongside the empty-turn warning.
        var turnFinishReason: String? = null
        // [FIX-261018-12] stop_details of a refusal, for the error text.
        var turnRefusalCategory: String? = null
        var turnRefusalExplanation: String? = null
        var lastUsage: LLMUsage? = null
        // [T-usage-step1] Usage of the attempt currently streaming, merged
        // field by field (UsageChunkMerger). Reset when an attempt starts so
        // a retried or fallen-back request never maxes against the previous
        // attempt; lastUsage keeps that attempt's value until the new one
        // reports, as before.
        var attemptUsage: LLMUsage? = null
        // [T-android-token-usage-output-speed] Wall-clock milliseconds this
        // turn spent streaming, accumulated across every attempt (a
        // retried 5xx streams more than once). Persisted with the turn's
        // usage row so Output Speed survives an app restart, like every
        // other figure in the Token Usage sheet — unlike iOS, which keeps
        // its equivalent in memory and loses it when the VM goes away.
        var turnStreamMs = 0L
        // [T-android-maxtokens-stale-log] max_tokens is sized per request
        // from THAT request's predicted input (dynamicMaxTokens(…,
        // dispatchInputTokens) at the dispatch below), like iOS. A second,
        // unused call here sized it from the PREVIOUS turn's reported input
        // and logged that number — field log: "dynamicMaxTokens: 8730" while
        // the request went out with 16384. Removed.
        val toolCalls = mutableListOf<Triple<String, String, JSONObject>>() // id, name, args
        // [T-android-gemini3-thoughtsig / #179] toolCallId -> Gemini 3.x
        // thoughtSignature for this turn's calls (null for other providers).
        val toolCallSignatures = mutableMapOf<String, String>()

        // [T-dedupe-toolcallid 03fbcbfd] Per-turn dedupe of tool_call_id.
        // Some upstream OpenAI-compatible gateways occasionally emit
        // multiple parallel tool_calls with the SAME id but different
        // name/args. Sending both back unchanged trips the receiver's
        // uniqueness check (HTTP 400 "duplicate tool_call_id"). Mirror
        // the iOS fix: the FIRST occurrence keeps the raw id, second
        // becomes "<id>-2", third "<id>-3", etc.
        //
        // Three pieces of state because Android routes ToolInputDelta
        // by chunk.id (iOS routes by name) and OpenAI emits ALL completes
        // together after finish_reason — so we can't drop the
        // "currently in-flight" map by the time completes arrive.
        //
        //   dedupeStartCounts    raw id → # ToolUseStart events seen
        //   dedupeCompleteCounts raw id → # ToolCallComplete events seen
        //   inFlightRenamedId    raw id → renamed id of the tool currently
        //                        streaming deltas (overwritten on each start)
        //
        // Start/complete ordering match: OpenAI streams emit tools in
        // `index` order at finish_reason, mirroring start order.
        val dedupeStartCounts = mutableMapOf<String, Int>()
        val dedupeCompleteCounts = mutableMapOf<String, Int>()
        val inFlightRenamedId = mutableMapOf<String, String>()
        fun dedupeToolStartId(raw: String): String {
            val n = (dedupeStartCounts[raw] ?: 0) + 1
            dedupeStartCounts[raw] = n
            val renamed = if (n == 1) raw else "$raw-$n"
            if (n > 1) {
                AppLogger.warning(ChatViewModel.TAG_STREAM, "[ToolDedupe] duplicate tool_call id on stream start: '$raw' #$n -> renamed '$renamed'")
            }
            inFlightRenamedId[raw] = renamed
            return renamed
        }
        fun dedupeToolInputId(raw: String): String =
            inFlightRenamedId[raw] ?: raw
        fun dedupeToolCompleteId(raw: String): String {
            val n = (dedupeCompleteCounts[raw] ?: 0) + 1
            dedupeCompleteCounts[raw] = n
            return if (n == 1) raw else "$raw-$n"
        }

        // Stream the response — with auto-retry on transient errors, then fallback.
        // callbackFlow wraps throws into CancellationException(cause=LLMError),
        // so we catch at collect level and unwrap.
        var collectDone = false
        var retryAttempt = 0  // per-turn auto-retry counter (resets on each new turn)
        // [T-callback-queued-reminder] The reminder this turn's request
        // carries, kept across its retries so every attempt sends the same
        // text. See QueuedCallbackReminder.
        var callbackReminder: QueuedCallbackReminder.Plan? = null
        while (!collectDone) {
            // [ISS-036, T-provider-live-check] Before every request: is the
            // provider this turn is about to use still there and enabled?
            // A stream already open is never interrupted - this only runs
            // when a new request is about to go out. No request is sent to
            // a removed provider.
            val liveProblem = currentIdentity?.let { id ->
                val inst = providerRepository.instance(id.instanceId)
                ProviderAvailability.problem(instanceExists = inst != null, instanceEnabled = inst?.isEnabled == true)
            }
            if (liveProblem != null) {
                val id = currentIdentity!!
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "[ProviderLiveCheck] ${id.modelName} (${id.instanceLabel}) $liveProblem — " +
                        "group=${_selectedGroupId.value != null}",
                )
                // A conversation pinned to one model has nowhere to move to:
                // say which provider went away instead of sending a request
                // that can only fail. (Like iOS, the default-group fallback
                // a pinned session uses for quota errors does not apply.)
                if (_selectedGroupId.value == null) {
                    throw com.openminis.app.data.model.LLMError.ProviderError(
                        when (liveProblem) {
                            ProviderAvailability.Problem.REMOVED ->
                                context.getString(R.string.provider_live_check_removed_message, id.instanceLabel, id.modelName)
                            ProviderAvailability.Problem.DISABLED ->
                                context.getString(R.string.provider_live_check_disabled_message, id.instanceLabel, id.modelName)
                        },
                    )
                }
            }
            try {
                // [ISS-036] In a group, an unusable provider moves on through
                // the ordinary fallback below (tried-set, reason trail,
                // "Switched to" notice, binding update). Thrown inside the
                // try so it takes that path; ProviderError is not transient,
                // so the same-model retry ladder never re-sends it.
                if (liveProblem != null) {
                    throw com.openminis.app.data.model.LLMError.ProviderError(
                        context.getString(
                            if (liveProblem == ProviderAvailability.Problem.REMOVED) R.string.provider_live_check_removed
                            else R.string.provider_live_check_disabled,
                        ),
                    )
                }
                // [T-android-enhanced-cache] Stamp the per-turn Enhanced
                // Cache flag onto the active provider here — the single
                // choke point every turn passes through, regardless of how
                // currentProvider was (re)assigned by the fallback loop.
                // Non-Anthropic providers ignore it (cast fails silently).
                (currentProvider as? com.openminis.app.provider.anthropic.AnthropicProvider)
                    ?.enhancedCache = _enhancedCacheEnabled.value
                // [T-STALL-DIAG] First-chunk watchdog. The reported symptom
                // is "new session shows thinking… forever, UI empty, stop
                // button still armed" — which is indistinguishable, in the
                // current logs, between (a) the request never left, (b) it
                // left and the provider never answered, and (c) it answered
                // and the chunks were routed to the wrong session's UI.
                //
                // Stamp the request as it goes out, then have a detached
                // watchdog report every 10s while NOT ONE chunk has arrived.
                // Silence here + no network error = the request is hung
                // below the provider (DNS/TCP/TLS/read), which no existing
                // log covers. `firstChunkSeen` is flipped in the collector.
                val streamStartMs = android.os.SystemClock.elapsedRealtime()
                val firstChunkSeen = java.util.concurrent.atomic.AtomicBoolean(false)
                val diagSid = activeSessionId
                // [37096] Sağlık göstergesi: turun gerçek anlarını buradan
                // izliyoruz. Çekirdek (.15) vardı ama hiçbir yerden
                // çağrılmıyordu; anahtar varsayılan açık olduğu için
                // kullanıcı açık bir anahtar görüp hiçbir şey görmüyordu.
                com.openminis.app.ozel.ChatHealthBridge.requestStarted(context, diagSid)
                println(
                    "[T-STALL-DIAG] stream REQUEST-OUT sid=$diagSid turn=$turn " +
                        "provider=${currentProvider.javaClass.simpleName} " +
                        "historySize=${agentHistory.size}",
                )
                val firstChunkWatchdog = viewModelScope.launch(Dispatchers.IO) {
                    var waited = 0L
                    while (!firstChunkSeen.get()) {
                        kotlinx.coroutines.delay(10_000L)
                        if (firstChunkSeen.get()) break
                        waited += 10_000L
                        println(
                            "[T-STALL-DIAG] stream NO-FIRST-CHUNK sid=$diagSid turn=$turn " +
                                "waitedMs=$waited provider=${currentProvider.javaClass.simpleName} " +
                                "— request sent, provider has returned NOTHING (not even message_start)",
                        )
                    }
                }
                try {
                // [T-scheduled-tool-prefill] A prefilled turn streams the
                // calls that were decided ahead of time instead of asking the
                // provider. Everything downstream of `collect` is the same code a
                // model-emitted call runs through: the tool card, dispatch,
                // persistence as tool_use + tool_result rows, agentHistory. The
                // request-side bookkeeping below (persona reminder, context meter,
                // payload audit) describes a request that is not made, so it is
                // skipped. Consumed here, on the first attempt, so a retry of this
                // turn could never replay it (the scripted stream cannot fail).
                val scriptedTurn = pendingScriptedTurn?.takeUnless { helperWrapUpInjected }
                pendingScriptedTurn = null
                val turnChunks: kotlinx.coroutines.flow.Flow<LLMStreamChunk> = if (scriptedTurn != null) {
                    AppLogger.info(
                        ChatViewModel.TAG_STREAM,
                        "[ScheduledPrefill] turn=$turn streaming ${scriptedTurn.calls.size} prefilled tool call(s) " +
                            "[${scriptedTurn.calls.joinToString { it.toolName + ":" + it.id }}] in place of a model request",
                    )
                    kotlinx.coroutines.flow.flowOf(*scriptedTurn.asStreamChunks().toTypedArray())
                } else {
                    // Route through effectiveAgentHistory() so a populated
                    // [_compactSummary] is prepended as a `<context-summary>`
                    // user message. Falls through to the raw agentHistory when
                    // no compact has happened, so the common path stays zero-copy.
                    // [T-longctx-persona-reminder-cachebreak] Past ~100k
                    // tokens, remind the model that the user's SOUL.md /
                    // GLOBAL.md rules at the head of the system prompt still
                    // apply (issue #37).
                    //
                    // This used to rewrite the outbound copy's LAST message on
                    // every round, which broke the prompt cache (the "last
                    // message" differs each round, so already-cached history
                    // kept changing) and fused the reminder onto ToolResult
                    // content (a file read looked like it carried an injected
                    // tag). Now it is APPENDED to agentHistory as its own
                    // persisted message, at most once per
                    // [personaReminderRearmTokens] of context growth — earlier
                    // bytes are never touched, so the cache prefix still hits.
                    if (personaReminderIsDue(lastContextTokens)) {
                        appendPersonaReminderToHistory(lastContextTokens)
                    }
                    // [T-ctx-builder] One pure entry builds the request: summary
                    // injection + orphan repair (the outbound history), then the
                    // request image budget and, outermost, the GH#352 payload
                    // audit ([T-android-payload-size-audit]), so it sees exactly
                    // what goes on the wire.
                    // [T-ctx-measure-outbound] Record our estimate of THIS request
                    // (pre-budget, like every measurement) so the provider's count
                    // for it calibrates the meter, and size max_tokens from it.
                    var dispatchInputTokens = 0
                    val requestContext = RequestContextBuilder.build(requestContextInput()) { outboundHistory ->
                        dispatchInputTokens = recordContextDispatch(outboundHistory, currentProvider.model)
                        AppLogger.info(
                            ChatViewModel.TAG,
                            "[CtxMeter] dispatch model=${currentModel?.id ?: "?"} estimate=$lastDispatchEstimate " +
                                "ratio=${"%.3f".format(lastDispatchRatio)} predicted=$dispatchInputTokens " +
                                "maxTokens=${dynamicMaxTokens(currentProvider, dispatchInputTokens)}",
                        )
                    }
                    // [T-callback-queued-reminder] A finished sub agent
                    // callback waiting in the queue is mentioned once, on
                    // this request only: appended to the copy that goes to
                    // the provider, never to agentHistory. Not on the
                    // tool-less wrap-up turn, which is ending anyway.
                    var requestMessages = requestContext.messages
                    if (!helperWrapUpInjected) {
                        val reminder = callbackReminder ?: QueuedCallbackReminder.plan(_promptQueue.value)
                        val withReminder = reminder?.let { QueuedCallbackReminder.inject(requestMessages, it.text) }
                        if (reminder != null && withReminder != null) {
                            AppLogger.info(
                                ChatViewModel.TAG_STREAM,
                                "[CallbackReminder] turn=$turn request carries a reminder for ${reminder.promptIds.size} queued " +
                                    "sub agent result(s)${if (callbackReminder != null) " (retry, same text)" else ""}",
                            )
                            callbackReminder = reminder
                            requestMessages = withReminder
                        }
                    }
                    currentProvider.streamMessage(
                        requestMessages,
                        loopSystemPrompt, dynamicMaxTokens(currentProvider, dispatchInputTokens),
                        tools = if (helperWrapUpInjected) emptyList() else agentTools,
                        // [T-switch-model-thinking-gate] Gate on the provider that
                        // serves THIS turn. selectEntry swaps the class-level
                        // currentModel mid-turn while the turn keeps its local
                        // provider, so reading the class-level model would send the
                        // NEW model's reasoning decision to the OLD model.
                        thinkingLevel = if (currentProvider.model.supportsReasoning == true) _thinkingLevel.value else ThinkingLevel.OFF,
                    )
                }
                attemptUsage = null
                turnChunks.collect { chunk ->
            // [T-STALL-DIAG] Mark first byte back from the provider and log
            // the time-to-first-chunk once per turn.
            if (firstChunkSeen.compareAndSet(false, true)) {
                // [37096] İlk parça = TTFB. Sağlık çipi "cevap veriyor mu"
                // sorusunu buradan öğreniyor.
                com.openminis.app.ozel.ChatHealthBridge.firstChunk(diagSid)
                // [T-callback-queued-reminder] The provider is answering the
                // request that carried the reminder: those jobs are done
                // with. Marked here rather than at send so a request that
                // never got through does not use the reminder up.
                // update{} (compare-and-set): a callback being enqueued on
                // the main thread at this moment must not be overwritten.
                callbackReminder?.let { sent ->
                    _promptQueue.update { QueuedCallbackReminder.markSent(it, sent) }
                    AppLogger.info(ChatViewModel.TAG_STREAM, "[CallbackReminder] turn=$turn marked ${sent.promptIds.size} queued sub agent result(s) as reminded")
                }
                // [T-switch-model-retry-counter-reset] The retried attempt is
                // producing output, so the ladder is done. isBoundToAbandonedModel()
                // reads these counters; left set until the stream COMPLETES, a
                // healthy turn that needed one retry looked like a ghost retry and
                // a model switch cancelled it. iOS clears them on stream open.
                _autoRetryAttempt.value = 0
                _autoRetryCountdown.value = 0
                println(
                    "[T-STALL-DIAG] stream FIRST-CHUNK sid=$diagSid turn=$turn " +
                        "ttfbMs=${android.os.SystemClock.elapsedRealtime() - streamStartMs} " +
                        "kind=${chunk.javaClass.simpleName}",
                )
            }
            when (chunk) {
                is LLMStreamChunk.ThinkingDelta -> {
                    turnThinking.append(chunk.text)
                    // [T-android-live-update-content] Surface the
                    // thinking phase to the FGS notification / overlay.
                    // Deduped inside the tracker, so per-token cost is
                    // one StateFlow read.
                    SessionActivityTracker.setThinking(true)
                    // Update thinking block in UI
                    val thinkIdx = allToolBlocks.indexOfFirst { it.kind == "thinking" && it.id == "thinking_$turn" }
                    if (thinkIdx < 0) {
                        allToolBlocks.add(AssistantBlock(
                            id = "thinking_$turn",
                            kind = "thinking",
                            content = turnThinking.toString(),
                            toolTitle = "Thinking",
                        ))
                    } else {
                        allToolBlocks[thinkIdx] = allToolBlocks[thinkIdx].copy(content = turnThinking.toString())
                    }
                    withContext(Dispatchers.Main) {
                        updateAssistantMessage(assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks)
                    }
                }
                is LLMStreamChunk.Text -> {
                    // [T-android-live-update-content] Visible text ends the
                    // thinking phase (deduped inside the tracker).
                    SessionActivityTracker.setThinking(false)
                    // [T-android-readaloud-stop-stale] First actual text of
                    // this reply — stop the previous reply's Read Aloud so
                    // old and new audio don't overlap. Deferred to here
                    // rather than fired from send() on purpose: while the
                    // model is still thinking there is nothing to supersede
                    // the old speech with, so it keeps playing until real
                    // new text arrives.
                    if (!didStopStaleReadAloud) {
                        didStopStaleReadAloud = true
                        _stopStaleReadAloud.tryEmit(Unit)
                    }
                    // Mark thinking block as done when text starts flowing
                    val thinkIdx = allToolBlocks.indexOfFirst { it.kind == "thinking" && it.id == "thinking_$turn" }
                    if (thinkIdx >= 0 && allToolBlocks[thinkIdx].toolStatus != ToolBlockStatus.SUCCESS) {
                        allToolBlocks[thinkIdx] = allToolBlocks[thinkIdx].copy(toolStatus = ToolBlockStatus.SUCCESS)
                    }
                    // T307: append-only on the StringBuilder; .toString()
                    // is taken once below at flush time, not per delta.
                    turnTextSb.append(chunk.text)
                    // Append to the trailing text block — or open a new one if the last
                    // block isn't a text block (i.e. a tool call or thinking was in between).
                    // This preserves the chronological interleaving of text and tool calls
                    // across a single assistant turn. The block's `content` field stays
                    // immutable String — we keep a parallel StringBuilder for the active
                    // block and materialise via .toString() only on flush.
                    val lastIdx = allToolBlocks.lastIndex
                    val monolithic = currentProvider.streamTextIsMonolithic
                    val activeSb = if (monolithic && turnTextBlockIdx >= 0 && currentTextBlockSb != null) {
                        // [T-android-tool-splits-reply-fix] Chat Completions
                        // content is ONE string per response — a content
                        // delta arriving after tool_calls deltas (qwen
                        // chunking artifact) is still part of the same
                        // pre-tool sentence. Merge it back instead of
                        // fabricating a post-tool text block, which split
                        // sentences mid-word in the chat UI. Scope: this
                        // streamed response only (see turnTextBlockIdx).
                        if (!loggedPostToolTextMerge &&
                            allToolBlocks.subList(turnTextBlockIdx + 1, allToolBlocks.size).any { it.kind == "tool_use" }
                        ) {
                            loggedPostToolTextMerge = true
                            AppLogger.info(
                                ChatViewModel.TAG_STREAM,
                                "[T-android-tool-splits-reply-fix] post-tool_calls content delta merged into pre-tool text block (model=${currentProvider.model.id})",
                            )
                        }
                        currentTextBlockSb!!.append(chunk.text)
                        currentTextBlockSb!!
                    } else if (!monolithic && lastIdx >= 0 && allToolBlocks[lastIdx].kind == "text" && currentTextBlockSb != null) {
                        currentTextBlockSb!!.append(chunk.text)
                        currentTextBlockSb!!
                    } else {
                        // New text run — either first text after a tool_use/thinking
                        // break, or first text in this turn. Open a fresh block AND
                        // a fresh accumulator. The new block's content carries the
                        // first delta verbatim; subsequent deltas append to the SB.
                        val freshSb = StringBuilder(chunk.text)
                        currentTextBlockSb = freshSb
                        val block = AssistantBlock(
                            id = "text_${turn}_${allToolBlocks.size}",
                            kind = "text",
                            content = chunk.text,
                        )
                        if (monolithic) {
                            // Single text block per response. If tool blocks
                            // already arrived (content-after-tool_calls
                            // chunking with no preface text), insert BEFORE
                            // the first tool block of this turn so the
                            // persisted order matches the canonical
                            // {content, tool_calls} message shape.
                            val firstToolIdx = (turnStartBlockIndex until allToolBlocks.size)
                                .firstOrNull { allToolBlocks[it].kind == "tool_use" }
                            if (firstToolIdx != null) {
                                allToolBlocks.add(firstToolIdx, block)
                                turnTextBlockIdx = firstToolIdx
                            } else {
                                allToolBlocks.add(block)
                                turnTextBlockIdx = allToolBlocks.lastIndex
                            }
                        } else {
                            allToolBlocks.add(block)
                        }
                        freshSb
                    }
                    // T94 fix 2 + T256: tiered text-delta throttle. Mutate local
                    // state every delta (above) so block boundaries stay correct
                    // for ToolUseStart / ToolInputDelta which read allToolBlocks
                    // directly. Only push to _messages when the length-aware gate
                    // opens (or a newline lands during a short reply). Pending
                    // text lives in `pendingChunkSb` so the stream-end final
                    // flush at line ~3580 can drain it.
                    pendingChunkSb.append(chunk.text)
                    val len = turnTextSb.length
                    val unflushed = len - lastFlushedLen
                    val throttle = textDeltaThrottleMs(len)
                    val newlineFlush = len < 5_000 && chunk.text.contains('\n') && unflushed >= 50
                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastUiUpdateMs >= throttle || newlineFlush) {
                        lastUiUpdateMs = nowMs
                        lastFlushedLen = len
                        pendingChunkSb.setLength(0)
                        // Materialise SB → String for both the active block's
                        // content (so Compose sees an immutable snapshot) and
                        // for the assistant message body. These are O(n) calls
                        // but happen at throttled cadence, not per delta.
                        // (activeSb === currentTextBlockSb by construction.)
                        materializeActiveTextBlock()
                        val turnSnap = turnTextSb.toString()
                        withContext(Dispatchers.Main) {
                            com.openminis.app.diagnostics.StreamJitterProbe.publish("publish", accumulatedText.length + turnSnap.length)
                            updateAssistantMessage(assistantId, accumulatedText + turnSnap, true, allToolBlocks)
                        }
                    }
                }
                is LLMStreamChunk.ToolUseStart -> {
                    // [T-dedupe-toolcallid] Rewrite duplicate id ASAP — the
                    // renamed value drives the AssistantBlock.id used by
                    // ToolCallComplete / ToolInputDelta lookups and ends
                    // up as the persisted tool_call_id on the next request.
                    val toolUseId = dedupeToolStartId(chunk.id)
                    android.util.Log.d("ToolChain[VM]", "[turn=$turn] ToolUseStart id=$toolUseId name=${chunk.name}")
                    // Mark thinking block as done when tool use starts
                    val thinkIdx = allToolBlocks.indexOfFirst { it.kind == "thinking" && it.id == "thinking_$turn" }
                    if (thinkIdx >= 0 && allToolBlocks[thinkIdx].toolStatus != ToolBlockStatus.SUCCESS) {
                        allToolBlocks[thinkIdx] = allToolBlocks[thinkIdx].copy(toolStatus = ToolBlockStatus.SUCCESS)
                    }
                    // T154: when the last few text deltas landed inside the 50ms throttle
                    // window, the UI hadn't yet been pushed with the trailing text — and
                    // adding the tool_use block before that push freezes the preceding
                    // text fragment in StreamingMarkdownText (its `messageIsStreaming`
                    // flag flips off the next layout pass) with chars chopped off the
                    // end. Mirror iOS AnthropicAgentProvider.swift Step 1 / Step 2:
                    // first push the latest accumulated text *unthrottled* so the text
                    // block freezes at its complete value, yield to let Compose render
                    // it, then add the tool_use block in a separate transaction. The
                    // pendingChunkText/lastUiUpdateMs reset mirrors the throttle path
                    // so the next text delta doesn't try to flush stale state.
                    if (turnTextSb.isNotEmpty() && pendingChunkSb.isNotEmpty()) {
                        pendingChunkSb.setLength(0)
                        lastUiUpdateMs = System.currentTimeMillis()
                        lastFlushedLen = turnTextSb.length
                        // T307: pre-tool-use flush also materialises the
                        // active text block + a turn-text snapshot.
                        materializeActiveTextBlock()
                        // [T-android-tool-splits-reply-fix] Ordered mode:
                        // the tool block breaks the text run, so the next
                        // text delta opens a new block. Monolithic mode
                        // keeps the accumulator alive — same-response
                        // content deltas arriving after tool_calls merge
                        // back into the pre-tool text block instead.
                        if (!currentProvider.streamTextIsMonolithic) {
                            currentTextBlockSb = null
                        }
                        val turnSnap = turnTextSb.toString()
                        withContext(Dispatchers.Main) {
                            com.openminis.app.diagnostics.StreamJitterProbe.publish("pretool-flush", accumulatedText.length + turnSnap.length)
                            updateAssistantMessage(assistantId, accumulatedText + turnSnap, true, allToolBlocks)
                        }
                        yield()
                    }
                    // T256 tier 2: force the next ToolInputDelta to flush
                    // immediately by zeroing both gate timestamps. iOS does the
                    // same in .startToolUse (AIChatViewModel.swift:6075-6116) so
                    // the user sees the pill name/title arrive without waiting
                    // out the 1s/200ms gate.
                    lastFileToolInputMs = 0L
                    lastOtherToolInputMs = 0L
                    // Guard: only add if not already present (prevent duplicate blocks from repeated ToolUseStart)
                    if (allToolBlocks.none { it.id == toolUseId }) {
                        allToolBlocks.add(AssistantBlock(
                            id = toolUseId,
                            kind = "tool_use",
                            toolName = chunk.name,
                            toolStatus = ToolBlockStatus.STREAMING,
                            toolTitle = friendlyToolTitle(chunk.name),
                            startTimeMs = System.currentTimeMillis(),
                        ))
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks)
                        }
                    }
                }
                is LLMStreamChunk.ToolInputDelta -> {
                    // [T-dedupe-toolcallid] Translate to the currently-in-flight
                    // renamed id so the per-tool ring + block lookup match
                    // the block that ToolUseStart created.
                    val toolInputId = dedupeToolInputId(chunk.id)
                    // [T-android-log-hotpath] Fires per tool-argument chunk.
                    if (AppLogger.traceEnabled) {
                        android.util.Log.d("ToolChain[VM]", "[turn=$turn] ToolInputDelta id=$toolInputId len=${chunk.accumulated.length}")
                    }
                    // Maintain a per-tool ring of the most recent `accumulated`
                    // snapshots so the preflight validator below can dump them
                    // when an empty/invalid call is detected. Cheap (single
                    // append + bounded trim) and lives outside any throttle so
                    // every delta lands here.
                    val ring = toolInputChunkRings.getOrPut(toolInputId) { mutableListOf() }
                    ring.add(chunk.accumulated)
                    if (ring.size > ChatViewModel.TOOL_INPUT_CHUNK_RING_MAX) {
                        // Drop from the front so we keep the most recent N.
                        ring.subList(0, ring.size - ChatViewModel.TOOL_INPUT_CHUNK_RING_MAX).clear()
                    }
                    val idx = allToolBlocks.indexOfFirst { it.id == toolInputId }
                    if (idx >= 0) {
                        val prev = allToolBlocks[idx]
                        // Stream-parse partial JSON (mirrors iOS extractPartialStringValue):
                        //   - pull "tool_title" out early so the pill header updates live
                        //   - keep the raw accumulated JSON in toolArgs so detail-sheet
                        //     renderers (extractShellCommand, args.optString("command"), …)
                        //     can pick up fields as they appear.
                        //   - leave content empty during streaming (real output arrives
                        //     after ToolCallComplete).
                        val partialTitle = extractPartialStringValue("tool_title", chunk.accumulated)
                        val liveTitle = when {
                            !partialTitle.isNullOrEmpty() -> partialTitle
                            prev.toolTitle.isNotEmpty() && prev.toolTitle != prev.toolName -> prev.toolTitle
                            else -> friendlyToolTitle(prev.toolName)
                        }
                        allToolBlocks[idx] = prev.copy(
                            toolArgs = chunk.accumulated,
                            toolTitle = liveTitle,
                            content = "",
                        )
                        // T256 tier 2: gate UI push by tool kind. file_write/file_edit
                        // pump multi-KB JSON through the SSE — pushing every delta
                        // pegs the UI thread for no readable benefit (the user can't
                        // skim a partial JSON blob anyway). Mirrors iOS
                        // AIChatViewModel.swift:6229-6259 (1s file / 200ms other).
                        // Local state above is mutated unconditionally so when the
                        // gate eventually opens — or ToolCallComplete force-flushes —
                        // the latest accumulated args are pushed.
                        val toolName = prev.toolName
                        val isHeavyFileTool = toolName == "file_write" || toolName == "file_edit"
                        val gateMs = if (isHeavyFileTool) 1_000L else 200L
                        val nowMs = System.currentTimeMillis()
                        val lastTs = if (isHeavyFileTool) lastFileToolInputMs else lastOtherToolInputMs
                        if (nowMs - lastTs >= gateMs) {
                            if (isHeavyFileTool) lastFileToolInputMs = nowMs
                            else lastOtherToolInputMs = nowMs
                            withContext(Dispatchers.Main) {
                                updateAssistantMessage(assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks)
                            }
                        }
                    }
                }
                is LLMStreamChunk.ToolCallComplete -> {
                    // [T-dedupe-toolcallid] Rewrite duplicate id so the
                    // persisted tool_calls list, the block lookup, and
                    // the downstream tool-result join all key on the
                    // same value (matches the rename applied at start).
                    val toolCompleteId = dedupeToolCompleteId(chunk.id)
                    android.util.Log.d("ToolChain[VM]", "[turn=$turn] ToolCallComplete id=$toolCompleteId name=${chunk.name} args=${chunk.args.toString().take(300)}")
                    toolCalls.add(Triple(toolCompleteId, chunk.name, chunk.args))
                    // [T-android-gemini3-thoughtsig / #179] Stash the Gemini
                    // 3.x thought signature keyed by the (deduped) tool call id.
                    chunk.thoughtSignature?.let { toolCallSignatures[toolCompleteId] = it }
                    val idx = allToolBlocks.indexOfFirst { it.id == toolCompleteId }
                    if (idx >= 0) {
                        val providedTitle = chunk.args.optString("tool_title", "").takeIf { it.isNotEmpty() }
                        val title = providedTitle ?: friendlyToolTitle(chunk.name)
                        // PENDING — JSON params fully received, waiting for execution
                        // dispatcher to invoke the tool. executeTool() flips to RUNNING.
                        allToolBlocks[idx] = allToolBlocks[idx].copy(
                            toolStatus = ToolBlockStatus.PENDING,
                            toolTitle = title,
                            toolArgs = chunk.args.toString(),
                            content = "", // Clear ToolInputDelta JSON accumulation before real output arrives
                            // [T-android-gemini3-thoughtsig / #179] Persist the
                            // signature onto the block so buildTurnParts (the DB
                            // path) round-trips it. Preserve any prior value if
                            // this chunk lacked one.
                            thoughtSignature = chunk.thoughtSignature ?: allToolBlocks[idx].thoughtSignature,
                        )
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks)
                        }
                    }
                }
                is LLMStreamChunk.Usage -> {
                    // [T-usage-step1] Merge instead of replace: Anthropic's
                    // message_delta carries only output_tokens, and replacing
                    // dropped the input and cache from message_start.
                    attemptUsage = com.openminis.app.usage.UsageChunkMerger.merge(attemptUsage, chunk.usage)
                    lastUsage = attemptUsage
                    // Update context token count for next turn's dynamicMaxTokens()
                    // and publish to _lastTurnContextTokens so the ContextPolicy
                    // gate in [checkContextBeforeSend] can see the latest pressure
                    // without a DB round-trip.
                    if (chunk.usage.latestContextTokens > 0) {
                        lastContextTokens = chunk.usage.latestContextTokens
                    } else if (chunk.usage.inputTokens > 0) {
                        // Fallback when a provider omits latestContextTokens: inputTokens is
                        // now fresh-only (cached portion subtracted in the parser), so add the
                        // cache back to recover the true context size — otherwise a high
                        // cache-hit turn would under-report context pressure and skip offload.
                        lastContextTokens = chunk.usage.inputTokens +
                            (chunk.usage.cacheReadInputTokens ?: 0) +
                            (chunk.usage.cacheCreationInputTokens ?: 0)
                    }
                    if (lastContextTokens > 0) {
                        _lastTurnContextTokens.value = lastContextTokens
                        // [T-ctx-measure-outbound] Pair the report with our
                        // estimate of the same request; the pair (persisted
                        // with the turn) is what capacity decisions use.
                        calibrateContextSize(lastContextTokens)
                        lastInLoopCompactionMadeNoProgress = false
                        // [T-ctx-valve-rearm] An accepted request is fresh
                        // evidence, so the once-per-evidence uncalibrated
                        // send is available again. With a smoothed ratio one
                        // success no longer pulls a too-high ratio all the
                        // way down; without this the NEXT iteration of the
                        // same loop could stop as "over the window" right
                        // after the provider accepted a same-size request.
                        // A rejection does not re-arm it, so a real
                        // overflow still stops.
                        sentPastExtrapolatedLimitThisLoop = false
                        // [T-android-context-usage-hint] Mid-loop path: a
                        // turn that runs tools for minutes should not stay
                        // silent until it finishes, so a genuine upward
                        // crossing surfaces immediately. `crossingOnly`
                        // keeps this from re-announcing a tier the user is
                        // merely sitting in. This also refreshes the glow
                        // on every usage chunk, which is why the border
                        // colour tracks pressure continuously.
                        withContext(Dispatchers.Main) {
                            publishContextUsage(crossingOnly = true)
                        }
                    }
                }
                is LLMStreamChunk.ReasoningContent -> {
                    // Opaque reasoning blob (DeepSeek/Kimi reasoning_content) — record
                    // on the last assistant turn so it echoes back on the next request.
                    // Empty strings are preserved (DeepSeek V4 emits "" on non-thinking
                    // turns and we must round-trip exactly that). No live UI surface;
                    // the thinking panel is driven by ThinkingDelta events above.
                    turnReasoningBlob = chunk.content
                }
                is LLMStreamChunk.Finished -> {
                    // T321: stash for empty-turn diagnostic logging below.
                    turnFinishReason = chunk.stopReason
                    turnRefusalCategory = chunk.refusalCategory
                    turnRefusalExplanation = chunk.refusalExplanation
                }
                is LLMStreamChunk.Started -> { /* no-op */ }
                is LLMStreamChunk.MediaAttachment -> {
                    // [T-codex-gpt-image2-oauth-android] Model-generated
                    // media (gpt-image-2 image). Inline chat display is out
                    // of scope for this change — the image is delivered via
                    // sendMessage→LLMResponse.mediaAttachments for the
                    // minis-model-use CLI path. No-op here so the chat agent
                    // loop compiles with the new chunk variant.
                }
            }
                }  // end collect
                // T94 fix 2: flush any text that landed in the throttle
                // window after the last UI tick. The retry-rollback /
                // turn-finalize paths below assume _messages reflects all
                // accumulated text-deltas, so we must not leave the last
                // 0-50ms worth on the floor.
                if (pendingChunkSb.isNotEmpty()) {
                    pendingChunkSb.setLength(0)
                    // T307: also flush the active text block's pending
                    // tail and snapshot turnText.
                    materializeActiveTextBlock()
                    val turnSnap = turnTextSb.toString()
                    withContext(Dispatchers.Main) {
                        com.openminis.app.diagnostics.StreamJitterProbe.publish("final-flush", accumulatedText.length + turnSnap.length)
                        updateAssistantMessage(assistantId, accumulatedText + turnSnap, true, allToolBlocks)
                    }
                }
                // T256: reset throttle bookkeeping for the next turn so the
                // first delta of the next assistant message fires immediately
                // rather than coalescing against this turn's stale baseline.
                lastFlushedLen = 0
                lastUiUpdateMs = 0L
                lastFileToolInputMs = 0L
                lastOtherToolInputMs = 0L
                collectDone = true
                // [T-android-fallback-chain-refill] A turn that streamed
                // cleanly ends the failure streak: whatever was wrong with
                // the members we skipped may well have passed, and holding
                // them out for the rest of a long tool run is what left
                // later turns with no candidates at all. Keep the CURRENT
                // entry in the set so an immediate re-failure still moves
                // off it rather than retrying the same model first.
                if (triedEntryIds.size > 1) {
                    triedEntryIds.clear()
                    _activeEntryId.value?.let { triedEntryIds.add(it) }
                }
                // Stream completed without error — clear any lingering retry UI state.
                if (_autoRetryAttempt.value != 0 || _autoRetryCountdown.value != 0) {
                    _autoRetryAttempt.value = 0
                    _autoRetryCountdown.value = 0
                }
                } finally {
                    // [T-STALL-DIAG] Always stop the first-chunk watchdog —
                    // success, error, or cancellation — so it can never
                    // outlive its turn and spam the log.
                    firstChunkWatchdog.cancel()
                    if (!firstChunkSeen.get()) {
                        println(
                            "[T-STALL-DIAG] stream ENDED-WITHOUT-CHUNK sid=$diagSid turn=$turn " +
                                "elapsedMs=${android.os.SystemClock.elapsedRealtime() - streamStartMs}",
                        )
                    }
                    // [T-android-token-usage-output-speed] Accumulate here,
                    // in `finally`, so a turn that streamed for 20s and
                    // then failed still contributes the seconds it really
                    // spent. elapsedRealtime is monotonic, so a clock
                    // change or a doze cannot produce a negative interval.
                    turnStreamMs += android.os.SystemClock.elapsedRealtime() - streamStartMs
                    // [37096] Tur kapandı (başarı ya da hata). `finally`
                    // tek yer olduğu için burada bir kez çağrılıyor; hata
                    // durumu köprü tarafından korunuyor.
                    com.openminis.app.ozel.ChatHealthBridge.finished(diagSid)
                }
            } catch (e: Exception) {
                if (e is CancellationException && e.cause == null) throw e  // real job cancellation
                val actual = unwrapFlowException(e)
                val isRateLimit = actual is com.openminis.app.data.model.LLMError.RateLimited
                // [37096] Hata turu: çip "429 / 503 / NET" gibi kısa bir
                // etiket gösteriyor. Oturum kimliği burada
                // `activeSessionId` — `diagSid` try bloğunun içinde tanımlı
                // ve catch'ten görünmez.
                runCatching {
                    com.openminis.app.ozel.ChatHealthBridge.failed(
                        activeSessionId,
                        label = actual.javaClass.simpleName,
                        httpStatus = (actual as? com.openminis.app.data.model.LLMError)?.httpServerErrorStatus,
                    )
                }
                // [T-android-503-fallback] A confirmed HTTP 5xx, taken from
                // the structured status the provider mappers now attach.
                //
                // This used to be `ProviderError && detail matches [5][0-9]{2}`,
                // which was wrong in both directions. It missed the common
                // case: every provider maps 500/502/503/504/529 to
                // TransientError, so an ordinary 503 (including the
                // `no_available_workers` / circuit-breaker-open bodies users
                // reported) was never 5xx here — under the `default` strategy
                // it exhausted the same-model retries and then threw instead
                // of moving to the next model in the group, contradicting the
                // group setting's own description. And it over-matched: the
                // unanchored regex read any three digits starting with 5,
                // so a "5000 tokens" message counted as a server error.
                //
                // Deliberately NOT `actual is TransientError`: local failures
                // (dead network, TTFB timeout, empty stream) map to
                // TransientError with no status, and switching models cannot
                // help those.
                val is5xx = (actual as? com.openminis.app.data.model.LLMError)
                    ?.isHttpServerError == true
                // Auto-retry on transient network/5xx/transient errors on the SAME provider
                // before considering a fallback (mirrors iOS streamWithAutoRetry).
                // Rate limits are provider-level signals that should trigger fallback immediately,
                // not retry on the same provider.
                // [T-android-503-fallback] Retry membership is unchanged by
                // the is5xx rewrite above. It stays keyed on the error CLASS
                // so a 5xx the provider already judged permanent for this
                // model (OpenAI maps 503 + `no_available_providers` /
                // `model_not_found` to ProviderError) keeps falling back
                // immediately rather than newly sitting through three
                // same-model retries that its own body says are pointless.
                val isTransient = actual is com.openminis.app.data.model.LLMError.NetworkError ||
                    actual is com.openminis.app.data.model.LLMError.TransientError
                if (isTransient && retryAttempt < ChatViewModel.AUTO_RETRY_DELAYS_SEC.size) {
                    // [T-android-stop-retry-countdown] A stopped turn must
                    // not start a countdown: the failure it would show is
                    // most likely the Stop itself (OkHttp reports a
                    // cancelled call as an IOException, i.e. NetworkError).
                    // Mirrors iOS streamWithAutoRetry's checkCancellation.
                    if (!kotlin.coroutines.coroutineContext.isActive) throw CancellationException("stopped before retry countdown")
                    val delaySec = ChatViewModel.AUTO_RETRY_DELAYS_SEC[retryAttempt]
                    retryAttempt += 1
                    val errDesc = actual.message ?: actual.javaClass.simpleName
                    Log.w(ChatViewModel.TAG, "🔁 Transient error on ${currentProvider.model.displayName}, retry $retryAttempt/${ChatViewModel.AUTO_RETRY_DELAYS_SEC.size} in ${delaySec}s: $errDesc")
                    withContext(Dispatchers.Main) {
                        _autoRetryAttempt.value = retryAttempt
                        // [T-android-retry-badge] No red "<error> — retrying (n/3)…"
                        // bar any more: a retry is not a failure the user acts on,
                        // and the bar vanished afterwards with no trace. The row
                        // shows "<name> is thinking…" with a yellow "↻ n/3" badge
                        // (autoRetryAttempt), whose sheet lists this generation's
                        // retries. Only a final failure, after the ladder and any
                        // fallback, reaches the error banner (unchanged).
                        _retryLog.value = RetryLog.append(
                            _retryLog.value,
                            attempt = retryAttempt,
                            maxAttempts = ChatViewModel.AUTO_RETRY_DELAYS_SEC.size,
                            atMs = System.currentTimeMillis(),
                            error = errDesc,
                            model = currentProvider.model.displayName,
                            endpoint = _providerName.value.ifBlank { null },
                            delaySec = delaySec,
                        )
                        // Awaiting the retried response: keeps the typing row
                        // (and its badge) on screen under any partial output.
                        updateAssistantMessage(
                            assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks,
                            isAwaitingModelResponse = true,
                        )
                    }
                    try {
                        for (remaining in delaySec downTo 1) {
                            _autoRetryCountdown.value = remaining
                            kotlinx.coroutines.delay(1000)
                        }
                    } catch (ce: CancellationException) {
                        // [T-android-stop-retry-countdown] Stopped
                        // mid-countdown. Reset the counters the countdown
                        // owns; the row's "… retrying (n/3)…" error is
                        // taken down by cancelStream, which runs on Main
                        // while that row is still the last assistant row
                        // (clearing it from here could land on a queued
                        // drain's new row 200 ms later).
                        _autoRetryAttempt.value = 0
                        throw ce
                    } finally {
                        _autoRetryCountdown.value = 0
                    }
                    // Clear inline error so the retry attempt can start cleanly.
                    withContext(Dispatchers.Main) {
                        clearInlineError()
                    }
                    // Roll back partial blocks from the failed stream attempt so the retried
                    // stream's deltas don't double-append on top of stale content. Previous
                    // turns (everything before turnStartBlockIndex) are preserved.
                    if (allToolBlocks.size > turnStartBlockIndex) {
                        while (allToolBlocks.size > turnStartBlockIndex) {
                            allToolBlocks.removeAt(allToolBlocks.size - 1)
                        }
                        // [T-android-fallback-text-rewind] Keep this turn's
                        // already-streamed text on screen across the rollback.
                        // `accumulatedText` only folds in `turnTextSb` after the
                        // while loop completes successfully, so passing bare
                        // `accumulatedText` here would visibly rewind everything
                        // the user already read this turn. The next attempt
                        // streams into a fresh `turnTextSb` and re-publishes
                        // `accumulatedText + newTurnText`, so this transient
                        // value is overwritten cleanly (no duplication).
                        // [T-retry-badge-awaiting] Still awaiting the retried
                        // request: with text already on screen, the "… is
                        // thinking" row (and its "↻ n/3" badge) shows only
                        // while isAwaitingModelResponse is set. iOS 5538cc6b3
                        // sets it at the same point; the next chunk clears it.
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(
                                assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks,
                                isAwaitingModelResponse = true,
                            )
                        }
                    }
                    // T307: SB-based per-turn accumulators reset.
                    turnTextSb.setLength(0)
                    currentTextBlockSb = null
                    // [T-android-tool-splits-reply-fix] The tracked turn
                    // text block was just rolled back with the rest of
                    // this turn's partial blocks.
                    turnTextBlockIdx = -1
                    turnThinking.clear()
                    toolCalls.clear()
                    toolCallSignatures.clear()  // [T-android-gemini3-thoughtsig / #179]
                    // T94 fix 2 + T256: throttle bookkeeping is per-stream
                    // attempt; reset alongside the partial-block rollback so
                    // the next attempt's first delta fires through immediately
                    // rather than coalescing against stale baselines.
                    pendingChunkSb.setLength(0)
                    lastUiUpdateMs = 0L
                    lastFlushedLen = 0
                    lastFileToolInputMs = 0L
                    lastOtherToolInputMs = 0L
                    continue  // retry on same provider
                }
                // Retries exhausted or non-retryable — proceed to fallback / throw.
                _autoRetryAttempt.value = 0
                _autoRetryCountdown.value = 0
                // [T-android-timeout-while-running] Clear any transient
                // inline error from the prior retry attempts before we
                // either fall back (loop continues with a new provider)
                // or throw (terminal setInlineError below re-sets it
                // with the final non-retryable message). Without this,
                // a transient banner from the previous attempt could
                // linger as the new provider starts streaming — the
                // updateAssistantMessage(isStreaming=true) defense
                // catches it on the next delta, but clearing here
                // makes the intent explicit and avoids a one-frame
                // flash of the stale banner.
                withContext(Dispatchers.Main) { clearInlineError() }
                // [T-android-fallback-providererror] `isFallbackable` was
                // defined on LLMError but had ZERO call sites — the whole
                // classifier was dead code, so a ProviderError (the shape a
                // 400 / 404 / permanent-4xx arrives in) could never move to
                // the next model in the group. Wiring it in is what makes
                // mid-stream 400/401/429 failures fall back at all.
                //
                // InvalidApiKey is deliberately INCLUDED rather than split
                // out. The intuition "auth is the user's problem, switching
                // cannot help" is wrong for the fallback chain specifically:
                // every candidate is a DIFFERENT ProviderInstance with its
                // own credential (buildFallbackProviders skips any instance
                // failing `hasAnyCredential`), so a 401 on instance A says
                // nothing about instance B. A revoked Anthropic key should
                // move the turn to the OpenAI member, not kill it. When the
                // chain is exhausted the error still surfaces verbatim
                // through the terminal path below, so the user is never
                // silently left without the auth message.
                // [T-android-context-overflow-selfheal] (GH#352) A
                // context-length 400 is the one error a session cannot
                // recover from by itself: the part that overflowed is
                // already persisted, so every retry and every fallback
                // model rebuilds the identical oversized request. The
                // reporter's sessions were permanently unusable — only a
                // new chat worked.
                //
                // Compaction does not help either: it summarises text, and
                // what overflowed here is one part that dwarfs the rest.
                // So offload the largest offending part to disk and retry —
                // the content is preserved and addressable by path, the
                // history keeps its shape, and the turn can proceed.
                //
                // Gated on the provider having ACTUALLY said "too long", so
                // no other 400 can trigger a history mutation.
                val overflowErr = actual as? com.openminis.app.data.model.LLMError.ProviderError
                if (!hasAttemptedOverflowSelfHeal &&
                    ContextOverflowGuard.isContextOverflow(
                        overflowErr?.httpStatus,
                        overflowErr?.detail,
                    )
                ) {
                    hasAttemptedOverflowSelfHeal = true
                    // [T-ctx-measure-outbound] Ground truth that we under-read
                    // this request: raise the ratio whether or not the
                    // offload below heals it, so the next judgement (this
                    // retry's successor, Resume, or the next send) sees the
                    // real size and compacts.
                    noteContextOverflow(overflowErr?.detail ?: "")
                    val healed = offloadLargestPartForOverflow()
                    if (healed) {
                        AppLogger.warning(
                            ChatViewModel.TAG,
                            "[OverflowSelfHeal] GH#352 context-length 400 — offloaded the " +
                                "largest history part and retrying. detail=" +
                                (overflowErr?.detail?.take(200) ?: ""),
                        )
                        // [T-silence-auto-notices] No chat notice: the
                        // conversation healed itself and continues; the
                        // warning above is the record.
                        turnTextSb.setLength(0)
                        currentTextBlockSb = null
                        turnTextBlockIdx = -1
                        turnThinking.clear()
                        toolCalls.clear()
                        toolCallSignatures.clear()
                        continue
                    }
                    AppLogger.warning(
                        ChatViewModel.TAG,
                        "[OverflowSelfHeal] GH#352 context-length 400 but nothing was " +
                            "offloadable — surfacing the original error.",
                    )
                    // Fall through: the user still gets the real reason.
                }
                val isFallbackableError =
                    (actual as? com.openminis.app.data.model.LLMError)?.isFallbackable == true
                // [T-ctx-overflow-no-cross-fallback] A context-length rejection
                // on a session pinned to ONE model is not a reason to answer
                // from a different one. directEntryFallbackCandidates would
                // route it to the user's default group — another vendor with
                // another window and quota — silently (seen on device: a
                // model the user never picked served the turn). The request
                // is recoverable where it is: noteContextOverflow above
                // raised the ratio, so Resume / the next send measures the
                // real size and compacts. Matches iOS, which never leaves a
                // pinned model. Group sessions still fall back inside their
                // group, as on iOS; other errors are unaffected.
                val isDirectEntryOverflow = _selectedGroupId.value == null &&
                    ContextOverflowGuard.isContextOverflow(overflowErr?.httpStatus, overflowErr?.detail)
                val shouldFallback = !isDirectEntryOverflow && (isRateLimit || is5xx || isFallbackableError ||
                    loopFallbackStrategy == com.openminis.app.data.model.FallbackStrategy.always)
                // [T-android-fallback-chain-refill] Rebuild from the live
                // group, excluding everything already tried in this streak,
                // instead of popping a queue that can only shrink. The
                // pre-built `remainingFallbacks` stays the first source so
                // the very first fallback of a run is unchanged (and so a
                // direct-model session, where buildFallbackProviders returns
                // empty, keeps behaving exactly as before); once it is
                // drained we re-derive rather than give up.
                val nextCandidate = if (!shouldFallback) {
                    null
                } else {
                    _activeEntryId.value?.let { triedEntryIds.add(it) }
                    remainingFallbacks.removeFirstOrNull()
                        ?.also { triedEntryIds.add(it.entryId) }
                        ?: buildFallbackProviders(currentProvider)
                            .firstOrNull { it.entryId !in triedEntryIds }
                            ?.also {
                                triedEntryIds.add(it.entryId)
                                Log.i(
                                    ChatViewModel.TAG,
                                    "🔁 fallback chain refilled — retrying ${it.provider.model.displayName} " +
                                        "(tried=${triedEntryIds.size} this streak)",
                                )
                            }
                }
                val next = nextCandidate?.provider
                // [B13-diag] Logging only. A stream with no content and no
                // stop reason arrives here as this TransientError (provider
                // failOnSilentEmptyCompletion), after the same-model ladder.
                if (actual is com.openminis.app.data.model.LLMError.TransientError &&
                    actual.message?.startsWith("Server returned an empty response") == true
                ) {
                    AppLogger.warning(
                        ChatViewModel.TAG_STREAM,
                        "[B13-diag] silent empty stream after ${retryAttempt} same-model retries strategy=$loopFallbackStrategy " +
                            "model=${currentProvider.model.displayName} shouldFallback=$shouldFallback " +
                            "next=${next?.model?.displayName ?: "none"} queued=${remainingFallbacks.size} tried=${triedEntryIds.size}",
                    )
                }
                if (next != null && nextCandidate != null) {
                    val reason = when {
                        isRateLimit -> "Rate limited"
                        actual is com.openminis.app.data.model.LLMError.ProviderError -> actual.detail
                        else -> actual.message ?: "Error"
                    }
                    // [T-android-model-indicator-flash-on-endpoint-retry]
                    // Same-model recovery is a TRANSPARENT retry, not a real
                    // model switch. A model group can hold several entries
                    // for the SAME modelId behind different provider
                    // instances/endpoints (e.g. deepseek-v4-flash via a dead
                    // hub.oaifree.com key + via api.deepseek.com). When the
                    // first 401s, group-fallback moves to the next instance —
                    // same modelId, different endpoint — which should recover
                    // silently. Only flash the model capsule when the
                    // resolved modelId ACTUALLY changes; an endpoint/instance-
                    // only change must not surface to the UI.
                    val isRealModelChange = next.model.id != currentProvider.model.id
                    fallbackReasons.add("⚠️ ${currentProvider.model.displayName}: $reason")
                    Log.i(ChatViewModel.TAG, "🔀 $reason on ${currentProvider.model.displayName}, switching to ${next.model.displayName} (realModelChange=$isRealModelChange)")
                    currentProvider = next
                    currentIdentity = providerIdentity(nextCandidate.entryId)
                    // [T-fallback-5xx-status] Fresh same-model budget for the
                    // member we just switched to. The counter is per-turn, so
                    // without this reset every member after the first got
                    // zero retries: A spends 3, falls back to B, B's first
                    // 5xx is immediately another fallback. A transient blip
                    // on B that one 1s retry would have survived burned B
                    // instead. iOS gives each entry its own ladder.
                    retryAttempt = 0
                    // [T-fallback-respects-user-switch] The fallback is this
                    // turn's business; the session binding is the user's. If
                    // selectEntry swapped the class-level provider while this
                    // turn ran, keep the user's pick: only the turn-local
                    // provider moves to `next`, and the class-level write, the
                    // top-bar/entry updates and persistBinding are all skipped.
                    if (adoptLoopFallbackBinding(nextCandidate, classProviderAtSend, isRealModelChange)) {
                        classProviderAtSend = next
                    }
                    val infoText = fallbackReasons.joinToString("\n") + "\n🔄 Switched to ${currentProvider.model.displayName}"
                    allToolBlocks.removeAll { it.kind == "info" }
                    allToolBlocks.add(0, AssistantBlock(
                        id = "fallback_info_$turn",
                        kind = "info",
                        content = infoText,
                        toolTitle = "Switched model",
                        toolStatus = ToolBlockStatus.SUCCESS,
                    ))
                    // [T-android-fallback-text-rewind] Same as the retry-
                    // rollback path above: preserve this turn's streamed text
                    // (`turnTextSb`) on screen while we switch providers.
                    // `accumulatedText` hasn't folded it in yet, so bare
                    // `accumulatedText` would rewind the visible reply. The new
                    // provider streams into a fresh `turnTextSb` (reset just
                    // below) and re-publishes `accumulatedText + newTurnText`.
                    withContext(Dispatchers.Main) {
                        updateAssistantMessage(assistantId, accumulatedText + turnTextSb.toString(), true, allToolBlocks)
                    }
                    // Reset turn state for retry with new provider
                    turnTextSb.setLength(0)
                    currentTextBlockSb = null
                    // [T-android-tool-splits-reply-fix] Fresh stream from a
                    // different provider — and the add(0, info) above
                    // shifted every block index anyway.
                    turnTextBlockIdx = -1
                    turnThinking.clear()
                    toolCalls.clear()
                    toolCallSignatures.clear()  // [T-android-gemini3-thoughtsig / #179]
                    // loop continues — will retry collect with currentProvider
                } else {
                    // All fallbacks exhausted. Surface the trail of tried
                    // models AND the group members that were silently
                    // skipped (disabled / not logged in / hidden) so the
                    // user can see why fallback never reached them —
                    // mirrors iOS streamWithGroupFallback exhausted path.
                    // [T-compact-last-resort-removed] A forced-compaction
                    // lap used to run here before the trail was surfaced.
                    // Removed by product decision: "every candidate failed"
                    // is equally true when the link drops, and compacting
                    // on it threw away the user's history for a failure it
                    // could not fix. Exhaustion now surfaces the errors.
                    if (shouldFallback) {
                        val skipped = unavailableGroupMembers()
                        if (fallbackReasons.isNotEmpty() || skipped.isNotEmpty()) {
                            val trail = (fallbackReasons + skipped).joinToString("\n")
                            val finalDesc = actual.message ?: actual.toString()
                            throw com.openminis.app.data.model.LLMError.ProviderError("$trail\n$finalDesc")
                        }
                    }
                    throw actual  // re-throw unwrapped, all fallbacks exhausted
                }
            }
        }  // end while (!collectDone)

        // T307: materialise the per-turn StringBuilder ONCE at the
        // turn boundary. After this point everything is plain String
        // semantics — `turnText` participates in cross-turn accumulation
        // and gets persisted into agentHistory below.
        val turnText = turnTextSb.toString()
        // Accumulate text across turns
        accumulatedText += turnText

        // [FIX-261018-12] A refused response can carry tool calls the model
        // emitted before the classifier stopped it (field log, iOS
        // 2026-10-18: shell + browser calls, then stop_reason=refusal). They
        // are not run — the run is over — and their blocks leave the bubble;
        // the turn then takes the no-tool path, whose refusal branch says
        // so. Running them ended the run with no error at all.
        if (com.openminis.app.provider.StopReasons.isRefusal(turnFinishReason) && toolCalls.isNotEmpty()) {
            val refusedIds = toolCalls.map { it.first }.toSet()
            AppLogger.warning(
                ChatViewModel.TAG_STREAM,
                "Refused response carried ${toolCalls.size} tool call(s) " +
                    "[${toolCalls.joinToString(",") { it.second }}] — dropped, not executed",
            )
            allToolBlocks.removeAll { it.kind == "tool_use" && it.id in refusedIds }
            toolCalls.clear()
            withContext(Dispatchers.Main) {
                updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
            }
        }

        // Build assistant contentParts for history
        val assistantParts = mutableListOf<AgentContentPart>()
        if (turnText.isNotEmpty()) {
            assistantParts.add(AgentContentPart.Text(turnText))
        }
        for ((id, name, args) in toolCalls) {
            // [T-android-gemini3-thoughtsig / #179] Attach the captured Gemini
            // 3.x signature so it round-trips through persistence and replay.
            assistantParts.add(AgentContentPart.ToolUse(id, name, args, thoughtSignature = toolCallSignatures[id]))
        }

        // Map toolUseId -> input JSON string for persistence (accumulated across turns)
        toolCalls.forEach { (id, _, args) -> allToolInputs[id] = args.toString() }
        val toolInputMap = allToolInputs
        // Prefer the opaque blob from LLMStreamChunk.ReasoningContent when the
        // provider emitted one — that path preserves empty strings (DeepSeek V4
        // `reasoning_content: ""` on non-thinking turns). Fall back to the
        // ThinkingDelta concatenation only when no blob arrived; in that case
        // an empty buffer becomes null (no field to round-trip).
        val turnReasoningContent: String? = turnReasoningBlob
            ?: turnThinking.toString().takeIf { it.isNotEmpty() }

        agentHistory.add(LLMMessage(
            role = LLMMessage.Role.ASSISTANT,
            content = turnText,
            contentParts = assistantParts,
            reasoningContent = turnReasoningContent,
        ))

        // [T-b13-empty-fallback] A turn with content ends the empty streak.
        if (toolCalls.isNotEmpty() || EmptyTurnRecovery.turnHasText(turnText, allToolBlocks, turnStartBlockIndex)) {
            emptyStreakEntryIds.clear()
        }

        // T321: empty-turn diagnostic — fires when GPT-5.5 (or any other
        // provider) returns a turn with no visible text AND no tool calls.
        // Log only; UI behavior unchanged. Pair with OpenAIProvider SSE
        // logs to triage server-empty vs parser-drop vs swallowed-exception.
        if (turnText.isEmpty() && toolCalls.isEmpty()) {
            AppLogger.warning(
                ChatViewModel.TAG_STREAM,
                "empty turn detected: turn=$turn finishReason=$turnFinishReason " +
                    "reasoningLen=${turnThinking.length} reasoningBlobLen=${turnReasoningBlob?.length ?: -1} " +
                    "model=${provider.model.id} provider=${provider.name}"
            )
        }

        // If no tool calls, we're done
        if (toolCalls.isEmpty()) {
            AppLogger.info(ChatViewModel.TAG_STREAM, "runAgentLoop turn=$turn no tool calls → break (finishReason=$turnFinishReason)")
            // [T-android-dsml-leak] DeepSeek wrote its tool call while still
            // thinking: the markup and the argument body landed in
            // reasoning_content, tool_calls is empty and the turn "stopped".
            // That is a malformed tool call, not an answer and not an empty
            // turn — resend the same request (up to DsmlLeak.MAX_RETRIES).
            // The leaked turn is removed from agentHistory and its thinking
            // blocks from the bubble first, so the markup is never replayed
            // to the model or persisted.
            val dsmlReasoning = turnReasoningContent ?: turnThinking.toString()
            val dsmlMarker = DsmlLeak.marker(dsmlReasoning)
            if (dsmlMarker != null && DsmlLeak.isLeak(
                    turnHasText = EmptyTurnRecovery.turnHasText(turnText, allToolBlocks, turnStartBlockIndex),
                    hasToolCalls = false,
                    finishReason = turnFinishReason,
                    reasoning = dsmlReasoning,
                )
            ) {
                agentHistory.removeAt(agentHistory.size - 1)
                while (allToolBlocks.size > turnStartBlockIndex) allToolBlocks.removeAt(allToolBlocks.size - 1)
                val completionTokens = lastUsage?.outputTokens
                val reasoningTokens = lastUsage?.reasoningTokens
                val gap = if (completionTokens != null && reasoningTokens != null) completionTokens - reasoningTokens else null
                when (val step = DsmlLeak.next(dsmlLeakRetries)) {
                    is DsmlLeak.Step.Retry -> {
                        dsmlLeakRetries = step.attempt
                        AppLogger.warning(
                            ChatViewModel.TAG_STREAM,
                            "[dsml-leak] turn=$turn retry=${step.attempt}/${DsmlLeak.MAX_RETRIES} marker=$dsmlMarker " +
                                "completion=$completionTokens reasoning=$reasoningTokens gap=$gap " +
                                "reasoningLen=${dsmlReasoning.length} finishReason=$turnFinishReason " +
                                "model=${provider.model.id} — resending the same request",
                        )
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                        }
                        continue
                    }
                    DsmlLeak.Step.GiveUp -> {
                        AppLogger.warning(
                            ChatViewModel.TAG_STREAM,
                            "[dsml-leak] turn=$turn retries exhausted (${DsmlLeak.MAX_RETRIES}) marker=$dsmlMarker " +
                                "completion=$completionTokens reasoning=$reasoningTokens gap=$gap " +
                                "model=${provider.model.id} — stopping with a notice, Resume offered",
                        )
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText, false, allToolBlocks)
                        }
                        val leakParts = buildTurnParts(allToolBlocks, turnStartBlockIndex, toolInputMap)
                        val leakMeta = allToolBlocks.filter { it.kind == "tool_use" }.associateBy { it.id }
                        persistAssistantTurn(leakParts, lastUsage, null, leakMeta, uiAssistantId = assistantId, streamMs = turnStreamMs)
                        withContext(Dispatchers.Main) {
                            setInlineError(context.getString(R.string.chat_error_dsml_tool_call_leak))
                        }
                        markLiveInterruption()
                        _canResume.value = true
                        // Deliberate stop, not the runaway ceiling.
                        stopDiagExit = "dsml-retry-exhausted"
                        loopExitedNormally = true
                        break
                    }
                }
            }
            withContext(Dispatchers.Main) {
                updateAssistantMessage(assistantId, accumulatedText, false, allToolBlocks)
            }
            val turnParts = buildTurnParts(allToolBlocks, turnStartBlockIndex, toolInputMap)
            val blockMeta = allToolBlocks.filter { it.kind == "tool_use" }.associateBy { it.id }
            persistAssistantTurn(turnParts, lastUsage, turnReasoningContent, blockMeta, uiAssistantId = assistantId, streamMs = turnStreamMs)
            // [T-error-persist-android] Empty-response hint: the model ended a
            // turn (finish=stop/end_turn) with no visible text anywhere in the
            // reply and no tool blocks — the user just sees a blank bubble.
            // Surface a hint instead. When the context is near full, point at
            // compaction; otherwise suggest retry/switch. setInlineError
            // attaches + persists onto the (empty) assistant row so the hint
            // survives a reload too.
            // [T-subagent-termination] A sub agent whose turn ended with
            // neither tool calls nor text has handed the parent nothing: an
            // empty endTurn, a stream that closed without a stop reason, a
            // max_tokens cut inside reasoning. Field case 2026-10-04 (iOS):
            // child transcripts that stop right after a tool result. It
            // gets ONE closing request with the tools withdrawn (sent below,
            // after the empty-turn retry has had its go). THIS turn's text
            // decides — narration written next to an earlier tool call is
            // not an answer. The empty-turn gate below uses the same value.
            val turnHasText = EmptyTurnRecovery.turnHasText(turnText, allToolBlocks, turnStartBlockIndex)
            val closingRequestDue = com.openminis.app.agent.jobs.HelperRunner.shouldSendClosingRequest(
                isHelper = helperConfig != null,
                alreadySent = helperClosingNudgeSent,
                turnHasText = turnHasText,
                turn = turn,
                turnCap = turnCap,
            ) && !com.openminis.app.provider.StopReasons.isRefusal(turnFinishReason)

            // [T-android-silent-stream-drop] A turn's stopReason comes ONLY
            // from the SSE terminal event, which always carries a concrete
            // reason. A null therefore means the stream closed WITHOUT one —
            // the connection dropped mid-flight (a mid-flight throw would
            // have gone down the fallback/retry path instead, not here).
            //
            // Previously null was folded into `finishedCleanly`, so a
            // PARTIAL reply — bytes arrived, then the socket died — was
            // persisted silently as if complete. The reply just stopped with
            // no error and no way to retry: the "stream cut" reports. Mirrors iOS
            // d6604021.
            // Only the PARTIAL case is handled here. An EMPTY turn with a null
            // stopReason keeps falling through to the empty-turn handling
            // below (system-reminder retry, then the empty-response hint),
            // which already covers it well — re-routing it here would lose
            // that recovery.
            // [T-android-empty-turn-this-turn] "Partial" means THIS turn wrote
            // something before the socket died. Text from an earlier turn of
            // the same bubble does not make an empty turn partial.
            if (turnFinishReason == null && turnHasText && !closingRequestDue) {
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "stream closed without a finish reason after ${accumulatedText.length} chars — " +
                        "surfacing as an interrupted reply (turn=$turn)",
                )
                withContext(Dispatchers.Main) {
                    setInlineError(
                        context.getString(R.string.chat_error_stream_dropped_partial),
                    )
                }
                // [T-android-group-pause-badge-restamp] A LIVE interruption just
                // happened: this is a real entry into the paused state, so the
                // badge's 24h freshness stamp must be refreshed. Cancel any
                // unconsumed re-detection mark left by a prior load so it cannot
                // suppress the re-stamp here.
                markLiveInterruption()
                _canResume.value = true
                // Deliberate stop, not the runaway ceiling — keep the
                // post-loop tail from adding a fake turn-limit error.
                stopDiagExit = "stream-dropped-partial"
                loopExitedNormally = true
                break
            }

            // [T-android-model-refusal] The model DECLINED the request
            // (Anthropic stop_reason=refusal: HTTP 200, input billed, empty
            // content; OpenAI content_filter). Port of iOS 54c8ea2a4. This
            // used to end the run with nothing on screen — "refusal" is not
            // an empty-turn reason, so no hint was set either — and Resume
            // or Retry got declined again, reading as a dead stream (field
            // report: an agent task on claude-sonnet-5-5). A refusal is
            // deterministic, so it gets no empty-turn nudge and no retry:
            // say so on the reply and let the user rephrase or switch model.
            if (com.openminis.app.provider.StopReasons.isRefusal(turnFinishReason)) {
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "Agent loop ended with stop_reason=$turnFinishReason — model declined the request " +
                        "(turn=$turn model=${provider.model.id} provider=${provider.name} textLen=${accumulatedText.length})",
                )
                // [FIX-261018-12] Name the provider's category and append its
                // explanation; no Resume — resuming re-sends the same context
                // and is declined again (field log: the "continue" after a
                // refusal was refused too).
                val refusalText = com.openminis.app.provider.StopReasons.refusalErrorText(
                    categoryMessage = turnRefusalCategory?.let {
                        context.getString(R.string.chat_error_model_refused_category, it)
                    },
                    genericMessage = context.getString(R.string.chat_error_model_refused),
                    explanation = turnRefusalExplanation,
                )
                withContext(Dispatchers.Main) {
                    setInlineError(refusalText)
                }
                _canResume.value = false
                // Deliberate stop, not the runaway ceiling — keep the
                // post-loop tail from adding a fake turn-limit error.
                stopDiagExit = "refusal"
                loopExitedNormally = true
                break
            }

            // [T-android-max-tokens-notice] The reply hit the output-token
            // limit and asked for no tool. Port of iOS AgentLoop (the
            // `stopReason == .maxTokens` branch of the no-tool exit). This
            // used to end the run with nothing on screen: EmptyTurnRecovery
            // does not count `length` as empty, so neither the nudge nor the
            // empty-response hint fired. Field case: a thinking model spent
            // its whole 16K budget on reasoning — no text, no reply, just a
            // stop. Same notice when part of a reply was written. A sub agent
            // that is owed its closing request keeps that path instead (both
            // platforms send it for "a max_tokens cut inside reasoning").
            if (com.openminis.app.provider.StopReasons.isMaxTokens(turnFinishReason) && !closingRequestDue) {
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "Agent loop ended at max_tokens with no tool calls " +
                        "(stop_reason=$turnFinishReason turn=$turn textLen=${accumulatedText.length} " +
                        "reasoningLen=${turnThinking.length} model=${provider.model.id})",
                )
                withContext(Dispatchers.Main) {
                    setInlineError(context.getString(R.string.chat_error_max_tokens_truncated))
                }
                // A live entry into the resumable state, as for a dropped stream.
                markLiveInterruption()
                _canResume.value = true
                // Deliberate stop, not the runaway ceiling — keep the
                // post-loop tail from adding a fake turn-limit error.
                stopDiagExit = "max-tokens"
                loopExitedNormally = true
                break
            }

            // A null stopReason reaching here means an EMPTY turn, which the
            // empty-turn path below is designed to recover; treat it as
            // "clean" for that purpose exactly as before.
            // [T-android-empty-turn-stopreason] Gate the empty-turn path on
            // BOTH "nothing visible" and a terminal stop reason. `length`
            // (truncated) never enters here; `tool_calls` / `tool_use` with
            // no call DOES ([T-android-tooluse-stop-no-calls]) — see
            // EmptyTurnRecovery.shouldClassifyAsEmptyTurn for the
            // reasoning-only / interleaved-thinking rationale (iOS parity).
            // [T-android-empty-turn-this-turn] THIS turn's text decides, not
            // the bubble's: see EmptyTurnRecovery.turnHasText.
            // [T-user-ask-deferred] A deferred card was shown and the model was
            // told to end its turn: the card is this turn's answer, so a silent
            // end is not an empty turn (no reminder round, no member switch, no
            // hint). iOS exempts only the final error (2164bc535); the reminder
            // would tell the model to continue against "End your turn now".
            val deferredAskShown = userAskDeferredThisRun && userAskAskedThisRun
            val isEmptyTurn = EmptyTurnRecovery.shouldClassifyAsEmptyTurn(
                hasText = turnHasText || deferredAskShown,
                hasToolCall = false, // this block is inside `if (toolCalls.isEmpty())`
                stopReason = turnFinishReason,
            )
            if (isEmptyTurn) {
                // [B13-diag] Logging only. Records what the fallback machinery
                // looked like when an empty turn arrived. Where the turn goes
                // next (same model, next member, hint) is decided below by
                // EmptyTurnFallback.route ([T-b13-empty-fallback]).
                // `currentProvider` is the member that actually answered; the
                // "empty turn detected" line above logs the loop's STARTING
                // provider, which differs after a fallback or a model switch.
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "[B13-diag] empty turn turn=$turn strategy=$loopFallbackStrategy " +
                        "group=${_selectedGroupId.value?.take(8) ?: "none"} entry=${_activeEntryId.value?.take(8) ?: "?"} " +
                        "model=${currentProvider.model.displayName} startModel=${provider.model.displayName} " +
                        "reminderSpent=$didInjectEmptyToolReminder queued=${remainingFallbacks.size} tried=${triedEntryIds.size} " +
                        "helper=${helperConfig != null} closingDue=$closingRequestDue finish=$turnFinishReason",
                )
                // [T-android-empty-after-toolresult-reminder] Special case: the
                // server returned an empty turn right after a tool result. The
                // model owes a follow-up (next tool call or a final answer) but
                // stalled — the user sees a blank bubble with no explanation.
                // Inject a one-shot <system-reminder> into that tool result and
                // retry ONE round. The guard fires at most once per run, so it
                // can never loop; the SECOND empty falls through to the error
                // hint below. Mirrors iOS AIChatViewModel.swift empty-after-
                // tool-result path.
                //
                // The empty assistant turn was just appended (above) — drop it
                // so the tool result is the last message and the model gets a
                // clean "continue from here" prompt on the retry.
                // [T-android-empty-turn-reminder-any-tail] Recover from ANY
                // empty turn, not only one that follows a tool_result. See
                // EmptyTurnRecovery for the rationale and the measured
                // callback-tail failure rate. The loop owns the once-per-run
                // guard and the mutation; the object owns the decision.
                val plan = EmptyTurnRecovery.plan(agentHistory, didInjectEmptyToolReminder)
                // Inject the one-shot reminder per [plan]; false when there
                // is none to inject (GiveUp).
                fun injectEmptyTurnReminder(): Boolean = when (plan) {
                    is EmptyTurnRecovery.Plan.NudgeExistingPart -> {
                        didInjectEmptyToolReminder = true
                        AppLogger.warning(ChatViewModel.TAG_STREAM, "empty turn — nudging tail part (isToolResult=${plan.isToolResult}) and retrying one round (turn=$turn)")
                        // Drop the empty assistant turn we just appended.
                        agentHistory.removeAt(agentHistory.size - 1)
                        val tail = agentHistory[plan.tailIndex]
                        val newParts = tail.contentParts.toMutableList()
                        newParts[plan.partIndex] = when (val part = newParts[plan.partIndex]) {
                            is AgentContentPart.ToolResult -> part.copy(content = part.content + EmptyTurnRecovery.REMINDER)
                            is AgentContentPart.Text -> AgentContentPart.Text(part.text + EmptyTurnRecovery.REMINDER)
                            else -> part
                        }
                        agentHistory[plan.tailIndex] = tail.copy(contentParts = newParts)
                        true
                    }
                    is EmptyTurnRecovery.Plan.AppendStandalone -> {
                        didInjectEmptyToolReminder = true
                        AppLogger.warning(ChatViewModel.TAG_STREAM, "empty turn (user tail, no appendable part) — appending standalone <system-reminder> and retrying (turn=$turn)")
                        agentHistory.removeAt(agentHistory.size - 1)
                        agentHistory.add(
                            LLMMessage(
                                role = LLMMessage.Role.USER,
                                content = EmptyTurnRecovery.REMINDER,
                                contentParts = listOf(AgentContentPart.Text(EmptyTurnRecovery.REMINDER)),
                            ),
                        )
                        true
                    }
                    is EmptyTurnRecovery.Plan.GiveUp -> false
                }
                // [T-b13-empty-fallback] In a model group an empty turn moves
                // to the next member (iOS B13): at once under Always, after
                // the same-model reminder round under the default strategy.
                // A member that came back empty in this streak, or failed
                // with an error, is never picked again, so the walk ends.
                val reminderAlreadySent = didInjectEmptyToolReminder
                _activeEntryId.value?.let { emptyStreakEntryIds.add(it) }
                val inGroup = _selectedGroupId.value != null
                var emptyRoute = EmptyTurnFallback.route(
                    loopFallbackStrategy, inGroup, plan !is EmptyTurnRecovery.Plan.GiveUp, hasNextMember = true,
                )
                val emptyNext = if (EmptyTurnFallback.movesMember(emptyRoute)) {
                    buildFallbackProviders(currentProvider).firstOrNull {
                        it.entryId !in emptyStreakEntryIds && it.entryId !in triedEntryIds
                    }
                } else null
                if (emptyNext == null && EmptyTurnFallback.movesMember(emptyRoute)) {
                    emptyRoute = EmptyTurnFallback.route(
                        loopFallbackStrategy, inGroup, plan !is EmptyTurnRecovery.Plan.GiveUp, hasNextMember = false,
                    )
                }
                if (emptyRoute == EmptyTurnFallback.Route.SAME_MODEL_REMINDER && injectEmptyTurnReminder()) continue
                if (emptyNext != null && EmptyTurnFallback.movesMember(emptyRoute)) {
                    if (emptyRoute == EmptyTurnFallback.Route.NEXT_MEMBER_WITH_REMINDER) {
                        injectEmptyTurnReminder()
                    } else {
                        // The same request: drop the empty assistant turn so
                        // the next member answers from the same tail.
                        agentHistory.removeAt(agentHistory.size - 1)
                    }
                    val next = emptyNext.provider
                    val reasoningOnly = !turnReasoningContent.isNullOrEmpty() || turnThinking.isNotEmpty()
                    val reason = EmptyTurnFallback.trailReason(reasoningOnly, afterReminder = reminderAlreadySent)
                    val isRealModelChange = next.model.id != currentProvider.model.id
                    fallbackReasons.add("⚠️ ${currentProvider.model.displayName}: $reason")
                    AppLogger.warning(
                        ChatViewModel.TAG_STREAM,
                        "🔀 empty turn on ${currentProvider.model.displayName}, switching to ${next.model.displayName} " +
                            "(route=$emptyRoute strategy=$loopFallbackStrategy reasoningOnly=$reasoningOnly " +
                            "spent=${emptyStreakEntryIds.size} turn=$turn)",
                    )
                    currentProvider = next
                    currentIdentity = providerIdentity(emptyNext.entryId)
                    loopSystemPrompt = systemPromptFor(next, loopSystemPrompt)
                    triedEntryIds.add(emptyNext.entryId)
                    remainingFallbacks.removeAll { it.entryId == emptyNext.entryId || it.entryId in emptyStreakEntryIds }
                    if (adoptLoopFallbackBinding(emptyNext, classProviderAtSend, isRealModelChange)) {
                        classProviderAtSend = next
                    }
                    val infoText = fallbackReasons.joinToString("\n") + "\n🔄 Switched to ${next.model.displayName}"
                    allToolBlocks.removeAll { it.kind == "info" }
                    allToolBlocks.add(0, AssistantBlock(
                        id = "fallback_info_$turn",
                        kind = "info",
                        content = infoText,
                        toolTitle = "Switched model",
                        toolStatus = ToolBlockStatus.SUCCESS,
                    ))
                    withContext(Dispatchers.Main) {
                        updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                    }
                    continue
                }
                // No reminder left and nowhere to go — fall through to the
                // error hint below.
                // [B13-diag] Logging only.
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "[B13-diag] empty turn give-up turn=$turn strategy=$loopFallbackStrategy " +
                        "model=${currentProvider.model.displayName} reminderSpent=$didInjectEmptyToolReminder " +
                        "queued=${remainingFallbacks.size} spent=${emptyStreakEntryIds.size} closingDue=$closingRequestDue " +
                        "inGroup=$inGroup — no member left",
                )
                val window = effectiveContextWindowTokens()
                val usedCtx = lastUsage?.latestContextTokens ?: 0
                val contextNearFull = window != null && window > 0 && usedCtx > 0 &&
                    usedCtx.toDouble() / window.toDouble() > 0.70
                // [T-subagent-termination] A sub agent still owed its closing
                // request skips the hint: the request below gets one more
                // turn, and the hint would stay on a bubble that then answers.
                if (!closingRequestDue) {
                    val hint = when {
                        // Reminder already fired and the retry was ALSO empty — this
                        // is a genuine stall, not a transient blank. Point the user
                        // at retry/switch explicitly.
                        didInjectEmptyToolReminder ->
                            context.getString(R.string.error_empty_response_after_tool)
                        contextNearFull ->
                            context.getString(R.string.error_empty_response_context_large)
                        else ->
                            context.getString(R.string.error_empty_response_generic)
                    }
                    withContext(Dispatchers.Main) { setInlineError(hint) }
                    // [T-android-empty-turn-this-turn] The reminder retry was
                    // spent (or not possible) and the model still said
                    // nothing: the task is unfinished, so offer Resume.
                    markLiveInterruption()
                    _canResume.value = true
                }
            }
            // [T-subagent-termination] The one-shot closing request (see
            // closingRequestDue above). Tools are withdrawn through the same
            // flag as the budget wrap-up, so the only possible answer is the
            // report. The empty assistant turn is dropped from the history
            // (an empty assistant message is invalid on several providers)
            // and the hidden nudge is persisted, so the child transcript
            // shows the attempt instead of stopping at a tool result.
            if (closingRequestDue) {
                helperClosingNudgeSent = true
                helperClosingAttempted = true
                helperWrapUpInjected = true
                val tail = agentHistory.lastOrNull()
                if (tail != null && tail.role == LLMMessage.Role.ASSISTANT && tail.content.isBlank() &&
                    tail.contentParts.none { it is AgentContentPart.ToolUse || (it is AgentContentPart.Text && it.text.isNotBlank()) }
                ) {
                    agentHistory.removeAt(agentHistory.size - 1)
                }
                val nudge = com.openminis.app.agent.jobs.HelperRunner.CLOSING_NUDGE_TEXT
                agentHistory.add(
                    LLMMessage(
                        role = LLMMessage.Role.USER,
                        content = nudge,
                        contentParts = listOf(AgentContentPart.Text(nudge)),
                    ),
                )
                val nudgeSid = activeSessionId
                viewModelScope.launch(Dispatchers.IO) {
                    chatRepository.appendMessage(nudgeSid, "user", """[{"type":"text","value":${escapeJson(nudge)}}]""")
                }
                withContext(Dispatchers.Main) {
                    updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                }
                _canResume.value = false
                AppLogger.warning(
                    ChatViewModel.TAG_STREAM,
                    "[subagent_term] empty turn end (stopReason=$turnFinishReason) — sent the one-shot closing request, tools withdrawn, turn=${turn + 1}/$turnCap",
                )
                continue
            }
            // [T-android-scheduled-resume-nudge] A scheduled fire was inserted
            // at a tool gap of this loop, the model has answered it and
            // stopped cleanly — possibly without resuming the task the fire
            // interrupted. Send ONE hidden <system-reminder> user turn and
            // keep going in the same bubble; the model stops for real if the
            // task was in fact complete. Once per insertion. Not when a user
            // prompt is waiting: the drain after the loop hands the turn to
            // the user's own message, which decides instead (iOS clears the
            // flag when user prompts are injected at turn end).
            val cleanStop = turnFinishReason == "stop" || turnFinishReason == "end_turn"
            val userPromptWaiting = _promptQueue.value.any { it.origin == QueuedPromptOrigin.USER }
            if (scheduledResumeNudgeOwed && !isEmptyTurn && cleanStop && !userPromptWaiting) {
                scheduledResumeNudgeOwed = false
                val nudge = ChatMessage.SCHEDULED_RESUME_NUDGE_TEXT
                agentHistory.add(
                    LLMMessage(
                        role = LLMMessage.Role.USER,
                        content = nudge,
                        contentParts = listOf(AgentContentPart.Text(nudge)),
                    ),
                )
                // Persisted like resume()'s stop-continue reminder, so a
                // reload keeps user/assistant alternation; rows starting
                // with <system-reminder> never get a bubble.
                val nudgeSid = activeSessionId
                viewModelScope.launch(Dispatchers.IO) {
                    chatRepository.appendMessage(nudgeSid, "user", """[{"type":"text","value":${escapeJson(nudge)}}]""")
                }
                withContext(Dispatchers.Main) {
                    updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                }
                AppLogger.info(
                    ChatViewModel.TAG_STREAM,
                    "⏰[ScheduledPreempt] model stopped after an inserted scheduled fire — sent the one-shot resume nudge (turn=$turn)",
                )
                continue
            }
            // [T-subagent-steer-continues-loop] Port of iOS 671a12ce2. A
            // course correction that arrived while this turn was converging
            // keeps the loop alive for one more turn.
            //
            // Steers are read at the TOP of an iteration, so one is only
            // delivered if another iteration happens. A child writing its
            // final answer is streaming, so enqueueSteer does not nudge it,
            // and a turn with no tool calls ends right here — the
            // correction stayed queued until the job finished and
            // drainMissedSteers reported it as missed: the parent was told
            // the sub agent never saw it, and the instruction had no effect.
            //
            // HelperRunner.shouldContinueForSteer holds the conditions
            // (not on the last round, not after an empty turn).
            if (com.openminis.app.agent.jobs.HelperRunner.shouldContinueForSteer(
                    isHelper = helperConfig != null,
                    isEmptyTurn = isEmptyTurn,
                    turn = turn,
                    turnCap = turnCap,
                    pendingSteers = pendingSteerMessages.size,
                )
            ) {
                AppLogger.info(ChatViewModel.TAG, "[subagent_task] steer arrived at loop end — continuing for another turn (turn=${turn + 1}/$turnCap)")
                // The no-tool-call path above already marked the bubble
                // finished; the next turn streams into the same bubble.
                withContext(Dispatchers.Main) {
                    updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                }
                _canResume.value = false
                continue
            }
            // Auto-title after first exchange
            if (turn == 0) generateSessionTitleIfNeeded()
            stopDiagExit = if (isEmptyTurn) "empty-turn" else "no-tool-calls"
            loopExitedNormally = true
            break
        }
        AppLogger.info(ChatViewModel.TAG_STREAM, "runAgentLoop turn=$turn dispatching ${toolCalls.size} tool call(s), continuing")

        // [T-android-session-last-message-live-tool-call] Push a live
        // preview to the session list NOW, before the (possibly long-
        // running) tools execute. The authoritative assistant row isn't
        // written until turn end (persistAssistantTurn below), so without
        // this the home list shows a stale preview — or "No messages yet"
        // for a turn that opened with a tool call and no prior text —
        // for the entire tool duration. extractTextPreview prefers the
        // assistant's partial text and falls back to the tool summary, so
        // the list reflects exactly what the model just emitted. Mirrors
        // iOS overlaying the live VM's last message over the DB value.
        run {
            val livePreviewParts = buildTurnParts(allToolBlocks, turnStartBlockIndex, toolInputMap)
            val liveMeta = allToolBlocks.filter { it.kind == "tool_use" }.associateBy { it.id }
            if (livePreviewParts.isNotEmpty()) {
                val livePartsJson = buildAssistantPartsJson(livePreviewParts, liveMeta)
                chatRepository.updateSessionPreview(realSessionId.ifEmpty { sessionId }, livePartsJson)
                // [T-port-user-ask-recovery] The row a recovered question attaches to.
                userAskBatchSnapshot = livePartsJson to toolCalls.map { it.first }
            }
        }

        // Execute all tool calls
        val resultParts = mutableListOf<AgentContentPart>()
        // [T-android-concurrent-tools] Run this turn's tool calls CONCURRENTLY.
        //
        // Anthropic, OpenAI and Gemini all emit several tool_use blocks in
        // one assistant turn, and this loop used to await them one at a
        // time. Measured on a Pixel 4a with three independent
        // `date; sleep 5; date` shells in a single turn: each started
        // exactly when the previous finished — 15s wall clock for 5s of
        // actual work. iOS has dispatched these through a TaskGroup since
        // 2026-05-26 (AIChatViewModel+ConcurrentTools.swift); Android was
        // written in March against the then-serial iOS loop and never
        // followed. This is that port.
        //
        // Shape chosen to keep the 280-line body byte-identical: each
        // iteration becomes an `async` whose result is placed at its OWN
        // INDEX, rather than appended. Order is not cosmetic — Anthropic
        // requires tool_result order to mirror tool_use order within a
        // message, and an append-as-they-finish list would interleave by
        // completion time. The three early-exit paths inside the body
        // return their error result the same way.
        //
        // ChatViewModel.MAX_CONCURRENT_TOOLS bounds the fan-out: iSH/PRoot forks and
        // WebView tabs both compete for a phone's scheduler, and an
        // unbounded turn could start a dozen shells at once.
        val slots = kotlinx.coroutines.sync.Semaphore(ChatViewModel.MAX_CONCURRENT_TOOLS)
        val slotResults = arrayOfNulls<List<AgentContentPart>>(toolCalls.size)
        // [T-tool-title-reminder] Tools whose schema declares tool_title
        // (built once per batch; agentTools rebuilds its list on each read).
        val titledTools = agentTools.filter { ToolTitleReminder.declaresTitle(it.parameters.keys) }
            .map { it.name }.toSet()
        // [T-batch-read-after-write] A read that comes after a write in the
        // same batch waits for that write (iOS 1eb3e2bef). Every call used
        // to start at once, so `shell_execute` (render q-1.png) +
        // `read_image q-1.png` in one turn read the file before the shell
        // had run and failed, or read the PREVIOUS version of a file being
        // regenerated. Only reader-after-writer pairs are ordered. The wait
        // happens before the reader takes a slot, so it never holds one a
        // writer needs.
        val batchNames = toolCalls.map { it.second }
        val slotJobs = arrayOfNulls<kotlinx.coroutines.Job>(toolCalls.size)
        kotlinx.coroutines.coroutineScope {
            toolCalls.mapIndexed { slotIndex, (id, name, args) ->
                async {
                    val earlierWriters = BatchToolOrder.writersBefore(slotIndex, batchNames)
                    if (earlierWriters.isNotEmpty()) {
                        val waitStart = System.currentTimeMillis()
                        earlierWriters.forEach { slotJobs[it]?.join() }
                        android.util.Log.i(
                            "ToolChain[VM]",
                            "[BatchOrder] $name [$slotIndex] waited ${System.currentTimeMillis() - waitStart}ms for writer(s) $earlierWriters in the same batch",
                        )
                    }
                    // Per-slot collector. `resultParts` was shared and
                    // appended to; with concurrent bodies that would race
                    // AND lose ordering, so each call fills its own list
                    // and the lists are concatenated in index order below.
                    val resultParts = mutableListOf<AgentContentPart>()
                    slots.withPermit {
                        // [T-android-concurrent-tools] Ref-count this call so
                        // the overlay clears only when the LAST of a
                        // concurrent batch finishes, not the first.
                        //
                        // try/finally rather than a decrement beside each
                        // clearToolRunning: the body has three early
                        // `return@withPermit` exits and the normal path's
                        // clear sits inside a conditional, so any manual
                        // pairing would leak the count on some path and
                        // wedge the overlay "running" for the rest of the
                        // session. finally is the only placement that
                        // cannot be forgotten by a later edit.
                        SessionActivityTracker.toolStarted()
                        try {
                    // [T-android-overlay-tool-title] Pull tool_title uniformly
                    // from args for ALL tools — without this browser_use's
                    // tool_title never reached the overlay (only shell_execute
                    // had a per-tool status override that surfaced it). Reading
                    // it here also means new tools added later automatically
                    // get title-in-overlay behavior without per-call plumbing.
                    val dispatchToolTitle = try {
                        args.optString("tool_title", "").takeIf { it.isNotBlank() }
                    } catch (_: Exception) { null }
                    SessionActivityTracker.updateToolStatus(
                        status = "Running: $name",
                        toolName = name,
                        isRunning = true,
                        toolTitle = dispatchToolTitle,
                    )
                    // JSON repair (T-tool-json-repair b2c4f8a6): salvage truncated /
                    // type-mismatched / typo'd args BEFORE preflight rejects them.
                    // Mutates `args` in place; downstream argsStr and preflight see
                    // the repaired payload. Mirrors iOS repairToolArgs in
                    // AIChatViewModel.swift.
                    val repairs = com.openminis.app.provider.ToolJsonRepair.repair(
                        name, args, toolInputChunkRings[id]?.lastOrNull(), agentTools,
                    )
                    if (repairs.isNotEmpty()) {
                        AppLogger.warning(
                            "ToolPreflight",
                            "[ToolRepair] REPAIRED tool=$name id=$id strategies=[${repairs.joinToString(", ")}] " +
                                "argsKeys=[${args.keys().asSequence().toList().sorted().joinToString(",")}] " +
                                "rawTail=<<<${toolInputChunkRings[id]?.lastOrNull()?.take(500) ?: ""}>>>"
                        )
                    }
                    // [T-truncated-args-visibility #119] Non-null when THIS call's
                    // arguments arrived truncated and were auto-closed. Only the
                    // truncation strategy means the VALUE was cut short; coercion
                    // and fuzzy-name repairs fix the shape of a complete argument.
                    // Mirrors iOS truncationRepairTag.
                    val truncationRepairTag: String? = repairs.firstOrNull { it.startsWith("truncation+") }

                    // [T-truncated-args-visibility #119] Refuse truncated WRITES.
                    // Auto-closing an unterminated JSON string is indistinguishable
                    // from the model ending `content` there, so a half file lands on
                    // disk while UI and tool result both report success. For writes a
                    // partial artifact is silent corruption of user data and is worse
                    // than no write at all; read-only and shell tools keep the
                    // repair-and-run behaviour. Mirrors iOS ConcurrentTools.
                    if (truncationRepairTag != null && (name == "file_write" || name == "file_edit")) {
                        val path = args.optString("path", "").ifBlank { args.optString("file_path", "") }
                        AppLogger.warning(
                            "ToolPreflight",
                            "[ToolRepair] REFUSED truncated write tool=$name id=$id strategy=$truncationRepairTag path=$path"
                        )
                        val modelMessage = buildString {
                            append("Error: This call was NOT executed. Its argument stream was truncated ")
                            append("in transit (repair strategy: $truncationRepairTag), so the `content` ")
                            append("your client sent was cut short and would have written an incomplete file")
                            if (path.isNotBlank()) append(" to $path")
                            append(". Nothing was written to disk — the target file is unchanged.\n\n")
                            append("The most likely cause is the response hitting its output-token limit ")
                            append("mid-argument. Re-issue this write in smaller pieces: write the first ")
                            append("part, then append the rest with follow-up calls, rather than repeating ")
                            append("the same oversized call.")
                        }
                        val refusedIdx = allToolBlocks.indexOfFirst { it.id == id }
                        if (refusedIdx >= 0) {
                            val elapsed = System.currentTimeMillis() - allToolBlocks[refusedIdx].startTimeMs
                            allToolBlocks[refusedIdx] = allToolBlocks[refusedIdx].copy(
                                toolStatus = ToolBlockStatus.FAILED,
                                content = "Blocked: arguments were truncated in transit",
                                durationMs = elapsed,
                            )
                            withContext(Dispatchers.Main) {
                                updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                            }
                        }
                        toolLoopDetector.record(name, parseToolParams(args.toString()),
                            result = null, errorMessage = modelMessage, toolCallId = id)
                        resultParts.add(AgentContentPart.ToolResult(
                            id = id, name = name,
                            content = modelMessage,
                            isError = true,
                        ))
                        toolInputChunkRings.remove(id)
                        return@withPermit
                    }
                    // [T-port-nested-json-string] A nested-schema argument
                    // sent as JSON-in-a-string is decoded to what the
                    // schema declares before preflight and execution (the
                    // model's own call stays in history as it was sent).
                    val args = agentTools.firstOrNull { it.name == name }?.coerceNestedJsonStrings(args) ?: args
                    val argsStr = args.toString()
                    val paramsMap = parseToolParams(argsStr)
                    // Flip PENDING → RUNNING right before the execute dispatch so the UI
                    // (tool pill spinner) shows the exact moment execution begins.
                    val preIdx = allToolBlocks.indexOfFirst { it.id == id }
                    if (preIdx >= 0 && allToolBlocks[preIdx].toolStatus == ToolBlockStatus.PENDING) {
                        allToolBlocks[preIdx] = allToolBlocks[preIdx].copy(toolStatus = ToolBlockStatus.RUNNING)
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                        }
                    }

                    // Loop-detector check BEFORE execution. CRITICAL outcomes short-circuit
                    // the call: synthesize an error result so the tool_use/tool_result pair
                    // stays balanced and the LLM sees the block reason.
                    // [T-scheduled-tool-prefill] A prefilled call is the
                    // scheduler repeating a fixed command on purpose (the same
                    // command every day is the point), not the model looping.
                    // Exempt it from the pre-check so a long-lived follow-up
                    // session cannot trip the same-args threshold on it.
                    val precheck = if (com.openminis.app.scheduled.ScriptedToolTurn.isScriptedId(id)) {
                        com.openminis.app.agent.LoopCheckResult.NONE
                    } else {
                        toolLoopDetector.check(name, paramsMap)
                    }
                    if (precheck.level == Level.CRITICAL) {
                        val blockedMsg = precheck.message ?: "[LOOP BLOCKED] tool execution blocked"
                        android.util.Log.w("ToolChain[VM]",
                            "[turn=$turn] tool BLOCKED by loop detector name=$name msg=$blockedMsg")
                        AppLogger.warning("ChatViewModel",
                            "tool blocked by loop detector name=$name reason=$blockedMsg")
                        val blockIdx = allToolBlocks.indexOfFirst { it.id == id }
                        if (blockIdx >= 0) {
                            val elapsed = System.currentTimeMillis() - allToolBlocks[blockIdx].startTimeMs
                            allToolBlocks[blockIdx] = allToolBlocks[blockIdx].copy(
                                toolStatus = ToolBlockStatus.FAILED,
                                content = blockedMsg,
                                durationMs = elapsed,
                            )
                        }
                        // Record the blocked attempt so consecutive blocks still
                        // count toward the unknown-tool / circuit-breaker windows.
                        toolLoopDetector.record(name, paramsMap,
                            result = null, errorMessage = blockedMsg, toolCallId = id)
                        resultParts.add(AgentContentPart.ToolResult(
                            id = id, name = name,
                            content = blockedMsg,
                            isError = true,
                        ))
                        return@withPermit
                    }

                    // Preflight: reject empty / missing-required-field tool calls
                    // BEFORE the UI flips to RUNNING and BEFORE executeTool() does
                    // any actual work. Mirrors iOS preflightValidateToolCall in
                    // AIChatViewModel.swift. Synthesizes a tool_result error so the
                    // model can self-correct on the next turn without us spawning
                    // shells or touching the filesystem on `{}` args.
                    val preflightError = preflightValidateToolCall(name, args, agentTools)
                    if (preflightError != null) {
                        val chunkRing: List<String> = toolInputChunkRings.remove(id) ?: emptyList()
                        AppLogger.warning(
                            "ToolPreflight",
                            "BLOCKED tool=$name id=$id reason=\"$preflightError\" " +
                                "argsKeys=[${args.keys().asSequence().toList().sorted().joinToString(",")}] " +
                                "chunkCount=${chunkRing.size} " +
                                "lastChunk=<<<${chunkRing.lastOrNull()?.take(500) ?: ""}>>>"
                        )
                        chunkRing.forEachIndexed { i, snap ->
                            AppLogger.warning(
                                "ToolPreflight",
                                "  chunk[$i] bytes=${snap.toByteArray(Charsets.UTF_8).size} raw=<<<${snap.take(500)}>>>"
                            )
                        }
                        // English literal — string resource lookup intentionally
                        // avoided to keep this commit independent of any in-flight
                        // strings.xml refactor in other sessions. Promote to a
                        // localized R.string entry in a follow-up if needed.
                        val uiMessage = "Blocked invalid tool call"
                        val modelMessage = "Error: Tool call rejected before execution. $preflightError The arguments your client sent were empty or missing required fields — re-issue the call with all required parameters filled in. Do not retry with the same empty arguments."
                        val blockIdxPre = allToolBlocks.indexOfFirst { it.id == id }
                        if (blockIdxPre >= 0) {
                            val elapsedPre = System.currentTimeMillis() - allToolBlocks[blockIdxPre].startTimeMs
                            allToolBlocks[blockIdxPre] = allToolBlocks[blockIdxPre].copy(
                                toolStatus = ToolBlockStatus.FAILED,
                                content = uiMessage,
                                durationMs = elapsedPre,
                            )
                        }
                        toolLoopDetector.record(
                            toolName = name, params = paramsMap,
                            result = null, errorMessage = modelMessage, toolCallId = id
                        )
                        resultParts.add(AgentContentPart.ToolResult(
                            id = id, name = name,
                            content = modelMessage,
                            isError = true,
                        ))
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                        }
                        return@withPermit
                    }

                    // [FIX-261025-05] A tool-only Stop marks only the calls
                    // executing at that moment. One that was still waiting
                    // for a slot or for an earlier writer in this batch
                    // would start afterwards and run to completion, holding
                    // the turn open. toolOnlyStopTurn stays set until this
                    // batch's boundary, so it means "stopped during this
                    // batch": do not start the call.
                    if (toolOnlyStopTurn == turnGen) {
                        AppLogger.info(ChatViewModel.TAG_STREAM, "[stop-tool] turn=$turn $name ${id.take(16)} not started: tools were stopped while it waited")
                        val blockIdxStop = allToolBlocks.indexOfFirst { it.id == id }
                        if (blockIdxStop >= 0) {
                            allToolBlocks[blockIdxStop] = allToolBlocks[blockIdxStop].copy(
                                toolStatus = ToolBlockStatus.CANCELLED,
                                durationMs = System.currentTimeMillis() - allToolBlocks[blockIdxStop].startTimeMs,
                            )
                        }
                        resultParts.add(AgentContentPart.ToolResult(
                            id = id, name = name,
                            content = ForegroundToolInterrupts.INTERRUPTED_RESULT,
                            isError = true,
                        ))
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, accumulatedText, true, allToolBlocks)
                        }
                        return@withPermit
                    }

                    android.util.Log.d("ToolChain[VM]", "[turn=$turn] executeTool START name=$name args=${argsStr.take(200)}")
                    // [T-stop-choice] Registered so "Stop Current Tool Only"
                    // can end this call alone. A shell is not cancelled but
                    // has its process group killed, so it returns with its
                    // partial output; a waiting delegation moves to the
                    // background (delegateDetach) and is not interrupted.
                    val isDelegation = name == com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME
                    val toolRun = foregroundTools.run(
                        id, name,
                        cancellable = name != "shell_execute" && !isDelegation,
                        onInterrupted = { ToolExecutionResult(ForegroundToolInterrupts.INTERRUPTED_RESULT, false) },
                    ) { executeTool(name, argsStr, id, allToolBlocks, assistantId, accumulatedText) }
                    val toolInterrupted = toolRun.interrupted && !isDelegation
                    val result = if (toolInterrupted && toolRun.value.output != ForegroundToolInterrupts.INTERRUPTED_RESULT) {
                        toolRun.value.copy(output = ForegroundToolInterrupts.withInterruptNote(toolRun.value.output), success = false)
                    } else {
                        toolRun.value
                    }
                    if (toolInterrupted) AppLogger.info(ChatViewModel.TAG_STREAM, "[stop-tool] turn=$turn $name ${id.take(16)} stopped by the user (tool only)")
                    android.util.Log.d("ToolChain[VM]", "[turn=$turn] executeTool END name=$name success=${result.success} title=${result.toolTitle} outputLen=${result.output.length} output=${result.output.take(200)}")

                    // Record post-execution. WARNING text is appended to the tool
                    // result so the model sees it on its next turn. No block here —
                    // CRITICAL only fires from check() and we already returned above.
                    val errMsgForDetector = if (!result.success) result.output else null
                    // [37086] Feed the lesson detector. Best-effort and
                    // gated by its own flag: a note-taking failure must never
                    // fail the tool call it is describing.
                    if (!result.success) {
                        runCatching {
                            com.openminis.app.ozel.LessonRecorder.noteToolError(
                                context, activeSessionId, name, result.output, turn,
                            )
                        }
                    } else {
                        // [37087] Proof for a later "done" claim. The subject
                        // is the thing the claim would be about: the command
                        // that ran, or the file that was written.
                        runCatching {
                            // paramsMap is Map<String, Any?>: cast at the use
                            // site rather than widening the helper's type.
                            val subject = when (name) {
                                "shell_execute" -> (paramsMap["command"] as? String)?.take(60).orEmpty()
                                else -> (paramsMap["path"] as? String)
                                    ?: (paramsMap["file_path"] as? String).orEmpty()
                            }
                            com.openminis.app.ozel.EvidenceRecorder.note(
                                ctx = context,
                                sessionId = activeSessionId,
                                tool = name,
                                success = true,
                                output = result.output,
                                turnIndex = turn,
                                subjectHint = subject,
                            )
                        }
                    }
                    // [2026-12-05 · g34] ARA-NOT KANCASI. Alt ajanın işini
                    // "rica" ile değil, KODLA açıkta yaz: her başarılı/başarısız
                    // araç satırı workspace'teki deftere düşer. Süreç ölürse
                    // (uygulama kapanır, Android keser) transcript gider ama
                    // bu dosya kalır — ebeveyn "hiçbir şey yok" yerine "yarım
                    // ama gerçek" alır. Ölçüm: 18 dk'lık koşu 33 tur sonunda
                    // tek satır bırakmıştı.
                    if (helperConfig != null) {
                        val note = com.openminis.app.agent.jobs.WorkNoteLog.lineFor(
                            tool = name,
                            argsJson = argsStr,
                            output = result.output,
                            success = result.success,
                            turn = turn,
                        )
                        if (note != null) {
                            // Üyenin KENDİ çalışma alanı (üye = ayrı space);
                            // üye değilse oturumun alanı. `sessionDir` tek
                            // kaynak: yol kuralını burada tekrarlamak, iki
                            // farklı dizine yazan iki kanca üretirdi.
                            val dir = com.openminis.app.sandbox.SessionMounts.sessionDir(
                                context.filesDir,
                                fsSessionId,
                                "workspace",
                            )
                            runCatching {
                                if (!com.openminis.app.agent.jobs.WorkNoteLog.append(dir, note)) {
                                    AppLogger.debug(ChatViewModel.TAG, "[g34] ara-not yazılamadı tool=$name")
                                }
                            }
                        }
                    }
                    val postRecord = toolLoopDetector.record(
                        toolName = name,
                        params = paramsMap,
                        result = if (result.success) result.output else null,
                        errorMessage = errMsgForDetector,
                        toolCallId = id,
                    )
                    val outputWithLoopWarning = if (postRecord.level == Level.WARNING && postRecord.message != null) {
                        AppLogger.debug("ChatViewModel",
                            "appending loop-warning to tool result name=$name key=${postRecord.warningKey}")
                        "${result.output}\n\n${postRecord.message}"
                    } else {
                        result.output
                    }
                    // [T-tool-title-reminder] Same channel as the loop warning:
                    // the detector counts titled calls with no tool_title and
                    // hands back the soft reminder on the 1st, 11th, 21st… of them.
                    val outputForLLM = if (toolLoopDetector.recordToolTitle(args, name in titledTools) != null) {
                        Log.i(ChatViewModel.TAG, "[ToolTitleReminder] $name came back without tool_title — soft reminder appended")
                        ToolTitleReminder.appending(outputWithLoopWarning)
                    } else {
                        outputWithLoopWarning
                    }

                    val blockIdx = allToolBlocks.indexOfFirst { it.id == id }
                    if (blockIdx >= 0) {
                        val elapsed = System.currentTimeMillis() - allToolBlocks[blockIdx].startTimeMs
                        // Keep live-streamed content if it has more data than the truncated result.
                        // T263: takeLast(80) was applied uniformly, but it was sized for
                        // shell_execute (long stdout streams where the tail is what
                        // matters). For tools whose first line carries metadata —
                        // file_read's `[path | N bytes | M lines | showing A-B of M]`
                        // banner, file_write/file_edit confirmations, memory_* /
                        // browser_use structured headers — clipping the head dropped
                        // the banner entirely. iOS routes file_read through a
                        // dedicated branch (AIChatViewModel.swift:5229) and avoids
                        // this; mirror that intent by gating the trim to shell_execute.
                        val existingContent = allToolBlocks[blockIdx].content
                        val resultContent = if (name == "shell_execute") {
                            result.output.lines().takeLast(80).joinToString("\n")
                        } else {
                            result.output
                        }
                        val finalContent = if (existingContent.length > resultContent.length) existingContent else resultContent
                        // [T-truncated-args-visibility #119] A call built from
                        // truncated args must not render as a clean success — that
                        // silence is the reported bug. Show it with the same weight
                        // as the blocked path. Mirrors iOS ConcurrentTools.
                        val finalStatus = when {
                            toolInterrupted -> ToolBlockStatus.CANCELLED
                            // [T-p2-background-helper] A background delegation returned
                            // `status: running`: the block stays RUNNING so the tool bar
                            // treats it as active; the completion hook flips it later.
                            name == com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME &&
                                com.openminis.app.agent.jobs.HelperRunner.isRunningPayload(result.output) -> ToolBlockStatus.RUNNING
                            result.success && truncationRepairTag != null -> ToolBlockStatus.FAILED
                            result.success -> ToolBlockStatus.SUCCESS
                            result.timedOut -> ToolBlockStatus.TIMEOUT
                            else -> ToolBlockStatus.FAILED
                        }
                        // T-bg-overlay phase 1: tool finished — drop the
                        // notification's indeterminate progress bar so the
                        // user can tell streaming has paused (LLM step) vs
                        // a tool is in flight.
                        // [T-overlay-glyph-typed-outcome] Pass the typed
                        // outcome so the bg overlay glyph reflects the real
                        // SUCCESS / TIMEOUT / FAILED result instead of
                        // text-sniffing the stale "Running: foo" status.
                        val toolOutcome = when (finalStatus) {
                            ToolBlockStatus.SUCCESS -> com.openminis.app.service.ToolOutcome.Success
                            ToolBlockStatus.TIMEOUT -> com.openminis.app.service.ToolOutcome.Timeout
                            ToolBlockStatus.FAILED -> com.openminis.app.service.ToolOutcome.Error
                            ToolBlockStatus.CANCELLED -> com.openminis.app.service.ToolOutcome.Cancelled
                            else -> com.openminis.app.service.ToolOutcome.Unknown
                        }
                        SessionActivityTracker.clearToolRunning(toolOutcome)
                        android.util.Log.d("ToolChain[VM]", "[turn=$turn] block[$blockIdx] status→$finalStatus title=${result.toolTitle} contentLen=${finalContent.length}")
                        allToolBlocks[blockIdx] = allToolBlocks[blockIdx].copy(
                            toolStatus = finalStatus,
                            content = finalContent,
                            toolTitle = result.toolTitle.ifEmpty { allToolBlocks[blockIdx].toolTitle },
                            durationMs = elapsed,
                            browserURL = result.pageURL ?: allToolBlocks[blockIdx].browserURL,
                            imageFilePath = result.imageFilePath ?: allToolBlocks[blockIdx].imageFilePath,
                        )
                    }

                    // [T-truncated-args-visibility #119] Tell the MODEL its own
                    // arguments were altered. Writes never reach here (refused
                    // above); this covers the tools we still run repaired, where the
                    // model would otherwise assume the args it emitted were the args
                    // that ran. Mirrors iOS ConcurrentTools.
                    val outputForLLMWithNote = if (truncationRepairTag != null) {
                        outputForLLM + "\n\n<system-reminder>The argument stream for this call was " +
                            "truncated in transit and auto-closed by the client (repair strategy: " +
                            "$truncationRepairTag) before execution. The arguments actually used may be " +
                            "incomplete — verify the result and re-issue the call with complete " +
                            "arguments if anything is missing.</system-reminder>"
                    } else {
                        outputForLLM
                    }

                    // [F11 · 2026-12-02] Proaktif bağlam offload. Bugüne kadar
                    // büyük çıktı TAM boyutuyla bağlama giriyor, yalnız istek
                    // taştıktan sonra (OverflowSelfHeal) kurtarılıyordu — yani
                    // zarar oluştuktan sonra. Eşiği geçen çıktı diske yazılır,
                    // bağlamda baş+kuyruk+yol kalır; model `file_read` ile tam
                    // metni geri okuyabilir (bilgi atılmıyor, taşınıyor).
                    val outputForContext = if (ToolResultOffload.shouldOffload(outputForLLMWithNote)) {
                        val lp = runCatching {
                            ContextOffload.offloadContent(
                                context = context,
                                sessionId = activeSessionId,
                                content = outputForLLMWithNote,
                                toolId = id,
                                toolName = name,
                            )
                        }.getOrDefault("")
                        if (lp.isBlank()) {
                            outputForLLMWithNote   // yazılamadı: tam metni koru
                        } else {
                            AppLogger.info(
                                ChatViewModel.TAG,
                                "[F11 offload] $name ${outputForLLMWithNote.length}B → $lp",
                            )
                            ToolResultOffload.preview(outputForLLMWithNote, lp)
                        }
                    } else {
                        outputForLLMWithNote
                    }

                    resultParts.add(ToolResultWrap.part(id, name, outputForContext, result))
                        } finally {
                            SessionActivityTracker.toolFinished()
                        }
                    }
                    slotResults[slotIndex] = resultParts
                }.also { slotJobs[slotIndex] = it }
            }.awaitAll()
        }
        // Flatten in tool_use order, never completion order.
        for (parts in slotResults) parts?.let { resultParts.addAll(it) }

        // Update UI with tool statuses. Mark as awaiting the next model
        // response so "Minis is thinking" shows during the network gap
        // between tool results being sent and the next turn's first chunk.
        // Mirrors iOS isAwaitingModelResponse.
        withContext(Dispatchers.Main) {
            updateAssistantMessage(
                assistantId, accumulatedText, true, allToolBlocks,
                isAwaitingModelResponse = true,
            )
        }

        // Persist the assistant+tools turn (with full input JSON and thinking).
        // Capture the persisted DB id so we can back-fill agentHistory's last
        // assistant entry — compact-marker boundary resolution depends on it.
        val turnParts = buildTurnParts(allToolBlocks, turnStartBlockIndex, toolInputMap)
        val blockMeta = allToolBlocks.filter { it.kind == "tool_use" }.associateBy { it.id }
        val assistantDbId = persistAssistantTurn(turnParts, lastUsage, turnReasoningContent, blockMeta, uiAssistantId = assistantId, streamMs = turnStreamMs)
        if (assistantDbId != null) {
            val lastIdx = agentHistory.indexOfLast { it.role == LLMMessage.Role.ASSISTANT && it.dbMessageId == null }
            if (lastIdx >= 0) {
                agentHistory[lastIdx] = agentHistory[lastIdx].copy(dbMessageId = assistantDbId)
            }
        }

        // Persist tool results as user-role message (mirrors iOS)
        // [T-tool-duration-persist] Each call's measured time rides with its result.
        val toolResultDbId = persistToolResultMessage(resultParts, blockMeta.mapValues { it.value.durationMs })
        // [T-port-user-ask-recovery] Their questions are delivered: drop the records.
        com.openminis.app.agent.userask.UserAskCenter.markDelivered(
            resultParts.filterIsInstance<AgentContentPart.ToolResult>().map { it.id },
        )

        // Add tool results to history
        agentHistory.add(ToolResultWrap.historyMessage(resultParts, toolResultDbId))

        // Auto-title after first exchange (mirrors iOS generateSessionTitleIfNeeded)
        if (turn == 0) {
            generateSessionTitleIfNeeded()
        }

        // [T-android-stop-sibling-subagent-loop] The user stopped this
        // conversation's sub agents from a card (AgentJobRegistry
        // .cancelSiblings mutes the parent). The mute already kept a
        // finished sibling's CALLBACK from waking the parent, but a turn
        // that was itself waiting on the batch came straight back here with
        // the stopped results and sent them to the model, which narrated
        // them and delegated again - the Stop appeared not to work (iOS
        // 59c1d7208). End the turn here instead: the results just appended
        // stay in the transcript and history (every call stays paired),
        // nothing more is sent, and delegation notices still queued would
        // only restart the turn, so they go too. A user's own queued
        // message and scheduled fires are kept.
        // [stop-diag] The post-tool decision, logged whether or not it stops.
        val stopDiagMuted = com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot().contains(activeSessionId)
        AppLogger.info(
            ChatViewModel.TAG_STREAM,
            "[stop-diag] post-tools turn=$turn sid=$activeSessionId muted=$stopDiagMuted " +
                "mutedSet=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot()} tools=${toolCalls.map { it.second }} " +
                "activeChildJobs=${com.openminis.app.agent.jobs.AgentJobRegistry.activeChildCount(activeSessionId)} " +
                "decision=${if (stopDiagMuted) "stop (delegation-muted)" else "continue -> next model request"}",
        )
        if (com.openminis.app.agent.jobs.AgentJobRegistry.isDelegationMuted(activeSessionId)) {
            val stale = _promptQueue.value.filter {
                it.origin == QueuedPromptOrigin.PROGRAMMATIC && !it.isScheduledFire &&
                    it.text.contains("<agent_callback")
            }
            AppLogger.info(
                ChatViewModel.TAG_STREAM,
                "[delegate_task] turn=$turn parent stops here — its sub agents were stopped by the user; " +
                    "results kept, not sent (dropped ${stale.size} queued delegation notice(s))",
            )
            withContext(Dispatchers.Main) {
                stale.forEach { removeQueuedPrompt(it.id) }
                updateAssistantMessage(
                    assistantId, accumulatedText, false, allToolBlocks,
                    isAwaitingModelResponse = false,
                )
            }
            stopDiagExit = "delegation-muted"
            loopExitedNormally = true
            break
        }

        // [T-android-queued-message-interrupt-on-toolclose] iOS d14174d3
        // parity. User report: "how is it going" queued bubble (dashed border,
        // red X) stayed pending behind a long sync→export→read→gh-issue
        // tool chain — drainQueuedPrompts() only fires when the WHOLE
        // tool loop converges, so the queued prompt waited for the
        // entire plan to finish even though the user wanted to
        // interrupt the moment a tool closed.
        //
        // Fix: at the post-tool-result boundary (we just appended the
        // tool_result to agentHistory above), if there's anything in
        // the queue, abandon the rest of the running plan and inject
        // the queued prompt as a fresh user turn — the next iteration
        // makes a brand-new API call whose response targets the
        // queued prompt directly.
        //
        // The agentHistory tail is user(tool_result), so the queued
        // message follows it as a second user row (Anthropic merges the
        // two, tool_result first). [T-bridge-to-reminder] It ends with a
        // <system-reminder> saying the user interrupted a task, so the
        // model does not read the message as in-loop context (#579) —
        // this replaced an assistant bridge row the model learned to copy.
        // [T-p2-gentle-injection] Only a USER follow-up may cut the plan
        // short here. PROGRAMMATIC prompts (scheduled jobs, helper results,
        // RPC/CLI sends) stay queued until the loop converges and are
        // drained by drainQueuedPrompts() as a fresh turn — the same path a
        // follow-up typed after the agent went idle takes. Before this
        // check any queued prompt tripped the interrupt, so a job landing
        // mid-plan abandoned whatever the agent was in the middle of.
        //
        // [T-scheduled-preemptive-insert] ...with one addition: a SCHEDULED
        // fire may go in here too. It no longer waits for the whole run to
        // end (and no longer gets merged with whatever else queued up
        // meanwhile). This boundary is the gap the product asked for:
        // every tool call of the turn has finished and its result is in
        // history, and the model has not yet been asked what to do next.
        // Nothing running is cut short. The fire goes in alone, as an
        // inserted envelope, and its prefilled command (if any) runs as the
        // next turn via pendingScriptedTurn — then the model answers it and
        // resumes. Other programmatic prompts still wait for the drain.
        // QueuedPromptBatching.nextInsertBatch holds the rules.
        val insertBatch = QueuedPromptBatching.nextInsertBatch(_promptQueue.value)
        // [T-stop-choice] The user stopped this turn's tools only. With a
        // message of theirs waiting it goes in below as the next round;
        // with none the turn ends here instead of asking the model again,
        // which would only retry the tool just stopped. Sub agents and
        // scheduled tasks are untouched either way.
        val toolStopHere = toolOnlyStopTurn == turnGen
        if (toolStopHere) toolOnlyStopTurn = null
        if (StopScopePolicy.endsTurnAtBoundary(toolStopHere, insertPending = insertBatch.isNotEmpty())) {
            AppLogger.info(
                ChatViewModel.TAG_STREAM,
                "[stop-tool] turn=$turn tools stopped by the user and nothing queued to insert — " +
                    "ending the turn (queue=${_promptQueue.value.size}, activeChildJobs=" +
                    "${com.openminis.app.agent.jobs.AgentJobRegistry.activeChildCount(activeSessionId)})",
            )
            withContext(Dispatchers.Main) {
                updateAssistantMessage(
                    assistantId, accumulatedText, false, allToolBlocks,
                    isAwaitingModelResponse = false,
                )
            }
            stopDiagExit = "tool-only-stop"
            loopExitedNormally = true
            break
        }
        if (insertBatch.isEmpty() && _promptQueue.value.isNotEmpty()) {
            AppLogger.info(
                ChatViewModel.TAG_STREAM,
                "📨[QueueHold] turn=$turn ${_promptQueue.value.size} programmatic prompt(s) queued — holding until the loop converges",
            )
        }
        if (insertBatch.isNotEmpty()) {
            val scheduledFire = insertBatch.singleOrNull()?.takeIf { it.isScheduledFire }
            AppLogger.info(
                ChatViewModel.TAG_STREAM,
                if (scheduledFire != null) {
                    "📨[ScheduledInsert] turn=$turn inserting scheduled task ${scheduledFire.scheduledTaskId} " +
                        "between tool calls (prefill=${scheduledFire.prefill.size}, queue=${_promptQueue.value.size})"
                } else {
                    "📨[QueueInterrupt] turn=$turn ${insertBatch.size} queued prompt(s) (user follow-up) — interrupting after current tool call to start a standalone turn"
                },
            )
            val handled = try {
                injectQueuedPromptsAsNewTurn(
                    finishedAssistantId = assistantId,
                    finishedAccumulatedText = accumulatedText,
                    finishedAllToolBlocks = allToolBlocks,
                    batch = insertBatch,
                )
            } catch (e: Exception) {
                Log.e(ChatViewModel.TAG, "injectQueuedPromptsAsNewTurn failed", e)
                null
            }
            if (handled != null) {
                // [T-android-scheduled-resume-nudge] Owed only after a
                // scheduled insert; a user follow-up decides for itself
                // what happens to the interrupted task.
                scheduledResumeNudgeOwed = scheduledFire != null
                // Switch loop-scope state to the new bubble. Subsequent
                // iterations populate `handled.newAssistantId` and slice
                // `allToolBlocks` from the freshly-zeroed start index
                // (turnStartBlockIndex captures allToolBlocks.size at
                // iteration top, so clearing means new turn's blocks
                // span [0..size).
                assistantId = handled.newAssistantId
                liveTurn.markAssistant(turnGen, assistantId)
                scriptedTurnFor(handled.prefill)?.let { pendingScriptedTurn = it }
                accumulatedText = ""
                allToolBlocks.clear()
                allToolInputs.clear()
                toolInputChunkRings.clear()
                _canResume.value = false
                continue
            }
            // null return = empty-after-build / drain rejected; fall
            // through to normal next-turn dispatch so the queue doesn't
            // pin the loop indefinitely.
        }
    }
    // [g59] GÜVENCE: koşu bitti ama kullanıcı son turda bir not yazmış
    // olabilir. O not kuyrukta kaldıysa "sıradaki mesajla birleşmek" yerine
    // KENDİ turu olarak gitsin — birleştirmek, iki ayrı isteği tek tura
    // sıkıştırıp modelin ikisini de yarım yapmasına yol açıyordu.
    if (!_isStreaming.value) {
        val leftoverSteering = steering.drain()
        if (leftoverSteering.isNotEmpty()) {
            val merged = steering.format(leftoverSteering)
            AppLogger.info(ChatViewModel.TAG_STREAM, "[g59] run bitti, ${leftoverSteering.size} not kendi turuna gönderiliyor")
            sendMessage(merged)
        }
    }

    // Two ways to leave the for-loop above:
    //   (a) `break` from the "no tool calls" happy-path → loopExitedNormally=true,
    //       updateAssistantMessage(...false...) already cleared streaming state.
    //   (b) `for (turn in 0 until ChatViewModel.MAX_AGENT_TURNS)` exhausted → flag stays false,
    //       which means the model kept asking for tool calls past the ceiling.
    //
    // (b) is the only case that needs the inline-error/Resume hand-holding;
    // (a) must NOT be touched or every normal completion gets a fake "hit
    // ChatViewModel.MAX_AGENT_TURNS" sticker (the bug user hit at v1.4.0-dev tip).
    // [stop-diag] One labelled line per loop end.
    // [H-031] Çıkış nedeni sınıf alanına taşınıyor: kısmi stream düşmesinden
    // sonra OTOMATİK devam kararı, ancak "neden bitti" bilinirse verilebilir.
    // `_canResume` tek başına yetmez: iptal ve tur tavanı da onu true yapar
    // ve o ikisinde otomatik devam YANLIŞ olur (kullanıcı durdurdu / kaçak koşu).
    _lastRunExit.value = if (loopExitedNormally) stopDiagExit else "turn-cap"
    AppLogger.info(
        ChatViewModel.TAG_STREAM,
        "[stop-diag] runAgentLoop EXIT reason=${if (loopExitedNormally) stopDiagExit else "turn-cap"} " +
            "sid=$activeSessionId muted=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot().contains(activeSessionId)}",
    )
    if (!loopExitedNormally) {
        AppLogger.warning(
            ChatViewModel.TAG_STREAM,
            "runAgentLoop EXIT — hit turn cap=$turnCap${if (helperConfig != null) " (helper)" else ""}, finalizing as resumable",
        )
        withContext(Dispatchers.Main) {
            finalizeAtTurnLimit(assistantId, accumulatedText, allToolBlocks)
        }
    } else {
        AppLogger.info(ChatViewModel.TAG_STREAM, "runAgentLoop EXIT (loop body ended naturally)")
    }
}
