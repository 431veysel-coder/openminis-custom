// ============================================================================
//  OpenMinis City — Uygulama köprü katmanı (kaynak adaptörleri)
//  Kural: şehrin verisi UYDURULMAZ; uygulamanın gerçek depolarından okunur:
//    · TeamStore (teams klasörü, JSON) → city Team + Citizen
//    · ProviderConfig (Room/DB)      → ProviderBoard (Seat = "{instanceId}/{modelId}")
//    · TaskStore (task-boards klasörü, JSON) → WorkItem
//    · AppSettingsSource (prefs)     → CityV5 ayar haritası
//  Saf dönüşümler burada (Context'siz test edilebilir); disk okuma CityAppState'te.
// ============================================================================
package com.openminis.app.city

import com.openminis.app.agent.team.TaskBoard
import com.openminis.app.agent.team.TaskPriority
import com.openminis.app.agent.team.TaskState
import com.openminis.app.agent.team.TeamRoles
import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.model.ProviderType
import com.openminis.app.data.team.Team as AppTeam
import com.openminis.app.data.team.TeamMember as AppTeamMember

object AppTeamSource {

    /** Uygulama rol anahtarı ("engineer") → şehir rolü kimliği ("role-engineer"). */
    fun roleIdOf(key: String): RoleId = RoleId("role-" + slug(key.ifBlank { "general" }))

    /** Uygulama rol anahtarı → şehir becerisi kimliği. */
    fun skillIdOf(key: String): SkillId = SkillId("skill-" + slug(key.ifBlank { "general" }))

    /**
     * Şehir takımı kimliği: uygulamadaki takım id'si korunur (`team-<appId>`).
     * Aynı takım iki kaynakta iki farklı kimlik almaz.
     */
    fun teamIdOf(appTeamId: String): TeamId = TeamId("team-$appTeamId")

    /** Üye adından kararlı vatandaş kimliği (aynı takım + ad → aynı kimlik). */
    fun citizenIdOf(teamId: String, memberName: String): CitizenId =
        CitizenId("cit-" + teamId + "-" + slug(memberName))

    private fun slug(text: String): String =
        text.trim().lowercase()
            .map { if (it.isLetterOrDigit()) it else '-' }
            .joinToString("").replace(Regex("-+"), "-").trim('-').ifBlank { "x" }

    private fun familyOf(categoryKey: String): RoleFamily = when (categoryKey) {
        "kod" -> RoleFamily.ENGINEERING
        "tasarim" -> RoleFamily.DESIGN
        "veri", "arastirma" -> RoleFamily.DATA
        "guvenlik" -> RoleFamily.SECURITY
        "urun" -> RoleFamily.GOVERNANCE
        "yazi" -> RoleFamily.CONTENT
        else -> RoleFamily.OPERATIONS
    }

    private fun skillCategoryOf(categoryKey: String): SkillCategory = when (categoryKey) {
        "kod" -> SkillCategory.ENGINEERING
        "tasarim" -> SkillCategory.DESIGN
        "veri", "arastirma" -> SkillCategory.DATA
        "guvenlik" -> SkillCategory.SECURITY
        "urun" -> SkillCategory.GOVERNANCE
        "yazi" -> SkillCategory.CONTENT
        else -> SkillCategory.OPERATIONS
    }

