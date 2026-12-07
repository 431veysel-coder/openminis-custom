package com.openminis.app.ui.chat

import android.content.Context
import android.util.Log
import com.openminis.app.data.BPETokenizer
import com.openminis.app.data.ContextSizeMeter
import com.openminis.app.data.PayloadSizeAudit
import com.openminis.app.data.db.CompactMarkerEntity
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.logging.AppLogger
import com.openminis.app.provider.ImageBudget
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).
 * İstek bağlamının kurulması (sistem istemi, geçmiş, araç şemaları).
 *
 * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum
 * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak
 * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.
 */
/**
 * [T-ctx-builder] The single, pure entry from history to the messages a
 * provider serializes. Every model request in the agent loop is built by
 * [build]; unit tests call the same function with data they construct.
 *
 * Inputs are all explicit: the history, the compaction state, the budget and
 * window lookups, the spill directory. Nothing here reads a Context, a global
 * singleton (other than [ImageBudget.codec], which [BPETokenizer] and the
 * budget already go through) or a ChatViewModel instance. The stages are the
 * former ChatViewModel functions, moved verbatim (member reads became
 * parameters), in the order the agent loop ran them:
 *
 *  1. [compacted]  — `<context-summary>` injection (was effectiveAgentHistoryUncounted)
 *  2. [dropOrphanedToolParts] — tool call/result pairing repair
 *     (1+2 = [outbound], what the context meter measures; [build] hands it to
 *     `onOutbound` before going on, exactly where recordContextDispatch ran)
 *  3. [applyRequestBudget] — the 25 MB request image budget
 *  4. [auditOutgoingPayload] — the GH#352 size audit (logs only)
 *
 * No behaviour change: diagnostics are recorded on the side and never feed back
 * into the messages.
 */
internal object RequestContextBuilder {
    private const val TAG = ChatViewModel.TAG

    /**
     * [T-ctx-trim-ladder] A user message the user actually wrote: text, no tool
     * results, not an app-inserted runtime note or sub agent callback.
     */
    fun isRealUserText(msg: LLMMessage): Boolean {
        if (msg.role != LLMMessage.Role.USER) return false
        if (msg.contentParts.any { it is AgentContentPart.ToolResult }) return false
        val text = msg.content.ifBlank {
            msg.contentParts.filterIsInstance<AgentContentPart.Text>().joinToString("\n") { it.text }
        }.trim()
        if (text.isEmpty()) return false
        return !text.startsWith("<system-reminder>") && !text.startsWith("<agent_callback")
    }

    /**
     * The compaction state a request is built against. The warm-up lookups are
     * functions so they are evaluated exactly where, and only when, the former
     * code read ChatViewModel state: [cachedWarmUpDrop] / [recordWarmUpDrop]
     * stand for `warmUpDropByMarker[markerId]`, [warmUpBudget] for the
     * window / policy / calibration lookup behind it.
     */
    data class Compaction(
        val summary: String?,
        val marker: CompactMarkerEntity?,
        val cachedWarmUpDrop: (markerId: String) -> Int? = { null },
        val recordWarmUpDrop: (markerId: String, drop: Int) -> Unit = { _, _ -> },
        val warmUpBudget: () -> Int? = { null },
    )

    data class Input(
        /** Read, never mutated. Passing a live list behaves like the former member read. */
        val history: List<LLMMessage>,
        val compaction: Compaction? = null,
        val keepRecentUserTurns: Int = 3,
        /** For the orphan-repair log line only. */
        val sessionId: () -> String = { "" },
        /** Read by the payload audit when it runs; null / <= 0 = unknown. */
        val contextWindowTokens: () -> Int? = { null },
        /** Spill directory for dropped images without a path; resolved only when one is dropped. */
        val resolveAttachmentsRoot: () -> java.io.File? = { null },
        /** Called once when the request budget dropped something (UI event + log in production). */
        val onRequestBudget: (ImageBudget.RequestBudgetPlan) -> Unit = {},
        /** [T-ctx-trim-ladder] The frozen trim, applied after compaction and before orphan repair. */
        val trim: (List<LLMMessage>) -> List<LLMMessage> = { it },
    )

    enum class CompactionMode {
        NONE, V2_ANCHOR_UNRESOLVED, V2_PREPENDED_TO_TEXT, V2_NEW_LEADING_TEXT, V2_CONTENT_ONLY, V2_STANDALONE,
        V2_APPENDED_AFTER_TOOL_RESULTS,
        V1_HEAD, V1_UNRESOLVED,
    }

    enum class WarmUpDecision { CACHED, DECIDED, UNDECIDED }

