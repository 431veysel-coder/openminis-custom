package com.openminis.app.agent.team

import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember

/**
 * [2026-12-06 · g80] **Ekip yönetimi sohbetten — `team_admin` aracı.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Hem bu ekibi yönetip hem de buradan sohbete seninle konuşabilmek."*
 *
 * ## Neden araç, ekran değil
 *
 * Ekip ekranı var; ama sohbet sürerken ekrana gitmek konuşmayı bırakmak demek.
 * Üstelik [MemberHealth] teşhisi ("bu üye cevap vermiyor, modeli değiştir")
 * ekranda elle uygulanana kadar kayboluyor. Araç, teşhis ile eylemi **aynı
 * turda** birleştirir.
 *
 * ## Kural: tek çağrı = tek üye, tek değişiklik
 *
 * "Hepsini birden sustur" gibi toplu komut yok. Sebep arşiv dersinin aynısı:
 * toplu bir hata, kullanıcının hangi üyeyi ne zaman kaybettiğini bilmesini
 * engeller. Her sonuç **ne olduğunu** yazar.
 *
 * ## Neden `apply` saf
 *
 * Android'siz test edilebilmeli. Diske yazma `TeamStore.save`'ta; buradaki nesne
 * yalnız yeni [Team] değeri üretir, yan etkisi yoktur.
 */
object TeamAdminTool {

    const val NAME = "team_admin"

    enum class Op { LIST, ADD, SET_MODEL, SET_RULES, PAUSE, RESUME, ARCHIVE, RESTORE }

    data class Command(
        val op: Op,
        val member: String? = null,
        val name: String? = null,
        val role: String? = null,
        val modelId: String? = null,
        val providerInstanceId: String? = null,
        val rules: List<String>? = null,
        val evidence: EvidenceRule? = null,
        val format: ReplyFormat? = null,
    )

    sealed class Parsed {
        data class Ok(val command: Command) : Parsed()
        data class Bad(val why: String) : Parsed()
    }

    sealed class Result {
        data class Ok(val team: Team, val message: String) : Result()
        data class Failed(val message: String) : Result()
    }

    fun definition(memberNames: List<String>): AgentToolDefinition = AgentToolDefinition(
        name = NAME,
        description = "Ekibi yönet: üye listele, ekle, model/rol/kural ata, duraklat, arşivle. " +
            "Üyeler: ${memberNames.joinToString(", ").ifBlank { "(ekip boş)" }}. " +
            "Her çağrı tek üyeyi değiştirir ve ne olduğunu söyler.",
        parameters = mapOf(
            "op" to AgentToolParam(
                type = "string",
                description = "list | add | set_model | set_rules | pause | resume | archive | restore",
            ),
            "member" to AgentToolParam(type = "string", description = "Hedef üye adı"),
            "name" to AgentToolParam(type = "string", description = "add için yeni üye adı"),
            "role" to AgentToolParam(type = "string", description = "Rol etiketi"),
            "model_id" to AgentToolParam(type = "string", description = "Model kimliği"),
            "provider_id" to AgentToolParam(type = "string", description = "Sağlayıcı örneği kimliği"),
            "rules" to AgentToolParam(
                type = "array",
                description = "Davranış kuralları (tek cümle, emir kipi); en fazla ${MemberSpecs.MAX_RULES}",
            ),
            "evidence" to AgentToolParam(
                type = "string",
                description = "Kanıt: none | file_line | command_output | number | source",
            ),
            "format" to AgentToolParam(type = "string", description = "Cevap biçimi: free | lines | json"),
        ),
        required = listOf("op"),
    )

    // ── Ayrıştırma ──────────────────────────────────────────────────────────

    fun parse(args: Map<String, Any?>): Parsed {
        val rawOp = args["op"]?.toString()?.trim()?.lowercase()
        val op = when (rawOp) {
            "list" -> Op.LIST
            "add" -> Op.ADD
            "set_model" -> Op.SET_MODEL
            "set_rules" -> Op.SET_RULES
            "pause" -> Op.PAUSE
            "resume" -> Op.RESUME
            "archive" -> Op.ARCHIVE
            "restore" -> Op.RESTORE
            else -> return Parsed.Bad(
                "bilinmeyen işlem '${rawOp ?: "(boş)"}' — " +
                    "list/add/set_model/set_rules/pause/resume/archive/restore",
            )
        }
        @Suppress("UNCHECKED_CAST")
        val rules = (args["rules"] as? List<Any?>)?.map { it?.toString().orEmpty() }
        return Parsed.Ok(
            Command(
                op = op,
                member = text(args["member"]),
                name = text(args["name"]),
                role = text(args["role"]),
                modelId = text(args["model_id"]),
                providerInstanceId = text(args["provider_id"]),
                rules = rules,
                evidence = evidence(args["evidence"]?.toString()),
                format = format(args["format"]?.toString()),
            ),
        )
    }

    private fun text(v: Any?): String? = v?.toString()?.trim()?.takeIf { it.isNotEmpty() }

    fun evidence(raw: String?): EvidenceRule? = when (raw?.trim()?.lowercase()?.replace('-', '_')) {
        null, "" -> null
        "none" -> EvidenceRule.None
        "file_line", "fileline" -> EvidenceRule.FileLine
        "command_output", "command" -> EvidenceRule.CommandOutput
        "number", "sayi", "sayı" -> EvidenceRule.Number
        "source", "kaynak" -> EvidenceRule.Source
        else -> null
    }

    fun format(raw: String?): ReplyFormat? = when (raw?.trim()?.lowercase()) {
        null, "" -> null
        "free", "serbest" -> ReplyFormat.Free
        "lines", "satir", "satır" -> ReplyFormat.Lines
        "json" -> ReplyFormat.Json
        else -> null
    }

