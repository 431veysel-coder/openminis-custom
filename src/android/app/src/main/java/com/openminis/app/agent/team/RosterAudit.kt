package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember

/**
 * [2026-12-06 · g38] **Rol çakışması ve kadro denetimi.**
 *
 * ## Arıza
 *
 * Ölçülen koşuda üç üye "Eleştirmen" rolündeydi ve üçü de aynı şeyi söyledi.
 * Beş üyenin bedeli ödenip **tek görüşün** bilgisi alındı; `unanimous 5` bunu
 * "fikir birliği" gibi gösterdi — oysa birbirinin kopyasını onaylayan üç kişi
 * fikir birliği değil, **tekrar**dır.
 *
 * ## Kural: aynı rol = aynı iş, ama aynı görüş değil
 *
 * Aynı rolü yasaklamak yanlış olur (iki eleştirmen kasıtlı olabilir). Doğru
 * davranış **uyarmak** ve ne yapacağını söylemek: rolü değiştir ya da birini
 * ayrı bir açıyla sınırla (kural ekle).
 *
 * ## Sessiz kalmama kuralı
 *
 * Uyarı taşır: çakışan adlar, kaç üye, ve **öneri**. "Rol çakışması var" diyen
 * ama ne yapılacağını söylemeyen bir uyarı, kullanıcıyı ekrana gönderip
 * bırakır.
 */
class RosterAudit(private val members: List<TeamMember>) {

    data class Finding(
        /** Kısa kimlik: `dup-role`, `no-model`, `no-rules`, `too-many`. */
        val code: String,
        /** Tek cümle, sayıyla. */
        val message: String,
        /** Etkilenen üyeler. */
        val members: List<String>,
        /** Önerilen eylem — boş değil. */
        val suggestion: String,
    )

    enum class Severity { BLOCK, WARN, INFO }

    /**
     * Denetimi çalıştırır. Sıra **öneme göre**: engel → uyarı → bilgi.
     *
     * Boş liste = kadro sağlıklı. Liste boşsa ekranda hiçbir şey gösterilmez
     * (her koşuda "0 sorun" satırı göstermek gürültüdür).
     */
    fun run(): List<Finding> {
        val out = ArrayList<Finding>()
        val active = members.filter { !it.archived && !it.paused }

        // 1. Aynı rolde birden fazla üye.
        active.groupBy { it.role.trim().lowercase() }
            .filter { (role, group) -> role.isNotBlank() && group.size > 1 }
            .forEach { (role, group) ->
                out += Finding(
                    code = "dup-role",
                    message = "'${group.first().role}' rolünde ${group.size} üye var " +
                        "(${group.joinToString(", ") { it.name }}) — görüşler tekrar sayılabilir",
                    members = group.map { it.name },
                    suggestion = "Rolü değiştir ya da birine ayrı açı ver: " +
                        "team_admin set_rules rules=[\"yalnız güvenlik açısından bak\"]",
                )
            }

        // 2. Model atanmamış üye — koşuda neyi çağıracağı belirsiz.
        active.filter { it.modelId.isNullOrBlank() }.takeIf { it.isNotEmpty() }?.let { g ->
            out += Finding(
                code = "no-model",
                message = "${g.size} üyede model atanmamış (${g.joinToString(", ") { it.name }})",
                members = g.map { it.name },
                suggestion = "team_admin set_model ile model ata; atanmazsa koşu " +
                    "oturumun varsayılanını kullanır ve rapor bunu 'planlanan: —' yazar",
            )
        }

        // 3. Kural yok — üye "ne yapacağını" bilmiyor, rapor ayırt edemiyor.
        active.filter { it.rules.isEmpty() }.takeIf { it.isNotEmpty() }?.let { g ->
            out += Finding(
                code = "no-rules",
                message = "${g.size} üyede davranış kuralı yok (${g.joinToString(", ") { it.name }})",
                members = g.map { it.name },
                suggestion = "Her üyeye 1-3 kural yaz — kural yokluğu raporda " +
                    "'tanımlı değil' olarak görünür",
            )
        }

        // 4. Tek rol herkeste — tek görüşlü ekip.
        if (active.size >= 3 && active.map { it.role.trim().lowercase() }.distinct().size == 1) {
            out += Finding(
                code = "mono-role",
                message = "${active.size} üyenin hepsi aynı rolde — ekip tek görüş üretir",
                members = active.map { it.name },
                suggestion = "En az iki farklı rol ekle (ör. Eleştirmen + Araştırmacı)",
            )
        }

        // 5. Çok kalabalık kadro — ölçülen cihaz sınırı.
        if (active.size > MAX_ACTIVE) {
            out += Finding(
                code = "too-many",
                message = "${active.size} çalışan üye var (üst sınır $MAX_ACTIVE)",
                members = active.map { it.name },
                suggestion = "Fazlasını duraklat: her üye tur süresini uzatır ve " +
                    "jetonu doğrusal artırır",
            )
        }

        return out.sortedBy { severityOf(it.code).ordinal }
    }

    fun severityOf(code: String): Severity = when (code) {
        "no-model", "mono-role" -> Severity.BLOCK
        "dup-role", "too-many" -> Severity.WARN
        else -> Severity.INFO
    }

    /** Ekran/rapor için tek paragraf; sorun yoksa boş. */
    fun summary(): String {
        val f = run()
        if (f.isEmpty()) return ""
        return buildString {
            append("Kadro denetimi: ").append(f.size).append(" bulgu\n")
            f.forEach { append("· [").append(severityOf(it.code).name).append("] ")
                .append(it.message).append("\n  → ").append(it.suggestion).append('\n') }
        }
    }

    companion object {
        /**
         * Çalışan üye üst sınırı.
         *
         * Ölçülen gerçek: 11.5 GB RAM'li cihazda 4 üye "Derin (sınırlı)" diyor;
         * sağlayıcı eşzamanlılık tavanı üyeyi düşürmüyor ama tur süresi
         * doğrusal artıyor. 6 bir tercih değil, tavan.
         */
        const val MAX_ACTIVE = 6
    }
}
