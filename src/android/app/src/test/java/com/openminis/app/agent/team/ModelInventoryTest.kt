package com.openminis.app.agent.team

import com.openminis.app.data.model.LLMModel
import com.openminis.app.data.model.ModelEntry
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.model.ProviderCredential
import com.openminis.app.data.model.ProviderInstance
import com.openminis.app.data.model.ProviderType
import com.openminis.app.provider.ModelHealth
import com.openminis.app.provider.ModelHealthProbe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-12] Model envanteri — "hangi model gerçekten cevap veriyor".
 *
 * Korunan asıl kural: **aynı sunucuya iki anahtar iki sağlayıcıdır.** Yedek
 * sağlayıcının canlılığı ana sağlayıcının kaydıyla ezilmemeli.
 */
class ModelInventoryTest {

    private fun instance(id: String, label: String) = ProviderInstance(
        id = id,
        label = label,
        providerType = ProviderType.openAI,
        credentialType = ProviderCredential.apiKey,
    )

    // `ModelEntry.id` hesaplanmıştır (`get() = uuid`); ayrı alan yok.
    private fun entry(uuid: String, providerId: String, model: String) = ModelEntry(
        providerInstanceId = providerId,
        baseModel = LLMModel(id = model, displayName = model, provider = "test"),
        uuid = uuid,
    )

    private fun cfg(vararg parca: Any) = ProviderConfig(
        instances = parca.filterIsInstance<ProviderInstance>().toMutableList(),
        modelEntries = parca.filterIsInstance<ModelEntry>().toMutableList(),
    )

    private fun rec(entryId: String, h: ModelHealth.Health, status: Int? = null) =
        ModelHealthProbe.Record(entryId = entryId, health = h.name, status = status, atMs = 1L)

    @Test
    fun `same base url with two keys stays two providers`() {
        // Yedek sağlayıcı senaryosu: evren 1 canlı, evren 2 ölü.
        val c = cfg(
            instance("p1", "evren 1"), instance("p2", "evren 2"),
            entry("p1/glm", "p1", "glm"),
            entry("p2/glm", "p2", "glm"),
        )
        val groups = ModelInventory.build(
            c,
            mapOf(
                "p1/glm" to rec("p1/glm", ModelHealth.Health.ALIVE, 200),
                "p2/glm" to rec("p2/glm", ModelHealth.Health.GONE, 404),
            ),
        )
        assertEquals(2, groups.size)
        assertEquals("evren 1", groups.first().providerLabel)   // hazır olan önce
        assertEquals(1, groups.first().readyCount)
        assertEquals(0, groups.last().readyCount)
    }

    @Test
    fun `unprobed model is unknown, not dead`() {
        val c = cfg(instance("p1", "p"), entry("p1/m", "p1", "m"))
        val row = ModelInventory.build(c, emptyMap()).single().rows.single()
        assertEquals(ModelInventory.Usability.UNKNOWN, row.usability)
    }

    @Test
    fun `rate limited counts as assignable backup`() {
        val c = cfg(instance("p1", "p"), entry("p1/m", "p1", "m"))
        val groups = ModelInventory.build(
            c, mapOf("p1/m" to rec("p1/m", ModelHealth.Health.RATE_LIMITED, 429)),
        )
        assertEquals(ModelInventory.Usability.THROTTLED, groups.single().rows.single().usability)
        assertEquals(1, ModelInventory.assignable(groups).size)
    }

    @Test
    fun `dead and unauthorized are never offered for assignment`() {
        val c = cfg(
            instance("p1", "p"),
            entry("p1/a", "p1", "a"), entry("p1/b", "p1", "b"), entry("p1/c", "p1", "c"),
        )
        val groups = ModelInventory.build(
            c,
            mapOf(
                "p1/a" to rec("p1/a", ModelHealth.Health.GONE, 404),
                "p1/b" to rec("p1/b", ModelHealth.Health.UNAUTHORIZED, 401),
                "p1/c" to rec("p1/c", ModelHealth.Health.ALIVE, 200),
            ),
        )
        assertEquals(listOf("c"), ModelInventory.assignable(groups).map { it.modelId })
    }

    @Test
    fun `candidates dedupe by model id and prefer ready`() {
        val c = cfg(
            instance("p1", "evren 1"), instance("p2", "evren 2"),
            entry("p1/m", "p1", "m"), entry("p2/m", "p2", "m"),
        )
        val groups = ModelInventory.build(
            c,
            mapOf(
                "p1/m" to rec("p1/m", ModelHealth.Health.RATE_LIMITED, 429),
                "p2/m" to rec("p2/m", ModelHealth.Health.ALIVE, 200),
            ),
        )
        val aday = ModelInventory.candidates(groups)
        assertEquals(1, aday.size)
        assertEquals("p2", aday.single().providerInstanceId)  // hazır olan seçilir
    }

    @Test
    fun `summary says unmeasured instead of pretending zero`() {
        val c = cfg(instance("p1", "p"), entry("p1/a", "p1", "a"), entry("p1/b", "p1", "b"))
        val groups = ModelInventory.build(c, mapOf("p1/a" to rec("p1/a", ModelHealth.Health.ALIVE, 200)))
        val s = ModelInventory.summary(groups)
        assertTrue(s, s.contains("1 hazır"))
        assertTrue(s, s.contains("2 model"))
        assertTrue(s, s.contains("1 yoklandı"))
    }

    @Test
    fun `null config yields empty inventory not a crash`() {
        assertEquals(emptyList<ModelInventory.Group>(), ModelInventory.build(null, emptyMap()))
    }
}
