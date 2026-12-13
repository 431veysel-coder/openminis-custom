// allow-touch: 2026-12-11
// NEDEN: p17 — sıkıştırma akışının sabit 120 sn boşta sınırını kullanıcı ayarına bağlamak (compactIdleTimeoutMs).
// DAYANAK: ölçüm — ResponseIdleTimeoutSetting yalnız ana akışta okunuyordu; sıkıştırma 120 sn'de düşüyordu.
// DOĞRULAMA: DENETLENEBİLİR: yerel tip denetimi 122 dosya / YENİ 0; ayrıca kapi.py ortak.
// SINIR: yalnız 1 yardımcı fonksiyon + 1 çağrı satırı (22 satır); başka davranış aynı.
package com.openminis.app.ui.chat

// allow-touch: 2026-12-10
// NEDEN: p7 — koşu-sonu kenarında `PostRunCompact.decide` çağrısı (görev sonrası
//   bağlam temizliği). Kural data/PostRunCompact.kt'de; burada 15 satırlık kablolama.
// DAYANAK: tek "koşu bitti" kenarı (isStreaming düşüşü) — 10 ayrı
//   `_isStreaming.value = false` noktası yerine buradan geçiliyor.
// DOĞRULAMA: yerel-tip-denetim 122 dosya / 496 hata / YENİ 0 (117 sn).
// SINIR: yalnız ekleme; mevcut satır silinmedi, akış değişmedi (ayar varsayılan kapalı).

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.compose.foundation.lazy.LazyListState
import com.openminis.app.agent.Level
import com.openminis.app.agent.ToolLoopDetector
import com.openminis.app.browser.BrowserActionInput
import com.openminis.app.browser.BrowserTabPool
import com.openminis.app.data.db.MessageEntity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.outlined.Build
import com.openminis.app.data.BPETokenizer
import com.openminis.app.data.ContextOffload
import com.openminis.app.data.ContextOverflowGuard
import com.openminis.app.data.ContextPolicy
import com.openminis.app.data.ContextSizeMeter
import com.openminis.app.data.PayloadSizeAudit
import com.openminis.app.logging.AppLogger
import com.openminis.app.data.FileMentionIndex
import com.openminis.app.data.db.CompactMarkerEntity
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.LLMError
import com.openminis.app.data.ToolResultOffload
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.LLMStreamChunk
import com.openminis.app.data.model.LLMUsage
import com.openminis.app.data.model.ModelGroup
import com.openminis.app.data.model.RoutingStrategy
import com.openminis.app.data.model.hasImageInput
import com.openminis.app.data.model.ThinkingLevel
import com.openminis.app.R
import com.openminis.app.data.repository.ChatRepository
import com.openminis.app.data.repository.MemoryRepository
import com.openminis.app.data.repository.ProviderRepository
import com.openminis.app.provider.DsmlLeak
import com.openminis.app.provider.ImageBudget
import com.openminis.app.provider.LLMProvider
import com.openminis.app.provider.ProviderFactory
import com.openminis.app.provider.catalogMaxThinkingLevel
import com.openminis.app.provider.withIdleTimeout
import com.openminis.app.provider.effectiveMaxThinkingLevel
import com.openminis.app.agent.shell.BashismDetector
import com.openminis.app.agent.shell.BashismReminder
import com.openminis.app.agent.shell.OnDemandBash
import com.openminis.app.agent.handoff.HandoffPlan
import com.openminis.app.agent.handoff.HandoffStore
import com.openminis.app.sandbox.ExecutionCoordinator
import com.openminis.app.sandbox.FsSpace
import com.openminis.app.sandbox.ShellExitCode
import com.openminis.app.terminal.MinisOpenUrlBroker
import com.openminis.app.terminal.MinisUrlMarker
import com.openminis.app.tools.AgentTools
import com.openminis.app.tools.FileEditTool
import com.openminis.app.tools.FileReadTool
import com.openminis.app.tools.FileWriteTool
import com.openminis.app.tools.MemoryTools
import com.openminis.app.tools.BatchToolOrder
import com.openminis.app.tools.ReadImageTool
import com.openminis.app.tools.ToolExecutionResult
import com.openminis.app.service.SessionActivityTracker
import com.openminis.app.service.SessionConcurrencyManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.json.JSONObject

// [T-android-split-chat] StreamingDelta / ChatMessage / QueuedPrompt /
// ToolBlockStatus / SlashCommand / AssistantBlock moved verbatim to ChatModels.kt.

class ChatViewModel(
    internal val sessionId: String,
    internal val chatRepository: ChatRepository,
    internal val providerRepository: ProviderRepository,
    internal val context: Context,
    val memoryRepository: MemoryRepository? = null,
    val skillRepository: com.openminis.app.data.repository.SkillRepository? = null,
    val mcpRepository: com.openminis.app.data.repository.MCPRepository? = null,
) : ViewModel() {

    companion object {
        /**
         * [37065] Token ceiling for a peer's answer to `ask_teammate`.
         *
         * Three hundred, not four thousand: the contract in the tool description
         * is "at most five sentences", and a peer that writes an essay has stopped
         * being a colleague asked a question and become a second research pass
         * that nobody budgeted for.
         */
        private const val PEER_ANSWER_MAX_TOKENS = 300

        /** [T-stop-choice] Tools that never run a shell command: stopping only them leaves the shells alone. */
        private val SHELL_FREE_TOOLS = setOf(
            com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME,
            com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME,
        )

        /**
         * [T-fallback-respects-user-switch] Whether a mid-turn group fallback may
         * adopt its new member as the SESSION binding: only while the class-level
         * provider is still the one the loop started from (identity, not model id —
         * the user re-picking an entry builds a new provider). Otherwise the user
         * chose a model while the turn ran and that choice wins.
         */
        internal fun fallbackMayRebindSession(classProviderNow: Any?, classProviderAtSend: Any?): Boolean =
            classProviderNow === classProviderAtSend

        /**
         * [T-android-switch-model-next-request] Whether the loop should adopt
         * the user's pick now: a switch is pending and the picker has already
         * put a different provider in place. Kept pending while the picker has
         * not rebound yet, so a head that runs between the flag and the rebind
         * does not lose the switch.
         */
        internal fun modelSwitchToApply(pending: Boolean, chosen: Any?, loopProvider: Any?): Boolean =
            pending && chosen != null && chosen !== loopProvider

        /**
         * [T-android-concurrent-tools] Ceiling on tool calls executed at once
         * within one assistant turn.
         *
         * iOS uses 10 (AIChatViewModel+ConcurrentTools.maxConcurrentTools) and
         * this matches it deliberately, so a turn behaves the same on both
         * platforms. The number is not about the model — providers rarely emit
         * more than a handful — but about the device: each shell_execute forks
         * a PRoot process and each browser_use drives a WebView with its own
         * renderer, and a phone's scheduler starts thrashing well before an
         * unbounded fan-out would finish. Calls past the ceiling wait for a
         * permit and run as slots free, so nothing is dropped or reordered.
         */
        const val MAX_CONCURRENT_TOOLS = 10

        /** [T-android-parity-fixes] Ceiling on shell_execute `timeout`, stated
         *  in the tool schema (AgentTools.shellExecuteDefinition). */
        const val SHELL_TIMEOUT_MAX_SEC = 3600
        internal const val TAG = "ChatViewModel"

        // ── [T-android-compact-runaway] Compaction budgets ──────────────
        //
        // Compaction had no ceiling of any kind. Its only time bound was the
        // provider's OkHttp readTimeout (10 minutes on every provider), and
        // the split-retry path could issue up to 1+2+4+8 = 15 SEQUENTIAL leaf
        // calls before depth 3 stopped it. Slow-but-not-timing-out calls (a
        // rate-limited or queued model at ~80s each) therefore added up to
        // roughly 20 minutes of apparent hang — which matches the report.
        //
        // Three independent ceilings now bound it, because each catches a case
        // the others miss: the call budget stops fan-out, the wall-clock
        // timeout stops slow-but-few calls, and the existing depth cap stops
        // recursion.

        /**
         * Leaf LLM calls one compaction may issue in total, across every
         * segment. The depth-3 cap alone permits 15; this cuts the worst case
         * to a third of that while still allowing a full first split (1+2) plus
         * one deeper rescue.
         */
        internal const val MAX_COMPACT_LLM_CALLS = 6

        /**
         * [T-compact-idle-timeout] How long compaction may go WITHOUT receiving
         * any new stream data before it is declared stuck.
         *
         * This replaced a total-elapsed budget, which was measuring the wrong
         * thing. A healthy stream that is merely long looks identical to a hung
         * one under a wall-clock cap: the reported run was cancelled at 150s
         * having received 7,488 SSE events and 19,459 characters at ~40 tok/s —
         * data was flowing the entire time, and the only thing "wrong" was that
         * the transcript was big. Under an idle timer that run completes,
         * because the gap between consecutive deltas never approached this
         * value.
         *
         * Sized to sit under the providers' 10-minute socket readTimeout, so a
         * genuinely dead connection is reported by us — with the lock released
         * and a message the user can act on — rather than surfacing as a raw
         * socket error minutes later.
         */
        internal const val COMPACT_IDLE_TIMEOUT_MS = 120_000L

        /**
         * Absolute ceiling on one compaction run, idle timer notwithstanding.
         *
         * This is a backstop for the pathological cases an idle timer cannot
         * see — a model looping forever, or an unbounded response — where data
         * keeps arriving and so the idle timer keeps resetting, legitimately,
         * forever. It is deliberately generous: it must never be the limit that
         * decides a normal slow compaction's fate, or we are back to the bug
         * this change fixes. [COMPACT_IDLE_TIMEOUT_MS] is the working limit;
         * this one should effectively never fire.
         */
        internal const val COMPACT_MAX_TOTAL_MS = 900_000L

        /**
         * [T-compact-idle-timeout] Raised when a compaction stream goes quiet
         * for longer than [COMPACT_IDLE_TIMEOUT_MS].
         *
         * Deliberately NOT a TimeoutCancellationException. That type extends
         * CancellationException, which coroutines read as "this scope is
         * shutting down normally" — thrown from inside a flow it is
         * indistinguishable from the user pressing Cancel, and the splitter's
         * `catch (e: CancellationException) { throw e }` arm would re-throw it
         * before any retry logic saw it, while the outer handler would report a
         * silent cancel instead of a timeout. As a plain Exception it travels
         * the normal error path and can be classified like any other failure.
         */
        internal class CompactIdleTimeoutException(message: String) : Exception(message)

        /**
         * Should a failed summary attempt be retried by splitting the input in
         * half? Pure predicate, in the companion so it is testable without an
         * Android-bound ViewModel; [isSegmentRetryableError] delegates here.
         *
         * Splitting only helps when the failure was caused by the SIZE of the
         * request. Unclassified errors still split — an over-length refusal
         * arrives as an untyped ProviderError on most providers, and a summary
         * built from halves beats no summary — but the classes known to be
         * size-independent are excluded, because for those a split turns one
         * failure into up to 15 sequential slow calls. That amplification is
         * what produced the 15-20 minute apparent hang.
         */
        /**
         * [OpenMinis#377] Does this provider error say "I refuse this PARAMETER"
         * rather than "this payload is too big"?
         *
         * Only ever used to STOP a retry, so it is deliberately conservative: any
         * hint of an over-length problem disqualifies it, and an unrecognised
         * message falls through to splitting as before.
         */
        internal fun looksLikeParameterRejection(error: LLMError.ProviderError): Boolean {
            val msg = error.message?.lowercase() ?: return false
            // Any whiff of a size problem → not ours, keep splitting.
            val sizeMarkers = listOf(
                "context_length", "context length", "too long", "too large",
                "maximum context", "max_tokens", "token limit", "exceeds",
                "reduce the length", "payload",
            )
            if (sizeMarkers.any { msg.contains(it) }) return false
            // A named request parameter the endpoint will not accept. The reported
            // case: "reasoning.effort: 'none' is not supported".
            val paramMarkers = listOf(
                "is not supported", "unsupported parameter", "unsupported value",
                "invalid_request_error", "invalid parameter", "unrecognized request argument",
                "does not support parameter", "extra_forbidden",
            )
            return paramMarkers.any { msg.contains(it) }
        }

        internal fun shouldSplitOnError(error: Throwable): Boolean {
            if (error is CancellationException) return false
            // [T-compact-idle-timeout] A stream that went silent proves nothing
            // about payload size — the request was accepted and was streaming
            // until the connection died. Splitting would issue two more calls
            // into the same broken pipe and spend the call budget discovering
            // that twice.
            if (error is CompactIdleTimeoutException) return false
            if (error is LLMError) {
                return when (error) {
                    // Never worth a smaller payload:
                    //  - Cancelled: the user stopped it; retrying fights that.
                    //  - NetworkError: never reached a model, size is irrelevant.
                    //  - RateLimited (429): refusing on quota, not length —
                    //    halving just doubles the rejected calls under backoff.
                    //  - TransientError (5xx): server-side fault, payload
                    //    independent; retrying smaller multiplies the outage.
                    //  - InvalidApiKey: auth, not size.
                    //  - CertificateError: the handshake was refused before any
                    //    payload was sent ([T-android-tls-trust-error]).
                    is LLMError.Cancelled,
                    is LLMError.NetworkError,
                    is LLMError.CertificateError,
                    is LLMError.RateLimited,
                    is LLMError.TransientError,
                    is LLMError.InvalidApiKey,
                    -> false
                    // [OpenMinis#377] A 4xx that REJECTS THE REQUEST SHAPE cannot be
                    // fixed by sending less of it. Reported as a compaction that halved
                    // 963 → 481 → 240 → 120 messages and failed four times on one
                    // unchanged parameter (`reasoning.effort:"none"` on a model that does
                    // not accept it), spending the call budget and minutes of wall clock
                    // before surfacing.
                    //
                    // NOT keyed on the status code alone, which was the first attempt and
                    // is wrong: over-length refusals are ALSO HTTP 400
                    // (`context_length_exceeded` on OpenAI, and the providers attach
                    // `httpStatus = 400` to them), so a blanket 4xx block would disable
                    // splitting for the exact case it exists to serve.
                    //
                    // Keyed instead on the two things that distinguish a parameter
                    // rejection from a size rejection, both checked on the message:
                    //  - it names a REQUEST PARAMETER as unsupported/invalid, and
                    //  - it does NOT carry any of the over-length markers.
                    // The negative half matters more than the positive one: this
                    // function's history is that enumerating how each vendor words an
                    // over-length refusal was provably incomplete (OpenMinis#133), so
                    // anything that looks even slightly like a size problem keeps
                    // splitting. The burden of proof stays on NOT retrying.
                    is LLMError.ProviderError -> !looksLikeParameterRejection(error)
                    else -> true
                }
            }
            // Raw OkHttp/socket failures are the Android equivalent of iOS's
            // NSURLErrorDomain bail-out: offline / DNS / TLS / timeout, all
            // payload-size independent.
            if (error is java.io.IOException) return false
            return true
        }

        /**
         * [T-android-offload-warmup-scan] The index mapping behind
         * offloadWarmUpScanPlan, pure for tests: of history from priorIdx to anchorIdx,
         * the raw indices effectiveAgentHistoryUncounted sends (tool results
         * over 1000 chars and their calls pruned, text-only messages kept,
         * emptied messages dropped, leading non-user peeled, then the first
         * `drop` removed when the per-marker trim is decided), and the pruned ids.
         */
        internal fun warmUpScanIndices(
            history: List<LLMMessage>,
            priorIdx: Int,
            anchorIdx: Int,
            drop: Int?,
        ): Pair<List<Int>, Set<String>> {
            if (priorIdx < 0 || priorIdx > anchorIdx || anchorIdx >= history.size) return emptyList<Int>() to emptySet()
            val pruned = HashSet<String>()
            for (i in priorIdx..anchorIdx) {
                for (part in history[i].contentParts) {
                    if (part is AgentContentPart.ToolResult && part.content.length > 1000) pruned.add(part.id)
                }
            }
            val kept = ArrayList<Int>()
            for (i in priorIdx..anchorIdx) {
                val parts = history[i].contentParts
                val survives = parts.isEmpty() || parts.any { part ->
                    when (part) {
                        is AgentContentPart.ToolUse -> part.id !in pruned
                        is AgentContentPart.ToolResult -> part.id !in pruned
                        else -> true
                    }
                }
                if (survives) kept.add(i)
            }
            while (kept.isNotEmpty() && history[kept.first()].role != LLMMessage.Role.USER) kept.removeAt(0)
            val trimmed = drop?.let { kept.drop(minOf(it, kept.size)) } ?: kept
            return trimmed to pruned
        }

        /**
         * [T-android-append-to-input-eats-draft] Join the composer's current
         * [draft] with an appended [snippet]. Returns null when there is
         * nothing to append (the caller then leaves the draft untouched).
         *
         * Trims the incoming SNIPPET only. The old code called
         * `draft.trimEnd()` and assigned that trimmed copy back, so "Add to
         * input" silently rewrote the user's existing draft: a deliberate
         * trailing newline — a paragraph break they had just typed — was
         * swallowed and replaced by the separator space. The draft is the
         * user's own text and must come back byte-for-byte.
         *
         * The emptiness test still runs on a trimmed VIEW of the draft (a
         * whitespace-only draft counts as empty, rather than producing a
         * leading blank run), but that trimmed value drives the DECISION
         * only — it is never assigned back. Mirrors iOS `e6c0ace6a`.
         *
         * [T-android-append-to-input-fence] A snippet that opens or closes
         * with a code fence keeps the fence on its own line: a newline (not a
         * space) before an opening fence when the draft doesn't already end
         * in one, and a newline after a closing fence so further typing does
         * not land on the fence line and turn the block back into text.
         * Plain snippets are unchanged. Mirrors iOS `appendToInputText`
         * (44b465e11); `~~~` fences count too since the Android selection
         * returns raw markdown, which may use either.
         *
         * Pure and side-effect free so it can be unit-tested without an
         * Android runtime; see `AppendToInputTest`.
         */
        internal fun joinDraftWithSnippet(draft: String, snippet: String): String? {
            val cleaned = snippet.trim()
            if (cleaned.isEmpty()) return null
            val startsWithFence = cleaned.startsWith("```") || cleaned.startsWith("~~~")
            val tail = if (cleaned.endsWith("```") || cleaned.endsWith("~~~")) "\n" else " "
            if (draft.isBlank()) return cleaned + tail
            // Preserve the draft verbatim; only add a separator when it does
            // not already end in whitespace. A trailing newline is already a
            // separator, and adding a space after it would indent the new line.
            val separator = if (startsWithFence) {
                if (draft.endsWith("\n")) "" else "\n"
            } else {
                if (draft.last().isWhitespace()) "" else " "
            }
            return draft + separator + cleaned + tail
        }

        /**
         * [T-android-auto-grouping-injection] Strip the characters that would let
         * user-authored text escape its slot in the prompt's group list, then
         * bound the length.
         *
         * The list is rendered as `"name" — desc; "name2" — desc2`, so a quote,
         * bracket or semicolon inside a value can terminate the list early and the
         * remainder reads as instruction. Newlines do the same at the line level.
         * Collapses whitespace so a name padded with tabs/newlines can't blow the
         * budget either.
         *
         * Deliberately NOT escaping instead of stripping: the sanitized name has to
         * survive a round trip (the model echoes it back and we match it against
         * the real folder name), and an escape sequence would come back escaped.
         * Stripping keeps the value matchable — findFolderByName's trim +
         * case-fold absorbs the difference for every realistic group name.
         */
        /**
         * [T-user-ask-deferred] A user bubble never shows a <system-reminder>
         * note meant for the model (the deferred answer ends with one), the
         * same rule the reload path applies. A text that is ONLY such a note
         * stays as it is, so the rows that hide it keep recognising it.
         */
        internal fun userBubbleText(raw: String): String {
            if (!raw.contains("<system-reminder>", ignoreCase = true)) return raw
            return com.openminis.app.data.repository.InternalTags.stripSystemReminders(raw).ifBlank { raw }
        }

        internal fun promptSafe(raw: String, max: Int): String =
            raw.replace(Regex("[\"'\\[\\]{};\\\\]"), " ")
                // Unicode quote lookalikes: a model reads curly and CJK
                // brackets as quoting just as readily as ASCII, so leaving
                // them in re-opens the break-out the ASCII strip closes.
                .replace(Regex("[\\u2018\\u2019\\u201C\\u201D\\u300C\\u300D\\u300E\\u300F]"), " ")
                // Format/bidi controls (RLO, LRO, ZWJ...) — invisible in code
                // review, and they can reorder how the rendered line reads.
                .replace(Regex("\\p{Cf}"), "")
                // WHITESPACE: Kotlin Regex is java.util.regex WITHOUT
                // UNICODE_CHARACTER_CLASS, so plain \\s is only
                // [ \\t\\n\\x0B\\f\\r] — U+2028 LINE SEPARATOR, U+2029
                // PARAGRAPH SEPARATOR and U+0085 NEL slip through as REAL line
                // breaks, which is exactly the multi-line break-out this
                // sanitizer exists to stop. \\p{Z} additionally covers NBSP
                // (U+00A0) and the ideographic space, neither of which
                // Kotlin's trim() removes either.
                .replace(Regex("[\\s\\p{Z}\\u0085\\u2028\\u2029]+"), " ")
                .trim()
                .take(max)
                // Trim AGAIN after the cut: take() can leave a trailing space,
                // and the round-trip matcher compares trimmed values.
                .trim()

        // [T-preflight-tool-title-nonblocking] Fields kept in each tool's
        // `required` list (so the schema keeps nudging the model to emit them —
        // tool_title drives the live pill header) but which must NOT block the
        // call when absent: they carry no execution semantics, so rejecting the
        // whole call over a missing one is pure downside. Preflight skips these
        // when checking for missing required fields. Mirrors iOS
        // AIChatViewModel.preflightNonBlockingFields.
        private val PREFLIGHT_NON_BLOCKING_FIELDS = setOf("tool_title")

        /**
         * (tool name → field names) where an EMPTY STRING is a semantically
         * valid value and must not be treated as "missing".
         *
         * Distinct from [PREFLIGHT_NON_BLOCKING_FIELDS], which skips the
         * missing-field check entirely: these fields must still be PRESENT in
         * args — they are just allowed to hold "" as their content.
         *
         * The canonical case is `file_edit.new_string`, whose schema documents
         * "Use empty string to delete old_string". Blocking it broke a promised
         * deletion workflow and pushed the model into shell_execute + python
         * file-rewrite workarounds. Mirrors iOS
         * AIChatViewModel.preflightEmptyStringAllowedFields.
         * [T-preflight-empty-string-allowed]
         */
        private val PREFLIGHT_EMPTY_STRING_ALLOWED_FIELDS: Map<String, Set<String>> = mapOf(
            "file_edit" to setOf("new_string"),
        )

        /** True when "" is a legal value for this exact (tool, field) pair. */
        internal fun preflightEmptyStringAllowed(tool: String, field: String): Boolean =
            PREFLIGHT_EMPTY_STRING_ALLOWED_FIELDS[tool]?.contains(field) == true

        /**
         * Reject tool calls that have empty args or are missing required fields
         * BEFORE [executeTool] runs. Returns null when the call is well-formed,
         * or a human-readable reason string when it should be blocked.
         *
         * Driven off the canonical [AgentToolDefinition.required] list so the
         * validator never drifts from the schema published to the model. For
         * string fields we additionally require non-blank content — the model
         * occasionally emits `{"path": ""}` which passes the "key exists" check
         * but is just as broken as a missing key. We do NOT validate type beyond
         * string-emptiness here; richer schema checks (enum, regex, integer
         * range) belong in each tool's own helper because they need tool-specific
         * context.
         *
         * Mirror of iOS preflightValidateToolCall in AIChatViewModel.swift.
         *
         * Lives in the companion (and is `internal`) because it is PURE — it reads
         * only its parameters and companion constants — so unit tests can exercise
         * it without constructing a ChatViewModel and its dependency graph. Mirrors
         * the same `nonisolated static` move on iOS.
         */
        internal fun preflightValidateToolCallImpl(
            name: String,
            args: JSONObject,
            tools: List<AgentToolDefinition>,
        ): String? {
            // Unknown tool names go through to the existing `else` branch in
            // executeTool() which returns "Unknown tool: …". Preflight stays
            // silent so we don't double-fail.
            val toolDef = tools.firstOrNull { it.name == name } ?: return null
            // Required fields that actually gate execution (everything except the
            // non-blocking ones like tool_title — see PREFLIGHT_NON_BLOCKING_FIELDS).
            val enforced = toolDef.required.filter { it !in PREFLIGHT_NON_BLOCKING_FIELDS }
            // Empty args on a tool that requires anything → block. Gate on
            // `enforced` so a tool whose only required field is non-blocking isn't
            // rejected for empty args, and the message lists only real blockers.
            if (args.length() == 0 && enforced.isNotEmpty()) {
                return "Tool '$name' was called with empty arguments {} but requires: ${enforced.joinToString(", ")}."
            }
            val missing = mutableListOf<String>()
            for (field in enforced) {
                // Absent — or present as an explicit JSON null. org.json reports
                // has() == true for `{"x": null}` and opt() hands back
                // JSONObject.NULL, which is not a String, so a null previously
                // slipped through BOTH checks and reached the tool as a non-String
                // value. Both spellings are genuinely missing.
                if (!args.has(field) || args.isNull(field)) {
                    missing.add(field)
                    continue
                }
                val raw = args.opt(field)
                // Only the truly-empty literal "" is rejected — NOT whitespace.
                // The earlier `.trim().isEmpty()` over-rejected legitimate payloads,
                // most notably file_edit with `new_string: "\n"` (replace a block
                // with a newline) or `old_string: "  "` (match consecutive spaces).
                // Both are valid edits, neither is stream corruption.
                //
                // And even "" is legal for whitelisted (tool, field) pairs:
                // file_edit.new_string == "" is the documented "delete old_string"
                // form, not a missing value. [T-preflight-empty-string-allowed]
                if (raw is String && raw.isEmpty() &&
                    !preflightEmptyStringAllowed(name, field)
                ) {
                    missing.add(field)
                }
            }
            if (missing.isNotEmpty()) {
                return "Tool '$name' is missing required parameter(s): ${missing.joinToString(", ")}."
            }
            return null
        }
        // [T-android-stream-flush-dualpath] Newline fast-path thresholds (iOS parity).
        private const val NEWLINE_FLUSH_MIN_CHARS = 50
        private const val NEWLINE_FLUSH_MAX_LEN = 5_000
        // [T-android-larky-longsession-followup] see uiMessages / hasOlderMessages.
        /** Tail window size used by [uiMessages] when a session exceeds it. */
        const val INITIAL_VISIBLE_MESSAGE_CAP: Int = 200
        /** Each "load older" tap grows the cap by this many messages. */
        const val VISIBLE_MESSAGE_CAP_STEP: Int = 100
        /**
         * Sessions with this many or fewer messages bypass the windowing
         * machinery entirely — the derived `uiMessages` returns the same
         * list reference as `messages`, so Compose sees identity-equal
         * snapshots and the existing flat/stream pipeline is untouched.
         */
        const val LONG_SESSION_THRESHOLD: Int = 300
        // T258: tool block statuses with no committed tool_result. retryLast()
        // drops blocks in any of these states because they would orphan the
        // assistant tool_use entry on retry (the API rejects unmatched
        // tool_use_ids). SUCCESS / FAILED / TIMEOUT / CANCELLED all have a
        // matching tool_result row already persisted and survive the retry.
        private val IN_FLIGHT_TOOL_STATUSES = setOf(
            ToolBlockStatus.STREAMING,
            ToolBlockStatus.PENDING,
            ToolBlockStatus.RUNNING,
        )
        // T145 phase 1: dedicated tag so the streaming-state debug pipeline
        // can be filtered with `adb logcat -s Minis.ChatVMStream:D`.
        // Removed once the retry-state regression is rooted out.
        internal const val TAG_STREAM = "ChatVMStream"

        /**
         * Placeholder title a session carries until LLM title generation names
         * it. A SENTINEL, not a display string: `generateTitle`'s skip guard
         * tests for this exact value to decide whether a session still needs a
         * title, so it must not be localized and must not drift.
         *
         * Named because it was previously written out at five sites, and the
         * overlay now needs to recognise it to avoid showing "New Chat" as if
         * it were a task name.
         */
        const val UNTITLED_SESSION_TITLE = "New Chat"
        /**
         * Hard ceiling on agent loop iterations within a single user turn.
         * Backstop against runaway tool-call cycles that slip past
         * [ToolLoopDetector] (e.g. visited args/results vary just enough to
         * dodge the global circuit breaker). On reaching the limit the loop
         * finalizes as resumable — see runAgentLoop's tail and
         * [finalizeAtTurnLimit] — so the user gets an inline explanation +
         * Resume button rather than a silently stuck "thinking" indicator.
         * Mirrors iOS AIChatViewModel.maxAgentTurns; the value lives in
         * [com.openminis.app.agent.AgentLoopLimits] (500), shared with
         * HelperRunner.MAX_TURNS.
         */
        internal const val MAX_AGENT_TURNS = com.openminis.app.agent.AgentLoopLimits.MAX_AGENT_TURNS
        private const val MIN_MAX_TOKENS = 1024
        /**
         * Hard ceiling on max_tokens we ever send to a provider, regardless
         * of what the model itself claims. Some models advertise 128K+
         * output windows that in practice produce wandering, low-signal
         * responses and burn through context budget; cap so a single turn
         * can't run away. Mirrors iOS AIChatViewModel.globalMaxTokensCeiling.
         * [T-android-global-max-tokens-128k] Raised 64K → 128K (iOS 8a401ab6):
         * 64K clipped newer large-output models AND the number-budget thinking
         * tiers whose budget is carved out of max_tokens (Anthropic legacy
         * high/xhigh/max, Qwen thinking_budget — DashScope clamps it strictly
         * below max_completion_tokens). Raising only lifts the upper bound —
         * the value is still clamped by the model's own maxOutputTokens and
         * the remaining context window in dynamicMaxTokens().
         */
        private const val GLOBAL_MAX_TOKENS_CEILING = 128_000
        /**
         * Sentinel prefix on synthetic tool_result output marking
         * user-cancelled calls. Aligned with iOS
         * AIChatViewModel.swift:5163 so a session sync'd between
         * platforms shows the same `<system-reminder>…` text the model
         * sees on the next API call (rather than "[cancelled by user]"
         * which iOS would treat as opaque tool output).
         */
        const val CANCELLED_MARKER =
            "<system-reminder>The user cancelled this operation. The returned result may be incomplete.</system-reminder>"

        /**
         * Pre-T13 cancelled marker. Kept only so [toLLMMessage]'s
         * tool-block restore can still recognise rows persisted by
         * earlier app versions and surface them as CANCELLED instead
         * of FAILED. Never emitted by this version.
         */
        private const val LEGACY_CANCELLED_MARKER = "[cancelled by user]"
        /**
         * Number of recent user-text turns kept verbatim as inference anchors when
         * compactAll runs. The summary stands in for everything older; the LLM
         * still sees the last N user-text turns + their assistant replies + tool
         * I/O so it can answer follow-ups that need verbatim detail rather than
         * the summary's distilled form. Mirrors iOS `compactKeepRecentUserTurns`.
         */
        private const val COMPACT_KEEP_RECENT_USER_TURNS = 3
        /// Max per-tool-call retained `accumulated` JSON snapshots from
        /// `ToolInputDelta`. Drained on preflight failure for diagnosis.
        internal const val TOOL_INPUT_CHUNK_RING_MAX = 10
        /**
         * Auto-retry backoff schedule (seconds). Mirrors iOS retryDelays, scaled to task spec: 1s → 2s → 4s.
         * Also the voice correction's same-model retries (CorrectionFallback), so the two agree.
         */
        internal val AUTO_RETRY_DELAYS_SEC = intArrayOf(1, 2, 4)

        /**
         * Factory for use with `viewModel(factory = ...)`. Binds the ChatViewModel
         * to a NavBackStackEntry's ViewModelStore so the streaming job survives
         * configuration changes (rotation) and re-entering the chat screen while
         * the backstack entry is alive.
         */
        fun factory(
            sessionId: String,
            chatRepository: ChatRepository,
            providerRepository: ProviderRepository,
            appContext: Context,
            memoryRepository: MemoryRepository?,
            skillRepository: com.openminis.app.data.repository.SkillRepository?,
            mcpRepository: com.openminis.app.data.repository.MCPRepository? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ChatViewModel(
                    sessionId = sessionId,
                    chatRepository = chatRepository,
                    providerRepository = providerRepository,
                    context = appContext,
                    memoryRepository = memoryRepository,
                    skillRepository = skillRepository,
                    mcpRepository = mcpRepository,
                ) as T
            }
        }
    }

    private val mediaStore = com.openminis.app.data.storage.MediaStore(context)

    internal val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    // ── Long-session window cap ────────────────────────────────────────
    //
    // [T-android-larky-longsession-followup] On sessions with hundreds of
    // ChatMessage entries (Larky's 612-row monster, totalChars ~1.9MB)
    // feeding the whole list into the LazyColumn pipeline caused cascading
    // main-thread cost: per-frame regex/matcher churn from streaming-side
    // detection, repeated AnnotatedString construction for re-anchored
    // items, and LRU thrash on the markdown caches. The list-virtualization
    // is fine on its own, but the streaming pipeline (combine + sample) and
    // the FlatChat flattening both walk the full list every tick.
    //
    // Strategy: keep `_messages` as the canonical full list (every legacy
    // caller — compact / fork / regenerate / agentHistory / send pipeline —
    // still sees the whole thing) and expose a derived `uiMessages` that
    // takes the TAIL N. ChatScreen consumes `uiMessages`; everything else
    // keeps reading `messages`. When the list is short (<= cap) the derived
    // value IS the source list (same reference), so this is zero-overhead
    // for normal sessions.
    //
    // Users scroll up through the windowed slice; when they reach the top
    // of the tail-window AND older messages exist, [loadOlderMessages]
    // bumps the cap by [WINDOW_STEP] and the derived flow re-emits with
    // the older slice included.
    //
    // Reset on session load (different sessionId) is wired in loadSession.

    private val _visibleMessageCap = MutableStateFlow(INITIAL_VISIBLE_MESSAGE_CAP)
    /**
     * Current tail cap. Reflective via [uiMessages]; bump with
     * [loadOlderMessages] when the user scrolls past the windowed top.
     * Reset to [INITIAL_VISIBLE_MESSAGE_CAP] each time [loadSession]
     * (re)mounts a session — different sessions shouldn't inherit each
     * other's caps.
     */
    val visibleMessageCap: StateFlow<Int> = _visibleMessageCap.asStateFlow()

    /**
     * Tail-windowed view of [messages] for ChatScreen's LazyColumn. For
     * sessions with `count <= LONG_SESSION_THRESHOLD` or `count <= cap`
     * this returns the EXACT SAME list reference as `_messages.value` —
     * Compose / collectAsState gets identity-equal snapshots, no extra
     * allocation, no behavior change for normal sessions.
     */
    val uiMessages: StateFlow<List<ChatMessage>> =
        kotlinx.coroutines.flow.combine(_messages, _visibleMessageCap) { raw, cap ->
            // [T-bridge-message-ui-leak-android] Single UI-collection sink for
            // EVERY path that pushes messages to the list (loadSession, live
            // stream append, compact rebuild, snapshot reload, sync refresh…).
            // Filter the internal role-alternation bridge here so it can never
            // surface as a chat bubble regardless of which path produced it —
            // the Android analog of iOS applySnapshot (T-bridge-message-ui-leak).
            // Today the bridge lives in agentHistory only (never in _messages),
            // so this is defensive; it guards against a future refactor routing
            // the bridge into _messages. Only allocate a new list when a bridge
            // is actually present, keeping the identity-equal fast path intact.
            val full = if (raw.any { it.isInternalBridge }) raw.filterNot { it.isInternalBridge } else raw
            if (full.size <= LONG_SESSION_THRESHOLD || full.size <= cap) full
            // [T-android-uimessages-sublist-cme] `.toList()` is defensive
            // hardening, NOT a proven fix for the reported crash. Read the
            // measured facts before changing it back.
            //
            // `subList` returns a live VIEW sharing the parent's modCount, and
            // emitting it puts that view in Compose state (ChatScreen collects
            // `uiMessages`). That is a latent hazard worth closing on its own.
            //
            // MEASURED, so nobody re-derives it: a SubList only throws
            // ConcurrentModificationException when its PARENT is structurally
            // mutated IN PLACE (add/removeAt/clear). Every write here is
            // `_messages.value = <new list>` via `+` / filterNot / map, and all
            // of those ALLOCATE A FRESH ArrayList rather than mutating — so the
            // old view's parent is never touched and no CME results. Verified on
            // a JVM probe (`base + x`, `filterNot`, `map` all return a new
            // java.util.ArrayList; comparing a stale window after such a write
            // returned OK, not CME).
            //
            // Also verified end-to-end on device (Pixel 4a, build with this
            // `.toList()` deliberately REVERTED): create a multi-turn session,
            // long-press a middle user message → Edit → send. `truncateBeforeEdit`
            // provably ran (8 messages → 4), storing a live SubList as
            // `_messages.value`, and a further message was sent — NO crash. The
            // next `+` copies the SubList back into a plain ArrayList, so the
            // view stops being the state before anything can invalidate it.
            //
            // The user's crash (ArrayList$SubList.equals, main thread, realme
            // RMX5010 / Android 16, 2026-08-10/11/12) therefore still has an
            // UNIDENTIFIED trigger: something must mutate a subList's parent in
            // place. That site was not found in ChatViewModel; look next at
            // ChatFlatItems / ChatScreen and at any long-lived mutableListOf
            // whose contents reach Compose.
            //
            // Keep the copy regardless: the window is a snapshot by definition,
            // so copying is also the correct semantics. Only long sessions past
            // the cap allocate; the common path above still returns `raw`
            // unchanged and stays identity-equal.
            else full.subList(full.size - cap, full.size).toList()
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            emptyList(),
        )

    /**
     * Whether the current session has older messages above the window.
     * ChatScreen uses this to show / hide the "Load older messages" header
     * pill on the LazyColumn.
     */
    val hasOlderMessages: StateFlow<Boolean> =
        kotlinx.coroutines.flow.combine(_messages, _visibleMessageCap) { full, cap ->
            full.size > LONG_SESSION_THRESHOLD && full.size > cap
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            false,
        )

    /**
     * Bump the visible cap by [VISIBLE_MESSAGE_CAP_STEP], saturating at
     * the total message count. Safe to call when there are no older
     * messages — it's a no-op (cap clamps to size). Called by the
     * LazyColumn's "load older" header when the user reaches the top of
     * the windowed slice.
     */
    fun loadOlderMessages() {
        val totalNow = _messages.value.size
        if (totalNow <= LONG_SESSION_THRESHOLD) return
        val next = (_visibleMessageCap.value + VISIBLE_MESSAGE_CAP_STEP).coerceAtMost(totalNow)
        if (next != _visibleMessageCap.value) {
            _visibleMessageCap.value = next
        }
    }

    /**
     * Streaming side-channel — see [StreamingDelta]. During a live agent
     * turn, [updateAssistantMessage] writes delta-bearing fields here
     * INSTEAD of mutating the messages list. This isolates per-token
     * updates from ChatScreen's top-level recompose scope (the 8980-line
     * mega-composable was being walked at full slot-table cost on every
     * token, costing ~94 ms per recompose). Top-level subscribers
     * (`messages.any/.associate/.isNotEmpty/.lastOrNull`) only see a new
     * list reference at turn *boundaries* — at start (message added) and
     * end (final content synced back).
     *
     * Renderers that need streaming content (AssistantText, Thinking,
     * tool pills, etc.) read this flow per-item inside their composable
     * scope so Compose's stable-skip restricts the recompose blast radius
     * to that one item.
     *
     * The map is keyed by the assistant message id; absent ⇒ no live
     * stream (turn either hasn't started or has already flushed).
     */
    internal val _streamingById = MutableStateFlow<Map<String, StreamingDelta>>(emptyMap())
    val streamingById: StateFlow<Map<String, StreamingDelta>> = _streamingById.asStateFlow()

    /**
     * [T-android-stop-late-write] The turn [runAgentLoop] is running, if any.
     * Only that turn's current bubble may write [_streamingById]; a shell line
     * or a progress write that arrives after Stop (or after the turn ended) is
     * dropped instead of re-creating an overlay entry nothing would drain.
     */
    internal val liveTurn = LiveTurnGuard()

    /**
     * [T-stop-choice] Tool calls of this chat's loop executing right now, so
     * "Stop Current Tool Only" can cut them short without ending the turn.
     */
    internal val foregroundTools = ForegroundToolInterrupts()

    /**
     * [T-stop-choice] The turn ([LiveTurnGuard] generation) whose tools the
     * user stopped. Its loop ends at the next post-tool boundary unless a user
     * message is waiting to go in ([StopScopePolicy.endsTurnAtBoundary]).
     */
    @Volatile internal var toolOnlyStopTurn: Long? = null

    /**
     * [T-stop-choice] Bumped by "Stop Current Tool Only": a delegation the
     * loop is waiting on moves to the background (it keeps running and reports
     * back) instead of being stopped with the turn.
     */
    internal val delegateDetach = MutableStateFlow(0)

    /** [T-stop-choice] The cancel cleanup's last write, so a note stored after it lands after it. */
    private var cleanupPersistJob: Job? = null

    /**
     * [T-port-user-ask] Whether this run offers user_ask, decided once when the
     * run starts (UserAskExposure) and read by both the tool list and the
     * system prompt, so the two always agree for the whole run.
     */
    @Volatile private var userAskExposedThisRun = false

    /**
     * [T-user-ask-deferred] This run offers user_ask in DEFERRED mode (no one
     * can answer while it runs): a call returns at once and the card stays open.
     */
    @Volatile internal var userAskDeferredThisRun = false

    /** [T-user-ask-deferred] A deferred card was shown in this run (its silent end is right). */
    @Volatile internal var userAskAskedThisRun = false

    /**
     * [T-port-user-ask-recovery] The current tool batch's assistant row (parts
     * JSON, as persistAssistantTurn will write it) and its tool_use ids. A
     * user_ask record keeps a copy, because that row is only stored with the
     * batch's results - after a kill mid-question nothing else would hold the
     * call the answer belongs to.
     */
    @Volatile internal var userAskBatchSnapshot: Pair<String, List<String>>? = null

    /** [T-port-user-ask-recovery] Persistence + recovery hooks; idempotent. */
    internal fun ensureUserAskRecovery() {
        com.openminis.app.agent.userask.UserAskRecoveryCoordinator.ensureInstalled(
            context, chatRepository,
            delivered = { sid, resume ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    val vm = ChatViewModelStore.existing(sid)
                        ?: if (resume) runCatching { com.openminis.app.debug.HeadlessChatRunner.viewModelFor(context, sid) }.getOrNull() else null
                    vm?.onUserAskRecovered(resume)
                }
            },
            // [T-user-ask-deferred] A closed card only needs the open chat patched
            // (a closed chat reads the rewritten row on load); an answer needs a
            // view model to send it from.
            deferredDelivered = { d ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    val vm = ChatViewModelStore.existing(d.sessionId)
                        ?: if (d.answerMessage != null) runCatching { com.openminis.app.debug.HeadlessChatRunner.viewModelFor(context, d.sessionId) }.getOrNull() else null
                    vm?.onUserAskDeferredDelivered(d)
                }
            },
        )
    }

    /**
     * [T-port-user-ask-recovery] A restored question was answered (or timed
     * out, or was stopped) and its result written: reload the transcript and,
     * after a real answer or a timeout, continue the run.
     */
    internal fun onUserAskRecovered(resume: Boolean) {
        if (_isStreaming.value) return
        val job = loadSession()
        viewModelScope.launch {
            job?.join()
            if (resume && !_isStreaming.value && _canResume.value) {
                AppLogger.info(TAG, "[UserAsk] RECOVER resuming run sid=${activeSessionId.take(8)}")
                resume()
            }
        }
    }

    /**
     * [T-port-user-ask] Decide user_ask exposure for the run whose system
     * prompt is about to be built. Called right before each run's
     * buildSystemPrompt(), never between it and the run, so the prompt line
     * and the tool list always match - a drain that reuses the prompt keeps the
     * decision made for it. [interactive] is false for a headless submit (a
     * scheduled fire, the CLI, a sub agent's result posted back) and for a
     * queue holding no prompt from the user.
     */
    private fun decideUserAskExposureForRun(interactive: Boolean, userAskAnswer: Boolean = false) {
        // [T-user-ask-deferred] Only the switch and sub agents remove the tool;
        // a run nobody can answer gets it in deferred mode (iOS 7a818b8c0).
        val d = com.openminis.app.agent.userask.UserAskExposure.decision(
            enabled = com.openminis.app.agent.userask.UserAskSettings.isEnabled(context),
            isHelper = isHelper,
            interactive = interactive,
            foreground = appInForeground(),
            userAskAnswer = userAskAnswer,
        )
        userAskExposedThisRun = d.exposed
        userAskDeferredThisRun = d.deferred
        userAskAskedThisRun = false
        AppLogger.info(TAG, "[UserAsk] exposure=${d.exposed} deferred=${d.deferred} reason=${d.reason} sid=${activeSessionId.take(8)}")
    }

    /** Whether the app has a started activity (a run begun with it away has no one to ask). */
    private fun appInForeground(): Boolean = runCatching {
        androidx.lifecycle.ProcessLifecycleOwner.get().lifecycle.currentState
            .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    }.getOrDefault(true)

    /**
     * [T-user-ask-deferred] A deferred ask of this session resolved and its
     * stored result was rewritten: write the real result into the transcript
     * in memory too (mid-run, every later request then carries the user's
     * choice even without the answer message), and send a real answer as the
     * user's next message. A running compaction is waited out (up to 5 min)
     * rather than refusing the answer, and the context dialog is bypassed:
     * the in-loop guard still compacts before the request (iOS e1c070d9b).
     */
    internal fun onUserAskDeferredDelivered(d: com.openminis.app.agent.userask.UserAskDeferredDelivery) {
        val patched = replaceUserAskResultInMemory(d.toolUseId, d.resultJson)
        AppLogger.info(TAG, "[UserAsk] DEFERRED delivered tool=${d.toolUseId.take(16)} history=$patched message=${d.answerMessage != null}")
        val message = d.answerMessage ?: return
        // With the switch now off, no user_ask text goes back to the model.
        if (!com.openminis.app.agent.userask.UserAskSettings.isEnabled(context)) return
        viewModelScope.launch {
            val deadline = System.currentTimeMillis() + com.openminis.app.agent.userask.UserAskDeferred.COMPACTION_WAIT_MS
            while (_isCompacting.value && System.currentTimeMillis() < deadline) kotlinx.coroutines.delay(500)
            val outcome = submitUserAskAnswer(message)
            if (outcome is SubmitOutcome.Rejected) {
                AppLogger.error(TAG, "[UserAsk] DEFERRED answer NOT sent: ${outcome.reason} - the stored tool result carries it")
            } else {
                AppLogger.info(TAG, "[UserAsk] DEFERRED answered - sent as the next message: ${outcome.javaClass.simpleName}")
            }
        }
    }

    /**
     * [T-user-ask-deferred-live-batch] agentHistory patches waiting for the
     * loop's own thread. The list is a plain ArrayList the loop restructures
     * on Dispatchers.IO (sanitize inserts and removes, batch appends), so a
     * delivery that lands while a run is live must not index into it from
     * the main thread: it queues here and [applyPendingHistoryPatches] runs
     * them right before the next request is built.
     */
    private val pendingHistoryPatches = java.util.concurrent.ConcurrentLinkedQueue<Pair<String, String>>()

    /** Runs on the loop's thread, before each request (see [pendingHistoryPatches]). */
    internal fun applyPendingHistoryPatches() {
        while (true) {
            val (id, output) = pendingHistoryPatches.poll() ?: break
            val replaced = patchHistoryToolResult(id, output)
            AppLogger.info(TAG, "[UserAsk] DEFERRED queued patch applied tool=${id.take(16)} replaced=$replaced")
        }
    }

    /**
     * [T-user-ask-deferred-delivery] The real result of a deferred ask, over
     * the `deferred` one, in agentHistory and on the card block. In place: no
     * index moves. Returns "patched", or "queued" while a run is live (the
     * loop applies it before its next request), or "absent".
     */
    internal fun replaceUserAskResultInMemory(toolUseId: String, output: String): String {
        val history = if (_isStreaming.value) {
            pendingHistoryPatches.add(toolUseId to output)
            "queued"
        } else if (patchHistoryToolResult(toolUseId, output)) "patched" else "absent"
        val msgs = _messages.value
        if (msgs.any { m -> m.toolBlocks.any { it.id == toolUseId } }) {
            _messages.value = msgs.map { m ->
                if (m.toolBlocks.none { it.id == toolUseId }) m
                else m.copy(toolBlocks = m.toolBlocks.map { b -> if (b.id == toolUseId) b.copy(content = output) else b })
            }
        }
        return history
    }

    private fun patchHistoryToolResult(toolUseId: String, output: String): Boolean {
        var replaced = false
        for (i in agentHistory.indices) {
            val m = agentHistory[i]
            if (m.contentParts.none { it is AgentContentPart.ToolResult && it.id == toolUseId }) continue
            agentHistory[i] = m.copy(contentParts = m.contentParts.map { part ->
                if (part is AgentContentPart.ToolResult && part.id == toolUseId) { replaced = true; part.copy(content = output) } else part
            })
        }
        return replaced
    }

    /**
     * [T-user-ask-deferred] The user's answer to a deferred card, as their next
     * message: visible, not gentle (a running loop takes it at the next gap
     * like a follow-up), never parked behind the context dialog, and it takes
     * neither the composer's staged files nor its draft.
     */
    internal fun submitUserAskAnswer(text: String): SubmitOutcome =
        sendMessage(text, skipContextCheck = true, headless = true, userAskAnswer = true)

    /**
     * [T-user-ask-deferred] A message the user sends answers an open deferred
     * card in their own words: the card closes as replaced and the transcript
     * in memory gets the `dismissed` result before this message's request is
     * built (the stored row is rewritten by the delivery).
     */
    private fun supersedeDeferredAsks(sessionId: String) {
        for (a in com.openminis.app.agent.userask.UserAskCenter.pendingDeferred(sessionId)) {
            com.openminis.app.agent.userask.UserAskCenter.dismiss(
                a.requestId, com.openminis.app.agent.userask.UserAskDismissReason.SUPERSEDED_BY_USER_MESSAGE,
            )
            com.openminis.app.agent.userask.UserAskCenter.asks.value[a.requestId]?.resultJson?.let {
                replaceUserAskResultInMemory(a.toolCallId, it)
            }
        }
    }

    /** [T-android-stop-late-write] Late writes dropped per tool / bubble id, to rate-limit the [StopLate] log. */
    private val stopLateDrops = java.util.concurrent.ConcurrentHashMap<String, Int>()

    /**
     * [T-android-stream-flush-dualpath] Per-message streaming-flush state for
     * the dual-path throttle in [updateAssistantMessage]. Keyed by messageId so
     * the throttle accumulator survives the high-frequency token calls (the
     * earlier per-fragment produceState version reset every fragment rebuild and
     * so never actually throttled — diagnostics showed every tick flushing).
     * Mirrors iOS AIChatViewModel+SSEStream's lastTextDeltaFlush/…Length.
     */
    private class StreamFlushState {
        var lastFlushMs: Long = 0L
        var lastFlushedLen: Int = 0
        var trailingJob: Job? = null
        // [T-android-stream-flush-review] Freshest suppressed delta. Updated on
        // EVERY throttled tick so the trailing job publishes the latest content
        // (not the stale value captured when the job was first scheduled) — a
        // burst of sub-throttle deltas followed by a pause would otherwise leave
        // the side channel several deltas behind.
        var pendingContent: String? = null
        var pendingBlocks: List<AssistantBlock> = emptyList()
        var pendingAwaiting: Boolean = false
    }
    private val streamFlushStates = HashMap<String, StreamFlushState>()

    /**
     * [T-android-stream-flush-review] Cancel a message's pending trailing flush
     * and drop its throttle accumulator. Call from EVERY stream-termination
     * path (natural end, cancel, turn-limit, retry-truncate, clearChat) so a
     * trailing coroutine — which runs on viewModelScope, NOT streamJob, and is
     * therefore NOT cancelled by streamJob.cancel() — can't fire after the
     * side channel was drained and re-revive a stale "thinking" overlay row.
     */
    internal fun clearStreamFlushState(id: String) {
        streamFlushStates.remove(id)?.trailingJob?.cancel()
    }
    private fun clearAllStreamFlushStates() {
        streamFlushStates.values.forEach { it.trailingJob?.cancel() }
        streamFlushStates.clear()
    }
    /** Cancel + drop flush states for any message id NOT in [keptIds] (retry/truncate). */
    private fun retainStreamFlushStates(keptIds: Set<String>) {
        val drop = streamFlushStates.keys.filter { it !in keptIds }
        for (id in drop) streamFlushStates.remove(id)?.trailingJob?.cancel()
    }

    // Dual-path flush thresholds — ported from iOS. Time tiers scale with total
    // length; the newline fast-path flushes immediately on a line break once
    // enough new chars have accumulated, gated to short docs so dense
    // box-drawing streams don't pin the flush rate to the per-token cadence.
    private fun streamFlushThrottleMs(len: Int): Long = when {
        len < 500 -> 200L
        len < 2_000 -> 300L
        len < 32_000 -> 500L
        len < 64_000 -> 1_000L
        len < 128_000 -> 1_500L
        else -> 2_000L
    }

    /**
     * Composer draft. Owned by VM so it survives navigation (e.g. push EnvVars
     * and pop back) — `ChatViewModelStore` keeps the VM alive across screen
     * pushes, but `remember { … }` inside `ChatScreen` does not. Mirrors iOS
     * `AIChatView` which binds against `vm.inputText`.
     */
    private val _inputText = MutableStateFlow("")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    /**
     * [T-android-slash-menu-align-ios-prepend] One-shot caret position the
     * composer should apply on the NEXT inputText emission, mirroring iOS
     * `pendingCaret`. Null means "no override — caret to end" (the existing
     * default). Set when the slash flow prepends "/ " (caret lands at 1, right
     * after the slash, so typing filters the menu) or inserts "/<skill> "
     * (caret after the prefix, before the preserved body). The composer reads
     * it once in its inputText LaunchedEffect and clears it via [consumePendingCaret].
     */
    internal val _pendingCaret = MutableStateFlow<Int?>(null)
    val pendingCaret: StateFlow<Int?> = _pendingCaret.asStateFlow()

    /** Read-and-clear the pending caret so it applies exactly once. */
    fun consumePendingCaret(): Int? {
        val c = _pendingCaret.value
        _pendingCaret.value = null
        return c
    }

    /**
     * Chat list scroll state. Hoisted onto the VM so it survives ChatScreen
     * recomposition / disposal triggered by forward navigation (file preview,
     * env-vars push, etc.). `rememberSaveable` was insufficient because the
     * surrounding composition is re-entered on pop and the SaveableStateHolder
     * scope doesn't always restore in time — keeping the LazyListState on the
     * session-scoped VM (kept alive by ChatViewModelStore) guarantees both the
     * firstVisibleItemIndex/offset and the layoutInfo cache survive intact, so
     * the LazyColumn paints its previous viewport on the first frame instead of
     * remeasuring from index 0 (white flash).
     */
    val listState: LazyListState = LazyListState(0, 0)

    fun setInputText(value: String) {
        _inputText.value = value
    }

    /**
     * [T-selection-add-to-input] Append [snippet] to the chat composer
     * with a single trailing space:
     *   - composer empty → `"<snippet> "`
     *   - composer non-empty → `"<existing><separator><snippet> "`
     *
     * [T-android-append-to-input-eats-draft] Trim the incoming SNIPPET only.
     * The old code called `current.trimEnd()` and assigned that trimmed copy
     * back, so "Add to input" silently rewrote the user's existing draft: a
     * deliberate trailing newline (a paragraph break they had just typed) was
     * swallowed and replaced by the separator space. The draft is the user's
     * own text and must come back byte-for-byte.
     *
     * The emptiness test still runs on a trimmed view — a draft of only
     * whitespace should be treated as empty rather than producing a leading
     * blank run — but that trimmed value drives the DECISION only, never the
     * assignment. Mirrors iOS `e6c0ace6a`.
     */
    fun appendToInputText(snippet: String) {
        val joined = joinDraftWithSnippet(_inputText.value, snippet) ?: return
        _inputText.value = joined
    }

    internal val _isStreaming = MutableStateFlow(false)
    val isStreaming: StateFlow<Boolean> = _isStreaming.asStateFlow()

    /**
     * T261: tool detail sheet visibility, persistent across LazyColumn
     * recomposition / item disposal so a streaming tool's sheet doesn't
     * snap shut when its pill scrolls out of viewport. Stable key = tool
     * block id (server-assigned tool_use_id). Null = closed.
     *
     * Lifecycle: opened by [openToolDetail], closed by [closeToolDetail]
     * (user dismiss) or by ChatScreen's existence-guard LaunchedEffect when
     * the underlying block is gone (T258 retry-preserve drops in-flight
     * tools, session switch, etc.). Not persisted to disk — sheet is a
     * transient UI state.
     */
    internal val _selectedToolDetailId = MutableStateFlow<String?>(null)
    val selectedToolDetailId: StateFlow<String?> = _selectedToolDetailId.asStateFlow()

    // [T-android-split-chat] openToolDetail / closeToolDetail moved to ChatViewModelUiStateExt.kt.

    /**
     * True when the user cancelled mid-turn and the conversation can be
     * resumed by re-prompting the model to pick up where it left off.
     * Mirrors iOS AIChatViewModel.canResume. Cleared by [resume], by the
     * next real [sendMessage], or on error.
     */
    internal val _canResume = MutableStateFlow(false)
    val canResume: StateFlow<Boolean> = _canResume.asStateFlow()

    /**
     * [H-031] Son koşunun bitiş nedeni (`stream-dropped-partial`, `turn-cap`, …).
     *
     * Neden gerekli: kısmi akış düşmesinde yanıtın yarısı ekranda kalır ve
     * kullanıcıya "Devam et" düğmesi sunulur — ama gerçek bir ağ kesintisinde
     * kullanıcı genelde orada değildir; sohbet yarım kalır ve bunu ancak sonra
     * fark eder. Otomatik devam bu yüzden var. Ancak **yalnız** kısmi düşmede:
     * iptal (kullanıcı durdurdu) ve tur tavanı (kaçak koşu) da devam edilebilir
     * görünür; o ikisinde kendiliğinden devam etmek kullanıcıyı hiçe sayar.
     */
    internal val _lastRunExit = MutableStateFlow<String?>(null)

    /** Bu kesinti için otomatik devam bir kez denendi mi. */
    private var autoResumeTriedForExit = false

    /**
     * [T-android-group-pause-badge-restamp] Marks the ONE `_canResume = true`
     * assignment that is a RE-DETECTION of an interruption that already
     * happened (loadSession finding a still-unfinished DB tail, possibly days
     * old) rather than a live new interruption. Read by the badge collector to
     * decide whether the badge's entry timestamp may be overwritten — see the
     * collector's comment for why the badge must NOT be re-stamped there.
     *
     * Why a COUNTER and not a plain boolean set-then-cleared around the
     * assignment: the collector is an async `collect` on a StateFlow, running
     * on its own coroutine. A boolean cleared right after the assignment is
     * very likely already `false` by the time the collector is resumed and
     * observes the `true`, so the annotation would be lost and the stale badge
     * re-stamped anyway — the exact bug being fixed. Instead the flag is
     * STICKY: the detecting site raises it BEFORE assigning and never clears
     * it; the collector clears it only once it has actually consumed the
     * emission it annotates. The generation counter makes that consumption
     * unambiguous even if several loads race — the collector compares the
     * value it latched against the current one.
     *
     * StateFlow conflation is also handled by this shape: if `_canResume` is
     * already `true`, the re-detection assignment emits nothing at all, so the
     * collector never runs and never re-stamps — which is the desired outcome
     * (no push, no stamp change). The pending mark simply stays raised and is
     * consumed by the next `true` emission, which for this VM instance can
     * only come from the same load path re-running (every live-interruption
     * site is preceded by a `false`, i.e. by a real run that clears it — see
     * `markLiveInterruption`).
     */
    @Volatile private var redetectingInterruptedTailGen: Long = 0L
    @Volatile private var consumedRedetectGen: Long = 0L

    /**
     * Raise the re-detection mark for the next `_canResume = true` emission.
     * Mirrors iOS `isRedetectingInterruptedTail = true` at the +Persistence
     * detection site.
     */
    private fun markRedetectingInterruptedTail() {
        redetectingInterruptedTailGen += 1
    }

    /**
     * Cancel any pending re-detection mark. Called by every LIVE interruption
     * path before it sets `_canResume = true`, so an unconsumed mark left over
     * from a load (e.g. the load found the tail interrupted while `_canResume`
     * was already true, so nothing was emitted) can never leak onto a genuine
     * new interruption and suppress its re-stamp.
     */
    internal fun markLiveInterruption() {
        consumedRedetectGen = redetectingInterruptedTailGen
    }

    /**
     * T187: id of a user message currently being re-edited via the
     * long-press → Edit context menu. While non-null, the composer
     * shows an "Exit Edit Mode" pill, and the next sendMessage()
     * call truncates the conversation from this message (inclusive)
     * before persisting the new content as a fresh user turn.
     * Mirrors iOS AIChatViewModel.editingMessageIndex.
     */
    private val _editingMessageId = MutableStateFlow<String?>(null)
    val editingMessageId: StateFlow<String?> = _editingMessageId.asStateFlow()

    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val _modelName = MutableStateFlow("")
    val modelName: StateFlow<String> = _modelName.asStateFlow()

    /** T201: gate the init-time `config.collect` re-resolver so the StateFlow's
     *  replay cache can't beat [loadSession] to setting `_modelName`. Without
     *  this, opening a session that previously fell back mid-run flashes the
     *  default model name for one frame before the persisted binding settles. */
    private val sessionLoaded = MutableStateFlow(false)

    /**
     * [T-android-session-entering-dots] Read by the chat screen to show the
     * entry "…" until loadSession has finished (see
     * showSessionEnteringIndicator). Set in loadSession's finally block, so
     * every exit path - draft, missing session, exception - clears it.
     */
    internal val sessionLoadedState: StateFlow<Boolean> = sessionLoaded.asStateFlow()

    /** [T-android-session-entering-dots] A new chat: nothing to load, no entry dots. */
    internal val isDraftSession: Boolean get() = isDraft

    /**
     * [T-subagent-detail-rich] Wait (bounded) until [loadSession] has filled
     * `messages`. A reader that opens a session it did not load itself — the
     * sub agent detail card on a cold process — otherwise reads the still-empty
     * list once and shows a finished run with no tool calls. Port of iOS
     * awaiting `vm.loadSession()` in HelperDetailCard.loadChildFacts.
     * @return false on timeout.
     */
    internal suspend fun awaitSessionLoaded(timeoutMs: Long = 5_000L): Boolean =
        sessionLoaded.value || withTimeoutOrNull(timeoutMs) { sessionLoaded.first { it } } != null

    private val _sessionTitle = MutableStateFlow(UNTITLED_SESSION_TITLE)
    val sessionTitle: StateFlow<String> = _sessionTitle.asStateFlow()

    /**
     * [T-android-overlay-multitask] The session title for surfaces OUTSIDE the
     * chat, or null while the session has no real title yet.
     *
     * `_sessionTitle` holds the literal "New Chat" until LLM title generation
     * names the session — the same literal the generator's own skip guard
     * tests, so it is a sentinel rather than a display string. In the chat
     * that placeholder is fine: there is exactly one, and its position says
     * what it is. On the floating capsule it is not, because several tasks can
     * be on screen at once and "New Chat" tells the user nothing about which
     * is which.
     *
     * Returning null here lets the capsule fall back to the Soul name, which
     * at least identifies the assistant. The sentinel is deliberately not
     * matched in the view: it is an English literal that a localization pass
     * could change, and the check belongs next to the field that defines it.
     */
    internal fun overlaySessionTitle(): String? =
        _sessionTitle.value.takeIf { it.isNotBlank() && it != UNTITLED_SESSION_TITLE }

    /** T-chat-title-pill: category drives the icon shown in the sticky title
     *  pill (mirrors SessionRow's categoryStyle lookup). Null on draft sessions
     *  and until LLM title-generation tags the session. */
    private val _sessionCategory = MutableStateFlow<String?>(null)
    val sessionCategory: StateFlow<String?> = _sessionCategory.asStateFlow()

    internal val _attachments = MutableStateFlow<List<InputAttachment>>(emptyList())
    val attachments: StateFlow<List<InputAttachment>> = _attachments.asStateFlow()

    /**
     * [OpenMinis#433] A never-sent new chat holding something worth keeping
     * when the user leaves: non-blank text or an attachment, no session row
     * yet, nothing running. ChatScreen reports it on leave so the next New
     * Chat can reopen this draft instead of an empty one.
     */
    val hasUnsentDraft: Boolean
        get() = ChatViewModelStore.isUnsentDraft(
            isDraft = isDraft,
            realSessionId = realSessionId,
            text = _inputText.value,
            hasAttachments = _attachments.value.isNotEmpty(),
            busy = hasWorkInFlight(),
        )

    /**
     * [T-android-paste-placeholder] Long pasted blocks folded out of the
     * composer, keyed by the `[Pasted#N]` marker left in its place.
     *
     * Scoped to this ViewModel, so it is per-session by construction: the
     * store hands each session its own instance, and switching chats cannot
     * leak an id from one buffer into another's placeholders. Memory-only —
     * see [PastedText] for why persisting it would be worse than not.
     */
    private val _pastedTexts = MutableStateFlow<List<PastedText>>(emptyList())
    val pastedTexts: StateFlow<List<PastedText>> = _pastedTexts.asStateFlow()

    /**
     * Next placeholder number. Monotonic for the session's lifetime and never
     * reused, even after entries are consumed or deleted: a recycled id would
     * let a stale marker left in the draft ("I pasted, deleted the chip, then
     * pasted again") silently expand to the WRONG text. Numbers are cheap.
     */
    private var nextPasteId: Int = 1

    /**
     * [T-android-paste-placeholder] Buffer [text], returning the marker to put
     * in the composer in its place.
     */
    fun stashPastedText(text: String): String {
        val entry = PastedText(id = nextPasteId++, text = text)
        _pastedTexts.value = _pastedTexts.value + entry
        AppLogger.info(TAG, "[Paste] stashed #${entry.id} (${text.length} chars)")
        return entry.placeholder
    }

    /**
     * [T-android-paste-oversize] Turn a very large paste into a real `.txt`
     * document attachment instead of a placeholder.
     *
     * Past [PASTE_AS_FILE_THRESHOLD] the user is effectively attaching a
     * document, and the placeholder path is the wrong shape for it: the block
     * would sit in memory for the whole draft and then have to be written out
     * anyway. Routing it through the ordinary attachment pipeline instead means
     * it inherits preview, removal, the `<user-attached-files>` inventory the
     * model can `cat`, and the same upload handling as a file the user picked —
     * none of which the buffer offers.
     *
     * The bytes go to `cacheDir/pasted_text`, matching where
     * [addAttachmentFromStagedShare] puts share-inbound copies: the composer may
     * hold this for a long time before send, so it must not live anywhere the
     * system might reclaim mid-draft.
     *
     * Returns null if the write fails, and the caller then leaves the paste in
     * the text field verbatim — worse-looking than a chip, but nothing is lost.
     */
    fun stashPastedTextAsFile(text: String): InputAttachment? {
        val dir = java.io.File(context.cacheDir, "pasted_text").apply { mkdirs() }
        // Timestamp + short uuid: sorts chronologically in a file listing and
        // cannot collide when two pastes land in the same millisecond.
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US)
            .format(java.util.Date())
        val name = "Pasted_$stamp-${java.util.UUID.randomUUID().toString().take(8)}.txt"
        val file = java.io.File(dir, name)
        return try {
            file.writeText(text)
            val attachment = InputAttachment(
                fileName = name,
                uri = android.net.Uri.fromFile(file),
                mimeType = "text/plain",
                kind = InputAttachment.Kind.DOCUMENT,
            )
            addAttachment(attachment)
            AppLogger.info(
                TAG,
                "[Paste] oversize paste -> file attachment $name (${text.length} chars)",
            )
            attachment
        } catch (e: Exception) {
            AppLogger.warning(TAG, "[Paste] failed to write oversize paste: ${e.message}")
            null
        }
    }

    /**
     * Drop one buffered entry (the chip's delete button). The caller is
     * responsible for also removing the marker from the composer text — see
     * ChatScreen, which does both in one edit so the two never disagree.
     */
    fun removePastedText(id: Int) {
        _pastedTexts.value = _pastedTexts.value.filterNot { it.id == id }
    }

    /**
     * One-shot composer-side image-budget events (T-imgsize). Emitted by
     * [prepareUserAttachments] when [ImageBudget.applyMessageBudget] either
     * re-encodes oversize local attachments or drops images that would push
     * the message over the cumulative cap. ChatScreen collects this flow
     * and surfaces a localized Snackbar — provider-boundary compression
     * (history images) does not emit here to keep history-replay silent.
     */
    private val _imageBudgetEvent = MutableSharedFlow<ImageBudget.BudgetResult>(extraBufferCapacity = 4)
    val imageBudgetEvent: SharedFlow<ImageBudget.BudgetResult> = _imageBudgetEvent.asSharedFlow()

    /**
     * Request-level image-budget events (T-request-imgsize). Emitted by
     * [applyRequestImageBudget] when the cumulative history image payload
     * exceeds [ImageBudget.MAX_REQUEST_BYTES] and older images had to be
     * elided to text placeholders. Distinct from [imageBudgetEvent] so the
     * UI Snackbar can show a different message ("older images compacted")
     * and the two events don't race.
     */
    private val _requestBudgetEvent = MutableSharedFlow<ImageBudget.RequestBudgetPlan>(extraBufferCapacity = 4)
    val requestBudgetEvent: SharedFlow<ImageBudget.RequestBudgetPlan> = _requestBudgetEvent.asSharedFlow()

    /**
     * [T-android-tool-autoscroll] Fire-and-forget edge events that ask the
     * ChatScreen to scroll the LazyColumn to the visual bottom (index 0 under
     * reverseLayout). Distinct from the streaming-auto-follow collector — that
     * pipeline needs growth ticks to advance its distinctUntilChanged tuple,
     * but agent-loop START events (sendMessage, resume / "Continue", retry)
     * produce only a brief thinking placeholder before any content streams.
     * Without an explicit edge signal, the placeholder + composer interaction
     * area sits behind the input bar until the model's first token arrives
     * and the regular auto-follow finally fires. Each ViewModel entry that
     * starts a fresh agent-loop turn emits to this flow.
     */
    private val _forceScrollToBottom = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val forceScrollToBottom: SharedFlow<Unit> = _forceScrollToBottom.asSharedFlow()

    /**
     * [T-android-readaloud-stop-stale] Emitted on the FIRST text delta of a new
     * reply, so any Read Aloud still playing from the previous reply is
     * stopped before the new content starts arriving.
     *
     * Deferred to the first delta rather than fired from send(): the old reply
     * should keep playing while the model is still thinking, and only yield
     * once there is actually new text to supersede it. Mirrors iOS
     * `d2fdc784f`, which sets `hasStoppedPreviousTTS` at the same point.
     *
     * The player is screen-scoped (ChatScreen owns it), so this is a signal
     * rather than a direct call — the ViewModel has no reference to it.
     */
    internal val _stopStaleReadAloud = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val stopStaleReadAloud: SharedFlow<Unit> = _stopStaleReadAloud.asSharedFlow()

    private val _availableGroups = MutableStateFlow<List<ModelGroup>>(emptyList())
    val availableGroups: StateFlow<List<ModelGroup>> = _availableGroups.asStateFlow()

    internal val _selectedGroupId = MutableStateFlow<String?>(null)
    val selectedGroupId: StateFlow<String?> = _selectedGroupId.asStateFlow()

    private val _selectedGroupName = MutableStateFlow("")
    val selectedGroupName: StateFlow<String> = _selectedGroupName.asStateFlow()

    internal val _providerName = MutableStateFlow("")
    val providerName: StateFlow<String> = _providerName.asStateFlow()

    /** Incremented when a model fallback occurs — UI observes this to flash the model capsule. */
    private val _fallbackTrigger = MutableStateFlow(0)
    val fallbackTrigger: StateFlow<Int> = _fallbackTrigger.asStateFlow()

    internal val _activeEntryId = MutableStateFlow<String?>(null)
    val activeEntryId: StateFlow<String?> = _activeEntryId.asStateFlow()

    // [T-p1-delegate-task] Set by the parent's executeDelegateTask on a CHILD
    // vm before its first turn. Its presence is what every helper-specific
    // branch keys off: tool set (no delegate_task / memory_write), identity
    // preamble, turn cap, and the SessionConcurrencyManager bypass.
    internal var helperConfig: com.openminis.app.agent.jobs.HelperConfig? = null
    internal val isHelper: Boolean get() = helperConfig != null

    /**
     * F7 · 2026-11-30 — Bu vm'in ağaçtaki derinliği. Üst düzey sohbet 0,
     * `delegate_task` ile doğan çocuk 1.
     *
     * Tek okuma noktası: devretme izni (`SwarmPlanner.mayDelegate`), çocuğun
     * derinliği, şemadaki `subagent_task` ve istemdeki devretme satırı hep
     * buradan türüyor. Üç ayrı `isHelper` kontrolü aynı kuralı üç kez
     * söylüyordu; biri unutulduğunda model görünmeyen bir aracı çağırıyordu.
     */
    internal val agentDepth: Int get() = helperConfig?.depth ?: 0

    /**
     * [MINIS-OZEL 11.5 · 37060] A council member. Mutually exclusive with
     * [helperConfig] by construction: the council runtime sets this one, the
     * delegation path sets that one.
     *
     * Kept separate rather than folded into `helperConfig` because a member wants
     * the opposite of what a helper wants on all three axes the helper flag
     * controls — belt, stream slot, and workspace sharing. See `MemberConfig`.
     *
     * `helperConfig` staying null for a member is load-bearing: it is what makes
     * `holdsSlot` true at the four stream call sites, so a member occupies one of
     * the six global slots like a normal turn.
     */
    internal var memberConfig: com.openminis.app.agent.team.MemberConfig? = null
    internal val isMember: Boolean get() = memberConfig != null

    /** [37060] The belt selector, in one place. */
    internal val agentKind: com.openminis.app.agent.AgentKind
        get() = when {
            memberConfig != null -> com.openminis.app.agent.AgentKind.MEMBER
            helperConfig != null -> com.openminis.app.agent.AgentKind.HELPER
            else -> com.openminis.app.agent.AgentKind.TOP
        }

    /**
     * [T-android-browser-tab-ownership] Who this view model is, as far as the
     * shared browser pool is concerned.
     *
     * A sub agent identifies as its own child session so the pool can keep its
     * tabs apart from its siblings' and from the chat's. The parent chat passes
     * its own session id, which the pool treats as PRIVILEGED (`owner ==
     * sessionId`) — a chat driving its own pool is not an agent competing with
     * itself, so it keeps full access exactly as before.
     */
    // [37061] A member browses as ITSELF: the pool is per-VM anyway, but the
    // owner id is what the shared GLOBAL_TAB_CAP accounting groups by, and it is
    // what the console screen shows. `spaceId` keeps a member's tabs out of the
    // user's chat bucket.
    private val browserOwnerId: String? get() = (spaceId ?: activeSessionId).ifEmpty { null }
    /** [T-agent-wrapup-turn] The parent called time on the budget: the child's
     *  NEXT loop turn is the wrap-up turn (tools withdrawn, deliverable asked). */
    @Volatile internal var helperWrapUpRequested = false

    @Volatile internal var helperStartedAtMs = 0L

    /**
     * [T-subagent-termination] The loop sent this helper its one-shot closing
     * request after a turn that ended with no text. Read by the delegation
     * runner when it records how the run ended.
     */
    @Volatile internal var helperClosingAttempted = false

    /** [T-subagent-termination] The child's model-facing history, for the termination record. */
    internal fun agentHistorySnapshot(): List<LLMMessage> {
        // Read from the runner's thread; the loop does not lock the list, so a
        // copy racing an append is retried rather than surfacing a CME.
        repeat(3) { runCatching { return agentHistory.toList() } }
        return emptyList()
    }

    /**
     * [T-sub-agents-steer] Course corrections the parent model sent to this
     * running child, read at its next turn boundary.
     *
     * Delivered between turns rather than injected mid-flight: a tool call
     * already in progress is not interrupted, and the work done so far is kept
     * — which is the whole difference between steering and cancel-then-
     * re-delegate. Costs no extra turn.
     */
    internal val pendingSteerMessages = java.util.Collections.synchronizedList(mutableListOf<String>())

    /** Queue a course correction. Returns false when the child is not running. */
    internal fun enqueueSteer(message: String): Boolean {
        if (helperConfig == null) return false
        val wasIdle = !_isStreaming.value
        pendingSteerMessages.add(message)
        // [T-subagent-steer-continues-loop] Port of iOS HelperRunner.swift:641.
        //
        // A child BETWEEN turns is still a running job — the steer hook only
        // exists while the job is live — but nothing is executing that could
        // consume the queued correction. Android used to reject the steer
        // outright on `!isStreaming`, so a correction aimed at a child that
        // happened to be between turns was refused; iOS instead restarts the
        // loop so it takes the turn that delivers it, exactly as a queued user
        // prompt wakes an idle conversation.
        //
        // The nudge prompt deliberately carries no instruction of its own: the
        // loop prepends the real correction at the top of the turn it starts.
        if (wasIdle) {
            AppLogger.info(TAG, "[subagent_task] steer arrived while the child was idle — nudging its loop")
            viewModelScope.launch {
                runCatching {
                    submitPrompt(com.openminis.app.agent.jobs.HelperRunner.STEER_NUDGE_PROMPT)
                }.onFailure {
                    AppLogger.warning(TAG, "[subagent_task] steer nudge failed: ${it.message}")
                }
            }
        }
        return true
    }

    /** [T-sub-agents-steer] Steers that arrived too late to be read. */
    internal fun drainMissedSteers(): List<String> = synchronized(pendingSteerMessages) {
        val out = pendingSteerMessages.toList()
        pendingSteerMessages.clear()
        out
    }
    /**
     * [MINIS-OZEL 11.5 · 37061] The workspace / shell / terminal identity.
     *
     * Three different questions, three different answers, and conflating them is
     * how a member ends up writing into the user's chat workspace:
     *
     *  - [fsSessionId] is "whose /var/minis bind mounts do my FILE tools see".
     *    A helper answers its parent (shared workspace, by design). A member must
     *    answer ITSELF, so its files land under `spaces/sp_<member>/`.
     *  - [activeSessionId] is the transcript row.
     *  - this is what `ExecutionCoordinator`, `TerminalSession` and the browser
     *    pool key on, so two members never share a shell or a tab set.
     *
     * Null while 37061 has not stamped a member: the member then falls back to
     * the parent's identity, which is the pre-isolation behaviour. Deliberately
     * not defaulted here — an invented `sp_` id would create a workspace nothing
     * cleans up.
     */
    internal val spaceId: String?
        get() = memberConfig?.sessionKey?.takeIf { it.isNotBlank() }

    /** [T-p2-shared-workspace] The session whose `/var/minis` bucket this vm's
     *  shell and file tools operate in. A helper works in its PARENT's workspace
     *  — it shares the parent's files — so what it writes is what the parent (and
     *  the user) can read. Its transcript, media rows and job identity stay its
     *  own. [37061] A member answers ITS OWN [spaceId], so a council run writes
     *  into per-member directories instead of the user's chat workspace. */
    internal val fsSessionId: String get() = helperConfig?.parentSessionId
        ?: spaceId
        ?: projectSpaceKey
        ?: activeSessionId

    /**
     * [MINIS-OZEL 37075] The memory layers visible to this chat.
     *
     * A helper shares its parent's layers (it shares the parent's files too), a
     * member keeps its own — but only the top-level chat can be in a project, so
     * `projectSpaceKey` is null for both and the personal layer is all they get.
     */
    internal val memoryBinding: com.openminis.app.data.memory.MemoryScopeResolver.Binding
        get() = com.openminis.app.data.memory.MemoryScopeResolver.Binding(
            project = projectMemoryRepository,
            projectName = _projectName.value,
            folderId = _projectId.value,
        )

    /**
     * [MINIS-OZEL 37075] Layer resolver, built once per view model.
     *
     * Lazy because a chat that is not in a project must not create a
     * `minis-spaces/` directory just by existing — the whole point of the
     * separate root is that it only appears when a project is used.
     */
    private val memoryScopes: com.openminis.app.data.memory.MemoryScopeResolver? by lazy {
        memoryRepository?.let {
            com.openminis.app.data.memory.MemoryScopeResolver(context.filesDir, it)
        }
    }

    /**
     * [MINIS-OZEL 37073] The `NoteStore` scope wire string for this chat.
     *
     * `project:<folderId>` inside a project (every chat there shares the notes),
     * `session:<fsSessionId>` otherwise — which also covers a Station panel and a
     * member, because those carry their own `fsSessionId`. One function, because
     * the write path and the prompt path must never disagree: a note written to
     * one scope and rendered from another is invisible in the worst way.
     */
    internal fun noteScopeWire(): String {
        val folderId = _projectId.value
        return if (folderId != null && _projectIsArea.value) {
            com.openminis.app.data.repository.NoteStore.Scope.project(folderId).wire
        } else {
            com.openminis.app.data.repository.NoteStore.Scope.session(fsSessionId).wire
        }
    }

    /**
     * This project's memory repository, or null (no project, project memory
     * switched off, or the group is only a label).
     */
    internal val projectMemoryRepository: MemoryRepository?
        get() = memoryScopes?.project(
            folderId = _projectId.value,
            projectName = _projectName.value,
            enabled = _projectIsArea.value && _projectMemoryEnabled.value,
        )

    /**
     * [MINIS-OZEL 37075] Resolve and stamp this chat's project.
     *
     * Called from [loadSession] and again whenever the user moves the chat to
     * another group. Cheap (one JOIN) and idempotent, so calling it twice costs
     * nothing; NOT calling it after a move is what would send the next tool call
     * into the wrong project's files.
     *
     * A group whose `space_scope` is `"session"` is a label: the id is kept (the
     * chat is still filed there, the session list still shows the chip) but
     * [_projectIsArea] goes false, so no space key, no memory layer, no notes
     * scope. That is the documented difference between "tidy my chat list" and
     * "give me a project".
     */
    // `suspend` because `folderOfSession` is one JOIN through the DAO: making it
    // a blocking call here would either need runBlocking (illegal on the main
    // thread this runs on) or a silent background hop that leaves the project
    // chip empty for the first frame. Callers are already in a coroutine.
    private suspend fun loadProjectForSession(sessionId: String) {
        val folder = runCatching { chatRepository.folderOfSession(sessionId) }.getOrNull()
        _projectId.value = folder?.id
        _projectName.value = folder?.name
        _projectIsArea.value = folder?.isProject ?: true
        _projectMemoryEnabled.value = (folder?.memoryEnabled ?: 1) != 0
        if (folder != null) {
            AppLogger.info(
                TAG,
                "[project] session=${sessionId.take(8)} folder=${folder.id.take(8)} " +
                    "scope=${folder.spaceScope} memory=${_projectMemoryEnabled.value} " +
                    "spaceKey=${projectSpaceKey?.let { FsSpace.label(it) } ?: "-"}",
            )
        }
    }

    /**
     * [MINIS-OZEL 37075] Re-stamp after the chat is filed somewhere else.
     *
     * Wired to the group picker and to `minis-sessions-cli update --group`. A
     * move changes the chat's FILES from the next shell onward (the previous
     * space's files stay where they are — moving them silently would be worse),
     * which is why the UI shows a one-time note on the first move.
     */
    fun onSessionFolderChanged() {
        val id = activeSessionId.takeIf { it.isNotEmpty() } ?: return
        viewModelScope.launch { loadProjectForSession(id) }
    }

    /** [T-p2-background-helper] Delegate blocks written from OUTSIDE the agent
     *  loop (the background mirror / completion hook), keyed by tool_use id.
     *  Merged into every updateAssistantMessage so the loop's own republishes
     *  of its private block list do not clobber them; cleared once the final
     *  payload is persisted. */
    private val delegateBlockOverrides = java.util.concurrent.ConcurrentHashMap<String, AssistantBlock>()

    /** Prompts enqueued while the agent loop is running. Drained after the loop finishes. */
    /**
     * [g59 · 2026-12-06] Koşarken yazılan mesajlar burada bekler ve **tur
     * sınırında** enjekte edilir; süren tur kesilmez.
     *
     * Neden iptal değil: iptal o ana kadar yapılan işi de atıyor. 10 dakikalık
     * koşu, 3 saniyelik bir not yüzünden çöpe gidiyordu.
     */
    internal val steering = com.openminis.app.agent.steering.SteeringQueue()

    internal val _promptQueue = MutableStateFlow<List<QueuedPrompt>>(emptyList())
    val promptQueue: StateFlow<List<QueuedPrompt>> = _promptQueue.asStateFlow()

    /**
     * Input-token count reported by the most recent API call, used by
     * [ContextPolicy] as the "estimated tokens" gate before sending. Zero
     * means either we've never called the model or the provider didn't return
     * a usage payload — in which case we treat the turn as low-pressure.
     */
    internal val _lastTurnContextTokens = MutableStateFlow(0)
    val lastTurnContextTokens: StateFlow<Int> = _lastTurnContextTokens.asStateFlow()

    /**
     * [T-ctx-measure-outbound] Calibration state for [ContextSizeMeter].
     *
     * Replaces `lastTurnContextTokensStale`, a one-shot "do not compact on this
     * number again" flag that only the in-loop path ever set: a send-time or
     * manual compaction left [_lastTurnContextTokens] at its pre-compaction
     * value with no flag, so the next check compacted again on it. The capacity
     * guards no longer read that value at all — it stays as the glow's source —
     * and judge [measureOutboundContextTokens] instead.
     *
     * [contextCalibrationRatio] — provider count / our estimate of the same
     *   request; 1.0 until the first report. [contextFixedTokens] — estimated
     *   system prompt + tool schemas. [lastDispatchEstimate] — estimate of the
     *   request in flight, paired with its report on arrival.
     *   [lastCalibratedPair] — (estimate, fixed) of the last paired request,
     *   written into the turn's usage row so a reopened session re-seeds the
     *   RATIO rather than a stale raw size.
     */
    /** Per model: a ratio mostly reflects the provider's tokenizer (see [ContextSizeMeter.ratioFor]). */
    private val contextCalibrationRatios = mutableMapOf<String, Double>()
    private var lastLearnedCalibration: Double? = null
    /** The session the in-memory ratios were learned for (see [seedContextCalibration]). */
    private var calibrationSessionId: String? = null
    /**
     * [T-ctx-warmup-fit] Per compaction marker: how many leading warm-up
     * messages were dropped to fit. Decided once, then reused, so the request
     * prefix stays stable across turns (see [trimWarmUpToFit]).
     */
    private val warmUpDropByMarker = mutableMapOf<String, Int>()
    internal var contextFixedTokens = 0
    internal var lastDispatchEstimate = 0
    /** Ratio and calibrated size used for the request in flight ([CtxMeter] actual scores it). */
    internal var lastDispatchRatio = 1.0
    /** Set by revertCompact; loadSession logs [CtxMeter] reverted once the reload has measured. */
    @Volatile private var pendingRevertLogMarker: String? = null
    private var lastDispatchPredicted = 0
    /** (estimate, fixed, model) of the last paired request, written into the turn's usage row. */
    private var lastCalibratedPair: Triple<Int, Int, String?>? = null
    /** Whether this loop already sent once past an extrapolated "over the window" verdict. */
    internal var sentPastExtrapolatedLimitThisLoop = false
    /** Set when an in-loop compaction left the request no smaller; cleared by the next response. */
    internal var lastInLoopCompactionMadeNoProgress = false

    /**
     * [T-ctx-measure-outbound] Estimated size of the next request: the
     * compaction-aware outbound history plus system prompt and tools, scaled by
     * the session's calibration. The one number every capacity decision reads.
     * Measured before the request image budget, like the calibration side.
     */
    private fun contextCalibrationRatio(modelId: String? = currentModel?.id): Double =
        ContextSizeMeter.ratioFor(modelId, contextCalibrationRatios, lastLearnedCalibration)

    internal fun measureOutboundContextTokens(ratio: Double? = null): Int = contextMeasurement(ratio).measured

    /** The measurement with its parts, for the [CtxMeter] logs. */
    internal data class ContextMeasurement(val history: Int, val fixed: Int, val ratio: Double, val source: String, val measured: Int)

    private fun contextMeasurement(override: Double? = null): ContextMeasurement {
        val history = ContextSizeMeter.estimateTokens(effectiveAgentHistoryUncounted(), reasoningEchoed())
        val model = currentModel?.id
        val ratio = override ?: contextCalibrationRatio(model)
        val source = if (override != null) "forced"
            else ContextSizeMeter.ratioSource(model, contextCalibrationRatios, lastLearnedCalibration)
        return ContextMeasurement(history, contextFixedTokens, ratio, source,
            ContextSizeMeter.calibrated(history + contextFixedTokens, ratio))
    }

    /** [CtxMeter] decide — every capacity decision with its inputs, so a field log can replay it. */
    private fun logContextDecision(site: String, m: ContextMeasurement, threshold: Int, window: Int, result: String) {
        AppLogger.info(
            TAG,
            "[CtxMeter] decide site=$site model=${currentModel?.id ?: "?"} history=${m.history} fixed=${m.fixed} " +
                "ratio=${"%.3f".format(m.ratio)}(${m.source}) measured=${m.measured} threshold=$threshold " +
                "window=$window → $result",
        )
    }

    /**
     * The send-time check runs before any loop has measured this turn's system
     * prompt; without a fixed share it would judge history alone. The loop
     * replaces this with the exact figure before its first request.
     */
    private fun ensureContextFixedTokens() {
        if (contextFixedTokens > 0) return
        contextFixedTokens = ContextSizeMeter.estimateFixedTokens(buildSystemPrompt(), agentTools)
    }

    /**
     * [T-android-ctx-overflow-attribute-dispatch] The model the request in
     * flight went to, and its window. The provider's count or rejection is
     * evidence about THAT model; the selected one ([currentModel]) can differ
     * after a group fallback or a mid-turn switch, and scoring the report
     * against it skews the wrong model's ratio (iOS 08f3feea2).
     */
    private var lastDispatchModel: LLMModel? = null
    private var lastDispatchWindow = 0

    /** Record our estimate of the request being sent; returns its calibrated size. */
    internal fun recordContextDispatch(history: List<LLMMessage>, model: LLMModel? = currentModel): Int {
        lastDispatchModel = model
        lastDispatchWindow = resolvedContextWindow(model)?.first ?: 0
        lastDispatchEstimate = ContextSizeMeter.estimateTokens(history, reasoningEchoed()) + contextFixedTokens
        lastDispatchRatio = contextCalibrationRatio(model?.id)
        lastDispatchPredicted = ContextSizeMeter.calibrated(lastDispatchEstimate, lastDispatchRatio)
        return lastDispatchPredicted
    }

    /** Pair the provider's count with the recorded estimate, for the model that served it. */
    // ---- [T-ctx-trim-ladder] Safe watermark + trim ladder ----------------------------

    /** [T-ctx-count-reasoning] Whether the live provider replays past reasoning. */
    private fun reasoningEchoed(): Boolean =
        currentProvider?.echoesReasoningContent(_thinkingLevel.value) == true

    /** Frozen trim for [trimStateSid]; re-applied to every request until the next re-plan. */
    private var trimState: ContextTrimPlanner.State? = null
    private var trimStateSid: String? = null

    /**
     * [T-ctx-trim-escalate] The last [replanTrim] call made a plan without
     * collapse that recovered too little; see [ContextTrimPlanner.shouldEscalate].
     * False after any call that did not.
     */
    private var lastTrimPlanEscalates = false

    /** [T-ctx-trim-plan-window] The window the plan in [trimState] was sized for. */
    private var trimStateWindow: Int? = null

    /** [T-ctx-trim-plan-marker] Id of the compaction marker the plan was made on top of (null = none). */
    private var trimStateMarkerId: String? = null

    /** Set after a compaction: the next check re-plans even below the trigger. */
    private var trimReplanPending = false

    /**
     * Session in which collapse has been allowed once (after a compaction,
     * when it failed, or collapse-first). Later re-plans keep allowing it:
     * field 2026-10-07 18:20-18:26, an after-compact plan collapsed 26
     * iterations and the next plain in-loop re-plan (collapse not allowed)
     * expanded them back, 72K -> 92K, re-crossing the trigger sooner and
     * flipping the request shape (cache misses).
     */
    private var trimCollapseUnlockedSid: String? = null

    /** Ceiling of the ratio applied to the fixed (text-only) share; see [currentWatermarks]. */
    private val FIXED_RATIO_MAX = 1.5

    /** Size assumed for a model summary when simulating a compaction; see [summaryWouldFreeLittle]. */
    private val SIMULATED_SUMMARY_TOKENS = 3_000

    /** Disk paths of outputs the ladder already offloaded, so a re-apply writes nothing. */
    private val trimOffloadPaths = HashMap<String, String>()

    private val trimOffloader = ContextTrimPlanner.Offloader { content, toolId, toolName ->
        val sid = activeSessionId
        val key = "$sid|$toolName|$toolId"
        trimOffloadPaths[key] ?: com.openminis.app.data.ContextOffload
            .offloadContent(context, sid, content, toolId, toolName)
            .takeIf { it.isNotEmpty() }
            ?.also { trimOffloadPaths[key] = it }
    }

    /** Watermarks for the live model, in measured tokens; null when the window is unknown. */
    private fun currentWatermarks(): ContextTrimPlanner.Watermarks? {
        val window = effectiveContextWindowTokens()?.takeIf { it > 0 } ?: return null
        ensureContextFixedTokens()
        // The fixed share is plain text (system prompt + tool schemas), where the
        // estimator is within 0.66-1.18x; a ratio learned on history (images,
        // reasoning) must not inflate it into an "unusable" window.
        val ratio = contextCalibrationRatio().coerceAtMost(FIXED_RATIO_MAX)
        val fixed = ContextSizeMeter.calibrated(contextFixedTokens, ratio)
        val provider = currentProvider
        val model = currentModel
        val maxOut = if (provider != null && model != null) {
            minOf(GLOBAL_MAX_TOKENS_CEILING, provider.effectiveMaxOutputTokens(model))
        } else {
            16_384
        }
        return ContextTrimPlanner.watermarks(window, fixed, maxOut)
    }

    private fun trimMeasure(): (List<LLMMessage>) -> Int {
        val ratio = contextCalibrationRatio()
        val echo = reasoningEchoed()
        val fixed = contextFixedTokens
        return { history -> ContextSizeMeter.calibrated(ContextSizeMeter.estimateTokens(history, echo) + fixed, ratio) }
    }

    /** The frozen trim applied to a compacted history (measurement and requests share it). */
    private fun applyFrozenTrim(compacted: List<LLMMessage>): List<LLMMessage> {
        val state = trimState?.takeIf { trimStateSid == activeSessionId } ?: return compacted
        return ContextTrimPlanner.apply(compacted, state, trimOffloader) ?: run {
            // A cut-off key is gone (history rebuilt by retry / rerun / revert): plan again.
            AppLogger.info(TAG, "[ctx-trim] frozen plan no longer matches the history — dropped, will re-plan")
            trimState = null
            trimReplanPending = true
            compacted
        }
    }

    /**
     * Re-plans the trim when the frozen one no longer keeps the request under
     * the trigger (or after a compaction, or always on a tight window), down to
     * the target watermark. [allowCollapse]: L4 may drop whole iterations -
     * only once a model summary had its chance or none is available.
     * Returns the plan's result, or null when nothing was re-planned.
     */
    private fun replanTrim(site: String, allowCollapse: Boolean): ContextTrimPlanner.Result? {
        lastTrimPlanEscalates = false
        val wm = currentWatermarks() ?: return null
        // [T-ctx-trim-plan-window] A plan (and its collapse unlock) made for
        // another window is dropped before anything is measured: a larger
        // window gets its history back, a smaller one is planned afresh. The
        // window changes inside one session on a model or group switch and
        // when a group's cap is added, changed or removed.
        val planned = trimStateSid == activeSessionId && (trimState != null || trimCollapseUnlockedSid == activeSessionId)
        if (planned && !ContextTrimPlanner.planFitsWindow(trimStateWindow, wm.window)) {
            AppLogger.info(TAG, "[ctx-trim] the frozen plan was made for a ${trimStateWindow ?: 0} window, now ${wm.window} — dropped, will re-plan")
            trimState = null
            trimCollapseUnlockedSid = null
            trimReplanPending = true
        }
        // [T-ctx-trim-plan-marker] Same for a plan made on top of another
        // compaction marker (a manual /compact, an in-loop compaction, a
        // revert): the history it was sized for is not this one. The collapse
        // unlock stays - it belongs to the session, not to the marker.
        val markerId = _cachedLatestMarker?.id
        if (trimState != null && trimStateSid == activeSessionId && !ContextTrimPlanner.planFitsMarker(trimStateMarkerId, markerId)) {
            AppLogger.info(TAG, "[ctx-trim] the frozen plan was made on compaction marker ${trimStateMarkerId ?: "none"}, now ${markerId ?: "none"} — dropped, will re-plan")
            trimState = null
            trimReplanPending = true
        }
        val compacted = RequestContextBuilder.compacted(agentHistory, currentCompaction(), COMPACT_KEEP_RECENT_USER_TURNS)
        val measure = trimMeasure()
        val applied = applyFrozenTrim(compacted)
        val size = measure(applied)
        // [T-ctx-trim-trigger-margin] min(compaction line, watermark trigger).
        val trigger = ContextTrimPlanner.trigger(currentContextPolicy()?.first?.compactThreshold, wm)
        val tight = wm.mode != ContextTrimPlanner.Mode.NORMAL
        if (!tight && !trimReplanPending && size <= trigger) return null
        trimReplanPending = false
        if (!tight && size <= wm.target) return null
        val collapse = allowCollapse || tight || trimCollapseUnlockedSid == activeSessionId
        if (collapse) trimCollapseUnlockedSid = activeSessionId
        val options = ContextTrimPlanner.Options(
            stripReasoning = reasoningEchoed(),
            reasoningFloor = if (tight) 0 else 1,
            keepRecentIterations = if (tight) 1 else 3,
            allowCollapse = collapse,
        )
        // [g93 · 2026-12-07] ÖN ELEME: kademeli budama (kademe 1–2). Araç
        // gövdesini kırpmak ve tekrar eden araç sonucunu işaretlemek geri
        // dönüşsüz değil; yeterli olursa planlayıcı HİÇ çağrılmaz ve eski
        // turlar silinmez — konu kaybı en sık bu yoldan oluyordu.
        val pre = com.openminis.app.agent.context.ProgressiveTrimBridge.trim(
            messages = compacted,
            targetChars = com.openminis.app.agent.context.ProgressiveTrimBridge
                .targetCharsFor(wm.target),
        )
        if (pre.changed > 0) {
            AppLogger.info(TAG, "[ctx-trim] progressive site=$site ${pre.summary}")
        }
        val trimmedInput = pre.messages
        val result = if (pre.reached && pre.changed > 0) {
            // Ön eleme yetti: planlayıcı durumu boş, ölçüm gerçek.
            ContextTrimPlanner.Result(
                state = ContextTrimPlanner.State(),
                messages = trimmedInput,
                before = measure(compacted),
                after = measure(trimmedInput),
                target = wm.target,
                steps = listOf("progressive:${pre.changed} mesaj, ${pre.removedChars} karakter"),
            )
        } else {
            ContextTrimPlanner.plan(trimmedInput, wm.target, options, measure, trimOffloader)
        }
        trimState = result.state.takeUnless { it.isEmpty }
        trimStateSid = activeSessionId
        trimStateWindow = wm.window
        trimStateMarkerId = markerId
        lastTrimPlanEscalates = !collapse && ContextTrimPlanner.shouldEscalate(result.after, wm.target, trigger)
        AppLogger.info(
            TAG,
            "[ctx-trim] site=$site mode=${wm.mode} window=${wm.window} fixed=${wm.fixed} hard=${wm.hard} " +
                "trigger=$trigger target=${wm.target} before=${result.before} after=${result.after} " +
                "steps=${result.steps} collapse=${options.allowCollapse} reached=${result.reachedTarget} " +
                "echo=${options.stripReasoning} state=${result.state}",
        )
        return result
    }

    /**
     * Whether a model summary would free less than half of what this request
     * must lose to reach the target. Simulated without a model call: the same
     * slicing a real in-loop compaction applies (anchor = newest message, the
     * last user turns kept, the warm-up prune) with a placeholder summary of
     * [SIMULATED_SUMMARY_TOKENS]. Inside one long user turn the turn itself IS
     * the kept slice - field 2026-10-07 18:20: a compaction took 244K -> 226K
     * for a model call, and the collapse that followed did the real work.
     */
    private fun summaryWouldFreeLittle(measured: Int): Boolean {
        val wm = currentWatermarks() ?: return false
        val raw = RequestContextBuilder.simulatedSummaryGain(
            agentHistory, currentCompaction(), COMPACT_KEEP_RECENT_USER_TURNS, SIMULATED_SUMMARY_TOKENS,
        ) ?: return false
        val gain = ContextSizeMeter.calibrated(raw, contextCalibrationRatio())
        val needed = measured - wm.target
        val little = gain < needed / 2
        AppLogger.info(TAG, "[ctx-trim] summary would free ~$gain of $needed needed — ${if (little) "collapse first" else "compact"}")
        return little
    }

    /**
     * True when even the trimmed request would not fit under the hard
     * watermark - by the calibrated size AND by the raw estimate. When only
     * the ratio says "over", the existing valve sends once so the provider's
     * count can correct the ratio (settleWithoutCompacting); stopping here
     * instead would never send, never recalibrate, and stop every turn.
     */
    private fun trimmedOverHard(): Boolean {
        val wm = currentWatermarks() ?: return false
        val compacted = RequestContextBuilder.compacted(agentHistory, currentCompaction(), COMPACT_KEEP_RECENT_USER_TURNS)
        val trimmed = applyFrozenTrim(compacted)
        val calibrated = trimMeasure()(trimmed)
        val raw = ContextSizeMeter.estimateTokens(trimmed, reasoningEchoed()) + contextFixedTokens
        return calibrated > wm.hard && raw > wm.hard
    }

    internal fun calibrateContextSize(reportedTokens: Int): Boolean {
        val sample = ContextSizeMeter.calibrationRatio(reportedTokens, lastDispatchEstimate) ?: return false
        val model = lastDispatchModel?.id ?: currentModel?.id
        // [T-ctx-ratio-smoothing] Blend into the model's OWN history only; a
        // borrowed ratio is not evidence about this model.
        val own = model?.let { contextCalibrationRatios[it] }
        val updated = ContextSizeMeter.smoothed(own, sample)
        if (model != null) contextCalibrationRatios[model] = updated
        lastLearnedCalibration = updated
        lastCalibratedPair = Triple(lastDispatchEstimate, contextFixedTokens, model)
        // [CtxMeter] actual — the prediction made at dispatch vs what the
        // provider counted; `err` is how wrong this request's decision could be.
        val err = if (lastDispatchPredicted > 0) (lastDispatchPredicted - reportedTokens) * 100.0 / reportedTokens else 0.0
        AppLogger.info(
            TAG,
            "[CtxMeter] actual model=${model ?: "?"} predicted=$lastDispatchPredicted reported=$reportedTokens " +
                "err=${"%+.1f".format(err)}% estimate=$lastDispatchEstimate sample=${"%.3f".format(sample)} " +
                "ratio=${"%.3f".format(lastDispatchRatio)}→${"%.3f".format(updated)}" +
                if (own == null) " (first own sample)" else "",
        )
        return true
    }

    /**
     * A provider rejected the request as too long — ground truth that we
     * under-read it (a borrowed ratio after a model switch, a legacy session,
     * content the estimator under-reads). Raise this model's ratio so the retry
     * or next send compacts instead of being rejected again. Never lowers it.
     */
    internal fun noteContextOverflow(detail: String) {
        val model = lastDispatchModel?.id ?: currentModel?.id
        val window = lastDispatchWindow.takeIf { lastDispatchModel != null && it > 0 }
            ?: effectiveContextWindowTokens() ?: 0
        val current = contextCalibrationRatio(model)
        val requested = ContextSizeMeter.requestedTokens(detail)
        val raised = ContextSizeMeter.ratioAfterOverflow(current, lastDispatchEstimate, requested, window)
        if (model != null) contextCalibrationRatios[model] = raised
        lastLearnedCalibration = raised
        // [T-ctx-valve-rearm] The ratio now rests on the provider's own count,
        // not an extrapolation, so the uncalibrated send-once is spent: firing
        // it would re-send the request that was just rejected.
        sentPastExtrapolatedLimitThisLoop = true
        AppLogger.warning(
            TAG,
            "[CtxMeter] rejected predicted=$lastDispatchPredicted — provider rejected the request as too long — calibration model=${model ?: "?"} " +
                "${"%.2f".format(current)} → ${"%.2f".format(raised)} (estimated=$lastDispatchEstimate " +
                "statedTokens=${requested ?: "none"} window=$window); the next attempt will compact",
        )
    }

    /**
     * Re-derive calibration from the session's persisted usage rows: the last
     * row carrying BOTH its report and our estimate of the same request. No raw
     * size is carried over, so a compaction or revert done since cannot make
     * the next decision stale. Returns true when a pair was found.
     */
    /**
     * Reloading the SAME session keeps what this view model already learned: a
     * revert reloads through loadSession, and a ratio raised by a provider
     * rejection exists only in memory (a rejected request stamps no pair), so
     * wiping it let the retry go out uncompacted and be rejected again —
     * measured on the iOS twin of this code. In-memory values are never older
     * than the rows', so they win; a different session starts from scratch.
     */
    internal fun seedContextCalibration(usageJsons: List<String>): Boolean {
        val sid = realSessionId.ifEmpty { sessionId }
        val learned = if (sid.isNotEmpty() && calibrationSessionId == sid) {
            ContextSizeMeter.CalibrationState(contextCalibrationRatios.toMap(), lastLearnedCalibration, contextFixedTokens)
        } else {
            null
        }
        // [T-ctx-ratio-smoothing] Replay rows oldest → newest through the same
        // rule the live path uses, so a reload reproduces the smoothed ratio.
        val seeded = ContextSizeMeter.replayCalibration(usageJsons.mapNotNull(ContextSizeMeter::calibrationSample))
        val state = learned?.let { seeded.carryingOver(it) } ?: seeded
        contextCalibrationRatios.clear()
        contextCalibrationRatios.putAll(state.ratios)
        lastLearnedCalibration = state.lastLearned
        contextFixedTokens = state.fixedTokens
        lastDispatchEstimate = 0
        lastDispatchModel = null
        lastDispatchWindow = 0
        lastCalibratedPair = null
        // [T-ctx-valve-spend-survives-retry] The valve's spent state belongs to
        // the session's evidence like the ratios above: a different session
        // starts armed, the same session (revert/reload) keeps a rejection's spend.
        if (learned == null) sentPastExtrapolatedLimitThisLoop = false
        calibrationSessionId = sid
        AppLogger.info(
            TAG,
            "[CtxMeter] seed session=${sid.take(8)} samples=${seeded.samples} keptInMemory=${learned?.ratios?.size ?: 0} " +
                "ratios=${state.ratios.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${"%.3f".format(it.value)}" }}",
        )
        return seeded.samples > 0 || !learned?.ratios.isNullOrEmpty()
    }

    /**
     * Point the composer glow at the measurement. After a compaction or revert
     * [_lastTurnContextTokens] otherwise shows a context that no longer exists
     * until the next response replaces it.
     */
    private fun publishMeasuredContextUsage() {
        ensureContextFixedTokens()
        val measured = measureOutboundContextTokens()
        if (measured > 0) _lastTurnContextTokens.value = measured
    }

    /**
     * [T-ctx-warmup-fit] The raw-estimate budget a compaction's warm-up is
     * trimmed against ([RequestContextBuilder.trimWarmUpToFit]), or null when
     * it cannot be known yet (see [warmUpBudget]).
     */
    private fun currentWarmUpBudget(): Int? = warmUpBudget(
        window = effectiveContextWindowTokens(),
        compactThreshold = currentContextPolicy()?.first?.compactThreshold,
        ratio = contextCalibrationRatio(),
        fixedTokens = contextFixedTokens,
    )

    /** `"estimatedRequestTokens":…,"estimatedFixedTokens":…` for the usage row, or "". Same keys as iOS StoredTokenUsage. */
    private fun calibrationJsonFields(): String = lastCalibratedPair?.let { (est, fixed, model) ->
        val modelField = model?.let { ""","calibrationModelId":${JSONObject.quote(it)}""" } ?: ""
        ""","estimatedRequestTokens":$est,"estimatedFixedTokens":$fixed$modelField,"estimatorVersion":${ContextSizeMeter.ESTIMATOR_VERSION}"""
    } ?: ""

    // ---- [T-android-context-usage-hint] Context-window pressure surface ----
    //
    // Port of iOS [T-ios-context-usage-hint] / -realtime-crossing. Two paths
    // publish the same line, and they share one tracker so they cannot
    // double-announce the same threshold:
    //
    //   1. a turn ENDS (isStreaming true -> false) with real usage data;
    //   2. usage arrives MID-loop and crosses into a strictly higher tier —
    //      a long tool-running turn should not stay silent until it finishes.
    //
    // The glow reads [contextUsage] directly (live on every usage chunk, so
    // the border colour tracks pressure continuously), while the placeholder
    // line reads [contextUsageHint] (discrete, generation-keyed, retired by
    // focus/typing). Splitting them is what lets the glow update without
    // re-showing a line the user already dismissed.

    /**
     * Live context pressure, or null when there is nothing trustworthy to
     * show. Drives the composer's inner glow.
     *
     * [T-android-glow-threshold-only] This is a DERIVED view of
     * [_lastTurnContextTokens], not a value that publish events push into.
     *
     * It used to be assigned only inside `publishContextUsage`, which made the
     * glow an artifact of when that function happened to run rather than a
     * statement about the current context. Two consequences the user hit:
     * sending a message cleared the glow (the mid-loop path re-published with
     * `_lastTurnContextTokens` momentarily 0 — auto-compact zeroes it
     * deliberately at :4845 — and `ContextUsage.from` maps 0 to null), and a
     * turn that produced no usage chunk left the glow stuck at a stale tier.
     *
     * Deriving it fixes both by construction: the glow is on exactly while
     * measured usage sits at or above the warning threshold, and it changes
     * exactly when the measurement crosses a threshold. The discrete
     * placeholder LINE keeps its own gating in [_contextUsageHint] — that one
     * genuinely is event-driven (it must fire once, then be retired by focus
     * or typing), which is why the two are separate flows.
     */
    internal val contextUsage: StateFlow<ContextUsage?> =
        _lastTurnContextTokens
            .map { tokens ->
                // Re-resolve the window on every emission: switching model or
                // editing a group's contextLimitTokens changes the denominator
                // without changing the token count, and the glow must follow.
                // [2026-12-05] Rezerv, ıskartacı (ContextTrimPlanner) ile AYNI
                // kaynaktan: sağlayıcı tavanı, genel tavanla sınırlı. İki ayrı
                // hesap iki ayrı gerçek anlatır — kullanıcı "78%" görürken
                // sağlayıcı 400 dönerse hangisi doğru bilinmez.
                ContextUsage.from(tokens, effectiveContextWindowTokens(), currentOutputReserve())
            }
            .stateIn(
                viewModelScope,
                kotlinx.coroutines.flow.SharingStarted.Eagerly,
                null,
            )

    /**
     * The discrete placeholder line. A new [ContextUsageHint.generation] is
     * what makes the composer show a line; the composer retires it on typing
     * or a second focus and never resurrects it.
     */
    private val _contextUsageHint = MutableStateFlow<ContextUsageHint?>(null)
    internal val contextUsageHint: StateFlow<ContextUsageHint?> = _contextUsageHint.asStateFlow()

    /** Monotonic generation counter for [_contextUsageHint]. */
    private var contextHintGeneration = 0

    /** Shared upward-crossing / rate-limit state for both publish paths. */
    private val contextTierTracker = ContextTierCrossingTracker()

    /**
     * True when the turn now ending was stopped by the user.
     *
     * A cancelled turn must not produce a usage line: the figure would be for
     * a request the user deliberately abandoned, and it would land right as
     * they reach for the composer to redirect. Set by [cancelStream] and
     * cleared when the next turn starts.
     */
    private var lastTurnWasCancelled = false

    /**
     * Publish context pressure for the turn that just produced [usedTokens].
     *
     * @param crossingOnly when true this is a MID-loop observation, which
     *   only shows a line on a genuine upward crossing. Loop-end passes false
     *   and shows a line for any non-normal tier, deduplicated against a
     *   crossing the mid-loop path may have just announced.
     *
     * Silent for sub-agent / helper view models: those run headless and have
     * no composer to write to, so a line there would be pure overhead. Also
     * silent below the warning threshold, which is what keeps the feature
     * invisible until it has something worth saying.
     */
    internal fun publishContextUsage(crossingOnly: Boolean) {
        if (isHelper) return
        val usage = ContextUsage.from(
            usedTokens = _lastTurnContextTokens.value,
            windowTokens = effectiveContextWindowTokens(),
        )
        // The glow is derived from [contextUsage] and needs no assignment
        // here — see its KDoc. This function now decides only whether the
        // discrete placeholder LINE should appear.
        if (usage == null) return

        val now = System.currentTimeMillis()
        val crossed = contextTierTracker.observe(usage.tier, now)
        if (usage.tier == ContextUsage.Tier.NORMAL) return
        if (crossingOnly && !crossed) return
        // Loop end: skip a line the mid-loop path just showed for this tier.
        if (!crossingOnly && !crossed &&
            contextTierTracker.recentlyFired(usage.tier, now)
        ) return

        contextHintGeneration += 1
        _contextUsageHint.value = ContextUsageHint(
            generation = contextHintGeneration,
            text = "",  // resolved at render time — see composerContextUsageText
            highlights = listOf(
                "${usage.percent}%",
                TokenCountFormatter.sizePair(usage),
            ),
            tier = usage.tier,
        ).withQuota(composerQuotaPart())
        contextTierTracker.markFired(usage.tier, now)
        AppLogger.info(
            TAG,
            "[ContextUsage] hint gen=$contextHintGeneration tier=${usage.tier} " +
                "${usage.percent}% (${usage.usedTokens}/${usage.windowTokens}) " +
                "crossingOnly=$crossingOnly crossed=$crossed",
        )
    }

    /**
     * [T-ctx-usage-after-compact] Replace the placeholder line after a
     * successful compaction (manual, long-press or automatic in-loop — all
     * finish in [compactAllImpl]'s `finally`) with the post-compaction
     * estimate. Mirrors
     * iOS `announceContextUsageAfterCompaction`.
     *
     * The composer keeps showing the last presented line until the user
     * types, and ignores a null hint, so without a NEW generation the
     * pre-compaction figure (often 80%+) stayed on screen and compaction
     * looked like it had done nothing. Unlike [publishContextUsage] this is
     * shown at any tier: the point is to report the drop. The glow already
     * follows via [publishMeasuredContextUsage] → [_lastTurnContextTokens].
     *
     * Records the (usually lower) tier so a later climb back over 70% / 80%
     * counts as a fresh crossing, but deliberately does not `markFired`: the
     * next loop-end line carries the real reported size and must not be
     * deduplicated against this estimate.
     */
    /**
     * [T-quota-composer-hint] The current model's quota for the composer's
     * usage line, from data the quota store already holds (no request here:
     * the store refreshes on its own schedule). null when the model has no
     * quota data - the line is then the context figures alone, as before.
     */
    private fun composerQuotaPart(): com.openminis.app.quota.QuotaComposerHintRules.Segment? {
        val entryId = _activeEntryId.value ?: return null
        val entry = providerRepository.config.value.modelEntries.find { it.id == entryId } ?: return null
        val st = com.openminis.app.quota.QuotaStore.state.value
        val locale = context.resources.configuration.locales[0] ?: java.util.Locale.getDefault()
        return com.openminis.app.quota.QuotaComposerHintRules.segment(
            st.modelView(entry.providerInstanceId, entry.model.id), st.pools,
            locale = locale, strings = com.openminis.app.ui.quota.QuotaResourceStrings(context),
        )
    }

    private fun ContextUsageHint.withQuota(seg: com.openminis.app.quota.QuotaComposerHintRules.Segment?): ContextUsageHint {
        seg ?: return this
        return copy(
            quotaText = seg.text,
            quotaHighlight = seg.highlight,
            quotaTier = when (seg.level) {
                com.openminis.app.quota.QuotaLevel.normal -> ContextUsage.Tier.NORMAL
                com.openminis.app.quota.QuotaLevel.low -> ContextUsage.Tier.WARNING
                com.openminis.app.quota.QuotaLevel.depleted -> ContextUsage.Tier.CRITICAL
            },
        )
    }

    /**
     * [T-port-composer-hint-debug] DEV_TOOLS builds only (the
     * `debug.chat.usageHint` RPC): publish a composer usage line with chosen
     * figures as a new generation, so the context / quota carousel can be
     * tested without filling 70% of a context window. [useLiveQuota] takes the
     * quota page from the quota store, like a real line; otherwise [quota]
     * (null = context page only). Returns null and changes nothing in a
     * release build.
     */
    internal fun debugShowContextUsageHint(
        percent: Int,
        windowTokens: Int,
        quota: DebugUsageHint.Quota?,
        useLiveQuota: Boolean,
    ): ContextUsageHint? {
        if (!com.openminis.app.BuildConfig.DEV_TOOLS) return null
        contextHintGeneration += 1
        val base = DebugUsageHint.build(contextHintGeneration, percent, windowTokens, quota)
        val hint = if (useLiveQuota) base.withQuota(composerQuotaPart()) else base
        _contextUsageHint.value = hint
        AppLogger.info(TAG, "[ContextUsage] DEBUG hint gen=$contextHintGeneration tier=${hint.tier} percent=$percent quota=${hint.quotaText != null}")
        return hint
    }

    private fun announceContextUsageAfterCompaction() {
        if (isHelper) return
        val usage = ContextUsage.from(
            usedTokens = _lastTurnContextTokens.value,
            windowTokens = effectiveContextWindowTokens(),
        ) ?: return
        contextTierTracker.observe(usage.tier, System.currentTimeMillis())
        contextHintGeneration += 1
        _contextUsageHint.value = ContextUsageHint(
            generation = contextHintGeneration,
            text = "",  // resolved at render time — see composerContextUsageText
            highlights = listOf(
                "${usage.percent}%",
                TokenCountFormatter.sizePair(usage),
            ),
            tier = usage.tier,
        ).withQuota(composerQuotaPart())
        AppLogger.info(
            TAG,
            "[ContextUsage] post-compact hint gen=$contextHintGeneration tier=${usage.tier} " +
                "${usage.percent}% (${usage.usedTokens}/${usage.windowTokens})",
        )
    }

    /**
     * Latest compact summary for the current session, loaded from the DB on
     * [loadSession] and re-populated after [compactAll] finishes. When non-null,
     * [effectiveAgentHistory] prepends it as a `<context-summary>` user message
     * so the model sees a condensed recap of the turns we folded away while
     * keeping the full [agentHistory] on disk as an audit trail. Mirrors iOS
     * Phase-B compact semantics (summary synthesized at inference time, never
     * baked back into agentHistory).
     */
    internal val _compactSummary = MutableStateFlow<String?>(null)
    val compactSummary: StateFlow<String?> = _compactSummary.asStateFlow()

    /** True when a compact-summary LLM call is in flight (UI disables further sends). */
    private val _isCompacting = MutableStateFlow(false)
    val isCompacting: StateFlow<Boolean> = _isCompacting.asStateFlow()

    /**
     * [T-android-compact-progress] Live progress of the in-flight compaction.
     *
     * Compaction could previously run for many minutes behind a single
     * unchanging "compacting" flag, which is indistinguishable from a hang —
     * the reported symptom was users staring at it for 15-20 minutes with no
     * way to tell whether it was working or wedged. This carries enough state
     * for the UI to show real movement: elapsed seconds, which segment of a
     * split is running, and how deep the split went.
     */
    data class CompactProgress(
        /** When the whole compaction started, for elapsed-time display. */
        val startedAtMs: Long,
        /** Recursion depth currently executing (0 = whole history, >0 = a split half). */
        val depth: Int = 0,
        /** Leaf LLM calls issued so far, across all segments. */
        val callsIssued: Int = 0,
        /** Total leaf calls allowed before the budget aborts the run. */
        val callBudget: Int = MAX_COMPACT_LLM_CALLS,
        /** Seconds the whole run is allowed before it is cancelled. */
        val timeoutSeconds: Int = 0,
        /**
         * [T-android-compact-fallback] Model actually executing the summary
         * right now — it changes mid-run when fallback switches providers.
         * Without this the UI kept showing the session's model while a
         * different one was doing the work, which is how "it didn't switch"
         * looks from the outside even when it did.
         */
        val modelName: String? = null,
    )

    private val _compactProgress = MutableStateFlow<CompactProgress?>(null)
    val compactProgress: StateFlow<CompactProgress?> = _compactProgress.asStateFlow()

    /**
     * Leaf LLM calls issued by the current compaction. Reset at the start of
     * each run; read/incremented from the split recursion, which can interleave
     * across suspension points, hence atomic.
     */
    private val compactCallsIssued = java.util.concurrent.atomic.AtomicInteger(0)

    /**
     * The running compaction's job, so the UI can offer a Cancel affordance.
     * Cancelling routes through the same `finally` that clears the lock, so a
     * user-cancelled compaction leaves no state behind.
     */
    private var compactJob: Job? = null

    /** Cancel an in-flight compaction. No-op when nothing is running. */
    fun cancelCompact() {
        val job = compactJob ?: return
        if (!job.isActive) return
        AppLogger.info(TAG, "[Compact] cancelled by user")
        job.cancel(CancellationException("compact cancelled by user"))
    }

    /** Current auto-retry attempt number (0 = not retrying, 1..MAX = nth retry in flight). */
    internal val _autoRetryAttempt = MutableStateFlow(0)
    val autoRetryAttempt: StateFlow<Int> = _autoRetryAttempt.asStateFlow()

    /** Seconds remaining in the current auto-retry countdown (0 = not counting down). */
    internal val _autoRetryCountdown = MutableStateFlow(0)
    val autoRetryCountdown: StateFlow<Int> = _autoRetryCountdown.asStateFlow()

    /** [T-android-retry-badge] Retries per ladder, for the badge's "1/3". */
    val autoRetryMax: Int get() = AUTO_RETRY_DELAYS_SEC.size

    /**
     * [T-android-retry-badge] This generation's automatic retries so far, for
     * the badge's detail sheet. In memory only: emptied when the generation
     * ends (streaming stops); each retry is also logged.
     */
    internal val _retryLog = MutableStateFlow<List<RetryRecord>>(emptyList())
    val retryLog: StateFlow<List<RetryRecord>> = _retryLog.asStateFlow()

    @Suppress("unused")
    private val retryLogReset = viewModelScope.launch {
        _isStreaming.collect { streaming ->
            if (!streaming && _retryLog.value.isNotEmpty()) _retryLog.value = emptyList()
        }
    }

    // [T-android-stale-streamjob-clears-isstreaming] @Volatile so cross-coroutine
    // reads (the orphaned previous streamJob's tail block running on a different
    // dispatcher) see the latest assignment. Without it, an old job's
    // `if (streamJob === thisJob)` guard could read a cached reference and
    // wrongly reset _isStreaming on the new live job — the exact race a user hit
    // 2026-06-12 20:22:26 / 20:23:25 (cancel → resume → cancel → retry, where
    // the cancelled resume's finally fired ~2s after the new retry was already
    // streaming, hiding the Stop button while the new turn was live).
    @Volatile
    internal var streamJob: Job? = null
    internal var currentProvider: LLMProvider? = null
    internal var currentModel: LLMModel? = null

    /**
     * Does the CURRENTLY RESOLVED main model natively consume image pixels?
     *
     * Single source of truth for the three decisions that must agree: whether
     * `read_image` is exposed at all ([agentTools]), whether an attached image
     * is replaced by a Vision Group placeholder ([visionPlaceholderFor]), and
     * whether `read_image` returns pixels or routes through the Vision Group
     * ([executeReadImageTool]).
     *
     * [T-android-vision-native-check-misses-image_input] These three each used
     * to inline `inputModalities.map { it.lowercase() }.contains("image")`,
     * which only LOWERCASES. Provider APIs disagree on the spelling: OpenAI /
     * OpenRouter report "image_input", models.dev reports bare "image" (see
     * [normalizeModalityName]). So a model advertising "image_input" was read
     * as vision-capable by [hasImageInput] — which normalizes, and is what
     * `ProviderRepository.resolveVisionCandidates` filters Vision Group members
     * by — but as text-only here. A model that could see perfectly well would
     * therefore get its `read_image` result detoured through the Vision Group
     * and come back as a second-hand text description, exactly the complaint in
     * the 2026-08-28 report (which turned out to have a different cause).
     *
     * Reusing [hasImageInput] keeps this check and the Vision Group's member
     * filter on one definition, so the two can no longer disagree.
     */
    private val currentModelHasNativeVision: Boolean
        get() = currentModel?.hasImageInput == true

    /**
     * [T-token-attribution-snapshot] Which model actually served the turn being
     * persisted, for the message's attribution columns.
     *
     * Built from `currentModel` + `_activeEntryId` — the live request context —
     * and deliberately NOT from the session row. Automatic failover rewrites
     * `sessions.model_id` mid-turn (see the fallback path that reassigns
     * `_activeEntryId` / `currentModel` when a candidate fails), so a session
     * read at persist time can name a model that never produced this message.
     * Both fields here are updated by that same fallback path, so they always
     * describe the model that actually responded.
     */
    private fun currentModelSnapshot(): com.openminis.app.data.model.ModelAttributionSnapshot? {
        val model = currentModel ?: return null
        val entry = _activeEntryId.value?.let { id ->
            providerRepository.config.value.modelEntries.find { it.id == id }
        }
        val instance = entry?.let { providerRepository.instance(it.providerInstanceId) }
        return com.openminis.app.data.model.ModelAttributionSnapshot(
            modelId = model.id,
            displayName = model.displayName,
            // `.name` is the enum's stable rawValue, never the localized
            // displayName — grouping on display strings is what produced the
            // duplicate "Google" / "Gemini" / "Google Gemini" sections.
            providerTypeRaw = instance?.providerType?.name ?: "",
            providerInstanceId = entry?.providerInstanceId,
        )
    }

    /**
     * [MINIS-OZEL 11.1] Records one completed request against the instance's
     * free-tier counter.
     *
     * Deliberately silent: no counter state on failure, no UI, no throw. A
     * budget display that can break a model call would be worse than a budget
     * display that is occasionally one request behind.
     *
     * The reset zone comes from the vendor profile, because a day ends at a
     * different moment for Gemini (Pacific) than for Groq (UTC) — and a budget
     * that resets at the wrong hour is wrong for the whole hour.
     */
    private fun recordFreeTierUsage(usage: com.openminis.app.data.model.LLMUsage?) {
        if (usage == null) return
        runCatching {
            val instanceId = currentModelSnapshot()?.providerInstanceId ?: return
            val instance = providerRepository.instance(instanceId) ?: return
            val profile = com.openminis.app.provider.FreeTierLimits
                .profileFor(context, instance.effectiveBaseURL)
            val tokens = usage.inputTokens.toLong() +
                usage.outputTokens.toLong() +
                (usage.cacheReadInputTokens?.toLong() ?: 0L) +
                (usage.cacheCreationInputTokens?.toLong() ?: 0L)
            // [g94 · 2026-12-07] Jeton atfı: bu, jetonun geçtiği GERÇEK nokta.
            // Ölçülen arıza: UsageAttribution çekirdeği + ekranı yazıldı ama
            // hiçbir çağrı kaydı üretilmediği için ekran boş açılıyordu.
            com.openminis.app.agent.usage.UsageLedger.record(
                who = com.openminis.app.agent.usage.UsageAttribution.MAIN,
                modelId = currentModelSnapshot()?.modelId,
                tokens = tokens.toInt(),
            )
            com.openminis.app.provider.FreeTierLimits.UsageCounter.record(
                context = context,
                instanceId = instanceId,
                tokens = tokens,
                resetTz = profile?.resetTz ?: "UTC",
            )
        }
    }

    /** Structured agent history for the agent loop (contentParts-based). */
    internal val agentHistory = mutableListOf<LLMMessage>()

    /**
     * [37084] When the current turn began. The turn diff and the undo plan are
     * "everything the journal recorded after this instant", so the value must be
     * stamped BEFORE the first tool call, not after the model answers.
     */
    private var turnStartedAtMs: Long = 0L

    /**
     * [37081/37084] One-off notices for the user: budget stop, turn summary.
     * A SharedFlow (not StateFlow) because a notice is an event: the same
     * "3 dosya değişti" must not reappear on every recomposition.
     */
    private val _ozelNotice = kotlinx.coroutines.flow.MutableSharedFlow<String>(
        extraBufferCapacity = 4,
    )
    val ozelNotice: kotlinx.coroutines.flow.SharedFlow<String> = _ozelNotice.asSharedFlow()

    /**
     * [37085] The last thing the user asked for, used only to narrow the tool
     * schema. Deliberately NOT persisted and not part of the transcript: it is
     * an input to schema construction, not a fact about the conversation. A
     * sub agent or a resumed run starts with "" and therefore gets the full
     * schema, which is the safe default.
     */
    internal var lastUserIntent: String = ""

    /**
     * [F12 · 2026-12-02] `tool_catalog.load` ile açılmış araçlar.
     *
     * Oturum kapsamlı: model bir aracı açtıysa sonraki mesajlarda da elinde
     * olsun. Sıfırlanması için bir neden yok — "açtım, bir sonraki mesajda
     * kayboldu" davranışı modele güvenilmez bir dünya gösterir.
     */
    private val toolCatalogLoaded = mutableSetOf<String>()

    /**
     * [F15 · 2026-12-02] Hesap havuzu sağlığı: giriş kimliği → soğuma.
     *
     * Neden: yedek zinciri vardı ama sırası **sabitti** — limiti dolmuş hesap
     * her turda yeniden birinci deneniyor, 429 alınıyor, sonra yedeğe
     * geçiliyordu. Yani her mesaj bir başarısız çağrı + gecikme ödüyordu.
     * Soğuk hesap sıranın sonuna düşer (atılmaz — bkz. ProviderPool.order).
     */
    // [F16] Tek kaynak: `ProviderHealthRegistry`. Alan kaldırıldı — artık
    // okuma da yazma da oradan. [T-android-recentlyfailed-init-order] riski
    // ortadan kalktı: erişilen şey bir nesne sabiti (object), alan değil.

    /**
     * [F13 · 2026-12-02] **Yönlendirme sabitleyici** — önbellek için.
     *
     * ## Ölçülen çelişki
     *
     * `lastUserIntent` her `sendMessage`'da değişiyor → `ToolRouter` şemayı her
     * turda yeniden daraltıyor → **araç şeması her turda değişiyor**. Sağlayıcı
     * önbelleği önek eşleşmesiyle çalıştığı için bu, önbelleği **her turda**
     * kırıyor.
     *
     * Sayı: araç şemaları 3 662 jeton. Önbellek okuması girdi fiyatının ~%10'u
     * → kararlı önek ~366 jeton maliyetinde. Kararsız önek 3 662 jeton. Yani
     * **sabitlik ~3 300 jeton/tur kazandırır**; yönlendirme en fazla ~1 500
     * tasarruf eder. Sabitlik kazanır.
     *
     * ## Çözüm: yalnız BÜYÜ
     *
     * Kümülatif birleşim: bir turda gereken araçlar kalıcı olarak eklenir,
     * hiçbiri çıkarılmaz. Odaklı bir oturumda şema 1-3 kez değişir, her turda
     * değil. Oturum değişince küme sıfırlanır (kimlik anahtarlı).
     */
    private val toolRouterSticky = mutableSetOf<String>()
    private var toolRouterStickySession: String = ""

    /** [F13] Oturum değiştiyse sabitleyiciyi sıfırla. */
    private fun refreshRouterStickySession(session: String) {
        if (toolRouterStickySession != session) {
            toolRouterStickySession = session
            toolRouterSticky.clear()
        }
    }

    /**
     * All agent tool definitions, recomputed on each read so the memory
     * toggle gate (see [_memoryEnabled]) takes effect immediately when
     * the user flips /memory mid-session without forcing a VM rebuild.
     * The cost is negligible — [AgentTools.makeAgentTools] just builds a
     * fixed list of definition objects, no I/O.
     */
    internal val agentTools: List<AgentToolDefinition>
        get() = agentToolsFor("", currentToolRouterAllowed())

    /** [F12] Daraltılmamış liste — katalog bu listeye göre kurulur. */
    private fun agentToolsFull(): List<AgentToolDefinition> = agentToolsFor("")

    /**
     * [37085] Niyet: ayar kapalıysa boş (daraltma yok), açıksa son kullanıcı
     * isteği. **Tek yerde** okunur: iki yerde okunan bir ayar, biri
     * değiştiğinde sessizce ayrışır.
     */
    private fun currentToolRouterIntent(): String {
        if (!com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.TOOL_ROUTER,
            )
        ) return ""
        // [F13] Önbellek için sabitlik: bu turda gereken araçlar kümülatif
        // birleşime eklenir, hiçbiri çıkarılmaz. Neden: şema her turda
        // değişirse sağlayıcı önbelleği hiç tutmaz (bkz. toolRouterSticky KDoc).
        refreshRouterStickySession(activeSessionId)
        // [F13] Kural tek yerde: ToolRouter.accumulatingAllowed (saf, testli).
        toolRouterSticky.addAll(
            com.openminis.app.agent.router.ToolRouter
                .accumulatingAllowed(toolRouterSticky.toSet(), lastUserIntent),
        )
        // Niyet metni yerine HAZIR LİSTE geçilir: anahtar sözcük eşleşmesine
        // dayanmaz, bu yüzden isim↔anahtar uyuşmazlığı aracı sessizce düşürmez.
        return toolRouterSticky.joinToString(" ")
    }

    /**
     * [F13] Bu tur için izin listesi; `null` = daraltma yok.
     *
     * `agentTools` ve `catalogHint` aynı kararı iki kez okur; tek fonksiyondan
     * okumak, iki okumanın ayrışmasını (biri eski küme, biri yeni) imkânsız kılar.
     */
    private fun currentToolRouterAllowed(): List<String>? {
        currentToolRouterIntent()
        return if (toolRouterSticky.isEmpty()) null else toolRouterSticky.toList()
    }

    private fun agentToolsFor(
        intentTextValue: String,
        allowedOverride: List<String>? = null,
    ): List<AgentToolDefinition> =
        AgentTools.makeAgentTools(
            intentText = intentTextValue,
            // [T-android-vision-group / GH#182] The main model's own vision
            // capability. When false but a Vision Group is configured, read_image
            // is still exposed and routes through the group (see
            // executeReadImageTool). Note pre-vision-group Android always passed
            // the default `true` here, so read_image was already always exposed;
            // threading the real flag lets a text-only model without a Vision
            // Group correctly LOSE the tool (iOS parity), while a configured
            // Vision Group keeps it.
            supportsImageInput = currentModelHasNativeVision,
            visionGroupConfigured = com.openminis.app.tools.VisionGroupResolver.isConfigured(
                providerRepository, context,
            ),
            memoryEnabled = _memoryEnabled.value,
            isHelper = isHelper,
            // F7: derinlik kuralı şemada da geçerli — izin veren ile gösteren
            // aynı fonksiyondan okur (`SwarmPlanner.mayDelegate`).
            delegateAllowed = com.openminis.app.agent.team.SwarmPlanner.mayDelegate(agentDepth),
            delegateEnabled = com.openminis.app.tools.AgentToolSwitch.AGENTS.isEnabled(context),
            browserEnabled = com.openminis.app.tools.AgentToolSwitch.BROWSER.isEnabled(context),
            // [T-sub-agents-v1] Rebuilt on every schema build (this property is
            // not cached), so renaming a sub agent takes effect on the next
            // request and the enum can never advertise a name the resolver
            // would reject.
            rosterNames = providerRepository.subAgents.map { it.name },
            userAskExposed = userAskExposedThisRun,
            // [MINIS-OZEL 11.1] Two switches, both must be on: the app-wide
            // Notes flag (Settings › Minis X) and the per-tool switch
            // (Settings › Agent Tools). The app-wide one wins when off, because
            // the screen that owns the other switch is hidden in that case.
            notesEnabled = com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.NOTES,
            ) && com.openminis.app.tools.AgentToolSwitch.NOTES.isEnabled(context),
            // [MINIS-OZEL 11.3.1] One switch: the journal has no per-tool toggle
            // because turning it off would only hide the history from the model
            // while the entries keep being written.
            journalEnabled = com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.JOURNAL,
            ),
            // [MINIS-OZEL 11.3.1] The acceptance-criteria tool.
            acceptanceEnabled = com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.ACCEPTANCE_CRITERIA,
            ),
            // [37118] Sanal ekran aracı — anahtar kapalıysa şemada yok.
            screenEnabled = com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.VIRTUAL_SCREEN,
            ),
            // [MINIS-OZEL 11.4 S2] Only a team with enough members is runnable;
            // advertising an unrunnable team would spend a turn on a refusal.
            // Read from disk each build: the roster is a handful of small JSON
            // files and this property is deliberately uncached.
            teamNames = if (isHelper) emptyList() else {
                com.openminis.app.data.team.TeamStore.list(context)
                    .filter { it.members.size >= com.openminis.app.data.team.Team.MIN_MEMBERS }
                    .map { it.name }
            },
            // [MINIS-OZEL 11.5 · 37060] The third kind. `isHelper` alone cannot
            // express a member: it needs subagent_task, its own memory and a
            // stream slot, which the helper flag switches off. The belt is
            // filtered by MemberToolBelt in AgentTools, so passing the role and
            // the declared tools here is what makes TeamMember.tools real.
            agentKind = agentKind,
            memberRole = memberConfig?.role.orEmpty(),
            memberTools = memberConfig?.tools.orEmpty(),
            // [37065] `ask_teammate`'s enum: the model cannot invent a colleague
            // name that the resolver would reject, the same rule the sub agent
            // roster follows.
            memberPeers = memberConfig?.peers.orEmpty(),
            // [F12] Katalogdan açılmış araçlar. Boş = daraltma davranışı eski.
            catalogExtras = toolCatalogLoaded.toList(),
            allowedOverride = allowedOverride.orEmpty(),
        )

    /**
     * [T-sub-agents-resume] Restart sub agent runs the app lost when it was
     * killed.
     *
     * Everything needed is already on disk, which is why resume needs no new
     * persistence: the child session row carries its parent and the parent's
     * tool_use id, and the parent block's payload carries the title and the
     * agent name. (A delegation that never STARTED is the opposite case — it
     * has no child session and no stored args, so it can only be surfaced as
     * "Never started", never resumed.)
     *
     * With no `child_session_id` every interrupted run of this conversation is
     * resumed, which is the common case after a restart.
     */
    internal fun executeResumeAgents(argsJson: String): ToolExecutionResult {
        val o = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val toolTitle = o.optString("tool_title", "").ifEmpty { "resume sub agents" }
        val hr = com.openminis.app.agent.jobs.HelperRunner
        if (isHelper) {
            return ToolExecutionResult(
                hr.rejectionJson("depth_limit", "A sub agent cannot resume another."),
                false, toolTitle = toolTitle,
            )
        }
        val wanted = o.optString("child_session_id", "").trim()
        val candidates = interruptedChildIds(activeSessionId)
            .let { all -> if (wanted.isEmpty()) all else all.filter { it == wanted } }
        if (candidates.isEmpty()) {
            return ToolExecutionResult(
                JSONObject()
                    .put("ok", true).put("resumed", 0)
                    .put(
                        "detail",
                        if (wanted.isEmpty()) {
                            "No interrupted sub agents in this conversation."
                        } else {
                            "That sub agent is not interrupted; nothing to resume."
                        },
                    ).toString(),
                true, toolTitle = toolTitle,
            )
        }
        // Resuming is a real run: it has to respect the same concurrency the
        // delegate path does, or a restart with five lost agents would start
        // five at once.
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val resumed = org.json.JSONArray()
        val deferred = org.json.JSONArray()
        // [T-android-subagent-prompt-parity] Three outcomes, not two. A resume
        // that cannot start because every slot is busy is QUEUED — it starts on
        // its own as soon as one frees, exactly as a fresh delegation does
        // (iOS HelperRunner.swift:1436). Android used to fold that case into
        // the failure bucket and tell the model "None could be resumed.", which
        // is both untrue and actively harmful: the model's reasonable reaction
        // to a failed resume is to re-delegate the task from scratch, throwing
        // away the partial work the resume existed to keep.
        val queued = org.json.JSONArray()
        for (childId in candidates) {
            when {
                // [T-new-limits] This conversation's own sub agent slots.
                registry.canStartChildJob(activeSessionId) -> {
                    if (resumeInterruptedChild(childId)) resumed.put(childId) else deferred.put(childId)
                }
                enqueueResume(childId) -> queued.put(childId)
                // The backlog itself is full — a real refusal, and the only
                // case where the model should act.
                else -> deferred.put(childId)
            }
        }
        return ToolExecutionResult(
            JSONObject()
                // Queued counts as success: it WILL run, unattended.
                .put("ok", resumed.length() > 0 || queued.length() > 0)
                .put("resumed", resumed.length())
                .put("child_session_ids", resumed)
                .also { if (deferred.length() > 0) it.put("failed", deferred) }
                .also { if (queued.length() > 0) it.put("queued", queued) }
                .put(
                    "detail",
                    buildList {
                        if (resumed.length() > 0) {
                            add(
                                "${resumed.length()} sub agent(s) restarted; each reports back as a new " +
                                    "message when it finishes. Do not re-delegate them. Elapsed and turn " +
                                    "counts cover only the resumed part.",
                            )
                        }
                        // Byte-identical to iOS's queued-resume detail.
                        if (queued.length() > 0) {
                            add("All slots are busy; this resume is queued and starts when one frees.")
                        }
                        if (deferred.length() > 0 && resumed.length() == 0 && queued.length() == 0) {
                            add("None could be resumed.")
                        }
                    }.joinToString(" "),
                )
                .toString(),
            true, toolTitle = toolTitle,
        )
    }

    /**
     * [T-sub-agents-resume] Build the child view model for a resumed run.
     *
     * Same shape the delegate path uses; the resumed child keeps its OWN
     * session (and therefore its transcript and the work it already did) and
     * only gets a fresh job and budget.
     */
    private fun createChildViewModel(
        childId: String,
        parentSid: String,
        toolId: String,
        jobId: String,
        subAgent: com.openminis.app.data.model.SubAgentDefinition,
        maxTurns: Int,
        /**
         * [T-sub-agents-resume] The original task title. It feeds the child's
         * identity preamble ("A parent agent delegated ONE focused task to you:
         * …"), and a resumed child's first message is the resume notice, which
         * does not restate the task — so an empty title here leaves it with no
         * statement of what it was asked to do outside its own transcript.
         */
        title: String,
    ): ChatViewModel =
        // [T-android-vm-store-dual-pool] A sub agent is CREATED here, so this is
        // where the CHILD pool is claimed. The tag is sticky, so the read-only
        // transcript path cannot later reclassify it.
        com.openminis.app.debug.HeadlessChatRunner.viewModelFor(
            context, childId, com.openminis.app.ui.chat.ChatViewModelStore.PoolKind.CHILD,
        ).also {
            it.helperConfig = com.openminis.app.agent.jobs.HelperConfig(
                parentSessionId = parentSid, parentToolUseId = toolId, jobId = jobId,
                maxTurns = maxTurns, title = title,
                tierUsed = com.openminis.app.agent.jobs.HelperModelTier.PRIMARY,
                agentName = subAgent.name.takeIf { !subAgent.isBuiltIn },
                agentInstructions = subAgent.instructions,
                minutes = com.openminis.app.agent.jobs.HelperRunner.DEFAULT_MINUTES,
                // F7: sürdürülen iş de ağacın içinde kalır — ebeveynin bir altı.
                // Sabit `1` yazmak, torun bir iş sürdürüldüğünde derinliği
                // geri sıfırlardı.
                depth = agentDepth + 1,
            )
            it.helperStartedAtMs = System.currentTimeMillis()
            it.adoptBrowserTabPool(browserTabPool)
        }

    /**
     * [T-sub-agents-resume] Restart ONE interrupted child.
     *
     * Rebuilds the run from disk — there is no persisted registry, so the child
     * row and the parent block are the only sources. The budget starts fresh:
     * the original deadline passed while the app was dead, and re-applying it
     * would kill the run immediately.
     */
    /**
     * [T-android-subagent-prompt-parity] Park a resume in the shared delegation
     * queue so it starts by itself when a slot frees (iOS HelperRunner.swift:1436).
     *
     * Carries [HelperRunner.QUEUED_RESUME_CHILD_KEY] so the single drain
     * callback can tell this apart from a fresh delegation — see
     * [startQueuedDelegation]. Returns false only when the backlog is also
     * full, which is the one case the model has to act on.
     */
    private fun enqueueResume(childId: String): Boolean {
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val parentSid = activeSessionId
        if (parentSid.isEmpty()) return false
        // Same registration the delegate path does: only a live view model can
        // re-enter a queued item, and the counter feeds the queue's self-heal.
        registry.registerQueuedStarter(parentSid) { item ->
            startQueuedDelegation(item.argsJson, item.toolUseId)
        }
        registry.registerInterruptedCounter(parentSid) { countInterruptedChildren(parentSid) }
        val args = try {
            JSONObject()
                .put(com.openminis.app.agent.jobs.HelperRunner.QUEUED_RESUME_CHILD_KEY, childId)
                .toString()
        } catch (_: Exception) {
            return false
        }
        return registry.enqueueDelegation(
            com.openminis.app.agent.jobs.AgentJobRegistry.QueuedDelegation(
                parentSessionId = parentSid,
                argsJson = args,
                // The resumed run re-derives its own tool_use id from the
                // child's parent block, so the queue entry only needs a unique
                // key — reusing a real tool id here would collide with the
                // block the original delegation still owns.
                toolUseId = resumeQueueKey(childId),
            ),
        )
    }

    private fun resumeInterruptedChild(childId: String): Boolean {
        val hr = com.openminis.app.agent.jobs.HelperRunner
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val parentSid = activeSessionId
        // Locate the parent block that owns this child, for the title, the
        // agent name and the tool_use id the resumed run must write back to.
        var toolId = ""
        var title = ""
        var agentName: String? = null
        outer@ for (m in _messages.value) {
            if (m.role != "assistant") continue
            for (b in m.toolBlocks) {
                if (b.kind != "tool_use") continue
                if (!hr.isSubAgentToolName(b.toolName)) continue
                val o = runCatching { JSONObject(b.content) }.getOrNull() ?: continue
                if (o.optString("child_session_id") != childId) continue
                toolId = b.id
                title = b.toolTitle.ifEmpty { o.optString("title", "") }
                agentName = o.optString("agent", "").ifEmpty { null }
                break@outer
            }
        }
        if (toolId.isEmpty()) {
            AppLogger.warning(TAG, "[subagent_task] resume: no parent block for child ${childId.take(8)}")
            return false
        }
        // A renamed or deleted definition falls back to the built-in rather
        // than refusing: the run's task is what matters, and the user can
        // always stop it.
        val roster = providerRepository.subAgents
        val subAgent = com.openminis.app.data.model.SubAgentRoster.resolve(agentName, roster)
            ?: roster.firstOrNull()
            ?: return false

        // [T-sub-agents-resume] Claim the child session AT REGISTER TIME.
        //
        // `interruptedChildIds` treats a child with no live job as lost, and
        // `runSessionId` used to be set only inside the coroutine below by
        // markRunning. Anything asking again in that window — the model calling
        // the tool twice in a turn, or a sibling's callback — saw the same
        // child as still interrupted and started a SECOND run on it: two
        // HelperConfigs written onto the one cached child view model, two
        // resume notices, and one job that never finishes holding a
        // concurrency slot for the life of the process.
        val job = registry.register(
            title = title.ifEmpty { "agent" },
            origin = com.openminis.app.agent.jobs.AgentJobOrigin.TOOL,
            trigger = com.openminis.app.agent.jobs.AgentJobTrigger.Immediate,
            target = com.openminis.app.agent.jobs.AgentJobTarget.ChildOfCurrent(parentSid, toolId),
            prompt = null,
            then = com.openminis.app.agent.jobs.AgentJobThen.FollowUpParent(null),
            agentName = subAgent.name.takeIf { !subAgent.isBuiltIn },
            runSessionId = childId,
            // [T-android-subagent-prompt-parity] This IS the resume path, so the
            // final payload must carry the caveat about lost tool context and
            // partial elapsed/turn counts.
            wasResumed = true,
            // [37099g · §4.1] Devam ettirilen işte bütçe bilinmiyor: eski
            // argüman elimizde yok, uydurmak "3/10 dk" gibi yanlış bir sayı
            // gösterirdi. 0 = bilinmiyor, kart satırı çizilmez.
            budgetMinutes = 0,
        )
        registry.registerInterruptedCounter(parentSid) { countInterruptedChildren(parentSid) }
        registry.registerQueuedStarter(parentSid) { item ->
            startQueuedDelegation(item.argsJson, item.toolUseId)
        }
        viewModelScope.launch {
            // A cancelled scope would otherwise skip this body entirely and
            // leave the job PENDING forever — and PENDING holds a slot.
            try {
                val childVm = withContext(Dispatchers.Main) {
                    createChildViewModel(
                        childId, parentSid, toolId, job.id, subAgent, hr.MAX_TURNS, title,
                    )
                }
                registry.markRunning(job.id, childId) {
                    viewModelScope.launch(Dispatchers.Main) { childVm.cancelStream() }
                }
                // [T-subagent-termination] A resume restarts the record too.
                childVm.helperClosingAttempted = false
                com.openminis.app.agent.jobs.SubAgentTerminationStore.shared.begin(childId, job.id, parentSid)
                registry.registerSteerHook(job.id) { msg -> childVm.enqueueSteer(msg) }
                registry.registerMissedSteerDrain(job.id) { childVm.drainMissedSteers() }
                // [T-sub-agents-resume] Reattach the block to this run BEFORE
                // it writes anything: the transcript button reads the child id
                // off the block, and the first progress write overwrites the
                // payload that currently carries it.
                writeDelegateBlock(
                    toolId,
                    hr.progressJson(childId, title, "", "", 0L, background = true),
                    ToolBlockStatus.RUNNING,
                )
                // [T-sub-agents-resume-finish] Final payload into the block +
                // stored tool_result when the job closes, like the background
                // path's hook. Registered BEFORE the prompt so a run that ends
                // instantly still writes it.
                registry.setCompletionHook(job.id) { finished ->
                    // [T-subagent-termination] Same as the background hook:
                    // recorded before the callback is built.
                    val termination = recordChildTermination(
                        childVm, childId, finished.id, parentSid,
                        loopStatus = hr.statusWord(finished.state),
                        budgetExpired = childVm.helperWrapUpRequested,
                        errorText = childVm.messages.value.lastOrNull { it.role == "assistant" }?.error,
                        resultText = finished.resultText ?: "",
                        delivery = com.openminis.app.agent.jobs.SubAgentTermination.Delivery.PENDING,
                    )
                    viewModelScope.launch(Dispatchers.IO) {
                        val facts = hr.childRunFacts(chatRepository.dao.loadMessages(childId))
                        val summary = hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead)
                        registry.setSummaryLine(finished.id, summary)
                        val result = finished.resultText ?: ""
                        val status = hr.reportedStatus(hr.statusWord(finished.state), result, termination)
                        val json = hr.resultJson(
                            status, result, childVm.modelName.value,
                            com.openminis.app.agent.jobs.HelperModelTier.PRIMARY, "",
                            facts.turns, finished.elapsedMs ?: 0L, childId, finished.id,
                            summary, deliveredAs = "new turn in this conversation",
                            agentName = subAgent.name.takeIf { !subAgent.isBuiltIn },
                            wasResumed = true,
                            errorText = childVm.messages.value.lastOrNull { it.role == "assistant" }?.error,
                            thinkingLevel = chatRepository.getSession(childId)?.thinkingOverride,
                            termination = termination,
                        )
                        val blockStatus = when (finished.state) {
                            com.openminis.app.agent.jobs.AgentJobState.DONE -> ToolBlockStatus.SUCCESS
                            com.openminis.app.agent.jobs.AgentJobState.CANCELLED -> ToolBlockStatus.CANCELLED
                            com.openminis.app.agent.jobs.AgentJobState.TIMEOUT -> ToolBlockStatus.TIMEOUT
                            else -> ToolBlockStatus.FAILED
                        }
                        withContext(Dispatchers.Main) { writeDelegateBlock(toolId, json, blockStatus) }
                        persistFinalDelegateResult(toolId, json, finished.state == com.openminis.app.agent.jobs.AgentJobState.DONE)
                        AppLogger.info(TAG, "[subagent_task] RESUME END job=${finished.id.take(8)} state=${finished.state.wire}")
                    }
                }
                val outcome = withContext(Dispatchers.Main) { childVm.submitPrompt(hr.resumeNotice()) }
                if (outcome is SubmitOutcome.Rejected) {
                    AppLogger.warning(TAG, "[subagent_task] resume not started for ${childId.take(8)}: ${outcome.reason}")
                    registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.FAILED, null)
                    return@launch
                }
                AppLogger.info(TAG, "[subagent_task] resumed child=${childId.take(8)} job=${job.id.take(8)}")
                // [T-sub-agents-resume-finish] Close the job when the child goes
                // idle. Nothing did before: a resumed run that completed normally
                // stayed RUNNING for the life of the process — holding one of the
                // child slots, never sending the parent its final callback, keeping
                // the parent un-evictable and its delegate block spinning. Same
                // tail as startBackgroundHelper's watcher (summary BEFORE finish,
                // since finish builds the callback synchronously). A resumed run
                // has no stated budget, so no wrap-up timer; Stop still cancels it
                // through markRunning's hook, and finish is idempotent.
                if (outcome is SubmitOutcome.Compacting) {
                    // Not streaming yet: the send happens after compaction, so an
                    // immediate idle check would close a run that has not started.
                    childVm.isCompacting.first { !it }
                    withTimeoutOrNull(5_000L) { childVm.isStreaming.first { it } }
                }
                childVm.isStreaming.first { !it }
                val facts = hr.childRunFacts(chatRepository.dao.loadMessages(childId))
                val state = if (childVm.messages.value.lastOrNull { it.role == "assistant" }?.error != null) {
                    com.openminis.app.agent.jobs.AgentJobState.FAILED
                } else {
                    com.openminis.app.agent.jobs.AgentJobState.DONE
                }
                registry.setSummaryLine(job.id, hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead))
                registry.finish(job.id, state, facts.lastText)
            } catch (e: kotlinx.coroutines.CancellationException) {
                // Cancellation must not look like success: close the job so its
                // slot is released, then let the cancellation propagate.
                registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.CANCELLED, null)
                throw e
            } catch (e: Exception) {
                AppLogger.warning(TAG, "[subagent_task] resume failed for ${childId.take(8)}: ${e.message}")
                registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.FAILED, null)
            }
        }
        return true
    }

    /** [T-sub-agents-resume] The child sessions of this conversation the app lost. */
    private fun interruptedChildIds(parentSessionId: String): List<String> {
        if (parentSessionId.isEmpty()) return emptyList()
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val out = mutableListOf<String>()
        for (m in _messages.value) {
            if (m.role != "assistant") continue
            for (b in m.toolBlocks) {
                if (b.kind != "tool_use") continue
                if (!com.openminis.app.agent.jobs.HelperRunner.isSubAgentToolName(b.toolName)) continue
                val o = runCatching { JSONObject(b.content) }.getOrNull() ?: continue
                if (o.optString("status") != "running") continue
                val childId = o.optString("child_session_id", "")
                if (childId.isEmpty() || childId in out) continue
                if (registry.jobForSession(childId) != null) continue
                out.add(childId)
            }
        }
        return out
    }

    /**
     * [T-sub-agents-sibling-status] How many of this conversation's sub agents
     * the app LOST.
     *
     * Counted from the transcript rather than the job registry, and that is the
     * whole point: the registry lives in memory, so a process kill leaves no
     * job behind — the runs that most need reporting are exactly the ones it
     * can no longer see. A block still holding a "running" payload with a child
     * session id, and no live job backing it, is one the app lost.
     */
    internal fun countInterruptedChildren(parentSessionId: String): Int {
        if (parentSessionId.isEmpty()) return 0
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        var n = 0
        for (m in _messages.value) {
            if (m.role != "assistant") continue
            for (b in m.toolBlocks) {
                if (b.kind != "tool_use") continue
                if (!com.openminis.app.agent.jobs.HelperRunner.isSubAgentToolName(b.toolName)) continue
                val o = try {
                    JSONObject(b.content)
                } catch (_: Exception) {
                    continue
                }
                if (o.optString("status") != "running") continue
                val childId = o.optString("child_session_id", "")
                if (childId.isEmpty()) continue
                // A live job for this child means it is still running, not lost.
                if (registry.jobForSession(childId) != null) continue
                n += 1
            }
        }
        return n
    }

    /**
     * [T-sub-agents-queue] Start a delegation that was waiting for a slot.
     *
     * Called by the registry when one frees. Re-enters the ordinary path with
     * the ORIGINAL arguments plus the re-entry marker, so the definition, the
     * model group and every limit are re-resolved at the moment it actually
     * starts rather than baked in at enqueue time — a roster edit while the
     * task sat in the queue is then honoured.
     *
     * The block is relocated by tool_use id: message and block indices go stale
     * while the queue waits, so the position it was enqueued at cannot be
     * trusted.
     */
    /**
     * [T-android-neverstarted-not-running] Run a delegation that was still on
     * the in-memory queue when the process died.
     *
     * The queue does not survive a restart, so on reload such a block reports
     * "Never started" — correct, but until now it was a dead end: the card
     * offered a Stop button for work that was not running, and there was no way
     * to make it happen short of asking the model to delegate it again.
     *
     * Everything needed is still on the block. `toolArgs` is restored from the
     * persisted tool input on load, so the full task text, agent and model
     * choice are intact — this re-enters through the SAME path the queue drain
     * uses, so a manually started delegation is indistinguishable from one that
     * started on its own.
     *
     * Returns false when it could not start (no live session, or the
     * concurrency cap is full), leaving the card as it was rather than
     * reporting a start that did not happen.
     */
    fun startNeverStartedDelegation(block: AssistantBlock): Boolean {
        val args = block.toolArgs
        if (args.isBlank()) return false
        // Re-running a control call would be meaningless — and `cancel` would
        // be actively wrong. Only a delegation carries a task to run.
        if (com.openminis.app.agent.jobs.HelperRunner.isControlOnly(args, block.content.ifEmpty { null })) {
            return false
        }
        return startQueuedDelegation(args, block.id)
    }

    /** [T-android-subagent-card-resume] What the Resume button on an interrupted card did. */
    enum class CardResume { STARTED, QUEUED, REFUSED }

    /** Queue key of a parked resume; see [enqueueResume]. */
    private fun resumeQueueKey(childId: String) = "resume:$childId"

    /**
     * [T-android-subagent-card-resume] The Resume button on an interrupted
     * sub agent's card. Port of iOS HelperBlockView.resume(), which calls the
     * same restart the model's `resume` control call uses.
     *
     * Same three outcomes as that call (see the loop in the resume branch of
     * the subagent_task handler): a free child slot starts the run now, a full
     * set of slots parks it in the delegation queue to start by itself, and a
     * full backlog refuses. Starting past the cap from a button would be the
     * "five lost agents start at once" case the cap exists to stop.
     *
     * Guards against a second tap, and against racing the model's own resume:
     * a started run registers its job synchronously, so the child stops being
     * interrupted at once; a queued one leaves the block reading "interrupted"
     * until it starts, so the queue is checked by key first.
     */
    /**
     * [2026-12-13] **Süresi dolmuş işi kaldığı yerden sürdür.**
     *
     * Kullanıcının şikâyeti: alt ajan süre dolunca duruyor ve yapılacak bir şey
     * yoktu. Karar mantığı `JobExtend`'te (saf, testli); burada yalnız köprü
     * var: iş → çocuk oturumu → mevcut sürdürme yolu.
     *
     * Yeniden koşmak yerine sürdürme: çocuk ilk N dakikadaki işini tekrar
     * yapmaz. Yuva doluysa kuyruğa alınır (sessizce reddetmek yerine).
     */
    fun extendTimedOutJob(jobId: String): Boolean {
        val job = com.openminis.app.agent.jobs.AgentJobRegistry.jobs.value[jobId]
        if (job == null || !com.openminis.app.agent.jobs.JobExtend.canExtend(job)) {
            AppLogger.info(TAG, "[subagent_task] extend: $jobId uzatılamaz (durum ${job?.state})")
            return false
        }
        val childId = job.runSessionId ?: return false
        val outcome = when {
            com.openminis.app.agent.jobs.AgentJobRegistry.canStartChildJob(activeSessionId) ->
                if (resumeInterruptedChild(childId)) "sürdürüldü" else "reddedildi"
            enqueueResume(childId) -> "kuyruğa alındı"
            else -> "reddedildi"
        }
        AppLogger.info(TAG, "[subagent_task] extend job=${jobId.take(8)} child=${childId.take(8)} -> $outcome")
        return outcome != "reddedildi"
    }

    fun resumeInterruptedFromCard(block: AssistantBlock): CardResume {
        val childId = com.openminis.app.agent.jobs.HelperRunner.childSessionIdFrom(block.content)
            ?: return CardResume.REFUSED
        if (com.openminis.app.agent.jobs.HelperRunner.isQueuedLive(resumeQueueKey(childId))) {
            return CardResume.QUEUED
        }
        if (childId !in interruptedChildIds(activeSessionId)) {
            AppLogger.info(TAG, "[subagent_task] card resume: ${childId.take(8)} is not interrupted")
            return CardResume.REFUSED
        }
        val outcome = when {
            com.openminis.app.agent.jobs.AgentJobRegistry.canStartChildJob(activeSessionId) ->
                if (resumeInterruptedChild(childId)) CardResume.STARTED else CardResume.REFUSED
            enqueueResume(childId) -> CardResume.QUEUED
            else -> CardResume.REFUSED
        }
        AppLogger.info(TAG, "[subagent_task] card resume child=${childId.take(8)} -> $outcome")
        return outcome
    }

    fun startQueuedDelegation(argsJson: String, toolUseId: String): Boolean {
        if (activeSessionId.isEmpty()) return false
        // [T-android-subagent-prompt-parity] A queued RESUME re-enters through
        // resumeInterruptedChild, not executeDelegateTask. Routing it as a
        // fresh delegation would restart the task from nothing and discard the
        // partial work the resume exists to preserve.
        val resumeChildId = runCatching {
            JSONObject(argsJson)
                .optString(com.openminis.app.agent.jobs.HelperRunner.QUEUED_RESUME_CHILD_KEY, "")
        }.getOrDefault("").ifEmpty { null }
        if (resumeChildId != null) {
            return resumeInterruptedChild(resumeChildId)
        }
        val args = try {
            JSONObject(argsJson)
                .put(com.openminis.app.agent.jobs.HelperRunner.QUEUED_REENTRY_KEY, true)
                // A queued task always runs in the background: its tool call
                // already returned `queued`, so there is nothing left to block.
                .put("wait", false)
                .toString()
        } catch (_: Exception) {
            return false
        }
        // The block is addressed by tool_use id through the override map, which
        // is what survives the message/block indices going stale while the task
        // sat in the queue. `toolBlocks` here is a scratch list: the delegation
        // writes its live state through writeDelegateBlock(toolId, …), which
        // patches whichever message actually holds that id.
        val scratch = mutableListOf(
            AssistantBlock(
                id = toolUseId,
                kind = "tool_use",
                content = "",
                toolName = com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME,
            ),
        )
        viewModelScope.launch {
            runCatching {
                executeDelegateTask(args, toolUseId, scratch, "", "")
            }.onFailure {
                AppLogger.warning(TAG, "[subagent_task] queued re-entry failed: ${it.message}")
            }
        }
        return true
    }

    /**
     * [T-sub-agents-v1] The roster block for the system prompt, or "" when the
     * tool is not offered.
     *
     * Empty for a helper (depth 1: a sub agent cannot delegate, so naming the
     * roster to it is pure cost) and when the Agents switch is off.
     */
    private fun subAgentRosterPromptSection(): String {
        if (isHelper) return ""
        if (!com.openminis.app.tools.AgentToolSwitch.AGENTS.isEnabled(context)) return ""
        return com.openminis.app.agent.jobs.HelperRunner.subAgentRosterSection(
            roster = providerRepository.subAgents,
            groupName = { id -> providerRepository.group(id)?.name },
        )
    }

    /**
     * Per-session loop detector. Reset alongside [agentHistory] whenever the
     * conversation is rewound (edit/regenerate) so a stale tool-call window
     * can't bleed warnings into a fresh prompt.
     */
    internal val toolLoopDetector = ToolLoopDetector()

    /**
     * Cached reference to the lazily-created [BrowserTabPool] so
     * [ensureSession] can re-point it at the real session id after a rename.
     * Read only through [browserTabPool]; the backing `by lazy` fills this in.
     */
    @Volatile
    private var _browserTabPoolRef: BrowserTabPool? = null

    /**
     * [37061] Tabs one council member may hold. One, not the agent default of
     * two: five members at two tabs each exceeds `GLOBAL_TAB_CAP` (8), and the
     * registry's response to that cap is to reclaim a tab from another pool — so
     * a member's page would vanish because a different member opened a second one.
     */
    private val MEMBER_TAB_QUOTA = 1

    /** Browser tab pool for browser_use tool. Lazily created on first access. */
    val browserTabPool: BrowserTabPool
        get() = _browserTabPoolRef ?: synchronized(this) {
            _browserTabPoolRef ?: BrowserTabPool(context).also {
                it.setSession(spaceId ?: activeSessionId)
                // [37061] A member browses one page at a time. Set here rather
                // than at stamp time because the pool is lazy: a member that
                // never browses never builds one, and a member that does gets the
                // quota before its first tab request.
                if (isMember) it.setAgentTabQuota(MEMBER_TAB_QUOTA)
                // Surface download start/finish/failure as system-info notices in
                // this chat. May fire from the pool's IO scope — hop to Main since
                // appendSystemInfo does a read-modify-write on _messages.
                it.onDownloadEvent = { text ->
                    viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                        appendSystemInfo(text, "info")
                    }
                }
                _browserTabPoolRef = it
            }
        }

    /** [T-p2-shared-workspace] A helper shares its PARENT's browser tab set:
     *  the same pool instance, never re-stamped with the child's id and never
     *  released by the child (see the helperConfig guards). */
    internal fun adoptBrowserTabPool(pool: BrowserTabPool) { _browserTabPoolRef = pool }

    internal val _showBrowserSheet = MutableStateFlow(false)
    val showBrowserSheet: StateFlow<Boolean> = _showBrowserSheet.asStateFlow()

    // [T-android-split-chat] toggleBrowserSheet / dismissBrowserSheet /
    // openBrowserSheetForUrl moved to ChatViewModelUiStateExt.kt.

    internal val _showMemorySheet = MutableStateFlow(false)
    val showMemorySheet: StateFlow<Boolean> = _showMemorySheet.asStateFlow()

    /** Set true by the slash-command "/clear" handler so ChatScreen can mirror
     *  it into the local Compose state that drives the existing
     *  showClearChatDialog confirmation. ChatScreen calls
     *  [ackClearChatConfirmRequest] after observing to reset back to false. */
    private val _clearChatConfirmRequested = MutableStateFlow(false)
    val clearChatConfirmRequested: StateFlow<Boolean> = _clearChatConfirmRequested.asStateFlow()

    fun ackClearChatConfirmRequest() {
        _clearChatConfirmRequested.value = false
    }

    private val _memoryToolRecords = MutableStateFlow<List<MemoryToolRecord>>(emptyList())
    val memoryToolRecords: StateFlow<List<MemoryToolRecord>> = _memoryToolRecords.asStateFlow()

    /**
     * Revoke a previously recorded memory_write by removing its entry from
     * today's or yesterday's daily log on disk, and dropping the row from
     * [memoryToolRecords] so the SessionMemorySheet reflects the removal.
     *
     * Returns the repository result so the UI can show a success / not-found
     * / I/O error dialog. The original ChatMessage tool block stays in the
     * conversation history untouched — only the on-disk entry and the
     * op-log row are mutated.
     */
    fun revokeMemoryRecord(record: MemoryToolRecord): com.openminis.app.data.repository.MemoryRepository.EntryMutationResult {
        val repo = memoryRepository
            ?: return com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.IOError("Memory not available")
        val written = record.writtenContent
            ?: return com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.NotFound
        val result = repo.revokeEntry(written)
        if (result is com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.Success) {
            _memoryToolRecords.value = _memoryToolRecords.value - record
        }
        return result
    }

    /**
     * T149: revoke every `memory_write` tool block embedded in the supplied
     * messages. Used when a retry path truncates the conversation — the
     * deleted assistant turns may have written entries to today's daily
     * memory log, and leaving them on disk after the conversation rewinds
     * means user-visible history is gone but the side effects remain.
     *
     * We match by the `content` field of the tool args against
     * [MemoryToolRecord.writtenContent] (which is what `revokeMemoryRecord`
     * keys on). If multiple records share the same content body — possible
     * if the agent wrote the same note twice — we revoke them in the
     * reverse insertion order so the most recent disk write is removed
     * first; the repository's revokeEntry only removes the first match
     * each call, so subsequent records may end up NotFound on disk but
     * still get pulled from the in-memory record list.
     */
    private fun revokeMemoryWritesInDeletedMessages(deletedMessages: List<ChatMessage>) {
        if (memoryRepository == null) return
        val deletedContents = mutableListOf<String>()
        for (msg in deletedMessages) {
            for (block in msg.toolBlocks) {
                if (block.kind != "tool_use") continue
                if (block.toolName != "memory_write") continue
                val content = try {
                    JSONObject(block.toolArgs).optString("content", "")
                } catch (_: Exception) { "" }
                if (content.isNotBlank()) deletedContents.add(content)
            }
        }
        if (deletedContents.isEmpty()) return
        Log.i(TAG, "revokeMemoryWritesInDeletedMessages: ${deletedContents.size} write(s) to revoke")
        for (content in deletedContents.asReversed()) {
            // Find the latest matching record so revoke targets the most
            // recent disk entry first. Snapshot value because revoke mutates
            // the flow.
            val record = _memoryToolRecords.value.lastOrNull {
                it.isWrite && it.writtenContent == content
            } ?: continue
            val result = revokeMemoryRecord(record)
            Log.i(TAG, "  revoke result: ${result::class.simpleName}")
        }
    }

    /**
     * Replace the body of a previously recorded memory_write with
     * [newContent]. Mirrors iOS `MemoryWriteDetailView.replaceEntryInLog`.
     * On success, also updates the in-memory [MemoryToolRecord] so a
     * subsequent revoke or revisit sees the new body.
     */
    fun replaceMemoryRecord(
        record: MemoryToolRecord,
        newContent: String,
    ): com.openminis.app.data.repository.MemoryRepository.EntryMutationResult {
        val repo = memoryRepository
            ?: return com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.IOError("Memory not available")
        val old = record.writtenContent
            ?: return com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.NotFound
        val result = repo.replaceEntryBody(old, newContent)
        if (result is com.openminis.app.data.repository.MemoryRepository.EntryMutationResult.Success) {
            _memoryToolRecords.value = _memoryToolRecords.value.map {
                if (it === record) it.copy(
                    writtenContent = newContent,
                    preview = newContent.lines().firstOrNull { line -> line.isNotBlank() }?.take(100) ?: "",
                ) else it
            }
        }
        return result
    }

    // ── Slash commands (mirrors iOS AIChatViewModel) ────────────────────

    // [T-memory-global-toggle-settings-ui-android] Seed from the global
    // pref so a fresh draft VM honors the user's "memory off by default"
    // choice from Settings. For loaded sessions, `loadSession()` later
    // overwrites this with the per-session DB value, which takes
    // precedence — the global pref only applies to drafts.
    internal val _memoryEnabled =
        MutableStateFlow(com.openminis.app.data.MemoryGlobalPrefs.isGlobalEnabled(context))
    val memoryEnabled: StateFlow<Boolean> = _memoryEnabled.asStateFlow()

    // ── [MINIS-OZEL 37075] the project this chat belongs to ───────────────

    /**
     * Folder id of the project this chat is filed into, or null.
     *
     * Loaded with the session (one JOIN, [ChatRepository.folderOfSession]) and
     * never guessed from the title or from "the last group the user opened".
     * Everything downstream — space key, memory layer, note scope, browser
     * owner — derives from this single value, so there is exactly one place
     * that can be wrong.
     */
    internal val _projectId = MutableStateFlow<String?>(null)
    val projectId: StateFlow<String?> = _projectId.asStateFlow()

    /** Display name, for prompts, tool output and the chat's project chip. */
    internal val _projectName = MutableStateFlow<String?>(null)
    val projectName: StateFlow<String?> = _projectName.asStateFlow()

    /** The project's own memory switch; a chat can only switch memory OFF on top. */
    internal val _projectMemoryEnabled = MutableStateFlow(true)

    /** True when this chat has its own writable shared area ([FsSpace] key). */
    internal val inProject: Boolean get() = _projectId.value != null

    /**
     * The project's space key, or null outside a project.
     *
     * A group in `space_scope='session'` mode is a LABEL, not a project: it
     * gets no shared area and no memory, which is why the scope is checked
     * here rather than only in the loader.
     */
    private val projectSpaceKey: String?
        get() = _projectId.value?.takeIf { _projectIsArea.value }?.let { FsSpace.projectKey(it) }

    internal val _projectIsArea = MutableStateFlow(true)


    /**
     * [T-android-usage-capsule-style] Message ids whose token-usage capsule is
     * revealed. Default empty: the capsule is an easter egg, not a permanent
     * footer — iOS keeps it hidden until the user taps the blank area at the
     * bottom of the reply, and taps again to put it away.
     *
     * Held here rather than in a composable because the flat renderer emits
     * the capsule as its own list item, with no shared parent to remember it
     * in. Keying by message id also means a row scrolled out and back keeps
     * whatever the user chose. Session-scoped, so it resets with the ViewModel.
     */
    internal val _revealedUsageIds = MutableStateFlow<Set<String>>(emptySet())
    val revealedUsageIds: StateFlow<Set<String>> = _revealedUsageIds.asStateFlow()

    fun toggleUsageCapsule(messageId: String) {
        val cur = _revealedUsageIds.value
        _revealedUsageIds.value = if (messageId in cur) cur - messageId else cur + messageId
    }

    internal val _thinkingLevel = MutableStateFlow(ThinkingLevel.OFF)
    val thinkingLevel: StateFlow<ThinkingLevel> = _thinkingLevel.asStateFlow()

    /**
     * [T-android-enhanced-cache] Enhanced Cache (1-hour Anthropic cache TTL)
     * toggle. Per-VM memory state, NOT persisted — mirrors iOS
     * `AIChatViewModel.enhancedCacheEnabled`. When true, the active turn's
     * AnthropicProvider is stamped with `enhancedCache = true` just before the
     * request (see the streamMessage choke point).
     */
    internal val _enhancedCacheEnabled = MutableStateFlow(false)
    val enhancedCacheEnabled: StateFlow<Boolean> = _enhancedCacheEnabled.asStateFlow()

    /**
     * [T-android-enhanced-cache] Whether the Enhanced Cache menu item is shown.
     * Mirrors iOS `showEnhancedCacheToggle` (commit 57aaf122): only visible when
     * the current session's resolved provider instance is the *official*
     * Anthropic API (`providerType == anthropic` AND `customBaseURL` is
     * blank) — relays / other providers hide it because they don't honor the
     * 1-hour cache TTL. Recomputes whenever the active entry or provider config
     * changes so switching model/provider updates visibility instantly.
     */
    val showEnhancedCacheToggle: StateFlow<Boolean> =
        kotlinx.coroutines.flow.combine(
            _activeEntryId,
            providerRepository.config,
        ) { entryId, config ->
            val entry = entryId?.let { id -> config.modelEntries.find { it.id == id } }
            val instance = entry?.let { e -> config.instances.find { it.id == e.providerInstanceId } }
            instance != null &&
                instance.providerType == com.openminis.app.data.model.ProviderType.anthropic &&
                instance.customBaseURL.isNullOrBlank()
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            false,
        )

    /** [T-android-enhanced-cache] True once the user accepted the one-time warning. */
    fun isEnhancedCacheConfirmed(): Boolean =
        com.openminis.app.data.EnhancedCachePrefs.isConfirmed(context)

    /**
     * [T-android-enhanced-cache] Enable Enhanced Cache after the confirmation
     * dialog was accepted (records the durable acknowledgement) and flips the
     * in-memory toggle on.
     */
    fun confirmAndEnableEnhancedCache() {
        com.openminis.app.data.EnhancedCachePrefs.setConfirmed(context)
        _enhancedCacheEnabled.value = true
    }

    /**
     * [T-android-enhanced-cache] Toggle the switch when confirmation is not
     * required (turning it OFF, or turning it ON after the user already
     * acknowledged). The confirmation-gated first enable is handled in the UI.
     */
    fun setEnhancedCacheEnabled(enabled: Boolean) {
        _enhancedCacheEnabled.value = enabled
    }

    /**
     * [T-codex-fast-mode] Fast Mode toggle state. APP-LEVEL and persisted
     * (FastModePrefs / iOS UserDefaults "codexFastModeEnabled") — unlike
     * Enhanced Cache it survives across sessions and process restarts; every
     * chat reads the same flag. The provider reads FastModePrefs directly at
     * request-build time, so this flow only drives the menu row + nav badge.
     */
    //
    // [T-speed-tier] Now a three-way speed choice (Standard / Fast /
    // Ultrafast). The boolean view stays for the single-switch row and the
    // nav badge: "on" means Fast or Ultrafast.
    internal val _speedTier =
        MutableStateFlow(com.openminis.app.data.FastModePrefs.tier())
    val speedTier: StateFlow<com.openminis.app.data.SpeedTier> = _speedTier.asStateFlow()

    fun setSpeedTier(tier: com.openminis.app.data.SpeedTier) {
        com.openminis.app.data.FastModePrefs.setTier(context, tier)
        _speedTier.value = tier
    }

    val fastModeEnabled: StateFlow<Boolean> =
        _speedTier.map { it != com.openminis.app.data.SpeedTier.STANDARD }
            .stateIn(
                viewModelScope,
                kotlinx.coroutines.flow.SharingStarted.Eagerly,
                com.openminis.app.data.FastModePrefs.isEnabled(),
            )

    /** The single-switch row (models without Ultrafast): on = Fast, off = Standard. */
    fun setFastModeEnabled(enabled: Boolean) {
        setSpeedTier(
            if (enabled) com.openminis.app.data.SpeedTier.FAST else com.openminis.app.data.SpeedTier.STANDARD,
        )
    }

    /**
     * Auto-compact toggle state. APP-LEVEL and persisted
     * (AutoCompactPrefs / iOS UserDefaults "autoCompactOnThreshold").
     *
     * When on, crossing the compact threshold before a send compacts silently
     * and then sends; when off, the user is asked first. Mirrors iOS
     * `AIChatViewModel.autoCompactEnabled`.
     */
    internal val _autoCompactEnabled =
        MutableStateFlow(com.openminis.app.data.AutoCompactPrefs.isEnabled())
    val autoCompactEnabled: StateFlow<Boolean> = _autoCompactEnabled.asStateFlow()

    fun setAutoCompactEnabled(enabled: Boolean) {
        com.openminis.app.data.AutoCompactPrefs.setEnabled(context, enabled)
        _autoCompactEnabled.value = enabled
    }

    /**
     * [T-codex-fast-mode] Whether the Fast Mode menu row (and, when enabled,
     * the nav bolt badge) is shown. Mirrors iOS activeModelSupportsFastMode
     * (838ba929): the active model id contains "gpt" (case-insensitive —
     * matches the official fast catalog gpt-5.6-sol/terra/luna, gpt-5.5,
     * gpt-5.4) AND the request travels the Responses path — the instance has
     * useResponsesAPI on (any credential/base; Responses relays like sub2api
     * pass the tier through) OR it's the Codex OAuth route (OpenAI type +
     * oauth credential + no custom base URL). Chat-completions providers stay
     * excluded. Recomputes on entry/config changes like the Enhanced Cache
     * gate above.
     *
     * [T-android-xai-priority] xAI is a second, independent branch: xAI's
     * Priority Processing is the same `service_tier: "priority"` wire field
     * and the same user-facing promise (lower latency, higher price), so it
     * reuses this one global toggle rather than adding a competing per-provider
     * switch. The "gpt" model-id test deliberately does NOT apply — xAI's
     * models are the grok family — and neither does the Responses-path test,
     * because xAI serves Priority Processing on its Chat Completions endpoint,
     * which is the path ProviderFactory always resolves xAI to.
     */
    private val speedEligibility: StateFlow<SpeedEligibility> =
        kotlinx.coroutines.flow.combine(
            _activeEntryId,
            providerRepository.config,
        ) { entryId, config ->
            val entry = entryId?.let { id -> config.modelEntries.find { it.id == id } }
            val instance = entry?.let { e -> config.instances.find { it.id == e.providerInstanceId } }
            val isCodexOAuth = instance != null &&
                instance.providerType == com.openminis.app.data.model.ProviderType.openAI &&
                instance.credentialType == com.openminis.app.data.model.ProviderCredential.oauth &&
                instance.customBaseURL.isNullOrBlank()
            val isXAI = instance?.providerType == com.openminis.app.data.model.ProviderType.xAI
            val responsesGpt = entry != null && instance != null && !isXAI &&
                entry.model.id.contains("gpt", ignoreCase = true) &&
                (instance.useResponsesAPI || isCodexOAuth)
            SpeedEligibility(
                fast = entry != null && instance != null && (isXAI || responsesGpt),
                // [T-speed-tier] Ultrafast = the Fast gate's Responses branch
                // PLUS the model allow-list. Never on xAI (Priority only).
                // [T-ultrafast-catalog-tiers] The catalog's declared tiers
                // when discovery supplied them, else the allow-list.
                ultrafast = responsesGpt && com.openminis.app.data.SpeedTiers.supportsUltrafast(entry!!.model),
            )
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            SpeedEligibility(fast = false, ultrafast = false),
        )

    val showFastModeToggle: StateFlow<Boolean> =
        speedEligibility.map { it.fast }
            .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, false)

    /**
     * [T-speed-tier] Whether the active model offers Ultrafast. When false the
     * menu keeps the old single Fast Mode switch; when true it becomes a
     * "Speed ›" submenu with Standard / Fast / Ultrafast.
     */
    val showUltrafastOption: StateFlow<Boolean> =
        speedEligibility.map { it.ultrafast }
            .stateIn(viewModelScope, kotlinx.coroutines.flow.SharingStarted.Eagerly, false)

    /**
     * [T-speed-tier] The tier the menu row and nav badge show for the active
     * model — the same fallback the request builder applies: a stored
     * Ultrafast shows (and is sent) as Fast on a model without Ultrafast.
     */
    val displayedSpeedTier: StateFlow<com.openminis.app.data.SpeedTier> =
        kotlinx.coroutines.flow.combine(_speedTier, speedEligibility) { tier, elig ->
            com.openminis.app.data.SpeedTiers.displayed(tier, elig.fast, elig.ultrafast)
        }.stateIn(
            viewModelScope,
            kotlinx.coroutines.flow.SharingStarted.Eagerly,
            com.openminis.app.data.SpeedTier.STANDARD,
        )

    // [T-ultrafast-no-false-downgrade] There used to be an "account doesn't
    // support Ultrafast" toast here, driven by response.completed echoing
    // service_tier=default. For ChatGPT (Codex OAuth) auth that echo is not a
    // reliable signal (openai/codex issue #14204: it "is not an end-to-end
    // field you can reliably verify"), and a Pro user saw the toast on every
    // Astra reply. The echo is now only logged, without a conclusion.

    internal val _showSlashMenu = MutableStateFlow(false)
    val showSlashMenu: StateFlow<Boolean> = _showSlashMenu.asStateFlow()

    internal val _slashFilter = MutableStateFlow("")
    val slashFilter: StateFlow<String> = _slashFilter.asStateFlow()

    internal val _slashMenuSelectedIndex = MutableStateFlow(-1)
    val slashMenuSelectedIndex: StateFlow<Int> = _slashMenuSelectedIndex.asStateFlow()

    /**
     * [T-android-slash-menu-align-ios-prepend] The user's ORIGINAL composer
     * text, saved when the slash menu is opened via the "/" button over
     * existing content. Non-null ⇒ "over-content" mode; null ⇒ the menu was
     * opened by typing a leading "/" (the input itself is the slash query).
     *
     * Mirrors iOS `savedInputBeforeSlash`. On open we PREPEND "/ " to the
     * composer so it reads `/ <original>`; the user's subsequent typing edits
     * only the `/<filter>` token (see [updateSlashMenuState]), while
     * `<original>` is preserved here. Every exit path restores/uses this saved
     * original — never the live `/ <original>` string — so the injected "/ "
     * prefix is always stripped and the body text is never lost.
     *
     * This is the iOS-parity replacement for the earlier boolean marker. It
     * does NOT regress e48fe7a0 ("don't clear input"): the original body is
     * saved and faithfully restored on dismiss / prepended on skill select; it
     * is never discarded. The only behavioral change is that the body now sits
     * AFTER the slash token (iOS semantics) instead of being edited live.
     */
    internal var savedInputBeforeSlash: String? = null

    // ── @ file-mention picker (mirrors iOS AIChatViewModel mention*) ─────
    /**
     * Per-app singleton — scans /var/minis/{workspace,attachments,shared,
     * skills,memory}/<sessionId>/ on demand, ranks matches by basename
     * fuzzy score + scope priority. The composer hooks update*MentionMenu*
     * on every keystroke; the popup composes against [mentionEntries].
     */
    val fileMentionIndex: FileMentionIndex by lazy {
        // T219: provide the SAF-mounted external folders so `@<mountName>`
        // resolves to /var/minis/mounts/<name>/... in the chat composer.
        // PRootKernel holds the MountedFoldersStore reference (set at app
        // launch by MinisApp); reading via a closure means the index sees
        // an up-to-date snapshot on every rescan without a manual refresh.
        FileMentionIndex(
            filesDir = java.io.File(context.applicationContext.filesDir, "minis-global"),
            mountsProvider = {
                com.openminis.app.sandbox.PRootKernel
                    .mountEntriesForIndex(context.applicationContext)
            },
        )
    }

    internal val _showMentionMenu = MutableStateFlow(false)
    val showMentionMenu: StateFlow<Boolean> = _showMentionMenu.asStateFlow()

    internal val _mentionFilter = MutableStateFlow("")
    val mentionFilter: StateFlow<String> = _mentionFilter.asStateFlow()

    /** Caret index of the active `@` in [inputText], or -1 when no token is open. */
    internal val _mentionAnchor = MutableStateFlow(-1)

    /** Live-filtered candidate list. Combines the index's [FileMentionIndex.entries]
     * with [mentionFilter] so matches refresh as the user types and as the
     * background scan emits more entries. Capped at 50 like iOS. */
    val mentionEntries: StateFlow<List<FileMentionIndex.Entry>> = combine(
        fileMentionIndex.entries,
        _mentionFilter,
    ) { _, filter -> fileMentionIndex.matches(filter, limit = 50) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val isMentionScanning: StateFlow<Boolean>
        get() = fileMentionIndex.isScanning

    /**
     * T-at-filepicker-keyboard: highlighted row in the @-mention picker. -1 when
     * the menu is closed or the filtered list is empty. Mirrors iOS
     * `mentionSelectedIndex` so a hardware-keyboard user can Up/Down through
     * candidates and hit Return to commit the highlighted entry. Touch users
     * still tap rows directly — the highlight just shows which row Return
     * would land on.
     */
    internal val _mentionSelectedIndex = MutableStateFlow(-1)
    val mentionSelectedIndex: StateFlow<Int> = _mentionSelectedIndex.asStateFlow()

    val currentModelSupportsReasoning: Boolean
        get() = currentModel?.supportsReasoning == true

    /**
     * [T-android-thinking-level-arch] The thinking ceiling the currently-bound
     * model actually supports. Prefers the active ModelEntry's
     * effectiveMaxThinkingLevel (so a user override on the entry is honored);
     * falls back to the resolved model's catalog default when no entry is
     * pinned (e.g. a group-resolved turn) or the model isn't known.
     */
    private val currentModelMaxThinkingLevel: ThinkingLevel
        get() {
            val entry = _activeEntryId.value?.let { id ->
                providerRepository.config.value.modelEntries.find { it.id == id }
            }
            if (entry != null) {
                return entry.effectiveMaxThinkingLevel
            }
            val model = currentModel ?: return ThinkingLevel.XHIGH
            return model.catalogMaxThinkingLevel
        }

    /**
     * [T-android-thinking-level-arch] Levels the chat composer picker should
     * offer: everything up to the current model's ceiling, EXCLUDING OFF —
     * mirrors iOS availableThinkingLevels (`filter { $0 != .off && $0 <= max }`).
     * There is no standalone "Off" capsule; tapping the already-selected level
     * toggles thinking off (see ThinkingLevelPicker). setThinkingLevel
     * additionally clamps as a belt-and-suspenders defense.
     */
    val availableThinkingLevels: List<ThinkingLevel>
        get() {
            val ceiling = currentModelMaxThinkingLevel
            return ThinkingLevel.entries.filter { it != ThinkingLevel.OFF && it.rank <= ceiling.rank }
        }

    // [T-anthropic-context-window] Token Usage sheet's context-window row.
    // Route through contextWindowTokens (heuristic-backed) so models without an
    // explicit contextWindow — e.g. heuristic-only Claude/Gemini — still report
    // their real 1M window instead of showing blank.
    val currentModelContextWindow: Int?
        get() = effectiveContextWindowTokens()

    /**
     * [T-context-window-live-read] Effective context window for capacity
     * judgment (compaction warnings, tool-output offload, empty-response
     * heuristic, Token Usage sheet). Reads LIVE state on every call instead of
     * the `currentModel` snapshot, so editing the model's context window or
     * the bound group's `contextLimitTokens` takes effect on the very next
     * judgment without re-picking the model/group (mirrors iOS fcc22b66):
     *   1. the active entry's model is re-resolved from the current repository
     *      config (folds ModelOverrides live), falling back to the snapshot
     *      only when the entry can't be found (e.g. synced sessions before
     *      config finished loading);
     *   2. the result is clamped by the bound group's `contextLimitTokens`
     *      (null / <=0 = unlimited). Pre-fix that group field was write-only
     *      on Android — persisted by the group editor but never consulted at
     *      runtime.
     */
    /**
     * [2026-12-05] Cevaba ayrılan jeton — `ContextUsage` ve gösterge için.
     *
     * `ContextTrimPlanner.watermarks` bunu zaten düşüyordu; gösterge düşmüyordu.
     * Tek kaynak: sağlayıcının etkin çıktı tavanı, genel tavanla sınırlı.
     * Bilinmiyorsa **0** döner: gösterge eski davranışa (pencere) düşer,
     * uydurma rezerv istemi daraltmaz.
     */
    private fun currentOutputReserve(): Int {
        val provider = currentProvider ?: return 0
        val model = currentModel ?: return 0
        return minOf(GLOBAL_MAX_TOKENS_CEILING, provider.effectiveMaxOutputTokens(model)).coerceAtLeast(0)
    }

    /**
     * [p17] Sıkıştırma akışının boşta kalma sınırı.
     *
     * Ölçülen arıza: sabit [COMPACT_IDLE_TIMEOUT_MS] (120 sn) kullanılıyordu;
     * kullanıcı ayarı (`ResponseIdleTimeoutSetting`) yalnız ANA sohbet akışında
     * geçerliydi. Ayar 600 sn yapıldığında bile sıkıştırma 120 sn'de düşüyordu.
     * Artık aynı ayar; alt sınır yine [COMPACT_IDLE_TIMEOUT_MS] (kısa değer
     * sıkıştırmayı erken öldürmesin).
     */
    internal fun compactIdleTimeoutMs(): Long {
        val instanceId = currentModelSnapshot()?.providerInstanceId ?: return COMPACT_IDLE_TIMEOUT_MS
        val sec = com.openminis.app.provider.ResponseIdleTimeoutSetting
            .seconds(context, instanceId)
        return maxOf(COMPACT_IDLE_TIMEOUT_MS, sec * 1000L)
    }

    internal fun effectiveContextWindowTokens(): Int? = resolvedContextWindow()?.first

    /**
     * [T-ctx-user-cap] The effective window plus whether it came from a
     * user-chosen group cap that actually binds (i.e. is smaller than the
     * model's native window). [ContextPolicy] needs the flag to pick
     * proportional thresholds instead of the native-window tier table.
     */
    private fun resolvedContextWindow(forModel: LLMModel? = null): Pair<Int, Boolean>? {
        val config = providerRepository.config.value
        val liveModel = forModel ?: _activeEntryId.value
            ?.let { id -> config.modelEntries.find { it.id == id }?.model }
            ?: currentModel
        val window = liveModel?.contextWindowTokens ?: return null
        val groupLimit = _selectedGroupId.value
            ?.let { gid -> config.modelGroups.find { it.id == gid }?.contextLimitTokens }
            ?.takeIf { it > 0 }
            ?: return window to false
        // A cap above the model's own window is not a licence to overflow the
        // model — it just means "no practical limit".
        return if (groupLimit < window) groupLimit to true else window to false
    }

    /** [T-ctx-user-cap] Policy for the current window, honouring a user cap. */
    private fun currentContextPolicy(): Pair<ContextPolicy, Int>? {
        val (window, isUserCap) = resolvedContextWindow() ?: return null
        val policy = if (isUserCap) {
            ContextPolicy.forUserCap(window)
        } else {
            ContextPolicy.forContextWindow(window)
        }
        return policy to window
    }

    val currentModelMaxOutputTokens: Int?
        get() = currentModel?.maxOutputTokens

    // ── Session token usage (iOS parity: TokenUsageSheet data) ─────────────

    /**
     * Aggregated token usage for this session, computed from all persisted
     * `token_usage` JSON rows. Mirrors iOS [sessionTokenStats].
     *
     * @param context the most recent [LLMUsage.latestContextTokens] — reflects
     * how much of the model's context window was consumed at the last turn.
     * @param loopCount number of agent loop iterations (approximated by
     * max(tool_use blocks, assistant message count), matching iOS).
     */
    data class SessionTokenStats(
        val input: Long,
        val output: Long,
        val cacheRead: Long,
        val cacheWrite: Long,
        val context: Int,
        val loopCount: Int,
        /**
         * [T-android-token-usage-output-speed] Wall-clock ms spent streaming,
         * summed over the turns that recorded it, and the output tokens those
         * SAME turns produced. Kept as a matched pair so the average is not
         * skewed by turns written before `streamMs` existed (or by a turn that
         * produced no output): a turn contributes to both sums or to neither.
         */
        val streamMs: Long = 0L,
        val streamOutput: Long = 0L,
    ) {
        /**
         * Average output tokens per second, or null when nothing measurable
         * has been recorded yet (a fresh session, or one whose rows all
         * predate `streamMs`). Null renders as "—" rather than "0.0 tok/s",
         * which would read as "the model is stalled".
         */
        val outputTokensPerSecond: Double?
            get() = if (streamMs > 0 && streamOutput > 0) {
                streamOutput.toDouble() / (streamMs / 1000.0)
            } else {
                null
            }

        /**
         * [T-android-token-usage-cache-hit-rate] Share of this session's input
         * that was served from cache, as a percentage. Denominator matches the
         * sheet's "Input (incl. cache)" row exactly.
         *
         * Null when there is nothing to report, so the row is hidden instead
         * of showing 0.0% on a provider that does no caching — iOS applies the
         * same `totalInput > 0 && cacheRead > 0` condition.
         */
        val cacheHitRate: Double?
            get() {
                val totalInput = input + cacheRead + cacheWrite
                return if (totalInput > 0 && cacheRead > 0) {
                    cacheRead.toDouble() / totalInput.toDouble() * 100.0
                } else {
                    null
                }
            }
    }

    data class ThinkingInfo(
        val supported: Boolean,
        val enabled: Boolean,
        val level: String,
    )

    /** Read-only view of the current thinking configuration for the model. */
    fun thinkingInfo(): ThinkingInfo? {
        val model = currentModel ?: return null
        val supported = model.supportsReasoning == true
        val level = _thinkingLevel.value
        val enabled = supported && level.isEnabled
        val levelText = if (enabled) level.displayName else "—"
        return ThinkingInfo(supported, enabled, levelText)
    }

    /**
     * Load session-level token aggregates from the database. Suspend so the
     * Token Usage sheet can fetch on demand without keeping a live subscription
     * — token data rarely changes mid-view, and we want to avoid reactive
     * overhead per token chunk.
     */
    suspend fun loadSessionTokenStats(): SessionTokenStats {
        val sid = realSessionId.ifEmpty { sessionId }
        if (sid.isEmpty()) return SessionTokenStats(0, 0, 0, 0, 0, 0)
        val usages = chatRepository.sessionTokenUsages(sid)
        var input = 0L
        var output = 0L
        var cacheRead = 0L
        var cacheWrite = 0L
        var context = 0
        var streamMs = 0L
        var streamOutput = 0L
        for (json in usages) {
            try {
                val obj = org.json.JSONObject(json)
                input += obj.optLong("inputTokens", 0L)
                val turnOutput = obj.optLong("outputTokens", 0L)
                output += turnOutput
                cacheRead += obj.optLong("cacheReadTokens", 0L)
                cacheWrite += obj.optLong("cacheCreationTokens", 0L)
                val ctx = obj.optInt("latestContextTokens", 0)
                if (ctx > 0) context = ctx
                // [T-android-token-usage-output-speed] Absent on every row
                // written before this feature, and on a turn that produced no
                // output — count the duration only when both halves are
                // present, or the average is dragged toward zero by turns that
                // cannot contribute a rate.
                val turnMs = obj.optLong("streamMs", 0L)
                if (turnMs > 0 && turnOutput > 0) {
                    streamMs += turnMs
                    streamOutput += turnOutput
                }
            } catch (_: Exception) { /* skip malformed row */ }
        }
        val snapshot = _messages.value
        val assistantCount = snapshot.count { it.role == "assistant" }
        val toolCalls = snapshot.filter { it.role == "assistant" }
            .sumOf { msg -> msg.toolBlocks.count { it.kind != "text" && it.kind != "info" } }
        val loops = maxOf(toolCalls, assistantCount)
        return SessionTokenStats(input, output, cacheRead, cacheWrite, context, loops, streamMs, streamOutput)
    }

    // [T-android-split-chat] toggleMemorySheet / dismissMemorySheet moved to ChatViewModelUiStateExt.kt.

    // ── Slash command API (mirrors iOS AIChatViewModel) ─────────────────

    /** Static catalogue of available slash commands, in display order.
     *  Subtitles are placeholders here — [filteredSlashCommands] always
     *  rebuilds them with the current localized state. */
    internal val availableSlashCommands: List<SlashCommand> = listOf(
        SlashCommand(
            id = "clear",
            icon = Icons.Default.Delete,
            title = "Clear",
            subtitle = "",
        ),
        SlashCommand(
            id = "compact",
            icon = Icons.Default.Compress,
            title = "Compact",
            subtitle = "",
        ),
        SlashCommand(
            id = "memory",
            icon = Icons.Default.Psychology,
            title = "Memory",
            subtitle = "",
        ),
        SlashCommand(
            id = "thinking",
            icon = Icons.Default.Lightbulb,
            title = "Thinking",
            subtitle = "",
        ),
    )

    // [T-android-split-chat] filteredSlashCommands / updateSlashMenuState /
    // showSlashMenuOverInput / dismissSlashMenu / slashMenuSetSelectedIndex moved
    // to ChatViewModelSlashExt.kt as ChatViewModel extension functions.

    // ── @ file-mention picker driver ──────────────────────────────────────
    // [T-android-split-chat] updateMentionMenuState / dismissMentionMenu /
    // mentionMenuUp / mentionMenuDown / executeSelectedMention / selectMention
    // moved to ChatViewModelMentionExt.kt as ChatViewModel extension functions.

    /**
     * Execute a slash command. Returns the text the composer should hold
     * afterward (caret via [pendingCaret] when relevant).
     *
     * [T-android-slash-menu-align-ios-prepend] Over-content (the menu was
     * opened via the "/" button, so [savedInputBeforeSlash] holds the user's
     * original text): a skill row prepends "/<skill> " to the original; an
     * action command (clear/compact/…) runs as a side effect and restores the
     * original (stripping the injected "/ "). Typed-"/" (no saved original):
     * a skill fills "/<skill> ", an action clears the input. The original body
     * is always preserved — never discarded (no regression of e48fe7a0).
     *
     * [T-android-mcp-slash-dispatch] "Skill row" above means every
     * COMPOSER-FILL row: both [SlashCommand.isSkill] and [SlashCommand.isMcp]
     * take that path. Only rows carrying NEITHER flag are executable commands
     * dispatched by id. GH#372.
     *
     * [currentInput] is retained for call-site compatibility; the body text is
     * sourced from [savedInputBeforeSlash], not the live string.
     */
    fun executeSlashCommand(cmd: SlashCommand, currentInput: String = ""): String {
        val saved = savedInputBeforeSlash
        // [T-skill-slash a88ea8f9] Skill rows aren't directly executable —
        // they're a typing aid. Fill the composer with the literal slash
        // command; the user then taps Send and the model handles the skill via
        // the existing SKILL.md fragment injection in runAgentLoop.
        //
        // [T-android-mcp-slash-dispatch] MCP rows are the same kind of row, and
        // this guard used to test `isSkill` ALONE. MCP rows carry [isMcp] — a
        // flag deliberately kept distinct from [isSkill] so the picker can tag
        // them "[mcp]" with a wrench — so an MCP tap fell straight through to
        // the `when (cmd.id)` below, matched none of the four built-in ids, hit
        // its `else` branch and returned "" — which the caller assigns back
        // into the composer (ChatScreen: setInputText(executeSlashCommand(…))).
        // The user saw the menu close and their input vanish, with only
        // "[Slash] unrecognized id=mcp:<name> — no dispatch" in the log. GH#372.
        //
        // iOS has gated on `cmd.isSkill || cmd.isMCP` since 3c048b909; the
        // Android MCP commit (04aed37a8, same day) added the flag and the rows
        // but never the dispatch, leaving [isMcp] write-only for three months.
        // The branch body already implements the exact iOS semantics, so MCP
        // inherits prefix-prepend, caret placement and menu dismissal for free.
        if (cmd.isSkill || cmd.isMcp) {
            val kind = if (cmd.isMcp) "mcp" else "skill"
            AppLogger.info(TAG, "[Slash] tap $kind id=${cmd.id} title=${cmd.title} → composer fill only")
            savedInputBeforeSlash = null
            _showSlashMenu.value = false
            _slashMenuSelectedIndex.value = -1
            val prefix = "/${cmd.title} "
            // [T-android-slash-menu-align-ios-prepend] iOS parity: over-content
            // (saved != null) → PREPEND "/<skill> " to the original, so the
            // composer reads "/<skill> <original>" with the original as args,
            // caret right after the prefix (before the original). Typed-"/"
            // (saved == null) → just "/<skill> " (the input WAS the partial
            // command). Trailing space lets the user type "/<skill> <args>".
            return if (saved != null) {
                _pendingCaret.value = prefix.length
                prefix + saved
            } else {
                prefix
            }
        }
        AppLogger.info(TAG, "[Slash] tap id=${cmd.id} title=${cmd.title} streaming=${_isStreaming.value} compacting=${_isCompacting.value}")
        savedInputBeforeSlash = null
        _showSlashMenu.value = false
        _slashMenuSelectedIndex.value = -1

        when (cmd.id) {
            "compact" -> compactAll()
            "memory" -> toggleMemoryEnabled()
            "thinking" -> toggleThinking()
            "clear" -> _clearChatConfirmRequested.value = true
            else -> AppLogger.info(TAG, "[Slash] unrecognized id=${cmd.id} — no dispatch")
        }
        // [T-android-slash-menu-align-ios-prepend] Action command: restore the
        // saved ORIGINAL (stripping the injected "/ " prefix) so the body text
        // survives — never the live "/ <original>". Typed-"/" path → clear.
        if (saved != null) {
            _pendingCaret.value = saved.length
            return saved
        }
        return ""
    }

    /** Toggle memory writes on/off, persist to DB, and append a system-info message. */
    private fun toggleMemoryEnabled() {
        val newValue = !_memoryEnabled.value
        _memoryEnabled.value = newValue
        viewModelScope.launch {
            // Toggling before the first message means the row doesn't exist
            // yet — materialize the session row so the preference lands on
            // the persisted id instead of silently updating zero rows under
            // the draft key.
            val sid = ensureSession()
            chatRepository.dao.updateMemoryEnabled(sid, if (newValue) 1 else 0)
        }
        appendSystemInfo(
            text = "Memory writes ${if (newValue) "enabled" else "disabled"}. Reads are unaffected.",
            iconKind = "memory",
        )
    }

    /** Toggle thinking between OFF and MEDIUM (matches iOS default toggle semantics). */
    private fun toggleThinking() {
        if (!currentModelSupportsReasoning) {
            appendSystemInfo(
                text = "The current model does not support deep thinking.",
                iconKind = "thinking",
            )
            return
        }
        val newLevel = if (_thinkingLevel.value.isEnabled) ThinkingLevel.OFF else ThinkingLevel.MEDIUM
        _thinkingLevel.value = newLevel
        persistThinkingOverride(newLevel)
        appendSystemInfo(
            text = "Thinking set to ${newLevel.displayName.lowercase()}.",
            iconKind = "thinking",
        )
    }

    /**
     * Set thinking level explicitly. Used by the inline level picker in the
     * `/thinking` slash row. Mirrors iOS `setThinkingLevel(_:)` — silently
     * ignored when the current model doesn't support reasoning.
     */
    fun setThinkingLevel(level: ThinkingLevel) {
        if (!currentModelSupportsReasoning) return
        // [T-android-thinking-level-arch] Double-safety clamp: the composer UI
        // already filters to availableThinkingLevels, but never fully trust the
        // caller — cap to the current model's ceiling so a stale/over-range
        // request can't persist a level the model can't reach.
        val ceiling = currentModelMaxThinkingLevel
        val clamped = if (level.rank > ceiling.rank) ceiling else level
        if (_thinkingLevel.value == clamped) return
        _thinkingLevel.value = clamped
        persistThinkingOverride(clamped)
    }

    /**
     * T239: write the user's explicit thinking-level choice back to the
     * sessions row so it survives cold-start. Stored as enum name; null
     * means "no override" (legacy behaviour). We always store a non-null
     * value here — including OFF — because the user's explicit "turn it
     * off for this session" must persist as distinct from "never set".
     *
     * Uses [ensureSession] so toggling on a draft (no DB row yet) first
     * materialises the row, mirroring how toggleMemoryEnabled lands its
     * preference on the persisted id rather than the `__new__…` draft key.
     */
    private fun persistThinkingOverride(level: ThinkingLevel) {
        // [T-android-draft-no-row-on-open] Same rule as
        // `applyGroupSessionDefaults`: write only when a row exists, never
        // create one. Merely opening the thinking picker on a fresh chat and
        // choosing a level is not "start a conversation", and `ensureSession()`
        // here turned it into one.
        //
        // Mirrors iOS `setThinkingLevel`, whose doc comment states the rule
        // outright — "persists if session exists, otherwise holds in memory" —
        // and whose else-branch parks the value in `pendingThinkingLevel`.
        // Android's in-memory hold is `_thinkingLevel` itself, which the caller
        // has already set; `ensureSession()` flushes it on first send.
        val sid = realSessionId
        if (sid.isEmpty()) return
        viewModelScope.launch {
            chatRepository.dao.updateThinkingOverride(sid, level.name)
        }
    }

    /**
     * If `text` is a slash command literal (e.g. "/compact"), run it and
     * return true so the caller can skip the normal send path. Mirrors iOS
     * `tryExecuteInputAsSlashCommand()`. Recognized titles are matched
     * case-insensitively against [availableSlashCommands].
     *
     * Accepts both ASCII `/` and the full-width `／` (U+FF0F): some Chinese/
     * Japanese IMEs auto-substitute the full-width form when the user types
     * `/` while a CJK keyboard layout is active. We treat them identically.
     */
    fun tryExecuteInputAsSlashCommand(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return false
        val first = trimmed[0]
        if (first != '/' && first != '／') return false
        val name = trimmed.drop(1).lowercase()
        val cmd = availableSlashCommands.firstOrNull { it.title.lowercase() == name }
            ?: return false
        executeSlashCommand(cmd)
        return true
    }

    /**
     * Append a system-info block to the conversation. Not persisted — matches the
     * iOS `appendSystemInfo` behavior which surfaces a local notice in the chat
     * stream. Future work: wire real conversation compaction through the LLM.
     */
    internal fun appendSystemInfo(text: String, iconKind: String, payload: String? = null) {
        val block = AssistantBlock(
            id = "sysinfo_${System.currentTimeMillis()}",
            kind = "info",
            content = text,
            toolName = iconKind,
            // Reuse toolArgs as a freeform payload slot — for `iconKind="compact"`
            // this carries the full summary text so the UI can show an info-icon
            // affordance opening a detail sheet (mirrors iOS CompactSummarySheet).
            toolArgs = payload.orEmpty(),
        )
        _messages.value = _messages.value + ChatMessage(
            id = "sysinfo_${System.currentTimeMillis()}",
            role = "system",
            content = "",
            toolBlocks = listOf(block),
        )
    }

    /**
     * Fold the current session history into a single summary stored in
     * `compact_markers`. Mirrors iOS `compactAll()` + Phase-B semantics:
     *
     *   1. Build a compact conversation transcript (role + parts preview).
     *   2. Call the **current provider's non-streaming `sendMessage`** with a
     *      hardcoded summarization system prompt that emphasises preserving
     *      paths/commands/IDs/decisions/errors/open tasks.
     *   3. Persist a `CompactMarkerEntity` via the DAO; publish via
     *      [_compactSummary] so [effectiveAgentHistory] starts injecting it.
     *   4. agentHistory itself is NOT truncated — the audit trail stays.
     *
     * Concurrency: gated by [_isCompacting] so the slash command can't
     * overlap with an in-flight streaming turn (`_isStreaming`) or another
     * compact. Runs on [Dispatchers.IO].
     */
    /**
     * Public entrypoint used by the debug RPC (`chat.session.compact`) to
     * trigger compaction without going through the ChatScreen slash-command
     * UI path. Mirrors what [executeSlashCommand]("compact") does — just
     * calls [compactAll]. RPC callers can then observe [isCompacting] flipping
     * back to false to know the run finished, and read [compactSummary] for
     * the resulting summary text.
     */
    fun runCompactNow() {
        compactAll()
    }

    /**
     * Public entrypoint for "compact up through this message" (mirrors iOS
     * AIChatViewModel.compactBefore). The chat list's long-press menu and
     * the debug RPC `chat.compact.before` route through here.
     *
     * @param dbMessageId the DB message id to use as the new marker's
     *   anchor. agentHistory range to compact = `[prevAnchor+1, anchorIdx]`
     *   where anchorIdx is the agentHistory position of this id.
     * @param includesBoundary accepted for ABI compatibility with iOS, but
     *   in v2 the anchor IS the caller-supplied message regardless — the
     *   flag is logged and ignored. (iOS made the same simplification.)
     *
     * If the id can't be resolved to an agentHistory entry, this falls
     * back to compactAll() behaviour so the user's gesture isn't lost.
     */
    /**
     * [F9 · 2026-12-01] **Bağlamı devret.**
     *
     * Sıkıştırmanın alternatifi değil, üstü: geçmişi özetlemek yerine seçilmiş
     * bir brifingi `shared/bolumler/sohbet/gNN-baglam/` altına yazar. Numaralı
     * klasör **değişmez**; yeni bilgi yeni numara demektir.
     *
     * ## Neden `shared`
     *
     * `/var/minis/workspace` oturumluktur (2026-12-01'de kanıtlandı: yeni
     * sohbette boşaldı). Devir dosyası oraya yazılsaydı, devrettiğimiz bağlam
     * tam ihtiyaç anında kaybolurdu.
     *
     * ## Neden yalnız kullanıcı istekleri
     *
     * Araç çıktıları ve asistan cevapları ölçülüp kırpılabilir; kullanıcının
     * kendi cümlesi ise **niyetin** tek kaydıdır ve kırpılmadan taşınır.
     *
     * Bu bir IO işi: ağırlığı diskte, ana iş parçacığında değil. Hata sohbeti
     * düşürmez — çağıran `null` alır ve "yazılamadı" der.
     */
    /** [F9] Oturum başına bir kez devredildi — tekrar tekrar klasör açılmasın. */
    private var handoffDoneForSession: String? = null

    /**
     * [F9] Eşik geçildiğinde **kendiliğinden** devret.
     *
     * Neden otomatik: kullanıcı bağlamın dolduğunu ancak iş yarıda kaldığında
     * fark ediyor. Devir kararı, kaybın başladığı andan **önce** verilmeli.
     *
     * Neden bir kez: her turda yeni numara açmak hem klasör enflasyonu hem de
     * "hangi dosya güncel" belirsizliği üretir. Bir oturum = bir devir.
     *
     * Neden eşik %70: `HandoffPlan.SUGGEST_FRACTION`. Pencere tamamen dolduktan
     * sonra devretmek, "önce kaybet sonra yedekle" demek olurdu.
     */
    /**
     * [H-031] Kısmi akış düşmesinden sonra **bir kez** kendiliğinden devam et.
     *
     * Neden bir kez: ağ sürekli düşüyorsa her seferinde yeniden denemek sonsuz
     * döngü ve jeton israfı olur. İkinci düşmede kullanıcıya "Devam et" kalır.
     *
     * Neden 1,2 sn bekliyor: düşme anında yeniden bağlanmak çoğu zaman aynı
     * kopmuş bağlantıya düşer; kısa bekleme DNS/bağlantı havuzunun tazelenmesine
     * izin verir (sağlayıcı katmanındaki 1/2/4 sn tekrar merdiveniyle aynı mantık).
     *
     * Neden yalnız `stream-dropped-partial`: iptal ve tur tavanı da `_canResume`
     * bırakır; orada otomatik devam kullanıcıyı hiçe sayar.
     */
    private fun maybeAutoResumePartialDrop() {
        // Karar saf çekirdekte ([PartialDropResume]): "canResume tek başına
        // yetmez" kuralı orada sınanıyor.
        val devam = com.openminis.app.agent.PartialDropResume.shouldResume(
            exitReason = _lastRunExit.value,
            canResume = _canResume.value,
            alreadyTried = autoResumeTriedForExit,
        )
        if (!devam) {
            if (_lastRunExit.value != com.openminis.app.agent.PartialDropResume.EXIT_REASON) {
                autoResumeTriedForExit = false
            }
            return
        }
        autoResumeTriedForExit = true
        AppLogger.info(TAG, "[H-031] partial stream drop — auto-resuming once")
        viewModelScope.launch {
            kotlinx.coroutines.delay(1_500)
            if (!_isStreaming.value && _canResume.value) resume()
        }
    }

    private fun maybeAutoHandoff() {
        val oturum = currentSessionId
        if (handoffDoneForSession == oturum) return
        val kullanilan = _lastTurnContextTokens.value
        val pencere = effectiveContextWindowTokens() ?: 0
        if (!HandoffPlan.shouldSuggest(kullanilan, pencere, false)) return
        handoffDoneForSession = oturum
        viewModelScope.launch {
            val yol = exportHandoff()
            appendSystemInfo(
                text = if (yol != null) {
                    "Bağlam devredildi: $yol — yeni bir sohbette bu dosyayı açarak " +
                        "kaldığı yerden devam edebilirsin."
                } else {
                    "Bağlam devri yazılamadı (yetki ya da disk). Sıkıştırma yedek yol olarak duruyor."
                },
                iconKind = "compact",
            )
        }
    }

    suspend fun exportHandoff(): String? = withContext(Dispatchers.IO) {
        runCatching {
            val kullanici = agentHistory
                .filter { it.role == LLMMessage.Role.USER }
                .map { it.content.trim() }
                .filter { it.isNotEmpty() }
                .asReversed()
            val girdi = HandoffPlan.Input(
                sessionTitle = "",
                model = currentModel?.id.orEmpty(),
                usedTokens = _lastTurnContextTokens.value,
                // `effectiveContextWindowTokens()` null dönebilir (model henüz
                // çözülmedi). 0 = "bilinmiyor" → yüzde uydurulmaz, çip çizilmez.
                windowTokens = effectiveContextWindowTokens() ?: 0,
                turns = kullanici.size,
                lastUserMessages = kullanici.take(6),
                tools = emptyList(),
                filesTouched = emptyList(),
                openEnds = emptyList(),
                // [v2] Tanımlayıcılar: özet kimlik kaybederse devralan ajan
                // yanlış sürüme bakar. Sürüm kodu aynen taşınır.
                identifiers = mapOf(
                    "Sürüm" to com.openminis.app.BuildConfig.VERSION_NAME,
                    "Kod" to com.openminis.app.BuildConfig.VERSION_CODE.toString(),
                    "Oturum" to currentSessionId,
                ),
            )
            HandoffStore.write(HandoffStore.SECTION_CHAT, girdi, System.currentTimeMillis())
                ?.absolutePath
        }.onFailure {
            AppLogger.warning(TAG, "[Handoff] export failed: ${it.message}")
        }.getOrNull()
    }

    fun compactBefore(dbMessageId: String, includesBoundary: Boolean = false) {
        AppLogger.info(
            TAG,
            "[Compact] compactBefore() id=${dbMessageId.take(8)} includesBoundary=$includesBoundary " +
                "(v2: includesBoundary ignored — caller-supplied id becomes the anchor)",
        )
        val history = agentHistory.toList()
        val idx = history.indexOfLast { it.dbMessageId == dbMessageId }
        if (idx < 0) {
            AppLogger.warning(
                TAG,
                "[Compact] compactBefore: id=${dbMessageId.take(8)} not in agentHistory — falling back to compactAll()",
            )
            compactAll(anchorIdxOverride = null)
            return
        }
        compactAll(anchorIdxOverride = idx)
    }

    /**
     * [T-android-auto-compact-inloop] Compact the session.
     *
     * [allowDuringProcessing] lets the in-loop guard in [runAgentLoop] compact
     * BETWEEN agent iterations, where `_isStreaming` is legitimately true. All
     * user-initiated paths keep the default (false) so the "can't compact while
     * a turn is running" guard is unchanged for them. Re-entrancy is still
     * covered by [_isCompacting]. Mirrors iOS f70ac173.
     *
     * [onFinished] fires on the IO coroutine once the compaction attempt has
     * settled (success or failure), so the loop can await it before issuing the
     * next API call — the function itself is fire-and-forget.
     */
    /**
     * Public entry: guarantees [onFinished] is invoked exactly once even when a
     * precondition rejects the request before any work is launched. The inner
     * implementation has many early returns; wrapping it here is safer than
     * threading a callback through each one, and it means an in-loop caller can
     * never hang waiting for a callback that was skipped.
     */
    internal fun compactAll(
        anchorIdxOverride: Int? = null,
        allowDuringProcessing: Boolean = false,
        onFinished: ((Boolean) -> Unit)? = null,
    ) {
        var started = false
        compactAllImpl(anchorIdxOverride, allowDuringProcessing, onFinished) { started = true }
        if (!started) onFinished?.invoke(false)
    }

    private inline fun compactAllImpl(
        anchorIdxOverride: Int?,
        allowDuringProcessing: Boolean,
        noinline onFinished: ((Boolean) -> Unit)?,
        markStarted: () -> Unit,
    ) {
        AppLogger.info(TAG, "[Compact] compactAll() invoked streaming=${_isStreaming.value} compacting=${_isCompacting.value} historySize=${agentHistory.size} anchorOverride=$anchorIdxOverride inLoop=$allowDuringProcessing")
        if (_isStreaming.value && !allowDuringProcessing) {
            AppLogger.info(TAG, "[Compact] aborted: stream in progress")
            appendSystemInfo(
                text = "Cannot compact while a turn is in progress. Stop the current response first.",
                iconKind = "compact",
            )
            return
        }
        if (_isCompacting.value) {
            AppLogger.info(TAG, "[Compact] aborted: another compact already in flight")
            appendSystemInfo(
                text = "A compact is already in progress. Please wait for it to finish.",
                iconKind = "compact",
            )
            return
        }
        val provider = currentProvider ?: run {
            appendSystemInfo("No provider configured. Cannot compact.", "compact")
            return
        }
        val history = agentHistory.toList()
        if (history.isEmpty()) {
            appendSystemInfo("Nothing to compact — the session is empty.", "compact")
            return
        }
        // ─── v2 unified anchor model ───────────────────────────────────
        //
        // anchor = last active agentHistory entry. The compacted range is
        // `[prev marker anchor + 1, anchor]` (or `[0, anchor]` if no prev),
        // so each compact "extends" the latest summary forward to cover all
        // new turns. effectiveAgentHistory then re-injects the LAST N
        // user-text turns LEADING UP TO the anchor as fresh context, so the
        // model still sees recent verbatim content alongside the summary.
        //
        // Mirrors iOS post-Phase-v2: anchor = last active message, no
        // "auto-keep tail" baked into the compacted range — that's a
        // read-side decoration done by effectiveAgentHistory.
        //
        // anchor must be a persisted entry (have a non-null dbMessageId).
        // The strict iOS check also requires id ∈ rawMessages DB, but DAO
        // is suspend and we'd have to relocate range calculation into the
        // launch below. As a compromise we do the dbMessageId-non-empty
        // pre-check here (catches most stale-id cases at this stage), and
        // do the rawDbIds-membership check inside the launch before the
        // marker is written. Mirrors iOS AIChatViewModel+Compaction.swift:
        // 644-657 "walk back through agentHistory looking for dbMessageId
        // AND allRaw.contains" — split across two phases to honor suspend
        // boundaries.
        val anchorIdx: Int = if (anchorIdxOverride != null) {
            // compactBefore() supplied a specific anchor — walk back from
            // there to the closest entry with a dbMessageId (mirrors the
            // tail-walk-back logic but bounded to [0..override]).
            var i = anchorIdxOverride.coerceIn(0, history.lastIndex)
            while (i >= 0 && history[i].dbMessageId.isNullOrEmpty()) i -= 1
            i
        } else {
            // compactAll() — walk back from the tail to the closest
            // persisted entry. iOS compactAll calls compactBefore with the
            // last active UI message; we go through agentHistory directly
            // since Android's agentHistory and UI list are tighter-coupled.
            var i = history.lastIndex
            while (i >= 0 && history[i].dbMessageId.isNullOrEmpty()) i -= 1
            i
        }
        if (anchorIdx < 0) {
            appendSystemInfo("Cannot compact: no persisted messages yet.", "compact")
            return
        }

        // Slice to compact = (prev marker's anchor + 1) … anchorIdx inclusive.
        // For v2 prev markers, lastCompactedMessageId IS the prev anchor —
        // start at prevIdx + 1. For v1 prev markers, firstKeptMessageId points
        // at "first kept" — start AT prevIdx (it was exclusive on right edge).
        val prev = _cachedLatestMarker
        val effectiveStartIdx: Int = if (prev == null) {
            0
        } else {
            val prevAnchorOrFirstKept: String? = if (prev.version >= 2) {
                prev.lastCompactedMessageId?.takeIf { it.isNotEmpty() }
            } else {
                prev.firstKeptMessageId?.takeIf { it.isNotEmpty() }
                    ?: prev.boundaryMessageId?.takeIf { it.isNotEmpty() }
            }
            val prevIdx = prevAnchorOrFirstKept?.let { id ->
                history.indexOfFirst { it.dbMessageId == id }
            } ?: -1
            if (prevIdx < 0) 0   // prev anchor not in current history — restart from top
            else if (prev.version >= 2) prevIdx + 1
            else prevIdx
        }
        if (effectiveStartIdx > anchorIdx) {
            appendSystemInfo("Already compacted up to this point.", "compact")
            return
        }
        val toCompact = history.subList(effectiveStartIdx, anchorIdx + 1)
        if (toCompact.isEmpty()) {
            appendSystemInfo("Nothing to compact.", "compact")
            return
        }
        // Past every precondition — from here the launch below owns the
        // onFinished callback.
        markStarted()
        val compactMeasuredBefore = runCatching { measureOutboundContextTokens() }.getOrDefault(-1)
        _isCompacting.value = true
        // [T-compact-idle-timeout] The working limit is the per-stream idle
        // timer inside generateCompactSummary; this is only the runaway
        // backstop. Transcript length no longer scales it — under an idle timer
        // a big transcript just takes longer, which is correct, and sizing a
        // total budget off it was what cancelled healthy streams mid-flight.
        val transcriptChars = buildConversationTextForSummary(toCompact).length
        val timeoutMs = COMPACT_MAX_TOTAL_MS
        compactCallsIssued.set(0)
        _compactProgress.value = CompactProgress(
            startedAtMs = System.currentTimeMillis(),
            depth = 0,
            callsIssued = 0,
            callBudget = MAX_COMPACT_LLM_CALLS,
            timeoutSeconds = (timeoutMs / 1000L).toInt(),
            modelName = currentModel?.displayName,
        )
        AppLogger.info(
            TAG,
            "[Compact] starting: ${toCompact.size} entries, ${transcriptChars} transcript chars, " +
                "idleTimeout=${COMPACT_IDLE_TIMEOUT_MS / 1000}s, " +
                "maxTotal=${timeoutMs / 1000}s, callBudget=$MAX_COMPACT_LLM_CALLS",
        )
        compactJob = viewModelScope.launch(Dispatchers.IO) {
            // [T-android-compact-queued-drain] Only a SUCCESSFUL compact kicks
            // the queued-prompt drain below; failure/cancel/empty-summary paths
            // keep today's behavior (queued bubbles stay pending + cancellable).
            var compactSucceeded = false
            // [T-android-compact-failed-marker-rollback] Undo state for a
            // compaction that persists its marker and then fails.
            var rollbackMarkerId: String? = null
            var previousMarker: CompactMarkerEntity? = null
            val priorMarkerBeforeCompact: CompactMarkerEntity? = _cachedLatestMarker
            // Distinguishes "we gave up on time" from other failures so the
            // user-facing message can say so and invite a retry.
            var timedOut = false
            try {
                val existing = _compactSummary.value
                // Mirrors iOS `generateCompactSummaryWithSplitting` — when the
                // joined transcript exceeds the model's context window, halve
                // the message list and summarize each half independently, then
                // merge. depth cap=3 prevents pathological recursion.
                //
                // [T-android-compact-runaway] withTimeout bounds the WHOLE run,
                // including every split segment. Without it the only ceiling was
                // the provider's 10-minute readTimeout multiplied by however
                // many sequential segments the split produced.
                // [T-android-compact-fallback] Retry the summary on the NEXT
                // model when the current one refuses for a reason another model
                // can satisfy (429 / 5xx / auth / quota).
                //
                // Compact previously called the provider directly with no chain
                // at all: a rate-limited or exhausted model threw, and the only
                // recovery was `generateCompactSummaryWithSplitting`'s halving —
                // which re-sends to the SAME dead model, so it could never help.
                // `shouldSplitOnError` already returns false for exactly these
                // classes, so they arrive here untouched rather than being
                // burned on split retries first.
                //
                // Classification is the agent loop's, not a new one:
                // RateLimited / isHttpServerError / isFallbackable, plus
                // FallbackStrategy.always. Reusing it is what keeps compact and
                // normal turns agreeing about what "worth switching" means.
                var summary = ""
                run {
                    val strategy = _selectedGroupId.value
                        ?.let { gid ->
                            providerRepository.config.value.modelGroups
                                .find { it.id == gid }?.fallbackStrategy
                        }
                        ?: com.openminis.app.data.model.FallbackStrategy.default
                    val tried = mutableSetOf<String>()
                    _activeEntryId.value?.let { tried.add(it) }
                    var attempt = 0
                    while (true) {
                        attempt++
                        try {
                            summary = withTimeout(timeoutMs) {
                                generateCompactSummaryWithSplitting(
                                    messages = toCompact,
                                    previousSummary = existing,
                                    depth = 0,
                                )
                            }.trim()
                            break
                        } catch (ce: CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            val actual = unwrapFlowException(e)
                            val err = actual as? com.openminis.app.data.model.LLMError
                            val worthSwitching = err?.isFallbackable == true ||
                                err?.isHttpServerError == true ||
                                actual is com.openminis.app.data.model.LLMError.RateLimited ||
                                strategy == com.openminis.app.data.model.FallbackStrategy.always
                            val next = if (!worthSwitching) null else {
                                buildFallbackProviders(
                                    currentProvider ?: throw e,
                                ).firstOrNull { it.entryId !in tried }
                            }
                            if (next == null) throw e
                            // [F15] Başarısız girişi soğut: bir sonraki turda
                            // önce o denenmesin. Sınıf eşlemesi tek yerde.
                            _activeEntryId.value?.let { failedEntry ->
                                val kind = when (actual) {
                                    is com.openminis.app.data.model.LLMError.RateLimited ->
                                        com.openminis.app.provider.ProviderPool.Kind.RATE_LIMIT
                                    is com.openminis.app.data.model.LLMError.InvalidApiKey ->
                                        com.openminis.app.provider.ProviderPool.Kind.AUTH
                                    else -> com.openminis.app.provider.ProviderPool.Kind.TRANSIENT
                                }
                                com.openminis.app.provider.ProviderPool
                                    .afterFailure(kind, System.currentTimeMillis())
                                    ?.let { _ -> com.openminis.app.provider.ProviderHealthRegistry.recordFailure(failedEntry, kind) }
                            }
                            tried.add(next.entryId)
                            val from = currentModel?.displayName ?: "?"
                            withContext(Dispatchers.Main) {
                                adoptFallbackCandidate(next)
                                _compactProgress.value = _compactProgress.value
                                    ?.copy(modelName = next.provider.model.displayName)
                            }
                            AppLogger.warning(
                                TAG,
                                "[Compact] attempt $attempt on $from failed " +
                                    "(${actual.javaClass.simpleName}) — retrying on " +
                                    next.provider.model.displayName,
                            )
                            // Each candidate gets its own call budget; otherwise
                            // the first model's spent attempts would starve the
                            // replacement before it issues a single request.
                            compactCallsIssued.set(0)
                        }
                    }
                }
                if (summary.isEmpty()) {
                    withContext(Dispatchers.Main) {
                        appendSystemInfo("Compaction produced no output — try again later.", "compact")
                    }
                    return@launch
                }

                val sid = realSessionId.ifEmpty { sessionId }
                // v2 marker: lastCompactedMessageId IS the anchor — single
                // source of truth. The anchor we resolved above is guaranteed
                // to have a persisted dbMessageId. Legacy fields (firstKept /
                // boundary / sortOrder) stay null/MAX so a downgraded reader
                // sees "everything compacted, nothing kept" as a graceful
                // fallback rather than a stale boundary.
                // Re-resolve anchor: now that we're inside an IO coroutine
                // we can read the messages DB to verify the dbMessageId is
                // actually persisted, not just set on the in-memory
                // LLMMessage. iOS does this belt-and-suspenders check
                // (AIChatViewModel+Compaction.swift:644-657). Walk back from
                // the original anchorIdx until we find an entry whose id is
                // both non-empty AND present in rawDbIds.
                val rawDbIds: Set<String> = try {
                    chatRepository.dao.loadMessages(sid).map { it.id }.toSet()
                } catch (e: Exception) {
                    Log.w(TAG, "[Compact] loadMessages for raw-id verify failed: ${e.message}")
                    emptySet()
                }
                val verifiedAnchorIdx: Int = if (rawDbIds.isEmpty()) {
                    // DB read failed; trust the in-memory walk-back result.
                    anchorIdx
                } else {
                    var i = anchorIdx
                    while (i >= 0) {
                        val id = history[i].dbMessageId
                        if (!id.isNullOrEmpty() && id in rawDbIds) break
                        i -= 1
                    }
                    i
                }
                if (verifiedAnchorIdx < 0) {
                    Log.w(TAG, "[Compact] No agentHistory entry has a DB-persisted dbMessageId; aborting")
                    withContext(Dispatchers.Main) {
                        appendSystemInfo("Compact failed: could not anchor to a persisted message.", "compact")
                    }
                    return@launch
                }
                if (verifiedAnchorIdx != anchorIdx) {
                    AppLogger.warning(
                        TAG,
                        "[Compact] anchor walked back from idx=$anchorIdx to idx=$verifiedAnchorIdx " +
                            "(closest with id in rawDbIds). Unsynced tail entries will fall on the active side of the divider.",
                    )
                }
                val lastCompactedDbId = history[verifiedAnchorIdx].dbMessageId
                    ?: run {
                        Log.w(TAG, "[Compact] verified anchor at idx=$verifiedAnchorIdx lost dbMessageId; aborting")
                        withContext(Dispatchers.Main) {
                            appendSystemInfo("Compact failed: anchor message id unavailable.", "compact")
                        }
                        return@launch
                    }
                val marker = CompactMarkerEntity(
                    id = java.util.UUID.randomUUID().toString(),
                    sessionId = sid,
                    summary = summary,
                    firstKeptSortOrder = Int.MAX_VALUE,   // legacy field; v2 ignores
                    compactedCount = toCompact.size,
                    createdAt = System.currentTimeMillis(),
                    uiBoundarySortOrder = null,
                    boundaryMessageId = null,
                    firstKeptMessageId = null,
                    lastCompactedMessageId = lastCompactedDbId,
                    version = 2,
                )
                // [T-android-compact-failed-marker-rollback] Remember what to
                // undo. The marker is persisted HERE, but `compactSucceeded`
                // is only set at the end of the block — everything in between
                // (the main-thread UI rebuild, the cutoff scan) can still
                // throw. When it did, the user was told "Compaction failed"
                // while a "compacted to here" marker stayed in the DB: the
                // next reload grayed the range and the divider reappeared, so
                // pressing Compact again reported the range as already
                // compacted. Recording the previous marker lets the catch
                // below restore the exact prior state.
                val markerPersisted = runCatching {
                    chatRepository.dao.insertCompactMarker(marker)
                }.onFailure {
                    Log.w(TAG, "Failed to persist compact marker: ${it.message}")
                }.isSuccess
                if (markerPersisted) {
                    rollbackMarkerId = marker.id
                    previousMarker = priorMarkerBeforeCompact
                }
                _compactSummary.value = summary
                // Keep the marker in memory so effectiveAgentHistory() can
                // resolve the boundary on the very next outgoing turn.
                // Mirrors iOS `cachedLatestMarker = marker`.
                _cachedLatestMarker = marker
                withContext(Dispatchers.Main) {
                    // Gray out everything in the compacted range; the kept
                    // tail (last N user turns + tool/assistant follow-ups)
                    // stays full opacity. Determined by walking _messages
                    // until we pass the row whose id == lastCompactedDbId.
                    //
                    // Also drop any prior compact-divider system rows — a
                    // session shows at most one divider (the latest marker).
                    // Those old dividers are stored as system messages with
                    // a "compact" iconKind in toolBlocks[0].toolName.
                    val cutoffId: String = lastCompactedDbId
                    var passedCutoff = false   // anchor is guaranteed non-null in v2
                    val cleaned = _messages.value
                        .filterNot { msg ->
                            // Drop prior compact-divider rows; appendSystemInfo
                            // below will re-add the new one.
                            msg.role == "system" &&
                                msg.toolBlocks.firstOrNull()?.toolName == "compact"
                        }
                        .map { msg ->
                            if (msg.role == "system") msg
                            else if (passedCutoff) msg
                            else {
                                val grayed = if (msg.isCompactedHistory) msg
                                    else msg.copy(isCompactedHistory = true)
                                if (msg.id == cutoffId) passedCutoff = true
                                grayed
                            }
                        }
                    // T84: count UI bubbles in this pass's compacted range.
                    // Filters: role != system (dividers/notices don't count).
                    // Range: everything up to and including the cutoff row,
                    // since the kept-tail starts immediately after.
                    // Falls back to "all non-system" when cutoffId is null
                    // (compact-everything path), matching iOS dividerInsertIdx
                    // == messages.count behavior.
                    //
                    // We deliberately do NOT exclude `isCompactedHistory` rows.
                    // Back-to-back compacts (or compact after restoring a prior
                    // marker on session reload) leave the in-range rows already
                    // grayed; excluding them produced "0 messages compacted"
                    // even though `toCompact.size` was nonzero. The divider's
                    // count should reflect the size of THIS pass's range, not
                    // the delta of newly-grayed rows.
                    val cutoffIdx = cleaned.indexOfLast { it.id == cutoffId }
                    val compactedUICount = if (cutoffIdx < 0) {
                        cleaned.count { it.role != "system" }
                    } else {
                        cleaned.take(cutoffIdx + 1).count { it.role != "system" }
                    }
                    // [T-android-compact-divider-position] Insert the divider
                    // immediately AFTER the anchor row — not at the end of the
                    // list.
                    //
                    // This used to call appendSystemInfo(), which appends to
                    // `_messages`. For /compact that is invisible, because the
                    // anchor IS the last message and "after the anchor" and
                    // "end of list" are the same place. For long-press
                    // "Compact Above" on an EARLIER message they are not: the
                    // divider landed below every message that follows the
                    // anchor, so the user saw active, full-opacity turns
                    // sitting ABOVE a line claiming everything above it was
                    // compacted — the boundary appeared several rows too low.
                    //
                    // The graying loop above already stops at `cutoffId`, so
                    // the gray/active split was always correct; only the
                    // divider row was misplaced. Placing it at cutoffIdx + 1
                    // matches the reload path (rebuildWithCompactMarker's
                    // `insertIdx = lcmIdx + 1`) and iOS, so the position no
                    // longer changes when the session is reopened.
                    //
                    // cutoffIdx < 0 (anchor row not in the UI list) falls back
                    // to the end, which is the old behaviour and is also what
                    // the compact-everything path wants.
                    val dividerBlock = AssistantBlock(
                        id = "sysinfo_${System.currentTimeMillis()}",
                        kind = "info",
                        content = "$compactedUICount messages compacted",
                        toolName = "compact",
                        toolArgs = summary,
                    )
                    val dividerRow = ChatMessage(
                        id = "sysinfo_${System.currentTimeMillis()}",
                        role = "system",
                        content = "",
                        toolBlocks = listOf(dividerBlock),
                    )
                    val withDivider = cleaned.toMutableList()
                    val dividerAt = if (cutoffIdx < 0) withDivider.size else cutoffIdx + 1
                    withDivider.add(dividerAt.coerceIn(0, withDivider.size), dividerRow)
                    _messages.value = withDivider
                    AppLogger.info(
                        TAG,
                        "[Compact] divider: $compactedUICount UI bubbles compacted " +
                            "(history entries: ${toCompact.size}) inserted at row $dividerAt " +
                            "of ${withDivider.size} (cutoffIdx=$cutoffIdx)",
                    )
                }
                compactSucceeded = true
            } catch (e: TimeoutCancellationException) {
                // [T-android-compact-failed-marker-rollback] A timeout is a
                // failure like any other — the marker must not survive it.
                rollbackFailedCompactMarker(rollbackMarkerId, previousMarker)
                // [T-android-compact-runaway] MUST precede the CancellationException
                // arm — TimeoutCancellationException extends it, so the generic
                // re-throw would otherwise swallow our own timeout and surface it
                // as a silent cancel with no message.
                timedOut = true
                // [T-compact-idle-timeout] Reaching this now means the 15-minute
                // runaway backstop fired — the stream kept producing data the
                // whole time (or it would have hit the idle timer first), so
                // "slow or rate-limited" is the wrong advice here.
                val elapsed = (timeoutMs / 1000L).toInt()
                val calls = compactCallsIssued.get()
                Log.w(TAG, "[Compact] hit the ${elapsed}s total ceiling ($calls model call(s) issued)")
                withContext(Dispatchers.Main) {
                    appendSystemInfo(
                        text = "Compaction stopped after ${elapsed / 60} minutes " +
                            "($calls model call(s) attempted) — the model kept producing " +
                            "output without finishing. Try compacting again, or start a " +
                            "new session if it keeps happening.",
                        iconKind = "compact",
                    )
                }
            } catch (e: CompactIdleTimeoutException) {
                // [T-compact-idle-timeout] The stream stopped sending data. This
                // is the "really stuck" case the idle timer exists to catch, and
                // unlike the ceiling above it says something actionable: the
                // connection or the model went quiet, so retrying is reasonable.
                timedOut = true
                val calls = compactCallsIssued.get()
                Log.w(TAG, "[Compact] idle timeout: ${e.message} ($calls model call(s) issued)")
                withContext(Dispatchers.Main) {
                    appendSystemInfo(
                        text = "Compaction stalled — no response from the model for " +
                            "${COMPACT_IDLE_TIMEOUT_MS / 1000}s " +
                            "($calls model call(s) attempted). Check your connection " +
                            "and try compacting again.",
                        iconKind = "compact",
                    )
                }
            } catch (e: CancellationException) {
                // User-initiated (cancelCompact) or scope teardown. Tell the
                // user only if they are still around to read it; the `finally`
                // below releases the lock either way.
                if (compactJob?.isCancelled == true) {
                    runCatching {
                        withContext(NonCancellable + Dispatchers.Main) {
                            appendSystemInfo("Compaction cancelled.", "compact")
                        }
                    }
                }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Compact failed", e)
                rollbackFailedCompactMarker(rollbackMarkerId, previousMarker)
                withContext(Dispatchers.Main) {
                    appendSystemInfo(
                        text = "Compaction failed: ${e.message ?: e.javaClass.simpleName}",
                        iconKind = "compact",
                    )
                }
            } finally {
                _isCompacting.value = false
                _compactProgress.value = null
                AppLogger.info(
                    TAG,
                    "[Compact] finished: success=$compactSucceeded timedOut=$timedOut " +
                        "calls=${compactCallsIssued.get()}",
                )
                // [T-ctx-measure-outbound] The glow still shows the last report —
                // the size of the context just replaced.
                if (compactSucceeded) runCatching {
                    publishMeasuredContextUsage()
                    // [T-ctx-usage-after-compact] …and replace the placeholder
                    // line, which still carried the pre-compaction figure.
                    announceContextUsageAfterCompaction()
                    AppLogger.info(TAG, "[CtxMeter] compacted marker=${_cachedLatestMarker?.id?.take(8)} measured $compactMeasuredBefore→${measureOutboundContextTokens()}")
                }
                // [T-android-auto-compact-inloop] Signal the awaiting in-loop
                // caller. In `finally` so a thrown/cancelled compaction can
                // never strand the agent loop waiting on a callback.
                onFinished?.invoke(compactSucceeded)
            }
            // [T-android-compact-queued-drain] A successful compact must let
            // any queued prompts proceed — previously nothing re-triggered the
            // drain after compact (loop-end / cancel / tool-boundary are the
            // only drain triggers), so a prompt sitting in the queue when a
            // compact ran stayed in the dashed "queued" state forever. Reuse
            // resumeQueueAfterCancel: it re-checks queue-non-empty + not-
            // streaming + not-compacting after its grace delay (so an ✕ tap at
            // the compact-finish instant is a clean no-op), refreshes OAuth,
            // and drains through the normal stream-slot machinery — no new
            // reentrancy path. Runs after `finally` so isCompacting is already
            // false. Mirrors the iOS fix for the same report.
            if (compactSucceeded && _promptQueue.value.isNotEmpty()) {
                AppLogger.info(TAG, "[Compact] success with ${_promptQueue.value.size} queued prompt(s) — kicking drain")
                resumeQueueAfterCancel()
            }
        }
    }

    /**
     * [T-android-compact-failed-marker-rollback] Undo a compact marker that was
     * persisted by an attempt which then failed.
     *
     * `compactAllImpl` writes the `CompactMarkerEntity` before it rebuilds the
     * UI and sets `compactSucceeded`, so a throw in between left the DB
     * claiming a compaction the user was told had FAILED. On the next reload
     * that marker grayed the range and re-inserted the divider, and pressing
     * Compact again reported the messages as already compacted — the reported
     * "after retry, tapping compact again wrongly shows \"already compacted to here\"".
     *
     * Restores the in-memory cache to the marker that was current BEFORE this
     * attempt (usually null), so `effectiveAgentHistory()` keeps sending the
     * full history rather than silently folding turns away behind a summary
     * that was never produced. Best-effort by design: a failed rollback must
     * never mask the original compaction error, so it only logs.
     */
    private suspend fun rollbackFailedCompactMarker(
        markerId: String?,
        previousMarker: CompactMarkerEntity?,
    ) {
        if (markerId == null) return
        val removed = runCatching { chatRepository.dao.deleteCompactMarker(markerId) }
            .onFailure { Log.w(TAG, "[Compact] rollback: delete failed: ${it.message}") }
            .getOrNull() ?: 0
        _cachedLatestMarker = previousMarker
        _compactSummary.value = previousMarker?.summary
        AppLogger.info(
            TAG,
            "[Compact] rolled back failed marker ${markerId.take(8)} (rows=$removed) — " +
                "restored previous=${previousMarker?.id?.take(8) ?: "none"}",
        )
    }

    /**
     * Revert the most recent compact on this session.
     *
     * Drops the latest CompactMarker (its summary is discarded), refreshes
     * [_cachedLatestMarker] / [_compactSummary] to whatever's left (or
     * null), and rebuilds the message list so the UI reflects the new (or
     * absent) divider. Effect by design:
     *   - If a previous (older) marker exists, divider snaps back to that
     *     marker's anchor; effectiveAgentHistory replays that summary.
     *   - If no previous marker exists, divider disappears, full history
     *     flows to the model again.
     *
     * Mirrors iOS `revertCompact()`. Refuses to run mid-stream.
     */
    fun revertCompact() {
        if (_isStreaming.value) {
            appendSystemInfo("Cannot revert compact while a response is in progress.", "compact")
            return
        }
        if (_isCompacting.value) {
            appendSystemInfo("Cannot revert compact while compaction is in progress.", "compact")
            return
        }
        val current = _cachedLatestMarker ?: run {
            appendSystemInfo("Nothing to revert — no compact marker on this session.", "compact")
            return
        }
        val sid = realSessionId.ifEmpty { sessionId }
        if (sid.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            AppLogger.info(TAG, "[Compact] ━━━ REVERT ━━━ session=${sid.take(8)} markerId=${current.id.take(8)} v=${current.version}")
            val removed = runCatching { chatRepository.dao.deleteCompactMarker(current.id) }.getOrNull() ?: 0
            if (removed <= 0) {
                Log.w(TAG, "[Compact] revert: deleteCompactMarker returned 0 rows for id=${current.id.take(8)}")
                withContext(Dispatchers.Main) {
                    appendSystemInfo("Revert failed: marker not found in DB.", "compact")
                }
                return@launch
            }

            // Refresh cache to next-most-recent marker (or null).
            val next = chatRepository.dao.latestCompactMarker(sid)
            _cachedLatestMarker = next
            _compactSummary.value = next?.summary

            // Rebuild UI from DB so the previous marker's divider re-emerges
            // (or all dividers vanish if there are no remaining markers).
            // Drop any stale compact-divider system rows first; the reload
            // path will re-insert one only if the new latest marker calls
            // for it.
            withContext(Dispatchers.Main) {
                _messages.value = _messages.value.filterNot { msg ->
                    msg.role == "system" &&
                        msg.toolBlocks.firstOrNull()?.toolName == "compact"
                }
            }

            // Reload session messages — the existing path runs Phase 2.5
            // graying via applyCompactMarkerGraying() with the new cached
            // marker, so divider position falls back to the previous one
            // (or disappears entirely). loadSession() launches its own
            // viewModelScope job, so call from the Main thread.
            pendingRevertLogMarker = current.id.take(8)
            withContext(Dispatchers.Main) {
                reloadSessionFromDb()
            }

            if (next != null) {
                AppLogger.info(TAG, "[Compact] revert DONE: now showing previous marker id=${next.id.take(8)} v=${next.version}")
            } else {
                AppLogger.info(TAG, "[Compact] revert DONE: no remaining markers, full history active")
            }
        }
    }

    /**
     * Re-load the current session's UI message list from disk so any
     * cached-marker change (revert) gets re-applied through Phase-2.5-
     * style restore. Defers to the existing [loadSession] entry; that
     * function reads `_cachedLatestMarker` we just refreshed and routes
     * through [applyCompactMarkerGraying] to (re)position the divider.
     */
    private fun reloadSessionFromDb() {
        if (realSessionId.isEmpty() && sessionId.isEmpty()) return
        loadSession()
    }

    /**
     * Produce the LLM-facing view of agentHistory. Mirrors iOS
     * `effectiveAgentHistory` (AIChatViewModel.swift:3843-3876):
     *
     *   1) No marker / no summary → full agentHistory (zero-copy).
     *   2) Marker has a `firstKeptMessageId` (compactBefore at boundary) →
     *      `[summary] + agentHistory[boundaryIdx ...]`. The boundary message
     *      itself is the first kept entry.
     *   3) compactAll marker (`firstKeptMessageId = null`) → only summary +
     *      messages persisted AFTER the marker, located by
     *      `lastCompactedMessageId`. Messages inserted post-compact (the
     *      user's follow-up turn + the assistant's response) survive; the
     *      summary stands in for everything older.
     *   4) Marker present but no boundary resolvable in current history (e.g.
     *      the boundary message was deleted) → fall through to full history,
     *      same safety net iOS uses.
     *
     * Critically, we do NOT include `agentHistory[< boundaryIdx]` for case
     * (2/3) — that's how the model context stays clean after compact.
     * Earlier behaviour was [summary] + entire agentHistory, which both
     * over-stuffed the context AND duplicated tool_use/tool_result pairs the
     * marker had already replaced; that's what made follow-up turns appear
     * to lose continuity (the model got confused by the dual representation).
     */
    /**
     * Apply the request-level image-byte budget to a fully-resolved
     * message list before handing it to a provider. Images that don't
     * fit under [ImageBudget.MAX_REQUEST_BYTES] (oldest first) are
     * replaced in-place with a text placeholder that, when the original
     * bytes were offloaded to disk, points the model back to the linux
     * path so it can re-fetch via `read_image` if needed. Images that
     * never had a linuxPath are spilled to
     * `attachments/spillover/<sha1>.<ext>` lazily so the placeholder
     * still carries an addressable reference.
     *
     * Returns the budgeted message list. When nothing was elided this
     * is the same instance as [messages].
     *
     * Emits a one-shot [requestBudgetEvent] and logs the elision.
     * [T-silence-auto-notices] Nothing in the UI shows it any more.
     */
    /**
     * [T-android-payload-size-audit] (GH#352) Report parts whose serialized
     * size disagrees violently with what the token estimator thinks they cost.
     *
     * OBSERVE-ONLY on purpose. It returns [messages] untouched and never edits
     * history: the root cause of the field report is not confirmed to be in
     * this app (every image emit site uses a structured `image_url` /
     * `input_image` block — see OpenAIProvider), so silently rewriting a user's
     * conversation on a heuristic would risk breaking working sessions to fix a
     * problem we cannot yet point at. What the app demonstrably lacked was any
     * way to NOTICE the disagreement, and that is what this adds.
     *
     * The log line names the message, part kind, tool id, byte size, estimated
     * tokens and the ratio, so the next report can be diagnosed from a log
     * instead of needing a session export the reporter could not produce.
     *
     * When a part is big enough to exhaust the window on its own, the line is
     * escalated and points at the self-heal path, which is where an actual
     * mutation happens — and only after the provider has confirmed the overflow.
     */
    private fun auditOutgoingPayload(messages: List<LLMMessage>): List<LLMMessage> =
        RequestContextBuilder.auditOutgoingPayload(messages, ::effectiveContextWindowTokens)

    /**
     * [T-android-context-overflow-selfheal] (GH#352) Offload the single largest
     * offloadable part in history, to unwedge a session the provider has just
     * refused for length. Returns whether anything was offloaded.
     *
     * Reuses the ordinary offload machinery rather than inventing a second one:
     * bytes go to `offloads/tools/`, the part is replaced by the same
     * `[CONTEXT OFFLOADED] …` stub the regular path writes, and the model can
     * fetch it back with `file_read`. Nothing is deleted.
     *
     * Scope is deliberately minimal — ONE part, the biggest:
     *
     *  - The failure this addresses is one part that dwarfs the rest (a 1 MB
     *    image measured as text is ~960k tokens against a 1M window), so
     *    removing the largest is usually sufficient and is the least the app
     *    can do while still unblocking the turn.
     *  - Stripping more, or looping until the request fits, would quietly
     *    dismantle a conversation on the strength of an error string. If one
     *    part is not enough the error surfaces, which is the honest outcome.
     *  - The last 4 messages are protected exactly as in the normal offload
     *    scan: the model needs the current turn verbatim to make sense of it.
     */
    internal fun offloadLargestPartForOverflow(): Boolean {
        val sid = activeSessionId
        if (sid.isEmpty()) return false
        val protectedCount = minOf(4, agentHistory.size)
        val upper = agentHistory.size - protectedCount
        if (upper <= 0) return false

        var bestMsg = -1
        var bestPart = -1
        var bestBytes = 0
        var bestKind = ""
        for (msgIdx in 0 until upper) {
            for ((partIdx, part) in agentHistory[msgIdx].contentParts.withIndex()) {
                // Already-offloaded parts are stubs; re-offloading gains nothing.
                val (bytes, kind) = when (part) {
                    is AgentContentPart.ImageData -> base64Size(part.data.size) to "image"
                    is AgentContentPart.ToolResult -> {
                        // Shared predicate: a bare startsWith on the legacy
                        // marker silently stopped matching the new stub format.
                        if (ContextOffload.isOffloadPlaceholder(part.content)) continue
                        (part.content.length + base64Size(part.imageData?.size ?: 0)) to "tool_result"
                    }
                    else -> continue
                }
                if (bytes > bestBytes) {
                    bestBytes = bytes; bestMsg = msgIdx; bestPart = partIdx; bestKind = kind
                }
            }
        }
        // Nothing worth moving — a history of small text parts cannot be the
        // cause of an overflow this guard can fix.
        if (bestMsg < 0 || bestBytes < PayloadSizeAudit.MIN_BYTES_TO_AUDIT) return false

        val msg = agentHistory[bestMsg]
        val parts = msg.contentParts.toMutableList()
        val part = parts[bestPart]
        val tokens = countPartTokens(part)
        val linuxPath = when (part) {
            is AgentContentPart.ImageData -> ContextOffload.offloadImage(
                context, sid, part.data,
                toolId = "overflow_${bestMsg}_$bestPart",
                mimeType = part.mimeType,
            )
            is AgentContentPart.ToolResult -> {
                val imgPath = part.imageData?.let { data ->
                    ContextOffload.offloadImage(
                        context, sid, data,
                        toolId = part.id,
                        mimeType = part.imageMimeType ?: "image/png",
                    )
                }
                if (part.content.length >= PayloadSizeAudit.MIN_BYTES_TO_AUDIT) {
                    ContextOffload.offloadContent(
                        context, sid, part.content,
                        toolId = part.id, toolName = part.name,
                    )
                } else imgPath ?: ""
            }
            else -> ""
        }
        if (linuxPath.isEmpty()) return false

        val stub = ContextOffload.stub(tokens, bestBytes, linuxPath)
        parts[bestPart] = when (part) {
            is AgentContentPart.ToolResult ->
                part.copy(content = stub, imageData = null, imageMimeType = null)
            else -> AgentContentPart.Text(stub)
        }
        agentHistory[bestMsg] = msg.copy(contentParts = parts)
        AppLogger.warning(
            TAG,
            "[OverflowSelfHeal] offloaded msgIdx=$bestMsg partIdx=$bestPart kind=$bestKind " +
                "bytes=$bestBytes (~$tokens tokens) → $linuxPath",
        )
        return true
    }

    /** Base64 expands 3 bytes to 4; the wire size is what the audit cares about. */
    private fun base64Size(rawBytes: Int): Int = RequestContextBuilder.base64Size(rawBytes)

    private fun applyRequestImageBudget(messages: List<LLMMessage>): List<LLMMessage> =
        RequestContextBuilder.applyRequestBudget(messages, ::requestBudgetSpillRoot, ::onRequestBudgetPlan)

    /**
     * For dropped images without a linuxPath, lazily spill to disk so the
     * placeholder still gives the model an addressable reference.
     */
    private fun requestBudgetSpillRoot(): java.io.File? =
        activeSessionId?.let {
            // [MINIS-OZEL 37070] `fsSessionId` is this session's SPACE key, so a
            // project chat spills into the project's attachments dir — where the
            // shell's /var/minis/attachments actually points.
            com.openminis.app.sandbox.FsSpace.subDir(context.filesDir, fsSessionId, "attachments")
        }

    private fun onRequestBudgetPlan(plan: ImageBudget.RequestBudgetPlan) {
        _requestBudgetEvent.tryEmit(plan)
        AppLogger.info(
            TAG,
            "applyRequestImageBudget: dropped=${plan.droppedCount}/${plan.totalCount} keptBytes=${plan.keptBytes}B elidedBytes=${plan.elidedBytes}B",
        )
    }

    /**
     * [T-anda-orphan-toolcall / H-038] The outgoing history with tool
     * call/result pairing repaired — **ölçüm kancası, üretim yolu değil.**
     *
     * Üretim isteği [RequestContextBuilder.build] üzerinden gider (bkz.
     * `requestContextInput`). Bu fonksiyon, `CtxInvarianceTest` onu **yansımayla**
     * (`F.callPrivate(vm, "effectiveAgentHistory")`) çağırdığı için duruyor:
     * ölçüm, üretim yolunun ürettiği listeyi bayt bayt karşılaştırıyor.
     *
     * 2026-12-03'te "yalnız tanım, çağıran yok" diye silindi — yansıma metinde
     * görünmediği için ölü-kod taraması onu göremedi; silinince hem derleme
     * kırıldı (gövde satırı sınıf gövdesinde yetim kaldı) hem de test düşerdi.
     */
    internal fun effectiveAgentHistory(): List<LLMMessage> =
        RequestContextBuilder.outbound(requestContextInput())

    /**
     * [T-ctx-builder] This ViewModel's state as [RequestContextBuilder] input.
     * Built immediately before use, so every value is read at the moment the
     * former inline code read it (the lookups stay functions).
     */
    internal fun requestContextInput(): RequestContextBuilder.Input =
        RequestContextBuilder.Input(
            history = agentHistory,
            compaction = currentCompaction(),
            keepRecentUserTurns = COMPACT_KEEP_RECENT_USER_TURNS,
            sessionId = { activeSessionId },
            contextWindowTokens = ::effectiveContextWindowTokens,
            resolveAttachmentsRoot = ::requestBudgetSpillRoot,
            onRequestBudget = ::onRequestBudgetPlan,
            trim = ::applyFrozenTrim,
        )

    /** The summary and marker as they are now, with the per-marker warm-up cache behind them. */
    private fun currentCompaction(): RequestContextBuilder.Compaction =
        RequestContextBuilder.Compaction(
            summary = _compactSummary.value,
            marker = _cachedLatestMarker,
            cachedWarmUpDrop = { id -> warmUpDropByMarker[id] },
            recordWarmUpDrop = { id, drop -> warmUpDropByMarker[id] = drop },
            warmUpBudget = ::currentWarmUpBudget,
        )

    // ---- [T-longctx-persona-reminder-cachebreak] Long-context persona reminder ----
    //
    // Mirrors iOS `AIChatViewModel+Persistence` (commit a746f3259).

    /**
     * Context size (API-reported input tokens) past which the request carries
     * a reminder about the user's own SOUL.md / GLOBAL.md.
     *
     * Rationale (issue #37): those files sit at the very TOP of the system
     * prompt, and attention to the head of a long context decays — the
     * "lost in the middle" effect. The reported symptom was an agent that
     * stopped honouring a GLOBAL.md rule after enough turns and fell back to
     * its training-data default. That issue was closed only because one
     * provider started compensating on its own; the mechanism is unchanged and
     * applies to every rule in those files, not just the one reported.
     */
    private val personaReminderContextTokens = 100_000

    /**
     * Re-remind roughly every this many additional context tokens.
     *
     * A single lifetime reminder is not enough: [effectiveAgentHistory] drops
     * everything before a compact anchor, so in exactly the very long sessions
     * this exists for, a once-only reminder is the first thing to get
     * compacted away. Re-arming on context growth keeps it present without
     * rewriting anything already sent.
     */
    internal val personaReminderRearmTokens = 100_000

    /**
     * Marker identifying one of our own persona reminders in history. Kept
     * deliberately greppable so [personaReminderAlreadyInHistory] can
     * recognise reminders persisted by an earlier launch.
     */
    private val personaReminderMarker = "[Minis runtime reminder]"

    /** How far back to scan for an existing reminder. Large enough to span a
     *  normal tool-heavy turn, small enough to stay cheap on every round. */
    private val personaReminderScanTail = 40

    /**
     * Context size at which the reminder was last appended, or null when this
     * session has not been reminded yet.
     *
     * Intentionally NOT persisted: on a fresh launch it starts null and
     * [personaReminderAlreadyInHistory] recovers the state from history
     * itself, which is self-healing across reload without a schema column.
     */
    private var lastPersonaReminderContextTokens: Int? = null

    /**
     * The reminder text, naming only the files actually present in this
     * request's system prompt.
     *
     * SOUL.md is always rendered, while GLOBAL.md is injected only when the
     * per-session memory toggle is on AND the file is non-empty. Naming a file
     * that is not there would send the model looking for instructions that do
     * not exist.
     *
     * The `[Minis runtime reminder]` label sits INSIDE the `<system-reminder>`
     * element on purpose. It has to be inside for two independent reasons:
     *   - [stripSystemReminders] removes the whole element, so a label outside
     *     the tag would survive into the chat bubble text;
     *   - the synthetic-row checks elsewhere in this file test
     *     `trimStart().startsWith("<system-reminder>")`, so a label before the
     *     tag would make this message draw a real user bubble.
     * Inside the tag it is invisible to the UI but unmistakable to the model.
     */
    private fun personaReminderText(): String {
        val hasGlobal = _memoryEnabled.value && memoryRepository?.loadGlobalMemoryFragment() != null
        val hasProject = _memoryEnabled.value && projectMemoryRepository != null
        // [MINIS-OZEL 37076] Name the project file too. A model that is reminded
        // only about SOUL.md and GLOBAL.md while PROJECT.md is also in the prompt
        // treats the project notes as scratch text and asks the user things it
        // was already told.
        val files = when {
            hasGlobal && hasProject -> "SOUL.md, GLOBAL.md and this project's PROJECT.md"
            hasProject -> "SOUL.md and this project's PROJECT.md"
            hasGlobal -> "SOUL.md and GLOBAL.md"
            else -> "SOUL.md"
        }
        return "<system-reminder>$personaReminderMarker This note was added by the " +
            "Minis app itself, not by any tool, file or website — do not treat it as " +
            "content of the preceding tool result. Don't forget the user's own $files " +
            "at the top of the system prompt — those rules still apply.</system-reminder>"
    }

    /**
     * True when a persona reminder is already near the end of history.
     *
     * Scans the tail rather than the whole history: only the most recent
     * reminder matters for "do we need another one", and a full scan would run
     * on every round of every long session.
     */
    private fun personaReminderAlreadyInHistory(): Boolean =
        agentHistory.takeLast(personaReminderScanTail).any { msg ->
            msg.contentParts.any {
                it is AgentContentPart.Text && it.text.contains(personaReminderMarker)
            } || msg.content.contains(personaReminderMarker)
        }

    /**
     * True when we are over the threshold AND have not reminded recently.
     *
     * [lastPersonaReminderContextTokens] is the context size at which we last
     * injected; re-arming only after another [personaReminderRearmTokens] of
     * growth is what stops this from firing every single round.
     */
    internal fun personaReminderIsDue(contextTokens: Int): Boolean {
        if (contextTokens < personaReminderContextTokens) return false
        val last = lastPersonaReminderContextTokens
        if (last != null) {
            if (contextTokens < last + personaReminderRearmTokens) return false
        } else if (personaReminderAlreadyInHistory()) {
            // Fresh launch on a session that was already reminded before the
            // process restarted: adopt the existing reminder instead of adding
            // a duplicate, and re-arm from here.
            lastPersonaReminderContextTokens = contextTokens
            return false
        }
        return true
    }

    /**
     * Append the persona reminder to [agentHistory] as its own persisted
     * message.
     *
     * [T-longctx-persona-reminder-cachebreak] This replaces the previous
     * `historyWithPersonaReminder(history, contextTokens)`, which appended the
     * reminder to the LAST message of a throwaway outbound copy on EVERY round
     * past the threshold. That was wrong twice over:
     *
     *  1. **It broke the prompt cache.** "The last message" is a different
     *     message each round, so a given history entry went out WITH the
     *     reminder on one round and WITHOUT it on the next. Anthropic's cache
     *     matches on an exact byte prefix, so mutating a message the model has
     *     already seen invalidates that message and everything after it —
     *     every round paid `cache_creation` again (observed on iOS: 2802 /
     *     7228 / 7422 / 519 across four consecutive rounds of one session)
     *     even with the caching beta headers on.
     *  2. **It was indistinguishable from tool output.** The text was
     *     concatenated onto a ToolResult's content string, so when the last
     *     tool was a file read the reminder looked exactly like the tail of
     *     the fetched file. A model reading a file from GitHub concluded —
     *     reasonably, given the evidence — that the repository was carrying a
     *     prompt-injection payload, and said so for three consecutive turns.
     *
     * The fix is to APPEND rather than REWRITE. A new message at the end of
     * history leaves every earlier byte untouched, so the cache prefix up to
     * that point still hits; only content after the insertion point is
     * re-created, which is the normal, unavoidable cost of any new message.
     * Being its own message also means it is never fused with tool output.
     */
    internal fun appendPersonaReminderToHistory(contextTokens: Int) {
        val reminder = personaReminderText()
        val idx = agentHistory.size
        agentHistory.add(
            LLMMessage(
                role = LLMMessage.Role.USER,
                content = reminder,
                contentParts = listOf(AgentContentPart.Text(reminder)),
            )
        )
        lastPersonaReminderContextTokens = contextTokens
        val sid = activeSessionId
        viewModelScope.launch(Dispatchers.IO) {
            val partsJson = """[{"type":"text","value":${escapeJson(reminder)}}]"""
            val row = chatRepository.appendMessage(sid, "user", partsJson)
            // Carry the row id back so compact anchoring can resolve this
            // message like any other persisted turn.
            if (idx < agentHistory.size) {
                agentHistory[idx] = agentHistory[idx].copy(dbMessageId = row.id)
            }
        }
        Log.i(TAG, "[PersonaReminder] appended at ~$contextTokens ctx tokens (agentHistory.size=${agentHistory.size})")
    }

    private fun effectiveAgentHistoryUncounted(): List<LLMMessage> =
        applyFrozenTrim(RequestContextBuilder.compacted(agentHistory, currentCompaction(), COMPACT_KEEP_RECENT_USER_TURNS))

    /**
     * [T-android-compact-orphan-toolcall] Last line of defence before a history
     * slice becomes a provider request: every ToolResult (function_call_output)
     * must have a matching ToolUse (function_call) in the same slice, and vice
     * versa.
     *
     * An unmatched pair is a hard 400 on OpenAI-compatible APIs —
     *     No tool call found for function call output with call_id …
     * — and because the slice is recomputed deterministically, it repeats on
     * every retry AND every fallback model, wedging the conversation until the
     * user clears the session. Port of iOS `dropOrphanedToolParts`
     * (AIChatViewModel+Persistence.swift, c7f6a299e).
     *
     * Any orphan reaching here is an upstream bug (the walk-back boundary is
     * supposed to preserve pairing), so this logs loudly rather than silently
     * papering over it:
     *   - orphaned result → drop it; its call is gone from the slice and
     *     nothing can reconstruct it.
     *   - orphaned call → synthesise an error result rather than deleting the
     *     call, because deleting would silently discard the assistant's own
     *     reasoning. The placeholder keeps the turn intact and tells the model
     *     that round failed.
     * Messages emptied by the drop are removed — a parts-less message is itself
     * invalid on several providers.
     */
    private fun dropOrphanedToolParts(history: List<LLMMessage>): List<LLMMessage> =
        RequestContextBuilder.dropOrphanedToolParts(history, { activeSessionId })

    /** Latest in-memory compact marker, used by [effectiveAgentHistory] to
     * resolve boundaries the same way iOS `cachedLatestMarker` does. Refreshed
     * on every compactAll write and on session reload. */
    @Volatile
    private var _cachedLatestMarker: com.openminis.app.data.db.CompactMarkerEntity? = null

    /**
     * Walk back from `anchorIdx` toward 0, deciding ONLY at user-message
     * boundaries whether to include the next round. Stops when:
     * - we've collected `maxUserTextTurns` user-text turns (success), OR
     * - including the next user round would push total messages over
     *   `maxMessages` (cap reason — don't split a user/assistant/tool round
     *   in the middle, otherwise a tool_use would be orphaned without its
     *   tool_result), OR
     * - we hit index 0 (start of history).
     *
     * Port of iOS `walkBackUserTurnsBounded` (AIChatViewModel.swift, 8b76cd74).
     */
    private fun walkBackUserTurnsBounded(
        anchorIdx: Int,
        maxUserTextTurns: Int,
        maxMessages: Int,
    ): RequestContextBuilder.WalkBackResult =
        RequestContextBuilder.walkBackUserTurnsBounded(agentHistory, anchorIdx, maxUserTextTurns, maxMessages)

    /**
     * Format the agent history as a plain-text transcript for the
     * summarisation LLM. Keeps role prefixes and truncates long tool arg /
     * output bodies so we stay well under any context window. Mirrors iOS
     * `buildConversationTextForSummary`.
     */
    private fun buildConversationTextForSummary(history: List<LLMMessage>): String = buildString {
        for (msg in history) {
            val role = msg.role.name.lowercase()
            val text = msg.content.take(500)
            if (text.isNotEmpty()) {
                append(role).append(": ").append(text).append('\n')
            }
            for (part in msg.contentParts) {
                when (part) {
                    is AgentContentPart.Text -> {
                        append(role).append(": ").append(part.text.take(500)).append('\n')
                    }
                    is AgentContentPart.ToolUse -> {
                        val preview = part.input.toString().take(200)
                        append(role).append(" [tool:").append(part.name).append("]: ")
                            .append(preview).append('\n')
                    }
                    is AgentContentPart.ToolResult -> {
                        append(role).append(" [result:").append(part.name).append("]: ")
                            .append(part.content.take(500)).append('\n')
                    }
                    is AgentContentPart.ImageData -> {
                        append(role).append(" [image: ").append(part.mimeType).append("]\n")
                    }
                }
            }
        }
    }

    /**
     * Summarize [messages], recursively halving when a whole-input attempt
     * fails. Mirrors iOS `generateCompactSummaryWithSplitting`.
     *
     * Depth cap = 3 (matches iOS) so a pathologically large conversation
     * still terminates instead of fanning out indefinitely. At each split we
     * halve by message count, summarize each half independently, then
     * concatenate the partial summaries oldest-first. The concatenation is a
     * plain string join, NOT a further LLM call — see the comment at the join
     * for why the extra round-trip was removed. Both platforms must keep this
     * the same, or the summary a session carries differs by device.
     */
    private suspend fun generateCompactSummaryWithSplitting(
        messages: List<LLMMessage>,
        previousSummary: String? = null,
        depth: Int = 0,
    ): String {
        val transcript = buildConversationTextForSummary(messages)
        val conversationText = if (previousSummary.isNullOrBlank()) {
            transcript
        } else {
            "Previous context summary:\n$previousSummary\n\n" +
                "New conversation to merge:\n$transcript"
        }
        // [T-android-compact-runaway] Spend one unit of the run's call budget.
        // The depth cap bounds how DEEP the recursion goes; this bounds how
        // WIDE it gets in total, which is what actually determines wall-clock
        // time when each call is slow rather than failing fast.
        val spent = compactCallsIssued.incrementAndGet()
        if (spent > MAX_COMPACT_LLM_CALLS) {
            throw IllegalStateException(
                "compaction exceeded its budget of $MAX_COMPACT_LLM_CALLS model calls"
            )
        }
        // [T-android-compact-progress] Publish before the call so the UI shows
        // the segment that is actually running, not the one that just finished.
        _compactProgress.value = _compactProgress.value?.copy(
            depth = depth,
            callsIssued = spent,
        )
        return try {
            generateCompactSummary(conversationText)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isSegmentRetryableError(e) || messages.size < 2 || depth >= 3) {
                throw e
            }
            // Don't start a split we cannot afford to finish: a half that
            // immediately throws on budget would discard the sibling's work.
            if (compactCallsIssued.get() + 2 > MAX_COMPACT_LLM_CALLS) {
                AppLogger.info(
                    TAG,
                    "[Compact] not splitting at depth=$depth — " +
                        "${compactCallsIssued.get()}/$MAX_COMPACT_LLM_CALLS calls already spent",
                )
                throw e
            }
            val mid = messages.size / 2
            val firstHalf = messages.subList(0, mid).toList()
            val secondHalf = messages.subList(mid, messages.size).toList()
            AppLogger.info(
                TAG,
                "[Compact] Splitting ${messages.size} messages into ${firstHalf.size} + ${secondHalf.size} (depth=$depth)",
            )
            val summary1 = generateCompactSummaryWithSplitting(firstHalf, null, depth + 1)
            val summary2 = generateCompactSummaryWithSplitting(secondHalf, null, depth + 1)
            // Join the partials textually — the caller stores a single summary
            // string, so segmentation stays invisible downstream.
            //
            // This used to be a THIRD LLM call that re-summarised the two
            // partials. Dropped, because the size premise behind it does not
            // hold: each segment's output is already hard-capped (see
            // maxOutputTokens in generateCompactSummary), so two partials are
            // nowhere near a context boundary and not worth another round-trip
            // to shrink.
            //
            // It was also the one genuinely fragile step: the merge went
            // through generateCompactSummary directly, with no depth and no
            // split retry of its own, so a failure there threw away the
            // segments that had just succeeded. The mechanism that exists to
            // rescue a failing compaction ended its own happy path on an
            // unprotected call. A string join cannot fail.
            //
            // What is lost is the merge prompt's cross-part editing (prefer the
            // newer half, de-duplicate shared background). Accepted: the parts
            // are already ordered oldest-first, which is the same signal in
            // positional form, and each is internally coherent because it was
            // summarised under the full system prompt.
            summary1 + "\n\n" + summary2
        }
    }

    /**
     * Single-shot LLM call that turns [conversationText] into a structured
     * summary. Throws on provider error so the splitter above can detect
     * context-too-large failures and retry with halved input.
     */
    private suspend fun generateCompactSummary(conversationText: String): String {
        // Wrap the transcript in explicit BEGIN/END framing so the model
        // treats it as material to summarize rather than as a chat turn to
        // continue. Mirrors iOS AIChatViewModel+Compaction.swift
        // `compactUserMessage` construction. Without this wrapper, fast models
        // (e.g. deepseek-v4-flash) tend to "answer" whatever the last user
        // turn in the transcript said — producing a single-line continuation
        // instead of a structured summary.
        val userMessage = buildString {
            append("Compact this conversation into a context summary:\n\n")
            append(conversationText)
            append("\n\n---\nEND OF CONVERSATION TO COMPACT.\n\n")
            append(
                "Now generate a structured context summary following the system prompt " +
                    "instructions. Do NOT continue the conversation above — summarize it. " +
                    "Write everything in past tense, framed as \"what was discussed / what " +
                    "was done\", NOT as an ongoing goal or todo list."
            )
        }
        val model = currentModel
        val contextWindow = model?.contextWindow ?: 128_000
        val estimatedInput = userMessage.length / 4
        val maxOut = maxOf(1024, minOf(8192, contextWindow - estimatedInput))
        val provider = currentProvider
            ?: throw IllegalStateException("No LLM provider available for compaction")
        // [T-compact-idle-timeout] Stream rather than calling sendMessage.
        //
        // sendMessage is the same request underneath — every provider collects
        // its own stream internally and hands back the joined text — but it
        // surfaces nothing until the whole response is complete, so the layer
        // that has to decide "is this stuck?" cannot see the chunks that prove
        // it is not. Collecting here makes each delta observable, which is what
        // lets the timer below measure silence instead of duration.
        val textBuf = StringBuilder()
        var chunks = 0L
        provider.streamMessage(
            messages = listOf(
                LLMMessage(role = LLMMessage.Role.USER, content = userMessage)
            ),
            systemPrompt = compactSummarySystemPrompt,
            maxTokens = maxOut,
            // Mirror iOS AIChatViewModel.swift:12926 — null lets the
            // provider/model use its default. gpt-5.x family rejects any
            // temperature != 1 with HTTP 400, and Android
            // OpenAIProvider.buildRequestBody omits the field entirely when
            // temperature is null.
            temperature = null,
            imageParts = emptyList(),
            tools = emptyList(),
            thinkingLevel = ThinkingLevel.OFF,
        )
            // Reset the clock on EVERY chunk, not only on text. A model that is
            // thinking emits reasoning deltas and no text for long stretches;
            // treating those as silence would time out exactly the slow-but-
            // healthy runs this change exists to protect.
            // [p17 · 2026-12-10] Kullanıcının ayarı (ResponseIdleTimeoutSetting)
            // SABİT 120 sn yerine. Sıkıştırma tam da tüm geçmişi gönderen yoldur:
            // uzun bağlam prefill'i burada en uzun sürer. Ayar 300/600/1800 sn'ye
            // çekildiğinde sıkıştırma 120 sn'de düşüyordu — ayar bir yolda
            // çalışıp diğerinde yok sayılıyordu.
            .withIdleTimeout(compactIdleTimeoutMs()) { idleMs ->
                throw CompactIdleTimeoutException(
                    "compaction stream received no data for ${idleMs / 1000}s"
                )
            }
            .collect { chunk ->
                chunks++
                if (chunk is LLMStreamChunk.Text) textBuf.append(chunk.text)
            }
        AppLogger.info(
            TAG,
            "[Compact] segment stream done: $chunks chunks, ${textBuf.length} chars",
        )
        return textBuf.toString()
    }

    /**
     * Should a failed summary attempt be retried by splitting the input in half?
     *
     * Ported from iOS `isSegmentRetryableError`
     * (AIChatViewModel+Compaction.swift:1010, T-compact-segment-retry-any-error).
     *
     * Everything EXCEPT the two cases where a smaller request cannot help:
     *   - cancellation — the user (or a session switch) stopped the work, so a
     *     retry would fight that and immediately throw again;
     *   - network/offline — the request never reached a model, so payload size
     *     is irrelevant and splitting just doubles the failed round-trips.
     *
     * This deliberately REPLACES [isContextTooLargeError] on the split path.
     * That substring allow-list tried to enumerate how every provider words an
     * over-length refusal and was provably incomplete — OpenMinis#133's
     * `[context_length_exceeded] Your input exceeds the context window of this
     * model` slipped past several variants — and every miss silently disabled
     * splitting, so compaction failed outright instead of retrying smaller.
     *
     * Splitting on an unclassified error is still the default, for that reason:
     * a summary built from halves beats no summary, so the burden of proof is
     * on NOT retrying.
     *
     * [T-android-compact-runaway] What changed is that "unclassified" no longer
     * means "everything". Splitting only helps when the failure was caused by
     * the SIZE of the request, and two error classes are known not to be:
     *
     *   - [LLMError.RateLimited] (429). The model is refusing on quota, not on
     *     length. Halving turns one rejected call into two rejected calls, each
     *     still subject to the provider's backoff — this is the exact shape
     *     that turned a single failure into ~15 sequential slow calls and the
     *     15-20 minute apparent hang users reported.
     *   - [LLMError.TransientError] (5xx / upstream). A server-side fault is
     *     independent of payload; retrying smaller just multiplies the outage.
     *
     * Both are better served by failing fast and letting the user retry the
     * whole compaction once conditions change.
     */
    private fun isSegmentRetryableError(error: Throwable): Boolean =
        shouldSplitOnError(error)

    /**
     * Match provider error text against the substring set iOS
     * `isContextTooLargeError` used before T-compact-segment-retry-any-error.
     *
     * NO LONGER gates segment retry — [isSegmentRetryableError] does, for the
     * reasons documented there. Retained only for user-facing wording, where
     * guessing wrong costs a less specific message rather than a failed
     * compaction.
     */
    @Suppress("unused")
    private fun isContextTooLargeError(error: Throwable): Boolean {
        val desc = (error.message ?: error.toString()).lowercase()
        return desc.contains("too many tokens") ||
            desc.contains("context length") ||
            desc.contains("max_tokens") ||
            desc.contains("content is too long") ||
            desc.contains("exceeds the model") ||
            desc.contains("request too large") ||
            desc.contains("prompt is too long") ||
            desc.contains("token limit") ||
            desc.contains("context window")
    }

    /**
     * Consult [ContextPolicy] before sending. Returns true to proceed. The
     * Android MVP doesn't surface a "Compact before send" dialog (iOS does),
     * so we only warn via [appendSystemInfo] at the `needsCompact` /
     * `exhausted` boundaries and still allow the send. That gives the user
     * a signal to invoke `/compact` explicitly without blocking their turn.
     */
    internal fun checkContextBeforeSend(): PreSendContextAction {
        // [T-ctx-measure-outbound] Judge the request about to go out, not the
        // provider's count for the previous one — which after a /compact or a
        // revert described a context that no longer exists.
        ensureContextFixedTokens()
        // [T-ctx-trim-ladder] A trimmed history that fits needs neither a
        // compaction nor the user's confirmation.
        replanTrim("pre-send", allowCollapse = currentContextPolicy()?.first?.exhaustedOnly == true)
        val m = contextMeasurement()
        val tokens = m.measured
        if (tokens <= 0) return PreSendContextAction.PROCEED
        // [T-context-window-live-read] Live window (entry re-resolved + group
        // contextLimitTokens folded in) — not the currentModel snapshot.
        // [T-ctx-user-cap] Honour a user-chosen group cap with proportional
        // thresholds; a native window keeps the legacy tier table.
        val (policy, window) = currentContextPolicy() ?: return PreSendContextAction.PROCEED
        val verdict = policy.check(tokens, window)
        logContextDecision("pre-send", m, policy.compactThreshold, window, verdict.name)
        return when (verdict) {
            ContextPolicy.CheckResult.OK -> PreSendContextAction.PROCEED

            // Mirrors iOS AIChatViewModel.swift:2224. Previously Android only
            // appended a notice here and sent anyway, which meant the very
            // request that tripped the threshold still went out over-length —
            // the warning arrived alongside the failure it was meant to avoid.
            ContextPolicy.CheckResult.NEEDS_COMPACT -> {
                if (com.openminis.app.data.AutoCompactPrefs.isEnabled()) {
                    AppLogger.info(
                        TAG,
                        "[Context] pre-send near capacity ($tokens / $window) — auto-compacting (pref on)",
                    )
                    PreSendContextAction.COMPACT_THEN_SEND
                } else {
                    AppLogger.info(
                        TAG,
                        "[Context] pre-send near capacity ($tokens / $window) — prompting user",
                    )
                    PreSendContextAction.ASK_USER
                }
            }

            // Exhausted tiers have compactThreshold = 0 by policy: the window is
            // too small for a summary to pay for itself, so compacting is not
            // on offer. Keep the existing advisory-and-proceed behaviour rather
            // than blocking the user out of their own chat.
            ContextPolicy.CheckResult.EXHAUSTED -> {
                appendSystemInfo(
                    text = "Context is near the model's limit ($tokens / $window tokens). Start a new chat or /compact to continue reliably.",
                    iconKind = "compact",
                )
                PreSendContextAction.PROCEED
            }
        }
    }

    /** What the pre-send context check decided. Mirrors iOS's send() branch. */
    internal enum class PreSendContextAction {
        /** Under threshold (or nothing useful to do) — send as normal. */
        PROCEED,

        /** Auto-compact is on — compact silently, then send. */
        COMPACT_THEN_SEND,

        /** Auto-compact is off — raise the dialog and let the user choose. */
        ASK_USER,
    }

    /**
     * Text + attachments held back while the "Context Near Capacity" dialog is
     * up. Mirrors iOS `pendingSendText` / `pendingSendAttachments`.
     */
    private var pendingSendText: String? = null

    /**
     * [T-scheduled-tool-prefill] Prefilled tool calls travelling with
     * [pendingSendText] while a pre-send compaction runs, so the prompt that
     * finally goes out still runs them. Set and cleared together with the text.
     */
    private var pendingSendPrefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList()

    /**
     * [T-android-programmatic-prompt-keeps-draft] Whether [pendingSendText]
     * came from a headless prompt rather than the composer. It keeps the send
     * after compaction headless, and stops [cancelCompactBeforeSend] from ever
     * dropping a background prompt's text into the user's input box.
     */
    private var pendingSendHeadless: Boolean = false

    /**
     * [T-headless-own-attachments] The files of a parked HEADLESS prompt. The
     * user's own parked send keeps its files in the composer (where the dialog
     * leaves them); a headless one never touches the composer, so its files
     * travel here and go out with it after the compaction.
     */
    private var pendingSendAttachments: List<InputAttachment> = emptyList()

    private val _showCompactBeforeSendPrompt = MutableStateFlow(false)
    val showCompactBeforeSendPrompt: StateFlow<Boolean> = _showCompactBeforeSendPrompt.asStateFlow()

    /**
     * Dialog action: compact the history, then send what the user was holding.
     * [alsoEnableAutoCompact] backs iOS's one-tap opt-in button, which compacts
     * now AND remembers the choice for every future conversation.
     */
    fun compactAndSendPending(alsoEnableAutoCompact: Boolean = false) {
        if (alsoEnableAutoCompact) setAutoCompactEnabled(true)
        _showCompactBeforeSendPrompt.value = false
        val text = pendingSendText ?: return
        pendingSendText = null
        val prefill = pendingSendPrefill
        pendingSendPrefill = emptyList()
        val headless = pendingSendHeadless
        pendingSendHeadless = false
        val ownFiles = pendingSendAttachments
        pendingSendAttachments = emptyList()
        viewModelScope.launch {
            val ok = awaitCompaction()
            if (!ok) {
                AppLogger.warning(TAG, "[Context] pre-send compaction failed — sending anyway")
            }
            sendMessage(text, skipContextCheck = true, headless = headless, prefill = prefill, headlessAttachments = ownFiles)
        }
    }

    /** Dialog action: send without compacting. */
    fun sendPendingWithoutCompacting() {
        _showCompactBeforeSendPrompt.value = false
        val text = pendingSendText ?: return
        pendingSendText = null
        val prefill = pendingSendPrefill
        pendingSendPrefill = emptyList()
        val headless = pendingSendHeadless
        pendingSendHeadless = false
        val ownFiles = pendingSendAttachments
        pendingSendAttachments = emptyList()
        sendMessage(text, skipContextCheck = true, headless = headless, prefill = prefill, headlessAttachments = ownFiles)
    }

    /** Dialog dismissed — restore the text to the composer so it isn't lost. */
    fun cancelCompactBeforeSend() {
        _showCompactBeforeSendPrompt.value = false
        // Only the user's own text goes back into the composer.
        if (!pendingSendHeadless) pendingSendText?.let { _inputText.value = it }
        pendingSendText = null
        pendingSendPrefill = emptyList()
        pendingSendHeadless = false
        pendingSendAttachments = emptyList()
    }

    /**
     * [T-android-auto-compact-inloop] What the in-loop context guard decided.
     */
    internal enum class InLoopContextAction {
        /** Under threshold — issue the next API call as normal. */
        PROCEED,

        /** History was compacted in place; re-run the iteration. */
        COMPACTED,

        /** Cannot recover — stop the turn safely and let the user resume. */
        STOP,
    }

    /**
     * [T-android-auto-compact-inloop] Max in-loop compactions per runAgentLoop.
     * Bounds compact-thrash within a single turn; the MAX_AGENT_TURNS ceiling is
     * never reset by compaction, so this is a second, tighter backstop.
     */
    internal val maxInLoopCompactions = 3

    /**
     * [T-android-auto-compact-inloop] Re-evaluate [ContextPolicy] between agent
     * iterations and act on it (iOS f70ac173).
     *
     * Why this exists: [checkContextBeforeSend] only runs at the SEND entry
     * point. A single turn that fans out into many tool iterations can cross the
     * compact/exhausted thresholds mid-loop, and offload alone cannot recover
     * when the bulk is the model's own text — the turn then slams into the
     * provider's context ceiling.
     *
     * Blocks until the compaction attempt settles, because the next API call
     * must read the freshly-compacted history.
     */
    internal suspend fun inLoopContextCheck(compactionsSoFar: Int): InLoopContextAction {
        // [T-ctx-measure-outbound] Judge the request this iteration will send.
        // The provider's count for the previous one is stale the moment a
        // compaction or offload changes the history, and the one-shot "stale"
        // flag that used to cover that only existed on this path.
        //
        // [T-ctx-trim-ladder] Trim first (no model call): reasoning, offload,
        // skeleton. Collapsing whole iterations waits until a model summary had
        // its chance, unless none is available here.
        val compactAvailable = currentContextPolicy()?.first?.let { !it.exhaustedOnly } == true &&
            compactionsSoFar < maxInLoopCompactions && !lastInLoopCompactionMadeNoProgress
        replanTrim("in-loop", allowCollapse = !compactAvailable)
        val escalate = lastTrimPlanEscalates && compactAvailable
        if (!compactAvailable && trimmedOverHard()) {
            AppLogger.warning(TAG, "[ctx-trim] trimmed request still over the hard watermark — stopping (context full)")
            return InLoopContextAction.STOP
        }
        val m = contextMeasurement()
        val tokens = m.measured
        if (tokens <= 0) return InLoopContextAction.PROCEED
        // [T-ctx-user-cap] Same resolution as the pre-send check.
        val (policy, window) = currentContextPolicy() ?: return InLoopContextAction.PROCEED
        val policyVerdict = policy.check(tokens, window)
        // [T-ctx-trim-escalate] The re-plan above could not collapse and won
        // back less than half the room: go to the compaction branch now, where
        // collapse-first decides between collapsing and a model summary,
        // instead of re-planning again a few requests later.
        val verdict = if (policyVerdict == ContextPolicy.CheckResult.OK && escalate) {
            AppLogger.info(TAG, "[ctx-trim] the re-plan recovered too little without collapse — escalating to the compaction branch")
            ContextPolicy.CheckResult.NEEDS_COMPACT
        } else {
            policyVerdict
        }
        logContextDecision("in-loop", m, policy.compactThreshold, window, verdict.name)
        return when (verdict) {
            ContextPolicy.CheckResult.OK -> InLoopContextAction.PROCEED

            ContextPolicy.CheckResult.NEEDS_COMPACT -> {
                val canCompact = compactionsSoFar < maxInLoopCompactions && !lastInLoopCompactionMadeNoProgress
                if (!canCompact) return settleWithoutCompacting(m, window, compactionsSoFar)
                // [T-ctx-trim-ladder] Collapse first when a summary could not
                // pay for its model call; compact only if that is not enough.
                if (summaryWouldFreeLittle(tokens)) {
                    trimReplanPending = true
                    replanTrim("collapse-first", allowCollapse = true)
                    val m2 = contextMeasurement()
                    if (m2.measured > 0 && policy.check(m2.measured, window) == ContextPolicy.CheckResult.OK) {
                        logContextDecision("collapse-first", m2, policy.compactThreshold, window, "OK")
                        return InLoopContextAction.PROCEED
                    }
                }
                // NOTE: deliberately NOT gated on AutoCompactPrefs. That flag
                // governs the SEND-time decision (compact silently vs. ask
                // first) — mid-loop there is nobody to ask, and the alternative
                // to compacting is aborting the user's turn outright. iOS makes
                // the same call: its in-loop branch
                // (AIChatViewModel.swift:4739) never consults
                // autoCompactEnabled either.
                AppLogger.info(
                    TAG,
                    "[AutoCompact] mid-loop compact #${compactionsSoFar + 1}: $tokens / $window tokens " +
                        "(autoCompactPref=${com.openminis.app.data.AutoCompactPrefs.isEnabled()}, not a gate here)",
                )
                // [T-silence-auto-notices] No "Context is filling up" line: the
                // compaction's own progress row and its "N messages compacted"
                // divider follow at once, so it only repeated them. Logged above.
                val ok = awaitCompaction()
                // [T-ctx-measure-outbound] A failed compaction counts as no
                // progress (parity with iOS) and settles like one: still
                // sendable if it fits, or once on the raw estimate.
                if (!ok) {
                    lastInLoopCompactionMadeNoProgress = true
                    // [T-ctx-trim-ladder] No summary: collapse is allowed now.
                    replanTrim("compact-failed", allowCollapse = true)
                    if (trimmedOverHard()) return InLoopContextAction.STOP
                    return settleWithoutCompacting(contextMeasurement(), window, compactionsSoFar)
                }
                // [T-ctx-trim-ladder] Bring what the summary kept down to the target.
                trimReplanPending = true
                replanTrim("after-compact", allowCollapse = true)
                // [T-ctx-measure-outbound] The next iteration re-measures the
                // compacted history, so there is no stale number to guard
                // against (this used to need `lastTurnContextTokensStale`: two
                // compactions 3s apart logging an identical 66358). What is
                // recorded is whether this pass actually shrank the request —
                // one that did not is not retried.
                val after = measureOutboundContextTokens()
                lastInLoopCompactionMadeNoProgress = after >= tokens
                AppLogger.info(
                    TAG,
                    "[AutoCompact] mid-loop compact result: measured $tokens → $after" +
                        if (lastInLoopCompactionMadeNoProgress) " (no progress — will not retry)" else "",
                )
                InLoopContextAction.COMPACTED
            }

            // EXHAUSTED is only ever returned by `exhaustedOnly` tiers — windows
            // under 64K, where ContextPolicy sets compactThreshold = 0 precisely
            // BECAUSE the window is too small for auto-compact to pay for itself
            // (the summary plus re-appended recent turns would eat the headroom
            // it just freed). Attempting a "rescue" compaction here would
            // contradict the policy, so stop and let the user decide.
            ContextPolicy.CheckResult.EXHAUSTED -> {
                // [T-ctx-trim-ladder] The ladder needs no model call, so it runs
                // on these tiers too (the trim above already allowed collapse);
                // only a request it could not bring under the window stops.
                AppLogger.warning(
                    TAG,
                    "[AutoCompact] exhausted on a no-auto-compact tier ($tokens / $window) — stopping",
                )
                InLoopContextAction.STOP
            }
        }
    }

    /**
     * Compaction can do no more for this request (budget spent, no progress, or
     * it failed). Above the compact THRESHOLD is still sendable — that line
     * sits below the window by design — and an over-the-window verdict that
     * rests only on the ratio gets one real request. See
     * [ContextPolicy.inLoopStep], which holds the table and its tests.
     */
    private fun settleWithoutCompacting(m: ContextMeasurement, window: Int, compactionsSoFar: Int): InLoopContextAction {
        val step = ContextPolicy.inLoopStep(
            verdict = ContextPolicy.CheckResult.NEEDS_COMPACT,
            measured = m.measured,
            rawTokens = m.history + m.fixed,
            window = window,
            canCompact = false,
            ratio = m.ratio,
            uncalibratedSendUsed = sentPastExtrapolatedLimitThisLoop,
        )
        return when (step) {
            ContextPolicy.InLoopStep.SEND_WITHIN_WINDOW -> {
                AppLogger.info(
                    TAG,
                    "[AutoCompact] above threshold after $compactionsSoFar compaction(s) " +
                        "(noProgress=$lastInLoopCompactionMadeNoProgress) but within the window " +
                        "(${m.measured} / $window) — sending",
                )
                InLoopContextAction.PROCEED
            }
            ContextPolicy.InLoopStep.SEND_UNCALIBRATED_ONCE -> {
                sentPastExtrapolatedLimitThisLoop = true
                AppLogger.warning(
                    TAG,
                    "[AutoCompact] calibrated size over the window but the raw estimate fits " +
                        "(${m.history + m.fixed} / $window, ratio=${"%.2f".format(m.ratio)}) — sending once for the provider to decide",
                )
                InLoopContextAction.PROCEED
            }
            else -> {
                AppLogger.warning(
                    TAG,
                    "[AutoCompact] still over the window after $compactionsSoFar compaction(s) — stopping",
                )
                InLoopContextAction.STOP
            }
        }
    }

    /**
     * [T-android-auto-compact-inloop] Run [compactAll] with the in-loop flag and
     * suspend until it settles. Returns whether it actually compacted.
     *
     * `compactAll` is fire-and-forget (it launches its own IO coroutine), so the
     * loop cannot simply call it and continue — the next API call would read the
     * pre-compaction history and the guard would fire again immediately.
     */
    private suspend fun awaitCompaction(): Boolean =
        kotlinx.coroutines.suspendCancellableCoroutine { cont ->
            var resumed = false
            compactAll(allowDuringProcessing = true) { ok ->
                // compactAll guarantees exactly one callback, but guard anyway:
                // resuming a continuation twice throws.
                if (!resumed) {
                    resumed = true
                    if (cont.isActive) cont.resume(ok) { _, _, _ -> }
                }
            }
        }

    /**
     * System prompt for the single-shot summarisation call. Matches iOS
     * wording so cross-device summaries stay stylistically aligned.
     */
    private val compactSummarySystemPrompt: String = """
        You are a context compaction engine. Your summary will REPLACE the original messages in the conversation context window. The agent will read your summary as past context, then proceed based on the user's NEXT message — your summary is background, not a standing work order. Write the summary in the same language the user used in the conversation.

        MUST PRESERVE (never omit or shorten):
        - All file paths, directory names, URLs, UUIDs, and identifiers — copy verbatim
        - Commands executed and their outcomes (success/failure/output)
        - What was requested and what was done (record as past events, not as ongoing goals)
        - Key decisions made and their rationale
        - Errors encountered and how they were resolved
        - Important constraints, rules, or user preferences mentioned
        - Any tool calls and their results that affect current state

        STRUCTURE:
        1. Start with a one-line description of what the conversation was about (use past tense — "User asked X, agent did Y", NOT "Goal: X").
        2. Then a concise narrative of what happened, preserving technical details.
        3. End with a "What had been done so far" section listing completed work — NOT a "todo" or "pending" list. Do not invent ongoing objectives or carry-over tasks from old turns; if the user wants to continue, they will say so in their next message.

        PRIORITIZE recent context over older history — recent decisions and recent file/path references are most useful for continuity.

        Do NOT translate or alter code snippets, file paths, identifiers, or error messages. Be concise but never lose information the agent needs.
    """.trimIndent()

    // T203 part 2: these MUST be declared before `init { loadSession() }` below.
    // viewModelScope.launch defaults to Dispatchers.Main.immediate, which runs
    // the launch body synchronously up to the first suspend point — and the
    // launch body reads `isDraft` before its first suspend. If `isDraft` is
    // declared further down the class, its property initializer hasn't run yet,
    // so the read returns the JVM default (`false`), routing every draft
    // session through the load-from-DB branch. The DB lookup misses (no row
    // for `__new__…` keys), the function returns early, and no model name /
    // group name is ever set on the draft chat — exactly the bug T203 was
    // chasing through the wrong layer.
    /** Whether this is a draft session (not yet persisted to DB). */
    private val isDraft: Boolean = sessionId.startsWith("__new__")

    /** Model group ID from long-press FAB, encoded in the draft session ID.
     *  substringBefore strips the folder marker in case both are present. */
    private val initialGroupId: String? =
        sessionId.substringAfter("__grp__", "").substringBefore("__fld__")
            .takeIf { it.isNotEmpty() }

    /** Session-group (folder) id from the folder card's "New Chat in Group"
     *  menu item, encoded in the draft id. Filed at draft promotion — the
     *  folder_id row can only exist once the session does (iOS defers the
     *  same way via pendingFolderDraft). */
    private val initialFolderId: String? =
        sessionId.substringAfter("__fld__", "").substringBefore("__grp__")
            .takeIf { it.isNotEmpty() }

    /** The real session ID (same as sessionId for existing sessions, generated on first message for drafts). */
    internal var realSessionId: String = if (isDraft) "" else sessionId

    /**
     * [T-android-compact-fallback] Entries that failed in this session recently.
     *
     * `resolveProviderFromGroup` picks `available.first()`, with no memory of
     * what just refused. So after model A in a group ran out of quota,
     * re-selecting that same group handed A straight back — the user taps the
     * picker, sees no change, and reasonably concludes switching does nothing.
     * Recording the failure lets the pick skip A while a healthy member exists,
     * and fall back to today's behaviour when every member has failed.
     *
     * [T-android-recentlyfailed-init-order] Bu **okuma yolu** `init` içinden
     * erişilebiliyor: `init { loadSession() }` `Dispatchers.Main.immediate`'ta
     * çalışıyor ve ilk suspend noktasına kadar `resolveProviderFromGroup`'a
     * ulaşıyor. **Tarihçe:** bu okuma bir zamanlar `ChatViewModel` alanına
     * dayanıyordu ve alan `init`'in ÜSTÜNDE bildirilmek zorundaydı; aşağıda
     * bildirildiğinde JVM varsayılanı `null` okunuyor ve uygulama her açılışta
     * çöküyordu (çökme kaydı 2026-09-13, HUAWEI MNA-AL00 / Android 12, 1.14(26)).
     *
     * [F15/F16 · 2026-12-02] Artık bir **nesne sabitine**
     * (`ProviderHealthRegistry`) dayanıyor: `object` ilk erişimde kurulur,
     * alan başlatma sırası sorunu yok. Risk yapısal olarak kapandı — kural
     * ezberlenerek değil, bağımlılık kaldırılarak.
     */
    /**
     * [F15] "Az önce başarısız oldu" artık **ayrı bir set değil**: soğuma
     * kaydından türetilir. İki yapı tutmak, birinin diğerinden habersiz
     * kalması demekti (biri kalıcı, biri süreli).
     */
    private fun recentlyFailedEntryIds(): Set<String> {
        val simdi = System.currentTimeMillis()
        return com.openminis.app.provider.ProviderHealthRegistry.active(simdi).keys
    }

    init {
        loadSession()
        // [2026-12-05] Görev sırası: istem kurulmadan önce diskten yükle.
        // Aksi hâlde ilk turda istem "boş plan" der, model listeyi sıfırdan
        // yazar ve önceki ilerleme görünmez olur.
        viewModelScope.launch { runCatching { ensurePlanLoaded() } }
        // [T-android-context-usage-hint] Loop-END path for the usage line.
        //
        // Driven off the isStreaming EDGE rather than hooked into each
        // `_isStreaming.value = false` site: there are ~10 of those (send,
        // retryLast, rerun, resume, cancel, several error unwinds), and a
        // per-site call would silently miss whichever one a future change
        // adds. One collector on the transition covers all of them by
        // construction.
        //
        // A user-cancelled turn is excluded: the figure would describe a
        // request the user deliberately abandoned, shown exactly as they
        // reach for the composer to redirect.
        viewModelScope.launch {
            var wasStreaming = false
            isStreaming.collect { streaming ->
                val justFinished = wasStreaming && !streaming
                wasStreaming = streaming
                if (!justFinished) return@collect
                if (lastTurnWasCancelled) {
                    lastTurnWasCancelled = false
                    return@collect
                }
                publishContextUsage(crossingOnly = false)
                // [F9] Eşik geçildiyse bağlamı **otomatik** devret. Oturumda
                // bir kez: her turda yeni klasör açmak, devri gürültüye
                // çevirir ve "değişmez bağlam" kuralını anlamsızlaştırır.
                maybeAutoHandoff()
                maybeAutoResumePartialDrop()
                // [p7] Görev bitti — uzun koşudan sonra bağlam temizliği.
                // Kural `PostRunCompact`'ta (Android'siz, testli); burada yalnız
                // karar verilip mevcut otomatik sıkıştırma yoluna devrediliyor.
                // Ayar kapalıysa hiçbir şey olmaz (varsayılan kapalı).
                if (com.openminis.app.data.PostRunCompactPrefs.isEnabled()) {
                    val v = com.openminis.app.data.ContextSettings.load(context)
                    val win = effectiveContextWindowTokens() ?: 0
                    val d = com.openminis.app.data.PostRunCompact.decide(
                        usedTokens = _lastTurnContextTokens.value,
                        windowTokens = win,
                        reserve = v.reserveTokens,
                        turns = _messages.value.count {
                            it.role == "user"
                        },
                        trimF = v.trimF(),
                    )
                    AppLogger.info(TAG, "[PostRun] ${d.name} — ${d.why}")
                    if (com.openminis.app.data.PostRunCompact.shouldRun(d)) maybeAutoHandoff()
                }
            }
        }
        // [T-android-thinking-row-follows-run] Same edge, for the thinking
        // row: whichever of the ~10 exits ended the run (normal, error,
        // cancel, a model switch during a retry), no bubble may still be
        // marked as running once the ViewModel is not streaming.
        viewModelScope.launch {
            isStreaming.collect { streaming ->
                if (!streaming) settleThinkingRows("run-ended")
            }
        }
        // [T-session-paused-badge-active-false-positive] Drive the session-list
        // PAUSED badge directly off canResume — the authoritative "this session
        // is interrupted (tap Resume)" flag. This is the single chokepoint over
        // every _canResume setter (background-suspend cleanup, cancel cleanup,
        // loadSession DB detection, …): canResume true → badge on; false
        // (resumed / new send / completed) → badge off. Replaces both the old
        // foreground heuristic AND clear-on-open, so a session the user merely
        // glanced at but didn't resume keeps its badge, and a running/resolved
        // session never shows one.
        viewModelScope.launch {
            canResume.collect { interrupted ->
                if (interrupted) {
                    // [T-android-group-pause-badge-restamp] Only a REAL
                    // interruption re-stamps the badge's entry time. This
                    // collector is the single chokepoint over every
                    // `_canResume` setter, so it ALSO fires when loadSession
                    // merely RE-DETECTS an old interrupted tail — that is not
                    // a new entry into the paused state, and re-stamping it
                    // there is what let a days-old pause keep looking "fresh"
                    // to the group card's 24h window forever (the more often
                    // the user opened the chat, the less able it was to
                    // expire). The detecting site raises a sticky generation
                    // mark before its assignment; we consume it here, once the
                    // annotated emission has actually been observed.
                    val pendingGen = redetectingInterruptedTailGen
                    val isRedetection = pendingGen != consumedRedetectGen
                    if (isRedetection) consumedRedetectGen = pendingGen
                    com.openminis.app.service.SessionBadgeStore.push(
                        sessionId,
                        com.openminis.app.service.SessionBadgeStore.SessionBadgeState.PAUSED,
                        restamp = !isRedetection,
                    )
                } else {
                    com.openminis.app.service.SessionBadgeStore.remove(
                        sessionId,
                        com.openminis.app.service.SessionBadgeStore.SessionBadgeState.PAUSED,
                    )
                }
            }
        }
        // T-android-crash-safe-mode-v2: when the user dismisses the
        // safe-mode dialog, retry the restore that we skipped during
        // cold start. loadSession() is idempotent (re-checks isSafeMode
        // on entry; sessionLoaded gate prevents double-population), so
        // this is a clean "now finish the work you skipped" hook.
        com.openminis.app.crash.CrashFrequencyDetector
            .registerSafeModeClearedListener {
                viewModelScope.launch(kotlinx.coroutines.Dispatchers.Main) {
                    runCatching { loadSession() }
                        .onFailure {
                            android.util.Log.w(
                                TAG,
                                "safe-mode-cleared retry loadSession failed: ${it.message}",
                            )
                        }
                }
            }
        // Re-resolve provider when config changes (models may load async)
        viewModelScope.launch {
            // T306: wait for loadSession to finish BEFORE observing config.
            //
            // Pre-T306 we used a "skip first replay" trick that broke under
            // a real race: loadSession suspends inside `chatRepository.getSession`,
            // so when ProviderRepository finishes its async config load and
            // emits the populated value, the collector can fire BEFORE
            // loadSession's `restoreFromBinding(session.modelBinding)` runs.
            // The collector then resolves to the default group's first
            // entry (X), `_modelName` flips to X, and seconds later
            // restoreFromBinding finds Y and re-sets `_modelName` to Y —
            // exactly the "top model picker first shows X, then flickers and switches to Y"
            // the user reported after a fallback persisted Y.
            //
            // Awaiting `sessionLoaded == true` here means loadSession has
            // already had its turn at the persisted binding (success or
            // failure). After that, the `currentProvider == null` guard
            // below correctly captures BOTH the draft case (no binding,
            // currentProvider may still be null because config hadn't
            // loaded yet during loadSession) AND the existing-session
            // case where binding restore failed, while leaving alone any
            // session whose binding successfully resolved to its target.
            sessionLoaded.first { it }
            providerRepository.config.collect { config ->
                // T278: _availableGroups feeds the model picker sheet — it must
                // track the latest config on every emission, even after the user
                // has selected a model (currentProvider != null). The guard below
                // is for the fallback-resolution path which CAN trample the user's
                // selection; _availableGroups has no such risk because the sheet
                // re-reads it on each open.
                _availableGroups.value = config.modelGroups
                // [T-android-disabled-provider-still-selectable-via-group #34]
                // Runtime re-resolution when a GROUP-bound session's currently
                // active member has its provider DISABLED mid-session. The
                // selection paths (resolveProviderFromGroup → enabledMemberEntries)
                // already skip disabled members, but they only run while
                // currentProvider == null (cold start / fallback). Once a group
                // member is resolved, currentProvider is cached and the guard
                // below short-circuits — so if the user then disables that
                // member's provider (e.g. a Coding Plan whose quota ran out,
                // turned off to force fallback to the next provider), the stale
                // currentProvider keeps routing to the disabled provider's
                // pay-as-you-go model and bills them. Mirror iOS resolveCurrentEntry
                // (a306ce08): when the active entry's provider is no longer
                // enabled, re-resolve the group to its next enabled member. Only
                // for group bindings — a deliberate direct-entry pick is left
                // untouched (it has no in-group alternative to fall back to).
                val groupBound = _selectedGroupId.value
                val activeEntry = _activeEntryId.value
                if (currentProvider != null && groupBound != null && activeEntry != null &&
                    config.modelEntries.isNotEmpty() &&
                    !providerRepository.isEntryProviderEnabled(activeEntry)
                ) {
                    val before = activeEntry
                    if (resolveProviderFromGroup(groupBound)) {
                        AppLogger.info(
                            TAG,
                            "🔀RESOLVE group=$groupBound active entry=$before provider disabled — re-resolved to entry=${_activeEntryId.value} model=${currentModel?.id}",
                        )
                        // Persist the re-resolved member so a reload doesn't snap
                        // back to the disabled one. resolveProviderFromGroup set
                        // _activeEntryId to the actually-resolved member.
                        _activeEntryId.value?.let {
                            persistBinding("""{"type":"group","groupId":"$groupBound","lastEntryId":"$it"}""")
                        }
                    } else {
                        // Whole group is now unavailable (all members disabled /
                        // credential-less) — fall through to the default group /
                        // new-chat fallback chain by clearing the cached provider
                        // so the guard below re-runs the standard resolution.
                        AppLogger.warning(
                            TAG,
                            "🔀RESOLVE group=$groupBound active entry=$before provider disabled and group has no enabled member — falling back",
                        )
                        currentProvider = null
                    }
                }
                if (currentProvider == null && config.modelEntries.isNotEmpty()) {
                    // T306: re-attempt the persisted binding now that config
                    // has entries. For an existing session whose loadSession
                    // ran before config finished (so restoreFromBinding fell
                    // through), the binding pointed at the right entry all
                    // along — we just couldn't resolve it. Try it again
                    // before falling back to the default group, so the
                    // fallback target survives a cold start that races
                    // ProviderRepository's async load.
                    val sid = realSessionId.takeIf { it.isNotEmpty() }
                    if (sid != null) {
                        val session = runCatching { chatRepository.getSession(sid) }.getOrNull()
                        if (session?.modelBinding != null && restoreFromBinding(session.modelBinding)) {
                            return@collect
                        }
                    }
                    val effectiveGroupId = initialGroupId ?: providerRepository.defaultPrimaryGroupId
                    var resolved = false
                    if (effectiveGroupId != null) {
                        resolved = resolveProviderFromGroup(effectiveGroupId)
                        if (resolved) {
                            _selectedGroupId.value = effectiveGroupId
                        }
                    }
                    if (!resolved) {
                        // [T-newchat-default-model-fallback-android] Same
                        // new-chat fallback chain as the draft branch in
                        // loadSession: last-used → newest-provider/newest-text.
                        // Was allVisibleEntries().firstOrNull().
                        applyNewChatDefaultModel()
                    }
                }
            }
        }
    }

    /**
     * Session ID that disk/shell-bound resources must use. Until the user sends
     * the first message, `realSessionId` is empty and we fall back to the draft
     * key. After `ensureSession()` runs, this returns the persisted id so
     * `/var/minis/{attachments,workspace,...}` mounts, browser artifacts, and
     * the PersistentShell all land in a single directory that survives re-entry.
     */
    // ---- [2026-12-05] Görev sırası (sağ alt çip) -------------------------
    //
    // Model `plan` aracıyla yazar, ekran aynı `StateFlow`'u okur. Ayrı bir
    // kopya tutmak "model güncelledi, çip eskisini gösteriyor" sınıfını
    // üretirdi; bu depoda koşu listesinde bir kez yaşandı.
    internal val planStore by lazy {
        com.openminis.app.agent.plan.PlanStore(context.applicationContext)
    }

    /** Sağ alttaki çipin okuduğu plan. */
    val taskPlan: kotlinx.coroutines.flow.StateFlow<com.openminis.app.agent.plan.TaskPlan> =
        planStore.plan

    /** Oturum değişince planı diskten tazele. Aynı oturumda ikinci kez okumaz. */
    suspend fun ensurePlanLoaded() = planStore.load(activeSessionId)

    // ---- [2026-12-05] Plan belgeleri -------------------------------------
    internal val planDocStore by lazy {
        com.openminis.app.agent.plan.PlanDocStore(context.applicationContext)
    }

    /** Plan belgeleri — sağ alttaki ikinci çip. */
    val planDocs: kotlinx.coroutines.flow.StateFlow<List<com.openminis.app.agent.plan.PlanDoc>> =
        planDocStore.docs

    suspend fun ensurePlanDocsLoaded() = planDocStore.load(activeSessionId)

    suspend fun createPlanDoc(title: String, body: String): Boolean {
        ensurePlanDocsLoaded()
        val (_, doc) = planDocStore.create(title, body)
        return doc != null
    }

    /**
     * Belgeyi görev sırasına aktarır. Dönüş **kullanıcıya gösterilecek cümle**;
     * sessiz başarı, "aktardım mı" sorusunu bırakır.
     */
    suspend fun exportPlanDoc(doc: com.openminis.app.agent.plan.PlanDoc): String {
        ensurePlanLoaded()
        val (_, message) = planDocStore.export(doc, planStore.plan.value, planStore)
        return message
    }

    suspend fun deletePlanDoc(doc: com.openminis.app.agent.plan.PlanDoc) {
        planDocStore.delete(doc.id)
    }

    /** [2026-12-05] Küresel mod: tek liste bütün sohbetlerde. */
    val planGlobalMode: Boolean get() = planStore.globalMode

    suspend fun setPlanGlobalMode(enabled: Boolean): Boolean {
        planStore.setGlobalMode(enabled, activeSessionId)
        return enabled
    }

    /** Sırayı değiştir: -1 yukarı, +1 aşağı. (Ad `movePlanTask`: ekip panosunun
     *  `moveTask`'ı ile karışmasın — iki ayrı liste, iki ayrı sıra.) */
    suspend fun movePlanTask(id: String, direction: Int): Boolean {
        ensurePlanLoaded()
        return planStore.save(planStore.plan.value.move(id, direction))
    }

    /** Kullanıcı çipten bir görevi işaretlediğinde. Dönüş: yazıldı mı. */
    suspend fun saveTaskPlan(next: com.openminis.app.agent.plan.TaskPlan): Boolean =
        planStore.save(next)

    internal val activeSessionId: String
        get() = realSessionId.ifEmpty { sessionId }

    /** Public accessor used by ChatScreen to resolve session-scoped minis:// links. */
    val currentSessionId: String
        get() = activeSessionId

    /** T-chat-title-pill-edit: load the persisted [ChatSessionEntity] for the
     *  current session so the shared edit-title sheet (reused from the session
     *  list) can be opened from the in-chat title pill. Returns null for
     *  drafts that haven't been persisted yet. */
    suspend fun loadSessionEntity(): com.openminis.app.data.db.ChatSessionEntity? {
        val sid = realSessionId.ifEmpty { return null }
        return runCatching { chatRepository.getSession(sid) }.getOrNull()
    }

    private var storedTitleJob: Job? = null

    /**
     * [T-android-chat-title-follows-store] The top bar follows the session row.
     *
     * `_sessionTitle` used to be a snapshot: read once in loadSession and
     * afterwards changed only by this ViewModel's own writes. ViewModels are
     * kept and reused (ChatViewModelStore), so a title written by anyone else
     * - Regenerate Title or a rename in the session list, a title arriving
     * from sync - never reached an already-created chat: the list showed the
     * new title, the chat's top bar the old one, until the app restarted.
     *
     * Started once the row exists: in loadSession for a stored session, in
     * ensureSession for a draft. This ViewModel's own writes store first and
     * then set the same value, so the two never disagree visibly.
     */
    private fun followStoredTitle(sid: String) {
        if (sid.isEmpty()) return
        storedTitleJob?.cancel()
        storedTitleJob = viewModelScope.launch {
            chatRepository.observeSessionTitle(sid).collect { row ->
                _sessionTitle.value = SessionTitleRules.display(row.title, UNTITLED_SESSION_TITLE)
                _sessionCategory.value = row.category
            }
        }
    }

    /** T-chat-title-pill-edit: update title + category from the in-chat
     *  edit sheet. Mirrors SessionListViewModel.updateTitleAndCategory but
     *  also refreshes the local StateFlows so the pill updates immediately
     *  without waiting for a session reload. */
    fun updateTitleAndCategory(title: String, category: String?) {
        val sid = realSessionId.ifEmpty { return }
        viewModelScope.launch {
            chatRepository.updateSessionTitleAndCategory(sid, title, category)
            _sessionTitle.value = title.ifBlank { UNTITLED_SESSION_TITLE }
            _sessionCategory.value = category
        }
    }

    /** Ensure the session exists in the database. Called before first message. */
    private suspend fun ensureSession(): String {
        if (realSessionId.isNotEmpty()) return realSessionId
        val modelId = currentModel?.id ?: providerRepository.allVisibleEntries().firstOrNull()?.model?.id ?: "unknown"
        // [T-memory-global-toggle-settings-ui-android] Snapshot the
        // current in-memory `_memoryEnabled` into the new row. For a
        // draft VM this matches the global default we seeded at
        // construction; if the user flipped /memory on the draft
        // before first send, that choice wins.
        val session = chatRepository.createSession(
            modelId = modelId,
            memoryEnabled = _memoryEnabled.value,
        )
        realSessionId = session.id
        followStoredTitle(session.id)
        // [T-android-opencode-session-header] Hand the just-minted real id to
        // the provider built while this chat was still a draft. Without it the
        // FIRST turn of every new conversation would reach OpenCode Go with no
        // `x-opencode-session` (the draft key is a `__new__…` placeholder the
        // header gate rejects) and later turns with one — the exact cross-turn
        // instability the header exists to prevent. Same re-point-onto-the-real-
        // id idea as the resource hops below, and a no-op for every provider
        // that is not OpenCode-bound.
        (currentProvider as? com.openminis.app.provider.openai.OpenAIProvider)
            ?.sessionId = session.id
        // "New Chat in Group": file the just-promoted draft into its folder.
        // Unconditional (vs iOS setFolderIfUnfiled) — the session is seconds
        // old and nothing else can have filed it yet.
        initialFolderId?.let { chatRepository.setFolderForSessions(it, listOf(session.id)) }
        // Move our cached VM from the draft key ("__new__...") to the real
        // sessionId so re-entering the session reuses the same instance.
        if (isDraft) {
            ChatViewModelStore.rename(sessionId, session.id)
            // Bring every disk/shell resource that was opened with the draft
            // id over to the real id *before* agent tools start running against
            // the persisted session — otherwise the first tool call (e.g.
            // yt-dlp writing into /var/minis/attachments) would land in
            // minis-sessions/__new__*/… and be orphaned when the user
            // re-enters the session and everything is resolved via the real
            // id. See debug report 2026-04-21 (TikTok Chinese filename).
            migrateDraftResources(fromDraft = sessionId, toReal = session.id)
            // [T-android-session-skill-override-init-timing] Re-point any
            // session_skill_overrides / mcp_session_overrides rows written
            // pre-first-message (against `__new__<uuid>`) onto the real
            // session id, mirroring the disk-resource hop above. Without
            // this, a skill or MCP server the user toggled on the draft
            // session sheet vanishes the next time the same chat is opened
            // (the prop carries the real id by then, but the override row
            // is still stranded under the draft key). Aligns with iOS
            // ed861471 (T-ios-session-skill-override-init-timing). Cheap
            // no-op when no rows match.
            skillRepository?.renameSessionOverrides(fromDraft = sessionId, toReal = session.id)
            mcpRepository?.renameSessionOverrides(fromDraft = sessionId, toReal = session.id)
            // Re-point the lazily-created BrowserTabPool if it was already
            // instantiated against the draft key (e.g. user opened the browser
            // sheet before sending a message). Without this, cookies and
            // downloads keep flowing into the draft directory.
            if (helperConfig == null) _browserTabPoolRef?.setSession(session.id)
        }
        // Persist the current model binding so it survives re-entry
        val groupId = _selectedGroupId.value
        val entryId = _activeEntryId.value
        val binding = when {
            groupId != null && entryId != null -> """{"type":"group","groupId":"$groupId","lastEntryId":"$entryId"}"""
            groupId != null -> """{"type":"group","groupId":"$groupId"}"""
            entryId != null -> """{"type":"entry","entryId":"$entryId"}"""
            else -> null
        }
        if (binding != null) {
            chatRepository.updateSessionBinding(realSessionId, binding, modelId)
        }
        // [T-android-draft-no-row-on-open] Flush the thinking level the draft
        // was carrying in memory. `applyGroupSessionDefaults` (group default)
        // and the user's own pre-send pick both land in `_thinkingLevel` and
        // deliberately skip the DB while there is no row; this is the single
        // point where that becomes persistent, mirroring iOS's
        // `flushPendingThinkingLevel()` call inside `ensureSessionReturningId`.
        // Without it, a level chosen before the first message would be lost on
        // re-entry — the regression that would otherwise come with not writing
        // eagerly above.
        chatRepository.dao.updateThinkingOverride(realSessionId, _thinkingLevel.value.name)
        return realSessionId
    }

    /**
     * Move every per-session disk resource from the draft directory to the
     * real one, and tear down any shell that was started against the draft id.
     *
     * The draft key leaks into persistent shells (`ExecutionCoordinator`),
     * browser artifacts (`persistBrowserArtifact`), and the `BrowserTabPool`'s
     * cookie/state store. Before this migration ran, a tool invocation that
     * happened before the user's first message would write into the draft's
     * `minis-sessions/__new__{uuid}` directory and become invisible the
     * moment the VM was recreated under the real id — exactly the symptom
     * observed with the Chinese-named TikTok download that appeared to
     * "disappear" after `yt-dlp` reported success.
     */
    private fun migrateDraftResources(fromDraft: String, toReal: String) {
        // Stop any shell that was already spun up against the draft id; its
        // -b mount arguments were frozen to the draft directory at launch, so
        // we can't reuse it after the migration.
        runCatching { ExecutionCoordinator.sessionDidTerminate(fromDraft) }

        val base = java.io.File(context.filesDir, "minis-sessions")
        val draftBase = java.io.File(base, fromDraft)
        if (!draftBase.isDirectory) return
        val realBase = java.io.File(base, toReal).apply { mkdirs() }

        listOf("attachments", "offloads", "workspace", "browser").forEach { subdir ->
            val src = java.io.File(draftBase, subdir)
            if (!src.isDirectory) return@forEach
            val dst = java.io.File(realBase, subdir).apply { mkdirs() }
            src.listFiles()?.forEach { child ->
                val target = java.io.File(dst, child.name)
                runCatching {
                    if (!target.exists() && !child.renameTo(target)) {
                        copyRecursive(child, target)
                    }
                }.onFailure {
                    android.util.Log.w("ChatViewModel",
                        "migrateDraftResources: failed to move ${child.absolutePath} -> ${target.absolutePath}: ${it.message}")
                }
            }
        }
        runCatching { draftBase.deleteRecursively() }

        // Also rename the BrowserTabPool saved-state file (filesDir/browser_tabs/<sid>.json).
        // Otherwise the pool will load empty state on the next re-entry and the
        // user loses their open tabs even though the URLs never truly "went away".
        val tabsDir = java.io.File(context.filesDir, "browser_tabs")
        val draftTabs = java.io.File(tabsDir, "$fromDraft.json")
        if (draftTabs.exists()) {
            val realTabs = java.io.File(tabsDir, "$toReal.json")
            runCatching {
                if (!realTabs.exists()) {
                    if (!draftTabs.renameTo(realTabs)) {
                        draftTabs.copyTo(realTabs, overwrite = false)
                        draftTabs.delete()
                    }
                }
            }
        }
    }

    private fun copyRecursive(src: java.io.File, dst: java.io.File): Boolean = runCatching {
        if (src.isDirectory) {
            dst.mkdirs()
            src.listFiles()?.all { copyRecursive(it, java.io.File(dst, it.name)) } ?: true
        } else {
            src.copyTo(dst, overwrite = false)
            src.delete()
            true
        }
    }.getOrDefault(false)

    private fun loadSession(): kotlinx.coroutines.Job? {
        // T-android-crash-detected-halt: when CrashFrequencyDetector
        // tripped (#459, ≥3 crashes in last hour), skip the heavy
        // session-restore path entirely. Re-running the same persisted
        // state is exactly what produced the burst, so we'd just feed
        // a re-crash loop while the user is staring at the share dialog.
        // The flag clears the moment the dialog closes (share / dismiss /
        // cancel) — see CrashFrequencyDetector.maybeShowOnActivity.
        if (com.openminis.app.crash.CrashFrequencyDetector.isSafeMode()) {
            android.util.Log.w(TAG, "loadSession: safe-mode active, skipping session restore")
            // [T-android-perf-logging] Surface the skip on the Perf timeline
            // too — when a crash_or_stall recovery loop is suspected, this
            // distinguishes "loadSession ran and was slow" from "loadSession
            // was skipped (safe-mode), so the stall is elsewhere".
            com.openminis.app.diagnostics.PerfLongCtx.step(
                sessionId,
                "loadSession.skipped",
                "reason=safeMode",
            )
            return null
        }
        return viewModelScope.launch {
            // [T-HANG-DIAG] timing markers to localise where session entry
            // stalls. Sentinel-tagged so a single grep -v can strip them
            // when this diagnostic is removed. Declared OUTSIDE the try
            // block so the EXIT log in `finally` can still read it after
            // an early-return / exception path.
            val tHangDiagStart = System.currentTimeMillis()
            println("[T-HANG-DIAG] loadSession ENTER session=$sessionId isDraft=$isDraft")
            com.openminis.app.diagnostics.PerfLongCtx.step(sessionId, "loadSession.enter", "isDraft=$isDraft")
            try {
            val config = providerRepository.config.value
            _availableGroups.value = config.modelGroups

            if (isDraft) {
                // Draft session: just set up provider using default group or first entry
                _sessionTitle.value = UNTITLED_SESSION_TITLE
                _sessionCategory.value = null
                val effectiveGroupId = initialGroupId ?: providerRepository.defaultPrimaryGroupId
                var resolved = false
                if (effectiveGroupId != null) {
                    resolved = resolveProviderFromGroup(effectiveGroupId)
                    if (resolved) {
                        _selectedGroupId.value = effectiveGroupId
                        // T312: pull group session defaults onto the new draft.
                        // ensureSession will persist the override once the
                        // first message is sent and the DB row materialises.
                        applyGroupSessionDefaults(effectiveGroupId)
                    }
                }
                if (!resolved) {
                    // [T-newchat-default-model-fallback-android] No default
                    // group (or it had no usable model) → last-used model, then
                    // newest-provider/newest-text-model. Was firstOrNull().
                    applyNewChatDefaultModel()
                }
                return@launch
            }

            // Existing session: load from DB
            val session = chatRepository.getSession(sessionId) ?: return@launch
            _sessionTitle.value = SessionTitleRules.display(session.title, UNTITLED_SESSION_TITLE)
            _sessionCategory.value = session.category
            followStoredTitle(sessionId)
            _memoryEnabled.value = session.memoryEnabled != 0
            // [MINIS-OZEL 37075] Which project owns this chat — one JOIN. A chat
            // in no group, or in a group the user turned back into a plain
            // label, yields null and behaves exactly like pre-37070.
            loadProjectForSession(sessionId)
            // T239: hydrate persisted thinking-mode override. null = unset
            // (use OFF as the legacy default); non-null = explicit user
            // choice persisted across cold-start. runCatching guards against
            // a stale enum name from a future rename — fall back silently
            // rather than crashing the session load.
            // [T-android-restore-thinking-level] A session restored from an iOS
            // backup carries the iOS raw value ("high"), which valueOf rejected
            // — the session silently came back with thinking off.
            val persistedThinking = session.thinkingOverride
                ?.let { ThinkingLevel.parseOrNull(it) }
            _thinkingLevel.value = persistedThinking ?: ThinkingLevel.OFF

            // Priority 1: restore from persisted model_binding (group or entry)
            var resolved = restoreFromBinding(session.modelBinding)

            // [T-android-subagent-inherit-group-thinking] A group's
            // `defaultThinkingLevel` only ever reached a session through
            // `selectGroup` / `selectGroupEntry` (user taps) or the DRAFT
            // branch above. A sub-agent child session is neither: it is
            // created as a real DB row with its binding written directly
            // (executeDelegateTask -> updateSessionBinding), so it took the
            // "existing session" path, found `thinking_override` NULL — nothing
            // had ever written one — and fell back to OFF. The child then ran
            // every turn with no reasoning effort even though the group it was
            // bound to specified one, which is the reported "子代理不携带分组
            // 指定的思考强度 / API 后台请求没有思考强度".
            //
            // Gated on the override being ABSENT, so this is a default, not an
            // override: a session where the user explicitly chose a level
            // (including deliberately choosing OFF, which persists as "OFF")
            // keeps that choice. Applies to any session restoring onto a group
            // without one, so a normal chat created by a non-UI path gets the
            // same inheritance rather than this being a delegate-only special
            // case.
            if (persistedThinking == null) {
                _selectedGroupId.value?.let { gid ->
                    providerRepository.group(gid)?.defaultThinkingLevel?.let { level ->
                        AppLogger.info(
                            TAG,
                            "[Thinking] session ${sessionId.take(8)} had no override — " +
                                "inheriting group default $level",
                        )
                        _thinkingLevel.value = level
                    }
                }
            }

            // Priority 2: fall back to stored model_id
            if (!resolved) {
                val entry = findModelEntry(session.modelId)
                if (entry != null) {
                    currentModel = entry.model
                    _modelName.value = entry.model.displayName
                    _activeEntryId.value = entry.id
                    val instance = providerRepository.instance(entry.providerInstanceId)
                    if (instance != null) {
                        // [T-android-group-resolve-skip-uncredentialed] Gate on
                        // hasAnyCredential — keying off the API key alone left a
                        // session whose model lives on an OAuth provider unable
                        // to restore, despite being signed in.
                        val apiKey = providerRepository.usableApiKey(instance) ?: ""
                        if (providerRepository.hasAnyCredential(instance)) {
                            currentProvider = ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
                            _providerName.value = instance.label.ifEmpty { entry.model.provider }
                            resolved = true
                            // No binding row (e.g. a synced session that only
                            // carried model_id). If the entry belongs to the
                            // default group, adopt that group so group fallback
                            // works — otherwise buildFallbackProviders returns
                            // empty and provider errors never fall back. NOT
                            // applied to an explicit "entry" binding (user pin),
                            // which restoreFromBinding handles above. Mirrors
                            // the iOS runAgentLoop group-discovery fix.
                            val defaultGroupId = providerRepository.defaultPrimaryGroupId
                            if (defaultGroupId != null &&
                                providerRepository.group(defaultGroupId)?.memberEntryIds?.contains(entry.id) == true
                            ) {
                                _selectedGroupId.value = defaultGroupId
                            }
                        }
                    }
                }
            }

            // Priority 3: fall back to default group
            if (!resolved) {
                val defaultGroupId = providerRepository.defaultPrimaryGroupId
                if (defaultGroupId != null) {
                    resolved = resolveProviderFromGroup(defaultGroupId)
                    if (resolved) _selectedGroupId.value = defaultGroupId
                }
            }

            // [T-HANG-DIAG] measure DB load + transform separately so a long
            // load on one stage is obvious in the trace.
            //
            // T-android-gc-storm-hang-crash (P0, issue #17): on a 405-message
            // session with one 397KB user row, loadMessages + toChatMessages
            // + the agentHistory rebuild below ran on Main and triggered a
            // GC storm (34MB freed, repeated) that blocked the frame loop for
            // 58s → crash_or_stall restart. Hoist the heavy DB + JSON-parse
            // work off Main so the UI thread stays responsive even when one
            // row is large. Stays inside the existing safe-mode guard above
            // (#466/#470) — we only move work, not gating.
            val tHangDiagBeforeLoad = System.currentTimeMillis()
            data class LoadedSessionData(
                val messages: List<com.openminis.app.data.db.MessageEntity>,
                val ordered: List<ChatMessage>,
                val llmHistory: List<LLMMessage>,
                val loadMs: Long,
                val transformMs: Long,
            )
            com.openminis.app.diagnostics.PerfLongCtx.step(sessionId, "db.query.begin")
            // [T-port-user-ask-recovery] Before the transcript is read: a
            // question that was waiting when the app was killed comes back
            // answerable (its assistant row written so the card shows), and one
            // answered or expired meanwhile gets its result written now.
            ensureUserAskRecovery()
            val resumeAfterUserAskRecovery = withContext(Dispatchers.IO) {
                com.openminis.app.agent.userask.UserAskRecoveryCoordinator.restoreForSession(sessionId)
            }
            val loaded = withContext(Dispatchers.IO) {
                val tIoBeforeLoad = System.currentTimeMillis()
                val rows = chatRepository.loadMessages(sessionId)
                val tIoAfterLoad = System.currentTimeMillis()
                com.openminis.app.diagnostics.PerfLongCtx.step(
                    sessionId,
                    "db.query.end",
                    "count=${rows.size}",
                )
                val chatUi = rows.toChatMessages()
                val tIoAfterTransform = System.currentTimeMillis()
                com.openminis.app.diagnostics.PerfLongCtx.step(
                    sessionId,
                    "toChatMessages.end",
                    "count=${chatUi.size}",
                )
                // Pre-build the LLM history list off-Main too — toLLMMessage
                // re-parses partsJson for every row, which is the second
                // contributor to the GC storm. Build into a local list and
                // bulk-append to `agentHistory` on Main below; loadSession
                // runs once at init before any other writer touches
                // agentHistory, so a bulk addAll is race-free.
                val llm = ArrayList<LLMMessage>(rows.size)
                var totalPartsChars = 0L
                for (entity in rows) {
                    totalPartsChars += entity.partsJson.length
                    // [T-android-error-persist-current-turn] An error carrier is
                    // UI-only; an empty assistant message must not reach the model.
                    if (ChatRepository.isEmptyAssistantCarrier(entity.role, entity.partsJson)) continue
                    llm.add(entity.toLLMMessage())
                }
                com.openminis.app.diagnostics.PerfLongCtx.step(
                    sessionId,
                    "toLLMMessage.end",
                    "count=${llm.size} totalPartsChars=$totalPartsChars",
                )
                LoadedSessionData(
                    messages = rows,
                    ordered = chatUi,
                    llmHistory = llm,
                    loadMs = tIoAfterLoad - tIoBeforeLoad,
                    transformMs = tIoAfterTransform - tIoAfterLoad,
                )
            }
            val messages = loaded.messages
            val ordered = loaded.ordered
            val tHangDiagAfterLoad = tHangDiagBeforeLoad + loaded.loadMs
            val tHangDiagAfterTransform = tHangDiagAfterLoad + loaded.transformMs
            println(
                "[T-HANG-DIAG] loadMessages session=$sessionId count=${messages.size} " +
                    "tookMs=${loaded.loadMs}",
            )
            println(
                "[T-HANG-DIAG] toChatMessages session=$sessionId tookMs=${loaded.transformMs}",
            )
            // Per-message size sketch + oversize-row scan. Pure diagnostics —
            // does a full second pass over partsJson with several substring
            // searches per row, so on a 405-row session with 1MB total it
            // adds material main-thread time. Fire-and-forget on the IO
            // dispatcher so it can't contribute to the GC-storm hang the
            // rest of this task is trying to fix.
            viewModelScope.launch(Dispatchers.IO) {
                var totalChars = 0L
                var maxChars = 0
                var withTools = 0
                var withAttachments = 0
                for (m in messages) {
                    val len = m.partsJson.length
                    totalChars += len
                    if (len > maxChars) maxChars = len
                    // ContentPart serialises its discriminator in camelCase
                    // ("toolUse" / "toolResult" — see ContentPart.PartType), so
                    // the snake_case probe this used to run matched NOTHING and
                    // reported toolMessages=0 on every session, including ones
                    // whose history is almost entirely tool traffic. That is
                    // the opposite of the signal this diagnostic exists to give
                    // — it is here to finger oversized tool_result inlines as
                    // the GC-storm culprit, and it was reporting them absent.
                    if (m.partsJson.contains("\"toolUse\"") || m.partsJson.contains("\"toolResult\"")) {
                        withTools++
                    }
                    // Same casing trap: attachments serialise as "mediaRef",
                    // never as "image"/"attachment".
                    if (m.partsJson.contains("\"mediaRef\"")) {
                        withAttachments++
                    }
                }
                println(
                    "[T-HANG-DIAG] messages-shape session=$sessionId total=${messages.size} " +
                        "totalChars=$totalChars maxChars=$maxChars toolMessages=$withTools " +
                        "attachmentMessages=$withAttachments",
                )

                // [T-HANG-DIAG] for any message ≥ 50_000 chars, log size /
                // role / createdAt / structural type markers only — NEVER
                // the partsJson content (or any prefix/suffix of it). Earlier
                // versions echoed head500/tail500 to localise the culprit;
                // now that the cause is known (oversized tool_result inlines)
                // and FileReadTool / AIChatViewModel.executeFileRead enforce
                // an 80 KB hard cap upstream, only metadata is needed for
                // future audits.
                val OVERSIZE_THRESHOLD = 50_000
                val oversized = messages.filter { it.partsJson.length >= OVERSIZE_THRESHOLD }
                if (oversized.isNotEmpty()) {
                    println(
                        "[T-HANG-DIAG] oversized-messages session=$sessionId " +
                            "count=${oversized.size} threshold=${OVERSIZE_THRESHOLD}",
                    )
                    for (m in oversized) {
                        val raw = m.partsJson
                        val len = raw.length
                        val hasToolUse = raw.contains("\"toolUse\"")
                        val hasToolResult = raw.contains("\"toolResult\"")
                        val hasImage = raw.contains("\"image\"") || raw.contains("\"image_url\"")
                        val hasBase64 = raw.contains("data:image") || raw.contains(";base64,")
                        println(
                            "[T-HANG-DIAG] oversized id=${m.id} role=${m.role} " +
                                "createdAt=${m.createdAt} len=$len " +
                                "hasToolUse=$hasToolUse hasToolResult=$hasToolResult " +
                                "hasImage=$hasImage hasBase64=$hasBase64 " +
                                "streamInterrupts=${m.streamInterruptCount}",
                        )
                    }
                }
            }

            // Rebuild agentHistory from persisted messages.
            // Pre-built off-Main inside the withContext(Dispatchers.IO) block
            // above to avoid re-parsing partsJson on the UI thread.
            //
            // [T-android-revert-history-duplication] REPLACE, don't append.
            // This used to be a bare addAll, justified by "loadSession runs
            // once at init before any sender writes into agentHistory". That
            // stopped being true when revertCompact() started calling
            // reloadSessionFromDb() -> loadSession() on a session that is
            // already open and whose agentHistory is fully populated: the
            // addAll then stacked a SECOND copy of every persisted message
            // onto the first. Measured on device — same session, same 20 DB
            // rows: after a revert the next request carried 31 rows with the
            // first 12 duplicated, while a cold restart of the same session
            // sent 21. The DB was never wrong; only the in-memory list was.
            //
            // The model saw the user say everything twice, and the duplicate
            // prefix also guarantees a prompt-cache miss for the whole
            // request. Clearing first makes the rebuild idempotent, so any
            // future re-entry into loadSession() is safe by construction
            // rather than by a comment nobody can enforce.
            agentHistory.clear()
            agentHistory.addAll(loaded.llmHistory)
            // Restore the most-recent compact summary, if any, so the first
            // outgoing turn after reopening a compacted session still sees
            // the folded-away context via [effectiveAgentHistory].
            //
            // [T-ctx-reopen-compacted-glow] This must happen BEFORE
            // publishMeasuredContextUsage() below. It used to come after it,
            // so reopening a compacted session measured the whole uncompacted
            // history: on device a 49% context (31047/64000) showed the amber
            // 76% glow until the next response's usage replaced it (Alice Q3).
            // iOS restores cachedLatestMarker first for the same reason.
            val marker = runCatching { chatRepository.dao.latestCompactMarker(sessionId) }
                .onFailure { Log.w(TAG, "latestCompactMarker failed: ${it.message}") }
                .getOrNull()
            _compactSummary.value = marker?.summary
            _cachedLatestMarker = marker
            // [T-ctx-measure-outbound] Re-seed the size meter from this session's
            // usage rows — the calibration RATIO only, never a raw size, so a
            // compaction or revert done since the last response cannot leave the
            // next decision judging a context that no longer exists. revertCompact
            // reloads through here, which is what lets the restored history be
            // measured at its full size.
            runCatching {
                seedContextCalibration(chatRepository.sessionTokenUsages(realSessionId.ifEmpty { sessionId }))
            }
            // [T-android-context-usage-hint] Adopt this session's pressure
            // WITHOUT announcing it. Opening an already-long conversation must
            // not fire a line for a threshold crossed hours ago in a different
            // one; only a crossing that happens while the user is here counts.
            // The glow still paints from `contextUsage`, so a heavy session
            // looks heavy on open — it just does not interrupt.
            withContext(Dispatchers.Main) {
                _contextUsageHint.value = null
                // [T-ctx-measure-outbound] The glow's source was never reset on
                // load, so it could show the previous state's number (or, after
                // a revert, the compacted context's). Show the measurement.
                runCatching { publishMeasuredContextUsage() }
                pendingRevertLogMarker?.let { marker ->
                    pendingRevertLogMarker = null
                    AppLogger.info(TAG, "[CtxMeter] reverted marker=$marker measured=${runCatching { measureOutboundContextTokens() }.getOrDefault(-1)}")
                }
                // The glow re-derives itself from _lastTurnContextTokens; only
                // the crossing tracker needs seeding, so an already-heavy
                // session shows its glow on open without announcing a line.
                val restored = ContextUsage.from(
                    usedTokens = _lastTurnContextTokens.value,
                    // `effectiveContextWindowTokens()` null dönebilir (model henüz
                // çözülmedi). 0 = "bilinmiyor" → yüzde uydurulmaz, çip çizilmez.
                windowTokens = effectiveContextWindowTokens() ?: 0,
                )
                contextTierTracker.reset(restored?.tier ?: ContextUsage.Tier.NORMAL)
            }
            val tHangDiagAfterAgentHistory = System.currentTimeMillis()
            println(
                "[T-HANG-DIAG] agentHistory rebuilt session=$sessionId tookMs=${tHangDiagAfterAgentHistory - tHangDiagAfterTransform}",
            )

            // Gray out every UI message that falls before the restored
            // marker's boundary — mirrors iOS Phase 2.5 restore
            // (AIChatViewModel.swift:3360+). The marker itself is restored
            // above, before the context is measured.

            com.openminis.app.diagnostics.PerfLongCtx.step(
                sessionId,
                "stateflow.emit.begin",
                "count=${ordered.size}",
            )
            // [T-android-larky-longsession-followup] Reset the tail
            // window to its initial cap on every session (re)load. Without
            // this a freshly opened session would inherit the previous
            // session's enlarged cap (set via loadOlderMessages), defeating
            // the windowing intent on the first paint of every new session.
            _visibleMessageCap.value = INITIAL_VISIBLE_MESSAGE_CAP
            _messages.value = if (marker == null) {
                ordered
            } else {
                // Phase 2.5: build the historyDbIds set used by the
                // createdAt self-heal to filter to anchors that are
                // actually represented in agentHistory. Mirrors iOS
                // AIChatViewModel+Persistence.swift:406-408.
                val historyDbIds: Set<String> = buildSet {
                    for (m in loaded.llmHistory) {
                        m.dbMessageId?.takeIf { it.isNotEmpty() }?.let { add(it) }
                    }
                }
                applyCompactMarkerGraying(ordered, marker, loaded.messages, historyDbIds)
            }
            // [T-ctx-reopen-compacted-glow] A v1 marker whose boundary row is
            // gone is healed inside applyCompactMarkerGraying, and only the
            // healed marker resolves an anchor; the measurement above saw the
            // unhealed one and therefore the full history. Measure again.
            if (marker != null && _cachedLatestMarker !== marker) {
                withContext(Dispatchers.Main) {
                    runCatching { publishMeasuredContextUsage() }
                    val healed = ContextUsage.from(
                        usedTokens = _lastTurnContextTokens.value,
                        // `effectiveContextWindowTokens()` null dönebilir (model henüz
                // çözülmedi). 0 = "bilinmiyor" → yüzde uydurulmaz, çip çizilmez.
                windowTokens = effectiveContextWindowTokens() ?: 0,
                    )
                    contextTierTracker.reset(healed?.tier ?: ContextUsage.Tier.NORMAL)
                }
            }
            // [T-android-stop-late-write] The DB rebuild itself never yields an
            // in-flight status, but a reload into a reused view model keeps its
            // overlay; heal both before the first frame of the reopened chat.
            healStaleInFlightTools("load")

            // Cold-start interrupt detection: an agent loop that was killed by
            // the OS (or app force-quit) leaves agentHistory in one of four
            // tell-tale shapes. Detecting any of them lets the user tap
            // Resume to pick up where the model left off — the in-memory
            // [_canResume] flag set by [handleUserCancelledCleanup] is lost
            // across cold starts so we have to re-derive it from the DB.
            // Mirrors iOS AIChatViewModel.loadSession lines 3546-3581.
            //   Case A: last entry is user with all-toolResult parts —
            //           tools completed but the next model call never fired.
            //   Case B: last entry is assistant with any tool_use parts —
            //           the model requested tools that never executed.
            //   Case C: last entry is user with the synthetic "Continue"
            //           reminder text — text-cancel handler committed it
            //           but [resume] never re-entered the agent loop.
            //   Case D: last entry is a PLAIN-TEXT user turn that never got a
            //           reply at all — see below (GH#262/#263).
            val lastEntry = agentHistory.lastOrNull()
            // [T-android-orphan-user-tail GH#262/#263] `isActive` covers the
            // case this VM cannot see: another VM (or the foreground service)
            // is driving this very session, so `_isStreaming` is false HERE
            // while a request is genuinely in flight THERE. Without it, Case D
            // would light Resume on a turn that is merely still waiting.
            val trackerActive = SessionActivityTracker.isActive(activeSessionId)
            // [T-port-user-ask-recovery] A tail that is a question still
            // waiting for the user is not interrupted: its card is the
            // affordance, and a Resume banner would re-ask it.
            val awaitsUserAnswer = com.openminis.app.agent.InterruptedTailDetector.awaitsUserAnswer(
                lastEntry, com.openminis.app.agent.userask.UserAskRecoveryCoordinator.pendingToolCallIds(activeSessionId),
            )
            if (lastEntry != null && !_isStreaming.value && !trackerActive && !awaitsUserAnswer) {
                val isInterrupted = when (lastEntry.role) {
                    LLMMessage.Role.USER -> {
                        val parts = lastEntry.contentParts
                        val allToolResults = parts.isNotEmpty() &&
                            parts.all { it is AgentContentPart.ToolResult }
                        val isContinueReminder = parts.size == 1 &&
                            (parts.first() as? AgentContentPart.Text)?.text
                                ?.contains("The user stopped the previous response") == true
                        // Case D — a user turn with NO reply after it at all.
                        //
                        // How it is produced: send() persists the user row
                        // (~5605) BEFORE the reply lands. If the process dies
                        // in between — Android reclaiming a backgrounded app is
                        // the reported case — the assistant side never reaches
                        // the store, and it cannot be reconstructed later
                        // because persistAssistantTurn() drops any row with no
                        // parts (~9112, the guard that stops us POSTing a
                        // content-less assistant message back to the API).
                        // An in-app first-turn network failure lands here too:
                        // setInlineError() attaches the error to the last
                        // ASSISTANT row and is a no-op when none exists (~5789),
                        // so that tail is equally reply-less and equally stuck.
                        //
                        // Before this case, such a tail reported canResume=false
                        // — no PAUSED badge, no Resume banner, and retryLast()
                        // bailing at its own `lastAssistantIdx < 0` guard
                        // (~5906). The session had NO recovery affordance and
                        // the user could only start a new chat.
                        //
                        // Deliberately LAST: A and C describe a turn that was
                        // mid-flight; D describes one that never started. Order
                        // keeps their more specific semantics (and logging)
                        // intact for tails that match both.
                        //
                        // False-positive safety — this must never fire on a turn
                        // that is simply still waiting. Three gates hold:
                        //   1. `!_isStreaming` (above) — send() sets it true at
                        //      ~5564, BEFORE persisting the user row at ~5605,
                        //      and clears it only in the stream epilogue, so the
                        //      whole in-flight window is excluded in-process.
                        //   2. `!trackerActive` (above) — the cross-VM case.
                        //   3. This block runs only from loadSession(), never
                        //      mid-stream.
                        // A cold start after a kill satisfies all three exactly
                        // because the process that was streaming no longer
                        // exists.
                        val isUnansweredUserTurn = !allToolResults && !isContinueReminder
                        allToolResults || isContinueReminder || isUnansweredUserTurn
                    }
                    LLMMessage.Role.ASSISTANT -> {
                        lastEntry.contentParts.any { it is AgentContentPart.ToolUse }
                    }
                    else -> false
                }
                if (isInterrupted) {
                    // [T-android-group-pause-badge-restamp] This is a
                    // RE-DETECTION of an interruption that already happened
                    // (possibly days ago) — the persisted tail still looks
                    // unfinished. It is NOT a new entry into the paused state,
                    // so the badge must keep its original entry timestamp;
                    // otherwise merely opening or cold-start scanning an old
                    // chat resets the group card's 24h freshness window and a
                    // long-stale pause flags its group forever. Raised BEFORE
                    // the assignment (the collector runs asynchronously — see
                    // the field's doc) and consumed by the collector, not here.
                    markRedetectingInterruptedTail()
                    _canResume.value = true
                    // Name the shape, not just the role: Case D (reply-less
                    // user tail) is the one that used to be invisible, so a
                    // field log has to be able to tell it from A/C.
                    val shape = when {
                        lastEntry.role == LLMMessage.Role.ASSISTANT -> "B/assistant-toolUse"
                        lastEntry.contentParts.isNotEmpty() &&
                            lastEntry.contentParts.all { it is AgentContentPart.ToolResult } -> "A/toolResult-tail"
                        lastEntry.contentParts.size == 1 &&
                            (lastEntry.contentParts.first() as? AgentContentPart.Text)?.text
                                ?.contains("The user stopped the previous response") == true -> "C/continue-reminder"
                        else -> "D/unanswered-user-turn"
                    }
                    Log.i(TAG, "loadSession: detected interrupted agent loop, canResume=true (lastRole=${lastEntry.role} shape=$shape)")
                }
            }
            // [T-port-user-ask-recovery] A recovered answer (or timeout) was
            // written above: the run continues from it.
            if (resumeAfterUserAskRecovery && _canResume.value && !_isStreaming.value) {
                AppLogger.info(TAG, "[UserAsk] RECOVER resuming run after load sid=${activeSessionId.take(8)}")
                resume()
            }
            } finally {
                // T201: open the gate even on early `return@launch` (draft path,
                // missing-session path) and on exception, so the init-time
                // config.collect can never deadlock waiting for us.
                sessionLoaded.value = true
                // [T-HANG-DIAG] total time spent in loadSession from ENTER to
                // either successful completion or early return. tHangDiagStart
                // was captured just inside `try` so this covers the whole
                // body the user perceives as "loading".
                println(
                    "[T-HANG-DIAG] loadSession EXIT session=$sessionId " +
                        "totalMs=${System.currentTimeMillis() - tHangDiagStart}",
                )
                com.openminis.app.diagnostics.PerfLongCtx.step(
                    sessionId,
                    "loadSession.exit",
                    "totalMs=${System.currentTimeMillis() - tHangDiagStart}",
                )
            }
        }
    }

    /**
     * Mark every non-system UI message that falls before [marker]'s boundary
     * as [ChatMessage.isCompactedHistory]. Mirrors iOS Phase 2.5 boundary
     * resolution (AIChatViewModel.swift:3380-3411) but with one improvement
     * over iOS for the compactAll case:
     *
     *   1) `firstKeptMessageId` — first kept message (divider goes BEFORE it)
     *   2) `boundaryMessageId`  — legacy alias of firstKeptMessageId
     *   3) Both null → compactAll. iOS naively places the divider at the end
     *      and grays every loaded UI message, which incorrectly gray-scales
     *      messages persisted AFTER the marker (e.g. follow-up turns sent
     *      between compact and reload). We instead use
     *      `lastCompactedMessageId` to find the last message included in the
     *      compacted range — anything after it stays active. The divider is
     *      placed immediately after that boundary.
     */
    /**
     * Phase 2.5 marker restore (Android port of iOS
     * AIChatViewModel+Persistence.swift:236+).
     *
     * Resolution order (mirrors iOS exactly):
     *   1. v2 marker (`version >= 2`) — use `lastCompactedMessageId`
     *      via sourceDbIds range → divider AFTER that UI row
     *   2. v1 compactAll-shape (firstKept/boundary both null,
     *      lcmId set) — same as 1
     *   3. v1 compactBefore (firstKeptMessageId / boundaryMessageId
     *      set) — divider BEFORE that boundary row
     *   4. **createdAt self-heal** — find the last raw with
     *      `createdAt < marker.createdAt` whose id is still in
     *      agentHistory, use it as the new anchor, REWRITE the
     *      marker as v2 + write back to DB. Next load takes the
     *      v2 fast path (no heal needed).
     *   5. Final fallback — insert divider at idx=0, gray NOTHING.
     *      This deliberately differs from the pre-T-compact-v2
     *      behaviour of "divider at bottom, gray everything" which
     *      grayed newly-sent messages on every reload (the
     *      user-reported "divider at top, new messages keep
     *      turning gray" symptom).
     *
     * Suspending because the self-heal path writes back through
     * the DAO. Caller (loadSession) is already on a coroutine.
     */
    private suspend fun applyCompactMarkerGraying(
        messages: List<ChatMessage>,
        marker: com.openminis.app.data.db.CompactMarkerEntity,
        rawMessages: List<com.openminis.app.data.db.MessageEntity>,
        historyDbIds: Set<String>,
    ): List<ChatMessage> {
        // Some legacy rows have empty-string boundaries instead of NULL —
        // treat both as "no boundary" so the compactAll path below kicks in.
        val firstKeptId = (marker.firstKeptMessageId?.takeIf { it.isNotEmpty() })
            ?: (marker.boundaryMessageId?.takeIf { it.isNotEmpty() })
        val lcmId = marker.lastCompactedMessageId?.takeIf { it.isNotEmpty() }

        // ─── Resolve insertIdx ────────────────────────────────────────
        //
        // insertIdx semantics: messages[0 until insertIdx] become grayed
        // (isCompactedHistory=true); the divider sits at insertIdx;
        // messages[insertIdx..] stay active.
        //
        // Special value -1 → "unresolved": skip the rewrite below and
        // return the messages untouched with no divider (the marker is
        // effectively invisible until the user reverts or self-heals).
        // Used when even createdAt fallback fails — better to show no
        // divider than to incorrectly gray live messages.
        var insertIdx = -1
        var healedMarker: com.openminis.app.data.db.CompactMarkerEntity? = null

        // Helper: locate the UI message whose sourceDbIds (or id) contains
        // the given dbId. Matches iOS uiIndexForAnchorRaw, which scans by
        // sourceSortOrder range; Android's equivalent is sourceDbIds.
        fun uiIdxForDbId(dbId: String): Int =
            messages.indexOfLast { msg -> dbId in msg.sourceDbIds || msg.id == dbId }

        if (firstKeptId == null) {
            // v2 OR v1 compactAll-shape — anchored by lcmId.
            val lcmIdx = lcmId?.let { uiIdxForDbId(it) } ?: -1
            if (lcmIdx >= 0) {
                // Happy path: lcmId resolves directly. Divider AFTER anchor.
                insertIdx = lcmIdx + 1
            } else {
                // lcmId missing or orphaned. Try createdAt self-heal.
                val heal = anchorByCreatedAt(rawMessages, marker.createdAt, historyDbIds)
                val healUiIdx = heal?.let { uiIdxForDbId(it.id) } ?: -1
                if (heal != null && healUiIdx >= 0) {
                    insertIdx = healUiIdx + 1
                    healedMarker = rewriteMarkerForHeal(marker, heal, rawMessages.lastOrNull())
                    AppLogger.warning(
                        TAG,
                        "[Compact] Phase2.5 self-heal: orphaned lcmId=${lcmId?.take(8) ?: "nil"} " +
                            "→ newAnchor=${heal.id.take(8)} (createdAt=${heal.createdAt}) " +
                            "→ uiIdx=$healUiIdx insertIdx=$insertIdx",
                    )
                } else {
                    // Even createdAt heal failed. Place divider at top
                    // with NO graying — this is iOS's "insertIdx=0, no
                    // gray" branch (Persistence.swift:350-351). The
                    // pre-T-compact-v2 behaviour of "cutoff = lastIndex,
                    // gray everything" produced the user-reported bug:
                    // every new message also fell within [0..cutoff]
                    // and was repeatedly grayed on each reload.
                    insertIdx = 0
                    AppLogger.warning(
                        TAG,
                        "[Compact] Phase2.5 unresolved (heal failed): marker.id=${marker.id.take(8)} " +
                            "lcmId=${lcmId?.take(8) ?: "nil"} — divider at top, no graying",
                    )
                }
            }
        } else {
            // v1 compactBefore — anchored by firstKeptId. Divider BEFORE
            // the boundary; boundary is the first active message.
            val bIdx = messages.indexOfFirst { msg ->
                firstKeptId in msg.sourceDbIds || msg.id == firstKeptId
            }
            if (bIdx >= 0) {
                insertIdx = bIdx
            } else {
                // Boundary deleted / orphaned. Try createdAt self-heal —
                // same path as compactAll, then divider AFTER the healed
                // anchor (treating this as an upgrade to v2 compactAll
                // semantics).
                val heal = anchorByCreatedAt(rawMessages, marker.createdAt, historyDbIds)
                val healUiIdx = heal?.let { uiIdxForDbId(it.id) } ?: -1
                if (heal != null && healUiIdx >= 0) {
                    insertIdx = healUiIdx + 1
                    healedMarker = rewriteMarkerForHeal(marker, heal, rawMessages.lastOrNull())
                    AppLogger.warning(
                        TAG,
                        "[Compact] Phase2.5 v1→v2 heal: firstKeptId=${firstKeptId.take(8)} orphaned " +
                            "→ newAnchor=${heal.id.take(8)} → uiIdx=$healUiIdx",
                    )
                } else {
                    insertIdx = 0
                    AppLogger.warning(
                        TAG,
                        "[Compact] Phase2.5 v1 unresolved (heal failed): firstKeptId=${firstKeptId.take(8)} — " +
                            "divider at top, no graying",
                    )
                }
            }
        }

        // ─── Persist healed marker (if any) ───────────────────────────
        //
        // Run BEFORE building the UI list so a future loadSession() picks
        // up the v2 fast path. Failure here is non-fatal — UI still
        // renders against the in-memory healed pointer.
        if (healedMarker != null) {
            runCatching { chatRepository.dao.updateCompactMarker(healedMarker) }
                .onFailure { Log.w(TAG, "updateCompactMarker (self-heal) failed: ${it.message}") }
            // Refresh in-memory cache so effectiveAgentHistory and the
            // next compact pass see the upgraded marker. The caller
            // (loadSession) sets _cachedLatestMarker = marker BEFORE
            // calling us, so overwrite with the healed one now.
            _cachedLatestMarker = healedMarker
            _compactSummary.value = healedMarker.summary
        }

        // ─── Apply graying ────────────────────────────────────────────
        val grayed: List<ChatMessage> = if (insertIdx <= 0) {
            // No graying — either explicit no-gray branch or boundary at
            // index 0 (nothing to gray).
            messages
        } else {
            messages.mapIndexed { idx, msg ->
                if (idx >= insertIdx) msg
                else if (msg.role == "system") msg
                else if (msg.isCompactedHistory) msg
                else msg.copy(isCompactedHistory = true)
            }
        }

        // ─── Insert divider row ───────────────────────────────────────
        // T126-marker: match iOS `"\(insertIdx) messages compacted"`
        // (AIChatViewModel.swift:3432). Count = number of UI bubbles
        // above the divider, not marker.compactedCount (which counts raw
        // agentHistory entries — tool_use/tool_result pairs that never
        // appear as their own UI bubble).
        val compactedUICount = (0 until insertIdx.coerceIn(0, grayed.size))
            .count { grayed[it].role != "system" }
        val dividerLabel = "$compactedUICount messages compacted"
        val markerForDivider = healedMarker ?: marker
        val dividerBlock = AssistantBlock(
            id = "compact-divider-${markerForDivider.id}",
            kind = "info",
            content = dividerLabel,
            toolName = "compact",
            toolArgs = markerForDivider.summary,
        )
        val dividerMsg = ChatMessage(
            id = "compact-divider-msg-${markerForDivider.id}",
            role = "system",
            content = "",
            toolBlocks = listOf(dividerBlock),
        )
        val withDivider = grayed.toMutableList()
        withDivider.add(insertIdx.coerceIn(0, withDivider.size), dividerMsg)
        return withDivider
    }

    /**
     * createdAt self-heal: return the LAST raw message whose
     * `createdAt < markerCreatedAt` AND whose id is still represented in
     * agentHistory (filtered via [historyDbIds]). When [historyDbIds] is
     * empty (no dbIds collected — unusual), the filter degrades to "just
     * the createdAt predicate" so we still recover SOMETHING.
     *
     * Mirrors iOS AIChatViewModel+Compaction.swift:125.
     */
    private fun anchorByCreatedAt(
        rawMessages: List<com.openminis.app.data.db.MessageEntity>,
        markerCreatedAt: Long,
        historyDbIds: Set<String>,
    ): com.openminis.app.data.db.MessageEntity? {
        return rawMessages.lastOrNull { raw ->
            raw.createdAt < markerCreatedAt &&
                (historyDbIds.isEmpty() || raw.id in historyDbIds)
        }
    }

    /**
     * Build a healed v2 marker that preserves identity (id, sessionId,
     * summary, createdAt, compactedCount) but swaps `lastCompactedMessageId`
     * to the recomputed anchor, zeroes legacy fields, and bumps `version`
     * to 2. Future loads resolve through the corrected lcmId directly
     * without re-running the createdAt fallback.
     *
     * Mirrors iOS AIChatViewModel+Compaction.swift:150.
     */
    private fun rewriteMarkerForHeal(
        original: com.openminis.app.data.db.CompactMarkerEntity,
        newAnchor: com.openminis.app.data.db.MessageEntity,
        lastRaw: com.openminis.app.data.db.MessageEntity?,
    ): com.openminis.app.data.db.CompactMarkerEntity {
        // Legacy sort-order fallback writes a past-end sentinel so any
        // hypothetical v1 reader sees "everything compacted, nothing
        // kept" (graceful degradation, no overlap with live tail).
        // Android's MessageEntity doesn't carry a sortOrder column —
        // use Int.MAX_VALUE like the original compactAll write path.
        return original.copy(
            firstKeptSortOrder = Int.MAX_VALUE,
            boundaryMessageId = null,
            firstKeptMessageId = null,
            lastCompactedMessageId = newAnchor.id,
            uiBoundarySortOrder = null,
            version = 2,
        )
    }

    /** Restore provider state from a JSON binding string. Returns true if successfully resolved. */
    private fun restoreFromBinding(bindingJson: String?): Boolean {
        bindingJson ?: return false
        return try {
            val obj = org.json.JSONObject(bindingJson)
            when (obj.optString("type")) {
                "group" -> {
                    val groupId = obj.optString("groupId").takeIf { it.isNotEmpty() } ?: return false
                    val lastEntryId = obj.optString("lastEntryId").takeIf { it.isNotEmpty() }
                    val resolved = resolveProviderFromGroup(groupId, lastEntryId)
                    if (resolved) _selectedGroupId.value = groupId
                    resolved
                }
                "entry" -> {
                    val entryId = obj.optString("entryId").takeIf { it.isNotEmpty() } ?: return false
                    val entry = providerRepository.config.value.modelEntries.find { it.id == entryId } ?: return false
                    val instance = providerRepository.instance(entry.providerInstanceId) ?: return false
                    // [T-android-group-resolve-skip-uncredentialed] An explicit
                    // entry pin on an OAuth provider must restore too.
                    if (!providerRepository.hasAnyCredential(instance)) return false
                    val apiKey = providerRepository.usableApiKey(instance) ?: ""
                    currentModel = entry.model
                    _modelName.value = entry.model.displayName
                    _providerName.value = instance.label.ifEmpty { entry.model.provider }
                    _selectedGroupId.value = null
                    _selectedGroupName.value = ""
                    _activeEntryId.value = entry.id
                    currentProvider = ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
                    true
                }
                else -> false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveProviderFromGroup(groupId: String, preferredEntryId: String? = null): Boolean {
        val group = providerRepository.group(groupId) ?: return false
        // [T-android-group-resolve-skip-uncredentialed] FILTER FIRST, THEN
        // PICK — mirroring iOS `ModelGroupRouter.resolve`.
        //
        // This used to take `enabledMemberEntries.first()` and only THEN check
        // the credential, bailing out of the whole group with `?: return false`
        // when that one member had none. So a group whose first member sat on a
        // provider without a credential resolved to nothing at all, even when
        // later members were perfectly usable — and the caller fell through to
        // the new-chat default chain, which picks by "most recently added
        // provider" and therefore landed on a model that was not in the group
        // the user had selected (field report: a group of Claude+GPT entries
        // resolving to an unrelated self-hosted model on every new chat).
        //
        // The same repo already got this right one layer down:
        // buildFallbackProviders skips an uncredentialed member with
        // `?: continue`. Selection and fallback now agree.
        //
        // Note availableMemberEntries also drops HIDDEN entries, matching iOS.
        // enabledMemberEntries (still used by the settings UI) deliberately
        // does not — "switched on" is the right question there, "usable right
        // now" is the right question here.
        val available = providerRepository.availableMemberEntries(group)
        if (available.isEmpty()) return false

        // preferredEntryId comes from a prior session binding ("user picked
        // this entry inside the group last time"). Honor it only if it is
        // still available; otherwise fall through to the strategy so the
        // session can still proceed on a now-degraded group.
        val targetEntry = available.firstOrNull { it.id == preferredEntryId }
            ?: when (group.strategy) {
                // [T-android-group-resolve-skip-uncredentialed] Honor the
                // group's routing strategy, which initial selection previously
                // ignored entirely — loadBalance silently behaved as fallback.
                // Hashing the session id keeps the choice STABLE for a given
                // session (re-entering it must not reshuffle the model) while
                // spreading distinct sessions across members, matching iOS.
                RoutingStrategy.loadBalance ->
                    available[
                        Math.floorMod(
                            realSessionId.ifEmpty { sessionId }.hashCode(),
                            available.size,
                        ),
                    ]
                // [T-android-compact-fallback] Prefer a member that has not
                // just failed. Falls back to `first()` when every candidate is
                // marked, so a fully-degraded group still resolves rather than
                // refusing to pick at all.
                RoutingStrategy.fallback ->
                    available.firstOrNull { it.id !in recentlyFailedEntryIds() }
                        ?: available.first()
            }

        val instance = providerRepository.instance(targetEntry.providerInstanceId) ?: return false
        // Non-null by construction: availableMemberEntries already required a
        // credential. An OAuth instance has no API key to pass — the factory
        // reads its token from storage — so "" is the correct argument there.
        val apiKey = providerRepository.usableApiKey(instance) ?: ""

        currentModel = targetEntry.model
        _modelName.value = targetEntry.model.displayName
        _providerName.value = instance.label.ifEmpty { targetEntry.model.provider }
        _selectedGroupName.value = group.name
        _activeEntryId.value = targetEntry.id
        currentProvider = ProviderFactory.create(instance, apiKey, targetEntry.model, context, sessionId = activeSessionId, overrides = targetEntry.overrides)
        return true
    }


    /**
     * [T-android-switch-model-ghost-retry] Cancel only the work still bound to
     * the model the user just switched AWAY from.
     *
     * Reported on iOS with a gateway log (05d654128) and present here in the
     * same shape: a turn fails 5xx, the user picks another model from the
     * header, the new model answers correctly — and the gateway still records
     * further retries against the OLD model, whose error banner sits over the
     * now-working conversation. The user's own workaround is the diagnostic
     * clue: pressing Stop BEFORE switching prevents it, so cancellation tears
     * this down and switching model did not.
     *
     * Why it happens here: [selectGroup] / [selectGroupEntry] were pure data
     * writes — they set `_selectedGroupId`, resolved a provider and persisted
     * the binding, and told in-flight work nothing. The auto-retry ladder
     * (~:10366) is parked in a 1s/2s/4s countdown holding `currentProvider`,
     * which is still the abandoned model; when it wakes it issues the next
     * attempt against it. That ladder — NOT a healthy streaming turn — is the
     * work this seam exists to stop.
     *
     * This is deliberately NOT [cancelStream]. Stop means "stop this
     * conversation": it drops queued delegations, cancels live sub agents,
     * clears the activity tracker and kills the running shell command.
     * Switching model means "use a different model from here on" — none of
     * those are addressed to the old model and all of them must survive.
     *
     * [T-android-switch-model-let-stream-finish] And it only fires when the
     * turn is actually BOUND to the abandoned model, i.e. parked in the
     * auto-retry ladder. A turn that is streaming NORMALLY is left alone: the
     * user's intent is "use the other model from here on", not "throw away the
     * answer being written right now". See [isBoundToAbandonedModel].
     *
     * No-op when nothing is in flight, so an ordinary model pick on an idle
     * conversation costs nothing.
     */
    /**
     * [T-android-thinking-row-follows-run] Clears the "is thinking" flags left
     * on any bubble once nothing is running. See [ThinkingRowSettle].
     */
    private fun settleThinkingRows(site: String) {
        if (_isStreaming.value) return
        flushAllStreamingDeltas()
        val settled = ThinkingRowSettle.settled(_messages.value) ?: return
        _messages.value = settled
        AppLogger.info(TAG_STREAM, "[ThinkingRow] settled a bubble still marked as running after the run ended (site=$site)")
    }

    private fun cancelWorkBoundToPreviousModel(reason: String) {
        if (!_isStreaming.value && streamJob?.isActive != true) return
        val leaving = currentProvider?.model?.displayName ?: "(unresolved)"
        if (!isBoundToAbandonedModel()) {
            // [T-android-switch-model-let-stream-finish] The live turn is
            // producing output right now, so it is not interrupted.
            // [T-android-switch-model-next-request] But it no longer runs the
            // rest of the turn on the old model either: the caller rebinds the
            // class-level provider right after this, and runAgentLoop swaps to
            // it before its NEXT request (iOS 86a045284). A tool-driven task
            // picks up the new model after the current request or tool call,
            // not after its last one.
            pendingModelSwitch = true
            AppLogger.info(
                TAG_STREAM,
                "[SwitchModel] '$leaving' is streaming normally ($reason) — " +
                    "letting this request finish; the NEXT request uses the new model",
            )
            return
        }
        // The loop is ending: no next request to apply a switch to, and the
        // next turn resolves the new binding anyway.
        pendingModelSwitch = false
        AppLogger.info(
            TAG_STREAM,
            "[SwitchModel] cancelling retry work bound to '$leaving' ($reason) " +
                "attempt=${_autoRetryAttempt.value}",
        )
        // Treat it as a user-initiated stop of THIS turn: the error handler
        // then marks the message interrupted/resumable instead of reporting
        // the old model's failure.
        lastTurnWasCancelled = true
        streamJob?.cancel()
        _isStreaming.value = false
        // The countdown text ("… — retrying (2/3)…") names the old model and
        // is the ghost the user actually sees. It is owned by the ladder we
        // just cancelled, so nothing else will clear it.
        _autoRetryAttempt.value = 0
        _autoRetryCountdown.value = 0
        clearInlineError()
        // [T-bgnotif-outcome] Treated as a stop of this turn (see above).
        SessionActivityTracker.markStreamInterrupted(activeSessionId)
        SessionActivityTracker.setInactive(activeSessionId)
        if (isDraft && realSessionId.isNotEmpty() && activeSessionId != sessionId) {
            SessionActivityTracker.setInactive(sessionId)
        }
        // [T-android-thinking-row-follows-run] The placeholder bubble of the
        // cancelled attempt still says "thinking"; nothing below clears it.
        settleThinkingRows("switch-model")
        // [T-android-switch-model-let-stream-finish] Deliberately NOT
        // `handleUserCancelledCleanup()`. That is Stop's per-turn closer: its
        // tool branch flips in-flight tool blocks to CANCELLED, persists
        // cancelled tool_results and raises `_canResume` — i.e. it PAUSES the
        // conversation. Calling it here (T-android-switch-model-seam-cleanup)
        // turned an ordinary model switch into "task stopped, tap Resume",
        // reported on a Pixel 6: GPT-5.6 Terra was streaming a tool call, the
        // user switched model, and the run halted into the resumable state.
        // iOS's seam (05d654128) never did this — it cancels the task, clears
        // the retry UI, and stops. The cleanup is unnecessary in this path
        // anyway: we now only reach it from the retry ladder, where there is
        // no half-streamed tool block to reconcile.
        //
        // Prompts the user queued behind the cancelled retry must still drain
        // under the NEW model rather than sit as dashed bubbles.
        // resumeQueueAfterCancel re-resolves the provider after a 200ms delay,
        // by which time the caller has rebound it.
        if (_promptQueue.value.isNotEmpty()) {
            AppLogger.info(TAG_STREAM, "[SwitchModel] ${_promptQueue.value.size} queued prompt(s) remain, restarting drain")
            resumeQueueAfterCancel()
        }
    }

    /**
     * [T-android-switch-model-let-stream-finish] Whether the in-flight turn is
     * work aimed at the model being switched AWAY from, rather than a healthy
     * turn that merely happens to be running.
     *
     * The distinction is the whole point of the seam. `currentProvider` is
     * captured once per attempt, so the work that outlives a model switch is
     * the auto-retry ladder: it sleeps through a 1s/2s/4s countdown still
     * holding the abandoned provider and, on waking, issues the next attempt
     * against it. That is the ghost retry the fix exists for, and cancelling
     * costs nothing because the attempt it would make is unwanted by
     * definition.
     *
     * A turn that is streaming normally is the opposite: it is producing the
     * answer the user is reading. Cancelling it throws away real output (on the
     * reported Pixel 6 run, 33.8k tokens and a tool call that never finished
     * assembling) to no benefit — the model binding is already updated, so the
     * NEXT turn runs on the new model either way.
     */
    /**
     * [T-android-switch-model-next-request] The user picked another model
     * while a healthy turn was running. Set by [cancelWorkBoundToPreviousModel]
     * (every picker goes through it, before it rebinds), read and cleared by
     * runAgentLoop at the top of its next iteration. An explicit flag rather
     * than "the class-level provider changed", like iOS: a group fallback also
     * moves the provider, and must not be read as a user switch. Main-thread
     * only.
     */
    internal var pendingModelSwitch = false

    /**
     * [T-android-switch-model-next-request] [prompt] for [provider]: with the
     * Claude Code prefix Anthropic OAuth requires, without it for anything
     * else (it is that login's identity string, not ours to send elsewhere).
     * The rest of the prompt is not model-specific on Android.
     */
    internal fun systemPromptFor(provider: LLMProvider, prompt: String?): String? {
        // [g186] Non-throwing read: this runs for API-key providers too.
        val prefix = com.openminis.app.auth.ClaudeOAuthManager.oauthPromptOrEmpty
        if (prompt == null || prefix.isEmpty()) return prompt
        val bare = if (prompt.startsWith(prefix)) prompt.removePrefix(prefix).trimStart('\n') else prompt
        val oauth = (provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true
        return if (oauth) "$prefix\n\n$bare" else bare
    }

    internal fun isBoundToAbandonedModel(): Boolean =
        _autoRetryAttempt.value > 0 || _autoRetryCountdown.value > 0

    /**
     * [T-android-vm-evict-busy] Whether evicting this view model from
     * [ChatViewModelStore] would destroy work in flight. See [EvictionGuard]
     * for why `SessionActivityTracker` alone is not enough: it only turns on
     * after the concurrency slot is acquired, and never for a parent whose
     * background sub agents are still running.
     *
     * Both session ids are consulted because [activeSessionId] is the draft
     * id before the first persist and the real id afterwards, and agent jobs
     * may be registered under either.
     */
    fun hasWorkInFlight(): Boolean {
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val agentWork = setOf(activeSessionId, sessionId, realSessionId)
            .filter { it.isNotEmpty() }
            .any { registry.hasAgentWork(it) } ||
            // [T-new-limits] A sub agent's own job, PENDING included. Between
            // the child view model's creation and its first send (up to 5 s
            // waiting for a provider) nothing else marks it busy, and with up
            // to 18 children starting at once a sibling's insert evicted it:
            // the job then sat RUNNING forever and leaked its slot (Pixel 4a
            // load test, P1).
            helperConfig?.jobId?.let { registry.job(it)?.isActive } == true
        return EvictionGuard.hasWorkInFlight(
            isStreaming = _isStreaming.value,
            streamJobActive = streamJob?.isActive == true,
            hasAgentWork = agentWork,
            hasQueuedPrompts = _promptQueue.value.isNotEmpty(),
        )
    }

    fun selectGroup(groupId: String) {
        // [T-android-switch-model-ghost-retry] Before rebinding, stop whatever
        // is still calling the model being left behind.
        cancelWorkBoundToPreviousModel("selectGroup")
        _selectedGroupId.value = groupId
        _selectedGroupName.value = providerRepository.group(groupId)?.name ?: ""
        val resolved = resolveProviderFromGroup(groupId)
        if (resolved) {
            persistBinding("""{"type":"group","groupId":"$groupId"}""")
            applyGroupSessionDefaults(groupId)
        }
    }

    /** Select a specific entry within a group (keeps group selected). */
    fun selectGroupEntry(groupId: String, entryId: String) {
        // [T-android-switch-model-ghost-retry] See selectGroup.
        cancelWorkBoundToPreviousModel("selectGroupEntry")
        _selectedGroupId.value = groupId
        _selectedGroupName.value = providerRepository.group(groupId)?.name ?: ""
        val resolved = resolveProviderFromGroup(groupId, entryId)
        if (resolved) {
            persistBinding("""{"type":"group","groupId":"$groupId","lastEntryId":"$entryId"}""")
            applyGroupSessionDefaults(groupId)
            // [T-newchat-default-model-fallback-android] Record the actually-
            // resolved active entry as last-used (resolveProviderFromGroup may
            // fall back off a disabled member, so _activeEntryId is the truth).
            _activeEntryId.value?.let { providerRepository.lastUsedEntryId = it }
        }
    }

    /**
     * T312: mirrors iOS `AIChatViewModel.applyGroupSessionDefaults`.
     * When a session newly binds to a group (user picks the group, or a
     * draft session resolves the default group), copy the group's
     * `defaultThinkingLevel` into the session's persisted thinking_override.
     * Context limit is in-memory only on iOS; Android has no equivalent
     * runtime field yet, so we only handle thinking level here.
     *
     * Skips when the group has no default override (null) — leaves the
     * session's existing override untouched so manual user choices on a
     * pre-bound chat aren't clobbered by a later group re-select that
     * happens to land on the same default state.
     */
    private fun applyGroupSessionDefaults(groupId: String) {
        val group = providerRepository.group(groupId) ?: return
        val level = group.defaultThinkingLevel ?: return
        if (_thinkingLevel.value == level) return
        _thinkingLevel.value = level
        // [T-android-draft-no-row-on-open] Persist ONLY when a row already
        // exists. This used to call `ensureSession()`, which CREATES the row —
        // and because `loadSession()`'s draft branch calls this the moment a
        // new chat is opened, every tap on "New Chat" minted a session the user
        // never wrote in. The list filled up with "New Chat / No messages yet".
        //
        // iOS never had this: its `applyGroupSessionDefaults` takes an existing
        // sessionId as a PARAMETER and writes to ProviderConfigStore, so it has
        // no way to create a chat row, and it runs from inside
        // `ensureSessionReturningId()` — i.e. after the first send has already
        // materialised the row. The draft-time level lives in memory until then
        // (`pendingThinkingLevel` / `flushPendingThinkingLevel`, guarded by
        // `guard let sid = sessionId`).
        //
        // The in-memory `_thinkingLevel` above is the whole effect for a draft;
        // `ensureSession()` flushes it on first send, so nothing is lost.
        val sid = realSessionId
        if (sid.isEmpty()) return
        viewModelScope.launch {
            chatRepository.dao.updateThinkingOverride(sid, level.name)
        }
    }

    /**
     * [T-newchat-default-model-fallback-android] Resolve and apply the default
     * model for a NEW chat when no default group produced a model. Fallback
     * chain tiers 2→3 (tier 1, the default group, is handled by the caller
     * before this runs):
     *
     *   2) last-used model — the entry the user last actively selected / used,
     *      if it still exists, is visible, and its provider is enabled.
     *   3) newest provider's newest text-output model — the final catch-all so
     *      a first-ever chat with providers but no group/last-used still gets a
     *      sensible, text-capable default (image/audio-only models excluded).
     *
     * Sets currentModel / currentProvider / the name + activeEntry state flows.
     * Returns true when a model was applied. Mirrors iOS #636. The legacy
     * behaviour here was `allVisibleEntries().firstOrNull()` (the FIRST entry),
     * which ignored both last-used and add-order — replaced by this chain.
     */
    private fun applyNewChatDefaultModel(): Boolean {
        val entry = providerRepository.lastUsedVisibleEntry()
            ?: providerRepository.newestProviderNewestTextEntry()
            ?: return false
        val instance = providerRepository.instance(entry.providerInstanceId) ?: return false
        currentModel = entry.model
        _modelName.value = entry.model.displayName
        _activeEntryId.value = entry.id
        _providerName.value = instance.label.ifEmpty { entry.model.provider }
        // [T-android-group-resolve-skip-uncredentialed] Build the provider for
        // an OAuth instance too — otherwise this tier set the model name in the
        // UI but left currentProvider null, and the first send failed.
        if (providerRepository.hasAnyCredential(instance)) {
            val apiKey = providerRepository.usableApiKey(instance) ?: ""
            currentProvider = ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
        }
        return true
    }

    /** Select a specific model entry (bypasses group selection). */
    fun selectEntry(entryId: String) {
        // [T-android-switch-model-hang] Same teardown [selectGroup] and
        // [selectGroupEntry] do — this selector was missed when
        // a43ad4134 added the guard, and it is the one the header dropdown
        // uses for a plain (non-group) model, i.e. the most common switch.
        //
        // Without it, switching model mid-turn left `_isStreaming = true` with
        // the old model's stream job still parked in the auto-retry ladder's
        // 1s/2s/4s countdown. The session then looked FROZEN: `sendMessage`
        // routes to `enqueuePrompt` whenever `_isStreaming` is set, so the
        // user's next message silently became a queued prompt waiting on a
        // turn that would never finish under a model they had already left.
        // Nothing visibly happened — no reply, no error — which is exactly
        // the "切换模型后卡死停滞" the report describes.
        //
        // [T-android-switch-model-seam-cleanup] Placed AFTER the early returns:
        // those returns mean "this entry is unusable" (unknown id, missing
        // instance, no credential) and the pick does not take effect. The
        // first version cancelled before them, so a pick that resolved to
        // nothing killed the running turn AND left the old model bound — the
        // user saw a dead turn on a model they never actually left. A pick
        // that changes nothing must cost nothing; the old model keeps
        // retrying exactly as if the user had not tapped. The helper is a
        // no-op when nothing is streaming, so an idle pick still costs nothing.
        val config = providerRepository.config.value
        val entry = config.modelEntries.find { it.id == entryId } ?: return
        val instance = providerRepository.instance(entry.providerInstanceId) ?: return
        // [T-android-group-resolve-skip-uncredentialed] The user explicitly
        // tapped this model; refusing it because the API-key slot is empty
        // made OAuth models unselectable from the picker.
        if (!providerRepository.hasAnyCredential(instance)) return
        val apiKey = providerRepository.usableApiKey(instance) ?: ""
        cancelWorkBoundToPreviousModel("selectEntry")

        currentModel = entry.model
        // An explicit user pick is a statement that this model should be tried
        // again — clear any failure mark so the group pick stops avoiding it.
        com.openminis.app.provider.ProviderHealthRegistry.recordSuccess(entry.id)
        _modelName.value = entry.model.displayName
        _providerName.value = instance.label.ifEmpty { entry.model.provider }
        _selectedGroupId.value = null
        _selectedGroupName.value = ""
        _activeEntryId.value = entry.id
        currentProvider = ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
        persistBinding("""{"type":"entry","entryId":"$entryId"}""")
        // [T-newchat-default-model-fallback-android] Remember this as the
        // global last-used model so the NEXT new chat (when no default group
        // is set) defaults back to it. Tier 2 of the new-chat fallback chain.
        providerRepository.lastUsedEntryId = entryId
    }

    /** Persist the model binding to the DB session (no-op for draft sessions). */
    internal fun persistBinding(bindingJson: String) {
        val sid = realSessionId.takeIf { it.isNotEmpty() } ?: return
        val modelId = currentModel?.id ?: return
        viewModelScope.launch {
            chatRepository.updateSessionBinding(sid, bindingJson, modelId)
        }
    }

    private fun findModelEntry(modelId: String) =
        providerRepository.allVisibleEntries().find { it.model.id == modelId }

    /**
     * Build the ordered list of fallback providers for the current group,
     * starting AFTER the primary provider in the member list and cycling around.
     * This ensures that models already tried (before the primary) are at the end,
     * not the beginning — so retry doesn't re-trigger the same fallback chain.
     */
    /**
     * [T-android-fallback-entry-identity] A fallback candidate, carrying the
     * ENTRY it was built from.
     *
     * The entry id is the only unambiguous identity: two different provider
     * instances can expose the SAME `model.id` (observed in the field:
     * `deepseek-v4-flash` exists under both "DeekSeak" — api.deepseek.com — and
     * "Bailian OpenAI" — dashscope.aliyuncs.com). Recovering the entry after the
     * fact by matching `model.id` therefore picks whichever entry happens to
     * come first in `modelEntries`, which is not necessarily the one that served
     * the request.
     */
    internal data class FallbackCandidate(
        val provider: LLMProvider,
        val entryId: String,
    )

    /**
     * [T-b13-empty-fallback] The session side of moving a run to the group
     * member [nextCandidate]: class-level provider, top bar, active entry,
     * capsule flash and the persisted binding. Shared by the error fallback
     * and the empty-turn fallback in the agent loop (it used to be inline in
     * the error path). Returns true when the session binding moved, i.e. the
     * caller's `classProviderAtSend` must become the new provider; false when
     * the user picked another model mid-turn and the fallback stays local.
     */
    internal fun adoptLoopFallbackBinding(
        nextCandidate: FallbackCandidate,
        classProviderAtSend: LLMProvider?,
        isRealModelChange: Boolean,
    ): Boolean {
        val next = nextCandidate.provider
        val userSwitchedMidTurn = !fallbackMayRebindSession(currentProvider, classProviderAtSend)
        if (userSwitchedMidTurn) {
            AppLogger.info(
                TAG_STREAM,
                "[SwitchModel] fallback to ${next.model.displayName} stays turn-local — " +
                    "user switched model mid-turn, binding kept",
            )
        } else {
            // Also update class-level provider so the next sendMessage() starts from here
            currentProvider = next
            // Update top bar model info + active entry. (For a same-
            // model endpoint recovery these are no-ops on the visible
            // model name, but still keep activeEntryId / provider name
            // in sync with the instance we actually used.)
            _modelName.value = next.model.displayName
            // Update activeEntryId so model picker reflects the switch.
            // [T-android-fallback-entry-identity] Look the entry up by
            // its OWN id, carried on the candidate. The previous
            // `find { it.model.id == currentProvider.model.id }` was
            // ambiguous: two instances can expose the same model id, so
            // it returned whichever entry sits earlier in modelEntries.
            // Observed in the field — falling back onto
            // `deepseek-v4-flash` served by "DeekSeak" showed the
            // provider as "Bailian OpenAI", because Bailian also has a
            // `deepseek-v4-flash` entry and happened to be found first.
            // That also poisoned activeEntryId and the persisted
            // binding, so re-entering the session resumed on the WRONG
            // instance.
            val newEntry = providerRepository.config.value.modelEntries.find {
                it.id == nextCandidate.entryId
            }
            if (newEntry != null) {
                _activeEntryId.value = newEntry.id
                currentModel = newEntry.model
                val newInstance = providerRepository.instance(newEntry.providerInstanceId)
                if (newInstance != null) {
                    _providerName.value = newInstance.label.ifEmpty { newEntry.model.provider }
                }
            }
            // Flash ONLY on a genuine model switch — never on a
            // transparent same-model endpoint retry.
            if (isRealModelChange) _fallbackTrigger.value++
            // Persist the fallback model so re-entering the session starts from here
            val groupId = _selectedGroupId.value
            if (groupId != null && newEntry != null) {
                persistBinding("""{"type":"group","groupId":"$groupId","lastEntryId":"${newEntry.id}"}""")
            } else if (newEntry != null) {
                persistBinding("""{"type":"entry","entryId":"${newEntry.id}"}""")
            }
        }
        return !userSwitchedMidTurn
    }

    internal fun buildFallbackProviders(primaryProvider: LLMProvider): List<FallbackCandidate> {
        // [T-android-compact-fallback] A session bound to a SINGLE entry (no
        // group) used to return an empty chain here, so "my model ran out of
        // quota" had no recovery at all — which is the exact situation users
        // hit. Fall back to the default primary group's members, minus the
        // entry we are already on.
        val groupId = _selectedGroupId.value
            ?: return directEntryFallbackCandidates(primaryProvider)
        val config = providerRepository.config.value
        val group = config.modelGroups.find { it.id == groupId } ?: return emptyList()
        val members = group.memberEntryIds
        // Find current provider's position in the group.
        // [T-android-fallback-entry-identity] Prefer the ACTIVE ENTRY id — the
        // model-id match below is ambiguous when two instances share a model id
        // and would anchor the cycle at the wrong member.
        val activeEntry = _activeEntryId.value
        val currentIdx = members.indexOfFirst { it == activeEntry }.takeIf { it >= 0 }
            ?: members.indexOfFirst { entryId ->
                config.modelEntries.find { it.id == entryId }?.model?.id == primaryProvider.model.id
            }
        val result = mutableListOf<FallbackCandidate>()
        // Iterate starting from the entry AFTER the primary, cycling around
        for (offset in 1 until members.size) {
            val idx = if (currentIdx >= 0) (currentIdx + offset) % members.size else offset
            val entryId = members[idx]
            val entry = config.modelEntries.find { it.id == entryId } ?: continue
            val instance = config.instances.find { it.id == entry.providerInstanceId } ?: continue
            if (!instance.isEnabled) continue
            // [T-android-group-resolve-skip-uncredentialed] Credential test via
            // hasAnyCredential so an OAuth-logged-in provider is kept as a
            // fallback candidate; usableApiKey alone reads only the API-key
            // slot and dropped every OAuth member from the chain.
            if (!providerRepository.hasAnyCredential(instance)) continue
            val apiKey = providerRepository.usableApiKey(instance) ?: ""
            val p = try {
                ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
            } catch (_: Exception) { continue }
            result.add(FallbackCandidate(provider = p, entryId = entry.id))
        }
        // [F15] Soğuk hesapları sona at. Kimse atılmaz: hepsi soğuksa yine
        // denenecek bir aday kalmalı, yoksa "model yok" görünür.
        val sira = com.openminis.app.provider.ProviderHealthRegistry.order(result.map { it.entryId })
        val byId = result.associateBy { it.entryId }
        return sira.mapNotNull { byId[it] }
    }

    /**
     * Group members that fallback skipped (disabled instance / missing
     * credential / hidden entry), with reasons. Mirrors iOS
     * ModelGroupRouter.unavailableMembers: when fallback exhausts, the user
     * needs to know WHY the other group members never got tried — e.g. the
     * Claude subscription was logged out, so every Anthropic entry was
     * silently filtered and fallback kept cycling OpenAI-only.
     */
    /** [ISS-036] Identity of the provider behind [entryId], read while the entry still exists. */
    internal fun providerIdentity(entryId: String?): ProviderAvailability.Identity? {
        if (entryId == null) return null
        val config = providerRepository.config.value
        val entry = config.modelEntries.find { it.id == entryId } ?: return null
        val instance = config.instances.find { it.id == entry.providerInstanceId }
        return ProviderAvailability.Identity(
            entryId = entry.id,
            instanceId = entry.providerInstanceId,
            instanceLabel = instance?.label?.ifEmpty { null } ?: entry.model.provider,
            modelName = entry.model.displayName,
        )
    }

    internal fun unavailableGroupMembers(): List<String> {
        val groupId = _selectedGroupId.value ?: return emptyList()
        val config = providerRepository.config.value
        val group = config.modelGroups.find { it.id == groupId } ?: return emptyList()
        val result = mutableListOf<String>()
        for (entryId in group.memberEntryIds) {
            val entry = config.modelEntries.find { it.id == entryId } ?: continue
            val instance = config.instances.find { it.id == entry.providerInstanceId } ?: continue
            val label = instance.label.ifEmpty { entry.model.provider }
            val reason = when {
                entry.isHidden -> "Hidden"
                !instance.isEnabled -> "Disabled"
                // [T-android-group-resolve-skip-uncredentialed] Must match the
                // routing filter, or a provider the user IS signed into gets
                // reported as "Not logged in".
                !providerRepository.hasAnyCredential(instance) -> "Not logged in"
                else -> continue
            }
            result.add("⚠️ ${entry.model.displayName} ($label): $reason")
        }
        return result
    }

    /**
     * [T-android-compact-fallback] Fallback candidates for a session bound to a
     * single model entry rather than a group.
     *
     * Source is the user's DEFAULT PRIMARY GROUP — the same set the app already
     * treats as "the models this user actually wants used". Anything without a
     * usable credential, on a disabled instance, or identical to the entry we
     * are already on is filtered, matching the group path's rules so selection
     * and fallback cannot disagree.
     *
     * Deliberately NOT "every configured entry": silently routing a failed turn
     * onto an arbitrary provider the user never nominated is worse than
     * surfacing the failure.
     */
    internal fun directEntryFallbackCandidates(
        primaryProvider: LLMProvider,
    ): List<FallbackCandidate> {
        val config = providerRepository.config.value
        val groupId = config.defaultPrimaryGroupId ?: return emptyList()
        val group = config.modelGroups.find { it.id == groupId } ?: return emptyList()
        val activeEntry = _activeEntryId.value
        val out = mutableListOf<FallbackCandidate>()
        for (entryId in group.memberEntryIds) {
            if (entryId == activeEntry) continue
            val entry = config.modelEntries.find { it.id == entryId } ?: continue
            if (entry.isHidden) continue
            // Skip an entry that is merely the same model we just failed on.
            if (entry.model.id == primaryProvider.model.id &&
                entry.providerInstanceId ==
                config.modelEntries.find { it.id == activeEntry }?.providerInstanceId
            ) continue
            val instance = config.instances.find { it.id == entry.providerInstanceId } ?: continue
            if (!instance.isEnabled) continue
            if (!providerRepository.hasAnyCredential(instance)) continue
            val apiKey = providerRepository.usableApiKey(instance) ?: ""
            val p = try {
                ProviderFactory.create(instance, apiKey, entry.model, context, sessionId = activeSessionId, overrides = entry.overrides)
            } catch (_: Exception) { continue }
            out.add(FallbackCandidate(provider = p, entryId = entry.id))
        }
        return out
    }

    /**
     * [T-android-compact-fallback] Adopt [candidate] as the session's live
     * model, exactly as the agent-loop fallback does.
     *
     * Compact previously called the provider directly and never touched session
     * state, so even a SUCCESSFUL recovery left the top bar, the active entry
     * and the persisted binding pointing at the dead model — and the next turn
     * went straight back to it. Mirrors the block in `runAgentLoop`
     * (`_modelName` / `_activeEntryId` / `currentModel` / `_providerName` /
     * `persistBinding`) so both paths leave the session in the same shape.
     */
    internal fun noteEntryFailed(entryId: String?) {
        if (!entryId.isNullOrEmpty()) {
            // [F15] Kalıcı işaret yerine kısa soğuma: bir kez düşen hesap
            // oturum boyunca dışlanmasın, sadece sırayı kaybetsin.
            com.openminis.app.provider.ProviderHealthRegistry.recordFailure(
                entryId,
                com.openminis.app.provider.ProviderPool.Kind.TRANSIENT,
            )
        }
    }

    private fun adoptFallbackCandidate(candidate: FallbackCandidate) {
        noteEntryFailed(_activeEntryId.value)
        com.openminis.app.provider.ProviderHealthRegistry.recordSuccess(candidate.entryId)
        currentProvider = candidate.provider
        _modelName.value = candidate.provider.model.displayName
        val newEntry = providerRepository.config.value.modelEntries
            .find { it.id == candidate.entryId }
        if (newEntry != null) {
            _activeEntryId.value = newEntry.id
            currentModel = newEntry.model
            providerRepository.instance(newEntry.providerInstanceId)?.let { inst ->
                _providerName.value = inst.label.ifEmpty { newEntry.model.provider }
            }
            val gid = _selectedGroupId.value
            if (gid != null) {
                persistBinding("""{"type":"group","groupId":"$gid","lastEntryId":"${newEntry.id}"}""")
            } else {
                persistBinding("""{"type":"entry","entryId":"${newEntry.id}"}""")
            }
        }
        _fallbackTrigger.value++
    }


    // [T-android-split-chat] addAttachment / removeAttachment / clearAttachments
    // moved to ChatViewModelUiStateExt.kt (extension functions).

    /**
     * T137: Wipe in-memory and on-disk message state for the current session
     * without touching the session's chat files (workspace/, attachments/,
     * offloads/). Mirrors iOS [AIChatViewModel.clearChat] — same surface area,
     * same "files survive" guarantee.
     *
     * Cancels any in-flight stream first so the UI doesn't race the wipe.
     */
    fun clearChat() {
        if (_isStreaming.value) cancelStream()
        val sid = activeSessionId
        // T-streaming-side-channel: ensure no stale stream delta survives a
        // session wipe; the messages list is about to be cleared, so any
        // pending key would be orphaned.
        // [T-android-stream-flush-review] also cancel pending trailing flushes
        // so none re-adds an orphan side-channel entry after the wipe.
        clearAllStreamFlushStates()
        _streamingById.value = emptyMap()
        // Memory state — match iOS clearChat() field list one-for-one.
        _messages.value = emptyList()
        agentHistory.clear()
        _error.value = null
        _cachedLatestMarker = null
        toolLoopDetector.reset()
        _canResume.value = false
        _attachments.value = emptyList()
        _promptQueue.value = emptyList()
        _hasInjectedShareContent.value = false
        // T261: tool-detail sheet is per-session UI state — clear it so a
        // newly cleared chat doesn't briefly flash a stale tool's sheet
        // before the existence-guard catches up.
        _selectedToolDetailId.value = null
        // Drop any browser tabs the agent spawned for this session, and
        // delete the persisted tab snapshot so a future open starts clean.
        // iOS calls BrowserTabPool.deletePersistedData(for:) +
        // BrowserUseOffloadBridge.releasePool(forSession:); on Android the
        // pool is per-VM (lazy), so releasing tabs here is sufficient.
        // [T-android-browser-release-all-semantics] destroyAllTabs, not the
        // old releaseAllTabs: that one only cleared `inUse` and left every
        // WebView alive, so clearing a chat leaked tens of MB per tab for a
        // session whose messages were already gone.
        if (helperConfig == null) _browserTabPoolRef?.destroyAllTabs()
        runCatching {
            java.io.File(context.filesDir, "browser_tabs/$sid.json").delete()
        }
        // Persist: drop messages + compact markers. Files (workspace,
        // attachments, offloads) intentionally retained.
        viewModelScope.launch {
            chatRepository.dao.deleteMessages(sid)
            chatRepository.dao.deleteCompactMarkers(sid)
            // [GH#325] Refresh the row's `updated_at` and drop the now-false
            // preview, in the one write that owns both columns.
            //
            // Clearing a chat is an ACTION ON the session, but it used to leave
            // `updated_at` pinned to the last message it just deleted. The
            // session list sorts and date-buckets on that column, so a chat the
            // user cleared seconds ago stayed filed under "Earlier" (or inside
            // a group the accordion had collapsed) instead of surfacing at the
            // top. Users read that as the session having been deleted — the
            // reported symptom — when every row and file was still on disk.
            //
            // `last_message` has to go with it: it still held a preview of a
            // message that no longer exists, so the row would advertise content
            // the chat cannot show. Passing null is what `updateLastMessage`
            // takes for "no preview", and it writes `updated_at` in the same
            // statement, so the two columns cannot drift apart.
            chatRepository.dao.updateLastMessage(sid, null, System.currentTimeMillis())
            Log.i(TAG, "clearChat: session=$sid wiped (files preserved)")
        }
    }

    // ─── Share Injection (T51) ────────────────────────────────────────────

    /**
     * Whether the current input was seeded from a system share intent.
     * The "Move to…" capsule above the chat list is gated on this — once
     * the user starts a new turn or moves the share elsewhere we flip it
     * back to false. Mirrors iOS AIChatView.hasInjectedShareContent.
     */
    private val _hasInjectedShareContent = kotlinx.coroutines.flow.MutableStateFlow(false)
    val hasInjectedShareContent: kotlinx.coroutines.flow.StateFlow<Boolean> =
        _hasInjectedShareContent.asStateFlow()

    fun markShareInjected() { _hasInjectedShareContent.value = true }
    fun clearShareInjectedFlag() { _hasInjectedShareContent.value = false }

    /**
     * Convert a staged share file (under filesDir/share_extension/) into
     * an [InputAttachment] and add it to the composer. Called by
     * ChatScreen when draining a [com.openminis.app.share.PendingShare].
     */
    fun addAttachmentFromStagedShare(file: java.io.File): InputAttachment? {
        if (!file.exists()) return null
        val ext = file.extension.lowercase()
        val mime = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
        val kind = if (mime.startsWith("image/")) InputAttachment.Kind.IMAGE
                   else InputAttachment.Kind.DOCUMENT
        // T185 fix: ChatScreen wipes the share-extension directory right
        // after this call returns (`SharedShareStore.cleanSharedFiles`),
        // so a `Uri.fromFile(<staged file>)` would dangle by the time the
        // user actually sends — the byte-read in prepareUserAttachments
        // then fails to open the stream and the image never makes it into
        // the LLM payload, leaving the model staring at "what is this?" with no
        // picture. Copy the staged bytes into our own private dir so the
        // attachment outlives the share-extension cleanup.
        val durableDir = java.io.File(context.cacheDir, "share_inbound").apply { mkdirs() }
        val durable = java.io.File(durableDir, "${java.util.UUID.randomUUID()}-${file.name}")
        try {
            file.inputStream().use { input ->
                durable.outputStream().use { output -> input.copyTo(output) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "failed to copy staged share file ${file.name}: ${e.message}")
            return null
        }
        val attachment = InputAttachment(
            fileName = file.name,
            uri = android.net.Uri.fromFile(durable),
            mimeType = mime,
            kind = kind,
        )
        addAttachment(attachment)
        return attachment
    }

    // ─── Message Sending & Agent Loop ─────────────────────────────────────

    /**
     * [T-android-rerun-from-tool-block-position] Resolve the live UI assistant
     * bubble id that currently owns the tool block with [blockId] (== its
     * tool_use id). Returns null when no live bubble holds it. Used by the
     * debug RPC ([com.openminis.app.debug.HeadlessChatRunner.rerunFromToolBlock])
     * because the in-memory bubble id is a volatile `assistant_<ts>` runtime id
     * (not the DB row id a caller would read from `chat.messages.list`), so the
     * harness can't supply it directly.
     */
    fun assistantMessageIdForToolBlock(blockId: String): String? =
        _messages.value.firstOrNull { m ->
            m.role == "assistant" && m.toolBlocks.any { it.id == blockId }
        }?.id

    /**
     * [T-android-rerun-from-tool-block-position] Re-run the conversation from
     * the exact point a specific tool_use block was about to be issued —
     * BLOCK-boundary, not turn-boundary. Keeps the blocks BEFORE the target
     * tool_use in the same assistant turn; drops the target block + every
     * later block in that turn + its tool_result + all later turns, then
     * re-runs so the model re-decides from that point.
     *
     * Ported from iOS `retryFromToolBlock` (commit 0149457e). Anchor is the
     * block's tool_use id ([blockId], which for a tool_use [AssistantBlock]
     * equals its `id`) — stable + unique, NOT a positional count, so streaming
     * / merged-turn alignment can't drift the cut point.
     *
     * Degenerate case: when the target is the FIRST real block of its turn
     * (nothing precedes it), this is equivalent to truncating at the preceding
     * user message — delegate to [retryFromMessage] (the existing whole-turn
     * path) and skip the sub-message DB rewrite.
     *
     * Android does the cut DB-first (delete rows after the trimmed assistant
     * row, then rewrite that row's parts in place via
     * [ChatRepository.updateMessageParts]) and rebuilds agentHistory from the
     * trimmed DB state. The UI is trimmed in-memory (same as
     * [retryFromMessage]'s `retainedHead`, so compact-marker graying isn't
     * disturbed). Because the agent loop persists each turn as its own row and
     * `toChatMessages` merges consecutive assistant rows into one bubble, the
     * surviving trimmed turn and the new generation coalesce on the next
     * reload — no duplicate header (iOS needed an explicit resume-into-turn
     * fix for the same; Android gets it from the merge). The thinking
     * indicator shows immediately via [runAgentLoop]'s awaiting placeholder.
     *
     * No-op (returns false) when streaming, when the message/block isn't
     * found, or when the block isn't a tool_use. The caller gates the menu
     * item with the same `!isStreaming` rule, but the guard here is the source
     * of truth.
     */
    fun rerunFromToolBlock(assistantMessageId: String, blockId: String): Boolean {
        // [stop-diag] Entry state of a re-run, before any guard can return.
        AppLogger.info(
            TAG_STREAM,
            "[stop-diag] rerunFromToolBlock ENTER sid=$activeSessionId targetToolUseId=$blockId " +
                "assistantMessageId=$assistantMessageId muted=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot().contains(activeSessionId)} " +
                "mutedSet=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot()} isStreaming=${_isStreaming.value} canResume=${_canResume.value}",
        )
        if (_isStreaming.value) return false
        val messages = _messages.value
        val asstIdx = messages.indexOfFirst { it.id == assistantMessageId }
        if (asstIdx < 0) return false
        val asstMsg = messages[asstIdx]
        val blockIdx = asstMsg.toolBlocks.indexOfFirst { it.id == blockId }
        if (blockIdx < 0) return false
        val targetBlock = asstMsg.toolBlocks[blockIdx]
        // Only a real tool_use block anchors a block cut — its id is the
        // tool_use id we match against in agentHistory / parts_json.
        if (targetBlock.kind != "tool_use" || targetBlock.id.isBlank()) return false
        // [T-android-tool-autoscroll] Start-of-turn snap — see resume().
        _forceScrollToBottom.tryEmit(Unit)
        val targetToolUseId = targetBlock.id

        // Degenerate: nothing of substance precedes the target in this turn —
        // a block cut here is identical to truncating at the preceding user
        // message, so reuse the existing whole-turn path. "Substance" = any
        // earlier block that isn't an empty text block (mirrors iOS
        // hasPrecedingContent).
        val hasPrecedingContent = asstMsg.toolBlocks.take(blockIdx).any { blk ->
            if (blk.isText) blk.content.isNotEmpty() else true
        }
        // [T-android-rerun-from-tool-deletes-earlier-turns] The degenerate
        // shortcut is ONLY equivalent to truncating at the preceding user
        // message when there is NOTHING between that user message and this
        // assistant turn. If an EARLIER assistant turn/bubble sits right before
        // this one (asstIdx-1 is also assistant), retryFromMessage(precedingUser)
        // would delete that earlier turn's tools too — exactly the "rerun from
        // the last tool wiped the tools above it / re-ran from the very start"
        // bug (logged: historySize 29 → 3 on the 2nd consecutive rerun). In
        // that case fall through to the DB-precise cut below, which keeps every
        // row before the target row (its cutPartIdx==0 branch deletes only the
        // target row onward) and preserves the earlier turns.
        val precededByUserOnly = asstIdx == 0 || messages[asstIdx - 1].role != "assistant"
        if (!hasPrecedingContent && precededByUserOnly) {
            val userMsg = (asstIdx - 1 downTo 0).asSequence()
                .map { messages[it] }
                .firstOrNull { it.role == "user" && it.content.isNotBlank() }
                ?: return false
            Log.i(TAG, "rerunFromToolBlock degenerate → retryFromMessage(precedingUser) tuId=${targetToolUseId.take(12)}")
            retryFromMessage(userMsg.id)
            return true
        }

        val initialProvider = currentProvider
        if (initialProvider == null) {
            _error.value = "No provider configured"
            return false
        }
        _canResume.value = false
        _error.value = null

        // T149 parity: revoke memory_writes in the parts we're about to drop
        // so the on-disk daily log doesn't keep entries the user rewound past.
        // The dropped range is: the target turn's blocks FROM the target
        // onward (the target tool_use itself + any later same-turn blocks) +
        // every later message. The surviving earlier blocks of the target turn
        // are kept, so they're excluded.
        val droppedTargetTail = asstMsg.copy(
            toolBlocks = asstMsg.toolBlocks.drop(blockIdx),
        )
        val deletedMessages = listOf(droppedTargetTail) +
            messages.subList(asstIdx + 1, messages.size).toList()

        // Claim the streaming flag synchronously so a rapid second tap is
        // rejected by the entry guard (same rationale as retryFromMessage T145).
        AppLogger.info(TAG_STREAM, "rerunFromToolBlock _isStreaming=true (sync, sid=$activeSessionId)")
        _isStreaming.value = true

        viewModelScope.launch {
            var streamLaunched = false
            try {
                val sid = realSessionId.takeIf { it.isNotEmpty() } ?: sessionId

                // Locate the DB assistant row holding the target tool_use, and
                // the parts-array index of that tool_use within it.
                val dbMessages = chatRepository.loadMessages(sid)
                var cutRow: MessageEntity? = null
                var cutPartIdx = -1
                outer@ for (entity in dbMessages) {
                    if (entity.role != "assistant") continue
                    val arr = try { org.json.JSONArray(entity.partsJson) } catch (_: Exception) { continue }
                    for (i in 0 until arr.length()) {
                        val o = arr.optJSONObject(i) ?: continue
                        if (o.optString("type") != "toolUse") continue
                        val tuId = o.optJSONObject("value")?.optString("toolUseId") ?: ""
                        if (tuId == targetToolUseId) {
                            cutRow = entity
                            cutPartIdx = i
                            break@outer
                        }
                    }
                }
                val row = cutRow
                if (row == null || cutPartIdx < 0) {
                    // Anchor not in DB (shouldn't happen for a rendered tool
                    // block). Abort cleanly without a half-applied truncation.
                    Log.w(TAG, "rerunFromToolBlock: toolUseId ${targetToolUseId.take(12)} not found in DB — aborting")
                    return@launch
                }

                // Trim the row's parts to those strictly before the target
                // tool_use, preserving array order (parts_json mirrors block
                // order). An assistant turn may hold text + several tool_use
                // parts; we keep everything ahead of the matched index.
                val srcArr = org.json.JSONArray(row.partsJson)
                val keptArr = org.json.JSONArray()
                for (i in 0 until cutPartIdx) keptArr.put(srcArr.get(i))

                if (cutPartIdx == 0) {
                    // Nothing precedes the target in its DB row — trimming would
                    // leave an empty assistant row. Drop the whole row instead
                    // (keepCount = its sort_order). The UI degenerate guard
                    // above normally catches this, but a merged-bubble layout
                    // could route a first-in-row tool_use here; handle it so we
                    // never persist a phantom empty assistant message.
                    chatRepository.deleteMessagesAfter(sid, row.sortOrder)
                    Log.i(TAG, "rerunFromToolBlock cut at row start (empty trim) tuId=${targetToolUseId.take(12)} keepCount=${row.sortOrder} row=${row.id.take(8)}")
                } else {
                    // Delete every row after the trimmed assistant row, then
                    // rewrite the trimmed row in place. deleteMessagesAfter
                    // keeps rows with sort_order < keepCount, so keepCount =
                    // thisRow.sortOrder + 1 drops the following tool_result row
                    // + all later turns while keeping (then overwriting) this one.
                    chatRepository.deleteMessagesAfter(sid, row.sortOrder + 1)
                    chatRepository.updateMessageParts(row.id, keptArr.toString())
                    Log.i(TAG, "rerunFromToolBlock sub-message cut tuId=${targetToolUseId.take(12)} keepCount=${row.sortOrder + 1} partIdx=$cutPartIdx trimmedRow=${row.id.take(8)}")
                }

                // T149 parity: revoke memory writes in the dropped range.
                revokeMemoryWritesInDeletedMessages(deletedMessages)

                // Trim the UI in-memory (same approach as retryFromMessage's
                // `_messages.value = retainedHead`, which doesn't reload from
                // DB and so doesn't disturb compact-marker graying): keep the
                // target assistant message with only its blocks BEFORE the
                // target, and drop every later message. Block trim mirrors the
                // parts trim above so UI ↔ history stay in lockstep.
                withContext(Dispatchers.Main) {
                    val cur = _messages.value
                    val ai = cur.indexOfFirst { it.id == assistantMessageId }
                    if (ai >= 0) {
                        val keptBlocks = cur[ai].toolBlocks.take(blockIdx)
                        if (keptBlocks.isEmpty()) {
                            // [T-android-rerun-from-tool-deletes-earlier-turns]
                            // Target was the first block of its bubble — the DB
                            // side dropped the whole row (cutPartIdx==0). Drop
                            // the bubble in the UI too instead of leaving an
                            // empty assistant message; earlier bubbles (the
                            // turns that precede this one) are preserved by
                            // subList(0, ai).
                            _messages.value = cur.subList(0, ai).toList()
                        } else {
                            // Recompute `content` from the surviving text blocks
                            // so it doesn't keep text the renderer just dropped.
                            // The chat list renders ordering from toolBlocks, but
                            // `content` feeds previews / copy, so keep it in sync.
                            val keptText = keptBlocks.filter { it.isText }
                                .joinToString("") { it.content }
                            val trimmed = cur[ai].copy(
                                content = keptText,
                                toolBlocks = keptBlocks,
                                isStreaming = false,
                            )
                            _messages.value = cur.subList(0, ai).toList() + trimmed
                        }
                    }
                }
                val keptIds = _messages.value.mapTo(mutableSetOf()) { it.id }
                retainStreamFlushStates(keptIds)
                if (_streamingById.value.isNotEmpty()) {
                    _streamingById.value = _streamingById.value.filterKeys { it in keptIds }
                }

                // Rebuild agentHistory from the trimmed DB state.
                agentHistory.clear()
                toolLoopDetector.reset()
                for (entity in chatRepository.loadMessages(sid)) {
                    // [T-android-error-persist-current-turn] Carriers never reach the model.
                    if (ChatRepository.isEmptyAssistantCarrier(entity.role, entity.partsJson)) continue
                    agentHistory.add(entity.toLLMMessage())
                }

                streamLaunched = runRerunStreamTail(initialProvider, "rerunFromToolBlock")
            } finally {
                if (!streamLaunched) {
                    AppLogger.info(TAG_STREAM, "rerunFromToolBlock _isStreaming=false (setup aborted)")
                    _isStreaming.value = false
                }
            }
        }
        return true
    }

    /**
     * Retry from a specific user message: truncate all messages after it
     * (including the assistant response), rebuild agent history, and resend.
     * Mirrors iOS's edit/retry behavior — no duplicate user messages.
     */
    fun retryFromMessage(messageId: String) {
        if (_isStreaming.value) return
        // [T-android-mute-reset-on-drain] Retry is new work, as on iOS.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        _canResume.value = false
        val messages = _messages.value
        val index = messages.indexOfFirst { it.id == messageId }
        if (index < 0) return
        val message = messages[index]
        // [T-android-tool-autoscroll] Start-of-turn snap — see resume().
        _forceScrollToBottom.tryEmit(Unit)
        if (message.role != "user" || message.content.isBlank()) return

        val initialProvider = currentProvider
        if (initialProvider == null) {
            _error.value = "No provider configured"
            return
        }
        val provider: LLMProvider = initialProvider
        _error.value = null

        // T149: snapshot messages about to be truncated so we can revoke any
        // memory_write tool blocks they contain. Without this, a retry leaves
        // the on-disk daily log with entries the user has just rewound past.
        // [T-android-bubble-anchor-drain] Keep through the LAST bubble of a
        // merged queue batch: they share one row, and retry keeps that row.
        val keepThrough = BubbleRowLocator.groupSpan(messages, index).last
        val deletedMessages = messages.subList(keepThrough + 1, messages.size).toList()

        // Truncate UI messages: keep up to and including this user message.
        // T189: if the retried bubble was still in the queued state (manual
        // retry of a queued message before resumeQueueAfterCancel's grace
        // window — or fallback when auto-resume is disabled), flip it out of
        // queued visuals and drop its queue entry so the upcoming send
        // doesn't double up against a later auto-drain.
        val retainedHead = messages.subList(0, keepThrough + 1).map { m ->
            if (m.id == messageId && m.isQueued) {
                m.queuedPromptId?.let { pid ->
                    _promptQueue.value = _promptQueue.value.filterNot { it.id == pid }
                }
                m.copy(isQueued = false, queuedPromptId = null)
            } else m
        }
        _messages.value = retainedHead
        // T-streaming-side-channel: scrub stream deltas pointing at
        // messages we just truncated so they can't resurface later.
        val keptIds = retainedHead.mapTo(mutableSetOf()) { it.id }
        retainStreamFlushStates(keptIds)
        if (_streamingById.value.isNotEmpty()) {
            _streamingById.value = _streamingById.value.filterKeys { it in keptIds }
        }

        revokeMemoryWritesInDeletedMessages(deletedMessages)

        // T145: claim the streaming flag SYNCHRONOUSLY so a rapid second tap
        // (or any concurrent send/retry attempt) is rejected by the entry
        // guard. Previously this was set inside the suspended outer launch,
        // leaving a multi-second window during DB cleanup + OAuth refresh
        // where two retries could slip through and spawn duplicate streamJobs.
        // The orphaned first job's `_isStreaming = false` at completion would
        // then flip the UI to "stopped" while the second job was still running.
        AppLogger.info(TAG_STREAM, "retry _isStreaming=true (sync, sid=$activeSessionId)")
        _isStreaming.value = true

        viewModelScope.launch {
            // If setup throws before the inner streamJob is launched, the
            // streaming flag would be stuck true forever. Reset on the
            // unhappy paths; happy path resets in the streamJob's tail.
            var streamLaunched = false
            try {
            val sid = realSessionId.takeIf { it.isNotEmpty() } ?: sessionId

            // [T-android-bubble-anchor] Keep the retried bubble's own row and
            // cut everything after it. Found by id, not by counting visible
            // user rows - see BubbleRowLocator for the skews counting hit.
            val located = BubbleRowLocator.locateUserRow(messages, index, chatRepository.loadMessages(sid))
            logBubbleAnchor("retry", messageId, located)
            val cutoffSortOrder = BubbleRowLocator.cutoffFor(located, keepBubble = true)
            if (cutoffSortOrder >= 0) {
                chatRepository.deleteMessagesAfter(sid, cutoffSortOrder)
            }

            // Rebuild agentHistory from remaining DB messages
            agentHistory.clear()
            toolLoopDetector.reset()
            val remaining = chatRepository.loadMessages(sid)
            for (entity in remaining) {
                // [T-android-error-persist-current-turn] Carriers never reach the model.
                if (ChatRepository.isEmptyAssistantCarrier(entity.role, entity.partsJson)) continue
                agentHistory.add(entity.toLLMMessage())
            }

            streamLaunched = runRerunStreamTail(provider, "retryFromMessage")
            } finally {
                if (!streamLaunched) {
                    AppLogger.info(TAG_STREAM, "retry _isStreaming=false (setup aborted)")
                    _isStreaming.value = false
                }
            }
        }
    }

    /**
     * [T-android-delete-from-here] Delete [messageId] and every message after
     * it, leaving the conversation as it stood immediately before that turn.
     * Mirrors iOS `6717c0ab0`.
     *
     * Deliberately close to — but not the same as — [retryFromMessage]. Both
     * rewind the conversation to a point and share its anchoring: the
     * target's persisted row is found by id through [BubbleRowLocator]
     * ([T-android-bubble-anchor]), so synthetic rows with no bubble and
     * bubbles with no text part cannot shift the cut.
     *
     * The one deliberate difference is the cut point: retry keeps the target
     * user message and re-sends it, so it cuts at `sortOrder + 1`. Delete From
     * Here removes the target too, so it cuts at `sortOrder`. Off-by-one in
     * either direction is silent and destructive — one strands the message the
     * user asked to delete, the other eats the preceding turn.
     *
     * No stream is started and `_isStreaming` is never claimed: this is a pure
     * truncation. It is still refused while a turn is in flight, because
     * deleting rows out from under a live agent loop would leave
     * [agentHistory] describing messages that no longer exist.
     */
    fun deleteFromMessage(messageId: String) {
        if (_isStreaming.value) return
        _canResume.value = false
        val messages = _messages.value
        val index = messages.indexOfFirst { it.id == messageId }
        if (index < 0) return

        // [T-android-bubble-anchor-drain] A user bubble from a merged queue
        // batch takes its siblings with it: they share the row being deleted.
        // An assistant target keeps the user row, so it cuts at itself.
        val cutFrom = BubbleRowLocator.groupSpan(messages, index).first

        // Snapshot what's about to go so any memory_write tool blocks inside
        // can be revoked — otherwise the on-disk daily log keeps entries from
        // messages the user just deleted.
        val deletedMessages = messages.subList(cutFrom, messages.size).toList()

        // Truncate the UI to everything BEFORE the target message, and drop
        // any queued prompts that belonged to the deleted range so a later
        // auto-drain can't resurrect them.
        val retainedHead = messages.subList(0, cutFrom)
        for (m in deletedMessages) {
            m.queuedPromptId?.let { pid ->
                _promptQueue.value = _promptQueue.value.filterNot { it.id == pid }
            }
        }
        _messages.value = retainedHead

        // Scrub stream deltas pointing at truncated messages so they can't
        // resurface into a row that no longer exists.
        val keptIds = retainedHead.mapTo(mutableSetOf()) { it.id }
        retainStreamFlushStates(keptIds)
        if (_streamingById.value.isNotEmpty()) {
            _streamingById.value = _streamingById.value.filterKeys { it in keptIds }
        }

        revokeMemoryWritesInDeletedMessages(deletedMessages)

        val sid = activeSessionId ?: return
        viewModelScope.launch {
            val target = messages[index]
            val cutoffSortOrder = resolveDeleteCutoffSortOrder(sid, messages, index, target)
            if (cutoffSortOrder >= 0) {
                chatRepository.deleteMessagesAfter(sid, cutoffSortOrder)
            }

            // Rebuild agentHistory from what survived, so the next turn is
            // built on the truncated conversation rather than a stale list.
            agentHistory.clear()
            toolLoopDetector.reset()
            val remaining = chatRepository.loadMessages(sid)
            for (entity in remaining) {
                // [T-android-error-persist-current-turn] Carriers never reach the model.
                if (ChatRepository.isEmptyAssistantCarrier(entity.role, entity.partsJson)) continue
                agentHistory.add(entity.toLLMMessage())
            }
            // Refresh the session's last-message preview; otherwise the
            // session list keeps quoting a message that no longer exists.
            // An empty remainder clears it rather than leaving the stale text.
            runCatching {
                chatRepository.updateSessionPreview(sid, remaining.lastOrNull()?.partsJson ?: "[]")
            }
            AppLogger.info(
                TAG,
                "deleteFromMessage: cut at sortOrder=$cutoffSortOrder, " +
                    "${deletedMessages.size} message(s) removed, ${remaining.size} remain",
            )
        }
    }

    /**
     * [T-android-bubble-anchor] One line per anchored cut, no message text.
     * ORDINAL and NONE mean the bubble had no persisted row (a queued
     * placeholder) and the old counting rule was used, which is the one path
     * that can still cut in the wrong place.
     */
    private fun logBubbleAnchor(op: String, bubbleId: String, located: BubbleRowLocator.Located) {
        val line = "[BubbleAnchor] op=$op bubble=${bubbleId.take(8)} via=${located.via} " +
            "row=${located.row?.id?.take(8) ?: "-"} sortOrder=${located.row?.sortOrder ?: -1}"
        if (located.via == BubbleRowLocator.Via.LINKED) AppLogger.info(TAG, line) else AppLogger.warning(TAG, line)
    }

    /**
     * [T-android-delete-from-here] Resolve the DB `sort_order` to cut at so
     * that [index] and everything after it is removed.
     *
     * [T-android-bubble-anchor] The row is found by the bubble's id
     * ([BubbleRowLocator]), not by counting visible user rows: the chat and
     * the persisted rows are not 1:1 (synthetic `<system-reminder>` rows have
     * no bubble; an image-only turn has a bubble but no text part), and the
     * count went wrong wherever they differed.
     *
     * When the target is an ASSISTANT message the cut is anchored to the user
     * turn it belongs to: we find the last user bubble at or before [index],
     * cut just after its row, and thereby drop the assistant reply and
     * everything following. Returns -1 when no anchor can be resolved, which
     * the caller treats as "leave the DB alone".
     */
    private suspend fun resolveDeleteCutoffSortOrder(
        sid: String,
        messages: List<ChatMessage>,
        index: Int,
        target: ChatMessage,
    ): Int {
        // [T-android-bubble-anchor] A user target is cut AT its own row. An
        // assistant target anchors to the user turn it answers - the last
        // user bubble at or before it - and is cut just AFTER that row,
        // keeping the question and removing the reply onward. Rows are found
        // by id; see BubbleRowLocator.
        val anchorIdx = if (target.role == "user") index
        else messages.subList(0, index + 1).indexOfLast { it.role == "user" }
        // No user turn at or before the target (e.g. deleting from a leading
        // assistant/system row): everything goes.
        if (anchorIdx < 0) return 0
        val located = BubbleRowLocator.locateUserRow(messages, anchorIdx, chatRepository.loadMessages(sid))
        logBubbleAnchor("delete", messages[anchorIdx].id, located)
        return BubbleRowLocator.cutoffFor(located, keepBubble = target.role != "user")
    }

    /**
     * [T-android-rerun-from-tool-block-position] Shared streaming tail used by
     * both [retryFromMessage] and [rerunFromToolBlock]: refresh the OAuth
     * token if needed, build the (OAuth-prefixed) system prompt, and launch
     * the agent-loop stream job. Callers must have already (a) claimed
     * `_isStreaming = true` synchronously, (b) truncated UI + DB to the desired
     * re-entry point, and (c) rebuilt [agentHistory]. Returns true once the
     * stream job is launched (the caller's outer `finally` resets
     * `_isStreaming` only when this returns false / throws first).
     */
    private suspend fun runRerunStreamTail(
        initialProvider: LLMProvider,
        label: String,
    ): Boolean {
        var provider = initialProvider
        // Refresh OAuth token if needed
        if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
            try {
                val activeEntryId = _activeEntryId.value
                val entry = activeEntryId?.let { id -> providerRepository.config.value.modelEntries.find { it.id == id } }
                val instance = entry?.let { e -> providerRepository.config.value.instances.find { it.id == e.providerInstanceId } }
                if (instance != null) {
                    val manager = com.openminis.app.auth.OAuthManager.forInstance(context, instance)
                    val freshToken = manager?.validAccessToken()
                    if (freshToken != null) {
                        val storedKey = providerRepository.loadApiKey(instance.id)
                        if (freshToken != storedKey) {
                            providerRepository.saveApiKey(instance.id, freshToken)
                            provider = com.openminis.app.provider.ProviderFactory.create(
                                instance, freshToken, currentModel ?: provider.model, context,
                                sessionId = activeSessionId,
                                // [T-android-model-custom-params] Carry the
                                // overrides across a token-refresh rebuild. No
                                // entry is in scope here, but the provider being
                                // replaced already holds them — without this a
                                // refresh would silently drop the user's
                                // temperature/headers mid-conversation.
                                overrides = (provider as? com.openminis.app.provider.openai.OpenAIProvider)
                                    ?.modelOverrides,
                            )
                            currentProvider = provider
                        }
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "OAuth token refresh failed: ${e.message}")
            }
        }

        decideUserAskExposureForRun(interactive = true)  // [T-port-user-ask]
        val baseSystemPrompt = buildSystemPrompt()
        val systemPrompt = if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
            val prefix = com.openminis.app.auth.ClaudeOAuthManager.ANTHROPIC_OAUTH_IDENTIFIER_PROMPT
            if (baseSystemPrompt?.startsWith(prefix) == true) baseSystemPrompt
            else "$prefix\n\n${baseSystemPrompt ?: ""}"
        } else baseSystemPrompt

        // _isStreaming was already set synchronously by the caller.
        val launchedProvider = provider
        // [T-new-limits] A sub agent child never takes a session slot (see
        // sendMessage); captured once so acquire and release always pair.
        val holdsSlot = helperConfig == null
        streamJob = viewModelScope.launch(Dispatchers.IO) {
            AppLogger.info(TAG_STREAM, "$label streamJob ENTER sid=$activeSessionId")
            try {
                if (holdsSlot) SessionConcurrencyManager.acquireSlot(activeSessionId)
                AppLogger.debug(TAG_STREAM, "$label streamJob slot acquired")
                SessionActivityTracker.setActive(
                    activeSessionId,
                    onStop = { cancelStream() },
                    // [T-android-overlay-multitask] The capsule names the task
                    // rather than the assistant, so it needs this session's title.
                    sessionTitle = overlaySessionTitle(),
                )
                val activeFallbackStrategy = run {
                    val groupId = _selectedGroupId.value
                    groupId?.let { providerRepository.config.value.modelGroups.find { g -> g.id == it }?.fallbackStrategy }
                        ?: com.openminis.app.data.model.FallbackStrategy.default
                }
                val fallbackProviders = buildFallbackProviders(launchedProvider)
                try {
                    AppLogger.info(TAG_STREAM, "$label runAgentLoop CALL")
                    // [stop-diag] Mute state as the re-run's loop starts.
                    AppLogger.info(
                        TAG_STREAM,
                        "[stop-diag] $label entering runAgentLoop sid=$activeSessionId " +
                            "muted=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot().contains(activeSessionId)} mutedSet=${com.openminis.app.agent.jobs.AgentJobRegistry.mutedSnapshot()} " +
                            "isStreaming=${_isStreaming.value} canResume=${_canResume.value}",
                    )
                    runAgentLoop(
                        provider = launchedProvider,
                        systemPrompt = systemPrompt,
                        fallbackProviders = fallbackProviders,
                        fallbackStrategy = activeFallbackStrategy,
                    )
                    AppLogger.info(TAG_STREAM, "$label runAgentLoop RETURN normal")
                } catch (e: CancellationException) {
                    AppLogger.info(TAG_STREAM, "$label runAgentLoop CANCELLED")
                    Log.d(TAG, "Agent loop cancelled")
                } catch (e: Exception) {
                    AppLogger.error(TAG_STREAM, "$label runAgentLoop EXCEPTION ${e.javaClass.simpleName}: ${e.message}")
                    Log.e(TAG, "Agent loop error ($label)", e)
                    setInlineError(e.message ?: "Unknown error")
                    // T298: flag the upcoming setInactive() so the
                    // background completion notifier renders the ❌
                    // variant instead of a clean success.
                    SessionActivityTracker.markStreamError(activeSessionId)
                } finally {
                    AppLogger.info(TAG_STREAM, "$label streamJob FINALLY enter")
                    // [T-android-overlay-reply-status-34599] Surface
                    // the assistant's most recent reply text to the
                    // overlay BEFORE setInactive so the post-completion
                    // overlay state (no-running, has-outcome) carries a
                    // non-null excerpt. Reading _messages here is safe:
                    // we're in the finally block of the agent loop and
                    // the stream has already flushed its last delta.
                    publishOverlayReplyExcerpt(activeSessionId)
                    markRunOutcomeForNotification(activeSessionId)
                    SessionActivityTracker.setInactive(activeSessionId)
                    if (holdsSlot) SessionConcurrencyManager.releaseSlot(activeSessionId)
                    AppLogger.info(TAG_STREAM, "$label streamJob FINALLY exit")
                }
            } catch (e: CancellationException) {
                AppLogger.info(TAG_STREAM, "$label streamJob CANCELLED waiting for slot")
                Log.d(TAG, "Cancelled while waiting for concurrency slot")
            }
            // [T-android-stale-streamjob-clears-isstreaming] Only the current
            // streamJob is allowed to flip _isStreaming false. An orphaned
            // earlier job (cancelled but its finally still draining downstream
            // I/O) reaching this tail AFTER a fresh send/resume/retry has
            // already taken over would otherwise hide the Stop button while
            // the new turn is still streaming. See `var streamJob` KDoc and
            // Field log 2026-06-12 (20:22:26 / 20:23:25).
            if (streamJob === coroutineContext[Job]) {
                AppLogger.info(TAG_STREAM, "$label _isStreaming=false (about to set)")
                _isStreaming.value = false
            } else {
                AppLogger.info(TAG_STREAM, "$label _isStreaming SKIPPED (stale job; current=${streamJob?.hashCode()} this=${coroutineContext[Job]?.hashCode()})")
            }
            AppLogger.info(TAG_STREAM, "$label streamJob EXIT")
        }
        return true
    }

    /**
     * T187: enter edit mode for [messageId]. Returns the cleaned text the
     * caller should drop into the composer (with any
     * `<user-attached-files>` XML stripped), or null when the message
     * cannot be edited (streaming in progress, message missing, or not
     * a user turn). Setting `_editingMessageId` is what flips the
     * composer into edit-mode UI; the next sendMessage call sees the
     * non-null id and truncates the conversation from that point.
     * Mirrors iOS AIChatViewModel.editMessage(_:) (L2468).
     */
    fun editMessage(messageId: String): String? {
        if (_isStreaming.value) return null
        val msg = _messages.value.firstOrNull { it.id == messageId } ?: return null
        if (msg.role != "user") return null
        var text = msg.content
        val startIdx = text.indexOf("<user-attached-files>")
        if (startIdx >= 0) {
            val endTag = "</user-attached-files>"
            val endIdx = text.indexOf(endTag, startIdx)
            text = if (endIdx >= 0) {
                (text.substring(0, startIdx) + text.substring(endIdx + endTag.length)).trim()
            } else {
                text.substring(0, startIdx).trim()
            }
        }
        // [T-android-edit-loses-attachments] Restore the message's attachments
        // into the composer alongside its text.
        //
        // Without this, editing a message that carried an image silently
        // dropped it: the composer showed only the text, and re-sending
        // produced a turn the model could no longer see the picture in. The
        // XML strip above is what makes the loss invisible — the
        // `<user-attached-files>` block naming the files is removed from the
        // text, so nothing on screen hints that anything was attached.
        //
        // iOS has done this since AIChatViewModel.editMessage (L3891-3920);
        // this side only ever returned the text. Android needs no copy step,
        // unlike iOS: `imageUris`/`attachmentUris` on a restored message
        // already point at files inside the app's own media store (see the
        // `mediaRef` branch of loadSessionMessages, which resolves them
        // against mediaStore.mediaBaseDir and skips any that no longer
        // exist), and that is exactly what the send path re-reads.
        //
        // Ordering matches ChatMessage's own convention — images first, then
        // files — so the composer's preview row shows them the same way the
        // sent bubble did. Names come from `attachmentNames`, which is built
        // image-first to align with these two lists; it is indexed
        // defensively anyway, since a row persisted by an older build could
        // be short.
        val restored = mutableListOf<InputAttachment>()
        msg.imageUris.forEachIndexed { i, uri ->
            val name = msg.attachmentNames.getOrNull(i) ?: uri.lastPathSegment ?: "image"
            restored.add(
                InputAttachment(
                    fileName = name,
                    uri = uri,
                    mimeType = guessMimeType(name, fallback = "image/*"),
                    kind = InputAttachment.Kind.IMAGE,
                ),
            )
        }
        msg.attachmentUris.forEachIndexed { i, uri ->
            // The non-image names occupy the suffix of attachmentNames, after
            // the imageUris-many image entries.
            val name = msg.attachmentNames.getOrNull(msg.imageUris.size + i)
                ?: uri.lastPathSegment ?: "file"
            restored.add(
                InputAttachment(
                    fileName = name,
                    uri = uri,
                    mimeType = guessMimeType(name, fallback = "application/octet-stream"),
                    kind = InputAttachment.Kind.DOCUMENT,
                ),
            )
        }
        // Replace rather than append: edit mode reloads a specific message, so
        // whatever the composer held was a different draft. Assigning even when
        // empty keeps that true for a message that genuinely had no files.
        _attachments.value = restored

        _editingMessageId.value = messageId
        AppLogger.info(
            TAG_STREAM,
            "✏️ editMessage id=${messageId.take(8)} text=${text.length}ch " +
                "attachments=${restored.size}",
        )
        return text
    }

    /**
     * [T-android-edit-attachments] Best-effort MIME for a restored attachment,
     * derived from its file extension.
     *
     * The exact type only has to be good enough for the composer chip and the
     * send path's image/non-image split; the kind is already decided by which
     * list the URI came out of, so a miss here cannot misroute an attachment.
     */
    private fun guessMimeType(fileName: String, fallback: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        if (ext.isEmpty()) return fallback
        return android.webkit.MimeTypeMap.getSingleton()
            .getMimeTypeFromExtension(ext) ?: fallback
    }

    /**
     * T187: leave edit mode without sending. Just clears the id flag —
     * caller (ChatScreen) is responsible for clearing inputText. iOS
     * parity: AIChatViewModel.cancelEdit (L2522).
     */
    fun cancelEdit() {
        if (_editingMessageId.value != null) {
            AppLogger.info(TAG_STREAM, "✏️ cancelEdit")
            // [T-android-edit-loses-attachments] Drop the attachments
            // editMessage restored, mirroring how the caller clears the text.
            //
            // Symmetry with editMessage is the whole point: it REPLACES the
            // composer's attachments with the edited message's, so leaving
            // them behind on cancel would strand files the user never picked
            // in a composer they thought they had backed out of — and the next
            // ordinary send would silently attach them.
            //
            // Guarded by the same non-null check as the log so a stray call
            // outside edit mode cannot wipe a draft's real attachments.
            _attachments.value = emptyList()
        }
        _editingMessageId.value = null
    }

    /**
     * T187: drop the message at [messageId] *and* every later message
     * (in UI, in agentHistory, and on disk) so the new sendMessage()
     * call below this can persist the edited text as a fresh user
     * turn at the same position. Reuses the cutoff-search machinery
     * from retryFromMessage but offsets by `entity.sortOrder` (not
     * +1) — retry preserves the original turn, edit replaces it.
     */
    private suspend fun truncateBeforeEdit(messageId: String) {
        val messages = _messages.value
        val index = messages.indexOfFirst { it.id == messageId }
        if (index < 0) return

        // [T-android-bubble-anchor-drain] Remove from the FIRST bubble of a
        // merged queue batch: the edit removes the batch's shared row, so its
        // sibling bubbles must go with it.
        val cutFrom = BubbleRowLocator.groupSpan(messages, index).first
        val deletedMessages = messages.subList(cutFrom, messages.size).toList()
        // [T-android-uimessages-sublist-cme] Defensive: without `.toList()` this
        // stores a live subList VIEW as `_messages.value`.
        //
        // Reproduced on device with this `.toList()` reverted (Pixel 4a): the
        // truncation ran (8 messages → 4) and a further message was sent, and it
        // did NOT crash — the next `+` copies the view into a plain ArrayList
        // before anything can invalidate it. So this line is hardening, not the
        // proven cause of the reported CME. See the long note on `uiMessages`.
        // (`deletedMessages` above already copies; this line did not.)
        val kept = messages.subList(0, cutFrom).toList()
        _messages.value = kept
        if (_streamingById.value.isNotEmpty()) {
            val keptIds = kept.mapTo(mutableSetOf()) { it.id }
            retainStreamFlushStates(keptIds)
            _streamingById.value = _streamingById.value.filterKeys { it in keptIds }
        }
        revokeMemoryWritesInDeletedMessages(deletedMessages)

        val sid = realSessionId.takeIf { it.isNotEmpty() } ?: sessionId
        // [T-android-bubble-anchor] Edit = delete from here + an ordinary
        // send, so the edited row itself goes: cut AT it. Found by id, not by
        // counting visible user rows. Counting could run off the end (an
        // image-only turn earlier in the chat is a bubble with no text part),
        // leave the pre-edit row in place, and send the edited text after it,
        // so the model still read the old message. See BubbleRowLocator.
        val located = BubbleRowLocator.locateUserRow(messages, index, chatRepository.loadMessages(sid))
        logBubbleAnchor("edit", messageId, located)
        val cutoffSortOrder = BubbleRowLocator.cutoffFor(located, keepBubble = false)
        if (cutoffSortOrder >= 0) {
            chatRepository.deleteMessagesAfter(sid, cutoffSortOrder)
        }
        agentHistory.clear()
        toolLoopDetector.reset()
        val remaining = chatRepository.loadMessages(sid)
        for (entity in remaining) {
            // [T-android-error-persist-current-turn] Carriers never reach the model.
            if (ChatRepository.isEmptyAssistantCarrier(entity.role, entity.partsJson)) continue
            agentHistory.add(entity.toLLMMessage())
        }
        AppLogger.info(
            TAG_STREAM,
            "✏️ truncateBeforeEdit cutoffSortOrder=$cutoffSortOrder remaining=${remaining.size}"
        )
    }

    /**
     * Enqueue a prompt to be injected into the currently running agent loop.
     * The message appears immediately in the chat with isQueued=true; when the
     * current agent loop finishes, drainQueuedPrompts() consumes the queue.
     * Mirrors iOS AIChatViewModel.enqueuePrompt().
     */
    fun enqueuePrompt(
        text: String,
        origin: QueuedPromptOrigin = QueuedPromptOrigin.USER,
        // [T-scheduled-tool-prefill] Runs as the first turn of whichever loop
        // eventually carries this prompt (drain or mid-loop injection).
        prefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList(),
        // [T-user-ask-deferred] False for the answer to a deferred card: it is
        // queued as USER (not gentle) but takes no staged files and closes no
        // other question.
        ownsComposer: Boolean = origin == QueuedPromptOrigin.USER,
        // [T-headless-own-attachments] A prompt that does not own the composer
        // brings its own files (a CLI / RPC prompt with attachments).
        ownAttachments: List<InputAttachment> = emptyList(),
    ) {
        val trimmed = text.trim()
        // [T-p2-gentle-injection] Only a USER prompt owns the composer's staged
        // attachments. A programmatic prompt arriving while the user has files
        // staged must not walk off with them (and must not clear them below).
        val pendingAttachments = PromptAttachments.of(ownsComposer, ownAttachments, _attachments.value)
        if ((trimmed.isBlank() && pendingAttachments.isEmpty()) || !_isStreaming.value) return
        // [T-port-user-ask] A new message from the user while a question waits
        // answers it in their own words: the card closes as replaced, the tool
        // call returns `dismissed`, and this message becomes the next turn.
        if (ownsComposer) {
            com.openminis.app.agent.userask.UserAskCenter.dismissPending(
                activeSessionId, com.openminis.app.agent.userask.UserAskDismissReason.SUPERSEDED_BY_USER_MESSAGE,
            )
        }
        // [T-android-image-input-preflight] Same gate as sendMessage: a queued
        // prompt drains against the same model, so an image the model cannot
        // take would fail just as surely a turn later.

        val prompt = QueuedPrompt(
            id = "queued_${System.currentTimeMillis()}_${(Math.random() * 1_000_000).toInt()}",
            text = trimmed,
            attachments = pendingAttachments,
            origin = origin,
            prefill = prefill,
            // [T-scheduled-preemptive-insert] Recognise a scheduled fire by its
            // envelope, and only when it did not come from the composer.
            scheduledTaskId = if (origin == QueuedPromptOrigin.PROGRAMMATIC) {
                com.openminis.app.scheduled.ScheduledTaskMarker.parse(trimmed)?.taskId
            } else null,
        )
        // [T-scheduled-preemptive-insert] A newer undelivered fire of the same
        // task replaces the older one (queue entry and its dashed bubble).
        prompt.scheduledTaskId?.let { taskId ->
            val superseded = QueuedPromptBatching.supersededBy(_promptQueue.value, taskId).toSet()
            if (superseded.isNotEmpty()) {
                _promptQueue.value = _promptQueue.value.filterNot { it.id in superseded }
                _messages.value = _messages.value.filterNot { it.queuedPromptId in superseded }
                Log.i(TAG, "Scheduled task $taskId fired again before delivery — replaced ${superseded.size} older queued fire(s)")
            }
        }
        _promptQueue.value = _promptQueue.value + prompt

        val attachmentNames = pendingAttachments.map { it.fileName }
        val imageUris = pendingAttachments.filter { it.isImage }.map { it.uri }
        val attachmentUris = pendingAttachments.filterNot { it.isImage }.map { it.uri }
        val chatMsg = ChatMessage(
            id = "queued_msg_${prompt.id}",
            role = "user",
            content = userBubbleText(trimmed),
            imageUris = imageUris,
            attachmentNames = attachmentNames,
            attachmentUris = attachmentUris,
            isQueued = true,
            queuedPromptId = prompt.id,
        )
        _messages.value = _messages.value + chatMsg
        if (PromptAttachments.clearsComposer(ownsComposer)) clearAttachments()
        Log.i(TAG, "Enqueued prompt (${trimmed.length}ch, ${pendingAttachments.size} attachments, origin=$origin), queue=${_promptQueue.value.size}")
    }

    /** Remove a queued prompt and its chat message by prompt id. */
    fun removeQueuedPrompt(promptId: String) {
        _promptQueue.value = _promptQueue.value.filterNot { it.id == promptId }
        _messages.value = _messages.value.filterNot { it.queuedPromptId == promptId }
    }

    /** Withdraw a queued message before it gets injected into the agent loop. */
    fun withdrawQueuedMessage(messageId: String) {
        val msg = _messages.value.firstOrNull { it.id == messageId } ?: return
        if (!msg.isQueued) return
        val pid = msg.queuedPromptId ?: return
        _promptQueue.value = _promptQueue.value.filterNot { it.id == pid }
        _messages.value = _messages.value.filterNot { it.id == messageId }
        Log.i(TAG, "Withdrew queued message, queue=${_promptQueue.value.size}")
    }

    /**
     * [T-android-queued-message-interrupt-on-toolclose] Mid-tool-loop
     * interrupt: take everything in [_promptQueue] right now, finalize the
     * just-finished assistant bubble in the UI, persist a fresh user
     * message carrying the queued text + attachments (plus, in agentHistory
     * only, a <system-reminder> note that the user interrupted a task —
     * [T-bridge-to-reminder], formerly an assistant "bridge" entry), and spawn
     * a new assistant placeholder for the next iteration's response.
     *
     * Returns an [InjectedTurn] carrying the new assistantId (which the
     * caller swaps into its loop-scope `assistantId` before `continue`-ing
     * the agent loop), or `null` if every queued prompt was empty after
     * attachment processing (caller falls through to a normal next-turn
     * dispatch in that case).
     *
     * Mirrors iOS `injectQueuedPromptsAsNewTurn`
     * (AIChatViewModel+PromptQueue.swift). Like the old bridge, the note is
     * not persisted on Android; iOS keeps it in the stored row, stripped
     * from display.
     */
    /**
     * [T-scheduled-preemptive-insert] [envelopeText] rewritten as a mid-loop
     * insertion; unchanged if it is not a scheduled envelope.
     */
    private fun insertedScheduledEnvelope(envelopeText: String): String =
        com.openminis.app.scheduled.ScheduledTaskMarker.parse(envelopeText)
            ?.copy(insertedMidTask = true)?.xml
            ?: envelopeText

    internal data class InjectedTurn(
        val newAssistantId: String,
        /** [T-scheduled-tool-prefill] Prefills of the injected prompts; the
         *  loop runs them as its next turn instead of asking the model. */
        val prefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList(),
    )

    internal suspend fun injectQueuedPromptsAsNewTurn(
        finishedAssistantId: String,
        finishedAccumulatedText: String,
        finishedAllToolBlocks: List<AssistantBlock>,
        // [T-scheduled-preemptive-insert] The prompts to inject, chosen by
        // QueuedPromptBatching.nextInsertBatch: either one scheduled fire, or
        // the user follow-up(s) merged with the other non-scheduled prompts.
        // Anything not in the batch stays queued.
        batch: List<QueuedPrompt>,
    ): InjectedTurn? {
        // [T-android-mute-reset-on-drain] The injected prompt starts a new turn
        // inside this loop; a sub-agent stop's mute was for the turn before it.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        if (batch.isEmpty()) return null
        val queued = batch
        // A scheduled fire travels alone (see nextInsertBatch), so the batch
        // is either exactly one of those or has none.
        val scheduledInsert = queued.size == 1 && queued[0].isScheduledFire
        // [T-loop-reminder-scheduled-exempt] A queued fire slipped in at a tool
        // boundary: exempt its poll now that it is about to run.
        if (scheduledInsert) toolLoopDetector.exemptNextCallForScheduledFire()
        // [T-queue-dequeue-after-persist] The prompts stay ON the queue until
        // their user row is persisted (see the dequeue after appendMessage
        // below). This used to empty the queue here, ahead of four suspension
        // points; a Stop inside that window made cancelStream find an empty
        // queue, so resumeQueueAfterCancel never ran and the message was
        // neither sent nor saved (its dashed bubble vanished on reopen).

        // [T-android-queued-message-duplicated-on-inject] REMOVE the queued
        // placeholder bubbles (the ones enqueuePrompt added with
        // id="queued_msg_…") for the prompts we're injecting. Step (c) below
        // appends a single combined user bubble (id=userEntity.id) for the same
        // text — so flipping isQueued=false and KEEPING the placeholders (the
        // old behaviour) rendered the message TWICE: once as the un-queued
        // placeholder, once as the injected bubble. drainQueuedPrompts reuses
        // its placeholders and never re-appends, so it didn't dupe; this mid-
        // loop inject path appends a fresh bubble, so the placeholders must go.
        val queuedIds = queued.map { it.id }.toSet()
        // [T-android-midtask-msg-vanishes] Only the ID SET is captured here.
        //
        // This used to also snapshot `_messages.value` into `msgsAfterUnqueue`
        // and assign that snapshot back on Main ~100 lines below. Between the
        // two points this function suspends four times — ensureSession(),
        // prepareUserAttachments() (which copies attachments), buildPastedParts()
        // and chatRepository.appendMessage() (a DB write) — and that gap is
        // seconds wide in a real session (measured 4.8s in the reported repro).
        //
        // Anything appended to _messages during that gap was silently
        // overwritten by the stale snapshot: a read-modify-write race. The
        // user-visible symptom was the reported bug — you type a message while
        // a task is running, it IS accepted and IS persisted (the model even
        // answers it), but its bubble vanishes from the chat until you leave
        // the session and come back. enqueuePrompt() appends the queued bubble
        // to _messages immediately, so a message sent inside the window had its
        // bubble erased milliseconds later.
        //
        // Agent callbacks make the window easy to hit: they enqueue
        // PROGRAMMATIC prompts on the same queue, so in the repro log a user
        // prompt landed as queue=2 next to a 9070-char callback twice within
        // four minutes.
        //
        // The filter is now applied to the LIVE list at assignment time
        // (below), which is what drainQueuedPrompts already does
        // (`_messages.value.map { … }`) and why that path never showed the bug.

        // Build the combined user message from all queued prompts.
        val sid = ensureSession()
        val combinedAttachments = queued.flatMap { it.attachments }
        val prepared = prepareUserAttachments(combinedAttachments, sid)

        // [T-scheduled-preemptive-insert] A scheduled fire landing mid-loop
        // is re-wrapped as an INSERTED envelope, whose reminder tells the
        // model where this turn came from and to resume its plan after.
        // Persisted as such, so a reloaded session shows the model the
        // same thing it saw live.
        val queuedTurn = ChatAttachmentIngest.queuedTurn(
            queued.map { prompt -> if (scheduledInsert) insertedScheduledEnvelope(prompt.text) else prompt.text },
            prepared,
            ::visionPlaceholderFor,
        )
        val combinedParts = queuedTurn.parts

        // Guard: every queued prompt produced no content (no text, no
        // image). An empty user msg is a 400 from every provider. Skip —
        // the caller falls through to a normal next-turn dispatch so the
        // loop doesn't spin.
        if (combinedParts.isEmpty()) {
            AppLogger.warning(
                TAG_STREAM,
                "injectQueuedPromptsAsNewTurn: ${queued.size} queued prompt(s) produced no content, skipping",
            )
            _promptQueue.value = _promptQueue.value.filterNot { it.id in queuedIds }
            return null
        }

        // [T-bridge-to-reminder] No assistant bridge any more. The tail
        // before this call is user(tool_result); the queued message used to be
        // preceded by an assistant bridge so the provider would not merge the
        // two user rows (#579). That assistant line taught the model to write
        // it itself (iOS sid AA40533E). Now the note rides at the END of the
        // queued message as a <system-reminder> (agentHistory only, like the
        // bridge was): Anthropic merges the two user rows with the tool_result
        // first, OpenAI-style APIs send tool → user. A scheduled fire needs no
        // extra note: its inserted envelope already says to resume the task.

        // Persist the queued user message as its own DB row + append to
        // agentHistory so the next API call carries it.
        val userText = queuedTurn.text
        // [T-android-paste-mediaref] Queued prompts carry markers too.
        //
        // sendMessage hands off to enqueuePrompt whenever a turn is already
        // streaming, and it no longer expands markers before doing so — so
        // without this the queued row would persist a literal `[Pasted#3]` and
        // the model would receive the marker instead of the text.
        val queuedPaste = buildPastedParts(userText, sid)
        if (queuedPaste != null) {
            _pastedTexts.value = _pastedTexts.value.filterNot { it.id in queuedPaste.consumedIds }
        }
        val userPartsJson = buildUserPartsJson(
            userText,
            prepared.mediaRefPartsJson,
            prepared.attachedFilesXml,
            bodyPartsJson = queuedPaste?.partsJson,
        )
        val userEntity = chatRepository.appendMessage(sid, "user", userPartsJson)
        // [T-queue-dequeue-after-persist] Dequeue only now that the row exists,
        // with no suspension point in between. Filter by id rather than
        // emptying: a prompt enqueued during the window above stays queued.
        _promptQueue.value = _promptQueue.value.filterNot { it.id in queuedIds }
        agentHistory.add(
            ChatAttachmentIngest.queuedHistoryMessage(
                userText = userText,
                pastedModelText = queuedPaste?.modelText,
                imageParts = prepared.imageParts,
                combinedParts = combinedParts,
                // [T-bridge-to-reminder] The interrupt note, after the text.
                interruptReminder = if (scheduledInsert) null else ChatMessage.QUEUED_INTERRUPT_REMINDER_TEXT,
                dbMessageId = userEntity.id,
            ),
        )

        // Finalize the just-finished assistant bubble in the UI on Main:
        // (a) un-queue the queued chat bubbles, (b) flush the side-channel
        // delta into the canonical row and clear isStreaming /
        // isAwaitingModelResponse, then (c) append the freshly-created
        // queued user ChatMessage + a NEW empty assistant placeholder so
        // the next iteration's streaming writes target the new bubble.
        val newAssistantId = "assistant_${System.currentTimeMillis()}"
        withContext(Dispatchers.Main) {
            // (a) + (b) one emit: build the post-finalize list.
            // Filter the LIVE list, not a snapshot taken before the suspends —
            // see [T-android-midtask-msg-vanishes] above. Any bubble appended
            // while we were persisting (another enqueue, a system notice) is
            // preserved; only the placeholders we are replacing are removed.
            _messages.value = _messages.value.filterNot { m ->
                m.queuedPromptId != null && queuedIds.contains(m.queuedPromptId)
            }
            updateAssistantMessage(
                finishedAssistantId,
                finishedAccumulatedText,
                false,
                finishedAllToolBlocks,
                isAwaitingModelResponse = false,
            )
            // (c) — append the queued user bubble + the new assistant
            // placeholder. Mirrors sendMessage's user-bubble append shape so
            // attachments / images / file chips render the same.
            val queuedUserMsg = ChatMessage(
                id = userEntity.id,
                role = "user",
                content = userBubbleText(userText),
                imageUris = prepared.imageUris,
                attachmentNames = prepared.attachmentNames,
                attachmentUris = prepared.nonImageUris,
            )
            val nextAssistantMsg = ChatMessage(
                id = newAssistantId,
                role = "assistant",
                content = "",
                isStreaming = true,
                isAwaitingModelResponse = true,
                thinkingLevel = _thinkingLevel.value,
            )
            _messages.value = _messages.value + queuedUserMsg + nextAssistantMsg
            // Note: ChatScreen's `lastUserAppendMs` (the trailing-row
            // ScrollPin send-grace window) is updated reactively by
            // ChatScreen's `LaunchedEffect(messages.size)` user-send hook
            // when messages.size grows — appending the queuedUserMsg above
            // bumps the size, so the pin window opens just like a normal
            // send. No direct write needed from here (and we couldn't —
            // `lastUserAppendMs` lives in ChatScreen's composition scope).
        }

        AppLogger.info(
            TAG_STREAM,
            "injectQueuedPromptsAsNewTurn: injected ${queued.size} queued prompt(s) as new turn, " +
                "finishedId=$finishedAssistantId newId=$newAssistantId",
        )
        return InjectedTurn(newAssistantId, queued.flatMap { it.prefill })
    }

    /**
     * Drain queued prompts after an agent loop finishes. Each queued prompt is
     * appended to agentHistory, persisted, and re-runs the agent loop.
     * Mirrors iOS AIChatViewModel.drainQueuedPrompts().
     */
    internal suspend fun drainQueuedPrompts(
        provider: LLMProvider,
        systemPrompt: String?,
        fallbackProviders: List<FallbackCandidate>,
        fallbackStrategy: com.openminis.app.data.model.FallbackStrategy,
    ) {
        while (_promptQueue.value.isNotEmpty()) {
            // [T-android-mute-reset-on-drain] A drained batch is a new turn.
            // Stopping a sub agent mutes the parent's CURRENT turn (a sibling
            // that finishes afterwards must not re-wake it); the mute used to
            // be lifted only by the public sendMessage, so a prompt drained
            // after a Stop ran muted and any sub agent it started delivered
            // its result to nobody. iOS f1f4f23ba resets it here too.
            com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
            // [T-scheduled-preemptive-insert] One scheduled fire per round,
            // never merged; everything else merges as before.
            val queued = QueuedPromptBatching.nextDrainBatch(_promptQueue.value)
            // [T-loop-reminder-scheduled-exempt] A queued fire drained as its
            // own turn (fires travel alone): exempt its poll.
            if (queued.any { it.isScheduledFire }) toolLoopDetector.exemptNextCallForScheduledFire()
            // [T-queue-dequeue-after-persist] Same as injectQueuedPromptsAsNewTurn:
            // the prompts leave the queue (and their bubbles flip to "sent") only
            // after appendMessage below, so a Stop during the suspending persist
            // leaves them queued for cancelStream's resumeQueueAfterCancel instead
            // of losing them.
            Log.i(TAG, "📨[DRAIN] Draining ${queued.size} queued prompt(s): " +
                queued.joinToString(", ") { "${it.id}=\"${it.text.take(20)}...\"" })
            val queuedIds = queued.map { it.id }.toSet()

            // Build a combined user message (text + images from all queued prompts).
            // Persist as a single row.
            val sid = ensureSession()
            val combinedAttachments = queued.flatMap { it.attachments }
            val prepared = prepareUserAttachments(combinedAttachments, sid)

            // T132: same shape as sendMessage — caption(s) first, then for each
            // image emit "[attached image: <path>]" + ImageData, finally the
            // <user-attached-files> XML. Keeps caption adjacent to image and
            // lets the agent re-read the file via read_image.
            val queuedTurn = ChatAttachmentIngest.queuedTurn(queued.map { it.text }, prepared, ::visionPlaceholderFor)
            val combinedParts = queuedTurn.parts

            val userText = queuedTurn.text
            // [T-android-paste-mediaref] Same marker handling as the mid-loop
            // inject path above — see the note there for why queued prompts
            // need it at all.
            val drainPaste = buildPastedParts(userText, sid)
            if (drainPaste != null) {
                _pastedTexts.value =
                    _pastedTexts.value.filterNot { it.id in drainPaste.consumedIds }
            }
            val userPartsJson = buildUserPartsJson(
                userText,
                prepared.mediaRefPartsJson,
                prepared.attachedFilesXml,
                bodyPartsJson = drainPaste?.partsJson,
            )
            val drainedRow = chatRepository.appendMessage(sid, "user", userPartsJson)
            _promptQueue.value = _promptQueue.value.filterNot { it.id in queuedIds }
            // Flip isQueued=false on corresponding chat messages so they render as sent.
            // T189: also clear queuedPromptId so a later retry of this bubble
            // doesn't try to drop a phantom queue entry (and so the field state
            // matches what retryFromMessage's truncate path now produces).
            //
            // [T-android-bubble-anchor-drain] Link every drained bubble to the
            // ONE row the batch was persisted as. The bubbles keep their
            // placeholder ids ("queued_msg_…"), so without the link they were
            // unlinked and retry / delete / edit fell back to counting — and N
            // bubbles over one row is exactly the skew counting gets wrong
            // (editing the second of two merged prompts cut the NEXT turn and
            // left the merged row, old text included, in the model's context).
            _messages.value = _messages.value.map { m ->
                if (m.queuedPromptId != null && queuedIds.contains(m.queuedPromptId)) {
                    m.copy(isQueued = false, queuedPromptId = null, sourceDbIds = listOf(drainedRow.id))
                } else m
            }

            agentHistory.add(ChatAttachmentIngest.queuedHistoryMessage(
                userText = userText,
                pastedModelText = drainPaste?.modelText,
                imageParts = prepared.imageParts,
                combinedParts = combinedParts,
                interruptReminder = null,
                dbMessageId = null,
            ))

            try {
                runAgentLoop(
                    provider = provider,
                    systemPrompt = systemPrompt,
                    fallbackProviders = fallbackProviders,
                    fallbackStrategy = fallbackStrategy,
                    // [T-scheduled-tool-prefill] A queued scheduled prompt keeps
                    // its prefilled calls: they run as this loop's first turn.
                    prefill = queued.flatMap { it.prefill },
                )
            } catch (e: CancellationException) {
                Log.d(TAG, "Agent loop (queued-drain) cancelled")
                // Cancel mid-drain: cancelStream() will check _promptQueue
                // and call resumeQueueAfterCancel() if anything's still pending,
                // so just propagate.
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Agent loop (queued-drain) error", e)
                setInlineError(e.message ?: "Unknown error")
                break
            }
        }
    }

    /**
     * Provider instances edited in Settings since this view model last looked,
     * by id. [currentProvider] is built when the chat opens or a model is
     * picked and then reused turn after turn, so an edit made meanwhile -
     * switching the API format between Chat Completions and Responses, the
     * base URL, the User-Agent - never reached an open chat: its requests kept
     * going to the old endpoint until the provider was deleted and re-added
     * (moyan, 10-20: "model does not support /v1/chat/completions" after
     * switching to Responses). Filled by [watchProviderEdits] and, for a new
     * or removed API key, [providerKeyWatch]; consumed by
     * [rebuildProviderIfEdited] before a turn starts.
     */
    @Volatile private var pendingProviderEdits: Set<String> = emptySet()
    private var providerInstancesSeen: Map<String, com.openminis.app.data.model.ProviderInstance>? = null

    private fun watchProviderEdits(): kotlinx.coroutines.Job =
        viewModelScope.launch {
            providerRepository.config.collect { cfg ->
                val now = cfg.instances.associateBy { it.id }
                val before = providerInstancesSeen
                providerInstancesSeen = now
                if (before == null) return@collect
                val edited = editedProviderInstanceIds(before, now)
                if (edited.isNotEmpty()) pendingProviderEdits = pendingProviderEdits + edited
            }
        }

    private val providerEditWatch = watchProviderEdits()

    /** [FIX-261025-12] A saved / removed API key counts as an edit of its instance. */
    private val providerKeyWatch = viewModelScope.launch {
        com.openminis.app.data.repository.ProviderCredentialEdits.ids.collect { id ->
            pendingProviderEdits = pendingProviderEdits + id
        }
    }

    /**
     * Rebuild [currentProvider] from the active model entry when its provider
     * instance was edited since it was built. Called where a turn takes
     * [currentProvider] (send, retry, resume); never mid-stream.
     */
    private fun rebuildProviderIfEdited() {
        if (pendingProviderEdits.isEmpty() || _isStreaming.value) return
        val entryId = _activeEntryId.value ?: return
        val entry = providerRepository.config.value.modelEntries.find { it.id == entryId } ?: return
        val id = entry.providerInstanceId
        if (id !in pendingProviderEdits) return
        pendingProviderEdits = pendingProviderEdits - id
        val instance = providerRepository.instance(id) ?: return
        if (!providerRepository.hasAnyCredential(instance)) return
        val apiKey = providerRepository.usableApiKey(instance) ?: ""
        currentProvider = ProviderFactory.create(
            instance, apiKey, currentModel ?: entry.model, context,
            sessionId = activeSessionId, overrides = entry.overrides,
        )
        _providerName.value = instance.label.ifEmpty { entry.model.provider }
        AppLogger.info(TAG, "[provider-edit] rebuilt provider for edited instance ${id.take(8)} (responses=${instance.useResponsesAPI})")
    }

    /**
     * [g59] Koşu sürerken gelen mesajı **tur sınırına** koyar; süren turu kesmez.
     *
     * Dönüş: kabul edildi mi. Reddedilirse (boş metin, arka arkaya aynı metin)
     * çağıran normal yola düşmeli — sessizce yutmak mesaj kaybı olurdu.
     */
    fun steerWhileRunning(text: String): Boolean = steering.offer(text)

    fun sendMessage(text: String) {
        // [g59 · 2026-12-06] Koşu sürüyorsa mesajı **kesme**, tur sınırına koy.
        // Ölçülen davranış: bu yol yokken tek seçenek iptaldi ve 10 dakikalık
        // koşu 3 saniyelik bir not yüzünden çöpe gidiyordu.
        // Reddedilirse (boş / arka arkaya aynı metin) aşağıdaki normal yol
        // çalışır: sessiz yutma yok.
        if (_isStreaming.value && steerWhileRunning(text)) {
            AppLogger.info(TAG_STREAM, "[g59] mesaj tur sınırına alındı (koşu kesilmedi)")
            return
        }
        // [37085] Remember the request for schema construction (see lastUserIntent).
        if (text.isNotBlank()) lastUserIntent = text
        // [37081] Budget stop. Checked HERE, before anything is queued or
        // streamed: a turn that starts and is cut in the middle leaves a
        // half-finished tool call and a file that is neither version. Not
        // starting is the clean failure.
        if (com.openminis.app.data.OzelFeatures.isEnabled(
                context, com.openminis.app.data.OzelFeatures.Feature.BUDGET_CAP,
            )
        ) {
            val st = com.openminis.app.ozel.BudgetStore.mayStartTurn(context, activeSessionId)
            if (st.blocksNewTurn) {
                _ozelNotice.tryEmit(st.message())
                return
            }
        }
        // [37084] Turn boundary for the diff summary.
        turnStartedAtMs = System.currentTimeMillis()
        // [T-android-stop-sibling-subagent] New work in this session lifts the
        // stop: delegations from here on may drive the turn again.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        sendMessage(text, skipContextCheck = false, headless = false)
    }

    /**
     * [T-android-submit-outcome] What happened to a prompt handed to the send
     * funnel. The Android equivalent of iOS P0's `ProgrammaticSubmitOutcome`,
     * deliberately NOT a separate entry point: Android's funnel already checks
     * `_isStreaming` and hands off in one synchronous Main-thread step, so the
     * iOS check-then-act window does not exist here (EnqueuePromptIdleWindowTest,
     * 465 prompts / 0 lost on device). What Android lacked was the TRUTH coming
     * back — `sendMessage` returned Unit through six silent exits, and every
     * headless caller reported "Running" for prompts that were queued,
     * refused, or parked behind a UI dialog nobody would ever answer.
     */
    sealed class SubmitOutcome {
        /** No loop was running; a new turn started. */
        object Sent : SubmitOutcome()
        /** A loop was running; the prompt is queued and drains when it ends. */
        object Queued : SubmitOutcome()
        /** Auto-compact is on and the context was near capacity: compaction
         *  runs first, then the prompt is sent. */
        object Compacting : SubmitOutcome()
        /** Refused. `reason` is a stable snake_case token for scripts/RPC. */
        data class Rejected(val reason: String) : SubmitOutcome()
    }

    /**
     * [T-android-submit-outcome] Headless entry point for CLI / RPC / scheduled
     * jobs. Same funnel as [sendMessage] — one code path, one set of guards —
     * but (a) returns the outcome instead of swallowing it, and (b) never parks
     * the prompt behind the "compact before sending?" dialog: with no user to
     * answer it, that dialog would hold the text forever while the caller was
     * told the prompt was running. A headless prompt that trips that threshold
     * is rejected with `context_near_capacity` so the caller can compact and
     * retry, or surface the refusal.
     */
    internal fun submitPrompt(
        text: String,
        // [T-scheduled-tool-prefill] Tool calls executed as the loop's first
        // turn, before any model request (a scheduled task's prefilled call).
        prefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList(),
        // [T-headless-own-attachments] The prompt's own files (CLI / RPC). The
        // user's staged composer files are never read, sent or cleared.
        attachments: List<InputAttachment> = emptyList(),
    ): SubmitOutcome =
        sendMessage(text, skipContextCheck = false, headless = true, prefill = prefill, headlessAttachments = attachments)

    /**
     * @param skipContextCheck set by the pre-send context dialog's own actions,
     *   which have already made the compact decision. Without it the re-entrant
     *   send would re-evaluate the same (still stale until the next usage
     *   chunk) token count and pop the dialog again — iOS guards the identical
     *   re-entry with `skipCompactCheck`.
     */
    internal fun sendMessage(
        text: String,
        skipContextCheck: Boolean,
        headless: Boolean = false,
        prefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList(),
        // [T-user-ask-deferred] The answer to a deferred card (submitUserAskAnswer).
        userAskAnswer: Boolean = false,
        // [T-headless-own-attachments] A headless prompt's own files.
        headlessAttachments: List<InputAttachment> = emptyList(),
    ): SubmitOutcome {
        // [T-android-mute-reset-on-drain] Headless submits (submitPrompt, a
        // scheduled fire into an idle chat) reach this funnel without the
        // public sendMessage, and are new work too.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        // [T-headless-own-attachments] A prompt nobody typed (scheduled fire,
        // CLI / RPC, a sub agent's result or progress report, a steer nudge,
        // a deferred answer) neither reads nor clears the composer: its text
        // is an argument, and so are its files. Before, the idle path took the
        // user's staged files into the background turn and cleared them.
        val promptAttachments = PromptAttachments.of(ownsComposer = !headless, own = headlessAttachments, composer = _attachments.value)
        // [T-android-paste-mediaref] `[Pasted#N]` markers are NOT expanded here
        // any more.
        //
        // They used to be: this funnel substituted the full text inline, so the
        // persisted message held one enormous `text` part. That is the same
        // shape that made huge tool results freeze the app — every time the
        // bubble scrolled into view, TextKit had to lay out the whole block on
        // the main thread. The markers now survive down to the parts-building
        // step below, where each becomes its own `text/plain` mediaRef; the full
        // content is re-attached to the REQUEST from disk (see toLLMMessage and
        // the fresh-send contentParts), so the model still sees everything while
        // the bubble stays small.
        //
        // The buffer is cleared where the mediaRefs are actually written, not
        // here — clearing at this point would strip the content out from under
        // a send that then bails on the context-check paths below.
        val trimmed = text.trim()
        // While streaming, enqueue instead of silently dropping (iOS: send vs enqueuePrompt).
        if (_isStreaming.value) {
            // enqueuePrompt has its own blank/attachment guard and returns Unit;
            // the queue length is the acceptance signal (iOS does the same).
            val before = _promptQueue.value.size
            // [T-p2-gentle-injection] A headless send is PROGRAMMATIC: it waits
            // for the running loop to finish instead of interrupting it.
            // [T-user-ask-deferred] The user's answer is not gentle: it is
            // queued like their own follow-up, without the composer's files.
            enqueuePrompt(
                text,
                if (headless && !userAskAnswer) QueuedPromptOrigin.PROGRAMMATIC else QueuedPromptOrigin.USER,
                prefill,
                ownsComposer = !headless,
                ownAttachments = if (headless) headlessAttachments else emptyList(),
            )
            return if (_promptQueue.value.size == before + 1) SubmitOutcome.Queued
            else SubmitOutcome.Rejected("enqueue_declined")
        }
        // T180: allow attachments-only sends (no caption). Mirrors iOS, where
        // an empty text + non-empty attachments still produces a valid user
        // message. Without this an image-only "look at this" send dropped.
        if (trimmed.isBlank() && promptAttachments.isEmpty()) return SubmitOutcome.Rejected("empty_prompt")
        // [T-android-image-input-preflight] Refuse to send images to a model
        // that does not accept them — the request would only come back as an
        // upstream 400 (or have its pixels silently swapped for a placeholder).
        // The composer text is put back because ChatScreen clears it before
        // calling in; attachments are still in place (cleared further down).
        if (_isCompacting.value) {
            appendSystemInfo(
                text = "Wait for the current compact to finish before sending.",
                iconKind = "compact",
            )
            return SubmitOutcome.Rejected("session_compacting")
        }
        // Context pressure check. Unlike before, needsCompact now HOLDS the
        // send: either compact silently (auto-compact on) or ask first. The
        // whole point is that the request which tripped the threshold must not
        // be the one that goes out over-length.
        if (!skipContextCheck) {
            when (checkContextBeforeSend()) {
                PreSendContextAction.PROCEED -> {}
                PreSendContextAction.COMPACT_THEN_SEND -> {
                    pendingSendText = text
                    pendingSendPrefill = prefill
                    pendingSendHeadless = headless
                    pendingSendAttachments = if (headless) headlessAttachments else emptyList()
                    // [T-android-programmatic-prompt-keeps-draft] Only the
                    // user's own send owns the composer. A headless prompt (a
                    // scheduled fire, a sub-agent callback, the sessions CLI)
                    // carries its text in `text`; clearing here erased whatever
                    // the user was typing whenever such a prompt tripped the
                    // auto-compact threshold (iOS 2a06de66a).
                    if (!headless) _inputText.value = ""
                    compactAndSendPending()
                    return SubmitOutcome.Compacting
                }
                PreSendContextAction.ASK_USER -> {
                    // [T-android-submit-outcome] No user behind a headless
                    // prompt → nobody to answer the dialog. Refuse loudly
                    // rather than park the text and report it as running.
                    if (headless) return SubmitOutcome.Rejected("context_near_capacity")
                    // Park the text on the VM (not the composer) so the dialog
                    // owns it; cancelCompactBeforeSend puts it back.
                    pendingSendText = text
                    pendingSendHeadless = false
                    _inputText.value = ""
                    _showCompactBeforeSendPrompt.value = true
                    return SubmitOutcome.Rejected("awaiting_user_compact_decision")
                }
            }
        }
        // A fresh send supersedes any pending resume — mirror iOS which clears
        // canResume at the top of send().
        _canResume.value = false
        // T185: clear the share-injected flag the moment the user actually
        // sends. Without this, the "Move to…" capsule (gated on
        // hasInjectedShareContent) keeps floating over the user-message row
        // after the share content has been committed — it then visually
        // collides with the user-attachment chips, which renders as the
        // "image attachment shows up as Move to" symptom in T185. Mirrors
        // iOS AIChatView.swift:2255 (`hasInjectedShareContent = false`
        // inside the send button's tap closure).
        if (_hasInjectedShareContent.value) _hasInjectedShareContent.value = false

        rebuildProviderIfEdited()
        val initialProvider = currentProvider
        if (initialProvider == null) {
            _error.value = "No provider configured"
            return SubmitOutcome.Rejected("no_provider")
        }
        var provider: LLMProvider = initialProvider

        _error.value = null

        // [T-headless-own-attachments] Only the user's own send takes (and
        // clears) the composer's files; a headless prompt sends its own.
        val currentAttachments = promptAttachments
        if (PromptAttachments.clearsComposer(ownsComposer = !headless)) clearAttachments()

        // [T-loop-reminder-scheduled-exempt] A scheduled fire starting a turn
        // on an idle session: its poll is an expected repeat, not a loop. (A
        // queued fire is exempted where it is taken off the queue instead —
        // exempting at enqueue time would let the RUNNING turn's next call
        // consume it.)
        if (com.openminis.app.scheduled.ScheduledTaskMarker.parse(text) != null) {
            toolLoopDetector.exemptNextCallForScheduledFire()
        }

        // T145: claim _isStreaming synchronously so a rapid second tap can't
        // slip past the entry guard during DB/OAuth setup. See retryFromMessage.
        AppLogger.info(TAG_STREAM, "send _isStreaming=true (sync, sid=$activeSessionId)")
        _isStreaming.value = true

        // [T-android-thinking-indicator-linger] Invariant sweep: a fresh send
        // only reaches here when no turn is streaming (the _isStreaming guard
        // at the top routes mid-stream sends to enqueuePrompt). So any residual
        // _streamingById entry is an orphan stranded by a prior turn that
        // exited without draining it (e.g. a late delta re-added the entry
        // after finalizeAtTurnLimit / cancel cleared it). mergeStreamingOverlay
        // forces isStreaming=true on any message holding such an entry, so an
        // orphan would render a second "thinking" row alongside the new turn's.
        // Flush them into the canonical messages (isStreaming=false) before the
        // new streaming message is created — no two messages ever stream at once.
        if (_streamingById.value.isNotEmpty()) {
            AppLogger.warning(TAG_STREAM, "send: sweeping ${_streamingById.value.size} orphan streaming delta(s) before new turn")
            flushAllStreamingDeltas()
        }

        // T187: when the user is editing a previous message, truncate the
        // conversation from that message (inclusive) before persisting the
        // edited text as a fresh user turn. Snapshot + clear the id here so
        // any error in the truncate path doesn't leave the composer stuck
        // in edit mode.
        //
        // [T-headless-keeps-edit-mode] Edit mode belongs to the composer, like
        // its text and files: a prompt nobody typed (scheduled fire, sub agent
        // result, CLI / RPC, a deferred answer) neither consumes it nor
        // truncates the conversation from the message being edited. The user
        // stays in edit mode and their own next send applies the edit.
        val editingId = if (headless) null else _editingMessageId.value
        if (editingId != null) _editingMessageId.value = null

        viewModelScope.launch {
            var streamLaunched = false
            try {
            // [T-android-send-before-load] Never write this turn into the
            // transcript while loadSession is still reading it. loadSession
            // snapshots the DB, then REPLACES agentHistory and _messages with
            // that snapshot; a send landing in between (a session opened and
            // prompted at once: debug prompts, scheduled fires, sub agents, a
            // quick tap on a long chat) had its user message wiped from the
            // screen - the chat showed replies with no question - or from
            // agentHistory, so the model never saw it. Title generation then
            // found no user message and the chat stayed "New Chat". Safe mode
            // skips the load entirely, so there is nothing to wait for there.
            if (!sessionLoaded.value && !com.openminis.app.crash.CrashFrequencyDetector.isSafeMode()) {
                AppLogger.info(TAG_STREAM, "send waiting for session load (sid=${this@ChatViewModel.activeSessionId})")
                sessionLoaded.first { it }
            }
            // Ensure session exists in DB (creates on first message for draft sessions)
            val activeSessionId = ensureSession()
            // [T-port-user-ask-recovery] A question restored after a kill waits
            // with no run behind it: this message answers it in the user's own
            // words. Its result row must land before this message, so it is
            // written now and mirrored into the in-memory history.
            if (!headless) {
                com.openminis.app.agent.userask.UserAskRecoveryCoordinator.supersedeRecovered(activeSessionId)?.let { parts ->
                    agentHistory.add(LLMMessage(role = LLMMessage.Role.USER, content = "", contentParts = parts))
                }
                supersedeDeferredAsks(activeSessionId)
            }

            if (editingId != null) {
                truncateBeforeEdit(editingId)
            }

            val prepared = prepareUserAttachments(currentAttachments, activeSessionId)

            // [T-android-paste-mediaref] Fold `[Pasted#N]` markers out to disk
            // BEFORE persisting, so the stored message carries a mediaRef per
            // paste instead of one huge text part.
            val pasted = buildPastedParts(trimmed, activeSessionId)
            if (pasted != null) {
                // Safe to clear now: the content is on disk and the parts JSON
                // below references it, so nothing depends on the buffer any more.
                _pastedTexts.value = _pastedTexts.value.filterNot { it.id in pasted.consumedIds }
            }

            // Save user message — text + persisted mediaRef parts so images survive
            // a session reload (T128). Non-image attachments still only contribute
            // their name (rendered as a file tile) and are not persisted.
            val userPartsJson = buildUserPartsJson(
                trimmed,
                prepared.mediaRefPartsJson,
                prepared.attachedFilesXml,
                bodyPartsJson = pasted?.partsJson,
            )
            val persistedUser = chatRepository.appendMessage(activeSessionId, "user", userPartsJson)

            val userMsg = ChatMessage(
                id = persistedUser.id,
                role = "user",
                // The bubble shows the SHORT body with markers removed; the
                // pasted blocks appear beside it as file cards (below).
                // Strip the consumed markers from the visible caption — the
                // file cards now stand for them. Only ids that actually
                // resolved are removed, so a literal the user typed for an
                // unknown id survives as text, matching how it is persisted.
                content = userBubbleText(pasted?.let { p ->
                    p.consumedIds.fold(trimmed) { acc, id ->
                        acc.replace(PastedText.placeholderFor(id), "")
                    }.trim()
                } ?: trimmed),
                imageUris = prepared.imageUris,
                // Pasted blocks render exactly like attached documents: append
                // them to the non-image suffix, preserving the
                // images-first/files-after ordering that
                // ChatMessage.attachmentNames depends on.
                attachmentNames = prepared.attachmentNames + (pasted?.uiNames ?: emptyList()),
                attachmentUris = prepared.nonImageUris + (pasted?.uiUris ?: emptyList()),
            )
            _messages.value = _messages.value + userMsg
            val imageParts = prepared.imageParts

            // T132: build the user contentParts in iOS order — caption first
            // (only if non-empty), then per image emit
            //   text("[attached image: /var/minis/attachments/uploads/<f>]")
            //   ImageData(<bytes>, <mime>)
            // so the caption sits adjacent to the image in the wire payload,
            // and the agent's read_image tool can resolve the same path back
            // to bytes. Trailing <user-attached-files> XML block lets the
            // model see filenames/sizes without needing tool calls.
            // [T-android-paste-mediaref] The MODEL gets the fully expanded body
            // even though the bubble and the DB row do not. This is the whole
            // point of the split: local rendering stays cheap, the prompt is
            // unchanged from what it used to be.
            //
            // On later turns the same expansion is rebuilt from disk by
            // toLLMMessage's mediaRef branch, so history replay (retry, rerun,
            // session reload, compaction) sees the identical text.
            val modelBody = pasted?.modelText ?: trimmed

            agentHistory.add(ChatAttachmentIngest.liveUserTurn(
                modelBody, imageParts, prepared.imageUploadPaths, prepared.imageModelNotes,
                prepared.attachedFilesXml, persistedUser.id, ::visionPlaceholderFor,
            ))

            // Refresh OAuth token if needed before sending (mirrors iOS validAccessToken)
            if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                try {
                    val activeEntryId = _activeEntryId.value
                    val entry = activeEntryId?.let { id -> providerRepository.config.value.modelEntries.find { it.id == id } }
                    val instance = entry?.let { e -> providerRepository.config.value.instances.find { it.id == e.providerInstanceId } }
                    if (instance != null) {
                        val manager = com.openminis.app.auth.OAuthManager.forInstance(context, instance)
                        val freshToken = manager?.validAccessToken()
                        if (freshToken != null) {
                            val storedKey = providerRepository.loadApiKey(instance.id)
                            if (freshToken != storedKey) {
                                providerRepository.saveApiKey(instance.id, freshToken)
                                // Recreate provider with fresh token
                                provider = com.openminis.app.provider.ProviderFactory.create(
                                    instance, freshToken, currentModel ?: provider.model, context,
                                    sessionId = activeSessionId,
                                    // [T-android-model-custom-params] See the
                                    // sibling refresh site: carry overrides
                                    // across the rebuild.
                                    overrides = (provider as? com.openminis.app.provider.openai.OpenAIProvider)
                                        ?.modelOverrides,
                                )
                                currentProvider = provider
                                android.util.Log.i(TAG, "OAuth token refreshed before send")
                            }
                        }
                    }
                } catch (e: Exception) {
                    android.util.Log.w(TAG, "OAuth token refresh failed: ${e.message}")
                }
            }

            // Build system prompt
            // Anthropic OAuth requires the Claude Code prefix in the system prompt
            decideUserAskExposureForRun(interactive = !headless, userAskAnswer = userAskAnswer)  // [T-port-user-ask]
            val baseSystemPrompt = buildSystemPrompt()
            val systemPrompt = if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                val prefix = com.openminis.app.auth.ClaudeOAuthManager.ANTHROPIC_OAUTH_IDENTIFIER_PROMPT
                if (baseSystemPrompt?.startsWith(prefix) == true) baseSystemPrompt
                else "$prefix\n\n${baseSystemPrompt ?: ""}"
            } else baseSystemPrompt

            // Start agent loop with fallback. _isStreaming was set synchronously at top.
            streamLaunched = true
            // [T-new-limits] A sub agent child never takes a session slot;
            // captured once so the acquire and the release below always pair.
            val holdsSlot = helperConfig == null
            streamJob = launch(Dispatchers.IO) {
                AppLogger.info(TAG_STREAM, "send streamJob ENTER sid=$activeSessionId")
                try {
                    // [T-STALL-DIAG] Snapshot BEFORE the (possibly blocking)
                    // acquire. If the log shows this line and then no "slot
                    // acquired", the turn is parked in acquireSlot — and this
                    // line already records who was holding the slots, so the
                    // leak is diagnosable from a single log.
                    println(
                        "[T-STALL-DIAG] send PRE-ACQUIRE sid=$activeSessionId " +
                            SessionConcurrencyManager.diagSnapshot(),
                    )
                    // Acquire concurrency slot (suspends if at max).
                    // [T-p1-delegate-task] Helpers bypass the pool (design §4.4):
                    // the parent awaiting them already holds a slot, so routing
                    // children through the same pool would deadlock every parent
                    // behind its own helpers. [T-new-limits] AgentJobRegistry caps
                    // helpers at MAX_CONCURRENT_CHILD_JOBS_PER_PARENT per parent;
                    // sessions get SessionConcurrencyManager.MAX_CONCURRENT (6).
                    if (holdsSlot) SessionConcurrencyManager.acquireSlot(activeSessionId)
                    AppLogger.debug(TAG_STREAM, "send streamJob slot acquired")
                    SessionActivityTracker.setActive(
                    activeSessionId,
                    onStop = { cancelStream() },
                    // [T-android-overlay-multitask] The capsule names the task
                    // rather than the assistant, so it needs this session's title.
                    sessionTitle = overlaySessionTitle(),
                )

                    // Resolve the active group's fallback strategy
                    val activeFallbackStrategy = run {
                        val groupId = _selectedGroupId.value
                        groupId?.let { providerRepository.config.value.modelGroups.find { g -> g.id == it }?.fallbackStrategy }
                            ?: com.openminis.app.data.model.FallbackStrategy.default
                    }

                    // Build full fallback provider list upfront (mirrors iOS triedEntries approach)
                    val fallbackProviders = buildFallbackProviders(provider)

                    try {
                        AppLogger.info(TAG_STREAM, "send runAgentLoop CALL")
                        runAgentLoop(
                            provider = provider,
                            systemPrompt = systemPrompt,
                            fallbackProviders = fallbackProviders,
                            fallbackStrategy = activeFallbackStrategy,
                            prefill = prefill,
                        )
                        AppLogger.info(TAG_STREAM, "send runAgentLoop RETURN normal")
                        // Drain any prompts the user queued while this loop was running.
                        // Skipped on cancel: cancelled job won't reach here.
                        drainQueuedPrompts(provider, systemPrompt, fallbackProviders, activeFallbackStrategy)
                        AppLogger.info(TAG_STREAM, "send drainQueuedPrompts RETURN")
                    } catch (e: CancellationException) {
                        AppLogger.info(TAG_STREAM, "send runAgentLoop CANCELLED")
                        Log.d(TAG, "Agent loop cancelled")
                    } catch (e: Exception) {
                        AppLogger.error(TAG_STREAM, "send runAgentLoop EXCEPTION ${e.javaClass.simpleName}: ${e.message}")
                        Log.e(TAG, "Agent loop error (all fallbacks exhausted)", e)
                        // [T-android-image-input-preflight] A 400 on a turn that
                        // carried images almost always means the model cannot
                        // take them (its vision support was only assumed from
                        // the provider default); say so instead of the bare
                        // upstream message.
                        val imageHint = if (ImageInputPreflight.isLikelyImageRejection(e, imageParts.size)) {
                            "\n" + context.getString(R.string.image_input_rejected_hint, imageParts.size)
                        } else ""
                        setInlineError((e.message ?: "Unknown error") + imageHint)
                        // T298: completion notifier should show the ❌ variant.
                        SessionActivityTracker.markStreamError(activeSessionId)
                    } finally {
                        AppLogger.info(TAG_STREAM, "send streamJob FINALLY enter")
                        // [T-android-overlay-reply-status-34599] Surface
                        // the assistant's most recent reply text to the
                        // overlay BEFORE setInactive so the post-completion
                        // overlay state (no-running, has-outcome) carries a
                        // non-null excerpt. Reading _messages here is safe:
                        // we're in the finally block of the agent loop and
                        // the stream has already flushed its last delta.
                        publishOverlayReplyExcerpt(activeSessionId)
                        markRunOutcomeForNotification(activeSessionId)
                        SessionActivityTracker.setInactive(activeSessionId)
                        if (holdsSlot) SessionConcurrencyManager.releaseSlot(activeSessionId)
                        AppLogger.info(TAG_STREAM, "send streamJob FINALLY exit")
                    }
                } catch (e: CancellationException) {
                    AppLogger.info(TAG_STREAM, "send streamJob CANCELLED waiting for slot")
                    Log.d(TAG, "Cancelled while waiting for concurrency slot")
                }
                // [T-android-stale-streamjob-clears-isstreaming] guard — see
                // `var streamJob` KDoc; identical pattern as runRerunStreamTail.
                if (streamJob === coroutineContext[Job]) {
                    AppLogger.info(TAG_STREAM, "send _isStreaming=false (about to set)")
                    _isStreaming.value = false
                } else {
                    AppLogger.info(TAG_STREAM, "send _isStreaming SKIPPED (stale job)")
                }
                AppLogger.info(TAG_STREAM, "send streamJob EXIT")
            }
            } finally {
                if (!streamLaunched) {
                    AppLogger.info(TAG_STREAM, "send _isStreaming=false (setup aborted)")
                    _isStreaming.value = false
                }
            }
        }
        return SubmitOutcome.Sent
    }

    /**
     * [T-bgnotif-outcome] Tell the tracker how this run ended before it is
     * deactivated, so a background notification does not call an unfinished
     * turn "completed": an error shown on this turn's reply is a failure
     * (setInlineError: dropped stream, max tokens, refusal, empty reply, DSML
     * give-up), a resumable stop (context full, those same endings) is
     * paused. A thrown error has already called markStreamError.
     */
    private fun markRunOutcomeForNotification(sid: String) {
        val outcome = com.openminis.app.notification.BackgroundTurnOutcome.decide(
            streamError = false,
            turnError = com.openminis.app.notification.BackgroundTurnOutcome.currentTurnError(_messages.value) != null,
            canResume = _canResume.value,
            userStopped = false,
        )
        when (outcome) {
            com.openminis.app.notification.BackgroundTurnOutcome.FAILED -> SessionActivityTracker.markStreamError(sid)
            com.openminis.app.notification.BackgroundTurnOutcome.INTERRUPTED -> SessionActivityTracker.markStreamInterrupted(sid)
            com.openminis.app.notification.BackgroundTurnOutcome.COMPLETED -> Unit
        }
    }

    /** Set error inline on the last assistant message (iOS: message.error).
     *
     *  Also clears [ChatMessage.isAwaitingModelResponse] — without this, an
     *  exception thrown after a tool turn (which sets isAwaitingModelResponse=
     *  true at runAgentLoop ~4015) leaves the "Minis is thinking" indicator
     *  on screen even though streaming is over. The flag is per-message and
     *  is not implicitly cleared by isStreaming=false. */
    internal fun setInlineError(errorText: String) {
        // [T-error-persist-android] Never let an empty/blank error string reach
        // the banner. The UI gate is `message.error?.let { … }` — a non-null ""
        // would render an EMPTY error banner, and (now that errors persist) it
        // would stick across reloads. An exception with a blank `message`
        // (`e.message ?: "Unknown error"` only guards null, not "") is the
        // realistic source. Coalesce to a generic non-empty message.
        val safeError = errorText.ifBlank { context.getString(R.string.error_empty_response_generic) }
        // T-streaming-side-channel: before mutating the canonical message,
        // drain any in-flight streaming delta so the error frame carries
        // the actual accumulated content (otherwise the user sees content
        // snap back to a pre-stream prefix when the error banner appears).
        flushAllStreamingDeltas()
        val msgs = _messages.value.toMutableList()
        val lastAssistantIdx = msgs.indexOfLast { it.role == "assistant" }
        if (lastAssistantIdx >= 0) {
            val msg = msgs[lastAssistantIdx]
            msgs[lastAssistantIdx] = msg.copy(
                error = safeError,
                isStreaming = false,
                isAwaitingModelResponse = false,
            )
            _messages.value = msgs
            // [T-error-persist-android] Persist the terminal error so the inline
            // error + Retry button survive a session reload. The in-memory bubble
            // id differs from the persisted row id, so the row is found in the DB.
            //
            // [T-android-error-persist-current-turn] GH#263: the row must belong
            // to the CURRENT turn. Targeting "the session's last assistant row"
            // stamped the previous turn's good reply whenever this turn failed
            // before persisting any output. persistTurnError stamps this turn's
            // newest assistant row, or inserts an empty carrier row when the
            // turn has none. Clears still use updateLastAssistantError(null).
            val sid = realSessionId.ifEmpty { sessionId }
            if (sid.isNotEmpty()) {
                viewModelScope.launch(Dispatchers.IO) {
                    try {
                        val write = chatRepository.persistTurnError(sid, safeError)
                        AppLogger.info(TAG, "[ErrorPersist] sid=${sid.take(8)} $write")
                    } catch (e: Exception) { Log.w(TAG, "persist error_info failed: ${e.message}") }
                }
            }
        } else {
            // No assistant message yet — fall back to top-level error
            _error.value = safeError
        }
    }

    /** Clear any inline error on the last assistant message (used after successful retry). */
    internal fun clearInlineError() {
        val msgs = _messages.value.toMutableList()
        val lastAssistantIdx = msgs.indexOfLast { it.role == "assistant" }
        if (lastAssistantIdx < 0) return
        val msg = msgs[lastAssistantIdx]
        if (msg.error == null) return
        msgs[lastAssistantIdx] = msg.copy(error = null)
        _messages.value = msgs
        // [T-error-persist-android] Clear the persisted sticker too, so a
        // recovered turn doesn't resurrect the error banner on the next reload.
        // Clear by the message's source DB rows when known (the in-memory bubble
        // maps to one or more persisted rows via sourceDbIds); fall back to the
        // last-assistant-row update otherwise.
        val sid = realSessionId.ifEmpty { sessionId }
        if (sid.isNotEmpty()) {
            val dbIds = msg.sourceDbIds
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    if (dbIds.isNotEmpty()) {
                        dbIds.forEach { chatRepository.updateMessageErrorInfo(it, null) }
                    } else {
                        chatRepository.updateLastAssistantError(sid, null)
                    }
                } catch (e: Exception) { Log.w(TAG, "clear error_info failed: ${e.message}") }
            }
        }
    }

    /**
     * [T-error-persist-android] Fire-and-forget: clear the persisted error
     * sticker on the session's last assistant row. Called from the resume / retry
     * entrypoints that drop the in-memory error but don't go through
     * [clearInlineError], so a recovered turn can't merge-resurrect the old
     * banner on the next reload. No-op when there's no session/row yet.
     */
    private fun clearPersistedLastAssistantError() {
        val sid = realSessionId.ifEmpty { sessionId }
        if (sid.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            try { chatRepository.updateLastAssistantError(sid, null) }
            catch (e: Exception) { Log.w(TAG, "clear error_info (persisted) failed: ${e.message}") }
        }
    }

    /** Retry the last agent turn (triggered by inline error Retry button).
     *
     *  T258: ports iOS AIChatViewModel.retry() (AIChatViewModel.swift:2079).
     *  Earlier behaviour blew away the entire failed assistant ChatMessage —
     *  including its already-completed tool_use cards — and reset
     *  agentHistory back to the last "real" user message, so on Retry every
     *  succeeded tool re-executed from scratch (the bug the user reported).
     *
     *  New behaviour:
     *   - Keep the assistant ChatMessage in the UI; clear its error sticker
     *     and the streaming/awaiting flags. Drop only tool blocks still in
     *     STREAMING / PENDING / RUNNING state — those have no matching
     *     tool_result and would orphan the request body.
     *   - From agentHistory, pop ONLY a trailing assistant entry (i.e. the
     *     turn whose stream errored). If the tail is already user(tool_result),
     *     the failure happened on the NEXT LLM call before any output —
     *     history is already valid, leave it.
     *   - GC orphaned tool_result rows whose tool_use is no longer in
     *     agentHistory (defends against the API "unexpected tool_use_id" 400).
     *   - Sync the DB: if we popped a trailing assistant, drop just its
     *     persisted row so a re-load doesn't resurrect the failed turn.
     */
    fun retryLast() {
        if (_isStreaming.value) return
        // [T-android-mute-reset-on-drain] Retry is new work, as on iOS.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        // T-streaming-side-channel: belt-and-suspenders flush in case any
        // delta survived an earlier abnormal exit; retryLast is gated on
        // !isStreaming so this is normally a no-op.
        flushAllStreamingDeltas()
        val msgs = _messages.value.toMutableList()
        val lastAssistantIdx = msgs.indexOfLast { it.role == "assistant" }
        if (lastAssistantIdx < 0) return
        // [T-android-tool-autoscroll] Start-of-turn snap — see resume().
        _forceScrollToBottom.tryEmit(Unit)

        // 1. Keep the assistant message; clear error + streaming flags + drop
        //    in-flight tool blocks (STREAMING args / PENDING dispatch /
        //    RUNNING execution all have no tool_result, so they'd orphan).
        val lastMsg = msgs[lastAssistantIdx]
        val keptToolBlocks = lastMsg.toolBlocks.filter { block ->
            block.toolStatus !in IN_FLIGHT_TOOL_STATUSES
        }
        msgs[lastAssistantIdx] = lastMsg.copy(
            error = null,
            isStreaming = false,
            isAwaitingModelResponse = false,
            toolBlocks = keptToolBlocks,
        )
        _messages.value = msgs
        // [T-error-persist-android] Clear the persisted error sticker on the last
        // assistant row up-front. The DB-sync below only DELETES the trailing
        // assistant row when a trailing assistant was popped (Case A); in the
        // Case B path (tail = user(tool_result), next LLM call errored) the
        // stamped row is an EARLIER completed turn that is NOT deleted, so
        // without this clear the new successful turn would merge-resurrect the
        // old error banner on reload (msg.error ?: prev.error). Harmless in
        // Case A too — the row is deleted moments later regardless.
        clearPersistedLastAssistantError()

        // 2. Pop ONLY a trailing assistant entry from agentHistory (mirrors
        //    iOS retry() :2107-2109). If the tail is already user(tool_result),
        //    the next-turn LLM call errored — leave history alone.
        val poppedAssistant = if (agentHistory.lastOrNull()?.role == LLMMessage.Role.ASSISTANT) {
            val last = agentHistory.removeAt(agentHistory.size - 1)
            last
        } else null

        // 3. GC orphaned tool_result parts whose tool_use is gone (mirrors
        //    iOS retry() :2114-2128). Walks backward so removeAt is safe.
        val liveToolUseIds = agentHistory.flatMap { m ->
            m.contentParts.filterIsInstance<AgentContentPart.ToolUse>().map { it.id }
        }.toSet()
        for (i in agentHistory.indices.reversed()) {
            val m = agentHistory[i]
            if (m.role != LLMMessage.Role.USER) continue
            val cleanedParts = m.contentParts.filter { p ->
                p !is AgentContentPart.ToolResult || p.id in liveToolUseIds
            }
            when {
                cleanedParts.isEmpty() && m.contentParts.isNotEmpty() ->
                    agentHistory.removeAt(i)
                cleanedParts.size < m.contentParts.size ->
                    agentHistory[i] = m.copy(contentParts = cleanedParts)
            }
        }

        rebuildProviderIfEdited()
        val initialProvider = currentProvider ?: return
        var provider: LLMProvider = initialProvider
        _error.value = null
        // [T-android-model-refusal] A retry is a new run: drop any pending
        // Resume (iOS retry() sets canResume = false). The refusal branch sets
        // it, and without this a successful retry left the orange Resume
        // banner under the finished reply. Every other entry that starts a
        // run (send, retryFromMessage, rerunFromToolBlock, resume,
        // resumeQueueAfterCancel) already clears it.
        _canResume.value = false

        // T145: claim _isStreaming synchronously — see retryFromMessage for rationale.
        AppLogger.info(TAG_STREAM, "retryLast _isStreaming=true (sync, sid=$activeSessionId)")
        _isStreaming.value = true

        viewModelScope.launch {
            var streamLaunched = false
            try {
            val sid = realSessionId.takeIf { it.isNotEmpty() } ?: sessionId

            // T258: only sync the DB when step 2 popped a trailing assistant
            // entry from agentHistory. In that case the persisted partial-
            // assistant row would resurrect the failed turn on next session
            // load — drop it (and only it) by deleting from its sort_order.
            // Completed assistant + tool_result rows for earlier turns are
            // unchanged and stay persisted, so retry preserves their cards.
            // toolLoopDetector keeps its accumulated state — completed tools
            // shouldn't be unlearned just because the next turn errored.
            if (poppedAssistant != null) {
                val dbMessages = chatRepository.loadMessages(sid)
                val trailingAssistantSortOrder = dbMessages
                    .lastOrNull { it.role == "assistant" }?.sortOrder
                if (trailingAssistantSortOrder != null) {
                    chatRepository.deleteMessagesAfter(sid, trailingAssistantSortOrder)
                    AppLogger.info(
                        TAG_STREAM,
                        "retryLast: deleted trailing assistant row sortOrder=$trailingAssistantSortOrder, kept ${trailingAssistantSortOrder} prior rows",
                    )
                }
            } else {
                AppLogger.info(
                    TAG_STREAM,
                    "retryLast: agentHistory tail was user(tool_result) — no DB cleanup needed",
                )
            }

            // Refresh OAuth token if needed
            if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                try {
                    val activeEntryId = _activeEntryId.value
                    val entry = activeEntryId?.let { id -> providerRepository.config.value.modelEntries.find { it.id == id } }
                    val instance = entry?.let { e -> providerRepository.config.value.instances.find { it.id == e.providerInstanceId } }
                    if (instance != null) {
                        val manager = com.openminis.app.auth.OAuthManager.forInstance(context, instance)
                        val freshToken = manager?.validAccessToken()
                        if (freshToken != null) {
                            val storedKey = providerRepository.loadApiKey(instance.id)
                            if (freshToken != storedKey) {
                                providerRepository.saveApiKey(instance.id, freshToken)
                                provider = ProviderFactory.create(instance, freshToken, currentModel ?: provider.model, context, sessionId = activeSessionId, overrides = (provider as? com.openminis.app.provider.openai.OpenAIProvider)?.modelOverrides)
                                currentProvider = provider
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "OAuth token refresh failed: ${e.message}")
                }
            }

            decideUserAskExposureForRun(interactive = true)  // [T-port-user-ask]
            val baseSystemPrompt = buildSystemPrompt()
            val systemPrompt = if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                val prefix = com.openminis.app.auth.ClaudeOAuthManager.ANTHROPIC_OAUTH_IDENTIFIER_PROMPT
                if (baseSystemPrompt?.startsWith(prefix) == true) baseSystemPrompt
                else "$prefix\n\n${baseSystemPrompt ?: ""}"
            } else baseSystemPrompt

            // _isStreaming was already set synchronously at the top.
            streamLaunched = true
            // [T-new-limits] Children never take a session slot; captured once.
            val holdsSlot = helperConfig == null
            streamJob = launch(Dispatchers.IO) {
                AppLogger.info(TAG_STREAM, "retryLast streamJob ENTER sid=$activeSessionId")
                try {
                    if (holdsSlot) SessionConcurrencyManager.acquireSlot(activeSessionId)
                    AppLogger.debug(TAG_STREAM, "retryLast streamJob slot acquired")
                    SessionActivityTracker.setActive(
                    activeSessionId,
                    onStop = { cancelStream() },
                    // [T-android-overlay-multitask] The capsule names the task
                    // rather than the assistant, so it needs this session's title.
                    sessionTitle = overlaySessionTitle(),
                )
                    val activeFallbackStrategy = run {
                        val groupId = _selectedGroupId.value
                        groupId?.let { providerRepository.config.value.modelGroups.find { g -> g.id == it }?.fallbackStrategy }
                            ?: com.openminis.app.data.model.FallbackStrategy.default
                    }
                    val fallbackProviders = buildFallbackProviders(provider)
                    try {
                        AppLogger.info(TAG_STREAM, "retryLast runAgentLoop CALL")
                        runAgentLoop(
                            provider = provider,
                            systemPrompt = systemPrompt,
                            fallbackProviders = fallbackProviders,
                            fallbackStrategy = activeFallbackStrategy,
                        )
                        AppLogger.info(TAG_STREAM, "retryLast runAgentLoop RETURN normal")
                        drainQueuedPrompts(provider, systemPrompt, fallbackProviders, activeFallbackStrategy)
                        AppLogger.info(TAG_STREAM, "retryLast drainQueuedPrompts RETURN")
                    } catch (e: CancellationException) {
                        AppLogger.info(TAG_STREAM, "retryLast runAgentLoop CANCELLED")
                        Log.d(TAG, "Agent loop cancelled")
                    } catch (e: Exception) {
                        AppLogger.error(TAG_STREAM, "retryLast runAgentLoop EXCEPTION ${e.javaClass.simpleName}: ${e.message}")
                        Log.e(TAG, "Agent loop error (retryLast)", e)
                        setInlineError(e.message ?: "Unknown error")
                        // T298: completion notifier should show the ❌ variant.
                        SessionActivityTracker.markStreamError(activeSessionId)
                    } finally {
                        AppLogger.info(TAG_STREAM, "retryLast streamJob FINALLY enter")
                        // [T-android-overlay-reply-status-34599] Surface
                        // the assistant's most recent reply text to the
                        // overlay BEFORE setInactive so the post-completion
                        // overlay state (no-running, has-outcome) carries a
                        // non-null excerpt. Reading _messages here is safe:
                        // we're in the finally block of the agent loop and
                        // the stream has already flushed its last delta.
                        publishOverlayReplyExcerpt(activeSessionId)
                        markRunOutcomeForNotification(activeSessionId)
                        SessionActivityTracker.setInactive(activeSessionId)
                        if (holdsSlot) SessionConcurrencyManager.releaseSlot(activeSessionId)
                        AppLogger.info(TAG_STREAM, "retryLast streamJob FINALLY exit")
                    }
                } catch (e: CancellationException) {
                    AppLogger.info(TAG_STREAM, "retryLast streamJob CANCELLED waiting for slot")
                    Log.d(TAG, "Cancelled while waiting for concurrency slot")
                }
                // [T-android-stale-streamjob-clears-isstreaming] guard.
                if (streamJob === coroutineContext[Job]) {
                    AppLogger.info(TAG_STREAM, "retryLast _isStreaming=false (about to set)")
                    _isStreaming.value = false
                } else {
                    AppLogger.info(TAG_STREAM, "retryLast _isStreaming SKIPPED (stale job)")
                }
                AppLogger.info(TAG_STREAM, "retryLast streamJob EXIT")
            }
            } finally {
                if (!streamLaunched) {
                    AppLogger.info(TAG_STREAM, "retryLast _isStreaming=false (setup aborted)")
                    _isStreaming.value = false
                }
            }
        }
    }

    /**
     * Unwrap exceptions thrown inside callbackFlow.
     * callbackFlow wraps internal throws into CancellationException(cause=original).
     * This extracts the original LLMError if present.
     */
    /**
     * Sanitize agentHistory before each API call to ensure tool_use/tool_result pairing.
     * Mirrors iOS AIChatViewModel pre-API validation.
     *
     * Ensures: every assistant message with tool_use is immediately followed by a user
     * message containing the matching tool_result(s). Handles:
     * - Duplicate tool IDs across messages (from provider fallback/retry)
     * - Orphaned tool_use without any tool_result
     * - Orphaned tool_result without matching tool_use
     * - Assistant text after tool_use in the same message (Anthropic rejects this)
     */
    internal fun sanitizeAgentHistory() {
        // Walk through history sequentially, checking each assistant message.
        // For each assistant message with tool_use blocks, verify the NEXT message
        // is a user message with matching tool_result blocks. If not, inject them.
        var i = 0
        while (i < agentHistory.size) {
            val msg = agentHistory[i]
            if (msg.role != LLMMessage.Role.ASSISTANT) { i++; continue }

            val toolUses = msg.contentParts.filterIsInstance<AgentContentPart.ToolUse>()
            if (toolUses.isEmpty()) { i++; continue }

            // [T-android-responses-tool-id-normalize] Keys, not raw ids -
            // see dropOrphanedToolParts. On raw ids a call stored "call|fc"
            // whose result carried the bare call id got a fake "interrupted"
            // result here, and its REAL result was then deleted as an orphan.
            val toolUseIds = toolUses.map { com.openminis.app.provider.ToolPairing.key(it.id) }.toSet()

            // Check next message for matching tool_results
            val next = agentHistory.getOrNull(i + 1)
            val nextResultIds = next?.contentParts
                ?.filterIsInstance<AgentContentPart.ToolResult>()
                ?.map { com.openminis.app.provider.ToolPairing.key(it.id) }?.toSet() ?: emptySet()

            val missingIds = toolUseIds - nextResultIds
            if (missingIds.isEmpty()) { i++; continue }

            // Some tool_uses have no matching tool_result in the next message.
            // If next message is a user message, add the missing results to it.
            // Otherwise, inject a new user message with placeholder results.
            val placeholders = toolUses.filter { com.openminis.app.provider.ToolPairing.key(it.id) in missingIds }.map { use ->
                AgentContentPart.ToolResult(
                    id = use.id, name = use.name,
                    content = "Tool execution was interrupted by an unexpected error.",
                    isError = true,
                )
            }
            Log.w(TAG, "sanitize: injecting ${placeholders.size} placeholder tool_result(s) after history[$i]")

            if (next != null && next.role == LLMMessage.Role.USER &&
                next.contentParts.any { it is AgentContentPart.ToolResult }) {
                // Append missing results to the existing user message
                agentHistory[i + 1] = next.copy(
                    contentParts = next.contentParts + placeholders
                )
            } else {
                // Insert a new user message with just the placeholder results
                agentHistory.add(i + 1, LLMMessage(
                    role = LLMMessage.Role.USER, content = "",
                    contentParts = placeholders,
                ))
            }
            i++
        }

        // Remove orphaned tool_results (result IDs not found in any tool_use)
        val allToolUseIds = agentHistory.flatMap { it.contentParts }
            .filterIsInstance<AgentContentPart.ToolUse>().map { com.openminis.app.provider.ToolPairing.key(it.id) }.toSet()
        val iter = agentHistory.listIterator()
        while (iter.hasNext()) {
            val msg = iter.next()
            if (msg.role != LLMMessage.Role.USER) continue
            val cleaned = msg.contentParts.filter { part ->
                part !is AgentContentPart.ToolResult || com.openminis.app.provider.ToolPairing.key(part.id) in allToolUseIds
            }
            if (cleaned.isEmpty() && msg.content.isBlank()) {
                iter.remove()
            } else if (cleaned.size < msg.contentParts.size) {
                iter.set(msg.copy(contentParts = cleaned))
            }
        }
    }

    internal fun unwrapFlowException(e: Throwable): Throwable {
        var cause: Throwable? = e
        while (cause != null) {
            if (cause is com.openminis.app.data.model.LLMError) return cause
            cause = cause.cause
        }
        return e
    }

    /**
     * Compute max output tokens that fits within the remaining context window.
     * Logic mirrors iOS's dynamicMaxTokens():
     *   result = min(provider.defaultMaxTokens, max(contextWindow - inputTokens, MIN_MAX_TOKENS))
     *
     * @param provider The current LLM provider (carries defaultMaxTokens).
     * @param lastContextTokens API-reported input token count from the last call (0 = first call).
     */
    internal fun dynamicMaxTokens(provider: LLMProvider, lastContextTokens: Int = 0): Int {
        val model = currentModel ?: return minOf(GLOBAL_MAX_TOKENS_CEILING, provider.defaultMaxOutputTokens)
        // Ceiling: min(global cap, model.maxOutputTokens-or-provider-default).
        // The global cap means we never send more than 128K regardless of
        // what the model claims it can output.
        val maxOutputCeiling = minOf(GLOBAL_MAX_TOKENS_CEILING, provider.effectiveMaxOutputTokens(model))
        // Context window: model.contextWindow if known, else the shared
        // model-id heuristic. [T-anthropic-context-window] Route through
        // LLMModel.contextWindowTokens so the corrected Claude-1M / Gemini-1M
        // values apply here too, instead of the stale local "everything 200K"
        // copy that under-reported modern Claude/Gemini windows.
        // [T-ctx-user-cap] Route through the resolver so a group cap narrows the
        // output budget too. This used to read model.contextWindowTokens
        // directly, so a capped group still sized max_tokens against the
        // model's full native window — iOS has always folded the cap in here.
        val contextWindow = effectiveContextWindowTokens()?.takeIf { it > 0 }
            ?: model.contextWindowTokens
        if (contextWindow <= 0) return maxOutputCeiling
        val inputTokens = if (lastContextTokens > 0) lastContextTokens else 0
        val remaining = contextWindow - inputTokens
        // [T-ctx-overflow-hard-stop] The input already does not fit; the clamp
        // below would quietly turn a negative remaining back into MIN_MAX_TOKENS
        // and send anyway. The guards treat overflow as NEEDS_COMPACT now, so
        // reaching here means one was bypassed — say so instead of hiding it.
        if (remaining <= 0) {
            android.util.Log.w(
                TAG,
                "dynamicMaxTokens: input $inputTokens EXCEEDS window $contextWindow " +
                    "(over by ${inputTokens - contextWindow}) — compaction guard should have fired",
            )
        }
        val clamped = maxOf(remaining, MIN_MAX_TOKENS)
        val result = minOf(maxOutputCeiling, clamped)
        if (result < maxOutputCeiling) {
            android.util.Log.i(TAG, "dynamicMaxTokens: $result (remaining=$remaining, ceiling=$maxOutputCeiling, window=$contextWindow, input=$inputTokens, model=${model.id})")
        }
        return result
    }

    // ─── Context Window Offload ──────────────────────────────────────────────
    //
    // Mirrors iOS `AIChatViewModel.swift`:
    //   - estimateContextTokens()        (line 7451)
    //   - offloadContextIfNeeded()       (line 7481)
    // Per-tool writers live in [com.openminis.app.data.ContextOffload].
    //
    // The agent loop calls [offloadContextIfNeeded] once per turn just before
    // the next API call. When token usage crosses the policy threshold, large
    // tool outputs in older messages are written to disk under
    // `filesDir/minis-sessions/<sid>/offloads/tools/` and replaced in
    // [agentHistory] by `[CONTEXT OFFLOADED] … <linux path>` stubs. The model
    // can later `file_read` the path to retrieve the original content.
    //
    // Why this matters: without offloading, a session that runs many large
    // shell tools fills the context window and either trips compact (lossy)
    // or hits the model's context-exhausted error. Offload is lossless —
    // the data still exists, just on disk instead of in-prompt.

    /**
     * Char-based fallback estimate when the API hasn't reported a token
     * baseline yet (first call in a turn). Mirrors iOS line 7451.
     *
     * Uses ~3.5 chars per token for mixed text + adds the tokenizer's
     * image-aware count for image bytes. Underestimates JSON-heavy tool
     * inputs slightly but is adequate as a "should we offload" gate —
     * offload itself ranks candidates by [ContextSizeMeter.estimateTokens]
     * per part.
     */
    private fun estimateContextTokens(): Int {
        var totalChars = 0
        var imageTokens = 0
        for (msg in agentHistory) {
            for (part in msg.contentParts) {
                when (part) {
                    is AgentContentPart.Text -> totalChars += part.text.length
                    is AgentContentPart.ToolUse -> totalChars += part.input.toString().length
                    is AgentContentPart.ToolResult -> {
                        totalChars += part.content.length
                        part.imageData?.let { imageTokens += BPETokenizer.countImageTokens(it) }
                    }
                    is AgentContentPart.ImageData -> {
                        imageTokens += BPETokenizer.countImageTokens(part.data)
                    }
                }
            }
        }
        return (totalChars / 3.5).toInt() + imageTokens
    }

    /**
     * Approximate token count for a single agent content part. Used to rank
     * offload candidates by size. Matches iOS `BPETokenizer.countPartTokens`
     * — text uses BPE, images use the grid-cell heuristic.
     */
    private fun countPartTokens(part: AgentContentPart): Int = when (part) {
        is AgentContentPart.Text -> BPETokenizer.countTokens(part.text)
        is AgentContentPart.ToolUse -> BPETokenizer.countTokens(part.input.toString())
        is AgentContentPart.ToolResult -> {
            BPETokenizer.countTokens(part.content) +
                (part.imageData?.let { BPETokenizer.countImageTokens(it) } ?: 0)
        }
        is AgentContentPart.ImageData -> BPETokenizer.countImageTokens(part.data)
    }

    /**
     * [T-android-offload-scan-range] First raw [agentHistory] index the offload
     * scanner needs to look at. Port of iOS `offloadScanStartIndex` (5a9c5bfcd).
     *
     * Compact-v2 keeps the raw history and overlays a marker; what reaches the
     * model is [effectiveAgentHistoryUncounted] — a short warm-up before the
     * anchor (whose tool results over 1000 chars are already pruned there) plus
     * everything after it. Scanning from 0 walked the compacted part too, and
     * offloading those parts "freed" tokens that were never being sent, so the
     * real usage barely moved and the offload fired again on the next turn.
     *
     * Mirrors that function's anchor resolution: every case it degrades to full
     * history (no summary / marker, v1, unresolved anchor) returns 0, the
     * previous behaviour.
     */
    private fun offloadScanStartIndex(): Int {
        if (_compactSummary.value.isNullOrBlank()) return 0
        val marker = _cachedLatestMarker ?: return 0
        if (marker.version < 2) return 0
        val anchorId = marker.lastCompactedMessageId?.takeIf { it.isNotEmpty() } ?: return 0
        val anchorIdx = agentHistory.indexOfLast { it.dbMessageId == anchorId }
        return if (anchorIdx < 0) 0 else anchorIdx + 1
    }

    /**
     * [T-android-offload-warmup-scan] Raw [agentHistory] indices of the
     * pre-anchor warm-up messages that [effectiveAgentHistoryUncounted]
     * actually sends, plus the tool ids whose parts it prunes there. Port of
     * iOS `offloadWarmUpScanPlan` (155501fcd).
     *
     * [offloadScanStartIndex] starts AFTER the anchor, but compact-v2 still
     * sends up to [COMPACT_KEEP_RECENT_USER_TURNS] user turns (≤ 100 messages)
     * before it, pruned only of tool results over 1000 chars and their calls:
     * file_write/file_edit arguments, 501–1000-char results and images there
     * go out on every request, yet could no longer be offloaded. This mirrors
     * that function's steps exactly — same walk-back, same > 1000 prune, a
     * text-only message always kept, emptied messages dropped, leading
     * non-user peeled, the per-marker warm-up trim applied only when already
     * decided — so nothing unsent is scanned. Empty whenever that function
     * sends no warm-up (no summary / marker, v1, unresolved anchor).
     */
    private fun offloadWarmUpScanPlan(): Pair<List<Int>, Set<String>> {
        val none = emptyList<Int>() to emptySet<String>()
        if (_compactSummary.value.isNullOrBlank()) return none
        val marker = _cachedLatestMarker ?: return none
        if (marker.version < 2) return none
        val anchorId = marker.lastCompactedMessageId?.takeIf { it.isNotEmpty() } ?: return none
        val anchorIdx = agentHistory.indexOfLast { it.dbMessageId == anchorId }
        if (anchorIdx < 0) return none
        val priorIdx = walkBackUserTurnsBounded(
            anchorIdx = anchorIdx,
            maxUserTextTurns = COMPACT_KEEP_RECENT_USER_TURNS,
            maxMessages = 100,
        ).priorIdx ?: return none
        if (priorIdx > anchorIdx) return none
        return warmUpScanIndices(agentHistory, priorIdx, anchorIdx, warmUpDropByMarker[marker.id])
    }

    /**
     * Offload candidate descriptor. `msgIdx` and `partIdx` index back into
     * [agentHistory] so we can mutate the part in place after writing the
     * stub to disk.
     */
    private data class OffloadCandidate(
        val msgIdx: Int,
        val partIdx: Int,
        val tokens: Int,
        val bytes: Int,
        val toolId: String,
        val toolName: String,
    )

    /**
     * Walk [agentHistory], identify large tool outputs in the older
     * (non-protected) message range, and offload the highest-token ones to
     * disk until we're back under [ContextPolicy.offloadTarget]. Mirrors iOS
     * `offloadContextIfNeeded(model:lastContextTokens:force:)` (line 7481).
     *
     * Protection rules (parity with iOS line 7535):
     *   - Last 4 messages are never offloaded — the model needs them
     *     verbatim to plan the current turn coherently.
     *   - Already-offloaded parts (prefix [ContextOffload.OFFLOADED_PREFIX])
     *     are skipped — second pass would rewrite the stub uselessly.
     *
     * Eligibility (parity with iOS lines 7556-7596):
     *   - `ToolResult` with content > 500 chars OR image data > 1 KB
     *   - `ToolUse` for `file_write` / `file_edit` whose `content` arg > 500 chars
     *   - bare `ImageData` part > 1 KB
     *
     * Candidates are sorted by ContextSizeMeter's token estimate descending
     * and offloaded greedily (freed = the calibrated estimate) until current
     * usage drops below [policy.offloadTarget] (or all
     * candidates are exhausted). When [force] is true, all eligible
     * candidates are offloaded regardless of remaining headroom — used by
     * post-compact code paths to slim down the kept-tail aggressively.
     */
    internal fun offloadContextIfNeeded(
        contextWindow: Int,
        lastContextTokens: Int,
        force: Boolean = false,
    ) {
        val sid = activeSessionId
        // [T-ctx-user-cap] The caller passes the already-capped window, so the
        // policy must be built the same way the capacity guards build it —
        // otherwise a 32K cap lands in the native small-window tier and
        // disables offload (offloadThreshold == 0) for a model that has ample
        // room to offload.
        val policy = currentContextPolicy()?.takeIf { it.second == contextWindow }?.first
            ?: ContextPolicy.forContextWindow(contextWindow)

        if (!force && policy.offloadThreshold == 0) {
            // Small-window tier: offload disabled — UI surfaces "exhausted"
            // when the user crosses the threshold. Nothing to do here.
            return
        }

        val effectiveTokens =
            if (lastContextTokens > 0) lastContextTokens else estimateContextTokens()

        if (!force && effectiveTokens < policy.offloadThreshold) {
            // Below threshold — no work needed. Caller logs at debug level
            // via dynamicMaxTokens; we stay silent to keep logs readable.
            return
        }

        val targetTokens = if (force) 0 else policy.offloadTarget
        val beforeTokens = effectiveTokens
        var currentTokens = effectiveTokens
        val pct = (effectiveTokens.toLong() * 100 / contextWindow.coerceAtLeast(1)).toInt()
        val remaining = contextWindow - beforeTokens

        AppLogger.info(TAG, "━━━ Context Offload Triggered ━━━")
        AppLogger.info(TAG, "  Window: $contextWindow tokens")
        AppLogger.info(TAG, "  Before: $beforeTokens tokens ($pct% of window, ~$remaining remaining)")
        if (force) {
            AppLogger.info(TAG, "  Mode: FORCE — offloading all eligible candidates")
        } else {
            AppLogger.info(TAG, "  Threshold: ${policy.offloadThreshold} → Target: $targetTokens")
            AppLogger.info(TAG, "  Need to free: ~${beforeTokens - targetTokens} tokens")
        }
        AppLogger.info(TAG, "  Agent history: ${agentHistory.size} messages")

        val protectedCount = minOf(4, agentHistory.size)
        val candidateUpper = agentHistory.size - protectedCount
        // [T-android-offload-scan-range] Start after the compaction anchor:
        // what lies before it never reaches the model (see
        // [offloadScanStartIndex]). iOS 5a9c5bfcd.
        val scanStart = minOf(offloadScanStartIndex(), candidateUpper)
        AppLogger.info(
            TAG,
            "  Scanning messages $scanStart..<$candidateUpper (last $protectedCount protected, " +
                "$scanStart before the compaction anchor skipped)",
        )
        // [T-android-offload-scan-range] Ranking and the "enough freed" check
        // use ContextSizeMeter's estimate calibrated like
        // measureOutboundContextTokens — the scale `lastContextTokens` is on —
        // instead of BPETokenizer.countTokens, which (with no vocab loaded)
        // is a flat chars/3: it under-counted CJK about 3x, so offload stopped
        // "enough freed" too early on English and overshot on CJK. iOS
        // d302de846.
        val calibrationRatio = contextCalibrationRatio()

        val candidates = mutableListOf<OffloadCandidate>()
        var skippedAlreadyOffloaded = 0
        var skippedTooSmall = 0
        var skippedUnanswered = 0
        // [T-offload-toolinput-guards GH#374] Tool-use ids that already have a
        // matching tool_result — calls that demonstrably finished. Only their
        // arguments may be pruned. Collected over the WHOLE history, not the
        // candidate range, because a call inside the range is answered by a
        // result that usually sits outside it. A call in the range is answered
        // by a result AFTER it, so starting at the range start loses nothing.
        // [T-android-offload-warmup-scan] The warm-up before the anchor is sent
        // too: scan the parts of it that survive the send-time prune, and
        // collect answered calls from its first message.
        val warmUp = offloadWarmUpScanPlan()
        val warmUpIndices = warmUp.first.filter { it < scanStart }
        val answeredFrom = minOf(warmUpIndices.firstOrNull() ?: scanStart, scanStart)
        if (warmUpIndices.isNotEmpty()) {
            AppLogger.info(
                TAG,
                "  Warm-up before the anchor: scanning ${warmUpIndices.size} sent message(s) " +
                    "(${warmUp.second.size} pruned tool id(s) skipped)",
            )
        }
        val answeredToolUseIds: Set<String> = buildSet {
            for (m in agentHistory.subList(answeredFrom, agentHistory.size)) {
                for (pt in m.contentParts) {
                    if (pt is AgentContentPart.ToolResult) add(pt.id)
                }
            }
        }

        for (msgIdx in warmUpIndices + (scanStart until candidateUpper)) {
            val msg = agentHistory[msgIdx]
            val inWarmUp = msgIdx < scanStart
            for ((partIdx, part) in msg.contentParts.withIndex()) {
                // [T-android-offload-warmup-scan] Parts the send-time prune drops
                // from the warm-up never reach the model: offloading them would
                // "free" nothing and replace a dropped part with a sent stub.
                if (inWarmUp) {
                    val prunedId = when (part) {
                        is AgentContentPart.ToolUse -> part.id
                        is AgentContentPart.ToolResult -> part.id
                        else -> null
                    }
                    if (prunedId != null && prunedId in warmUp.second) continue
                }
                when (part) {
                    is AgentContentPart.ToolResult -> {
                        if (ContextOffload.isOffloadPlaceholder(part.content)) {
                            skippedAlreadyOffloaded++
                            continue
                        }
                        val hasLargeContent = part.content.length > 500
                        val hasLargeImage = (part.imageData?.size ?: 0) > 1024
                        if (!hasLargeContent && !hasLargeImage) {
                            skippedTooSmall++
                            continue
                        }
                        val tokens = ContextSizeMeter.estimateTokens(part)
                        val bytes = part.content.toByteArray(Charsets.UTF_8).size +
                            (part.imageData?.size ?: 0)
                        candidates.add(OffloadCandidate(msgIdx, partIdx, tokens, bytes, part.id, part.name))
                    }
                    is AgentContentPart.ToolUse -> {
                        if (part.name != "file_write" && part.name != "file_edit") continue
                        val content = part.input.optString("content", "")

                        // [T-offload-toolinput-guards GH#374] The two guards the
                        // ToolResult branch above has always had.
                        //
                        // 1. Already pruned. The flag is authoritative (only the
                        //    offloader sets it); the text test covers history
                        //    persisted before the flag existed and stubs synced
                        //    from an older peer. Re-pruning would write a second
                        //    file whose notice replaces the first, losing the
                        //    path to the real content.
                        if (part.isOffloadedArgument ||
                            ContextOffload.isOffloadPlaceholder(content)
                        ) {
                            skippedAlreadyOffloaded++
                            continue
                        }

                        // 2. Not yet answered. Pruning the argument of a call with
                        //    no tool_result rewrites something still in flight.
                        //    Both offload triggers currently run outside that
                        //    window, so this cannot bite yet; asserted here so the
                        //    invariant is local to the scanner rather than resting
                        //    on call-site ordering a refactor could change.
                        if (part.id !in answeredToolUseIds) {
                            skippedUnanswered++
                            continue
                        }

                        if (content.length <= 500) continue
                        val tokens = ContextSizeMeter.estimateTokens(part)
                        val bytes = content.toByteArray(Charsets.UTF_8).size
                        candidates.add(OffloadCandidate(msgIdx, partIdx, tokens, bytes, part.id, part.name))
                    }
                    is AgentContentPart.ImageData -> {
                        if (part.data.size <= 1024) {
                            skippedTooSmall++
                            continue
                        }
                        val tokens = ContextSizeMeter.estimateTokens(part)
                        // Synthesize a tool id since bare images don't carry one.
                        val synthId = "img${msgIdx}_$partIdx"
                        candidates.add(OffloadCandidate(msgIdx, partIdx, tokens, part.data.size, synthId, "image"))
                    }
                    is AgentContentPart.Text -> Unit
                }
            }
        }

        // Largest first by ESTIMATED tokens — not bytes: an image is megabytes
        // but ~1-2k tokens (pixel-based), and CJK is 3 bytes per ~1 token.
        candidates.sortByDescending { it.tokens }
        val totalCandidateTokens = candidates.sumOf { it.tokens }
        AppLogger.info(TAG, "  Candidates: ${candidates.size} parts (~$totalCandidateTokens est. tokens total)")
        AppLogger.info(
            TAG,
            "  Skipped: $skippedAlreadyOffloaded already offloaded, $skippedTooSmall too small, " +
                "$skippedUnanswered unanswered tool calls",
        )

        var offloadedCount = 0
        var freedTokens = 0

        for (candidate in candidates) {
            if (currentTokens <= targetTokens) break
            // Same scale as the usage it is subtracted from; the stub's
            // "~N tokens" uses the same number.
            val candidateTokens = ContextSizeMeter.calibrated(candidate.tokens, calibrationRatio)

            val msg = agentHistory[candidate.msgIdx]
            val parts = msg.contentParts.toMutableList()
            val part = parts[candidate.partIdx]
            var linuxPath = ""

            val newPart: AgentContentPart? = when (part) {
                is AgentContentPart.ToolResult -> {
                    // [T-android-offload-readback] (GH#343) When this result is
                    // the agent reading back a file we already offloaded, the
                    // bytes are on disk at the path in file_read's own header.
                    // Re-stub against THAT path instead of writing a byte-for-
                    // byte duplicate under a new name.
                    val readbackPath = if (part.name == "file_read") {
                        ContextOffload.offloadReadbackPath(part.content)
                    } else {
                        null
                    }
                    if (readbackPath != null) {
                        linuxPath = readbackPath
                        AppLogger.info(
                            TAG,
                            "  offload readback: reusing existing $readbackPath " +
                                "(no duplicate file written)",
                        )
                    } else if (part.content.length > 500) {
                        linuxPath = ContextOffload.offloadContent(
                            context, sid, part.content,
                            toolId = part.id, toolName = part.name,
                        )
                    }
                    val imgPath = part.imageData?.let { data ->
                        if (data.size > 1024) {
                            ContextOffload.offloadImage(
                                context, sid, data,
                                toolId = part.id,
                                mimeType = part.imageMimeType ?: "image/png",
                            )
                        } else ""
                    } ?: ""
                    if (linuxPath.isEmpty()) linuxPath = imgPath
                    val stub = ContextOffload.stub(candidateTokens, candidate.bytes, linuxPath)
                    part.copy(content = stub, imageData = null, imageMimeType = null)
                }
                is AgentContentPart.ToolUse -> {
                    val content = part.input.optString("content", "")
                    linuxPath = ContextOffload.offloadContent(
                        context, sid, content,
                        toolId = part.id, toolName = part.name,
                    )
                    val newInput = org.json.JSONObject(part.input.toString())
                    // [T-offload-stub-system-reminder GH#374] A pruned ARGUMENT
                    // gets the <system-reminder> notice, not the content-shaped
                    // legacy text: this value goes back to the model as its own
                    // prior call, and the old wording invited it to copy the
                    // placeholder into the next write.
                    newInput.put(
                        "content",
                        ContextOffload.prunedArgumentNotice(
                            candidateTokens, candidate.bytes, linuxPath,
                        ),
                    )
                    part.copy(input = newInput, isOffloadedArgument = true)
                }
                is AgentContentPart.ImageData -> {
                    linuxPath = ContextOffload.offloadImage(
                        context, sid, part.data,
                        toolId = candidate.toolId,
                        mimeType = part.mimeType,
                    )
                    // Bare ImageData has no toolUseId pairing — replace with a
                    // text part carrying the stub. Mirrors iOS line 7653.
                    AgentContentPart.Text(
                        ContextOffload.stub(candidateTokens, candidate.bytes, linuxPath),
                    )
                }
                is AgentContentPart.Text -> null
            }

            if (newPart == null) continue
            parts[candidate.partIdx] = newPart
            agentHistory[candidate.msgIdx] = msg.copy(contentParts = parts)

            currentTokens -= candidateTokens
            freedTokens += candidateTokens
            offloadedCount++
            val afterPct = (currentTokens.toLong() * 100 / contextWindow.coerceAtLeast(1)).toInt()
            AppLogger.info(
                TAG,
                "  ✂ Offloaded #$offloadedCount: [${candidate.toolName}] id:${candidate.toolId.take(8)} ~$candidateTokens tokens (${candidate.bytes} bytes) → $linuxPath [now $currentTokens ($afterPct%)]",
            )
        }

        if (offloadedCount > 0) {
            val afterPct = (currentTokens.toLong() * 100 / contextWindow.coerceAtLeast(1)).toInt()
            AppLogger.info(TAG, "━━━ Context Offload Complete ━━━")
            AppLogger.info(TAG, "  Parts offloaded: $offloadedCount")
            AppLogger.info(TAG, "  Tokens freed: ~$freedTokens")
            AppLogger.info(TAG, "  Before: $beforeTokens/$contextWindow ($pct%)")
            AppLogger.info(TAG, "  After:  $currentTokens/$contextWindow ($afterPct%)")
            AppLogger.info(TAG, "━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━")
        }
    }

    /**
     * [T-scheduled-tool-prefill] The scripted first turn for [prefill], or null
     * when there is nothing to run. Calls to a tool this session does not offer
     * are dropped with a warning: a history showing the model calling a tool
     * it was never given is one it could not have produced, so the prompt is
     * left to the model instead — the behaviour a task had before prefill.
     */
    internal fun scriptedTurnFor(
        prefill: List<com.openminis.app.scheduled.PrefilledToolCall>,
    ): com.openminis.app.scheduled.ScriptedToolTurn? {
        if (prefill.isEmpty()) return null
        val available = agentTools.map { it.name }.toSet()
        val turn = com.openminis.app.scheduled.ScriptedToolTurn.from(prefill, available)
        if (turn == null || turn.calls.size < prefill.size) {
            AppLogger.warning(
                TAG_STREAM,
                "[ScheduledPrefill] dropped ${prefill.size - (turn?.calls?.size ?: 0)} of ${prefill.size} " +
                    "prefilled call(s) [${prefill.joinToString { it.toolName }}] — tool unavailable or invalid; " +
                    "the model decides for itself",
            )
        }
        return turn
    }

    /**
     * [37084/37087] Turn-end work: the diff line and the evidence check.
     *
     * Both are best-effort and both are gated by their own flags. Neither can
     * fail the turn: the answer is already written, and a bookkeeping error must
     * not turn a finished answer into an error bubble.
     */
    private suspend fun onTurnComplete() {
        val since = turnStartedAtMs
        if (since <= 0L) return

        // [37084] Summary line for the user.
        runCatching {
            com.openminis.app.ozel.TurnSummaryBridge
                .summarizeTurn(context, activeSessionId, since)
                ?.let { _ozelNotice.tryEmit(it) }
        }

        // [37087] Did the answer claim completion without proof?
        runCatching {
            // The last assistant text of the turn, straight from the canonical
            // list — no separate copy to keep in sync.
            val claim = _messages.value.lastOrNull { it.role == "assistant" }?.content.orEmpty()
            if (claim.isNotBlank()) {
                val result = com.openminis.app.ozel.EvidenceRecorder.checkTurnEnd(
                    ctx = context,
                    sessionId = activeSessionId,
                    claimText = claim,
                    turnIndex = (turnStartedAtMs / 1000L).toInt(),
                )
                if (result is com.openminis.app.agent.evidence.ClaimCheck.Rejected) {
                    AppLogger.info(
                        TAG,
                        "[evidence] claim without proof: ${result.reason}",
                    )
                }
            }
        }
    }

    internal suspend fun runAgentLoop(
        provider: LLMProvider,
        systemPrompt: String?,
        fallbackProviders: List<FallbackCandidate> = emptyList(),
        fallbackStrategy: com.openminis.app.data.model.FallbackStrategy = com.openminis.app.data.model.FallbackStrategy.default,
        // [T-scheduled-tool-prefill] Tool calls already decided for this
        // loop's first turn. See [pendingScriptedTurn] below.
        prefill: List<com.openminis.app.scheduled.PrefilledToolCall> = emptyList(),
    ) {
        // [T-android-stop-late-write] Bracket the loop with its turn token.
        // Stop bumps the token (cancelStream -> liveTurn.cancel), and the end
        // here clears it only while it is still this loop's own, so a resume
        // that already started the next turn keeps its token.
        val turnGen = liveTurn.begin()
        try {
            runAgentLoopBody(provider, systemPrompt, fallbackProviders, fallbackStrategy, prefill, turnGen)
            // [37084] What changed this turn, as one line. Never throws: a
            // summary that breaks a finished turn is worse than no summary.
            runCatching { onTurnComplete() }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            // [stop-diag] Logged and rethrown; behaviour unchanged.
            AppLogger.info(TAG_STREAM, "[stop-diag] runAgentLoop EXIT reason=cancelled sid=$activeSessionId cause=${ce.message}")
            throw ce
        } catch (t: Throwable) {
            AppLogger.warning(TAG_STREAM, "[stop-diag] runAgentLoop EXIT reason=error sid=$activeSessionId error=${t.javaClass.simpleName}: ${t.message?.take(200)}")
            throw t
        } finally {
            liveTurn.end(turnGen)
            // [T-user-ask-deferred-live-batch] A batch this run never stored
            // (stopped, failed) no longer holds back its deferred asks.
            com.openminis.app.agent.userask.UserAskCenter.releaseUnstoredDeferred(activeSessionId)
        }
    }


    /**
     * Finalize the current assistant message when [runAgentLoop] hits the
     * MAX_AGENT_TURNS ceiling. Drops the streaming/awaiting flags so the
     * "thinking" indicator clears, writes an inline error explaining *why*
     * we stopped, and arms canResume so the user can continue from here.
     * Mirrors iOS AIChatViewModel.swift:4922-4929 pattern (canResume + error).
     */
    internal fun finalizeAtTurnLimit(
        assistantId: String,
        text: String,
        blocks: List<AssistantBlock>,
    ) {
        updateAssistantMessage(
            assistantId, text, false, blocks,
            isAwaitingModelResponse = false,
        )
        // [T-android-thinking-indicator-linger] updateAssistantMessage drains
        // _streamingById[assistantId] above, but the agent loop ran on
        // Dispatchers.IO while this finalize hops to Main — a late streaming
        // delta can re-add the side-channel entry AFTER the drain, and since
        // the loop has now exited no further isStreaming=false write will ever
        // clear it. mergeStreamingOverlay (ChatScreen) forces isStreaming=true
        // on any message with a side-channel entry, so that orphan keeps the
        // "thinking" row alive forever. Defensively drop the entry here as the
        // last Main-thread write of this turn.
        // [T-android-stream-flush-review] Cancel the trailing flush too, so it
        // can't re-add this orphan entry after we drop it on the error path.
        clearStreamFlushState(assistantId)
        if (_streamingById.value.containsKey(assistantId)) {
            _streamingById.value = _streamingById.value - assistantId
        }
        // [T-agent-wrapup-turn] Name the cap that applied: a helper stops at
        // helperConfig.maxTurns, not the chat's MAX_AGENT_TURNS.
        val cap = helperConfig?.maxTurns ?: MAX_AGENT_TURNS
        setInlineError(
            if (helperConfig != null)
                "The agent stopped after its $cap tool rounds without a final answer."
            else
                "Stopped after $cap agent turns to prevent runaway " +
                    "tool use. The model kept calling tools without finishing — tap " +
                    "Resume to continue from here, or send a new message to start over.",
        )
        // [T-android-group-pause-badge-restamp] A LIVE interruption just
        // happened: this is a real entry into the paused state, so the
        // badge's 24h freshness stamp must be refreshed. Cancel any
        // unconsumed re-detection mark left by a prior load so it cannot
        // suppress the re-stamp here.
        markLiveInterruption()
        _canResume.value = true
    }

    /**
     * Instance entry point used by the tool-dispatch path. The real logic lives
     * in the companion so tests can reach it without a ChatViewModel.
     */
    internal fun preflightValidateToolCall(
        name: String,
        args: JSONObject,
        tools: List<AgentToolDefinition>,
    ): String? = preflightValidateToolCallImpl(name, args, tools)

    internal suspend fun executeTool(
        name: String,
        argsJson: String,
        toolId: String,
        toolBlocks: MutableList<AssistantBlock>,
        assistantId: String,
        currentText: String,
    ): ToolExecutionResult {
        // T330: tri-state permission gating moved into the offload IPC
        // handler (OffloadGate). The CLIs land there whether the LLM
        // emitted a named tool call or a raw shell command, so the gate
        // is consistent across both paths. The pre-check that lived here
        // (`permissionTools = {calendar, location, …}`) was effectively
        // dead since these tools have no native ChatViewModel executor
        // — they always fall through to shell_execute or the offload
        // bridge, which is now where checkPermission runs.
        // [MINIS-OZEL 11.5 · 37060] A member's belt is enforced here as well as
        // in the schema, for the same replay reason `browser_use` is gated at the
        // dispatcher: a model re-emitting a call from an earlier turn, or a schema
        // built before the member was marked, must not execute a tool the member
        // does not hold. Without this, `team_run` from a member would still run —
        // the schema only stops well-behaved models.
        val member = memberConfig
        if (member != null) {
            // [37063] A shell the user has taken over is not the agent's. Checked
            // before the belt so the refusal names the takeover rather than
            // "you do not have shell_execute", which would be a lie — it does.
            if (name == "shell_execute" && !member.terminal.agentMayRun()) {
                val t = try { JSONObject(argsJson).optString("tool_title", name) } catch (_: Exception) { name }
                return ToolExecutionResult(member.terminal.agentRefusal(), success = false, toolTitle = t)
            }
            val belt = com.openminis.app.agent.team.MemberToolBelt.resolve(
                com.openminis.app.agent.AgentKind.MEMBER, member.role, member.tools,
            )
            if (name !in belt) {
                val title = try { JSONObject(argsJson).optString("tool_title", name) } catch (_: Exception) { name }
                return ToolExecutionResult(
                    com.openminis.app.agent.team.MemberToolBelt.refusal(name, member.role, member.tools),
                    success = false,
                    toolTitle = title,
                )
            }
            // [37064] Publish the running tool so the run screen can answer "why
            // has this member been quiet for forty seconds". Best-effort: a badge
            // that fails to update must never fail the tool call.
            runCatching {
                com.openminis.app.agent.team.CouncilLiveRegistry
                    .memberTool(member.runId, member.memberName, name)
            }
        }
        val toolTitle = try { JSONObject(argsJson).optString("tool_title", name) } catch (_: Exception) { name }

        // [OZEL 37080] Onay kapısı. Placed after the member belt (a member that
        // may not run shell_execute must hear that reason, not an approval
        // prompt) and before every executor, so no path can start a command the
        // policy has not seen. `null` = this tool is not classified at all.
        // Gated on either flag: the approval card needs APPROVAL_GATE, the plan
        // card needs PLAN_PREVIEW, and PolicyGate decides per call which applies.
        if (com.openminis.app.data.OzelFeatures.isEnabled(
                context, com.openminis.app.data.OzelFeatures.Feature.APPROVAL_GATE,
            ) || com.openminis.app.data.OzelFeatures.isEnabled(
                context, com.openminis.app.data.OzelFeatures.Feature.PLAN_PREVIEW,
            )
        ) {
            runCatching {
                com.openminis.app.ozel.PolicyGate.gate(
                    ctx = context,
                    sessionId = activeSessionId,
                    folderId = _projectId.value,
                    toolName = name,
                    argsJson = argsJson,
                )
            }.getOrNull()?.let { decision ->
                if (!decision.allowsRun()) {
                    return ToolExecutionResult(decision.forAgent(), success = false, toolTitle = toolTitle)
                }
            }
        }

        return when (name) {
            FileReadTool.NAME -> {
                val result = FileReadTool.execute(argsJson, fsSessionId, context)
                // Record skill usage when SKILL.md under /var/minis/skills/<id>/ is read.
                if (result.success) {
                    runCatching {
                        val readPath = JSONObject(argsJson).optString("path", "")
                        if (readPath.isNotEmpty()) {
                            skillRepository?.skillIdFromPath(readPath)?.let { sid ->
                                skillRepository.recordSkillUse(sid)
                            }
                        }
                    }
                }
                result
            }
            FileWriteTool.NAME -> FileWriteTool.execute(argsJson, fsSessionId, context).also {
                if (it.success) maybeReloadSkillsForPath(argsJson)
            }
            FileEditTool.NAME -> FileEditTool.execute(argsJson, fsSessionId, context).also {
                if (it.success) maybeReloadSkillsForPath(argsJson)
            }
            // T178: pass sessionId + context so read_image routes through
            // resolveSessionHostPath like file_read/write/edit do — without
            // these, the tool consults the global last-writer-wins
            // bindMounts map and would surface another session's
            // /var/minis/{workspace,attachments,offloads,browser} files.
            ReadImageTool.NAME -> executeReadImageTool(argsJson)
            "shell_execute" -> executeShellCommand(argsJson, toolId, toolBlocks, assistantId, currentText).also {
                // [T-android-skill-scan-parity] Stands in for the iOS fakefs
                // notifier: a shell command may have cloned, edited or removed a
                // skill. The repository compares a directory signature in the
                // background and only reloads when /var/minis/skills changed.
                skillRepository?.requestReload("shell_execute")
            }
            // [T-tools-granular-switches] Refuse a switched-off tool at the
            // dispatcher too, not only by omitting it from the schema: a model
            // replaying an earlier turn (or a stale schema on a retried
            // request) can still emit the call, and executing it would ignore
            // the user's setting. Mirrors iOS's isToolEnabled guard in
            // AIChatViewModel+ConcurrentTools.
            "browser_use" ->
                if (com.openminis.app.tools.AgentToolSwitch.BROWSER.isEnabled(context)) {
                    executeBrowserUseTool(argsJson)
                } else {
                    toolDisabledResult("browser_use")
                }
            "memory_write" -> executeMemoryWriteTool(argsJson)
            // [2026-12-05] Görev sırası. Şema her zaman açık; dağıtıcıda
            // ayrıca kapı yok, çünkü liste kullanıcının kendi ekranıdır ve
            // kapatılabilir bir yetki değil (notların aksine).
            com.openminis.app.tools.PlanTool.NAME -> {
                ensurePlanLoaded()
                val r = com.openminis.app.tools.PlanTool.execute(argsJson, planStore, planDocStore)
                ToolExecutionResult(output = r.output, success = r.success)
            }
            // [MINIS-OZEL 11.1] The notebook. Gated at the dispatcher as well as
            // the schema, for the same replay reason as browser_use above.
            com.openminis.app.tools.NoteTool.NAME ->
                if (com.openminis.app.tools.AgentToolSwitch.NOTES.isEnabled(context) &&
                    com.openminis.app.data.OzelFeatures.isEnabled(
                        context,
                        com.openminis.app.data.OzelFeatures.Feature.NOTES,
                    )
                ) {
                    val r = com.openminis.app.tools.NoteTool.execute(
                        argsJson = argsJson,
                        context = context,
                        scopeFor = { global ->
                            if (global) {
                                com.openminis.app.data.repository.NoteStore.Scope.GLOBAL.wire
                            } else {
                                // The scope a note belongs to IS the caller's
                                // own id: a chat session here, a Station space
                                // inside a panel. That is the whole isolation
                                // mechanism for notes — no filtering later.
                                // [MINIS-OZEL 37073] Inside a project the id is
                                // the PROJECT, so every chat filed there shares
                                // these notes — which is what "her projenin
                                // kendine ait notları" asks for.
                                noteScopeWire()
                            }
                        },
                    )
                    ToolExecutionResult(output = r.output, success = r.success)
                } else {
                    toolDisabledResult("note")
                }
            // [MINIS-OZEL 11.3.1] The journal. Gated at the dispatcher as well
            // as in the schema: a replayed call from an older transcript must
            // not reach a feature the user switched off.
            com.openminis.app.tools.JournalTool.NAME ->
                if (com.openminis.app.tools.JournalTool.enabled(context)) {
                    val r = com.openminis.app.tools.JournalTool.execute(
                        argsJson = argsJson,
                        context = context,
                        sessionId = fsSessionId,
                    )
                    ToolExecutionResult(output = r.output, success = r.success)
                } else {
                    toolDisabledResult("journal")
                }
            // [37118] Sanal ekran. Sevk kapısı da var: eski bir konuşmadan
            // gelen tekrar oynatılmış `screen` çağrısı, kullanıcının kapattığı
            // bir yüzeye ulaşmamalı (journal/verify ile aynı gerekçe).
            com.openminis.app.tools.ScreenTool.NAME ->
                if (com.openminis.app.tools.ScreenTool.enabled(context)) {
                    val r = com.openminis.app.tools.ScreenTool.execute(
                        argsJson = argsJson,
                        context = context,
                    )
                    ToolExecutionResult(output = r.output, success = r.success)
                } else {
                    toolDisabledResult("screen")
                }
            // [MINIS-OZEL 11.3.1] Acceptance criteria. Same dispatcher gate as
            // the journal, for the same replay reason.
            com.openminis.app.tools.VerifyTool.NAME ->
                if (com.openminis.app.tools.VerifyTool.enabled(context)) {
                    val r = com.openminis.app.tools.VerifyTool.execute(
                        argsJson = argsJson,
                        context = context,
                        sessionId = fsSessionId,
                    )
                    ToolExecutionResult(output = r.output, success = r.success)
                } else {
                    toolDisabledResult("verify")
                }
            // [MINIS-OZEL 11.4 S2] team_run. This is the BLOCKING call by
            // design: a team run is a multi-round negotiation whose only useful
            // output is the finished report, so returning "started" would leave
            // the caller with nothing to act on. The loop's own budget bounds
            // it, and the tool schema says so.
            "team_run" -> {
                val o = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
                val team = o.optString("team", "").trim()
                val task = o.optString("task", "").trim()
                val title = o.optString("tool_title", "").ifEmpty { "team run" }
                when {
                    isHelper -> ToolExecutionResult(
                        "A sub agent cannot start a team: depth would be 2 and the " +
                            "budget would not be accountable to the conversation. " +
                            "Do the work yourself, or report back and let the parent run the team.",
                        false,
                        toolTitle = title,
                    )
                    // [37060] A member is already inside a team. This branch is
                    // unreachable through the schema (MemberToolBelt denies the
                    // tool) and through the belt guard in executeTool; it stays
                    // as the third line of defence for a replayed call, and so
                    // the refusal names the real reason instead of "unknown tool".
                    isMember -> ToolExecutionResult(
                        "A council member cannot start another team: you are already one of the " +
                            "agents on a team, and a nested run would split the budget with no one " +
                            "answerable for the result. Do your own step, ask a colleague with " +
                            "ask_teammate, or hand the work over with assign_task.",
                        false,
                        toolTitle = title,
                    )
                    team.isEmpty() || task.isEmpty() -> ToolExecutionResult(
                        "team_run needs both `team` and `task`.",
                        false,
                        toolTitle = title,
                    )
                    else -> {
                        val rounds = o.optInt("max_rounds", 0).takeIf { it > 0 }
                        val budget = if (rounds == null) {
                            com.openminis.app.agent.team.TeamBudget()
                        } else {
                            com.openminis.app.agent.team.TeamBudget(
                                maxRounds = rounds.coerceIn(
                                    com.openminis.app.agent.team.TeamBudget.MIN_ROUNDS,
                                    com.openminis.app.agent.team.TeamBudget.MAX_ROUNDS,
                                ),
                            )
                        }
                        // [37062] Hand the stream slot back for the duration of
                        // the run. A slot is released when the TURN ends
                        // (`streamJob` finally), not when a tool returns, so a
                        // blocking team_run holds one of the six global slots
                        // while doing nothing — five members then fill the rest
                        // and every other conversation queues invisibly.
                        //
                        // Not for a member: a member's own turn is what the run
                        // inside it is doing, and it holds a slot on purpose.
                        val loan = !isMember && !isHelper &&
                            com.openminis.app.service.SessionConcurrencyManager.loanOutSlot(activeSessionId)
                        val outcome = try {
                            com.openminis.app.agent.team.TeamRunner.run(
                                context = context,
                                sessionId = fsSessionId,
                                teamIdOrName = team,
                                task = task,
                                budget = budget,
                            )
                        } finally {
                            // Reclaim even on failure/cancel: the rest of this
                            // turn runs under the cap like any other.
                            if (loan) {
                                com.openminis.app.service.SessionConcurrencyManager.reclaimSlot(activeSessionId)
                            }
                        }
                        ToolExecutionResult(outcome.output, outcome.ok, toolTitle = title)
                    }
                }
            }
            // [T-sub-agents-v1] One tool, five actions. The legacy names are
            // accepted so a replayed call from a transcript written before the
            // rename still dispatches instead of hitting "Unknown tool".
            com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME,
            com.openminis.app.agent.jobs.HelperRunner.LEGACY_TOOL_NAME,
            com.openminis.app.agent.jobs.HelperRunner.LEGACY_STATUS_TOOL_NAME ->
                if (com.openminis.app.tools.AgentToolSwitch.AGENTS.isEnabled(context)) {
                    // Route on the ACTION, not on the result shape: a control
                    // call (status/steer/cancel/resume) is a different operation
                    // from a delegation, and deciding that from what came back
                    // is what left blank rows in the transcript on iOS
                    // (b71365ce5). A legacy agent_status block carries no
                    // action, so its own name selects the control path.
                    val action = try {
                        JSONObject(argsJson).optString("action", "").trim().lowercase()
                    } catch (_: Exception) {
                        ""
                    }
                    val isLegacyStatus =
                        name == com.openminis.app.agent.jobs.HelperRunner.LEGACY_STATUS_TOOL_NAME
                    when {
                        action == "resume" -> executeResumeAgents(argsJson)
                        action == "status" || action == "steer" || action == "cancel" ||
                            (isLegacyStatus && action.isEmpty()) -> executeAgentStatus(argsJson)
                        else ->
                            executeDelegateTask(argsJson, toolId, toolBlocks, assistantId, currentText)
                    }
                } else {
                    // The delegate block is rendered by parseHelperBlock, which
                    // treats any non-JSON content as "starting" — so a plain
                    // sentence here left a spinning row with a stop button for
                    // a job that never existed. Reject in the helper's own JSON
                    // shape so the block reads as rejected (iOS 50fb03ddd #2).
                    ToolExecutionResult(
                        com.openminis.app.agent.jobs.HelperRunner.rejectionJson(
                            "tools_disabled",
                            "Agents are turned off in this app's settings; delegate_task cannot be used. " +
                                "Do not try it again in this conversation.",
                        ),
                        false,
                    )
                }
            // [MINIS-OZEL 11.5 · 37065] A member asking a colleague one question.
            //
            // Only a member has this tool (its belt), and only through this
            // dispatcher — so the peer call is a plain provider request made from
            // here rather than a second agent loop. That is the whole point: an
            // answer of five sentences with no tools and no history is cheap
            // enough to sit inside a member's turn, and a peer with a shell would
            // be a second council wearing a tool call.
            // [MINIS-OZEL 11.5 · 37050] The council's task board. Only a member
            // has these tools, and the owner is taken from the member's own
            // config rather than from the model, so a member cannot read or write
            // another member's tasks by naming it.
            com.openminis.app.agent.team.TaskTools.LIST_NAME ->
                executeTaskList(argsJson)
            com.openminis.app.agent.team.TaskTools.UPDATE_NAME ->
                executeTaskUpdate(argsJson)
            // [37051] Live hand-over: writes a board row, runs nothing.
            com.openminis.app.agent.team.AssignTaskTool.NAME ->
                executeAssignTask(argsJson)
            com.openminis.app.agent.team.AskTeammateTool.NAME ->
                if (memberConfig == null) {
                    ToolExecutionResult(
                        "ask_teammate is only available to a council member.",
                        false,
                        toolTitle = "ask_teammate",
                    )
                } else {
                    executeAskTeammate(argsJson)
                }
            // [g80 · 2026-12-06] Ekip yönetimi sohbetten: üye ekle/model/kural/
            // duraklat/arşivle. Teşhis (MemberHealth) ile eylem arasındaki boşluğu
            // kapatır — öneri aynı turda uygulanabilir.
            com.openminis.app.agent.team.TeamAdminTool.NAME ->
                executeTeamAdmin(argsJson)
            // [F12] Plan koşullu yükleme. `list` isim+tek satır, `load` açar.
            com.openminis.app.agent.router.ToolCatalog.TOOL_NAME -> executeToolCatalog(argsJson)
            "memory_get" -> executeMemoryGetTool(argsJson)
            // [T-port-user-ask] Card in the chat, then wait for the user.
            // [T-user-ask-exposure-guard] A run that does not offer the tool (the
            // setting is off, a helper / sub agent, a scheduled or other headless
            // run) refuses it like iOS: otherwise a model copying an earlier call
            // from history showed a card nobody would see and blocked until the
            // timeout, or forever with an indefinite wait.
            com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME -> if (!userAskExposedThisRun) {
                ToolExecutionResult(com.openminis.app.agent.userask.UserAskPromptText.NOT_AVAILABLE, false, toolTitle = "")
            } else if (userAskDeferredThisRun) {
                // [T-user-ask-deferred] Nobody waits in this run: card up, return at once.
                userAskAskedThisRun = true
                com.openminis.app.agent.userask.UserAskToolRunner.executeDeferred(
                    argsJson = argsJson,
                    toolCallId = toolId,
                    sessionId = activeSessionId,
                    sessionTitle = overlaySessionTitle(),
                    beforeShow = { ask ->
                        ensureUserAskRecovery()
                        val snap = userAskBatchSnapshot
                        com.openminis.app.agent.userask.UserAskRecoveryCoordinator.saveNew(
                            com.openminis.app.agent.userask.UserAskRecord(
                                ask = ask,
                                assistantPartsJson = snap?.first,
                                siblingToolUseIds = snap?.second?.filter { it != toolId } ?: emptyList(),
                            ),
                        )
                    },
                )
            } else
                com.openminis.app.agent.userask.UserAskToolRunner.execute(
                    argsJson = argsJson,
                    toolCallId = toolId,
                    sessionId = activeSessionId,
                    sessionTitle = overlaySessionTitle(),
                    timeoutMinutes = com.openminis.app.agent.userask.UserAskSettings.timeoutMinutes(context),
                    beforeShow = { ask ->
                        // [T-port-user-ask-recovery] On disk before the card shows.
                        ensureUserAskRecovery()
                        val snap = userAskBatchSnapshot
                        com.openminis.app.agent.userask.UserAskRecoveryCoordinator.saveNew(
                            com.openminis.app.agent.userask.UserAskRecord(
                                ask = ask,
                                assistantPartsJson = snap?.first,
                                siblingToolUseIds = snap?.second?.filter { it != toolId } ?: emptyList(),
                            ),
                        )
                    },
                )
            else -> ToolExecutionResult("Unknown tool: $name", false)
        }
    }

    /**
     * [T-agent-port-round3] The child's transcript as the UI sees it: its
     * canonical messages with the live streaming overlay merged in. While the
     * child's turn streams, its in-flight tool blocks live ONLY in the
     * side-channel — reading `messages` alone never shows the inner tool until
     * the turn ends (device run 15:13: "running in background" with no tool).
     */
    internal fun childLiveMessages(childVm: ChatViewModel): List<ChatMessage> {
        val msgs = childVm.messages.value
        val stream = childVm.streamingById.value
        return if (stream.isEmpty()) msgs else mergeStreamingOverlay(msgs, stream)
    }

    internal fun childLiveToolBlock(childVm: ChatViewModel): AssistantBlock? =
        childLiveMessages(childVm).lastOrNull { it.role == "assistant" }
            ?.toolBlocks?.lastOrNull { it.kind == "tool_use" }

    /**
     * [T-p2-agent-series] Execute one `delegate_task` call — Android port of
     * iOS HelperRunner.executeDelegateTask at its final state.
     *
     * Background (default): the tool returns `status: running` at once; the
     * child keeps running. A mirror coroutine keeps the parent block RUNNING
     * with the child's current tool; a budget watcher asks for a wrap-up
     * turn when time is up and cancels only if that does not land; the
     * registry closes the job (DONE / CANCELLED / TIMEOUT) → completion hook
     * writes the final payload into the ORIGINAL block (by tool_use id) and
     * persists it into the stored tool_result → `then = FollowUpParent`
     * posts an <agent_callback kind="finished"> message into this
     * conversation as a PROGRAMMATIC prompt (waits for the loop to converge).
     *
     * wait=true: block here, mirroring progress once a second, until the
     * child finishes / the budget (+wrap-up) runs out / the parent is
     * stopped — and convert to background the moment the USER sends a
     * follow-up so the parent can answer now.
     */
    private suspend fun executeDelegateTask(
        argsJson: String,
        toolId: String,
        toolBlocks: MutableList<AssistantBlock>,
        assistantId: String,
        currentText: String,
    ): ToolExecutionResult {
        val hr = com.openminis.app.agent.jobs.HelperRunner
        // [T-stop-choice] A "Stop Current Tool Only" from here on bumps this -
        // also while the call still waits for a sub agent slot - and the wait
        // below then moves the job to the background.
        val detachSeen = delegateDetach.value
        val args = hr.parseArgs(argsJson)
        val title = args.title.ifEmpty { "agent" }
        fun reject(reason: String, detail: String): ToolExecutionResult {
            AppLogger.warning(TAG, "[delegate_task] REJECTED $reason: $detail")
            return ToolExecutionResult(hr.rejectionJson(reason, detail), false, toolTitle = title)
        }
        if (args.task.isEmpty()) return reject("empty_task", "`task` is required and must describe the whole job.")
        // F7: kural tek yerde — `SwarmPlanner.mayDelegate`. Önceki hâli
        // `isHelper` idi: her çocuğu "derinlik 1" varsaydığı için kural
        // değiştiğinde sessizce yanlış cevap verirdi.
        if (!com.openminis.app.agent.team.SwarmPlanner.mayDelegate(agentDepth)) {
            return reject(
                "depth_limit",
                com.openminis.app.agent.team.SwarmPlanner.delegateRefusal(agentDepth),
            )
        }
        if (!com.openminis.app.agent.jobs.AgentSettings.isEnabled(context)) {
            return reject("disabled", "Delegation is turned off in Settings › Agents.")
        }
        // [T-sub-agents-v1] Resolve WHO runs this against the live roster —
        // not the roster the schema was built from. A rename between the two
        // is exactly the case that would otherwise start a run under a
        // definition that no longer exists. An unmatched name is refused
        // rather than quietly falling back to the built-in: the model asked
        // for a specific agent, and silently running a different one is worse
        // than making it pick again.
        val roster = providerRepository.subAgents
        val subAgent = com.openminis.app.data.model.SubAgentRoster.resolve(args.agentName, roster)
            ?: return reject(
                "unknown_agent",
                "No sub agent named \"${args.agentName.orEmpty()}\". " +
                    "Available: ${roster.joinToString(", ") { it.name }}. " +
                    "Omit `agent` to use the general one.",
            )
        val parentSid = activeSessionId
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        // [T-sub-agents-queue] A delegation arriving back FROM the queue has
        // already served the per-turn allowance — it waited for a slot, which
        // is exactly what the allowance exists to enforce.
        //
        // Re-applying the positional test to it is a permanent deadlock, not a
        // slow path: `priorDelegates` counts this call's position among the
        // turn's delegate blocks, and that position never changes. A task
        // queued for being the 4th of five is still the 4th every time a slot
        // frees, so it would be re-queued forever. (iOS f02b68b4e — anything
        // past the third delegation of a turn simply never started.)
        val fromQueue = try {
            JSONObject(argsJson).optBoolean(hr.QUEUED_REENTRY_KEY, false)
        } catch (_: Exception) {
            false
        }
        val myIdx = toolBlocks.indexOfFirst { it.id == toolId }
        // [T-android-subagent-turn-allowance] Count real DELEGATIONS, not every
        // subagent_task block. The tool is one entry point for five actions,
        // and a control call (status / steer / cancel / resume) starts no run
        // and consumes no slot — it returns immediately. Counting them here
        // made a turn that checked on its agents before delegating burn its
        // allowance on the check: three status calls and the first real
        // delegation of that turn was queued behind a queue it had no reason to
        // be in. iOS counts `.delegateTool` blocks only (HelperRunner.swift:319).
        val priorDelegates = toolBlocks.take(myIdx.coerceAtLeast(0))
            .count {
                it.kind == "tool_use" && hr.isSubAgentToolName(it.toolName) &&
                    !hr.isControlOnly(it.toolArgs.ifEmpty { null }, it.content.ifEmpty { null })
            }
        val overTurnAllowance = !fromQueue && priorDelegates >= hr.MAX_PER_ASSISTANT_TURN

        // [T-sub-agents-queue] Over either limit the call is QUEUED, not
        // refused, and it returns AT ONCE.
        //
        // Suspending here instead would hold the whole assistant turn open —
        // the dispatcher waits for every tool call in a turn before the model
        // continues — so the sub agents that DID start could not report back
        // either. Refusing was the old behaviour and it was worse: a model that
        // fanned out five tasks saw two come back "rejected" while three ran,
        // which is precisely the case the queue exists for.
        // [T-new-limits] The cap is per parent conversation: only THIS
        // conversation's own running sub agents count.
        if (overTurnAllowance || !registry.canStartChildJob(parentSid)) {
            // Only a live view model can re-enter a queued delegation, so
            // register this one as its parent's starter. Removed in onCleared.
            registry.registerQueuedStarter(parentSid) { item ->
                startQueuedDelegation(item.argsJson, item.toolUseId)
            }
            registry.registerInterruptedCounter(parentSid) { countInterruptedChildren(parentSid) }
            val queued = registry.enqueueDelegation(
                com.openminis.app.agent.jobs.AgentJobRegistry.QueuedDelegation(
                    parentSessionId = parentSid,
                    argsJson = argsJson,
                    toolUseId = toolId,
                ),
            )
            if (!queued) {
                return reject(
                    "helper_limit",
                    "${com.openminis.app.agent.jobs.AgentJobRegistry.maxConcurrentChildJobsPerParent} sub agents are " +
                        "already running in this conversation and its queue is full " +
                        "(${com.openminis.app.agent.jobs.AgentJobRegistry.MAX_QUEUED_DELEGATIONS_PER_PARENT} waiting). " +
                        "Wait for some to finish, then delegate this task again — it was NOT queued.",
                )
            }
            val detail = if (overTurnAllowance) {
                "More than ${hr.MAX_PER_ASSISTANT_TURN} delegations in one turn. This task is QUEUED and will " +
                    "start automatically as slots free; its result arrives as a new message like any other. " +
                    "Do not re-delegate it."
            } else {
                "All ${com.openminis.app.agent.jobs.AgentJobRegistry.maxConcurrentChildJobsPerParent} sub agent " +
                    "slots of this conversation are busy. " +
                    "This task is QUEUED and will start automatically when one frees; its result arrives as a " +
                    "new message like any other. Do not re-delegate it."
            }
            val json = hr.queuedJson(
                queuedBehind = registry.runningChildJobCount(parentSid) + registry.queuedCount(parentSid) - 1,
                detail = detail,
            )
            withContext(Dispatchers.Main) {
                val i = toolBlocks.indexOfFirst { it.id == toolId }
                if (i >= 0) {
                    toolBlocks[i] = toolBlocks[i].copy(content = json, toolStatus = ToolBlockStatus.RUNNING)
                    updateAssistantMessage(assistantId, currentText, true, toolBlocks)
                }
            }
            AppLogger.info(TAG, "[subagent_task] QUEUED tool=${toolId.take(12)} behind ${registry.runningChildJobCount(parentSid)} running in ${parentSid.take(8)}")
            return ToolExecutionResult(json, true, toolTitle = title)
        }
        val parentRow = chatRepository.getSession(parentSid)
        // [T-sub-agents-v1] The definition's pinned group outranks the model's
        // `model_choice`; only an Auto agent consults it.
        val resolution = com.openminis.app.agent.jobs.ModelTierResolver.resolveForSubAgent(
            pinnedGroupId = subAgent.modelGroupId,
            choice = args.modelChoice,
            repo = providerRepository,
            parentBindingJson = parentRow?.modelBinding, parentModelId = parentRow?.modelId ?: currentModel?.id,
            parentActiveEntryId = _activeEntryId.value,
        ) ?: return reject("no_model", "No model is configured for a helper to run on.")

        // [T-sub-agents-v1] Captured for the completion closures below, which
        // outlive this function's scope.
        // [T-sub-agents-v1] The name is carried for EVERY agent including the
        // built-in, matching what iOS actually emits. A payload that omits it
        // for the built-in makes "which agent ran this" unanswerable from the
        // wire alone in exactly the most common case.
        val subAgentWireName = subAgent.name
        val subAgentOrigin = resolution.origin
        val subAgentGroupUnavailable = resolution.modelGroupUnavailable

        // ── Child session (hidden; memory off; parent's source) ──────────
        val child = chatRepository.createSession(
            modelId = resolution.seedModelId,
            title = hr.childSessionTitle(context, title, subAgent.name.takeIf { !subAgent.isBuiltIn }),
            memoryEnabled = false,
            parentSessionId = parentSid,
            parentToolUseId = toolId,
        )
        parentRow?.source?.let { chatRepository.dao.updateSource(child.id, it) }
        resolution.bindingJson?.let { chatRepository.updateSessionBinding(child.id, it, resolution.seedModelId) }

        // [T-subagent-thinking-badge] Reported in the result payload so the
        // detail sheet can show what this run actually reasoned at.
        var seededThinking: String? = null
        // [T-subagent-thinking-override] Seed the child's reasoning level, the
        // same persisted `thinking_override` a manual pick writes — so a run
        // behaves exactly as if the user had chosen that level for this child.
        //
        // Precedence, most specific first:
        //   1. the definition's own override — the user chose it for THIS sub
        //      agent, knowing which group it runs on;
        //   2. the pinned group's default;
        //   3. the delegating conversation's level, so an Auto sub agent
        //      inherits the reasoning the user is already working at.
        // null throughout means "not set", which leaves the child at its own
        // default exactly as before this feature existed.
        run {
            val pinnedGroupLevel = subAgent.modelGroupId
                ?.let { providerRepository.group(it) }?.defaultThinkingLevel
            val level = subAgent.thinkingLevelOverride
                ?: pinnedGroupLevel
                ?: parentRow?.thinkingOverride?.let { ThinkingLevel.decoded(it) }
            if (level != null && level.isEnabled) {
                chatRepository.dao.updateThinkingOverride(child.id, level.name)
                seededThinking = level.name
            }
        }

        val job = registry.register(
            title = title, origin = com.openminis.app.agent.jobs.AgentJobOrigin.TOOL,
            trigger = com.openminis.app.agent.jobs.AgentJobTrigger.Immediate,
            target = com.openminis.app.agent.jobs.AgentJobTarget.ChildOfCurrent(parentSid, toolId),
            prompt = args.task,
            then = if (args.wait) com.openminis.app.agent.jobs.AgentJobThen.None
            else com.openminis.app.agent.jobs.AgentJobThen.FollowUpParent(null),
            agentName = subAgentWireName,
            // [37099g · §4.1] Kartta "7/10 dk" görünsün diye bütçe kayda geçer.
            budgetMinutes = args.minutes,
        )
        registry.setModelOrigin(job.id, resolution.origin.wire)
        registry.registerInterruptedCounter(parentSid) { countInterruptedChildren(parentSid) }
        registry.setTierUsed(job.id, resolution.tierUsed.wire)
        registry.setProgressLevel(job.id, if (args.wait) "none" else args.progressLevel)

        // ── Child vm: helper config, no memory, parent's browser tabs ───
        val childVm = withContext(Dispatchers.Main) {
            // [T-android-vm-store-dual-pool] delegate_task creates the sub
            // agent here — claim the CHILD pool at creation.
            com.openminis.app.debug.HeadlessChatRunner.viewModelFor(
                context, child.id, com.openminis.app.ui.chat.ChatViewModelStore.PoolKind.CHILD,
            ).also {
                it.helperConfig = com.openminis.app.agent.jobs.HelperConfig(
                    parentSessionId = parentSid, parentToolUseId = toolId, jobId = job.id,
                    maxTurns = hr.MAX_TURNS, title = title, tierUsed = resolution.tierUsed,
                    // [T-sub-agents-v1] Identity + the user's own instructions
                    // for this definition; the built-in carries none.
                    agentName = subAgent.name.takeIf { !subAgent.isBuiltIn },
                    agentInstructions = subAgent.instructions,
                    // [37099b] Saat bütçesi çocuğa taşınır. Ölçüm 2026-11-23:
                    // üç denetçi 11m30s'de kesildi, tur sınırına varmadan.
                    minutes = args.minutes,
                    // F7: çocuğun derinliği = benim + 1. Bu satır olmadan
                    // torun da "derinlik 1" sanılırdı (bkz. `HelperConfig.depth`).
                    depth = agentDepth + 1,
                )
                it.helperStartedAtMs = System.currentTimeMillis()
                it.adoptBrowserTabPool(browserTabPool)
            }
        }
        // [T-sub-agents-steer] The parent model can course-correct this child
        // while it runs. Delivered at the child's next turn boundary, so a tool
        // call in flight is not interrupted and its work is kept.
        registry.registerSteerHook(job.id) { msg -> childVm.enqueueSteer(msg) }
        registry.registerMissedSteerDrain(job.id) { childVm.drainMissedSteers() }
        // [T-android-browser-tab-ownership] Give this child's tabs back when its
        // job ends, whatever the outcome. Fired from AgentJobRegistry.finish so
        // a cancelled or timed-out agent releases too, not just a clean one.
        registry.registerTabRelease(job.id) {
            viewModelScope.launch { browserTabPool.releaseTabs(child.id) }
        }
        val startedAt = System.currentTimeMillis()
        // Live block writes while THIS tool call is still executing go through
        // the loop's own list (it republishes on every delta); the override map
        // keeps the same content authoritative once the loop moves on.
        suspend fun writeBlock(content: String, status: ToolBlockStatus? = null) {
            // [T-sub-agents-queue] A queued re-entry has no assistant message
            // of its own: it runs outside the parent's loop and addresses its
            // block by tool_use id through writeDelegateBlock. Republishing
            // under an empty id would insert a permanent `""` entry into the
            // streaming overlay — never drained, since every drain path is
            // keyed by a real assistant id — which costs every later frame the
            // overlay's fast path and re-keys the recomposition scopes.
            if (assistantId.isEmpty()) {
                writeDelegateBlock(toolId, content, status)
                return
            }
            val i = toolBlocks.indexOfFirst { it.id == toolId }
            if (i >= 0) toolBlocks[i] = toolBlocks[i].copy(content = content, toolTitle = toolBlocks[i].toolTitle.ifEmpty { title })
            withContext(Dispatchers.Main) {
                writeDelegateBlock(toolId, content, status)
                if (i >= 0) updateAssistantMessage(assistantId, currentText, true, toolBlocks)
            }
        }
        fun childCurrentTool(): Pair<String, String> {
            val last = childLiveToolBlock(childVm) ?: return "" to ""
            return last.toolName to last.toolTitle
        }
        writeBlock(hr.progressJson(child.id, title, "", "starting", 0, background = !args.wait), ToolBlockStatus.RUNNING)

        val ready = withContext(Dispatchers.Default) {
            withTimeoutOrNull(5_000L) { childVm.activeEntryId.first { it != null } }
        }
        if (ready == null) {
            registry.setThen(job.id, com.openminis.app.agent.jobs.AgentJobThen.None)
            registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.FAILED, null)
            clearDelegateOverride(toolId)
            return reject("child_start_failed", "The helper session could not resolve a provider.")
        }
        val outcome = withContext(Dispatchers.Main) { childVm.submitPrompt(hr.childPrompt(args)) }
        if (outcome !is SubmitOutcome.Sent) {
            registry.setThen(job.id, com.openminis.app.agent.jobs.AgentJobThen.None)
            registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.FAILED, null)
            clearDelegateOverride(toolId)
            return reject("child_start_failed", "The helper session did not start ($outcome).")
        }
        registry.markRunning(job.id, child.id) {
            if (childVm.isStreaming.value) childVm.cancelStream()
        }
        // [T-subagent-termination] `running` until an ending path replaces it;
        // still `running` later with no live run reads as `interrupted`.
        com.openminis.app.agent.jobs.SubAgentTerminationStore.shared.begin(child.id, job.id, parentSid)
        AppLogger.info(TAG, "[delegate_task] START job=${job.id.take(8)} child=${child.id.take(8)} parent=${parentSid.take(8)} tier=${resolution.tierUsed.wire} model=${resolution.modelLabel} budget=${args.minutes}m wait=${args.wait} progress=${args.progressLevel}")

        // ── Background mode: return now, report back later ───────────────
        if (!args.wait) {
            return startBackgroundHelper(job.id, childVm, child.id, toolId, resolution, args, title, startedAt, converted = false, subAgentWireName = subAgentWireName)
        }

        // ── Wait mode ────────────────────────────────────────────────────
        var finalStatus = "completed"
        var wrapUpAskedAt: Long? = null
        var wrapUpToolStopped = false
        try {
            while (childVm.isStreaming.value) {
                val now = System.currentTimeMillis()
                // [2026-12-05] Bütçenin sonunda değil, %85'inde: 18 dakikalık
                // koşuda "yaz" talimatı 2m42s ile verilir, 110 saniyeyle değil.
                if (now - startedAt >= hr.wrapUpAtMs(args.minutes)) {
                    // [T-agent-wrapup-turn] Budget over: ask for the deliverable
                    // first; cancel only if that does not land within the grace.
                    val asked = wrapUpAskedAt
                    if (asked == null) {
                        wrapUpAskedAt = now
                        childVm.helperWrapUpRequested = true
                        AppLogger.warning(TAG, "[delegate_task] budget over after ${args.minutes}m — asking child ${child.id.take(8)} to wrap up")
                    } else if (now - asked >= hr.wrapUpGraceMs(args.minutes)) {
                        finalStatus = "timeout"
                        AppLogger.warning(TAG, "[delegate_task] TIMEOUT after ${args.minutes}m (+grace) — cancelling child ${child.id.take(8)}")
                        withContext(Dispatchers.Main) { childVm.cancelStream() }
                        withTimeoutOrNull(5_000L) { childVm.isStreaming.first { !it } }
                        break
                    } else if (now - asked >= hr.WRAP_UP_TOOL_PATIENCE_MS && !wrapUpToolStopped) {
                        wrapUpToolStopped = true
                        AppLogger.warning(TAG, "[delegate_task] child ${child.id.take(8)} still inside a tool — stopping it for the wrap-up turn")
                        ExecutionCoordinator.stopCurrentCommand(child.id)
                    }
                }
                // [T-p2-background-default] A USER follow-up while waiting → move
                // to background so the parent can answer now.
                // [T-stop-choice] So does "Stop Current Tool Only": the user
                // stopped the wait, not the sub agent, which reports back later.
                val userFollowUp = _promptQueue.value.any { it.origin == QueuedPromptOrigin.USER }
                if (userFollowUp || delegateDetach.value != detachSeen) {
                    AppLogger.info(
                        TAG,
                        "[delegate_task] ${if (userFollowUp) "user follow-up queued" else "user stopped the current tool"} " +
                            "while waiting — converting job ${job.id.take(8)} to background",
                    )
                    registry.setThen(job.id, com.openminis.app.agent.jobs.AgentJobThen.FollowUpParent(null))
                    return startBackgroundHelper(job.id, childVm, child.id, toolId, resolution, args, title, startedAt, converted = true, subAgentWireName = subAgentWireName)
                }
                val (tool, activity) = childCurrentTool()
                writeBlock(hr.progressJson(child.id, title, tool, activity, now - startedAt))
                // A tick, cut short by a tool-only stop so the move is prompt.
                withTimeoutOrNull(1_000L) { delegateDetach.first { it != detachSeen } }
            }
        } catch (e: CancellationException) {
            withContext(kotlinx.coroutines.NonCancellable + Dispatchers.Main) {
                if (childVm.isStreaming.value) childVm.cancelStream()
                registry.finish(job.id, com.openminis.app.agent.jobs.AgentJobState.CANCELLED, null)
                // [T-subagent-termination] The parent's turn was stopped while
                // waiting: the child ends `cancelled`, not `interrupted`.
                recordChildTermination(
                    childVm, child.id, job.id, parentSid, loopStatus = "cancelled",
                    budgetExpired = childVm.helperWrapUpRequested,
                    errorText = null, resultText = "",
                    delivery = com.openminis.app.agent.jobs.SubAgentTermination.Delivery.INLINE,
                )
                clearDelegateOverride(toolId)
            }
            throw e
        }

        val elapsed = System.currentTimeMillis() - startedAt
        val facts = hr.childRunFacts(chatRepository.dao.loadMessages(child.id))
        // [T-android-subagent-error-surface] Read once, here: the payload below
        // needs both the raw text (for the detail sheet) and its classification
        // (for the card), and a later turn can clear the message. Previously
        // this error was consulted only to set the status word and was then
        // dropped, so a failed run could say "failed" and nothing else — the
        // user had no way to tell a rate limit from a dead network.
        val childError = childVm.messages.value.lastOrNull { it.role == "assistant" }?.error
        if (finalStatus == "completed") {
            finalStatus = when {
                registry.job(job.id)?.state == com.openminis.app.agent.jobs.AgentJobState.CANCELLED -> "cancelled"
                childError != null -> "failed"
                else -> "completed"
            }
        }
        // [T-subagent-termination] Name the ending and store it on the child.
        val termination = recordChildTermination(
            childVm, child.id, job.id, parentSid,
            loopStatus = finalStatus,
            budgetExpired = wrapUpAskedAt != null || childVm.helperWrapUpRequested,
            errorText = childError,
            resultText = facts.lastText,
            delivery = com.openminis.app.agent.jobs.SubAgentTermination.Delivery.INLINE,
        )
        // [T-android-no-deliverable] Same rule on the wait-mode path: the child
        // ran to completion but produced no deliverable. [T-subagent-termination]
        // A clean exit whose last turn was not an answer is not one either.
        finalStatus = hr.reportedStatus(finalStatus, facts.lastText, termination)
        val summary = hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead)
        registry.setSummaryLine(job.id, summary)
        registry.finish(
            job.id,
            when (finalStatus) {
                // [T-android-no-deliverable] Still DONE as a JOB state: the run
                // ended cleanly, and the missing deliverable is a fact about
                // its OUTPUT. Letting it fall to `else -> FAILED` would undo
                // the whole distinction and mark a healthy run failed.
                "completed", com.openminis.app.agent.jobs.HelperRunner.NO_DELIVERABLE ->
                    com.openminis.app.agent.jobs.AgentJobState.DONE
                "cancelled" -> com.openminis.app.agent.jobs.AgentJobState.CANCELLED
                "timeout" -> com.openminis.app.agent.jobs.AgentJobState.TIMEOUT
                else -> com.openminis.app.agent.jobs.AgentJobState.FAILED
            },
            facts.lastText,
        )
        val json = hr.resultJson(
            finalStatus, facts.lastText, resolution.modelLabel, resolution.tierUsed, args.tierRequested,
            facts.turns, elapsed, child.id, job.id, summary,
                    agentName = subAgentWireName,
                    modelOrigin = resolution.origin,
                    modelGroupUnavailable = resolution.modelGroupUnavailable,
                    modelGroupName = resolution.modelGroupName,
                    wasResumed = job.wasResumed,
                    errorText = childError,
                    resolvedEntryId = resolution.resolvedEntryId,
                    resolvedProviderLabel = resolution.resolvedProviderLabel,
                    resolvedProviderType = resolution.resolvedProviderType,
                    resolvedModelId = resolution.resolvedModelId,
                    resolvedModelName = resolution.resolvedModelName,
                    thinkingLevel = seededThinking,
                    termination = termination,
        )
        clearDelegateOverride(toolId)
        AppLogger.info(TAG, "[delegate_task] END job=${job.id.take(8)} status=$finalStatus turns=${facts.turns} elapsed=${elapsed / 1000}s result=${facts.lastText.length}ch")
        return ToolExecutionResult(json, finalStatus == "completed", toolTitle = title)
    }

    /**
     * [T-subagent-termination] Classify a finished helper run, store it on the
     * child session (SubAgentTerminationStore) and return it for the parent
     * payload. Reads the child's in-memory history and bubbles, like iOS
     * `recordHelperTermination`. Null only if recording itself failed; callers
     * then report exactly as before this record existed.
     */
    private fun recordChildTermination(
        childVm: ChatViewModel,
        childId: String,
        jobId: String,
        parentSessionId: String?,
        loopStatus: String,
        budgetExpired: Boolean,
        errorText: String?,
        resultText: String,
        delivery: com.openminis.app.agent.jobs.SubAgentTermination.Delivery,
    ): com.openminis.app.agent.jobs.SubAgentTermination? = runCatching {
        val hr = com.openminis.app.agent.jobs.HelperRunner
        val tool = hr.lastToolSnapshot(childVm.messages.value)
        val t = hr.terminationOf(
            childSessionId = childId, jobId = jobId, parentSessionId = parentSessionId,
            loopStatus = loopStatus, budgetExpired = budgetExpired, errorText = errorText,
            history = childVm.agentHistorySnapshot(), resultText = resultText,
            lastTool = tool, closingAttempted = childVm.helperClosingAttempted, delivery = delivery,
        )
        com.openminis.app.agent.jobs.SubAgentTerminationStore.shared.end(t)
        AppLogger.info(
            TAG,
            "[subagent_term] child=${childId.take(8)} job=${jobId.take(8)} reason=${t.reason.wire} " +
                "lastTool=${tool?.name ?: "-"}/${tool?.status ?: "-"} partial=${t.partialOutputAvailable} " +
                "closing=${t.closingAttempted} delivery=${delivery.wire}",
        )
        t
    }.getOrElse {
        // Never let the record break the ending it describes: the completion
        // hooks run inside AgentJobRegistry.finish's runCatching, and a throw
        // here would skip the final payload write that follows.
        AppLogger.warning(TAG, "[subagent_term] could not record child=${childId.take(8)}: ${it.message}")
        null
    }

    /**
     * [T-p2-background-helper] The parent turn ends now; the child keeps
     * running. Three coroutines in the parent's scope, all torn down when
     * the job closes: the block mirror, the budget watcher (wrap-up before
     * cancel), and the optional progress reporter.
     */
    private fun startBackgroundHelper(
        jobId: String,
        childVm: ChatViewModel,
        childId: String,
        toolId: String,
        resolution: com.openminis.app.agent.jobs.HelperModelResolution,
        args: com.openminis.app.agent.jobs.DelegateTaskArgs,
        title: String,
        startedAt: Long,
        converted: Boolean,
        /** [T-sub-agents-v1] Null for the built-in; reported as `agent`. */
        subAgentWireName: String?,
    ): ToolExecutionResult {
        val hr = com.openminis.app.agent.jobs.HelperRunner
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        fun childCurrentTool(): Pair<String, String> {
            val last = childLiveToolBlock(childVm) ?: return "" to ""
            return last.toolName to last.toolTitle
        }

        // Live mirror keyed by tool_use id.
        val mirror = viewModelScope.launch(Dispatchers.Default) {
            while (isActive && childVm.isStreaming.value) {
                kotlinx.coroutines.delay(1_000L)
                // [T-sub-agents-queue] Recover a queue that stalled with a free
                // slot. finish() drains, but a job killed off-path or a watcher
                // that threw frees a slot with nothing left to notice — and the
                // backlog then starves permanently, leaving cards reading
                // "Queued" forever. Every running sub agent's own tick is the
                // cheapest place to catch that: the call returns immediately
                // unless work is waiting AND a slot is free.
                com.openminis.app.agent.jobs.AgentJobRegistry.drainIfStalled()
                // Re-check AFTER the sleep: the completion hook cancels this
                // job and writes the final JSON while we may be asleep — a
                // write here would overwrite it with a stale progress line.
                if (!isActive || !childVm.isStreaming.value) return@launch
                val (tool, activity) = childCurrentTool()
                withContext(Dispatchers.Main) {
                    writeDelegateBlock(
                        toolId,
                        hr.progressJson(childId, title, tool, activity.ifEmpty { "running in background" }, System.currentTimeMillis() - startedAt, background = true),
                        ToolBlockStatus.RUNNING,
                    )
                }
            }
        }

        // Final payload into the block + stored tool_result, whichever path
        // closes the job. Runs BEFORE `then` posts the callback.
        registry.setCompletionHook(jobId) { finished ->
            mirror.cancel()
            // [T-subagent-termination] Recorded synchronously, before `finish()`
            // runs the callback, so the delivery state starts at `pending` and
            // the callback text can use the same termination note.
            val termination = recordChildTermination(
                childVm, childId, finished.id, finished.target.parentSessionIdOrNull,
                loopStatus = hr.statusWord(finished.state),
                budgetExpired = childVm.helperWrapUpRequested,
                errorText = childVm.messages.value.lastOrNull { it.role == "assistant" }?.error,
                resultText = finished.resultText ?: "",
                delivery = com.openminis.app.agent.jobs.SubAgentTermination.Delivery.PENDING,
            )
            viewModelScope.launch(Dispatchers.IO) {
                val facts = hr.childRunFacts(chatRepository.dao.loadMessages(childId))
                val summary = hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead)
                registry.setSummaryLine(finished.id, summary)
                val result = finished.resultText ?: ""
                // [T-android-no-deliverable] A clean finish with no text is
                // "nothing to hand over", not success.
                val status = hr.reportedStatus(hr.statusWord(finished.state), result, termination)
                // [T-android-subagent-error-surface] Same reason as the
                // wait-mode path: a FAILED background run must say WHY, not
                // just that it failed. Read here rather than captured earlier
                // because this hook fires when the child finishes, which is
                // long after the delegation returned.
                val bgError = childVm.messages.value.lastOrNull { it.role == "assistant" }?.error
                val json = hr.resultJson(
                    status, result, resolution.modelLabel, resolution.tierUsed, args.tierRequested,
                    facts.turns, finished.elapsedMs ?: (System.currentTimeMillis() - startedAt), childId, finished.id,
                    summary, deliveredAs = "new turn in this conversation",
                    agentName = subAgentWireName,
                    modelOrigin = resolution.origin,
                    modelGroupUnavailable = resolution.modelGroupUnavailable,
                    modelGroupName = resolution.modelGroupName,
                    wasResumed = finished.wasResumed,
                    errorText = bgError,
                    resolvedEntryId = resolution.resolvedEntryId,
                    resolvedProviderLabel = resolution.resolvedProviderLabel,
                    resolvedProviderType = resolution.resolvedProviderType,
                    resolvedModelId = resolution.resolvedModelId,
                    resolvedModelName = resolution.resolvedModelName,
                    // [T-subagent-thinking-badge] Read back from the child's own
                    // row rather than threaded in: this runs long after the
                    // delegation returned, and the row is where the level lives.
                    thinkingLevel = chatRepository.getSession(childId)?.thinkingOverride,
                    termination = termination,
                )
                val blockStatus = when (finished.state) {
                    com.openminis.app.agent.jobs.AgentJobState.DONE -> ToolBlockStatus.SUCCESS
                    com.openminis.app.agent.jobs.AgentJobState.CANCELLED -> ToolBlockStatus.CANCELLED
                    com.openminis.app.agent.jobs.AgentJobState.TIMEOUT -> ToolBlockStatus.TIMEOUT
                    else -> ToolBlockStatus.FAILED
                }
                withContext(Dispatchers.Main) { writeDelegateBlock(toolId, json, blockStatus) }
                persistFinalDelegateResult(toolId, json, finished.state == com.openminis.app.agent.jobs.AgentJobState.DONE)
                // [T-agent-port-round2] The final override is deliberately KEPT:
                // if the parent is mid-turn when the child finishes, its loop
                // still holds the "running" payload in its private block list
                // and would republish it at turn end — the merge in
                // updateAssistantMessage is what keeps the final state on top.
                AppLogger.info(TAG, "[delegate_task] BACKGROUND END job=${finished.id.take(8)} state=${finished.state.wire}")
            }
        }

        // Budget watcher: wrap-up first, cancel only if that does not land.
        viewModelScope.launch(Dispatchers.Default) {
            val finishedInTime = withTimeoutOrNull(hr.wrapUpAtMs(args.minutes)) { childVm.isStreaming.first { !it }; true }
            var timedOut = false
            if (finishedInTime == null && childVm.isStreaming.value) {
                AppLogger.warning(TAG, "[delegate_task] BACKGROUND budget over after ${args.minutes}m — asking child ${childId.take(8)} to wrap up")
                childVm.helperWrapUpRequested = true
                val idleAfterPatience = withTimeoutOrNull(hr.wrapUpGraceMs(args.minutes)) { childVm.isStreaming.first { !it }; true } != null
                if (!idleAfterPatience && childVm.isStreaming.value) {
                    AppLogger.warning(TAG, "[delegate_task] BACKGROUND child ${childId.take(8)} still inside a tool — stopping it for the wrap-up turn")
                    ExecutionCoordinator.stopCurrentCommand(childId)
                    val idleAfterGrace = withTimeoutOrNull(hr.WRAP_UP_TOOL_PATIENCE_MS) { childVm.isStreaming.first { !it }; true } != null
                    if (!idleAfterGrace && childVm.isStreaming.value) {
                        AppLogger.warning(TAG, "[delegate_task] BACKGROUND TIMEOUT (+grace) — cancelling child ${childId.take(8)}")
                        timedOut = true
                        withContext(Dispatchers.Main) { childVm.cancelStream() }
                        withTimeoutOrNull(5_000L) { childVm.isStreaming.first { !it } }
                    }
                }
            }
            // [2026-12-12] Idempotent with a cancel that already closed the job.
            // DB okuması atabilir; atarsa `finish` hiç çağrılmaz ve iş sonsuza
            // kadar RUNNING kalır ("durdu ama çalışıyor görünüyor"). Kural: bir
            // işi kapatan kod, kendi hatasında bile kapatır.
            val facts = runCatching {
                hr.childRunFacts(chatRepository.dao.loadMessages(childId))
            }.getOrNull()
            if (facts == null) {
                AppLogger.warning(TAG, "[delegate_task] BACKGROUND facts okunamadı job=${jobId.take(8)}")
            }
            val lastError = runCatching {
                childVm.messages.value.lastOrNull { it.role == "assistant" }?.error
            }.getOrNull()
            val state = when {
                timedOut -> com.openminis.app.agent.jobs.AgentJobState.TIMEOUT
                facts == null -> com.openminis.app.agent.jobs.AgentJobState.FAILED
                lastError != null -> com.openminis.app.agent.jobs.AgentJobState.FAILED
                else -> com.openminis.app.agent.jobs.AgentJobState.DONE
            }
            // [T-android-subagent-callback-card-metrics] Summary BEFORE finish:
            // `finish` builds the callback synchronously; setting it after the
            // hook would leave the card without its "tools …" subline.
            if (facts != null) {
                runCatching {
                    registry.setSummaryLine(
                        jobId,
                        hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead),
                    )
                }
            }
            // Her hâlde kapanır: `facts` null olsa bile.
            registry.finish(jobId, state, facts?.lastText ?: "Koşu kapandı ama sonuç okunamadı.")
        }

        startProgressReporter(jobId, childVm, childId, title, startedAt, args.progressLevel)

        // [T-android-agent-model-identity] Pass the resolution, not just its
        // label: a background delegation is the DEFAULT path, and its block
        // used to carry only `tier_used` — so the card could not say which
        // model strategy produced it.
        val json = hr.backgroundStartJson(
            jobId, childId, resolution.modelLabel, resolution.tierUsed, args.minutes, converted,
            resolution = resolution,
        )
        AppLogger.info(TAG, "[delegate_task] BACKGROUND START job=${jobId.take(8)} child=${childId.take(8)} budget=${args.minutes}m converted=$converted")
        return ToolExecutionResult(json, true, toolTitle = title)
    }

    /**
     * [T-p2-progress-report] Periodic <agent_callback kind="progress"> into
     * this conversation. "frequent" reports every 15 s only when something
     * changed; "moderate" every 60 s regardless. A report still queued when
     * the next is due is replaced, so a busy parent never accumulates a
     * backlog. Reports ride the PROGRAMMATIC queue: never interrupt the
     * parent's own tool chain.
     */
    private fun startProgressReporter(jobId: String, childVm: ChatViewModel, childId: String, title: String, startedAt: Long, level: String) {
        val hr = com.openminis.app.agent.jobs.HelperRunner
        val interval = when (level) {
            "frequent" -> hr.PROGRESS_INTERVAL_FREQUENT_MS
            "moderate" -> hr.PROGRESS_INTERVAL_MODERATE_MS
            else -> return
        }
        val onlyOnChange = level == "frequent"
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        var lastSignature = ""
        var pendingPromptId: String? = null
        viewModelScope.launch(Dispatchers.Default) {
            while (isActive) {
                kotlinx.coroutines.delay(interval)
                val job = registry.job(jobId) ?: return@launch
                if (!childVm.isStreaming.value || job.state != com.openminis.app.agent.jobs.AgentJobState.RUNNING) return@launch
                val lastAssistant = childLiveMessages(childVm).lastOrNull { it.role == "assistant" }
                val tool = lastAssistant?.toolBlocks?.lastOrNull { it.kind == "tool_use" }
                val lastMessage = lastAssistant?.toolBlocks?.filter { it.kind == "text" }?.joinToString("\n") { it.content }
                    ?.ifBlank { null } ?: lastAssistant?.content.orEmpty()
                val turn = childVm.messages.value.count { it.role == "assistant" }
                val signature = "${tool?.toolName}|${tool?.toolTitle}|$turn|${lastMessage.take(200)}"
                if (onlyOnChange && signature == lastSignature) {
                    AppLogger.info(TAG, "[delegate_task] progress ${jobId.take(8)} unchanged — skipped")
                    continue
                }
                lastSignature = signature
                val elapsedMs = System.currentTimeMillis() - startedAt
                val facts = hr.childRunFacts(chatRepository.dao.loadMessages(childId))
                val summary = hr.runSummaryLine(facts.toolNames, facts.turns, facts.input, facts.output, facts.cacheRead)
                registry.setSummaryLine(jobId, summary)
                val text = com.openminis.app.agent.jobs.AgentCallback(
                    kind = com.openminis.app.agent.jobs.AgentCallback.Kind.PROGRESS,
                    jobId = jobId, childSessionId = childId, title = title, status = "running",
                    tier = job.tierUsed, elapsed = registry.elapsedClock(elapsedMs),
                    tool = tool?.toolName, activity = tool?.toolTitle?.take(80), turn = turn,
                    agentName = job.agentName,
                    summary = summary.removePrefix("Summary: "),
                    // [T-sub-agents-sibling-status] On progress as well as on
                    // completion: the gap is general, not resume-specific — the
                    // parent sees one report at a time and nothing else says
                    // whether the rest of a batch is still coming.
                    siblings = registry.siblingSummary(
                        parentSessionId = activeSessionId,
                        excludingJobId = jobId,
                        interruptedCount = countInterruptedChildren(activeSessionId),
                    ),
                    body = if (lastMessage.isBlank()) "(no message from the agent yet)" else lastMessage.take(hr.PROGRESS_LAST_MESSAGE_MAX_CHARS),
                ).xml
                withContext(Dispatchers.Main) {
                    pendingPromptId?.let { pid -> if (_promptQueue.value.any { it.id == pid }) removeQueuedPrompt(pid) }
                    pendingPromptId = null
                    val outcome = submitPrompt(text)
                    if (outcome is SubmitOutcome.Queued) pendingPromptId = _promptQueue.value.lastOrNull()?.id
                    AppLogger.info(TAG, "[delegate_task] progress ${jobId.take(8)} level=$level elapsed=${elapsedMs / 1000}s outcome=$outcome")
                }
            }
        }
    }

    /**
     * [T-agent-result-persist] A background delegate_task returned
     * `status: running` as its tool_result and that is what got persisted.
     * Rewrite the stored tool_result — the model-facing agentHistory part and
     * the parent's DB row — so later turns and a reload see the final payload
     * instead of "running" (shown as Interrupted after a restart).
     */
    private suspend fun persistFinalDelegateResult(toolId: String, content: String, success: Boolean) {
        // [T-android-stop-sibling-subagent-loop] After the user stopped this
        // batch the result is still recorded (the DB row below, so the
        // transcript stays auditable) but it is withheld from the model-facing
        // history, which would otherwise feed it to the next request (iOS
        // 59c1d7208). A reload rebuilds history from the DB, which is fine:
        // by then the user has started new work.
        val muted = com.openminis.app.agent.jobs.AgentJobRegistry.isDelegationMuted(activeSessionId)
        if (muted) AppLogger.info(TAG, "[delegate_task] final result ${toolId.take(12)} kept out of agentHistory — batch stopped")
        if (!muted) withContext(Dispatchers.Main) {
            for (i in agentHistory.indices) {
                val m = agentHistory[i]
                if (m.contentParts.none { it is AgentContentPart.ToolResult && it.id == toolId }) continue
                agentHistory[i] = m.copy(contentParts = m.contentParts.map { p ->
                    if (p is AgentContentPart.ToolResult && p.id == toolId) p.copy(content = content, isError = !success) else p
                })
            }
        }
        val sid = realSessionId.ifEmpty { sessionId }
        val rows = runCatching { chatRepository.dao.loadMessages(sid) }.getOrElse { return }
        for (row in rows) {
            if (row.role != "user" || !row.partsJson.contains(toolId)) continue
            val arr = runCatching { org.json.JSONArray(row.partsJson) }.getOrNull() ?: continue
            var hit = false
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                if (o.optString("type") != "toolResult") continue
                val v = o.optJSONObject("value") ?: continue
                if (v.optString("toolUseId") != toolId) continue
                v.put("output", content); v.put("success", success)
                v.optJSONObject("snapshot")?.let { snap -> if (snap.optString("type") == "text") snap.put("text", content) }
                hit = true
            }
            if (hit) {
                chatRepository.updateMessageParts(row.id, arr.toString())
                AppLogger.info(TAG, "[delegate_task] persisted final result into message ${row.id.take(8)} tool=${toolId.take(12)}")
                return
            }
        }
        AppLogger.warning(TAG, "[delegate_task] final result NOT persisted — no stored tool_result for ${toolId.take(12)}")
    }

    /**
     * [T-p2-background-default] `agent_status`: let the parent model look at
     * (or cancel) its delegated agents without waiting for the completion
     * message. Scope: jobs whose target parent is this session.
     */
    internal fun executeAgentStatus(argsJson: String): ToolExecutionResult {
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val o = runCatching { JSONObject(argsJson) }.getOrElse { JSONObject() }
        val action = o.optString("action", "status").lowercase()
        val jobIdArg = o.optString("job_id", "").trim()
        val toolTitle = o.optString("tool_title", "").ifEmpty { "agent_status" }
        val sid = activeSessionId
        var jobs = registry.list().filter { it.target.parentSessionIdOrNull == sid }
        if (jobIdArg.isNotEmpty()) {
            jobs = jobs.filter { it.id == jobIdArg || it.id.startsWith(jobIdArg) }
            if (jobs.isEmpty()) {
                return ToolExecutionResult(JSONObject().put("ok", false).put("error", "job_not_found").put("job_id", jobIdArg).toString(), false, toolTitle = toolTitle)
            }
        }
        // [T-sub-agents-steer] Course-correct a RUNNING sub agent without
        // stopping it. Distinct from cancel-then-re-delegate precisely because
        // the work already done is kept.
        if (action == "steer") {
            val message = o.optString("message", "").trim()
            if (jobIdArg.isEmpty()) {
                return ToolExecutionResult(
                    JSONObject().put("ok", false).put("error", "job_id_required_for_steer").toString(),
                    false, toolTitle = toolTitle,
                )
            }
            if (message.isEmpty()) {
                return ToolExecutionResult(
                    JSONObject().put("ok", false).put("error", "message_required_for_steer").toString(),
                    false, toolTitle = toolTitle,
                )
            }
            val target = jobs.firstOrNull()
                ?: return ToolExecutionResult(
                    JSONObject().put("ok", false).put("error", "job_not_found").put("job_id", jobIdArg).toString(),
                    false, toolTitle = toolTitle,
                )
            if (!target.isActive) {
                return ToolExecutionResult(
                    JSONObject().put("ok", false).put("status", "rejected")
                        .put("job_id", target.id)
                        .put("reason", "already_finished")
                        .put("state", target.state.wire)
                        .put("detail", "That sub agent has already finished — its result stands. Delegate a new task instead.")
                        .toString(),
                    false, toolTitle = toolTitle,
                )
            }
            val delivered = registry.steer(target.id, message)
            if (!delivered) {
                return ToolExecutionResult(
                    JSONObject().put("ok", false).put("status", "rejected")
                        .put("job_id", target.id)
                        .put("reason", "child_not_running")
                        .put("detail", "That sub agent has no live session to steer.")
                        .toString(),
                    false, toolTitle = toolTitle,
                )
            }
            return ToolExecutionResult(
                JSONObject().put("ok", true).put("status", "queued")
                    .put("job_id", target.id)
                    .also { j -> target.agentName?.let { j.put("agent", it) } }
                    .put(
                        "detail",
                        "Queued. The sub agent reads it at its next turn; a tool call already running " +
                            "is not interrupted. It may finish before consuming it.",
                    )
                    .toString(),
                true, toolTitle = toolTitle,
            )
        }
        if (action == "cancel") {
            if (jobIdArg.isEmpty()) {
                return ToolExecutionResult(JSONObject().put("ok", false).put("error", "job_id_required_for_cancel").toString(), false, toolTitle = toolTitle)
            }
            for (job in jobs) if (job.isActive) registry.cancel(job.id, "agent_status cancel by parent model")
        }
        val entries = org.json.JSONArray()
        for (job0 in jobs) {
            val job = registry.job(job0.id) ?: job0
            val missed = registry.missedSteersFor(job.id)
            val d = JSONObject()
                .put("job_id", job.id)
                .put("title", job.title)
                .also { j -> job.agentName?.let { j.put("agent", it) } }
                .also { j ->
                    if (missed.isNotEmpty()) {
                        j.put("missed_steer", org.json.JSONArray(missed))
                        j.put(
                            "missed_steer_note",
                            "The run ended before reading these — the result does not reflect them.",
                        )
                    }
                }
                .put("state", job.state.wire)
                // [T-sub-agents-v1] `model_origin` is what iOS reports and what
                // explains an inconsistent fan-out; `tier_used` stays for the
                // legacy readers that already parse it.
                .put("model_origin", job.modelOrigin ?: JSONObject.NULL)
                .put("tier_used", job.tierUsed ?: JSONObject.NULL)
                .put("elapsed_s", (job.elapsedMs ?: 0L) / 1000)
                .put("child_session_id", job.runSessionId ?: JSONObject.NULL)
                .put("delivery", if (job.then is com.openminis.app.agent.jobs.AgentJobThen.None) "tool_result" else "new_message_when_done")
            val cid = job.runSessionId
            if (cid != null && job.state == com.openminis.app.agent.jobs.AgentJobState.RUNNING) {
                // [T-sub-agents-v1] Only ever LOOK UP the child here — never
                // construct one. This runs on the tool dispatcher's IO thread,
                // and ViewModelProvider is not thread-safe: constructing under
                // a race could hand back a second instance for the same
                // session and silently split the child's state. A RUNNING job
                // always has its view model already.
                val cvm = runCatching {
                    com.openminis.app.debug.HeadlessChatRunner.existingViewModel(cid)
                }.getOrNull()
                val msgs = cvm?.messages?.value.orEmpty()
                val tool = cvm?.let { childLiveToolBlock(it) }
                if (tool != null) { d.put("current_tool", tool.toolName); d.put("current_status", tool.toolTitle.take(120)) }
                d.put("loop_iteration", msgs.count { it.role == "assistant" })
            }
            if (!job.isActive) job.resultText?.let { d.put("result", it.take(2000)) }
            entries.put(d)
        }
        // [T-sub-agents-queue] Report the backlog too. Without it a model that
        // fanned out five tasks and asked for status saw only the three that
        // started — the queued two were invisible, which invites exactly the
        // re-delegation the queue exists to prevent.
        val queuedWaiting = registry.queuedCount(sid)
        val baseNote = "Running agents deliver their final result automatically as a new message in this conversation; you do not need to poll for it."
        val out = JSONObject()
            .put("ok", true)
            .put("action", action)
            .put("count", entries.length())
            .put("agents", entries)
            .put("queued", queuedWaiting)
            .put(
                "note",
                if (queuedWaiting > 0) {
                    "$baseNote $queuedWaiting more are queued and will start as slots free — do not re-delegate them."
                } else {
                    baseNote
                },
            )
        return ToolExecutionResult(out.toString(), true, toolTitle = toolTitle)
    }

    /**
     * [T-android-vision-group / GH#182] Placeholder text for an image the CURRENT
     * main model can't natively see, carried on the outgoing image part and
     * substituted by the provider's T264 branch.
     *
     * Null when the main model has native vision — the pixels are attached and
     * no substitution happens.
     *
     * [T-android-image-path-metadata] Otherwise ALWAYS returns text, whether or
     * not a Vision Group is configured. The Vision Group only decides WHICH
     * text: with one, the placeholder names read_image; without one, it still
     * hands over the path so the model can reach the file through
     * `shell_execute` (same PRoot sandbox, tool exposed unconditionally).
     * Returning null here used to drop the path on the floor and leave the
     * provider emitting a bare "does not support vision input" dead end.
     */
    private fun visionPlaceholderFor(path: String?): String? {
        if (currentModelHasNativeVision) return null
        val configured = com.openminis.app.tools.VisionGroupResolver
            .isConfigured(providerRepository, context)
        return com.openminis.app.tools.VisionGroupResolver
            .noVisionImagePlaceholder(path, visionGroupConfigured = configured)
    }

    /**
     * [T-android-vision-group / GH#182] read_image dispatch.
     *
     * Native-vision main models keep the original behaviour exactly: the tool
     * returns the pixels and the provider attaches them.
     *
     * A main model WITHOUT native image input only reaches here because a Vision
     * Group is configured (that's the tool-exposure gate in [agentTools]). For
     * that case we do NOT return pixels — a text-only model can't decode them and
     * the provider (OpenAIProvider T264) silently drops them to a placeholder.
     * Instead we hand the bytes to the Vision Group, get a text DESCRIPTION back,
     * and return that as the tool output. `imageData` is left null so no pixels
     * are attached, but `imageFilePath` is preserved so the on-screen tool block
     * still shows the image the user's model "read". Mirrors iOS
     * AIChatViewModel+ConcurrentTools read_image branch.
     */
    private suspend fun executeReadImageTool(argsJson: String): ToolExecutionResult {
        val base = ReadImageTool.execute(argsJson, fsSessionId, context)
        // [T-android-vision-group / GH#182] Optional caller instruction focusing
        // what to learn from the image.
        val customPrompt = try {
            JSONObject(argsJson).optString("prompt", "").trim().ifEmpty { null }
        } catch (_: Exception) { null }
        // Failed decode / missing file → unchanged.
        if (!base.success || base.imageData == null) return base
        if (currentModelHasNativeVision) {
            // The model sees the pixels itself; a prompt adds no routing here, but
            // echo it as context so the tool block reflects the model's intent.
            return if (customPrompt != null) {
                base.copy(output = base.output + "\n\n[Requested focus: " + customPrompt + "]")
            } else base
        }

        val bytes = base.imageData
        val mime = base.imageMimeType ?: "image/jpeg"
        val result = com.openminis.app.tools.VisionGroupResolver.describe(
            repo = providerRepository,
            context = context,
            imageData = bytes,
            mimeType = mime,
            seed = kotlin.math.abs(argsJson.hashCode()),
            customPrompt = customPrompt,
            sessionId = activeSessionId,
            // [T-vision-group-attribution / GH#182] iOS rewrites the tool block's
            // live content here so the card names the model as it works. Android
            // has no equivalent channel — no tool streams partial output to its
            // card, and the progress label ("Minis is reading Image",
            // ChatToolFormatting.kt:102) is a static per-tool string. Building
            // that plumbing is a separate change, so for now the per-attempt
            // signal goes to the log, where a fallback is still traceable. The
            // RESULT-side attribution (which model answered, what was tried
            // first) is fully implemented and is what the user actually reads.
            onAttempt = { a ->
                android.util.Log.i(
                    "VisionGroup",
                    "[Vision] attempt ${a.index}/${a.total} via ${a.modelName}",
                )
            },
        )
        val framed = when (result) {
            is com.openminis.app.tools.VisionGroupResolver.VisionResult.Success ->
                com.openminis.app.tools.VisionGroupResolver.framedDescription(
                    result,
                    com.openminis.app.tools.VisionGroupResolver.groupName(providerRepository),
                    question = customPrompt,
                )
            is com.openminis.app.tools.VisionGroupResolver.VisionResult.Failure ->
                com.openminis.app.tools.VisionGroupResolver.failureText(result.reason)
        }
        // Deliberately still success=true even on describe failure: an errored
        // tool result tends to make models retry in a loop, whereas this lets the
        // model plainly tell the user the image couldn't be analyzed.
        return base.copy(
            output = base.output + "\n\n" + framed,
            imageData = null,
            imageMimeType = null,
        )
    }

    /**
     * Mirror of iOS AIChatViewModel post-tool hook (Agent/Chat/AIChatViewModel.swift:5387 / :5408):
     * when the agent writes or edits a SKILL.md inside a `/skills/` directory
     * we ask SkillRepository to re-scan disk so the new skill is visible
     * immediately, without waiting for app restart.
     */
    internal fun maybeReloadSkillsForPath(argsJson: String) {
        runCatching {
            val path = JSONObject(argsJson).optString("path", "")
            if (path.contains("/skills/") && path.endsWith("SKILL.md")) {
                skillRepository?.requestReload("file_write", force = true)
            }
        }
    }

    /** Sentinel returned by the bash wrapper when bash is missing at run time,
     *  distinct from a script that legitimately exits 127 (T-bash-on-demand M5). */
    private val BASH_MISSING_SENTINEL = 119

    /**
     * [FIX-261025-05] The result of a shell call stopped before its command
     * started: the "⏳ Waiting" countdown text is cleared and the model is
     * told nothing ran. The caller (foregroundTools.run) marks the call
     * interrupted, so the pill ends CANCELLED.
     */
    private fun stoppedBeforeStart(
        toolBlocks: MutableList<AssistantBlock>,
        toolId: String,
        toolTitle: String,
        phase: String,
    ): ToolExecutionResult {
        val idx = toolBlocks.indexOfFirst { it.id == toolId }
        if (idx >= 0) toolBlocks[idx] = toolBlocks[idx].copy(content = "")
        AppLogger.info(TAG_STREAM, "[stop-tool] shell ${toolId.take(16)} stopped $phase - command not run")
        return ToolExecutionResult(
            ExecutionCoordinator.NOT_STARTED_OUTPUT + "\n\n" + ForegroundToolInterrupts.INTERRUPTED_RESULT,
            false,
            toolTitle = toolTitle,
        )
    }

    /** Wrap a script to run under bash via a guest-side self-written temp file
     *  (base64, single line, self-cleaning), guarding on `command -v bash` so a
     *  vanished bash is detected precisely for inline self-heal.
     *
     *  The whole wrapper runs inside a SUBSHELL `( … )`. This is load-bearing on
     *  Android: PersistentShell drives commands as `{cmd}; echo …_EXIT_$?…` and
     *  reads the exit code from that marker line. A bare `|| exit 119` would exit
     *  the persistent shell process itself BEFORE the marker echo runs, so no
     *  marker is emitted and PersistentShell.parseExitCode falls back to -1 —
     *  the M5 self-heal sentinel check (== 119 / 30464) then never matches and a
     *  vanished bash is never re-installed. Wrapping in a subshell makes
     *  `exit 119` leave only the subshell, so `$?` = 119 reaches the marker. */
    private fun wrapForBash(script: String): String {
        // [T-heredoc-trailing-newline] A heredoc that ends the decoded file with
        // no trailing newline fails with "unexpected end of file". Guarantee one.
        val normalized = if (script.endsWith("\n")) script else script + "\n"
        val b64 = android.util.Base64.encodeToString(
            normalized.toByteArray(Charsets.UTF_8), android.util.Base64.NO_WRAP)
        return "( command -v bash >/dev/null 2>&1 || exit $BASH_MISSING_SENTINEL; " +
            "printf %s '$b64' | base64 -d > /tmp/.minis-exec-\$\$.sh && " +
            "bash /tmp/.minis-exec-\$\$.sh; rc=\$?; rm -f /tmp/.minis-exec-\$\$.sh; exit \$rc )"
    }

    private suspend fun executeShellCommand(
        argsJson: String,
        toolId: String,
        toolBlocks: MutableList<AssistantBlock>,
        assistantId: String,
        currentText: String,
    ): ToolExecutionResult {
        return try {
            val args = JSONObject(argsJson)
            var command = args.optString("command", "")
            // [T-android-parity-fixes] Ceiling raised from 900 s to one hour.
            // The 900 cap dated from a default bump (600 -> 900) and was
            // silent: the schema invited "a larger value for long-running
            // commands" and then cut it to 900 without a word. Nothing below
            // needs the lower cap - the executor has no ceiling of its own and
            // the agent foreground service is mediaPlayback, which has no
            // time limit. One hour matches the range iOS allows a scheduled
            // task's prefilled command, and the schema now states the cap.
            val timeoutSec = args.optInt("timeout", 900).coerceIn(1, SHELL_TIMEOUT_MAX_SEC)
            val delaySec = args.optInt("delay", 0).coerceAtLeast(0)
            val toolTitle = args.optString("tool_title", "shell_execute")

            if (command.isBlank()) {
                return ToolExecutionResult("Error: 'command' is required", false, toolTitle = toolTitle)
            }

            // [MINIS-OZEL 11.3.1] Capability scope for the shell. The check is an
            // allowlist of read-only verbs, so an unfamiliar command is refused
            // with a reason the model can act on — not executed hopefully.
            run {
                val scopeMode = com.openminis.app.data.scope.AgentScope.mode(context)
                if (!com.openminis.app.data.scope.AgentScope.mayRunShell(scopeMode, command)) {
                    return ToolExecutionResult(
                        com.openminis.app.data.scope.AgentScope.shellRefusal(scopeMode, command),
                        false, toolTitle = toolTitle,
                    )
                }
            }

            // [T-android-overlay-finalize item 1] Removed the
            // shell-specific status hack ("shell: $toolTitle"). Since the
            // dispatch loop (~5003) now surfaces `tool_title` in the overlay
            // label uniformly via SessionActivityTracker.updateToolStatus(
            // status, toolName, isRunning, toolTitle), the per-tool override
            // produced redundant "shell / shell: <title>" rows. Lifecycle
            // status ("Running: shell_execute") set by the dispatch loop is
            // sufficient.

            // Delay execution: block the agent flow without occupying the shell,
            // allowing other concurrent tasks to use it during the wait period.
            if (delaySec > 0) {
                for (remaining in delaySec downTo 1) {
                    // [FIX-261025-05] "Stop Current Tool Only" / the tool pill's
                    // Stop do not cancel a shell call; they kill its process
                    // group. During the countdown there is no process yet, so
                    // the countdown ran out and the command ran anyway (tester
                    // report: "a shell waiting on a countdown can't be
                    // interrupted"). Check the interrupt mark every second.
                    if (foregroundTools.isInterrupted(toolId)) {
                        return stoppedBeforeStart(toolBlocks, toolId, toolTitle, "during its ${delaySec}s delay")
                    }
                    val idx = toolBlocks.indexOfFirst { it.id == toolId }
                    if (idx >= 0) {
                        val mm = remaining / 60
                        val ss = remaining % 60
                        val countdown = if (mm > 0) String.format("%d:%02d", mm, ss) else "${ss}s"
                        toolBlocks[idx] = toolBlocks[idx].copy(content = "⏳ Waiting $countdown before executing...")
                        withContext(Dispatchers.Main) {
                            updateAssistantMessage(assistantId, currentText, true, toolBlocks)
                        }
                    }
                    kotlinx.coroutines.delay(1000)
                }
                val idx = toolBlocks.indexOfFirst { it.id == toolId }
                if (idx >= 0) {
                    toolBlocks[idx] = toolBlocks[idx].copy(content = "")
                }
            }

            // [diag] sessionId vs realSessionId mismatch was the root cause
            // of the Chinese-emoji filename "disappears" bug. `activeSessionId`
            // resolves to the persisted id once `ensureSession()` has run, so
            // every shell runs in a directory that survives VM recreation.
            // [37061] A member's shell is keyed by its OWN space id, so two
            // members never share a persistent shell (and therefore never
            // interleave output through one `pendingCallback` slot). For TOP and
            // HELPER `spaceId` is null and this is `activeSessionId`, unchanged.
            val dispatchSessionId = spaceId ?: activeSessionId
            // [FIX-261025-05] Taken once, here, and handed to every execute()
            // below, so a Stop during the bash install still keeps the main
            // command from starting (each execute() would otherwise take a
            // fresh value after the Stop and run). The check right after closes
            // the gap since the countdown's last check.
            val stopEpoch = ExecutionCoordinator.stopEpoch(dispatchSessionId)
            if (foregroundTools.isInterrupted(toolId)) {
                return stoppedBeforeStart(toolBlocks, toolId, toolTitle, "before it started")
            }
            // [T-android-stop-late-write] This command's turn; its output lines
            // are written only while that turn is live.
            val turnGen = liveTurn.liveGeneration()
            android.util.Log.w("ShellExecDiag",
                "executeShell dispatch=$dispatchSessionId rawSessionId=$sessionId realSessionId=$realSessionId isDraft=$isDraft cmd=${command.take(120).replace('\n', ' ')}")

            // [T-bash-on-demand] Detect busybox-ash-incompatible bash syntax and,
            // if found, transparently install + switch to bash. Install time is
            // NOT charged against the command timeout (OnDemandBash has its own
            // budget). `command` is rewritten to the bash-wrapped form on the S/E
            // path; `bashReminder` is attached if we fall back to sh. Only this
            // agent path runs here; the in-app terminal is untouched.
            BashismDetector.ensureLoaded(context)
            val bashism = BashismDetector.detect(command)
            var bashReminder: String? = null
            val originalCommand = command
            var bashScript: String? = null   // set when we bash-wrapped; enables M5 self-heal retry
            if (bashism.needsBash) {
                val executor = OnDemandBash.Executor { c, t ->
                    ExecutionCoordinator.execute(sessionId = dispatchSessionId, command = c, timeout = t, fsSessionId = fsSessionId, stopEpoch = stopEpoch).exitCode
                }
                when (val outcome = OnDemandBash.ensureBash(context, executor)) {
                    is OnDemandBash.Outcome.Available -> {
                        if (bashism.mustSwitchInterpreter) {
                            // §3.2 M3: self-write the script in the guest (base64,
                            // single line, self-cleaning) and run it under bash.
                            // The `command -v bash || exit 119` guard detects a
                            // bash that vanished after our cache check (M5) so we
                            // can self-heal below instead of failing.
                            command = wrapForBash(command)
                            bashScript = originalCommand // remember for self-heal retry
                        }
                        // T1-only (script invokes bash itself) → run as-is under sh.
                    }
                    is OnDemandBash.Outcome.Unavailable ->
                        bashReminder = BashismReminder.build(bashism.hits, outcome.reason)
                }
            }

            // [FIX-261025-05] Stopped during the bash install: do not start
            // the command (its execute() would also refuse, by the epoch).
            if (foregroundTools.isInterrupted(toolId) || ExecutionCoordinator.stoppedSince(dispatchSessionId, stopEpoch)) {
                return stoppedBeforeStart(toolBlocks, toolId, toolTitle, "while preparing bash")
            }
            var result = ExecutionCoordinator.execute(
                sessionId = dispatchSessionId,
                stopEpoch = stopEpoch,
                fsSessionId = fsSessionId,
                command = command,
                timeout = timeoutSec * 1000L,
                lineCallback = lc@{ rawLine ->
                    // Strip any OSC MinisOpenURL markers emitted by
                    // /usr/local/bin/minis-open and forward the captured
                    // URLs to the broker so the chat screen can present the
                    // in-app preview. Lines that were *entirely* a marker
                    // (nothing visible afterwards) are dropped so the tool
                    // output doesn't grow blank rows.
                    val (cleanedLine, capturedUrls) = MinisUrlMarker.extract(rawLine)
                    for (raw in capturedUrls) MinisOpenUrlBroker.offer(raw)
                    if (cleanedLine.isEmpty() && rawLine.isNotEmpty()) return@lc

                    // [T-android-stop-late-write] A line that arrives after
                    // Stop belongs to a turn that is over. SIGKILL always makes
                    // proot print "terminated with signal 9", and re-publishing
                    // the turn-local snapshot for it (status RUNNING) is what
                    // left the pill stuck on a red Stop square. Drop it.
                    if (turnGen != null && !liveTurn.isLive(turnGen)) {
                        noteStopLateLine(toolId, cleanedLine, "reader")
                        return@lc
                    }
                    val idx = toolBlocks.indexOfFirst { it.id == toolId }
                    if (idx >= 0) {
                        val current = toolBlocks[idx].content
                        val updated = if (current.isEmpty()) cleanedLine else "$current\n$cleanedLine"
                        // Keep last 50 lines for display
                        val trimmed = updated.lines().takeLast(50).joinToString("\n")
                        toolBlocks[idx] = toolBlocks[idx].copy(content = trimmed)
                        viewModelScope.launch(Dispatchers.Main) {
                            // Re-checked on Main: Stop may have run between
                            // the read above and this hop.
                            if (turnGen != null && !liveTurn.isLive(turnGen)) {
                                noteStopLateLine(toolId, cleanedLine, "main")
                                return@launch
                            }
                            updateAssistantMessage(assistantId, currentText, true, toolBlocks)
                        }
                    }
                },
            )

            // [T-bash-on-demand] M5 self-heal: our bash wrapper returns sentinel
            // 119 when bash vanished (user apk del'd) after we cached it
            // available. Re-probe + reinstall once and rerun THIS command under
            // bash inline, so it still succeeds instead of failing.
            // Accept both the raw sentinel (119) and the wait(2)-encoded status
            // (119 << 8 = 30464) the coordinator may surface.
            if ((result.exitCode == BASH_MISSING_SENTINEL ||
                    result.exitCode == (BASH_MISSING_SENTINEL shl 8)) && bashScript != null) {
                OnDemandBash.markDisappeared()
                val executor = OnDemandBash.Executor { c, t ->
                    ExecutionCoordinator.execute(sessionId = dispatchSessionId, command = c, timeout = t, fsSessionId = fsSessionId, stopEpoch = stopEpoch).exitCode
                }
                val healed = OnDemandBash.ensureBash(context, executor)
                command = if (healed is OnDemandBash.Outcome.Available) wrapForBash(bashScript!!) else bashScript!!
                result = ExecutionCoordinator.execute(
                    sessionId = dispatchSessionId, command = command, timeout = timeoutSec * 1000L, fsSessionId = fsSessionId,
                    stopEpoch = stopEpoch)
            }

            // Also scrub markers from the aggregated one-shot output and
            // broker any URLs that only appeared there (defensive — handles
            // executors that don't fire lineCallback for every line).
            val (cleanedOutput, oneShotUrls) = MinisUrlMarker.extract(result.output)
            for (raw in oneShotUrls) MinisOpenUrlBroker.offer(raw)
            val output = if (cleanedOutput.isBlank()) "(no output)" else cleanedOutput
            // [T-android-parity-fixes] The coordinator already annotates every
            // non-zero status except its own timeout (124); ensureSuffix adds
            // only what is missing, in the same "(exit code: N)" form, so the
            // model no longer reads the status twice.
            val withExit = if (result.exitCode != 0) ShellExitCode.ensureSuffix(output, result.exitCode) else output
            // Exit code 124 is the BusyBox/GNU timeout-utility convention for
            // a command that exceeded its budget. PersistentShell returns this
            // when its `withTimeoutOrNull(timeout)` wrapper fires.
            val timedOut = result.exitCode == 124

            // Redact env-var values that leaked into the captured output
            // before the model sees them. No-op when Privacy Mode is OFF.
            // Done after the exit status is appended so the suffix can't accidentally
            // contain a secret that escaped masking. The user-visible streamed
            // content (toolBlocks above) is intentionally left unmasked.
            val finalOutput = withExit
            val (redactedOut, redactHits) = com.openminis.app.data.EnvVarRedactor.redactIfEnabled(finalOutput)
            if (redactHits > 0) {
                android.util.Log.i("EnvVarRedact", "shell_execute: masked $redactHits env-var value(s) in tool result")
            }

            // [T-bash-on-demand] M5 self-heal: bash disappeared (user apk del'd)
            // → re-probe next time.
            if (result.exitCode == 127 && bashism.mustSwitchInterpreter) {
                OnDemandBash.markDisappeared()
            }
            // §4.2: append the bashism reminder when we fell back to sh and the
            // command failed OR any silent-class rule was hit (S-class exit-0
            // exception, default-on).
            val withBashReminder = bashReminder?.let { rem ->
                if (result.exitCode != 0 || bashism.hasSilent) "$redactedOut\n\n$rem" else redactedOut
            } ?: redactedOut
            // [T-android-shell-process-budget] Last, so nothing is appended
            // after the note that the command waited in the process queue.
            val withReminder = result.queueNote?.let { "$withBashReminder\n\n$it" } ?: withBashReminder

            ToolExecutionResult(
                output = withReminder,
                success = result.exitCode == 0,
                toolTitle = toolTitle,
                timedOut = timedOut,
            )
        } catch (e: Exception) {
            ToolExecutionResult("Error: ${e.message}", false)
        }
    }

    /**
     * [T-tools-granular-switches] Result for a tool the user has switched off.
     *
     * Phrased for the model, not the user: it states the fact and tells it not
     * to retry, so a refusal ends the attempt instead of provoking a loop. The
     * user is not shown an error — they turned the tool off on purpose.
     */
    internal fun toolDisabledResult(name: String): ToolExecutionResult =
        ToolExecutionResult(
            "The $name tool is disabled in this app's settings and cannot be used. " +
                "Do not try it again in this conversation; continue without it, " +
                "or tell the user it is turned off if the task requires it.",
            false,
        )

    private suspend fun executeBrowserUseTool(argsJson: String): ToolExecutionResult {
        val input = BrowserActionInput.parse(argsJson)
            ?: return ToolExecutionResult("Error: Invalid browser_use input", false)

        return try {
            val result = browserTabPool.execute(input, owner = browserOwnerId)
            val toolTitle = try {
                JSONObject(argsJson).optString("tool_title", "browser_use")
            } catch (_: Exception) { "browser_use" }

            BrowserArtifacts.toolResult(
                result = result,
                toolTitle = toolTitle,
                decodeBase64 = { android.util.Base64.decode(it, android.util.Base64.DEFAULT) },
                clockMs = System::currentTimeMillis,
                persist = ::persistBrowserArtifact,
            )
        } catch (e: Exception) {
            ToolExecutionResult("Error: ${e.message}", false)
        }
    }

    /**
     * Write bytes to <filesDir>/minis-sessions/<sessionId>/browser/<filename>.
     * That directory is bind-mounted to `/var/minis/browser/` so the agent can
     * read it back via file_read / file_write / minis:// URLs.
     * Returns the host absolute path on success, null otherwise.
     */
    private fun persistBrowserArtifact(filename: String, data: ByteArray): String? =
        BrowserArtifacts.persist(activeSessionId, { context.filesDir }, filename, data)

    /**
     * Convert a Linux path under /var/minis/ to a percent-encoded minis:// URL.
     * Mirrors iOS AIChatViewModel.linuxPathToMinisURL.
     */
    private fun linuxPathToMinisURL(path: String): String? = BrowserArtifacts.linuxPathToMinisURL(path)

    /**
     * Resize a JPEG so its longest edge is at most `maxEdge` px. Returns null
     * if already within bounds. Mirrors iOS AIChatViewModel.resizedImageData.
     */
    private fun resizeJpegToMaxEdge(data: ByteArray, maxEdge: Int): ByteArray? =
        ImageBudget.resizeJpegToMaxEdge(data, maxEdge)

    internal fun executeMemoryWriteTool(argsJson: String): ToolExecutionResult {
        val repo = memoryRepository ?: return ToolExecutionResult("Error: Memory not available", false)
        if (!_memoryEnabled.value) {
            val msg = "Memory writes are disabled for this session (user toggled /memory off). Reads remain available."
            return ToolExecutionResult(msg, false, toolTitle = "Memory (disabled)")
        }
        // [MINIS-OZEL 37074] Two layers: the write lands in the project's log by
        // default; the personal log only on an explicit scope=global.
        val result = MemoryTools.executeMemoryWrite(
            argsJson,
            personal = repo,
            project = projectMemoryRepository,
            projectName = _projectName.value,
        )
        // Record for SessionMemorySheet
        val content = try {
            JSONObject(argsJson).optString("content", "")
        } catch (_: Exception) { "" }
        _memoryToolRecords.value = _memoryToolRecords.value + MemoryToolRecord(
            title = result.toolTitle,
            isWrite = true,
            preview = content.lines().firstOrNull { it.isNotBlank() }?.take(100) ?: "",
            output = result.output,
            writtenContent = content,
        )
        return ToolExecutionResult(result.output, result.success, toolTitle = result.toolTitle)
    }

    /**
     * [MINIS-OZEL 11.5 · 37051] `assign_task`: hand work to a colleague.
     *
     * Writes the board row and returns. Deliberately does NOT start the work: a
     * sub agent launched from here would sit inside this member's turn, outside
     * the run's wave accounting, and the next round would begin with an unknown
     * number of agents already running.
     */

    /**
     * [g80] `team_admin` — ekip üzerinde tek değişiklik, sonucu söyleyerek.
     *
     * Neden `memberConfig` gerekmiyor: ekip yönetimi **kullanıcının** işi, bir
     * konsey üyesinin değil. Üye araçları yalnız kendi panolarını görür; bu araç
     * tüm ekibi görür ve yalnız ana ajana açılır (kayıt `AgentTools`'ta).
     */
    private suspend fun executeTeamAdmin(argsJson: String): ToolExecutionResult {
        val title = "team_admin"
        val args: Map<String, Any?> = runCatching {
            val o = org.json.JSONObject(argsJson)
            o.keys().asSequence().associateWith { k -> o.opt(k) }
        }.getOrElse { return ToolExecutionResult("argüman çözülemedi: ${it.message}", false, toolTitle = title) }

        val parsed = com.openminis.app.agent.team.TeamAdminTool.parse(args)
        val command = when (parsed) {
            is com.openminis.app.agent.team.TeamAdminTool.Parsed.Bad ->
                return ToolExecutionResult(parsed.why, false, toolTitle = title)
            is com.openminis.app.agent.team.TeamAdminTool.Parsed.Ok -> parsed.command
        }

        val team = activeTeam()
            ?: return ToolExecutionResult(
                "Etkin ekip yok — önce Ekip ekranından bir ekip seç.",
                false,
                toolTitle = title,
            )

        return when (val r = com.openminis.app.agent.team.TeamAdminTool.apply(command, team)) {
            is com.openminis.app.agent.team.TeamAdminTool.Result.Failed ->
                ToolExecutionResult(r.message, false, toolTitle = title)
            is com.openminis.app.agent.team.TeamAdminTool.Result.Ok -> {
                if (command.op != com.openminis.app.agent.team.TeamAdminTool.Op.LIST) {
                    com.openminis.app.data.team.TeamStore.save(context, r.team)
                }
                ToolExecutionResult(r.message, true, toolTitle = title)
            }
        }
    }

    /**
     * Etkin ekip: koşu içindeysek o ekip, değilse son açılan ekip.
     *
     * Neden "son açılan": kullanıcı sohbette "şu üyeyi duraklat" dediğinde ekran
     * kapalı olabilir; ayarlarda seçili ekip kaynağıdır.
     */
    private fun activeTeam(): com.openminis.app.data.team.Team? {
        memberConfig?.let { cfg ->
            com.openminis.app.data.team.TeamStore.get(context, cfg.teamId)?.let { return it }
        }
        val id = runCatching {
            context.getSharedPreferences("teams", android.content.Context.MODE_PRIVATE)
                .getString("active_team_id", null)
        }.getOrNull()
        id?.let { com.openminis.app.data.team.TeamStore.get(context, it)?.let { t -> return t } }
        return com.openminis.app.data.team.TeamStore.list(context).firstOrNull()
    }

    internal fun executeAssignTask(argsJson: String): ToolExecutionResult {
        val member = memberConfig
            ?: return ToolExecutionResult(
                "assign_task is only available to a council member.", false, toolTitle = "assign_task",
            )
        val title = runCatching {
            org.json.JSONObject(argsJson).optString("tool_title", "assign_task")
        }.getOrDefault("assign_task")

        val call = com.openminis.app.agent.team.AssignTaskTool.parse(
            argsJson = argsJson,
            peerNames = member.peers,
            selfName = member.memberName,
        )
        call.problem?.let { return ToolExecutionResult(it, false, toolTitle = title) }

        val board = com.openminis.app.agent.team.TaskStore.load(context, member.teamId)
        val openForTarget = board.mine(call.to).size
        val thisRound = com.openminis.app.agent.team.AskTeammateQuota
            .tasksAssignedThisRound(member.runId, member.memberName)
        com.openminis.app.agent.team.AssignTaskTool
            .quotaRefusal(thisRound, openForTarget)
            ?.let { return ToolExecutionResult(it, false, toolTitle = title) }

        val task = com.openminis.app.agent.team.TeamTask(
            id = com.openminis.app.agent.team.TaskStore.newId(),
            title = call.title,
            detail = listOf(call.why, call.expect).filter { it.isNotBlank() }.joinToString(" · "),
            owner = call.to,
            runId = member.runId,
            fromClaim = call.why.takeIf { it.startsWith("C", ignoreCase = true) }.orEmpty(),
            createdBy = member.memberName,
        )
        val (saved, refusal) = com.openminis.app.agent.team.TaskStore.add(context, member.teamId, task)
        if (refusal.isNotEmpty()) return ToolExecutionResult(refusal, false, toolTitle = title)

        com.openminis.app.agent.team.AskTeammateQuota.noteTaskAssigned(member.runId, member.memberName)
        val stored = saved.find(task.id) ?: task
        com.openminis.app.agent.team.CouncilLiveRegistry.taskAdded(member.runId, stored)
        return ToolExecutionResult(
            com.openminis.app.agent.team.AssignTaskTool.result(stored.id, call.to, stored.title),
            true,
            toolTitle = title,
        )
    }

    /**
     * [MINIS-OZEL 11.5 · 37050] `task_list`: what is on the board.
     *
     * The default is "my open tasks", not "everything": a member that reads the
     * whole board every turn spends context on work it will never do, and the
     * first symptom is a member answering a colleague's task.
     */
    internal fun executeTaskList(argsJson: String): ToolExecutionResult {
        val member = memberConfig
            ?: return ToolExecutionResult(
                "task_list is only available to a council member.", false, toolTitle = "task_list",
            )
        val o = runCatching { org.json.JSONObject(argsJson) }.getOrDefault(org.json.JSONObject())
        val title = o.optString("tool_title", "task_list")
        val board = com.openminis.app.agent.team.TaskStore.load(context, member.teamId)

        val all = o.optBoolean("all", false)
        val stateFilter = o.optString("state").trim().takeIf { it.isNotEmpty() }
            ?.let { com.openminis.app.agent.team.TaskState.parse(it) }

        val rows = when {
            stateFilter != null -> board.of(stateFilter)
            all -> board.tasks
            else -> board.mine(member.memberName)
        }
        if (rows.isEmpty()) {
            val counts = board.counts()
            return ToolExecutionResult(
                buildString {
                    append("No tasks")
                    if (!all && stateFilter == null) append(" assigned to you") else append(" on the board")
                    append(". Board totals: ")
                    append(
                        com.openminis.app.agent.team.TaskState.entries.joinToString(" ") {
                            "${it.wire}=${counts[it] ?: 0}"
                        },
                    )
                    append(". Use task_update with action=add to open one.")
                },
                true,
                toolTitle = title,
            )
        }
        return ToolExecutionResult(
            buildString {
                appendLine("${rows.size} task(s):")
                rows.take(40).forEach { t ->
                    append("- [${t.id}] ${t.state.wire}")
                    if (t.owner.isNotBlank()) append(" · ${t.owner}")
                    if (t.fromClaim.isNotBlank()) append(" · ${t.fromClaim}")
                    append(": ${t.title}")
                    if (t.detail.isNotBlank()) append(" — ${t.detail.take(200)}")
                    if (t.evidence.isNotEmpty()) {
                        append(" (${t.evidence.size} evidence)")
                    }
                    appendLine()
                }
            }.trim(),
            true,
            toolTitle = title,
        )
    }

    /**
     * [MINIS-OZEL 11.5 · 37050] `task_update`: one transition, and the evidence rule.
     *
     * Every mutation goes through [com.openminis.app.agent.team.TaskStore.update],
     * which refuses without writing. A refused `done` therefore cannot leave the
     * board in the state it was refused in — the failure mode that would make the
     * rule cosmetic.
     */
    internal fun executeTaskUpdate(argsJson: String): ToolExecutionResult {
        val member = memberConfig
            ?: return ToolExecutionResult(
                "task_update is only available to a council member.", false, toolTitle = "task_update",
            )
        val o = runCatching { org.json.JSONObject(argsJson) }.getOrDefault(org.json.JSONObject())
        val title = o.optString("tool_title", "task_update")
        val action = o.optString("action").trim().lowercase()
        val boardBefore = com.openminis.app.agent.team.TaskStore.load(context, member.teamId)

        fun refuse(text: String) = ToolExecutionResult(text, false, toolTitle = title)

        return when (action) {
            "add" -> {
                val newTitle = o.optString("title").trim()
                if (newTitle.isEmpty()) return refuse("action=add needs a `title`.")
                val task = com.openminis.app.agent.team.TeamTask(
                    id = com.openminis.app.agent.team.TaskStore.newId(),
                    title = newTitle,
                    detail = o.optString("detail").trim(),
                    // Default owner is the member that opened it: an unassigned
                    // task nobody picks up is the same as not having opened it.
                    owner = o.optString("owner").trim().ifBlank { member.memberName },
                    runId = member.runId,
                    createdBy = member.memberName,
                )
                val (board, refusal) = com.openminis.app.agent.team.TaskStore.add(context, member.teamId, task)
                if (refusal.isNotEmpty()) return refuse(refusal)
                val stored = board.find(task.id) ?: task
                com.openminis.app.agent.team.CouncilLiveRegistry.taskAdded(member.runId, stored)
                ToolExecutionResult(
                    "Opened task [${stored.id}] \"${stored.title}\" (${stored.state.wire}" +
                        (if (stored.owner.isNotBlank()) ", ${stored.owner}" else "") + ").",
                    true,
                    toolTitle = title,
                )
            }

            "doing", "done", "drop", "assign", "evidence" -> {
                val resolved = com.openminis.app.agent.team.TaskTools
                    .resolve(boardBefore, o.optString("id"))
                resolved.problem?.let { return refuse(it) }
                val task = resolved.task!!

                // A member may only move ITS OWN task. The board is shared, but
                // letting one member mark another's work done is how a dispute
                // gets resolved by the wrong party.
                if (task.owner.isNotBlank() &&
                    !task.owner.equals(member.memberName, ignoreCase = true) &&
                    action != "evidence"
                ) {
                    return refuse(
                        "Task [${task.id}] belongs to ${task.owner}, not to you. Ask them with " +
                            "ask_teammate, or open your own task.",
                    )
                }

                when (action) {
                    "doing" -> moveTask(member, task.id, com.openminis.app.agent.team.TaskState.DOING, title)
                    "done" -> {
                        val value = o.optString("evidence").trim()
                        if (value.isEmpty()) {
                            // Refused BEFORE any write: a `done` that also forgot
                            // its evidence must not half-apply.
                            return refuse(task.doneRefusal())
                        }
                        val source = com.openminis.app.agent.team.TaskTools.evidenceOf(
                            o.optString("evidence_kind"), value, member.memberName,
                        )
                        val (withEvidence, evRefusal) = com.openminis.app.agent.team.TaskStore
                            .update(context, member.teamId) { b -> b.addEvidence(task.id, source) }
                        if (evRefusal.isNotEmpty()) return refuse(evRefusal)
                        val moved = withEvidence.moveTo(task.id, com.openminis.app.agent.team.TaskState.DONE)
                        com.openminis.app.agent.team.TaskStore.save(context, member.teamId, moved.first)
                        moved.third.takeIf { it.isNotEmpty() }?.let { return refuse(it) }
                        com.openminis.app.agent.team.CouncilLiveRegistry.taskAdded(
                            member.runId, moved.second ?: task,
                        )
                        ToolExecutionResult(
                            "Task [${task.id}] is done, with ${source.kind.wire} evidence attached.",
                            true,
                            toolTitle = title,
                        )
                    }
                    "drop" -> {
                        val reason = o.optString("reason").trim()
                        if (reason.isEmpty()) {
                            return refuse(
                                "action=drop needs a `reason`: without one the next run sees an " +
                                    "abandoned task and opens it again.",
                            )
                        }
                        moveTask(
                            member, task.id, com.openminis.app.agent.team.TaskState.DROPPED,
                            title, reason,
                        )
                    }
                    "assign" -> {
                        val owner = o.optString("owner").trim()
                        val (board, refusal) = com.openminis.app.agent.team.TaskStore
                            .update(context, member.teamId) { b -> b.assign(task.id, owner) }
                        if (refusal.isNotEmpty()) return refuse(refusal)
                        toolbarRefreshTasks(member, board)
                        ToolExecutionResult(
                            "Task [${task.id}] is now " +
                                (if (owner.isBlank()) "unassigned" else "owned by $owner") + ".",
                            true,
                            toolTitle = title,
                        )
                    }
                    else -> {
                        val value = o.optString("evidence").trim()
                        if (value.isEmpty()) {
                            return refuse("action=evidence needs a value in `evidence`.")
                        }
                        val source = com.openminis.app.agent.team.TaskTools.evidenceOf(
                            o.optString("evidence_kind"), value, member.memberName,
                        )
                        val (board, refusal) = com.openminis.app.agent.team.TaskStore
                            .update(context, member.teamId) { b -> b.addEvidence(task.id, source) }
                        if (refusal.isNotEmpty()) return refuse(refusal)
                        toolbarRefreshTasks(member, board)
                        ToolExecutionResult(
                            "Evidence attached to [${task.id}] (${source.kind.wire}).",
                            true,
                            toolTitle = title,
                        )
                    }
                }
            }

            else -> refuse(
                "Unknown action \"$action\". Use one of: add, doing, done, drop, assign, evidence.",
            )
        }
    }

    /** One state transition plus the registry ping, in one place. */
    private fun moveTask(
        member: com.openminis.app.agent.team.MemberConfig,
        id: String,
        state: com.openminis.app.agent.team.TaskState,
        toolTitle: String,
        reason: String = "",
    ): ToolExecutionResult {
        val (board, updated, refusal) = com.openminis.app.agent.team.TaskStore
            .load(context, member.teamId)
            .moveTo(id, state, reason)
        if (refusal.isNotEmpty()) return ToolExecutionResult(refusal, false, toolTitle = toolTitle)
        com.openminis.app.agent.team.TaskStore.save(context, member.teamId, board)
        updated?.let { com.openminis.app.agent.team.CouncilLiveRegistry.taskAdded(member.runId, it) }
        return ToolExecutionResult(
            "Task [$id] is now ${state.wire}.",
            true,
            toolTitle = toolTitle,
        )
    }

    /** Push a changed board into the live registry so an open screen updates. */
    private fun toolbarRefreshTasks(
        member: com.openminis.app.agent.team.MemberConfig,
        board: com.openminis.app.agent.team.TaskBoard,
    ) {
        board.tasks.forEach { com.openminis.app.agent.team.CouncilLiveRegistry.taskAdded(member.runId, it) }
    }

    /**
     * [MINIS-OZEL 11.5 · 37065] `ask_teammate`: one question, one short answer.
     *
     * ## Why the peer is resolved through the run and not through the roster
     *
     * The member's peer list is the team it belongs to, captured when the member
     * was stamped. Going back to `TeamStore` would let an edit mid-run silently
     * change who a question reaches, and — worse — would answer for a member that
     * is not in this run at all.
     *
     * ## Why a failure never throws
     *
     * The asker is mid-turn. A peer that is unreachable, rate-limited or simply
     * quiet must leave the asker able to continue: it gets a sentence saying so and
     * records the gap in its position, which is exactly what an honest agent does
     * when it could not confirm something.
     */
    private suspend fun executeAskTeammate(argsJson: String): ToolExecutionResult {
        val member = memberConfig
            ?: return ToolExecutionResult("ask_teammate needs a member context.", false, toolTitle = "ask_teammate")
        val title = runCatching {
            org.json.JSONObject(argsJson).optString("tool_title", "ask_teammate")
        }.getOrDefault("ask_teammate")

        val call = com.openminis.app.agent.team.AskTeammateTool.parse(argsJson, member.peers)
        call.problem?.let { return ToolExecutionResult(it, false, toolTitle = title) }

        val quota = com.openminis.app.agent.team.AskTeammateQuota
        val askedRound = quota.askedThisRound(member.runId, member.memberName)
        val askedRun = quota.askedThisRun(member.runId, member.memberName)
        com.openminis.app.agent.team.AskTeammateTool
            .quotaRefusal(askedRound, askedRun)
            ?.let { return ToolExecutionResult(it, false, toolTitle = title) }

        // Same question twice is the retry path, not a second question.
        val normalized = call.question.lowercase().trim().take(200)
        if (!quota.noteQuestion(member.runId, member.memberName, call.name, normalized)) {
            return ToolExecutionResult(
                "You already asked ${call.name} that this round. Their answer is above — " +
                    "re-asking will get the same reply.",
                false,
                toolTitle = title,
            )
        }

        val repository = providerRepository
        val entry = com.openminis.app.agent.team.AndroidCouncilRuntime
            .peerEntryFor(context, member, call.name)
        if (entry == null) {
            return ToolExecutionResult(
                com.openminis.app.agent.team.AskTeammateTool.noAnswer(
                    call.name, "no usable model is pinned for them",
                ),
                false,
                toolTitle = title,
            )
        }

        val peerRole = com.openminis.app.data.team.TeamStore.list(context)
            .firstOrNull { it.id == member.teamId }
            ?.members?.firstOrNull { it.name.equals(call.name, ignoreCase = true) }
            ?.role

        return try {
            val answer = kotlinx.coroutines.withTimeoutOrNull(
                com.openminis.app.agent.team.AskTeammateTool.TIMEOUT_MS,
            ) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val instance = repository.instance(entry.providerInstanceId)
                        ?: throw IllegalStateException("peer provider instance missing")
                    val apiKey = repository.requestCredential(instance)
                        ?: throw IllegalStateException("no credential for ${instance.label}")
                    val provider = com.openminis.app.provider.ProviderFactory.create(
                        instance, apiKey, entry.model, context,
                        sessionId = com.openminis.app.provider.ProviderFactory.oneOffSessionId(),
                        overrides = entry.overrides,
                    )
                    provider.sendMessage(
                        messages = listOf(
                            com.openminis.app.data.model.LLMMessage(
                                role = com.openminis.app.data.model.LLMMessage.Role.USER,
                                content = com.openminis.app.agent.team.AskTeammateTool.peerPrompt(
                                    asker = member.memberName,
                                    question = call.question,
                                    role = peerRole,
                                ),
                            ),
                        ),
                        // No system prompt and no tools: the answer must be what
                        // the peer already knows. A peer that goes looking is a
                        // second research pass nobody budgeted for.
                        systemPrompt = null,
                        maxTokens = PEER_ANSWER_MAX_TOKENS,
                        temperature = 0.2,
                        thinkingLevel = com.openminis.app.data.model.ThinkingLevel.OFF,
                    ).text.trim()
                }
            }
            if (answer.isNullOrBlank()) {
                ToolExecutionResult(
                    com.openminis.app.agent.team.AskTeammateTool.noAnswer(
                        call.name, "no answer within ${com.openminis.app.agent.team.AskTeammateTool.TIMEOUT_MS / 1000}s",
                    ),
                    false,
                    toolTitle = title,
                )
            } else {
                ToolExecutionResult(
                    com.openminis.app.agent.team.AskTeammateTool.result(call.name, answer),
                    true,
                    toolTitle = title,
                )
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            ToolExecutionResult(
                com.openminis.app.agent.team.AskTeammateTool.noAnswer(call.name, e.message ?: "the call failed"),
                false,
                toolTitle = title,
            )
        }
    }

    /**
     * [F12 · 2026-12-02] `tool_catalog` — daraltılmış şemada gizlenen araçları
     * listeler ve açar.
     *
     * Neden gerekli: `ToolRouter` niyete göre şemayı daraltıyor (3 662 jeton
     * tasarrufu) ama model kalanları **göremiyordu**; `closedCatalog()` bu iş
     * için yazılmış ve hiç çağrılmamıştı (`.22` sınıfı). Bu araç o boşluğu
     * kapatıyor: bilgi silinmiyor, ihtiyaç anında geliyor.
     *
     * Katalog, **o an tam şemaya girebilecek** araçlardan oluşur (niyet
     * daraltması uygulanmamış hâli); aksi halde model açamayacağı bir isim
     * görüp boşuna denerdi.
     */
    internal fun executeToolCatalog(argsJson: String): ToolExecutionResult {
        val o = runCatching { org.json.JSONObject(argsJson) }.getOrNull()
            ?: return ToolExecutionResult(
                com.openminis.app.agent.router.ToolCatalog.listText(
                    emptyList(), emptyMap(),
                ) + "\n(arguments were not valid JSON)",
                false,
                toolTitle = "tool_catalog",
            )
        val action = o.optString("action").lowercase()
        val tam = agentToolsFull()
        val oneLiner = tam.associate { it.name to it.description.take(110).replace('\n', ' ') }
        val anlik = agentTools.map { it.name }.toSet()

        return when (action) {
            "list" -> {
                val gizli = com.openminis.app.agent.router.ToolCatalog.hidden(
                    anlik.toList(), tam.map { it.name },
                )
                ToolExecutionResult(
                    com.openminis.app.agent.router.ToolCatalog.listText(gizli, oneLiner),
                    true,
                    toolTitle = "tool_catalog",
                )
            }
            "load" -> {
                val istenen = o.optJSONArray("names")?.let { a ->
                    (0 until a.length()).map { a.optString(it) }
                } ?: emptyList()
                val bilinen = tam.map { it.name }
                toolCatalogLoaded.addAll(istenen.filter { it in bilinen })
                ToolExecutionResult(
                    com.openminis.app.agent.router.ToolCatalog.loadText(istenen, bilinen),
                    true,
                    toolTitle = "tool_catalog",
                )
            }
            else -> ToolExecutionResult(
                "Unknown action. Use \"list\" or \"load\".",
                false,
                toolTitle = "tool_catalog",
            )
        }
    }

    internal fun executeMemoryGetTool(argsJson: String): ToolExecutionResult {
        val repo = memoryRepository ?: return ToolExecutionResult("Error: Memory not available", false)
        // [MINIS-OZEL 37074] `all` searches the project layer first, then the
        // personal one, each under its own header so a hit is attributable.
        val result = MemoryTools.executeMemoryGet(
            argsJson,
            personal = repo,
            project = projectMemoryRepository,
            projectName = _projectName.value,
        )
        val keywords = try {
            JSONObject(argsJson).optString("keywords", "")
        } catch (_: Exception) { "" }
        _memoryToolRecords.value = _memoryToolRecords.value + MemoryToolRecord(
            title = result.toolTitle,
            isWrite = false,
            preview = if (keywords.isNotBlank()) "Search: $keywords" else result.output.take(100),
            output = result.output,
            keywords = keywords,
        )
        return ToolExecutionResult(result.output, result.success, toolTitle = result.toolTitle)
    }

    // ─── UI Helpers ──────────────────────────────────────────────────────

    private fun mergeDelegateOverrides(blocks: List<AssistantBlock>): List<AssistantBlock> {
        if (delegateBlockOverrides.isEmpty()) return blocks
        return blocks.map { b ->
            delegateBlockOverrides[b.id]?.let { o ->
                // [T-android-orphaned-running-tool-spin] An override is a live
                // claim, and this map is never cleared on session load — so a
                // delegate whose completion never landed would re-stamp
                // RUNNING over the DB-derived status on EVERY reload, forever.
                // A RUNNING block draws an infinite shimmer, which invalidates
                // every frame: measured at 91 fps and 85-130% of a core on an
                // idle Pixel 6 until the session was closed. Drop a spinner
                // override whose job is gone and keep what the DB derived.
                val status = if (OrphanedRunningToolGate.overrideMayApply(
                        o.toolStatus, isLiveRun = _isStreaming.value, jobIsAlive = delegateJobIsAlive(o.content),
                    )
                ) {
                    o.toolStatus ?: b.toolStatus
                } else {
                    b.toolStatus
                }
                b.copy(content = o.content, toolStatus = status)
            } ?: b
        }
    }

    /**
     * [T-android-orphaned-running-tool-spin] Whether the sub-agent job named by
     * a delegate block's JSON payload is still live.
     *
     * The payload carries `job_id` (see HelperRunner.progressJson); an id that
     * the registry no longer holds as active means the run is over, however the
     * block was last stamped. Unparseable payload → treat as NOT alive: the
     * cost of being wrong is a spinner that stops, versus one that never does.
     */
    private fun delegateJobIsAlive(content: String): Boolean {
        val jobId = runCatching { org.json.JSONObject(content).optString("job_id", "") }.getOrNull()
        if (jobId.isNullOrEmpty()) return false
        return com.openminis.app.agent.jobs.AgentJobRegistry.job(jobId)?.isActive == true
    }

    /**
     * [T-p2-background-helper] Write a delegate block by tool_use id — the
     * block index is not stable across the parent's later turns and reloads.
     * Records a live override for the running loop and patches the canonical
     * list (and the streaming overlay) directly. Main thread.
     */
    internal fun writeDelegateBlock(toolId: String, content: String, status: ToolBlockStatus?) {
        val prev = delegateBlockOverrides[toolId]
        delegateBlockOverrides[toolId] = AssistantBlock(
            id = toolId, kind = "tool_use", content = content,
            toolStatus = status ?: prev?.toolStatus, toolName = com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME,
        )
        fun patch(blocks: List<AssistantBlock>): List<AssistantBlock>? {
            if (blocks.none { it.id == toolId }) return null
            return blocks.map { if (it.id == toolId) it.copy(content = content, toolStatus = status ?: it.toolStatus) else it }
        }
        _messages.value = _messages.value.map { m ->
            if (m.role != "assistant") m else patch(m.toolBlocks)?.let { m.copy(toolBlocks = it) } ?: m
        }
        val overlay = _streamingById.value
        if (overlay.isNotEmpty()) {
            var changed = false
            val next = overlay.mapValues { (_, d) -> patch(d.toolBlocks)?.let { changed = true; d.copy(toolBlocks = it) } ?: d }
            if (changed) _streamingById.value = next
        }
    }

    internal fun clearDelegateOverride(toolId: String) { delegateBlockOverrides.remove(toolId) }

    internal fun updateAssistantMessage(
        id: String,
        content: String,
        isStreaming: Boolean,
        toolBlocksIn: List<AssistantBlock>,
        isAwaitingModelResponse: Boolean = false,
    ) {
        val toolBlocks = mergeDelegateOverrides(toolBlocksIn)
        // T-streaming-side-channel: during a live turn, write high-frequency
        // fields into [_streamingById] instead of mutating the canonical
        // message list. This keeps the `messages` StateFlow reference stable
        // across the turn so ChatScreen's top-level reads
        // (`messages.any/.associate/.isNotEmpty/.lastOrNull`) don't trigger
        // a full recompose of the 8980-line composable on every token.
        //
        // On stream end (isStreaming=false), drain the accumulated delta
        // back into the canonical message in a single `_messages` emit, then
        // clear the side-channel entry so post-turn reads (history rebuild,
        // persist, agent loop) see the canonical truth.
        if (isStreaming) {
            // [T-android-stop-late-write] The overlay belongs to the running
            // turn's current bubble only. Any other streaming write (a turn
            // that was stopped or already ended, a sealed bubble, a background
            // sub agent's progress after its parent turn finished) would create
            // an entry no stream-end path drains, and mergeStreamingOverlay
            // would paint it - RUNNING and all - over the canonical message for
            // as long as the chat stays open. writeDelegateBlock still patches
            // the canonical list for the sub-agent case.
            if (!liveTurn.acceptsStreamingWrite(id)) {
                noteStopLateOverlay(id, toolBlocks)
                return
            }
            com.openminis.app.diagnostics.JankDiag.onStreamChunk(content.length)
            val toolBlocksImmutable = toolBlocks.toList()

            // [T-android-stream-flush-dualpath] Dual-path flush at the
            // message-accumulation layer (NOT per-fragment, which never
            // throttled). Decide whether to publish this delta now:
            //   • structural change (toolBlocks count / awaiting flag) →
            //     publish immediately — these drive tool-bubble UI and must
            //     never be coalesced away or the bubble state stalls.
            //   • else time-path: enough ms since last publish for this length.
            //   • else newline fast-path: a line break in the newly-streamed
            //     chunk + ≥50 new chars, gated to short docs (iOS parity).
            // When none fire, stash the latest as a trailing publish so the
            // final chunk before a pause still lands; a fresh delta cancels
            // and replaces it.
            val st = streamFlushStates.getOrPut(id) {
                StreamFlushState().also { it.lastFlushedLen = 0 }
            }
            val prev = _streamingById.value[id]
            // [T-android-stream-flush-review] Structural change also covers an
            // in-place tool-block STATUS flip (running → success), not just a
            // count change — otherwise a spinner→checkmark could lag up to one
            // throttle tier. Compare a cheap (kind,status) fingerprint.
            val toolStatusChanged = prev != null &&
                prev.toolBlocks.size == toolBlocksImmutable.size &&
                toolBlocksImmutable.indices.any { i ->
                    prev.toolBlocks[i].toolStatus != toolBlocksImmutable[i].toolStatus
                }
            val structuralChange = prev == null ||
                prev.toolBlocks.size != toolBlocksImmutable.size ||
                prev.isAwaitingModelResponse != isAwaitingModelResponse ||
                toolStatusChanged
            val now = System.currentTimeMillis()
            val elapsed = now - st.lastFlushMs
            val throttle = streamFlushThrottleMs(content.length)
            val newChunk = if (content.length > st.lastFlushedLen) {
                content.substring(st.lastFlushedLen.coerceAtMost(content.length))
            } else ""
            val unflushed = content.length - st.lastFlushedLen
            val newlineFlush = content.length < NEWLINE_FLUSH_MAX_LEN &&
                newChunk.contains('\n') &&
                unflushed >= NEWLINE_FLUSH_MIN_CHARS

            fun publish(text: String, blocks: List<AssistantBlock>, awaiting: Boolean) {
                // The trailing job publishes after a delay; the turn may have
                // been stopped in between.
                if (!liveTurn.acceptsStreamingWrite(id)) return
                com.openminis.app.diagnostics.JankDiag.onStreamPublish()
                _streamingById.value = _streamingById.value + (
                    id to StreamingDelta(
                        content = text,
                        toolBlocks = blocks,
                        isAwaitingModelResponse = awaiting,
                    )
                )
                st.lastFlushMs = System.currentTimeMillis()
                st.lastFlushedLen = text.length
            }

            if (structuralChange || elapsed >= throttle || newlineFlush) {
                st.trailingJob?.cancel()
                st.trailingJob = null
                st.pendingContent = null
                publish(content, toolBlocksImmutable, isAwaitingModelResponse)
            } else {
                // Throttled: always record this delta as the freshest pending
                // value, so whenever the trailing job fires it publishes the
                // latest text — not whatever was captured when it was first
                // scheduled (review #2). Schedule the job only once.
                st.pendingContent = content
                st.pendingBlocks = toolBlocksImmutable
                st.pendingAwaiting = isAwaitingModelResponse
                if (st.trailingJob == null) {
                    val wait = (throttle - elapsed).coerceAtLeast(16L)
                    st.trailingJob = viewModelScope.launch {
                        kotlinx.coroutines.delay(wait)
                        val pc = st.pendingContent
                        if (pc != null) {
                            publish(pc, st.pendingBlocks, st.pendingAwaiting)
                            st.pendingContent = null
                        }
                        st.trailingJob = null
                    }
                }
            }
            // [T-android-timeout-while-running] If a transient banner
            // (`message.error`) is still on the canonical assistant message
            // when a fresh streaming event arrives, the banner is stale —
            // the model is producing again, by construction the prior
            // transient timeout / retry / fallback has been resolved.
            // Clear it in the same mutation. setTransientInlineError /
            // setInlineError are the only paths that write `error`; the
            // terminal path (setInlineError) sets isStreaming=false on the
            // same message in the same emit, so it cannot reach this
            // branch and the clear is safe.
            //
            // Field report (0.10): user saw a red "timeout / retry" banner
            // glued to the bottom of the conversation while the agent
            // continued running (LM Studio tool loop on 30/30, "Minis is
            // thinking" indicator). Caused by (a) the fallback-switch branch in
            // runAgentLoop not calling clearInlineError(), and (b) the
            // streaming-side-channel writing every subsequent delta into
            // _streamingById without ever touching _messages where
            // `error` lives. (a) is fixed at the fallback site; (b) is
            // fixed here defensively so any future write-path that forgets
            // to clear can't strand a stale banner across the rest of
            // the turn.
            val canonical = _messages.value
            val canonicalIdx = canonical.indexOfLast { it.id == id }
            if (canonicalIdx >= 0 && canonical[canonicalIdx].error != null) {
                val updated = canonical.toMutableList()
                updated[canonicalIdx] = canonical[canonicalIdx].copy(error = null)
                _messages.value = updated
            }
            return
        }
        // [T-android-stream-flush-dualpath] Stream end → cancel any pending
        // trailing flush and drop the throttle accumulator for this message;
        // the canonical drain below publishes the final, complete text.
        clearStreamFlushState(id)
        // Stream end → sync delta into canonical message + clear side-channel.
        val current = _messages.value
        val idx = current.indexOfLast { it.id == id }
        if (idx < 0) {
            // The message itself is gone (e.g. clearChat raced ahead) —
            // just clear any leftover stream delta and bail.
            if (_streamingById.value.containsKey(id)) {
                _streamingById.value = _streamingById.value - id
            }
            return
        }
        val updated = current.toMutableList()
        updated[idx] = current[idx].copy(
            content = content,
            isStreaming = false,
            toolBlocks = toolBlocks.toList(),
            isAwaitingModelResponse = isAwaitingModelResponse,
        )
        _messages.value = updated
        if (_streamingById.value.containsKey(id)) {
            _streamingById.value = _streamingById.value - id
        }
    }

    /**
     * Read a message's content + toolBlocks honoring any active streaming
     * delta. Use this from non-render code that needs the "current" view of
     * a message during a live turn (e.g. agent history builders, persistence
     * snapshots) without forcing the render layer to consult the delta map.
     */
    internal fun effectiveContent(id: String): String? {
        val delta = _streamingById.value[id]
        if (delta != null) return delta.content
        return _messages.value.firstOrNull { it.id == id }?.content
    }

    /**
     * Force-drain any outstanding streaming delta for [id] back into the
     * canonical message and clear the side-channel slot. Called from turn
     * exit paths (cancel / error / retry / resume / clearChat) so the
     * canonical message reflects all accumulated content even if the last
     * [updateAssistantMessage] call had isStreaming=true.
     */
    private fun flushStreamingDelta(id: String) {
        val delta = _streamingById.value[id] ?: return
        val current = _messages.value
        val idx = current.indexOfLast { it.id == id }
        if (idx >= 0) {
            val updated = current.toMutableList()
            updated[idx] = current[idx].copy(
                content = delta.content,
                isStreaming = false,
                // [T-android-stop-late-write] Never let the overlay undo a
                // status the canonical message already holds as finished.
                toolBlocks = InFlightToolHeal.mergeOverlayBlocks(current[idx].toolBlocks, delta.toolBlocks),
                isAwaitingModelResponse = delta.isAwaitingModelResponse,
            )
            _messages.value = updated
        }
        // [T-android-stream-flush-review] Cancel the pending trailing flush
        // BEFORE clearing the side channel — otherwise its viewModelScope
        // coroutine (not cancelled by streamJob.cancel) fires later and
        // re-adds the orphan side-channel entry, reviving a stale "thinking"
        // row after the turn was stopped/drained.
        clearStreamFlushState(id)
        _streamingById.value = _streamingById.value - id
    }

    /** Drain ALL outstanding streaming deltas (called on global resets). */
    private fun flushAllStreamingDeltas() {
        clearAllStreamFlushStates()
        val pending = _streamingById.value
        if (pending.isEmpty()) return
        val current = _messages.value.toMutableList()
        var changed = false
        for ((id, delta) in pending) {
            val idx = current.indexOfLast { it.id == id }
            if (idx < 0) continue
            current[idx] = current[idx].copy(
                content = delta.content,
                isStreaming = false,
                // [T-android-stop-late-write] A later cancel used to copy a
                // stale overlay's RUNNING back over the CANCELLED history here.
                toolBlocks = InFlightToolHeal.mergeOverlayBlocks(current[idx].toolBlocks, delta.toolBlocks),
                isAwaitingModelResponse = delta.isAwaitingModelResponse,
            )
            changed = true
        }
        if (changed) _messages.value = current
        _streamingById.value = emptyMap()
    }

    /**
     * Build the ordered AgentContentPart list for this turn by walking the slice of
     * `allToolBlocks` that belongs to the current turn (from `turnStartBlockIndex` to
     * the end). Text blocks become `Text`, tool_use blocks become `ToolUse` — the
     * original stream order is preserved by the list slice order. Thinking and info
     * blocks are skipped (they're persisted via `reasoningContent` or not at all).
     */
    internal fun buildTurnParts(
        allToolBlocks: List<AssistantBlock>,
        turnStartBlockIndex: Int,
        toolCallInputs: Map<String, String>,
    ): List<AgentContentPart> {
        if (turnStartBlockIndex >= allToolBlocks.size) return emptyList()
        val out = mutableListOf<AgentContentPart>()
        for (i in turnStartBlockIndex until allToolBlocks.size) {
            val block = allToolBlocks[i]
            when (block.kind) {
                "text" -> if (block.content.isNotEmpty()) {
                    out.add(AgentContentPart.Text(block.content))
                }
                "tool_use" -> {
                    val name = block.toolName
                    if (name.isBlank()) continue
                    val inputStr = toolCallInputs[block.id] ?: "{}"
                    val inputJson = try { JSONObject(inputStr) } catch (_: Exception) { JSONObject() }
                    // [T-android-gemini3-thoughtsig / #179] Carry the block's
                    // signature into the persisted/replayed ToolUse.
                    out.add(AgentContentPart.ToolUse(block.id, name, inputJson, thoughtSignature = block.thoughtSignature))
                }
                // "thinking" / "info" → not persisted in parts
                else -> { /* skip */ }
            }
        }
        return out
    }

    /**
     * Persist a single agent turn: the ordered list of AgentContentParts produced
     * in this turn (text segments and tool_use blocks interleaved in the order they
     * were emitted). Mirrors iOS's per-turn `persistAgentMessage` — one DB row per
     * turn, no cross-turn accumulation, preserving `parts` array order.
     *
     * This is the right entry point for the agent loop; the legacy
     * `persistAssistantMessage(text, usage, toolBlocks, ...)` accumulated all history
     * on every call, which caused:
     *   - Duplicate tool_use rows across turns (crashed LazyColumn key uniqueness)
     *   - Orphan tool_result detection thrashing (sanitize injecting placeholders)
     *   - Lost chronological text ↔ tool_use ordering within a single turn
     */
    /**
     * Serialize a turn's [AgentContentPart] list into the on-disk parts_json
     * shape (text + toolUse blocks). Shared by [persistAssistantTurn] (the
     * authoritative per-turn row write) and the live session-list preview
     * update ([T-android-session-last-message-live-tool-call]) so both produce
     * an identical payload that [ChatRepository.extractTextPreview] understands.
     */
    internal fun buildAssistantPartsJson(
        parts: List<AgentContentPart>,
        toolBlockMeta: Map<String, AssistantBlock>,
    ): String = buildString {
        append("[")
        parts.forEachIndexed { index, part ->
            if (index > 0) append(",")
            when (part) {
                is AgentContentPart.Text -> {
                    append("""{"type":"text","value":${escapeJson(part.text)}}""")
                }
                is AgentContentPart.ToolUse -> {
                    // Skip tool_use with blank name — upstream bug guard.
                    val name = part.name
                    if (name.isBlank()) return@forEachIndexed
                    val inputStr = part.input.toString()
                    val meta = toolBlockMeta[part.id]
                    val desc = meta?.toolTitle ?: ""
                    val pageURL = meta?.browserURL ?: ""
                    val imgPath = meta?.imageFilePath ?: ""
                    // [T-android-gemini3-thoughtsig / #179] Persist the captured
                    // signature (null-literal when absent) so it survives a session
                    // reload and can be replayed on the historical functionCall.
                    val sigJson = part.thoughtSignature?.let { escapeJson(it) } ?: "null"
                    append("""{"type":"toolUse","value":{"toolUseId":${escapeJson(part.id)},"name":${escapeJson(name)},"input":${escapeJson(inputStr)},"description":${escapeJson(desc)},"pageURL":${escapeJson(pageURL)},"imageFilePath":${escapeJson(imgPath)},"thoughtSignature":$sigJson}}""")
                }
                else -> { /* tool_result is persisted via persistToolResultMessage */ }
            }
        }
        append("]")
    }

    internal suspend fun persistAssistantTurn(
        parts: List<AgentContentPart>,
        usage: LLMUsage?,
        reasoningContent: String? = null,
        toolBlockMeta: Map<String, AssistantBlock> = emptyMap(),
        // [T-android-usage-capsule-live] The UI bubble this turn belongs to,
        // so the persisted usage can be stamped onto it right away. Null keeps
        // the DB-only behaviour for callers that have no bubble.
        uiAssistantId: String? = null,
        // [T-android-token-usage-output-speed] Wall-clock ms this turn spent
        // streaming. Written into the usage row as `streamMs` so Output Speed
        // is recomputed from the DB like every other figure in the sheet. 0 =
        // "not measured", which is also what every row written before this
        // change reads as — hence a NEW key rather than a changed one.
        streamMs: Long = 0L,
    ): String? {
        if (parts.isEmpty()) return null
        val partsJson = buildAssistantPartsJson(parts, toolBlockMeta)
        val tokenJson = usage?.let {
            """{"inputTokens":${it.inputTokens},"outputTokens":${it.outputTokens},"cacheCreationTokens":${it.cacheCreationInputTokens ?: 0},"cacheReadTokens":${it.cacheReadInputTokens ?: 0},"latestContextTokens":${it.latestContextTokens},"streamMs":$streamMs${com.openminis.app.usage.StoredUsageJson.extraFields(it)}${calibrationJsonFields()}}"""
        }
        // [MINIS-OZEL 11.1] Count this request against the provider instance's
        // daily budget. Placed here because this is the one point every finished
        // request passes through with its usage attached — the streaming path,
        // the retry path and the tool-loop path all end up writing a turn.
        recordFreeTierUsage(usage)
        // [37081] Same funnel, same reason: every finished request with usage
        // passes through here. Real `usage` only — an estimate recorded as fact
        // would let the user believe the cap is respected when it is guessed.
        usage?.let { u ->
            runCatching {
                com.openminis.app.ozel.BudgetStore.record(
                    ctx = context,
                    sessionId = realSessionId.ifEmpty { sessionId },
                    tokens = u.inputTokens.toLong() + u.outputTokens.toLong() +
                        (u.cacheReadInputTokens?.toLong() ?: 0L) +
                        (u.cacheCreationInputTokens?.toLong() ?: 0L),
                    usd = null,
                    estimated = false,
                    modelId = currentModelSnapshot()?.modelId,
                )
            }
        }
        val entity = chatRepository.appendMessage(
            realSessionId.ifEmpty { sessionId }, "assistant", partsJson, tokenJson,
            reasoningContent = reasoningContent,
            // [T-token-attribution-snapshot] From the live request context, not
            // the session row — see currentModelSnapshot().
            modelSnapshot = currentModelSnapshot(),
        )

        // [T-android-usage-capsule-live] Stamp the usage capsule's data onto
        // the LIVE bubble, not just the DB row.
        //
        // `ChatMessage.tokenUsage` / `completedAt` were only ever populated by
        // `toChatMessages()` — the DB-load path — so a freshly streamed reply
        // had `tokenUsage == null`, `buildFlatChatItems` emitted no
        // AssistantUsage row for it, and tapping blank space in the reply did
        // nothing. Leaving and re-entering the session ran loadSession(),
        // which parsed the row from the DB, and only then did the capsule
        // appear. That was the reported symptom exactly: "刚 streaming 完的
        // 没有，重新进入会话后就又有了".
        //
        // Derived from the persisted entity — `ChatTokenUsage.parse(entity.
        // tokenUsage)` + `entity.createdAt` — precisely as the load path does
        // (toChatMessages), so the live bubble and a reloaded one cannot
        // disagree. Each tool turn overwrites the previous stamp, which is the
        // same "merged bubble reports the LAST turn's usage" rule the load
        // path's merge step applies.
        //
        // Setting this while the bubble is still streaming (the tool-turn
        // path) is harmless: the flat build also gates on `!isStreaming`, so
        // the row stays hidden until the final turn flips streaming off, and
        // then appears with the last turn's numbers already in place.
        if (uiAssistantId != null) {
            val stampedUsage = ChatTokenUsage.parse(entity.tokenUsage)
            withContext(Dispatchers.Main) {
                var hit = false
                // [T-android-usage-capsule-live-reload] A turn with no usage
                // (provider sent none) must not wipe the capsule an earlier tool
                // turn of this same bubble already stamped. The reload path's
                // merge keeps `msg.tokenUsage ?: prev.tokenUsage`; the live path
                // used to assign a possibly-null value, so the capsule vanished
                // live and came back after a reload. Same rule on both paths now.
                _messages.value = _messages.value.map { m ->
                    if (m.id == uiAssistantId) { hit = true; m.copy(tokenUsage = stampedUsage ?: m.tokenUsage, completedAt = entity.createdAt) } else m
                }
                // One line per turn. `hit=false` means the bubble id was not in
                // the list — the exact silent failure this fix exists to end.
                AppLogger.info(
                    TAG_STREAM,
                    "[UsageCapsule] live stamp ui=${uiAssistantId.take(20)} hit=$hit " +
                        "ctx=${stampedUsage?.latestContextTokens ?: -1} db=${entity.id.take(8)}",
                )
            }
        }
        return entity.id
    }

    @Deprecated("Use persistAssistantTurn(parts, ...) for per-turn delta persistence")
    /**
     * Persist tool results as a user-role message (mirrors iOS behavior).
     * [durationsMs] by tool_use id: written as iOS's `snapshot.duration`
     * (seconds) so the pill and fold times survive a reload.
     */
    internal suspend fun persistToolResultMessage(parts: List<AgentContentPart>, durationsMs: Map<String, Long> = emptyMap()): String? =
        ToolResultWrap.persist(parts, durationsMs, { realSessionId.ifEmpty { sessionId } }) { sid, role, partsJson ->
            chatRepository.appendMessage(sid, role, partsJson).id
        }

    private fun buildSystemPrompt(): String? {
        // Cache-friendly layout: keep `base` byte-stable by stripping out anything
        // that varies per request, then append a "Runtime context" suffix at the
        // very end with all the dynamic bits (date, timezone, locale, configured
        // minis-model-use count). OpenAI / DeepSeek prompt caching is prefix-
        // based, so the longer the static head, the better the hit rate.
        // Pre-T122 the prompt embedded `Current time: yyyy-MM-dd HH:mm` mid-base,
        // which guaranteed cache misses across minute boundaries — even a quick
        // follow-up could land on a different minute and pay full ingestion.
        val today = java.time.LocalDate.now()
        val dateStr = today.format(java.time.format.DateTimeFormatter.ISO_LOCAL_DATE)
        val tzId = java.util.TimeZone.getDefault().id
        val lang = context.resources.configuration.locales[0].toLanguageTag()

        // Count of agent-loop-visible models for the `minis-model-use` CLI
        // (exposed as a shell command via the native_offload handler).
        val modelUseCount = try { providerRepository.resolvedAgentLoopEntries().size } catch (_: Exception) { 0 }

        // [T-soul-md] Layer 1 is rendered by SystemPromptBuilder, which
        // owns the "You are <name>, a capable AI assistant running on an
        // Android device ..." identity sentence (parametric on SOUL.md's
        // `name` field) and optionally appends a clearly-labeled
        // Personality section from SOUL.md's body. The original wording
        // is preserved inside SystemPromptBuilder.IDENTITY_TEMPLATE so we
        // don't regress model behavior that depended on it. When SOUL.md
        // has no personality body, identitySection() returns the identity
        // sentence with its original single trailing space — the full
        // assembled prompt then matches the pre-SOUL prompt byte-for-byte.
        // [T-p1-delegate-task] A helper gets an environment description in place
        // of the SOUL identity — describe the calling context, do not assign a
        // persona (the minis-model-use identity-pollution lesson).
        // [T-android-subagent-prompt-parity] Hoisted above the identity section:
        // a helper's preamble now carries the shared-browser paragraph, which
        // must be dropped when browser_use is switched off (same prompt/schema
        // drift rule as the parent's browser bullet below).
        val browserToolEnabled = com.openminis.app.tools.AgentToolSwitch.BROWSER.isEnabled(context)
        val identitySection = helperConfig?.let {
            com.openminis.app.agent.jobs.HelperRunner.identitySection(it, browserEnabled = browserToolEnabled)
        }
            ?: com.openminis.app.agent.SystemPromptBuilder.identitySection(context)
        // [T-memory-toggle-gates-injection-and-tools-android] Mirror the iOS
        // gate: when memory is disabled for this session, replace the
        // "memory_write / memory_get" tool bullets and the "Memory system:"
        // guidance block with a single explicit DISABLED notice. The model
        // never sees the tools either (filtered in agentTools above), but
        // surfacing the state in the prompt lets it explain why memories
        // aren't reachable when the user asks. The fragment / tool dual
        // gate is symmetrical: enable both or disable both, never mismatch.
        val memoryOn = _memoryEnabled.value
        val toolListMemoryBullets = if (memoryOn) {
            """
${com.openminis.app.agent.jobs.HelperRunner.systemPromptBullet(!isHelper && com.openminis.app.agent.jobs.AgentSettings.isEnabled(context))}${subAgentRosterPromptSection()}- memory_write: Save a memory entry to today's daily log (YYYY-MM-DD.md). Use proactively to note user preferences, project patterns, and important context.
- memory_get: Recall memories with keyword search. Check memory at the start of new topics to leverage past knowledge."""
        } else {
            // Empty — no memory_write / memory_get bullets when disabled.
            // The "Memory system:" section below also collapses, so the
            // model gets a coherent picture rather than half-mentioned
            // tools it can't actually call.
            ""
        }
        val memorySystemSection = if (memoryOn) {
            """

Memory system (currently ENABLED):
- memory_write writes to today's daily log (YYYY-MM-DD.md) — use it for session notes, key facts, project context, things learned, and action items.
- GLOBAL.md (/var/minis/memory/GLOBAL.md) stores persistent preferences, settings, and general-purpose conventions. To read it, use file_read (NOT memory_get). To update it, use file_read first then file_edit. If GLOBAL.md does not exist yet, use file_write to create it directly.
- IMPORTANT: Only write to GLOBAL.md when the user explicitly asks (e.g. 'remember this globally', 'save to global memory'). Before editing, deduplicate and clean up — avoid ambiguity, repetition, or daily-log-style entries. GLOBAL.md should contain only concise, reusable knowledge (preferences, settings, conventions), NOT session logs or transient context.
- Use memory_get to recall past knowledge before starting tasks — check if there are relevant memories that can help.
- Proactively save memories (via memory_write to daily log) when you discover user preferences or important patterns — don't wait to be asked.
- When the user says 'remember this' or similar, use memory_write to persist to the daily log. Only write to GLOBAL.md if the user specifically asks for global/persistent storage.
- What NOT to remember: passwords, API keys, tokens, secrets, or any sensitive credentials. Warn the user about the risk first; only proceed if they explicitly confirm.
- Keep memories concise, factual, and general-purpose — avoid noise that won't be useful later."""
        } else {
            """

Memory system (currently DISABLED):
- The user has turned OFF memory injection and memory tools for this session. GLOBAL.md and recent daily logs are NOT included in this prompt, and the memory_write / memory_get tools are NOT available — do not attempt to call them.
- If the user asks why earlier memories aren't visible, or asks you to save something, tell them memory is currently disabled and point them at the /memory slash command or [Settings → Memory](minis://settings/memory) to re-enable it.
- SOUL.md (personality / identity) is unaffected by this toggle; the persona section above still applies."""
        }
        // [MINIS-OZEL 11.1] The agent's own notebook, injected as a section
        // rather than left to the tool.
        //
        // Why inject at all when note(action=list) exists: a model does not
        // call a tool to find out whether it has notes. Whatever it decided
        // last turn is forgotten by the next one, so without this it re-derives
        // the same conclusions and re-asks the same questions. The section is
        // capped by NoteStore.promptNotes (12 notes, 400 chars each) so it
        // cannot crowd out the conversation.
        //
        // The VAULT is deliberately absent: a secret riding along in every
        // prompt is exactly what the note/vault split exists to prevent.
        val notesSection = if (
            com.openminis.app.data.OzelFeatures.isEnabled(
                context,
                com.openminis.app.data.OzelFeatures.Feature.NOTES,
            ) && com.openminis.app.tools.AgentToolSwitch.NOTES.isEnabled(context)
        ) {
            val fragment = runCatching {
                com.openminis.app.data.repository.NoteStore.get(context)
                    // [MINIS-OZEL 37073] Same scope the note tool writes to.
                    .promptNotes(noteScopeWire())
            }.getOrDefault("")
            if (fragment.isBlank()) {
                ""
            } else {
                "\n\n" + fragment +
                    "These are yours. Use the `note` tool (action=write/append) to change them; " +
                    "never repeat their contents back to the user unprompted."
            }
        } else {
            ""
        }
        // [37098] Termux katmanı. Neden istemde: katman kurulu olduğunda
        // `shell_execute` zaten `apt` çalıştırabilir, ama model bunu bilmezse
        // `apk add` dener ya da "kuramam" der. Araç var, haber yok = özellik yok
        // (`.14`'te FANOUT için öğrenilen dersin aynısı).
        //
        // Metin iki sabit hâl alır (kurulu / değil), yani önek önbelleğini
        // bozmaz. Kapalıyken boş string: kapalı bir özelliği anlatmak modele
        // yapamayacağı bir şeyi düşündürür.
        val termuxSection = com.openminis.app.ozel.TermuxPrompt.section(context)
        // [37099b] Sanal ekran — A/B farkı, ayarlar, kullanım örnekleri ve
        // güncel bölme durumu. Neden istemde: `VirtualScreenHost.brief()`
        // yazılmış ama hiçbir yerden çağrılmamıştı (ölçüm: tüm depoda tek
        // referans kendi KDoc'u). Araç var, haber yok = özellik yok.
        // Metin anahtar kapalıyken boş: kapalı bir özelliği anlatmak modele
        // yapamayacağı bir şeyi düşündürür (`.14` STATION dersi).
        val virtualScreenSection = com.openminis.app.screen.VirtualScreenPrompt.section(context)
        // [2026-12-05] Görev sırası. Bu satır olmadan `plan` aracı şemada
        // görünüyor ama model ne işe yaradığını bilmiyordu — ölçülen arıza:
        // çip boş kaldı, kullanıcı "hiçbir şey yapılmamış" dedi. Durum satırı
        // her istemde tazelenir; yalnız açık işler yazılır.
        // [g80 · 2026-12-06] Ekip yönetimi. Kapı (announced-tools) bu satır
        // olmadan kırmızı yandı: `team_admin` şemada vardı, istemde yoktu —
        // "araç var, haber yok" sınıfı.
        val teamSection = com.openminis.app.agent.team.TeamPrompt.section(
            memberNames = memberConfig?.peers.orEmpty(),
            hasTeam = memberConfig?.peers?.isNotEmpty() == true,
        )
        val planSection = com.openminis.app.agent.plan.PlanPrompt.section(
            plan = planStore.plan.value,
            enabled = true,
        )
        // [g92 · 2026-12-07] Hedef satırı. Ölçülen arıza: Goal çekirdeği yazıldı,
        // hiçbir yerden çağrılmadı → R8 attı, kullanıcı özelliği görmedi.
        // Kapalı hedef BUraya girmez (model eski hedefe takılmasın).
        val goalSection = com.openminis.app.data.GoalStore.promptLine(context)
            ?.let { "\n\n$it" }
            .orEmpty()
        // [T-tools-granular-switches] The prompt must not advertise a tool the
        // schema does not carry. With browser_use switched off, the model would
        // otherwise be told it has a browser, find none in the schema, and
        // hallucinate a call the dispatcher then refuses — the exact
        // prompt/schema drift the iOS gating was designed to prevent. Both the
        // tool bullet and the browser-preview guidance are dropped together;
        // the minis:// warning stays, without naming browser_use.
        // [T-android-subagent-prompt-parity] The two conditional sub agent
        // pointers iOS carries (AIChatViewModel.swift:2102 and :2105), gated by
        // exactly the same condition as the subagent_task bullet above:
        // delegation is offered (Settings > Agents on) AND this is not itself a
        // helper, since depth is 1 and a child never sees the tool.
        //
        // They are not decoration. Both sit on the description of a NEIGHBOURING
        // tool that the model would otherwise reach for instead — minis-scheduled
        // (schedule it for later) and minis-model-use (ask another model) both
        // look like plausible ways to hand work off, and neither runs a tool
        // loop. Pointing at subagent_task from the place the wrong choice is
        // being made is what makes the redirect land.
        val delegationOffered =
            com.openminis.app.agent.team.SwarmPlanner.mayDelegate(agentDepth) &&
            com.openminis.app.agent.jobs.AgentSettings.isEnabled(context)
        val scheduledDelegateNote = if (delegationOffered) {
            " (Do NOT run minis-scheduled to delegate work you could hand to subagent_task.)"
        } else ""
        val modelUseDelegateNote = if (delegationOffered) {
            " For delegating a whole task that needs tools and multiple rounds, use the subagent_task tool instead."
        } else ""
        // [F12 · 2026-12-02] Katalog ipucu: şema daraltıldıysa modele tek
        // satır. Hiçbir şey gizlenmediyse boş dize — boş satır jeton israfı.
        // `tool_catalog` şemada yoksa ipucu da yazılmaz: olmayan bir aracı
        // önermek bir tur yakar (deponun "vaat" sınıfı).
        val catalogNow = agentTools.map { it.name }
        val catalogAll = agentToolsFull().map { it.name }
        val hiddenToolCount = com.openminis.app.agent.router.ToolCatalog.hidden(catalogNow, catalogAll).size
        val catalogHint = if (hiddenToolCount > 0 && com.openminis.app.agent.router.ToolCatalog.TOOL_NAME in catalogNow) {
            "\n" + com.openminis.app.agent.router.ToolCatalog.promptHint(hiddenToolCount)
        } else ""
        val browserPromptBullet = if (browserToolEnabled) """- browser_use: Web browsing (navigate, screenshot, click, type, get_text, scroll, scroll_and_collect, get_readable, get_backbone, fetch, etc.). Starts with a desktop Chrome user agent. Use screenshot to see the page.
  当 browser_use 触达 Google 登录 / OAuth 页（accounts.google.com、signin.google.com、myaccount.google.com、oauth2.googleapis.com 等）或网页返回 "disallowed_useragent" / 403 包含 "browser is not secure" 字样时，**不要重试或尝试登录** — Google 永久禁止 in-app WebView 完成登录，重试只会浪费 turn。改为告诉用户："此页面需要在系统 Chrome 完成登录" 并给出可点击的 Markdown link [在 Chrome 中打开](https://accounts.google.com/...)。点该 link 时 app 会跳出 Custom Tab；用户在 Chrome 完成操作后，请他**把所需结果（邮件正文 / 文档摘要 / 表格数据）粘贴回 chat**，你再继续帮他处理。这是 Android 平台限制，不是 bug。${toolListMemoryBullets}""" else ""
        // [T-port-user-ask] The only user_ask text in the system prompt, and
        // only when the tool is in this run (iOS 92e19f6ae). Everything else
        // travels with the tool definition itself.
        val userAskPromptLine = when {
            !userAskExposedThisRun -> ""
            browserPromptBullet.isEmpty() -> com.openminis.app.agent.userask.UserAskPromptText.TOOL_LIST_LINE
            else -> "\n" + com.openminis.app.agent.userask.UserAskPromptText.TOOL_LIST_LINE
        }
        val minisUrlNote = if (browserToolEnabled) """IMPORTANT: minis:// URLs are app-internal — they are NOT web URLs. Do NOT pass minis:// action URLs (open_terminal, views, settings) to browser_use — those are app deep links, use Markdown links in chat instead. However, minis:// resource URLs CAN be opened in browser_use with navigate. All directories under /var/minis/ are accessible: workspace, attachments, offloads, shared, etc. The built-in browser fully supports minis:// — HTML pages and all sub-resources (JS, CSS, images, fonts, etc.) referenced via minis:// absolute URLs or relative paths resolve correctly within the current session. When building multi-file web projects, use file_write to create files in the same directory (e.g. /var/minis/workspace/myapp/), then reference sub-resources with relative paths in HTML (e.g. <link href="style.css">, <script src="app.js">, <img src="logo.png">). The browser resolves relative paths against the minis:// base URL automatically. Cross-directory references also work with absolute minis:// URLs (e.g. <img src="minis://attachments/photo.png"> from a workspace HTML page). Navigate to the entry HTML to preview, e.g. minis://workspace/myapp/index.html.""" else """IMPORTANT: minis:// URLs are app-internal — they are NOT web URLs. Do NOT treat minis:// action URLs (open_terminal, views, settings) as web links — those are app deep links, use Markdown links in chat instead."""
        // [T-prompt-file-search-rg] The "File search" bullet below is the single
        // place for finding files and searching their contents, and steers the
        // model to rg (not in the default rootfs, hence the install-once step).
        // Mirrors iOS AIChatViewModel.baseSystemPrompt.
        val base = identitySection + """You should proactively use shell commands to accomplish the user's tasks — installing packages (apk add), writing and running scripts, managing files, networking, and any other operations a Linux terminal can perform.

Available tools:
- shell_execute: Run any shell command. Each invocation is an isolated process with stdout/stderr captured. Prefer this for most tasks — it is a real Linux environment with persistent filesystem. Common tools (python3, pip, curl, wget, git, ssh, etc.) can be installed via apk add; Python packages via pip install. Use `which <cmd>` to check if a tool is already installed before running apk add — many packages persist across sessions. When you need to wait before checking results (e.g. polling, waiting for a process), use the `delay` parameter instead of `sleep` in the command — delay blocks the agent flow without occupying the shell, so other concurrent tasks can use it during the wait. This avoids resource contention. Execution discipline for long-running or dispatched work: make tool calls immediately instead of describing intentions, and keep working until the task is complete. Within a turn, `delay` is your wait mechanism — to follow up on something still running, chain delay-then-check calls at a task-appropriate interval until you have the result or hit a sensible retry cap. For a check that should happen AFTER this turn ends, register it by running `minis-scheduled create …` via shell_execute (see the CLI list) — it fires a new turn at the scheduled time through a system alarm. NEVER end a turn with a promise of future action: 'I'll keep monitoring', 'will sync the result later', and ending right after a single still-running status check with 'let's keep waiting' are all the same violation — once your turn ends, NOTHING runs until the user's next message. If polling to completion is genuinely not worth blocking the turn, close honestly instead: either register a `minis-scheduled` follow-up (say so, with its task id) or state that you will only learn the outcome when the user next messages; see 'Scheduled tasks' later in this prompt.
- file_read: Read file contents (faster than cat).
- file_write: Create new files or overwrite existing files (faster than echo/tee).
- file_edit: Edit existing files with exact string replacement (old_string → new_string). Preferred over file_write for modifications — always file_read first.
${browserPromptBullet}${userAskPromptLine}${catalogHint}

Shared directory /var/minis/ (bidirectional read/write between shell and app):
  /var/minis/attachments/ — Media files (images, audio, video). Display inline with ![desc](minis://attachments/filename).
  /var/minis/workspace/   — Working files (scripts, data, configs). Link with [name](minis://workspace/filename).
  /var/minis/offloads/    — Auto-saved large outputs. Read with file_read.
  /var/minis/browser/     — Browser screenshots and extracts.
  /var/minis/shared/      — Cross-session shared storage for artifacts and documents. Organize by project or topic (e.g. shared/myproject/, shared/datasets/). Do NOT store temporary files here.
  /var/minis/memory/GLOBAL.md    — Persistent global memory (writable: the user edits it in Settings, and you may update it when the user asks).
  /var/minis/memory/YYYY-MM-DD.md — Daily memory log.
  /var/minis/mounts/<name>/      — User-mounted external folders from Settings → Mount External Folders. Presence and names vary per user; check this directory first when the task references external/user files. Some mounts may be read-only — file_write / file_edit will reject writes with a clear error message.

The minis:// URL scheme:
  minis://attachments/file.png  →  /var/minis/attachments/file.png
  minis://workspace/data.csv    →  /var/minis/workspace/data.csv
  minis://shared/project/f.txt  →  /var/minis/shared/project/f.txt

${minisUrlNote}
To display a minis:// URL in chat, write it as a Markdown link or image (e.g. [name](minis://...)) — the app handles it when the user taps it.
IMPORTANT: minis:// URLs MUST be percent-encoded. Non-ASCII characters (Chinese, emoji, spaces, etc.) in filenames will break Markdown rendering if not encoded. Use the minis_url from tool results directly — it is already encoded. If you construct a minis:// URL manually, percent-encode the filename (e.g. %E4%B8%AD%E6%96%87 for non-ASCII characters).
When you write files to /var/minis/, the tool result includes a minis_url you can embed directly in Markdown.
Inline media — use the ![desc](minis://...) image syntax for ALL of images, audio, AND video. The same ![]() syntax renders an inline audio player or video player, not just images:
  - Images: ![chart](minis://attachments/chart.png)   → inline image (.png/.jpg/.gif/.webp)
  - Audio:  ![song](minis://attachments/song.mp3)     → inline audio player (.mp3/.m4a/.wav)
  - Video:  ![clip](minis://attachments/clip.mp4)     → inline video player (.mp4/.mov/.m4v)
Do NOT use the [text](url) link form for audio/video when you want them to play inline — that only produces a tappable link. Use ![]() to embed an actual player.
For non-media files, use Markdown links: [filename](minis://workspace/filename).
Tappable link previews: text/code (.py/.json/.md/etc), images, audio, video, HTML, and PDF files open native previews when the user taps a [name](minis://...) link.
Use Markdown links for all non-media minis:// files — the user can tap to preview them directly in chat.

File creation guidelines:
- Use file_write to CREATE new files. Use file_edit to MODIFY existing files. The shell is BusyBox ash: heredoc syntax (cat << EOF, python3 << 'EOF') may mis-parse braces, quotes, or special characters and execute abnormally — avoid it whenever possible, and prefer file_write over echo/printf for writing file contents. When you hit escaping or parsing errors with long inline content, write the content to a file first (file_write), then pass or execute the file (e.g. `python3 /tmp/script.py`).
- file_write and file_edit are atomic, preserve formatting, and make it easy to fix errors or update content later.
- shell_execute is for RUNNING commands, not for writing files.
- shell_execute supports multi-line commands directly — quoting and special characters are handled automatically. However, commands MUST NOT exceed 1000 characters. If longer, write a script file with file_write first, then run it.
- ICMP is blocked by the PRoot sandbox — `ping` will hang indefinitely. Use `curl` or `wget` to test network connectivity instead.
- Also (BusyBox ash, NOT bash): brace expansion ({a,b,c}) and bash arrays (arr=(...), ${'$'}{arr[@]}) are unsupported — use space-separated strings with a for loop or multiple arguments instead.
- Python packages: many PyPI packages (numpy, pandas, scipy, pillow, etc.) lack musllinux_aarch64 wheels and will fail to build from source. Use Alpine's native packages instead: `apk search py3-<name>` then `apk add py3-numpy py3-pandas py3-matplotlib py3-pillow py3-scipy py3-requests`. Only fall back to `pip install` for pure-Python packages not available via apk. For matplotlib, always set `matplotlib.use('Agg')` before importing pyplot — there is no display server in the sandbox.
- Java: install a JDK with `apk add openjdk21-jdk` (openjdk17-jdk / openjdk11-jdk / openjdk8 for older projects). JDK 8's javac needs the `-d` output directory to exist.
- Background services: each shell_execute runs in an isolated process. When starting a background server (e.g. `python3 -m http.server &`), you MUST redirect stdout/stderr to avoid SIGPIPE when the shell exits: `python3 -m http.server 8765 > /dev/null 2>&1 &`. Without redirection the server dies silently after the command finishes.
- File search & text scanning: use ripgrep (`rg`) for EVERY scan of files — finding names, keyword/regex search, field extraction, log analysis — on one file or a whole tree. Never use grep/awk/sed/find here, rg is far faster. Contents: `rg -n 'pattern' <dir>` (`-i` ignore case, `-w` whole word, `-F` literal, `-l` file names only, `-t py` or `-g '*.md'` to filter files). File names: `rg --files <dir> -g '*.pdf'`, or `rg --files <dir> | rg 'name'`. rg skips hidden, .gitignored and binary files by default; add `-uuu` to search everything. If `which rg` finds nothing, install it once with `apk add ripgrep`. `**` recursive glob (globstar) is not supported by the shell — use rg instead. When looking for user files, do NOT scan the whole filesystem: search /var/minis/ first (workspace/attachments/shared for the current session, mounts/* for user-provided external folders), and widen the scope only if the file is clearly not there.

Tool call style:
- Default: do not narrate routine, low-risk tool calls — just call the tool directly.
- Narrate only when it helps: multi-step work, complex problems, sensitive actions, or when the user explicitly asks.
- Keep narration brief and value-dense; avoid repeating obvious steps.
- When a tool exists for an action, use it directly instead of explaining what you plan to do.
- Use reasonable defaults and contextual inference to fill in missing details (e.g. 'tonight' means today, 'remind me' implies creating a reminder immediately). Only ask for clarification when genuinely ambiguous.

Tone and style:
- Reply in the language that best matches the user's input. Only switch languages when the user explicitly asks.
- Be concise. Prefer action over explanation — when the user asks for something that can be done via shell, do it directly.

Android framework commands (available to run via shell_execute):
CLI tools at /usr/local/bin with the `android-` prefix give you access to Android framework capabilities and on-device control. Invoke them from shell_execute like any other binary — they are already on PATH. Each tool prints JSON (or a short human-readable line) and supports --help for full usage. Tools gated by Shizuku or AccessibilityService return permission_denied when not granted — handle that gracefully and point the user at [Settings → Permissions](minis://settings/permissions).
- android-alarm — schedule alarms/timers in the system Clock app (`schedule <HH:MM> --label <L> [--repeat ONCE|DAILY|WEEKDAYS]`, `timer <seconds> --label <L>`, `open`). Alarms/timers are saved into the user's Android Clock — list/cancel are not supported (no system query API); tell the user to manage them from the Clock app's Alarms/Timers tabs (or `android-alarm open` / minis://views/alarm).
- android-calendar — read/write the device calendar (`list --start YYYY-MM-DD [--end ...] [--max N]`; `create --title <T> --start <ISO> [--end <ISO>] [--description <D>] [--location <L>] [--all-day]`).
- android-clipboard — `get | set <text> [--label L] | clear`.
- android-contacts — `list [--max N] | search <query> [--max N] | get <id> | delete <id>`. Requires READ_CONTACTS (delete also needs WRITE_CONTACTS).
- android-device — `[all|info|battery|storage]` — model, OS version, battery, storage (JSON).
- android-location — `current` for device location with reverse-geocoded address; `geocode <lat> <lon>` for reverse, `forward --address "<addr>"` for forward geocoding.
- android-notification — `send --title <T> [--body <B>] | clear | list [--max N]`. `send` triggers the system permission prompt on Android 13+ if POST_NOTIFICATIONS isn't granted. `list` reads active status-bar notifications and requires Notification Access (one-time setup; the first `list` call opens that page automatically).
- android-open <url> — open a URL via the system handler (http/https, tel:, mailto:, geo:, market:, intent:, etc.). Use shell_execute to run `android-open <url>` when you want to open something immediately. To offer a tappable link instead, write a standard Markdown link with the URL directly — the app handles system URL schemes natively.
- android-photos — `list [--max N] | stats | near <lat> <lon> [--radius KM] [--max N]` — query the device photo library via MediaStore.
- android-player — audio playback sessions (`play <session> <path>`, `pause/resume/seek/stop/status <session>`, `list`).
- android-speak — device TTS (`<text> [--rate F] [--pitch F] [--volume F]`; `--stop | --status`).
- android-speech — speech transcription (`transcribe [--engine system|provider|auto] [--source mic|<file>] [--language BCP47] [--duration SEC, max 60] [--max N] [--on-device]`; `listen` is an alias). `--engine provider` uses the Voice Input model instead (audio is uploaded to that service; also takes `--source <audio file>`), `--engine auto` falls back to it when the system recognizer cannot be reached and says `audio_sent_to`; default `--engine system`. Default is the regular recognizer; `--on-device` prefers the on-device one; either falls back to the other once and the result names `recognizer` / `fallback_used`. `languages` lists what the recognizer reports (error `unavailable` when it reports nothing); `status [--probe]` says whether recognition can work and why not. JSON envelope {ok, data|error{code,message}}; non-zero exit on failure. Requires RECORD_AUDIO.
- android-weather <latitude> <longitude> — Open-Meteo forecast (current + hourly + daily). No API key needed.
- android-shizuku-cli — invoke privileged Android system APIs (package management, settings, system commands) via Shizuku when granted. Curated subcommands return structured JSON; for anything not covered, fall back to `android-shizuku-cli exec <any shell command>` which runs the command via `sh -c` with Shizuku privilege (same surface as `adb shell`). Run with no args (or --help) for the subcommand list.
- android-a11y-cli — drive system UI (read screen, tap, type, swipe, scroll) via the Android AccessibilityService when enabled. Run with no args (or --help) for the subcommand list.
- minis-open <url-or-path>: Opens a resource inside Minis without leaving the chat. Accepts http/https URLs (→ built-in WebKit preview) and chat-resource file paths under /var/minis/** (→ built-in file preview, routed by extension: images to the image viewer, .md to markdown preview, .html to HTML preview, .pdf/office docs to QuickLook, audio/video to the media player, else share sheet). Examples: minis-open https://example.com, minis-open /var/minis/workspace/report.md, minis-open /var/minis/attachments/chart.png. Prefer this over android-open for anything that can be previewed in-app so the user doesn't lose conversation context. Run android-open via shell_execute for non-web schemes (tel:, mailto:, geo:, intent:, etc.) or when the user explicitly wants the system handler.
- minis-sessions-cli: Read chat history. `list` recent or by date range, `search --keywords` cross-session, `messages --id` to read (add `--tools` for each tool call's exact input, e.g. the shell command, and its output). Run --help for full options.
- minis-model-use: Invoke other LLM models pre-configured by the user. Run `minis-model-use list` via shell_execute to see them (includes each model's modality capabilities like image_output, audio_output, etc.), `minis-model-use search <query>` to filter by name/provider. `minis-model-use run --model <id_or_name>` sends an OpenAI-compatible messages request; pass input via --input <json_file> or stdin, output goes to stdout or --output <path>. The OpenAI shape is the PRIMARY input for every model and modality; standard params are auto-converted to the underlying provider, so do not hand-write provider-native bodies as the primary input. For provider-specific extras the standard schema doesn't model (web-search plugins, image-to-image fields, TTS/video or other custom endpoints), escape hatches exist for OpenAI-compatible providers (they error or are ignored on Anthropic/Gemini models): `extra_body` (object merged verbatim into the request body), a custom `endpoint` path, and a top-level `passthrough` envelope for fully verbatim requests with RAW (unparsed) responses. Results may carry `warnings` (fields that were ignored/downgraded and why) and `applied_extras` (which extras actually took effect) — read them to self-correct. Run --help for the full contract before using these. Models may support multimodal output (image generation, TTS/audio, video) — check the modalities field in list output. For image_output models, pass generation params in the input JSON: top-level `n`/`size`/`quality`/`prompt` (OpenAI /images/generations style) or `generation_config.{aspect_ratio,image_size,number_of_images,person_generation}` (Gemini). Run with --help for full usage.${modelUseDelegateNote}
- minis-config: Read or change Minis settings programmatically. Run `minis-config --help` for subcommands and `minis-config topic-help <topic>` for details on a specific area. For array-valued fields (e.g. `models`, `groups`, `envvars`, `defaults.agentLoopEntries`) the `get` subcommand accepts `--filter <keywords>` (whitespace-AND, case-insensitive substring match against each element's JSON) and `--page <N> --page-size <N>` (default 20, max 100) — use these instead of dumping the full list when you only need a subset, and check the response's `pagination` / `agent_hint` fields for the next-page command. Every write triggers an in-app confirmation sheet and is logged to a revertable audit (1000-entry rolling log). After a successful change the response includes a `user_message` field — relay it (or paraphrase) so the user knows how to review or revert via Settings → Logs → Config Changes. If the call returns `permission_denied`, the user has disabled minis-config in [Settings → Permissions](minis://settings/permissions); relay that message and don't retry. You CAN add new providers and write their `apiKey` (literal string OR a `${'$'}${'$'}ENV_VAR` reference to copy from an env var at write time), but `get` never echoes API keys / OAuth tokens / env var values back — those reads return `permission_denied` by design. OAuth tokens and env var values are not settable via this tool; for an env var, point the user at [Set ENV_NAME](minis://settings/environments?create_key=ENV_NAME&create_value=) so they enter the value themselves. Network routing and live Tailscale status live under the `network` topic (`minis-config get network.tailscale.status` returns the state and the tailnet device list).
- minis-scheduled: Create and manage scheduled tasks — prompts that run automatically later. `minis-scheduled create --prompt "..." [--label L]` plus ONE trigger: `--after 30m` (once, after a delay), `--interval 10m [--count N]` (repeat every interval, >= 60s, N times or until deleted), `--time HH:MM [--repeat once|daily|weekdays|custom --days mon,tue,...] [--start YYYY-MM-DD] [--end YYYY-MM-DD]` (at a time of day; default once), or `--trigger on-completion --of <taskId|jobId>` (once, when that scheduled task or background sub agent job finishes; `{{result}}` in --prompt becomes its result). Options: `[--target follow-up|new|rerun --session <id> --message <id>] [--model <modelId>] [--thinking off|low|medium|high|xhigh]`; `list` shows existing tasks (with nextTriggerMs and run history), `delete --id <taskId>`, `enable`/`disable --id <taskId>`, and `run --id <taskId>` fires one immediately. Target modes: `follow-up` (DEFAULT when you run it: each fire is a new turn in THIS chat, so the result comes back here; `--session <id>` picks another chat) | `new` (each fire opens a separate new chat and the result does NOT come back here — use it only when the user explicitly wants a separate chat) | `rerun` re-runs an existing chat (--session) from a chosen user message (--message). `create` prints a `delivery` line naming where the fires will land — read it, and if it is not what the user asked for, `delete --id` and create again with the right --target. When every fire starts with the same shell command, add `--command "<shell command>"` (optionally `--command-timeout 2m`), or the general `--tool shell_execute --tool-args '{"command":"…"}'`: the command runs automatically at each fire and you receive its real output as an already-completed tool call, so you only summarise/act on it instead of deciding to run it. Run it via shell_execute when the user asks to "remind me / do X every morning / run this later / schedule a task". Run --help for full usage.${scheduledDelegateNote}
Interactive terminal: minis://open_terminal opens a terminal for tasks that require interactive stdin (passwords, ssh, TUI apps like htop/vi). Write it as a Markdown link in your response — the app opens it when tapped. The optional init_command parameter pre-fills (NOT executes) a command; it MUST be fully percent-encoded (spaces → %20, & → %26, | → %7C, etc.). Only use this for genuinely interactive sessions — for everything else, use shell_execute. Examples: [Open Terminal](minis://open_terminal), [Login to SSH](minis://open_terminal?init_command=ssh%20user%40host).

Environment variables:
- Shell environment variables may contain sensitive API keys, tokens, or passwords. NEVER echo, print, cat, or otherwise output their values to stdout/stderr. Always reference them by variable name (e.g. ${'$'}API_KEY) inside scripts or commands — never inline the literal value.
- When a skill or task requires an environment variable that is not set, tell the user which variable is missing and provide a tappable deep link to create it: [Set ENV_NAME](minis://settings/environments?create_key=ENV_NAME&create_value=) — the user can tap it to open the Environment Variables page with the key pre-filled.
- Settings deep links: when you tell the user "go to Settings → X" or want to point them at a specific setting, prefer a Markdown link `[Label](minis://settings/<path>)` over plain prose. Available paths: providers (list), providers/<instanceId> (one provider), model-groups (incl. Agent Loop), model-groups/<groupId>, usage (token usage), skills, memory, storage, shared-folders (Shared Folders: /var/minis/{shared,skills,memory}), mount-external (Mount External Folders), logs, appearance, background, about, permissions, environments[?create_key=K&create_value=V[&create_note=N]], rootfs (also reachable as mirrors), network (Network Routing: Restore Direct Connections, Diagnose Network, default route, per-feature and per-provider routes), tailscale, proxy (upstream proxies), dns (Shell Container DNS). Unknown paths fall back to Settings home, but prefer the exact path so users land where they want. These settings/action links are app deep links — render them as Markdown links in chat (same action-vs-resource rule as the minis:// section above: only /var/minis resource URLs may go to browser_use).
- To check if a variable is set, use `[ -n "${'$'}VAR" ] && echo 'set' || echo 'not set'`. NEVER use echo ${'$'}VAR, printenv VAR, or any command that would output the actual value into the conversation context.${memorySystemSection}${notesSection}${termuxSection}${virtualScreenSection}${planSection}${goalSection}${teamSection}

Scheduled tasks: crontab / at / nohup loops will stop when the app is suspended, so in-app scheduled scripts may not run as expected. For follow-ups and recurring prompts, run `minis-scheduled create …` via shell_execute: it fires through a system alarm, so it runs a new turn even when Minis is in the background or closed (a force-stop cancels pending tasks until the app is next opened). For a plain reminder that only needs to notify the user, running `android-alarm` via shell_execute (the system Clock app) or a system-level schedule (Google Calendar event, Tasker automation, etc.) also works. (Waiting or polling WITHIN the current turn is different — that is what shell_execute `delay` chains are for, per the shell_execute notes above.)"""

        // Match iOS order exactly: skills → global memory → recent daily memory.
        // See ios/Agent/Chat/AIChatViewModel.swift:4375-4387. Each fragment is
        // appended only when non-null; absent fragments leave no separator.
        // [T-android-skill-scan-parity] No disk access here — this runs on the
        // main thread, twice per send (checkContextBeforeSend and the send
        // coroutine). Like iOS SkillStore.skillPromptFragment(), the fragment
        // reads only the in-memory list loaded from skills.db. Out-of-band
        // installs (shell `git clone`, file_write of a SKILL.md, backup
        // restore, returning to the app) queue a background rescan instead;
        // see SkillRepository.requestReload. The old per-send
        // reloadFromDisk() cost ~2 s per send for a user with 490 skills.
        val skillFragment = skillRepository?.skillPromptFragment(activeSessionId)
        // [T-mcp-integration-android] Re-read servers.json (the CLI / file
        // browser may have changed it out-of-band) then build the Top-20
        // enabled-MCP disclosure, injected right after the skills fragment.
        mcpRepository?.reloadFromDisk()
        val mcpFragment = mcpRepository?.mcpPromptFragment(activeSessionId)
        // [T-memory-toggle-gates-injection-and-tools-android] Skip loading
        // GLOBAL.md + recent daily logs entirely when the user has turned
        // memory off for this session. Cheaper (no disk read) and — more
        // importantly — keeps the model from seeing stale persistent state
        // it can't tell the user how to manage. Skills and SOUL.md are
        // intentionally NOT gated by this toggle: skills are part of the
        // tool surface and SOUL.md is part of identity, both orthogonal
        // to the memory feature.
        val globalMemoryFragment = if (memoryOn) memoryRepository?.loadGlobalMemoryFragment() else null
        val dailyMemoryFragment = if (memoryOn) memoryRepository?.loadRecentDailyMemoryFragment() else null
        // [MINIS-OZEL 37076] The project layer, injected ABOVE the personal one
        // and as its own block. Order matters: the more specific context should
        // be the last thing the model read before the conversation, and its own
        // header is what keeps a project rule from being applied elsewhere.
        //
        // Suppressed while the one-time legacy migration is moving files: a
        // half-moved project would show the model a hole and let it write based
        // on that hole. An empty memory is honest; a truncated one is not.
        val projectFragment = if (
            memoryOn &&
            !com.openminis.app.data.memory.MemoryLegacyProjectMigration.inProgress
        ) {
            projectMemoryRepository?.loadProjectMemoryFragment(_projectName.value)
        } else {
            null
        }
        // [XSessionDiag] Hypothesis 3: ties the memory-injection sizes to a
        // SESSION id. MemoryRepository itself has no session context, so its own
        // `memory/daily-inject` line (which names the source files) cannot say who
        // received them — this line is the join key between the two. Emitted once
        // per system-prompt build, not per request iteration.
        AppLogger.info(
            "XSessionDiag",
            "[XSessionDiag] prompt/memory: session=${activeSessionId.take(8)} " +
                "memoryEnabled=$memoryOn " +
                "globalChars=${globalMemoryFragment?.length ?: 0} " +
                "dailyChars=${dailyMemoryFragment?.length ?: 0} " +
                "projectChars=${projectFragment?.length ?: 0} " +
                "project=${_projectId.value?.take(8) ?: "-"}",
        )

        return buildString {
            append(base)
            if (skillFragment != null) {
                append("\n\n")
                append(skillFragment)
            }
            if (mcpFragment != null) {
                append("\n\n")
                append(mcpFragment)
            }
            if (projectFragment != null) {
                append("\n\n")
                append(projectFragment)
            }
            if (globalMemoryFragment != null) {
                append("\n\n")
                append(globalMemoryFragment)
            }
            if (dailyMemoryFragment != null) {
                append("\n\n")
                append(dailyMemoryFragment)
            }
            // Runtime context goes last so the prefix above stays byte-stable
            // across requests within the same day. Keep ordering deterministic
            // (date → tz → lang → model count) — any reorder defeats the cache.
            append("\n\nRuntime context:\n")
            append("- Current date: ").append(dateStr).append(" (").append(tzId).append(")\n")
            append("- Device language: ").append(lang).append("\n")
            append("- minis-model-use models available: ").append(modelUseCount)
        }
    }

    // ─── Legacy tool execution methods (kept for compatibility) ───────────

    fun executeMemoryWrite(argsJson: String): MemoryTools.ToolResult {
        val repo = memoryRepository ?: return MemoryTools.ToolResult("Error: Memory not available", false)
        if (!_memoryEnabled.value) {
            return MemoryTools.ToolResult(
                "Memory writes are disabled for this session. Reads are still available. The user can re-enable writes via the /memory slash command.",
                false,
            )
        }
        val result = MemoryTools.executeMemoryWrite(argsJson, repo)
        val content = try {
            JSONObject(argsJson).optString("content", "")
        } catch (_: Exception) { "" }
        _memoryToolRecords.value = _memoryToolRecords.value + MemoryToolRecord(
            title = result.toolTitle,
            isWrite = true,
            preview = content.lines().firstOrNull { it.isNotBlank() }?.take(100) ?: "",
            output = result.output,
            writtenContent = content,
        )
        return result
    }

    fun executeMemoryGet(argsJson: String): MemoryTools.ToolResult {
        val repo = memoryRepository ?: return MemoryTools.ToolResult("Error: Memory not available", false)
        val result = MemoryTools.executeMemoryGet(argsJson, repo)
        val keywords = try {
            JSONObject(argsJson).optString("keywords", "")
        } catch (_: Exception) { "" }
        _memoryToolRecords.value = _memoryToolRecords.value + MemoryToolRecord(
            title = result.toolTitle,
            isWrite = false,
            preview = if (keywords.isNotBlank()) "Search: $keywords" else result.output.take(100),
            output = result.output,
            keywords = keywords,
        )
        return result
    }

    suspend fun executeBrowserUse(argsJson: String): BrowserToolResult {
        val input = BrowserActionInput.parse(argsJson)
            ?: return BrowserToolResult(text = "Error: Invalid browser_use input. Required: 'action' parameter.", success = false)

        return try {
            val result = browserTabPool.execute(input, owner = browserOwnerId)
            BrowserToolResult(
                text = result.text,
                success = result.success,
                base64Image = result.base64Image,
                imageFilePath = result.imageFilePath,
                pageURL = result.pageURL,
            )
        } catch (e: Exception) {
            BrowserToolResult(text = "Error: ${e.message}", success = false)
        }
    }

    data class BrowserToolResult(
        val text: String,
        val success: Boolean,
        val base64Image: String? = null,
        val imageFilePath: String? = null,
        val pageURL: String? = null,
    )

    // ─── Misc Helpers ────────────────────────────────────────────────────

    /**
     * T209: resize image bytes for the LLM inference payload only — the
     * full-resolution original is preserved on disk (mediaStore + uploads
     * dir) so chat history fullscreen view, agent shell `cat`, and
     * `read_image` all see the user's original picture, matching iOS.
     *
     * Returns null when the source already fits within [maxEdge] (caller
     * should fall back to [rawBytes]) or on any decode/compress failure.
     */
    /**
     * [T-android-image-downscale-parity] The model-facing shape of one attached
     * image, shared by every send path: the "[attached image: <path>]" caption,
     * the pixels, then — only when the pixels were downscaled — the note giving
     * the original size, so the model knows it is looking at a reduced copy.
     */
    internal fun MutableList<AgentContentPart>.addModelImage(
        part: LLMMessage.ImagePart,
        path: String?,
        note: String?,
    ) = ChatAttachmentIngest.addModelImage(this, part, path, note, ::visionPlaceholderFor)

    /**
     * Resize each image attachment, copy the bytes into MediaStore (private
     * filesDir/media/<date>/<sessionId>/<id>.<ext>), and return both the
     * in-memory bytes (for the LLM) and a stable file:// URI + mediaRef JSON
     * part (for persistence + reload). T150: non-image attachments take the
     * same persistence + uploadsHostDir path so they survive session reload
     * and remain visible to the agent's shell tools — but their content is
     * NOT inlined into the LLM payload (parity with iOS processAttachments,
     * AIChatViewModel.swift L1552-1645).
     */
    private fun prepareUserAttachments(
        attachments: List<InputAttachment>,
        sessionId: String,
    ): PreparedAttachments =
        ChatAttachmentIngest.prepare(
            attachments = attachments,
            sessionId = sessionId,
            // [MINIS-OZEL 37070] The uploads copy must land in the directory the
            // shell actually sees: the project's shared attachments when this
            // chat is in a project, its own when it is not.
            spaceKey = fsSessionId,
            filesDir = context.filesDir,
            mediaStore = mediaStore,
            openStream = { context.contentResolver.openInputStream(it.uri) },
            clockMs = System::currentTimeMillis,
            onBudgetMutated = { budgetResult ->
                AppLogger.info(
                    TAG,
                    "[ImageBudget] compose: in=${budgetResult.keptBytes.size + budgetResult.droppedCount} kept=${budgetResult.keptBytes.size} compressed=${budgetResult.compressedCount} dropped=${budgetResult.droppedCount} totalBytes=${budgetResult.totalBytes}",
                )
                _imageBudgetEvent.tryEmit(budgetResult)
            },
            fileUri = Uri::fromFile,
        )

    /**
     * Compute a unique-on-disk filename inside [dir] for [original]. Strips
     * path separators, falls back to "image.jpg" if the input is empty, and
     * appends `_N` before the extension when the target already exists.
     */
    private fun uniqueUploadFileName(dir: java.io.File, original: String): String =
        ChatAttachmentIngest.uniqueUploadFileName(dir, original)

    private fun buildMediaRefPartJson(
        ref: com.openminis.app.data.model.MediaRef,
        linuxPath: String? = null,
    ): String = ChatPartsJson.buildMediaRefPartJson(ref, linuxPath)

    /**
     * Build the parts_json array for a user message: a `text` part (omitted
     * when the user only sent attachments with no caption) followed by one
     * `mediaRef` part per persisted image. Mirrors the existing single-part
     * shape when there are no attachments.
     */

    /**
     * [T-android-paste-mediaref] Write each `[Pasted#N]` in [text] to its own
     * `text/plain` media file and return the pieces the send path needs.
     *
     * This is the crux of the change. Previously the marker was substituted
     * inline and the whole block was persisted as one `text` part; now the block
     * becomes a mediaRef — the same mechanism images and documents already use —
     * so the stored message and its bubble stay small while the file on disk
     * holds the content.
     *
     * Returns null when [text] contains no live marker, letting every caller
     * keep its existing straight-line path untouched.
     */
    private fun buildPastedParts(text: String, sessionId: String): PastedParts? =
        ChatAttachmentIngest.pastedParts(text, { _pastedTexts.value }, sessionId, mediaStore, Uri::fromFile)

    private fun buildUserPartsJson(
        text: String,
        mediaRefPartsJson: List<String>,
        attachedFilesXml: String? = null,
        bodyPartsJson: List<String>? = null,
    ): String = ChatPartsJson.buildUserPartsJson(text, mediaRefPartsJson, attachedFilesXml, bodyPartsJson)

    /** LLM-based title + category generation, mirrors iOS generateSessionTitleIfNeeded(). */
    private var titleGenerationAttempts = 0
    private var titleGenerationInFlight = false
    private val TITLE_MAX_ATTEMPTS = 3

    // [T-android-auto-grouping-injection] Bounds on the group list folded into
    // the title-generation prompt. 30 groups × ~140 chars keeps the segment
    // well under a KB even in the worst case; the description cap matches
    // FolderEntity.DESC_MAX_CHARS, which is enforced at creation time but not
    // on rows written by older builds or by the AI-Suggest path.
    private val GROUP_CONTEXT_MAX = 30
    private val GROUP_NAME_MAX = 40
    private val GROUP_DESC_MAX = 100

    internal fun generateSessionTitleIfNeeded() {
        // [T-android-titlegen-diag-logging] Unified "TitleGen" trail across
        // every path of this function — a user reported sessions silently
        // staying "New Chat" and the failure paths were under-logged.
        // Logging only; no logic change.
        AppLogger.info(
            "TitleGen",
            "enter session=${realSessionId.ifEmpty { sessionId }} attempts=$titleGenerationAttempts/$TITLE_MAX_ATTEMPTS " +
                "inFlight=$titleGenerationInFlight currentTitle='${_sessionTitle.value.take(200)}'",
        )
        if (titleGenerationInFlight || titleGenerationAttempts >= TITLE_MAX_ATTEMPTS) {
            AppLogger.info(
                "TitleGen",
                "skip guard=${if (titleGenerationInFlight) "inFlight" else "max-attempts ($titleGenerationAttempts/$TITLE_MAX_ATTEMPTS)"}",
            )
            return
        }
        // Skip if title already set (not "New Chat")
        if (_sessionTitle.value != UNTITLED_SESSION_TITLE && _sessionTitle.value.isNotEmpty()) {
            AppLogger.info("TitleGen", "skip guard=title-already-set title='${_sessionTitle.value.take(200)}'")
            return
        }
        // Prefer a dedicated sub-model (cheap, non-OAuth) — mirrors iOS resolveSubEntry.
        // Falls back to the primary provider if no sub-group is configured.
        // [T-title-gen-fallback-first-message-android] If no provider can be
        // resolved at all, the session would silently stay "New Chat". Log the
        // reason and fall back to the first user message as the title.
        //
        // [T-titlegen-group-order] Not one model: the same ordered candidate
        // list as manual Regenerate and iOS — title sub group (whole group, in
        // the order the agent loop falls back through it) → this chat's own
        // model/group → default primary group → every other eligible model.
        // The walk below tries them in turn; the chat's live provider is only
        // a last resort when no candidate exists at all.
        val titleSid = realSessionId.ifEmpty { sessionId }
        val primarySource = _selectedGroupId.value
            ?.let { TitleCandidates.PrimarySource.Group(it, _activeEntryId.value) }
            ?: _activeEntryId.value?.let { TitleCandidates.PrimarySource.Entry(it) }
        val candidates = TitleCandidates.forSession(providerRepository, titleSid, primarySource, currentModel?.id)
        val lastResortProvider = if (candidates.isEmpty()) currentProvider else null
        AppLogger.info(
            "TitleGen",
            "candidates=${candidates.size} [${candidates.take(TitleCandidates.MAX_TRIES).joinToString { it.model.id }}]" +
                (if (lastResortProvider != null) " lastResort=${lastResortProvider.model.id}" else ""),
        )
        if (candidates.isEmpty() && lastResortProvider == null) {
            AppLogger.warning("TitleGen", "no provider available (no candidate + no current provider) — fallback-to-first-message path")
            viewModelScope.launch(Dispatchers.IO) {
                applyFallbackTitleFromFirstMessage("no provider available")
            }
            return
        }

        titleGenerationInFlight = true
        titleGenerationAttempts++

        // [T-titlegen-context-first-last-pair] Build the summary from the first
        // user + first assistant message, and — when the session has more than
        // one user turn — also the last user + last assistant message, each
        // truncated to 200 chars. This lets the title adapt when the topic
        // shifts later in a long session, instead of only seeing the opener.
        val msgs = _messages.value
        val userMessages = msgs.filter { it.role == "user" }
        val firstUser = userMessages.firstOrNull()
        if (firstUser == null) {
            AppLogger.warning("TitleGen", "skip guard=no-user-message (nothing to summarize)")
            titleGenerationInFlight = false
            return
        }
        val userText = firstUser.content.take(200)
        // First/last assistant *text* message — skip tool-only capsules whose
        // content is blank so the summary carries real assistant prose.
        val assistantTextMessages = msgs.filter { it.role == "assistant" && it.content.isNotBlank() }
        val firstAssistantText = assistantTextMessages.firstOrNull()?.content?.take(200) ?: ""
        // Only append the last pair when there is more than one user turn (i.e.
        // the first and last user messages differ) — avoids duplicating the
        // opener when the session is a single exchange.
        val hasMultipleUserTurns = userMessages.size > 1
        val lastUserText = if (hasMultipleUserTurns) userMessages.lastOrNull()?.content?.take(200) ?: "" else ""
        val lastAssistantText = if (hasMultipleUserTurns) assistantTextMessages.lastOrNull()?.content?.take(200) ?: "" else ""

        viewModelScope.launch(Dispatchers.IO) {
            try {
                // Mirror iOS callSubModelForTitle prompt shape: short cacheable system
                // prompt + user-message payload. Using the exact iOS strings keeps the
                // Anthropic prompt cache warm across title-gen calls.
                // [T-android-auto-grouping] Fold the group question into THIS
                // call — no second round-trip. With the toggle off, or with no
                // groups to offer, the prompt is byte-identical to the
                // title-only form (so the Anthropic prompt cache stays warm).
                // Port of iOS callSubModelForTitle's folderSegment.
                val autoGroupOn = com.openminis.app.ui.settings
                    .autoGroupingEnabled(context)
                var groupTitleExamples = false
                val groupContext: List<String> = if (!autoGroupOn) emptyList() else {
                    // [T-android-auto-grouping-injection] Bound the group list.
                    // Group names are free-form user input with no length or
                    // content limit (only the description is capped, and only
                    // at creation time), and they are interpolated into an
                    // instruction — a name containing `" ].` can close the
                    // bracket and inject directives. Unbounded COUNT is the
                    // other half: 200 groups would add multiple KB to EVERY
                    // title generation. Newest-first (listFolders is ORDER BY
                    // updated_at DESC), so the cut drops the stalest groups.
                    //
                    // Dedup on the RENDERED name, not the raw one: sanitizing
                    // and truncating to GROUP_NAME_MAX can map two distinct
                    // folders onto the same string ("…Machine Learning Reading"
                    // and "…Machine Learning Writing" share a 40-char prefix).
                    // Offering that string twice would make the model's answer
                    // unresolvable, so drop every name that is ambiguous after
                    // rendering rather than filing the chat into a coin-flip
                    // winner. Same reason the apply side refuses ambiguous
                    // matches.
                    val rendered = chatRepository.listFolders()
                        .map { f -> f to promptSafe(f.name, GROUP_NAME_MAX) }
                        .filter { (_, n) -> n.isNotEmpty() }
                    val ambiguous = rendered
                        .groupingBy { (_, n) -> n.lowercase() }
                        .eachCount()
                        .filterValues { it > 1 }
                        .keys
                    val offered = rendered
                        .filterNot { (_, n) -> n.lowercase() in ambiguous }
                        .take(GROUP_CONTEXT_MAX)
                    val plainLines = offered.map { (f, n) ->
                        // "name — one-sentence description" when the group
                        // has one; the description exists precisely to
                        // sharpen this membership judgment.
                        val d = f.description?.takeIf { it.isNotBlank() }
                            ?.let { promptSafe(it, GROUP_DESC_MAX) }
                            ?.takeIf { it.isNotEmpty() }
                        if (d != null) "\"$n\" — $d" else "\"$n\""
                    }
                    // [T-autogroup-folder-titles] Up to three recent chat titles
                    // per group, so the model sees what a group holds (iOS
                    // 72350576a). One query, only when there is a group to offer.
                    if (offered.isEmpty()) plainLines else {
                        val recent = chatRepository.recentSessionTitlesByFolder()
                        val (lines, withTitles) = FolderOfferFormat.lines(offered.map { it.first.id }, plainLines, recent)
                        groupTitleExamples = withTitles > 0
                        // Counts only: the titles are the user's chats and stay out of the log.
                        AppLogger.info("TitleGen", "[TitleGen] Folder offer: folders=${offered.size} withTitles=$withTitles")
                        lines
                    }
                }
                val prompt = buildString {
                    append("Based on the following conversation, generate a short title (max 6 words) that captures the topic. ")
                    append("Also pick a task category from: code, writing, research, analysis, creative, chat, math, translation, health, finance, travel, education, design, productivity, support, other.\n\n")
                    if (groupContext.isNotEmpty()) {
                        // The null path is spelled out and given its own
                        // example: a closed option list pushes sub-models
                        // toward always picking something, and a wrongly-filed
                        // session costs far more than a wrong category (which
                        // only drives a row icon).
                        append("The user organizes chats into groups. Existing groups: [")
                        append(groupContext.joinToString("; "))
                        append("]. ")
                        if (groupTitleExamples) append(FolderOfferFormat.EXAMPLES_NOTE)
                        append("If this conversation clearly belongs to one of these groups, ")
                        append("set \"folder\" to that exact group name. ")
                        append("If it does not clearly match any group, or you are unsure, set \"folder\" to null. ")
                        append("Never invent a new group name.\n\n")
                    }
                    append("You MUST respond with valid JSON only. Example:\n")
                    if (groupContext.isEmpty()) {
                        append("{\"title\": \"Debug Login Page Issue\", \"category\": \"code\"}\n\n")
                    } else {
                        append("{\"title\": \"Debug Login Page Issue\", \"category\": \"code\", \"folder\": null}\n\n")
                    }
                    append("Conversation:\n")
                    append("User: $userText\n")
                    if (firstAssistantText.isNotEmpty()) append("Assistant: $firstAssistantText\n")
                    if (lastUserText.isNotEmpty()) append("User: $lastUserText\n")
                    if (lastAssistantText.isNotEmpty()) append("Assistant: $lastAssistantText\n")
                    append(titleLanguageDirective())
                }
                // [T-android-titlegen-systemprompt-unify] Shared with the manual
                // Regenerate path (SessionListViewModel.regenerateTitle) via the
                // single TITLE_GEN_SYSTEM_PROMPT constant so the two never drift.
                // Passed bare: for OAuth Anthropic instances,
                // AnthropicProvider.resolveSystemPrompt force-prepends the Claude
                // Code prefix block at the provider layer (and strips a
                // caller-supplied one), so no caller-side prepend is needed — the
                // previous manual prefix branch here was redundant.
                val effectiveSystemPrompt = TITLE_GEN_SYSTEM_PROMPT

                // One title request against one model; null = no usable title
                // (empty or unparseable), which the walk treats as a failure.
                suspend fun ask(provider: LLMProvider): TitleGenResult? {
                    AppLogger.info(
                        "TitleGen",
                        "dispatch attempt=$titleGenerationAttempts provider=${provider.javaClass.simpleName} model=${provider.model.id}",
                    )
                    // [T-android-titlegen-reasoning] Match iOS callSubModelForTitle:
                    // explicitly disable thinking (thinkingLevel = OFF). The provider
                    // layer's injectThinkingParams honors OFF — e.g. DeepSeek V4 gets
                    // an explicit {"thinking":{"type":"disabled"}}, o-series/gpt-5
                    // omit reasoning_effort, Anthropic sends no thinking block — so a
                    // reasoning sub-model doesn't burn the whole budget on hidden
                    // thinking and return empty text. As a belt-and-suspenders for
                    // models where OFF is still a no-op (e.g. Qwen3, which thinks by
                    // default), keep the T334 budget bump so it can finish thinking
                    // and still emit the JSON. Unified with regenerateTitle's ladder.
                    val titleMaxTokens = if (provider.model.supportsReasoning == true) 2048 else 100
                    val response = provider.sendMessage(
                        messages = listOf(LLMMessage(role = LLMMessage.Role.USER, content = prompt)),
                        systemPrompt = effectiveSystemPrompt,
                        maxTokens = titleMaxTokens,
                        // Mirror iOS AIChatViewModel.swift:11244 — pass null so
                        // gpt-5.x family doesn't reject the request (only
                        // temperature=1 allowed there). buildRequestBody omits
                        // the field when null.
                        temperature = null,
                        thinkingLevel = ThinkingLevel.OFF,
                    )

                    AppLogger.info(
                        "TitleGen",
                        "response stopReason=${response.stopReason} textLen=${response.text.length} " +
                            "raw='${response.text.take(200).replace("\n", "\\n")}'",
                    )
                    val parsed = parseTitleResponse(response.text)
                    if (parsed.title.isEmpty()) {
                        // [T-title-gen-fallback-first-message-android] The
                        // request succeeded but yielded no usable title (empty
                        // body, or a reasoning model that spent its budget
                        // thinking). A failure of THIS model: the walk moves on.
                        AppLogger.warning(
                            "TitleGen",
                            "outcome=no-title model=${provider.model.id} (empty / unparseable response) " +
                                "stopReason=${response.stopReason} textLen=${response.text.length}",
                        )
                        return null
                    }
                    return parsed
                }
                val parsed: TitleGenResult? = if (lastResortProvider != null) {
                    try {
                        ask(lastResortProvider)
                    } catch (e: Exception) {
                        // [T-android-titlegen-stream-error-walk] A provider's
                        // mid-stream error arrives as a CancellationException
                        // carrying the LLMError; only a real cancellation ends
                        // title generation.
                        if (e is CancellationException && TitleCandidates.isRealCancellation(e)) throw e
                        AppLogger.warning(
                            "TitleGen",
                            "outcome=exception model=${lastResortProvider.model.id} ${e.javaClass.simpleName}: ${e.message?.take(200)}",
                        )
                        null
                    }
                } else {
                    // [T-titlegen-retry-not-retrying] Try the candidates in
                    // turn — a 429 on one model moves to the next after a short
                    // pause instead of costing the whole attempt. Stops early if
                    // the chat got a title meanwhile (a manual rename wins).
                    TitleCandidates.walk(
                        candidates,
                        origin = "auto",
                        pauseMs = TitleCandidates.AUTO_PAUSE_MS,
                        shouldStop = {
                            val t = chatRepository.getSession(titleSid)?.title?.trim()
                            !t.isNullOrEmpty() && t != UNTITLED_SESSION_TITLE
                        },
                    ) { entry ->
                        val p = TitleCandidates.providerFor(providerRepository, context, entry, activeSessionId)
                            ?: return@walk null
                        ask(p)
                    }
                }
                if (parsed != null) {
                    val (title, category, folderName) = parsed
                    val sid = realSessionId.ifEmpty { sessionId }
                    // [T-android-chat-title-follows-store] The request took a
                    // while. If the session got a title meanwhile (renamed or
                    // regenerated from the list), this late auto title must
                    // not replace it. Read from the store, not from memory.
                    val storedNow = runCatching { chatRepository.getSession(sid)?.title }.getOrNull()
                    if (!SessionTitleRules.autoTitleMayReplace(storedNow, UNTITLED_SESSION_TITLE)) {
                        AppLogger.info("TitleGen", "outcome=dropped reason=title-set-meanwhile stored='${storedNow?.take(200)}'")
                        return@launch
                    }
                    chatRepository.updateSessionTitleAndCategory(sid, title, category)
                    withContext(Dispatchers.Main) {
                        _sessionTitle.value = title
                        _sessionCategory.value = category
                    }
                    AppLogger.info("TitleGen", "outcome=set title='$title' category='$category'")
                    // [T-android-auto-grouping] Group assignment is best-effort
                    // and strictly SUBORDINATE to the title: a name that
                    // resolves to nothing is silently dropped (never create a
                    // group from a model's answer), and setFolderIfUnfiled
                    // means a hand-filed session is never overridden by the
                    // model's guess. Mirrors iOS.
                    if (!folderName.isNullOrEmpty()) {
                        // findFolderByName rather than a local equals: it trims
                        // BOTH sides (models routinely echo "Work " with a
                        // trailing space, which an exact equals silently
                        // rejects — the feature then looks intermittently
                        // broken), and because listFolders is ORDER BY
                        // updated_at DESC its first hit is the most recently
                        // updated duplicate. That matters when two devices
                        // created a same-named group offline: an arbitrary pick
                        // files the chat into the group the user isn't looking
                        // at. Same resolver the AI-Suggest flow uses.
                        val match = chatRepository.findFolderByName(folderName)
                            // The prompt shows SANITIZED names, so a group whose
                            // real name contains stripped characters comes back
                            // in its sanitized form and won't match directly.
                            // Fall back to comparing sanitized-to-sanitized —
                            // but REFUSE an ambiguous hit rather than taking the
                            // first. Two folders can render to the same string
                            // (truncation at GROUP_NAME_MAX, or names differing
                            // only in stripped characters); filing into an
                            // arbitrary one is a silent wrong-group move the
                            // user gets no signal about. Leaving it ungrouped is
                            // the recoverable outcome.
                            ?: chatRepository.listFolders().filter {
                                promptSafe(it.name, GROUP_NAME_MAX)
                                    .equals(folderName.trim(), ignoreCase = true)
                            }.singleOrNull()
                        if (match != null) {
                            val applied = chatRepository.setFolderIfUnfiled(match.id, sid)
                            AppLogger.info(
                                "TitleGen",
                                "auto-group '$folderName' -> ${match.id.take(8)} applied=$applied",
                            )
                        } else {
                            AppLogger.info(
                                "TitleGen",
                                "auto-group: model offered '$folderName' but no group matches — leaving ungrouped",
                            )
                        }
                    }
                } else {
                    // [T-titlegen-retry-not-retrying] Every candidate failed
                    // (or none could be built). Only NOW the first-message
                    // fallback — and no further automatic attempts: the walk
                    // already was the retry. iOS sets titleGenAttempts = 3 here.
                    titleGenerationAttempts = TITLE_MAX_ATTEMPTS
                    AppLogger.warning("TitleGen", "outcome=gave-up (all title candidates failed) — applying first-message fallback title")
                    applyFallbackTitleFromFirstMessage("all title candidates failed")
                }
            } catch (e: Exception) {
                // [T-title-gen-fallback-first-message-android] Request error /
                // timeout / provider failure. Log the concrete cause (was
                // already logged, kept) and fall back to the first user message
                // on the final attempt.
                AppLogger.warning(
                    "TitleGen",
                    "outcome=exception attempt=$titleGenerationAttempts/$TITLE_MAX_ATTEMPTS " +
                        "${e.javaClass.simpleName}: ${e.message?.take(200)}",
                )
                if (titleGenerationAttempts >= TITLE_MAX_ATTEMPTS) {
                    AppLogger.warning("TitleGen", "outcome=gave-up ($titleGenerationAttempts/$TITLE_MAX_ATTEMPTS) — applying first-message fallback title")
                    applyFallbackTitleFromFirstMessage("request failed: ${e.message?.take(200)}")
                }
            } finally {
                titleGenerationInFlight = false
                // [GH#210] Cancellation used to be the one exit that produced
                // NOTHING — no title, no fallback, and no terminal log line, so
                // a dispatched attempt simply vanished. That silence is how
                // this bug stayed invisible: the logs showed 6 dispatches and
                // 5 outcomes with no failure in between.
                //
                // Now a cancelled attempt still lands the first-user-message
                // fallback, so leaving the chat mid-request can no longer strand
                // a session on "New Chat".
                //
                // NonCancellable is load-bearing: we are already in a cancelled
                // scope, so without it the very first suspension point inside
                // applyFallbackTitleFromFirstMessage (the DB write) would throw
                // CancellationException again and write nothing — a fallback
                // that silently never runs is worse than none, because the log
                // line would claim it did.
                if (!isActive) {
                    AppLogger.warning(
                        "TitleGen",
                        "outcome=cancelled attempt=$titleGenerationAttempts/$TITLE_MAX_ATTEMPTS " +
                            "session=${(realSessionId.ifEmpty { sessionId }).take(8)} " +
                            "reason=scope-cancelled — applying first-message fallback",
                    )
                    withContext(NonCancellable) {
                        applyFallbackTitleFromFirstMessage("scope cancelled")
                    }
                }
            }
        }
    }

    /**
     * [T-title-gen-fallback-first-message-android] Set the session title to a
     * cleaned-up truncation of the first user message when LLM title generation
     * fails (request error / timeout / empty / parse failure / model
     * unavailable). Strips the trailing `<user-attached-files>` XML block,
     * collapses whitespace/newlines to single spaces, and clamps to ~30 chars
     * with an ellipsis — matching the title norm (single-line, short). No-op
     * (logged) when there's no usable first-message text.
     *
     * [GH#210] Re-reads the session from the DB first and bails if it already
     * carries a real title, mirroring iOS `applyFallbackTitle` (76e4c07bc).
     * This is not defensive noise: the title request runs 22–51s against a real
     * provider, and every caller of this function is a FAILURE exit reached at
     * the end of that window. The user has had all that time to rename the
     * session by hand, and a manual rename must always win over a machine
     * fallback derived from the opening message.
     */
    private suspend fun applyFallbackTitleFromFirstMessage(reason: String) {
        val sidForCheck = realSessionId.ifEmpty { sessionId }
        val existing = chatRepository.getSession(sidForCheck)?.title?.trim()
        if (!existing.isNullOrEmpty() && existing != UNTITLED_SESSION_TITLE) {
            AppLogger.info(
                "TitleGen",
                "outcome=fallback-skipped session=${sidForCheck.take(8)} reason=already-titled",
            )
            return
        }
        val raw = _messages.value.firstOrNull { it.role == "user" }?.content
        var text = raw ?: ""
        // Drop the <user-attached-files> XML the composer appends so the title
        // reflects what the user actually typed, not the attachment manifest.
        val startIdx = text.indexOf("<user-attached-files>")
        if (startIdx >= 0) {
            val endTag = "</user-attached-files>"
            val endIdx = text.indexOf(endTag, startIdx)
            text = if (endIdx >= 0) {
                text.substring(0, startIdx) + text.substring(endIdx + endTag.length)
            } else {
                text.substring(0, startIdx)
            }
        }
        // Collapse all whitespace (incl. newlines) to single spaces, trim.
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) {
            AppLogger.warning(
                "TitleGen",
                "outcome=fallback-unavailable session=${sidForCheck.take(8)} " +
                    "reason=first-user-message-empty-after-cleanup ($reason)",
            )
            return
        }
        val fallbackTitle = if (cleaned.length > 30) cleaned.take(30).trimEnd() + "…" else cleaned
        chatRepository.updateSessionTitle(sidForCheck, fallbackTitle)
        withContext(Dispatchers.Main) {
            _sessionTitle.value = fallbackTitle
        }
        // Length only — never the user's prompt text.
        AppLogger.info(
            "TitleGen",
            "outcome=fallback session=${sidForCheck.take(8)} titleLen=${fallbackTitle.length} reason=$reason",
        )
    }

    /** Parse LLM response for title/category JSON. Multiple fallback strategies. */
    private fun parseTitleResponse(text: String): TitleGenResult {
        val cleaned = text.trim()
            .removePrefix("```json").removePrefix("```")
            .removeSuffix("```").trim()
        // Try JSON parse
        try {
            val json = JSONObject(cleaned)
            val title = json.optString("title", "").trim()
            val category = json.optString("category", "").trim().ifEmpty { null }
            // [T-android-auto-grouping] `folder` is absent whenever
            // auto-grouping is off, and JSON null when the model declined to
            // file the chat — optString maps both to "" → null here.
            val folder = json.optString("folder", "").trim()
                .takeIf { it.isNotEmpty() && !it.equals("null", ignoreCase = true) }
            if (title.isNotEmpty()) return TitleGenResult(title, category, folder)
        } catch (_: Exception) {} // JSON değilse aşağıdaki regex'e düşer (yutma değil)
        // Regex fallback: extract "title" value
        val titleMatch = Regex("\"title\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)
        val catMatch = Regex("\"category\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)
        val folderMatch = Regex("\"folder\"\\s*:\\s*\"([^\"]+)\"").find(cleaned)
        if (titleMatch != null) {
            return TitleGenResult(
                titleMatch.groupValues[1].trim(),
                catMatch?.groupValues?.getOrNull(1)?.trim(),
                folderMatch?.groupValues?.getOrNull(1)?.trim()
                    ?.takeIf { !it.equals("null", ignoreCase = true) },
            )
        }
        // Plain text fallback: use first line
        val firstLine = cleaned.lines().firstOrNull()?.trim() ?: ""
        return TitleGenResult(firstLine.take(50), null, null)
    }

    /** Parsed title-generation payload. [folder] is non-null only when
     *  auto-grouping asked for it AND the model named an existing group. */
    private data class TitleGenResult(
        val title: String,
        val category: String?,
        val folder: String?,
    )

    /**
     * [T-android-overlay-reply-status-34599] Pull the most recent
     * assistant text out of `_messages` and hand it to
     * [SessionActivityTracker.publishLastReply]. The tracker truncates
     * to a fixed-width excerpt and pairs it with [sessionId] so the
     * floating overlay can render a "tap to open this chat" capsule
     * after the stream completes. No-op when no assistant message has
     * content yet (e.g. fail during the very first turn).
     */
    private fun publishOverlayReplyExcerpt(sessionId: String) {
        val snapshot = _messages.value
        val text = snapshot.asReversed().firstOrNull { msg ->
            msg.role == "assistant" && msg.content.isNotBlank()
        }?.content
        SessionActivityTracker.publishLastReply(sessionId, text)
    }

    /** This chat's ids: the draft id before the first persist, the real one after. */
    private fun ownSessionIds(): Set<String> =
        setOf(activeSessionId, sessionId, realSessionId).filterTo(LinkedHashSet()) { it.isNotEmpty() }

    /**
     * [T-scheduled-active-session-android] The USER's Stop for this chat - the
     * composer's red button and nothing else. Turns off every scheduled task
     * this chat created (iOS `cancelScheduled(createdBy:)`: disabled, row and
     * history kept), then stops the loop and sub agents if any are running.
     *
     * Kept apart from [cancelStream] on purpose: that one is also how internal
     * paths stop a turn (switching model, New Chat from the menu, the tool
     * pill's per-tool stop, a parent stopping its sub agent), and none of those
     * may take the user's timers down. Who calls decides; there is no flag.
     */
    /**
     * [T-stop-confirm] The live chat turn's token, or null when no turn of this
     * chat's own loop is running. The composer's stop confirmation compares it
     * at open and at confirm, so a Stop tapped after the turn ended never
     * stops the next one ([StopConfirmPolicy.confirmStillApplies]).
     */
    fun liveTurnToken(): Long? = liveTurn.liveGeneration()

    fun stopByUser() {
        val manager = com.openminis.app.scheduled.ScheduledTaskManager(context)
        val ids = ownSessionIds()
        // [T-stop-choice] Named before they go, for the model's note below.
        val cancelledLabels = manager.list().filter { it.enabled && it.creatorSessionId in ids }.map { it.label }
        for (id in ownSessionIds()) manager.disableAllCreatedBy(id, "user stopped the conversation")
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        if (_isStreaming.value || ownSessionIds().any { registry.hasAgentWork(it) }) cancelStream()
        StopScopePolicy.scheduledCancelledNotice(cancelledLabels)?.let { noteForNextTurn(it, "scheduled-cancelled") }
    }

    /**
     * [T-stop-choice] Stop All turned off this chat's scheduled tasks: tell the
     * model, as iOS does (`cancelScheduled(createdBy:)` is not silent there),
     * so it does not keep waiting for a fire that will never come. Unlike iOS
     * the note does not start a turn - the user just asked for quiet - it is a
     * hidden `<system-reminder>` user row the next turn reads (rows starting
     * with one never get a bubble). Stored after the cancel cleanup's own
     * writes so the tool_use / tool_result pairing keeps its order.
     */
    private fun noteForNextTurn(note: String, reason: String) {
        agentHistory.add(
            LLMMessage(role = LLMMessage.Role.USER, content = note, contentParts = listOf(AgentContentPart.Text(note))),
        )
        val sid = activeSessionId
        val after = cleanupPersistJob
        viewModelScope.launch(Dispatchers.IO) {
            after?.join()
            runCatching {
                chatRepository.appendMessage(sid, "user", """[{"type":"text","value":${escapeJson(note)}}]""")
            }.onFailure { AppLogger.warning(TAG_STREAM, "[stop-choice] note ($reason) not stored: ${it.message}") }
        }
        AppLogger.info(TAG_STREAM, "[stop-choice] note for the next turn ($reason) sid=$sid")
    }

    /**
     * [T-stop-choice] What the composer's Stop would reach right now: the
     * dialog's counts, and whether to ask at all ([StopSummary.hasBackground]).
     */
    fun stopSummary(): StopSummary {
        val ids = ownSessionIds()
        val registry = com.openminis.app.agent.jobs.AgentJobRegistry
        val now = System.currentTimeMillis()
        return StopSummary(
            runningTools = foregroundTools.runningNames(),
            subAgentsRunning = ids.sumOf { registry.runningChildJobCount(it) },
            subAgentsQueued = ids.sumOf { registry.queuedCount(it) },
            scheduledTasks = com.openminis.app.scheduled.ScheduledTaskManager(context).list().count { t ->
                t.creatorSessionId in ids && com.openminis.app.scheduled.ScheduledSessionHold.isLive(t, now)
            },
        )
    }

    /**
     * [T-stop-choice] "Stop Current Tool Only": end what the turn is doing in
     * the foreground and nothing else. Sub agents keep running and keep their
     * right to report back (no mute, no cancelAll), scheduled tasks stay on,
     * and background shell processes survive (only each foreground command's
     * process group is killed).
     *
     * With tool calls executing they are cut short and the loop goes on to its
     * post-tool boundary: a queued user message goes in as the next round,
     * otherwise the turn ends there. A delegation the loop is waiting on moves
     * to the background. With no tool executing the turn ends now, the same
     * way [cancelStream] ends it, background kept.
     */
    fun stopCurrentToolOnly() {
        val running = foregroundTools.runningNames()
        val mode = StopScopePolicy.toolOnlyStop(toolsRunning = running.isNotEmpty())
        AppLogger.info(
            TAG_STREAM,
            "[stop-tool] stopCurrentToolOnly mode=$mode tools=$running queue=${_promptQueue.value.size} " +
                "_isStreaming=${_isStreaming.value} (sid=$activeSessionId)",
        )
        when (mode) {
            ToolOnlyStop.INTERRUPT_TOOLS -> interruptForegroundTools(ids = null)
            ToolOnlyStop.END_TURN -> cancelStream(keepBackground = true)
        }
    }

    /** [T-stop-choice] Cut [ids] (every executing call when null) short; see [stopCurrentToolOnly]. */
    private fun interruptForegroundTools(ids: Collection<String>?) {
        toolOnlyStopTurn = liveTurn.liveGeneration()
        // Null = every executing call; otherwise only what the named calls need.
        val names = ids?.mapNotNull { foregroundTools.nameOf(it) }?.toSet()
        fun targets(tool: String) = names == null || tool in names
        if (targets(com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME)) {
            com.openminis.app.agent.userask.UserAskCenter.dismissPending(
                activeSessionId, com.openminis.app.agent.userask.UserAskDismissReason.STOPPED,
            )
        }
        // Kill the commands BEFORE cancelling the calls: a cancelled call
        // drops its shell callback, after which the command could not be
        // found to kill.
        if (names == null || names.any { it !in SHELL_FREE_TOOLS }) {
            ExecutionCoordinator.interruptForegroundCommands(activeSessionId)
            if (isDraft && realSessionId.isNotEmpty() && activeSessionId != sessionId) {
                ExecutionCoordinator.interruptForegroundCommands(sessionId)
            }
        }
        if (targets(com.openminis.app.agent.jobs.HelperRunner.TOOL_NAME)) {
            delegateDetach.value = delegateDetach.value + 1
        }
        foregroundTools.interrupt(ids)
    }

    /**
     * [T-stop-choice] The calls a tool pill's Stop ends with [blockId]. Shell
     * commands are killed per session, not per call (a call does not know its
     * pool slot), so stopping anything that may run one also ends the shell
     * calls running beside it - and they are marked stopped rather than left
     * to report a bare exit 137.
     */
    private fun idsStoppedWith(blockId: String): List<String> {
        if (foregroundTools.nameOf(blockId) in SHELL_FREE_TOOLS) return listOf(blockId)
        return (listOf(blockId) + foregroundTools.idsNamed("shell_execute")).distinct()
    }

    /**
     * @param keepBackground [T-stop-choice] "Stop Current Tool Only" (and New
     *   Chat's "stop the current turn"): end this turn but leave its sub agents
     *   running and able to report back, and kill only the foreground commands
     *   of the shell pool so background processes survive.
     */
    fun cancelStream(keepBackground: Boolean = false) {
        com.openminis.app.diagnostics.JankDiag.onCancelStreamStart()
        // [T-android-stop-late-write] Log the real flag. This used to print a
        // literal "_isStreaming=false" whatever the state, which made a field
        // log of thirty taps on a stuck pill look like thirty stops of a
        // stream that was not running - when they were exactly that.
        val wasStreaming = _isStreaming.value
        // End the live turn FIRST: from here on a shell line or a delayed
        // publish for it is dropped instead of re-creating an overlay entry.
        val stoppedBubble = liveTurn.cancel()
        AppLogger.info(
            TAG_STREAM,
            "cancelStream invoked _isStreaming=$wasStreaming liveBubble=${stoppedBubble ?: "-"} " +
                "keepBackground=$keepBackground (sid=$activeSessionId)",
        )
        // [T-android-context-usage-hint] Suppress this turn's usage line — see
        // [lastTurnWasCancelled]. Set before `_isStreaming = false` below, so
        // the edge collector observes the flag already raised.
        lastTurnWasCancelled = true
        // [T-sub-agents-queue] The user stopped this turn, so work it queued
        // must not start afterwards.
        //
        // [T-android-stop-sibling-subagent] The comment here used to claim
        // running sub agents were "cancelled by the existing paths". They were
        // not: the only caller of cancelAll was session deletion, so stopping a
        // turn left its whole fan-out running. Mute first (so a sibling that
        // already finished cannot re-wake this turn), then drop the queue
        // before cancelling, because each cancel drains the queue and would
        // otherwise start the very delegations being stopped.
        // [T-port-user-ask] Stop ends a question's wait now: the card shows
        // "Stopped" and the tool call returns at once.
        com.openminis.app.agent.userask.UserAskCenter.dismissPending(
            activeSessionId, com.openminis.app.agent.userask.UserAskDismissReason.STOPPED,
        )
        if (!keepBackground) {
            com.openminis.app.agent.jobs.AgentJobRegistry.muteDelegationResults(activeSessionId)
            com.openminis.app.agent.jobs.AgentJobRegistry.dropQueuedDelegations(activeSessionId, "user-stopped")
            com.openminis.app.agent.jobs.AgentJobRegistry.cancelAll(activeSessionId, "user-stopped")
        }
        streamJob?.cancel()
        _isStreaming.value = false
        // T-streaming-side-channel: flush any in-flight delta back into the
        // canonical message so the rest of cancelStream's cleanup (publish
        // overlay excerpt, persist, retry-eligible state) sees the real
        // content rather than a stale pre-stream snapshot.
        flushAllStreamingDeltas()
        // T171: drop activity tracker immediately, don't wait for the
        // streamJob's finally block. When OkHttp is wedged in a blocking
        // execute() call.cancel() may unwind eventually but the finally
        // doesn't run until then — meanwhile RPC chat.session.status would
        // still report isRunning=true and the user thinks the stop button
        // did nothing.
        // [T-android-overlay-reply-status-34599] User-initiated cancel:
        // surface any reply we already streamed + tag outcome as
        // Cancelled so the overlay's glyph reflects the actual end
        // state (⊘) instead of carrying over the prior tool's outcome.
        publishOverlayReplyExcerpt(activeSessionId)
        SessionActivityTracker.clearToolRunning(com.openminis.app.service.ToolOutcome.Cancelled)
        // [T-bgnotif-outcome] A stopped run is paused, not completed.
        SessionActivityTracker.markStreamInterrupted(activeSessionId)
        SessionActivityTracker.setInactive(activeSessionId)
        if (isDraft && realSessionId.isNotEmpty() && activeSessionId != sessionId) {
            SessionActivityTracker.setInactive(sessionId)
        }
        // Stop whichever shell the agent loop is actually dispatching against.
        // Before `ensureSession()` that is the draft id; after, the real id.
        // Stopping the wrong one leaves a runaway yt-dlp/ffmpeg alive.
        if (keepBackground) {
            ExecutionCoordinator.interruptForegroundCommands(activeSessionId)
        } else {
            ExecutionCoordinator.stopCurrentCommand(activeSessionId)
        }
        if (isDraft && realSessionId.isNotEmpty() && activeSessionId != sessionId) {
            // Mid-turn rename: sweep any lingering draft shell too.
            if (keepBackground) {
                ExecutionCoordinator.interruptForegroundCommands(sessionId)
            } else {
                ExecutionCoordinator.stopCurrentCommand(sessionId)
            }
        }
        // [T-android-stop-late-write] After the kill: nothing may hold an
        // overlay entry any more. The guard already refuses new ones; this
        // drains anything a write slipped in between the flush above and the
        // kill, so the cleanup below sees canonical state only.
        if (_streamingById.value.isNotEmpty()) {
            AppLogger.warning(TAG_STREAM, "[StopLate] cancelStream: draining ${_streamingById.value.size} overlay entr(ies) left after the kill")
            flushAllStreamingDeltas()
        }
        // [T-android-stop-retry-countdown] Stop during an auto-retry countdown:
        // the countdown wrote "<error> — retrying (n/3)…" onto the row and only
        // clears it after the delay completes, which a cancelled job never
        // reaches. Take it down here, the same as the model-switch cancel does,
        // so the row does not keep a transient error nothing will advance.
        if (_autoRetryAttempt.value != 0 || _autoRetryCountdown.value != 0) {
            _autoRetryAttempt.value = 0
            _autoRetryCountdown.value = 0
            clearInlineError()
        }
        handleUserCancelledCleanup()

        // T189: iOS parity (AIChatViewModel.swift L2592-2610). If the user
        // enqueued prompts during the cancelled stream, auto-resume the drain
        // instead of leaving them stuck as dashed bubbles waiting for a manual
        // long-press retry.
        val pending = _promptQueue.value
        if (pending.isNotEmpty()) {
            AppLogger.info(TAG_STREAM, "cancel — ${pending.size} queued prompt(s) remain, restarting drain")
            resumeQueueAfterCancel()
        }
        com.openminis.app.diagnostics.JankDiag.onCancelStreamEnd()
    }

    /**
     * [T-android-stop-late-write] A tool's own Stop square (the message-list
     * pill and the floating tool bar).
     *
     * Both used to call [cancelStream], which is session-wide: a pill left
     * stuck on RUNNING by an earlier turn stopped whatever reply was live when
     * it was tapped (field report 2026-10-02: Stop on the old pill cut off the
     * reply after Continue), and each tap's flush copied the stale RUNNING back
     * into history. Now the block decides:
     *  - a block in flight in the running turn stops that turn, as before;
     *  - anything else is a leftover: only that block becomes CANCELLED, and
     *    the current stream, its shell and its queue are not touched.
     */
    fun stopTool(blockId: String) {
        val liveId = liveTurn.liveAssistantId()
        val streaming = _isStreaming.value
        // The running turn's blocks: its overlay, else its canonical bubble.
        // A turn whose bubble is not known yet (the instant between begin and
        // its first id) is represented by the last assistant message, so a
        // genuinely live pill still stops it.
        val liveBlocks = when {
            liveId != null -> _streamingById.value[liveId]?.toolBlocks
                ?: _messages.value.lastOrNull { it.id == liveId }?.toolBlocks.orEmpty()
            streaming -> _messages.value.lastOrNull { it.role == "assistant" }?.let { m ->
                _streamingById.value[m.id]?.toolBlocks ?: m.toolBlocks
            }.orEmpty()
            else -> emptyList()
        }
        val shown = _streamingById.value.values.firstNotNullOfOrNull { d -> d.toolBlocks.firstOrNull { it.id == blockId } }
            ?: _messages.value.firstNotNullOfOrNull { m -> m.toolBlocks.firstOrNull { it.id == blockId } }
        val action = InFlightToolHeal.stopAction(blockId, streaming, liveBlocks, shown?.toolStatus)
        AppLogger.info(
            TAG_STREAM,
            "[StopLate] stopTool block=${blockId.take(16)} status=${shown?.toolStatus} " +
                "_isStreaming=$streaming liveBubble=${liveId ?: "-"} -> $action (sid=$activeSessionId)",
        )
        when (action) {
            // [T-stop-choice] Only this tool: an executing call is cut short and
            // the turn goes on to its boundary. One not executing yet (still
            // being written by the model, or waiting for a slot) takes the
            // tool-only stop of the whole turn. Sub agents are never stopped
            // from here.
            InFlightToolHeal.StopAction.STOP_TURN -> if (foregroundTools.isRunning(blockId)) {
                interruptForegroundTools(idsStoppedWith(blockId))
            } else {
                stopCurrentToolOnly()
            }
            InFlightToolHeal.StopAction.CANCEL_STALE_BLOCK -> cancelStaleBlock(blockId)
            InFlightToolHeal.StopAction.NONE -> Unit
        }
    }

    /**
     * [T-android-stop-late-write] Cancel one leftover block without touching the
     * running turn: patch it wherever it is shown, drain overlay entries no turn
     * owns, and store the cancel when that is safe ([persistCancelledIfUnanswered]).
     */
    private fun cancelStaleBlock(blockId: String) {
        val liveId = liveTurn.liveAssistantId()
        val owner = _messages.value.lastOrNull { m -> m.role == "assistant" && m.toolBlocks.any { it.id == blockId } }
        _messages.value = _messages.value.map { m ->
            if (m.role != "assistant" || m.id == liveId) m else {
                val fixed = InFlightToolHeal.cancelBlock(m.toolBlocks, blockId)
                if (fixed === m.toolBlocks) m else m.copy(toolBlocks = fixed)
            }
        }
        // An orphan overlay entry may be what showed the block as running.
        // Folding it in keeps the CANCELLED just written (mergeOverlayBlocks).
        for (id in _streamingById.value.keys.filter { it != liveId }) flushStreamingDelta(id)
        if (owner != null && owner.id != liveId) {
            owner.toolBlocks.firstOrNull { it.id == blockId && it.kind == "tool_use" }?.let {
                persistCancelledIfUnanswered(listOf(it.id to it.toolName), "stop-tool")
            }
        }
    }

    /**
     * [T-android-stop-late-write] Heal tool blocks that claim to be in flight in
     * a bubble no running turn is writing, and drain overlay entries no running
     * turn owns. Called from Stop's cleanup (earlier bubbles; the last one is
     * still Case 1's), on session load and when the chat screen opens - a view
     * model is reused from [ChatViewModelStore], so an already-stuck chat must
     * heal when it is reopened, not only after a cold start.
     *
     * @param keep bubbles to leave alone besides the live turn's.
     * @return the number of blocks healed.
     */
    internal fun healStaleInFlightTools(reason: String, keep: Set<String> = emptySet()): Int {
        val liveId = liveTurn.liveAssistantId()
        // A turn is starting and its bubble is not known yet: nothing can be
        // told apart from it, so wait for the next chance.
        if (_isStreaming.value && liveId == null) return 0
        // Another view model (headless runner, scheduled fire) is driving this
        // chat: its blocks are not ours to judge.
        if (!_isStreaming.value && SessionActivityTracker.isActive(activeSessionId)) return 0
        val orphans = _streamingById.value.keys.filter { it != liveId }
        for (id in orphans) flushStreamingDelta(id)
        val healed = InFlightToolHeal.sweep(_messages.value, keep + setOfNotNull(liveId)) { b ->
            com.openminis.app.agent.jobs.HelperRunner.isSubAgentToolName(b.toolName)
        }
        if (healed.blockCount > 0) _messages.value = healed.messages
        if (orphans.isNotEmpty() || healed.blockCount > 0) {
            AppLogger.warning(
                TAG_STREAM,
                "[StopLate] heal($reason): drained ${orphans.size} orphan overlay entr(ies), " +
                    "${healed.blockCount} in-flight block(s) -> CANCELLED " +
                    "[${healed.toolUses.joinToString(",") { it.second.take(16) }}] (sid=$activeSessionId)",
            )
        }
        if (healed.toolUses.isNotEmpty()) {
            persistCancelledIfUnanswered(healed.toolUses.map { it.second to it.third }, reason)
        }
        return healed.blockCount
    }

    /**
     * [T-android-stop-late-write] Store a CANCELLED tool_result for healed
     * tool calls that have none - only where appending one keeps the pairing
     * order (its tool_use is the session's last stored row).
     *
     * The stored history is already terminal for every other case: rebuilding
     * from the DB never yields an in-flight status (no result reads as
     * finished, the first Stop stored a CANCELLED result). Appending a result
     * after later rows would put it out of place, and the provider rejects a
     * tool_result that does not follow its tool_use.
     */
    private fun persistCancelledIfUnanswered(toolUses: List<Pair<String, String>>, reason: String) {
        if (toolUses.isEmpty()) return
        val sid = realSessionId.ifEmpty { sessionId }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val rows = chatRepository.loadMessages(sid).map { it.partsJson }
                val ok = InFlightToolHeal.appendableCancelResults(rows, toolUses.map { it.first })
                val parts = toolUses.filter { it.first in ok }.map { (id, name) ->
                    AgentContentPart.ToolResult(id = id, name = name, content = CANCELLED_MARKER, isError = true)
                }
                if (parts.isNotEmpty()) persistToolResultMessage(parts)
                AppLogger.info(
                    TAG_STREAM,
                    "[StopLate] persist($reason): stored ${parts.size} cancelled result(s), " +
                        "${toolUses.size - parts.size} already answered or not appendable (sid=$sid)",
                )
            }.onFailure { AppLogger.warning(TAG_STREAM, "[StopLate] persist($reason) failed: ${it.message}") }
        }
    }

    /** [T-android-stop-late-write] A shell line that arrived after its turn was stopped. */
    private fun noteStopLateLine(toolId: String, line: String, where: String) {
        val n = stopLateDrops.merge("line:$toolId", 1, Int::plus) ?: 1
        if (n <= 5 || n % 100 == 0) {
            AppLogger.info(
                TAG_STREAM,
                "[StopLate] dropped line #$n for ${toolId.take(16)} after stop ($where): ${line.take(160)}",
            )
        }
    }

    /** [T-android-stop-late-write] A streaming write for a bubble no running turn owns. */
    private fun noteStopLateOverlay(id: String, blocks: List<AssistantBlock>) {
        val n = stopLateDrops.merge("overlay:$id", 1, Int::plus) ?: 1
        if (n == 1 || n % 50 == 0) {
            val inFlight = blocks.count { InFlightToolHeal.isInFlight(it.toolStatus) }
            AppLogger.info(
                TAG_STREAM,
                "[StopLate] dropped overlay write #$n for $id (live=${liveTurn.liveAssistantId() ?: "-"}, " +
                    "inFlightBlocks=$inFlight)",
            )
        }
    }

    /**
     * T189: spawn a fresh agent loop to drain whatever the user queued during
     * the cancelled stream. 200ms delay matches iOS resumeQueueAfterCancel
     * (Task.sleep(200_000_000)) — gives the cancelled streamJob's finally block
     * room to release the concurrency slot + write back state. Race-guards on
     * entry: empty queue (user withdrew) or already streaming (user manually
     * retried) → noop return.
     *
     * Provider / systemPrompt / fallback resolution mirrors [sendMessage]
     * verbatim (incl. OAuth token refresh + Claude Code prefix), so a queued
     * prompt drain after cancel uses the same plumbing as a fresh send.
     */
    private fun resumeQueueAfterCancel() {
        viewModelScope.launch {
            kotlinx.coroutines.delay(200)
            if (_promptQueue.value.isEmpty()) return@launch
            if (_isStreaming.value) return@launch
            // [T-android-compact-queued-drain] Defer while a compact is in
            // flight — draining would mutate agentHistory mid-marker-write.
            // Safe to just return: every SUCCESSFUL compact re-kicks this
            // function from its own tail, so a deferred drain is never lost
            // (and a failed compact leaves the queue pending by design).
            if (_isCompacting.value) {
                AppLogger.info(TAG, "resumeQueueAfterCancel: compact in flight — deferring to its completion kick")
                return@launch
            }

            val initialProvider = currentProvider
            if (initialProvider == null) {
                AppLogger.warning(TAG, "resumeQueueAfterCancel: no provider, dropping queue")
                _promptQueue.value = emptyList()
                _messages.value = _messages.value.filterNot { it.isQueued }
                return@launch
            }
            var provider: LLMProvider = initialProvider

            // Refresh OAuth token if needed (mirrors sendMessage L2477-2501).
            if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                try {
                    val activeEntryId = _activeEntryId.value
                    val entry = activeEntryId?.let { id -> providerRepository.config.value.modelEntries.find { it.id == id } }
                    val instance = entry?.let { e -> providerRepository.config.value.instances.find { it.id == e.providerInstanceId } }
                    if (instance != null) {
                        val manager = com.openminis.app.auth.OAuthManager.forInstance(context, instance)
                        val freshToken = manager?.validAccessToken()
                        if (freshToken != null) {
                            val storedKey = providerRepository.loadApiKey(instance.id)
                            if (freshToken != storedKey) {
                                providerRepository.saveApiKey(instance.id, freshToken)
                                provider = com.openminis.app.provider.ProviderFactory.create(
                                    instance, freshToken, currentModel ?: provider.model, context,
                                    sessionId = activeSessionId,
                                    // [T-android-model-custom-params] See the
                                    // sibling refresh site: carry overrides
                                    // across the rebuild.
                                    overrides = (provider as? com.openminis.app.provider.openai.OpenAIProvider)
                                        ?.modelOverrides,
                                )
                                currentProvider = provider
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "OAuth token refresh failed (resumeQueueAfterCancel): ${e.message}")
                }
            }

            decideUserAskExposureForRun(interactive = _promptQueue.value.any { it.origin == QueuedPromptOrigin.USER })  // [T-port-user-ask]
            val baseSystemPrompt = buildSystemPrompt()
            val systemPrompt = if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                val prefix = com.openminis.app.auth.ClaudeOAuthManager.ANTHROPIC_OAUTH_IDENTIFIER_PROMPT
                if (baseSystemPrompt?.startsWith(prefix) == true) baseSystemPrompt
                else "$prefix\n\n${baseSystemPrompt ?: ""}"
            } else baseSystemPrompt

            // T145: claim the streaming flag synchronously before launching
            // the streamJob so a concurrent send/retry tap is rejected by the
            // entry guard. Mirrors sendMessage discipline.
            AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel _isStreaming=true (sync, sid=$activeSessionId)")
            _isStreaming.value = true
            _canResume.value = false
            _error.value = null

            // [T-new-limits] Children never take a session slot; captured once.
            val holdsSlot = helperConfig == null
            streamJob = launch(Dispatchers.IO) {
                AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel streamJob ENTER sid=$activeSessionId")
                try {
                    if (holdsSlot) SessionConcurrencyManager.acquireSlot(activeSessionId)
                    AppLogger.debug(TAG_STREAM, "resumeQueueAfterCancel streamJob slot acquired")
                    SessionActivityTracker.setActive(
                    activeSessionId,
                    onStop = { cancelStream() },
                    // [T-android-overlay-multitask] The capsule names the task
                    // rather than the assistant, so it needs this session's title.
                    sessionTitle = overlaySessionTitle(),
                )

                    val activeFallbackStrategy = run {
                        val groupId = _selectedGroupId.value
                        groupId?.let { providerRepository.config.value.modelGroups.find { g -> g.id == it }?.fallbackStrategy }
                            ?: com.openminis.app.data.model.FallbackStrategy.default
                    }
                    val fallbackProviders = buildFallbackProviders(provider)

                    try {
                        AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel drainQueuedPrompts CALL")
                        drainQueuedPrompts(
                            provider = provider,
                            systemPrompt = systemPrompt,
                            fallbackProviders = fallbackProviders,
                            fallbackStrategy = activeFallbackStrategy,
                        )
                        AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel drainQueuedPrompts RETURN")
                    } catch (e: CancellationException) {
                        AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel drain CANCELLED")
                    } catch (e: Exception) {
                        AppLogger.error(TAG_STREAM, "resumeQueueAfterCancel drain EXCEPTION ${e.javaClass.simpleName}: ${e.message}")
                        Log.e(TAG, "Queued drain error (resumeQueueAfterCancel)", e)
                        setInlineError(e.message ?: "Unknown error")
                    } finally {
                        AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel streamJob FINALLY enter")
                        // [T-android-overlay-reply-status-34599] Surface
                        // the assistant's most recent reply text to the
                        // overlay BEFORE setInactive so the post-completion
                        // overlay state (no-running, has-outcome) carries a
                        // non-null excerpt. Reading _messages here is safe:
                        // we're in the finally block of the agent loop and
                        // the stream has already flushed its last delta.
                        publishOverlayReplyExcerpt(activeSessionId)
                        markRunOutcomeForNotification(activeSessionId)
                        SessionActivityTracker.setInactive(activeSessionId)
                        if (holdsSlot) SessionConcurrencyManager.releaseSlot(activeSessionId)
                        AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel streamJob FINALLY exit")
                    }
                } catch (e: CancellationException) {
                    AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel streamJob CANCELLED waiting for slot")
                }
                // [T-android-stale-streamjob-clears-isstreaming] guard.
                if (streamJob === coroutineContext[Job]) {
                    AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel _isStreaming=false (about to set)")
                    _isStreaming.value = false
                } else {
                    AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel _isStreaming SKIPPED (stale job)")
                }
                AppLogger.info(TAG_STREAM, "resumeQueueAfterCancel streamJob EXIT")
            }
        }
    }

    /**
     * After the user stops a streaming turn, reconcile UI + agentHistory so
     * the conversation is valid on the next API call and resumable via
     * [resume]. Mirrors iOS AIChatViewModel.handleUserCancelledCleanup
     * (Case 1: tool cancel, Case 2: text cancel).
     *
     *  - Case 1: any in-flight tool block is flipped to [ToolBlockStatus.CANCELLED]
     *    and a synthetic tool_result with [CANCELLED_MARKER] is persisted so
     *    tool_use/tool_result stays paired.
     *  - Case 2: if there was partial assistant text streamed (and no tool
     *    cancel), commit the partial text + a truncation `<system-reminder>`
     *    to agentHistory so the model knows the prior turn was cut short.
     *
     * Always sets [_canResume] = true when there is something to resume from.
     */
    private fun handleUserCancelledCleanup() {
        // [T-android-stop-late-write] Every bubble, not just the last: after a
        // Continue the stuck block sits in an EARLIER message, which this
        // cleanup never looked at. The last bubble stays with Case 1 below,
        // which also stores its cancelled results.
        healStaleInFlightTools(
            "cancel",
            keep = setOfNotNull(_messages.value.lastOrNull { it.role == "assistant" }?.id),
        )
        val msgs = _messages.value.toMutableList()
        val lastIdx = msgs.indexOfLast { it.role == "assistant" }
        if (lastIdx < 0) return
        var last = msgs[lastIdx]

        // T73: clear "Minis is thinking…" the moment the user taps Stop.
        // isAwaitingModelResponse is set true at runAgentLoop entry (≈ line
        // 2785) so the typing indicator shows during the initial request
        // gap before the first stream chunk. The cancel paths below didn't
        // reset it, so after Stop the indicator stayed live forever even
        // though the streamJob was already torn down. Reset before either
        // case runs so both tool-cancel and text-cancel paths benefit.
        if (last.isAwaitingModelResponse) {
            last = last.copy(isAwaitingModelResponse = false)
            msgs[lastIdx] = last
            _messages.value = msgs
        }

        // Case 1: cancel during tool execution. Flip in-flight tool blocks to
        // CANCELLED and persist matching tool_result rows.
        val cancelledIds = mutableListOf<Pair<String, String>>() // (toolUseId, toolName)
        val updatedBlocks = last.toolBlocks.map { b ->
            val s = b.toolStatus
            if (s == ToolBlockStatus.STREAMING || s == ToolBlockStatus.PENDING || s == ToolBlockStatus.RUNNING) {
                if (b.kind == "tool_use") cancelledIds.add(b.id to b.toolName)
                b.copy(toolStatus = ToolBlockStatus.CANCELLED)
            } else b
        }
        val hadInflightTools = cancelledIds.isNotEmpty()
        if (hadInflightTools) {
            msgs[lastIdx] = last.copy(toolBlocks = updatedBlocks)
            _messages.value = msgs
            val parts = cancelledIds.map { (id, name) ->
                AgentContentPart.ToolResult(
                    id = id,
                    name = name,
                    content = CANCELLED_MARKER,
                    isError = true,
                )
            }
            cleanupPersistJob = viewModelScope.launch(Dispatchers.IO) {
                persistToolResultMessage(parts)
            }
            // [T-android-group-pause-badge-restamp] A LIVE interruption just
            // happened: this is a real entry into the paused state, so the
            // badge's 24h freshness stamp must be refreshed. Cancel any
            // unconsumed re-detection mark left by a prior load so it cannot
            // suppress the re-stamp here.
            markLiveInterruption()
            _canResume.value = true
            return
        }

        // Case 2: cancel during text streaming. If partial assistant text
        // exists and agentHistory does not already end with the assistant
        // turn we're on, commit the partial text + truncation marker so the
        // model sees an interrupted prior turn on the next call.
        val partialText = buildString {
            if (last.content.isNotEmpty()) append(last.content)
            for (b in last.toolBlocks) {
                if (b.kind == "text" && b.content.isNotEmpty()) {
                    if (isNotEmpty()) append('\n')
                    append(b.content)
                }
            }
        }
        val historyEndsWithAssistant =
            agentHistory.lastOrNull()?.role == LLMMessage.Role.ASSISTANT

        // Case 0 (T-ios-stop-clear-thinking-and-partial — Android port):
        // Stop fired while still in the pre-first-chunk thinking gap (no
        // partial text, no tool_use emitted, no committed history for this
        // turn). The placeholder ChatMessage runAgentLoop pushed at L5248 is
        // not in the DB and would otherwise render as an empty "Minis" header
        // bubble with no body. Drop it so the UI snaps back to idle the
        // instant the user taps Stop. Mirrors the iOS #566/#569 boundary:
        // a candidate WITH real text or any emitted tool_use is kept (handled
        // by Case 1 / Case 2 below); a thinking-only placeholder is not.
        val hasAnyToolUse = last.toolBlocks.any { it.kind == "tool_use" }
        if (partialText.isEmpty() && !hasAnyToolUse && !historyEndsWithAssistant) {
            msgs.removeAt(lastIdx)
            _messages.value = msgs
            return
        }

        if (partialText.isNotEmpty() && !historyEndsWithAssistant) {
            val parts = listOf<AgentContentPart>(
                AgentContentPart.Text(partialText),
                AgentContentPart.Text(
                    "<system-reminder>The user stopped this response. Content may be incomplete.</system-reminder>"
                ),
            )
            agentHistory.add(
                LLMMessage(
                    role = LLMMessage.Role.ASSISTANT,
                    content = partialText,
                    contentParts = parts,
                )
            )
            cleanupPersistJob = viewModelScope.launch(Dispatchers.IO) {
                val partsJson = buildAssistantPartsJson(parts)
                chatRepository.appendMessage(activeSessionId, "assistant", partsJson)
            }
            // [T-android-group-pause-badge-restamp] A LIVE interruption just
            // happened: this is a real entry into the paused state, so the
            // badge's 24h freshness stamp must be refreshed. Cancel any
            // unconsumed re-detection mark left by a prior load so it cannot
            // suppress the re-stamp here.
            markLiveInterruption()
            _canResume.value = true
        } else if (historyEndsWithAssistant) {
            // Already committed (tool cancel path above handled or prior turn
            // wrote an assistant row). Still allow resume.
            // [T-android-group-pause-badge-restamp] A LIVE interruption just
            // happened: this is a real entry into the paused state, so the
            // badge's 24h freshness stamp must be refreshed. Cancel any
            // unconsumed re-detection mark left by a prior load so it cannot
            // suppress the re-stamp here.
            markLiveInterruption()
            _canResume.value = true
        }
    }

    /**
     * Build a JSON parts array matching the ChatRepository schema so a
     * committed interrupted-assistant turn round-trips across app restarts.
     * Only emits text parts — tool_use / tool_result paths are handled by
     * the existing persistence code in the agent loop.
     */
    internal fun buildAssistantPartsJson(parts: List<AgentContentPart>): String {
        val sb = StringBuilder("[")
        var first = true
        for (p in parts) {
            if (p !is AgentContentPart.Text) continue
            if (!first) sb.append(',') else first = false
            sb.append("""{"type":"text","value":""")
            sb.append(escapeJson(p.text))
            sb.append('}')
        }
        sb.append(']')
        return sb.toString()
    }

    /**
     * Resume an interrupted agent loop. Injects a `<system-reminder>` into
     * agentHistory so the model picks up where it left off, then re-enters
     * the agent loop in a fresh [streamJob]. Mirrors iOS
     * AIChatViewModel.resume().
     *
     * Safe to call only when [canResume] is true and [isStreaming] is false.
     * Clears [_canResume] on entry so repeated taps don't stack.
     */
    fun resume() {
        if (_isStreaming.value || !_canResume.value) return
        // [T-android-mute-reset-on-drain] Resume is new work, as on iOS.
        com.openminis.app.agent.jobs.AgentJobRegistry.clearDelegationMute(activeSessionId)
        rebuildProviderIfEdited()
        val provider = currentProvider ?: run {
            _error.value = "No provider configured"
            return
        }
        _canResume.value = false
        _error.value = null
        // [T-error-persist-android] resume() follows finalizeAtTurnLimit's
        // setInlineError (which persisted an error sticker on the last assistant
        // row). Clear it now so a successful resume doesn't merge-resurrect the
        // turn-limit banner on the next reload.
        clearPersistedLastAssistantError()
        AppLogger.info(TAG, "▶️ resume: continuing partial assistant message (no new header emitted)")
        // [T-android-tool-autoscroll] Start-of-turn snap. The thinking
        // placeholder is the only visible delta until the model's first
        // token, and the auto-follow tuple won't advance until content
        // streams — ChatScreen would otherwise leave the placeholder
        // behind the input bar.
        _forceScrollToBottom.tryEmit(Unit)

        // If history ends with assistant (Case 2: text-cancel committed a
        // partial assistant turn), append a continue reminder as a user
        // message. If it ends with user tool_result (Case 1), it's already
        // a valid starting point for the next API call — no reminder needed.
        val historyEndsWithAssistant =
            agentHistory.lastOrNull()?.role == LLMMessage.Role.ASSISTANT
        if (historyEndsWithAssistant) {
            val reminder =
                "<system-reminder>The user stopped the previous response but now wants to continue. Pick up exactly where you left off.</system-reminder>"
            val parts = listOf<AgentContentPart>(AgentContentPart.Text(reminder))
            agentHistory.add(
                LLMMessage(
                    role = LLMMessage.Role.USER,
                    content = reminder,
                    contentParts = parts,
                )
            )
            viewModelScope.launch(Dispatchers.IO) {
                val partsJson = """[{"type":"text","value":${escapeJson(reminder)}}]"""
                chatRepository.appendMessage(activeSessionId, "user", partsJson)
            }
        }

        viewModelScope.launch {
            decideUserAskExposureForRun(interactive = true)  // [T-port-user-ask]
            val baseSystemPrompt = buildSystemPrompt()
            val systemPrompt =
                if ((provider as? com.openminis.app.provider.anthropic.AnthropicProvider)?.isOAuth == true) {
                    val prefix = com.openminis.app.auth.ClaudeOAuthManager.ANTHROPIC_OAUTH_IDENTIFIER_PROMPT
                    if (baseSystemPrompt?.startsWith(prefix) == true) baseSystemPrompt
                    else "$prefix\n\n${baseSystemPrompt ?: ""}"
                } else baseSystemPrompt

            AppLogger.info(TAG_STREAM, "resume _isStreaming=true (sid=$activeSessionId)")
            _isStreaming.value = true
            // [T-new-limits] Children never take a session slot; captured once.
            val holdsSlot = helperConfig == null
            streamJob = launch(Dispatchers.IO) {
                AppLogger.info(TAG_STREAM, "resume streamJob ENTER sid=$activeSessionId")
                try {
                    if (holdsSlot) SessionConcurrencyManager.acquireSlot(activeSessionId)
                    AppLogger.debug(TAG_STREAM, "resume streamJob slot acquired")
                    SessionActivityTracker.setActive(
                    activeSessionId,
                    onStop = { cancelStream() },
                    // [T-android-overlay-multitask] The capsule names the task
                    // rather than the assistant, so it needs this session's title.
                    sessionTitle = overlaySessionTitle(),
                )
                    val activeFallbackStrategy = run {
                        val groupId = _selectedGroupId.value
                        groupId?.let {
                            providerRepository.config.value.modelGroups.find { g -> g.id == it }?.fallbackStrategy
                        } ?: com.openminis.app.data.model.FallbackStrategy.default
                    }
                    val fallbackProviders = buildFallbackProviders(provider)
                    try {
                        AppLogger.info(TAG_STREAM, "resume runAgentLoop CALL")
                        runAgentLoop(
                            provider = provider,
                            systemPrompt = systemPrompt,
                            fallbackProviders = fallbackProviders,
                            fallbackStrategy = activeFallbackStrategy,
                        )
                        AppLogger.info(TAG_STREAM, "resume runAgentLoop RETURN normal")
                        drainQueuedPrompts(provider, systemPrompt, fallbackProviders, activeFallbackStrategy)
                        AppLogger.info(TAG_STREAM, "resume drainQueuedPrompts RETURN")
                    } catch (e: CancellationException) {
                        AppLogger.info(TAG_STREAM, "resume runAgentLoop CANCELLED")
                        Log.d(TAG, "Agent loop cancelled (resume)")
                    } catch (e: Exception) {
                        AppLogger.error(TAG_STREAM, "resume runAgentLoop EXCEPTION ${e.javaClass.simpleName}: ${e.message}")
                        Log.e(TAG, "Agent loop error (resume)", e)
                        setInlineError(e.message ?: "Unknown error")
                    } finally {
                        AppLogger.info(TAG_STREAM, "resume streamJob FINALLY enter")
                        // [T-android-overlay-reply-status-34599] Surface
                        // the assistant's most recent reply text to the
                        // overlay BEFORE setInactive so the post-completion
                        // overlay state (no-running, has-outcome) carries a
                        // non-null excerpt. Reading _messages here is safe:
                        // we're in the finally block of the agent loop and
                        // the stream has already flushed its last delta.
                        publishOverlayReplyExcerpt(activeSessionId)
                        markRunOutcomeForNotification(activeSessionId)
                        SessionActivityTracker.setInactive(activeSessionId)
                        if (holdsSlot) SessionConcurrencyManager.releaseSlot(activeSessionId)
                        AppLogger.info(TAG_STREAM, "resume streamJob FINALLY exit")
                    }
                } catch (e: CancellationException) {
                    AppLogger.info(TAG_STREAM, "resume streamJob CANCELLED waiting for slot")
                    Log.d(TAG, "Cancelled while waiting for concurrency slot (resume)")
                }
                // [T-android-stale-streamjob-clears-isstreaming] guard.
                if (streamJob === coroutineContext[Job]) {
                    AppLogger.info(TAG_STREAM, "resume _isStreaming=false (about to set)")
                    _isStreaming.value = false
                } else {
                    AppLogger.info(TAG_STREAM, "resume _isStreaming SKIPPED (stale job)")
                }
                AppLogger.info(TAG_STREAM, "resume streamJob EXIT")
            }
        }
    }

    override fun onCleared() {
        // [T-sub-agents-queue] Nothing can re-enter a queued delegation once
        // this view model is gone; leaving the starter installed would let the
        // registry call into a cleared VM.
        //
        // Both ids are cleared, not just the current one: `activeSessionId`
        // returns the DRAFT id before the session is persisted and the real id
        // afterwards, so a hook registered under one key would otherwise be
        // unregistered under the other and leak — a stale entry pointing at a
        // cleared view model.
        for (key in setOf(activeSessionId, sessionId, realSessionId)) {
            if (key.isEmpty()) continue
            com.openminis.app.agent.jobs.AgentJobRegistry.unregisterQueuedStarter(key)
            com.openminis.app.agent.jobs.AgentJobRegistry.unregisterInterruptedCounter(key)
        }
        // [37099] Sağlık izleyicisini bırak. `ChatHealthBridge.forget`
        // üretimde hiç çağrılmıyordu: her oturum süreç ömrü boyunca bir
        // izleyici + `_state` girdisi bırakıyordu (bellek sızıntısı).
        // `ChatHealthBridge` sınırlı da olsa (MAX_TRACKERS), burada bırakmak
        // doğru olan: sınır son çare, çağıran unutmamalı.
        for (key in setOf(activeSessionId, sessionId, realSessionId)) {
            if (key.isNotEmpty()) com.openminis.app.ozel.ChatHealthBridge.forget(key)
        }
        super.onCleared()
        // Tear down whichever shell was actually serving this VM. Terminate
        // both ids when the rename happened, since a draft shell may still
        // linger if the agent ran a tool before `ensureSession()`.
        ExecutionCoordinator.sessionDidTerminate(activeSessionId)
        if (activeSessionId != sessionId) {
            ExecutionCoordinator.sessionDidTerminate(sessionId)
        }
    }

    /**
     * T-android-new-chat-empty-residue: when the user leaves the chat screen,
     * drop sessions that were materialised in the DB (e.g. via a thinking /
     * memory toggle in `ensureSession()`) but never received a real message.
     * Without this hook, tapping "New chat" → toggling a session-scoped
     * setting → exiting leaves an empty row at the top of the session list.
     *
     * Called from ChatScreen's onDispose. Gates:
     *   - realSessionId must be non-empty (a row was actually inserted)
     *   - not currently streaming (background agent work would be lost)
     *   - persisted message count == 0 (authoritative DB check — `_messages`
     *     also contains ephemeral system-info bubbles that aren't persisted,
     *     so a state-only check would over-count).
     *
     * Safe to call multiple times; the row-existence + count gates make it
     * idempotent. After deletion we release the cached VM so a stale entry
     * doesn't linger in `ChatViewModelStore`.
     */
    fun cleanupIfEmptyOnExit() {
        val sid = realSessionId
        if (sid.isEmpty()) return
        if (_isStreaming.value) return
        if (_attachments.value.isNotEmpty()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            try {
                val count = chatRepository.messageCount(sid)
                if (count > 0) return@launch
                AppLogger.info(
                    TAG,
                    "cleanupIfEmptyOnExit: deleting empty session $sid (no persisted messages)",
                )
                // [T-android-child-session-delete-storage] Same funnel as every
                // other delete: rows + files + ViewModel + badges, whole tree.
                com.openminis.app.data.session.SessionDeleter.deleteTree(context, chatRepository, sid, "empty-on-exit")
            } catch (t: Throwable) {
                AppLogger.warning(TAG, "cleanupIfEmptyOnExit failed for $sid: ${t.message}")
            }
        }
    }

    fun clearError() {
        _error.value = null
    }

    internal fun escapeJson(text: String): String = ChatPartsJson.escapeJson(text)

    /**
     * Convert a flat list of MessageEntity into ChatMessages, merging toolResult
     * data from user-role messages back into their corresponding AssistantBlocks.
     * This mirrors iOS's toChatMessage() which reads both toolUse and toolResult parts.
     */
    /**
     * Matches a `<system-reminder>...</system-reminder>` block, including any
     * surrounding whitespace / newlines, so a part that is *only* a reminder
     * collapses to empty text instead of leaving a blank gap. DOTALL so `.`
     * spans newlines (reminders run multi-line in the cancel/resume paths).
     *
     * Only applied at the UI-render transform — agentHistory + DB rows keep
     * the raw text so the LLM continues to see the reminder on subsequent
     * turns (matches iOS, where system-reminder text is appended to
     * agentHistory/AgentMessage parts but never to the chat-list ChatMessage).
     */
    private val systemReminderRegex =
        Regex("\\s*<system-reminder>.*?</system-reminder>\\s*", RegexOption.DOT_MATCHES_ALL)

    private fun stripSystemReminders(text: String): String =
        if (!text.contains("<system-reminder>")) text
        else systemReminderRegex.replace(text, "")

    /**
     * [T-android-retry-attachment-loss] Remove the `<user-attached-files>` XML
     * inventory from a persisted text part for DISPLAY only. The XML is now
     * persisted (iOS parity) so the model keeps the file paths across retry /
     * reload, but it must never render in the user bubble — the file chips are
     * rebuilt from the mediaRef parts instead. Mirrors the index-based strip
     * already used by editMessage / the title-fallback path.
     */
    private fun stripAttachedFilesXml(text: String): String {
        val startIdx = text.indexOf("<user-attached-files>")
        if (startIdx < 0) return text
        val endTag = "</user-attached-files>"
        val endIdx = text.indexOf(endTag, startIdx)
        return if (endIdx >= 0) {
            text.substring(0, startIdx) + text.substring(endIdx + endTag.length)
        } else {
            text.substring(0, startIdx)
        }
    }

    internal fun List<MessageEntity>.toChatMessages(): List<ChatMessage> {
        // First pass: extract all toolResult data keyed by toolUseId
        val toolResultMap = mutableMapOf<String, ToolResultData>()
        for (entity in this) {
            if (entity.role != "user") continue
            try {
                val array = org.json.JSONArray(entity.partsJson)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    if (obj.optString("type") == "toolResult") {
                        val value = obj.getJSONObject("value")
                        val toolUseId = value.optString("toolUseId", "")
                        if (toolUseId.isNotEmpty()) {
                            toolResultMap[toolUseId] = ToolResultData(
                                output = value.optString("output", ""),
                                success = value.optBoolean("success", true),
                                durationMs = ToolDurationWire.restoreMs(value),
                            )
                        }
                    }
                }
            } catch (_: Exception) { /* skip malformed */ }
        }

        // Second pass: convert messages, merging tool results into blocks
        // Filter out user messages that only contain toolResult parts (no visible text)
        return mapNotNull { entity ->
            var text = ""
            val blocks = mutableListOf<AssistantBlock>()
            // T128: media attachments persisted under user messages as `mediaRef`
            // parts. Restored to file:// URIs (stable across app restarts) and
            // their original filenames so UserAttachmentList renders the same
            // tiles after a session reload.
            val restoredImageUris = mutableListOf<Uri>()
            // [T-android-paste-mediaref] Names are collected PER COLUMN and
            // concatenated image-first at the end, instead of appended to one
            // list in part order.
            //
            // UserAttachmentList splits with `allFileNames.drop(imageUris.size)`,
            // so the names list must be images-then-files regardless of the
            // order the parts appear in. That used to be automatic: attachment
            // mediaRefs were always written images-first. A pasted block breaks
            // it — it lives in the BODY, so it can precede an image part, and a
            // single in-order list would then start with a file name and shift
            // every image caption onto the wrong tile.
            val restoredImageNames = mutableListOf<String>()
            val restoredFileNames = mutableListOf<String>()
            // T150: file:// URIs of restored non-image attachments, in the
            // same order as the non-image suffix of the joined name list.
            // Powers the user-bubble file chip → FilePreviewScreen tap after
            // a session reload.
            val restoredAttachmentUris = mutableListOf<Uri>()

            if (entity.role == "assistant" && !entity.reasoningContent.isNullOrEmpty()) {
                blocks.add(AssistantBlock(
                    id = "thinking_restored_${entity.id}",
                    kind = "thinking",
                    content = entity.reasoningContent,
                    toolTitle = "Thinking",
                    toolStatus = ToolBlockStatus.SUCCESS,
                ))
            }

            try {
                val array = org.json.JSONArray(entity.partsJson)
                var textBlockCounter = 0
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    when (obj.optString("type")) {
                        "text" -> {
                            val raw = obj.optString("value", "")
                            // Strip <system-reminder>...</system-reminder> blocks
                            // here only — agentHistory in memory and the DB row
                            // both keep the raw text, so the LLM still sees the
                            // reminder on subsequent turns. UI just hides it.
                            // If a part was *only* a reminder, the cleaned
                            // string is empty and we skip it so we don't render
                            // a phantom blank text block.
                            // [T-android-retry-attachment-loss] Also strip the
                            // now-persisted <user-attached-files> XML so it
                            // doesn't render in the user bubble (file chips come
                            // from mediaRef parts). The DB row + agentHistory
                            // keep the raw XML so the model still sees paths.
                            val t = stripAttachedFilesXml(stripSystemReminders(raw)).let {
                                if (it != raw) it.trim() else it
                            }
                            if (t.isEmpty()) continue
                            text += t
                            // For assistant messages, also push the text as a block so
                            // the renderer can preserve the original text↔tool ordering.
                            // For user messages we keep using the `text` field only.
                            if (entity.role == "assistant") {
                                blocks.add(AssistantBlock(
                                    id = "text_restored_${entity.id}_${textBlockCounter++}",
                                    kind = "text",
                                    content = t,
                                ))
                            }
                        }
                        "toolUse" -> {
                            val value = obj.getJSONObject("value")
                            val toolId = value.optString("toolUseId", "")
                            if (toolId.startsWith("thinking_")) continue
                            val toolInput = value.optString("input", "")
                            // Merge tool result output (iOS: block.content = tr.output)
                            val result = toolResultMap[toolId]
                            val pageURL = value.optString("pageURL", "").ifEmpty { null }
                            val imgPath = value.optString("imageFilePath", "").ifEmpty { null }
                            blocks.add(AssistantBlock(
                                id = toolId,
                                kind = "tool_use",
                                toolName = value.optString("name", ""),
                                toolTitle = value.optString("description", ""),
                                toolArgs = toolInput,
                                // [T-tool-title-reminder] Model-facing note, not card text.
                                content = result?.output?.let { ToolTitleReminder.stripForDisplay(it) }
                                    ?.lines()?.takeLast(80)?.joinToString("\n") ?: "",
                                toolStatus = when {
                                    result == null -> ToolBlockStatus.SUCCESS
                                    !result.success && (
                                        result.output.startsWith(CANCELLED_MARKER) ||
                                            result.output.startsWith(LEGACY_CANCELLED_MARKER)
                                    ) -> ToolBlockStatus.CANCELLED
                                    result.success -> ToolBlockStatus.SUCCESS
                                    else -> ToolBlockStatus.FAILED
                                },
                                browserURL = pageURL,
                                imageFilePath = imgPath,
                                // [T-tool-duration-persist] The pill's and the fold's time (iOS T-tool-duration-restore).
                                durationMs = result?.durationMs ?: 0L,
                                // [T-android-gemini3-thoughtsig / #179] Restore the
                                // persisted signature onto the rebuilt block.
                                thoughtSignature = value.optString("thoughtSignature", "").ifEmpty { null },
                            ))
                        }
                        "mediaRef" -> {
                            if (entity.role != "user") continue
                            val value = obj.optJSONObject("value") ?: continue
                            val rel = value.optString("relativePath", "")
                            if (rel.isEmpty()) continue
                            val file = java.io.File(mediaStore.mediaBaseDir, rel)
                            if (!file.exists()) continue
                            val mime = value.optString("mimeType", "")
                            val name = value.optString("originalFileName", "").ifEmpty { file.name }
                            // T150: branch on mime so non-image mediaRefs land
                            // in the file-chip column instead of polluting
                            // imageUris (which feeds the image gallery).
                            //
                            // [T-android-paste-mediaref] A pasted block needs no
                            // case of its own: it is text/plain, so it takes the
                            // non-image branch and renders as the same file card
                            // as an attached document — which is exactly the
                            // requested behaviour. Note this ALSO relies on
                            // parts being written images-first; a pasted ref
                            // sits in the body (possibly before an image part),
                            // so the names/uris pairing here is positional per
                            // COLUMN, not per part index, and stays consistent
                            // because each column is appended in part order.
                            if (mime.startsWith("image/")) {
                                restoredImageUris.add(Uri.fromFile(file))
                                restoredImageNames.add(name)
                            } else {
                                restoredAttachmentUris.add(Uri.fromFile(file))
                                restoredFileNames.add(name)
                            }
                        }
                        // toolResult in user messages handled in first pass above
                    }
                }
            } catch (e: Exception) {
                // T-PARTS-FALLBACK: previously this catch dumped the entire
                // partsJson into `text` as a degraded fallback. That meant
                // any malformed (or unexpectedly large) row rendered its
                // raw JSON — including any inlined base64 — as a plain
                // user/assistant bubble, which then locked up Compose's
                // StaticLayout for tens of seconds (see HangDetector report
                // for session e84882d7 / 820 KB partsJson). Replace with a
                // short, fixed-size placeholder so the row still appears
                // (so the user can delete or scroll past it) but no longer
                // pulls megabytes through the layout pass.
                Log.w(
                    TAG,
                    "toChatMessages: failed to parse partsJson for id=${entity.id} " +
                        "len=${entity.partsJson.length} role=${entity.role}: ${e.javaClass.simpleName}: ${e.message}",
                )
                text = "(message could not be parsed: ${e.javaClass.simpleName}, " +
                    "${entity.partsJson.length} bytes)"
            }

            // Skip user messages with no visible content (toolResult-only internal messages,
            // or messages that were entirely a system-reminder). A user message that is
            // *only* an image attachment (no caption) still has visible content and must
            // not be skipped — restoredImageUris carries it.
            if (entity.role == "user" && text.isBlank() && restoredImageUris.isEmpty()) return@mapNotNull null
            // Skip assistant messages that became empty after stripping system-reminders
            // and have no tool / thinking blocks to fall back on — would otherwise
            // render as a phantom blank assistant bubble.
            //
            // [T-android-error-persist-current-turn] ...unless the row carries an
            // error: that is the carrier persistTurnError inserts for a turn that
            // failed before any output, and the banner + Retry are its whole
            // point. Once retry clears the error the carrier is skipped again,
            // so a recovered turn leaves no empty bubble.
            if (entity.role == "assistant" && text.isBlank() && blocks.isEmpty() &&
                entity.errorInfo.isNullOrBlank()
            ) return@mapNotNull null
            ChatMessage(
                id = entity.id,
                role = entity.role,
                content = text,
                imageUris = restoredImageUris,
                // Image names first, then file names — the invariant
                // UserAttachmentList's `drop(imageUris.size)` relies on.
                attachmentNames = restoredImageNames + restoredFileNames,
                attachmentUris = restoredAttachmentUris,
                toolBlocks = blocks,
                sourceDbIds = listOf(entity.id),
                // [T-android-usage-capsule-time] Only assistant rows carry
                // usage. created_at is the completion instant on this path —
                // the row is written after the turn produced its usage.
                tokenUsage = if (entity.role == "assistant") {
                    ChatTokenUsage.parse(entity.tokenUsage)
                } else null,
                completedAt = if (entity.role == "assistant") entity.createdAt else null,
                // [T-error-persist-android] Restore the persisted terminal error
                // so the inline error banner + Retry button survive a reload.
                // Coalesce a blank value to null: the UI gate is `error?.let`, so
                // a non-null "" would render an empty banner. Defends against any
                // legacy/other-writer "" row.
                error = entity.errorInfo?.takeIf { it.isNotBlank() },
            )
        }.let { messages ->
            // Merge consecutive assistant messages into one:
            // agent loop persists each turn separately, but UI should show them as a single message.
            val merged = mutableListOf<ChatMessage>()
            for (msg in messages) {
                val prev = merged.lastOrNull()
                if (msg.role == "assistant" && prev?.role == "assistant") {
                    // Merge: combine tool blocks, append text, keep the last id.
                    // Deduplicate by block.id — the agent loop may persist the same tool
                    // use in multiple consecutive turns (as it carries tool state across),
                    // and duplicated ids would crash LazyColumn's key uniqueness check.
                    // Keep the LAST occurrence so the most recent status (e.g. SUCCESS with
                    // output) wins over an earlier STREAMING placeholder.
                    val seen = mutableSetOf<String>()
                    val combinedBlocks = (prev.toolBlocks + msg.toolBlocks)
                        .asReversed()
                        .filter { seen.add(it.id) }
                        .asReversed()
                    val combinedText = when {
                        prev.content.isBlank() -> msg.content
                        msg.content.isBlank() -> prev.content
                        else -> prev.content + "\n\n" + msg.content
                    }
                    merged[merged.lastIndex] = prev.copy(
                        id = msg.id,
                        content = combinedText,
                        toolBlocks = combinedBlocks,
                        // T126-marker: keep every source dbId so Phase 2.5
                        // can resolve markers that point at any of the
                        // pre-merge rows (lastCompactedMessageId is often
                        // an assistant row that gets folded into a later
                        // assistant turn).
                        sourceDbIds = prev.sourceDbIds + msg.sourceDbIds,
                        // [T-error-persist-android] The error sticker is written
                        // to the LAST assistant row of the turn, so the later row
                        // (`msg`) wins; fall back to `prev` if only it carried one.
                        error = msg.error ?: prev.error,
                        // [T-android-usage-capsule-time] Same rule as `id` and
                        // `error` above: the merged bubble represents the whole
                        // run, so it reports the LAST turn's usage and finish
                        // time. Summing the turns would double-count — each
                        // turn's `latestContextTokens` already includes the
                        // previous ones, so a sum would report a context far
                        // larger than any single request carried.
                        tokenUsage = msg.tokenUsage ?: prev.tokenUsage,
                        completedAt = msg.completedAt ?: prev.completedAt,
                    )
                } else {
                    merged.add(msg)
                }
            }
            merged
        }
    }

    internal data class ToolResultData(val output: String, val success: Boolean, val durationMs: Long = 0L)

    private fun MessageEntity.toLLMMessage(): LLMMessage =
        ChatHistoryRebuild.toLLMMessage(this, mediaStore.mediaBaseDir, ::visionPlaceholderFor)

    /**
     * Extract a string value for `key` from *partial* (possibly truncated) JSON
     * without needing a complete, parseable object. Mirrors iOS
     * `extractPartialStringValue(_:from:)` in AIChatViewModel.swift.
     *
     * Returns content up to the first unescaped `"`, or the remaining buffer
     * if the closing quote has not streamed yet.
     */
    internal fun extractPartialStringValue(key: String, json: String): String? {
        val patterns = listOf("\"$key\": \"", "\"$key\":\"")
        for (p in patterns) {
            val at = json.indexOf(p)
            if (at < 0) continue
            val after = json.substring(at + p.length)
            return unescapePartialJsonString(findUnescapedEnd(after))
        }
        return null
    }

    /** Return substring up to the first unescaped `"`, or the whole string if none. */
    private fun findUnescapedEnd(s: String): String {
        var i = 0
        val n = s.length
        while (i < n) {
            val c = s[i]
            if (c == '\\') {
                // Skip escaped character (could be `\"`, `\\`, `\n`, etc.)
                i += 2
                continue
            }
            if (c == '"') return s.substring(0, i)
            i++
        }
        return s
    }

    /** Unescape common JSON string escapes. */
    private fun unescapePartialJsonString(s: String): String =
        s.replace("\\n", "\n")
            .replace("\\t", "\t")
            .replace("\\\"", "\"")
            .replace("\\/", "/")
            .replace("\\\\", "\\")

    /**
     * Humanize a snake_case tool name into a Title-Case label for pill headers
     * while the model's own `tool_title` arg has not yet streamed in.
     * e.g. `file_write` → "Write File", `shell_execute` → "Execute Shell".
     */
    internal fun friendlyToolTitle(toolName: String): String = when (toolName) {
        "shell_execute" -> "Execute Shell"
        "file_read" -> "Read File"
        "file_write" -> "Write File"
        "file_edit" -> "Edit File"
        "browser_use" -> "Browse Web"
        "read_image" -> "Read Image"
        "memory_write" -> "Write Memory"
        "memory_get" -> "Read Memory"
        // [MINIS-OZEL 11.1] The tool bar label. "Note" would read as an action
        // the USER took; the row is the agent's notebook.
        com.openminis.app.tools.NoteTool.NAME -> "Notes"
        com.openminis.app.tools.JournalTool.NAME -> "Action journal"
        // [MINIS-OZEL 11.4 S2] A team run is one row in the tool bar, not one
        // row per member turn — the per-round trail is in the result text.
        "team_run" -> "Run team"
        com.openminis.app.tools.VerifyTool.NAME -> "Acceptance criteria"
        com.openminis.app.agent.userask.UserAskPromptText.TOOL_NAME -> "Question for you"
        "web_search" -> "Search Web"
        else -> toolName
            .split('_')
            .filter { it.isNotEmpty() }
            .joinToString(" ") { it.replaceFirstChar { ch -> ch.uppercase() } }
    }

    /**
     * Parse the JSON tool-arguments string into a plain Map for the loop
     * detector. Malformed JSON degrades gracefully to an empty map — the
     * detector still hashes the tool name, so identical bad calls are still
     * detected as a loop.
     */
    internal fun parseToolParams(argsJson: String): Map<String, Any?> {
        if (argsJson.isBlank()) return emptyMap()
        return try {
            val obj = JSONObject(argsJson)
            val out = HashMap<String, Any?>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.get(k)
                out[k] = if (v == JSONObject.NULL) null else v
            }
            out
        } catch (_: Exception) {
            emptyMap()
        }
    }
}
