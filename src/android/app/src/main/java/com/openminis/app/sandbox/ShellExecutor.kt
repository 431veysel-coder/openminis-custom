package com.openminis.app.sandbox

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.BufferedReader
import java.io.InputStreamReader
import java.nio.charset.StandardCharsets

/**
 * Executes shell commands inside the PRoot sandbox via ProcessBuilder.
 * Corresponds to iOS ISHShellExecutor.
 */
object ShellExecutor {

    private const val TAG = "ShellExecutor"
    private const val DEFAULT_TIMEOUT_MS = 600_000L // 10 minutes

    data class ShellResult(
        val output: String,
        val exitCode: Int,
        val durationMs: Long
    )

    /** The currently running process, if any. Can be destroyed to stop execution. */
    @Volatile
    var currentProcess: Process? = null
        private set

    /**
     * Execute a command inside the PRoot sandbox.
     *
     * @param context Android context for resolving PROOT_TMP_DIR
     * @param command Shell command string to execute
     * @param timeout Timeout in milliseconds (default 10 minutes)
     * @param environment Additional environment variables
     * @param lineCallback Called for each line of output (on IO dispatcher)
     * @return ShellResult with combined stdout+stderr, exit code, and duration
     */
    suspend fun execute(
        context: Context,
        command: String,
        // [37126] Varsayılan artık **komuta göre**: politika `.0`'dan beri
        // yazılıydı ama hiçbir çağıran onu sormuyordu (ölçüldü: 0 çağrı), yani
        // `gradle build` de `ls` de aynı 10 dakikayı alıyordu. Kotlin'de
        // varsayılan değer önceki parametreyi okuyabildiği için düzeltme
        // çağrı yerlerine dokunmadan geçerli; açıkça süre veren çağıran
        // etkilenmez.
        timeout: Long = ShellTimeoutPolicy.forCommand(command),
        environment: Map<String, String> = emptyMap(),
        lineCallback: ((String) -> Unit)? = null
    ): ShellResult = withContext(Dispatchers.IO) {
        check(PRootKernel.isBooted) { "PRootKernel must be booted before executing commands" }

        if (timeout != ShellTimeoutPolicy.DEFAULT_TIMEOUT_MS) {
            // Sınıf sessiz kalmasın: "bu komut neden uzun sürdü" sorusunun
            // cevabı günlükte olsun.
            com.openminis.app.logging.AppLogger.info(
                TAG,
                "[timeout] ${ShellTimeoutPolicy.tierOf(command)} -> ${timeout / 1000}s · " +
                    command.take(60),
            )
        }
        // [g96 · 2026-12-07] Uzun iş koruması. Ölçülen arıza: TermuxKeepAlive
        // çekirdeği yazıldı, hiçbir yerden çağrılmadı — R8 attı. Uzun bir
        // `apk add` arka plana geçince yarıda kesiliyor, kullanıcı "yarım
        // kurulmuş" ortam buluyordu; sebep hiçbir yerde yazmıyordu.
        // Kural: koruma EKSİKSE bunu logla ve sonucu bildir (sessiz kalma).
        val keepPlan = TermuxKeepAlive.plan(
            estimatedMs = timeout,
            killOnExit = true,        // PRootArgv.COMMON her yolda taşıyor (g50)
            foreground = false,       // ön plan servisi yok: uzun iş arka planda ölebilir
            batteryExempt = false,    // ölçülmedi — uydurmuyoruz
        )
        if (keepPlan.needed.isNotEmpty()) {
            com.openminis.app.logging.AppLogger.info(
                TAG,
                "[keepalive] ${keepPlan.verdict()} · ${keepPlan.note} · cmd=${command.take(50)}",
            )
        }

        val first = runOnce(context, command, timeout, environment, lineCallback, noSeccomp = false)

        // [T-android-seccomp-selfheal / GH#186] If the child died on an early
        // fatal signal with no output at all, the host kernel's seccomp fast
        // path is the prime suspect — retry once without it. Gated hard so a
        // normal failing command is never re-run; see SeccompFallbackPolicy.
        // [g97 · 2026-12-07] Başarısız sonucu teşhis için hatırla. Ölçülen
        // arıza: ShellDeathTail yazıldı, hiçbir yerden çağrılmadı — kullanıcı
        // "komut başarısız" görüyordu, sebep hiçbir yerde görünmüyordu.
        if (first.exitCode != 0) {
            runCatching { ShellDeathTailStore.record(first.output, first.exitCode) }
        }

        if (!SeccompFallbackPolicy.shouldRetryWithoutSeccomp(
                exitCode = first.exitCode,
                durationMs = first.durationMs,
                producedOutput = first.output.isNotEmpty(),
                alreadyRetried = false,
            )
        ) {
            return@withContext first
        }

        com.openminis.app.logging.AppLogger.warning(
            TAG,
            SeccompFallbackPolicy.retryLogLine(first.exitCode, first.durationMs, "shell command"),
        )
        // The retry deliberately reuses the caller's lineCallback: the first
        // attempt produced no output (that is a precondition of retrying), so
        // there is nothing to duplicate.
        val retried = runOnce(context, command, timeout, environment, lineCallback, noSeccomp = true)
        if (retried.exitCode == 0) {
            com.openminis.app.logging.AppLogger.warning(
                TAG,
                "[proot-retry] succeeded with ${SeccompFallbackPolicy.NO_SECCOMP_ENV}=1 — " +
                    "this device needs the seccomp workaround (GH#186)",
            )
        }
        // Whatever the retry returned is what the caller sees: if it failed
        // too, the error surfaces normally rather than being swallowed.
        retried
    }

