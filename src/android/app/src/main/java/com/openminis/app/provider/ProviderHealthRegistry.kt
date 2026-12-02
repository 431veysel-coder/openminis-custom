package com.openminis.app.provider

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * [F16 · 2026-12-02] **Sağlayıcı sağlık defteri** — tek kaynak.
 *
 * ## Neden ViewModel'de değil
 *
 * [F15]'te soğuma kaydı `ChatViewModel` içinde doğdu. Ama panel (bu sınıfın
 * tüketicisi) başka bir ekranda yaşıyor ve ViewModel'e erişemez. İki kopya
 * tutmak — biri VM'de, biri panelde — "yazdım ama gitmedi" sınıfının ta
 * kendisidir. Bu depoda o hata üç kez yaşandı.
 *
 * ## Neden süreç kapsamlı, kalıcı değil
 *
 * Soğuma **gözlemdir**, karar değil: süreç yeniden başlarsa sağlayıcıların
 * durumu hakkında hiçbir şey bilmiyoruz demektir. Diske yazmak, bir hafta önce
 * alınmış 429'u bugün cezalandırmak olurdu.
 *
 * ## Neden süre sınırı yok
 *
 * Kayıtlar tembel temizlenir: [snapshot] ve [active] süresi geçmişleri
 * görmezden gelir. Zamanlayıcı kurmak (WorkManager, Alarm) 60 saniyelik bir
 * iş için fazla; okuma anında süzmek yeterli ve sınanabilir.
 */
object ProviderHealthRegistry {

    private val _health = MutableStateFlow<Map<String, ProviderPool.Health>>(emptyMap())

    /** Panelin okuduğu akış. Anahtar: model girişi (entry) kimliği. */
    val health: StateFlow<Map<String, ProviderPool.Health>> = _health.asStateFlow()

    /** Hata sonrası kaydet. `UNKNOWN` sınıfı kayıt **yazmaz** (soğutmaz). */
    fun recordFailure(entryId: String, kind: ProviderPool.Kind, nowMs: Long = System.currentTimeMillis()) {
        if (entryId.isBlank()) return
        val h = ProviderPool.afterFailure(kind, nowMs) ?: return
        _health.update { it + (entryId to h) }
    }

    /** Başarılı çağrı soğumayı siler: kanıt, tahminden üstündür. */
    fun recordSuccess(entryId: String) {
        if (entryId.isBlank()) return
        _health.update { it - entryId }
    }

    /** Şu an soğuk olan girişler. */
    fun active(nowMs: Long = System.currentTimeMillis()): Map<String, ProviderPool.Health> =
        _health.value.filterValues { it.untilMs > nowMs }

    /** Sıralama için: soğukları sona atan sıra. */
    fun order(candidates: List<String>, nowMs: Long = System.currentTimeMillis()): List<String> =
        ProviderPool.order(candidates, _health.value, nowMs)

    /** Test/temizlik. */
    fun clear() = _health.update { emptyMap() }
}
