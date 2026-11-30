package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [F7 · 2026-11-30] Derinlik kuralı — **ağacın şekli ile bugün açık olanın
 * ayrıldığı yer**.
 *
 * Neden iki sabit: `MAX_DEPTH = 2` mimari (orkestratör → lider → işçi),
 * `ACTIVE_DEPTH = 1` ise maliyet kararı. İkisini tek sabitte birleştirmek
 * "ağaç 1 seviye" yalanını söylerdi; `ACTIVE_DEPTH`'i unutmak ise ikinci
 * kademeyi habersiz açar ve 4 işçi × 4 torun = 16 eşzamanlı çağrı üretirdi
 * (akış yuvası 6).
 */
class AgentDepthTest {

    @Test
    fun `ust duzey devredebilir`() {
        assertTrue(SwarmPlanner.mayDelegate(0))
    }

    @Test
    fun `cocuk devredebilir - ikinci kademe acildi`() {
        // Kullanıcı kararı (2026-11-30): ACTIVE_DEPTH = 2. Bir lider kendi
        // işçisini açabilir; torun açamaz.
        assertTrue(SwarmPlanner.mayDelegate(1))
    }

    @Test
    fun `torun devredemez - agac iki seviyede biter`() {
        assertFalse(SwarmPlanner.mayDelegate(2))
    }

    @Test
    fun `agac kurali ikinci kademeye izin verir - kapi ayri`() {
        // İkisi ÇELİŞMİYOR: ağaç 2 seviyeyi tanımlar, bugün 2. seviye kapalı.
        assertTrue(SwarmPlanner.canDelegate(1))
        assertEquals(2, SwarmPlanner.MAX_DEPTH)
        assertEquals(2, SwarmPlanner.ACTIVE_DEPTH)
    }

    @Test
    fun `ret metni derinligi ve kapiyi soyler`() {
        val line = SwarmPlanner.delegateRefusal(2)
        assertTrue(line.contains("depth 2"))
        assertTrue(line.contains("${SwarmPlanner.ACTIVE_DEPTH}"))
        // Modelin elindeki tek eylem: yukarı raporla. Metin onu söylemeli.
        assertTrue(line.contains("report upward"))
    }

    @Test
    fun `delege edilebilen derinlikler agac sinirini asmaz`() {
        for (d in 0..4) {
            if (SwarmPlanner.mayDelegate(d)) {
                assertTrue("d=$d agac sinirini asti", SwarmPlanner.canDelegate(d))
            }
        }
    }
}
