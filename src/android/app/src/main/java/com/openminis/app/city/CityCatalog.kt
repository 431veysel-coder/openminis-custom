@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 05 · Katalog (veri, kod değil)
//  Rol · beceri · MCP · mahalle · ekip planı. Hepsi ölçülebilir, hepsi referanslı.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import java.time.Duration

data class TeamPlan(
    val name: String,
    val purpose: String,
    val district: DistrictId,
    val leader: RoleId,
    val members: List<RoleId>,
    val skills: Set<SkillId>,
    val mcps: Set<McpServerId>,
    val models: Map<ModelPurpose, ModelId>,
    val budget: Budget = Budget.TASK,
)

data class Catalog(
    val map: CityMap,
    val roles: Map<RoleId, Role>,
    val skills: Map<SkillId, Skill>,
    val mcp: Map<McpServerId, McpServer>,
    val teams: List<TeamPlan>,
) {
    fun skill(id: String): Skill = skills.getValue(SkillId(id))
    fun role(id: String): Role = roles.getValue(RoleId(id))
    fun server(id: String): McpServer = mcp.getValue(McpServerId(id))

    /** Bütünlük: her referans gerçek bir hedefe çıkıyor mu? */
    fun validate(): List<String> {
        val bad = mutableListOf<String>()
        bad += map.validate()
        skills.values.forEach { s ->
            s.mcpServer?.let { if (mcp[it] == null) bad += "beceri ${s.id} olmayan MCP $it" }
            if (s.callable && mcp[s.mcpServer]?.capability(s.capability!!) == null)
                bad += "beceri ${s.id} → ${s.mcpServer}/${s.capability} capability yok"
        }
        roles.values.forEach { r ->
            r.canDelegateTo.forEach { if (roles[it] == null) bad += "rol ${r.id} olmayan role devrediyor $it" }
            r.mustHaveSkills.forEach { if (skills[it] == null) bad += "rol ${r.id} olmayan beceri $it" }
        }
        teams.forEachIndexed { i, t ->
            if (roles[t.leader] == null) bad += "ekip[$i] ${t.name} olmayan lider ${t.leader}"
            t.members.forEach { if (roles[it] == null) bad += "ekip[$i] ${t.name} olmayan üye rolü $it" }
            t.skills.forEach { if (skills[it] == null) bad += "ekip[$i] ${t.name} olmayan beceri $it" }
            t.mcps.forEach { if (mcp[it] == null) bad += "ekip[$i] ${t.name} olmayan MCP $it" }
            if (map.districts[t.district] == null) bad += "ekip[$i] ${t.name} olmayan mahalle ${t.district}"
        }
        return bad
    }
}

// ─────────────────────────────────────────────────────────── kurucular ─────

private fun role(
    id: String, name: String, family: RoleFamily, sen: Seniority,
    can: PermissionSet, skills: Set<SkillId>,
    delegate: Set<String> = emptySet(), parallel: Int = 1,
) = Role(
    RoleId(id), name, family, sen, can,
    delegate.map { RoleId(it) }.toSet(), parallel,
    mustHaveSkills = skills,
)

private fun skill(
    id: String, name: String, cat: SkillCategory,
    server: McpServerId? = null, cap: String? = null, needs: Set<Permission> = emptySet(),
) = Skill(SkillId(id), name, cat, server, cap, needs)

private fun cap(name: String, desc: String, vararg args: String) = McpCapability(name, desc, args.toList())

private fun server(
    id: String, name: String, transport: McpTransport, endpoint: String,
    auth: McpAuth = McpAuth(), caps: List<McpCapability>,
) = McpServer(McpServerId(id), name, transport, endpoint, caps, auth)

// ─────────────────────────────────────────────────────────── katalog ──────

object BuiltinCatalog {

