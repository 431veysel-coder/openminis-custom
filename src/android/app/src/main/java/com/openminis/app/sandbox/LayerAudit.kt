package com.openminis.app.sandbox

/**
 * [2026-12-06 · g37] **Alpine/Termux katmanları — çapraz denetim.**
 *
 * ## Ölçülen belirsizlik
 *
 * İki paket dünyası aynı kökte yaşıyor: Alpine (`apk`, musl) ve Termux (`apt`,
 * bionic). Ekip raporu (2026-12-05) üç açık bıraktı:
 *  1. `PATH`'te Termux öncelikli mi, sert bir kapı var mı?
 *  2. `rootfs` güncellemesinde Termux katmanı kayboluyor mu?
 *  3. İki katmanın aynı adlı aracı (`python3`, `git`) hangisi kazanıyor?
 *
 * Bu dosya **karar verir**, ölçümü çağıran yapar: hangi kuralın ihlal edildiğini
 * tek yerde söyler. Ölçüm yoksa `UNKNOWN` — uydurma yok.
 */
object LayerAudit {

    enum class Layer { ALPINE, TERMUX, UNKNOWN }

    data class Env(
        /** PATH girişleri, sırayla. */
        val path: List<String>,
        /** Termux katmanı yolu mevcut mu. */
        val termuxPresent: Boolean,
        /** Alpine kökü yeniden kuruldu mu (bu oturumda). */
        val rootfsReinstalled: Boolean,
        /** Rootfs yeniden kurulduktan sonra Termux yolu duruyor mu. */
        val termuxSurvivedRootfs: Boolean,
    )

    data class Finding(val level: Level, val code: String, val message: String) {
        enum class Level { CRITICAL, WARN, INFO }
    }

    /**
     * Denetimi koştur.
     *
     * Kurallar:
     *  - **L1** Aynı adlı araç iki katmanda ise `PATH` sırası **açıkça**
     *    bilinmeli; yol listesinde ikisi de varsa ve kullanıcıya söylenmiyorsa
     *    bu bir belirsizliktir (WARN).
     *  - **L2** Termux katmanı kuruluysa `PATH`'te **olmalı** (CRITICAL).
     *  - **L3** Rootfs yeniden kurulumu Termux'u **silmemeli**; silindiyse
     *    kullanıcı bunu bilmeli (CRITICAL) — sessiz kayıp en kötü sınıf.
     *  - **L4** İki katman da yoksa sandbox kurulmamış (INFO).
     */
    fun audit(env: Env): List<Finding> {
        val out = mutableListOf<Finding>()

        val alpineBins = env.path.count { it.contains("/rootfs/") || it.contains("alpine") }
        val termuxBins = env.path.count { it.contains("termux") }

        if (!env.termuxPresent && alpineBins == 0) {
            out += Finding(Finding.Level.INFO, "L4", "iki katman da PATH'te yok — sandbox kurulmamış olabilir")
            return out
        }
        if (env.termuxPresent && termuxBins == 0) {
            out += Finding(
                Finding.Level.CRITICAL,
                "L2",
                "Termux katmanı kurulu ama PATH'te yok — komutlar sessizce Alpine'e düşer",
            )
        }
        if (env.rootfsReinstalled && !env.termuxSurvivedRootfs) {
            out += Finding(
                Finding.Level.CRITICAL,
                "L3",
                "rootfs yeniden kurulumu Termux katmanını sildi — kullanıcıya söylenmeli",
            )
        }
        if (termuxBins > 0 && alpineBins > 0) {
            val first = env.path.indexOfFirst { it.contains("termux") || it.contains("/rootfs/") }
            val winner = if (first >= 0 && env.path[first].contains("termux")) Layer.TERMUX else Layer.ALPINE
            out += Finding(
                Finding.Level.WARN,
                "L1",
                "iki katman PATH'te; aynı adlı araçta kazanan: ${winner.name.lowercase()} " +
                    "(sıra açık olmalı, kullanıcı görmeli)",
            )
        }
        if (out.isEmpty()) {
            out += Finding(Finding.Level.INFO, "OK", "katmanlar tutarlı (alpine=$alpineBins, termux=$termuxBins)")
        }
        return out
    }

    /** Tek satır özet — ekran/rapor için. */
    fun summary(findings: List<Finding>): String {
        val c = findings.count { it.level == Finding.Level.CRITICAL }
        val w = findings.count { it.level == Finding.Level.WARN }
        return when {
            c > 0 -> "$c kritik, $w uyarı — katman tutarsız"
            w > 0 -> "tutarlı ama $w belirsizlik var"
            else -> "katmanlar tutarlı"
        }
    }

    /**
     * Bir komutun hangi katmanda koşacağını **sıraya göre** söyler.
     *
     * Ölçüm yoksa `UNKNOWN` — tahmin edilen katman yazmak, yanlış teşhise yol açar.
     */
    fun layerOf(commandPath: String): Layer = when {
        commandPath.contains("termux") -> Layer.TERMUX
        commandPath.contains("/rootfs/") || commandPath.contains("alpine") -> Layer.ALPINE
        else -> Layer.UNKNOWN
    }
}
