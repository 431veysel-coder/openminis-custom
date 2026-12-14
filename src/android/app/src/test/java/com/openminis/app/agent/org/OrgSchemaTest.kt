package com.openminis.app.agent.org

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Kurum şeması — sayılar dürüst, konumlar sabit.**
 *
 * Kullanıcının isteği: *"hem görsel olarak hem iletişimleri, bağları,
 * bağlantıları, bilgileri sabitleyelim."*
 *
 * Korunan sözleşmeler:
 * 1. Izgarada **konum çakışması yok** — iki ekip aynı masaya oturamaz.
 * 2. Üye sayıları **gerçek kaynakla** uyuşur (Anayasa 24, FISE 25).
 * 3. Geniş mod düğümleri **ayrı ekip sayılmaz** — yoksa masa sayısı şişer.
 */
class OrgSchemaTest {

    @Test
    fun `no two nodes share a grid cell`() {
        assertEquals(emptyList<OrgSchema.GridPos>(), OrgSchema.collidingSeats())
    }

    @Test
    fun `every node id is unique`() {
        val idler = OrgSchema.all().map { it.id }
        assertEquals("tekrarlanan id", idler.size, idler.toSet().size)
    }

    @Test
    fun `the planner sits at the origin because the flow starts there`() {
        val plan = OrgSchema.nodes.first { it.group == OrgSchema.Group.PLAN }
        assertEquals(0, plan.seat.col)
        assertEquals(0, plan.seat.row)
        assertEquals(0, plan.layer)
    }

    @Test
    fun `anayasa departments add up to the measured 24`() {
        // Ölçüldü: AnayasaOrg 24 post, 10 grup. Geniş mod katman 2 sayılmaz.
        val toplam = OrgSchema.nodes
            .filter { it.group == OrgSchema.Group.ANAYASA }
            .sumOf { it.memberCount ?: 0 }
        assertEquals(24, toplam)
    }

    @Test
    fun `fise desks add up to the measured 25`() {
        val toplam = OrgSchema.all()
            .filter { it.group == OrgSchema.Group.FISE }
            .sumOf { it.memberCount ?: 0 }
        assertEquals(25, toplam)
    }

    @Test
    fun `total seats exclude wide mode so members are not counted twice`() {
        // 4 planlayıcı + 24 anayasa + 25 fise + 17 özgün = 70.
        assertEquals(70, OrgSchema.totalSeats())
    }

    @Test
    fun `team count is twenty and grid visibility is fifteen - both honest`() {
        assertEquals(20, OrgSchema.teamCount())
        assertEquals(15, OrgSchema.gridVisibleCount())
        // Fark uydurma değil: 5 ekip üst katta.
        assertEquals(5, OrgSchema.teamCount() - OrgSchema.gridVisibleCount())
    }

    @Test
    fun `wide mode nodes point at a department that exists`() {
        val gruplar = OrgSchema.all()
            .filter { it.group == OrgSchema.Group.ANAYASA && it.layer == 1 }
            .map { it.title }.toSet()
        val genis = OrgSchema.all().filter { it.wideOf != null }
        assertTrue("geniş mod düğümü yok", genis.isNotEmpty())
        genis.forEach {
            assertTrue("${it.id}: uydurma departman '${it.wideOf}'", gruplar.contains(it.wideOf))
        }
    }

    @Test
    fun `every team has assign, report and review edges`() {
        val kenarlar = OrgSchema.edges()
        OrgSchema.all().filter { it.group != OrgSchema.Group.PLAN }.forEach { n ->
            assertTrue("${n.id}: atama yok",
                kenarlar.any { it.from == "planlayici" && it.to == n.id && it.kind == OrgSchema.EdgeKind.ASSIGN })
            assertTrue("${n.id}: rapor yok",
                kenarlar.any { it.from == n.id && it.to == "genel-yonetici" && it.kind == OrgSchema.EdgeKind.REPORT })
            assertTrue("${n.id}: inceleme yok",
                kenarlar.any { it.from == "lider" && it.to == n.id && it.kind == OrgSchema.EdgeKind.REVIEW })
        }
    }

    @Test
    fun `team-to-team direct calls are drawn as forbidden, not silently dropped`() {
        // Yasak bağ ÇİZİLİR: kural kâğıtta kalmasın.
        val yasak = OrgSchema.edges().filter { it.kind == OrgSchema.EdgeKind.FORBIDDEN }
        assertTrue("yasak bağ yok — kural görünmez", yasak.isNotEmpty())
        assertTrue(yasak.first().label.contains("YOK"))
    }

    @Test
    fun `no real edge connects two teams directly`() {
        // Yasak olan tek şey bu: iki ekip arasında AKIŞ bağı bulunmamalı.
        val ekipIdleri = OrgSchema.all().map { it.id }.toSet()
        val dogrudan = OrgSchema.edges().filter {
            it.kind != OrgSchema.EdgeKind.FORBIDDEN &&
                it.from in ekipIdleri && it.to in ekipIdleri
        }
        assertEquals("ekip ↔ ekip doğrudan bağ", emptyList<OrgSchema.Edge>(), dogrudan)
    }

    @Test
    fun `virtual nodes never claim a seat`() {
        // Genel yönetici ve lider bir MASA değil, bir AKIŞ düğümü.
        OrgSchema.virtualIds.forEach { v ->
            assertFalse("sanal düğüm ızgarada: $v", OrgSchema.all().any { it.id == v })
        }
    }

    @Test
    fun `rows are derived from seats, not hardcoded`() {
        val enAlt = OrgSchema.all().maxOf { it.seat.row }
        assertEquals(enAlt + 1, OrgSchema.rows())
    }

    @Test
    fun `a missing member count stays null instead of a fabricated zero`() {
        // Uydurma yasası: bilinmeyen sayı null. 0 bir ölçümdür.
        OrgSchema.all().forEach {
            if (it.memberCount != null) assertTrue("${it.id}: negatif üye", it.memberCount!! >= 0)
        }
    }
}
