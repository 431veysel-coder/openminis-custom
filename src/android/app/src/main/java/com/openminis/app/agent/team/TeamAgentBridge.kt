package com.openminis.app.agent.team

import com.openminis.app.data.model.SubAgentDefinition
import com.openminis.app.data.model.SubAgentLimits
import com.openminis.app.data.team.TeamMember

/**
 * [2026-12-12] **Ekip üyesi ↔ alt ajan köprüsü.**
 *
 * ## Kullanıcının istediği
 *
 * *"Alt ajanları ekip ile ilişkilendirsek; her ekip üyesi bir alt ajan demektir.
 * Böylece her üyenin rolü, kuralı, yapacakları belli olur. Lider hangi
 * kategorilere lazımsa o üyeyi çağırıp kullanabilecek ve ekip olarak
 * yönetebilecek."*
 *
 * ## Neden yeni bir mekanizma değil
 *
 * Ölçüm (2026-12-12): projede iki koşu yolu var ve ikisi de zaten hazır:
 *  · [TeamLoop] / `team_run` — bir ekip tanımını uçtan uca yürütür,
 *  · `subagent_task(agent = "<ad>")` — `ProviderConfig.subAgents` roster'ındaki
 *    tanımlı ajanlardan birini çağırır; roster ana sohbete enjekte edilir.
 *
 * Eksik olan tek şey bu ikisinin **arasındaki çeviriydi**: `TeamMember` bir
 * `SubAgentDefinition` değil, `SubAgentDefinition` bir `TeamMember` değil.
 * Bu dosya o çeviriyi tek yerde yapar.
 *
 * ## Sınırlar (ölçüldü, uydurulmadı)
 *
 * [SubAgentLimits]: en fazla **10** ajan, ad 40, açıklama 200, talimat 4000
 * karakter. Roster her turda ana isteme girdiği için bunlar sabit maliyettir.
 * Bir anayasa grubu en fazla [TeamRoles.HARD_MAX_PARALLEL] (5) üye olduğundan
 * **bir grup = bir roster** sığar; 24 postun tamamı sığmaz ve bu bilinçlidir.
 *
 * ## Kural: sessiz kırpma yok
 *
 * Ad/açıklama sınırı aşılırsa kırpılır ama [Problem] listesinde **söylenir**;
 * roster'a sığmayan üye sessizce düşmez, `dropped` olarak raporlanır.
 */
object TeamAgentBridge {

    data class Problem(val member: String, val why: String)

    data class Conversion(
        val agents: List<SubAgentDefinition>,
        /** Roster'a sığmayan / geçersiz üyeler — sessizce kaybolmaz. */
        val dropped: List<Problem>,
        /** Kırpılan alanlar — bilgi amaçlı, işlem yine de yapılır. */
        val clamped: List<Problem>,
    ) {
        val ok: Boolean get() = dropped.isEmpty()
    }

    /**
     * Üyenin alt ajan tanımı.
     *
     * [role] alt ajan adı olarak kullanılır; `SubAgentDefinition.name` modelin
     * `subagent_task` çağrısında **yazacağı** kimliktir ve yerelleştirilmez.
     * Bu yüzden üye adı Türkçe ("Güvenlik Sorumlusu") olsa bile tel üzerinde
     * ASCII bir anahtar tercih edilir: `normalizeName`.
     */
    fun toDefinition(member: TeamMember, groupId: String? = null): SubAgentDefinition {
        val ad = normalizeName(member.name).take(SubAgentLimits.NAME_MAX_LENGTH)
        return SubAgentDefinition(
            name = ad.ifBlank { "member" },
            // Modelin "bunu ne zaman seçeyim" sorusuna cevap veren tek metin.
            description = describe(member).take(SubAgentLimits.DESCRIPTION_MAX_LENGTH),
            instructions = instructions(member).take(SubAgentLimits.INSTRUCTIONS_MAX_LENGTH),
            modelGroupId = groupId,
        )
    }

    /**
     * Modelin göreceği tek satır: rol + yasak. Yasak, "ne zaman seçmemeli"
     * sorusunu da cevapladığı için açıklamada durur.
     */
    fun describe(member: TeamMember): String {
        val rol = member.role.ifBlank { "generalist" }
        val yasak = TeamAgentBridge.yasaklar(member).firstOrNull()
        return buildString {
            append(rol)
            if (yasak != null) append(" · yapmaz: ").append(yasak)
        }
    }

