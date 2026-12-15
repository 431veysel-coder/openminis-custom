package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-15] **Model dağıtımı sözleşmeleri.**
 *
 * Kullanıcı: *"bir model herhangi bir üyede ya da ekipte ya da sohbette
 * kullanıyorsa başka modele geçiş yapmalı… aynı URL sağlayıcısı ama farklı
 * anahtarlar ile birçok hesap ekledik; her hesap aynı limit demek, ayrı
 * modeller demek… en önemli modelleri sıramızın en üstüne."*
 */
class ModelDispatchTest {

    private fun seat(
        inst: String = "i1",
        model: String = "m1",
        priority: Int = 0,
        ctx: Int? = null,
        free: Boolean? = null,
        used: Int = 0,
    ) = ModelDispatch.Seat(
        providerInstanceId = inst, accountKey = inst, modelId = model,
        priority = priority, contextWindow = ctx, free = free, used = used,
    )

    @Test
    fun `same model on two accounts is two seats - and two quotas`() {
        // Kullanıcının kritik noktası: aynı URL, farklı anahtar → ayrı kota.
        val a = seat(inst = "hesap-a", model = "qwen")
        val b = seat(inst = "hesap-b", model = "qwen")
        assertNotEquals("aynı model iki hesapta aynı koltuk olmamalı", a.key, b.key)
        val inv = ModelDispatch.inventory(listOf(a, b))
        assertEquals("benzersiz model", 1, inv.modelCount)
        assertEquals("model×hesap", 2, inv.accountModelPairs)
        assertEquals("hesap", 2, inv.accounts)
    }

    @Test
    fun `higher priority model comes first`() {
        val dusuk = seat(model = "kucuk", priority = 0)
        val yuksek = seat(model = "buyuk", priority = 50)
        val sirali = ModelDispatch.order(listOf(dusuk, yuksek))
        assertEquals("buyuk", sirali.first().modelId)
    }

    @Test
    fun `long context and free raise the rank`() {
        val kisa = seat(model = "kisa", ctx = 8_000)
        val uzun = seat(model = "uzun", ctx = 1_000_000)
        assertEquals("uzun", ModelDispatch.order(listOf(kisa, uzun)).first().modelId)

        val ucretli = seat(model = "ucretli", free = false)
        val bedava = seat(model = "bedava", free = true)
        assertEquals("bedava", ModelDispatch.order(listOf(ucretli, bedava)).first().modelId)
    }

    @Test
    fun `busy model goes last but is never dropped`() {
        val a = seat(model = "a", priority = 100)
        val b = seat(model = "b", priority = 0)
        val sirali = ModelDispatch.order(listOf(a, b), inUse = setOf(a.key))
        assertEquals("meşgul sona düşmeli", "b", sirali.first().modelId)
        assertEquals("atılmamalı", 2, sirali.size)
    }

    @Test
    fun `pick avoids the model this team already took`() {
        // ÖLÇÜLEN KUSUR: çağıranlar exclude = emptySet() veriyordu, yani
        // herkes aynı modeli alıyordu. 8 üye = 8 eş model.
        val a = seat(model = "a", priority = 10)
        val b = seat(model = "b", priority = 9)
        val secim = ModelDispatch.pick(listOf(a, b), exclude = setOf(a.key))
        assertEquals("b", secim?.modelId)
    }

    @Test
    fun `distribute gives different models to different members`() {
        val seats = listOf(
            seat(model = "a", priority = 30),
            seat(model = "b", priority = 20),
            seat(model = "c", priority = 10),
        )
        val dagitim = ModelDispatch.distribute(seats, memberCount = 3)
        assertEquals(3, dagitim.size)
        val modeller = dagitim.values.map { it.modelId }.toSet()
        assertEquals("üç üye üç ayrı model almalı", setOf("a", "b", "c"), modeller)
    }

    @Test
    fun `distribute wraps when members outnumber models`() {
        val seats = listOf(seat(model = "a"), seat(model = "b"))
        val dagitim = ModelDispatch.distribute(seats, memberCount = 5)
        assertEquals(5, dagitim.size)          // herkese atama var
        assertEquals(setOf("a", "b"), dagitim.values.map { it.modelId }.toSet())
    }

    @Test
    fun `no seats means no assignment - never an invented model`() {
        assertNull(ModelDispatch.pick(emptyList()))
        assertTrue(ModelDispatch.distribute(emptyList(), 4).isEmpty())
    }

    @Test
    fun `all busy falls back to the least used`() {
        val cok = seat(model = "cok", used = 9)
        val az = seat(model = "az", used = 1)
        val secim = ModelDispatch.pick(
            listOf(cok, az), inUse = setOf(cok.key, az.key),
        )
        assertEquals("en az kullanılan", "az", secim?.modelId)
    }

    @Test
    fun `tie on rank is broken by least used then by key`() {
        val x = seat(model = "x", used = 5)
        val y = seat(model = "y", used = 1)
        assertEquals("y", ModelDispatch.order(listOf(x, y)).first().modelId)
    }
}
