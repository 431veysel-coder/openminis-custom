// ============================================================================
//  OpenMinis City v5 — 17 · İç yapı: mahalle, ev, iş yeri, nesne, etkileşim
//  Kural: şehir yalnız odalar değildir. Mahallenin blok/sokak yapısı, evin
//  odaları ve içindeki nesneler, nesneyle yapılabilen eylemler burada tanımlı.
//  Etkileşim SAF fonksiyondur: aynı girdi → aynı sonuç, yan etki yok.
// ============================================================================
package com.openminis.app.city

import kotlinx.serialization.Serializable
import java.time.Instant

// ─────────────────────────────────────────────────────────── nesne ─────────

@Serializable
enum class ObjectKind {
    FURNITURE, DEVICE, APPLIANCE, STORAGE, DECOR, PLANT, TOOL,
    DOOR, NOTICEBOARD, TERMINAL, SEAT, LAMP, VEHICLE,
}

@Serializable
enum class ObjectAction {
    SIT, USE, OPEN, READ, TAKE, WATCH, CHARGE, TALK, WORK,
    SLEEP, COOK, STORE, CLEAN, REST, EXIT, MAINTENANCE,
}

/**
 * Bir odadaki/bir evdeki dokunulabilir nesne.
 * `energyDelta`: eylemin enerjiye etkisi (+ toparlanma, − harcama).
 * `moodDelta`: −5..+5 keyif etkisi (0 = ölçülmemiş/nötr değil, bilinçli nötr).
 */
@Serializable
data class InteractiveObject(
    val id: String,
    val name: String,
    val kind: ObjectKind,
    val actions: Set<ObjectAction>,
    val energyDelta: Int = 0,
    val moodDelta: Int = 0,
    val seats: Int = 0,
    val description: String = "",
)

// ─────────────────────────────────────────────────────────── ev ────────────

@Serializable
enum class HomeSpaceKind { ENTRANCE, LIVING, KITCHEN, BEDROOM, STUDY, BATH, BALCONY, STORAGE, GARDEN, GARAGE }

@Serializable
data class HomeSpace(
    val kind: HomeSpaceKind,
    val name: String,
    val areaSqm: Int,
    val objects: List<InteractiveObject>,
)

/** Bir ev tipi: kaç kişi yaşar, hangi odalar ve nesneler var. */
@Serializable
data class HomeTemplate(
    val id: String,
    val name: String,
    val capacity: Int,
    val style: String,
    val spaces: List<HomeSpace>,
) {
    fun objects(): List<InteractiveObject> = spaces.flatMap { it.objects }
}

/** Bir arsa: mahalledeki adres. */
@Serializable
data class HouseLot(
    val address: String,
    val lotNumber: Int,
    val buildingId: BuildingId,
    val homeTemplateId: String,
    val districtId: DistrictId,
)

@Serializable
data class Block(
    val id: String,
    val name: String,
    val lots: List<HouseLot>,
)

@Serializable
data class Neighborhood(
    val id: String,
    val districtId: DistrictId,
    val name: String,
    val lanes: List<String>,
    val blocks: List<Block>,
) {
    fun lots(): List<HouseLot> = blocks.flatMap { it.lots }
    val buildingIds: Set<BuildingId> get() = lots().map { it.buildingId }.toSet()
}

// ─────────────────────────────────────────────────────────── geçişler ──────

@Serializable
enum class TransitionKind { DOOR, STAIR, LIFT, GATE, BRIDGE, CORRIDOR, EMERGENCY_EXIT }

/** İki mekân arasındaki geçiş. `passable=false` ise kapalı (kilitli/bakımda). */
@Serializable
data class Transition(
    val from: String,
    val to: String,
    val kind: TransitionKind,
    val label: String,
    val passable: Boolean = true,
)

// ─────────────────────────────────────────────────────────── iş yeri ───────

@Serializable
enum class WorkSectionKind { OPEN_OFFICE, FOCUS, LAB, WORKSHOP, SERVER_ROOM, MEETING, RECEPTION, STORAGE, KITCHENETTE }

@Serializable
data class WorkSection(
    val id: String,
    val name: String,
    val kind: WorkSectionKind,
    val floor: Int,
    val capacity: Int,
    val zoneType: ZoneType,
    val objects: List<InteractiveObject>,
)

// ─────────────────────────────────────────────────────────── dinlenme ──────

