package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F7 · 2026-11-30] Sürü planlayıcısı.
 *
 * Planın kabul ölçütleri: (1) depth 2'de `delegate_task` görünmez, depth 1'de
 * görünür; (2) 12 işçilik sürüde rapor ≤ 300 bayt; (3) 13. işçi **reddedilir**
 * ve neden yazar; (4) çakışan görev uyarılır.
 */
class SwarmPlannerTest {

    private fun tasks(n: Int) = (1..n).map { "görev $it" }

    @Test
    fun bos_gorev_suru_acmaz() {
        val t = SwarmPlanner.plan(emptyList())
        assertEquals(0, t.workers)
        assertFalse(t.ok)
        assertTrue(t.warnings.single().contains("görev yok"))
        // Kök yine var: ağaç boş olamaz, yoksa "kök kim" sorusu cevapsız kalır.
        assertEquals(1, t.nodes.size)
        assertEquals(0, t.nodes.single().depth)
    }

    @Test
    fun dort_gorev_bir_lider_dort_isc() {
        val t = SwarmPlanner.plan(tasks(4))
        assertEquals(1, t.leaders)
        assertEquals(4, t.workers)
        assertEquals(6, t.nodes.size)   // ROOT + L1 + 4 işçi
        assertTrue(t.ok)
        // Her işçi lidere bağlı, lider köke.
        t.nodes.filter { it.depth == 2 }.forEach { assertEquals("L1", it.parentId) }
        assertEquals("ROOT", t.nodes.first { it.depth == 1 }.parentId)
    }

    @Test
    fun derinlik_2_ve_3_yok() {
        val t = SwarmPlanner.plan(tasks(12))
        assertEquals(2, t.nodes.maxOf { it.depth })
        // Hiçbir düğüm kendi kendinin ebeveyni değil ve zincir kopuk değil.
        val ids = t.nodes.map { it.id }.toSet()
        t.nodes.filter { it.parentId.isNotEmpty() }.forEach { assertTrue(it.parentId in ids) }
    }

    @Test
    fun on_iki_isc_icin_uc_lider() {
        val t = SwarmPlanner.plan(tasks(12))
        assertEquals(12, t.workers)
        assertEquals(3, t.leaders)
        // 3 lider × 4 işçi
        assertEquals(4, t.nodes.count { it.parentId == "L1" && it.depth == 2 })
        assertEquals(4, t.nodes.count { it.parentId == "L2" && it.depth == 2 })
        assertEquals(4, t.nodes.count { it.parentId == "L3" && it.depth == 2 })
    }

    @Test
    fun on_ucuncu_isc_REDDEDILIR_ve_sebebi_yazar() {
        val t = SwarmPlanner.plan(tasks(13))
        assertEquals("tavan 12'yi aşan işçi açılmaz", 12, t.workers)
        assertFalse("plan reddedildi olarak işaretlenmeli", t.ok)
        val ret = t.warnings.first { it.startsWith("RET") }
        assertTrue(ret.contains("13"))
        assertTrue(ret.contains("12"))
    }

    @Test
    fun isci_sayisi_gorevden_bagimsiz_verilebilir() {
        val t = SwarmPlanner.plan(tasks(10), workerCount = 3)
        assertEquals(3, t.workers)
        // ROOT + 1 lider (3 işçi → tek lider) + 3 işçi = 5
        assertEquals(5, t.nodes.size)
    }

    @Test
    fun cakisan_baslik_uyarilir_ama_plan_yine_kurulur() {
        val t = SwarmPlanner.plan(listOf("derleme", "Derleme", "test"))
        assertTrue("plan kurulur", t.nodes.size > 1)
        assertTrue("uyarı verilir", t.warnings.any { it.contains("derleme") })
        // Çakışma uyarısı RET değil: plan geçerli.
        assertTrue(t.ok)
    }

    @Test
    fun bos_basliklar_atilir() {
        val t = SwarmPlanner.plan(listOf("  ", "", "gerçek iş"))
        assertEquals(1, t.workers)
    }

    @Test
    fun rapor_300_bayti_asmaz_ve_utf8_bolunmez() {
        val long = "şğüıöç".repeat(200)
        val trimmed = SwarmPlanner.trimReport(long)
        val bytes = trimmed.toByteArray(Charsets.UTF_8).size
        assertTrue("300 bayt sınırı: $bytes", bytes <= SwarmPlanner.MAX_REPORT_BYTES)
        assertTrue(trimmed.endsWith("…"))
        // UTF-8 ortasından kesilmiş bir karakter '�' üretir; olmamalı.
        assertFalse("karakter bölünmüş", trimmed.contains('\uFFFD'))
    }

    @Test
    fun kisa_rapor_dokunulmaz() {
        val short = "bitti: 3 dosya, 2 test"
        assertEquals(short, SwarmPlanner.trimReport(short))
        assertFalse(SwarmPlanner.trimReport(short).endsWith("…"))
    }

    @Test
    fun delegate_task_derinlik_kurali() {
        assertTrue("depth 0 delegasyon verebilir", SwarmPlanner.canDelegate(0))
        assertTrue("depth 1 delegasyon verebilir", SwarmPlanner.canDelegate(1))
        assertFalse("depth 2 delegasyon VEREMEZ", SwarmPlanner.canDelegate(2))
        assertFalse(SwarmPlanner.canDelegate(3))
        assertTrue(SwarmPlanner.delegateRefusal(2).contains("depth 2"))
    }
}
