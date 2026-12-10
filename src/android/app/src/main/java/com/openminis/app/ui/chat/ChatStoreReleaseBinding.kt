package com.openminis.app.ui.chat

/**
 * [g105 · 2026-12-08] **data → ui döngüsünü kapatan bağlama.**
 *
 * ## Arıza
 *
 * `data/session/SessionDeleter.kt:84` doğrudan
 * `ChatViewModelStore.release(id)` çağırıyordu — **veri katmanı arayüzün
 * kayıt defterini tanıyordu**. Sonuç: `iliski-denetim` 6 döngü buldu, biri
 * `data <> ui`. Bu döngü `ChatViewModel`'in (17 282 satır) yerinden taşınmasını
 * engelleyen asıl sebepti — 3 kez yarım kalan bölmenin kökü.
 *
 * ## Çözüm
 *
 * Veri katmanı `SessionReleaseHub.notifyReleased(id)` der; kim dinliyorsa
 * kendi işini yapar. Bağlama **burada**, UI tarafında kurulur:
 * `ui → data` yönü zaten izinli.
 *
 * ## Neden ayrı dosya
 *
 * `ChatViewModelStore.kt` mimari tavanında (825 satır). Bağlamayı oraya
 * yazmak baseline'ı büyütürdü; kural "baseline büyüyemez". Burada tek satır
 * duruyor, gerçek iş bu dosyada.
 */
object ChatStoreReleaseBinding {

    @Volatile
    private var kuruldu = false

    /** Idempotent: kaç kez çağrılırsa çağrılsın tek dinleyici kaydedilir. */
    fun install() {
        if (kuruldu) return
        kuruldu = true
        com.openminis.app.data.session.SessionReleaseHub.register { sessionId ->
            // Silme akışı zaten Main'e `withContext` ile giriyor; burada ek
            // geçiş yapmıyoruz (ölçüldü: release() thread-güvenli harita kullanır).
            ChatViewModelStore.release(sessionId)
        }
    }
}
