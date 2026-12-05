package com.openminis.app.power

/**
 * [2026-12-05] **Canlı kaynak ölçeri** — "ne kadar RAM/CPU harcıyoruz".
 *
 * ## Ne ölçülür, ne ölçülemez (dürüstlük sözleşmesi)
 *
 * | Ölçüm | Yöntem | Güvenilirlik |
 * |---|---|---|
 * | Süreç RSS / PSS | `/proc/self/statm` · `Debug.getMemoryInfo` | kesin |
 * | Sistem boş RAM | `ActivityManager.MemoryInfo` | kesin |
 * | **Süreç CPU** | `/proc/self/stat` utime+stime farkı | kesin (kümülatif) |
 * | **Üye CPU** | yok — üye ayrı süreç değil, aynı süreçte coroutine | **ölçülemez** |
 * | GPU kullanımı | Android'de genel API **yok** | **ölçülemez** |
 *
 * Üye başına CPU, aynı süreçte koşan coroutine'ler için platformda bir sayaç
 * bırakmaz. Uydurma bir "üye CPU %12" yazmak, ölçüm olmayan yere sayı koymak
 * olurdu — bu depoda yasak. Üye için ölçülebilen üç şey var ve üçü de gerçek:
 *
 * 1. **Uçuştaki bayt** (istem + cevap metni) — bellek baskısının asıl kaynağı;
 * 2. **jeton** — sağlayıcının bildirdiği;
 * 3. **duvar saati** — ne kadar süredir çalışıyor.
 *
 * GPU için de aynı kural: `dumpsys gfxinfo` yalnız kare süresi verir ve her
 * cihazda çalışmaz; "GPU %40" yazmak tahmin olurdu. Ölçülmeyen satır
 * **"ölçülemiyor"** diye görünür — boş bırakmak, sıfır göstermekten dürüsttür.
 *
 * ## Neden saf ve neden `Clock`
 *
 * CPU yüzdesi iki okumanın **farkıdır**: yüzde, tek okumadan çıkmaz. Bu yüzden
 * sınıf son okumayı hatırlar ve [`sample`] çağrıları arasındaki farkı verir.
 * Zaman dışarıdan gelir (test edilebilir).
 */
class LiveResourceMeter(private val clockMs: () -> Long = System::currentTimeMillis) {

    data class Sample(
        /** Süreç özel bellek, MB. -1 = okunamadı. */
        val rssMb: Int = -1,
        /** Sistem geneli boş RAM, MB. -1 = okunamadı. */
        val freeRamMb: Int = -1,
        /** Toplam RAM, MB. -1 = okunamadı. */
        val totalRamMb: Int = -1,
        /** Bu örnekte süreç CPU yüzdesi (tek çekirdeğe göre). -1 = ilk örnek. */
        val cpuPercent: Int = -1,
        /** Süreç açılışından beri toplam CPU süresi, ms. */
        val cpuTotalMs: Long = -1,
        /** Uçuştaki üye sayısı (çağıran doldurur). */
        val liveMembers: Int = 0,
        /** Kaç ms'lik aralıkta ölçüldü; 0 = ilk örnek. */
        val windowMs: Long = 0,
        /** İş parçacığı sayısı — süreç baskısının en dürüst göstergesi. */
        val threads: Int = -1,
        val atMs: Long = 0,
    ) {
        /** Ölçülemeyenler: raporda açıkça yazılır, uydurulmaz. */
        val unmeasurable: List<String> get() = listOf("üye başına CPU", "GPU kullanımı")
    }

    private var lastCpuMs: Long = -1
    private var lastAtMs: Long = 0

    /**
     * Yeni örnek. `procReader` dosya okumayı bilir (Android'de `/proc`,
     * testte sahte). `null` dönerse o satır ölçülemedi sayılır.
     */
    fun sample(
        procReader: (String) -> String?,
        freeRamMb: Int,
        totalRamMb: Int,
        liveMembers: Int = 0,
        nowMs: Long = clockMs(),
    ): Sample {
        val statm = procReader("/proc/self/statm")
        val pageKb = 4 // aarch64 sayfa 4 KB; bilinmiyorsa en yaygın değer
        val rssMb = statm?.trim()?.split(' ')?.getOrNull(1)?.toLongOrNull()
            ?.let { (it * pageKb / 1024).toInt() } ?: -1

        val stat = procReader("/proc/self/stat")
        val cpuMs = stat?.let(::parseCpuMs) ?: -1
        val threads = stat?.substringAfterLast(')')?.trim()?.split(' ')?.getOrNull(17)?.toIntOrNull() ?: -1

        var cpuPercent = -1
        var windowMs = 0L
        if (cpuMs >= 0 && lastCpuMs >= 0 && nowMs > lastAtMs) {
            windowMs = nowMs - lastAtMs
            val used = cpuMs - lastCpuMs
            // Yüzde, tek çekirdeğe göre. 8 çekirdekte %800 tavan; kullanıcıya
            // "süreç 2.3 çekirdek kullanıyor" demek daha anlamlıysa çağıran
            // böler — burada ham değer durur.
            cpuPercent = ((used.toDouble() / windowMs.toDouble()) * 100.0).toInt()
                .coerceIn(0, 10_000)
        }
        if (cpuMs >= 0) {
            lastCpuMs = cpuMs
            lastAtMs = nowMs
        }
        return Sample(
            rssMb = rssMb,
            freeRamMb = freeRamMb,
            totalRamMb = totalRamMb,
            cpuPercent = cpuPercent,
            cpuTotalMs = cpuMs,
            liveMembers = liveMembers,
            windowMs = windowMs,
            threads = threads,
            atMs = nowMs,
        )
    }

    /** Örnekleri sıfırlar — yeni bir ölçüm penceresi (ekran açılışı). */
    fun reset() {
        lastCpuMs = -1
        lastAtMs = 0
    }

    companion object {
        /**
         * `/proc/<pid>/stat` → utime+stime (ms).
         *
         * Alan 14/15 (1 tabanlı) ama süreç adı boşluk ve parantez içerebilir:
         * `(WebView)  S 1 ...`. Bu yüzden ad **son** `)`den sonra atlanır; sabit
         * indeksle ayırmak, adı boşluklu bir süreçte tüm alanları kaydırır —
         * bu depoda bir kez yaşandı (`CtxInvariance`).
         */
        fun parseCpuMs(stat: String): Long {
            val tail = stat.substringAfterLast(')').trim()
            if (tail.isEmpty()) return -1
            val f = tail.split(' ')
            val utime = f.getOrNull(11)?.toLongOrNull() ?: return -1
            val stime = f.getOrNull(12)?.toLongOrNull() ?: return -1
            // USER_HZ 100: tik = 10 ms.
            return (utime + stime) * 10
        }
    }
}
