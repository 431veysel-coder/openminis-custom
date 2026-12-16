// ============================================================================
//  OpenMinis City — birim testleri (JUnit4, app test çatısı)
//  Saf çekirdek + uygulama adaptörleri; disk/ağ yok.
// ============================================================================
package com.openminis.app.city

import com.openminis.app.agent.team.TaskBoard
import com.openminis.app.agent.team.TaskPriority
import com.openminis.app.agent.team.TaskState
import com.openminis.app.agent.team.TeamRoles
import com.openminis.app.agent.team.TeamTask
import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.model.ProviderCredential
import com.openminis.app.data.model.ProviderInstance
import com.openminis.app.data.model.ProviderType
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

private val T0: Instant = Instant.parse("2026-12-15T10:00:00Z")

private fun citizen(
    id: String, name: String = "Test $id", role: String = "engineer",
    skillLevel: SkillLevel = SkillLevel.PROFICIENT, energy: Int = 100,
    status: CitizenStatus = CitizenStatus.IDLE, team: String? = null,
): Citizen = Citizen(
    id = CitizenId(id), name = name, roleId = AppTeamSource.roleIdOf(role),
    homeDistrict = DistrictId("d"), homeRoom = RoomId("r"), room = RoomId("r"),
    status = status, energy = EnergyLevel(energy),
    skills = mapOf(AppTeamSource.skillIdOf(role) to SkillHolding(AppTeamSource.skillIdOf(role), skillLevel, certified = true)),
    teamId = team?.let { TeamId(it) },
)

private fun appTeam(id: String, name: String, members: List<TeamMember>) =
    Team(id = id, name = name, members = members, mode = TeamMode.HANDOFF)

class CityAvatarTest {

    @Test
    fun `avatar kimlikten turetilir ve bas harfleri dogru`() {
        val c = citizen("cit-1", "Elif Yılmaz")
        val a1 = AvatarBook.of(c)
        val a2 = AvatarBook.of(c)
        assertEquals(a1, a2)
        assertEquals("EY", a1.initials)
        assertEquals("AY", AvatarBook.initials("Ayşe"))
        assertEquals("", AvatarBook.initials("  "))
        assertEquals("?", Avatar(CitizenId("x"), "g", "", AvatarShape.CIRCLE, 0, 0, AvatarRing.NONE).label)
        assertNotNull(a1.glyph)
    }

    @Test
    fun `her durum ayri halka`() {
        val rings = CitizenStatus.entries.map { AvatarBook.ringFor(it) }
        assertEquals(rings.size, rings.distinct().size)
        assertEquals(AvatarRing.ALERT, AvatarBook.ringFor(CitizenStatus.EMERGENCY))
    }
}

class CityInteriorTest {

    private val map = BuiltinCatalog.builtin().map

    @Test
    fun `yapi butunlugu - kirik referans yok, ev tipi nesne id tekrari yok`() {
        val s = InteriorBook.builtin(map)
        val bad = InteriorBook.validate(s)
        assertTrue(bad.toString(), bad.isEmpty())
        s.homeTemplates.forEach { t ->
            val ids = t.objects().map { it.id }
            assertEquals("${t.id} tekrar id: $ids", ids.size, ids.distinct().size)
        }
    }

    @Test
    fun `izinsiz eylem ve cevrimdisi reddedilir`() {
        val desk = InteriorBook.objectsFor(RoomType.WORKSTATION).first { it.id == "desk" }
        val r = InteriorBook.interact(desk, ObjectAction.SLEEP, citizen("c1"), T0)
        assertTrue(r is Outcome.Err)
        assertEquals("ACTION_NOT_ALLOWED", (r as Outcome.Err).code)
        val chair = InteriorBook.objectsFor(RoomType.WORKSTATION).first { it.id == "chair" }
        assertTrue(InteriorBook.interact(chair, ObjectAction.SIT, citizen("c2", status = CitizenStatus.OFFLINE), T0) is Outcome.Err)
    }

    @Test
    fun `uyku enerjiyi artirir ve tavanda durur`() {
        val bed = InteriorBook.objectsFor(RoomType.BEDROOM).first { it.id == "bed" }
        val r = InteriorBook.interact(bed, ObjectAction.SLEEP, citizen("c1", energy = 95), T0)
        assertTrue(r is Outcome.Ok)
        assertEquals(100, (r as Outcome.Ok).value.energyAfter)
    }
}

class CityComplaintTest {

