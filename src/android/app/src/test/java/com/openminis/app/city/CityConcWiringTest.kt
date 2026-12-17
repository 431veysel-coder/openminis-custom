// ============================================================================
//  OpenMinis City — Eşzamanlılık ayarının motor yapılandırmasına bağlanması
//  (settings → CityConfig.maxConcurrentMembers / perTeam / queuePolicy)
// ============================================================================
package com.openminis.app.city

import org.junit.Assert.assertEquals
import org.junit.Test

class CityConcWiringTest {

    @Test
    fun `concurrency ayarlari CityConfig'e tasinir`() {
        var m: Map<String, SettingEntry> = emptyMap()
        fun put(k: String, v: String) {
            m = (SettingsBook.put(m, k, v) as Outcome.Ok).value
        }
        put("concurrency.maxMembers", "12")
        put("concurrency.perTeam", "3")
        put("concurrency.queuePolicy", "FIFO")
        val cfg = SettingsRuntime.toCityConfig(m, CityConfig())
        assertEquals(12, cfg.maxConcurrentMembers)
        assertEquals(3, cfg.maxConcurrentPerTeam)
        assertEquals("FIFO", cfg.queuePolicy)
    }

    @Test
    fun `ayar yoksa motor tavani degismez`() {
        val base = CityConfig(maxConcurrentMembers = 7, maxConcurrentPerTeam = 2, queuePolicy = "PRIORITY")
        val cfg = SettingsRuntime.toCityConfig(emptyMap(), base)
        assertEquals(7, cfg.maxConcurrentMembers)
        assertEquals(2, cfg.maxConcurrentPerTeam)
        assertEquals("PRIORITY", cfg.queuePolicy)
    }
}
