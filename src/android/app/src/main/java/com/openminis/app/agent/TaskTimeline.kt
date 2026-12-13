package com.openminis.app.agent

/**
 * [2026-12-13] **Görev ilerleme ve bitiş sözleşmesi — uygulama geneli.**
 *
 * Kullanıcının isteği, **tüm ekipler / tüm üyeler / tüm sohbet pencereleri** için
 * geçerli: *"verdiğimiz süre zarfında görevi bitirmeyebilir, geciktirebilir;
 * ilerleyen süreyi göstersin, verdiğimiz süreyi göstersin, alınan ek süreyi
 * göstersin, görev bitti mi bitmedi mi, hangi model, hangi rol; **bittiği zaman
 * 'görev bitti' diye tetikleme** yapsın, raporu ekip liderinin önüne sunsun,
 * lider inceleyip 'şurada hata var, şunu düzelt' diyebilsin."*
 *
 * ## Neden `agent/` altında, `team/` değil
 *
 * Aynı davranış tek sohbet penceresindeki yalnız çalışan için de geçerli. Ekip
 * paketine koysaydık, ekipsiz sohbet ondan yararlanamazdı — kullanıcı "tüm
 * sohbet pencereleri" dedi.
 *
 * ## Üç ayrı sorumluluk, üç dosya
 *
 * | Dosya | Sorumluluk |
 * |---|---|
 * | bu dosya | **zaman çizelgesi**: verilen süre, geçen, ek, durum |
 * | `TaskBoard.canBeDone` | **kanıt kuralı**: "bitti" demek kanıt ister |
 * | `TeamLoop` + `task_update` | **döngü**: biten görev liderin önüne düşer |
 *
 * Zaman çizelgesini ekip motoruna gömmek ikinci bir sorumluluk olurdu; burada
 * saf ve test edilebilir duruyor.
 */
object TaskTimeline {

    /** Bir işin zaman içindeki durumu — ekranda tek satır. */
    data class Snapshot(
        /** İlk verilen bütçe (ms). 0 = bilinmiyor. */
        val budgetMs: Long,
        /** Uzatmalarla eklenen toplam (ms). */
        val extendedMs: Long = 0L,
        /** Başlangıçtan bu yana geçen (ms). */
        val elapsedMs: Long,
        /** Sahibi: üye adı ya da boş (yalnız çalışan). */
        val owner: String = "",
        /** Hangi model koştu — "hangi model" sorusu kullanıcının açık isteği. */
        val modelId: String? = null,
        val role: String = "",
        /** Görev bitti mi. */
        val finished: Boolean = false,
        /** Bitti ama teslim yok (`AgentJobState` DONE değil). */
        val failed: Boolean = false,
    ) {
        val totalMs: Long get() = budgetMs + extendedMs
        val remainingMs: Long get() = (totalMs - elapsedMs).coerceAtLeast(0L)
        val overMs: Long get() = (elapsedMs - totalMs).coerceAtLeast(0L)

        /** Bütçe aşıldı mı — "süre doldu" kararının tek kaynağı. */
        val exhausted: Boolean get() = !finished && totalMs > 0 && elapsedMs >= totalMs

        /** Bütçeye oran; bütçe bilinmiyorsa `null` (sıfır yazmak yanıltır). */
        val fraction: Double? get() = if (totalMs > 0) elapsedMs.toDouble() / totalMs else null

        /**
         * Kalan süreyle bu işin **bitme olasılığı** hakkında tek cümle.
         *
         * Uydurma yüzde yok: yalnız "yetişir / riskli / yetişmez" bandı.
         * Eşikler `ContextThresholds` ile aynı dil (0.70 / 0.90).
         */
        val outlook: Outlook get() = when {
            finished -> Outlook.DONE
            failed -> Outlook.FAILED
            totalMs <= 0 -> Outlook.UNKNOWN
            elapsedMs >= totalMs -> Outlook.OVER
            fraction!! >= 0.90 -> Outlook.TIGHT
            fraction!! >= 0.70 -> Outlook.RISKY
            else -> Outlook.ON_TRACK
        }

        /** Ekranda gösterilecek tek satır — süre + sahip + model. */
        fun line(): String = buildString {
            if (owner.isNotBlank()) append(owner) else append("iş")
            if (role.isNotBlank()) append(" · ").append(role)
            if (!modelId.isNullOrBlank()) append(" · ").append(modelId)
            append(" · ")
            append(clock(elapsedMs))
            if (totalMs > 0) {
                append(" / ").append(clock(totalMs))
                if (extendedMs > 0) append(" (+").append(clock(extendedMs)).append(" ek)")
                if (overMs > 0) append(" · ").append(clock(overMs)).append(" aştı")
            }
            append(" · ").append(outlook.label)
        }
    }