    /**
     * Uygulamanın gerçek ekiplerinden şehir kataloğu: şehrin HARİTASI korunur
     * (`base.map`), rol/beceri/ekip planı TeamStore'dan gelir. Uydurma rol yok.
     */
    fun catalog(base: Catalog, teams: List<AppTeam>): Catalog {
        val roles = LinkedHashMap<RoleId, Role>()
        val skills = LinkedHashMap<SkillId, Skill>()
        val categoryOfKey = HashMap<String, String>()
        TeamRoles.categories.forEach { cat -> cat.roles.forEach { r -> categoryOfKey[r.key] = cat.key } }
        // 1) TeamRoles kataloğu — roller + her rol için bir beceri
        TeamRoles.all.forEach { r ->
            val cat = categoryOfKey[r.key] ?: "diger"
            val rid = roleIdOf(r.key)
            val sid = skillIdOf(r.key)
            if (sid !in skills) skills[sid] = Skill(sid, r.label, skillCategoryOf(cat))
            roles.getOrPut(rid) {
                Role(
                    id = rid, name = r.label, family = familyOf(cat),
                    seniority = Seniority.MID, maxParallelTasks = 2,
                    mustHaveSkills = setOf(sid),
                )
            }
        }
        // 2) Ekiplerde geçen ama katalogda olmayan serbest rol metinleri → kendi rolü
        teams.forEach { t ->
            t.runMembers().forEach { m ->
                val key = m.role.trim().ifBlank { "general" }
                val rid = roleIdOf(key)
                if (rid !in roles) {
                    val sid = skillIdOf(key)
                    if (sid !in skills) skills[sid] = Skill(sid, key, SkillCategory.OPERATIONS)
                    roles[rid] = Role(rid, key, RoleFamily.OPERATIONS, Seniority.MID, maxParallelTasks = 2, mustHaveSkills = setOf(sid))
                }
            }
        }
        // 3) Ekip planları — mahalleler sırayla dağıtılır (haritadaki gerçek mahalleler)
        val districts = base.map.districts.keys.toList()
        val plans = teams.mapIndexed { i, t ->
            val district = districts[i % districts.size.coerceAtLeast(1)]
            val runMembers = t.runMembers()
            val leaderRole = roleIdOf(runMembers.firstOrNull()?.role ?: "general")
            val memberRoles = runMembers.drop(1).map { roleIdOf(it.role) }
            val skillsOfTeam = runMembers.map { skillIdOf(it.role) }.toSet()
            TeamPlan(
                name = t.name,
                purpose = "TeamStore:${t.id} (${t.mode.name})",
                district = district,
                leader = leaderRole,
                members = memberRoles,
                skills = skillsOfTeam,
                mcps = emptySet(),
                models = t.orchestratorModelId?.let { mapOf(ModelPurpose.REASONING to ModelId(it)) } ?: emptyMap(),
                budget = Budget.TASK,
            )
        }
        return Catalog(map = base.map, roles = roles, skills = skills, mcp = base.mcp, teams = plans)
    }