    val SKILLS: List<Skill> = listOf(
        skill("kotlin", "Kotlin geliştirme", SkillCategory.ENGINEERING),
        skill("android", "Android platform", SkillCategory.ENGINEERING),
        skill("backend", "Backend servis", SkillCategory.ENGINEERING),
        skill("architecture", "Sistem mimarisi", SkillCategory.ENGINEERING),
        skill("build_gradle", "Gradle build", SkillCategory.ENGINEERING).also { },
        skill("test_design", "Test tasarımı", SkillCategory.TESTING),
        skill("perf_tuning", "Performans ayarı", SkillCategory.ENGINEERING),
        skill("r8", "R8 / küçültme", SkillCategory.ENGINEERING),
        skill("threat_hunt", "Tehdit avı", SkillCategory.SECURITY).copy(
            mcpServer = McpServerId("mcp-splunk"), capability = "search",
            needs = setOf(Permission.CALL_MCP),
        ),
        skill("appsec", "Uygulama güvenliği", SkillCategory.SECURITY).copy(
            mcpServer = McpServerId("mcp-sonar"), capability = "issues",
        ),
        skill("dependency_scan", "Bağımlılık taraması", SkillCategory.SECURITY).copy(
            mcpServer = McpServerId("mcp-snyk"), capability = "test",
        ),
        skill("data_analysis", "Veri analizi", SkillCategory.DATA).copy(
            mcpServer = McpServerId("mcp-sql"), capability = "query",
        ),
        skill("ml", "Makine öğrenmesi", SkillCategory.DATA),
        skill("bi", "Raporlama / BI", SkillCategory.DATA),
        skill("ux_research", "Kullanıcı araştırması", SkillCategory.DESIGN),
        skill("interaction", "Etkileşim tasarımı", SkillCategory.DESIGN),
        skill("a11y", "Erişilebilirlik", SkillCategory.DESIGN),
        skill("copywriting", "Metin yazarlığı", SkillCategory.CONTENT),
        skill("brand", "Marka", SkillCategory.CONTENT),
        skill("ci_cd", "CI/CD", SkillCategory.OPERATIONS).copy(
            mcpServer = McpServerId("mcp-github"), capability = "workflow_run",
        ),
        skill("k8s", "Kubernetes", SkillCategory.OPERATIONS).copy(
            mcpServer = McpServerId("mcp-k8s"), capability = "apply",
        ),
        skill("observability", "Gözlemlenebilirlik", SkillCategory.OPERATIONS).copy(
            mcpServer = McpServerId("mcp-prom"), capability = "query",
        ),
        skill("incident", "Olay müdahalesi", SkillCategory.OPERATIONS),
        skill("release", "Sürüm yönetimi", SkillCategory.OPERATIONS).copy(
            mcpServer = McpServerId("mcp-git"), capability = "tag",
        ),
        skill("documentation", "Dokümantasyon", SkillCategory.CONTENT),
        skill("wellbeing", "Refah / dinlenme", SkillCategory.WELLBEING),
        skill("coaching", "Koçluk", SkillCategory.WELLBEING),
        skill("community", "Topluluk yönetimi", SkillCategory.COMMUNITY),
        skill("mentoring", "Mentorluk", SkillCategory.COMMUNITY),
        skill("policy", "Politika ve uyum", SkillCategory.GOVERNANCE),
        skill("risk", "Risk değerlendirme", SkillCategory.GOVERNANCE),
        skill("budget", "Bütçe planlama", SkillCategory.GOVERNANCE),
    ).map { s ->
        // MCP bağı olan becerilerin capability adı sunucuda var mı, sonra validate() bakar.
        s
    }

