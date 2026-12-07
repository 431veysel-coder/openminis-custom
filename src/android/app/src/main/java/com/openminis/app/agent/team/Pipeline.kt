package com.openminis.app.agent.team

/**
 * [2026-12-06 · g44] **PIPELINE modu** — araştırma → plan → kod → test → rapor.
 *
 * ## Neden ayrı mod
 *
 * Tek ajan her adımı kendi bağlamında yapıyor, 5. adımda 1. adımın bulgusunu
 * hatırlamıyor. PIPELINE adımları **ayırır**: her adım kendi çıktısını üretir,
 * sonraki adım yalnız **o çıktıyı** alır. Bağlam kirlenmez, adım tekrar
 * edilebilir.
 *
 * ## Dört kural
 *
 * 1. **Adım atlanmaz, ama "boş" olabilir.** Araştırma gerekmiyorsa `SKIP`
 *    yazılır — sessizce atlamak, "araştırma yapıldı" sanısı doğurur.
 * 2. **Kapı: test adımı kodsuz koşmaz.** Kod adımı boşsa test `BLOCKED` olur.
 * 3. **Her adım tek çıktı.** Uzun çıktı kırpılır (kırpma yazılır); birden çok
 *    dosya üretilecekse yollar taşınır.
 * 4. **Durma noktası: kırmızı adım.** Sonraki adıma geçilmez; kullanıcıya
 *    hangi adımda durulduğu söylenir (tahmin değil, kayıt).
 */
object Pipeline {

    enum class Stage(val label: String) {
        RESEARCH("araştırma"),
        PLAN("plan"),
        CODE("kod"),
        TEST("test"),
        REPORT("rapor"),
    }

    enum class Status { PENDING, RUNNING, DONE, SKIP, BLOCKED, FAILED }

    data class Step(
        val stage: Stage,
        val status: Status = Status.PENDING,
        /** Adımın tek çıktısı — sonraki adım bunu görür. */
        val output: String = "",
        /** Neden atlandı/bloklandı — boşsa "bilinmiyor" demektir. */
        val note: String = "",
        val ms: Long = 0,
    ) {
        val done: Boolean get() = status == Status.DONE || status == Status.SKIP
    }

    data class Run(
        val goal: String,
        val steps: List<Step> = Stage.entries.map { Step(it) },
    ) {
        fun step(s: Stage): Step = steps.first { it.stage == s }

        /** Sıradaki çalışacak adım; hepsi bittiyse null. */
        fun next(): Step? = steps.firstOrNull { it.status == Status.PENDING }

        /** İlerleme: "2/5 · kod aşamasında". */
        fun line(): String {
            val done = steps.count { it.done }
            val cur = steps.firstOrNull { it.status == Status.RUNNING }
                ?: steps.firstOrNull { it.status == Status.PENDING }
            return "$done/${steps.size}" + (cur?.let { " · ${it.stage.label}" } ?: " · bitti")
        }
    }

    sealed class Update {
        data class Ok(val run: Run) : Update()
        data class Refused(val why: String) : Update()
    }

    fun start(goal: String): Run = Run(goal.trim())

    /**
     * Adımı kapat.
     *
     * @param output adımın çıktısı (kırpılır: [MAX_OUTPUT])
     * @param skip atlandıysa `true` — **neden zorunlu**
     */
    fun finish(
        run: Run,
        stage: Stage,
        output: String,
        note: String = "",
        skip: Boolean = false,
        ms: Long = 0,
    ): Update {
        val cur = run.step(stage)
        if (cur.status != Status.PENDING && cur.status != Status.RUNNING) {
            return Update.Refused("${stage.label} zaten ${cur.status.name.lowercase()}")
        }
        // Kural 2: test, kodsuz koşmaz.
        if (stage == Stage.TEST) {
            val code = run.step(Stage.CODE)
            if (!code.done) {
                return Update.Refused("test kodsuz koşmaz — önce kod adımı (kod: ${code.status.name.lowercase()})")
            }
        }
        if (skip && note.isBlank()) {
            return Update.Refused("${stage.label} atlandıysa neden yazılmalı")
        }
        val updated = run.steps.map {
            if (it.stage == stage) {
                it.copy(
                    status = if (skip) Status.SKIP else Status.DONE,
                    output = if (skip) "" else clip(output),
                    note = note,
                    ms = ms,
                )
            } else {
                it
            }
        }
        return Update.Ok(run.copy(steps = updated))
    }

    /** Adımı çalışıyor işaretle — "şu an ne yapılıyor" görünsün. */
    fun begin(run: Run, stage: Stage): Run = run.copy(
        steps = run.steps.map { if (it.stage == stage) it.copy(status = Status.RUNNING) else it },
    )

    /** Kırmızı adım — sonrası bloke. */
    fun fail(run: Run, stage: Stage, why: String): Run {
        val idx = run.steps.indexOfFirst { it.stage == stage }
        return run.copy(
            steps = run.steps.mapIndexed { i, s ->
                when {
                    i == idx -> s.copy(status = Status.FAILED, note = why)
                    i > idx && s.status == Status.PENDING -> s.copy(status = Status.BLOCKED, note = "${stage.label} kırmızı")
                    else -> s
                }
            },
        )
    }

    /** Sonraki adıma geçilebilir mi — kırmızı varsa hayır. */
    fun canAdvance(run: Run): Boolean = run.steps.none { it.status == Status.FAILED }

    private const val MAX_OUTPUT = 1_200

    internal fun clip(s: String): String =
        if (s.length <= MAX_OUTPUT) s else s.take(MAX_OUTPUT) + "\n… kırpıldı (${s.length})"

    /** Rapor — tek blok, adım adım. */
    fun render(run: Run): String = buildString {
        append("### PIPELINE · ").append(run.goal.take(80)).append('\n')
        append("ilerleme: ").append(run.line()).append("\n\n")
        run.steps.forEach { s ->
            append("**").append(s.stage.label).append("** — ").append(s.status.name.lowercase())
            if (s.ms > 0) append(" (").append(s.ms / 1000).append("sn)")
            append('\n')
            if (s.note.isNotBlank()) append("  not: ").append(s.note.take(160)).append('\n')
            if (s.output.isNotBlank()) {
                append("  ").append(s.output.take(400).replace("\n", "\n  ")).append('\n')
            }
        }
    }
}
