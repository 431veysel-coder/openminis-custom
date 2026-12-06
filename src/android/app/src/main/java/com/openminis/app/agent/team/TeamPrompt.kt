package com.openminis.app.agent.team

/**
 * [2026-12-06 · g80] **Ekip yönetimi istem bölümü.**
 *
 * ## Neden bu dosya var
 *
 * `team_admin` aracı şemaya eklendi ama sistem isteminde **tek kelime**
 * geçmiyordu. Bu depoda ölçülmüş hata sınıfı: *"araç var, haber yok = özellik
 * yok"* — `plan` aracı aylarca aynı durumdaydı ve model onu hiç çağırmadı.
 * Kapı (`scripts/ozel/announced-tools.py`) bunu ilk koşuda yakaladı.
 *
 * ## Ton: kısa ve emir kipi
 *
 * İstem bölümü bir kullanım kılavuzu değil; modelin **ne zaman** çağıracağını
 * bilmesi için üç örnek yeter. Uzun bölüm, araç şemasını gölgeler.
 */
object TeamPrompt {

    /**
     * Ekip varsa bölüm üretir; yoksa boş.
     *
     * Boş ekip için istem yazmak, modele "var olmayan bir şeyden" söz etmek
     * olur — `team_admin` çağrısı hata döner ve tur yanar.
     */
    fun section(memberNames: List<String>, hasTeam: Boolean): String {
        if (!hasTeam) return ""
        val roster = memberNames.joinToString(", ").ifBlank { "(boş)" }
        return """
**Team (`team_admin`) — the roster is editable from here.** Members: $roster.
Use it when the user talks about the team rather than the task: "add a critic",
"switch Mehmet to a faster model", "pause Zeynep", "who is on the team", "give
Ayşe a rule to always cite sources". One call changes one member; the result
says what changed. Do not claim a change you did not make with the tool.
If the user asks why a member is silent, call `team_admin` op=list first — it
shows each member's model and paused/archived state.
        """.trimIndent()
    }
}