    private fun fresh(id: String = "S-0001"): Complaint = (ComplaintDesk.submit(
        CitizenId("c1"), ComplaintCategory.WORKLOAD, ComplaintSeverity.MEDIUM,
        "Aşırı yük", "Ayrıntı", now = T0, id = id,
    ) as Outcome.Ok).value

    @Test
    fun `bos baslik veya ayrinti reddedilir`() {
        assertTrue(ComplaintDesk.submit(CitizenId("c1"), ComplaintCategory.OTHER, ComplaintSeverity.LOW, " ", "x", now = T0) is Outcome.Err)
        assertTrue(ComplaintDesk.submit(CitizenId("c1"), ComplaintCategory.OTHER, ComplaintSeverity.LOW, "x", " ", now = T0) is Outcome.Err)
        assertTrue(ComplaintDesk.submit(CitizenId("c1"), ComplaintCategory.OTHER, ComplaintSeverity.LOW, "x", "", now = T0, requireDetail = false) is Outcome.Ok)
    }

    @Test
    fun `tam yasam dongusu ve gecersiz gecis`() {
        var c = fresh()
        assertTrue(ComplaintDesk.resolve(c, "sistem", "çözüm", T0) is Outcome.Err)
        c = (ComplaintDesk.triage(c, "sistem", "ok", ComplaintSeverity.HIGH, T0.plusSeconds(1)) as Outcome.Ok).value
        c = (ComplaintDesk.assign(c, CitizenId("c2"), "sistem", "ok", T0.plusSeconds(2)) as Outcome.Ok).value
        c = (ComplaintDesk.startReview(c, "c2", "ok", T0.plusSeconds(3)) as Outcome.Ok).value
        c = (ComplaintDesk.resolve(c, "c2", "çözüldü", T0.plusSeconds(3600)) as Outcome.Ok).value
        assertEquals(ComplaintStatus.RESOLVED, c.status)
        assertFalse(c.open)
        assertEquals(3_600_000L, c.resolveMillis())
        assertTrue(ComplaintDesk.validate(c).toString(), ComplaintDesk.validate(c).isEmpty())
    }

    @Test
    fun `numara en buyuk arti bir`() {
        assertEquals("S-0003", ComplaintDesk.nextId(listOf(fresh("S-0001"), fresh("S-0002"))))
        assertEquals("S-0002", ComplaintDesk.nextId(listOf(fresh())))
        assertEquals("S-0001", ComplaintDesk.nextId(emptyList<Complaint>()))
    }
}

class CityAssignTest {

    private fun roles() = mapOf(AppTeamSource.roleIdOf("engineer") to Role(
        AppTeamSource.roleIdOf("engineer"), "Mühendis", RoleFamily.ENGINEERING, Seniority.MID, maxParallelTasks = 2,
    ))

    @Test
    fun `beceri yoksa veya enerji dusukse aday elenir`() {
        val req = AssignRequest("r1", "iş", setOf(AppTeamSource.skillIdOf("engineer")), SkillLevel.PROFICIENT)
        val noSkill = citizen("c1", role = "researcher")
        assertFalse(AssignEngine.rank(req, listOf(noSkill), roles(), emptyMap()).first().eligible)
        val low = citizen("c2", energy = 10)
        assertFalse(AssignEngine.rank(req, listOf(low), roles(), emptyMap()).first().eligible)
        assertTrue(AssignEngine.rank(req, listOf(citizen("c3")), roles(), emptyMap()).first().eligible)
    }

    @Test
    fun `politika puana isler ve yuk cezalandirilir`() {
        val req = AssignRequest("r1", "iş", setOf(AppTeamSource.skillIdOf("engineer")))
        val c = citizen("c1")
        val base = AssignEngine.evaluate(c, req, roles()[c.roleId], null, 0, 2)
        val skills = AssignEngine.evaluate(c, req, roles()[c.roleId], null, 0, 2, policy = AssignmentPolicy.SKILLS_FIRST)
        assertTrue(skills.score > base.score)
        val loaded = AssignEngine.evaluate(c, req, roles()[c.roleId], null, 1, 2, policy = AssignmentPolicy.LEAST_LOADED)
        val balanced = AssignEngine.evaluate(c, req, roles()[c.roleId], null, 1, 2)
        assertTrue(loaded.score < balanced.score)
    }

