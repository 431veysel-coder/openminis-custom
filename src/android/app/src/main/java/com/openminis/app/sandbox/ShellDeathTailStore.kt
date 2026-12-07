package com.openminis.app.sandbox

/**
 * [2026-12-07 · g97] **Son proot ölümünü hatırla** — teşhis ekranı buradan okur.
 *
 * ## Neden tek yuvalık bellek
 *
 * `ShellDeathTail` teşhis üretir ama **çağıran yoktu**: kullanıcı ölüm sebebini
 * yalnız "komut başarısız" olarak görüyordu. Bu nesne son başarısız kabuk
 * sonucunu tutar; `TermuxDoctor` ve Toolchain ekranı onu okur.
 *
 * ## Neden sınırsız liste değil
 *
 * Son ölüm yeterli: kullanıcı "şimdi ne oldu" sorusunu soruyor, 200 olayın
 * tarihçesini değil. Tekrar eden ölüm ayrımını [repeatCount] yapıyor —
 * "üç kez OOM" bilgisi tek yuvalık bellekte sayaç olarak duruyor.
 */
object ShellDeathTailStore {

    @Volatile
    var lastOutput: String? = null
        private set

    @Volatile
    var lastExit: Int? = null
        private set

    /** Aynı sebep kaç kez tekrarlandı — "tek seferlik mi, ayar sorunu mu". */
    @Volatile
    var repeatCount: Int = 0
        private set

    private var lastReason: String? = null

    /** Başarısız sonucu kaydet. Başarılı (0) sonuç kaydı **silmez**. */
    @Synchronized
    fun record(output: String, exitCode: Int) {
        if (exitCode == 0) return
        val d = ShellDeathTail.diagnose(output, exitCode)
        repeatCount = if (d.confident && d.reason == lastReason) repeatCount + 1 else if (d.confident) 1 else 0
        lastReason = if (d.confident) d.reason else null
        lastOutput = output
        lastExit = exitCode
    }

    fun clear() {
        lastOutput = null
        lastExit = null
        repeatCount = 0
        lastReason = null
    }

    /** Tek satır — "son ölüm: SIGKILL (3 kez)". */
    fun line(): String? {
        val out = lastOutput ?: return null
        val d = ShellDeathTail.diagnose(out, lastExit)
        val tail = if (repeatCount >= 2) " · $repeatCount kez" else ""
        return "son ölüm: ${d.reason}$tail"
    }
}
