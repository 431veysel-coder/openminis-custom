package com.openminis.app.agent.team

import com.openminis.app.agent.team.AnayasaOrg
import com.openminis.app.agent.team.FinansOrg
import com.openminis.app.agent.team.MemberToolBelt
import com.openminis.app.agent.team.TeamRoles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **FISE sözleşmesi — belge koda gerçekten dönüştü mü.**
 *
 * Belge 7 araç adı kullanıyordu; 4'ü bu depoda **yok**. Ölçüm
 * `MemberToolBelt.MEMBER_ALLOWED` = 17 araç. Bu test, çevirinin doğru
 * yapıldığını ve belgenin sessizce "üye var, araç yok" hâline düşmediğini
 * garanti eder — Team 2.0'daki 49 kayıp anahtar dersinin tekrarı olmasın.
 */
class FinansOrgTest {

    @Test
    fun `every role resolves to a real tool belt`() {
        // `rolePreset` çözemezse üye SESSİZCE tam kemer alır (güvenlik rolü tam
        // yetki). Bu, ölçülmüş en tehlikeli sessiz hataydı.
        val cozulemeyen = FinansOrg.posts
            .map { it.role }
            .distinct()
            .filter { MemberToolBelt.rolePreset(it) == null }
        assertTrue("çözülemeyen rol: $cozulemeyen", cozulemeyen.isEmpty())
    }

    @Test
    fun `every tool named by a post is in the member allow list`() {
        val gecersiz = FinansOrg.posts
            .flatMap { p -> p.tools.map { it to p.name } }
            .filter { (t, _) -> t !in MemberToolBelt.MEMBER_ALLOWED }
        assertTrue(
            "belgede geçen ama kodda olmayan araç: " +
                gecersiz.map { "${it.first} (${it.second})" }.joinToString(),
            gecersiz.isEmpty(),
        )
    }

    @Test
    fun `no member is granted a denied tool`() {
        val yasak = FinansOrg.posts
            .flatMap { p -> p.tools.filter { it in MemberToolBelt.MEMBER_DENIED } }
        assertTrue("üyeye yasak araç verilmiş: $yasak", yasak.isEmpty())
    }

    @Test
    fun `the team has 25 members as the document lists, not the 24 it claims`() {
        // Belge "24 üye" diyor ama listelediği 1 lider + 24 uzman = 25.
        assertEquals(25, FinansOrg.posts.size)
        assertEquals(1, FinansOrg.posts.count { it.desk == "lider" })
    }

    @Test
    fun `six desks exist and each carries four experts`() {
        val masalar = FinansOrg.desks.filter { it != "lider" }
        assertEquals(6, masalar.size)
        masalar.forEach { d ->
            assertEquals("masa '$d' dört uzman taşımalı", 4, FinansOrg.byDesk(d).size)
        }
    }

    @Test
    fun `member names are unique so reports and scorecards stay unambiguous`() {
        val adlar = FinansOrg.posts.map { it.name }
        assertEquals(adlar.size, adlar.toSet().size)
    }

    @Test
    fun `every post forbids promising a guaranteed return`() {
        // Belgenin kural 4'ü: "kesin getiri vaadi yasaktır".
        val eksik = FinansOrg.posts.filter { p ->
            p.yasaklar().none { it.contains("getiri") || it.contains("garanti") }
        }
        assertTrue("getiri/garanti yasağı olmayan: ${eksik.map { it.name }}", eksik.isEmpty())
    }

    @Test
    fun `every post carries at least one prohibition`() {
        // `anayasa-kapsam` kuralı: YAPMA olmadan kural listesi boş vaattir.
        val yok = FinansOrg.posts.filter { it.yasaklar().isEmpty() }
        assertTrue("yasaksız post: ${yok.map { it.name }}", yok.isEmpty())
    }

    @Test
    fun `on demand desks say so instead of promising a scheduler`() {
        // Üye `cronjob` kuramaz (araç yok, bilerek). Belge bunu vaat ediyordu;
        // kural metni gerçeği söylemeli.
        listOf("sinyal", "haber").forEach { masa ->
            val talep = FinansOrg.byDesk(masa).filter { p ->
                p.rules.any { it.contains("TALEP ÜZERİNE") }
            }
            assertTrue("'$masa' masasında talep-üzerine notu yok", talep.isNotEmpty())
        }
    }

    @Test
    fun `each desk builds a team that includes the leader`() {
        FinansOrg.desks.filter { it != "lider" }.forEach { d ->
            val built = FinansOrg.build(d)
            assertNotNull("masa '$d' ekip kurmadı", built)
            assertTrue(
                "masa '$d' lider içermiyor",
                built!!.team.members.any { it.name == "FISE Ekip Lideri" },
            )
            assertEquals("masa '$d' yanlış üye sayısı", 5, built.team.members.size)
        }
    }

    @Test
    fun `wave size respects the document's four and the hard ceiling`() {
        // `Team.waveSize` NULLABLE (TeamStore): eski kayıtlarda yok.
        // Derleyici yakaladı: `Int? <= Int` yasak. Önce nullable'i açıyoruz.
        val dalga = FinansOrg.build("kripto")!!.team.waveSize
        assertNotNull("dalga boyu yazılmalı", dalga)
        assertTrue("eşzamanlı dalga 4'ü aşmamalı", dalga!! <= 4)
        assertTrue("sert tavan", dalga <= TeamRoles.HARD_MAX_PARALLEL)
    }

    @Test
    fun `an unknown desk builds nothing instead of inventing a team`() {
        assertNull(FinansOrg.build("olmayan-masa"))
    }

    @Test
    fun `fise and anayasa do not collide on member names`() {
        // İki katalog aynı ada sahip iki üye üretirse karne/rapor karışır.
        val cakisan = FinansOrg.posts.map { it.name }.intersect(
            AnayasaOrg.posts.map { it.name }.toSet(),
        )
        assertTrue("çakışan ad: $cakisan", cakisan.isEmpty())
    }
}