    val MCP_SERVERS: List<McpServer> = listOf(
        server("mcp-git", "Git", McpTransport.STDIO, "git",
            caps = listOf(cap("status", "Durum"), cap("diff", "Fark"), cap("log", "Geçmiş"),
                cap("commit", "Commit"), cap("tag", "Etiket", "name"), cap("branch", "Dal"))),
        server("mcp-github", "GitHub", McpTransport.HTTP_SSE, "https://api.github.com",
            McpAuth(AuthKind.ENV_BEARER, "GITHUB_TOKEN"),
            caps = listOf(cap("workflow_run", "Workflow tetikle", "workflow", "ref"),
                cap("pr_list", "Açık PR listesi"), cap("issue_create", "Issue aç", "title"))),
        server("mcp-gradle", "Gradle", McpTransport.STDIO, "./gradlew",
            caps = listOf(cap("build", "Derle", "task"), cap("test", "Test", "task"), cap("deps", "Bağımlılıklar"))),
        server("mcp-k8s", "Kubernetes", McpTransport.HTTP_SSE, "https://kubernetes.default.svc",
            McpAuth(AuthKind.ENV_BEARER, "KUBE_TOKEN"),
            caps = listOf(cap("apply", "Manifest uygula", "manifest"), cap("pods", "Pod listesi", "namespace"))),
        server("mcp-sql", "Veritabanı", McpTransport.STDIO, "psql",
            McpAuth(AuthKind.ENV_API_KEY, "PG_CONNECTION_STRING"),
            caps = listOf(cap("query", "Sorgu çalıştır", "sql"), cap("explain", "Plan analizi", "sql"))),
        server("mcp-splunk", "SIEM", McpTransport.HTTP_SSE, "https://splunk:8089",
            McpAuth(AuthKind.ENV_BEARER, "SPLUNK_TOKEN"),
            caps = listOf(cap("search", "Arama", "query"), cap("notable", "Önemli olaylar"))),
        server("mcp-sonar", "SonarQube", McpTransport.HTTP_SSE, "https://sonarqube:9000",
            McpAuth(AuthKind.ENV_BEARER, "SONAR_TOKEN"),
            caps = listOf(cap("issues", "Sorunlar", "project"), cap("gate", "Kalite kapısı", "project"))),
        server("mcp-snyk", "Snyk", McpTransport.HTTP_SSE, "https://api.snyk.io",
            McpAuth(AuthKind.ENV_API_KEY, "SNYK_TOKEN"),
            caps = listOf(cap("test", "Proje testi", "project"), cap("fixable", "Düzeltilebilirler", "project"))),
        server("mcp-prom", "Metrikler", McpTransport.STDIO, "promtool",
            caps = listOf(cap("query", "PromQL", "promql"), cap("alerts", "Aktif uyarılar"))),
        server("mcp-figma", "Figma", McpTransport.HTTP_SSE, "https://api.figma.com",
            McpAuth(AuthKind.ENV_BEARER, "FIGMA_TOKEN"),
            caps = listOf(cap("file", "Dosya", "key"), cap("components", "Bileşenler", "key"))),
        server("mcp-fs", "Dosya sistemi", McpTransport.STDIO, "fs",
            caps = listOf(cap("read", "Oku", "path"), cap("write", "Yaz", "path", "content"),
                cap("edit", "Düzenle", "path", "old", "new"), cap("rg", "Ara", "pattern", "path"))),
        server("mcp-shell", "Kabuk", McpTransport.STDIO, "sh",
            caps = listOf(cap("run", "Komut çalıştır", "command"))),
        server("mcp-android", "Android SDK", McpTransport.STDIO, "adb",
            caps = listOf(cap("adb", "ADB komutu", "command"), cap("lint", "Lint", "variant"),
                cap("profile", "Profil", "package"))),
        server("mcp-kapi", "Yerel kapı", McpTransport.STDIO, "kapi.py",
            caps = listOf(cap("gate", "Kapı çalıştır", "gate"))),
        server("mcp-notify", "Bildirim", McpTransport.STDIO, "notify",
            caps = listOf(cap("send", "Bildirim", "title", "body"))),
    )

    // ── roller ──
    private val G = PermissionSet.WORKER
    private val L = PermissionSet.LEAD
    private val A = PermissionSet.ADMIN

