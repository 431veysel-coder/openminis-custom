package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * [Rol etiketi · 2026-12-04] Çiplerle alan aynı sözcüğü söylesin.
 *
 * ## Ölçülen kusur
 *
 * Üye düzenleme ekranında çipler yerelleştirilmiş adı gösteriyordu
 * ("Eleştirmen", "Araştırmacı") ama role çipine basınca **Rol alanına makine
 * adı** yazılıyordu (`critic`, `researcher`). Aynı üye üç yüzeyde üç farklı
 * okunuyordu: çip "Eleştirmen" · alan "critic" · ofis kartı "critic".
 *
 * Alan artık görünen adı gösteriyor; bu test, gösterilen adın geri anahtara
 * çevrilebildiğini sabitler. Çevrilemezse kemer çözülmez ve üye sessizce
 * GENEL araca düşer — kusurun kendisinden daha kötü bir sonuç.
 */
class RoleLabelMappingTest {

    private val tr = mapOf(
        "researcher" to "Araştırmacı",
        "engineer" to "Mühendis",
        "critic" to "Eleştirmen",
        "debugger" to "Hata ayıklayıcı",
    )

    @Test
    fun `gorunen ad anahtara doner`() {
        assertEquals("critic", MemberToolBelt.roleKeyFromText("Eleştirmen", tr))
        assertEquals("researcher", MemberToolBelt.roleKeyFromText("Araştırmacı", tr))
    }

    @Test
    fun `buyuk kucuk harf fark etmez`() {
        assertEquals("engineer", MemberToolBelt.roleKeyFromText("mühendis", tr))
        assertEquals("critic", MemberToolBelt.roleKeyFromText("ELEŞTİRMEN", tr))
    }

    @Test
    fun `anahtar da kabul edilir`() {
        // İngilizce arayüzde etiket zaten anahtara eşit; iki yön de çalışmalı.
        assertEquals("researcher", MemberToolBelt.roleKeyFromText("researcher", tr))
    }

    @Test
    fun `serbest cumle oldugu gibi kalir`() {
        val cumle = "kaynakları okur ve gerçekte ne dediklerini özetler"
        assertEquals(cumle, MemberToolBelt.roleKeyFromText(cumle, tr))
    }

    @Test
    fun `bos metin bos anahtar`() {
        assertEquals("", MemberToolBelt.roleKeyFromText("   ", tr))
    }

    @Test
    fun `bosluklar kirpilir`() {
        assertEquals("critic", MemberToolBelt.roleKeyFromText("  Eleştirmen  ", tr))
    }

    @Test
    fun `bilinen her rol etiketinden geri doner`() {
        // Kaynak metinlerinden bağımsız tur-gidiş: yeni bir rol eklenip
        // etiket eşlemesi unutulursa bu test susmaz, `roleLabel` kapsamı uyarır.
        val sentetik = MemberToolBelt.KNOWN_ROLES.associateWith { "Etiket:$it" }
        for (rol in MemberToolBelt.KNOWN_ROLES) {
            assertEquals(
                "etiket anahtara dönmeli: $rol",
                rol,
                MemberToolBelt.roleKeyFromText("Etiket:$rol", sentetik),
            )
        }
    }
}
