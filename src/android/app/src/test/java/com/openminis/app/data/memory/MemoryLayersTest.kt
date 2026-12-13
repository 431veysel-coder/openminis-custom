package com.openminis.app.data.memory

import com.openminis.app.sandbox.FsSpace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Dört katmanlı bellek — sözleşme testleri.**
 *
 * Kullanıcının isteği: profiller, gruplar, projeler ve oturumlar ayrı belleğe
 * sahip olsun; birbirine karışmasın; sıfır hafızayla pencere açılabilsin.
 *
 * ## Neden bu testler kritik
 *
 * Ölçüldü: `MemoryLayers` yazıldığında **0 tüketici** vardı ve
 * `MemoryScopeResolver` ikinci bir zincir tanımlıyordu. Aynı olgunun iki
 * tanımı bu deponun en çok cezalandırdığı hata. Bu testler, iki dosyanın
 * **aynı** kararı verdiğini bağlar: `MemoryLayers` karar, `FsSpace` disk adı.
 */
class MemoryLayersTest {

    private val tam = MemoryLayers.Scope(
        profileId = "is", groupId = "kripto", projectId = "fise", sessionId = "s-1",
    )

    @Test
    fun `layers are ordered general to specific`() {
        assertEquals(
            listOf(
                MemoryLayers.Layer.PROFILE,
                MemoryLayers.Layer.GROUP,
                MemoryLayers.Layer.PROJECT,
                MemoryLayers.Layer.SESSION,
            ),
            tam.present,
        )
    }

    @Test
    fun `a write goes to the most specific open layer`() {
        // Grup içinde konuşurken yazılan not gruba aittir, bütün profile değil.
        assertEquals(MemoryLayers.Layer.SESSION, tam.writeLayer)
        val grubu = tam.copy(sessionId = null)
        assertEquals(MemoryLayers.Layer.PROJECT, grubu.writeLayer)
        val projesiz = tam.copy(sessionId = null, projectId = null)
        assertEquals(MemoryLayers.Layer.GROUP, projesiz.writeLayer)
    }

    @Test
    fun `memory off means no read chain and no write target`() {
        val kapali = tam.copy(memoryEnabled = false)
        assertTrue(kapali.readChain.isEmpty())
        assertNull(kapali.writeLayer)
        assertFalse("kapalı bellek yazılamaz", MemoryLayers.canWrite(kapali, MemoryLayers.Layer.SESSION))
        assertEquals("bellek kapalı", MemoryLayers.describe(kapali))
    }

    @Test
    fun `a group chat with no project reads group and writes group`() {
        val s = MemoryLayers.Scope(profileId = "is", groupId = "kripto")
        assertEquals(listOf(MemoryLayers.Layer.PROFILE, MemoryLayers.Layer.GROUP), s.readChain)
        assertEquals(MemoryLayers.Layer.GROUP, s.writeLayer)
    }

    @Test
    fun `an explicit write to a layer outside the chain is refused`() {
        // Bir sohbet bağlı olmadığı profilin belleğine yazmamalı.
        val s = MemoryLayers.Scope(sessionId = "s-1")
        assertFalse(MemoryLayers.canWrite(s, MemoryLayers.Layer.PROFILE))
        assertTrue(MemoryLayers.canWrite(s, MemoryLayers.Layer.SESSION))
    }

    @Test
    fun `quotas favour the specific layer and sum to the budget`() {
        val toplam = 10_000
        val q = MemoryLayers.Layer.entries.map { MemoryLayers.quota(it, toplam) }
        assertEquals(toplam, q.sum())
        assertTrue(
            "oturum kotası profilden büyük olmalı",
            MemoryLayers.quota(MemoryLayers.Layer.SESSION, toplam) >
                MemoryLayers.quota(MemoryLayers.Layer.PROFILE, toplam),
        )
    }

    @Test
    fun `a tiny budget drops the least specific layers and says so`() {
        val plan = MemoryLayers.plan(tam, 0)
        assertTrue(plan.perLayer.isEmpty())
        assertEquals(4, plan.dropped.size)
        assertTrue("kesme sessiz olmamalı", plan.describesDrop().contains("Bellek kesildi"))
    }

    @Test
    fun `space keys match what the filesystem layer expects`() {
        // İki dosya aynı dili konuşmalı: bu test olmadan sürüklenirler.
        assertEquals("profile:is", MemoryLayers.spaceKey(MemoryLayers.Layer.PROFILE, "is"))
        assertEquals("group:kripto", MemoryLayers.spaceKey(MemoryLayers.Layer.GROUP, "kripto"))
        assertEquals("project:fise", MemoryLayers.spaceKey(MemoryLayers.Layer.PROJECT, "fise"))
        assertEquals("s-1", MemoryLayers.spaceKey(MemoryLayers.Layer.SESSION, "s-1"))
    }

    @Test
    fun `the filesystem strips every prefix instead of building hostile names`() {
        // `:` dizin adında düşmanca — FsSpace'in kendi uyarısı.
        assertEquals("is", FsSpace.dirName("profile:is"))
        assertEquals("kripto", FsSpace.dirName("group:kripto"))
        assertEquals("fise", FsSpace.dirName("project:fise"))
        assertEquals("s-1", FsSpace.dirName("s-1"))
        listOf("profile:is", "group:kripto").forEach {
            assertFalse("dizin adında ':' olmamalı: $it", FsSpace.dirName(it).contains(':'))
        }
    }

    @Test
    fun `the filesystem kind matches the memory layer`() {
        assertEquals("profile", FsSpace.kindOf("profile:is"))
        assertEquals("group", FsSpace.kindOf("group:kripto"))
        assertEquals("project", FsSpace.kindOf("project:fise"))
        assertEquals("session", FsSpace.kindOf("s-1"))
    }

    @Test
    fun `profile and group spaces live under their own roots`() {
        assertTrue(FsSpace.roots().contains("minis-profiles"))
        assertTrue(FsSpace.roots().contains("minis-groups"))
        // Oturum ve proje kökleri değişmedi — mevcut veri yerinde kalır.
        assertTrue(FsSpace.roots().contains("minis-sessions"))
        assertTrue(FsSpace.roots().contains("minis-spaces"))
    }

    @Test
    fun `describe reads like the chain the user sees`() {
        val d = MemoryLayers.describe(tam)
        assertTrue(d.contains("profil:is"))
        assertTrue(d.contains("grup:kripto"))
        assertTrue(d.contains("proje:fise"))
        assertTrue(d.contains("oturum"))
    }

    @Test
    fun `blank ids produce no key rather than an empty directory`() {
        assertNull(FsSpace.profileKey(""))
        assertNull(FsSpace.groupKey("  "))
        assertEquals("profile:is", FsSpace.profileKey("is"))
    }
}
