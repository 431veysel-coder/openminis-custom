package com.openminis.app.data.team

import android.content.Context
import com.openminis.app.logging.AppLogger
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * [MINIS-OZEL 11.4] A team of agents the orchestrator can delegate to.
 *
 * Storage is one JSON file per team under `filesDir/teams/<id>.json`, NOT a
 * Room table: team definitions change rarely, are read whole, and never need a
 * query. Keeping them out of Room also keeps this first slice additive — no
 * schema version bump, no migration, nothing that can fail an upgrade in the
 * field.
 *
 * The fields are already the ones the run loop needs (S2): a name, the
 * orchestrator's model, and members that each carry their own model, role
 * prompt, tool allowlist and scope. An empty `tools` list means "inherit the
 * default belt" rather than "no tools" — denying every tool by accident is a
 * far worse failure than granting the default.
 */
data class TeamMember(
    val name: String,
    val role: String = "",
    val providerInstanceId: String? = null,
    val modelId: String? = null,
    /** Empty = inherit the session's tool belt. */
    val tools: List<String> = emptyList(),
    /** "open" | "read_only" | "workspace" — see AgentScope. Empty = inherit. */
    val scope: String = "",
    /**
     * [EYS · §22.1] **Arşiv** — üye silinmez, koşuya çıkmaz.
     *
     * Neden silmek yerine bayrak: bir üyenin geçmişi (karne, görevler, token
     * tüketimi) adına bağlı yaşıyor. Üyeyi silmek o satırları "sahipsiz" hâle
     * getirir ve rapor sessizce eksilir. Arşiv, üyeyi kadrodan çıkarır ama
     * kayıtları yerinde bırakır — geri alınabilir tek işlem.
     */
    val archived: Boolean = false,
    /**
     * [2026-12-06 · g80] Davranış kuralları — tek cümle, emir kipi.
     *
     * Üyede kural yoksa `MemberSpec.promptBlock()` bunu "tanımlı değil" diye
     * yazar; sessiz kalmaz.
     */
    val rules: List<String> = emptyList(),
    /** [g80] Kanıt kuralı — `EvidenceRule.name`. Boş = istenmiyor. */
    val evidence: String = "",
    /** [g80] Cevap biçimi — `ReplyFormat.name`. Boş = serbest. */
    val replyFormat: String = "",
    /**
     * [g80] Duraklatıldı — kadroda kalır, koşuya çıkmaz.
     *
     * `archived`tan farkı: arşiv "kadrodan çıktı", duraklatma "şimdilik
     * çalışmıyor". İkisi ayrı çünkü bir üyeyi bir tur atlatmak için arşivlemek
     * karne geçmişini "sahipsiz" bırakır.
     */
    val paused: Boolean = false,
    /**
     * [p22 · 2026-12-11] **Karşıt üyeler** — bu üyenin çıktısını özellikle
     * çürütecek üyelerin adları.
     *
     * Neden rol yetmiyor: `critic`/`adversary` *ne yaptığını* söyler, *kime
     * karşı* olduğunu söylemez. Konseyde herkes herkesi eleştirince hiçbir
     * iddia sistemli sınanmıyor. Burada ad yazılınca çekişme hedefli olur.
     * Kurallar (kendine karşıtlık yok, kadroda var olmalı, tek yönlü uyarısı)
     * [com.openminis.app.agent.team.Rivalry] içinde — saf ve testli.
     */
    val rivals: List<String> = emptyList(),
)

/**
 * [MINIS-OZEL 11.5 · 37060] How a team works, as a saved choice.
 *
 * Three modes, not a settings grid, because the user's question is one
 * question: *do I want an object made, a comparison, or a decision?*
 *
 *  - [HANDOFF] — the 11.4 loop: an orchestrator plans, hands single steps to
 *    members, verifies. Best when the deliverable is an artefact (a file, a
 *    fix, a build).
 *  - [FANOUT] — the same task to every member, independently, results side by
 *    side, no conversation. Best for "what do the models each say".
 *  - [COUNCIL] — the debate: independent positions, canonical claims, argument
 *    rounds, one synthesised answer with dissent preserved.
 *
 * [HANDOFF] is the default so an existing saved team keeps its exact behaviour
 * after the update — a team that suddenly started debating would spend ten
 * times the tokens without being asked.
 */
enum class TeamMode(val wire: String) {
    HANDOFF("handoff"),
    FANOUT("fanout"),
    COUNCIL("council"),
    ;

