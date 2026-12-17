// ============================================================================
//  OpenMinis City — İstasyon çekirdeği testleri (JUnit4, saf çekirdek)
//  Katman ön ayarları, nefes alma modu, eşik uyarısı, LOD, dirty bayrağı.
// ============================================================================
package com.openminis.app.city

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StationCoreTest {

    @Test
    fun `on ayarlar bos olmayan katman kumesi doner`() {
        StationPreset.entries.forEach { p ->
            val set = visible(p)
            assertTrue("$p katmansız", set.isNotEmpty())
        }
        assertTrue(StationLayer.POSITION in visible(StationPreset.CALM))
        assertFalse(StationLayer.RELATION in visible(StationPreset.CALM))
    }

    @Test
    fun `nefes alma modu olay yoksa duser olay varken yukselir`() {
        assertEquals(10, breath(0))
        assertEquals(60, breath(1))
        assertEquals(60, breath(10))
    }

    @Test
    fun `esik asilinca uyari`() {
        val t = StationThresholds()
        assertFalse(t.warned(1))
        assertFalse(t.warned(t.maxWorking))
        assertTrue(t.warned(t.maxWorking + 1))
    }

    @Test
    fun `lod mesafeye gore dugusur`() {
        assertEquals(Lod.FULL, lod(5f))
        assertEquals(Lod.FULL, lod(12f))
        assertEquals(Lod.SIMPLE, lod(25f))
        assertEquals(Lod.HIDDEN, lod(41f))
    }

    @Test
    fun `dirty degisikligi bildirir`() {
        assertFalse(dirty("a", "a"))
        assertTrue(dirty("a", "b"))
    }
}
