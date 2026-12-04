package com.openminis.app.ozel

import com.openminis.app.agent.team.Basis
import com.openminis.app.agent.team.CouncilBudget
import com.openminis.app.agent.team.CouncilLoop
import com.openminis.app.agent.team.CouncilMemberRunner
import com.openminis.app.agent.team.CouncilModel
import com.openminis.app.agent.team.CouncilStop
import com.openminis.app.agent.team.EvidenceKind
import com.openminis.app.agent.team.RawReply
import com.openminis.app.agent.team.Stance
import com.openminis.app.agent.team.TaskBoard
import com.openminis.app.agent.team.TaskEvidence
import com.openminis.app.agent.team.TaskState
import com.openminis.app.agent.team.TeamTask
import com.openminis.app.data.team.TeamMember
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [Smoke · 2026-12-04] **Ekip yolunun uçtan uca sigortası.**
 *
 * ## Neden ayrı bir dosya
 *
 * Ekip kodunun 239 `@Test`'i var ama hepsi **tek bir parçayı** sınıyor:
 * `StanceMath` oy sayar, `TaskBoard` kanıt kuralını uygular, `CouncilLoop`
 * tur döngüsünü çevirir. Hiçbiri "kullanıcı ekip kurdu, koşu yaptı, görev
 * doğdu, görev kapandı" **zincirini** sınamıyordu. Cihazda bulduğum iki kusur
 * (rol etiketi, panonun çıkmaz sokak olması) tam olarak bu boşlukta yaşıyordu:
 * parçalar yeşildi, zincir kopuktu.
 *
 * Bu dosya bilerek **hızlı ve bağımlılıksız**: ağ yok, cihaz yok, saat yok,
 * disk yok. CI'da derlemeden hemen sonra koşacak şekilde tasarlandı — kırık
 * bir ekip akışı, beş dakikalık test kuyruğunun sonunda değil, ilk dakikada
 * kırmızı olsun.
 *
 * ## Sınırı (dürüst)
 *
 * Bu bir **duman** testi: yolun açık olduğunu ve kuralların birbirini tuttuğunu
 * gösterir. Arayüzü çizmez, gerçek model çağırmaz, kalıcılığı sınamaz. Geçmesi
 * "ekip doğru çalışıyor" demek değil, "ekip çalışmıyor değil" demektir.
 */
class TeamSmokeTest {

    // ── Fakes ──────────────────────────────────────────────────────────────

    /** Her üye aynı iddiayı destekler; başkan matrisi kurar; sentez bir metin yazar. */
    private class FakeWorld(
        private val stances: Map<String, Stance> = emptyMap(),
        private val synthText: String = "Rapor: iki seçenek var, biri kanıtlı.",
        private val chairClaims: String = "the proposal is sound",
    ) {
        var chairCalls = 0
        var synthCalls = 0

        val model = object : CouncilModel {
            override suspend fun ask(prompt: String, json: Boolean, maxTokens: Int): String =
                if (json) {
                    chairCalls++
                    val votes = stances.entries.joinToString(",") { (m, s) ->
                        "\"$m\":\"${s.name.lowercase()}\""
                    }
                    """{"claims":[{"id":"C1","text":"$chairClaims","stances":{$votes}}]}"""
                } else {
                    synthCalls++
                    synthText
                }
        }

        val runner = object : CouncilMemberRunner {
            override suspend fun run(member: TeamMember, prompt: String, round: Int): RawReply =
                RawReply(
                    text = """{"claim":"ship it","points":[{"ref":"p1","text":"çünkü ölçtüm",""" +
                        """"stance":"${(stances[member.name] ?: Stance.SUPPORT).name.lowercase()}",""" +
                        """"basis":"${Basis.EVIDENCE.name.lowercase()}","evidence":["/tmp/proof.txt"]}],""" +
                        """"falsifier":"ölçüm tersini gösterirse"}""",
                    tokens = 100,
                )
        }
    }

    private fun loop(world: FakeWorld, budget: CouncilBudget = CouncilBudget(maxRounds = 2)) =
        CouncilLoop(model = world.model, members = world.runner, budget = budget)

    private fun members(vararg names: String) =
        names.mapIndexed { i, n -> TeamMember(name = n, role = if (i == 0) "researcher" else "critic") }

    // ── 1. Görev zinciri: aç → ata → kanıtsız kapatma reddedilir → kanıtla kapanır ──

