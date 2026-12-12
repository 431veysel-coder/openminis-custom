package com.openminis.app.agent.team

import com.openminis.app.data.team.RoleAssignment
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import java.util.UUID

/**
 * [2026-12-12] **Team 2.0 hazır ekip şablonları — saf katalog.**
 *
 * ## Nereden geldi
 *
 * Kullanıcının yerel "Team 2.0" paketi 8 şablon ve 66 üye yuvası getirdi. Paket
 * olduğu gibi alınamazdı, iki ölçülmüş sebeple:
 *
 *  1. **54 rol anahtarının 49'u** bu projede yok. Doğrudan üyeye yazılsaydı
 *     [MemberToolBelt] onları "genel" kemere düşürür ("güvenlik denetçisi" tam
 *     yetkiyle çalışır) ve arayüzde `supply_chain_auditor` gibi ham anahtarlar
 *     görünürdü. Çeviri [TeamRoleAlias]'ta; burada anahtarlar çevrilmiş durur.
 *  2. **10 üyeli kadro** cihaz gerçeğini yok sayıyordu: eşzamanlı tavan
 *     [TeamRoles.HARD_MAX_PARALLEL] (5). 10 üye "seçili" gelip koşuda 5'e
 *     düşerse kullanıcı "ekip bozuk" sanır. Şablon bunu **koşu öncesi** söyler.
 *
 * Model/sağlayıcı **uydurulmaz**: alanlar boş kalır, atama mevcut seçiciden.
 *
 * ## Varsayılan davranış (şartname §4)
 *
 * Şablon seçildiğinde **bütün yuvalar seçili** gelir; kullanıcı çalıştırmadan
 * önce seçimi azaltabilir. Boş bırakılan yuva arayüzde açıkça görünür.
 */
object TeamTemplateCatalog {

    data class MemberSlot(
        val slotId: String,
        val displayName: String,
        /** **Çevrilmiş** rol anahtarı: [TeamRoles] kataloğunda var olan bir anahtar. */
        val roleKey: String,
        val categoryKey: String,
        val selectedByDefault: Boolean = true,
        val required: Boolean = false,
    )

    data class Template(
        val id: String,
        val name: String,
        val description: String,
        val defaultMode: TeamMode,
        /** Koşuda aynı anda konuşacak üye sayısı; sert tavan [TeamRoles.HARD_MAX_PARALLEL]. */
        val waveSize: Int,
        val slots: List<MemberSlot>,
    )

    /** Atama sonucu: ekip + **dürüst** uyarılar (sessiz kırpma yok). */
    data class Assignment(val team: Team, val warnings: List<String>)

    /** Kadro eşzamanlı tavana sığmıyorsa söylenir; kırpma koşuda değil, sırada. */
    private fun oversizeWarning(t: Template): String? =
        if (t.slots.size <= TeamRoles.HARD_MAX_PARALLEL) null else
            "${t.name}: ${t.slots.size} üye seçili, eşzamanlı tavan " +
                "${TeamRoles.HARD_MAX_PARALLEL} — kadro korunur, koşu sırayla yürür."

