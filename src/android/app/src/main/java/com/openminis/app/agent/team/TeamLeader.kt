package com.openminis.app.agent.team

/**
 * [2026-12-06 · g6] **Ekip lideri — yetkiler ve sınırları.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Ekip lideri: üye ekleme, rol oluşturma, model/sağlayıcı seçme yetkisi."*
 *
 * ## Neden yetki listesi ayrı bir dosya
 *
 * `TeamAdminTool` bugün "her şeyi yapabilir" durumda: lider rolünde bir üye de
 * aynı aracı çağırabilir. Kullanıcının istediği şey *"lider yapabilsin"*; bunun
 * ikizi *"herkes yapamasın"*. İkisini tek yerde tutmazsak bir gün biri unutulur.
 *
 * ## Sınırlar (bilerek dar)
 *
 * Lider **ekip içini** yönetir. Şunları yapamaz:
 *  - ekibi silmek (kullanıcı kararı),
 *  - yayın/dağıtım (geri dönüşü yok),
 *  - kendi yetkisini genişletmek (**yetki devri kapalı**),
 *  - bütçeyi aşmak (jeton/ süre tavanı),
 *  - SOUL/GLOBAL gibi kullanıcıya ait ayarları değiştirmek.
 *
 * Son madde önemli: lider, sistemi yöneten modeldir; kullanıcının kimliğini
 * değiştiren model değil.
 */
object TeamLeader {

    /** Liderin yapabildikleri. */
    enum class Power(val label: String) {
        ADD_MEMBER("üye ekle"),
        CREATE_ROLE("rol oluştur"),
        SET_MODEL("model/sağlayıcı seç"),
        SET_RULES("kural ata"),
        PAUSE("duraklat"),
        RESUME("devam ettir"),
        ARCHIVE("arşivle"),
        ASSIGN_TASK("görev ver"),
        READ_TRACE("izi oku"),
    }

    /** Liderin **yapamadıkları** — gerekçesiyle. */
    val FORBIDDEN: Map<String, String> = mapOf(
        "delete_team" to "ekip silme kullanıcı kararı",
        "publish" to "yayın geri dönüşü olmayan iş",
        "grant_power" to "yetki devri kapalı — lider kendi yetkisini genişletemez",
        "raise_budget" to "bütçe tavanını yalnız kullanıcı değiştirir",
        "edit_soul" to "SOUL/GLOBAL kullanıcıya ait",
        "set_api_key" to "anahtar sohbete/loga yazılmaz",
    )

    data class Verdict(val ok: Boolean, val why: String) {
        companion object {
            fun yes(why: String) = Verdict(true, why)
            fun no(why: String) = Verdict(false, why)
        }
    }

    /**
     * Bir isteği denetle.
     *
     * @param requester isteği yapan üyenin rolü; lider değilse yalnız
     *   [Power.READ_TRACE] serbest (iz okumak zarar vermez, şeffaflık).
     */
    fun check(
        power: Power,
        requesterRole: String,
        isLeader: Boolean,
        memberCount: Int = 0,
        maxMembers: Int = 12,
        budgetUsedFraction: Double = 0.0,
    ): Verdict {
        if (!isLeader && power != Power.READ_TRACE) {
            return Verdict.no("yalnız lider: ${power.label} (isteyen: ${requesterRole.ifBlank { "üye" }})")
        }
        if (power == Power.ADD_MEMBER && memberCount >= maxMembers) {
            return Verdict.no("üye tavanı dolu ($memberCount/$maxMembers)")
        }
        if (budgetUsedFraction >= 0.9 && power == Power.ASSIGN_TASK) {
            return Verdict.no("bütçe %${(budgetUsedFraction * 100).toInt()} — yeni görev verme durdu")
        }
        return Verdict.yes(power.label)
    }

    /** Yasak iş adı → gerekçe; serbest değilse null. */
    fun whyForbidden(action: String): String? = FORBIDDEN[action.trim().lowercase()]

    /**
     * Yeni üye önerisi — liderin ürettiği taslak.
     *
     * Lider model önerir; **kimlik** (ad) çakışmamalı, rol tanıdık olmalı,
     * kemer boş bırakılabilir (oturum varsayılanı). Doğrulama burada, çünkü
     * aynı kontrol hem sohbetten hem ekrandan geliyor.
     */
    data class MemberDraft(
        val name: String,
        val role: String,
        val modelId: String? = null,
        val providerInstanceId: String? = null,
        val rules: List<String> = emptyList(),
    )

    fun validate(draft: MemberDraft, existingNames: List<String>): Verdict {
        val n = draft.name.trim()
        if (n.isBlank()) return Verdict.no("ad boş olamaz")
        if (n.length > 24) return Verdict.no("ad çok uzun (${n.length} > 24)")
        if (existingNames.any { it.equals(n, ignoreCase = true) }) {
            return Verdict.no("'$n' adı zaten var — çoğalt ya da farklı ad seç")
        }
        if (draft.role.isBlank()) return Verdict.no("rol boş — lider rol oluşturmalı")
        if (draft.rules.any { it.length > 160 }) return Verdict.no("kural çok uzun (>160)")
        if (draft.rules.size > 6) return Verdict.no("kural tavanı 6 (${draft.rules.size})")
        return Verdict.yes("'$n' eklenebilir")
    }

    /**
     * Liderin **kararını denetleyen** soru listesi.
     *
     * Lider her turda kendine bunları sorar (istemde de görünür). Amaç, liderin
     * "ben yaptım" demesini değil, **yapmadığını da yazmasını** sağlamak.
     */
    val SELF_CHECK: List<String> = listOf(
        "Eklediğim üyenin rolü boş mu? Boşsa eklemedim sayılır.",
        "Seçtiğim model bu göreve uygun mu, yoksa en güçlüsü mü?",
        "Verdiğim görev üyenin kemerindeki araçlarla yapılabilir mi?",
        "Bütçe %90'ı geçtiyse yeni görev vermedim mi?",
        "Kanıt istemeden 'tamam' dedim mi?",
        "Yapamadığım şeyi raporda yazdım mı?",
    )

    /** Denetim satırı — her lider işlemi için tek satır, log'a düşer. */
    fun auditLine(power: Power, target: String, verdict: Verdict): String =
        "[lider] ${power.label} · $target · ${if (verdict.ok) "ONAY" else "RED"} (${verdict.why})"
}
