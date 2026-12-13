package com.openminis.app.agent.team

import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.provider.ModelHealth
import com.openminis.app.provider.ModelHealthProbe

/**
 * [2026-12-12] **Model envanteri — "hangi model gerçekten cevap veriyor".**
 *
 * ## Kullanıcının istediği
 *
 * *"Sağlayıcılar içinde kullanabileceğimiz tüm modelleri listeleyen görünen bir
 * bölüm olacak; bu bölüme göre ekip üyelerine dağıtım yapılabilecek. Her
 * sağlayıcıda 10/30/200 model var ama hepsi çalışmıyor — bazı ücretli, bazı
 * kredili, bazı ücretsiz. Hangi modellerin cevap verdiğini anlayabilmemiz ve
 * cevap verenlerin ekip bölümünde **tek bir liste** halinde, **karışmadan**
 * görülmesi. Aynı URL aynı sağlayıcı ama farklı anahtar farklı limit demek —
 * yedeklerimiz var, bunları kullanmaktan çekinmeyeceğiz."*
 *
 * ## Neden bu dosya var (çakışma taraması)
 *
 * Ölçüm: `ModelHealthProbe` zaten yoklama yapıyor (katalog turu + 1 token'lık
 * kanıt), `ModelHealth.classify` yedi durumu ayırıyor, `ModelHealthScreen` bunu
 * sağlayıcı bazında gösteriyor. **Eksik olan tek şey ekip tarafıydı**: ekip
 * üyesine model atarken hangi modelin yaşadığı bilinmiyordu ve envanter
 * `Ekipler` ekranında yoktu.
 *
 * Bu yüzden burada **yeni ağ çağrısı yok**: yalnız `ModelHealthProbe.load`
 * kayıtlarını okuyup gruplayan, saf ve test edilebilir bir katman var.
 *
 * ## Yedek sağlayıcı: kimlik neden `entryId`, URL değil
 *
 * `ModelHealthProbe.Record.entryId` = `<providerInstanceId>/<modelId>`. Aynı
 * sunucuya iki farklı anahtarla bağlanan iki sağlayıcı **farklı instanceId**
 * taşır → farklı `entryId` → ayrı satır. Bu tam olarak istenen davranış:
 * "aynı URL, farklı anahtar = farklı limit". URL'e göre gruplayan bir kod
 * bunları birleştirir ve yedek sağlayıcının canlılığını ana sağlayıcının
 * kaydıyla ezerdi.
 */
object ModelInventory {

    /** Ekip atamasında kullanılabilir mi? */
    enum class Usability(val label: String) {
        /** 200 döndü — bugün kullanılabilir. */
        READY("hazır"),

        /** 429 — model yaşıyor, kota dolu. Yedek olarak değerli. */
        THROTTLED("kota dolu"),

        /** 5xx — geçici. Yeniden denenebilir. */
        FLAKY("geçici hata"),

        /** 401/403 — anahtar geçersiz: model ölü değil, erişim yok. */
        NO_ACCESS("erişim yok"),

        /** 404/410 veya katalogda yok — yayından kalkmış. */
        DEAD("yok"),

        /** Zaman aşımı. */
        TIMEOUT("zaman aşımı"),

        /** Hiç yoklanmadı, ya da 400/422 (istek biçimi hatası). */
        UNKNOWN("ölçülmedi"),
    }

    data class Row(
        /** `<providerInstanceId>/<modelId>` — tekil kimlik. */
        val entryId: String,
        val providerInstanceId: String,
        val providerLabel: String,
        val modelId: String,
        val displayName: String,
        val usability: Usability,
        val status: Int?,
        val atMs: Long,
        val note: String,
    )

    /**
     * [2026-12-13] **Rol için beklenen süre.**
     *
     * Ölçüm: aynı gerçek görevde modeller arasında **63 kat** fark var
     * (gemini-3.5-flash-lite 1.1 s ↔ qwen3.8-flash-next 69.6 s). Bu yüzden
     * "hangi model" sorusu bir hız sorusudur ve süre tahmini **kullanıcıya
     * görünmeli** — aksi hâlde yavaş modeli seçip "neden 70 s bekledim"
     * diye sorulur.
     *
     * Hesap `ContextBudget`'ta (ölçülmüş katsayılar); burada yalnız sunum.
     */
    /**
     * [2026-12-13] Modelin **kendi** sınırları — okuma/yazma tavanı.
     *
     * Uydurma bütçe yok: değer `LLMModel`den gelir. Bilinmiyorsa "bilinmiyor"
     * der, `0` yazmaz (`ModelLimits.describe`).
     */
    fun limitsOf(model: com.openminis.app.data.model.LLMModel, providerType: String? = null): String =
        com.openminis.app.agent.ModelLimits.of(model, providerType).describe()

