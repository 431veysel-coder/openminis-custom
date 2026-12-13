package com.openminis.app.agent.team

import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode

/**
 * [2026-12-05] **Hazır ekipler** — kurulum ekranı yerine çalışan bir kadro.
 *
 * ## Neden
 *
 * Ekip bölümü vardı ama **boştu**: kullanıcı yeni ekip açıp üye eklemek, her
 * üyeye rol ve model seçmek zorundaydı. Sonuç: kimse kurmuyordu, özellik
 * görünmez kalıyordu. "Hazır ekip" bunu tersine çeviriyor — uygulamayı açan
 * kullanıcı dolu bir kadro bulur, çalıştırır, sonra düzenler.
 *
 * ## Neden saf ve neden modele bağlı değil
 *
 * Buradaki tek karar "hangi role hangi model" sorusu. Aday listesi dışarıdan
 * gelir ([Candidate]); bu sınıf Android, ağ ya da disk bilmez — böylece kural
 * JVM testinde sınanıyor. `TeamContextBudget`, `TaskQueue` ile aynı kalıp.
 *
 * ## Asıl kural: **çeşitlilik**
 *
 * Bir konseyin değeri, üyelerin **farklı** modeller olmasından gelir. Aynı
 * modeli beş kez koymak beş bağımsız görüş değil, beş kopya üretir — ve bu
 * depoda ölçüldü: yakınsama "herkes aynı şeyi söyledi" diye raporlanıyordu,
 * oysa tek bir model kendisiyle anlaşmıştı. Bu yüzden [build] modelleri
 * **tekrarsız** dağıtır; aday havuzu yetmezse tekrar etmek zorunda kalır ama
 * bunu **açıkça** yazar ([TeamBuild.warnings]).
 *
 * ## Bilinmeyen model uydurulmaz
 *
 * Aday havuzu boşsa üyelerin `modelId`/`providerInstanceId` alanı `null`
 * kalır: üye oturumun modelini devralır. Var olmayan bir model kimliği yazmak,
 * koşuda "model bulunamadı" hatasına dönüşür — kurulum hatası gibi görünen
 * çalışma hatası, en zor ayıklananı.
 */
object TeamPresets {

    // ── Türler ──────────────────────────────────────────────────────────────

    /**
     * [2026-12-13] **Ölçülmüş aile → kademe tablosu.**
     *
     * Anahtar model kimliğinde geçen parçadır (küçük harf). Sıra önemlidir:
     * ilk eşleşen kazanır, o yüzden daha özel parçalar üstte.
     *
     * Dayanak: `docs/ozel/model-secimi.md` — 33 model gerçek istekle yoklandı,
     * adaylar sıralı gecikmeyle ölçüldü.
     */
    private val AILA_KADEME: List<Pair<String, Tier>> = listOf(
        // Derin muhakeme; yavaş ama sentez/eleştiri/son söz için doğru yer.
        "kimi-k3" to Tier.REASONING,
        "kimi-k2" to Tier.REASONING,
        "nemotron-3-ultra" to Tier.REASONING,
        // 1M bağlamlı ana model: uzun belge okuyan roller (mimari, inceleme).
        "deepseek-v4" to Tier.REASONING,
        "gemini-3.8" to Tier.REASONING,
        "gemini-3.7" to Tier.REASONING,
        // Dengeli: hızlı ama "küçük" değil; araştırma/analiz/test.
        "qwen3.8-flash" to Tier.BALANCED,
        "minimax-m3" to Tier.BALANCED,
        "glm-5.3" to Tier.BALANCED,
        "glm-4" to Tier.BALANCED,
        // Gerçekten hızlı olanlar (ölçüldü: 0.7-4.4 s).
        "gemini-3.5-flash-lite" to Tier.FAST,
        "gemini-3.1-flash-lite" to Tier.FAST,
        "laguna-xs" to Tier.FAST,
        "lightning" to Tier.FAST,
        "inkling-2-small" to Tier.FAST,
        "nano-omni" to Tier.FAST,
        "content-safety" to Tier.FAST,
    )

