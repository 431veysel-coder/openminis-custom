package com.openminis.app.agent.team

/**
 * F8 · 2026-11-30 — **Yerel kabuk havuzu** (İ6). Slot + bellek tavanı, saf.
 *
 * ## Neden model havuzundan AYRI
 *
 * `SessionConcurrencyManager` **akış** yuvalarını sayıyor: kaç ajan aynı anda
 * modele konuşabilir. Kabuk başka bir kaynak: bir `bash` süreci modelden
 * bağımsız olarak RAM yer ve işlemciyi yer. İkisini tek sayaçta toplamak
 * "6 kabuk açık, 0 model çağrısı" durumunu **göremez** — ve asıl tehlike tam
 * o durum: 6 kabuğun her biri 200 MB'lık bir derleme başlatırsa telefon
 * konsey koşarken ölür (OOM + `onTrimMemory` → üyeler `absent`).
 *
 * ## Neden tavan 1 GB ve neden sert
 *
 * Ölçüm (plan §2): bir kabuk süreci tipik işte 120-260 MB, ağır işte
 * (gradle, pip derlemesi) çok daha fazla. 4 GB'lık bir telefonda uygulamanın
 * kendisi + konsey üyeleri ~600-900 MB tutuyor; kabuklara 1 GB ayırmak
 * toplamı cihazın sınırına getiriyor. **Sert** olması önemli: "aşarsa
 * uyarır" değil, **sıraya alır**. Kabuk beklemek bir gecikme; OOM bir kayıp.
 *
 * ## Neden reddetmez, sıraya alır
 *
 * Bir ajanın kabuğu "şimdi" olmalı, yoksa işi biter: reddetmek ona iş
 * yapmama dışında seçenek bırakmaz ve o ajan boş tur yakar. Sıraya almak
 * gerçekten çalışır — kapasite açılınca koşar. Sıra **sonsuz değil**:
 * [MAX_WAITING] üstünde artık sıraya da almıyoruz, çünkü 40 kabuk bekleyen
 * bir koşu ilerlemiyor demektir ve bekleyen ajanın tur bütçesi bitecek.
 */