    /** What [compacted] did. [injectedAt] indexes the summary-carrying message in its output. */
    class CompactionTrace {
        var mode: CompactionMode? = null
        var anchorIdx: Int? = null
        var priorIdx: Int? = null
        var walkBackStop: String? = null
        var warmUp: WarmUpDecision? = null
        var preAnchorSent: Int? = null
        var warmUpSent: Int? = null
        var postAnchorCount: Int? = null
        var injectedAt: Int? = null
        override fun toString() =
            "mode=$mode anchorIdx=$anchorIdx priorIdx=$priorIdx walkBackStop=$walkBackStop warmUp=$warmUp " +
                "preAnchorSent=$preAnchorSent warmUpSent=$warmUpSent postAnchor=$postAnchorCount injectedAt=$injectedAt"
    }

    class OrphanTrace {
        var orphanedResults: List<String> = emptyList()
        var orphanedUses: List<String> = emptyList()
    }

    data class PayloadFinding(val msgIdx: Int, val kind: String, val id: String?, val finding: PayloadSizeAudit.Finding)

    data class Diagnostics(
        val compaction: CompactionTrace,
        val orphans: OrphanTrace,
        val budget: ImageBudget.RequestBudgetPlan?,
        val audit: List<PayloadFinding>,
    )

    data class RequestContext(
        /** After stages 1+2: what the context meter measures. */
        val outbound: List<LLMMessage>,
        /** After all stages: what the provider receives. */
        val messages: List<LLMMessage>,
        val diagnostics: Diagnostics,
    )

    /** History → provider messages. [onOutbound] runs between stage 2 and 3. */
    fun build(input: Input, onOutbound: (List<LLMMessage>) -> Unit = {}): RequestContext {
        val compactionTrace = CompactionTrace()
        val orphanTrace = OrphanTrace()
        val outbound = outbound(input, compactionTrace, orphanTrace)
        onOutbound(outbound)
        var plan: ImageBudget.RequestBudgetPlan? = null
        val budgeted = applyRequestBudget(outbound, input.resolveAttachmentsRoot) {
            plan = it
            input.onRequestBudget(it)
        }
        val findings = mutableListOf<PayloadFinding>()
        val messages = auditOutgoingPayload(budgeted, input.contextWindowTokens, findings)
        return RequestContext(outbound, messages, Diagnostics(compactionTrace, orphanTrace, plan, findings))
    }

    /** Stages 1+2 (was ChatViewModel.effectiveAgentHistory). */
    fun outbound(input: Input, compactionTrace: CompactionTrace? = null, orphanTrace: OrphanTrace? = null): List<LLMMessage> =
        dropOrphanedToolParts(input.trim(compacted(input.history, input.compaction, input.keepRecentUserTurns, compactionTrace)), input.sessionId, orphanTrace)

    /** Stage 3 (was ChatViewModel.applyRequestImageBudget; [onPlan] = its event + log). */
    fun applyRequestBudget(
        messages: List<LLMMessage>,
        resolveAttachmentsRoot: () -> java.io.File?,
        onPlan: (ImageBudget.RequestBudgetPlan) -> Unit,
    ): List<LLMMessage> {
        val applied = ImageBudget.applyRequestBudget(messages, resolveAttachmentsRoot)
        val plan = applied.plan ?: return messages
        onPlan(plan)
        return applied.messages
    }

    /** Base64 expands 3 bytes to 4; the wire size is what the audit cares about. */
    fun base64Size(rawBytes: Int): Int = if (rawBytes <= 0) 0 else (rawBytes + 2) / 3 * 4

    /** Local 4-tuple so the audit's per-part extraction stays one expression. */
    private data class Quad(val a: Int, val b: Int, val c: String, val d: String?)


    /** Stage 1 (was ChatViewModel.effectiveAgentHistoryUncounted; see its KDoc and effectiveAgentHistory's). */
    /**
     * [T-ctx-trim-ladder] Estimated tokens an in-loop compaction would remove
     * from the request now (negative when the summary costs more than it
     * frees), without a model call: the same slicing as [compacted] with the
     * anchor on the newest message and a [summaryTokens]-sized placeholder
     * summary. Reasoning is left out on both sides - the trim ladder handles
     * it either way. Null when the newest message has no id to anchor on.
     */
    fun simulatedSummaryGain(
        history: List<LLMMessage>,
        current: Compaction?,
        keepRecentUserTurns: Int,
        summaryTokens: Int,
    ): Int? {
        val anchorId = history.lastOrNull()?.dbMessageId ?: return null
        val summary = "\u6458".repeat(summaryTokens)
        val marker = CompactMarkerEntity(
            id = "simulated", sessionId = "", summary = summary, firstKeptSortOrder = 0,
            compactedCount = 0, createdAt = 0, lastCompactedMessageId = anchorId, version = 2,
        )
        val now = compacted(history, current, keepRecentUserTurns)
        val after = compacted(history, Compaction(summary = summary, marker = marker), keepRecentUserTurns)
        return ContextSizeMeter.estimateTokens(now) - ContextSizeMeter.estimateTokens(after)
    }

