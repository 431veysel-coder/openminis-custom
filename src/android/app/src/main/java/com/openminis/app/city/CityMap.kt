@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
// ============================================================================
//  OpenMinis City v4 — 02 · Harita (SABİT altyapı)
//  Kural: bu dosyadaki hiçbir tip çalışma zamanında değişmez.
//  Vatandaş hareket eder, harita etmez.
// ============================================================================
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Duration

// ─────────────────────────────────────────────────────────── koordinat ──────

@Serializable
data class Point(val x: Double, val y: Double, val level: Int = 0) {
    fun distanceTo(o: Point): Double = Math.hypot(o.x - x, o.y - y)
}

@Serializable
data class Environment(
    val celsius: Double = 22.0,
    val humidity: Double = 45.0,
    val co2ppm: Int = 500,
    val noiseDb: Double = 35.0,
    val lux: Int = 350,
) {
    /** 0..100 — ölçülen değerlerden türetilir, sabit yazılmaz. */
    fun comfort(): Int {
        var s = 100
        if (celsius < 19 || celsius > 26) s -= 20
        if (humidity < 30 || humidity > 65) s -= 12
        if (co2ppm > 1000) s -= 25
        if (noiseDb > 60) s -= 15
        if (lux < 150) s -= 10
        return s.coerceIn(0, 100)
    }
}

@Serializable
enum class ZoneType { WORK, FOCUS, MEETING, REST, SLEEP, SOCIAL, TRANSIT, GREEN, UTILITY }

@Serializable
enum class RoomType {
    WORKSTATION, FOCUS_BOOTH, MEETING, HALL, LOUNGE, KITCHEN, GYM,
    LIBRARY, SERVER, BEDROOM, BATH, GARDEN, CORRIDOR, STAIR, LIFT, ENTRANCE, PARKING,
}

@Serializable
enum class RouteType { CORRIDOR, STAIR, LIFT, BRIDGE, TUNNEL, WALKWAY, EMERGENCY }

@Serializable
enum class Accessibility { FULL, ASSISTED, RESTRICTED, EMERGENCY_ONLY }

// ─────────────────────────────────────────────────────────── parçalar ──────

@Serializable
data class ZoneRules(
    val maxStay: Duration = Duration.ofHours(8),
    val needsBooking: Boolean = false,
    val silent: Boolean = false,
    val requiresPermission: Permission? = null,
)

@Serializable
data class Zone(
    val id: ZoneId,
    val name: String,
    val type: ZoneType,
    val capacity: Int,
    val amenities: Set<String> = emptySet(),
    val rules: ZoneRules = ZoneRules(),
) {
    /** Bölge tipi hangi aktiviteye uygun — planlayıcı bunu kullanır. */
    fun suits(activityType: ActivityType): Boolean = when (type) {
        ZoneType.WORK -> activityType in setOf(ActivityType.WORK, ActivityType.CODE, ActivityType.REVIEW)
        ZoneType.FOCUS -> activityType in setOf(ActivityType.CODE, ActivityType.RESEARCH, ActivityType.REVIEW)
        ZoneType.MEETING -> activityType in setOf(ActivityType.MEETING, ActivityType.TRAINING)
        ZoneType.REST, ZoneType.SLEEP -> activityType in setOf(ActivityType.REST, ActivityType.SLEEP, ActivityType.MEAL)
        ZoneType.SOCIAL -> activityType in setOf(ActivityType.SOCIAL, ActivityType.MEAL)
        ZoneType.TRANSIT -> activityType == ActivityType.COMMUTE
        else -> false
    }
}

@Serializable
data class Room(
    val id: RoomId,
    val name: String,
    val buildingId: BuildingId,
    val zoneId: ZoneId,
    val floor: Int,
    val point: Point,
    val capacity: Int = 1,
    val type: RoomType = RoomType.WORKSTATION,
    val equipment: Set<String> = emptySet(),
    val environment: Environment = Environment(),
    val accessible: Boolean = true,
) {
    val canHost: Boolean get() = capacity > 0 && type !in setOf(RoomType.CORRIDOR, RoomType.STAIR, RoomType.LIFT)
}

@Serializable
enum class BuildingKind { OFFICE, LAB, RESIDENCE, COMMUNITY, UTILITY, LANDMARK }

@Serializable
data class Building(
    val id: BuildingId,
    val name: String,
    val districtId: DistrictId,
    val kind: BuildingKind,
    val floors: Int,
    val roomIds: Set<RoomId>,
    val facilities: Set<String> = emptySet(),
)

@Serializable
data class Route(
    val id: RouteId,
    val from: RoomId,
    val to: RoomId,
    val type: RouteType = RouteType.CORRIDOR,
    val metres: Double = 10.0,
    val walkMillis: Long = 10_000,
    val accessibility: Accessibility = Accessibility.FULL,
    val open: Boolean = true,
) {
    fun weight(preferLift: Boolean): Double = when {
        !open -> Double.MAX_VALUE
        type == RouteType.EMERGENCY -> Double.MAX_VALUE
        preferLift && type == RouteType.LIFT -> metres * 0.5
        else -> metres
    }
}

