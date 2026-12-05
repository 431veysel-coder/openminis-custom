package com.openminis.app.power

import android.app.ActivityManager
import android.content.Context
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/**
 * [urun-v2 · 15] Cihazdan anlık kaynak okuması.
 *
 * Her okuma `runCatching` içinde: bu sınıf karar yolunda çağrılıyor ve
 * burada atılan bir istisna komut kabulünü durdururdu. Okunamayan değer -1
 * döner; governor -1'i "kısıt yok" sayar.
 *
 * Isı durumu API 29'da geldi; altında -1 döner. `currentThermalStatus`
 * çağrısının kendisi de `runCatching` içinde, çünkü bazı OEM ROM'lar
 * API'yi bildirip `UnsupportedOperationException` atıyor.
 */
object DeviceResourceSnapshot {

    fun read(context: Context): ResourceSnapshot {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        val batteryPercent = runCatching {
            batteryManager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        }.getOrDefault(-1).coerceIn(-1, 100)

        val charging = runCatching { batteryManager?.isCharging == true }.getOrDefault(false)

        val thermal = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching { powerManager?.currentThermalStatus ?: -1 }.getOrDefault(-1)
        } else {
            -1
        }

        val freeRamMb = runCatching {
            if (activityManager == null) {
                -1
            } else {
                val info = ActivityManager.MemoryInfo()
                activityManager.getMemoryInfo(info)
                (info.availMem / (1024L * 1024L)).toInt()
            }
        }.getOrDefault(-1)

        val saver = runCatching { powerManager?.isPowerSaveMode == true }.getOrDefault(false)

        return ResourceSnapshot(
            batteryPercent = batteryPercent,
            charging = charging,
            thermalStatus = thermal,
            freeRamMb = freeRamMb,
            powerSaveMode = saver,
        )
    }

    /** Ölçümün insan dili karşılığı; arayüzde ham API sayısı gösterilmez. */
    fun thermalLabel(status: Int): String = when (status) {
        -1 -> "okunamadı"
        0 -> "serin"
        1 -> "hafif"
        2 -> "orta"
        3 -> "ciddi"
        4 -> "kritik"
        5 -> "acil"
        6 -> "kapanma"
        else -> "bilinmiyor ($status)"
    }
}
