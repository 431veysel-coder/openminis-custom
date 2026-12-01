package com.openminis.app.agent.router

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F13 · 2026-12-02] Önbellek sabitliği için kümülatif yönlendirme.
 *
 * Korunan özellik: **sıra kararlı ve küme yalnız büyür.** Bu ikisi bozulursa
 * araç şeması her turda değişir ve sağlayıcının önek önbelleği hiç tutmaz —
 * ölçülen maliyet ~3 300 jeton/tur.
 */
class ToolRouterStabilityTest {

    @Test
    fun `bos kume niyetten doldurulur`() {
        val k = ToolRouter.accumulatingAllowed(emptySet(), "internet sitesini aç ve oku")
        assertTrue("en az bir araç seçilmeli", k.isNotEmpty())
    }

    @Test
    fun `ikinci tur birinciyi kaybettirmez`() {
        val t1 = ToolRouter.accumulatingAllowed(emptySet(), "internet sitesini aç ve oku")
        val t2 = ToolRouter.accumulatingAllowed(t1, "dosyayı oku ve düzenle")
        assertTrue("tur 1 araçları korunmalı", t2.containsAll(t1))
    }

    @Test
    fun `ayni niyet ayni kumeyi verir`() {
        val niyet = "kod yaz ve dosyaya kaydet"
        val a = ToolRouter.accumulatingAllowed(emptySet(), niyet)
        val b = ToolRouter.accumulatingAllowed(a, niyet)
        assertEquals("tekrar aynı niyet şemayı değiştirmemeli", a, b)
    }

    @Test
    fun `bos niyet kumeyi bozmaz`() {
        val a = ToolRouter.accumulatingAllowed(emptySet(), "internet sitesini aç")
        val b = ToolRouter.accumulatingAllowed(a, "")
        assertTrue(b.containsAll(a))
    }

    @Test
    fun `sira kararli - eski araclar onde`() {
        val a = ToolRouter.accumulatingAllowed(emptySet(), "internet sitesini aç ve oku")
        val sirali = a.toList()
        val b = ToolRouter.accumulatingAllowed(a, "dosyayı oku").toList()
        assertEquals("önceki sıra korunmalı", sirali, b.take(sirali.size))
    }

    @Test
    fun `uc tur sonunda sema oturur`() {
        // Ölçülen hedef: odaklı oturumda şema birkaç turda sabitlenir, her
        // turda değişmez. Dördüncü tur aynı niyetle birebir aynı kümeyi verir.
        var k = ToolRouter.accumulatingAllowed(emptySet(), "internet sitesini aç")
        k = ToolRouter.accumulatingAllowed(k, "dosyayı oku")
        k = ToolRouter.accumulatingAllowed(k, "komut çalıştır")
        val once = k
        val sonra = ToolRouter.accumulatingAllowed(k, "komut çalıştır")
        assertEquals("oturmuş şema değişmemeli", once, sonra)
    }

    @Test
    fun `cekirdek araclar her zaman icinde`() {
        val k = ToolRouter.accumulatingAllowed(emptySet(), "zzz qqqvvv")
        assertTrue("ALWAYS araçları düşmemeli", k.containsAll(ToolRouter.ALWAYS))
    }
}