    val templates: List<Template> = listOf(
        Template(
            id = "software_delivery",
            name = "Yazılım Geliştirme Ekibi",
            description = "Mimari, geliştirme, test, güvenlik ve dokümantasyon.",
            defaultMode = TeamMode.HANDOFF,
            waveSize = 3,
            slots = listOf(
                MemberSlot("architect", "Sistem Mimarı", "engineer", "kod"),
                MemberSlot("android", "Android/Kotlin Geliştiricisi", "engineer", "kod"),
                MemberSlot("backend", "Backend Geliştiricisi", "engineer", "kod"),
                MemberSlot("frontend", "Frontend Geliştiricisi", "engineer", "kod"),
                MemberSlot("qa", "Test Mühendisi", "tester", "kod"),
                MemberSlot("reviewer", "Kod Denetçisi", "reviewer", "kod"),
                MemberSlot("security", "Güvenlik Mühendisi", "security", "guvenlik"),
                MemberSlot("performance", "Performans Mühendisi", "engineer", "kod"),
                MemberSlot("writer", "Teknik Yazar", "documenter", "yazi"),
                MemberSlot("chair", "Konsey Başkanı", "synthesizer", "karar"),
            ),
        ),
        Template(
            id = "android_app",
            name = "Android Uygulama Ekibi",
            description = "Android mimarisi ve gerçek cihaz uyumluluğu.",
            defaultMode = TeamMode.HANDOFF,
            waveSize = 3,
            slots = listOf(
                MemberSlot("architect", "Android Mimarı", "engineer", "kod"),
                MemberSlot("kotlin", "Kotlin Geliştiricisi", "engineer", "kod"),
                MemberSlot("compose", "Compose/UI Geliştiricisi", "engineer", "tasarim"),
                MemberSlot("permissions", "Android İzinleri Uzmanı", "privacy", "guvenlik"),
                MemberSlot("device", "Cihaz Uyumluluk Testçisi", "tester", "kod"),
                MemberSlot("memory", "Bellek ve Performans Uzmanı", "engineer", "veri"),
                MemberSlot("security", "Güvenlik Denetçisi", "security", "guvenlik"),
                MemberSlot("a11y", "Erişilebilirlik Uzmanı", "accessibility", "tasarim"),
                MemberSlot("qa", "QA/Test Otomasyon", "tester", "kod"),
                MemberSlot("reporter", "Raporlayıcı", "documenter", "yazi"),
            ),
        ),
        Template(
            id = "research_validation",
            name = "Araştırma ve Doğrulama Ekibi",
            description = "Bağımsız araştırma, kaynak kontrolü ve sentez.",
            defaultMode = TeamMode.COUNCIL,
            waveSize = 3,
            slots = listOf(
                MemberSlot("lead", "Ana Araştırmacı", "researcher", "arastirma"),
                MemberSlot("independent", "Bağımsız Araştırmacı", "researcher", "arastirma"),
                MemberSlot("source", "Kaynak Doğrulayıcı", "fact_checker", "arastirma"),
                MemberSlot("evidence", "Kanıt Değerlendirici", "fact_checker", "veri"),
                MemberSlot("counter", "Karşı Görüş Araştırmacısı", "researcher", "arastirma"),
                MemberSlot("stats", "İstatistikçi", "analyst", "veri"),
                MemberSlot("synthesis", "Sentezci", "synthesizer", "arastirma"),
                MemberSlot("chair", "Konsey Başkanı", "synthesizer", "karar"),
            ),
        ),
        Template(
            id = "product_design",
            name = "Ürün ve Tasarım Ekibi",
            description = "Ürün kapsamı, UX, UI ve kullanılabilirlik.",
            defaultMode = TeamMode.COUNCIL,
            waveSize = 3,
            slots = listOf(
                MemberSlot("product", "Ürün Yöneticisi", "product", "urun"),
                MemberSlot("ux", "UX Araştırmacısı", "ux_designer", "tasarim"),
                MemberSlot("ui", "UI Tasarımcısı", "ux_designer", "tasarim"),
                MemberSlot("a11y", "Erişilebilirlik Uzmanı", "accessibility", "tasarim"),
                MemberSlot("critic", "Kullanılabilirlik Eleştirmeni", "critic", "urun"),
                MemberSlot("feasibility", "Teknik Uygulanabilirlik Uzmanı", "engineer", "kod"),
                MemberSlot("tester", "Testçi", "tester", "kod"),
                MemberSlot("synthesis", "Sentezci", "synthesizer", "arastirma"),
            ),
        ),
        Template(
            id = "security_audit",
            name = "Güvenlik Denetim Ekibi",
            description = "Tehdit modeli, izin, gizlilik ve bağımlılık denetimi.",
            defaultMode = TeamMode.COUNCIL,
            waveSize = 3,
            slots = listOf(
                MemberSlot("lead", "Güvenlik Lideri", "security", "guvenlik"),
                MemberSlot("threat", "Tehdit Modelleyici", "security", "guvenlik"),
                MemberSlot("permission", "Android İzin Denetçisi", "privacy", "guvenlik"),
                MemberSlot("privacy", "Gizlilik Denetçisi", "privacy", "guvenlik"),
                MemberSlot("code", "Kod Güvenlik Denetçisi", "security", "guvenlik"),
                MemberSlot("supply", "Tedarik Zinciri Denetçisi", "security", "guvenlik"),
                MemberSlot("surface", "Saldırı Yüzeyi Değerlendiricisi", "security", "guvenlik"),
                MemberSlot("reporter", "Raporlayıcı", "documenter", "yazi"),
            ),
        ),
        Template(
            id = "data_analysis",
            name = "Veri Analizi Ekibi",
            description = "Veri kalitesi, istatistik, analiz ve görselleştirme.",
            defaultMode = TeamMode.HANDOFF,
            waveSize = 3,
            slots = listOf(
                MemberSlot("analyst", "Veri Analisti", "analyst", "veri"),
                MemberSlot("engineer", "Veri Mühendisi", "data_engineer", "veri"),
                MemberSlot("stats", "İstatistikçi", "analyst", "veri"),
                MemberSlot("quality", "Veri Kalite Denetçisi", "analyst", "veri"),
                MemberSlot("visual", "Görselleştirme Uzmanı", "analyst", "veri"),
                MemberSlot("critic", "Hipotez Eleştirmeni", "critic", "arastirma"),
                MemberSlot("synthesis", "Sentezci", "synthesizer", "arastirma"),
            ),
        ),
        Template(
            id = "business_finance",
            name = "İş ve Finans Araştırma Ekibi",
            description = "Pazar, finans, risk ve iş modeli analizi.",
            defaultMode = TeamMode.COUNCIL,
            waveSize = 3,
            slots = listOf(
                MemberSlot("market", "Pazar Araştırmacısı", "researcher", "arastirma"),
                MemberSlot("finance", "Finansal Analist", "analyst", "finans"),
                MemberSlot("risk", "Risk Analisti", "security", "finans"),
                MemberSlot("model", "İş Modeli Analisti", "product", "urun"),
                MemberSlot("competition", "Rekabet Araştırmacısı", "researcher", "arastirma"),
                MemberSlot("data", "Veri Doğrulayıcı", "fact_checker", "veri"),
                MemberSlot("counter", "Karşı Görüş Uzmanı", "adversary", "urun"),
                MemberSlot("synthesis", "Sentezci", "synthesizer", "arastirma"),
            ),
        ),
        Template(
            id = "general_council",
            name = "Genel Amaçlı Konsey",
            description = "Genel araştırma, eleştiri, risk ve ortak karar.",
            defaultMode = TeamMode.COUNCIL,
            waveSize = 3,
            slots = listOf(
                MemberSlot("research", "Araştırmacı", "researcher", "arastirma"),
                MemberSlot("expert", "Alan Uzmanı", "researcher", "arastirma"),
                MemberSlot("critic", "Bağımsız Eleştirmen", "critic", "urun"),
                MemberSlot("risk", "Risk Değerlendirici", "security", "guvenlik"),
                MemberSlot("fact", "Kaynak Doğrulayıcı", "fact_checker", "arastirma"),
                MemberSlot("synthesis", "Sentezci", "synthesizer", "arastirma"),
                MemberSlot("chair", "Konsey Başkanı", "synthesizer", "karar"),
            ),
        ),
    )