    /**
     * Model gücü kademesi. Rol → kademe eşlemesi [tierFor]'da **tek kaynak**;
     * ekran da bu eşlemeyi okur, böylece "araştırmacı neden zayıf modelde"
     * sorusunun tek cevabı olur.
     */

    enum class Tier(val wire: String) {
        /** Muhakeme: planlama, sentez, hata ayıklama, güvenlik. */
        REASONING("reasoning"),

        /** Dengeli: yazma, inceleme, analiz. */
        BALANCED("balanced"),

        /** Hızlı: rutin toplama, biçimlendirme, doğrulama. */
        FAST("fast"),
    }

    /** Bir kadro yuvası: görünen ad + rol + kademe. */
    data class Slot(val name: String, val role: String, val tier: Tier)

    /**
     * Hazır bir ekip tanımı. [id] kararlı: tohumlama aynı ekibi iki kez
     * yazmasın diye dosya adı olarak da kullanılır.
     */
    data class Preset(
        val id: String,
        val name: String,
        val purpose: String,
        val mode: TeamMode,
        val orchestratorTier: Tier,
        val waveSize: Int?,
        val slots: List<Slot>,
    )

    /** Model adayı: gerçekten kullanılabilir bir (sağlayıcı, model) çifti. */
    data class Candidate(val providerInstanceId: String, val modelId: String)

    // ── Katalog ─────────────────────────────────────────────────────────────

    val all: List<Preset> = listOf(
        Preset(
            id = "urun",
            name = "Ürün Ekibi",
            purpose = "Bir özelliği tasarla, yaz, test et, yayınla. Varsayılan ekip.",
            mode = TeamMode.HANDOFF,
            orchestratorTier = Tier.REASONING,
            waveSize = 3,
            slots = listOf(
                Slot("Ürün", "product", Tier.REASONING),
                Slot("Mühendis", "engineer", Tier.REASONING),
                Slot("Testçi", "tester", Tier.BALANCED),
                Slot("Eleştirmen", "critic", Tier.REASONING),
                Slot("Dokümantasyon", "documenter", Tier.FAST),
            ),
        ),
        Preset(
            id = "arastirma",
            name = "Araştırma Masası",
            purpose = "Bir soruyu kaynaklarla araştır, doğrula, tek özete indir.",
            mode = TeamMode.COUNCIL,
            orchestratorTier = Tier.REASONING,
            waveSize = 4,
            slots = listOf(
                Slot("Araştırmacı", "researcher", Tier.BALANCED),
                Slot("Araştırmacı 2", "researcher", Tier.FAST),
                Slot("Doğrulayıcı", "fact_checker", Tier.REASONING),
                Slot("Sentezci", "synthesizer", Tier.REASONING),
                Slot("Eleştirmen", "critic", Tier.BALANCED),
            ),
        ),
        Preset(
            id = "surum",
            name = "Sürüm Ekibi",
            purpose = "Değişikliği denetle, güvenlik ve performansı ölç, yayına hazırla.",
            mode = TeamMode.HANDOFF,
            orchestratorTier = Tier.REASONING,
            waveSize = 3,
            slots = listOf(
                Slot("Gözden geçiren", "reviewer", Tier.REASONING),
                Slot("Güvenlik", "security", Tier.REASONING),
                Slot("Hata ayıklayıcı", "debugger", Tier.BALANCED),
                Slot("Analist", "analyst", Tier.BALANCED),
                Slot("Editör", "editor", Tier.FAST),
            ),
        ),
    )

    fun byId(id: String): Preset? = all.firstOrNull { it.id.equals(id.trim(), ignoreCase = true) }

