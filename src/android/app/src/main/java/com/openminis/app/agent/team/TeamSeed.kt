package com.openminis.app.agent.team

import android.content.Context
import com.openminis.app.data.model.ProviderConfig
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamStore
import com.openminis.app.logging.AppLogger
import java.util.UUID

/**
 * [2026-12-05] **Hazır ekiplerin tohumlanması.**
 *
 * ## Ne zaman
 *
 * Kullanıcı ekip ekranını ilk açtığında, **hiç ekip yoksa**. Var olan bir
 * ekibe dokunulmaz: kullanıcının kadrosunu "hazır ekip" ile ezmek, ayarlarını
 * kaybetmek demektir.
 *
 * ## Neden her açılışta değil, yalnız boşken
 *
 * Kullanıcı "Ürün Ekibi"ni sildiyse, geri gelmesi bir hatadır. Bu yüzden karar
 * "liste boş mu" sorusuna dayanır, "hazır ekip eksik mi" sorusuna değil.
 *
 * ## Neden model listesi dışarıdan
 *
 * [TeamPresets] saf kalır (test edilebilir). Buradaki tek iş model kataloğunu
 * **gerçekten kullanılabilir** girdilere indirmek: sağlayıcısı silinmiş,
 * listeden düşmüş (`absentSince`) ya da gizlenmiş bir modeli üyeye yazmak,
 * koşuda "model yok" hatası üretir.
 */
object TeamSeed {

    private const val TAG = "TeamSeed"

    /**
     * Model kataloğundan aday listesi.
     *
     * Sıra **katalog sırası**: kullanıcının kendi listelediği düzen korunur,
     * uydurma bir "en iyi model" sıralaması yapılmaz.
     *
     * `missingProvider`: girdinin sağlayıcısı yapılandırmada yoksa atlanır —
     * silinmiş bir sağlayıcının modeli çağrılamaz.
     */
    fun candidates(config: ProviderConfig): List<TeamPresets.Candidate> {
        val liveProviderIds = config.instances.map { it.id }.toSet()
        val seen = HashSet<String>()
        return config.modelEntries
            .asSequence()
            .filter { !it.isHidden }
            .filter { !it.isUnavailableFromProvider }
            .filter { it.providerInstanceId in liveProviderIds }
            .mapNotNull { entry ->
                val modelId = entry.baseModel.id.trim()
                if (modelId.isEmpty()) return@mapNotNull null
                // Aynı model birden çok sağlayıcıda olabilir; ekip için ilk
                // sağlayıcı yeter — ikinci kayıt aynı görüşü tekrar eder.
                if (!seen.add(modelId)) return@mapNotNull null
                TeamPresets.Candidate(entry.providerInstanceId, modelId)
            }
            .toList()
    }

