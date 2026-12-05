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