@Serializable
enum class RestSpotKind { LOUNGE, CAFETERIA, GARDEN, GYM, QUIET_ROOM, NAP_ROOM, TERRACE }

@Serializable
data class RestSpot(
    val id: String,
    val name: String,
    val kind: RestSpotKind,
    val capacity: Int,
    val energyPerHour: Int,
    val objects: List<InteractiveObject>,
)

// ─────────────────────────────────────────────────────────── yapı özeti ────

@Serializable
data class CityStructure(
    val neighborhoods: List<Neighborhood>,
    val homeTemplates: List<HomeTemplate>,
    val workSections: List<WorkSection>,
    val restSpots: List<RestSpot>,
    val transitions: List<Transition>,
) {
    fun homeTemplate(id: String): HomeTemplate? = homeTemplates.firstOrNull { it.id == id }
    fun neighborhoodOf(district: DistrictId): Neighborhood? = neighborhoods.firstOrNull { it.districtId == district }
}

// ─────────────────────────────────────────────────────────── etkileşim ─────

data class InteractionResult(
    val ok: Boolean,
    val message: String,
    val energyAfter: Int,
    val moodDelta: Int,
)

/**
 * Nesne ile eylem. Kural: eylem nesnenin `actions` listesinde YOKSA çalışmaz.
 * Enerji 0..max aralığına sıkıştırılır; sonuç çağırana olduğu gibi döner.
 */
object InteriorBook {

    private fun obj(id: String, name: String, kind: ObjectKind, vararg actions: ObjectAction,
                    energyDelta: Int = 0, moodDelta: Int = 0, seats: Int = 0, description: String = "") =
        InteractiveObject(id, name, kind, actions.toSet(), energyDelta, moodDelta, seats, description)

    // ── oda tipine göre standart nesneler ──

