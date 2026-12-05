package com.openminis.app.agent.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [2026-12-05] Hazır ekipler — 14 vaka.
 *
 * Sabitlenen tek cümle: **hazır ekip, uydurma model kimliği yazmaz ve
 * modelleri tekrarsız dağıtır.** Kalan her şey bunun etrafında.
 */
class TeamPresetsTest {

    private fun cand(id: String) = TeamPresets.Candidate("prov-1", id)

    private val pool = listOf(
        cand("claude-opus-4-8"),
        cand("gpt-5.3-codex"),
        cand("deepseek-v4.1-flash"),
        cand("qwen3.8-flash-next"),
        cand("glm-5.3"),
    )

    // ── Kademe ──────────────────────────────────────────────────────────────

    @Test
    fun `kademe addan cikarilir`() {
        assertEquals(TeamPresets.Tier.REASONING, TeamPresets.inferTier("claude-opus-4-8"))
        assertEquals(TeamPresets.Tier.FAST, TeamPresets.inferTier("deepseek-v4.1-flash"))
        assertEquals(TeamPresets.Tier.BALANCED, TeamPresets.inferTier("glm-5.3"))
    }

    @Test
    fun `bilinmeyen ad en guclu sayilmaz`() {
        // "Bilmiyorum"u REASONING saymak, zayıf bir modeli baş role koymak olurdu.
        assertEquals(TeamPresets.Tier.BALANCED, TeamPresets.inferTier("bilinmeyen-model-x"))
    }

    @Test
    fun `rol kademesi tek kaynaktan gelir`() {
        assertEquals(TeamPresets.Tier.REASONING, TeamPresets.tierFor("engineer"))
        assertEquals(TeamPresets.Tier.BALANCED, TeamPresets.tierFor("tester"))
        assertEquals(TeamPresets.Tier.FAST, TeamPresets.tierFor("documenter"))
        // Tanınmayan rol: en az zararlı varsayılan.
        assertEquals(TeamPresets.Tier.BALANCED, TeamPresets.tierFor("uzay_pilotu"))
    }

    @Test
    fun `rol anahtari buyuk harf ve boslukla da eslesir`() {
        assertEquals(TeamPresets.Tier.REASONING, TeamPresets.tierFor("  Engineer "))
    }

    // ── Seçim ───────────────────────────────────────────────────────────────

    @Test
    fun `istenen kademe varsa o secilir`() {
        val p = TeamPresets.pick(pool, TeamPresets.Tier.FAST, emptySet())
        assertEquals(TeamPresets.Tier.FAST, TeamPresets.inferTier(p!!.modelId))
    }

    @Test
    fun `kademe tukendiyse komsu kademe`() {
        val onlyStrong = listOf(cand("claude-opus-4-8"))
        val p = TeamPresets.pick(onlyStrong, TeamPresets.Tier.FAST, emptySet())
        assertEquals("claude-opus-4-8", p!!.modelId)
    }

    @Test
    fun `kullanilmis model tekrar secilmez`() {
        val used = setOf("deepseek-v4.1-flash", "qwen3.8-flash-next")
        val p = TeamPresets.pick(pool, TeamPresets.Tier.FAST, used)
        assertFalse("tükenmiş kademede bile kullanılmış model seçilmemeli", p!!.modelId in used)
    }

    @Test
    fun `hic aday yoksa null`() {
        assertNull(TeamPresets.pick(emptyList(), TeamPresets.Tier.BALANCED, emptySet()))
    }

    // ── Kurulum ─────────────────────────────────────────────────────────────

    @Test
    fun `her hazir ekip kurulabilir`() {
        TeamPresets.all.forEach { preset ->
            val (team, _) = TeamPresets.build(preset, "id-" + preset.id, pool)
            assertEquals(preset.slots.size, team.members.size)
            assertEquals(preset.name, team.name)
            assertTrue("baş role sahip olmalı", team.orchestratorModelId != null)
        }
    }

    @Test
    fun `modeller tekrarsiz dagitilir`() {
        val (team, warnings) = TeamPresets.build(TeamPresets.all.first(), "x", pool)
        val models = team.members.mapNotNull { it.modelId }
        assertEquals("5 aday, 5 üye: hepsi farklı olmalı", models.size, models.distinct().size)
        assertTrue(warnings.isEmpty())
    }

    @Test
    fun `kucuk havuzda tekrar eder ama uyarir`() {
        val (team, warnings) = TeamPresets.build(TeamPresets.all.first(), "x", listOf(cand("glm-5.3")))
        assertTrue(team.members.all { it.modelId == "glm-5.3" })
        assertTrue("tekrar açıkça söylenmeli", warnings.any { it.contains("tekrar") })
    }

    @Test
    fun `bos havuzda uydurma model yazilmaz`() {
        val (team, warnings) = TeamPresets.build(TeamPresets.all.first(), "x", emptyList())
        assertNull(team.orchestratorModelId)
        assertTrue(team.members.all { it.modelId == null && it.providerInstanceId == null })
        assertTrue("sebep yazılmalı", warnings.any { it.contains("model bulunamadı") })
    }

    @Test
    fun `ayni ad iki kez kullanilmaz`() {
        // Karne ve görev kayıtları üyeyi ADA göre eşliyor: iki "Araştırmacı"
        // aynı satıra düşer ve puanlar karışır.
        val arastirma = TeamPresets.byId("arastirma")!!
        val (team, _) = TeamPresets.build(arastirma, "x", pool)
        val names = team.members.map { it.name }
        assertEquals(names.size, names.distinct().size)
    }

    @Test
    fun `ekip tek dili ve kurallari tasir`() {
        val (team, _) = TeamPresets.build(TeamPresets.all.first(), "x", pool)
        assertEquals("tr", team.language)
        assertTrue(team.rules.any { it.contains("kanıt") })
        assertNotNull(team.waveSize)
    }

    @Test
    fun `tohumlama var olan ekibe dokunmaz`() {
        val preset = TeamPresets.all.first()
        val (team, _) = TeamPresets.build(preset, "x", pool)
        assertTrue(TeamPresets.isSeeded(listOf(team), preset))
        assertTrue(TeamPresets.isSeeded(listOf(team.copy(name = preset.name.uppercase())), preset))
        assertFalse(TeamPresets.isSeeded(listOf(team.copy(name = "Başka Ekip")), preset))
    }
}
