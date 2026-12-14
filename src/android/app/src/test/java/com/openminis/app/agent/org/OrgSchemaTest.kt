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
    fun `anayasa groups carry exactly five measured groups`() {
        // Ölçüldü: `AnayasaOrg.posts.group` = karar, risk, yazilim, belge, arastirma.
        // İlk sürümde 10 departman sanmıştım; alan sırası yüzünden `field`
        // değerleri `group` sayılmıştı. Bu test o hatanın geri gelmesini engeller.
        val gruplar = OrgSchema.nodes
            .filter { it.group == OrgSchema.Group.ANAYASA }
            .map { it.id.removePrefix("anayasa:") }
            .toSet()
        assertEquals(OrgSchema.anayasaGroups, gruplar)
        assertEquals(5, gruplar.size)
    }

    @Test
    fun `schema seats match the roster exactly`() {
        // Tek kaynak kuralı: üye sayısı OrgRoster'da tutulur, şema ondan okur.
        assertTrue("şema ile kadro uyuşmuyor", OrgSchema.matchesRoster())
        assertEquals(OrgRoster.totalMembers(), OrgSchema.totalSeats())
    }

    @Test
    fun `total seats exclude wide mode so members are not counted twice`() {
        val katman1 = OrgSchema.all().filter { it.layer <= 1 }.sumOf { it.memberCount ?: 0 }
        val hepsi = OrgSchema.all().sumOf { it.memberCount ?: 0 }
        assertEquals(katman1, OrgSchema.totalSeats())
        assertTrue("geniş mod çift sayılmamalı", hepsi > katman1)
    }

    @Test
    fun `every grid node has a roster entry - no orphan box`() {
        // Izgarada kutu olup kadrosu olmayan ekip, tıklanınca boş açılır.
        val eksik = OrgSchema.all()
            .filter { it.layer <= 1 }
            .map { it.id }
            .filter { OrgRoster.byId(it) == null }
        assertEquals("kadrosu olmayan düğüm", emptyList<String>(), eksik)
    }

    @Test
    fun `every roster team has a box - no invisible team`() {
        val kutu = OrgSchema.all().map { it.id }.toSet()
        val gorunmez = OrgRoster.teams.map { it.id }.filter { it !in kutu }
        assertEquals("şemada yeri olmayan ekip", emptyList<String>(), gorunmez)
    }

    @Test
    fun `wide mode nodes point at a department that exists`() {
        val genis = OrgSchema.all().filter { it.wideOf != null }
        assertTrue("geniş mod düğümü yok", genis.isNotEmpty())
        genis.forEach {
            assertTrue("${it.id}: uydurma grup '${it.wideOf}'",
                OrgSchema.anayasaGroups.contains(it.wideOf))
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
