@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.agent.team

/**
 * [2026-12-13] **Ekip sırası ve bağımlılık — karar çekirdeği.**
 *
 * ## Kullanıcının isteği
 *
 * *"Hangi ekip hangi sırayla yapılmalı? Bazen 1. ekip bir konuda araştırma
 * yapıyor, öbür ekip bu araştırmaya ihtiyaç duyuyor. Bunları ayarlayalım.
 * İstediğimiz zaman ekibi devreye sokabilmek, çalıştırabilmek, durdurabilmek,
 * sıraya alabilmek."*
 *
 * ## Mevcut altyapı (ölçüldü — yeniden yazmadım)
 *
 * - `TeamTask.dependsOn: List<String>` — bağımlılık alanı **var**.
 * - `GenelYonetici.order/findCycles` — sıra ve döngü **var**.
 * - Ekrandan kurulamıyor ve ekip düzeyinde (görev değil) çalışmıyor.
 *
 * Bu dosya **ekip düzeyindeki** çalıştırma niyetini tutar: `run / queue / stop`.
 * `GenelYonetici` sırayı hesaplar; burada o sıranın **eylemi** var.
 *
 * ## Neden `AgentJobState` kullanmıyoruz
 *
 * `AgentJobState` bir alt ajan işinin durumudur (PENDING/RUNNING/DONE…).
 * Bir ekip bir iş kümesidir; "duraklatıldı" gibi ara durumları yoktur ve
 * `PAUSED` eklemek o enum'u tüm alt ajan yollarında değiştirmek demekti.
 * Ayrı bir niyet (`Intent`) tutmak, aynı olgunun iki tanımını değil iki
 * **katmanını** üretir: alt ajan durumu ≠ ekip niyeti.
 */
object TeamOrder {

    /** Kullanıcının bir ekibe verdiği niyet. */
    enum class Intent(val label: String) {
        IDLE("bekliyor"),

        /** Sıraya alındı; bağımlılığı bitince başlayacak. */
        QUEUED("sırada"),

        RUNNING("çalışıyor"),

        /** Kullanıcı durdurdu. Yarıda kalan iş kaybolmaz, kaldığı yerden sürer. */
        STOPPED("durdu"),

        DONE("bitti"),
    }

    /** Bir ekibin o anki niyeti + bağımlılığı. */
    data class Slot(
        val teamId: String,
        val name: String,
        val intent: Intent = Intent.IDLE,
        /** Bitmesini beklediği ekipler. */
        val waitsFor: List<String> = emptyList(),
        /** Kaç işi kaldı (0 = iş yok). */
        val pending: Int = 0,
    ) {
        val hasWork: Boolean get() = pending > 0
    }

    /**
     * Bir eylemin sonucu: yeni niyet + neden değişmediyse gerekçe.
     *
     * `refused` boş değilse eylem **uygulanmadı**; arayüz bunu göstermek
     * zorunda (sessiz yutma yok).
     */
    data class Outcome(val intent: Intent, val refused: String = "") {
        val ok: Boolean get() = refused.isEmpty()
    }

    /**
     * **Başlat** — yalnız hazır ekip başlar.
     *
     * Hazır: çalışmıyor + işi var + beklediği ekipler bitti. Döngüdeki ekip
     * başlamaz (sonsuz bekleme) — gerekçesiyle reddedilir.
     */
    fun start(slot: Slot, all: List<Slot>, cycles: List<List<String>> = emptyList()): Outcome {
        if (slot.intent == Intent.RUNNING) return Outcome(slot.intent, "zaten çalışıyor")
        if (!slot.hasWork) return Outcome(slot.intent, "iş yok — önce görev ver")
        if (cycles.any { slot.teamId in it }) {
            return Outcome(slot.intent, "döngüde: ${slot.waitsFor.joinToString()} ile karşılıklı bekliyor")
        }
        val biten = all.filter { it.intent == Intent.DONE }.map { it.teamId }.toSet()
        val bekleyen = slot.waitsFor.filter { it !in biten }
        if (bekleyen.isNotEmpty()) {
            return Outcome(Intent.QUEUED, "önce bitmeli: ${bekleyen.joinToString()}")
        }
        return Outcome(Intent.RUNNING)
    }

    /**
     * **Durdur** — çalışanı durdurur, sıradakini başlatmaz.
     *
     * Sıradakini otomatik başlatmak, kullanıcının "durdur"unun anlamını bozar:
     * durdurdum ama başka bir şey başladı demek olur.
     */
    fun stop(slot: Slot): Outcome =
        if (slot.intent != Intent.RUNNING) Outcome(slot.intent, "çalışmıyor")
        else Outcome(Intent.STOPPED)

    /** **Sıraya al** — işi olan her ekip sıraya girebilir. */
    fun queue(slot: Slot): Outcome =
        if (!slot.hasWork) Outcome(slot.intent, "iş yok — sıraya alınacak bir şey yok")
        else if (slot.intent == Intent.RUNNING) Outcome(slot.intent, "zaten çalışıyor")
        else Outcome(Intent.QUEUED)

    /**
     * **Eşzamanlı liman içinde kim çalışşsın.**
     *
     * `GenelYonetici.capacity` kaç ekip kaldırabileceğimizi söyler; burada
     * hangilerinin başlayacağı seçilir: sıradakiler → sıra numarasına göre.
     * Yeni başlayan sayısı limanı **aşmaz**.
     */
    fun admit(all: List<Slot>, capacity: Int, cycles: List<List<String>> = emptyList()): List<String> {
        val calisan = all.count { it.intent == Intent.RUNNING }
        val yer = (capacity - calisan).coerceAtLeast(0)
        if (yer == 0) return emptyList()
        val adaylar = all.filter { it.intent == Intent.QUEUED }
            .filter { s -> start(s, all, cycles).ok }
        return adaylar.take(yer).map { it.teamId }
    }

    /** Ekranda tek satır: "Araştırma çalışıyor · 2 sırada · 1 durdu". */
    fun summary(all: List<Slot>): String {
        val g = all.groupingBy { it.intent }.eachCount()
        val parcalar = Intent.entries.mapNotNull { i ->
            val n = g[i] ?: 0
            if (n == 0) null else "$n ${i.label}"
        }
        return if (parcalar.isEmpty()) "ekip yok" else parcalar.joinToString(" · ")
    }
}
