package com.openminis.app.sandbox

/**
 * [2026-12-06 · g46] **Konuk `/tmp` sızıntısı — seçim çekirdeği.**
 *
 * ## Arıza
 *
 * Her `apt`/`pip`/`gradle` çağrısı konuk `/tmp` altında dizin bırakıyor.
 * Rootfs güncellemelerinde `/tmp` korunuyor → sızıntı **kalıcı** ve cihaz
 * doldukça fark edilmeden büyüyor. Ölçülen sınıf: 24 saatten eski, sahibi
 * olmayan geçici dizin.
 *
 * ## Neden yalnız **seçim** burada
 *
 * Silme işlemi Android dosya sistemine dokunur (`File.deleteRecursively`),
 * bu yüzden cihazda ve dikkatli yapılmalı. Çekirdek ise **neyin silineceğini**
 * kararlaştırır — ve bu karar Android'siz test edilebilir. Yanlış seçim geri
 * alınamaz (kullanıcının verisi gidebilir), o yüzden karar ayrı ve testli.
 *
 * ## Üç koruma
 *
 *  1. **Yaş eşiği**: 24 saatten yeni olan hiçbir şey silinmez (yarım kalan
 *     kurulumun geçici dizinini silmek kurulumu bozar).
 *  2. **Symlink takibi yok**: sembolik bağ **silinir ama hedefi taranmaz**.
 *     Takip etmek, konuk içinden `/data`ya uzanan bir bağla kullanıcının
 *     verisini silmek demek (PRoot'ta bu teknik olarak mümkün).
 *  3. **Beyaz liste**: bilinen aktif dizin adları korunur.
 */
object StaleTempSweeper {

    /** Bu yaştan yeni hiçbir şey silinmez (ms). */
    const val MIN_AGE_MS = 24L * 60 * 60 * 1000

    /** Tek turda silinecek en fazla girdi — sürpriz büyük silme olmasın. */
    const val MAX_PER_SWEEP = 200

    /** Hiçbir koşulda silinmeyen adlar. */
    val KEEP: Set<String> = setOf(
        ".X11-unix", ".ICE-unix", ".font-unix", ".Test-unix",
        "tmp", "tmpdir", ".tmp",
    )

    data class Entry(
        val name: String,
        /** Son değişiklik (ms). Bilinmiyorsa null → **silinmez**. */
        val modifiedAtMs: Long?,
        val isDirectory: Boolean,
        val isSymlink: Boolean = false,
        /** Bu dizin şu an bir süreç tarafından kullanılıyor (biliniyorsa). */
        val inUse: Boolean = false,
    )

    data class Plan(
        val delete: List<Entry>,
        val keep: List<Pair<Entry, String>>,
    ) {
        val isEmpty: Boolean get() = delete.isEmpty()
        fun summary(): String = if (delete.isEmpty()) {
            "temizlenecek bayat girdi yok (${keep.size} korundu)"
        } else {
            "${delete.size} bayat girdi silinecek, ${keep.size} korundu"
        }
    }

    /**
     * Silme planı üretir. Her korunan girdi **neden** korunduğunu taşır —
     * "sildim/silmedim" demek yetmiyor, sonradan denetlenebilmeli.
     */
    fun plan(entries: List<Entry>, nowMs: Long, limit: Int = MAX_PER_SWEEP): Plan {
        val del = ArrayList<Entry>()
        val keep = ArrayList<Pair<Entry, String>>()

        entries.sortedBy { it.modifiedAtMs ?: Long.MAX_VALUE }.forEach { e ->
            val why = when {
                e.name in KEEP -> "beyaz listede"
                e.isSymlink -> "sembolik bağ — staleLinks() ayrı ele alır, hedefe inilmez"
                e.inUse -> "şu an kullanımda"
                e.modifiedAtMs == null -> "yaş bilinmiyor — silmek riskli"
                nowMs - e.modifiedAtMs < MIN_AGE_MS -> "yaş eşiğinin altında"
                del.size >= limit -> "tur sınırı ($limit) doldu"
                else -> null
            }
            if (why == null) del += e else keep += e to why
        }
        return Plan(del, keep)
    }

    /**
     * Sembolik bağ kararı ayrı: yaşı geçmişse **yalnız bağ** silinebilir.
     *
     * Neden ayrı metot: `plan` symlink'i koruyor (hedefe inmemek için), ama
     * bağın kendisi de bir sızıntıdır. Çağıran bunu ayrı bir listeyle uygular
     * ve hedefe **hiç dokunmaz**.
     */
    fun staleLinks(entries: List<Entry>, nowMs: Long): List<Entry> = entries.filter {
        it.isSymlink && it.modifiedAtMs != null && nowMs - it.modifiedAtMs >= MIN_AGE_MS
    }
}