    fun expectedFor(tier: TeamPresets.Tier, inputTokens: Int = 8_000): String {
        // Rol kademesi çıktı uzunluğunu belirler: muhakeme uzun yazar.
        val cikti = when (tier) {
            TeamPresets.Tier.REASONING -> 800
            TeamPresets.Tier.BALANCED -> 400
            TeamPresets.Tier.FAST -> 200
        }
        return com.openminis.app.agent.ContextBudget.describe(inputTokens, cikti)
    }

    data class Group(
        val providerInstanceId: String,
        val providerLabel: String,
        /** Sağlayıcıda kaç model var (yoklanmış + yoklanmamış). */
        val total: Int,
        val rows: List<Row>,
        val readyCount: Int,
    )

    /**
     * `ProviderConfig` + sağlık kayıtlarından gruplu envanter.
     *
     * Sıra: **hazır modeli olan sağlayıcı önce**, sonra toplam model sayısı.
     * Sağlayıcı içinde: hazır → kota dolu → geçici → ölçülmedi → erişim yok → yok.
     * Bu sıra "önce çalışanı göster" kuralıdır; alfabetik sıra kullanıcıya
     * ölü modeli ilk gösterirdi.
     */
    fun build(
        config: ProviderConfig?,
        health: Map<String, ModelHealthProbe.Record>,
    ): List<Group> {
        if (config == null) return emptyList()
        // `label` zorunlu (String, null değil) — uydurma fallback yok.
        val etiket = config.instances.associate { it.id to it.label.ifBlank { "sağlayıcı" } }
        val gruplar = LinkedHashMap<String, MutableList<Row>>()

        config.modelEntries.forEach { e ->
            val instanceId = e.providerInstanceId
            val rec = health[e.id]
            val row = Row(
                entryId = e.id,
                providerInstanceId = instanceId,
                providerLabel = etiket[instanceId] ?: "sağlayıcı",
                modelId = e.baseModel.id,
                displayName = e.baseModel.id,
                usability = usabilityOf(rec),
                status = rec?.status,
                atMs = rec?.atMs ?: 0L,
                note = rec?.note.orEmpty(),
            )
            gruplar.getOrPut(instanceId) { mutableListOf() }.add(row)
        }

        return gruplar.map { (id, rows) ->
            val sirali = rows.sortedWith(compareBy({ it.usability.ordinal }, { it.displayName }))
            Group(
                providerInstanceId = id,
                providerLabel = sirali.firstOrNull()?.providerLabel ?: "sağlayıcı",
                total = rows.size,
                rows = sirali,
                readyCount = rows.count { it.usability == Usability.READY },
            )
        }.sortedWith(compareByDescending<Group> { it.readyCount }.thenByDescending { it.total })
    }

    /** Ekip atamasına girebilecekler: yalnız hazır ve kota dolu. */
    fun assignable(groups: List<Group>): List<Row> =
        groups.flatMap { it.rows }
            .filter { it.usability == Usability.READY || it.usability == Usability.THROTTLED }

    /**
     * `TeamPresets.Candidate` uyumlu havuz — mevcut atama mantığına doğrudan
     * beslenir. Tercih sırası: hazır önce, aynı sağlayıcıdan çok model
     * seçmemek için tekil model kimliği.
     */
    fun candidates(groups: List<Group>): List<TeamPresets.Candidate> {
        val gorulen = HashSet<String>()
        return assignable(groups)
            .sortedBy { it.usability.ordinal }
            .mapNotNull { r ->
                // Aynı model birden çok sağlayıcıda olabilir; ilk (hazır) yeter.
                if (!gorulen.add(r.modelId)) null
                else TeamPresets.Candidate(r.providerInstanceId, r.modelId)
            }
    }

    fun usabilityOf(rec: ModelHealthProbe.Record?): Usability {
        if (rec == null) return Usability.UNKNOWN
        return when (rec.toHealth()) {
            ModelHealth.Health.ALIVE -> Usability.READY
            ModelHealth.Health.RATE_LIMITED -> Usability.THROTTLED
            ModelHealth.Health.TRANSIENT -> Usability.FLAKY
            ModelHealth.Health.UNAUTHORIZED -> Usability.NO_ACCESS
            ModelHealth.Health.GONE -> Usability.DEAD
            ModelHealth.Health.TIMEOUT -> Usability.TIMEOUT
            ModelHealth.Health.UNPROBED -> Usability.UNKNOWN
        }
    }

    /** Tek satır özet — ekranın üstünde ve loglarda. */
    fun summary(groups: List<Group>): String {
        val toplam = groups.sumOf { it.total }
        val hazir = groups.sumOf { it.readyCount }
        val olculen = groups.sumOf { g -> g.rows.count { it.usability != Usability.UNKNOWN } }
        return "$hazir hazır / $toplam model · ${groups.size} sağlayıcı · $olculen yoklandı"
    }
}