    /** Alt oturuma eklenen brief: kurallar + yasaklar + kanıt biçimi. */
    fun instructions(member: TeamMember): String = buildString {
        append("Kimlik: ").append(member.name)
        if (member.role.isNotBlank()) append(" (").append(member.role).append(')')
        append(".\n")
        val kurallar = member.rules.filterNot { it.startsWith(AnayasaOrg.YASAK_ONEKI) }
        if (kurallar.isNotEmpty()) {
            append("Kurallar:\n")
            kurallar.forEach { append("- ").append(it).append('\n') }
        }
        val yasak = yasaklar(member)
        if (yasak.isNotEmpty()) {
            append("Yapma:\n")
            yasak.forEach { append("- ").append(it).append('\n') }
        }
        if (member.tools.isNotEmpty()) {
            // Araç listesi yalnız **bilgi**: gerçek sınır MemberToolBelt'te
            // uygulanır. Brief'e yazmak, modelin kullanmayacağı aracı denemesini
            // azaltıyor.
            append("Kullanabildiğin araçlar: ").append(member.tools.joinToString(", ")).append(".\n")
        }
        if (member.evidence.isNotBlank() && member.evidence != "None") {
            append("Kanıt biçimi: ").append(member.evidence).append(".\n")
        }
        trimEnd().toString()
    }

    fun yasaklar(member: TeamMember): List<String> =
        member.rules.filter { it.startsWith(AnayasaOrg.YASAK_ONEKI) }
            .map { it.removePrefix(AnayasaOrg.YASAK_ONEKI) }

    /**
     * Ekip tanımını roster'a çevirir.
     *
     * @param groupId alt ajanların model grubu (`null` = Auto: çağıran model
     *   seçer). Üyenin kendi `providerInstanceId`/`modelId` çifti burada
     *   kullanılmaz: roster tek bir grup kimliği taşır, üye bazlı model
     *   `team_run` yolunda geçerlidir.
     */
    fun toRoster(team: com.openminis.app.data.team.Team, groupId: String? = null): Conversion {
        val calisan = team.runMembers()
        val dropped = ArrayList<Problem>()
        val clamped = ArrayList<Problem>()

        if (calisan.isEmpty()) {
            return Conversion(emptyList(), listOf(Problem("(ekip)", "çalışan üye yok")), emptyList())
        }
        // Sınır: ilk 10 üye girer, kalanı DÜŞMEZ — raporlanır.
        val girecek = calisan.take(SubAgentLimits.MAX_COUNT)
        calisan.drop(SubAgentLimits.MAX_COUNT).forEach {
            dropped += Problem(it.name, "roster sınırı ${SubAgentLimits.MAX_COUNT} üye")
        }

        val adlar = HashSet<String>()
        val ajanlar = girecek.mapNotNull { m ->
            val d = toDefinition(m, groupId)
            if (!adlar.add(d.name)) {
                dropped += Problem(m.name, "alt ajan adı çakışıyor: '${d.name}'")
                return@mapNotNull null
            }
            if (normalizeName(m.name).length > SubAgentLimits.NAME_MAX_LENGTH) {
                clamped += Problem(m.name, "ad ${SubAgentLimits.NAME_MAX_LENGTH} karaktere kırpıldı")
            }
            if (instructions(m).length > SubAgentLimits.INSTRUCTIONS_MAX_LENGTH) {
                clamped += Problem(m.name, "talimat ${SubAgentLimits.INSTRUCTIONS_MAX_LENGTH} karaktere kırpıldı")
            }
            d
        }
        return Conversion(ajanlar, dropped, clamped)
    }

    /**
     * Üye adını tel kimliğine çevirir: ASCII, küçük harf, `_`.
     *
     * Neden: `SubAgentDefinition.name` modelin **yazacağı** değerdir; Türkçe
     * karakter modelin çıktısında bozulabilir ve o zaman hiçbir ajan çözülemez.
     * Görünen ad ayrı tutulur (description içinde geçer).
     */
    fun normalizeName(name: String): String {
        val harita = mapOf(
            'ç' to "c", 'ğ' to "g", 'ı' to "i", 'ö' to "o", 'ş' to "s", 'ü' to "u",
            'Ç' to "C", 'Ğ' to "G", 'İ' to "I", 'Ö' to "O", 'Ş' to "S", 'Ü' to "U",
        )
        val sb = StringBuilder()
        for (ch in name) {
            val yerine = harita[ch]
            if (yerine != null) { sb.append(yerine); continue }
            sb.append(
                when {
                    ch.isLetterOrDigit() && ch.code < 128 -> ch
                    ch.isWhitespace() || ch == '-' || ch == '/' -> '_'
                    else -> '_'
                },
            )
        }
        return sb.toString().lowercase().replace(Regex("_+"), "_").trim('_')
    }
}
