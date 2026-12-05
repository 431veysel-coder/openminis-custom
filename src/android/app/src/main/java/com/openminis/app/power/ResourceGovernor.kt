package com.openminis.app.power

/**
 * [urun-v2 · 15] Resource Governor — saf karar çekirdeği.
 *
 * Cihazın o anki durumu (pil, ısı, boş RAM, tasarruf modu) ile kullanıcının
 * seçtiği profil, ajan işlerine **kaç eşzamanlı kabuk** ve **arka plan işi
 * izni** verileceğini belirler. Ölçüm bu dosyada yapılmaz: ölçüm
 * `DeviceResourceSnapshot`'ta, uygulama burada.
 *
 * Neden ayrı: bu cihazda JVM yok, birim testleri yalnız CI'da koşuyor.
 * Android'e bağlı bir sınıfı test etmek mümkün değil; saf fonksiyon test
 * edilebilir. Cihaz okuması (BatteryManager/thermals) ayrı dosyada.
 *
 * Kural: **bilinmeyen değer kısıtlamaz.** -1 "okunamadı" demektir; okunamayan
 * bir sinyal yüzünden işi yavaşlatmak ölçüm hatasını kullanıcının hatasına
 * çevirirdi (aynı kural `GlobalShellThrottle.memoryProbe` için de geçerli).
 */
enum class ResourceProfile {
    /** Pil/ısı elverdiğince çok paralel iş. */
    PERFORMANCE,

    /** Varsayılan: cihazı zorlamadan makul paralellik. */
    BALANCED,

    /** Pil tasarrufu: paralellik daralır, ağır indirme durur. */
    SAVER,

    /** Hayatta kalma: tek komut, arka plan işi yok. */
    SURVIVAL,
    ;

    companion object {
        /** Kayıtta bozuk/eksik değer varsa düşülen profil. */
        fun fromKey(key: String?): ResourceProfile =
            entries.firstOrNull { it.name.equals(key, ignoreCase = true) } ?: BALANCED
    }
}

/** Cihazdan okunan anlık değerler. -1 = okunamadı. */
data class ResourceSnapshot(
    val batteryPercent: Int = -1,
    val charging: Boolean = false,
    /** `PowerManager.THERMAL_STATUS_*`: 0 none … 6 shutdown; -1 okunamadı. */
    val thermalStatus: Int = -1,
    val freeRamMb: Int = -1,
    val powerSaveMode: Boolean = false,
) {
    val known: Boolean
        get() = batteryPercent >= 0 || thermalStatus >= 0 || freeRamMb >= 0
}

/** Kararın gerekçeleri — arayüzde tek tek yazılır, uydurulmaz. */
enum class ResourceReason {
    THERMAL_CRITICAL,
    THERMAL_SEVERE,
    THERMAL_MODERATE,
    BATTERY_CRITICAL,
    BATTERY_LOW,
    MEMORY_LOW,
    POWER_SAVE_MODE,
    CHARGING,
}

data class ResourceLimits(
    val profile: ResourceProfile,
    /** `GlobalShellThrottle` için üst sınır: eşzamanlı ajan komutu. */
    val maxAgentCommands: Int,
    val backgroundWork: Boolean,
    /** Büyük model/asset indirmesi (yüz MB) yapılabilir mi. */
    val largeDownloads: Boolean,
    val reasons: List<ResourceReason>,
)

object ResourceGovernor {
    /** Profil tavanları: pil/ısı kısıtı yokken geçerli paralellik. */
    private fun profileCeiling(profile: ResourceProfile): Int = when (profile) {
        ResourceProfile.PERFORMANCE -> 8
        ResourceProfile.BALANCED -> 4
        ResourceProfile.SAVER -> 2
        ResourceProfile.SURVIVAL -> 1
    }

    /** Pil %15 altı ve şarjda değilse kritik. */
    const val BATTERY_CRITICAL_PERCENT = 15
    /** Pil %30 altı ve şarjda değilse düşük. */
    const val BATTERY_LOW_PERCENT = 30
    /** Boş RAM bu eşiğin altındaysa paralellik 1'e iner. */
    const val MEMORY_LOW_MB = 400

    fun decide(snapshot: ResourceSnapshot, profile: ResourceProfile): ResourceLimits {
        var cap = profileCeiling(profile)
        var background = profile != ResourceProfile.SURVIVAL
        var downloads = profile != ResourceProfile.SURVIVAL && profile != ResourceProfile.SAVER
        val reasons = mutableListOf<ResourceReason>()

        // Isı: Android'in kendi kademeleri. 3 = SEVERE, 4 = CRITICAL.
        when {
            snapshot.thermalStatus >= 4 -> {
                cap = minOf(cap, 1)
                background = false
                downloads = false
                reasons += ResourceReason.THERMAL_CRITICAL
            }
            snapshot.thermalStatus == 3 -> {
                cap = minOf(cap, 1)
                downloads = false
                reasons += ResourceReason.THERMAL_SEVERE
            }
            snapshot.thermalStatus == 2 -> {
                cap = minOf(cap, 2)
                downloads = false
                reasons += ResourceReason.THERMAL_MODERATE
            }
        }

        // Pil: yalnız şarjda değilken kısıtlar.
        if (!snapshot.charging && snapshot.batteryPercent in 0..BATTERY_CRITICAL_PERCENT) {
            cap = minOf(cap, 1)
            background = false
            downloads = false
            reasons += ResourceReason.BATTERY_CRITICAL
        } else if (!snapshot.charging && snapshot.batteryPercent in 0..BATTERY_LOW_PERCENT) {
            cap = minOf(cap, 2)
            downloads = false
            reasons += ResourceReason.BATTERY_LOW
        } else if (snapshot.charging) {
            reasons += ResourceReason.CHARGING
        }

        if (snapshot.freeRamMb in 0..<MEMORY_LOW_MB) {
            cap = minOf(cap, 1)
            reasons += ResourceReason.MEMORY_LOW
        }

        if (snapshot.powerSaveMode) {
            cap = minOf(cap, 2)
            downloads = false
            reasons += ResourceReason.POWER_SAVE_MODE
        }

        return ResourceLimits(
            profile = profile,
            maxAgentCommands = cap.coerceAtLeast(1),
            backgroundWork = background,
            largeDownloads = downloads,
            reasons = reasons,
        )
    }
}
