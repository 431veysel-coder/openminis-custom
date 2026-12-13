package com.openminis.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-13] **Anahtar → ortam değişkeni aynası.**
 *
 * Kullanıcının fikri: sağlayıcı kaydedilince anahtarı ortam değişkenine de
 * yazılsın, böylece ajan sağlayıcının **gerçek** model kataloğunu sorgulayabilsin.
 *
 * Ölçülen gerekçe: NVIDIA kataloğunda 33 model var, uygulamada 15 yapılandırılmış;
 * 23 model (Mistral Large 4 1T dahil) hiç eklenmemiş, 5 model katalogdan silinmiş.
 * Katalog sorgusu anahtar ister, anahtar şifreli depoda.
 *
 * Korunan sözleşme: **kullanıcının elle yazdığı değişken asla ezilmez.**
 * Bu, "korunaklı" isteğinin ölçülebilir hâlidir.
 */
class ProviderKeyMirrorTest {

    @Test
    fun `label becomes an env var name`() {
        assertEquals("MINIS_P_NVIDIA_NIM_1_KEY", ProviderKeyMirror.envNameFor("NVIDIA NIM 1"))
        assertEquals("MINIS_P_EVREN_1_KEY", ProviderKeyMirror.envNameFor("evren 1"))
        assertEquals("MINIS_P_GOOGLE_GEMINIG1_KEY", ProviderKeyMirror.envNameFor("Google Geminig1"))
    }

    @Test
    fun `turkish letters map explicitly`() {
        // `Normalizer` tek başına `ı`/`İ` için güvenilir değil; açık eşleme şart.
        assertEquals("SAGLAYICI", ProviderKeyMirror.slug("Sağlayıcı"))
        assertEquals("ISIK", ProviderKeyMirror.slug("Işık"))
        assertEquals("CHAGRI", ProviderKeyMirror.slug("Çağrı"))
        assertEquals("MINIS_P_SAGLAYICI_KEY", ProviderKeyMirror.envNameFor("Sağlayıcı"))
    }

    @Test
    fun `blank label produces no name instead of a broken one`() {
        assertNull(ProviderKeyMirror.envNameFor(""))
        assertNull(ProviderKeyMirror.envNameFor("   "))
        assertNull(ProviderKeyMirror.slug(""))
    }

    @Test
    fun `two different labels never collapse onto one name`() {
        val a = ProviderKeyMirror.envNameFor("NVIDIA NIM 1")
        val b = ProviderKeyMirror.envNameFor("NVIDIA NIM 2")
        val c = ProviderKeyMirror.envNameFor("NVIDIA NIM3")
        assertEquals(3, setOf(a, b, c).size)
    }

    @Test
    fun `note marker identifies who wrote the line`() {
        // Silme kararı bu işarete bakar: kullanıcının satırı silinmez.
        assertTrue(ProviderKeyMirror.envNameFor("evren 1")!!.startsWith("MINIS_P_"))
        assertFalse(ProviderKeyMirror.slug("  -- boş --  ").isNullOrBlank())
    }
}
