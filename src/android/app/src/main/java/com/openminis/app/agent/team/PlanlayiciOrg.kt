package com.openminis.app.agent.team

import com.openminis.app.data.team.RoleAssignment
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import java.util.UUID

/**
 * [2026-12-13] **PLANLAYICI — işi bölen ve ekiplere dağıtan ekip.**
 *
 * ## Kullanıcının tespiti
 *
 * *"En büyük eksiğimiz bence planlayıcı ekibimiz olmalı."*
 *
 * ## Neden gerekli
 *
 * Bugün kullanıcı bir iş verdiğinde ya tek sohbet yapıyor ya da elle bir ekip
 * seçiyor. İkisinde de **bölme** yok: iş, onu yapacak ekibin boyutuna göre
 * parçalanmıyor. FISE 25 kişiyken sırayla yürüyor; tek sohbet 17 bin satırlık
 * dosyayı tek başına okuyor.
 *
 * Planlayıcı, işi **ölçülebilir parçalara** böler ve her parçayı bir ekibe/role
 * bağlar. Kullanıcının kuralı: *"rastgele görev vermek yok; kim nerede
 * başarılıysa"* — o yüzden dağıtım `MemberScore.choose` üzerinden yapılır,
 * sırayla değil.
 *
 * ## Belgeden farkı
 *
 * FISE belgesi **alan** (finans) ekibiydi. Bu bir **süreç** ekibi: alan
 * bağımsız. O yüzden 4 üye yeter; her masa bir aşama.
 *
 * | Üye | Rol anahtarı | Aşama |
 * |---|---|---|
 * | İş Çözümleyici | `analyst` | kapsamı ve kısıtları çıkar |
 * | Görev Bölücü | `synthesizer` | parçalara ayır, bağımlılık kur |
 * | Ekip Eşleştirici | `product` | parçayı ekibe/role ata |
 * | Plan Eleştirmeni | `critic` | planı çürütmeye çalış |
 *
 * Eleştirmenin **yazma aracı yok** — itiraz eden sonucu yazarsa çekişme
 * kaybolur (Team 2.0 dersi). Bu rol da öyle.
 */
object PlanlayiciOrg {

    private const val YASAK = "YAPMA: "
    private fun yapma(s: String) = YASAK + s

    data class Post(
        val name: String,
        val role: String,
        val stage: String,
        val tools: List<String>,
        val rules: List<String>,
        val evidence: EvidenceRule,
        val format: ReplyFormat = ReplyFormat.Lines,
    ) {
        fun yasaklar(): List<String> = rules.filter { it.startsWith(YASAK) }.map { it.removePrefix(YASAK) }
    }

    val posts: List<Post> = listOf(
        Post(
            "İş Çözümleyici", "analyst", "cozumle",
            listOf("file_read", "browser_use", "note"),
            listOf(
                "Kapsamı tek cümleye, kısıtları madde listesine indir.",
                "Yapılmayacakları da yaz — kapsamı büyütmek plan değil.",
                yapma("ölçülmemiş varsayımı kısıt saymak"),
                yapma("kullanıcının istemediği işi kapsama eklemek"),
            ),
            EvidenceRule.FileLine,
        ),
        Post(
            "Görev Bölücü", "synthesizer", "bol",
            listOf("file_read", "note", "task_update", "assign_task"),
            listOf(
                "Her parça tek başına bitirilebilir olmalı; bağımlılığı `dependsOn` ile yaz.",
                "Parça sayısını eşzamanlı tavanla karşılaştır, sırayı ona göre kur.",
                yapma("bağımlılığı yazmadan parçayı sıraya koymak"),
                yapma("tek parçaya sığmayan işi 'parça' saymak"),
            ),
            EvidenceRule.Number,
        ),
        Post(
            "Ekip Eşleştirici", "product", "esle",
            listOf("file_read", "task_update", "assign_task", "ask_teammate"),
            listOf(
                "Atamayı karnedeki benzer işe göre yap; gerekçeyi tek satırda yaz.",
                "Hiçbir üye yoksa atamayı boş bırak, uydurma atama yapma.",
                yapma("rastgele/kör atama yapmak"),
                yapma("model atanamadığı hâlde 'atandı' demek"),
            ),
            EvidenceRule.FileLine,
        ),
        Post(
            "Plan Eleştirmeni", "critic", "elestir",
            listOf("file_read", "browser_use"),
            listOf(
                "Planı çürütmeye çalış: hangi parça belirsiz, hangi bağımlılık eksik.",
                "En az iki somut kusur yaz; genel kanı ('iyi görünüyor') kusur değil.",
                yapma("plana yazmak — eleştirmen sonucu yazarsa çekişme kaybolur"),
                yapma("ölçülemeyen öneride bulunmak"),
            ),
            EvidenceRule.FileLine,
        ),
    )

    val stages: List<String> = posts.map { it.stage }.distinct()

    fun byStage(stage: String): List<Post> =
        posts.filter { it.stage.equals(stage.trim(), ignoreCase = true) }

    fun post(name: String): Post? =
        posts.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    /** Planlayıcı ekibi — dört üye, tek vardiya. */
    fun build(teamName: String? = null): TeamBuild {
        val warnings = ArrayList<String>()
        val members = posts.map { p ->
            TeamMember(
                name = p.name,
                role = p.role,
                providerInstanceId = null,
                modelId = null,
                tools = p.tools,
                scope = "workspace",
                rules = p.rules,
                evidence = p.evidence.name,
                replyFormat = p.format.name,
            )
        }
        val assigns = posts.map { RoleAssignment(topic = it.stage, role = it.role, members = listOf(it.name)) }
        val team = Team(
            id = UUID.randomUUID().toString(),
            name = (teamName?.trim()?.take(Team.MAX_NAME_CHARS)?.takeIf { it.isNotBlank() })
                ?: "Planlayıcı",
            members = members,
            // HANDOFF: aşamalar sıralı; hepsi aynı anda konuşursa plan değil gürültü.
            mode = TeamMode.HANDOFF,
            waveSize = 1,
            roleAssignments = assigns,
        )
        return TeamBuild(team, warnings)
    }
}
