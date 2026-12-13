package com.openminis.app.agent.team

import com.openminis.app.power.ResourceLimits
import com.openminis.app.power.ResourceSnapshot

/**
 * [2026-12-13] **Çalışan ekipler — canlı yük ölçümü.**
 *
 * ## Kullanıcının isteği
 *
 * *"Hangi ekip çalışıyorsa o ekibin ne kadarlık RAM/CPU kullandığı çalışan
 * sayfasında görünebilmeli; sıradaki ekipler de görünebilmeli; toplam kaç üye
 * çalışıyor görebilmek."*
 *
 * ## Neden tahmin yok
 *
 * Android bize **süreç düzeyinde** bellek verir (`Debug.MemoryInfo`,
 * `ActivityManager.MemoryInfo`), **ekip düzeyinde** vermez. Bir ekibin kaç MB
 * tuttuğunu doğrudan ölçemeyiz. İki dürüst seçenek var:
 *
 * 1. Uydurma sayı yazmak (yasak),
 * 2. **Ölçülebiliri** yazmak + ölçülemeyeni açıkça "ölçülmedi" demek.
 *
 * Bu dosya 2'yi yapar. Ekran şunu gösterir:
 *  - **Cihaz** boş RAM / toplam RAM — gerçek,
 *  - **Ekip başına tahmin**: yalnız "kaç üye çalışıyor × kaba pay" olarak
 *    **etiketli tahmin** — ölçüm değil, ve etiketi bu.
 *
 * ## Kullanıcının kendi cümlesi bunu destekliyor
 *
 * *"Şu an donanım ne kadarlık destekliyor henüz test edilmediği için bilinmiyor;
 * eş zamanlı olarak çalışabilecek ekip sayısı henüz belli değil."*
 * Yani ilk koşu bir **ölçüm turudur**. Bu çekirdek o ölçümü biriktirir.
 */
object RunningTeams {

    /**
     * Bir ekibin canlı durumu.
     *
     * `membersRunning` **gerçek** (registry'den sayılır). `estimatedMb`
     * **tahmindir** ve etiketi vardır.
     */
    data class Live(
        val teamId: String,
        val name: String,
        val intent: TeamOrder.Intent,
        /** Şu an çalışan üye sayısı (gerçek). */
        val membersRunning: Int,
        /** Toplam üye (kadro). */
        val membersTotal: Int,
        /** Kalan iş sayısı. */
        val pending: Int,
        /** En uzun süren üyenin geçen süresi (ms) — gerçek. */
        val longestRunMs: Long,
        /**
         * Kaba bellek tahmini (MB). **Ölçüm değil.**
         * `null` = tahmin yapılamadı (üye yok).
         */
        val estimatedMb: Int?,
        /** Beklediği ekipler. */
        val waitsFor: List<String> = emptyList(),
    ) {
        /** Ekranda tek satır: "Araştırma · çalışıyor · 3/5 üye · 2:15 · ~120MB (tahmin)". */
        fun line(): String = buildString {
            append(name).append(" · ").append(intent.label)
            append(" · ").append(membersRunning).append("/").append(membersTotal).append(" üye")
            if (longestRunMs > 0) append(" · ").append(com.openminis.app.agent.TaskTimeline.clock(longestRunMs))
            estimatedMb?.let { append(" · ~").append(it).append("MB (tahmin)") }
                ?: append(" · bellek ölçülmedi")
            if (pending > 0) append(" · ").append(pending).append(" iş")
            if (waitsFor.isNotEmpty()) append(" · bekliyor: ").append(waitsFor.joinToString())
        }
    }

    /** Cihaz düzeyi gerçek sayılar + ekip listesi — ekranın tamamı. */
    data class Report(
        val device: ResourceSnapshot,
        val limits: ResourceLimits,
        val teams: List<Live>,
        /** Toplam çalışan üye — kullanıcının açık isteği. */
        val runningMembers: Int,
        val totalMembers: Int,
        /** Kaç ekip kaldırır — ölçümden, sabit değil. */
        val capacity: GenelYonetici.Capacity,
    ) {
        fun headline(): String =
            "toplam $runningMembers/$totalMembers üye çalışıyor · " +
                "${teams.count { it.intent == TeamOrder.Intent.RUNNING }} ekip çalışıyor · " +
                "eşzamanlı limit ${capacity.maxTeams}"

        /** Boş RAM — bilinmiyorsa "ölçülmedi". */
        fun ramLabel(): String =
            if (device.freeRamMb < 0) "boş RAM ölçülmedi" else "boş RAM ${device.freeRamMb}MB"
    }

    /**
     * Üye başına kaba bellek payı (MB). **Tahmin**, ölçüm değil.
     *
     * Neden bu sayı: bir üyenin bağlamı + araç çıktıları için makul üst sınır.
     * `docs/ozel/model-secimi.md`'deki 1M bağlamlı modellerde daha büyük olabilir;
     * bu yüzden **etiketli tahmin** ve ekranda "(tahmin)" yazıyor.
     */
    const val MB_PER_MEMBER_ESTIMATE: Int = 40

    /** Üye sayısından kaba tahmin. Üye yoksa `null` (0 değil — uydurma yasağı). */
    fun estimateMb(membersRunning: Int): Int? =
        if (membersRunning <= 0) null else membersRunning * MB_PER_MEMBER_ESTIMATE

    /**
     * Raporu kurar.
     *
     * @param teams ekiplerin niyetleri (`TeamOrder.Slot`)
     * @param runningMembers ekip kimliği → çalışan üye sayısı (registry'den)
     * @param membersTotal ekip kimliği → kadro büyüklüğü
     * @param longestRun ekip kimliği → en uzun geçen süre
     */
    fun report(
        device: ResourceSnapshot,
        limits: ResourceLimits,
        teams: List<TeamOrder.Slot>,
        runningMembers: Map<String, Int>,
        membersTotal: Map<String, Int>,
        longestRun: Map<String, Long> = emptyMap(),
    ): Report {
        val live = teams.map { s ->
            val calisan = runningMembers[s.teamId] ?: 0
            Live(
                teamId = s.teamId,
                name = s.name,
                intent = s.intent,
                membersRunning = calisan,
                membersTotal = membersTotal[s.teamId] ?: 0,
                pending = s.pending,
                longestRunMs = longestRun[s.teamId] ?: 0L,
                estimatedMb = estimateMb(calisan),
                waitsFor = s.waitsFor,
            )
        }
        val toplamCalisan = live.sumOf { it.membersRunning }
        val toplamUye = live.sumOf { it.membersTotal }
        val kap = GenelYonetici.capacity(
            freeRamMb = device.freeRamMb,
            profileCeiling = limits.maxAgentCommands,
        )
        return Report(
            device = device,
            limits = limits,
            teams = live,
            runningMembers = toplamCalisan,
            totalMembers = toplamUye,
            capacity = kap,
        )
    }

    /** Çalışanlar önce, sonra sıradakiler, sonra durmuşlar. */
    fun sorted(teams: List<Live>): List<Live> = teams.sortedBy { l ->
        when (l.intent) {
            TeamOrder.Intent.RUNNING -> 0
            TeamOrder.Intent.QUEUED -> 1
            TeamOrder.Intent.STOPPED -> 2
            TeamOrder.Intent.IDLE -> 3
            TeamOrder.Intent.DONE -> 4
        }
    }
}
