package com.openminis.app.sandbox

import android.content.Context
import java.io.File

/**
 * [2026-12-06 · g56] **İki kök dizin — yerleşim, kurulu olma, çıkarma süresi.**
 *
 * ## Neden ayrı sınıf
 *
 * Kök dizin bugüne kadar tek bir yerde, sabit adla (`filesDir/alpine-rootfs`)
 * yaşıyordu. Ubuntu eklenince iki kök yan yana duracak ve **hangi kökün
 * kullanılacağı** tek bir karardan gelmeli — `if (isUbuntu)` serpintisi bu
 * depoda daha önce çürüdü (g35 dersi).
 *
 * ## Karar: iki kök AYNI anda kurulabilir, varsayılan değişmez
 *
 * Alpine APK'ya gömülü (3.68 MB) ve bugünkü davranışın tamamı ona dayanıyor.
 * Ubuntu **indirmeli** (g55) ve isteğe bağlı. Bu yüzden:
 *  - `Distros.current()` varsayılan olarak Alpine kalır,
 *  - Ubuntu kuruluysa dizini durur ve silinmez (kullanıcı 1.1 GB indirdi),
 *  - geçiş bir **tercih**tir, kurulum değil.
 *
 * ## Ölçülen süre neden kaydedilir
 *
 * Ölçüm (2026-12-06): Alpine tar çıkarma 5.0 s, Ubuntu kök 105 MB. 105 MB'lık
 * bir tar'ın telefonda ne kadar sürdüğü **kullanıcıya gösterilmeden** "Ubuntu
 * kuruluyor" demek, ilerleme çubuğu olmayan bir bekleme demek. Süre her
 * kurulumda ölçülür ve tercih dosyasına yazılır; ikinci kurulumda tahmin
 * yerine gerçek sayı gösterilir.
 */
object GuestRoots {

    private const val PREFS = "guest_roots"
    private const val KEY_PREFIX = "extract_ms_"

    /** Kök dizin: `filesDir/<dağıtımın adı>`. */
    fun rootDirFor(context: Context, distro: GuestDistro = Distros.current()): File =
        File(context.filesDir, distro.rootfsDirName)

    /**
     * Kurulu mu — **işaret dosyası** ile.
     *
     * Var olan dizin "kurulu" demek değil: yarıda kalmış bir çıkarma da dizin
     * bırakır. İşaret dosyası çıkarma **bittikten sonra** yazılır, yani onun
     * varlığı "bu kök kullanılabilir" sözüdür.
     */
    fun installed(context: Context, distro: GuestDistro): Boolean {
        val dir = rootDirFor(context, distro)
        return File(dir, MARKER).exists() && dir.isDirectory
    }

    /** Çıkarma tamamlandığında çağrılır; işaret yazılır. */
    fun markInstalled(context: Context, distro: GuestDistro): Boolean = runCatching {
        val dir = rootDirFor(context, distro)
        dir.mkdirs()
        File(dir, MARKER).writeText(distro.id)
        true
    }.getOrDefault(false)

    /** Diskte kapladığı yer (bayt). Dizin yoksa 0 — "bilinmiyor" değil. */
    fun sizeBytes(context: Context, distro: GuestDistro): Long {
        val dir = rootDirFor(context, distro)
        if (!dir.isDirectory) return 0L
        return runCatching {
            dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
        }.getOrDefault(0L)
    }

    // ── Çıkarma süresi ──────────────────────────────────────────────────────

    /** Ölçülen süreyi yazar (ms). */
    fun recordExtractMs(context: Context, distro: GuestDistro, ms: Long) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_PREFIX + distro.id, ms).apply()
        }
    }

    /**
     * Bilinen süre (ms); hiç ölçülmediyse `null`.
     *
     * `null` ile `0` ayrı şeydir: 0 "ölçüldü ve anında bitti" demek olurdu.
     * Bu ayrım `reportedTokens` dersinden geliyor — ölçülmemiş değer 0 yazılmaz.
     */
    fun extractMs(context: Context, distro: GuestDistro): Long? {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.contains(KEY_PREFIX + distro.id)) return null
        val v = prefs.getLong(KEY_PREFIX + distro.id, -1L)
        return if (v > 0L) v else null
    }

    /** Seçim ekranı için tek satırlık özet. */
    data class Summary(
        val distro: GuestDistro,
        val installed: Boolean,
        val sizeBytes: Long,
        val extractMs: Long?,
    ) {
        /** Kullanıcıya gösterilecek boyut; kurulu değilse "—". */
        val sizeLabel: String
            get() = if (!installed) "—" else "${sizeBytes / (1024 * 1024)} MB"

        /** Geçen süre; ölçülmediyse null (tahmin yazılmaz). */
        val timeLabel: String?
            get() = extractMs?.let { "${it / 1000.0} sn" }
    }

    fun summaries(context: Context): List<Summary> = Distros.available().map { d ->
        Summary(
            distro = d,
            installed = installed(context, d),
            sizeBytes = sizeBytes(context, d),
            extractMs = extractMs(context, d),
        )
    }

    /** Çıkarma işareti dosyasının adı. */
    const val MARKER = ".guest-ready"
}
