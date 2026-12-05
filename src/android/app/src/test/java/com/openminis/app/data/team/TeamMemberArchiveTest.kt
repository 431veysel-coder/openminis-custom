package com.openminis.app.data.team

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [EYS · §22.1] Üye arşivi ve çoğaltma testleri.
 *
 * Neden bu kadar küçük sınıfların testi var: arşiv **koşuya giren kadroyu**
 * değiştiriyor ve çoğaltma **adı** — defter/karne üyeyi ada göre eşliyor. Bu
 * ikisi yanlış olduğunda hata sessizdir: ekip çalışır, sadece bir üye hiç
 * çağrılmaz ya da iki üyenin jetonu tek satırda toplanır.
 */
class TeamMemberArchiveTest {

    private fun member(name: String, archived: Boolean = false) =
        TeamMember(name = name, role = "critic", archived = archived)

    @Test
    fun `arsivli uye kadro disi`() {
        val team = Team(id = "t", name = "Ekip", members = listOf(member("A"), member("B", archived = true)))
        assertEquals(listOf("A"), team.runMembers().map { it.name })
    }

    @Test
    fun `arsivsiz ekip aynen gecer`() {
        val team = Team(id = "t", name = "Ekip", members = listOf(member("A"), member("B")))
        assertEquals(2, team.runMembers().size)
    }

    @Test
    fun `tum uyeler arsivliyse kadro bos`() {
        val team = Team(id = "t", name = "Ekip", members = listOf(member("A", true), member("B", true)))
        assertTrue(team.runMembers().isEmpty())
    }

    @Test
    fun `uye ciftleme ad uretir ve alanlari kopyalar`() {
        val existing = listOf(TeamMember(name = "Ayşe", role = "researcher", modelId = "m1", tools = listOf("shell_execute")))
        val copy = TeamStore.duplicateMember(existing[0], existing)
        assertEquals("Ayşe 2", copy.name)
        assertEquals("researcher", copy.role)
        assertEquals("m1", copy.modelId)
        assertEquals(listOf("shell_execute"), copy.tools)
        assertFalse(copy.archived)
    }

    @Test
    fun `ayni ad iki kez ciftlenirse ucuncu ad`() {
        val existing = listOf(TeamMember(name = "Ayşe"), TeamMember(name = "Ayşe 2"))
        assertEquals("Ayşe 3", TeamStore.duplicateMember(existing[0], existing).name)
    }

    @Test
    fun `arsivli uyeyi ciftlemek onu geri getirir`() {
        val archived = TeamMember(name = "B", archived = true)
        val copy = TeamStore.duplicateMember(archived, listOf(archived))
        assertFalse(copy.archived)
        assertEquals("B 2", copy.name)
    }

    @Test
    fun `bos ad uye olarak adlandirilir`() {
        assertEquals("Üye 2", TeamStore.uniqueMemberName("", emptyList()))
    }

    @Test
    fun `ekip adi cakismaz`() {
        assertEquals("Ekip (kopya)", TeamStore.uniqueName("Ekip (kopya)", listOf("Ekip")))
        assertEquals(
            "Ekip (kopya) 2",
            TeamStore.uniqueName("Ekip (kopya)", listOf("Ekip", "Ekip (kopya)")),
        )
    }

    @Test
    fun `ad uzunlugu kirpilir`() {
        val long = "x".repeat(Team.MAX_NAME_CHARS + 20)
        assertTrue(TeamStore.uniqueMemberName(long, emptyList()).length <= Team.MAX_NAME_CHARS)
    }

    @Test
    fun `arsivli uye json turunda korunur`() {
        // Gerçek kodek turu: alan yazılıp okunmazsa değer her açılışta
        // varsayılana döner ve kimse fark etmez — sessiz hata sınıfı.
        val team = Team(
            id = "t1",
            name = "Ekip",
            members = listOf(
                TeamMember(name = "A", role = "critic", archived = true),
                TeamMember(name = "B", role = "researcher"),
            ),
            rules = listOf("kural"),
            waveSize = 3,
        )
        val back = TeamStore.parse(TeamStore.serialize(team))
        assertTrue(back.members.first { it.name == "A" }.archived)
        assertFalse(back.members.first { it.name == "B" }.archived)
        assertEquals(listOf("kural"), back.rules)
        assertEquals(3, back.waveSize)
        assertEquals(listOf("B"), back.runMembers().map { it.name })
    }
}