class ShellPool(
    /** Aynı anda çalışabilecek kabuk sayısı (3-4). */
    val slots: Int = DEFAULT_SLOTS,
    /** Havuzun toplam bellek tavanı, MB. */
    val memoryCeilingMb: Int = DEFAULT_MEMORY_CEILING_MB,
) {
    init {
        require(slots in 1..8) { "kabuk slotu 1..8; 8'den fazlası telefonda okunamaz" }
        require(memoryCeilingMb >= 256) { "1 GB altı tavan anlamsız: tek derleme bile sığmaz" }
    }

    /** Karar: şimdi mi, sırada mı? */
    enum class Admission {
        /** Boş yer var, başlat. */
        ADMIT,

        /** Kapasite dolu (slot ya da bellek) — sıraya al, reddetme. */
        QUEUE,

        /** Sıra da dolu: artık almıyoruz. */
        REJECT,
    }

    data class Decision(
        val admission: Admission,
        /** Kullanıcıya/ajana gösterilecek cümle. ADMIT'te boş. */
        val reason: String,
        /** Kaç kabuk bu karardan sonra çalışıyor olacak (ADMIT) ya da hâlâ (QUEUE). */
        val runningAfter: Int,
    )

    /**
     * Kararı ver.
     *
     * @param running şu an çalışan kabuk sayısı
     * @param usedMemoryMb çalışan kabukların toplam tahmini belleği
     * @param requestedMb yeni kabuğun tahmini belleği
     * @param waiting şu an sırada bekleyen kabuk sayısı
     */
    fun admit(
        running: Int,
        usedMemoryMb: Int,
        requestedMb: Int = DEFAULT_SHELL_MB,
        waiting: Int = 0,
    ): Decision {
        val overSlots = running >= slots
        val overMemory = usedMemoryMb + requestedMb > memoryCeilingMb
        if (!overSlots && !overMemory) {
            return Decision(Admission.ADMIT, "", running + 1)
        }
        if (waiting >= MAX_WAITING) {
            return Decision(
                Admission.REJECT,
                "Kabuk havuzu dolu: $running çalışıyor, $waiting sırada (tavan $MAX_WAITING). " +
                    "Bu kabuk alınmadı — var olan bir kabuğu bitir ya da işi parçalara böl.",
                running,
            )
        }
        val why = when {
            overMemory && overSlots -> "slot ve bellek dolu"
            overMemory -> "bellek dolu"
            else -> "slot dolu"
        }
        val mem = "${usedMemoryMb + requestedMb} MB / $memoryCeilingMb MB"
        return Decision(
            Admission.QUEUE,
            "Kabuk sıraya alındı ($why: $running/$slots slot, $mem). " +
                "Bir kabuk bitince kendiliğinden başlar; bu tur boşa gitmiyor.",
            running,
        )
    }

    /** Kabuk bitince sıradan ne kadarının başlayabileceğini söyler. */
    fun drain(
        running: Int,
        usedMemoryMb: Int,
        waitingMemoryMb: List<Int>,
    ): List<Int> {
        val started = mutableListOf<Int>()
        var free = slots - running
        var mem = usedMemoryMb
        for (need in waitingMemoryMb) {
            if (free <= 0) break
            if (mem + need > memoryCeilingMb) break
            started += need
            mem += need
            free -= 1
        }
        return started
    }

    /** Boş slot sayısı (negatife düşmez). */
    fun freeSlots(running: Int): Int = (slots - running).coerceAtLeast(0)

    /** Boş bellek, MB (negatife düşmez). */
    fun freeMemoryMb(usedMemoryMb: Int): Int =
        (memoryCeilingMb - usedMemoryMb).coerceAtLeast(0)

    /**
     * F8 · 2026-11-30 — **Sistem bellek kapısı.** Kabuk sayısı yetse bile,
     * cihazın boş RAM'i [SYSTEM_MEMORY_FLOOR_MB]'nin altındaysa yeni kabuk
     * sıraya girer.
     *
     * Neden ayrı bir kapı: [admit] havuzun **kendi** tavanını sayar, cihazın
     * gerçek durumunu bilmez. Konsey 8 üye + 3 kabuk çalışırken cihazda
     * 200 MB kalmış olabilir — havuz "3/3 slot, 700/1024 MB" der ve kabul
     * eder; sonra `onTrimMemory` üyeleri düşürür ve konsey "konsensüs yok"
     * der. Sebep bellek, cevap değil.
     *
     * `availableMb < 0` = okunamadı → **engellemez** (ölçülemeyen bir sinyal
     * yüzünden iş durdurmak, ölçüm hatasını kullanıcının hatasına çevirir).
     */
    fun systemMemoryBlocks(availableMb: Int): Boolean =
        availableMb in 0 until SYSTEM_MEMORY_FLOOR_MB

    companion object {
        /** Varsayılan eşzamanlı kabuk: plan §2 "3-4". */
        const val DEFAULT_SLOTS = 3

        /** Toplam yerel bellek tavanı (plan §2, sert). */
        const val DEFAULT_MEMORY_CEILING_MB = 1024

        /** Ölçülmemiş bir kabuğun varsayılan tahmini: 256 MB. */
        const val DEFAULT_SHELL_MB = 256

        /** Sırada en çok bu kadar kabuk; ötesi "koşu ilerlemiyor" demek. */
        const val MAX_WAITING = 6

        /** Boş sistem RAM'i bunun altındaysa yeni kabuk sıraya girer (plan §2). */
        const val SYSTEM_MEMORY_FLOOR_MB = 600

        /**
         * Cihaz sınıfı: küçük telefonda 2 slot, büyükte 4.
         *
         * **Bellek tavanı 1 GB'ta sabit** (plan §2, sert). Slot sayısını
         * büyütmek tavanı büyütmez: 4 slotluk büyük cihazda da toplam
         * 1 GB'ı aşan kabuk sıraya girer — dört küçük kabuk ya da iki ağır
         * derleme, ikisi de aynı tavana tabi.
         */
        fun forDevice(isLowRamDevice: Boolean, totalRamMb: Int): ShellPool = when {
            isLowRamDevice || totalRamMb in 1 until CouncilPolicy.SMALL_DEVICE_RAM_MB ->
                ShellPool(slots = 2, memoryCeilingMb = 512)
            totalRamMb >= CouncilPolicy.LARGE_DEVICE_RAM_MB ->
                ShellPool(slots = 4)
            else -> ShellPool()
        }
    }
}
