package com.openminis.app.agent.jobs

import com.openminis.app.logging.AppLogger

/**
 * [2026-12-12] **Ölü iş temizleyici** — "çalışıyor görünüyor ama durmuş".
 *
 * ## Ölçülen arıza
 *
 * Süre bekçisi `ChatViewModel`'in `viewModelScope`'unda yaşıyor. Süreç arka
 * planda öldürülünce (Android'in normal davranışı) ya da bekçi bir istisnayla
 * düşünce `finish()` hiç çağrılmaz ve iş sonsuza kadar `RUNNING` kalır:
 * ekranda dönen halka, hiç gelmeyen sonuç.
 *
 * ## Neden ayrı dosya
 *
 * `AgentJobRegistry.kt` mimari tavanında (1063 satır) ve bu deponun kuralı
 * "büyüyen dosyaya satır ekleme, yanına yeni dosya aç". Buradaki her şey
 * registry'nin **açık** yüzeyini kullanır (`jobs`, `finish`), iç durumuna
 * dokunmaz.
 *
 * ## Kural
 *
 * Sessizce silmek yok: kapanış normal `finish` yolundan geçer, yani ebeveyne
 * callback gider ve kullanıcı "süre doldu" okur.
 */
object JobReaper {

    /**
     * Bir iş bu kadar süre hiç canlılık izi bırakmazsa "durmuş" sayılır.
     *
     * 12 dakika: varsayılan bütçe 10 dk (`HelperRunner.DEFAULT_MINUTES`); bütçeyi
     * aşmış ve 2 dk daha sessiz kalmış bir iş, bekçi koşmadığı için kapatılmamış
     * demektir. Daha kısa eşik 60 dk'ya kadar sürebilen tek bir derlemeyi
     * yanlışlıkla öldürürdü.
     */
    const val DEFAULT_STALE_IDLE_MS: Long = 12 * 60_000L

    /**
     * Canlılık izi [maxIdleMs]'den eski mi?
     *
     * `PENDING` iş ölü sayılmaz (henüz başlamadı, sırada bekliyor olabilir).
     */
    fun AgentJob.isStale(nowMs: Long, maxIdleMs: Long = DEFAULT_STALE_IDLE_MS): Boolean {
        if (state != AgentJobState.RUNNING) return false
        val iz = maxOf(lastTickMs, startedAtMs ?: 0L, createdAtMs)
        return nowMs - iz > maxIdleMs
    }

    /**
     * Sessiz kalmış `RUNNING` işleri `TIMEOUT` olarak kapatır.
     *
     * @return kapatılan iş sayısı
     */
    @Volatile private var started = false

    /**
     * Açılışta bir kez: hemen süpür, sonra her 2 dakikada.
     *
     * Neden daemon thread: ana iş parçacığında beklemek ANR demek; `WorkManager`
     * ise 15 dk'lık en kısa aralığa sahip ve bu iş için fazla ağır.
     */
    fun start(context: android.content.Context) {
        if (started) return
        started = true
        runCatching { reapStale() }
        Thread({
            while (true) {
                try {
                    Thread.sleep(2 * 60_000L)
                    reapStale()
                } catch (e: InterruptedException) {
                    return@Thread
                } catch (t: Throwable) {
                    AppLogger.warning("JobReaper", "süpürme döngüsü: ${t.message}")
                }
            }
        }, "job-reaper").apply { isDaemon = true }.start()
    }

    fun reapStale(nowMs: Long = System.currentTimeMillis(), maxIdleMs: Long = DEFAULT_STALE_IDLE_MS): Int {
        val olu = AgentJobRegistry.jobs.value.values.filter { it.isStale(nowMs, maxIdleMs) }
        olu.forEach { j ->
            val sessiz = nowMs - maxOf(j.lastTickMs, j.startedAtMs ?: j.createdAtMs)
            AppLogger.warning(
                "JobReaper",
                "REAP stale job ${j.id.take(8)} '${j.title}' sessiz=${sessiz / 1000}s " +
                    "(eşik ${maxIdleMs / 1000}s) — TIMEOUT olarak kapatılıyor",
            )
            AgentJobRegistry.finish(
                j.id,
                AgentJobState.TIMEOUT,
                "Süre doldu: koşu ${sessiz / 60_000} dk boyunca canlılık bildirmedi. " +
                    "Bekçi koşamadığı için (uygulama arka planda durdurulmuş olabilir) iş " +
                    "burada kapatıldı; kısmi çıktı varsa aşağıda.",
            )
        }
        return olu.size
    }
}
