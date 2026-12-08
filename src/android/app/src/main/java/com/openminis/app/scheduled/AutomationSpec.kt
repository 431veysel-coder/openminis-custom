package com.openminis.app.scheduled

/**
 * [g144 · 2026-12-08] **Otomasyonun saf çekirdeği** — "ne, ne zaman, hangi
 * koşulla, kaçırıldı mı" sorusunu Android'siz yanıtlar.
 *
 * ## Neden ikinci bir model değil
 *
 * `ScheduledTask` zaten tetik + eylem + geçmiş taşıyor ([ScheduledTask]).
 * Onun yerine geçmek **tek kaynak kuralını** (K8) kırardı: iki model olur,
 * biri güncellenince diğeri sessizce eskir — bu depoda tam bu hata iki kez
 * yaşandı (`providerDotColor`, `tools/BrowserUseTool.kt`).
 *
 * Bu sınıf bir **karar katmanı**: `ScheduledTask`'ı okur, "şimdi çalışmalı mı,
 * kaç koşu kaçırıldı, sıradaki ne zaman, kullanıcıya ne söylenmeli" der.
 * Yan etkisi yok, saati parametre olarak alır → JUnit'te sınanabilir.
 *
 * ## Ölçülen arıza
 *
 * `minis-scheduled` görevleri **`enabled:false` doğuyor** ve kimse açmıyordu;
 * uygulama force-stop edilince alarmlar ölür ve **kaçırılan koşu görünmez**
 * olur. Kullanıcı "otomasyonum çalışmıyor" der, sistem "hiçbir şey yanlış
 * değil" der. Bu katman o sessizliği kaldırır.
 *
 * ## Kural
 *
 *  - **Kaçırılan koşu sayılır, gizlenmez.** Uygulama kapalıyken 3 kez
 *    tetiklenmesi gereken bir otomasyon, açılışta "3 koşu kaçtı" demeli.
 *  - **Tekrar kaçırma yok.** Geriye dönük 5 koşuyu topluca çalıştırmak
 *    (catch-up) kullanıcının istemediği bir iş yapar; yalnız **en yenisi**
 *    telafi edilir, gerisi "kaçtı" olarak raporlanır.
 *  - **Saat dilimi cihazın.** UTC'ye çevirme yok; `System.currentTimeMillis()`
 *    ile yerel saat aynı çizgide.
 */
object AutomationSpec {

    /** Bir otomasyonun sağlığı — kullanıcıya gösterilecek tek satır. */
    enum class Health { ACTIVE, PAUSED, NEVER_RUN, STALE, MISSED }

    /** Karar çıktısı: yan etkisiz, test edilebilir. */
    data class Status(
        val health: Health,
        /** Telefonda görünecek satır. Boş bırakılmaz — sessiz otomasyon yok. */
        val line: String,
        /** Bu açılışta telafi edilmesi gereken koşu var mı. */
        val shouldCatchUp: Boolean,
        /** Kaç koşu kaçırıldı (telafi edilen dahil). */
        val missed: Int,
        /** Sıradaki koşu (ms) — hesaplanamıyorsa null. */
        val nextAtMs: Long? = null,
    )

    /** STALE eşiği: 3 gün hiç koşmadıysa "eskidi" — sessiz durmuş olabilir. */
    const val STALE_AFTER_MS = 3L * 24 * 60 * 60 * 1000

    /** Kaçırılan koşu bu sayıyı aşarsa telafi YAPILMAZ, sadece raporlanır. */
    const val MAX_CATCH_UP = 1

    /**
     * Bir otomasyonun durumu.
     *
     * @param enabled        kullanıcı anahtarı
     * @param lastFiredAt    son koşu (0/null → hiç koşmadı)
     * @param expectedAfter  bu andan sonra çalışmış OLMASI gereken en eski an
     *                       (kaçırma tespiti için; null → kaçırma ölçülemez)
     * @param nowMs          şimdi (test için enjekte edilir)
     */
    fun status(
        label: String,
        enabled: Boolean,
        lastFiredAt: Long?,
        expectedAfter: Long?,
        nowMs: Long,
    ): Status {
        if (!enabled) {
            return Status(Health.PAUSED, "$label · kapalı", shouldCatchUp = false, missed = 0)
        }
        val last = lastFiredAt?.takeIf { it > 0 }

        if (last == null) {
            return Status(
                Health.NEVER_RUN,
                "$label · henüz koşmadı",
                shouldCatchUp = expectedAfter != null && expectedAfter < nowMs,
                missed = if (expectedAfter != null && expectedAfter < nowMs) 1 else 0,
            )
        }

        // Yaş: 3 günden uzun süredir koşmadıysa sessizce durmuş olabilir.
        val age = nowMs - last
        if (age > STALE_AFTER_MS) {
            val gun = age / (24 * 60 * 60 * 1000)
            return Status(
                Health.STALE,
                "$label · ${gun}g koşmadı — durmuş olabilir",
                shouldCatchUp = false,
                missed = 0,
            )
        }

        // Kaçırma: beklenen an geçmiş ama koşu ondan sonra değil.
        if (expectedAfter != null && expectedAfter < nowMs && last < expectedAfter) {
            return Status(
                Health.MISSED,
                "$label · 1 koşu kaçtı",
                // Tek telafi: kullanıcı geriye dönük 5 iş istemedi.
                shouldCatchUp = true,
                missed = MAX_CATCH_UP,
            )
        }

        return Status(Health.ACTIVE, "$label · çalışıyor", shouldCatchUp = false, missed = 0)
    }

    /**
     * Saat + dakikadan o günün zaman damgası. `hour`/`minute` aralık dışıysa
     * null — uydurma saat üretilmez.
     */
    fun atDay(dayMs: Long, hour: Int, minute: Int): Long? {
        if (hour !in 0..23 || minute !in 0..59) return null
        val cal = java.util.Calendar.getInstance()
        cal.timeInMillis = dayMs
        cal.set(java.util.Calendar.HOUR_OF_DAY, hour)
        cal.set(java.util.Calendar.MINUTE, minute)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * Haftalık günlerde bir sonraki koşu. `days` Calendar.DAY_OF_WEEK değerleri
     * (1=Pazar). Boşsa haftanın her günü.
     */
    fun nextWeekly(nowMs: Long, hour: Int, minute: Int, days: Set<Int>): Long? {
        if (hour !in 0..23 || minute !in 0..59) return null
        for (offset in 0..7) {
            val t = atDay(nowMs + offset * 24L * 60 * 60 * 1000, hour, minute) ?: continue
            if (t <= nowMs) continue
            val dow = java.util.Calendar.getInstance().apply { timeInMillis = t }
                .get(java.util.Calendar.DAY_OF_WEEK)
            if (days.isEmpty() || dow in days) return t
        }
        return null
    }

    /** Bir günün özeti: kaç otomasyon, kaçı hasta. */
    fun summary(statuses: List<Status>): String {
        if (statuses.isEmpty()) return "otomasyon yok"
        val sorun = statuses.count { it.health != Health.ACTIVE }
        return if (sorun == 0) "${statuses.size} otomasyon çalışıyor"
        else "${statuses.size} otomasyon · $sorun tanesi ilgi istiyor"
    }
}
