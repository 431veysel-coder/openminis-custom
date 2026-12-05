package com.openminis.app.ui.editor

/**
 * [urun-v2 · 10] Editör çekirdeği — saf, test edilebilir.
 *
 * Compose ekranı bu sınıfı sarar; dosya G/Ç burada yok. Sebep: bu cihazda
 * JVM çalışmıyor, testler CI'da koşuyor; Android'e bağlı bir `ViewModel`
 * test edilemez, bu sınıf edilir.
 *
 * Üç kural, hepsi gerçek hatadan:
 *
 * 1. **Kaydedilmemiş değişiklik geri tuşuyla kaybolmaz.** [dirty] yalnız
 *    içerik gerçekten farklıysa true'dur — imleç oynatmak metni değiştirmez.
 * 2. **Geri al sınırlıdır.** Sınırsız yığın, 2 MB'lık bir dosyada her tuşta
 *    tam metin kopyalayıp belleği doldurur. [MAX_UNDO] ve boyut sınırı var;
 *    aşıldığında en eski adım düşer — geri al sessizce "çalışmıyor" demez,
 *    çalışır ama daha az geriye gider.
 * 3. **Dosya satır sonu korunur.** CRLF'li bir dosyayı LF'e çevirip kaydetmek
 *    git'te her satırı değiştirir; o yüzden [eol] okunur ve yazılırken aynen
 *    kullanılır.
 */
class EditorBuffer(
    val path: String,
    initialText: String,
    /** "LF" veya "CRLF" — dosyadan okunduğu gibi. */
    val eol: String = "LF",
) {
    companion object {
        /** Geri al adımı sayısı. */
        const val MAX_UNDO = 200

        /** Bu boyutun üstünde dosya düzenlenmez (bellek ve tuş gecikmesi). */
        const val MAX_EDIT_BYTES = 2_000_000

        /** Satır sonunu ayırır: gövde + hangi sonu kullanıldığı. */
        fun detect(text: String): Pair<String, String> =
            if (text.contains("\r\n")) text.replace("\r\n", "\n") to "CRLF" else text to "LF"

        /** Diske yazılacak metin: gövde + orijinal satır sonu. */
        fun toDisk(body: String, eol: String): String =
            if (eol == "CRLF") body.replace("\n", "\r\n") else body
    }

    var text: String = initialText
        private set

    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()

    val dirty: Boolean get() = text != savedText

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** Metni değiştirir; geri al adımı açar. Aynı metin ise hiçbir şey yapmaz. */
    fun setText(next: String) {
        if (next == text) return
        pushUndo()
        text = next
        redoStack.clear()
    }

    /** İmleç konumuna metin ekler (Tab, yeni satır, yapıştırma). */
    fun insert(at: Int, inserted: String): Int {
        val pos = at.coerceIn(0, text.length)
        val next = text.substring(0, pos) + inserted + text.substring(pos)
        setText(next)
        return pos + inserted.length
    }

    /** Seçimi siler; imleci [from]'da bırakır. */
    fun deleteRange(from: Int, to: Int): Int {
        val a = minOf(from, to).coerceIn(0, text.length)
        val b = maxOf(from, to).coerceIn(0, text.length)
        if (a == b) return a
        setText(text.substring(0, a) + text.substring(b))
        return a
    }

    fun undo(): String? {
        val previous = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(text)
        text = previous
        return text
    }

    fun redo(): String? {
        val next = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(text)
        text = next
        return text
    }

    private fun pushUndo() {
        // Sınır: hem adım sayısı hem bellek. Kopya, metnin kendisi kadar yer
        // kaplar; 2 MB'lık metinde 200 adım 400 MB demek olurdu.
        val memoryCap = 8_000_000
        var total = undoStack.sumOf { it.length }
        while (undoStack.isNotEmpty() && (undoStack.size >= MAX_UNDO || total + text.length > memoryCap)) {
            total -= undoStack.removeFirst().length
        }
        undoStack.addLast(text)
    }

    /** Diskteki hâl: kayıttan sonra tazelenir. `dirty` bununla ölçülür. */
    private var savedText: String = initialText

    /**
     * Kaydedildi. Geçmiş **temizlenir**: kayıttan sonra "geri al"ın ilk adımı
     * dosyanın diskte olmayan eski hâline dönmek olurdu; kullanıcı kaydettiğini
     * sanıp geri alınca diskteki sürümle bellekteki sürüm ayrışırdı.
     */
    fun markSaved() {
        savedText = text
        undoStack.clear()
        redoStack.clear()
    }

    fun hasUnsavedChanges(): Boolean = text != savedText
}
