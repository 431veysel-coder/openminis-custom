package com.openminis.app.agent.jobs

/**
 * [2026-12-13] **Süresi dolan işi uzatma — karar mantığı (saf).**
 *
 * ## Ölçülen eksik
 *
 * Kullanıcının şikâyeti: alt ajan "süreden dolayı durdu" ve yapılacak bir şey
 * yoktu. Kısmi çıktı sohbette kalıyor, iş ölü sayılıyor; devam etmek için
 * görevi elle yeniden yazmak gerekiyordu.
 *
 * ## Neden ayrı dosya
 *
 * `AgentJobRegistry` 1059 satır ve tek sorumluluğu **kayıt tutmak**; "bu iş
 * uzatılabilir mi, kaç dakika, hangi sınırda" sorusu ayrı bir sorumluluk.
 * Bu deponun kuralı: yeni sorumluluk = yeni dosya.
 *
 * ## Neden uzatma, yeniden deneme değil
 *
 * Yeniden koşmak geçmişi sıfırlar: çocuk aynı işi baştan yapar, ilk N dakika
 * boşa gider. Uzatma çocuğu **kaldığı yerden** sürdürür — bu yüzden burada
 * "yeniden başlat" değil "sürdür" dili kullanılıyor.
 */
object JobExtend {

    /** Tek dokunuşta verilen süre. Daha uzunu gizli bir yarım saat olurdu. */
    const val DEFAULT_EXTRA_MINUTES = 5

    /**
     * Bir işin toplam bütçe tavanı.
     *
     * `HelperRunner.MAX_MINUTES` ile aynı olmalı, ama burada **referans olarak**
     * okunur: uzatma, ilk bütçenin sınırını aşarak sınırsız koşuya dönüşmemeli
     * (aksi hâlde "uzat" düğmesi konkurans yuvalarını sonsuza kadar tutar).
     */
    const val MAX_TOTAL_MINUTES = 60

    /** Uzatma kararı: yalnız süresi dolmuş **ve** sürdürülebilir iş. */
    fun canExtend(job: AgentJob): Boolean =
        job.state == AgentJobState.TIMEOUT && !job.runSessionId.isNullOrBlank()

    /**
     * Yeni toplam bütçe (dakika). Tavan aşılmaz; zaten tavandaysa `null` —
     * "uzat" düğmesi o durumda yalan söylememeli.
     */
    fun extendedBudget(currentMinutes: Int, extraMinutes: Int = DEFAULT_EXTRA_MINUTES): Int? {
        if (extraMinutes <= 0) return null
        val yeni = currentMinutes + extraMinutes
        return if (yeni > MAX_TOTAL_MINUTES) null else yeni
    }

    /** Kullanıcıya gösterilecek tek satır; düğme yalnız `!= null` ise çizilir. */
    fun label(job: AgentJob): String? {
        if (!canExtend(job)) return null
        return extendedBudget(job.budgetMinutes)?.let { "+${DEFAULT_EXTRA_MINUTES} dk (toplam ${it} dk)" }
    }
}
