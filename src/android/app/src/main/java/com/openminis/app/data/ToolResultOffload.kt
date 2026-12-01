package com.openminis.app.data

/**
 * [F11 · 2026-12-02] **Araç çıktısını proaktif olarak diske taşı.**
 *
 * ## Neden var
 *
 * `ContextOffload` zaten vardı ama **yalnız kurtarma yolunda** çağrılıyordu:
 * istek taştıktan, sağlayıcı hata verdikten sonra (`OverflowSelfHeal`). O ana
 * kadar çıktı **tam boyutuyla** bağlama giriyordu.
 *
 * Ölçüm: bir `shell_execute` çıktısı rahatça 10-40 KB olur. 20 araç çağrısı
 * 200 KB ≈ 50 000 jeton demek — 200k'lık pencerenin dörtte biri, **tek bir
 * turda**.
 *
 * ## Neden kırpma değil, işaretçi
 *
 * Kırpma bilgi **atar**; işaretçi bilgiyi **erişilebilir** tutar. Model aynı
 * içeriği `file_read` ile geri okuyabilir. Bu yüzden sağlanan şey bir *stub*:
 * baş (banner/meta), kuyruk (hata satırları) ve dosya yolu.
 *
 * ## Neden baş + kuyruk
 *
 * - **Baş**: `file_read` banner'ı (`[path | N bytes | M lines]`) ve komut
 *   başlıkları burada; kırpılırsa model hangi dosyayı okuduğunu bilmez
 *   (T263'te tam bu hata yaşandı).
 * - **Kuyruk**: hata mesajları ve yığın izleri sonda. Kuyruk atılırsa model
 *   "başarılı" sanır.
 *
 * ## Sınır (dürüst)
 *
 * Eşik **karakter** cinsinden; jeton tahmini `chars/4`. Kesin jeton sayısı
 * için tokenizer gerekir, ama karar için bu hassasiyet yeterli — 8 000
 * karakterlik bir sınırın 2 000 jeton olduğunu %10 hata ile bilmek, hiç
 * bilmemekten iyidir.
 */
object ToolResultOffload {

    /**
     * Bu uzunluğun üzerindeki çıktı diske taşınır. 8 000 karakter ≈ 2 000
     * jeton: tek bir araç sonucu için üst sınır olarak makul, ve altındaki
     * çıktılar zaten okunabilir kalıyor.
     */
    const val THRESHOLD_CHARS = 8_000

    /** Stub'da tutulan baş satır sayısı (banner + ilk kayıtlar). */
    const val HEAD_LINES = 40

    /** Stub'da tutulan kuyruk satır sayısı (hatalar, özet satırları). */
    const val TAIL_LINES = 25

    /**
     * Diske taşınmalı mı.
     *
     * Hariç tutulanlar:
     * - zaten taşınmış parçalar (`[CONTEXT OFFLOADED]`) — ikinci kez taşımak
     *   yolu yola çevirir, model dosyayı bulamaz;
     * - `file_read` çıktısı eşiğin altındaysa dokunulmaz (normal durum zaten
     *   satır aralığıyla sınırlı).
     */
    fun shouldOffload(content: String): Boolean {
        if (content.length <= THRESHOLD_CHARS) return false
        if (content.startsWith(ContextOffload.OFFLOADED_PREFIX)) return false
        return true
    }

    /** Kaba jeton tahmini — `ContextOffload.stub` bu sayıyı gösterir. */
    fun approxTokens(content: String): Int = content.length / 4

    /**
     * Bağlama giren kısa metin: baş + kuyruk + yol.
     *
     * Taşınan satır sayısı **yazılır**: "kaç satır gitti" bilinmezse model
     * çıktının tamamını gördüğünü sanar.
     */
    fun preview(content: String, linuxPath: String): String {
        if (linuxPath.isBlank()) return content  // yazılamadı: tam metni koru
        val lines = content.split("\n")
        if (lines.size <= HEAD_LINES + TAIL_LINES) {
            // Satır sayısı az ama karakter çok (tek uzun satır): yine de kırp.
            val bas = content.take(THRESHOLD_CHARS / 2)
            return bas + "\n\n" +
                ContextOffload.stub(approxTokens(content), content.length, linuxPath)
        }
        val bas = lines.take(HEAD_LINES).joinToString("\n")
        val kuyruk = lines.takeLast(TAIL_LINES).joinToString("\n")
        val giden = lines.size - HEAD_LINES - TAIL_LINES
        return bas + "\n\n" +
            "[... $giden satır bağlam dışında; tamamı dosyada ...]\n\n" +
            kuyruk + "\n\n" +
            ContextOffload.stub(approxTokens(content), content.length, linuxPath)
    }
}