    fun objectsFor(roomType: RoomType): List<InteractiveObject> = when (roomType) {
        RoomType.WORKSTATION -> listOf(
            obj("desk", "Çalışma masası", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.SIT, energyDelta = -1),
            obj("monitor", "Monitör", ObjectKind.DEVICE, ObjectAction.USE, ObjectAction.CHARGE, energyDelta = -1),
            obj("chair", "Sandalye", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, moodDelta = 1, seats = 1),
            obj("lamp", "Masa lambası", ObjectKind.LAMP, ObjectAction.USE, ObjectAction.OPEN),
            obj("terminal", "Terminal", ObjectKind.TERMINAL, ObjectAction.USE, ObjectAction.WORK),
        )
        RoomType.FOCUS_BOOTH -> listOf(
            obj("booth_desk", "Sessiz çalışma masası", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.SIT, energyDelta = -1),
            obj("headphones", "Kulaklık", ObjectKind.TOOL, ObjectAction.TAKE, ObjectAction.USE),
            obj("sign", "Sessizlik tabelası", ObjectKind.DECOR, ObjectAction.READ),
        )
        RoomType.MEETING -> listOf(
            obj("meeting_table", "Toplantı masası", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.TALK, ObjectAction.WORK, seats = 8),
            obj("board", "Yazı tahtası", ObjectKind.NOTICEBOARD, ObjectAction.READ, ObjectAction.WORK),
            obj("projector", "Projektör", ObjectKind.DEVICE, ObjectAction.USE, ObjectAction.WATCH),
        )
        RoomType.HALL -> listOf(
            obj("podium", "Kürsü", ObjectKind.FURNITURE, ObjectAction.TALK, ObjectAction.SIT),
            obj("mic", "Mikrofon", ObjectKind.DEVICE, ObjectAction.USE, ObjectAction.TALK),
            obj("hall_seats", "Sıralar", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.WATCH, seats = 30),
        )
        RoomType.LOUNGE -> listOf(
            obj("sofa", "Kanepe", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 4),
            obj("coffee_table", "Sehpa", ObjectKind.FURNITURE, ObjectAction.USE),
            obj("tv", "Ekran", ObjectKind.DEVICE, ObjectAction.WATCH, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
            obj("water", "Su sebilı", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1),
        )
        RoomType.KITCHEN -> listOf(
            obj("counter", "Tezgah", ObjectKind.FURNITURE, ObjectAction.COOK, ObjectAction.CLEAN),
            obj("fridge", "Buzdolabı", ObjectKind.APPLIANCE, ObjectAction.OPEN, ObjectAction.TAKE, energyDelta = 1),
            obj("coffee", "Kahve makinesi", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 2, moodDelta = 1),
            obj("table", "Masa", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.USE, seats = 4),
        )
        RoomType.GYM -> listOf(
            obj("treadmill", "Koşu bandı", ObjectKind.DEVICE, ObjectAction.USE, energyDelta = -2, moodDelta = 2),
            obj("mat", "Mat", ObjectKind.FURNITURE, ObjectAction.USE, ObjectAction.REST),
            obj("locker", "Dolap", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.STORE),
        )
        RoomType.LIBRARY -> listOf(
            obj("shelf", "Kitaplık", ObjectKind.STORAGE, ObjectAction.READ, ObjectAction.OPEN, ObjectAction.TAKE),
            obj("reading_desk", "Okuma masası", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.READ, ObjectAction.WORK, seats = 2),
        )
        RoomType.SERVER -> listOf(
            obj("rack", "Sunucu rafı", ObjectKind.DEVICE, ObjectAction.USE, ObjectAction.MAINTENANCE),
            obj("console", "Konsol", ObjectKind.TERMINAL, ObjectAction.WORK, ObjectAction.USE),
            obj("cooling", "Soğutma ünitesi", ObjectKind.DEVICE, ObjectAction.MAINTENANCE),
        )
        RoomType.BEDROOM -> listOf(
            obj("bed", "Yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
            obj("wardrobe", "Gardırop", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.STORE),
            obj("nightstand", "Komodin", ObjectKind.FURNITURE, ObjectAction.USE, ObjectAction.STORE),
        )
        RoomType.BATH -> listOf(
            obj("sink", "Lavabo", ObjectKind.APPLIANCE, ObjectAction.USE, ObjectAction.CLEAN),
            obj("shower", "Duş", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
        )
        RoomType.GARDEN -> listOf(
            obj("bench", "Bahçe bankı", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, energyDelta = 3, moodDelta = 2, seats = 3),
            obj("tree", "Ağaç", ObjectKind.PLANT, ObjectAction.WATCH, ObjectAction.REST, moodDelta = 1),
            obj("fountain", "Çeşme", ObjectKind.DECOR, ObjectAction.WATCH, moodDelta = 1),
        )
        RoomType.CORRIDOR, RoomType.STAIR, RoomType.LIFT, RoomType.ENTRANCE, RoomType.PARKING -> listOf(
            obj("sign", "Yön tabelası", ObjectKind.DECOR, ObjectAction.READ),
            obj("door", "Kapı", ObjectKind.DOOR, ObjectAction.OPEN, ObjectAction.EXIT),
        )
    }

    // ── ev tipleri (3) ──

    fun homeTemplates(): List<HomeTemplate> = listOf(
        HomeTemplate(
            id = "home-studio", name = "Stüdyo Daire", capacity = 1, style = "tek kişilik, kompakt",
            spaces = listOf(
                HomeSpace(HomeSpaceKind.ENTRANCE, "Giriş", 4, listOf(
                    obj("door", "Kapı", ObjectKind.DOOR, ObjectAction.OPEN, ObjectAction.EXIT),
                    obj("shoe_rack", "Ayakkabılık", ObjectKind.STORAGE, ObjectAction.STORE),
                )),
                HomeSpace(HomeSpaceKind.LIVING, "Yaşam alanı", 18, listOf(
                    obj("sofa", "Kanepe", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 2),
                    obj("tv", "Televizyon", ObjectKind.DEVICE, ObjectAction.WATCH, moodDelta = 1),
                    obj("desk", "Çalışma masası", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.SIT, energyDelta = -1),
                )),
                HomeSpace(HomeSpaceKind.KITCHEN, "Mutfak", 8, listOf(
                    obj("stove", "Ocak", ObjectKind.APPLIANCE, ObjectAction.COOK),
                    obj("fridge", "Buzdolabı", ObjectKind.APPLIANCE, ObjectAction.OPEN, ObjectAction.TAKE, energyDelta = 1),
                    obj("coffee", "Kahve makinesi", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 2, moodDelta = 1),
                )),
                HomeSpace(HomeSpaceKind.BEDROOM, "Yatak odası", 12, listOf(
                    obj("bed", "Yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
                    obj("lamp", "Lamba", ObjectKind.LAMP, ObjectAction.USE),
                )),
                HomeSpace(HomeSpaceKind.BATH, "Banyo", 5, listOf(
                    obj("shower", "Duş", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
                )),
            ),
        ),
        HomeTemplate(
            id = "home-family", name = "Aile Dairesi", capacity = 4, style = "üç oda + salon",
            spaces = listOf(
                HomeSpace(HomeSpaceKind.ENTRANCE, "Giriş", 6, listOf(
                    obj("door", "Kapı", ObjectKind.DOOR, ObjectAction.OPEN, ObjectAction.EXIT),
                    obj("coat_rack", "Askılık", ObjectKind.STORAGE, ObjectAction.STORE),
                )),
                HomeSpace(HomeSpaceKind.LIVING, "Salon", 24, listOf(
                    obj("sofa", "Köşe kanepe", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 4),
                    obj("tv", "Televizyon", ObjectKind.DEVICE, ObjectAction.WATCH, moodDelta = 1),
                    obj("dining_table", "Yemek masası", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.USE, seats = 4),
                )),
                HomeSpace(HomeSpaceKind.KITCHEN, "Mutfak", 12, listOf(
                    obj("stove", "Ocak", ObjectKind.APPLIANCE, ObjectAction.COOK),
                    obj("fridge", "Buzdolabı", ObjectKind.APPLIANCE, ObjectAction.OPEN, ObjectAction.TAKE, energyDelta = 1),
                    obj("dishwasher", "Bulaşık makinesi", ObjectKind.APPLIANCE, ObjectAction.CLEAN),
                )),
                HomeSpace(HomeSpaceKind.BEDROOM, "Ebeveyn odası", 16, listOf(
                    obj("bed", "Çift kişilik yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
                    obj("wardrobe", "Gardırop", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.STORE),
                )),
                HomeSpace(HomeSpaceKind.BEDROOM, "Çocuk odası", 12, listOf(
                    obj("bunk", "Ranza", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
                    obj("toy_box", "Oyuncak sandığı", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.TAKE, moodDelta = 1),
                )),
                HomeSpace(HomeSpaceKind.STUDY, "Çalışma odası", 10, listOf(
                    obj("desk", "Masa", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.SIT, energyDelta = -1),
                    obj("bookcase", "Kitaplık", ObjectKind.STORAGE, ObjectAction.READ, ObjectAction.OPEN),
                )),
                HomeSpace(HomeSpaceKind.BATH, "Banyo", 6, listOf(
                    obj("shower", "Duş", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
                )),
                HomeSpace(HomeSpaceKind.BALCONY, "Balkon", 5, listOf(
                    obj("balcony_chair", "Balkon sandalyesi", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 1),
                    obj("plant", "Saksı", ObjectKind.PLANT, ObjectAction.WATCH, ObjectAction.CLEAN),
                )),
            ),
        ),
        HomeTemplate(
            id = "home-shared", name = "Paylaşımlı Ev", capacity = 6, style = "ortak salonlu, 3 yatak odalı",
            spaces = listOf(
                HomeSpace(HomeSpaceKind.ENTRANCE, "Giriş", 8, listOf(
                    obj("door", "Kapı", ObjectKind.DOOR, ObjectAction.OPEN, ObjectAction.EXIT),
                    obj("mail_box", "Posta kutusu", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.READ),
                )),
                HomeSpace(HomeSpaceKind.LIVING, "Ortak salon", 30, listOf(
                    obj("sofa", "L kanepe", ObjectKind.FURNITURE, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 6),
                    obj("tv", "Televizyon", ObjectKind.DEVICE, ObjectAction.WATCH, moodDelta = 1),
                    obj("board", "Takvim panosu", ObjectKind.NOTICEBOARD, ObjectAction.READ),
                )),
                HomeSpace(HomeSpaceKind.KITCHEN, "Ortak mutfak", 15, listOf(
                    obj("stove", "Ocak", ObjectKind.APPLIANCE, ObjectAction.COOK),
                    obj("fridge", "Buzdolabı", ObjectKind.APPLIANCE, ObjectAction.OPEN, ObjectAction.TAKE, energyDelta = 1),
                    obj("kettle", "Çaydanlık", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
                )),
                HomeSpace(HomeSpaceKind.BEDROOM, "Yatak odası 1", 10, listOf(
                    obj("bed-1", "Yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
                )),
                HomeSpace(HomeSpaceKind.BEDROOM, "Yatak odası 2", 10, listOf(
                    obj("bed-2", "Yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 6, moodDelta = 2),
                )),
                HomeSpace(HomeSpaceKind.BATH, "Banyo", 6, listOf(
                    obj("shower", "Duş", ObjectKind.APPLIANCE, ObjectAction.USE, energyDelta = 1, moodDelta = 1),
                )),
                HomeSpace(HomeSpaceKind.STORAGE, "Depo", 6, listOf(
                    obj("shelf", "Raf", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.STORE),
                )),
                HomeSpace(HomeSpaceKind.GARDEN, "Arka bahçe", 20, listOf(
                    obj("bench", "Bank", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, energyDelta = 3, moodDelta = 2, seats = 2),
                )),
            ),
        ),
    )

    // ── iş bölümleri ──

    fun workSections(): List<WorkSection> = listOf(
        WorkSection("ws-open", "Açık ofis", WorkSectionKind.OPEN_OFFICE, 0, 24, ZoneType.WORK, objectsFor(RoomType.WORKSTATION)),
        WorkSection("ws-focus", "Odak kabinleri", WorkSectionKind.FOCUS, 1, 6, ZoneType.FOCUS, objectsFor(RoomType.FOCUS_BOOTH)),
        WorkSection("ws-lab", "Laboratuvar", WorkSectionKind.LAB, 1, 8, ZoneType.WORK, listOf(
            obj("bench", "Deney tezgahı", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.USE),
            obj("scope", "Mikroskop", ObjectKind.TOOL, ObjectAction.USE, ObjectAction.WATCH),
            obj("terminal", "Veri terminali", ObjectKind.TERMINAL, ObjectAction.WORK, ObjectAction.USE),
        )),
        WorkSection("ws-workshop", "Atölye", WorkSectionKind.WORKSHOP, 0, 6, ZoneType.WORK, listOf(
            obj("tool_bench", "Tezgah", ObjectKind.FURNITURE, ObjectAction.WORK, ObjectAction.MAINTENANCE),
            obj("toolbox", "Alet çantası", ObjectKind.TOOL, ObjectAction.TAKE, ObjectAction.OPEN),
        )),
        WorkSection("ws-server", "Sunucu odası", WorkSectionKind.SERVER_ROOM, 2, 4, ZoneType.UTILITY, objectsFor(RoomType.SERVER)),
        WorkSection("ws-meeting", "Toplantı salonu", WorkSectionKind.MEETING, 0, 12, ZoneType.MEETING, objectsFor(RoomType.MEETING)),
        WorkSection("ws-reception", "Resepsiyon", WorkSectionKind.RECEPTION, 0, 3, ZoneType.TRANSIT, listOf(
            obj("counter", "Danışma", ObjectKind.FURNITURE, ObjectAction.TALK, ObjectAction.WORK),
            obj("sign", "Yön tabelası", ObjectKind.DECOR, ObjectAction.READ),
        )),
        WorkSection("ws-storage", "Depo", WorkSectionKind.STORAGE, 0, 2, ZoneType.UTILITY, listOf(
            obj("shelf", "Raf", ObjectKind.STORAGE, ObjectAction.OPEN, ObjectAction.STORE, ObjectAction.TAKE),
        )),
        WorkSection("ws-kitchenette", "Çay ocağı", WorkSectionKind.KITCHENETTE, 0, 4, ZoneType.REST, objectsFor(RoomType.KITCHEN)),
    )

    // ── dinlenme noktaları ──

    fun restSpots(): List<RestSpot> = listOf(
        RestSpot("rest-lounge", "Dinlenme salonu", RestSpotKind.LOUNGE, 10, 20, objectsFor(RoomType.LOUNGE)),
        RestSpot("rest-cafeteria", "Kafeterya", RestSpotKind.CAFETERIA, 20, 18, objectsFor(RoomType.KITCHEN)),
        RestSpot("rest-garden", "Şehir bahçesi", RestSpotKind.GARDEN, 30, 24, objectsFor(RoomType.GARDEN)),
        RestSpot("rest-gym", "Spor salonu", RestSpotKind.GYM, 8, 12, objectsFor(RoomType.GYM)),
        RestSpot("rest-quiet", "Sessiz oda", RestSpotKind.QUIET_ROOM, 4, 22, listOf(
            obj("recliner", "Koltuk", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 1, seats = 1),
        )),
        RestSpot("rest-nap", "Kestirme odası", RestSpotKind.NAP_ROOM, 4, 30, listOf(
            obj("nap_bed", "Kanepe yatak", ObjectKind.FURNITURE, ObjectAction.SLEEP, ObjectAction.REST, energyDelta = 4, moodDelta = 1),
        )),
        RestSpot("rest-terrace", "Teras", RestSpotKind.TERRACE, 16, 16, listOf(
            obj("bench", "Bank", ObjectKind.SEAT, ObjectAction.SIT, ObjectAction.REST, energyDelta = 2, moodDelta = 2, seats = 3),
            obj("plant", "Saksı", ObjectKind.PLANT, ObjectAction.WATCH),
        )),
    )

    // ── mahalleler: haritadan TÜRETİLİR (tahmin yok, gerçek bina listesi) ──

    fun neighborhoodsFrom(map: CityMap): List<Neighborhood> {
        val out = mutableListOf<Neighborhood>()
        map.districts.values.forEachIndexed { di, district ->
            val buildings = district.buildingIds.mapNotNull { map.buildings[it] }
            val lanes = buildings.map { "${it.name} Sokağı" }.distinct()
            val blocks = buildings.chunked(2).mapIndexed { bi, chunk ->
                Block(
                    id = "blk-${district.id.value}-$bi",
                    name = "${bi + 1}. Blok",
                    lots = chunk.mapIndexed { li, b ->
                        val template = when {
                            b.kind == BuildingKind.RESIDENCE -> homeTemplates()[bi % homeTemplates().size]
                            else -> homeTemplates()[0]
                        }
                        HouseLot(
                            address = "${district.name} ${bi + 1}. Blok No:${bi * 2 + li + 1}",
                            lotNumber = bi * 2 + li + 1,
                            buildingId = b.id,
                            homeTemplateId = template.id,
                            districtId = district.id,
                        )
                    },
                )
            }
            out += Neighborhood(
                id = "nbr-${district.id.value}",
                districtId = district.id,
                name = "${district.name} Mahallesi",
                lanes = lanes,
                blocks = blocks,
            )
        }
        return out
    }

    /** Haritadaki güzergahlardan geçiş listesi türetilir (kopya veri tutulmaz). */
    fun transitionsFrom(map: CityMap): List<Transition> =
        map.routes.values.map { r ->
            val kind = when (r.type) {
                RouteType.CORRIDOR -> TransitionKind.CORRIDOR
                RouteType.STAIR -> TransitionKind.STAIR
                RouteType.LIFT -> TransitionKind.LIFT
                RouteType.BRIDGE -> TransitionKind.BRIDGE
                RouteType.TUNNEL -> TransitionKind.CORRIDOR
                RouteType.WALKWAY -> TransitionKind.GATE
                RouteType.EMERGENCY -> TransitionKind.EMERGENCY_EXIT
            }
            Transition(
                from = r.from.value, to = r.to.value, kind = kind,
                label = "${map.rooms[r.from]?.name ?: r.from.value} → ${map.rooms[r.to]?.name ?: r.to.value}",
                passable = r.open && r.type != RouteType.EMERGENCY,
            )
        }

    fun builtin(map: CityMap): CityStructure = CityStructure(
        neighborhoods = neighborhoodsFrom(map),
        homeTemplates = homeTemplates(),
        workSections = workSections(),
        restSpots = restSpots(),
        transitions = transitionsFrom(map),
    )

    // ── bütünlük ──

    fun validate(structure: CityStructure): List<String> {
        val bad = mutableListOf<String>()
        val templateIds = structure.homeTemplates.map { it.id }.toSet()
        if (templateIds.size != structure.homeTemplates.size) bad += "ev tipi id'si tekrarlanmış"
        structure.homeTemplates.forEach { t ->
            if (t.capacity < 1) bad += "ev tipi ${t.id}: kapasite ${t.capacity}"
            if (t.spaces.isEmpty()) bad += "ev tipi ${t.id}: oda yok"
            t.spaces.forEach { sp ->
                if (sp.objects.isEmpty()) bad += "ev tipi ${t.id}/${sp.name}: nesne yok"
                sp.objects.forEach { ob -> if (ob.actions.isEmpty()) bad += "nesne ${ob.id}: eylem yok" }
            }
            // Nesne id'leri ev tipi içinde TEK olmalı: aynı id iki odada olursa
            // liste anahtarı çakışır (Compose `key = { it.id }` çöker) ve hangi nesne seçildiği belirsizleşir.
            val ids = t.objects().map { it.id }
            ids.groupingBy { it }.eachCount().filterValues { it > 1 }.keys.forEach { dup ->
                bad += "ev tipi ${t.id}: nesne id tekrarı '$dup' (${ids.count { it == dup }} kez)"
            }
        }
        // Aynı sınıflandırmada aynı eylem iki kez listelenmesin (küçük ama kesin hata sınıfı)
        structure.workSections.forEach { w ->
            w.objects.groupingBy { it.id }.eachCount().filterValues { it > 1 }.keys.forEach { dup ->
                bad += "iş bölümü ${w.id}: nesne id tekrarı '$dup'"
            }
        }
        structure.neighborhoods.forEach { n ->
            n.lots().forEach { lot ->
                if (lot.homeTemplateId !in templateIds) bad += "arsa ${lot.address}: bilinmeyen ev tipi ${lot.homeTemplateId}"
            }
        }
        structure.workSections.forEach { w ->
            if (w.objects.any { it.actions.isEmpty() }) bad += "iş bölümü ${w.id}: eylemsiz nesne"
            if (w.capacity < 1) bad += "iş bölümü ${w.id}: kapasite ${w.capacity}"
        }
        structure.restSpots.forEach { r ->
            if (r.energyPerHour < 0) bad += "dinlenme ${r.id}: negatif enerji ${r.energyPerHour}"
        }
        return bad
    }

    // ── etkileşim (saf) ──

    fun interact(obj: InteractiveObject, action: ObjectAction, citizen: Citizen, now: Instant = Instant.now()): Outcome<InteractionResult> {
        if (action !in obj.actions) {
            return err("ACTION_NOT_ALLOWED", "${obj.name}: '${action.name}' eylemi bu nesnede yok (izinli: ${obj.actions.joinToString("/") { it.name }})")
        }
        if (citizen.status == CitizenStatus.OFFLINE) {
            return err("CITIZEN_OFFLINE", "${citizen.name} çevrimdışı — etkileşim yapılamaz")
        }
        val after = (citizen.energy.level + obj.energyDelta).coerceIn(0, citizen.energy.max)
        val msg = when (action) {
            ObjectAction.SLEEP -> "${citizen.name} ${obj.name} üzerinde dinleniyor (+${obj.energyDelta} enerji)"
            ObjectAction.WORK -> "${citizen.name} ${obj.name} başında çalışıyor"
            ObjectAction.REST -> "${citizen.name} ${obj.name} üzerinde dinleniyor"
            ObjectAction.READ -> "${citizen.name} ${obj.name} okuyor"
            ObjectAction.TALK -> "${citizen.name} ${obj.name} başında konuşuyor"
            ObjectAction.OPEN -> "${citizen.name} ${obj.name} açtı"
            ObjectAction.TAKE -> "${citizen.name} ${obj.name} aldı"
            ObjectAction.USE -> "${citizen.name} ${obj.name} kullanıyor"
            ObjectAction.WATCH -> "${citizen.name} ${obj.name} izliyor"
            ObjectAction.COOK -> "${citizen.name} ${obj.name} başında yemek hazırlıyor"
            ObjectAction.CLEAN -> "${citizen.name} ${obj.name} temizliyor"
            ObjectAction.STORE -> "${citizen.name} ${obj.name} içine koydu"
            ObjectAction.CHARGE -> "${citizen.name} ${obj.name} şarj ediyor"
            ObjectAction.SIT -> "${citizen.name} ${obj.name} üzerine oturdu"
            ObjectAction.EXIT -> "${citizen.name} ${obj.name} kapısından çıktı"
            ObjectAction.MAINTENANCE -> "${citizen.name} ${obj.name} bakımını yapıyor"
        }
        return Outcome.Ok(InteractionResult(ok = true, message = msg, energyAfter = after, moodDelta = obj.moodDelta))
    }

    /** Bir odada oturulabilir nesne sayısı (kapasite kontrolü için). */
    fun seatCount(objects: List<InteractiveObject>): Int = objects.sumOf { it.seats }

    /** Bir nesne listesinde eylemle aranabilir: "hangi nesneyle uyuyabilirim?" */
    fun withAction(objects: List<InteractiveObject>, action: ObjectAction): List<InteractiveObject> =
        objects.filter { action in it.actions }
}