    @Test
    fun `kaynak anahtari ikinci istegi bekletir`() {
        val citizens = listOf(citizen("c1"), citizen("c2"))
        val reqs = listOf(
            AssignRequest("r1", "A", priority = Priority.HIGH, resourceKey = "k"),
            AssignRequest("r2", "B", resourceKey = "k"),
        )
        val d = AssignEngine.assignAll(reqs, citizens, roles(), emptyMap())
        assertTrue(d[0].assignees.isNotEmpty())
        assertTrue(d[1].assignees.isEmpty())
    }
}

class CityProviderTest {

    @Test
    fun `ayni model iki hesapta iki ayri koltuk - secili olmayan atanamaz`() {
        var b = ProviderBoard(
            models = ProviderBoardOps.seedModels(),
            accounts = listOf(
                ProviderBoardOps.exampleAccount("openai-1", ProviderKind.OPENAI, "OpenAI"),
                ProviderBoardOps.exampleAccount("openai-2", ProviderKind.OPENAI, "OpenAI 2"),
            ),
        )
        val seat = Seat("openai-1", ModelId("gpt-4o"))
        assertTrue(ProviderBoardOps.assign(b, CitizenId("c1"), seat) is Outcome.Err)
        b = (ProviderBoardOps.select(b, "openai-1", seat.modelId) as Outcome.Ok).value
        b = (ProviderBoardOps.select(b, "openai-2", seat.modelId) as Outcome.Ok).value
        assertEquals(2, b.selected.size)
        b = (ProviderBoardOps.assign(b, CitizenId("c1"), seat) as Outcome.Ok).value
        assertTrue(ProviderBoardOps.assign(b, CitizenId("c1"), Seat("openai-2", seat.modelId), singlePerMember = true) is Outcome.Err)
    }

    @Test
    fun `farkli saglayici modeli secilemez`() {
        val b = ProviderBoard(
            models = ProviderBoardOps.seedModels(),
            accounts = listOf(ProviderBoardOps.exampleAccount("openai-1", ProviderKind.OPENAI, "OpenAI")),
        )
        val r = ProviderBoardOps.select(b, "openai-1", ModelId("llama3.2"))
        assertTrue(r is Outcome.Err)
        assertEquals("PROVIDER_MISMATCH", (r as Outcome.Err).code)
    }
}

class CityConcurrencyTest {

    @Test
    fun `aralik disi tavan reddedilir, artirma etkisi yazilir`() {
        assertTrue(ConcurrencyGate.withMax(ConcurrencySettings.DEFAULT, 0) is Outcome.Err)
        assertTrue(ConcurrencyGate.withMax(ConcurrencySettings.DEFAULT, 33) is Outcome.Err)
        val old = ConcurrencySettings.DEFAULT.copy(maxConcurrentMembers = 8)
        val up = ConcurrencyGate.effect(old, old.copy(maxConcurrentMembers = 12), running = 4, waiting = 4)
        assertTrue(up.contains("8 → 12"))
        assertTrue(up.contains("4 bekleyen"))
        val down = ConcurrencyGate.effect(old, old.copy(maxConcurrentMembers = 5), running = 7, waiting = 3)
        assertTrue(down.contains("KESİLMEZ"))
    }

    @Test
    fun `kuyruk kapisi global tavanla bekletir`() {
        val q = (1..3).map { QueueEntry("i$it", queuedAt = T0.plusSeconds(it.toLong())) }
        val s = ConcurrencySettings.DEFAULT.copy(maxConcurrentMembers = 2, maxConcurrentPerTeam = 4, maxConcurrentPerProvider = 4)
        val a = ConcurrencyGate.admit(0, emptyMap(), emptyMap(), q, s)
        assertEquals(listOf("i1", "i2"), a.admitted)
        assertEquals(listOf("i3"), a.waiting)
    }
}

class CitySettingsTest {

    @Test
    fun `ayar semasi tutarli ve 61 ayarin tamami bagli`() {
        val bad = SettingsBook.validateDefs()
        assertTrue(bad.toString(), bad.isEmpty())
        val defs = SettingsBook.defs.map { it.key }.toSet()
        assertEquals(defs, SettingsBook.wiredKeys)
        assertEquals(61, defs.size)
    }

    @Test
    fun `gecersiz deger kaydolmaz`() {
        val v0 = emptyMap<String, SettingEntry>()
        val ok = SettingsBook.put(v0, "concurrency.maxMembers", "12", T0)
        assertTrue(ok is Outcome.Ok)
        val v = (ok as Outcome.Ok).value
        assertTrue(SettingsBook.put(v, "concurrency.maxMembers", "99", T0) is Outcome.Err)
        assertTrue(SettingsBook.put(v, "gen.theme", "mor", T0) is Outcome.Err)
        assertTrue(SettingsBook.put(v, "yok.anahtar", "1", T0) is Outcome.Err)
        assertEquals("12", SettingsBook.get(v, "concurrency.maxMembers"))
        assertEquals("12", SettingsBook.get(SettingsBook.reset(v, "concurrency.maxMembers"), "concurrency.maxMembers"))
    }
}

