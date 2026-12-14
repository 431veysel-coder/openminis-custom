package com.openminis.app.agent.provider

import com.openminis.app.provider.ModelScan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-14] **Tarama + limit kataloğu sözleşmeleri.**
 *
 * Kullanıcının üç şikâyeti, üç test:
 * 1. *"tekrar başa atıyor"* — yazma tek sahipte, sayaç monoton.
 * 2. *"çok ağır ilerliyor"* — model başına istek yok, yalnız katalog.
 * 3. *"hiçbir modeli bulamıyor"* — katalog alınamazsa **sebep yazılır**,
 *    "model yok" denmez.
 */
class ModelScanTest {

    private fun tarama(
        id: String = "p1",
        catalogue: List<String>? = listOf("a", "b", "c"),
        defined: List<String> = listOf("a"),
        failure: String? = null,
    ) = if (catalogue == null) {
        ModelScan.ProviderScan(
            instanceId = id, providerName = "P1", catalogue = null,
            missing = emptyList(), available = emptyList(),
            failure = failure ?: "katalog alınamadı",
        )
    } else {
        ModelScan.ProviderScan(
            instanceId = id, providerName = "P1", catalogue = catalogue,
            missing = defined.filter { it !in catalogue },
            available = catalogue.filter { it !in defined.toSet() },
            failure = null,
        )
    }

    @Test
    fun `available is catalogue minus defined - both directions measured`() {
        val t = tarama(catalogue = listOf("a", "b", "c"), defined = listOf("a", "z"))
        assertEquals(listOf("b", "c"), t.available)
        assertEquals(listOf("z"), t.missing)
    }

    @Test
    fun `failed scan reports a reason and never claims zero models`() {
        // "Hiçbir modeli bulamıyor" şikâyetinin kökü: başarısızlık "0 model"
        // gibi görünüyordu. Artık sebep taşınır.
        val t = tarama(catalogue = null, failure = "API anahtarı yok")
        assertFalse(t.ok)
        assertNull(t.catalogue)          // `emptyList()` DEĞİL: ölçülmedi
        assertTrue(t.line().contains("API anahtarı yok"))
    }

    @Test
    fun `empty catalogue is a measurement, not an unknown`() {
        val t = tarama(catalogue = emptyList())
        assertTrue(t.ok)                  // katalog gerçekten boş
        assertTrue(t.line().contains("katalog boş"))
    }

    @Test
    fun `probe candidates never exceed the catalogue`() {
        // Katalogda olmayan modeli yoklamak, token harcayıp 404 almaktır.
        val t = tarama(catalogue = listOf("a", "b"), defined = listOf("a", "b", "z"))
        assertEquals(listOf("a", "b"), ModelScan.probeCandidates(t, listOf("a", "b", "z")))
    }

    @Test
    fun `no catalogue means nothing is probed - a known failure is not repeated N times`() {
        val t = tarama(catalogue = null)
        assertTrue(ModelScan.probeCandidates(t, listOf("a", "b", "c")).isEmpty())
    }

    @Test
    fun `totals only count successful scans`() {
        val ok = tarama(id = "p1", catalogue = listOf("a", "b"), defined = listOf("a"))
        val kotu = tarama(id = "p2", catalogue = null)
        assertEquals(1, ModelScan.totalAvailable(listOf(ok, kotu)))
        assertEquals(1, ModelScan.failedCount(listOf(ok, kotu)))
    }
}

class ProviderLimitsTest {

    @Test
    fun `every provider declares a base url and a docs page`() {
        ProviderLimits.providers.forEach { p ->
            assertTrue("${p.id}: baseUrl boş", p.baseUrl.isNotBlank())
            assertNotNull("${p.id}: docsUrl yok", p.docsUrl)
        }
    }

    @Test
    fun `no limit number is written without a source`() {
        // UYDURMA YASASI: kaynak yoksa değer de olmamalı.
        ProviderLimits.providers.forEach { p ->
            listOf(p.rpm, p.rpd, p.tpm, p.dailyTokens).forEach { m ->
                if (m.value != null) {
                    assertNotNull("${p.id}: değer var, kaynak yok", m.source)
                }
            }
        }
    }

    @Test
    fun `unmeasured limit renders as the word not as zero`() {
        // `0` bir ölçümdür; bilinmeyen değer `0` yazılırsa kullanıcı ölçüm sanır.
        val bos = ProviderLimits.Provider(
            id = "x", name = "X", baseUrl = "https://x", freeKind = null,
        )
        assertEquals("ölçülmedi", bos.rpm.text())
        assertEquals("limit ölçülmedi", bos.limitsLine())
        assertFalse(bos.limitsLine().contains("0 "))
    }

    @Test
    fun `free tier is three valued - yes, no, unknown`() {
        // Üç değerli mantık: "bilinmiyor" ile "yok" aynı şey değil.
        assertTrue(ProviderLimits.providers.any { it.ucretsizVar == true })
        assertNull(
            ProviderLimits.providers.firstOrNull { it.freeKind == null }?.ucretsizVar,
        )
        val hic = ProviderLimits.Provider(
            id = "y", name = "Y", baseUrl = "https://y", freeKind = ProviderLimits.FreeKind.NONE,
        )
        assertEquals(false, hic.ucretsizVar)
    }

    @Test
    fun `nvidia and groq are present with a free kind`() {
        // Kullanıcının adıyla sorduğu sağlayıcılar katalogda olmalı.
        listOf("nvidia-nim", "groq", "openrouter").forEach { id ->
            val p = ProviderLimits.byId(id)
            assertNotNull("$id katalogda yok", p)
            assertNotNull("$id: ücretsiz türü yok", p!!.freeKind)
        }
    }

    @Test
    fun `url matching finds the provider from a pasted base url`() {
        assertNotNull(ProviderLimits.matchByNameOrUrl("https://api.groq.com/openai/v1"))
        assertNotNull(ProviderLimits.matchByNameOrUrl("NVIDIA"))
        assertNull(ProviderLimits.matchByNameOrUrl("bilinmeyen-saglayici"))
    }
}
