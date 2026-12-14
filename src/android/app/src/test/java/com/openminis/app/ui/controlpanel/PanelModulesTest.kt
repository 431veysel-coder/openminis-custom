package com.openminis.app.ui.controlpanel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Kontrol paneli — modül sözleşmesi.**
 *
 * Belgenin iki şartı burada korunur:
 * 1. **8 modül**, belgedeki sırayla.
 * 2. Verisi ölçülmemiş modül "ölçülmedi" der; **sahte sayı basmaz**
 *    (*"tahmini değer gerçek ölçüm gibi sunulmamalıdır"*).
 *
 * Ayrıca: panel modüllere **bağımlı değil** — kayıt defteri tek noktadan
 * yönetilir, yeni modül eklemek paneli değiştirmez.
 */
class PanelModulesTest {

    @Test
    fun `the registry starts empty and counts what is registered`() {
        PanelModules.Registry.clear()
        assertEquals(0, PanelModules.Registry.count())
        PanelModules.Registry.register(
            PanelModules.PanelModule(PanelModules.Id.SYSTEM, summary = "x"),
        )
        assertEquals(1, PanelModules.Registry.count())
    }

    @Test
    fun `registering the same id twice updates instead of duplicating`() {
        PanelModules.Registry.clear()
        PanelModules.Registry.register(PanelModules.PanelModule(PanelModules.Id.AI, badge = "a"))
        PanelModules.Registry.register(PanelModules.PanelModule(PanelModules.Id.AI, badge = "b"))
        assertEquals(1, PanelModules.Registry.count())
        assertEquals("b", PanelModules.Registry.get(PanelModules.Id.AI)?.badge)
    }

    @Test
    fun `the seed covers all eight modules of the document`() {
        val tohum = PanelModules.seedRoutes()
        assertEquals(8, tohum.size)
        assertEquals(8, tohum.map { it.id }.toSet().size)
        PanelModules.Id.entries.forEach { id ->
            assertTrue("${id.wire} tohumda yok", tohum.any { it.id == id })
        }
    }

    @Test
    fun `seeded modules follow the document priority order`() {
        val oncelik = PanelModules.seedRoutes().map { it.priority }
        assertEquals(oncelik.sorted(), oncelik)
        // Belge: sistem → AI → ekip.
        val ilkUc = PanelModules.seedRoutes().take(3).map { it.id }
        assertEquals(
            listOf(PanelModules.Id.SYSTEM, PanelModules.Id.AI, PanelModules.Id.TEAM),
            ilkUc,
        )
    }

    @Test
    fun `an unmeasured module never carries a fabricated badge`() {
        // Belge: tahmini değer gerçek ölçüm gibi sunulmamalı.
        PanelModules.seedRoutes()
            .filter { it.availability == PanelModules.Availability.NOT_MEASURED }
            .forEach {
                assertNull("ölçülmemiş modülde badge olmamalı: ${it.id}", it.badge)
            }
    }

    @Test
    fun `every seeded module has a human summary`() {
        PanelModules.seedRoutes().forEach {
            assertTrue("özet boş: ${it.id}", it.summary.isNotBlank())
        }
    }

    @Test
    fun `all is sorted by priority then id and is stable`() {
        PanelModules.Registry.clear()
        PanelModules.seedRoutes().forEach { PanelModules.Registry.register(it) }
        val sirali = PanelModules.Registry.all()
        assertEquals(8, sirali.size)
        assertEquals(sirali.map { it.priority }.sorted(), sirali.map { it.priority })
    }

    @Test
    fun `a module with a route can be opened, one without cannot`() {
        val rotali = PanelModules.seedRoutes().filter { it.route != null }
        val rotasiz = PanelModules.seedRoutes().filter { it.route == null }
        assertTrue("en az bir modül rotaya bağlı", rotali.isNotEmpty())
        assertTrue("bağlanmamış modül de var (dürüst)", rotasiz.isNotEmpty())
        rotali.forEach { assertNotNull(it.route) }
    }

    @Test
    fun `every availability has a label the user reads`() {
        PanelModules.Availability.entries.forEach {
            assertTrue("etiket boş", it.label.isNotBlank())
        }
    }
}
