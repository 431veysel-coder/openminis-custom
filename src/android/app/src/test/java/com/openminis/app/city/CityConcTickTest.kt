// ============================================================================
//  OpenMinis City — Eşzamanlılık tavanı tick içinde uygulanır (regresyon).
//  Bulgu (v235 incelemesi): perTeam sayacı tick içinde artmıyordu; tavan 2
//  iken 3 boşta üye aynı tick'te 3 iş başlatıyordu.
// ============================================================================
package com.openminis.app.city

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class CityConcTickTest {

    private object NullStore : StateStore {
        override suspend fun save(state: CityState) {}
        override suspend fun load(): CityState? = null
    }

    private object NullSink : EventSink {
        override suspend fun append(records: List<EventRecord>) {}
        override suspend fun recent(limit: Int): List<EventRecord> = emptyList()
        override suspend fun find(type: String?, actor: String?, limit: Int): List<EventRecord> = emptyList()
    }

    private fun engine(cfg: CityConfig): Pair<CityEngine, CityState> {
        val catalog = BuiltinCatalog.builtin()
        val room = catalog.map.rooms.values.first { it.type == RoomType.WORKSTATION }
        val skill = SkillId("skill-kod")
        val teamId = TeamId("t-1")
        val ids = (1..3).map { CitizenId("c-$it") }
        val citizens = ids.associateWith { id ->
            Citizen(
                id = id, name = "Üye ${id.value}", roleId = RoleId("role-eng"),
                homeDistrict = DistrictId("d"), homeRoom = room.id, room = room.id,
                status = CitizenStatus.IDLE,
                skills = mapOf(skill to SkillHolding(skill, SkillLevel.PROFICIENT, certified = true)),
                teamId = teamId, workStartHour = 0, workEndHour = 23,
            )
        }
        val team = Team(TeamId("t-1"), "Ekip", "test", DistrictId("d"), room.id, ids.first(), ids.toSet(), setOf(skill))
        val work = ids.mapIndexed { i, id ->
            val wid = TaskId("w-$i")
            wid to WorkItem(id = wid, title = "İş $i", state = WorkState.QUEUED, teamId = teamId, citizenId = null, skill = skill, priority = Priority.NORMAL, createdAt = Instant.parse("2026-12-17T08:00:0${i}Z"))
        }.toMap()
        val e = CityEngine(catalog, cfg, NullStore, NullSink)
        val st = e.state.value.copy(citizens = citizens, teams = mapOf(teamId to team), work = work)
        e.state.value = st
        return e to st
    }

    @Test
    fun `perTeam tavani asilirsa fazla uye ayni tickte is baslatmaz`() {
        val (e, _) = engine(CityConfig(maxConcurrentPerTeam = 2, maxConcurrentMembers = 8, queuePolicy = "FIFO"))
        val after = e.tickOnce(Instant.parse("2026-12-17T09:00:00Z"))
        assertEquals(2, after.work.values.count { it.state == WorkState.IN_PROGRESS })
        assertEquals(1, after.work.values.count { it.state == WorkState.QUEUED })
    }

    @Test
    fun `toplam tavan geçerli olur`() {
        val (e, _) = engine(CityConfig(maxConcurrentPerTeam = 5, maxConcurrentMembers = 1, queuePolicy = "FIFO"))
        val after = e.tickOnce(Instant.parse("2026-12-17T09:00:00Z"))
        assertEquals(1, after.work.values.count { it.state == WorkState.IN_PROGRESS })
    }
}