    companion object {
        fun parse(raw: String?): TeamMode =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: HANDOFF
    }
}

/**
 * Role assignment for a specific topic/category.
 * Allows the same role (e.g. "researcher") to be assigned to multiple members
 * for different topics.
 */
data class RoleAssignment(
    /** Topic/category this role applies to (e.g. "code", "research", "review", "general"). */
    val topic: String,
    /** Role key (e.g. "researcher", "critic", "implementer", "architect"). */
    val role: String,
    /** Member names assigned this role for this topic. */
    val members: List<String> = emptyList(),
)

data class Team(
    val id: String,
    val name: String,
    val orchestratorProviderInstanceId: String? = null,
    val orchestratorModelId: String? = null,
    /**
     * [p21 · 2026-12-11] **İkinci ortak** — `null` = tek ortak (bugünkü
     * davranış, hiçbir ekibi bozmaz).
     *
     * Kullanıcının tarifi: "lider tek başına yetişmiyor; ikinci bir ortak
     * lazım; ikisi görevleri denetlemeli ve aralarında bölüşmeli."
     *
     * Tanımlıysa: planı Lider yazar, Ortak **denetler** (gerekçeli veto
     * hakkı), yürütmede adımlar iki ortak arasında dengeli dağıtılır
     * ([com.openminis.app.agent.team.CoLeaders]).
     */
    val coOrchestratorProviderInstanceId: String? = null,
    val coOrchestratorModelId: String? = null,
    val members: List<TeamMember> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
    /** [37060] Defaults to the pre-existing behaviour. */
    val mode: TeamMode = TeamMode.HANDOFF,
    /**
     * [37060] Language the council must write its report in. Null = follow the
     * device. A council of five models writing in five languages produces a
     * report nobody can read, so this is a team property, not per member.
     */
    val language: String? = null,
    /**
     * [2026-12-05] **Eşzamanlı üye sayısı** — `null` = cihaz karar verir
     * (mevcut davranış, hiçbir ekibi bozmaz).
     *
     * Neden ekip özelliği: kaç modelin aynı anda konuşacağı, "bu ekip ne kadar
     * hızlı yürür" sorusunun cevabı. Bugün `CouncilPolicy` bunu cihaz RAM'ine,
     * ağ tipine ve ısıya göre seçiyor; kullanıcı Wi-Fi'ta 4 yerine 3 görünce
     * "ekip bozuk" sanıyordu. Değer **kullanıcı kararı** olarak saklanır ama
     * sessizce büyümez: sert tavan [TeamRoles.HARD_MAX_PARALLEL] (akış yuvası
     * sayısı) ve aşılırsa koşu ön uyarısı bunu söyler.
     */
    val waveSize: Int? = null,
    /**
     * [2026-12-05] **Maksimum tur sayısı** — `null` = cihaz karar verir.
     * Ekip başına ayarlanır; cihaz politikası (ör. 3 tur) varsayılan kalır.
     */
    val maxRounds: Int? = null,
    /**
     * [2026-12-05] **Ekip kuralları** — ekibin her üyesine aynen verilen maddeler.
     *
     * Neden serbest metin değil de madde listesi: kural, modelin uyup
     * uymadığının okunabildiği tek biçimdir. Tek paragraf yazınca hem modelin
     * hangi cümleye uyduğu belirsizleşir hem de kullanıcı ne yazdığını
     * hatırlayamaz. İlk kural her zaman dil kuralıdır (bkz. [defaultRules]).
     */
    val rules: List<String> = emptyList(),
    /**
     * [2026-12-05] **Rol atamaları konu/kategori başına**.
     * Aynı rol (ör. "researcher") birden çok üyeye farklı konularda verilebilir.
     * Boş = eski tek rol/üyeye (`TeamMember.role`) geriye dönük uyumluluk.
     */
    val roleAssignments: List<RoleAssignment> = emptyList(),
) {
    /**
     * [EYS · §5.1] Koşuya çıkan kadro — arşivdekiler hariç.
     *
     * Tek okuma noktası: koşu, ön kontrol, eşzamanlılık hesabı ve arayüz aynı
     * listeyi görmezse "24 üye" ile "22 üye" iki ayrı yerde yazılır.
     */
    fun runMembers(): List<TeamMember> = members.filter { !it.archived && !it.paused }

    /** Kayıtlı kural yoksa uygulanacak varsayılanlar. */
    fun effectiveRules(): List<String> =
        if (rules.isNotEmpty()) rules else defaultRules

    companion object {
        /**
         * [2026-12-05] **Dil kuralı koda gömülü, ayara bırakılmadı.**
         *
         * Ölçülen sorun: "Türkçe konuştuğumuz için Türkçe cevap verecek" bir
         * *rica* olarak istemde geçiyordu; altı modelin altısı da kendi
         * dilinde yazabiliyordu ve rapor okunamaz hâle geliyordu. Kural artık
         * ekip tanımının parçası ve istemde **ilk madde** olarak gidiyor.
         */
        val defaultRules: List<String> = listOf(
            "Türkçe konuş ve Türkçe yaz. Diğer üyelerle iletişim de Türkçe olur.",
            "Bulgunu dosya:satır ile kanıtla; kanıtlayamadığını \"ölçülemedi\" diye yaz.",
            "Kod değiştirme; yalnız oku ve raporla.",
        )

        /** Mirrors the reference designs: below 2 there is nothing to coordinate. */
        const val MIN_MEMBERS = 2
        /**
         * [F6 · 2026-11-30] 8 → **24**. "100 ajan" hedefi iptal edildi
         * (maliyet doğrusal, fayda 20'den sonra düz); makul tavan 24.
         * Sınır **kotta** olmalı, niyette değil: ileride açmak tek sabit.
         */
        const val MAX_MEMBERS = 24
        const val MAX_NAME_CHARS = 60
        const val MAX_ROLE_CHARS = 200
        /** Team-specific wave size cap (process-wide MAX_CONCURRENT is 6, one reserved). */
        /**
         * [2026-12-05] Eşzamanlı üye tavanı — **tek kaynak**
         * [com.openminis.app.agent.team.TeamRoles.HARD_MAX_PARALLEL].
         * Burada ikinci bir sabit yazmak, iki cevap üretir.
         */
        /**
         * [2026-12-14] `const` DEĞİL: dalga tavanı kullanıcının eşzamanlılık
         * ayarından türer ([TeamRoles.effectiveMaxParallel]). Sabit kalsaydı
         * ayar ekranda değişir, burada değişmezdi — "12 yuvaya çıkardım ama
         * ekip hâlâ 5'te" çelişkisi.
         */
        val MAX_WAVE_SIZE: Int get() = com.openminis.app.agent.team.TeamRoles.effectiveMaxParallel()
        const val MAX_ROUNDS = 20
    }
}

