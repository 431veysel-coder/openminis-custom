package com.openminis.app.agent.team

/**
 * [F6 · 2026-11-30] **Ölçek kararı — ısı, RAM, ağ ve bunun gerekçesi.**
 *
 * ## Neden ayrı bir dosya
 *
 * `CouncilPolicy` bugüne kadar yalnız RAM'e bakıyordu ve kararı `reason`
 * cümlesiyle veriyordu — iyi bir kalıp. Ama ısı ve ağ tipi de tavanı
 * değiştiriyor: telefon ısındığında 6 model çağrısı 4'ten **yavaş** bitiyor
 * (radyo + termal kısma), mobil veride ise 6 paralel istek 429 üretiyor.
 * Bu sınıf o üç sinyali tek yerde birleştirir ki karar **açıklanabilir**
 * kalsın: her karar bir cümle taşır.
 *
 * ## Neden saf
 *
 * Isı ve RAM ölçümü `Context` ister; bu sınıf istemez. Çağıran ölçer,
 * bu karar verir. Sonuç: 12 vakalık tablo JVM testinde koşuyor.
 *
 * ## Sıra önemli
 *
 * En kısıtlayıcı sinyal kazanır ve **sebebi** yazılır. Isı `severe` ise boş
 * RAM 4 GB olsa bile dalga 2'de kalır: RAM bekleyebilir, ısı bekleyemez
 * (kısma başladığında her çağrı yavaşlar, koşu süresi uzar).
 */
object CouncilScaling {

    /** Thermal status as the platform reports it; only the top two matter here. */
    enum class Thermal { NONE, LIGHT, MODERATE, SEVERE, CRITICAL }

    /** What the transport will tolerate. `OTHER` is treated like `CELLULAR`. */
    enum class Network { WIFI, CELLULAR, OTHER }

    /** Everything the decision needs; measured by the caller. */
    data class Signals(
        val isLowRamDevice: Boolean = false,
        val totalRamMb: Int = 8192,
        /** Free RAM right now, MB. Below [FREE_RAM_FLOOR_MB] the wave shrinks. */
        val freeRamMb: Int = 4096,
        val thermal: Thermal = Thermal.NONE,
        val network: Network = Network.WIFI,
        /** True when the user pinned "one more round"; only affects rounds. */
        val extraRound: Boolean = false,
    )

    /** Below this the pinned plan is refused (plan §2: 600 MB floor). */
    const val FREE_RAM_FLOOR_MB = 600

    /** Hard ceiling on team size. "Reasonable" must be a number in code, not an intent. */
    const val MAX_TEAM = 24

    /** Swarm ceiling (F7): workers, not leaders. */
    const val MAX_SWARM_WORKERS = 12

    data class Decision(
        val budget: CouncilBudget,
        /** Short label for the header chip. */
        val label: String,
        /** The sentence shown to the user. Never empty. */
        val reason: String,
        /** The signal that produced the cap, for tests and logs. */
        val cappedBy: String,
    )

    /**
     * The decision. Every branch sets `cappedBy` so a test can assert *why*
     * without reading the sentence.
     */
    fun decide(signals: Signals, memberCount: Int = 0): Decision {
        // 1) Thermal first: nothing else can be bought by lowering expectations.
        if (signals.thermal == Thermal.CRITICAL) {
            return Decision(
                budget = CouncilBudget(maxRounds = 1, waveSize = 1),
                label = "Durdu",
                reason = "Cihaz kritik sıcaklıkta → tek üye, tek tur. " +
                    "Soğuyunca yeniden başlatın; bu hâlde koşmak süreyi uzatır.",
                cappedBy = "thermal:critical",
            )
        }
        if (signals.thermal == Thermal.SEVERE) {
            return Decision(
                budget = CouncilBudget(maxRounds = 2, waveSize = 2),
                label = "Serin",
                reason = "Cihaz çok ısındı → 2'şerli dalga, 2 tur.",
                cappedBy = "thermal:severe",
            )
        }
        // 2) Memory floor: the plan's 600 MB rule.
        if (signals.freeRamMb in 0 until FREE_RAM_FLOOR_MB) {
            return Decision(
                budget = CouncilBudget(maxRounds = 2, waveSize = 1),
                label = "Sıkışık",
                reason = "Boş RAM ${signals.freeRamMb} MB (eşik ${FREE_RAM_FLOOR_MB}) → " +
                    "üyeler sırayla; paralel açmak bellek sıkıştırır.",
                cappedBy = "ram:floor",
            )
        }
        if (signals.isLowRamDevice || signals.totalRamMb in 1 until 4096) {
            return Decision(
                budget = CouncilBudget(maxRounds = 2, waveSize = 2),
                label = "Hafif",
                reason = if (signals.isLowRamDevice) {
                    "Sistem bu cihazı düşük RAM'li sayıyor → 2'şerli dalga, 2 tur."
                } else {
                    "Cihaz ${signals.totalRamMb} MB RAM → 2'şerli dalga, 2 tur."
                },
                cappedBy = if (signals.isLowRamDevice) "ram:lowdevice" else "ram:small",
            )
        }
        // 3) Transport: cellular gets fewer parallel requests (429 + radio cost).
        if (signals.network != Network.WIFI) {
            return Decision(
                budget = CouncilBudget(maxRounds = 3, waveSize = 4),
                label = "Mobil",
                reason = "Mobil bağlantı → 4 üye aynı anda, 3 tur " +
                    "(6 paralel istek sağlayıcıda 429 üretiyor).",
                cappedBy = "network:cellular",
            )
        }
        if (signals.totalRamMb >= 8192) {
            return Decision(
                budget = CouncilBudget(maxRounds = 4, waveSize = 4),
                label = "Derin",
                reason = "Cihaz ${signals.totalRamMb} MB RAM, Wi-Fi → 4 üye aynı anda, 4 tur " +
                    "(1 akış yuvası diğer sohbetler için ayrıldı).",
                cappedBy = "ram:large",
            )
        }
        return Decision(
            budget = CouncilBudget(maxRounds = 3, waveSize = 3),
            label = "Dengeli",
            reason = "Cihaz ${signals.totalRamMb} MB RAM, Wi-Fi → 3'erli dalga, 3 tur.",
            cappedBy = "ram:typical",
        )
    }

    /**
     * Team size check. Returns `null` when acceptable, otherwise the sentence
     * explaining the refusal — **refusal, not silent truncation**.
     *
     * `TeamStore.save` used to `take(MAX_MEMBERS)`: a 25-member team silently
     * became 8, and the user saw a smaller council with no explanation.
     */
    fun teamSizeRefusal(memberCount: Int): String? = when {
        memberCount > MAX_TEAM ->
            "Ekip $memberCount üye istiyor; tavan $MAX_TEAM. " +
                "Fazlası eklenmedi — kadro üst sınırı koddaki bir tavandır, niyet değil."
        memberCount < 2 ->
            "Ekip en az 2 üye olmalı (tek üyeyle tartışma olmaz)."
        else -> null
    }

    /** Swarm worker count refusal (F7): 3 leaders × 4 workers. */
    fun swarmRefusal(workers: Int): String? = when {
        workers > MAX_SWARM_WORKERS ->
            "Sürü $workers işçi istiyor; tavan $MAX_SWARM_WORKERS (3 lider × 4 işçi). " +
                "Fazlası kazanç getirmiyor: aynı dosyaları okuyan işçiler aynı şeyi söyler."
        workers < 1 -> "Sürüde en az bir işçi olmalı."
        else -> null
    }
}
