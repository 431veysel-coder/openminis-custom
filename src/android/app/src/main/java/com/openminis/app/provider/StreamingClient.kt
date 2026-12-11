package com.openminis.app.provider

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * [p15 · 2026-12-10] **Akış istemcisi** — boşta kalma aşımını taşımaya uygula.
 *
 * ## Ölçülen arıza
 *
 * `ResponseIdleTimeoutSetting` yalnız OpenAI-uyumlu yolda okunuyordu.
 * Anthropic ve Gemini'de `readTimeout(10, MINUTES)` **sabitti**: uzun bağlam
 * prefill'i ya da uzun akıl yürütme sessizliği 10 dakikayı aşınca istek
 * "bağlantı ölmüş" gibi düşüyordu.
 *
 * ## Neden ayrı dosya
 *
 * `AnthropicProvider` ve `GeminiProvider` mimari tavanında; mantığı oraya
 * yazmak baseline'ı büyütür. Kural "baseline büyüyemez" — paylaşılan yardımcı
 * buraya.
 *
 * ## Kural: asla DÜŞÜRME
 *
 * OkHttp okuma zaman aşımı her **bayt**ta sıfırlanır; yani ölçtüğü şey
 * "parçalar arası sessizlik"tir. Ayarlanan değer taşımadan küçükse taşıma
 * değeri korunur — aksi hâlde ağ yolu ayardan önce pes ederdi.
 */
object StreamingClient {

    fun readSeconds(idleSeconds: Int): Long {
        val yukseltilmis = ResponseIdleTimeoutSetting.readTimeoutSeconds(idleSeconds)
        return (yukseltilmis ?: ResponseIdleTimeoutSetting.SOCKET_READ_DEFAULT_SECONDS).toLong()
    }

    /** Taban istemciyi, boşta kalma ayarına göre türet (gerekmiyorsa aynısı). */
    fun of(base: OkHttpClient, idleSeconds: Int): OkHttpClient {
        val istenen = readSeconds(idleSeconds)
        if (istenen == ResponseIdleTimeoutSetting.SOCKET_READ_DEFAULT_SECONDS.toLong()) return base
        return base.newBuilder().readTimeout(istenen, TimeUnit.SECONDS).build()
    }
}
