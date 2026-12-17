package com.openminis.app.city

/**
 * İstasyon görünüm katmanları (katalog 1.1).
 * Katmanlar birbirinden bağımsız açılıp kapatılabilir.
 */
enum class StationLayer {
    /** Vatandaşların mahalle içindeki konumu. */
    POSITION,
    /** Zaman bilgisi; parlaklıkla ifade edilir. */
    TIME,
    /** Durum bilgisi; renkle ifade edilir. */
    STATUS,
    /** İlişki bağlantıları; ışık çizgileriyle ifade edilir. */
    RELATION,
    /** Öncelik bilgisi; boyut/halka ile ifade edilir. */
    PRIORITY,
    /** Duygu bilgisi; renk sıcaklığı ile ifade edilir. */
    MOOD,
    /** Geçmiş izleri; solgunkla ifade edilir. */
    HISTORY
}

/**
 * Hazır katman kombinasyonları (katalog 1.2).
 */
enum class StationPreset {
    /** Günlük operasyon görünümü. */
    OPERATIONS,
    /** Risk ve uyarı odaklı görünüm. */
    RISK,
    /** Sakin, düşük görsel yük. */
    CALM,
    /** Sunum için dengeli görünüm. */
    PRESENTATION
}

/**
 * Ön ayara göre görünür katman kümesini döndürür (katalog 1.2).
 * Saf fonksiyon; her çağrıda yeni küme üretir.
 */
fun visible(preset: StationPreset): Set<StationLayer> = when (preset) {
    StationPreset.OPERATIONS -> setOf(
        StationLayer.POSITION,
        StationLayer.TIME,
        StationLayer.STATUS,
        StationLayer.RELATION,
        StationLayer.PRIORITY
    )
    StationPreset.RISK -> setOf(
        StationLayer.STATUS,
        StationLayer.RELATION,
        StationLayer.PRIORITY,
        StationLayer.MOOD,
        StationLayer.HISTORY
    )
    StationPreset.CALM -> setOf(
        StationLayer.POSITION,
        StationLayer.STATUS,
        StationLayer.MOOD
    )
    StationPreset.PRESENTATION -> setOf(
        StationLayer.POSITION,
        StationLayer.STATUS,
        StationLayer.RELATION,
        StationLayer.MOOD
    )
}

/**
 * Nefes alma modu durumu (katalog 3.3).
 * [fps] hedef kare hızıdır; varsayılan 60.
 */
data class BreathState(val fps: Int = 60)

/**
 * Olay hızına göre hedef FPS'i seçer (katalog 3.3).
 * Olay yoksa (≤0) 10 FPS, varsa 60 FPS; sonuç 10..60 aralığına kırpılır.
 */
fun breath(eventsPerSecond: Int): Int =
    if (eventsPerSecond <= 0) 10 else 60

/**
 * Uyarı ve eşik değerleri (katalog 5.6).
 * [maxMeetingInDistrict] mahalledeki en fazla toplantı sayısı,
 * [maxWorking] en fazla çalışan vatandaş sayısıdır.
 */
data class StationThresholds(
    val maxMeetingInDistrict: Int = 5,
    val maxWorking: Int = 12
) {
    /**
     * Verilen çalışan sayısı eşiği aşıyor mu (katalog 5.6).
     * Eşiğin üzeri uyarı üretir; eşitlik uyarı değildir.
     */
    fun warned(staff: Int): Boolean = staff > maxWorking
}

/**
 * Ayrıntı düzeyi (LOD) seviyeleri (katalog 3.5).
 */
enum class Lod {
    /** Yakın: tam model. */
    FULL,
    /** Orta: basit gösterim/ikon. */
    SIMPLE,
    /** Uzak: çizilmez. */
    HIDDEN
}

/**
 * Kameraya olan mesafeye göre LOD seçer (katalog 3.5).
 * ≤12 m FULL, ≤40 m SIMPLE, üstü HIDDEN.
 */
fun lod(distanceMeters: Float): Lod = when {
    distanceMeters <= 12f -> Lod.FULL
    distanceMeters <= 40f -> Lod.SIMPLE
    else -> Lod.HIDDEN
}

/**
 * Dirty tracking: önceki ve güncel gösterim farklı mı (katalog 3.4).
 */
fun dirty(previous: String, current: String): Boolean = previous != current
