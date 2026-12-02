package com.openminis.app.ui.chat

/**
 * [F20 · 2026-12-02] **Akış sırasında düşünce çevirisi — önek-önek.**
 *
 * ## Bugünkü durum ve neden
 *
 * Çeviri kurulu: düğme, motor zinciri, kısmi ilerleme, önbellek. Tek sınır
 * bilinçli: **akış sırasında çeviri yok**. Gerekçesi kodda yazılı — metin her
 * jetonla değişiyor, akış ortasında başlatılan çeviri artık olmayan bir öneki
 * anlatır ve **her deneme tam bir istek faturalar**.
 *
 * ## Bu sınıfın çözdüğü şey
 *
 * Faturalamayı **önek-önek** yapmak: metin büyüdükçe yalnız **yeni parça**
 * çevrilir, eskisi birleştirilir. Toplam istek sayısı = parça sayısı, jeton
 * sayısı değil.
 *
 * ## Neden yine de her cümlede çevirmiyoruz
 *
 * Her cümle sınırında istek atmak, bir dakikalık bir düşünme için onlarca
 * çağrı demek. Bu yüzden parçalar **boyut eşiğiyle** birikir: anlamlı bir blok
 * dolduğunda çevrilir. Kullanıcı ilk çeviriyi birkaç saniye sonra görür, ama
 * maliyet tek bir tam istekle aynı mertebede kalır.
 *
 * ## Neden saf
 *
 * Zamanlama ve metin dışarıdan verilir; ağ yok. JVM'de sınanır.
 */
object StreamingTranslation {

    /** Bir parçanın çevrilmesi için gereken en az yeni karakter. */
    const val MIN_CHUNK_CHARS = 240

    /** Cümle/paragraf sınırı sayılan işaretler — parça burada kesilir. */
    private val SINIRLAR = charArrayOf('.', '!', '?', '\n', '。', '！', '？', '؛')

    /**
     * Sonuç: çevrilmesi gereken **yeni** parça ve kalan (henüz eşiği
     * doldurmamış) artık.
     *
     * @param alreadyTranslatedChars şu ana kadar çevrilmiş önek uzunluğu
     */
    data class Step(val chunkToTranslate: String, val consumedChars: Int, val done: Boolean)

    /**
     * Akış metninden çevrilecek parçayı seçer.
     *
     * `null` → şimdi çevrilecek bir şey yok (eşik dolmadı ya da yeni metin yok).
     */
    fun next(fullText: String, alreadyTranslatedChars: Int, atEnd: Boolean = false): Step? {
        if (fullText.length <= alreadyTranslatedChars) return null
        val yeni = fullText.substring(alreadyTranslatedChars)
        // Akış bitmediyse eşik dolmadan istek atmayız.
        if (!atEnd && yeni.length < MIN_CHUNK_CHARS) return null
        // Parçayı doğal bir sınırda kes; yoksa metnin tamamını al.
        val kesim = if (atEnd) yeni.length else sonSinir(yeni, MIN_CHUNK_CHARS)
        if (kesim <= 0) return null
        return Step(
            chunkToTranslate = yeni.substring(0, kesim),
            consumedChars = alreadyTranslatedChars + kesim,
            done = atEnd && kesim >= yeni.length,
        )
    }

    /**
     * Eşikten sonraki ilk cümle sonu. Yoksa eşiğin kendisi (sert kesim):
     * sınır beklemek, hiç çevirmemekten kötü olurdu.
     */
    private fun sonSinir(text: String, esik: Int): Int {
        for (i in esik until text.length) {
            if (text[i] in SINIRLAR) {
                // Sınırı takip eden boşlukları da al ki sonraki parça temiz başlasın.
                var j = i + 1
                while (j < text.length && text[j] == ' ') j++
                return j
            }
        }
        return esik
    }

    /** Parçaları birleştirirken araya boşluk koymayız: parçalar metnin kendisidir. */
    fun join(parts: List<String>): String = parts.joinToString("")

    /**
     * Kullanıcıya durum satırı: kaç karakter çevrildi / toplam.
     * Yüzde **yazılmaz**: tahmini bir tamamlanma, olmayan bir kesinlik vaat eder.
     */
    fun progressLabel(translatedChars: Int, totalChars: Int): String =
        if (totalChars <= 0) "" else "$translatedChars/$totalChars"
}
