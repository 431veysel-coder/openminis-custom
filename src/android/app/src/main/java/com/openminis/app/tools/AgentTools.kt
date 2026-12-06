package com.openminis.app.tools

import com.openminis.app.agent.AgentKind
import com.openminis.app.agent.team.MemberToolBelt
import com.openminis.app.browser.BrowserAction
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import com.openminis.app.data.model.SubAgentDefinition

/**
 * Central registry of all agent tool definitions.
 * Returns provider-agnostic AgentToolDefinition list used by the agent loop.
 * Tool definitions aligned with iOS AIChatViewModel.makeAgentTools().
 */
object AgentTools {

    fun makeAgentTools(
        /**
         * [37085] The user's request, when tool routing is on. Null = no routing
         * (upstream behaviour). Routing is a FILTER applied after the member
         * belt, never a replacement for it: a belt-denied tool stays denied even
         * if the router would have picked it.
         */
        intentText: String? = null,
        supportsImageInput: Boolean = true,
        // [T-android-vision-group / GH#182] When the main model can't natively
        // see images but the user has bound a Vision Group, still expose
        // read_image: ReadImageTool routes the image through a vision-capable
        // group member and returns a text description. Mirrors iOS makeAgentTools
        // visionGroupConfigured. Neither native vision nor a Vision Group → tool
        // stays absent (current behaviour).
        visionGroupConfigured: Boolean = false,
        // [T-memory-toggle-gates-injection-and-tools-android] When the
        // user has turned memory off (via /memory or
        // Settings/SessionMemorySheet), drop both memory_write and
        // memory_get from the schema entirely so the model can't even
        // attempt those calls. Mirrors the iOS gate at
        // AIChatViewModel.makeAgentTools(memoryEnabled:).
        memoryEnabled: Boolean = true,
        // [T-p1-delegate-task] True for a helper (child) vm. Depth = 1: a
        // helper never sees delegate_task; it also loses memory_write (design
        // §4.3 — helpers have no long-term memory). memory_get stays so a
        // helper can still LOOK things up.
        isHelper: Boolean = false,
        /**
         * F7 · 2026-11-30 — `subagent_task` şemada görünsün mü?
         *
         * Varsayılan eski davranış (`isHelper` değilse görünür): mevcut çağrı
         * yerlerinin hepsi aynı kalır. Fark, derinlik ikinci kademeye açıldığında
         * ortaya çıkıyor — bir alt ajan da devredebiliyorsa **aracı görmeli**,
         * yoksa çalıştırıcı izin verirken şema yasaklar ve model "yok" sanır.
         */
        delegateAllowed: Boolean = !isHelper,
        // [T-p2-agent-settings] Settings › Agents can remove delegation globally.
        delegateEnabled: Boolean = true,
        // [T-tools-granular-switches] Settings › Agent Tools can remove
        // browser_use globally. Separate from delegateEnabled because the two
        // are independent user choices; mirrors iOS AgentToolSwitch.browser.
        browserEnabled: Boolean = true,
        // [T-sub-agents-v1] The names of the enabled sub agents, in roster
        // order. These become `subagent_task.agent`'s enum, and the caller
        // rebuilds them every turn: the schema is not cached, so a rename takes
        // effect on the next request and the model cannot emit a name that
        // would fail to resolve. Empty falls back to the built-in's name so the
        // enum is never an empty list (which some providers reject).
        rosterNames: List<String> = listOf(SubAgentDefinition.BUILT_IN_NAME),
        // [T-port-user-ask] Decided once per run by UserAskExposure (switch on,
        // not a sub agent, an interactive run). Not in the list = does not
        // exist: no schema, no prompt line, no retries on it. Last, as on iOS.
        userAskExposed: Boolean = false,
        // [MINIS-OZEL 11.1] Settings › Minis X › Notes, and the Agent Tools
        // switch beside it. Absent = the model never learns the tool exists,
        // which is the only way to make "off" mean off rather than "still
        // offered, then refused".
        notesEnabled: Boolean = true,
        // [2026-12-05] Görev sırası (`plan`). Kullanıcı sağ altta görür; model
        // her turda ilerletir. Varsayılan açık — kapalıyken liste ekranda boş
        // kalır ve kullanıcı "yapılmadı" sanır (bu bir kez yaşandı).
        planEnabled: Boolean = true,
        // [MINIS-OZEL 11.3.1] Settings › Minis X › Action journal. Absent =
        // the model never learns the tool exists, same rule as notesEnabled.
        journalEnabled: Boolean = true,
        // [MINIS-OZEL 11.3.1] Settings › Minis X › Acceptance criteria.
        acceptanceEnabled: Boolean = true,
        // [MINIS-OZEL 11.4 S2] The runnable teams (names). Empty = the tool does
        // not exist. Same rule as notes/journal: absent, not offered-then-refused.
        teamNames: List<String> = emptyList(),
        // [MINIS-OZEL 11.5 · 37060] The third kind. Defaults to the old two-value
        // mapping so every existing call site keeps its exact belt; only the
        // council runtime passes MEMBER.
        agentKind: AgentKind = AgentKind.of(isHelper),
        // [MINIS-OZEL 11.5 · 37060] A member's declared belt and role, from
        // TeamMember. Ignored for TOP/HELPER.
        memberRole: String = "",
        memberTools: List<String> = emptyList(),
        /** [37065] The other members' names, for `ask_teammate`'s enum. */
        memberPeers: List<String> = emptyList(),
        /**
         * [37118] Sanal ekran açık mı? Kapatıldığında `screen` aracı şemadan
         * tamamen düşer — "görünür ama çalışmaz" araç bir tur yakar ve hiçbir
         * şey öğretmez (bkz. `team_run`'ın aynı gerekçesi).
         */
        screenEnabled: Boolean = false,
        /**
         * [F12] `tool_catalog.load` ile açılmış araçlar. Boş = daraltma
         * davranışı eskisiyle aynı. Bu liste **niyet daraltmasını genişletir**,
         * kemeri değil: bir üyenin allow-list'i yine önce uygulanır.
         */
        catalogExtras: List<String> = emptyList(),
        /**
         * [F13] Hazır izin listesi. Verilirse `intentText` ile yeniden
         * daraltma **yapılmaz** — gerekçe: şema her turda değişirse sağlayıcı
         * önbelleği tutmaz. Boş = eski davranış (niyetten daralt).
         */
        allowedOverride: List<String> = emptyList(),
    ): List<AgentToolDefinition> {
        val all = buildList {
            add(shellExecuteDefinition())
            add(FileReadTool.definition())
            add(FileWriteTool.definition())
            add(FileEditTool.definition())
            if (supportsImageInput || visionGroupConfigured) {
                add(ReadImageTool.definition())
            }
            if (browserEnabled) add(browserUseDefinition())
            if (memoryEnabled) {
                // [37060] A member DOES keep long-term memory — its own scope.
                // Only a helper has none (design §4.3), because a helper is one
                // focused step with no tomorrow.
                if (agentKind != AgentKind.HELPER) add(memoryWriteDefinition())
                add(memoryGetDefinition())
            }
            if (delegateAllowed && delegateEnabled) {
                add(subAgentTaskDefinition(rosterNames))
            }
            if (userAskExposed && agentKind != AgentKind.HELPER) {
                add(com.openminis.app.agent.userask.UserAskPromptText.definition())
            }
            // [MINIS-OZEL 11.1] Available to helpers too: a sub agent that cannot
            // keep a note is a sub agent that re-explores the same thing next time.
            if (notesEnabled) add(com.openminis.app.tools.NoteTool.definition())
            // [2026-12-05] Görev sırası. Yardımcı ajana da verilir: kendi
            // görevini sıraya koyamayan bir alt ajan, uzun işi tek turda
            // bitirmeye çalışır ve yarıda bırakır.
            if (planEnabled) add(com.openminis.app.tools.PlanTool.definition())
            // [MINIS-OZEL 11.3.1] The journal is offered to helpers too: a sub agent
            // that cannot see what the main run already changed is the one most
            // likely to undo it by accident.
            if (journalEnabled) add(com.openminis.app.tools.JournalTool.definition())
            // [37118] Sanal ekran: ajanın kendi bölmeleri. Yardımcı ajanlara da
            // verilir — bölme açmak bir yetki değil, kendi odasında yer açmak.
            if (screenEnabled) add(com.openminis.app.tools.ScreenTool.definition())
            // [MINIS-OZEL 11.3.1] Available to helpers as well: a sub agent that
            // cannot state what finished looks like is the one that returns "done"
            // with nothing done.
            if (acceptanceEnabled) add(com.openminis.app.tools.VerifyTool.definition())
            // [MINIS-OZEL 11.4 S2] Teams. Offered only when at least one runnable
            // team exists, for the same reason notes/journal are gated: a tool the
            // model can see but that cannot succeed is worse than no tool — it
            // burns a turn and teaches nothing.
            if (!isHelper && teamNames.isNotEmpty()) add(teamRunDefinition(teamNames))
            // [MINIS-OZEL 11.5 · 37065] Only a member has teammates. Offered from
            // the peer list rather than from a setting: a member with an empty
            // peer list is a council of one, and a tool that cannot resolve a
            // name would burn a turn teaching nothing.
            if (agentKind == AgentKind.MEMBER && memberPeers.isNotEmpty()) {
                add(com.openminis.app.agent.team.AskTeammateTool.definition(memberPeers))
            }
            // [g80 · 2026-12-06] Team management from the chat. Main agent only:
            // a member editing the roster is a member editing its own judges.
            if (agentKind == AgentKind.TOP && memberPeers.isNotEmpty()) {
                add(
                    com.openminis.app.agent.team.TeamAdminTool.definition(
                        memberNames = memberPeers,
                    ),
                )
            }
            // [MINIS-OZEL 11.5 · 37050] The task board. A member reads its own
            // tasks and writes their state; there is no delete, because a wrong
            // task is dropped with a reason rather than erased.
            if (agentKind == AgentKind.MEMBER) {
                add(com.openminis.app.agent.team.TaskTools.listDefinition())
                add(com.openminis.app.agent.team.TaskTools.updateDefinition())
                // [37051] The live hand-over. Only with peers: assigning work to
                // nobody is a refusal waiting to burn a turn.
                if (memberPeers.isNotEmpty()) {
                    add(com.openminis.app.agent.team.AssignTaskTool.definition(memberPeers))
                }
            }
        }
        if (agentKind != AgentKind.MEMBER) return all
        // [37060] The member ceiling is an ALLOW-list, applied last and in one
        // place: everything above is the general belt, and a member only keeps
        // what its kind, role and declared tools permit. Filtering at the end
        // rather than gating each `add` is deliberate — a new tool added above
        // is then denied to members by default, which is the failure mode we
        // want (a member missing one tool still works; a member holding
        // `team_run` does not).
        val belt = MemberToolBelt.resolve(agentKind, memberRole, memberTools)
        val afterBelt = all.filter { it.name in belt }
        if (agentKind == AgentKind.MEMBER) return afterBelt
        // [37085] Routing narrows the schema the model sees; it never widens the
        // belt. Applied to the TOP agent only — a member already has a small,
        // role-shaped list, and narrowing it further would hide the tools its
        // role exists to use.
        val intent = intentText?.takeIf { it.isNotBlank() } ?: return afterBelt
        val allowed = (if (allowedOverride.isNotEmpty()) {
            // [F13] Hazır liste: anahtar sözcük eşleşmesine dayanmaz, bu yüzden
            // isim↔anahtar sözcük uyuşmazlığı bir aracı sessizce düşüremez.
            allowedOverride.toSet()
        } else {
            com.openminis.app.agent.router.ToolRouter.candidates(intent).toSet()
        }) + catalogExtras.toSet()
        val narrowed = afterBelt.filter { it.name in allowed }
        // [F12] Daraltma bir şeyi GİZLEDİYSE katalog aracı şemaya girer; hiçbir
        // şey gizlenmediyse gereksizdir (boş katalog = jeton israfı).
        val hidden = afterBelt.count { it.name !in allowed }
        return if (hidden > 0) narrowed + catalogDefinition() else narrowed
    }