    @Test
    fun `gorev zinciri bastan sona yurur`() {
        var board = TaskBoard()

        val (afterAdd, added, whyAdd) = board.add(TeamTask(id = "t1", title = "Ölçümü tekrarla"))
        assertEquals("ekleme reddedilmemeli", "", whyAdd)
        board = afterAdd
        assertEquals(1, board.of(TaskState.OPEN).size)

        val (afterAssign, whyAssign) = board.assign("t1", "Ada")
        assertEquals("atama reddedilmemeli", "", whyAssign)
        board = afterAssign
        assertEquals("Ada", board.find("t1")?.owner)

        // KURAL: kanıtsız görev kapanmaz.
        val (afterRefuse, _, whyDone) = board.moveTo("t1", TaskState.DONE)
        assertTrue("kanıtsız görev kapanmamalı", whyDone.isNotBlank())
        assertEquals("reddedilen geçiş panoyu değiştirmemeli", 0, afterRefuse.of(TaskState.DONE).size)
        assertEquals("görev açık kalmalı", TaskState.OPEN, board.find("t1")?.state)

        // Boş kanıt satırı da kanıt değildir.
        val (afterEmpty, whyEmpty) = board.addEvidence("t1", TaskEvidence(EvidenceKind.OUTPUT, ""))
        assertTrue("boş kanıt reddedilmeli", whyEmpty.isNotBlank())
        assertEquals(0, afterEmpty.find("t1")?.evidence?.size)

        val (afterEvidence, whyEvidence) = board.addEvidence(
            "t1",
            TaskEvidence(EvidenceKind.PATH, "/tmp/olcum.txt", by = "Ada"),
        )
        assertEquals("", whyEvidence)
        board = afterEvidence
        assertTrue("kanıt eklendikten sonra canBeDone", board.find("t1")!!.canBeDone)

        val (afterDone, doneTask, whyFinal) = board.moveTo("t1", TaskState.DONE)
        assertEquals("", whyFinal)
        assertEquals(TaskState.DONE, doneTask?.state)
        assertEquals(1, afterDone.of(TaskState.DONE).size)

        // DROPPED sebepsiz olmaz: sonraki koşu onu yeniden açar.
        val (afterDropRefuse, _, whyDrop) = afterDone
            .add(TeamTask(id = "t2", title = "Vazgeçilecek iş")).first
            .moveTo("t2", TaskState.DROPPED)
        assertTrue("sebepsiz düşürme reddedilmeli", whyDrop.isNotBlank())
        assertEquals(TaskState.OPEN, afterDropRefuse.find("t2")?.state)
    }

    // ── 2. Konsey: aynı fikirdeyse tek turda durur, sentez bir kez yazılır ──

    @Test
    fun `konsey anlasirsa tek turda durur ve sentez yazilir`() = runTest {
        val world = FakeWorld(
            stances = mapOf("Ada" to Stance.SUPPORT, "Bor" to Stance.SUPPORT, "Cem" to Stance.SUPPORT),
        )
        val out = loop(world).run(
            teamName = "sigorta",
            memberList = members("Ada", "Bor", "Cem"),
            task = "Ölçümü tekrarla",
        )

        assertTrue("cevap boş olmamalı", out.answer.isNotBlank())
        assertEquals("tek turda yakınsamalı", 1, out.rounds)
        assertTrue(
            "durma sebebi yakınsama olmalı, ${out.stoppedBy}",
            out.stoppedBy == CouncilStop.CONVERGED || out.stoppedBy == CouncilStop.SETTLED_STABLE,
        )
        assertEquals("sentez tam bir kez çağrılır", 1, world.synthCalls)
        assertEquals("üç üye de konum verdi", 3, out.positions.size)
        assertTrue("jeton muhasebesi tutulmalı", out.tokensUsed > 0)
    }

    // ── 3. Konsey: gerçek çekişmede yakınsamaz — "anlaştılar" yalanı üretilmez ──

    @Test
    fun `kanitli itiraz varken yakinsama iddia edilmez`() = runTest {
        // DİKKAT — ilk yazım burada yanlıştı ve CI yakaladı: 2 karşı + 1 destek
        // YAKINSAR, çünkü "öneri yanlış" da bir anlaşmadır (StanceMath bunu
        // bilerek DECIDED sayıyor). Yakınsamayan durum **çoğunluğun olmadığı**
        // durumdur: 1 destek + 1 karşı + 1 kararsız → CONTESTED.
        val world = FakeWorld(
            stances = mapOf("Ada" to Stance.SUPPORT, "Bor" to Stance.OPPOSE, "Cem" to Stance.UNCERTAIN),
        )
        val out = loop(world).run(
            teamName = "sigorta",
            memberList = members("Ada", "Bor", "Cem"),
            task = "Tartışmalı karar",
        )

        assertFalse("çoğunluk yokken converged olmamalı", out.consensus.converged)
        assertTrue("karşıt görüş raporda alıntılanmalı", out.dissent.isNotEmpty())
        assertTrue("cevap yine de yazılmalı", out.answer.isNotBlank())
    }

    // ── 4. Bütçe: tavan aşılırsa koşu durur, sebep TOKENS olur ──

    @Test
    fun `butce tavani kosuyu durdurur`() = runTest {
        val world = FakeWorld(
            // Hiç yakınsamayan bir konsey: her tur aynı çekişme.
            stances = mapOf("Ada" to Stance.SUPPORT, "Bor" to Stance.OPPOSE, "Cem" to Stance.UNCERTAIN),
        )
        val out = loop(world, CouncilBudget(maxRounds = 4, maxTokens = 1)).run(
            teamName = "sigorta",
            memberList = members("Ada", "Bor", "Cem"),
            task = "Bütçeyi aşan koşu",
        )
        assertEquals("jeton tavanı aşılınca TOKENS ile durmalı", CouncilStop.TOKENS, out.stoppedBy)
        assertTrue("tur sayısı tavanın altında kalmalı", out.rounds <= 4)
    }

    // ── 5. Boş cevap: hiç konum yoksa koşu NO_POSITIONS ile biter, asılı kalmaz ──

    @Test
    fun `kimse konum vermezse kosu asili kalmaz`() = runTest {
        val silent = object : CouncilMemberRunner {
            override suspend fun run(member: TeamMember, prompt: String, round: Int): RawReply =
                RawReply(text = "cevap vermiyorum", failure = "model yanıt vermedi")
        }
        val world = FakeWorld()
        val out = CouncilLoop(model = world.model, members = silent, budget = CouncilBudget(maxRounds = 2))
            .run(teamName = "sigorta", memberList = members("Ada", "Bor"), task = "sessiz")

        assertEquals(CouncilStop.NO_POSITIONS, out.stoppedBy)
        assertTrue("sessizlik raporda görünmeli", out.answer.isNotBlank())
    }
}
