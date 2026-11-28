package com.openminis.app.provider

import com.openminis.app.provider.ModelHealth.Health
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F0.5] Model sağlığı testleri.
 *
 * Sınanan şey "HTTP kodu doğru eşlendi mi" değil, **hangi durumun gruba
 * girdiği**. Yanlış eşleme iki yönde zarar verir: ölü modeli gruba almak
 * (her turda "gelmedi"), ya da kota yüzünden yanıt vermeyen sağlıklı modeli
 * silmek (elde kalan kadro küçülür).
 */
class ModelHealthTest {

    // ── sınıflandırma ───────────────────────────────────────────────────────

    @Test
    fun `410 and 404 mean the model is gone, nothing weaker`() {
        assertEquals(Health.GONE, ModelHealth.classify(410))
        assertEquals(Health.GONE, ModelHealth.classify(404))
    }

    @Test
    fun `quota and server errors do not mean dead`() {
        // En sık görülen iki yanlış: 429'u ve 5xx'i "ölü" saymak.
        assertEquals(Health.RATE_LIMITED, ModelHealth.classify(429))
        assertEquals(Health.TRANSIENT, ModelHealth.classify(503))
        assertEquals(Health.TRANSIENT, ModelHealth.classify(500))
        assertFalse(ModelHealth.usable(Health.RATE_LIMITED))
        // "Kullanılabilir değil" ile "ölü" ayrı: tally bunları ayırır.
    }

    @Test
    fun `no answer is a timeout, not a death`() {
        assertEquals(Health.TIMEOUT, ModelHealth.classify(null))
        assertFalse(ModelHealth.usable(Health.TIMEOUT))
    }

    @Test
    fun `bad request shape proves nothing about the model`() {
        // 400/422: model VAR, istek yanlış. Bunu ALIVE saymak da GONE saymak da
        // yanlış olur — ölçülmemiş kalır.
        assertEquals(Health.UNPROBED, ModelHealth.classify(400))
        assertEquals(Health.UNPROBED, ModelHealth.classify(422))
    }

    @Test
    fun `only 2xx is alive`() {
        assertEquals(Health.ALIVE, ModelHealth.classify(200))
        assertEquals(Health.ALIVE, ModelHealth.classify(204))
        assertTrue(ModelHealth.usable(Health.ALIVE))
    }

    // ── özet ────────────────────────────────────────────────────────────────

    @Test
    fun `tally separates gone from blocked`() {
        val t = ModelHealth.tally(
            listOf(
                Health.ALIVE, Health.ALIVE,
                Health.GONE, Health.GONE,
                Health.RATE_LIMITED, Health.UNAUTHORIZED, Health.TIMEOUT,
                Health.UNPROBED,
            ),
        )
        assertEquals(2, t.alive)
        assertEquals(2, t.gone)
        assertEquals(3, t.blocked)
        assertEquals(1, t.unprobed)
        assertEquals(8, t.total)
    }

    // ── grup seçimi ─────────────────────────────────────────────────────────

    private fun c(
        id: String,
        health: Health,
        free: Boolean?,
        display: String = "GLM 5.3",
        instance: String = "evren 1",
    ) = ModelHealth.Candidate(
        entryId = id,
        modelId = display.lowercase().replace(' ', '-'),
        instanceLabel = instance,
        displayName = display,
        health = health,
        free = free,
    )

    @Test
    fun `only alive and known-free enter the free group`() {
        val ids = ModelHealth.freeMemberIds(
            listOf(
                c("a", Health.ALIVE, free = true),
                c("b", Health.ALIVE, free = false),   // ücretli
                c("c", Health.ALIVE, free = null),    // bilinmiyor
                c("d", Health.GONE, free = true),     // ölü
                c("e", Health.RATE_LIMITED, free = true),
            ),
        )
        // "Bilinmiyor"u ücretsiz saymak, kullanıcıya fatura çıkarır.
        assertEquals(listOf("a"), ids)
    }

    @Test
    fun `same model on two providers stays two distinct members`() {
        // evren 1 ve evren 2 aynı modeli yayınlar. İkisi de grupta olabilir:
        // giriş kimliği (uuid) ayrı, seçim çakışmaz. Karışan yalnız görünen ad.
        val ids = ModelHealth.freeMemberIds(
            listOf(
                c("e1", Health.ALIVE, true, instance = "evren 1"),
                c("e2", Health.ALIVE, true, instance = "evren 2"),
            ),
        )
        assertEquals(listOf("e1", "e2"), ids)
    }

    @Test
    fun `label carries the provider so one group cannot show two identical rows`() {
        assertEquals("GLM 5.3 · evren 2", ModelHealth.entryLabel("GLM 5.3", "evren 2"))
        // Sağlayıcı yoksa ad yalın kalır — uydurma etiket eklenmez.
        assertEquals("GLM 5.3", ModelHealth.entryLabel("GLM 5.3", null))
    }

    @Test
    fun `collisions are reported for diagnosis, not blocked`() {
        val collisions = ModelHealth.labelCollisions(
            listOf(
                c("e1", Health.ALIVE, true, instance = "evren 1"),
                c("e2", Health.ALIVE, true, instance = "evren 2"),
                c("n1", Health.ALIVE, true, display = "Nemotron", instance = "NIM 1"),
            ),
        )
        assertEquals(setOf("GLM 5.3"), collisions.keys)
        assertEquals(2, collisions.getValue("GLM 5.3").size)
    }

    // ── ücretsiz sınıflandırması ────────────────────────────────────────────

    @Test
    fun `zero cost is free, positive is paid, missing stays unknown`() {
        assertEquals(true, ModelHealth.freeFromCost(0.0))
        assertEquals(false, ModelHealth.freeFromCost(0.5))
        assertEquals(false, ModelHealth.freeFromCost(2.5))
        // Katalog bilmiyorsa "ücretsiz" demek fatura çıkarır.
        assertEquals(null, ModelHealth.freeFromCost(null))
    }

    @Test
    fun `colon-free suffix is stronger evidence than the catalogue`() {
        assertEquals(true, ModelHealth.freeFromId("z-ai/glm-5.3:free"))
        // Sonek yoksa kimlik bir şey söylemiyor — katalog karar verir.
        assertEquals(null, ModelHealth.freeFromId("z-ai/glm-5.3"))
    }

    @Test
    fun `unknown price never enters the free group`() {
        val ids = ModelHealth.freeMemberIds(
            listOf(c("a", Health.ALIVE, free = null), c("b", Health.ALIVE, free = true)),
        )
        assertEquals(listOf("b"), ids)
    }
}
