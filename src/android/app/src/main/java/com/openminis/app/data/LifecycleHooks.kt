package com.openminis.app.data

import android.content.Context
import java.util.concurrent.TimeUnit

/**
 * [2026-12-06 · g67] **Yaşam döngüsü kancaları** — açılış/kapanış betiği.
 *
 * ## Ne işe yarar
 *
 * Kullanıcı uygulama açılırken ya da kapanırken bir kabuk komutu koşturmak
 * isteyebilir (yedek al, günlük döndür, bildirim gönder). Bugün bu ancak
 * zamanlanmış görevle oluyor; açılışa bağlanamıyor.
 *
 * ## Dört sınır (bilerek dar)
 *
 * 1. **Varsayılan kapalı.** Kanca yazılmadıkça hiçbir şey koşmaz.
 * 2. **Zaman aşımı zorunlu.** Açılışta koşan bir betik uygulamayı kilitleyemez.
 * 3. **Çıktı saklanır, sır maskelenir.**
 * 4. **Kapanışta koşan kanca "en iyi gayret"tir.** Android süreci öldürebilir;
 *    ekran bunu açıkça yazar — çalıştı garantisi vermeyiz.
 */
object LifecycleHooks {

    const val TIMEOUT_MS = 8_000L
    const val MAX_OUTPUT = 2_000

    private const val PREFS = "lifecycle_hooks"

    data class Hook(
        val enabled: Boolean = false,
        val command: String = "",
        val lastExit: Int? = null,
        val lastAt: Long = 0,
        val lastOutput: String = "",
    )

    private fun prefs(c: Context) =
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun start(c: Context): Hook = read(c, "start")
    fun stop(c: Context): Hook = read(c, "stop")

    private fun read(c: Context, key: String): Hook {
        val p = prefs(c)
        return Hook(
            enabled = p.getBoolean("${key}_on", false),
            command = p.getString("${key}_cmd", "").orEmpty(),
            lastExit = p.getInt("${key}_exit", Int.MIN_VALUE).takeIf { it != Int.MIN_VALUE },
            lastAt = p.getLong("${key}_at", 0),
            lastOutput = p.getString("${key}_out", "").orEmpty(),
        )
    }

    fun save(c: Context, key: String, enabled: Boolean, command: String) {
        prefs(c).edit()
            .putBoolean("${key}_on", enabled)
            .putString("${key}_cmd", command.trim())
            .apply()
    }

    fun record(c: Context, key: String, exit: Int, output: String) {
        prefs(c).edit()
            .putInt("${key}_exit", exit)
            .putLong("${key}_at", System.currentTimeMillis())
            .putString("${key}_out", mask(output.take(MAX_OUTPUT)))
            .apply()
    }

    /** Sır maskesi — log ekranındaki kuralın aynısı (tek kaynak ilkesi). */
    fun mask(raw: String): String = raw
        .replace(
            Regex(
                "((?:api[_-]?key|token|secret|password)\\s*[=:]\\s*)(\\S+)",
                RegexOption.IGNORE_CASE,
            ),
        ) { m -> m.groupValues[1] + "*".repeat(m.groupValues[2].length.coerceAtMost(12)) }
        .replace(Regex("sk-[A-Za-z0-9_\\-]{8,}")) { "sk-" + "*".repeat(8) }

    /**
     * Komutu koştur. **Engelleyicidir** — çağıran IO iş parçacığında çağırmalı.
     */
    fun run(c: Context, key: String, hook: Hook): Pair<Int, String> {
        if (!hook.enabled || hook.command.isBlank()) return -1 to "kanca kapalı"
        return runCatching {
            val p = ProcessBuilder("sh", "-c", hook.command).redirectErrorStream(true).start()
            val out = StringBuilder()
            val reader = Thread {
                runCatching {
                    p.inputStream.bufferedReader().forEachLine { line ->
                        if (out.length < MAX_OUTPUT) out.append(line).append('\n')
                    }
                }
            }
            reader.start()
            val done = p.waitFor(TIMEOUT_MS, TimeUnit.MILLISECONDS)
            if (!done) {
                runCatching { p.destroyForcibly() }
                record(c, key, -2, "[zaman aşımı ${TIMEOUT_MS}ms]")
                return -2 to "zaman aşımı (${TIMEOUT_MS}ms)"
            }
            reader.join(500)
            val exit = p.exitValue()
            val text = out.toString().ifBlank { "(çıktı yok)" }
            record(c, key, exit, text)
            exit to text
        }.getOrElse { e ->
            record(c, key, -3, e.message.orEmpty())
            -3 to (e.message ?: "başlatılamadı")
        }
    }
}