/**
 * Reads and writes [Team] definitions. Every method is failure-tolerant by
 * design: a corrupt or half-written file is skipped, never thrown, because a
 * broken team must not be able to make the Ekip screen unusable.
 */
object TeamStore {
    private const val TAG = "TeamStore"
    private const val DIR = "teams"

    fun directory(context: Context): File = File(context.filesDir, DIR)

    private fun fileFor(context: Context, id: String): File = File(directory(context), "$id.json")

    /** Newest first, corrupt files skipped. */
    fun list(context: Context): List<Team> {
        val dir = directory(context)
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".json") } ?: return emptyList()
        return files.mapNotNull { f ->
            runCatching { parse(f.readText()) }
                .onFailure { AppLogger.info(TAG, "skip unreadable team file ${f.name}: ${it.message}") }
                .getOrNull()
        }.sortedByDescending { it.createdAt }
    }

    fun get(context: Context, id: String): Team? =
        runCatching { parse(fileFor(context, id).readText()) }.getOrNull()

    /** Writes atomically: temp file, then rename, so a crash cannot truncate. */
    fun save(context: Context, team: Team): Team {
        val normalized = team.copy(
            name = team.name.trim().take(Team.MAX_NAME_CHARS).ifBlank { "Ekip" },
            // [F6] Sessiz kırpma YOK: 25. üye düşürülüyorsa sebebi loglanır.
            // `take()` tek başına kullanıcıya "ekibim küçüldü" der ve nedenini
            // söylemezdi.
            members = team.members.take(Team.MAX_MEMBERS).also { kept ->
                if (kept.size < team.members.size) {
                    AppLogger.info(
                        TAG,
                        "team ${team.id}: ${team.members.size} members truncated to " +
                            "${kept.size} (cap ${Team.MAX_MEMBERS})",
                    )
                }
            },
        )
        val dir = directory(context)
        if (!dir.exists()) dir.mkdirs()
        val target = fileFor(context, normalized.id)
        val tmp = File(dir, "${normalized.id}.json.tmp")
        tmp.writeText(serialize(normalized))
        if (target.exists()) target.delete()
        tmp.renameTo(target)
        return normalized
    }

    fun create(context: Context, name: String): Team =
        save(context, Team(id = UUID.randomUUID().toString(), name = name))

    fun delete(context: Context, id: String) {
        fileFor(context, id).delete()
    }

    /**
     * [EYS · §22.1] **Ekip çoğaltma.**
     *
     * Kopya ayrı bir kimlik taşır: iki ekip aynı id ile yaşarsa üye çalışma
     * alanları (`sp_<run8>_...`) ve görev panoları aynı dosyaya yazar. Üyeler
     * kopyalanır (aynı ad/rol/model/araç); pano **kopyalanmaz** — yeni ekip
     * boş panoyla doğar, çünkü eski panonun görevleri eski ekibin geçmişidir.
     */
    fun duplicate(context: Context, id: String): Team? {
        val source = get(context, id) ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = uniqueName(
                wanted = "${source.name} ${copySuffix()}",
                taken = list(context).map { it.name },
            ),
            createdAt = System.currentTimeMillis(),
        )
        return save(context, copy)
    }

    /** Yeni ad adayı: `ad (kopya)`, doluysa `ad (kopya 2)`, `ad (kopya 3)`… */
    fun uniqueName(wanted: String, taken: Collection<String>): String {
        val used = taken.map { it.trim().lowercase() }.toSet()
        if (wanted.lowercase() !in used) return wanted.take(Team.MAX_NAME_CHARS)
        var n = 2
        while (true) {
            val candidate = "$wanted $n".take(Team.MAX_NAME_CHARS)
            if (candidate.lowercase() !in used) return candidate
            n++
            if (n > 999) return "$wanted ${System.currentTimeMillis() % 1000}".take(Team.MAX_NAME_CHARS)
        }
    }

    /**
     * [EYS · §22.1] **Üye çoğaltma** — aynı kadro içinde.
     *
     * Ad eşsiz olmak zorunda: defter ve karne üyeyi **ada** göre eşliyor
     * (`assign work by name`). Aynı ad iki üye, iki farklı üyenin jetonlarını
     * tek satırda toplar ve kimse fark etmez. Bu yüzden çoğaltma adı üretir.
     */
    fun duplicateMember(member: TeamMember, existing: List<TeamMember>): TeamMember {
        return member.copy(
            name = uniqueMemberName(member.name, existing.map { it.name }),
            archived = false,
        )
    }

    /** `Ayşe` → `Ayşe 2`, `Ayşe 3`… (boşluk + sayı; parantez ekranda kirlidir). */
    fun uniqueMemberName(base: String, taken: Collection<String>): String {
        val used = taken.map { it.trim().lowercase() }.toSet()
        val root = base.trim().take(Team.MAX_NAME_CHARS - 4).ifBlank { "Üye" }
        var n = 2
        while (n < 1000) {
            val candidate = "$root $n".take(Team.MAX_NAME_CHARS)
            if (candidate.lowercase() !in used) return candidate
            n++
        }
        return "$root ${System.currentTimeMillis() % 100}".take(Team.MAX_NAME_CHARS)
    }

    private fun copySuffix(): String = "(kopya)"

    // ── JSON ───────────────────────────────────────────────────────────────

    // `internal` (özel değil): tur-gidiş testi kodeği sınamalı. Alan eklemek
    // sessiz bir hata sınıfı — yazılır da okunmazsa değer her açılışta varsayılana
    // döner ve kimse fark etmez. Testin tek yolu bu iki fonksiyonu görmek.
    internal fun serialize(team: Team): String {
        val members = JSONArray()
        team.members.forEach { m ->
            members.put(
                JSONObject().apply {
                    put("name", m.name)
                    put("role", m.role)
                    m.providerInstanceId?.let { put("providerInstanceId", it) }
                    m.modelId?.let { put("modelId", it) }
                    put("tools", JSONArray(m.tools))
                    put("scope", m.scope)
                    if (m.archived) put("archived", true)
                    if (m.rules.isNotEmpty()) put("rules", JSONArray(m.rules))
                    if (m.rivals.isNotEmpty()) put("rivals", JSONArray(m.rivals))
                    if (m.evidence.isNotBlank()) put("evidence", m.evidence)
                    if (m.replyFormat.isNotBlank()) put("replyFormat", m.replyFormat)
                    if (m.paused) put("paused", true)
                },
            )
        }
        val roles = JSONArray()
        team.roleAssignments.forEach { ra ->
            roles.put(
                JSONObject().apply {
                    put("topic", ra.topic)
                    put("role", ra.role)
                    put("members", JSONArray(ra.members))
                },
            )
        }
        return JSONObject().apply {
            put("id", team.id)
            put("name", team.name)
            team.orchestratorProviderInstanceId?.let { put("orchestratorProviderInstanceId", it) }
            team.coOrchestratorProviderInstanceId?.let { put("coOrchestratorProviderInstanceId", it) }
            team.coOrchestratorModelId?.let { put("coOrchestratorModelId", it) }
            team.orchestratorModelId?.let { put("orchestratorModelId", it) }
            put("members", members)
            put("createdAt", team.createdAt)
            // Written only when NOT the default, so a team saved by 11.4 and
            // re-saved by 11.5 is byte-identical unless the user changed
            // something. That keeps diffs and backups readable.
            if (team.mode != TeamMode.HANDOFF) put("mode", team.mode.wire)
            team.language?.takeIf { it.isNotBlank() }?.let { put("language", it) }
            team.waveSize?.let { put("waveSize", it) }
            team.maxRounds?.let { put("maxRounds", it) }
            if (team.rules.isNotEmpty()) {
                put("rules", org.json.JSONArray(team.rules))
            }
            if (team.roleAssignments.isNotEmpty()) {
                put("roleAssignments", roles)
            }
        }.toString(2)
    }

    internal fun parse(text: String): Team {
        val o = JSONObject(text)
        val membersJson = o.optJSONArray("members") ?: JSONArray()
        val members = (0 until membersJson.length()).mapNotNull { i ->
            membersJson.optJSONObject(i)?.let { m ->
                val toolsJson = m.optJSONArray("tools") ?: JSONArray()
                TeamMember(
                    name = m.optString("name").orEmpty(),
                    role = m.optString("role").orEmpty(),
                    providerInstanceId = m.optString("providerInstanceId").ifBlank { null },
                    modelId = m.optString("modelId").ifBlank { null },
                    tools = (0 until toolsJson.length()).map { toolsJson.optString(it) },
                    scope = m.optString("scope").orEmpty(),
                    archived = m.optBoolean("archived", false),
                    rules = m.optJSONArray("rules")
                        ?.let { a -> (0 until a.length()).map { a.optString(it) } }
                        .orEmpty(),
                    evidence = m.optString("evidence").orEmpty(),
                    replyFormat = m.optString("replyFormat").orEmpty(),
                    paused = m.optBoolean("paused", false),
                    rivals = m.optJSONArray("rivals")
                        ?.let { a -> (0 until a.length()).map { a.optString(it) } }
                        .orEmpty(),
                )
            }
        }.filter { it.name.isNotBlank() }
        val rolesJson = o.optJSONArray("roleAssignments") ?: JSONArray()
        val roleAssignments = (0 until rolesJson.length()).mapNotNull { i ->
            rolesJson.optJSONObject(i)?.let { ra ->
                val membersArr = ra.optJSONArray("members") ?: JSONArray()
                RoleAssignment(
                    topic = ra.optString("topic").orEmpty(),
                    role = ra.optString("role").orEmpty(),
                    members = (0 until membersArr.length()).map { membersArr.optString(it) },
                )
            }
        }.filter { it.topic.isNotBlank() && it.role.isNotBlank() }
        return Team(
            id = o.getString("id"),
            name = o.optString("name").ifBlank { "Ekip" },
            orchestratorProviderInstanceId = o.optString("orchestratorProviderInstanceId").ifBlank { null },
            coOrchestratorProviderInstanceId =
                o.optString("coOrchestratorProviderInstanceId").ifBlank { null },
            coOrchestratorModelId = o.optString("coOrchestratorModelId").ifBlank { null },
            orchestratorModelId = o.optString("orchestratorModelId").ifBlank { null },
            members = members,
            createdAt = o.optLong("createdAt", System.currentTimeMillis()),
            mode = TeamMode.parse(o.optString("mode").ifBlank { null }),
            language = o.optString("language").ifBlank { null },
            waveSize = o.optInt("waveSize", 0).takeIf { it > 0 },
            maxRounds = o.optInt("maxRounds", 0).takeIf { it > 0 },
            rules = o.optJSONArray("rules")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { r -> r.isNotBlank() } }
            }.orEmpty(),
            roleAssignments = roleAssignments,
        )
    }
}
