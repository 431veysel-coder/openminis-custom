package com.openminis.app.power

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [urun-v2 · 15] Governor karar testi.
 *
 * Testlerin ayırt ettiği asıl şey "kısıt var mı" değil, **hangi sinyalin
 * kısıtladığı**: bilinmeyen (-1) bir değer kısıtlamamalı, şarjda olan cihaz
 * pil yüzünden cezalandırılmamalı, ve birden çok kısıt varsa **en dar** olan
 * kazanmalı. Bu üçü yanlış olduğunda hata sessizdir: uygulama çalışır, sadece
 * gereksiz yavaşlar.
 */
class ResourceGovernorTest {

    @Test
    fun `bilinmeyen deger kısıtlamaz`() {
        val limits = ResourceGovernor.decide(ResourceSnapshot(), ResourceProfile.BALANCED)
        assertEquals(4, limits.maxAgentCommands)
        assertTrue(limits.backgroundWork)
        assertTrue(limits.largeDownloads)
        assertTrue(limits.reasons.isEmpty())
    }

    @Test
    fun `profil tavanları`() {
        val s = ResourceSnapshot()
        assertEquals(8, ResourceGovernor.decide(s, ResourceProfile.PERFORMANCE).maxAgentCommands)
        assertEquals(4, ResourceGovernor.decide(s, ResourceProfile.BALANCED).maxAgentCommands)
        assertEquals(2, ResourceGovernor.decide(s, ResourceProfile.SAVER).maxAgentCommands)
        assertEquals(1, ResourceGovernor.decide(s, ResourceProfile.SURVIVAL).maxAgentCommands)
    }

    @Test
    fun `tasarruf indirmeyi durdurur hayatta kalma arka planı da durdurur`() {
        val saver = ResourceGovernor.decide(ResourceSnapshot(), ResourceProfile.SAVER)
        assertFalse(saver.largeDownloads)
        assertTrue(saver.backgroundWork)

        val survival = ResourceGovernor.decide(ResourceSnapshot(), ResourceProfile.SURVIVAL)
        assertFalse(survival.largeDownloads)
        assertFalse(survival.backgroundWork)
    }

    @Test
    fun `isi kademeleri`() {
        val moderate = ResourceGovernor.decide(ResourceSnapshot(thermalStatus = 2), ResourceProfile.PERFORMANCE)
        assertEquals(2, moderate.maxAgentCommands)
        assertTrue(ResourceReason.THERMAL_MODERATE in moderate.reasons)

        val severe = ResourceGovernor.decide(ResourceSnapshot(thermalStatus = 3), ResourceProfile.PERFORMANCE)
        assertEquals(1, severe.maxAgentCommands)
        assertFalse(severe.largeDownloads)
        assertTrue(ResourceReason.THERMAL_SEVERE in severe.reasons)

        val critical = ResourceGovernor.decide(ResourceSnapshot(thermalStatus = 4), ResourceProfile.PERFORMANCE)
        assertEquals(1, critical.maxAgentCommands)
        assertFalse(critical.backgroundWork)
        assertFalse(critical.largeDownloads)
        assertTrue(ResourceReason.THERMAL_CRITICAL in critical.reasons)
    }

    @Test
    fun `dusuk pil sarjda degilken kısıtlar`() {
        val low = ResourceGovernor.decide(
            ResourceSnapshot(batteryPercent = 25, charging = false),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(2, low.maxAgentCommands)
        assertFalse(low.largeDownloads)
        assertTrue(ResourceReason.BATTERY_LOW in low.reasons)

        val critical = ResourceGovernor.decide(
            ResourceSnapshot(batteryPercent = 10, charging = false),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(1, critical.maxAgentCommands)
        assertFalse(critical.backgroundWork)
        assertTrue(ResourceReason.BATTERY_CRITICAL in critical.reasons)
    }

    @Test
    fun `sarjda olan cihaz pil yuzunden cezalanmaz`() {
        val limits = ResourceGovernor.decide(
            ResourceSnapshot(batteryPercent = 10, charging = true),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(8, limits.maxAgentCommands)
        assertTrue(limits.largeDownloads)
        assertTrue(ResourceReason.CHARGING in limits.reasons)
        assertFalse(ResourceReason.BATTERY_CRITICAL in limits.reasons)
    }

    @Test
    fun `bos bellek tek komuta indirir`() {
        val limits = ResourceGovernor.decide(
            ResourceSnapshot(freeRamMb = 300),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(1, limits.maxAgentCommands)
        assertTrue(ResourceReason.MEMORY_LOW in limits.reasons)
    }

    @Test
    fun `tasarruf modu paralelligi ik iye indirir`() {
        val limits = ResourceGovernor.decide(
            ResourceSnapshot(powerSaveMode = true),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(2, limits.maxAgentCommands)
        assertFalse(limits.largeDownloads)
        assertTrue(ResourceReason.POWER_SAVE_MODE in limits.reasons)
    }

    @Test
    fun `birden cok kisitta en dar kazanir`() {
        val limits = ResourceGovernor.decide(
            ResourceSnapshot(
                batteryPercent = 20,
                charging = false,
                thermalStatus = 2,
                freeRamMb = 350,
                powerSaveMode = true,
            ),
            ResourceProfile.PERFORMANCE,
        )
        assertEquals(1, limits.maxAgentCommands)
        assertTrue(limits.backgroundWork)
        assertTrue(ResourceReason.THERMAL_MODERATE in limits.reasons)
        assertTrue(ResourceReason.BATTERY_LOW in limits.reasons)
        assertTrue(ResourceReason.MEMORY_LOW in limits.reasons)
        assertTrue(ResourceReason.POWER_SAVE_MODE in limits.reasons)
    }

    @Test
    fun `profil anahtari bozuksa dengeliye duser`() {
        assertEquals(ResourceProfile.BALANCED, ResourceProfile.fromKey(null))
        assertEquals(ResourceProfile.BALANCED, ResourceProfile.fromKey("yok_boyle_sey"))
        assertEquals(ResourceProfile.SAVER, ResourceProfile.fromKey("saver"))
        assertEquals(ResourceProfile.SURVIVAL, ResourceProfile.fromKey("SURVIVAL"))
    }
}
