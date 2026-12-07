package com.openminis.app.sandbox

import java.io.File

/**
 * [2026-12-06 · g7] **Termux katmanı arka planda ölmekten nasıl korunur.**
 *
 * ## Ölçülen belirti
 *
 * Uzun bir `apk add` ya da `npm install` arka plana geçince yarıda kesiliyor;
 * kullanıcı ekrana dönünce "yarım kurulmuş" bir ortam buluyor. Belirti süreç
 * tarafında **SIGKILL** olarak görünüyor, hata mesajı yok.
 *
 * ## Dört neden (hepsi ayrı, hepsi gerçek)
 *
 * | Neden | Ne olur | Çözüm |
 * |---|---|---|
 * | 1. Ön plan servisi yok | Android 12+ arka plan süreçlerini dondurur | ön plan servisi + kalıcı bildirim |
 * | 2. `proot` çocuğu sahipsiz | ana süreç ölünce çocuklar asılı kalır | `--kill-on-exit` (VAR, `PRootKernel:814`) |
 * | 3. OEM pil kısıtı | Infinix/Xiaomi agresif öldürür | kullanıcıya muafiyet yolu göstermek |
 * | 4. Süreç "boşta" görünür | çıktı üretmeyen uzun komut donmuş sanılır | periyodik ilerleme satırı |
 *
 * ## Kural
 *
 * **Ölçülmeden "çalışıyor" denmez.** [plan] bir komut için hangi korumaların
 * *gerekli* olduğunu ve hangilerinin *ölçülmüş olduğunu* ayırır. Ölçülmemiş
 * koruma varsa rapor bunu **açıkça** yazar; sessizce "güvenli" demek yasak.
 */
object TermuxKeepAlive {

    /** Uzun komut eşiği: bu süreden uzun süren iş koruma ister. */
    const val LONG_MS = 30_000L

    enum class Guard(val label: String) {
        /** Ön plan servisi + kalıcı bildirim. */
        FOREGROUND("ön plan servisi"),

        /** `proot --kill-on-exit` — sahipsiz çocuk bırakmaz. */
        KILL_ON_EXIT("proot --kill-on-exit"),

        /** OEM pil muafiyeti (kullanıcı ayarı). */
        BATTERY_EXEMPT("pil optimizasyonu muafiyeti"),

        /** Boşta görünmemek için periyodik ilerleme satırı. */
        HEARTBEAT("ilerleme satırı"),
    }

    data class Plan(
        val needed: Set<Guard>,
        val present: Set<Guard>,
        val note: String,
    ) {
        val missing: Set<Guard> get() = needed - present

        fun verdict(): String = when {
            needed.isEmpty() -> "kısa iş — koruma gerekmez"
            missing.isEmpty() -> "tüm korumalar yerinde (${needed.size})"
            else -> "EKSİK: " + missing.joinToString(", ") { it.label }
        }
    }

    /**
     * Bir komut için koruma planı.
     *
     * @param killOnExit PRoot argümanında var mı (ölçülmüş gerçek)
     * @param foreground ön plan servisi çalışıyor mu
     * @param batteryExempt kullanıcı muafiyet verdi mi
     */
    fun plan(
        estimatedMs: Long,
        killOnExit: Boolean,
        foreground: Boolean,
        batteryExempt: Boolean,
    ): Plan {
        val needed = LinkedHashSet<Guard>()
        if (estimatedMs >= LONG_MS) {
            needed += Guard.FOREGROUND
            needed += Guard.KILL_ON_EXIT
            needed += Guard.HEARTBEAT
            // Pil muafiyeti "gerekli" değil "şiddetle önerilen": onsuz da
            // çalışabilir, ama OEM'de daha sık ölür. Gerekli diye yazmak,
            // kullanıcıyı olmayan bir zorunlulukla dürtmek olurdu.
        }
        val present = LinkedHashSet<Guard>()
        if (killOnExit) present += Guard.KILL_ON_EXIT
        if (foreground) present += Guard.FOREGROUND
        if (batteryExempt) present += Guard.BATTERY_EXEMPT

        val note = buildString {
            if (!batteryExempt) append("pil muafiyeti yok — OEM'de daha sık ölebilir (zorunlu değil). ")
            if (estimatedMs >= LONG_MS) append("uzun iş (≥${LONG_MS / 1000}sn): arka plana alınca test et.")
        }.trim()
        return Plan(needed, present, note)
    }

    /** Ölçülmüş gerçek: PRoot argümanları `--kill-on-exit` taşıyor mu? */
    fun killOnExitPresent(argv: List<String>): Boolean = argv.any { it == "--kill-on-exit" }

    /**
     * Uzun işi "boşta" göstermemek için satır.
     *
     * Neden: çıktı üretmeyen 40 dakikalık bir indirme, Android'e "donmuş"
     * görünür. Periyodik satır hem kullanıcıya hem sisteme "yaşıyor" der.
     */
    fun heartbeatLine(elapsedMs: Long): String {
        val s = elapsedMs / 1000
        return "[çalışıyor ${s / 60}d ${s % 60}sn]"
    }

    /**
     * Kullanıcıya gösterilecek ayar yolu — cihaz üreticisine göre.
     *
     * Uydurma yol yazmıyoruz; tanımadığımız üreticide genel cümle döner.
     */
    fun batteryPath(brand: String): String {
        val b = brand.lowercase()
        return when {
            b.contains("infinix") || b.contains("tecno") || b.contains("itel") ->
                "Ayarlar → Pil → Uygulama pil tasarrufu → Minis → Kısıtlama yok"
            b.contains("xiaomi") || b.contains("redmi") || b.contains("poco") ->
                "Ayarlar → Uygulamalar → Minis → Pil tasarrufu → Kısıtlama yok + Otomatik başlatma açık"
            b.contains("samsung") ->
                "Ayarlar → Pil ve cihaz bakımı → Pil → Uygulama güç yönetimi → Minis → Kısıtlanmamış"
            b.contains("huawei") || b.contains("honor") ->
                "Ayarlar → Pil → Uygulama başlatma yönetimi → Minis → Elle yönet → tümü açık"
            else ->
                "Ayarlar → Uygulamalar → Minis → Pil → Kısıtlama yok (pil optimizasyonundan muaf tut)"
        }
    }

    /** Kalıcılık testi: süreç öldükten sonra ne kaldı? */
    data class Survival(
        val installedPackages: Int,
        val expectedPackages: Int,
        val partialFiles: List<String>,
    ) {
        val complete: Boolean get() = partialFiles.isEmpty() && installedPackages >= expectedPackages

        fun report(): String = if (complete) {
            "katman sağlam: $installedPackages paket, yarım dosya yok"
        } else {
            "katman YARIM: $installedPackages/$expectedPackages paket, " +
                "${partialFiles.size} yarım dosya (${partialFiles.take(3).joinToString(", ")})"
        }
    }

    /**
     * Yarım kalan kurulumu **tanı**: `.part`, `.tmp`, boş dosya.
     *
     * Silmek yerine raporlamak: kullanıcı "yeniden dene" demeden bir şeyi yok
     * etmek, onun kurulumunu çalmak olur.
     */
    fun partialFiles(dir: File, max: Int = 20): List<String> {
        if (!dir.exists()) return emptyList()
        return dir.walkTopDown()
            .take(2_000)
            .filter { it.isFile && (it.name.endsWith(".part") || it.name.endsWith(".tmp") || it.length() == 0L) }
            .take(max)
            .map { it.relativeTo(dir).path }
            .toList()
    }
}