    fun compacted(
        history: List<LLMMessage>,
        compaction: Compaction?,
        keepRecentUserTurns: Int,
        trace: CompactionTrace? = null,
    ): List<LLMMessage> {
        val summary = compaction?.summary
        val marker = compaction?.marker
        // No compact in play → return full history untouched.
        if (compaction == null || summary.isNullOrBlank() || marker == null) return history.toList().also { trace?.mode = CompactionMode.NONE }

        val summaryWrappedText = "<context-summary>\n" +
            "The following is a summary of the earlier conversation that was compacted to save context space.\n" +
            "Treat it as background context only. The user's most recent message (below or in the next turn) takes precedence — if it changes the task, the goal, or any numbers/scope, follow the new instruction and do not resume the old plan from this summary. Do not re-run discovery (reading memory, scanning skills, re-reading files) unless the new instruction requires it.\n\n" +
            summary +
            "\n</context-summary>"

        // ─── v2 markers (id-only anchor model) ─────────────────────────
        //
        // anchor = lastCompactedMessageId. What we send to the model:
        //   1. last [COMPACT_KEEP_RECENT_USER_TURNS] user-text turns BEFORE
        //      anchor (inclusive of anchor) — recent verbatim warm-up
        //   2. the summary, INLINED as a `<context-summary>` text part
        //      prepended to the first user message AFTER anchor (preserves
        //      strict role alternation — no synthetic standalone user turn)
        //   3. all messages strictly after anchor (the kept-tail "active"
        //      region — typically empty right after compact, populated as
        //      the user sends new prompts)
        //
        // If anchor unresolvable, degrade to full history (over-inform
        // beats summary-only; the M-Team session bug taught us that a lone
        // summary message paired with hot tools makes the model loop).
        if (marker.version >= 2) {
            val anchorId = marker.lastCompactedMessageId?.takeIf { it.isNotEmpty() }
            val anchorIdx = anchorId?.let { id ->
                history.indexOfLast { it.dbMessageId == id }
            } ?: -1
            if (anchorIdx < 0) {
                Log.w(TAG, "[Compact] effectiveAgentHistory v2: anchorId=${anchorId?.take(8) ?: "nil"} not in agentHistory(size=${history.size}) — degrading to full history (no summary)")
                trace?.mode = CompactionMode.V2_ANCHOR_UNRESOLVED
                return history.toList()
            }

            // Step 1: walk back from anchor collecting user-text turns. Stop
            // when EITHER we've collected N user-text turns OR including the
            // next turn would push preAnchor over 100 messages. Decisions
            // happen only at user-message boundaries so we never split a
            // user/assistant/tool round in half (which would orphan a
            // tool_use with no matching tool_result).
            //
            // [T-compact-preanchor-prune, port iOS 8b76cd74]
            val keepN = keepRecentUserTurns
            val preAnchorCap = 100
            val walkBack = walkBackUserTurnsBounded(
                history = history,
                anchorIdx = anchorIdx,
                maxUserTextTurns = keepN,
                maxMessages = preAnchorCap,
            )
            val priorIdxResolved: Int? = walkBack.priorIdx
            val priorIdx = walkBack.priorIdx ?: (anchorIdx + 1) // empty preAnchor sentinel
            trace?.apply { this.anchorIdx = anchorIdx; this.priorIdx = priorIdx; walkBackStop = walkBack.stopReason }
            if (walkBack.stopReason != "userTextTargetMet") {
                AppLogger.info(TAG, "[CompactDiag] eAH v2 walkBack stopped: reason=${walkBack.stopReason} priorIdx=$priorIdx userTextTurnsFound=${walkBack.userTextTurnsFound} preAnchorMsgs=${walkBack.messageCount}")
            }

            // PRE-ANCHOR PRUNE (tool-heavy session fix):
            // The walk-back-N-user-text strategy pulls in everything between
            // the Nth-last and last user-text turn — in a heavy tool-call
            // session that can be many messages of tool_result / tool_use,
            // tens of thousands of tokens that the summary already covers.
            // Drop any tool_result > 1000 chars in the preAnchor slice and
            // strip the matching tool_use part (same id) from the assistant
            // message so the model never sees a dangling tool_use/result.
            val preAnchorRaw: List<LLMMessage> =
                if (priorIdx <= anchorIdx) history.subList(priorIdx, anchorIdx + 1).toList()
                else {
                    // [T-ctx-trim-ladder] One user turn longer than the cap (an agent
                    // run of 50+ tool rounds) used to leave NOTHING before the
                    // anchor - the user's own request survived only inside the
                    // summary. Keep that message verbatim; the trim ladder sizes
                    // the rest.
                    val request = (anchorIdx downTo 0).firstOrNull { i ->
                        val m = history[i]
                        m.role == LLMMessage.Role.USER && isRealUserText(m)
                    }
                    if (request != null) {
                        AppLogger.info(TAG, "[CompactDiag] eAH v2 pinned the current request (idx=$request) — walk-back hit the cap")
                        listOf(history[request])
                    } else {
                        emptyList()
                    }
                }

            val droppedToolIds = mutableSetOf<String>()
            var droppedToolResultCount = 0
            for (msg in preAnchorRaw) {
                for (part in msg.contentParts) {
                    if (part is AgentContentPart.ToolResult && part.content.length > 1000) {
                        droppedToolIds.add(part.id)
                        droppedToolResultCount += 1
                    }
                }
            }

            val preAnchorPruned: MutableList<LLMMessage> = ArrayList(preAnchorRaw.size)
            for (msg in preAnchorRaw) {
                if (msg.contentParts.isEmpty()) {
                    // Plain text-only message — nothing to prune.
                    preAnchorPruned.add(msg)
                    continue
                }
                val kept = msg.contentParts.filter { part ->
                    when (part) {
                        is AgentContentPart.ToolUse -> !droppedToolIds.contains(part.id)
                        is AgentContentPart.ToolResult -> !droppedToolIds.contains(part.id)
                        else -> true
                    }
                }
                if (kept.isEmpty()) continue // skip empty shells
                preAnchorPruned.add(msg.copy(contentParts = kept))
            }

            if (droppedToolResultCount > 0) {
                AppLogger.info(TAG, "[CompactDiag] eAH v2 preAnchor prune: dropped $droppedToolResultCount toolResult(>1kc) + paired toolUse, ${preAnchorRaw.size - preAnchorPruned.size} messages emptied; pruned slice=${preAnchorPruned.size}")
            }

            // ROLE ALIGNMENT: the API requires the first message to be `user`.
            // After clamp (cap may land on assistant) and after prune (the
            // head user may have been emptied), peel any leading non-user
            // messages so preAnchor starts on a user turn.
            while (preAnchorPruned.isNotEmpty() && preAnchorPruned.first().role != LLMMessage.Role.USER) {
                preAnchorPruned.removeAt(0)
            }

            val postAnchor = if (anchorIdx + 1 < history.size) {
                history.subList(anchorIdx + 1, history.size)
            } else {
                emptyList()
            }
            // [T-ctx-warmup-fit] Warm-up turns are optional context — the summary
            // covers them. Drop them oldest-first when keeping them all would
            // leave the request over the compact line (see trimWarmUpToFit).
            // Decided ONCE per marker, then reused: re-deciding every request
            // slid the warm-up window one turn per message (measured on the
            // iOS twin), changing the request prefix every turn and defeating
            // prompt caching. Fixed per marker, the prefix is stable, the
            // request grows normally, and compaction fires at the line.
            // [T-ctx-warmup-trim-undecided] Cache only a REAL decision. When no
            // budget could be computed yet (no entry, unknown window, fixed
            // tokens not seeded) the trim passes the warm-up through unchanged;
            // caching drop=0 then would pin "keep everything" for this marker
            // forever, even once the budget is known and says it does not fit.
            val warmUp = compaction.cachedWarmUpDrop(marker.id)?.let { drop ->
                trace?.warmUp = WarmUpDecision.CACHED
                preAnchorPruned.drop(minOf(drop, preAnchorPruned.size))
            } ?: trimWarmUpToFit(preAnchorPruned, postAnchor, summaryWrappedText, compaction.warmUpBudget).let { trim ->
                trace?.warmUp = if (trim.decided) WarmUpDecision.DECIDED else WarmUpDecision.UNDECIDED
                if (trim.decided) compaction.recordWarmUpDrop(marker.id, preAnchorPruned.size - trim.kept.size)
                trim.kept
            }
            trace?.apply { preAnchorSent = preAnchorPruned.size; warmUpSent = warmUp.size; postAnchorCount = postAnchor.size }
            // Step 2 & 3: copy the lookback window (post-prune, trimmed to fit),
            // then splice in the summary as parts[0] of the first post-anchor user msg.
            val result = mutableListOf<LLMMessage>()
            result.addAll(warmUp)

            // DIAG: explain how the slice was sized using post-prune /
            // post-alignment counts so the log reflects what actually
            // reaches the model.
            val preAnchorRawCount = maxOf(0, anchorIdx - priorIdx + 1)
            val priorIdxSource =
                if (priorIdxResolved == null) "fallback=empty(<$keepN user-text turns before anchor or cap hit)"
                else "userTextWalkBack(N=$keepN)"
            AppLogger.info(TAG, "[CompactDiag] eAH v2 slice: priorIdx=$priorIdx anchorIdx=$anchorIdx agentHistory.size=${history.size} → preAnchorRaw=$preAnchorRawCount preAnchorSent=${preAnchorPruned.size} postAnchor=${postAnchor.size} summaryChars=${summary.length} priorIdxSource=$priorIdxSource markerId=${marker.id.take(8)}")

            val firstUserOffset = postAnchor.indexOfFirst { it.role == LLMMessage.Role.USER }
            if (firstUserOffset >= 0) {
                if (firstUserOffset > 0) {
                    result.addAll(postAnchor.subList(0, firstUserOffset))
                }
                val target = postAnchor[firstUserOffset]
                // Prepend `<context-summary>...` to the user turn.
                //
                // [T-android-compact-summary-dropped] `content` alone is NOT
                // enough. Every persisted message carries contentParts (its
                // partsJson round-trips into a Text part), and the provider
                // serializers prefer parts when they exist — the Responses
                // API builder emits `textParts.joinToString("")` for a user
                // turn and never reads `msg.content`. So injecting into
                // `content` only meant the summary was assembled, logged
                // (summaryChars=734 in CompactDiag) and then silently dropped
                // on the way to the wire: the model got neither the compacted
                // detail nor the summary standing in for it. Measured on
                // device — the post-compact request carried 27 rows exactly as
                // the slice log predicted, with no `<context-summary>`
                // anywhere in the body.
                //
                // Update BOTH representations so the summary survives whichever
                // one a given provider reads.
                // [T-404-summary-after-tool-results] A tool-result carrier gets the
                // summary AFTER its tool results. Prepending it made the request
                // `[tool_use] | [text(summary), tool_result]`: Anthropic and Gemini
                // require the result to come right after its call (#404). Every
                // other turn is untouched.
                val lastToolResultIdx = target.contentParts.indexOfLast { it is AgentContentPart.ToolResult }
                val isToolResultCarrier = lastToolResultIdx >= 0
                val injectedParts = if (target.contentParts.isEmpty()) {
                    target.contentParts
                } else if (isToolResultCarrier) {
                    target.contentParts.subList(0, lastToolResultIdx + 1) +
                        AgentContentPart.Text(summaryWrappedText) +
                        target.contentParts.subList(lastToolResultIdx + 1, target.contentParts.size)
                } else {
                    val firstTextIdx = target.contentParts.indexOfFirst { it is AgentContentPart.Text }
                    if (firstTextIdx < 0) {
                        // No text part to prepend onto (image/tool-only turn):
                        // add one at the front rather than editing a non-text
                        // part, so nothing already there is disturbed.
                        listOf(AgentContentPart.Text(summaryWrappedText)) + target.contentParts
                    } else {
                        target.contentParts.mapIndexed { i, part ->
                            if (i != firstTextIdx || part !is AgentContentPart.Text) part
                            else AgentContentPart.Text(summaryWrappedText + "\n\n" + part.text)
                        }
                    }
                }
                val injected = target.copy(
                    content = if (!isToolResultCarrier) summaryWrappedText + "\n\n" + target.content
                    else if (target.content.isEmpty()) summaryWrappedText
                    else target.content + "\n\n" + summaryWrappedText,
                    contentParts = injectedParts,
                )
                trace?.apply {
                    injectedAt = result.size
                    mode = when {
                        target.contentParts.isEmpty() -> CompactionMode.V2_CONTENT_ONLY
                        isToolResultCarrier -> CompactionMode.V2_APPENDED_AFTER_TOOL_RESULTS
                        target.contentParts.none { it is AgentContentPart.Text } -> CompactionMode.V2_NEW_LEADING_TEXT
                        else -> CompactionMode.V2_PREPENDED_TO_TEXT
                    }
                }
                result.add(injected)
                if (firstUserOffset + 1 < postAnchor.size) {
                    result.addAll(postAnchor.subList(firstUserOffset + 1, postAnchor.size))
                }
            } else {
                // Rare: no user message after anchor. Append everything
                // post-anchor (typically empty) then a standalone summary
                // user turn. Safe — no later user follows it to break
                // alternation.
                result.addAll(postAnchor)
                trace?.apply { injectedAt = result.size; mode = CompactionMode.V2_STANDALONE }
                result.add(LLMMessage(role = LLMMessage.Role.USER, content = summaryWrappedText))
            }
            return result
        }

        // ─── v1 (legacy) markers ──────────────────────────────────────
        //
        // Original behavior preserved unchanged so old markers keep
        // rendering / sending data the same way they always did.
        val summaryHead = LLMMessage(role = LLMMessage.Role.USER, content = summaryWrappedText)
        val firstKeptId = (marker.firstKeptMessageId?.takeIf { it.isNotEmpty() })
            ?: (marker.boundaryMessageId?.takeIf { it.isNotEmpty() })

        if (firstKeptId != null) {
            val keepStart = history.indexOfFirst { it.dbMessageId == firstKeptId }
            if (keepStart >= 0) {
                trace?.apply { injectedAt = 0; mode = CompactionMode.V1_HEAD }
                return buildList(history.size - keepStart + 1) {
                    add(summaryHead)
                    addAll(history.subList(keepStart, history.size))
                }
            }
            // Fall through to safety net.
        } else {
            val lcmId = marker.lastCompactedMessageId?.takeIf { it.isNotEmpty() }
            val lcmIdx = lcmId?.let { id ->
                history.indexOfLast { it.dbMessageId == id }
            } ?: -1
            val postCompactStart = lcmIdx + 1
            trace?.apply { injectedAt = 0; mode = CompactionMode.V1_HEAD }
            return buildList(history.size - postCompactStart + 1) {
                add(summaryHead)
                if (postCompactStart < history.size) {
                    addAll(history.subList(postCompactStart, history.size))
                }
            }
        }

        trace?.mode = CompactionMode.V1_UNRESOLVED
        Log.w(TAG, "[Compact] effectiveAgentHistory: marker ${marker.id.take(8)} unresolvable in agentHistory (size=${history.size}); returning full history")
        return history.toList()
    }

