package com.openminis.app.sandbox

import com.openminis.app.logging.AppLogger

/**
 * [g127 · 2026-12-08] Konuk `/tmp` sızıntısını temizle.
 *
 * Ayrı dosyada çünkü `PRootKernel` zaten mimari tavanının üzerinde; bir
 * temizlik yardımcısı için büyümesi yanlış olurdu.
 *
 * ## Ölçülen arıza
 * Her `apt`/`pip`/`gradle` çağrısı konuk `/tmp` altında dizin bırakıyor ve
 * rootfs güncellemelerinde `/tmp` KORUNUYOR → sızıntı kalıcı. `StaleTempSweeper`
 * çekirdeği (98 satır, 3 koruma, testli) yazılmış ama hiçbir yerden
 * çağrılmıyordu.
 *
 * ## Sorumluluk ayrımı
 * Karar [StaleTempSweeper]'ın (24 saat eşiği, symlink hedefi taranmaz,
 * beyaz liste). Burada yalnız dosya sistemi okunur ve plan uygulanır.
 */
private const val TAG = "TempSweep"

/**
 * [g127] `/tmp` sızıntısını temizle. **Kararı** [StaleTempSweeper] verir;
 * burada yalnız dosya sistemi okunur ve plan uygulanır.
 */
internal fun sweepStaleTemp(rootfsDir: java.io.File) {
    val tmp = java.io.File(rootfsDir, "tmp")
    if (!tmp.isDirectory) return
    val now = System.currentTimeMillis()
    val entries = (tmp.listFiles() ?: return).map { f ->
        StaleTempSweeper.Entry(
            name = f.name,
            modifiedAtMs = runCatching { f.lastModified() }.getOrNull()?.takeIf { it > 0 },
            isDirectory = f.isDirectory,
            isSymlink = runCatching {
                java.nio.file.Files.isSymbolicLink(f.toPath())
            }.getOrDefault(false),
            inUse = false,   // ölçülmedi — "kullanımda" uydurulmaz
        )
    }
    val plan = StaleTempSweeper.plan(entries, now)
    if (plan.isEmpty) {
        com.openminis.app.logging.AppLogger.info(TAG, "[tmp-sweep] ${plan.summary()}")
        return
    }
    var deleted = 0
    var bytes = 0L
    plan.delete.forEach { e ->
        val f = java.io.File(tmp, e.name)
        val size = runCatching { f.length() }.getOrDefault(0L)
        // Symlink: hedefi TARAMADAN sil (StaleTempSweeper'ın 2. koruması).
        val ok = runCatching { if (e.isDirectory && !e.isSymlink) f.deleteRecursively() else f.delete() }
            .getOrDefault(false)
        if (ok) { deleted++; bytes += size }
    }
    com.openminis.app.logging.AppLogger.info(
        TAG, "[tmp-sweep] $deleted girdi, ${bytes / 1024} KB · ${plan.summary()}",
    )
}
