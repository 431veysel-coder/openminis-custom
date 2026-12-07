package com.openminis.app.sandbox

/**
 * [2026-12-06 · g47] **ShellDeathTail** — proot öldüğünde teşhis.
 *
 * ## Ölçülen arıza
 *
 * `proot` öldüğünde kullanıcı yalnız "komut başarısız" görüyordu. Hata izi
 * çıktının **sonunda** olduğu için, kırpılan günlüklerde tamamen kayboluyordu:
 * 3 000 satırlık `apk add` çıktısının son 10 satırı asıl sebepti, ama log 500
 * satıra kırpılınca o 10 satır gitti.
 *
 * ## Kural: HEAD + TAIL, **ikisi de** kırpılmış
 *
 * Bir süreç öldüğünde iki soru sorulur:
 *  1. **Ne yapıyordu?** → baştan ilk satırlar (komut, ilk hata).
 *  2. **Neden öldü?** → sondan son satırlar (sinyal, OOM, exit code).
 *
 * Ortayı kırpmak güvenli; başı ya da sonu kırpmak teşhisi öldürür. Bu yüzden
 * [tail] ortayı atar ve **atılan satır sayısını yazar**.
 */
object ShellDeathTail {

    /** Ölüm sinyalleri — kullanıcıya anlamlı cümle olarak çevrilir. */
    private val SIGNALS = mapOf(
        "Killed" to "OOM ya da sistem öldürdü (SIGKILL)",
        "Segmentation fault" to "bellek erişim hatası (SIGSEGV)",
        "Aborted" to "abort (SIGABRT)",
        "Terminated" to "sonlandırıldı (SIGTERM)",
        "Illegal instruction" to "geçersiz komut (SIGILL)",
        "proot info: vpid" to "proot kendi izini bıraktı",
        "No space left on device" to "disk dolu",
        "Cannot allocate memory" to "bellek yetersiz",
    )

    data class Diagnosis(
        val exitCode: Int?,
        val signal: String?,
        val reason: String,
        /** Teşhis güvenilir mi — çıktı boşsa tahmin yürütülmez. */
        val confident: Boolean,
    )

    /**
     * Çıktı + çıkış kodu → teşhis.
     *
     * Kural: **çıktı boşsa ve kod yoksa "bilinmiyor" denir.** "Komut başarısız
     * oldu" demek teşhis değil, tekrardır.
     */
    fun diagnose(output: String, exitCode: Int?): Diagnosis {
        val hit = SIGNALS.entries.firstOrNull { output.contains(it.key) }
        if (hit != null) {
            return Diagnosis(exitCode, hit.key, hit.value, true)
        }
        return when {
            exitCode == null && output.isBlank() ->
                Diagnosis(null, null, "çıktı yok, çıkış kodu yok — teşhis için yeterli veri yok", false)
            exitCode == 137 -> Diagnosis(137, "Killed", "SIGKILL (137): genellikle bellek ya da pil kısıtı", true)
            exitCode == 139 -> Diagnosis(139, "Segmentation fault", "SIGSEGV (139): yerel kütüphane çöktü", true)
            exitCode == 1 -> Diagnosis(1, null, "genel hata (1) — çıktının son satırına bak", output.isNotBlank())
            exitCode != null && exitCode != 0 -> Diagnosis(exitCode, null, "çıkış kodu $exitCode", true)
            exitCode == 0 -> Diagnosis(0, null, "başarılı", true)
            output.isBlank() -> Diagnosis(null, null, "çıktı yok", false)
            else -> Diagnosis(null, null, "çıkış kodu yok ama çıktı var — komut yarıda kesilmiş olabilir", false)
        }
    }

    /**
     * HEAD + TAIL kırpma.
     *
     * @param headLines baştan korunacak satır
     * @param tailLines sondan korunacak satır
     */
    fun tail(output: String, headLines: Int = 12, tailLines: Int = 30): String {
        val lines = output.lines()
        if (lines.size <= headLines + tailLines) return output
        val dropped = lines.size - headLines - tailLines
        return buildString {
            append(lines.take(headLines).joinToString("\n"))
            append("\n… $dropped satır atlandı (teşhis için baş+son korunur) …\n")
            append(lines.takeLast(tailLines).joinToString("\n"))
        }
    }

    /**
     * Ölüm raporu — sohbette gösterilecek blok.
     *
     * Başlık **her zaman** aynı üç satırı taşır: komut, kod, sebep. Kullanıcı
     * aynı yerden baksın; her seferinde başka biçim okumak zorunda kalmasın.
     */
    fun report(command: String, output: String, exitCode: Int?): String {
        val d = diagnose(output, exitCode)
        return buildString {
            append("### proot ölümü\n")
            append("- komut: ").append(command.take(160)).append('\n')
            append("- çıkış: ").append(d.exitCode?.toString() ?: "yok").append('\n')
            append("- sebep: ").append(d.reason).append('\n')
            if (!d.confident) append("- **teşhis güvenilir değil** (veri eksik)\n")
            if (output.isNotBlank()) {
                append("\n```\n").append(tail(output)).append("\n```\n")
            }
        }
    }

    /**
     * Aynı ölüm tekrar ediyor mu — son N teşhis içinde aynı sebep 2+ ise.
     *
     * Neden: tek seferlik OOM normal, her turda OOM bir ayar hatasıdır. Tekrarı
     * görmek, tek olayı büyütmekten farklı bir eylemi hak eder.
     */
    fun repeated(diagnoses: List<Diagnosis>, threshold: Int = 2): String? {
        val counts = diagnoses.filter { it.confident }.groupingBy { it.reason }.eachCount()
        val (reason, n) = counts.maxByOrNull { it.value } ?: return null
        return if (n >= threshold) "'$reason' $n kez tekrarladı — tek seferlik değil, ayar sorunu" else null
    }
}