class CityRoomsTest {

    @Test
    fun `konsey akisi - yetersayisiz ilerlemez, kararsiz kapanmaz`() {
        var r = (RoomProtocol.council("c1", "K", "konu", listOf(RoomSeat("A"), RoomSeat("B")), RoomSeat("Başkan"), T0) as Outcome.Ok).value
        r = (RoomProtocol.open(r, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.speak(r, "Başkan", "açılış", now = T0) as Outcome.Ok).value
        r = (RoomProtocol.advance(r, now = T0) as Outcome.Ok).value
        assertTrue(RoomProtocol.advance(r, now = T0) is Outcome.Err)
        assertTrue(RoomProtocol.close(r, now = T0) is Outcome.Err)
        assertTrue(RoomProtocol.speak(r, "Yabancı", "x", now = T0) is Outcome.Err)
    }

    @Test
    fun `cift beyin tur tavani dolunca karar zorunlu`() {
        var r = (RoomProtocol.dualBrain("d1", "T", "konu", RoomSeat(""), RoomSeat(""), maxRounds = 1, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.open(r, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.speak(r, "Öneren", "açılış", now = T0) as Outcome.Ok).value
        r = (RoomProtocol.advance(r, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.speak(r, "Öneren", "öneri", now = T0) as Outcome.Ok).value
        r = (RoomProtocol.advance(r, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.speak(r, "Eleştiren", "eleştiri", now = T0) as Outcome.Ok).value
        r = (RoomProtocol.advance(r, now = T0) as Outcome.Ok).value
        r = (RoomProtocol.speak(r, "Öneren", "revize", now = T0) as Outcome.Ok).value
        assertTrue(RoomProtocol.advance(r, now = T0) is Outcome.Err)
        r = (RoomProtocol.decide(r, "karar", now = T0) as Outcome.Ok).value
        assertEquals(RoomPhase.DECISION, r.phase)
        assertEquals(RoomPhase.CLOSED, (RoomProtocol.close(r, now = T0) as Outcome.Ok).value.phase)
    }
}

class CityMultiModelTest {

    private val a = MultiSlot("A", ModelId("gpt-4o"), "openai-1")
    private val b = MultiSlot("B", ModelId("claude-sonnet-4"), "anthropic-1")

    @Test
    fun `kanit kapisi - sayi iddiasi kanitsizsa reddedilir, gevsek modda gecer`() {
        val s = (MultiModelEngine.start("mm1", "Rapor", listOf(a, b), maxRounds = 2, now = T0) as Outcome.Ok).value
        assertTrue(MultiModelEngine.submitDraft(s, a.seatKey, "3 hata bulundu", evidence = "kanıt satırı", now = T0) is Outcome.Err)
        assertTrue(MultiModelEngine.submitDraft(s, a.seatKey, "3 hata bulundu", evidence = "kanıt satırı", now = T0, strict = false) is Outcome.Ok)
        assertTrue(MultiModelEngine.submitDraft(s, a.seatKey, "3 hata bulundu", evidence = "rg: 3", now = T0) is Outcome.Ok)
    }

    @Test
    fun `kendi taslagini denetleyemez ve tam akis kapanir`() {
        var s = (MultiModelEngine.start("mm2", "Rapor", listOf(a, b), maxRounds = 1, now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.submitDraft(s, a.seatKey, "A", now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.submitDraft(s, b.seatKey, "B", now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.advance(s, T0) as Outcome.Ok).value
        assertTrue(MultiModelEngine.review(s, a.seatKey, a.seatKey, ReviewVerdict.APPROVE, "kendim", now = T0) is Outcome.Err)
        s = (MultiModelEngine.review(s, a.seatKey, b.seatKey, ReviewVerdict.APPROVE, "iyi", score = 4, now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.review(s, b.seatKey, a.seatKey, ReviewVerdict.APPROVE, "iyi", score = 5, now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.advance(s, T0) as Outcome.Ok).value
        s = (MultiModelEngine.submitRevision(s, a.seatKey, "A2", now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.submitRevision(s, b.seatKey, "B2", now = T0) as Outcome.Ok).value
        s = (MultiModelEngine.advance(s, T0) as Outcome.Ok).value
        assertTrue(MultiModelEngine.judge(s, ReviewVerdict.APPROVE, "onay", "", T0) is Outcome.Err)
        s = (MultiModelEngine.judge(s, ReviewVerdict.APPROVE, "onay", "çıktı: 2/2", T0) as Outcome.Ok).value
        assertTrue(MultiModelEngine.finalize(s, "karar", "", T0) is Outcome.Err)
        s = (MultiModelEngine.finalize(s, "karar", "çıktı: 2/2", T0) as Outcome.Ok).value
        s = (MultiModelEngine.advance(s, T0) as Outcome.Ok).value
        assertEquals(MultiPhase.CLOSED, s.phase)
    }
}

class CityAnalysisTest {

    @Test
    fun `dongu hata - bagimsiz gruplar kaynak paylasmaz`() {
        val cyc = listOf(TaskNode("a", requires = setOf("b")), TaskNode("b", requires = setOf("a")))
        assertTrue(TaskGraph.cycles(cyc).isNotEmpty())
        assertTrue(TaskGraph.order(cyc) is Outcome.Err)
        val nodes = listOf(TaskNode("a", resourceKey = "k"), TaskNode("b", resourceKey = "k"), TaskNode("c"))
        val groups = TaskGraph.independentSets(nodes)
        assertEquals(nodes.size, groups.flatten().size)
        assertTrue(groups.none { "a" in it && "b" in it })
    }

    @Test
    fun `tam denetim alti kontrol kosar`() {
        val catalog = BuiltinCatalog.builtin()
        val rep = SystemAudit.audit(AuditInput(catalog = catalog, state = CityState(map = catalog.map), now = T0))
        assertEquals(6, rep.checksRun)
        assertTrue(rep.ok)
    }

    @Test
    fun `kilavuz tutarli`() {
        assertTrue(CityGuide.validate().toString(), CityGuide.validate().isEmpty())
        assertTrue(CityGuide.search("koltuk").isNotEmpty())
    }
}

class CityAppSourceTest {

    @Test
    fun `TeamStore ekipleri sehre gercek uye olarak aktarilir`() {
        val base = BuiltinCatalog.builtin()
        val teams = listOf(
            appTeam("t1", "Plan Ekibi", listOf(
                TeamMember("Ada", role = "researcher", providerInstanceId = "inst-1", modelId = "m-1"),
                TeamMember("Bora", role = "engineer"),
            )),
            appTeam("t2", "Yazı Ekibi", listOf(TeamMember("Cem", role = "editor"))),
        )
        val catalog = AppTeamSource.catalog(base, teams)
        assertTrue(catalog.validate().toString(), catalog.validate().isEmpty())
        assertEquals(2, catalog.teams.size)
        assertTrue(TeamRoles.all.all { AppTeamSource.roleIdOf(it.key) in catalog.roles })

        val boards = mapOf("t1" to TaskBoard(tasks = listOf(
            TeamTask(id = "k1", title = "Araştır", state = TaskState.OPEN, owner = "Ada", priority = TaskPriority.HIGH),
            TeamTask(id = "k2", title = "Yaz", state = TaskState.DOING, owner = "Bora", dependsOn = listOf("k1")),
        )))
        val st = AppTeamSource.buildState(catalog, teams, boards)
        assertEquals(3, st.citizens.size)
        assertEquals(2, st.teams.size)
        val ada = st.citizens[AppTeamSource.citizenIdOf("t1", "Ada")]
        assertNotNull(ada)
        assertEquals("Ada", ada!!.name)
        assertEquals(AppTeamSource.teamIdOf("t1"), ada.teamId)
        assertEquals(2, st.work.size)
        val k2 = st.work[TaskId("k2")]!!
        assertEquals(WorkState.IN_PROGRESS, k2.state)
        assertEquals(setOf(TaskId("k1")), k2.dependsOn)
        assertEquals(Priority.HIGH, st.work[TaskId("k1")]!!.priority)
    }

    @Test
    fun `ProviderConfig - koltuk instanceId slash modelId, uye atamasi cozulur`() {
        val cfg = ProviderConfig(
            instances = mutableListOf(
                ProviderInstance(id = "inst-1", label = "OpenAI", providerType = ProviderType.openAI, credentialType = ProviderCredential.apiKey),
                ProviderInstance(id = "inst-2", label = "OpenRouter", providerType = ProviderType.openRouter, credentialType = ProviderCredential.apiKey),
            ),
            modelEntries = mutableListOf(
                ModelEntry("inst-1", LLMModel("gpt-x", "GPT X", "OpenAI", contextWindow = 200_000, supportsReasoning = true)),
                ModelEntry("inst-2", LLMModel("gpt-x", "GPT X via OR", "OpenRouter", contextWindow = 128_000)),
            ),
        )
        val board = AppProviderSource.board(cfg)
        assertEquals(2, board.accounts.size)
        assertEquals(2, board.models.map { it.id }.distinct().size)
        assertEquals(2, board.selected.size)
        val seat1 = board.selected.first { it.accountId == "inst-1" }
        assertEquals("inst-1", seat1.accountId)
        assertEquals("gpt-x", seat1.modelId.value)
        val teams = listOf(appTeam("t1", "Ekip", listOf(TeamMember("Ada", role = "engineer", providerInstanceId = "inst-1", modelId = "gpt-x"))))
        val assign = AppProviderSource.assignments(teams, board)
        assertEquals(setOf(seat1), assign[AppTeamSource.citizenIdOf("t1", "Ada")])
    }

    @Test
    fun `TaskStore board tek tek is'e cevrilir`() {
        val board = TaskBoard(tasks = listOf(
            TeamTask(id = "a", title = "A", state = TaskState.DROPPED, priority = TaskPriority.BACKGROUND, dependsOn = listOf("z")),
        ))
        val w = AppTaskSource.workItems("t1", board).single()
        assertEquals(WorkState.BLOCKED, w.state)
        assertEquals(Priority.LOW, w.priority)
        assertEquals(setOf(TaskId("z")), w.dependsOn)
        assertEquals(AppTeamSource.teamIdOf("t1"), w.teamId)
    }
}

class CityLookTest {

    @Test
    fun `vurgu rengi bilinmeyen anahtarda varsayilana duser`() {
        assertEquals(CityAccent.DEFAULT, CityLook.accentOf("default"))
        assertEquals(CityAccent.VIOLET, CityLook.accentOf("violet"))
        assertEquals(CityAccent.DEFAULT, CityLook.accentOf("yok-boyle-bir-sey"))
        assertEquals(CityAccent.DEFAULT, CityLook.accentOf(""))
    }

    @Test
    fun `tema ayari acik koyu sistem`() {
        assertTrue(CityLook.darkFor("dark", appDark = false))
        assertFalse(CityLook.darkFor("light", appDark = true))
        assertTrue(CityLook.darkFor("system", appDark = true))
        assertFalse(CityLook.darkFor("system", appDark = false))
    }

    @Test
    fun `avatar boyutu ve sikilik ayari gecerli degerlerde olcek degistirir`() {
        assertEquals(34, CityLook.avatarSizeDp("sm"))
        assertEquals(46, CityLook.avatarSizeDp("md"))
        assertEquals(60, CityLook.avatarSizeDp("lg"))
        assertEquals(46, CityLook.avatarSizeDp("bilinmeyen"))
        assertTrue(CityLook.rowPadding(compact = true) < CityLook.rowPadding(compact = false))
    }

    @Test
    fun `durum ve sikayet etiketleri bos degil`() {
        CitizenStatus.entries.forEach { assertTrue(CityLook.statusLabel(it).isNotBlank()) }
        ComplaintStatus.entries.forEach { assertTrue(CityLook.complaintStatusLabel(it).isNotBlank()) }
        ComplaintSeverity.entries.forEach { assertTrue(CityLook.severityLabel(it).isNotBlank()) }
        SettingSection.entries.forEach { assertTrue(CityLook.sectionLabel(it).isNotBlank()) }
        RoomType.entries.forEach { assertTrue(CityLook.roomIcon(it).isNotBlank()) }
        ObjectKind.entries.forEach { assertTrue(CityLook.objectIcon(it).isNotBlank()) }
    }

    @Test
    fun `kisisellestirme ayarlari semada ve bagli`() {
        listOf("gen.accent", "gen.compact", "members.avatarSize").forEach { k ->
            assertNotNull("ayar yok: $k", SettingsBook.def(k))
            assertTrue("ayar bagli degil: $k", SettingsBook.isWired(k))
        }
        val accent = SettingsBook.def("gen.accent")!!
        assertEquals(SettingKind.CHOICE, accent.kind)
        assertEquals(CityAccent.entries.map { it.key }.toSet(), accent.choices.toSet())
        assertEquals(6, accent.choices.size)
        assertEquals("md", SettingsBook.get(emptyMap(), "members.avatarSize"))
    }
}