    /**
     * Boşsa hazır ekipleri yazar, sonra güncel listeyi döner.
     *
     * Dönüş: (tüm ekipler, bu çağrıda yazılan ekip adları). İkincisi ekranda
     * "hazır ekipler eklendi" demek için — sessizce kadro belirmesi, kullanıcıya
     * "bunu ben mi kurdum" sorusunu sordurur.
     */
    /**
     * [2026-12-14] **Planlayıcı her zaman kurulu olmalı.**
     *
     * ## Ölçülen arıza
     *
     * Kullanıcı: *"ekipler sayfasında planlayıcı ekibini göremiyorum."*
     * Doğruydu: `seedIfEmpty` yalnız **liste boşsa** çalışıyor ve
     * `TeamPresets.all` içinde Planlayıcı **yok**. Kullanıcının ekipleri
     * kurulduğu için tohumlama hiç koşmadı ve Planlayıcı hiç oluşmadı.
     *
     * ## Neden bu bir hata sınıfı
     *
     * Planlayıcı **opsiyonel bir ekip değil**: işi bölen ve dağıtan katman.
     * Yoksa kullanıcı işi elle bölmek zorunda kalır ve `TeamRework` (lider
     * incelemesi), `OrgRoutes` (güzergâh) gibi çekirdeklerin **çağıranı olmaz**
     * — "üreten var, kullanan yok" (`olu-cekirdek` kapısı).
     *
     * ## Neden isimle arıyoruz
     *
     * Kimlik her kurulumda farklı (`UUID`). Aynı adı taşıyan ekip varsa
     * ikinci kez kurmuyoruz — kullanıcı kadrosunu düzenlediyse üzerine yazmak
     * onun işini silmek olurdu.
     */
    fun ensurePlanner(context: Context, config: ProviderConfig?): Team? {
        val mevcut = runCatching { TeamStore.list(context) }.getOrDefault(emptyList())
        if (mevcut.any { it.name == PLANLAYICI_ADI }) return null

        val cands = config?.let { candidates(it) }.orEmpty()
        val built = PlanlayiciOrg.build(PLANLAYICI_ADI)
        built.warnings.forEach { AppLogger.info(TAG, "[planlayici] $it") }

        // Model ataması: kademe eşlemesi `TeamPresets`'te tek kaynak. Atanamayan
        // üye oturumun modelini devralır — uydurma kimlik yazılmaz.
        // [2026-12-15] ÖLÇÜLEN KUSUR: `pick(cands, kademe, emptySet())` —
        // exclude hep boştu, yani her üye **aynı** modeli alıyordu. 8 üyeli
        // takımda 8 eş model = tek modelin kotası kadar kota.
        // Artık `ModelDispatch.distribute` paylaştırır: her üye farklı model,
        // havuz bitince baştan (3 model, 8 üye → 3+3+2).
        var atanan = 0
        val koltuklar = cands.map {
            com.openminis.app.agent.team.ModelDispatch.Seat(
                providerInstanceId = it.providerInstanceId,
                accountKey = it.providerInstanceId,
                modelId = it.modelId,
            )
        }
        val dagitim = com.openminis.app.agent.team.ModelDispatch.distribute(
            koltuklar,
            built.team.members.size,
            inUse = com.openminis.app.agent.team.ModelDispatch.Ledger.inUse(),
        )
        val uyeler = built.team.members.mapIndexed { i, m ->
            val secim = dagitim[i]
            if (secim != null) {
                atanan++
                m.copy(providerInstanceId = secim.providerInstanceId, modelId = secim.modelId)
            } else m
        }
        val kayit = runCatching {
            TeamStore.save(context, built.team.copy(members = uyeler))
        }.getOrNull()
        if (kayit != null) {
            AppLogger.info(
                TAG,
                "[planlayici] kuruldu: ${uyeler.size} üye, $atanan model atandı",
            )
        }
        return kayit
    }

    /** Planlayıcı ekibinin sabit adı — kimlik UUID, ad kararlı. */
    const val PLANLAYICI_ADI: String = "Planlayıcı"

    fun seedIfEmpty(context: Context, config: ProviderConfig?): Pair<List<Team>, List<String>> {
        val existing = TeamStore.list(context)
        if (existing.isNotEmpty()) return existing to emptyList()

        val cands = config?.let { candidates(it) }.orEmpty()
        val written = ArrayList<String>()
        val teams = ArrayList<Team>()
        TeamPresets.all.forEach { preset ->
            val (team, warnings) = TeamPresets.build(preset, UUID.randomUUID().toString(), cands)
            warnings.forEach { AppLogger.info(TAG, "[tohum] ${preset.name}: $it") }
            val saved = runCatching { TeamStore.save(context, team) }.getOrNull()
            if (saved != null) {
                teams += saved
                written += saved.name
            }
        }
        if (written.isNotEmpty()) {
            AppLogger.info(TAG, "[tohum] hazır ekipler yazıldı: ${written.joinToString()}")
        }
        return teams to written
    }
}
