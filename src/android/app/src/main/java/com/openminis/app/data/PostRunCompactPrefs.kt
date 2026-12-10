package com.openminis.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * [2026-12-10 · p7] **Görev sonrası temizlik** ayarı.
 *
 * Kural [PostRunCompact]'ta; burada yalnız kalıcılık. İkisini ayırdım çünkü
 * kural test edilebilir olmalı (Android'siz) — bu depoda `ContextSettings`
 * de aynı ayrımı yapıyor.
 *
 * Varsayılan **kapalı**. Neden: otomatik temizlik bağlamı küçültür ve eski
 * tur ayrıntısı kaybolur. Kullanıcı istemeden bilgi kaybettirmek, "akıllı"
 * davranmaktan kötüdür. Ekran ilk açılışta sadece öneri gösterir.
 */
object PostRunCompactPrefs {

    private const val PREFS = "post_run_compact"
    private const val KEY = "enabled"

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cached: Boolean = false

    private fun prefs(c: Context): SharedPreferences =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** `MinisApp.onCreate`'dan bir kez — Context'siz okuma için. */
    fun prime(c: Context) {
        appContext = c.applicationContext
        cached = prefs(c).getBoolean(KEY, false)
    }

    fun isEnabled(): Boolean = cached

    fun setEnabled(c: Context, enabled: Boolean) {
        cached = enabled
        prefs(c).edit().putBoolean(KEY, enabled).apply()
    }

    /** Activity Context'i olmayan çağrı yerleri (ViewModel) için. */
    fun setEnabled(enabled: Boolean) {
        cached = enabled
        appContext?.let { prefs(it).edit().putBoolean(KEY, enabled).apply() }
    }
}