    fun find(id: String): Template? = templates.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

    /** Bütün şablonların kullandığı rol anahtarları — test ve kapı bunu okur. */
    fun roleKeys(): Set<String> = templates.flatMap { t -> t.slots.map { it.roleKey } }.toSet()

    /**
     * Şablondan ekip üretir. `selectedSlotIds` null = **hepsi seçili**.
     *
     * Bilinmeyen yuva kimliği sessizce yutulmaz: uyarı listesine yazılır.
     */
    fun createTeam(
        templateId: String,
        selectedSlotIds: Set<String>? = null,
        teamName: String? = null,
    ): Assignment? {
        val template = find(templateId) ?: return null
        val warnings = ArrayList<String>()
        oversizeWarning(template)?.let { warnings += it }

        val unknown = selectedSlotIds
            ?.filterNot { id -> template.slots.any { it.slotId == id } }
            .orEmpty()
        if (unknown.isNotEmpty()) {
            warnings += "Bilinmeyen yuva: ${unknown.joinToString(", ")} — yok sayıldı."
        }

        val chosen = template.slots.filter { slot ->
            if (selectedSlotIds == null) slot.selectedByDefault
            else (slot.slotId in selectedSlotIds) || slot.required
        }
        if (chosen.isEmpty()) warnings += "Hiç yuva seçilmedi; ekip üyesiz açıldı."

        val members = chosen.map { slot ->
            TeamMember(
                name = slot.displayName,
                role = slot.roleKey,
                // Sağlayıcı/model UYDURULMAZ: kullanıcının hesabındaki
                // seçeneklerden atanana kadar boş kalır.
                providerInstanceId = null,
                modelId = null,
                // Boş kemer = rolün güvenli varsayılanı ([MemberToolBelt]).
                tools = emptyList(),
                scope = "workspace",
            )
        }
        val assignments = chosen.map { slot ->
            RoleAssignment(
                topic = slot.categoryKey,
                role = slot.roleKey,
                members = listOf(slot.displayName),
            )
        }
        val team = Team(
            id = UUID.randomUUID().toString(),
            name = (teamName?.trim()?.take(Team.MAX_NAME_CHARS)?.takeIf { it.isNotBlank() })
                ?: template.name,
            members = members,
            mode = template.defaultMode,
            waveSize = template.waveSize,
            roleAssignments = assignments,
        )
        return Assignment(team, warnings)
    }
}
