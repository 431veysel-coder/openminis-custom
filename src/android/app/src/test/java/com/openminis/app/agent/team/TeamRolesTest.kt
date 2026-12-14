package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] **Rol kataloğu + eşzamanlılık sözleşmeleri.**
 *
 * Üç sözleşme sınanıyor, üçü de bu depoda daha önce sessizce kırılmıştı:
 *
 * 1. **Katalogdaki her rolün kemeri var.** Kemer tanımlamayan rol
 *    `rolePreset` → null → generalist kemer alır. Sessiz ve tehlikeli: yeni
 *    "gizlilik" rolü, elinde `shell_execute` olan generalist olur.
 * 2. **Görünen ad her rolde dolu ve benzersiz.** Boş ad, çipte boşluk;
 *    aynı ad iki rol, listede aynı satır iki kez.
 * 3. **Eşzamanlılık tavanı akış yuvasıyla aynı.** `SessionConcurrencyManager`
 *    6 diyorsa katalog 6 demeli; ayrışırlarsa kullanıcı "8 seçtim, 6 çalışıyor"
 *    sorusuyla kalır.
 */
class TeamRolesTest {

    @Test
    fun `her rolun kemeri var`() {
        for (role in TeamRoles.all) {
            assertNotNull(
                "kemer tanimsiz — generalist kemere duser: ${role.key}",
                MemberToolBelt.rolePreset(role.key),
            )
        }
    }

    @Test
    fun `rollerin hepsi genel uyelerin kullanabildigi araclardan olusur`() {
        for (role in TeamRoles.all) {
            val preset = MemberToolBelt.rolePreset(role.key)!!
            for (tool in preset) {
                // Gerçek üretim yolu: `resolve` istemci + rol + elle seçim
                // birleşimini döndürür ve MEMBER_ALLOWED/DENIED süzgecinden
                // geçirir. `rolePreset` süzgeçsiz ham kemerdir; izin sınırını
                // sınamak için doğru kapı `resolve`.
                val izinli = MemberToolBelt.resolve(
                    com.openminis.app.agent.AgentKind.MEMBER,
                    role.key,
                    emptyList(),
                )
                assertTrue(
                    "${role.key} izin verilmeyen arac istiyor: $tool",
                    izinli.contains(tool),
                )
            }
        }
    }

    @Test
    fun `gorunen adlar dolu ve benzersiz`() {
        val labels = mutableSetOf<String>()
        for (role in TeamRoles.all) {
            assertTrue("bos ad: ${role.key}", role.label.isNotBlank())
            assertTrue("bos aciklama: ${role.key}", role.does.isNotBlank())
            assertTrue("tekrarlanan ad: ${role.label}", labels.add(role.label))
        }
    }

    @Test
    fun `kategori her rolu tek yerde tutar`() {
        val seen = mutableSetOf<String>()
        for (cat in TeamRoles.categories) {
            for (role in cat.roles) {
                assertTrue("rol iki kategoride: ${role.key}", seen.add(role.key))
            }
        }
        assertEquals("katalog ile duz liste ayrisiyor", TeamRoles.keys.size, seen.size)
    }

    @Test
    fun `eszamanlilik tavani havuzun BIR EKSIGI ve tek kaynak`() {
        // Havuz 6, tavan 5: bir yuva uygulamanın kendisi için ayrılır; ekip
        // hepsini alırsa kullanıcının açık sohbeti kilitlenir.
        assertEquals(
            "tavan havuzun bir eksiği olmalı",
            com.openminis.app.service.SessionConcurrencyManager.MAX_CONCURRENT - 1,
            TeamRoles.HARD_MAX_PARALLEL,
        )
        // İkinci sabit aynı sayıyı göstermeli: iki kaynak = iki cevap.
        assertEquals(
            "Team.MAX_WAVE_SIZE ile yürürlükteki tavan ayrışıyor",
            TeamRoles.effectiveMaxParallel(),
            com.openminis.app.data.team.Team.MAX_WAVE_SIZE,
        )
    }

