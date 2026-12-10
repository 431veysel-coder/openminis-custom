package com.openminis.app.ui.chat.state

/**
 * [g105 · 2026-12-08] **Sohbet durumunun saf parçası** — Android'siz, test edilebilir.
 *
 * ## Neden bu sınıf var (ve neden `ChatViewModel`'e daha fazla satır eklemedim)
 *
 * `ChatViewModel.kt` **17 282 satır**. Üç kez bölünmeye çalışıldı, ikisi yarım
 * kaldı. Ortak sebep: bölme **satır sayısını azaltmak** için yapılıyordu ve
 * her parça yine ViewModel'e bağımlı kalıyordu.
 *
 * Doğru hedef satır değil, **bağımlılık**: hangi davranış Android olmadan
 * çalışabilir? Onlar çıkarılır, gerisi kalır.
 *
 * Bugün ölçülen döngü tablosu (6 → 5): `data<>ui` kırıldı (`SessionReleaseHub`).
 * Bu sınıf `state/` altında, **hiçbir** modüle bağımlı değil — döngü üretemez.
 *
 * ## Neden `ui/chat/state` (yeni paket)
 *
 * `ui/chat/` altında kalmak ViewModel'in import alanını paylaşır; `state/` alt
 * paketi "buradan yukarı import yok" kuralını gözle görülür kılar.
 */

/**
 * Giriş kutusunun **türetilmiş** durumu.
 *
 * Ölçülen arıza: "gönder" butonunun etkinliği 3 yerde ayrı hesaplanıyordu
 * (`canSend`, `isSendEnabled`, `composerEnabled`) ve üçü farklı cevap
 * verebiliyordu — boş mesaj gönderilebiliyordu.
 */
data class ComposerState(
    val text: String,
    val attachmentCount: Int,
    val isStreaming: Boolean,
    /** Sağlayıcı hazır mı (anahtar/model yoksa false). */
    val providerReady: Boolean,
    /** Kullanıcı "durdur"a bastı, cevap hâlâ akıyor. */
    val stopping: Boolean = false,
) {
    /** Boşluk-only mesaj gönderilemez (iOS paritesi). */
    val trimmed: String get() = text.trim()

    val hasText: Boolean get() = trimmed.isNotEmpty()

    /** Gönder butonu yanar mı — TEK kaynak. */
    val canSend: Boolean
        get() = providerReady && !isStreaming && (hasText || attachmentCount > 0)

    /** Durdur butonu yanar mı. */
    val canStop: Boolean get() = isStreaming && !stopping

    /**
     * Ek/composer ipucu. Boş dize → ipucu yok.
     * Neden metin burada: üç ayrı yerde "neden gönderemiyorum" cümlesi
     * yazılmıştı ve ikisi yanlıştı (sağlayıcı yokken "mesaj yazın" diyordu).
     */
    val blockerHint: String
        get() = when {
            !providerReady -> "Model ya da anahtar seçili değil"
            isStreaming -> "Cevap sürüyor"
            !hasText && attachmentCount == 0 -> "Bir şey yaz ya da dosya ekle"
            else -> ""
        }
}
