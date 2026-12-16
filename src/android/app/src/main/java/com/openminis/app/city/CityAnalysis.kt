// ============================================================================
//  OpenMinis City v5 — 25 · Analiz motoru (eksik · yanlış · hata · çakışma ·
//  uyum/uyumsuzluk · bağımlılık · bağımsızlık · paralel · karşılıklı · tekli · çoklu)
//  Kural: her bulgu bir KANIT satırı taşır (hangi kayıt, hangi değer). Tahmin cümlesi yok.
//  Bulgu türü = FindingKind; önem = ERROR/WARN/INFO. "ok" yalnız ERROR yoksa doğrudur.
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class FindingKind {
    MISSING,       // eksik
    WRONG,         // yanlış değer
    ERROR,         // bozuk referans / tutarsız kayıt
    CONFLICT,      // çakışma (aynı kaynak, aynı kişi, aynı oda...)
    COMPATIBLE,    // uyumlu
    INCOMPATIBLE,  // uyumsuz
    DEPENDENCY,    // bağımlılık (bir şey başka şeye bağlı)
    INDEPENDENCE,  // bağımsızlık (birbirine ihtiyaç duymayan işler)
    PARALLEL,      // paralel çalışabilirlik / kapasite
    MUTUAL,        // karşılıklı denetim / ortak beceri
    SINGLE,        // tekli: tek noktada duruyor
    MULTIPLE,      // çoklu: birden fazla seçenek var
}

@Serializable
enum class FindingSeverity { INFO, WARN, ERROR }

@Serializable
data class Finding(
    val kind: FindingKind,
    val severity: FindingSeverity,
    val subject: String,
    val message: String,
    val suggestion: String? = null,
)

@Serializable
data class AnalysisReport(
    val findings: List<Finding>,
    val checksRun: Int,
    val checkedAt: Instant,
) {
    fun of(kind: FindingKind): List<Finding> = findings.filter { it.kind == kind }
    fun count(kind: FindingKind): Int = findings.count { it.kind == kind }
    val errors: Int get() = findings.count { it.severity == FindingSeverity.ERROR }
    val warnings: Int get() = findings.count { it.severity == FindingSeverity.WARN }
    val ok: Boolean get() = errors == 0

    fun counts(): Map<FindingKind, Int> = FindingKind.entries.associateWith { count(it) }.filterValues { it > 0 }

    fun markdown(): String = buildString {
        appendLine("## Analiz raporu — ${if (ok) "GEÇTİ (hata yok)" else "HATA VAR (${errors})"}")
        appendLine("Kontrol: $checksRun · bulgu: ${findings.size} · uyarı: $warnings · hata: $errors")
        appendLine()
        FindingKind.entries.forEach { k ->
            val list = of(k)
            if (list.isEmpty()) return@forEach
            appendLine("### ${k.name} (${list.size})")
            list.forEach { f ->
                appendLine("- [${f.severity}] **${f.subject}** — ${f.message}" + (f.suggestion?.let { " → $it" } ?: ""))
            }
            appendLine()
        }
    }
}

// ─────────────────────────────────────────────────────────── bağlam ────────

data class AuditInput(
    val catalog: Catalog,
    val state: CityState,
    val board: ProviderBoard = ProviderBoard(),
    val concurrency: ConcurrencySettings = ConcurrencySettings.DEFAULT,
    val requests: List<AssignRequest> = emptyList(),
    val complaints: List<Complaint> = emptyList(),
    val now: Instant = Instant.now(),
    /** Hedef çözüm süresi (saat) — ayar: complaints.defaultSla. */
    val slaHours: Int = 48,
)

// ─────────────────────────────────────────────────────────── görev grafiği ─

@Serializable
data class TaskNode(
    val id: String,
    val requires: Set<String> = emptySet(),
    val resourceKey: String? = null,
)

object TaskGraph {