    /**
     * Rol → kademe. **Tek kaynak**: ekran, tohumlama ve test aynı eşlemeyi okur.
     *
     * Gerekçe kısa: karar/denetim rolleri muhakeme ister (yanlış bir "tamam"
     * pahalıdır), biçimlendirme/özet rolleri hızlı modelde yeter. Eşlemede
     * olmayan rol `BALANCED` alır — uydurma, ama en az zararlı varsayılan.
     */
    fun tierFor(role: String): Tier = when (role.trim().lowercase()) {
        "product", "critic", "fact_checker", "synthesizer", "security",
        "privacy", "reviewer", "debugger", "engineer", "architect",
        -> Tier.REASONING

        "tester", "researcher", "analyst", "data_engineer", "ux_designer",
        "accessibility",
        -> Tier.BALANCED

        "documenter", "editor", "formatter", "summarizer",
        -> Tier.FAST

        else -> Tier.BALANCED
    }

    // ── Model seçimi ────────────────────────────────────────────────────────

    /**
     * Model kimliğinden kademe ipucu. **Yalnız ad**: bir modelin gerçek
     * yeteneğini adından ölçmek mümkün değil, ama adlar aile/segment taşır
     * (`-pro`, `-flash`, `-mini`).
     *
     * Bilinmeyen ad → [Tier.BALANCED]. "Bilmiyorum"u "en güçlü" saymak,
     * güçlü sanılan zayıf modeli baş role koymak olurdu.
     */
    fun inferTier(modelId: String): Tier {
        // [2026-12-13] **Aile tablosu ÖNCE, ad heuristiği sonra.**
        //
        // Ölçülen arıza (33 modelin hepsine gerçek istek atıldı):
        // ad heuristiği `flash` görünce FAST diyordu; oysa DeepSeek V4.1 Flash,
        // GLM 5.3 Flash, Qwen3.8 Flash ve Minimax M3.1 Flash **15-45 s**
        // sürüyor — "hızlı" değiller, sadece adlarında flash var. Sonuç: 16
        // çalışan modelin **9'u** yanlış kademeye düştü ve eleştirmen/sentezci/
        // güvenlik/mimar/hata-ayıklayıcı rollerinin hepsi tek sağlayıcıya
        // (NVIDIA NIM 1) gitti. Yani "çeşitlilik" görünen bir yanılsamaydı.
        //
        // Bu tablo ölçümle yazılır: yeni model eklenince bir satır eklenir.
        // Satır yoksa eski heuristiğe düşer (davranış bozulmaz, sadece iyileşmez).
        val id = modelId.lowercase()
        // `List`'te `.entries` YOKTUR (o `Map` özelliği). İlk sürümde yazdım,
        // CI yakaladı: "Unresolved reference 'entries'". Doğrusu doğrudan demo.
        AILA_KADEME.firstOrNull { (parca, _) -> parca in id }?.let { return it.second }

        val strong = listOf("opus", "-pro", "gpt-5", "o3", "o4", "-max", "ultra", "r1", "reason")
        val fast = listOf("mini", "lite", "nano", "turbo", "small", "haiku", "-air")
        return when {
            strong.any { id.contains(it) } -> Tier.REASONING
            fast.any { id.contains(it) } -> Tier.FAST
            // Çıplak `flash` artık FAST değil: ölçüm gösterdi ki sağlayıcıya
            // göre 0.7 s de olabilir 45 s de. Karar [AILA_KADEME]'ye bırakılır.
            else -> Tier.BALANCED
        }
    }