    /** Stage 2 (was ChatViewModel.dropOrphanedToolParts; see the KDoc there). */
    fun dropOrphanedToolParts(history: List<LLMMessage>, sessionId: () -> String, trace: OrphanTrace? = null): List<LLMMessage> {
        // [T-android-responses-tool-id-normalize] Paired on ToolPairing.key,
        // not the raw id: the Responses path stores "call|fc" ids and a history
        // can hold both forms for one call, which raw ids called orphans.
        val toolUseIds = HashSet<String>()
        val toolResultIds = HashSet<String>()
        for (msg in history) {
            for (part in msg.contentParts) {
                when (part) {
                    is AgentContentPart.ToolUse -> toolUseIds.add(com.openminis.app.provider.ToolPairing.key(part.id))
                    is AgentContentPart.ToolResult -> toolResultIds.add(com.openminis.app.provider.ToolPairing.key(part.id))
                    else -> {}
                }
            }
        }
        val orphanedResults = toolResultIds - toolUseIds
        val orphanedUses = HashSet(toolUseIds - toolResultIds)

        // [T-android-compact-orphan-toolcall] IN-FLIGHT EXEMPTION (iOS
        // 5d346dc2e). The tool_uses in the FINAL assistant message are not
        // orphans while the loop sits between "model asked for tools" and
        // "results appended" — agentHistory legitimately looks unpaired for
        // that whole window (the assistant turn is appended at ~7500 and its
        // tool results only at ~7517). Any snapshot taken inside that gap would
        // otherwise carry fabricated "interrupted" results for tools that were
        // about to run normally, telling the model its tools had failed.
        // Trailing unanswered calls need no repair anyway: a request ending on
        // an assistant tool_use is exactly what the API expects mid-round.
        val last = history.lastOrNull()
        if (last != null && last.role == LLMMessage.Role.ASSISTANT) {
            for (part in last.contentParts) {
                if (part is AgentContentPart.ToolUse) orphanedUses.remove(com.openminis.app.provider.ToolPairing.key(part.id))
            }
        }

        if (orphanedResults.isEmpty() && orphanedUses.isEmpty()) return history
        trace?.apply { this.orphanedResults = orphanedResults.sorted(); this.orphanedUses = orphanedUses.sorted() }

        AppLogger.warning(
            TAG,
            // [T-android-orphan-toolcall-diag] (GH#352) Session id and the
            // roles carrying each orphan were missing, and both are what a
            // report like GH#352 needs: without the session id a log cannot be
            // tied to the conversation the user complains about, and without
            // the roles it is impossible to tell WHICH side lost its partner
            // (a dangling assistant tool_call is a different bug from a
            // stranded tool reply). ALL ids are listed, not a sample of three —
            // the case worth diagnosing is the one where a specific id repeats.
            "[CompactDiag] orphan tool parts in OUTGOING history — repairing. " +
                "session=${sessionId()} " +
                "orphanedOutputs=${orphanedResults.size} [${orphanedResults.sorted().joinToString(",")}] " +
                "orphanedCalls=${orphanedUses.size} [${orphanedUses.sorted().joinToString(",")}] " +
                "orphanRoles=[${orphanRoleSummary(history, orphanedResults, orphanedUses)}] " +
                "historyCount=${history.size}",
        )

        val cleaned = ArrayList<LLMMessage>(history.size)
        for (msg in history) {
            val kept = msg.contentParts.filter { part ->
                if (part is AgentContentPart.ToolResult) !orphanedResults.contains(com.openminis.app.provider.ToolPairing.key(part.id)) else true
            }
            // Only drop the message when it HAD parts and lost them all. A
            // plain text message legitimately carries no contentParts and must
            // survive untouched.
            if (kept.isEmpty() && msg.contentParts.isNotEmpty()) continue
            cleaned.add(if (kept.size == msg.contentParts.size) msg else msg.copy(contentParts = kept))

            // Follow an assistant turn holding orphaned calls with the
            // placeholder results it never got, so the pair is complete.
            if (msg.role != LLMMessage.Role.ASSISTANT) continue
            val unanswered = kept.filterIsInstance<AgentContentPart.ToolUse>()
                .filter { orphanedUses.contains(com.openminis.app.provider.ToolPairing.key(it.id)) }
            if (unanswered.isNotEmpty()) {
                cleaned.add(
                    LLMMessage(
                        role = LLMMessage.Role.USER,
                        content = "",
                        contentParts = unanswered.map {
                            AgentContentPart.ToolResult(
                                id = it.id,
                                name = it.name,
                                content = "Tool execution was interrupted by an unexpected error.",
                                isError = true,
                            )
                        },
                    ),
                )
            }
        }
        return cleaned
    }