    /** Döngü: A→B→A. Döngü varsa sıralama yapılamaz. */
    fun cycles(nodes: List<TaskNode>): List<List<String>> {
        val byId = nodes.associateBy { it.id }
        val out = mutableListOf<List<String>>()
        val state = mutableMapOf<String, Int>() // 0 yok, 1 ziyaret, 2 tamam
        val stack = mutableListOf<String>()

        fun dfs(id: String) {
            state[id] = 1
            stack += id
            byId[id]?.requires?.forEach { dep ->
                if (dep !in byId) return@forEach
                when (state[dep]) {
                    1 -> {
                        val start = stack.indexOf(dep)
                        if (start >= 0) out += stack.drop(start) + dep
                    }
                    0 -> dfs(dep)
                }
            }
            stack.removeAt(stack.lastIndex)
            state[id] = 2
        }
        nodes.forEach { if (state[it.id] == null) dfs(it.id) }
        return out
    }

    /** Bağımlılık sırası (önce gerekenler). Döngü varsa Err. */
    fun order(nodes: List<TaskNode>): Outcome<List<String>> {
        val c = cycles(nodes)
        if (c.isNotEmpty()) return err("TASK_CYCLE", "bağımlılık döngüsü: ${c.first().joinToString(" → ")}")
        val byId = nodes.associateBy { it.id }
        val visited = mutableSetOf<String>()
        val out = mutableListOf<String>()
        fun visit(id: String) {
            if (!visited.add(id)) return
            byId[id]?.requires?.forEach { dep -> if (dep in byId) visit(dep) }
            out += id
        }
        nodes.forEach { visit(it.id) }
        return Outcome.Ok(out)
    }

    /** Doğrudan bağımlılar: gereken → onu bekleyenler. */
    fun dependents(nodes: List<TaskNode>): Map<String, Set<String>> {
        val out = mutableMapOf<String, MutableSet<String>>()
        nodes.forEach { n -> n.requires.forEach { dep -> out.getOrPut(dep) { mutableSetOf() }.add(n.id) } }
        return out
    }

    /** Birbirine bağımlı olmayan ve aynı kaynağı paylaşmayan iş grupları (paralel yapılabilir). */
    fun independentSets(nodes: List<TaskNode>): List<List<String>> {
        if (nodes.size < 2) return if (nodes.isEmpty()) emptyList() else listOf(nodes.map { it.id })
        // Greedy: her işi uygun ilk gruba koy. İki iş aynı grupsa: aralarında bağımlılık yok
        // (doğrudan ya da dolaylı) ve resourceKey çakışmıyor.
        val requiresOf = nodes.associate { it.id to it.requires }
        val resourceOf = nodes.associate { it.id to it.resourceKey }
        fun conflicts(a: String, b: String): Boolean {
            if (requiresOf[a]?.contains(b) == true || requiresOf[b]?.contains(a) == true) return true
            val ra = resourceOf[a]
            val rb = resourceOf[b]
            return ra != null && ra == rb
        }
        val groups = mutableListOf<MutableList<String>>()
        nodes.forEach { n ->
            val g = groups.firstOrNull { grp -> grp.none { ex -> conflicts(ex, n.id) } }
            if (g != null) g += n.id else groups += mutableListOf(n.id)
        }
        return groups
    }

    /** Bağımlılık derinliği (en uzun zincir). Döngüde -1. */
    fun depth(nodes: List<TaskNode>): Int {
        if (cycles(nodes).isNotEmpty()) return -1
        val byId = nodes.associateBy { it.id }
        val memo = mutableMapOf<String, Int>()
        fun d(id: String): Int = memo.getOrPut(id) {
            val deps = byId[id]?.requires?.filter { it in byId } ?: emptyList()
            if (deps.isEmpty()) 1 else 1 + (deps.maxOf { d(it) })
        }
        return nodes.maxOfOrNull { d(it.id) } ?: 0
    }

    fun fromRequests(requests: List<AssignRequest>): List<TaskNode> =
        requests.map { TaskNode(it.id, it.dependsOn, it.resourceKey) }
}

// ─────────────────────────────────────────────────────────── denetim ───────

object SystemAudit {

