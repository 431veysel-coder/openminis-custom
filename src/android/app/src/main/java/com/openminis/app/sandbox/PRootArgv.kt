package com.openminis.app.sandbox

/**
 * [2026-12-06 · g50] **PRootArgv — tek kurucu.**
 *
 * ## Ölçülen arıza
 *
 * Aynı argv dizisi **dört** yerde elle yazılmıştı: `PRootKernel:807`,
 * `PersistentShell:242`, `FreshProcessShell:267`, `TerminalSession:480`.
 * `.117`'de `--kill-on-exit` yalnız **birine** eklendi — diğer üç yol onu
 * bilmedi. Yani aynı özellik yola göre açık ya da kapalı oluyordu ve bunu
 * hiçbir test söylemiyordu.
 *
 * ## Kural
 *
 * Dizi burada **bir kez** kurulur. Yol özel bir şey eklemek istiyorsa
 * [withExtra] ile ekler — kopyalamaz. `--kill-on-exit` **her zaman** eklenir
 * (g7'nin ölçülmüş kararı: sahipsiz proot çocuğu = yarım kurulum).
 */
object PRootArgv {

    /** Proot'un kendisi. */
    const val PROOT = "proot"

    /**
     * Ortak argümanlar — **sıra önemli**.
     *
     * `-0` (sahte kök) `--link2symlink`'ten önce gelir: sonra gelirse bazı
     * sürümlerde sembolik link çözümü kök sahipliğine takılıyor.
     */
    val COMMON: List<String> = listOf(
        "--link2symlink",
        "-0",
        "--kill-on-exit",
    )

    /**
     * Tam argv.
     *
     * @param rootfs konuk kökü
     * @param tmpDir konuk `TMPDIR` (Ubuntu'nun ön koşulu, `.117`'de ölçüldü)
     * @param binds `kaynak:hedef` bağları, sırayla
     * @param workdir konuk çalışma dizini
     * @param command konukta koşacak komut (`sh -c ...`)
     */
    fun build(
        rootfs: String,
        tmpDir: String = "/tmp",
        binds: List<String> = emptyList(),
        workdir: String = "/",
        command: List<String> = listOf("sh"),
    ): List<String> = buildList {
        add(PROOT)
        addAll(COMMON)
        // TMPDIR her yol için: yalnız apt yolunda vermek, diğer yollarda
        // konuğun kendi /tmp'sine yazmasına ve sızıntıya yol açıyordu (g45).
        add("-r"); add(rootfs)
        add("-b"); add("/dev:/dev")
        add("-b"); add("/proc:/proc")
        add("-b"); add("/sys:/sys")
        binds.forEach { b ->
            val (src, dst) = if (b.contains(':')) b.split(':', limit = 2) else listOf(b, b)
            add("-b"); add("$src:$dst")
        }
        add("-w"); add(workdir)
        add("/usr/bin/env")
        add("TMPDIR=$tmpDir")
        addAll(command)
    }

    /** Yol özel bir şey ekliyor — kopyalamadan. */
    fun withExtra(extra: List<String>, base: List<String> = COMMON): List<String> = base + extra

    /**
     * Kritik bayrak gerçekten var mı — **kapı bunu okur.**
     *
     * Bir dosya argv'yi elle kuruyorsa (kopya), bu kontrol o dosyada
     * `--kill-on-exit` görmeyebilir; o zaman ihmal ortaya çıkar.
     */
    fun hasKillOnExit(argv: List<String>): Boolean = argv.contains("--kill-on-exit")
}