    /**
     * [T-android-orphan-toolcall-diag] (GH#352) `role:id` for every orphan, so
     * a log alone says which side of the pairing broke.
     */
    private fun orphanRoleSummary(
        history: List<LLMMessage>,
        orphanedResults: Set<String>,
        orphanedUses: Set<String>,
    ): String {
        val out = mutableListOf<String>()
        for (msg in history) {
            for (part in msg.contentParts) {
                val id = when (part) {
                    is AgentContentPart.ToolUse -> part.id.takeIf { com.openminis.app.provider.ToolPairing.key(it) in orphanedUses }
                    is AgentContentPart.ToolResult -> part.id.takeIf { com.openminis.app.provider.ToolPairing.key(it) in orphanedResults }
                    else -> null
                } ?: continue
                out += "${msg.role}:$id"
            }
        }
        return out.joinToString(",")
    }

    /**
     * Result of a bounded walk-back. `priorIdx` is the agentHistory index
     * the caller should use as the start of preAnchor; `null` means even
     * the first user turn including anchor would exceed `maxMessages`, so
     * preAnchor should be empty.
     *
     * Mirrors iOS `WalkBackResult` in AIChatViewModel.swift (8b76cd74).
     */
    data class WalkBackResult(
        val priorIdx: Int?,
        val userTextTurnsFound: Int,
        val messageCount: Int,
        /** "userTextTargetMet" | "messageCapWouldExceed" | "reachedStart" | "invalidAnchor" */
        val stopReason: String,
    )

