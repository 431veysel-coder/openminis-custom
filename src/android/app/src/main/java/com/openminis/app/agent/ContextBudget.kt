package com.openminis.app.agent

import kotlin.math.roundToInt

/**
 * [2026-12-13] **Bağlam bütçesi — ölçülmüş süre katsayıları.**
 *
 * ## Kullanıcının gözlemi
 *
 * *"Bağlam boyutu ne kadar büyürse cevaplama süresi uzuyor, okuma süresi uzuyor,
 * işlem yapma süresi uzuyor; bazen süre sınırına takılıp hata veriyor, bazen
 * kopma yaşıyoruz. Bu konuda profesyonel bir yaklaşım yapalım."*
 *
 * ## Ölçüm (2026-12-13)
 *
 * `minis-model-use run` ile `deepseek-v4.1-flash` üzerinde, **gerçek** metinle
 * (rastgele kelime dizisi — tekrarlı `"A"*N` BPE'de aşırı sıkışıyor ve yanlış
 * sonuç veriyor, ilk ölçümüm bu yüzden yanlıştı): çıktı 16 jeton, değişen tek
 * şey girdi.
 *
 * | Girdi jetonu | Süre | Not |
 * |---|---|---|
 * | 288 | 3.8 s | taban (ağ + sıra) |
 * | 1 591 | 4.0 s | |
 * | 6 075 | 11.1 s | |
 * | 15 202 | 7.1 s | kuyruk gürültüsü — en iyi örnek 7.1 |
 * | 30 336 | 25.7 s | |
 * | 70 064 | 34.3 s | |
 *
 * Doğrusal yaklaşım (en iyi örnekler üzerinden): **~0.45 ms/jeton + ~3.5 s taban**.
 * Çıktı tarafı ayrı ve **daha pahalı**: 512 `max_tokens` istenince 329 jeton
 * üretip 40.0 s sürdü (~120 ms/jeton) — çıktı jetonu girdiden ~250 kat pahalı.
 *
 * ## [2026-12-13 · DÜZELTME] `budgetMs` KAVRAMI KALDIRILDI
 *
 * Kullanıcı haklı olarak uyardı: *"bütçe yok; sadece modelin o sohbette
 * verebileceği cevap limiti ve okuyabileceği bağlam boyutu var."*
 *
 * Bu dosyanın ilk sürümü `outputTokenCap(budgetMs, …)` ile **olmayan** bir
 * duvar saati bütçesi uydurup sabit `max_tokens`ı ona kıstı. Sınır modeldedir;
 * [[ModelLimits]] onu okur. Buradaki katsayılar artık yalnız **süre tahmini**
 * içindir — hiçbir isteği kısmaz.
 *
 * **Sonuç kuralı:** süreyi asıl belirleyen *girdi* değil, *üretilen jeton*.
 * Bu yüzden "kısa cevap" istemek gecikmeyi yarıya indirir; bağlamı kırpmak
 * (%0.45 ms/jeton) neredeyse hiçbir şey kazandırmaz. Eski `max_tokens` sabitleri
 * bunu bilmiyordu.
 *
 * ## Neden ayrı dosya
 *
 * `ContextThresholds` **oran** tutuyor (ne zaman sıkıştıralım); burada **süre**
 * var (ne kadar sürer, ne kadar jeton üretebiliriz). İkisi ayrı sorumluluk:
 * oran bir ürün kararı, süre bir ölçüm.
 */
object ContextBudget {

    // ── Ölçülmüş katsayılar ────────────────────────────────────────────────

    /** Girdi tarafı: jeton başına milisaniye (ölçüldü: ~0.45). */
    const val MS_PER_INPUT_TOKEN: Double = 0.45

    /** Taban gecikme: ağ + sıra + ilk bayt (ölçüldü: ~3.5 s). */
    const val BASE_MS: Int = 3_500

    /**
     * Çıktı tarafı: jeton başına milisaniye (ölçüldü: ~120).
     *
     * Girdi katsayısından **~250 kat** büyük. Gecikmeyi düşürmenin tek gerçek
     * kolu üretilen jetonu azaltmak.
     */
    const val MS_PER_OUTPUT_TOKEN: Double = 120.0

    /**
     * Ölçülen sürelerin en kötü/varsayılan sapma payı.
     *
     * Kuyruk gürültüsü ölçüldü (aynı istek 7.1 s ↔ 15.2 s). Tahmini tek sayı
     * vermek yanıltıcı olurdu; bant olarak sunuyoruz.
     */
    const val JITTER_FACTOR: Double = 1.8

    // ── Tahmin ─────────────────────────────────────────────────────────────

    /** Tek bir isteğin beklenen süresi (ms). */
    fun expectedMs(inputTokens: Int, outputTokens: Int): Int =
        (BASE_MS +
            inputTokens.coerceAtLeast(0) * MS_PER_INPUT_TOKEN +
            outputTokens.coerceAtLeast(0) * MS_PER_OUTPUT_TOKEN).roundToInt()

    /** Aynı isteğin kötü durum üst sınırı — "süre sınırına takılma" buradan. */
    fun worstMs(inputTokens: Int, outputTokens: Int): Int =
        (expectedMs(inputTokens, outputTokens) * JITTER_FACTOR).roundToInt()

    /** İnsan dili: "~13 s (kötü durumda 24 s)". */
    fun describe(inputTokens: Int, outputTokens: Int): String {
        val dk = expectedMs(inputTokens, outputTokens)
        val kt = worstMs(inputTokens, outputTokens)
        fun y(ms: Int) = if (ms >= 60_000) "%.1f dk".format(ms / 60_000.0) else "%.0f s".format(ms / 1000.0)
        return "~${y(dk)} (kötü durumda ${y(kt)})"
    }

    // ── Bütçe → jeton ──────────────────────────────────────────────────────

    /**
     * [2026-12-13] **Bütçe yok — sınır modelde.**
     *
     * Eski API (`outputTokenCap` / `inputTokenCap` / `fits`) olmayan bir
     * `budgetMs` üzerine kuruluydu ve çağrılmıyordu (ölçüldü: üretimde 0
     * tüketici). Yerine [[ModelLimits]] geçti: tavanı sağlayıcı söyler,
     * fazlası reddedilir ya da bilerek kırpılır.
     *
     * Burada yalnız **süre tahmini** kalıyor; hiçbir isteği kısmaz.
     */
    /** Üst sınır: bir modelin makul tek yanıtı. Sağlayıcı tavanı ayrıca uygular. */
    const val MAX_OUTPUT_TOKENS: Int = 16_000

    /**
     * Kaba jeton tahmini (tokenizer yok).
     *
     * Ölçüldü: gerçek metinde **~3.4 karakter/jeton** (Türkçe + teknik terim
     * karışık). Eski kodda yaygın kullanılan `chars / 4` bu metinde jetonu
     * **%15 fazla** tahmin ediyor — temkinli tarafta kaldığı için korunuyor.
     */
    fun estimateTokens(chars: Int): Int = (chars / 3.4).roundToInt()
}