    val ROLES: List<Role> = listOf(
        // yönetişim
        role("mayor", "Şehir Başkanı", RoleFamily.GOVERNANCE, Seniority.ARCHITECT, A,
            setOf(SkillId("policy"), SkillId("risk"), SkillId("budget")),
            delegate = setOf("city_manager", "ops_director", "policy_advisor"), parallel = 4),
        role("city_manager", "Şehir Müdürü", RoleFamily.GOVERNANCE, Seniority.PRINCIPAL, A,
            setOf(SkillId("policy"), SkillId("budget")),
            delegate = setOf("ops_director", "eng_lead", "sec_lead", "data_lead", "design_lead"), parallel = 3),
        role("policy_advisor", "Politika Danışmanı", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("policy"), SkillId("risk"))),
        role("risk_analyst", "Risk Analisti", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("risk"), SkillId("policy"))),
        role("ops_director", "Operasyon Müdürü", RoleFamily.OPERATIONS, Seniority.LEAD, L,
            setOf(SkillId("incident"), SkillId("observability")),
            delegate = setOf("sre", "release_mgr", "dispatcher"), parallel = 2),

        // mühendislik
        role("eng_lead", "Mühendislik Lideri", RoleFamily.ENGINEERING, Seniority.LEAD, L,
            setOf(SkillId("architecture"), SkillId("kotlin")),
            delegate = setOf("senior_android", "senior_backend", "perf_engineer"), parallel = 2),
        role("senior_android", "Kıdemli Android Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("kotlin"), SkillId("android"))),
        role("senior_backend", "Kıdemli Backend Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("backend"), SkillId("kotlin"))),
        role("perf_engineer", "Performans Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("perf_tuning"), SkillId("r8"))),
        role("qa_engineer", "QA Mühendisi", RoleFamily.ENGINEERING, Seniority.MID, G,
            setOf(SkillId("test_design"))),
        role("devops", "DevOps Mühendisi", RoleFamily.OPERATIONS, Seniority.SENIOR, G,
            setOf(SkillId("ci_cd"), SkillId("k8s"))),
        role("sre", "Güvenilirlik Mühendisi", RoleFamily.OPERATIONS, Seniority.SENIOR, L,
            setOf(SkillId("observability"), SkillId("incident"))),
        role("release_mgr", "Sürüm Yöneticisi", RoleFamily.OPERATIONS, Seniority.SENIOR, L,
            setOf(SkillId("release"), SkillId("ci_cd"))),

        // güvenlik
        role("sec_lead", "Güvenlik Lideri", RoleFamily.SECURITY, Seniority.LEAD, L,
            setOf(SkillId("appsec"), SkillId("threat_hunt")),
            delegate = setOf("sec_analyst", "appsec_engineer", "compliance_officer"), parallel = 2),
        role("sec_analyst", "Güvenlik Analisti", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("threat_hunt"), SkillId("observability"))),
        role("appsec_engineer", "Uygulama Güvenliği Mühendisi", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("appsec"), SkillId("dependency_scan"))),
        role("compliance_officer", "Uyumluluk Sorumlusu", RoleFamily.GOVERNANCE, Seniority.SENIOR, L,
            setOf(SkillId("policy"), SkillId("risk"))),
        role("dispatcher", "Acil Durum Dispeçeri", RoleFamily.OPERATIONS, Seniority.SENIOR, L,
            setOf(SkillId("incident")), parallel = 2),

        // veri
        role("data_lead", "Veri Lideri", RoleFamily.DATA, Seniority.LEAD, L,
            setOf(SkillId("data_analysis"), SkillId("ml")),
            delegate = setOf("data_analyst", "ml_engineer", "bi_dev"), parallel = 2),
        role("data_analyst", "Veri Analisti", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("data_analysis"), SkillId("bi"))),
        role("ml_engineer", "ML Mühendisi", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("ml"), SkillId("data_analysis"))),
        role("bi_dev", "BI Geliştirici", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("bi"))),

        // tasarım / içerik
        role("design_lead", "Tasarım Lideri", RoleFamily.DESIGN, Seniority.LEAD, L,
            setOf(SkillId("ux_research"), SkillId("interaction")),
            delegate = setOf("ux_designer", "a11y_specialist", "copywriter"), parallel = 2),
        role("ux_designer", "UX Tasarımcısı", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("ux_research"), SkillId("interaction"))),
        role("a11y_specialist", "Erişilebilirlik Uzmanı", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("a11y"))),
        role("copywriter", "Metin Yazarı", RoleFamily.CONTENT, Seniority.SENIOR, G,
            setOf(SkillId("copywriting"), SkillId("brand"))),
        role("tech_writer", "Teknik Yazar", RoleFamily.CONTENT, Seniority.MID, G,
            setOf(SkillId("documentation"))),

        // refah / topluluk
        role("wellbeing_lead", "Refah Lideri", RoleFamily.WELLBEING, Seniority.LEAD, L,
            setOf(SkillId("wellbeing"), SkillId("coaching")),
            delegate = setOf("coach", "community_mgr"), parallel = 2),
        role("coach", "Koç", RoleFamily.WELLBEING, Seniority.SENIOR, G,
            setOf(SkillId("coaching"))),
        role("community_mgr", "Topluluk Yöneticisi", RoleFamily.COMMUNITY, Seniority.SENIOR, G,
            setOf(SkillId("community"), SkillId("mentoring"))),
        role("mentor", "Mentor", RoleFamily.COMMUNITY, Seniority.SENIOR, G,
            setOf(SkillId("mentoring"))),
    )

    private val MCPS = MCP_SERVERS.associateBy { it.id }
    private val ROLES_BY_ID = ROLES.associateBy { it.id }

    // ── ekip planları: 6 mahalle, 8 ekip ──
    val TEAM_PLANS: List<TeamPlan> = listOf(
        TeamPlan("Meclis", "Şehir yönetimi ve politika", DistrictId("dist-merkez"),
            RoleId("mayor"),
            listOf(RoleId("city_manager"), RoleId("policy_advisor"), RoleId("risk_analyst"), RoleId("ops_director")),
            setOf(SkillId("policy"), SkillId("risk"), SkillId("budget")),
            setOf(McpServerId("mcp-notify")),
            mapOf(ModelPurpose.REASONING to ModelId("gpt-4o"), ModelPurpose.PLANNING to ModelId("claude-3-opus")),
            Budget.TEAM_DAY),

        TeamPlan("Android Ekibi", "Minis uygulaması", DistrictId("dist-teknoloji"),
            RoleId("eng_lead"),
            listOf(RoleId("senior_android"), RoleId("perf_engineer"), RoleId("qa_engineer"), RoleId("devops"), RoleId("release_mgr")),
            setOf(SkillId("kotlin"), SkillId("android"), SkillId("perf_tuning"), SkillId("r8"), SkillId("test_design")),
            setOf(McpServerId("mcp-gradle"), McpServerId("mcp-android"), McpServerId("mcp-git"), McpServerId("mcp-kapi")),
            mapOf(ModelPurpose.CODING to ModelId("claude-3-opus"), ModelPurpose.REASONING to ModelId("gpt-4o")),
            Budget.TEAM_DAY),

        TeamPlan("Platform", "Altyapı ve CI", DistrictId("dist-teknoloji"),
            RoleId("devops"),
            listOf(RoleId("sre"), RoleId("senior_backend")),
            setOf(SkillId("ci_cd"), SkillId("k8s"), SkillId("observability")),
            setOf(McpServerId("mcp-k8s"), McpServerId("mcp-github"), McpServerId("mcp-prom")),
            mapOf(ModelPurpose.TOOL_USE to ModelId("gpt-4o-mini"), ModelPurpose.REASONING to ModelId("gpt-4o")),
            Budget.TASK),

        TeamPlan("Güvenlik Masası", "7/24 izleme ve müdahale", DistrictId("dist-guvenlik"),
            RoleId("sec_lead"),
            listOf(RoleId("sec_analyst"), RoleId("appsec_engineer"), RoleId("compliance_officer"), RoleId("dispatcher")),
            setOf(SkillId("threat_hunt"), SkillId("appsec"), SkillId("dependency_scan"), SkillId("incident")),
            setOf(McpServerId("mcp-splunk"), McpServerId("mcp-sonar"), McpServerId("mcp-snyk")),
            mapOf(ModelPurpose.ANALYSIS to ModelId("claude-3-opus"), ModelPurpose.REASONING to ModelId("gpt-4o")),
            Budget.TEAM_DAY),

        TeamPlan("Veri Masası", "Analitik ve modelleme", DistrictId("dist-analitik"),
            RoleId("data_lead"),
            listOf(RoleId("data_analyst"), RoleId("ml_engineer"), RoleId("bi_dev")),
            setOf(SkillId("data_analysis"), SkillId("ml"), SkillId("bi")),
            setOf(McpServerId("mcp-sql")),
            mapOf(ModelPurpose.ANALYSIS to ModelId("gpt-4o"), ModelPurpose.CODING to ModelId("claude-3-sonnet")),
            Budget.TASK),

        TeamPlan("Tasarım Atölyesi", "Kullanıcı deneyimi", DistrictId("dist-yaratici"),
            RoleId("design_lead"),
            listOf(RoleId("ux_designer"), RoleId("a11y_specialist"), RoleId("copywriter"), RoleId("tech_writer")),
            setOf(SkillId("ux_research"), SkillId("interaction"), SkillId("a11y"), SkillId("copywriting")),
            setOf(McpServerId("mcp-figma"), McpServerId("mcp-fs")),
            mapOf(ModelPurpose.COMMUNICATION to ModelId("gpt-4o-mini"), ModelPurpose.VISION to ModelId("gpt-4v")),
            Budget.TASK),

        TeamPlan("Refah Masası", "Dinlenme ve topluluk", DistrictId("dist-yasam"),
            RoleId("wellbeing_lead"),
            listOf(RoleId("coach"), RoleId("community_mgr"), RoleId("mentor")),
            setOf(SkillId("wellbeing"), SkillId("coaching"), SkillId("community"), SkillId("mentoring")),
            setOf(McpServerId("mcp-notify")),
            mapOf(ModelPurpose.COMMUNICATION to ModelId("gpt-4o-mini")),
            Budget.TASK),
    )

    // ── harita ──
    private fun room(
        id: String, name: String, building: BuildingId, zone: ZoneId, floor: Int,
        x: Double, y: Double, type: RoomType, cap: Int = 2,
    ) = Room(RoomId(id), name, building, zone, floor, Point(x, y), cap, type)

    private fun route(from: String, to: String, type: RouteType = RouteType.CORRIDOR, m: Double = 20.0) =
        Route(RouteId("r-$from-$to"), RoomId(from), RoomId(to), type, m, (m / 1.4 * 1000).toLong())

    private val zones: List<Zone> = listOf(
        Zone(ZoneId("zone-work"), "Çalışma", ZoneType.WORK, 24, setOf("masa", "monitör")),
        Zone(ZoneId("zone-focus"), "Odak", ZoneType.FOCUS, 6, setOf("sessiz"), ZoneRules(silent = true)),
        Zone(ZoneId("zone-meet"), "Toplantı", ZoneType.MEETING, 12, setOf("tahta"), ZoneRules(needsBooking = true)),
        Zone(ZoneId("zone-rest"), "Dinlenme", ZoneType.REST, 10, setOf("kanepe", "kahve")),
        Zone(ZoneId("zone-sleep"), "Uyku", ZoneType.SLEEP, 8, setOf("yatak"), ZoneRules(silent = true)),
        Zone(ZoneId("zone-social"), "Sosyal", ZoneType.SOCIAL, 16, setOf("kafe")),
        Zone(ZoneId("zone-green"), "Yeşil alan", ZoneType.GREEN, 20, setOf("bahçe")),
        Zone(ZoneId("zone-transit"), "Ulaşım", ZoneType.TRANSIT, 30, setOf("asansör", "merdiven")),
    )

    private val rooms: List<Room> = listOf(
        // merkez
        room("room-meclis", "Meclis Salonu", BuildingId("bld-meclis"), ZoneId("zone-meet"), 1, 0.0, 0.0, RoomType.HALL, 20),
        room("room-meclis-giris", "Meclis Girişi", BuildingId("bld-meclis"), ZoneId("zone-transit"), 0, 6.0, 0.0, RoomType.ENTRANCE, 8),
        // teknoloji
        room("room-dev-1", "Geliştirme 1", BuildingId("bld-kule"), ZoneId("zone-work"), 1, 40.0, 0.0, RoomType.WORKSTATION, 6),
        room("room-dev-2", "Geliştirme 2", BuildingId("bld-kule"), ZoneId("zone-work"), 2, 40.0, 8.0, RoomType.WORKSTATION, 6),
        room("room-dev-focus", "Odak Kabini", BuildingId("bld-kule"), ZoneId("zone-focus"), 2, 46.0, 8.0, RoomType.FOCUS_BOOTH, 2),
        room("room-dev-giris", "Kule Girişi", BuildingId("bld-kule"), ZoneId("zone-transit"), 0, 34.0, 0.0, RoomType.ENTRANCE, 10),
        // güvenlik
        room("room-soc-1", "SOC 1", BuildingId("bld-soc"), ZoneId("zone-work"), 1, 80.0, 0.0, RoomType.WORKSTATION, 4),
        room("room-soc-2", "SOC 2", BuildingId("bld-soc"), ZoneId("zone-work"), 1, 86.0, 0.0, RoomType.WORKSTATION, 4),
        room("room-soc-server", "Sunucu Odası", BuildingId("bld-soc"), ZoneId("zone-focus"), 2, 86.0, 8.0, RoomType.SERVER, 2),
        // analitik
        room("room-data-1", "Veri Laboratuvarı", BuildingId("bld-lab"), ZoneId("zone-work"), 1, 40.0, 40.0, RoomType.WORKSTATION, 6),
        room("room-data-2", "Analitik Odası", BuildingId("bld-lab"), ZoneId("zone-work"), 2, 46.0, 40.0, RoomType.WORKSTATION, 4),
        // yaratıcı
        room("room-design-1", "Tasarım Stüdyosu", BuildingId("bld-studyo"), ZoneId("zone-work"), 1, 80.0, 40.0, RoomType.WORKSTATION, 6),
        room("room-design-meet", "Sunum Odası", BuildingId("bld-studyo"), ZoneId("zone-meet"), 1, 86.0, 40.0, RoomType.MEETING, 8),
        // yaşam
        room("room-home-1", "Daire 1", BuildingId("bld-yasam"), ZoneId("zone-sleep"), 1, 0.0, 60.0, RoomType.BEDROOM, 2),
        room("room-home-2", "Daire 2", BuildingId("bld-yasam"), ZoneId("zone-sleep"), 1, 6.0, 60.0, RoomType.BEDROOM, 2),
        room("room-gym", "Spor Salonu", BuildingId("bld-yasam"), ZoneId("zone-rest"), 1, 12.0, 60.0, RoomType.GYM, 8),
        room("room-cafe", "Kafeterya", BuildingId("bld-yasam"), ZoneId("zone-social"), 0, 0.0, 52.0, RoomType.KITCHEN, 16),
        room("room-plaza", "Meydan", BuildingId("bld-yasam"), ZoneId("zone-green"), 0, 12.0, 52.0, RoomType.GARDEN, 20),
    )

    private val routes: List<Route> = listOf(
        // mahalle bağlantıları (girişler üzerinden)
        route("room-meclis-giris", "room-dev-giris", m = 300.0),
        route("room-dev-giris", "room-soc-1", m = 180.0),
        route("room-dev-giris", "room-data-1", m = 220.0),
        route("room-dev-giris", "room-design-1", m = 200.0),
        route("room-meclis-giris", "room-plaza", m = 260.0),
        route("room-plaza", "room-cafe", m = 15.0),
        route("room-cafe", "room-home-1", m = 20.0),
        route("room-home-1", "room-home-2", m = 10.0),
        route("room-cafe", "room-gym", m = 15.0),
        // bina içleri
        route("room-meclis", "room-meclis-giris", m = 12.0),
        route("room-dev-1", "room-dev-2", RouteType.LIFT, 9.0),
        route("room-dev-2", "room-dev-focus", m = 6.0),
        route("room-dev-1", "room-dev-giris", m = 8.0),
        route("room-soc-1", "room-soc-2", m = 6.0),
        route("room-soc-2", "room-soc-server", RouteType.LIFT, 8.0),
        route("room-data-1", "room-data-2", m = 8.0),
        route("room-design-1", "room-design-meet", m = 8.0),
        // acil çıkış
        route("room-dev-2", "room-plaza", RouteType.EMERGENCY, 120.0),
    )

    private val buildings: List<Building> = listOf(
        Building(BuildingId("bld-meclis"), "Meclis Binası", DistrictId("dist-merkez"), BuildingKind.LANDMARK, 2,
            setOf(RoomId("room-meclis"), RoomId("room-meclis-giris")), setOf("elevator", "auditorium")),
        Building(BuildingId("bld-kule"), "Geliştirici Kulesi", DistrictId("dist-teknoloji"), BuildingKind.OFFICE, 3,
            setOf(RoomId("room-dev-1"), RoomId("room-dev-2"), RoomId("room-dev-focus"), RoomId("room-dev-giris")),
            setOf("elevator", "lab")),
        Building(BuildingId("bld-soc"), "Güvenlik Merkezi", DistrictId("dist-guvenlik"), BuildingKind.UTILITY, 3,
            setOf(RoomId("room-soc-1"), RoomId("room-soc-2"), RoomId("room-soc-server")), setOf("airgap", "generator")),
        Building(BuildingId("bld-lab"), "Veri Laboratuvarı", DistrictId("dist-analitik"), BuildingKind.LAB, 2,
            setOf(RoomId("room-data-1"), RoomId("room-data-2")), setOf("gpu", "warehouse")),
        Building(BuildingId("bld-studyo"), "Tasarım Stüdyosu", DistrictId("dist-yaratici"), BuildingKind.OFFICE, 2,
            setOf(RoomId("room-design-1"), RoomId("room-design-meet")), setOf("studio", "printer")),
        Building(BuildingId("bld-yasam"), "Yaşam Blokları", DistrictId("dist-yasam"), BuildingKind.RESIDENCE, 2,
            setOf(RoomId("room-home-1"), RoomId("room-home-2"), RoomId("room-gym"), RoomId("room-cafe"), RoomId("room-plaza")),
            setOf("garden", "cafe", "gym")),
    )

    private val districts: List<District> = listOf(
        District(DistrictId("dist-merkez"), "Merkez", "Yönetim ve koordinasyon",
            setOf("governance", "coordination"), RoomId("room-meclis"),
            setOf(BuildingId("bld-meclis")), setOf(ZoneId("zone-meet"), ZoneId("zone-transit")), 12),
        District(DistrictId("dist-teknoloji"), "Teknoloji Vadisi", "Geliştirme ve platform",
            setOf("engineering", "platform"), RoomId("room-dev-1"),
            setOf(BuildingId("bld-kule")), setOf(ZoneId("zone-work"), ZoneId("zone-focus")), 24),
        District(DistrictId("dist-guvenlik"), "Güvenlik Bölgesi", "İzleme, müdahale, uyum",
            setOf("security", "compliance"), RoomId("room-soc-1"),
            setOf(BuildingId("bld-soc")), setOf(ZoneId("zone-work"), ZoneId("zone-focus")), 16),
        District(DistrictId("dist-analitik"), "Analitik Park", "Veri ve modelleme",
            setOf("data", "analytics"), RoomId("room-data-1"),
            setOf(BuildingId("bld-lab")), setOf(ZoneId("zone-work")), 12),
        District(DistrictId("dist-yaratici"), "Yaratıcı Atölye", "Tasarım ve içerik",
            setOf("design", "content"), RoomId("room-design-1"),
            setOf(BuildingId("bld-studyo")), setOf(ZoneId("zone-work"), ZoneId("zone-meet")), 12),
        District(DistrictId("dist-yasam"), "Yaşam Vadisi", "Konut, dinlenme, topluluk",
            setOf("wellbeing", "community"), RoomId("room-plaza"),
            setOf(BuildingId("bld-yasam")), setOf(ZoneId("zone-sleep"), ZoneId("zone-rest"), ZoneId("zone-social"), ZoneId("zone-green")), 24),
    )

    val MAP: CityMap = CityMap(
        cityId = CityId("openminis-main"),
        name = "OpenMinis City",
        districts = districts.associateBy { it.id },
        buildings = buildings.associateBy { it.id },
        rooms = rooms.associateBy { it.id },
        routes = routes.associateBy { it.id },
        zones = zones.associateBy { it.id },
    )

    val CATALOG: Catalog = Catalog(
        map = MAP,
        roles = ROLES_BY_ID,
        skills = SKILLS.associateBy { it.id },
        mcp = MCPS,
        teams = TEAM_PLANS,
    )

    /** Ek katalog (11-catalog-expand.kt) ile birleşik katalog. Tek çağrı noktası. */
    fun builtin(): Catalog = CATALOG.withExtra(
        roles = ExtraCatalog.ROLES,
        skills = ExtraCatalog.SKILLS,
        mcp = ExtraCatalog.MCP,
        teams = ExtraCatalog.TEAMS,
    )
}

// ─────────────────────────────────────────────────────────── katalog birleştirme ──

/** Katalog genişletme: yeni satırlar eklenir, çakışma sessizce ezilmez — hata verir. */
fun Catalog.withExtra(
    roles: List<Role> = emptyList(),
    skills: List<Skill> = emptyList(),
    mcp: List<McpServer> = emptyList(),
    teams: List<TeamPlan> = emptyList(),
): Catalog {
    fun <K, V> merge(name: String, base: Map<K, V>, extra: List<V>, key: (V) -> K, label: (V) -> String): Map<K, V> {
        val out = LinkedHashMap(base)
        extra.forEach { item ->
            val k = key(item)
            require(!out.containsKey(k)) { "$name çakışması: ${label(item)}" }
            out[k] = item
        }
        return out
    }
    val merged = Catalog(
        map = map,
        roles = merge("rol", this.roles, roles, { it.id }, { it.id.value }),
        skills = merge("beceri", this.skills, skills, { it.id }, { it.id.value }),
        mcp = merge("MCP", this.mcp, mcp, { it.id }, { it.id.value }),
        teams = this.teams + teams,
    )
    val problems = merged.validate()
    require(problems.isEmpty()) { "katalog doğrulanamadı: $problems" }
    return merged
}
