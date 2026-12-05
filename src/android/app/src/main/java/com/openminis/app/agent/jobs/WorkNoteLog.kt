package com.openminis.app.agent.jobs

import java.io.File

/**
 * [2026-12-05 · g34] **Ara-not defteri** — alt ajanın süreç ölümüne karşı tek
 * sigortası.
 *
 * ## Ölçülen arıza
 *
 * 18 dakikalık bir alt ajan 19m30s'de kesildi; 33 tur, 78,8k jeton girdi ve
 * ebeveyne **tek satır** kaldı. Transcript çocuğun kendi oturumunda yaşıyor ve
 * kesilince ebeveyne geçmiyor; `partial_output_available` yalnız son turun
 * metnini taşıyor. Yani 33 turun bulgusu tamamen kayboldu.
 *
 * `HelperRunner.openWorkNote()` modele "işini açıkta yap" diyordu — bu bir
 * **rica**ydı. Model uymazsa hiçbir şey olmuyordu. Bu dosya ricayı **koda**
 * çevirir: araç başarılı olduğunda satırı uygulama yazar, modelin iyi niyetine
 * bağlı kalmaz.
 *
 * ## Neden `EvidenceRecorder` değil
 *
 * `EvidenceRecorder` **bu oturumun** kanıtlarını tutar (dosya yazımı, komut) ve
 * ebeveyn onları okumaz. Buradaki defter **ebeveynin** okuyacağı yerdir:
 * `/var/minis/workspace/` — PRoot'un gördüğü, sohbetin de gördüğü tek ortak
 * alan.
 *
 * ## Kural: satır **kısa ve kaynaklı**
 *
 * "testler geçti" değil, "`./gradlew test` → 557 test, 1 hata". Defter bir
 * yaşam botudur, rapor değil: okununca ne yapıldığı anlaşılmalı, süsü olmamalı.
 *
 * ## Tavan
 *
 * [MAX_LINES] satırdan sonra **en eski** satırlar düşer ve başa tek satır
 * "n satır düştü" yazılır — sessiz kırpma, "hiç yazılmamış" gibi okunur.
 */
object WorkNoteLog {

    const val MAX_LINES = 200
    const val MAX_LINE_CHARS = 180

    /** Ebeveynin okuyacağı dosya adı. Sabit: aramak zorunda kalmasın. */
    const val FILE_NAME = "notes-ajan.md"

    /** Hangi araçlar satır üretir. Diğerleri (plan, note, memory) zaten kayıt tutar. */
    private val RECORDED = setOf(
        "shell_execute", "file_read", "file_write", "file_edit",
        "browser_use", "web_fetch", "read_image",
    )

    /**
     * Araç sonucundan **tek satır** üretir; üretilemiyorsa null (boş satır
     * yazmak defteri gürültüye çevirir).
     */
    fun lineFor(
        tool: String,
        argsJson: String,
        output: String,
        success: Boolean,
        turn: Int,
    ): String? {
        if (tool !in RECORDED) return null
        val body = output.trim().replace('\n', ' ').replace(Regex("\\s+"), " ")
        if (body.isEmpty()) return null
        val subject = subjectOf(tool, argsJson)
        val mark = if (success) "✓" else "✗"
        val head = if (subject.isNotBlank()) "$mark $tool($subject)" else "$mark $tool"
        return "T$turn $head → ${body.take(MAX_LINE_CHARS - head.length - 12)}"
    }

    /** Komut / yol: defterde ne üzerinde çalışıldığı görünsün. */
    private fun subjectOf(tool: String, argsJson: String): String {
        val key = when (tool) {
            "shell_execute" -> "command"
            "browser_use" -> "url"
            else -> "path"
        }
        val rx = Regex("\"" + key + "\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"")
        val raw = rx.find(argsJson)?.groupValues?.getOrNull(1) ?: return ""
        return raw.replace("\\n", " ").take(60)
    }

    /**
     * Satırı dosyaya ekler. Dönüş: yazıldı mı.
     *
     * Hata **yutulmaz ama yükseltilmez**: araç sonucunu kaydedememek, aracın
     * kendisini başarısız yapmamalı (bu depoda `LessonRecorder` aynı kuralı
     * izler). Çağıran `false` görürse loglar.
     */
    fun append(dir: File, line: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        val clean = line.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return false
        return runCatching {
            if (!dir.exists() && !dir.mkdirs()) return false
            val file = File(dir, FILE_NAME)
            val existing = if (file.exists()) file.readLines() else emptyList()
            val stamped = "- ${stamp(nowMs)} $clean"
            val kept = (existing + stamped).let { all ->
                if (all.size <= MAX_LINES + 1) all else all.takeLast(MAX_LINES)
            }
            val dropped = (existing + stamped).size - kept.size
            val head = if (dropped > 0) listOf("# Ara-not ($dropped eski satır düştü)") else listOf("# Ara-not")
            file.writeText((head + kept).joinToString("\n") + "\n")
            true
        }.getOrDefault(false)
    }

    /**
     * Saat damgası. **UTC değil, günün saati**: defteri okuyan "sabah mı akşam
     * mı" bilmek ister; epoch dakikası hiçbir şey söylemez.
     */
    private fun stamp(ms: Long): String {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
        return String.format(
            "%02d:%02d",
            cal.get(java.util.Calendar.HOUR_OF_DAY),
            cal.get(java.util.Calendar.MINUTE),
        )
    }
}
