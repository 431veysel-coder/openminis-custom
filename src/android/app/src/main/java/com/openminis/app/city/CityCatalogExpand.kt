@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 11 · Katalog genişletmesi (v4.5)
//  Yeni roller, beceriler, MCP sunucuları ve ekip planları.
//  05'teki `builtin()` bunları `withExtra(...)` ile tek katalogda birleştirir.
//  Kural: burada uydurma referans olamaz — `validate()` kırık satırı reddeder.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

private fun xr(
    id: String, name: String, family: RoleFamily, sen: Seniority,
    can: PermissionSet, skills: Set<SkillId>,
    delegate: Set<String> = emptySet(), parallel: Int = 1,
) = Role(RoleId(id), name, family, sen, can, delegate.map { RoleId(it) }.toSet(), parallel,
    mustHaveSkills = skills)

private fun xs(
    id: String, name: String, cat: SkillCategory,
    server: McpServerId? = null, cap: String? = null, needs: Set<Permission> = emptySet(),
) = Skill(SkillId(id), name, cat, server, cap, needs)

private fun xc(name: String, desc: String, vararg args: String) = McpCapability(name, desc, args.toList())

private fun xsv(id: String, name: String, transport: McpTransport, endpoint: String,
                auth: McpAuth = McpAuth(), caps: List<McpCapability>) =
    McpServer(McpServerId(id), name, transport, endpoint, caps, auth)

object ExtraCatalog {

    // ── yeni MCP sunucuları (4) ──
    val MCP: List<McpServer> = listOf(
        xsv("mcp-slack", "Ekip sohbeti", McpTransport.HTTP_SSE, "https://slack.com/api",
            McpAuth(AuthKind.ENV_BEARER, "SLACK_TOKEN"),
            listOf(xc("post", "Kanala mesaj", "channel", "text"), xc("channels", "Kanal listesi"))),
        xsv("mcp-hr", "İnsan kaynakları", McpTransport.STDIO, "hr",
            caps = listOf(xc("roster", "Kadro listesi"), xc("onboard", "Göreve başlatma", "citizen"))),
        xsv("mcp-cal", "Takvim", McpTransport.STDIO, "cal",
            caps = listOf(xc("events", "Etkinlikler", "from"), xc("book", "Toplantı ayır", "title", "room", "at"))),
        xsv("mcp-iam", "Kimlik ve erişim", McpTransport.HTTP_SSE, "https://iam.local/api",
            McpAuth(AuthKind.ENV_BEARER, "IAM_TOKEN"),
            listOf(xc("grant", "Yetki ver", "citizen", "permission"), xc("revoke", "Yetki al", "citizen", "permission"))),
        xsv("mcp-wiki", "Bilgi bankası", McpTransport.STDIO, "wiki",
            caps = listOf(xc("search", "Sayfa ara", "query"), xc("page", "Sayfa oku", "title"))),
    )