@Serializable
data class District(
    val id: DistrictId,
    val name: String,
    val purpose: String,
    val specialties: Set<String>,
    val centerRoom: RoomId,
    val buildingIds: Set<BuildingId>,
    val zoneIds: Set<ZoneId>,
    val headcount: Int,
) {
    fun hasSpecialty(s: String): Boolean = specialties.any { it.equals(s, ignoreCase = true) }
}

// ─────────────────────────────────────────────────────────── harita ────────

/**
 * Şehrin tamamı. Tek gerçek kaynak; oluşturulduktan sonra değişmez.
 * Komşuluk ve en kısa yol önbelleği ilk kullanımda hesaplanır (thread-safe).
 */
@Serializable
data class CityMap(
    val cityId: CityId,
    val name: String,
    val districts: Map<DistrictId, District>,
    val buildings: Map<BuildingId, Building>,
    val rooms: Map<RoomId, Room>,
    val routes: Map<RouteId, Route>,
    val zones: Map<ZoneId, Zone>,
) {
    /** Komşuluk listesi — geçişli bağlantılar eklenir. */
    val neighbours: Map<RoomId, List<Route>> by lazy {
        val map = HashMap<RoomId, MutableList<Route>>()
        routes.values.forEach { r ->
            if (!r.open || r.type == RouteType.EMERGENCY) return@forEach
            map.getOrPut(r.from) { mutableListOf() }.add(r)
            map.getOrPut(r.to) { mutableListOf() }.add(
                Route(r.id, r.to, r.from, r.type, r.metres, r.walkMillis, r.accessibility, r.open)
            )
        }
        map
    }

    val walkCache: MutableMap<Pair<RoomId, RoomId>, Walk> by lazy { java.util.concurrent.ConcurrentHashMap() }

    /**
     * Dijkstra (ağırlıklı, önbellekli). Yol yoksa Walk.Unreachable.
     * Kapasite/hız sabitleri burada değil, config'ten gelir.
     */
    fun walk(from: RoomId, to: RoomId, preferLift: Boolean = true): Walk {
        if (from == to) return Walk(from, listOf(to), 0.0, 0L)
        val key = from to to
        walkCache[key]?.let { return it }
        if (rooms[from] == null || rooms[to] == null) return Walk.Unreachable(from, to, "oda yok")

        val dist = HashMap<RoomId, Double>()
        val prev = HashMap<RoomId, Route>()
        val done = HashSet<RoomId>()
        val queue = java.util.PriorityQueue<Pair<Double, RoomId>>(compareBy { it.first })

        dist[from] = 0.0
        queue.add(0.0 to from)

        while (queue.isNotEmpty()) {
            val (d, u) = queue.poll()
            if (!done.add(u)) continue
            if (u == to) break
            neighbours[u]?.forEach { route ->
                val w = route.weight(preferLift)
                if (w >= Double.MAX_VALUE) return@forEach
                val alt = d + w
                if (alt < (dist[route.to] ?: Double.MAX_VALUE)) {
                    dist[route.to] = alt
                    prev[route.to] = route
                    queue.add(alt to route.to)
                }
            }
        }

        val walk = if (!dist.containsKey(to)) Walk.Unreachable(from, to, "bağlantı yok") else {
            val path = ArrayList<RoomId>()
            var cur: RoomId? = to
            while (cur != null) {
                path.add(cur)
                val step: Route? = cur?.let { prev[it] }
                cur = step?.from
            }
            path.reverse()
            val metres = dist[to]!!
            val millis = path.zipWithNext().sumOf { (a, b) ->
                neighbours[a]?.firstOrNull { it.to == b }?.walkMillis ?: 10_000L
            }
            Walk(from, path, metres, millis)
        }
        walkCache[key] = walk
        return walk
    }

    /** Bir bölgedeki odalar. */
    fun roomsInZone(zoneId: ZoneId): List<Room> = rooms.values.filter { it.zoneId == zoneId }

    /** Bir mahalledeki odalar. */
    fun roomsInDistrict(districtId: DistrictId): List<Room> {
        val d = districts[districtId] ?: return emptyList()
        return d.buildingIds.flatMap { buildings[it]?.roomIds ?: emptySet() }.mapNotNull { rooms[it] }
    }

    /** Aktivite tipine uyan, en yakın boş olabilecek oda. */
    fun findRoom(from: RoomId, type: ActivityType, preferDistrict: DistrictId? = null): RoomId? {
        val candidateRooms = if (preferDistrict != null) roomsInDistrict(preferDistrict) else rooms.values.toList()
        return candidateRooms
            .filter { room ->
                val zone = zones[room.zoneId]
                room.canHost && zone != null && zone.suits(type)
            }
            .map { room -> room to walk(from, room.id).metres }
            .filter { it.second < Double.MAX_VALUE }
            .minByOrNull { it.second }
            ?.first?.id
    }

    /** Bütünlük kontrolü — kurulum anında çağrılır, kırmızıysa harita yüklenmez. */
    fun validate(): List<String> {
        val problems = mutableListOf<String>()
        buildings.values.forEach { b ->
            if (districts[b.districtId] == null) problems += "bina ${b.id} bilinmeyen mahalle ${b.districtId}"
            b.roomIds.forEach { rid ->
                val r = rooms[rid] ?: run { problems += "bina ${b.id} → olmayan oda $rid"; return@forEach }
                if (r.buildingId != b.id) problems += "oda $rid binası ${r.buildingId}, binada kayıtlı ${b.id}"
            }
        }
        rooms.values.forEach { r ->
            if (zones[r.zoneId] == null) problems += "oda ${r.id} bilinmeyen bölge ${r.zoneId}"
            if (buildings[r.buildingId] == null) problems += "oda ${r.id} bilinmeyen bina ${r.buildingId}"
        }
        districts.values.forEach { d ->
            if (rooms[d.centerRoom] == null) problems += "mahalle ${d.id} merkez odası yok"
        }
        routes.values.forEach { r ->
            if (rooms[r.from] == null) problems += "güzergah ${r.id} çıkış odası yok"
            if (rooms[r.to] == null) problems += "güzergah ${r.id} varış odası yok"
        }
        return problems
    }
}