    // ── Uygulama (saf) ──────────────────────────────────────────────────────

    /**
     * Komutu ekibe uygular. Aynı adla ikinci kez ekleme yapılmaz, olmayan üyeyi
     * değiştirmek hata döner — "sessizce hiçbir şey yapmamak" yok.
     */
    fun apply(command: Command, team: Team): Result = when (command.op) {
        when (command.op) {
            Op.LIST -> Result.Ok(team, list(team))

            Op.ADD -> {
                val name = command.name
                    ?: Result.Failed("add için 'name' gerekli")
                if (team.members.any { it.name.equals(name, ignoreCase = true) }) {
                    Result.Failed("'$name' zaten var — adlar eşsiz olmalı (karne ada bağlı)")
                }
                val spec = MemberSpec(
                    name = name,
                    role = command.role.orEmpty(),
                    rules = command.rules.orEmpty(),
                    evidence = command.evidence ?: EvidenceRule.None,
                    format = command.format ?: ReplyFormat.Free,
                    providerInstanceId = command.providerInstanceId,
                    modelId = command.modelId,
                )
                (MemberSpecs.check(spec) as? SpecCheck.Problem)?.let {
                    Result.Failed("${it.field}: ${it.why}")
                }
                val member = TeamMember(
                    name = name,
                    role = spec.role,
                    providerInstanceId = spec.providerInstanceId,
                    modelId = spec.modelId,
                    rules = spec.rules,
                    evidence = spec.evidence.name,
                    replyFormat = spec.format.name,
                )
                Result.Ok(
                    team.copy(members = team.members + member),
                    "'$name' eklendi (${member.modelId ?: "model atanmadı"}). " +
                        "Ekipte ${team.runMembers().size + 1} çalışan üye.",
                )
            }

            Op.SET_MODEL -> {
                val m = find(team, command) ?: missing(team, command)
                val model = command.modelId
                    ?: Result.Failed("set_model için 'model_id' gerekli")
                Result.Ok(
                    replace(team, m.copy(modelId = model, providerInstanceId = command.providerInstanceId)),
                    "${m.name}: model ${m.modelId ?: "(yok)"} → $model",
                )
            }

            Op.SET_RULES -> {
                val m = find(team, command)
                val rules = command.rules
                when {
                    m == null -> missing(team, command)
                    rules == null -> Result.Failed("set_rules için 'rules' gerekli")
                    rules.size > MemberSpecs.MAX_RULES ->
                        Result.Failed("en fazla ${MemberSpecs.MAX_RULES} kural")
                    rules.any { it.isBlank() } -> Result.Failed("boş kural satırı var")
                    else -> {
                        var updated = m.copy(rules = rules)
                        command.evidence?.let { updated = updated.copy(evidence = it.name) }
                        command.format?.let { updated = updated.copy(replyFormat = it.name) }
                        Result.Ok(
                            replace(team, updated),
                            "${m.name}: ${rules.size} kural" +
                                (command.evidence?.let { ", kanıt ${it.name}" } ?: "") +
                                (command.format?.let { ", biçim ${it.name}" } ?: ""),
                        )
                    }
                }
            }

            Op.PAUSE -> {
                val m = find(team, command)
                when {
                    m == null -> missing(team, command)
                    m.paused -> Result.Ok(team, "${m.name} zaten duraklatılmış")
                    else -> Result.Ok(
                        replace(team, m.copy(paused = true)),
                        "${m.name} duraklatıldı — koşuya çıkmaz, ayarları korunur",
                    )
                }
            }

            Op.RESUME -> {
                val m = find(team, command)
                when {
                    m == null -> missing(team, command)
                    !m.paused -> Result.Ok(team, "${m.name} zaten çalışıyor")
                    else -> Result.Ok(
                        replace(team, m.copy(paused = false)),
                        "${m.name} yeniden çalışıyor",
                    )
                }
            }

            Op.ARCHIVE -> {
                val m = find(team, command) ?: missing(team, command)
                Result.Ok(
                    replace(team, m.copy(archived = true)),
                    "${m.name} arşivlendi — karne/görev kayıtları silinmedi",
                )
            }

            Op.RESTORE -> {
                val m = find(team, command) ?: missing(team, command)
                Result.Ok(
                    replace(team, m.copy(archived = false)),
                    "${m.name} kadroya döndü",
                )
            }
        }
    }


    private fun find(team: Team, c: Command): TeamMember? {
        val name = c.member ?: return null
        return team.members.firstOrNull { it.name.equals(name, ignoreCase = true) }
    }

    private fun missing(team: Team, c: Command): Result.Failed {
        val names = team.members.joinToString(", ") { it.name }
        return Result.Failed("'${c.member}' bulunamadı. Üyeler: ${names.ifBlank { "(boş)" }}")
    }

    private fun replace(team: Team, member: TeamMember): Team =
        team.copy(members = team.members.map { if (it.name == member.name) member else it })

    /** `list` çıktısı: her üye tek satır — ad, rol, model, durum. */
    fun list(team: Team): String = buildString {
        append("Ekip '").append(team.name).append("' — ")
        append(team.runMembers().size).append("/").append(team.members.size).append(" çalışıyor\n")
        team.members.forEach { m ->
            append("· ").append(m.name)
            if (m.role.isNotBlank()) append(" (").append(m.role).append(")")
            append(" — model: ").append(m.modelId ?: "ATANMADI")
            if (m.paused) append(" · duraklatılmış")
            if (m.archived) append(" · arşiv")
            append('\n')
        }
    }
}
