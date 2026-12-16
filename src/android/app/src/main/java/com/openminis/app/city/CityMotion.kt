// ============================================================================
//  OpenMinis City v4.5 — 13 · Hareket politikası (saf)
//  Kural: sürekli çalışan sistemde animasyon "bir şey değiştiğinde" olur.
//  Sabit katman hiç animasyon yapmaz; kamera yalnız kullanıcı hareketiyle.
// ============================================================================
package com.openminis.app.city

/**
 * Animasyon bütçesi. Ekran her tick'te yeniden çizilmez:
 * - STATIC  : harita (oda, güzergah, bina) — bir kez çizilir, önbellekte kalır.
 * - GLIDE   : yalnız oda değiştiren vatandaşın konumu kısa yumuşatma ile kayar.
 * - PULSE   : yok. Durum rengi statiktir (meşgul/boşta renk değişir, nabız atmaz).
 * - CAMERA  : yalnız kullanıcı sürükleme/zoom yaptığında; kendiliğinden kaymaz.
 */
object Motion {
    /** Avatarın eski odadan yeni odaya kayma süresi (ms). Tick 1000 ms olduğu için bunun altında kalır. */
    const val AVATAR_GLIDE_MS = 420
    /** Kamera zoom'u kullanıcı hareketine sert tepki vermesin. */
    const val CAMERA_ZOOM_MS = 120
    /** Kapasite listesi eşiği: bundan fazla vatandaş varsa ekranda yalnız görünen odalar çizilir. */
    const val MAX_DRAWN_AVATARS = 400

    /** Görünür alandaki vatandaşlar — ekran dışı olan çizilmez (performans). */
    fun visibleCitizens(state: CityState, projection: MapProjection, floor: Int?): List<Citizen> =
        state.citizens.values.asSequence()
            .filter { c ->
                val room = state.map.rooms[c.room] ?: return@filter false
                if (floor != null && room.floor != floor) return@filter false
                projection.visible(room.point)
            }
            .take(MAX_DRAWN_AVATARS)
            .toList()

    /** İki konum arasındaki ara nokta (0..1). Test edilebilir; UI animateFloatAsState kullanır. */
    fun between(from: Double, to: Double, t: Float): Double = from + (to - from) * t.coerceIn(0f, 1f)
}