    /**
     * One proot invocation. Split out of [execute] so the GH#186 seccomp
     * fallback can re-run the identical command instead of duplicating the
     * spawn/plumbing logic.
     */
    private suspend fun runOnce(
        context: Context,
        command: String,
        timeout: Long,
        environment: Map<String, String>,
        lineCallback: ((String) -> Unit)?,
        noSeccomp: Boolean,
    ): ShellResult = withContext(Dispatchers.IO) {
        val prootCommand = PRootKernel.buildProotCommand(command)

        Log.d(TAG, "Executing: $command")

        val startTime = System.currentTimeMillis()

        val processBuilder = ProcessBuilder(prootCommand)
        processBuilder.redirectErrorStream(true)

        // Set required environment for PRoot
        val env = processBuilder.environment()
        env["PROOT_TMP_DIR"] = PRootKernel.getProotTmpDir(context).absolutePath
        if (PRootKernel.nativeLibDir.isNotEmpty()) {
            env["LD_LIBRARY_PATH"] = PRootKernel.nativeLibDir
        }
        if (PRootKernel.prootLoaderPath.isNotEmpty()) {
            env["PROOT_LOADER"] = PRootKernel.prootLoaderPath
        }
        if (PRootKernel.prootLoader32Path.isNotEmpty()) {
            env["PROOT_LOADER_32"] = PRootKernel.prootLoader32Path
        }

        // Apply custom environment from PRootKernel
        for ((key, value) in PRootKernel.customEnvironment) {
            env[key] = value
        }
        // [T-net-android-phase3] Settings > Network "Shell" route: proxy
        // variables for the local entry (empty = direct, unchanged). Before
        // the caller's / user's own variables, which may override them.
        env.putAll(com.openminis.app.network.NetworkShellEnvironment.proxyVariables())

        // Apply per-call environment overrides
        for ((key, value) in environment) {
            env[key] = value
        }

        // [g45] Konuk TMPDIR sabit: konukta /tmp, host cache dizini DEĞİL.
        // Per-call override'lardan SONRA: apt/pip çağrısı TMPDIR taşısa bile
        // misafirin kendi /tmp'si kazanır (kaynak: tall-1997/OpenMinis-Linux).
        PRootKernel.pinGuestTmp(env)

        // [T-android-seccomp-selfheal / GH#186] Applied last so nothing above
        // can clobber it on the retry attempt.
        if (noSeccomp) {
            env[SeccompFallbackPolicy.NO_SECCOMP_ENV] = SeccompFallbackPolicy.NO_SECCOMP_VALUE
        }

        val output = StringBuilder()
        var exitCode = -1

        try {
            withTimeout(timeout) {
                // [T-shell-stall-yes-head] SIGPIPE unblocked in the child; see SpawnSignalMask.
                val process = SpawnSignalMask.start(processBuilder)
                currentProcess = process

                try {
                    // Read raw chars to preserve \r for TerminalSanitizer CR-folding.
                    // readLine() would consume \r as line terminator, losing progress overwrites.
                    InputStreamReader(process.inputStream, StandardCharsets.UTF_8).use { reader ->
                        val buf = CharArray(4096)
                        var lastLineForCallback = StringBuilder()
                        var n: Int
                        while (reader.read(buf).also { n = it } != -1) {
                            output.append(buf, 0, n)
                            // Feed lines to callback for UI updates
                            if (lineCallback != null) {
                                for (i in 0 until n) {
                                    val c = buf[i]
                                    if (c == '\n') {
                                        lineCallback.invoke(lastLineForCallback.toString())
                                        lastLineForCallback.clear()
                                    } else if (c != '\r') {
                                        lastLineForCallback.append(c)
                                    }
                                }
                            }
                        }
                        if (lineCallback != null && lastLineForCallback.isNotEmpty()) {
                            lineCallback.invoke(lastLineForCallback.toString())
                        }
                    }

                    exitCode = process.waitFor()
                } finally {
                    currentProcess = null
                }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            Log.w(TAG, "Command timed out after ${timeout}ms: $command")
            currentProcess?.destroyForcibly()
            currentProcess = null
            output.appendLine("\n[Command timed out after ${timeout / 1000}s]")
            exitCode = 124 // Standard timeout exit code
        } catch (e: Exception) {
            Log.e(TAG, "Command failed: $command", e)
            currentProcess?.destroyForcibly()
            currentProcess = null
            output.appendLine("\n[Error: ${e.message}]")
            exitCode = -1
        }

        val durationMs = System.currentTimeMillis() - startTime
        Log.d(TAG, "Command completed in ${durationMs}ms with exit code $exitCode")

        ShellResult(
            output = output.toString().trimEnd(),
            exitCode = exitCode,
            durationMs = durationMs
        )
    }

    /**
     * Forcibly destroy the currently running process.
     */
    fun destroyCurrent() {
        currentProcess?.let { process ->
            Log.i(TAG, "Destroying current process")
            process.destroyForcibly()
            currentProcess = null
        }
    }
}