    /**
     * Gerçek ekiplerden ilk şehir durumu: her uygulama üyesi bir vatandaştır.
     * Üye adı, rolü, modeli korunur; takım iki yerde iki kez yazılmaz.
     */
    fun buildState(catalog: Catalog, teams: List<AppTeam>, boards: Map<String, TaskBoard> = emptyMap()): CityState {
        val citizens = LinkedHashMap<CitizenId, Citizen>()
        val cityTeams = LinkedHashMap<TeamId, Team>()
        val districts = catalog.map.districts.keys.toList()

        teams.forEachIndexed { i, t ->
            val tid = teamIdOf(t.id)
            val district = districts[i % districts.size.coerceAtLeast(1)]
            val roomsInDistrict = catalog.map.roomsInDistrict(district)
                .sortedBy { it.type.ordinal }
            val homeRoom = roomsInDistrict.firstOrNull { it.type == RoomType.BEDROOM }?.id
                ?: roomsInDistrict.firstOrNull { it.type == RoomType.WORKSTATION }?.id
                ?: catalog.map.rooms.keys.first()
            val runMembers = t.runMembers()
            val ids = LinkedHashSet<CitizenId>()
            runMembers.forEach { m ->
                val cid = citizenIdOf(t.id, m.name)
                val roleId = roleIdOf(m.role.ifBlank { "general" })
                val skillId = skillIdOf(m.role.ifBlank { "general" })
                citizens[cid] = Citizen(
                    id = cid, name = m.name, kind = CitizenKind.WORKER, roleId = roleId,
                    homeDistrict = district, homeRoom = homeRoom, room = homeRoom,
                    status = CitizenStatus.ACTIVE,
                    skills = mapOf(skillId to SkillHolding(skillId, SkillLevel.PROFICIENT, certified = true)),
                    teamId = tid,
                )
                ids += cid
            }
            val leader = ids.firstOrNull()
            cityTeams[tid] = Team(
                id = tid, name = t.name,
                purpose = "TeamStore:${t.id} (${t.mode.name})",
                districtId = district,
                hqRoom = catalog.map.districts[district]?.centerRoom ?: homeRoom,
                leaderId = leader,
                memberIds = ids,
                skills = runMembers.map { skillIdOf(it.role.ifBlank { "general" }) }.toSet(),
                mcpServers = emptySet(),
                models = t.orchestratorModelId?.let { mapOf(ModelPurpose.REASONING to ModelId(it)) } ?: emptyMap(),
                budget = Budget.TASK,
                status = TeamStatus.ACTIVE,
            )
        }

        val work = LinkedHashMap<TaskId, WorkItem>()
        boards.forEach { (appTeamId, board) ->
            val tid = teamIdOf(appTeamId)
            board.tasks.forEach { task ->
                val owner = citizens.values.firstOrNull { it.teamId == tid && it.name == task.owner }?.id
                work[TaskId(task.id)] = WorkItem(
                    id = TaskId(task.id), title = task.title,
                    state = when (task.state) {
                        TaskState.OPEN -> WorkState.QUEUED
                        TaskState.DOING -> WorkState.IN_PROGRESS
                        TaskState.DONE -> WorkState.DONE
                        TaskState.DROPPED -> WorkState.BLOCKED
                    },
                    teamId = tid, citizenId = owner, skill = null,
                    priority = when (task.priority) {
                        TaskPriority.CRITICAL -> Priority.CRITICAL
                        TaskPriority.HIGH -> Priority.HIGH
                        TaskPriority.NORMAL -> Priority.NORMAL
                        TaskPriority.LOW -> Priority.LOW
                        TaskPriority.BACKGROUND -> Priority.LOW
                    },
                    note = "TaskStore:${task.id}",
                    dependsOn = task.dependsOn.map { TaskId(it) }.toSet(),
                )
            }
        }

        return CityState(
            map = catalog.map,
            citizens = citizens,
            teams = cityTeams,
            work = work,
            mcpHealthy = catalog.mcp.mapValues { it.value.healthy },
        )
    }
}

object AppProviderSource {

    fun kindOf(p: ProviderType): ProviderKind = when (p) {
        ProviderType.anthropic -> ProviderKind.ANTHROPIC
        ProviderType.gemini -> ProviderKind.GEMINI
        ProviderType.openAI, ProviderType.openAIResponses -> ProviderKind.OPENAI
        ProviderType.openRouter -> ProviderKind.OPENROUTER
        ProviderType.githubCopilot -> ProviderKind.GITHUB_MODELS
        else -> ProviderKind.OTHER
    }

    private fun capabilitiesOf(model: LLMModel): Set<ModelCapability> {
        val out = LinkedHashSet<ModelCapability>()
        if (model.supportsReasoning == true) out += ModelCapability.REASONING
        if (model.inputModalities?.any { it.equals("image", true) } == true) out += ModelCapability.VISION
        if ((model.contextWindow ?: 0) >= 100_000) out += ModelCapability.LONG_CONTEXT
        return out
    }