    /** Was ChatViewModel.walkBackUserTurnsBounded (see the KDoc there), over [history]. */
    fun walkBackUserTurnsBounded(
        history: List<LLMMessage>,
        anchorIdx: Int,
        maxUserTextTurns: Int,
        maxMessages: Int,
    ): WalkBackResult {
        if (anchorIdx < 0 || anchorIdx >= history.size) {
            return WalkBackResult(null, 0, 0, "invalidAnchor")
        }
        var acceptedPriorIdx: Int? = null
        var acceptedUserTextTurns = 0
        var acceptedMessageCount = 0

        var i = anchorIdx
        while (i >= 0) {
            val msg = history[i]
            if (msg.role != LLMMessage.Role.USER) {
                i -= 1
                continue
            }
            // [T-android-compact-orphan-toolcall] A user message CARRYING a
            // tool result is the second half of a round, not the start of one.
            // This walk-back's whole premise is that `role == USER` marks a
            // round boundary — but tool results are themselves persisted as
            // USER messages (see the agentHistory.add at the end of the tool
            // dispatch loop), so stopping on one cuts between an assistant's
            // tool_use and its own tool_result. The call is then discarded with
            // pre-history while the result survives in preAnchor and goes out
            // alone, which every OpenAI-compatible provider answers with
            //     400 No tool call found for function call output with call_id …
            // and, since the slice is recomputed identically on every retry and
            // fallback, the session wedges permanently. Port of iOS c7f6a299e.
            if (msg.contentParts.any { it is AgentContentPart.ToolResult }) {
                i -= 1
                continue
            }
            val candidateMessageCount = anchorIdx - i + 1
            if (candidateMessageCount > maxMessages) {
                return WalkBackResult(
                    priorIdx = acceptedPriorIdx,
                    userTextTurnsFound = acceptedUserTextTurns,
                    messageCount = acceptedMessageCount,
                    stopReason = "messageCapWouldExceed",
                )
            }
            // Accept this user as the new tentative priorIdx.
            acceptedPriorIdx = i
            acceptedMessageCount = candidateMessageCount
            // [T-ctx-trim-ladder] App-inserted notes (runtime <system-reminder>,
            // sub agent callbacks) are user-role but are not the user speaking:
            // they no longer use up one of the "recent user turns".
            if (isRealUserText(msg)) {
                acceptedUserTextTurns += 1
                if (acceptedUserTextTurns >= maxUserTextTurns) {
                    return WalkBackResult(
                        priorIdx = acceptedPriorIdx,
                        userTextTurnsFound = acceptedUserTextTurns,
                        messageCount = acceptedMessageCount,
                        stopReason = "userTextTargetMet",
                    )
                }
            }
            i -= 1
        }
        return WalkBackResult(
            priorIdx = acceptedPriorIdx,
            userTextTurnsFound = acceptedUserTextTurns,
            messageCount = acceptedMessageCount,
            stopReason = "reachedStart",
        )
    }

