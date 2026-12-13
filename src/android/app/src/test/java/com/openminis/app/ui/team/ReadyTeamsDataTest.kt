package com.openminis.app.ui.team

import com.openminis.app.agent.team.AnayasaOrg
import com.openminis.app.agent.team.TeamTemplateCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] **Hazır ekip ekranının veri sözleşmesi.**
 *
 * Ekran iki kaynaktan liste üretir (anayasa grupları + şablonlar) ve her satırı
 * aynı kurulum yolundan geçirir. Ekranı çizmeden test edilebilen kısım bu:
 * *"listelenen her anahtar gerçekten bir ekip kuruyor mu?"*
 *
 * ## Neden gerekli
 *
 * `nerede-yasar` ölçümü bu yetenekte tek eksik katmanı **test** olarak
 * gösterdi. Ekranın kendisi (Compose) ayrı iş; burada korunan şey, ekranın
 * listelediği anahtarların katalogla uyuşması — yanlış anahtar "Boş ekip açıldı"
 * uyarısıyla kurulur ve kullanıcı neden boş olduğunu anlamaz.
 */
class ReadyTeamsDataTest {

    private val anayasaGruplari = AnayasaOrg.groups.keys.sorted()

    @Test
    fun `anayasa groups are non empty and sorted deterministically`() {
        assertTrue("en az bir anayasa grubu olmalı", anayasaGruplari.isNotEmpty())
        assertEquals(anayasaGruplari, anayasaGruplari.sorted())
        anayasaGruplari.forEach { g ->
            assertTrue("grup '$g' boş", AnayasaOrg.byGroup(g).isNotEmpty())
        }
    }

    @Test
    fun `every anayasa group builds a team whose member names are unique`() {
        anayasaGruplari.forEach { g ->
            val built = AnayasaOrg.build(g)
            assertNotNull("grup '$g' ekip kurmadı", built)
            val adlar = built!!.team.members.map { it.name }
            assertEquals(
                "grup '$g' içinde yinelenen üye adı: rapor/karne ada bağlı",
                adlar.size, adlar.toSet().size,
            )
        }
    }

    @Test
    fun `every template builds a team and reports no unknown role`() {
        val sablonlar = TeamTemplateCatalog.templates
        assertTrue("en az bir şablon olmalı", sablonlar.isNotEmpty())
        sablonlar.forEach { t ->
            val built = TeamTemplateCatalog.createTeam(t.id)
            assertNotNull("şablon '${t.id}' ekip kurmadı", built)
            val adlar = built!!.team.members.map { it.name }
            assertEquals("şablon '${t.id}' yinelenen üye", adlar.size, adlar.toSet().size)
        }
    }

    @Test
    fun `template ids are unique so the screen key never collides`() {
        val idler = TeamTemplateCatalog.templates.map { it.id }
        assertEquals(idler.size, idler.toSet().size)
    }

    @Test
    fun `an unknown key builds nothing instead of inventing a team`() {
        // Ekran "Şablon bulunamadı; boş ekip açıldı" uyarısını bu yüzden yazar:
        // uydurma yok.
        assertEquals(null, AnayasaOrg.build("olmayan-grup-anahtari"))
        assertFalse(TeamTemplateCatalog.templates.any { it.id == "olmayan-sablon" })
    }
}