    private fun f(kind: FindingKind, sev: FindingSeverity, subject: String, message: String, suggestion: String? = null) =
        Finding(kind, sev, subject, message, suggestion)

    // ── 1. harita: bozuk referans ──
    fun checkMap(catalog: Catalog): List<Finding> {
        val out = mutableListOf<Finding>()
        val map = catalog.map
        map.routes.values.forEach { r ->
            if (r.from !in map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "güzergah ${r.id.value}", "çıkış odası yok: ${r.from.value}", "güzergahı sil veya odayı ekle")
            if (r.to !in map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "güzergah ${r.id.value}", "varış odası yok: ${r.to.value}", "güzergahı sil veya odayı ekle")
        }
        map.rooms.values.forEach { room ->
            if (room.buildingId !in map.buildings) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "oda ${room.id.value}", "bina yok: ${room.buildingId.value}")
            if (room.zoneId !in map.zones) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "oda ${room.id.value}", "bölge yok: ${room.zoneId.value}")
        }
        map.buildings.values.forEach { b ->
            if (b.districtId !in map.districts) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "bina ${b.id.value}", "mahalle yok: ${b.districtId.value}")
            b.roomIds.forEach { rid -> if (rid !in map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "bina ${b.id.value}", "oda yok: ${rid.value}") }
        }
        map.districts.values.forEach { d ->
            if (d.centerRoom !in map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "mahalle ${d.id.value}", "merkez oda yok: ${d.centerRoom.value}")
        }
        return out
    }

    // ── 2. kadro: eksik/bozuk üye kayıtları ──
    fun checkRoster(catalog: Catalog, state: CityState): List<Finding> {
        val out = mutableListOf<Finding>()
        state.citizens.values.forEach { c ->
            if (c.roleId !in catalog.roles) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "vatandaş ${c.id.value}", "rol katalogda yok: ${c.roleId.value}")
            if (c.room !in state.map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "vatandaş ${c.id.value}", "bulunduğu oda yok: ${c.room.value}")
            if (c.homeRoom !in state.map.rooms) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "vatandaş ${c.id.value}", "ev odası yok: ${c.homeRoom.value}")
            val teamId = c.teamId
            if (teamId != null && teamId !in state.teams) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "vatandaş ${c.id.value}", "ekip yok: ${teamId.value}")
        }
        state.teams.values.forEach { t ->
            if (t.leaderId == null) out += f(FindingKind.MISSING, FindingSeverity.WARN, "ekip ${t.id.value}", "lider atanmamış", "lider seç")
            else if (t.leaderId !in state.citizens) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "ekip ${t.id.value}", "lider vatandaş kaydı yok: ${t.leaderId.value}")
            if (t.memberIds.isEmpty()) out += f(FindingKind.MISSING, FindingSeverity.WARN, "ekip ${t.id.value}", "üye yok", "ekibe üye aç")
            t.memberIds.forEach { cid ->
                if (cid !in state.citizens) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "ekip ${t.id.value}", "üye kaydı yok: ${cid.value}")
            }
            t.skills.forEach { sk ->
                if (sk !in catalog.skills) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "ekip ${t.id.value}", "bilinmeyen beceri: ${sk.value}")
            }
            t.districtId.let { d -> if (d !in state.map.districts) out += f(FindingKind.WRONG, FindingSeverity.WARN, "ekip ${t.id.value}", "mahalle yok: ${d.value}") }
        }
        return out
    }

    // ── 3. beceri kapsamı: eksik / tekli / çoklu / karşılıklı ──
    fun checkSkills(catalog: Catalog, state: CityState): List<Finding> {
        val out = mutableListOf<Finding>()
        val citizens = state.citizens.values
        val relevant = (state.teams.values.flatMap { it.skills } + citizens.flatMap { it.skills.keys }).toSet()

        val holders = relevant.associateWith { sk -> citizens.count { it.hasSkill(sk, SkillLevel.NOVICE) } }
        holders.forEach { (sk, n) ->
            when {
                n == 0 -> out += f(FindingKind.MISSING, FindingSeverity.WARN, "beceri ${sk.value}", "bu beceriyi elinde tutan vatandaş yok (${citizens.size} kişi tarandı)", "beceri sahibi üye ekle")
                n == 1 -> out += f(FindingKind.SINGLE, FindingSeverity.WARN, "beceri ${sk.value}", "yalnız 1 vatandaşta — o kişi izinli/çevrimdışıysa iş durur", "ikinci bir sahip yetiştir")
            }
        }
        // çoklu kapsam: ekip becerileri üzerinden özet + bireysel (ekip becerileriyle sınırlı)
        val teamSkills = state.teams.values.flatMap { it.skills }.distinct()
        teamSkills.forEach { sk ->
            val n = holders[sk] ?: 0
            if (n >= 2) out += f(FindingKind.MULTIPLE, FindingSeverity.INFO, "beceri ${sk.value}", "$n vatandaş bu beceriyi elinde tutuyor (çoklu kapsam)")
        }

        // karşılıklı: aynı ekipte aynı beceriyi paylaşan çiftler (denetim/yardım imkânı)
        var mutualPairs = 0
        val seen = mutableSetOf<String>()
        state.teams.values.forEach { team ->
            val members = team.memberIds.mapNotNull { state.citizens[it] }.sortedBy { it.id.value }
            members.forEachIndexed { i, a ->
                members.drop(i + 1).forEach { b ->
                    val shared = a.skills.keys.intersect(b.skills.keys).intersect(team.skills)
                    if (shared.isNotEmpty()) {
                        mutualPairs++
                        if (seen.size < 12) {
                            val key = "${a.id.value}|${b.id.value}"
                            if (seen.add(key)) out += f(FindingKind.MUTUAL, FindingSeverity.INFO, "ekip ${team.id.value}",
                                "karşılıklı: ${a.name} ↔ ${b.name} (${shared.joinToString(",") { it.value }}) — birbirini denetleyebilir")
                        }
                    }
                }
            }
        }
        if (mutualPairs > seen.size) out += f(FindingKind.MUTUAL, FindingSeverity.INFO, "karşılıklı özet", "toplam $mutualPairs üye çifti ortak beceri paylaşıyor")
        return out
    }

    // ── 4. model/sağlayıcı: eksik · uyum · uyumsuzluk · tekli · çoklu · çakışma ──

    fun checkProviders(board: ProviderBoard, catalog: Catalog, state: CityState, now: Instant = Instant.now()): List<Finding> {
        val out = mutableListOf<Finding>()
        if (board.models.isEmpty()) {
            out += f(FindingKind.MISSING, FindingSeverity.INFO, "model kataloğu", "pano boş — sağlayıcı/model listesi yüklenmedi")
            return out
        }

        // seçili koltukların hesabı/modeli var mı
        board.selected.forEach { seat ->
            if (board.account(seat.accountId) == null) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "koltuk ${seat.modelId.value}", "seçili ama hesap yok: ${seat.accountId}")
            if (board.model(seat.modelId) == null) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "koltuk ${seat.modelId.value}", "seçili ama model kartı yok")
        }
        if (board.selected.isEmpty()) out += f(FindingKind.MISSING, FindingSeverity.WARN, "seçili model", "hiç model seçilmemiş — üyelere atanacak koltuk yok", "Sağlayıcılar ekranından model seç")

        // çakışma: tek koltukta çok üye
        board.selected.forEach { seat ->
            val n = board.membersOf(seat).size
            if (n > 3) out += f(FindingKind.CONFLICT, FindingSeverity.WARN, "koltuk ${seat.modelId.value}", "$n üye aynı koltukta (eşik 3) — kota paylaşımı", "aynı modeli ikinci hesap açıp ayrı koltuk yap")
        }

        // ekip model eşlemeleri: uyum / uyumsuzluk
        var compatible = 0
        state.teams.values.forEach { team ->
            team.models.forEach { (purpose, modelId) ->
                val card = board.model(modelId)
                if (card == null) {
                    out += f(FindingKind.MISSING, FindingSeverity.INFO, "ekip ${team.id.value}", "model kartı listede yok: ${modelId.value} ($purpose)", "modeli sağlayıcı panosuna ekle")
                    return@forEach
                }
                val need = ProviderBoardOps.capabilityFor(purpose)
                if (need != null && card.capabilities.isNotEmpty()) {
                    if (need in card.capabilities) compatible++
                    else out += f(FindingKind.INCOMPATIBLE, FindingSeverity.WARN, "ekip ${team.id.value}",
                        "${modelId.value} '$purpose' için işaretli değil (var: ${card.capabilities.joinToString(",") { it.name }})",
                        "uyumlu model seç veya kartın yetenek etiketini doğrula")
                }
            }
        }
        if (compatible > 0) out += f(FindingKind.COMPATIBLE, FindingSeverity.INFO, "model-ekip eşlemesi", "$compatible eşleme amaç↔yetenek uyumlu")

        // tekli/çoklu sağlayıcı
        val providers = board.selected.mapNotNull { board.model(it.modelId)?.provider }.toSet()
        if (providers.size == 1) out += f(FindingKind.SINGLE, FindingSeverity.WARN, "sağlayıcı çeşitliliği", "tüm seçili koltuklar tek sağlayıcıda (${providers.first()}) — kesinti tüm işi durdurur", "ikinci sağlayıcıdan koltuk ekle")
        if (providers.size >= 2) out += f(FindingKind.MULTIPLE, FindingSeverity.INFO, "sağlayıcı çeşitliliği", "${providers.size} sağlayıcıda koltuk var (${providers.joinToString(",") { it.name }})")

        // üye ataması olmayan koltuk
        board.selected.forEach { seat ->
            if (board.membersOf(seat).isEmpty()) out += f(FindingKind.MISSING, FindingSeverity.INFO, "koltuk ${seat.modelId.value}", "seçili ama hiçbir üyeye atanmamış")
        }
        return out
    }

    // ── 5. iş yükü: çakışma · paralel · bağımsızlık · bağımlılık ──
    fun checkWork(catalog: Catalog, state: CityState, concurrency: ConcurrencySettings, requests: List<AssignRequest> = emptyList()): List<Finding> {
        val out = mutableListOf<Finding>()
        val open = state.work.values.filter { it.open }
        val byCitizen = open.filter { it.citizenId != null }.groupBy { it.citizenId!! }

        open.forEach { w ->
            if (w.state == WorkState.IN_PROGRESS && w.citizenId == null) out += f(FindingKind.WRONG, FindingSeverity.WARN, "iş ${w.id.value}", "IN_PROGRESS ama sorumlu yok", "sorumlu ata veya kuyruğa geri al")
            if (w.state == WorkState.ASSIGNED && w.citizenId == null) out += f(FindingKind.WRONG, FindingSeverity.WARN, "iş ${w.id.value}", "ASSIGNED ama sorumlu yok")
            if (w.teamId != null && w.teamId !in state.teams) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "iş ${w.id.value}", "ekip yok: ${w.teamId.value}")
            if (w.citizenId != null && w.citizenId !in state.citizens) out += f(FindingKind.ERROR, FindingSeverity.ERROR, "iş ${w.id.value}", "sorumlu vatandaş kaydı yok: ${w.citizenId.value}")
        }

        // çakışma: kapasitenin üzerinde açık iş
        byCitizen.forEach { (cid, items) ->
            val c = state.citizens[cid] ?: return@forEach
            val cap = catalog.roles[c.roleId]?.maxParallelTasks ?: 1
            if (items.size > cap) out += f(FindingKind.CONFLICT, FindingSeverity.WARN, "vatandaş ${cid.value}",
                "${items.size} açık iş, kapasite $cap — çakışma", "fazla işi uygun başka üyeye dağıt")
        }

        // paralel kapasite
        val working = state.citizens.values.filter { it.canWork && it.energy.level >= 20 }
        val capacity = working.sumOf { catalog.roles[it.roleId]?.maxParallelTasks ?: 1 }
        val running = open.count { it.state == WorkState.IN_PROGRESS }
        val capMsg = "çalışabilir ${working.size} vatandaş · eşzamanlı kapasite $capacity · çalışan $running · tavan ${concurrency.maxConcurrentMembers}"
        out += if (running > concurrency.maxConcurrentMembers)
            f(FindingKind.PARALLEL, FindingSeverity.WARN, "paralel yürütme", "$capMsg — çalışan tavanı aşıyor")
        else
            f(FindingKind.PARALLEL, FindingSeverity.INFO, "paralel yürütme", "$capMsg · boş yuva ${(concurrency.maxConcurrentMembers - running).coerceAtLeast(0)}")

        // isteklerden bağımlılık/bağımsızlık/bağımlılık döngüsü
        if (requests.isNotEmpty()) {
            val nodes = TaskGraph.fromRequests(requests)
            val cycles = TaskGraph.cycles(nodes)
            cycles.forEach { cy -> out += f(FindingKind.DEPENDENCY, FindingSeverity.ERROR, "görev döngüsü", cy.joinToString(" → "), "döngüyü kır") }
            val groups = TaskGraph.independentSets(nodes)
            if (groups.size >= 2 || (groups.size == 1 && groups.first().size == nodes.size)) {
                out += f(FindingKind.INDEPENDENCE, FindingSeverity.INFO, "bağımsız iş grupları",
                    "${groups.size} paralel grup: " + groups.joinToString(" | ") { it.joinToString(",") })
            }
            nodes.filter { it.requires.isNotEmpty() }.forEach { n ->
                out += f(FindingKind.DEPENDENCY, FindingSeverity.INFO, "iş ${n.id}", "${n.requires.joinToString(",")} bitmeden başlayamaz")
            }
            val depth = TaskGraph.depth(nodes)
            if (depth > 1) out += f(FindingKind.DEPENDENCY, FindingSeverity.INFO, "bağımlılık derinliği", "en uzun zincir $depth iş")
        }
        return out
    }

    // ── 6. şikayetler ──
    fun checkComplaints(complaints: List<Complaint>, now: Instant = Instant.now(), slaHours: Int = 48): List<Finding> {
        val out = mutableListOf<Finding>()
        complaints.forEach { c ->
            ComplaintDesk.validate(c).forEach { m -> out += f(FindingKind.ERROR, FindingSeverity.ERROR, "şikayet ${c.id}", m) }
            if (c.open && c.ageMillis(now) > slaHours * 3600_000L) {
                out += f(FindingKind.WRONG, FindingSeverity.WARN, "şikayet ${c.id}", "${c.status} — ${c.ageMillis(now) / 3600_000L} saattir açık (hedef $slaHours saat)", "yükselt veya çöz")
            }
            if (c.open && c.severity == ComplaintSeverity.CRITICAL) {
                out += f(FindingKind.ERROR, FindingSeverity.WARN, "şikayet ${c.id}", "KRİTİK önemde ve hâlâ açık (${c.status})", "hemen ilgilen")
            }
        }
        if (complaints.any { it.open }) {
            val openCount = complaints.count { it.open }
            out += f(FindingKind.MISSING, FindingSeverity.INFO, "şikayet masası", "$openCount açık başvuru var")
        }
        return out
    }

    /** Hepsini koş. checksRun = çalışan kontrol sayısı (kapsam bekçisi). */
    fun audit(input: AuditInput): AnalysisReport {
        val findings = mutableListOf<Finding>()
        var checks = 0
        findings += checkMap(input.catalog).also { checks++ }
        findings += checkRoster(input.catalog, input.state).also { checks++ }
        findings += checkSkills(input.catalog, input.state).also { checks++ }
        findings += checkProviders(input.board, input.catalog, input.state, input.now).also { checks++ }
        findings += checkWork(input.catalog, input.state, input.concurrency, input.requests).also { checks++ }
        findings += checkComplaints(input.complaints, input.now, input.slaHours).also { checks++ }
        return AnalysisReport(findings, checks, input.now)
    }
}