    /**
     * [T-ctx-warmup-fit] (was ChatViewModel.trimWarmUpToFit) Trim a compaction's warm-up turns so the request fits
     * under the compact line. Mirrors iOS `trimWarmUpToFit`.
     *
     * A compaction keeps the last few user turns before its anchor as warm-up.
     * When those turns are large, or the model's tokenizer is denser than the
     * one the session ran on, summary + warm-up can still be over the line;
     * every later compaction keeps the same warm-up, so the session can never
     * continue on that model (measured on device with a 1.8x-denser model:
     * compacted and still at 100% of the window). Only runs over budget, so a
     * normal compaction's request and prompt-cache prefix are unchanged. Drops
     * whole user-TEXT turns oldest-first (tool results are USER messages too,
     * and cutting between a call and its result would orphan it), in
     * raw-estimate units so it cannot recurse into the measurement.
     */
    fun trimWarmUpToFit(warmUp: List<LLMMessage>, rest: List<LLMMessage>, summaryText: String, warmUpBudget: () -> Int?): WarmUpTrim {
        if (warmUp.isEmpty()) return WarmUpTrim(warmUp, decided = true)
        // [T-ctx-warmup-trim-undecided] No entry / unknown window / fixed
        // tokens not yet seeded: there is no budget to judge against, so the
        // warm-up passes through UNDECIDED and the caller must not cache it.
        val budget = warmUpBudget() ?: return WarmUpTrim(warmUp, decided = false)
        val restTokens = ContextSizeMeter.estimateTokens(rest) + ContextSizeMeter.estimateTokens(summaryText)
        if (ContextSizeMeter.estimateTokens(warmUp) + restTokens < budget) return WarmUpTrim(warmUp, decided = true)
        val drop = ContextSizeMeter.warmUpDrop(
            sizes = warmUp.map { ContextSizeMeter.estimateTokens(listOf(it)) },
            startsTurn = warmUp.map { m -> m.role == LLMMessage.Role.USER && m.contentParts.none { it is AgentContentPart.ToolResult } },
            restTokens = restTokens,
            budget = budget,
        )
        AppLogger.info(TAG, "[CtxMeter] warmup trimmed to fit: kept ${warmUp.size - drop}/${warmUp.size} message(s) (budget=$budget raw tokens)")
        return WarmUpTrim(warmUp.drop(drop), decided = true)
    }