    /**
     * Aday havuzundan bir model seçer.
     *
     * Sıra: istenen kademe → komşu kademe (REASONING↔BALANCED↔FAST) →
     * [exclude] dışındaki ilk aday (tekrar etmemek, kademeden önemli) →
     * son çare [exclude]'u yok say (hiç model yoksa model boş kalmasın).
     */
    fun pick(candidates: List<Candidate>, tier: Tier, exclude: Set<String>): Candidate? {
        if (candidates.isEmpty()) return null
        val order = when (tier) {
            Tier.REASONING -> listOf(Tier.REASONING, Tier.BALANCED, Tier.FAST)
            Tier.BALANCED -> listOf(Tier.BALANCED, Tier.REASONING, Tier.FAST)
            Tier.FAST -> listOf(Tier.FAST, Tier.BALANCED, Tier.REASONING)
        }
        order.forEach { t ->
            candidates.firstOrNull { inferTier(it.modelId) == t && it.modelId !in exclude }?.let { return it }
        }
        candidates.firstOrNull { it.modelId !in exclude }?.let { return it }
        return candidates.firstOrNull()
    }

    // ── Kurulum ─────────────────────────────────────────────────────────────

    /**
     * Hazır ekibi somut bir [Team]'e çevirir.
     *
     * [teamId] dışarıdan: çağıran kimlik üretir (UUID), böylece bu sınıf
     * rastgelelik bilmez ve test deterministik olur.
     *
     * [candidates] gerçekten kullanılabilir modeller (eksik/silinmiş olanlar
     * dışarıda bırakılmış olmalı — bu sınıf `missing` bayrağını bilmez).
     */
    fun build(preset: Preset, teamId: String, candidates: List<Candidate>): TeamBuild {
        val warnings = ArrayList<String>()
        if (candidates.isEmpty()) {
            warnings += "Kullanılabilir model bulunamadı: üyeler oturumun modelini devralır. " +
                "Sağlayıcı ekleyip model listesini tazeleyince ekip kendi modelleriyle koşar."
        }

        val used = LinkedHashSet<String>()
        val orchestrator = pick(candidates, preset.orchestratorTier, emptySet())?.also { used += it.modelId }

        // Aynı ad iki kez geçebilir ("Araştırmacı", "Araştırmacı 2") ama tam
        // aynı ad olamaz: karne ve görev kayıtları üyeyi ADA göre eşliyor.
        val names = HashSet<String>()
        val members = preset.slots.map { slot ->
            var name = slot.name
            var n = 2
            while (!names.add(name)) {
                name = slot.name + " " + n
                n++
            }
            val pick = pick(candidates, slot.tier, used)
            val chosen = pick ?: orchestrator
            if (chosen != null) used += chosen.modelId
            TeamMember(
                name = name,
                role = slot.role,
                providerInstanceId = chosen?.providerInstanceId,
                modelId = chosen?.modelId,
            )
        }

        val distinctModels = members.mapNotNull { it.modelId }.distinct().size
        val assignedMembers = members.count { it.modelId != null }
        if (assignedMembers > 0 && distinctModels < assignedMembers) {
            warnings += "Modeller tekrar ediyor ($distinctModels farklı model, $assignedMembers üye): " +
                "havuz küçük. Konsey değeri model çeşitliliğinden gelir; farklı sağlayıcı eklemek " +
                "aynı görüşün beş kopyasını almaktan iyidir."
        }

        val team = Team(
            id = teamId,
            name = preset.name,
            orchestratorProviderInstanceId = orchestrator?.providerInstanceId,
            orchestratorModelId = orchestrator?.modelId,
            members = members,
            mode = preset.mode,
            waveSize = preset.waveSize,
            // Dil: cihaz dili. Rapor beş dilde yazılırsa okunmaz — ekip
            // özelliği, tek dil.
            language = "tr",
            rules = listOf(
                "Cevaplar Türkçe ve kısa; kanıtsız iddia yok.",
                "Bir iş 'bitti' deniyorsa yanında kanıtı (dosya, komut çıktısı, test) olur.",
                "Bilmediğini söyle; tahmini kanıt gibi sunma.",
            ),
        )
        return TeamBuild(team, warnings)
    }

    /** Tohumlama için: bu ekip zaten var mı (adıyla). Ada göre çünkü kimlik UUID. */
    fun isSeeded(existing: List<Team>, preset: Preset): Boolean =
        existing.any { it.name.equals(preset.name, ignoreCase = true) }
}