    // ── yeni beceriler (28) ──
    val SKILLS: List<Skill> = listOf(
        xs("api_design", "API tasarımı", SkillCategory.ENGINEERING),
        xs("db_tuning", "Veritabanı ayarı", SkillCategory.DATA).copy(
            mcpServer = McpServerId("mcp-sql"), capability = "explain"),
        xs("data_pipeline", "Veri hattı", SkillCategory.DATA),
        xs("test_automation", "Test otomasyonu", SkillCategory.TESTING).copy(
            mcpServer = McpServerId("mcp-gradle"), capability = "test"),
        xs("product_management", "Ürün yönetimi", SkillCategory.GOVERNANCE),
        xs("backlog_grooming", "İş listesi düzenleme", SkillCategory.GOVERNANCE),
        xs("legal_review", "Hukuki inceleme", SkillCategory.GOVERNANCE),
        xs("finance_planning", "Finansal planlama", SkillCategory.GOVERNANCE),
        xs("procurement", "Satın alma", SkillCategory.GOVERNANCE),
        xs("compliance_audit", "Uyum denetimi", SkillCategory.GOVERNANCE).copy(
            mcpServer = McpServerId("mcp-sonar"), capability = "gate"),
        xs("recruiting", "İşe alım", SkillCategory.COMMUNITY),
        xs("onboarding", "Göreve başlatma", SkillCategory.COMMUNITY).copy(
            mcpServer = McpServerId("mcp-hr"), capability = "onboard"),
        xs("training", "Eğitim", SkillCategory.COMMUNITY),
        xs("comms_pr", "İletişim ve PR", SkillCategory.CONTENT).copy(
            mcpServer = McpServerId("mcp-slack"), capability = "post"),
        xs("motion_design", "Hareketli tasarım", SkillCategory.DESIGN),
        xs("video_edit", "Video kurgu", SkillCategory.CONTENT),
        xs("ergonomics", "Ergonomi", SkillCategory.WELLBEING),
        xs("health_screening", "Sağlık taraması", SkillCategory.WELLBEING),
        xs("event_planning", "Etkinlik planlama", SkillCategory.COMMUNITY).copy(
            mcpServer = McpServerId("mcp-cal"), capability = "book"),
        xs("facility_ops", "Tesis işletimi", SkillCategory.OPERATIONS),
        xs("maintenance", "Bakım onarım", SkillCategory.OPERATIONS),
        xs("logistics", "Lojistik", SkillCategory.OPERATIONS),
        xs("incident_command", "Olay komutanlığı", SkillCategory.OPERATIONS),
        xs("vulnerability_mgmt", "Zafiyet yönetimi", SkillCategory.SECURITY).copy(
            mcpServer = McpServerId("mcp-snyk"), capability = "fixable"),
        xs("ml_research", "Araştırma", SkillCategory.DATA),
        xs("monitoring_alert", "İzleme ve uyarı", SkillCategory.OPERATIONS).copy(
            mcpServer = McpServerId("mcp-prom"), capability = "alerts"),
        xs("identity_admin", "Kimlik yönetimi", SkillCategory.SECURITY).copy(
            mcpServer = McpServerId("mcp-iam"), capability = "grant"),
    )

    // ── yeni roller (52) ──
    private val G = PermissionSet.WORKER
    private val L = PermissionSet.LEAD
    private val A = PermissionSet.ADMIN