    /** Bant — sözcük, çünkü "0.83" kullanıcıya bir şey söylemez. */
    enum class Outlook(val label: String) {
        ON_TRACK("yetişir"),
        RISKY("riskli"),
        TIGHT("dar"),
        OVER("süre doldu"),
        DONE("bitti"),
        FAILED("başarısız"),
        UNKNOWN("süre bilinmiyor"),
    }

    /** `mm:ss` ya da saat varsa `h:mm:ss`. */
    fun clock(ms: Long): String {
        val t = (ms / 1000).coerceAtLeast(0)
        val s = t % 60
        val m = (t / 60) % 60
        val h = t / 3600
        return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
    }

    /**
     * Uzatma sonrası **yeni** zaman çizelgesi. `JobExtend` tavanı ayrıca uygular;
     * burada yalnız eklenen süre kaydedilir ki ekran "alınan ek süre"yi
     * gösterebilsin (kullanıcının açık isteği).
     */
    fun extended(s: Snapshot, extraMinutes: Int): Snapshot =
        s.copy(extendedMs = s.extendedMs + (extraMinutes * 60_000L).coerceAtLeast(0L))

    /**
     * Bitiş tetiklemesi: ne yapılacağı **tek yerde**.
     *
     * Kullanıcı: *"görev bittiği zaman 'görev bitti' diye tetikleme yapacak,
     * ekip liderine 'görevi bitirdim' diyecek, raporu liderin önüne sunacak."*
     *
     * Karar saf: çağıran yalnız uygular. `null` = tetikleme yok (henüz bitmedi
     * ya da kanıt yok).
     */
    fun completionSignal(
        s: Snapshot,
        hasEvidence: Boolean,
        deliverable: String?,
    ): Signal? {
        if (!s.finished) return null
        if (s.failed) return Signal(s.owner, null, "Görev başarısız — lider incelemesi gerek")
        if (!hasEvidence) {
            // "Bitti" dedi ama kanıt yok: panoya göre bitmedi. Lider bunu bilmeli.
            return Signal(s.owner, null, "Bitti bildirildi ama kanıt yok — lider onayı bekliyor")
        }
        return Signal(s.owner, deliverable ?: "", "Görev bitti — rapor lidere sunuldu")
    }

    /** Liderin önüne düşen bitiş bildirimi. */
    data class Signal(
        val owner: String,
        /** Teslim metni (boş = teslim yok). */
        val deliverable: String,
        val message: String,
    )

    /**
     * Liderin geri gönderme kararı.
     *
     * Kullanıcı: *"tekrardan üye bu konuyu düzelt, şu konuda şu var, şurada hata
     * var"*. Lider serbestçe reddedebilir; biz yalnız **reddin gerekçesiz
     * olamayacağını** zorunlu tutarız — gerekçesiz "tekrar yap" üyeyi aynı
     * sonuca götürür ve tur boşa gider.
     */
    data class Rework(val accepted: Boolean, val reason: String, val target: String) {
        init {
            require(accepted || reason.isNotBlank()) {
                "red gerekçesiz olamaz"
            }
        }
    }

    /** Lider kararını doğrular; geçersizse açık hata metni döner. */
    fun validateRework(accepted: Boolean, reason: String, target: String): String? = when {
        target.isBlank() -> "geri gönderilecek üye belirtilmemiş"
        accepted -> null
        reason.isBlank() -> "red gerekçesi boş — 'tekrar yap' tek başına turu boşa atar"
        else -> null
    }
}