/** Yürüyüş sonucu — mesafe ve süre ölçülmüş, tahmin edilmemiş. */
@Serializable
data class Walk(
    val from: RoomId,
    val path: List<RoomId>,
    val metres: Double,
    val millis: Long,
    val failure: String? = null,
) {
    val reachable: Boolean get() = failure == null
    val minutes: Double get() = millis / 60_000.0

    companion object {
        fun Unreachable(from: RoomId, to: RoomId, why: String) =
            Walk(from, emptyList(), Double.MAX_VALUE, Long.MAX_VALUE, "$from → $to: $why")
    }
}

// ─────────────────────────────────────────────────────────── yapılandırma ──

@Serializable
data class CityConfig(
    val cityId: CityId = CityId("openminis-main"),
    val name: String = "OpenMinis City",
    val tickMillis: Long = 1_000,
    val backgroundTickMillis: Long = 300_000,
    val autosaveMillis: Long = 300_000,
    val timezone: String = "Europe/Istanbul",
    val backgroundEnabled: Boolean = true,
    val pauseWhenEmpty: Boolean = true,
    val movement: MovementConfig = MovementConfig(),
    val energy: EnergyConfig = EnergyConfig(),
    val budget: Budget = Budget.TEAM_DAY,
    /** Tick başına en fazla kaç boşta vatandaşa iş verilir (ayar: sim.maxTasksPerTick). */
    val maxTasksPerTick: Int = 8,
    /** Bütçe aşımında ekibi duraklat (ayar: sim.autoPauseOnBudget). */
    val autoPauseOnBudget: Boolean = true,
    /** Bellekte tutulan olay kaydı tavanı (ayar: data.eventHistoryLimit). */
    val eventHistoryLimit: Int = 300,
    /** İzindeki üyenin açık işini kuyruğa geri koy (ayar: members.reassignOnLeave). */
    val reassignOnLeave: Boolean = false,
    /** Aynı anda çalışabilecek üye tavanı (ayar: concurrency.maxMembers). 0 = sınırsız. */
    val maxConcurrentMembers: Int = 0,
    /** Bir ekipten aynı anda en fazla kaç üye (ayar: concurrency.perTeam). 0 = sınırsız. */
    val maxConcurrentPerTeam: Int = 0,
    /** Kuyruk sırası: FIFO | PRIORITY (ayar: concurrency.queuePolicy). Varsayılan eski davranış: öncelik. */
    val queuePolicy: String = "PRIORITY",
) {
    init {
        require(tickMillis in 100..10_000) { "tick 100..10000 ms arası olmalı" }
        require(backgroundTickMillis >= 60_000) { "arka plan tick en az 60 sn" }
    }
}

@Serializable
data class MovementConfig(
    val walkMetresPerSecond: Double = 1.4,
    val preferLift: Boolean = true,
    val maxCommute: Duration = Duration.ofMinutes(30),
)

@Serializable
data class EnergyConfig(
    val max: Int = 100,
    val workDrainPerHour: Double = 10.0,
    val restRecoveryPerHour: Double = 5.0,
    val sleepMultiplier: Double = 2.0,
    /** Bu eşiğin altında çalışma reddedilir — ölçülmüş politika, sabit değil. */
    val workFloor: Int = 25,
)
