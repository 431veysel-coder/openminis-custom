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

    enum class Op {
        LIST, ADD, SET_MODEL, SET_RULES, PAUSE, RESUME, ARCHIVE, RESTORE,

        /**
         * [2026-12-12] **Ekibi alt ajan roster'ına çevir.**
         *
         * Kullanıcı: *"her ekip üyesi bir alt ajan demektir; lider hangi
         * kategorilere lazımsa o üyeyi çağırıp kullanabilsin."*
         * Bu işlem üyeleri `subagent_task(agent = …)` ile çağrılabilir hale
         * getirir: ad, açıklama (rol + yasak) ve talimat (kurallar) üretir.
         *
         * Neden `roster` adı: "spawn" yanlış olurdu — burada yeni bir süreç
         * başlamıyor, mevcut kadro modele görünür hale geliyor.
         */
        ROSTER,
    }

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
                description = "list | add | set_model | set_rules | pause | resume | archive | restore | roster",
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
            "roster" -> Op.ROSTER
            else -> return Parsed.Bad(
                "bilinmeyen işlem '${rawOp ?: "(boş)"}' — " +
                    "list/add/set_model/set_rules/pause/resume/archive/restore/roster",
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

    /** [g85] Çözücüler tek yerde: [MemberHealth]. Boş girdi burada null kalır. */
    fun evidence(raw: String?): EvidenceRule? =
        if (raw.isNullOrBlank()) null else MemberHealth.parseEvidence(raw)

    fun format(raw: String?): ReplyFormat? =
        if (raw.isNullOrBlank()) null else MemberHealth.parseFormat(raw)

    // ── Uygulama (saf) ──────────────────────────────────────────────────────

    /**
     * Komutu ekibe uygular. Aynı adla ikinci kez ekleme yapılmaz, olmayan üyeyi
     * değiştirmek hata döner — "sessizce hiçbir şey yapmamak" yok.
     */
    fun apply(command: Command, team: Team): Result {
        if (command.op == Op.LIST) return Result.Ok(team, list(team))

        if (command.op == Op.ADD) {
            val name = command.name ?: return Result.Failed("add için 'name' gerekli")
            if (team.members.any { it.name.equals(name, ignoreCase = true) }) {
                return Result.Failed("'$name' zaten var — adlar eşsiz olmalı (karne ada bağlı)")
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
                return Result.Failed("${it.field}: ${it.why}")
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
            return Result.Ok(
                team.copy(members = team.members + member),
                "'$name' eklendi (${member.modelId ?: "model atanmadı"}). " +
                    "Ekipte ${team.runMembers().size + 1} çalışan üye.",
            )
        }

        val m = find(team, command) ?: return missing(team, command)

        return when (command.op) {
            Op.SET_MODEL -> {
                val model = command.modelId
                    ?: return Result.Failed("set_model için 'model_id' gerekli")
                Result.Ok(
                    replace(team, m.copy(modelId = model, providerInstanceId = command.providerInstanceId)),
                    "${m.name}: model ${m.modelId ?: "(yok)"} → $model",
                )
            }

            Op.SET_RULES -> {
                val rules = command.rules
                    ?: return Result.Failed("set_rules için 'rules' gerekli")
                if (rules.size > MemberSpecs.MAX_RULES) {
                    return Result.Failed("en fazla ${MemberSpecs.MAX_RULES} kural")
                }
                if (rules.any { it.isBlank() }) return Result.Failed("boş kural satırı var")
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

            Op.PAUSE -> if (m.paused) {
                Result.Ok(team, "${m.name} zaten duraklatılmış")
            } else {
                Result.Ok(
                    replace(team, m.copy(paused = true)),
                    "${m.name} duraklatıldı — koşuya çıkmaz, ayarları korunur",
                )
            }

            Op.RESUME -> if (!m.paused) {
                Result.Ok(team, "${m.name} zaten çalışıyor")
            } else {
                Result.Ok(
                    replace(team, m.copy(paused = false)),
                    "${m.name} yeniden çalışıyor",
                )
            }

            Op.ARCHIVE -> Result.Ok(
                replace(team, m.copy(archived = true)),
                "${m.name} arşivlendi — karne/görev kayıtları silinmedi",
            )

            Op.RESTORE -> Result.Ok(
                replace(team, m.copy(archived = false)),
                "${m.name} kadroya döndü",
            )

            Op.LIST -> Result.Ok(team, list(team))
            Op.ROSTER -> {
                val c = TeamAgentBridge.toRoster(team)
                val govde = buildString {
                    append("Alt ajan roster'ı: ").append(c.agents.size).append(" üye\n")
                    c.agents.forEach { a ->
                        append("· ").append(a.name).append(" — ").append(a.description).append('\n')
                    }
                    if (c.dropped.isNotEmpty()) {
                        append("Giremeyen: ")
                        append(c.dropped.joinToString(", ") { "${it.member} (${it.why})" })
                    }
                }
                Result.Ok(team, govde)
            }
            Op.ADD -> Result.Failed("ulaşılamaz")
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
