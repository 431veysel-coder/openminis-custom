// ============================================================================
//  OpenMinis City — uygulama giriş noktası (CityApp.build)
//  Kural: şehir oturumu uygulamanın GERÇEK depolarından beslenir; kendi
//  vatandaşını/ekibini uydurmaz. Kalıcılık: city/state.json (motor),
//  city/v5.json (v5 durumu), "city_v5" prefs (ayarlar).
// ============================================================================
package com.openminis.app.city

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

import android.content.Context
import android.content.SharedPreferences
import com.openminis.app.MinisApp
import com.openminis.app.agent.team.TaskStore
import com.openminis.app.agent.team.TeamSeed
import com.openminis.app.data.repository.ProviderRepository
import com.openminis.app.data.team.TeamStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import java.io.File

/** Ayarlar: "city_v5" prefs'inde JSON haritası olarak saklanır (tek kaynak: CityV5). */
class AppSettingsSource(private val prefs: SharedPreferences) {

    fun load(): Map<String, SettingEntry> {
        val raw = prefs.getString(KEY, null) ?: return emptyMap()
        return runCatching<Map<String, SettingEntry>> { cityJson.decodeFromString(serializer, raw) }
            .getOrDefault(emptyMap<String, SettingEntry>())
    }

    fun save(values: Map<String, SettingEntry>) {
        runCatching { prefs.edit().putString(KEY, cityJson.encodeToString(serializer, values)).apply() }
    }

    private companion object {
        const val KEY = "settings"
        val serializer = MapSerializer(String.serializer(), kotlinx.serialization.serializer<SettingEntry>())
    }
}

/** Şehir oturumu: katalog + motor + denetleyici + v5 durumu tek nesnede. */
class CityAppState(
    val catalog: Catalog,
    val engine: CityEngine,
    val controller: CityController,
    val v5: CityV5,
    val scope: CoroutineScope,
    val appTeamCount: Int,
    val appMemberCount: Int,
) {
    /** Model çağrısı köprüsü: uygulamanın CLI istemcisiyle (minis-model-use). */
    val bridge: CityModelBridge by lazy { CityModelBridge(v5, CliModelClient("minis-cli")) }

    fun shutdown() {
        engine.shutdown()
        scope.cancel()
    }
}

object CityApp {
    const val DIR_NAME = "city"
    private const val PREFS = "city_v5"

    /** Gerçek uygulama verisiyle şehir oturumu kurar (ekran bunu bir kez çağırır). */
    fun build(context: Context): CityAppState {
        val app = context.applicationContext
        val base = BuiltinCatalog.builtin()
        // [2026-12-16] Ekip girişi artık Şehir: eski TeamsScreen'in tohumlaması
        // (hazır ekipler + Planlayıcı) burada da çalışır. Çalışmazsa boş
        // kurulumda şehir vatandaşsız açılır — ekran "0 üye" der, sebebi olmaz.
        val seedCfg = (app as? MinisApp)?.providerRepositoryOrNull
            ?.let { runCatching { it.config.value }.getOrNull() }
        runCatching {
            TeamSeed.seedIfEmpty(app, seedCfg)
            TeamSeed.ensurePlanner(app, seedCfg)
        }
        val appTeams = TeamStore.list(app)
        val catalog = AppTeamSource.catalog(base, appTeams)
        val boards = TaskStore.loadAll(app)
        val built = AppTeamSource.buildState(catalog, appTeams, boards)

        val dir = File(app.filesDir, DIR_NAME).apply { mkdirs() }
        val fileStore = FileStateStore(dir)
        val sink = FileEventSink(dir)
        // İlk açılış: gerçek ekiplerden kurulu durum. Sonrası: diskteki durum.
        val store = object : StateStore {
            override suspend fun load(): CityState? = fileStore.load() ?: built
            override suspend fun save(state: CityState) { fileStore.save(state) }
        }
        val engine = CityEngine(catalog, CityConfig(), store, sink)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val controller = CityController(catalog, engine, scope)
        val v5 = CityV5(catalog, controller, engine, scope, FileV5Store(File(dir, "v5")))

        // v5 durumu: önce disk; ayarlar prefs'ten (prefs kullanıcı ayarının tek kaynağı).
        v5.loadFromStore()
        val settingsSource = AppSettingsSource(app.getSharedPreferences(PREFS, Context.MODE_PRIVATE))
        val pinned = settingsSource.load()
        var snap = v5.snapshot()
        if (pinned.isNotEmpty()) snap = snap.copy(settings = pinned)

        // Sağlayıcı panosu: uygulamanın gerçek sağlayıcı/model listesi (Room/DB).
        // İlk değer boş olabilir (asenkron yükleme) — akış dinlenir, dolunca tazelenir.
        val repo = (app as? MinisApp)?.providerRepositoryOrNull
        val cfg = repo?.configOrNull()
        if (cfg != null) {
            val board = AppProviderSource.board(cfg)
            snap = snap.copy(board = board.copy(assignments = AppProviderSource.assignments(appTeams, board)))
        }
        v5.restore(snap)
        if (repo != null) {
            scope.launch {
                repo.config.collect { c ->
                    if (c.instances.isEmpty() && c.modelEntries.isEmpty()) return@collect
                    val board = AppProviderSource.board(c)
                    v5.restore(v5.snapshot().copy(board = board.copy(assignments = AppProviderSource.assignments(appTeams, board))))
                }
            }
        }

        // Ayar değişince prefs'e de yazılır (tek yön: CityV5 → prefs).
        scope.launch { v5.settings.collect { settingsSource.save(it) } }
        scope.launch { engine.start() }

        return CityAppState(
            catalog = catalog, engine = engine, controller = controller, v5 = v5,
            scope = scope, appTeamCount = appTeams.size,
            appMemberCount = appTeams.sumOf { it.runMembers().size },
        )
    }
}

/**
 * ProviderRepository.config bir StateFlow; ilk değer boş olabilir (asenkron yükleme).
 * O an için yüklü değeri okur; yoksa null (pano gerçek veri gelince tazelenir).
 */
private fun ProviderRepository.configOrNull(): com.openminis.app.data.model.ProviderConfig? =
    runCatching { config.value }.getOrNull()?.takeIf { it.instances.isNotEmpty() || it.modelEntries.isNotEmpty() }