    /**
     * ProviderConfig → ProviderBoard.
     * Koltuk = "{instanceId}/{modelId}" (uygulamanın kendi anahtarı); aynı model
     * iki hesapta iki ayrı koltuktur. Model kartı id'si yalnız bir sağlayıcıda
     * benzersizse sade id, çakışırsa "<provider>/<id>" olur.
     */
    fun board(cfg: ProviderConfig): ProviderBoard {
        val accounts = cfg.instances.map { inst ->
            ProviderAccount(
                id = inst.id, provider = kindOf(inst.providerType),
                label = inst.label.ifBlank { inst.providerType.displayName },
                envVar = "",               // anahtar EncryptedSharedPreferences'te; ad yok
                enabled = inst.isEnabled,
            )
        }
        val usedIds = HashSet<String>()
        val cards = mutableListOf<ModelCard>()
        val entryInstance = HashMap<String, String>()
        cfg.modelEntries.filter { !it.isHidden }.forEach { e ->
            val inst = cfg.instances.firstOrNull { it.id == e.providerInstanceId } ?: return@forEach
            val base = e.baseModel
            var id = base.id
            if (id in usedIds) id = "${inst.providerType.name.lowercase()}/$id"
            var n = 2
            while (id in usedIds) { id = "${inst.providerType.name.lowercase()}/${base.id}#$n"; n++ }
            usedIds += id
            entryInstance["${e.providerInstanceId}|${base.id}"] = id
            cards += ModelCard(
                id = ModelId(id), provider = kindOf(inst.providerType),
                name = base.displayName.ifBlank { base.id },
                capabilities = capabilitiesOf(base),
                contextWindow = base.contextWindow,
                inputMicroUsdPerMToken = null, outputMicroUsdPerMToken = null,
                freeTier = Tier.UNKNOWN, healthy = null, source = null,
            )
        }
        val selected = LinkedHashSet<Seat>()
        cfg.modelEntries.filter { !it.isHidden }.forEach { e ->
            val inst = cfg.instances.firstOrNull { it.id == e.providerInstanceId } ?: return@forEach
            if (!inst.isEnabled) return@forEach
            val mid = entryInstance["${e.providerInstanceId}|${e.baseModel.id}"] ?: return@forEach
            selected += Seat(inst.id, ModelId(mid))
        }
        return ProviderBoard(models = cards.distinctBy { it.id }, accounts = accounts, selected = selected)
    }

    /** Üye atamalarını şehir vatandaşlarına bağlar: (instanceId, modelId) → Seat. */
    fun assignments(teams: List<AppTeam>, board: ProviderBoard): Map<CitizenId, Set<Seat>> {
        val out = HashMap<CitizenId, MutableSet<Seat>>()
        teams.forEach { t ->
            t.runMembers().forEach { m: AppTeamMember ->
                val inst = m.providerInstanceId ?: return@forEach
                val modelId = m.modelId ?: return@forEach
                // aynı (instance, model) koltuk: seat listesinde bulunur (provider ekiyle de dene)
                val seat = board.selected.firstOrNull { it.accountId == inst && it.modelId.value == modelId }
                    ?: board.selected.firstOrNull { it.accountId == inst && it.modelId.value.endsWith("/$modelId") }
                    ?: return@forEach
                out.getOrPut(AppTeamSource.citizenIdOf(t.id, m.name)) { LinkedHashSet() } += seat
            }
        }
        return out
    }
}

object AppTaskSource {

    /** TaskBoard → WorkItem (saf). dependsOn gerçek bağımlılık grafiği olarak korunur. */
    fun workItems(appTeamId: String, board: TaskBoard): List<WorkItem> = board.tasks.map { task ->
        WorkItem(
            id = TaskId(task.id), title = task.title,
            state = when (task.state) {
                TaskState.OPEN -> WorkState.QUEUED
                TaskState.DOING -> WorkState.IN_PROGRESS
                TaskState.DONE -> WorkState.DONE
                TaskState.DROPPED -> WorkState.BLOCKED
            },
            teamId = AppTeamSource.teamIdOf(appTeamId),
            citizenId = task.owner.takeIf { it.isNotBlank() && it != "user" }
                ?.let { AppTeamSource.citizenIdOf(appTeamId, it) },
            priority = when (task.priority) {
                TaskPriority.CRITICAL -> Priority.CRITICAL
                TaskPriority.HIGH -> Priority.HIGH
                TaskPriority.NORMAL -> Priority.NORMAL
                TaskPriority.LOW, TaskPriority.BACKGROUND -> Priority.LOW
            },
            note = "TaskStore:${task.id}",
            dependsOn = task.dependsOn.map { TaskId(it) }.toSet(),
        )
    }
}
