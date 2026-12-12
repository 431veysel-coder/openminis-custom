package com.openminis.app.agent.team

/**
 * [2026-12-12] **Team 2.0 paketinin rol adları → mevcut [TeamRoles] anahtarları.**
 *
 * ## Ölçülen sorun
 *
 * Yerel Team 2.0 paketi 8 şablon ve **54 ayrı rol anahtarı** getiriyor
 * (`system_architect`, `android_engineer`, `council_chair`, `qa_automation`…).
 * Mevcut katalogda 18 rol var ve paketin anahtarlarından yalnız **5'i** orada:
 * `researcher`, `fact_checker`, `synthesizer`, `tester`, `data_engineer`.
 *
 * Kalan 49 anahtar doğrudan üyeye yazılsaydı iki sessiz arıza olurdu:
 *
 *  1. [MemberToolBelt] bilinmeyen rolü **genel kemere** düşürüyor — "güvenlik
 *     denetçisi" tam yetkiyle çalışır, kimse fark etmez.
 *  2. Arayüz rol etiketini anahtardan üretiyor → kullanıcı `supply_chain_auditor`
 *     okur. Şartname bunu açıkça yasaklıyor: "sessizce başka role dönüştürmez."
 *
 * ## Kural
 *
 * Bu tablo **tek çeviri noktasıdır**. Paket anahtarı burada yoksa katalog onu
 * kullanmaz ([TeamTemplateCatalog] testi bunu kırmızı yapar). Yeni bir anahtar
 * gerekiyorsa önce [TeamRoles]'a gerçek rol + [MemberToolBelt] kemeri eklenir;
 * buraya "yakın bir şey" yazmak, sessiz dönüşümü geri getirir.
 */
object TeamRoleAlias {

    /**
     * Paket anahtarı → mevcut rol anahtarı.
     *
     * Eşleme **işin ne olduğuna** göre, ad benzerliğine göre değil. Örnek:
     * `risk_assessor` → `security` (risk değerlendirmesi sızıntı/izin arar),
     * `visualization_expert` → `analyst` (sayıyı görselleştirir, ölçer).
     */
    val map: Map<String, String> = mapOf(
        // Zaten var olanlar — kimlik eşlemesi, tabloda görünür kalsın diye yazılı.
        "researcher" to "researcher",
        "fact_checker" to "fact_checker",
        "synthesizer" to "synthesizer",
        "tester" to "tester",
        "data_engineer" to "data_engineer",

        // Yazılım
        "system_architect" to "engineer",
        "android_architect" to "engineer",
        "android_engineer" to "engineer",
        "kotlin_engineer" to "engineer",
        "compose_engineer" to "engineer",
        "backend_engineer" to "engineer",
        "frontend_engineer" to "engineer",
        "memory_engineer" to "engineer",
        "performance_engineer" to "engineer",
        "technical_feasibility" to "engineer",
        "code_reviewer" to "reviewer",
        "qa_engineer" to "tester",
        "qa_automation" to "tester",
        "device_tester" to "tester",

        // Güvenlik ve gizlilik
        "security_engineer" to "security",
        "security_auditor" to "security",
        "security_lead" to "security",
        "code_security_auditor" to "security",
        "threat_modeler" to "security",
        "attack_surface_analyst" to "security",
        "supply_chain_auditor" to "security",
        "risk_analyst" to "security",
        "risk_assessor" to "security",
        "permission_auditor" to "privacy",
        "privacy_auditor" to "privacy",

        // Araştırma
        "lead_researcher" to "researcher",
        "independent_researcher" to "researcher",
        "counter_researcher" to "researcher",
        "market_researcher" to "researcher",
        "competitor_researcher" to "researcher",
        "domain_expert" to "researcher",
        "source_verifier" to "fact_checker",
        "data_verifier" to "fact_checker",
        "evidence_analyst" to "fact_checker",
        "council_chair" to "synthesizer",

        // Veri
        "data_analyst" to "analyst",
        "statistician" to "analyst",
        "data_quality_auditor" to "analyst",
        "visualization_expert" to "analyst",
        "financial_analyst" to "analyst",

        // Ürün ve tasarım
        "product_manager" to "product",
        "business_model_analyst" to "product",
        "ux_researcher" to "ux_designer",
        "ui_designer" to "ux_designer",
        "accessibility_expert" to "accessibility",

        // Karşı görüş ve yazı
        "independent_critic" to "critic",
        "hypothesis_critic" to "critic",
        "usability_critic" to "critic",
        "counter_view_analyst" to "adversary",
        "technical_writer" to "documenter",
    )

    /** Paket anahtarını mevcut role çevirir; bilinmeyen anahtar `null` — sessiz dönüşüm yok. */
    fun resolve(packageKey: String): String? = map[packageKey.trim()]

    /** Çevrilemeyen anahtarlar — katalog bunları kullanmamalı (test kırmızı yapar). */
    fun unmapped(keys: Collection<String>): List<String> =
        keys.map { it.trim() }.filter { it.isNotEmpty() && !map.containsKey(it) }.distinct().sorted()

    /** Etiket: rolün insan dilindeki adı; rol yoksa anahtarın kendisi (ham anahtar görünür kalır). */
    fun label(roleKey: String): String =
        TeamRoles.byKey(roleKey)?.label ?: roleKey
}
