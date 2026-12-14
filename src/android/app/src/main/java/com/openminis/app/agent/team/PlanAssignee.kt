package com.openminis.app.agent.team

/**
 * [2026-12-14] **Plan adı eşleştirme — ad, rol ya da sıra.**
 *
 * ## Ölçülen arıza (kullanıcının sorusu)
 *
 * *"Ekiplere görev verelim"* dedim; ekip **`NO_PLAN`** ile hiç başlamadı:
 * *"The orchestrator produced no plan for this task."*
 *
 * Kök neden ölçüldü: model JSON'u **doğru üretiyordu** (üç modelle test
 * edildi, üçü de geçerli JSON döndü). Ama `assignee` alanına **rol** yazıyordu
 * (`researcher`, `engineer`) ya da harf (`A`, `B`) — üye **adı** değil.
 * Eski parser yalnız ada bakıyordu (`participants.firstOrNull { it == assignee }`)
 * ve hiçbir satır eşleşmeyince plan **boş** kalıyordu. Boş plan = ekip yok.
 *
 * Yani tek bir ad-uyuşmazlığı bütün ekibi öldürüyordu: sessiz, tek noktada,
 * ve sebebi kullanıcıya "orchestrator plan üretmedi" diye görünüyordu — yanlış teşhis.
 *
 * ## Çözüm: dört kademeli eşleştirme
 *
 * 1. **Tam ad** — en güvenli.
 * 2. **Ad içinde geçme** — `"Teknoloji"` → `"Teknoloji Sorumlusu"`.
 * 3. **Rol anahtarı** — `engineer` → rolü `engineer` olan üye. Modelin
 *    "engineer" yazması **doğru**; onu reddetmek kusurlu tasarımdı.
 * 4. **Tek üye varsa** ona ata — belirsizlik yok.
 *
 * **Yapılmayan:** eşleşmeyen satırı "sıradaki üyeye" atamak. Bu uydurma olurdu:
 * modelin kimi kastettiğini bilmeden atama yapmak, "rastgele görev vermek"tir —
 * kullanıcının açıkça yasakladığı şey (`MemberScore.choose` dersi).
 *
 * ## Neden ayrı dosya
 *
 * `TeamLoop` 800+ satır; eşleştirme saf ve test edilebilir bir kural. Yeni
 * sorumluluk = yeni dosya (bu deponun kuralı).
 */
object PlanAssignee {

    /** Eşleştirme için gereken en az üye bilgisi. */
    data class Candidate(val name: String, val role: String = "")

    /** Sonuç: hangi üye + nasıl eşleşti (teşhis için). */
    data class Match(val name: String, val how: String)

    /**
     * `assignee` metnini bir üyeye bağlar. Eşleşme yoksa `null` —
     * **uydurma atama yapılmaz**.
     */
    fun resolve(assignee: String, members: List<Candidate>): Match? {
        val a = assignee.trim()
        if (a.isEmpty() || members.isEmpty()) return null

        // 1) Tam ad
        members.firstOrNull { it.name.equals(a, ignoreCase = true) }
            ?.let { return Match(it.name, "tam-ad") }

        // 2) Ad içinde geçme (kısaltılmış ad) — en az 3 karakter.
        //
        // Neden 3: model bazen sıra harfi yazar (`A`, `B`). Ölçüldü — "A",
        // "Yazılım Mimarı" içinde `a` harfi geçtiği için eşleşiyordu: YANLIŞ
        // atama. Tek harf/iki harf, ad eşleşmesi sayılmaz; belirsizlik
        // eşleşmemekten iyidir (uydurma atama yasak).
        if (a.length >= 3) {
            members.firstOrNull { it.name.isNotBlank() && it.name.contains(a, ignoreCase = true) }
                ?.let { return Match(it.name, "ad-içinde") }
        }

        // 3) Rol anahtarı — modelin "engineer" yazması doğru bir cevaptır.
        members.firstOrNull { it.role.equals(a, ignoreCase = true) }
            ?.let { return Match(it.name, "rol") }
        if (a.length >= 3) {
            members.firstOrNull { it.role.isNotBlank() && it.role.contains(a, ignoreCase = true) }
                ?.let { return Match(it.name, "rol-içinde") }
        }

        // 4) Rolü adına gömülü olabilir ("Yazılım Mimarı" ↔ engineer değil ama
        //    ad içinde geçiyorsa 2. kademe yakalardı). Tek üye varsa belirsizlik yok.
        if (members.size == 1) return Match(members.single().name, "tek-üye")

        return null
    }

    /**
     * Eşleşmeyen satırları raporlar — sessiz yutma yok.
     *
     * `TeamLoop` bu listeyi günlüğe yazmalı; kullanıcı "plan üretilmedi"
     * yerine "3 adım eşleşmedi: researcher, B" görmeli.
     */
    fun unmatched(assignees: List<String>, members: List<Candidate>): List<String> =
        assignees.filter { resolve(it, members) == null }

    /**
     * Plan boş kaldığında **tek üyeye** düşürme kararı.
     *
     * Tek üye varsa plan yine yürüyebilir: o üye bütün adımları alır. Birden
     * çok üye varsa atama belirsizdir — ekip çalıştırılmaz (yanlış atama,
     * hiç atamadan kötüdür).
     */
    fun fallbackSingle(members: List<Candidate>): Candidate? =
        members.singleOrNull()?.takeIf { it.name.isNotBlank() }
}