    val ROLES: List<Role> = listOf(
        // YÖNETİŞİM (12)
        xr("chief_of_staff", "Kurmay Başkanı", RoleFamily.GOVERNANCE, Seniority.PRINCIPAL, A,
            setOf(SkillId("policy"), SkillId("risk")),
            delegate = setOf("product_manager", "finance_manager", "comms_manager", "onboarding_lead"), parallel = 3),
        xr("product_manager", "Ürün Yöneticisi", RoleFamily.GOVERNANCE, Seniority.LEAD, L,
            setOf(SkillId("product_management"), SkillId("backlog_grooming")),
            delegate = setOf("product_owner", "scrum_master", "project_coordinator"), parallel = 2),
        xr("product_owner", "Ürün Sahibi", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("product_management"), SkillId("backlog_grooming"))),
        xr("scrum_master", "Çevik Koç", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("backlog_grooming"), SkillId("mentoring"))),
        xr("project_coordinator", "Proje Koordinatörü", RoleFamily.GOVERNANCE, Seniority.MID, G,
            setOf(SkillId("backlog_grooming"), SkillId("documentation"))),
        xr("strategy_analyst", "Strateji Analisti", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("risk"), SkillId("data_analysis"))),
        xr("legal_counsel", "Hukuk Danışmanı", RoleFamily.GOVERNANCE, Seniority.SENIOR, L,
            setOf(SkillId("legal_review"), SkillId("policy"))),
        xr("finance_manager", "Finans Müdürü", RoleFamily.GOVERNANCE, Seniority.LEAD, L,
            setOf(SkillId("finance_planning"), SkillId("budget")),
            delegate = setOf("budget_analyst", "procurement_officer"), parallel = 2),
        xr("budget_analyst", "Bütçe Analisti", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("budget"), SkillId("finance_planning"))),
        xr("procurement_officer", "Satın Alma Sorumlusu", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("procurement"), SkillId("budget"))),
        xr("auditor", "Denetçi", RoleFamily.GOVERNANCE, Seniority.SENIOR, L,
            setOf(SkillId("compliance_audit"), SkillId("risk"))),
        xr("compliance_auditor", "Uyum Denetçisi", RoleFamily.GOVERNANCE, Seniority.SENIOR, G,
            setOf(SkillId("compliance_audit"), SkillId("policy"))),

        // MÜHENDİSLİK (16)
        xr("staff_engineer", "Staff Mühendis", RoleFamily.ENGINEERING, Seniority.PRINCIPAL, L,
            setOf(SkillId("architecture"), SkillId("kotlin"), SkillId("api_design")),
            delegate = setOf("senior_android", "senior_backend", "api_designer", "staff_architect"), parallel = 2),
        xr("staff_architect", "Baş Mimar", RoleFamily.ENGINEERING, Seniority.PRINCIPAL, L,
            setOf(SkillId("architecture"), SkillId("api_design")),
            delegate = setOf("staff_engineer", "design_systems_engineer"), parallel = 2),
        xr("backend_engineer", "Backend Mühendisi", RoleFamily.ENGINEERING, Seniority.MID, G,
            setOf(SkillId("backend"), SkillId("api_design"))),
        xr("api_designer", "API Tasarımcısı", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("api_design"), SkillId("backend"))),
        xr("sdk_engineer", "SDK Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("api_design"), SkillId("kotlin"))),
        xr("build_engineer", "Build Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("build_gradle"), SkillId("ci_cd"))),
        xr("graphics_engineer", "Grafik Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("perf_tuning"), SkillId("kotlin"))),
        xr("mobile_platform_engineer", "Mobil Platform Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("android"), SkillId("build_gradle"))),
        xr("security_champion", "Güvenlik Şampiyonu", RoleFamily.ENGINEERING, Seniority.MID, G,
            setOf(SkillId("appsec"), SkillId("test_design"))),
        xr("qa_automation", "Test Otomasyon Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("test_automation"), SkillId("test_design"))),
        xr("test_architect", "Test Mimarı", RoleFamily.ENGINEERING, Seniority.LEAD, L,
            setOf(SkillId("test_design"), SkillId("test_automation")),
            delegate = setOf("qa_engineer", "qa_automation"), parallel = 2),
        xr("data_engineer", "Veri Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("data_pipeline"), SkillId("db_tuning"))),
        xr("dba", "Veritabanı Yöneticisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("db_tuning"), SkillId("data_pipeline"))),
        xr("ml_researcher", "ML Araştırmacısı", RoleFamily.ENGINEERING, Seniority.PRINCIPAL, L,
            setOf(SkillId("ml_research"), SkillId("ml")),
            delegate = setOf("ml_engineer", "research_scientist"), parallel = 2),
        xr("research_lead", "Araştırma Lideri", RoleFamily.ENGINEERING, Seniority.LEAD, L,
            setOf(SkillId("ml_research"), SkillId("architecture")),
            delegate = setOf("ml_researcher", "research_scientist", "data_scientist"), parallel = 2),
        xr("robotics_engineer", "Robotik Mühendisi", RoleFamily.ENGINEERING, Seniority.SENIOR, G,
            setOf(SkillId("perf_tuning"), SkillId("api_design"))),

        // GÜVENLİK (8)
        xr("soc_manager", "SOC Yöneticisi", RoleFamily.SECURITY, Seniority.LEAD, L,
            setOf(SkillId("threat_hunt"), SkillId("observability")),
            delegate = setOf("sec_analyst", "threat_hunter", "night_analyst"), parallel = 2),
        xr("threat_hunter", "Tehdit Avcısı", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("threat_hunt"), SkillId("ml_research"))),
        xr("night_analyst", "Gece Analisti", RoleFamily.SECURITY, Seniority.MID, G,
            setOf(SkillId("threat_hunt"), SkillId("observability"))),
        xr("incident_commander", "Olay Komutanı", RoleFamily.SECURITY, Seniority.LEAD, L,
            setOf(SkillId("incident_command"), SkillId("incident")),
            delegate = setOf("dispatcher", "sec_analyst", "appsec_reviewer"), parallel = 2),
        xr("vuln_manager", "Zafiyet Yöneticisi", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("vulnerability_mgmt"), SkillId("dependency_scan"))),
        xr("appsec_reviewer", "AppSec İnceleyici", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("appsec"), SkillId("dependency_scan"))),
        xr("iam_officer", "Kimlik Yöneticisi", RoleFamily.SECURITY, Seniority.SENIOR, L,
            setOf(SkillId("identity_admin"), SkillId("compliance_audit"))),
        xr("pen_tester", "Sızma Test Uzmanı", RoleFamily.SECURITY, Seniority.SENIOR, G,
            setOf(SkillId("appsec"), SkillId("threat_hunt"))),

        // VERİ (5)
        xr("data_scientist", "Veri Bilimci", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("data_analysis"), SkillId("ml"))),
        xr("analytics_engineer", "Analitik Mühendisi", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("data_pipeline"), SkillId("bi"))),
        xr("data_steward", "Veri Sorumlusu", RoleFamily.DATA, Seniority.SENIOR, L,
            setOf(SkillId("data_analysis"), SkillId("compliance_audit"))),
        xr("ml_ops", "MLOps Mühendisi", RoleFamily.DATA, Seniority.SENIOR, G,
            setOf(SkillId("ml"), SkillId("ci_cd"))),
        xr("research_scientist", "Araştırma Bilimci", RoleFamily.DATA, Seniority.PRINCIPAL, G,
            setOf(SkillId("ml_research"), SkillId("data_analysis"))),

        // TASARIM (5)
        xr("ui_designer", "Arayüz Tasarımcısı", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("interaction"), SkillId("ux_research"))),
        xr("design_systems_engineer", "Tasarım Sistemi Mühendisi", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("interaction"), SkillId("documentation"))),
        xr("motion_designer", "Hareket Tasarımcısı", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("motion_design"), SkillId("interaction"))),
        xr("brand_designer", "Marka Tasarımcısı", RoleFamily.DESIGN, Seniority.SENIOR, G,
            setOf(SkillId("brand"), SkillId("motion_design"))),
        xr("ux_writer", "UX Yazarı", RoleFamily.DESIGN, Seniority.MID, G,
            setOf(SkillId("copywriting"), SkillId("interaction"))),

        // İÇERİK (4)
        xr("comms_manager", "İletişim Müdürü", RoleFamily.CONTENT, Seniority.LEAD, L,
            setOf(SkillId("comms_pr"), SkillId("copywriting")),
            delegate = setOf("pr_specialist", "social_manager", "content_strategist"), parallel = 2),
        xr("pr_specialist", "Basın Sorumlusu", RoleFamily.CONTENT, Seniority.SENIOR, G,
            setOf(SkillId("comms_pr"), SkillId("copywriting"))),
        xr("social_manager", "Sosyal Medya Yöneticisi", RoleFamily.CONTENT, Seniority.SENIOR, G,
            setOf(SkillId("comms_pr"), SkillId("community"))),
        xr("video_editor", "Video Kurgu Uzmanı", RoleFamily.CONTENT, Seniority.SENIOR, G,
            setOf(SkillId("video_edit"), SkillId("motion_design"))),
        xr("content_strategist", "İçerik Stratejisti", RoleFamily.CONTENT, Seniority.SENIOR, G,
            setOf(SkillId("copywriting"), SkillId("brand"))),

        // OPERASYON (7)
        xr("facility_manager", "Tesis Müdürü", RoleFamily.OPERATIONS, Seniority.LEAD, L,
            setOf(SkillId("facility_ops"), SkillId("maintenance")),
            delegate = setOf("maintenance_tech", "logistics_coordinator", "helpdesk"), parallel = 2),
        xr("maintenance_tech", "Bakım Teknisyeni", RoleFamily.OPERATIONS, Seniority.MID, G,
            setOf(SkillId("maintenance"), SkillId("facility_ops"))),
        xr("logistics_coordinator", "Lojistik Koordinatörü", RoleFamily.OPERATIONS, Seniority.SENIOR, G,
            setOf(SkillId("logistics"), SkillId("facility_ops"))),
        xr("monitoring_engineer", "İzleme Mühendisi", RoleFamily.OPERATIONS, Seniority.SENIOR, G,
            setOf(SkillId("monitoring_alert"), SkillId("observability"))),
        xr("helpdesk", "Destek Masası", RoleFamily.OPERATIONS, Seniority.MID, G,
            setOf(SkillId("facility_ops"), SkillId("documentation"))),
        xr("shift_supervisor", "Vardiya Şefi", RoleFamily.OPERATIONS, Seniority.SENIOR, L,
            setOf(SkillId("incident_command"), SkillId("monitoring_alert"))),
        xr("fleet_coordinator", "Filo Koordinatörü", RoleFamily.OPERATIONS, Seniority.MID, G,
            setOf(SkillId("logistics"), SkillId("monitoring_alert"))),

        // REFAH (4)
        xr("physiotherapist", "Fizyoterapist", RoleFamily.WELLBEING, Seniority.SENIOR, G,
            setOf(SkillId("ergonomics"), SkillId("coaching"))),
        xr("health_screener", "Sağlık Tarayıcı", RoleFamily.WELLBEING, Seniority.MID, G,
            setOf(SkillId("health_screening"), SkillId("wellbeing"))),
        xr("nutrition_coach", "Beslenme Koçu", RoleFamily.WELLBEING, Seniority.MID, G,
            setOf(SkillId("wellbeing"), SkillId("coaching"))),
        xr("sleep_coach", "Uyku Koçu", RoleFamily.WELLBEING, Seniority.SENIOR, G,
            setOf(SkillId("wellbeing"), SkillId("health_screening"))),

        // TOPLULUK (6)
        xr("recruiter", "İşe Alım Uzmanı", RoleFamily.COMMUNITY, Seniority.SENIOR, G,
            setOf(SkillId("recruiting"), SkillId("documentation"))),
        xr("onboarding_lead", "Göreve Başlatma Lideri", RoleFamily.COMMUNITY, Seniority.LEAD, L,
            setOf(SkillId("onboarding"), SkillId("training")),
            delegate = setOf("onboarding_specialist", "trainer"), parallel = 2),
        xr("onboarding_specialist", "Göreve Başlatma Uzmanı", RoleFamily.COMMUNITY, Seniority.MID, G,
            setOf(SkillId("onboarding"), SkillId("mentoring"))),
        xr("trainer", "Eğitmen", RoleFamily.COMMUNITY, Seniority.SENIOR, G,
            setOf(SkillId("training"), SkillId("documentation"))),
        xr("event_manager", "Etkinlik Yöneticisi", RoleFamily.COMMUNITY, Seniority.SENIOR, L,
            setOf(SkillId("event_planning"), SkillId("community"))),
        xr("archivist", "Arşivci", RoleFamily.COMMUNITY, Seniority.MID, G,
            setOf(SkillId("documentation"), SkillId("data_pipeline"))),
    )

    // ── ekip planları (20 yeni; toplam 27) ──
    private val REASON = ModelId("gpt-4o")
    private val CODE = ModelId("claude-3-opus")
    private val FAST = ModelId("gpt-4o-mini")

    private fun plan(
        name: String, purpose: String, district: String, leader: String, vararg members: String,
        skills: Set<SkillId>, mcps: Set<McpServerId>, models: Map<ModelPurpose, ModelId> = mapOf(ModelPurpose.REASONING to REASON),
        budget: Budget = Budget.TASK,
    ) = TeamPlan(name, purpose, DistrictId(district), RoleId(leader),
        members.map { RoleId(it) }.toList(), skills, mcps, models, budget)

    val TEAMS: List<TeamPlan> = listOf(
        plan("Backend Servisleri", "API ve servisler", "dist-teknoloji", "staff_engineer",
            "senior_backend", "backend_engineer", "api_designer", "dba", "test_architect",
            skills = setOf(SkillId("backend"), SkillId("api_design"), SkillId("db_tuning"), SkillId("test_design")),
            mcps = setOf(McpServerId("mcp-sql"), McpServerId("mcp-gradle"), McpServerId("mcp-git")),
            models = mapOf(ModelPurpose.CODING to CODE, ModelPurpose.REASONING to REASON)),

        plan("SDK ve Araçlar", "İstemci kütüphaneleri", "dist-teknoloji", "sdk_engineer",
            "api_designer", "build_engineer", "mobile_platform_engineer", "graphics_engineer",
            skills = setOf(SkillId("api_design"), SkillId("kotlin"), SkillId("build_gradle"), SkillId("perf_tuning")),
            mcps = setOf(McpServerId("mcp-gradle"), McpServerId("mcp-git"), McpServerId("mcp-android")),
            models = mapOf(ModelPurpose.CODING to CODE, ModelPurpose.REASONING to REASON)),

        plan("R&D Laboratuvarı", "Araştırma ve prototip", "dist-teknoloji", "research_lead",
            "ml_researcher", "research_scientist", "ml_engineer", "data_scientist", "robotics_engineer",
            skills = setOf(SkillId("ml_research"), SkillId("ml"), SkillId("data_analysis"), SkillId("architecture")),
            mcps = setOf(McpServerId("mcp-sql"), McpServerId("mcp-fs"), McpServerId("mcp-shell")),
            models = mapOf(ModelPurpose.ANALYSIS to CODE, ModelPurpose.REASONING to REASON)),

        plan("Kalite Masası", "Test stratejisi ve kapılar", "dist-teknoloji", "test_architect",
            "qa_engineer", "qa_automation", "security_champion",
            skills = setOf(SkillId("test_design"), SkillId("test_automation"), SkillId("appsec")),
            mcps = setOf(McpServerId("mcp-gradle"), McpServerId("mcp-android"), McpServerId("mcp-kapi")),
            models = mapOf(ModelPurpose.CODING to CODE, ModelPurpose.TOOL_USE to FAST)),

        plan("Platform İzleme", "Metrik, log, nöbet", "dist-teknoloji", "monitoring_engineer",
            "sre", "shift_supervisor", "sre",
            skills = setOf(SkillId("observability"), SkillId("monitoring_alert"), SkillId("incident_command")),
            mcps = setOf(McpServerId("mcp-prom"), McpServerId("mcp-k8s")),
            models = mapOf(ModelPurpose.ANALYSIS to REASON, ModelPurpose.TOOL_USE to FAST)),

        plan("Veri Mühendisliği", "Veri hattı ve ambar", "dist-analitik", "data_engineer",
            "dba", "analytics_engineer", "data_steward",
            skills = setOf(SkillId("data_pipeline"), SkillId("db_tuning"), SkillId("bi")),
            mcps = setOf(McpServerId("mcp-sql")),
            models = mapOf(ModelPurpose.CODING to CODE, ModelPurpose.ANALYSIS to REASON)),

        plan("Veri Bilimi", "Model ve deney", "dist-analitik", "data_scientist",
            "ml_engineer", "ml_ops", "research_scientist",
            skills = setOf(SkillId("ml"), SkillId("ml_research"), SkillId("data_analysis"), SkillId("ci_cd")),
            mcps = setOf(McpServerId("mcp-sql"), McpServerId("mcp-git")),
            models = mapOf(ModelPurpose.ANALYSIS to CODE, ModelPurpose.REASONING to REASON)),

        plan("Ürün Ofisi", "Ürün stratejisi ve backlog", "dist-merkez", "product_manager",
            "product_owner", "scrum_master", "project_coordinator", "strategy_analyst",
            skills = setOf(SkillId("product_management"), SkillId("backlog_grooming"), SkillId("risk")),
            mcps = setOf(McpServerId("mcp-notify"), McpServerId("mcp-wiki")),
            models = mapOf(ModelPurpose.PLANNING to CODE, ModelPurpose.COMMUNICATION to FAST)),

        plan("Hukuk & Uyum", "Mevzuat, sözleşme, uyum", "dist-merkez", "legal_counsel",
            "compliance_officer", "auditor", "policy_advisor", "compliance_auditor",
            skills = setOf(SkillId("legal_review"), SkillId("policy"), SkillId("compliance_audit")),
            mcps = setOf(McpServerId("mcp-wiki"), McpServerId("mcp-notify")),
            models = mapOf(ModelPurpose.REASONING to REASON, ModelPurpose.ANALYSIS to REASON)),

        plan("Finans", "Bütçe, satın alma", "dist-merkez", "finance_manager",
            "budget_analyst", "procurement_officer",
            skills = setOf(SkillId("finance_planning"), SkillId("budget"), SkillId("procurement")),
            mcps = setOf(McpServerId("mcp-wiki")),
            models = mapOf(ModelPurpose.ANALYSIS to REASON, ModelPurpose.PLANNING to CODE)),

        plan("Yetenek & Onboarding", "İşe alım, eğitim", "dist-merkez", "onboarding_lead",
            "recruiter", "onboarding_specialist", "trainer", "archivist",
            skills = setOf(SkillId("recruiting"), SkillId("onboarding"), SkillId("training"), SkillId("documentation")),
            mcps = setOf(McpServerId("mcp-hr"), McpServerId("mcp-wiki")),
            models = mapOf(ModelPurpose.COMMUNICATION to FAST, ModelPurpose.REASONING to REASON)),

        plan("İletişim & PR", "Duyuru, basın, sosyal", "dist-yaratici", "comms_manager",
            "pr_specialist", "social_manager", "content_strategist",
            skills = setOf(SkillId("comms_pr"), SkillId("copywriting"), SkillId("brand")),
            mcps = setOf(McpServerId("mcp-slack"), McpServerId("mcp-wiki")),
            models = mapOf(ModelPurpose.COMMUNICATION to REASON, ModelPurpose.PLANNING to FAST)),

        plan("Marka & Video", "Kimlik, hareket, video", "dist-yaratici", "brand_designer",
            "motion_designer", "video_editor", "ux_writer",
            skills = setOf(SkillId("brand"), SkillId("motion_design"), SkillId("video_edit"), SkillId("copywriting")),
            mcps = setOf(McpServerId("mcp-figma"), McpServerId("mcp-fs")),
            models = mapOf(ModelPurpose.PLANNING to CODE, ModelPurpose.VISION to REASON)),

        plan("Tasarım Sistemi", "Bileşen kütüphanesi", "dist-yaratici", "design_systems_engineer",
            "ui_designer", "a11y_specialist", "ux_writer", "tech_writer",
            skills = setOf(SkillId("interaction"), SkillId("a11y"), SkillId("documentation")),
            mcps = setOf(McpServerId("mcp-figma"), McpServerId("mcp-fs")),
            models = mapOf(ModelPurpose.REASONING to REASON, ModelPurpose.COMMUNICATION to FAST)),

        plan("SOC Gece Vardiyası", "7/24 kesintisiz izleme", "dist-guvenlik", "soc_manager",
            "threat_hunter", "night_analyst", "vuln_manager", "night_analyst",
            skills = setOf(SkillId("threat_hunt"), SkillId("vulnerability_mgmt"), SkillId("observability")),
            mcps = setOf(McpServerId("mcp-splunk"), McpServerId("mcp-snyk"), McpServerId("mcp-prom")),
            models = mapOf(ModelPurpose.ANALYSIS to CODE, ModelPurpose.REASONING to REASON),
            budget = Budget.TEAM_DAY),

        plan("Olay Müdahale", "Kriz komutası", "dist-guvenlik", "incident_commander",
            "dispatcher", "sec_analyst", "appsec_reviewer", "pen_tester",
            skills = setOf(SkillId("incident_command"), SkillId("incident"), SkillId("appsec")),
            mcps = setOf(McpServerId("mcp-splunk"), McpServerId("mcp-fs"), McpServerId("mcp-shell")),
            models = mapOf(ModelPurpose.REASONING to CODE, ModelPurpose.TOOL_USE to FAST),
            budget = Budget.TEAM_DAY),

        plan("Kimlik & Erişim", "Yetki, kimlik, denetim", "dist-guvenlik", "iam_officer",
            "compliance_auditor", "auditor", "sec_analyst",
            skills = setOf(SkillId("identity_admin"), SkillId("compliance_audit"), SkillId("risk")),
            mcps = setOf(McpServerId("mcp-iam"), McpServerId("mcp-splunk")),
            models = mapOf(ModelPurpose.REASONING to REASON, ModelPurpose.ANALYSIS to REASON)),

        plan("Sağlık & Ergonomi", "Ergonomi, tarama, uyku", "dist-yasam", "physiotherapist",
            "health_screener", "nutrition_coach", "sleep_coach",
            skills = setOf(SkillId("ergonomics"), SkillId("health_screening"), SkillId("wellbeing")),
            mcps = setOf(McpServerId("mcp-notify")),
            models = mapOf(ModelPurpose.COMMUNICATION to FAST)),

        plan("Etkinlik & Kültür", "Etkinlik, topluluk, tören", "dist-yasam", "event_manager",
            "community_mgr", "mentor", "social_manager",
            skills = setOf(SkillId("event_planning"), SkillId("community"), SkillId("mentoring")),
            mcps = setOf(McpServerId("mcp-cal"), McpServerId("mcp-notify")),
            models = mapOf(ModelPurpose.COMMUNICATION to REASON)),

        plan("Tesis & Bakım", "Bina, onarım, lojistik", "dist-yasam", "facility_manager",
            "maintenance_tech", "logistics_coordinator", "helpdesk", "fleet_coordinator",
            skills = setOf(SkillId("facility_ops"), SkillId("maintenance"), SkillId("logistics")),
            mcps = setOf(McpServerId("mcp-shell"), McpServerId("mcp-notify")),
            models = mapOf(ModelPurpose.TOOL_USE to FAST, ModelPurpose.REASONING to REASON)),
    )
}
