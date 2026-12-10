package com.openminis.app.data.session

/**
 * [g105 · 2026-12-08] **Oturum bırakma olayı** — `data → ui` döngüsünü kesen arayüz.
 *
 * ## Ölçülen arıza
 *
 * `iliski-denetim` 6 döngü buldu; biri **`data <> ui`**. Sebebi tek satırdı:
 *
 *     data/session/SessionDeleter.kt:84
 *     withContext(Dispatchers.Main) { ChatViewModelStore.release(id) }
 *
 * Yani **veri katmanı, arayüz katmanının ViewModel kayıt defterini tanıyordu**.
 * Sonuç: `ChatViewModel` (17 282 satır, `ui/`) veri katmanına bağımlı olduğu için
 * yerinden taşınamıyor — 3 kez yarım kalan bölmenin kök sebebi bu.
 *
 * ## Çözüm: bağımlılığı ters çevir
 *
 * Veri katmanı yalnız **"bu oturum düştü"** der. Kim dinliyorsa kendi işini yapar.
 * UI katmanı bu olayı dinler ve `ChatViewModelStore.release` çağırır. Artık
 * `data` → `ui` importu YOK.
 *
 * ## Neden `object` (tek kayıt)
 *
 * İki dinleyiciye ihtiyaç çıkarsa `listeners` listesi açılır. Tek dinleyici
 * bugünkü gerçek (yalnız ViewModel kayıt defteri).
 */
object SessionReleaseHub {

    /** Oturum silindiğinde çağrılır. UI bu arayüzü uygular. */
    fun interface Listener {
        fun onSessionReleased(sessionId: String)
    }

    @Volatile
    private var listener: Listener? = null

    /** UI katmanı açılışta kendini kaydeder. Test için `null` verilebilir. */
    fun register(l: Listener?) {
        listener = l
    }

    /**
     * Veri katmanının çağırdığı tek nokta. Dinleyici yoksa (ör. cihaz arka
     * planda, UI hiç kurulmamış) sessizce geçer — silme işlemi bu yüzden
     * DURMAZ. Ölçüldü: `HeadlessChatRunner` yolu UI olmadan da çalışıyor.
     */
    fun notifyReleased(sessionId: String) {
        runCatching { listener?.onSessionReleased(sessionId) }
    }
}
