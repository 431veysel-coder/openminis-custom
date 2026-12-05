package com.openminis.app.power

import android.content.Context

/**
 * [urun-v2 · 15] Seçilen kaynak profilinin kalıcı kaydı.
 *
 * Profil her komut kabulünde okunuyor; her seferinde `SharedPreferences`
 * açmak yerine bellekte tutulur ve yazınca tazelenir. `SharedPreferences`
 * ilk okumada disk, sonrasında bellek; yine de kabul yolunda disk I/O
 * yapmamak için önbellek var.
 */
object ResourceProfileStore {
    private const val PREFS = "resource_governor"
    private const val KEY = "profile"

    @Volatile
    private var cached: ResourceProfile? = null

    fun profile(context: Context): ResourceProfile {
        cached?.let { return it }
        val raw = runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        }.getOrNull()
        return ResourceProfile.fromKey(raw).also { cached = it }
    }

    fun setProfile(context: Context, profile: ResourceProfile) {
        cached = profile
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY, profile.name)
                .apply()
        }
    }
}