    /**
     * [MINIS-OZEL 11.4 S2] `team_run` — hand a task to a team of models.
     *
     * The description has one hard job: make a model choose TEAM over
     * `subagent_task`. They overlap (both are "several agents on one task"), so
     * the difference is stated as a decision rule rather than a feature list:
     * delegates of one mind versus disagreeing specialists, and one answer
     * versus several partial ones.
     */
    /** [F12] `tool_catalog` — katalog aracının kendi şeması (kısa tutulur). */
    fun catalogDefinition(): AgentToolDefinition = AgentToolDefinition(
        name = com.openminis.app.agent.router.ToolCatalog.TOOL_NAME,
        description = "List or load tools that were left out of this request's schema. " +
            "action=\"list\" returns names with one-line descriptions; " +
            "action=\"load\" with a \"names\" array makes them callable in this chat. " +
            "Use it when the task needs something that is not in your tool list.",
        parameters = mapOf(
            "action" to AgentToolParam(
                type = "string",
                description = "list or load",
                enumValues = listOf("list", "load"),
            ),
            "names" to AgentToolParam(
                type = "array",
                description = "Tool names to load (only for action=load).",
            ),
        ),
        required = listOf("action"),
        propertyOrdering = listOf("action", "names"),
    )

    private fun teamRunDefinition(teamNames: List<String>): AgentToolDefinition = AgentToolDefinition(
        name = "team_run",
        description = "Run a task on a TEAM: an orchestrator plans it, hands steps to members with their own " +
            "models and tools (shell, browser, files, MCP), and verifies the result before reporting. " +
            "Use it when the task benefits from several different models disagreeing or splitting the work " +
            "— research across sources, a build that needs both code and docs, a review from two angles. " +
            "Use subagent_task instead when you need background work from models of your own kind and just " +
            "want a result back; it is cheaper and starts immediately. " +
            "A team run blocks until it finishes (or hits its budget) and returns one combined report.",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary of what this tool call does, shown to the user (e.g. 'Run research desk on pricing', 'Team review of the diff'). Use the same language as the user."),
            "team" to AgentToolParam("string", "Which team to run. Exact name from the Ekip screen.", enumValues = teamNames),
            "task" to AgentToolParam("string", "The task, written as a complete brief: what the deliverable is, constraints, and how it will be checked. Members do not see this conversation."),
            "max_rounds" to AgentToolParam("integer", "Optional. Upper bound on orchestrator rounds (default 12). Lower it for a quick answer, raise it for a long build."),
        ),
        required = listOf("tool_title", "team", "task"),
        propertyOrdering = listOf("tool_title", "team", "task", "max_rounds"),
    )

    /**
     * [T-sub-agents-v1] The one sub agent tool: delegate, and inspect or stop
     * what you delegated.
     *
     * Replaces `delegate_task` + `agent_status`. The separate status tool is
     * folded in as an `action`, so the model sees ONE tool — the shape iOS
     * settled on. Description text is byte-identical to iOS
     * `AIChatViewModel+ToolDefinitions.swift`; the two clients present one
     * contract to the same models, so these strings are copied, never
     * paraphrased.
     *
     * [rosterNames] are the enabled sub agents' names, rebuilt every turn
     * (the schema is not cached), so a rename takes effect on the next request
     * and the model cannot invent a name that would fail to resolve.
     *
     * `task` is deliberately NOT in [required]: it is required for
     * action=delegate and meaningless for status/cancel, which JSON Schema
     * cannot express here. The dispatcher rejects a delegate call with no task.
     */
    private fun subAgentTaskDefinition(rosterNames: List<String>): AgentToolDefinition =
        AgentToolDefinition(
            name = SubAgentDefinition.TOOL_NAME,
            description = "Delegate a self-contained task to a sub agent — its own isolated context and tool loop, in a hidden child session running concurrently with you — and inspect or stop the ones you started. `action` defaults to `delegate`.\n\nDELEGATE work needing many rounds of exploration (reading lots of files or pages, trial-and-error), producing bulk output you only need a conclusion from, or splitting into independent sub-problems you can run in parallel (several calls in one turn). DO NOT delegate what you can finish in one or two tool calls, what needs the user's confirmation mid-way, or work depending on nuances of this conversation you cannot restate. A sub agent cannot see this conversation and has no memory: write `task` as a complete brief for a capable colleague who just walked in — goal, constraints, where things are, what exactly to return. It costs a full model run, so nothing trivial. Only ${com.openminis.app.agent.jobs.AgentJobRegistry.MAX_CONCURRENT_CHILD_JOBS_PER_PARENT} run at once in this conversation, but delegate everything you need anyway: extras return status=queued and start as slots free, so never re-delegate a queued task or wait for a slot.\n\nwait=false (default) returns at once with status=running and a job_id; the result arrives later as a NEW MESSAGE prefixed [Background task finished …] (also on cancel/timeout/failure). End your turn when you have nothing else to do — never poll in a loop, never promise to report back. You do NOT need action=status to receive results.",
            parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary shown to the user on the block in the tool bar and in the transcript (e.g. 'Survey repo test layout', 'Check on the research agent'). Use the same language as the user."),
            "action" to AgentToolParam("string", "\"delegate\" (default): start a sub agent on `task`. \"status\": report this conversation's sub agents — state (queued/running/done/cancelled/failed/interrupted), current tool, elapsed, model, finished results; `job_id` for one, omit for all. \"steer\": course-correct a RUNNING one without stopping it (see `message`). \"cancel\": stop the one named by `job_id`; its partial result is still posted back. \"resume\": restart runs the app lost when it was killed (they report `interrupted`); `job_id`/`child_session_id` for one, omit both for all.", enumValues = listOf("delegate", "status", "steer", "cancel", "resume")),
            "task" to AgentToolParam("string", "action=delegate only, required. The complete, self-contained brief: goal, success criteria, relevant paths/URLs, constraints, and exactly what to return. The sub agent sees nothing else."),
            "agent" to AgentToolParam("string", "action=delegate only. Which sub agent runs this task. Pick the one whose description matches the work; omit it to use the general one.", enumValues = rosterNames),
            "model_choice" to AgentToolParam("string", "action=delegate only, and only when the chosen sub agent is set to Auto — one the user pinned to a group ignores it. DEFAULT TO \"same_as_me\". The user picked the model this conversation runs on, and that choice covers the work you delegate from it: a sub agent on a different model can cost far more, or be far weaker, than what they chose, and they never see it happen. Only depart from it when the task itself gives you a specific reason, judged by what the task demands and not by how long it will take. \"same_as_me\" (default): this conversation's model — anything continuing the work at hand, and every case where you are unsure. \"default_model\": the user's strongest group — only when this task clearly needs more capability than the current model, e.g. multi-step reasoning, design judgment, ambiguous requirements where a wrong answer is expensive. \"sub_model\": the user's light group — only when the task is clearly mechanical and well-bounded, verifiable at a glance (collecting files against a list, format conversion, fixed commands, lookups).", enumValues = listOf("same_as_me", "default_model", "sub_model")),
            "context" to AgentToolParam("string", "action=delegate only. Optional raw material to hand over verbatim (file excerpts, error output, a list of paths). Appended to the task."),
            "max_minutes" to AgentToolParam("integer", "action=delegate only. Wall-clock budget in minutes (default 10, maximum 60). The sub agent is stopped when it runs out and whatever it produced so far is returned with status=timeout."),
            "wait" to AgentToolParam("boolean", "action=delegate only. false (default): return at once with status=running; the result is posted here as a new message when done. true: block until it finishes and return the result here — only when the next step cannot proceed without it. If the user sends a message while you wait, the run moves to the background and the call returns status=running."),
            "progress_report" to AgentToolParam("string", "action=delegate only. Mid-run [Background task progress …] messages (status, current tool, elapsed, latest message). \"none\" (default): final result only. \"frequent\": every 15s when something changed. \"moderate\": once a minute. Each costs you a turn — leave at none unless the user asked to follow along or you must react mid-way. Answer one with at most a short sentence, or just carry on; never re-delegate or poll because of one. Ignored when wait=true.", enumValues = listOf("none", "frequent", "moderate")),
            "job_id" to AgentToolParam("string", "action=status/steer/cancel. The job_id this tool returned when it started the sub agent (a prefix is accepted). Required for steer and cancel; omit on status to list every sub agent of this conversation."),
            "message" to AgentToolParam("string", "action=steer only, required. The correction, phrased as an instruction to the running sub agent (e.g. 'focus on pricing, skip the migration notes'). Use when new information changes what it should do — it keeps the work already done, unlike cancelling and re-delegating. Read at its next turn, so a running tool call is not interrupted; if the run finishes first the result reports the steer as missed."),
            "child_session_id" to AgentToolParam("string", "action=resume only, optional. The child_session_id of one interrupted sub agent to restart. Omit to resume every interrupted sub agent in this conversation."),
            ),
            required = listOf("tool_title"),
            propertyOrdering = listOf(
                "tool_title", "action", "task", "agent", "model_choice", "context",
                "max_minutes", "wait", "progress_report", "job_id", "message",
                "child_session_id",
            ),
        )

    // Aligned with iOS AIChatViewModel.swift:4982-4993
    private fun shellExecuteDefinition(): AgentToolDefinition = AgentToolDefinition(
        name = "shell_execute",
        description = "Execute a command in an isolated Linux process (Alpine Linux via PRoot). " +
            "The command runs via /bin/sh -c with stdout and stderr merged. " +
            "Each invocation spawns a fresh process — there is no shared terminal session. " +
            "Default timeout is 15 minutes.",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary of what this tool call does, shown to the user (e.g. 'Install Python data analysis packages', 'List files in home directory'). Use the same language as the user."),
            "command" to AgentToolParam("string", "The shell command to execute. Supports multi-line commands directly — no special escaping needed. Keep under 1000 chars; for longer scripts, write to a file with file_write first, then run it."),
            // [T-android-parity-fixes] State the ceiling. It used to say only "use
            // a larger value" while values above 900 were silently cut to 900.
            "timeout" to AgentToolParam("integer", "Timeout in seconds (default: 900, maximum: 3600 — larger values are capped at 3600). Use a larger value for long-running commands like package installs."),
            "delay" to AgentToolParam("integer", "Delay in seconds before execution begins. The tool blocks the agent flow during this wait WITHOUT occupying the shell, so other concurrent tasks can use it. Use this instead of sleep commands to avoid resource contention."),
        ),
        required = listOf("tool_title", "command"),
        propertyOrdering = listOf("tool_title", "command", "timeout", "delay"),
    )

    // Aligned with iOS AIChatViewModel.swift browser_use definition
    private fun browserUseDefinition(): AgentToolDefinition = AgentToolDefinition(
        name = "browser_use",
        // [T-android-browser-tab-ownership] "up to 3" stopped being true once
        // the ceiling became dynamic (3 alone, +2 per active agent, capped at
        // 6), and an agent sees only its own tabs anyway — so the honest thing
        // to tell it is which tabs it may use, not a number that is now wrong.
        description = "Control a web browser with a few tabs (list_tabs shows the ones you may use). " +
            "Do NOT use this tool for minis:// action URLs (open_terminal, views, settings) — those are app deep links, use Markdown links in chat instead. " +
            "The browser supports both web URLs and minis:// resource URLs. Use minis:// URLs to preview session files (e.g. navigate to minis://workspace/index.html). " +
            "Sub-resources (JS, CSS, images, fonts) referenced via minis:// absolute paths or relative paths within HTML pages resolve correctly. " +
            "Use navigate to open URLs, screenshot to see the page (returns an image), " +
            "click/type to interact with elements, get_text/get_readable to extract content, " +
            "scroll to navigate long pages, scroll_and_collect to scroll through infinite-scroll/virtual-rendered pages (like Twitter/X timelines) and accumulate unique content items across scroll positions in a single call, " +
            "find_elements to discover interactive elements, " +
            "get_page_info for page metadata, get_backbone to get a structural overview of the page DOM as a simplified tree, " +
            "fetch to download files/resources using the page's session (returns metadata and a minis:// URL), " +
            "new_tab to open an additional tab, close_tab to close a tab, and list_tabs to see all open tabs. " +
            "Use set_viewport with viewport_width + viewport_height to override the viewport for the current session (e.g. before screenshotting a 1920×1080 HTML composition that would otherwise be cropped to the phone viewport); pass reset=true to drop the session override and fall back to the global browser setting. " +
            "Use get_cookies to retrieve cookies for the current page URL / current site root domain only (including HttpOnly cookies). get_cookies supports optional 'keywords' (filter by cookie name) and 'fuzzy' (true=contains match, false=exact match, default true). It returns only a summary and an offload env file path — raw cookie values are NOT included in the tool response. To reuse cookies in shell commands: `. /var/minis/offloads/env_cookies_xxx.sh && command`. You may define alias variables when needed. " +
            "Use set_cookies to write cookies into the current page's cookie store via the native cookie store (so even HttpOnly cookies, which JS cannot set, land). Pass a 'cookies' array of objects, each with name + value (required) and optional domain (defaults to the current page host), path (defaults to '/'), secure, http_only, and expires (Unix timestamp in seconds; omit for a session cookie). " +
            "Use wait_for_dom_stable to wait until the page DOM stops changing (useful after navigation or interactions that trigger async data loading — polls every 0.5s, resolves when mutation rate gradient is stable for 3+ intervals, default timeout 10s). " +
            "Use tab_id to target a specific tab (defaults to the most recently used tab).",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary of what this tool call does, shown to the user (e.g. 'Open Wikipedia homepage', 'Take screenshot of current page'). Use the same language as the user."),
            "action" to AgentToolParam("string", "The browser action to perform",
                enumValues = BrowserAction.allValues),
            "url" to AgentToolParam("string", "URL to navigate to (for navigate action) or resource to download (for fetch action)"),
            "selector" to AgentToolParam("string", "CSS selector for targeting elements (click, type, get_text, scroll, hover, find_elements). For scroll: specify a scrollable container to scroll (e.g. 'div.timeline'); if omitted, auto-detects the best scrollable element."),
            "text" to AgentToolParam("string", "Text to type (for type action)"),
            "coordinate_x" to AgentToolParam("integer", "X coordinate for click (alternative to selector)"),
            "coordinate_y" to AgentToolParam("integer", "Y coordinate for click (alternative to selector)"),
            "direction" to AgentToolParam("string", "Scroll direction", enumValues = listOf("up", "down")),
            "amount" to AgentToolParam("integer", "Scroll amount in pixels (default: 500)"),
            "script" to AgentToolParam("string", "JavaScript code to execute (for execute_js action). The script runs inside an async function wrapper — `await` and top-level `return` are both supported (e.g. `var r = await fetch(url); return await r.json()`)."),
            "user_agent" to AgentToolParam("string", "User agent profile to switch to", enumValues = listOf("desktop_chrome", "mobile_chrome")),
            "max_depth" to AgentToolParam("integer", "Maximum tree depth for get_backbone (default: 5)"),
            "scroll_count" to AgentToolParam("integer", "Number of scroll steps for scroll_and_collect (default: 10, max: 20). Each step scrolls by 'amount' pixels and waits for new content."),
            "item_selector" to AgentToolParam("string", "CSS selector for individual content items in scroll_and_collect (e.g. 'article', '[data-testid=\"tweet\"]'). If omitted, auto-detects repeated elements."),
            "tab_id" to AgentToolParam("integer", "Target tab ID (optional, defaults to your most recently used tab). Use list_tabs to see the tabs you may use; ids you did not receive from list_tabs/new_tab are rejected."),
            "keywords" to AgentToolParam("string", "Filter cookies by name (for get_cookies). A space-separated string or array of strings. With fuzzy=true (default), ALL keywords must appear in the cookie name (case-insensitive). With fuzzy=false, cookie name must exactly equal any one of the provided keywords (case-insensitive). Omit to return all cookies for the current site."),
            "fuzzy" to AgentToolParam("boolean", "Whether keyword matching is fuzzy (contains-all) or exact-any (for get_cookies, default: true)."),
            "cookies" to AgentToolParam("string", "For set_cookies: a JSON array of cookie objects to write. Pass it as a JSON array (a JSON-encoded string of the array is also accepted). Each object: {\"name\": str (required), \"value\": str (required), \"domain\": str (optional, defaults to current page host), \"path\": str (optional, defaults to \"/\"), \"secure\": bool (optional), \"http_only\": bool (optional — sets an HttpOnly cookie that JS cannot read/set), \"expires\": int (optional, Unix timestamp in seconds; omit for a session cookie)}. Field-name variants from common cookie exports are accepted: httpOnly (=http_only), expirationDate (=expires), sameSite, and case/camel variants — so you can paste cookies verbatim from browser extensions (EditThisCookie / Cookie-Editor) or Playwright/Puppeteer storage."),
            "timeout" to AgentToolParam("integer", "Timeout in seconds for wait_for_dom_stable (default: 10). The action polls every 0.5s and resolves when DOM mutation rate stabilizes."),
            "viewport_width" to AgentToolParam("integer", "Viewport width in CSS pixels for set_viewport (e.g. 1920). Required together with viewport_height unless reset=true."),
            "viewport_height" to AgentToolParam("integer", "Viewport height in CSS pixels for set_viewport (e.g. 1080). Required together with viewport_width unless reset=true."),
            "reset" to AgentToolParam("boolean", "For set_viewport: when true, clear the session-level viewport override and fall back to the global browser setting."),
            // [T-android-browser-full-page-schema] The capability was already
            // implemented end to end (BrowserActionInput parses `full_page`,
            // BrowserUseManager.screenshot stretches the WebView and caps at
            // MAX_FULL_PAGE_HEIGHT_PX) — it was simply never declared, so the
            // model had no way to ask for it. Wording adapted from iOS: the
            // mechanism differs (Android stretches the WebView's viewport
            // rather than resizing a WKWebView), the cap and the truncation
            // reporting are identical.
            "full_page" to AgentToolParam("boolean", "For screenshot: capture the entire scrollable page by temporarily stretching the browser viewport to document.documentElement.scrollHeight. Default false captures the visible viewport only. Capped at 32768px tall; when capped, the result text includes 'Truncated: true' and the original height, so you can scroll and capture the remainder separately."),
        ),
        required = listOf("tool_title", "action"),
        propertyOrdering = listOf("tool_title", "action", "tab_id", "url", "selector", "text", "coordinate_x", "coordinate_y", "direction", "amount", "scroll_count", "item_selector", "script", "user_agent", "max_depth", "keywords", "fuzzy", "cookies", "timeout", "viewport_width", "viewport_height", "reset", "full_page"),
    )

    // Aligned with iOS AIChatViewModel.swift:5059-5067
    private fun memoryWriteDefinition(): AgentToolDefinition = AgentToolDefinition(
        name = "memory_write",
        description = "Write a memory entry to today's daily log (YYYY-MM-DD.md). Memories persist across all sessions. " +
            "Each entry is prepended with a timestamp. " +
            "Save: user preferences, recurring patterns, key facts, project conventions, reusable knowledge. " +
            "Avoid saving passwords, API keys, tokens, or secrets unless the user explicitly confirms after being warned. " +
            "Keep entries concise and general-purpose. GLOBAL.md is writable but not through this tool; update it when the user asks.",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary of what this tool call does, shown to the user (e.g. 'Save user preference for Python', 'Note today's project context'). Use the same language as the user."),
            "content" to AgentToolParam("string", "The memory content to write. Use concise Markdown with a short heading (## Topic) and context about what was done/learned."),
        ),
        required = listOf("tool_title", "content"),
        propertyOrdering = listOf("tool_title", "content"),
    )

    // Aligned with iOS AIChatViewModel.swift:5069-5078
    private fun memoryGetDefinition(): AgentToolDefinition = AgentToolDefinition(
        name = "memory_get",
        description = "Retrieve memories from persistent storage. Supports keyword-based fuzzy search across memory files. " +
            "Returns matching lines with surrounding context. Use this to recall previous knowledge, user preferences, or past notes.",
        parameters = mapOf(
            "tool_title" to AgentToolParam("string", "A concise 5-10 word summary of what this tool call does, shown to the user (e.g. 'Recall user preferences', 'Search past notes'). Use the same language as the user."),
            "scope" to AgentToolParam("string", "Memory scope to search: 'daily' for daily logs only, 'all' for daily logs + GLOBAL.md.", enumValues = listOf("daily", "all")),
            "keywords" to AgentToolParam("string", "Space-separated keywords for fuzzy matching (e.g. 'python preference' or 'API key setup'). All keywords must appear in a line or its surrounding context for a match. Leave empty to return full memory files."),
        ),
        required = listOf("tool_title"),
        propertyOrdering = listOf("tool_title", "scope", "keywords"),
    )
}
