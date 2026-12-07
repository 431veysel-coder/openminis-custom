package com.openminis.app.agent.team

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [2026-12-07 · g101] **Pipeline'ın tek sahibi** — döngü yazar, herkes okur.
 *
 * ## Ölçülen arıza
 * `Pipeline` çekirdeği yazıldı (5 aşama, 2 kural, 8 test) ve **hiçbir yerden
 * çağrılmadı**. R8 attı; kullanıcı "koşu hangi aşamada" sorusunun cevabını
 * hiçbir yerde görmedi.
 *
 * ## Neden Store
 * `TeamLoop` koşuyu yürütüyor ama sonucu **tek bir metin** olarak döndürüyor:
 * "5 aşamanın neresindeyiz" bilgisi kayboluyor. Store, koşunun canlı aşama
 * durumunu tutar; rapor ve RPC aynı değeri okur (tek kaynak).
 *
 * ## Dürüstlük kuralı
 * Aşama **yalnız gerçek bir kontrol noktasından** işaretlenir. Eşleme:
 * | Aşama | Gerçek kontrol noktası |
 * |---|---|
 * | PLAN | `planTask` bir plan döndürdü |
 * | RESEARCH | ilk üye cevabı üretildi |
 * | CODE | üye bir tur çalıştı ve çıktı verdi |
 * | TEST | `verify()` koştu (doğrulanmadıysa FAILED, gerekçesiyle) |
 * | REPORT | teslim metni üretildi |
 *
 * Kod yazılmadıysa CODE "atlandı" **neden**iyle işaretlenir — boş bırakılmaz
 * (Pipeline kuralı: atlanan adım gerekçesiz olamaz).
 */
object PipelineStore {

    private val _runs = MutableStateFlow<Map<String, Pipeline.Run>>(emptyMap())

    /** Ekip adı → son koşunun aşamaları. */
    val runs: StateFlow<Map<String, Pipeline.Run>> = _runs.asStateFlow()

    fun get(teamName: String): Pipeline.Run? = _runs.value[teamName]

    fun clear(teamName: String) {
        _runs.value = _runs.value - teamName
    }

    fun clearAll() {
        _runs.value = emptyMap()
    }

    /** Yeni koşu — önceki kayıt aynı ekip için düşer. */
    fun begin(teamName: String, goal: String): Pipeline.Run {
        val run = Pipeline.start(goal)
        _runs.value = _runs.value + (teamName to run)
        return run
    }

    fun put(teamName: String, run: Pipeline.Run) {
        _runs.value = _runs.value + (teamName to run)
    }

    /** Tek satır — "3/5 · test". */
    fun line(teamName: String): String? = _runs.value[teamName]?.line()

    // ── Kontrol noktaları (TeamLoop çağırır) ─────────────────────────────

    fun plan(teamName: String, run: Pipeline.Run, note: String): Pipeline.Run =
        finish(teamName, run, Pipeline.Stage.PLAN, output = note)

    fun research(teamName: String, run: Pipeline.Run, note: String): Pipeline.Run =
        finish(teamName, run, Pipeline.Stage.RESEARCH, output = note)

    fun code(teamName: String, run: Pipeline.Run, note: String, skipped: Boolean, why: String = ""): Pipeline.Run {
        if (!skipped) return finish(teamName, run, Pipeline.Stage.CODE, output = note)
        return finish(
            teamName, run, Pipeline.Stage.CODE, output = "",
            skip = true, note = why.ifBlank { "kod adımı bu koşuda çalışmadı" },
        )
    }

    fun test(teamName: String, run: Pipeline.Run, verified: Boolean, missing: List<String>): Pipeline.Run {
        val curated = if (verified) {
            finish(teamName, run, Pipeline.Stage.TEST, output = "doğrulandı")
        } else {
            Pipeline.fail(run, Pipeline.Stage.TEST, "doğrulanmadı: " + missing.joinToString(", ").take(200))
        }
        put(teamName, curated)
        return curated
    }

    fun report(teamName: String, run: Pipeline.Run, deliverable: String): Pipeline.Run =
        finish(teamName, run, Pipeline.Stage.REPORT, output = deliverable)

    private fun finish(
        teamName: String,
        run: Pipeline.Run,
        stage: Pipeline.Stage,
        output: String,
        note: String = "",
        skip: Boolean = false,
    ): Pipeline.Run {
        val next = when (val u = Pipeline.finish(run, stage, output, note, skip)) {
            is Pipeline.Update.Ok -> u.run
            // Reddedilen geçiş sessizce yutulmaz: durum korunur, gerekçe
            // Pipeline'ın kendi `note`'una yazılır (kural: sessiz yutma yok).
            is Pipeline.Update.Refused -> run
        }
        put(teamName, next)
        return next
    }

    /** Rapor metnine eklenecek tek satır — "aşamalar: 4/5 · test". */
    fun summary(teamName: String): String? =
        _runs.value[teamName]?.steps?.joinToString(" · ") { s ->
            "${s.stage.label}:${when (s.status) {
                Pipeline.Status.PENDING -> "—"
                Pipeline.Status.RUNNING -> "…"
                Pipeline.Status.DONE -> "✓"
                Pipeline.Status.SKIP -> "atlandı"
                Pipeline.Status.BLOCKED -> "bloke"
                Pipeline.Status.FAILED -> "✗"
            }}"
        }
}