    @Test
    fun `istek sinirlanir ve kirpildigi soylenir`() {
        assertEquals(null to "", TeamRoles.clampWave(null))
        assertEquals(1 to "", TeamRoles.clampWave(1))
        // [2026-12-14] Tavan artık sabit değil: eşzamanlılık ayarından türer
        // (`effectiveMaxParallel` = yuva − 1). Test sabite bağlanırsa ayar
        // değişince yalancı kırmızı verir.
        val cap = TeamRoles.effectiveMaxParallel()
        val (atCap, whyAtCap) = TeamRoles.clampWave(cap)
        assertEquals(cap, atCap)
        assertEquals("sinir icinde uyari olmamali", "", whyAtCap)

        val (over, whyOver) = TeamRoles.clampWave(cap + 3)
        assertEquals(cap, over)
        assertTrue("kirpma sessiz olmamali", whyOver.contains("tavan"))

        val (zero, _) = TeamRoles.clampWave(0)
        assertEquals(1, zero)
    }

    @Test
    fun `kullanici secimi cihaz kararini ezer`() {
        val base = CouncilPolicy.Preset(
            budget = CouncilBudget(maxRounds = 3, waveSize = 3),
            label = "Dengeli",
            reason = "cihaz",
        )
        // Yükseltme: cihaz 3 dedi, kullanıcı tavanı istedi.
        val cap = TeamRoles.effectiveMaxParallel()
        val up = CouncilScaling.applyUserWave(base, cap)
        assertEquals(cap, up.budget.waveSize)
        assertEquals("tur sayisi degismemeli", 3, up.budget.maxRounds)

        // Düşürme.
        assertEquals(2, CouncilScaling.applyUserWave(base, 2).budget.waveSize)

        // null = dokunma.
        assertEquals(base, CouncilScaling.applyUserWave(base, null))

        // Sert tavan: aşan istek kırpılır, ve sebep yazılı.
        val capped = CouncilScaling.applyUserWave(base, cap + 4)
        assertEquals(cap, capped.budget.waveSize)
        assertTrue(capped.reason.contains("tavan"))
    }

    @Test
    fun `serbest metin rol anahtarina doner`() {
        val labels = TeamRoles.all.associate { it.key to it.label }
        assertEquals("researcher", TeamRoles.keyFromText("Araştırmacı", labels))
        assertEquals("security", TeamRoles.keyFromText("security", labels))
        // Bilinmeyen metin olduğu gibi kalır: serbest rol cümlesi yasak değil.
        assertEquals("kendi uzmanlığım", TeamRoles.keyFromText("kendi uzmanlığım", labels))
    }

    @Test
    fun `kayitli kural yoksa varsayilanlar gecerli`() {
        val bare = com.openminis.app.data.team.Team(id = "t", name = "T")
        assertTrue(bare.effectiveRules().isNotEmpty())
        assertTrue(
            "dil kurali ilk madde olmali",
            bare.effectiveRules().first().contains("Türkçe"),
        )
        val own = bare.copy(rules = listOf("Sadece oku."))
        assertEquals(listOf("Sadece oku."), own.effectiveRules())
    }

    @Test
    fun `gecerli dalga disi deger kayda gecmez`() {
        val none = TeamRoles.categoryOf("researcher")
        assertNotNull(none)
        assertEquals("kod", TeamRoles.categoryOf("debugger")?.key)
        assertNull(TeamRoles.byKey("olmayan_rol"))
    }

    @Test
    fun `rakip rolu katalogda ve kemerde`() {
        // [p16] Kullanıcı "üyeler arası rakip" istedi: rol katalogda
        // görünmeli ve kemeri çözülmeli (yoksa sessizce generalist olur).
        assertNotNull(com.openminis.app.agent.team.TeamRoles.byKey("adversary"))
        val kemer = com.openminis.app.agent.team.MemberToolBelt.rolePreset("rakip")
        assertNotNull("rakip → adversary kemeri yok", kemer)
        assertTrue(kemer!!.contains("verify"))
        // Çürüten kişi üretmez: yazma aracı kemerde olmamalı.
        assertFalse(kemer.contains("file_write"))
        assertEquals(
            com.openminis.app.agent.team.MemberToolBelt.rolePreset("adversary"),
            kemer,
        )
    }
}