    /** Stage 4 (was ChatViewModel.auditOutgoingPayload; see the KDoc there). Logs only, returns [messages]. */
    fun auditOutgoingPayload(messages: List<LLMMessage>, contextWindowTokens: () -> Int?, findings: MutableList<PayloadFinding>? = null): List<LLMMessage> {
        val window = contextWindowTokens() ?: 0
        for ((msgIdx, msg) in messages.withIndex()) {
            for (part in msg.contentParts) {
                val (bytes, estTokens, kind, id) = when (part) {
                    is AgentContentPart.ImageData ->
                        // Base64 is what actually leaves the device, so measure
                        // that, not the raw byte count.
                        Quad(base64Size(part.data.size), BPETokenizer.countImageTokens(part.data), "image", null)
                    is AgentContentPart.ToolResult -> {
                        val imgBytes = part.imageData?.size ?: 0
                        Quad(
                            part.content.length + base64Size(imgBytes),
                            BPETokenizer.countTokens(part.content) +
                                (part.imageData?.let { BPETokenizer.countImageTokens(it) } ?: 0),
                            "tool_result",
                            part.id,
                        )
                    }
                    is AgentContentPart.Text ->
                        Quad(part.text.length, BPETokenizer.countTokens(part.text), "text", null)
                    is AgentContentPart.ToolUse -> {
                        val raw = part.input.toString()
                        Quad(raw.length, BPETokenizer.countTokens(raw), "tool_use", part.id)
                    }
                }
                val finding = PayloadSizeAudit.audit(bytes, estTokens, window)
                if (!finding.suspicious && !finding.dangerous) continue
                findings?.add(PayloadFinding(msgIdx, kind, id, finding))
                AppLogger.warning(
                    TAG,
                    "[PayloadAudit] GH#352 oversized part msgIdx=$msgIdx role=${msg.role} " +
                        "kind=$kind id=${id ?: "-"} bytes=${finding.bytes} " +
                        "estTokens=${finding.estimatedTokens} bytesPerToken=${finding.bytesPerToken} " +
                        "window=$window suspicious=${finding.suspicious} dangerous=${finding.dangerous}" +
                        if (finding.dangerous) {
                            " — this part alone could exhaust the window if measured as text; " +
                                "if the provider now 400s on context length the self-heal path " +
                                "([T-android-context-overflow-selfheal]) will offload it."
                        } else "",
                )
            }
        }
        return messages
    }
}
