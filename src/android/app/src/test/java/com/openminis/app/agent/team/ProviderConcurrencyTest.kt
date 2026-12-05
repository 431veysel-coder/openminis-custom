package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Sağlayıcı eşzamanlılığı — 10 vaka.
 *
 * Sabitlenen cümle: **bilinmeyen limit engellemez ama tahmin de yürütmez**;
 * plan ikisinin min'ini alır ve kırpmayı sessizce yapmaz.
 */
class ProviderConcurrencyTest {

    private fun member(name: String, provider: String?) =
        ProviderConcurrency.MemberSlot(name, provider, "model-$name")

    @Test
    fun `bilinen saglayici kendi limitini alir`() {
        assertEquals(3, ProviderConcurrency.defaultFor("openai").maxConcurrent)
        assertEquals(2, ProviderConcurrency.defaultFor("Anthropic").maxConcurrent)
        assertEquals(ProviderConcurrency.Source.PROVIDER, ProviderConcurrency.defaultFor("openai").source)
    }

    @Test
    fun `bilinmeyen saglayici engellemez`() {
        // İlk yazım burada `1` bekliyordu ve haklı olarak kırmızıydı: var
        // olmayan bir limit, iki üyeli ekibi tek üyeye düşürüyordu.
        // "Bilinmeyen ölçüm engellemez" kuralı burada da geçerli.
        assertNull(ProviderConcurrency.defaultFor("yeni-saglayici").maxConcurrent)
        assertNull(ProviderConcurrency.defaultFor(null).maxConcurrent)
    }

    @Test
    fun `partiler saglayici limitine uyar ve kimseyi dusurmez`() {
        val slots = listOf(
            member("a", "p1"), member("b", "p1"), member("c", "p1"), member("d", "p2"),
        )
        val batches = ProviderConcurrency.batches(
            slots = slots,
            limits = mapOf("p1" to ProviderConcurrency.Limit(2), "p2" to ProviderConcurrency.Limit(2)),
            waveSize = 4,
        )
        assertEquals("hiçbir üye düşmemeli", slots.size, batches.sumOf { it.size })
        batches.forEach { b ->
            val p1 = b.count { it.providerInstanceId == "p1" }
            assertTrue("p1 partisinde limit aşılmamalı", p1 <= 2)
        }
    }

    @Test
    fun `plan ekip ve saglayici limitinin minini alir`() {
        val members = listOf(
            member("a", "p1"), member("b", "p1"), member("c", "p1"), member("d", "p1"),
        )
        val plan = ProviderConcurrency.plan(
            members = members,
            globalWaveSize = 5,
            limits = mapOf("p1" to ProviderConcurrency.Limit(2)),
        )
        assertEquals(2, plan.concurrentPerProvider["p1"])
        assertEquals(2, plan.waiting.size)
        assertTrue("kırpma söylenmeli", plan.warnings.any { it.contains("sırada") })
    }

    @Test
    fun `saglayici bolunur — her havuz ayri`() {
        val members = listOf(
            member("a", "p1"), member("b", "p1"),
            member("c", "p2"), member("d", "p2"), member("e", "p2"),
        )
        val plan = ProviderConcurrency.plan(
            members = members,
            globalWaveSize = 3,
            limits = mapOf(
                "p1" to ProviderConcurrency.Limit(2),
                "p2" to ProviderConcurrency.Limit(3),
            ),
        )
        assertEquals(2, plan.concurrentPerProvider["p1"])
        assertEquals(3, plan.concurrentPerProvider["p2"])
    }

    @Test
    fun `limit bilinmiyorsa engellemez`() {
        val members = listOf(member("a", "p1"), member("b", "p1"))
        val plan = ProviderConcurrency.plan(members, globalWaveSize = 2, limits = emptyMap())
        assertEquals(2, plan.concurrentPerProvider["p1"])
        // Bilinmeyen sağlayıcı için uyarı yok: limit yokluğu hata değil.
        assertTrue(plan.warnings.isEmpty())
    }

    @Test
    fun `modelsiz uye sessizce gecmez`() {
        val plan = ProviderConcurrency.plan(
            members = listOf(member("a", null), member("b", "p1")),
            globalWaveSize = 2,
            limits = emptyMap(),
        )
        assertTrue(plan.warnings.any { it.contains("model atanmamış") })
    }

    @Test
    fun `429 limiti dusurur`() {
        val before = ProviderConcurrency.Limit(3)
        val after = ProviderConcurrency.learnFromRejection(before)
        assertEquals(2, after.maxConcurrent)
        assertEquals(ProviderConcurrency.Source.LEARNED, after.source)
    }

    @Test
    fun `limiti birden asagi dusmez`() {
        val after = ProviderConcurrency.learnFromRejection(ProviderConcurrency.Limit(1))
        assertEquals(1, after.maxConcurrent)
    }

    @Test
    fun `basari ogrenilmis limiti bir basamak yukseltir`() {
        val learned = ProviderConcurrency.Limit(2, source = ProviderConcurrency.Source.LEARNED)
        assertEquals(3, ProviderConcurrency.recoverAfterSuccess(learned, ceiling = 4).maxConcurrent)
        // Tavan aşılmaz.
        assertEquals(4, ProviderConcurrency.recoverAfterSuccess(
            ProviderConcurrency.Limit(4, source = ProviderConcurrency.Source.LEARNED), ceiling = 4,
        ).maxConcurrent)
    }

    @Test
    fun `olculmemis limit basariyla yukselmez`() {
        val provider = ProviderConcurrency.Limit(2, source = ProviderConcurrency.Source.PROVIDER)
        assertEquals(provider, ProviderConcurrency.recoverAfterSuccess(provider, ceiling = 8))
    }
}
