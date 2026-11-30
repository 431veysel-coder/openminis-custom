package com.openminis.app.agent.team

import org.json.JSONArray
import org.json.JSONObject

/**
 * [F3 · 2026-11-30] **Zaman çizgisinin disk biçimi.**
 *
 * ## Neden ayrı bir kodek
 *
 * `run.json` bir koşunun *sonucunu* taşır (rapor, matris, karar). Kayıt
 * sekmesi ise koşunun *nasıl geçtiğini* gösterir — satır satır. İkisini aynı
 * dosyaya koymak, koşu listesini okurken yüzlerce satırı ayrıştırmak demek
 * olurdu. Ayrı dosya: liste hızlı kalır, kayıt isteğe bağlı yüklenir.
 *
 * ## Neden saf (dosya yok)
 *
 * Bu sınıf yalnız `State <-> JSON` çevirir. Dosya yazma/okuma `TeamRunStore`
 * içinde; böylece kodek JVM testinde dosya sistemi olmadan sınanabiliyor —
 * `ClaimMatrixCodec` ile aynı kalıp.
 *
 * ## Ölçülmüş boyut (plandaki "ölçülmemiş korku"nun düzeltmesi)
 *
 * Plan `run.json`'a timeline eklemenin onu şişireceğinden çekiniyordu ve
 * 500 satırı ~20 KB tahmin ediyordu. Ölçüm: satır başına JSON'da ~110 bayt,
 * yani 500 satır ≈ **55 KB** — tahmin 2.7 kat düşüktü. Bu yüzden ayrı dosya
 * + 64 KB sert tavan doğru karar; sığmayan kısım **kırpılır ve sayılır**.
 *
 * ## Neden `dropped` taşınıyor
 *
 * Bellekteki halka tampon en eski satırları düşürüp sayıyordu. O sayı diske
 * yazılmazsa, uygulama yeniden açıldığında kayıt "tam" görünür — oysa eksik.
 * Sayaç dosyada yaşamalı (İ3: sessiz kırpma yok).
 */
object CouncilTimelineCodec {

    /** Dosya biçimi sürümü. Farklı sürüm = okunamaz kayıt (yana alınır). */
    const val VERSION = 1

    /** Sert tavan. Bu sınırı aşan kayıt kırpılarak küçültülür, reddedilmez. */
    const val MAX_BYTES = 64 * 1024

    /**
     * Satır başına detay sınırı.
     *
     * 160 karakterlik bir detay tek başına 160 bayt; 500 satırda tavanı aşar.
     * 80 karakter bir iddianın ilk cümlesini taşımaya yeter. Kırpılan detay
     * **kaybolmaz**: sonuna `…` eklenir.
     */
    const val DETAIL_LIMIT = 80

    /**
     * State'i diske yazılacak metne çevirir.
     *
     * En **yeni** satırlar her zaman korunur: kullanıcının baktığı yer orası.
     * Tavan aşılırsa en eski satırlar düşürülür ve `dropped` sayacı artar —
     * yeniden açıldığında ekran "en eski N olay gösterilmiyor" diyebilir.
     */
    fun encode(state: CouncilTimeline.State): String {
        var lines = state.lines.map { l ->
            if (l.detail.length <= DETAIL_LIMIT) l
            else l.copy(detail = l.detail.take(DETAIL_LIMIT - 1) + "…")
        }
        var dropped = state.dropped
        while (true) {
            val text = render(lines, dropped)
            if (text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) return text
            if (lines.isEmpty()) return text
            // Çeyrekte bir atarak ilerle: 500 satırda en fazla ~9 tur.
            val excess = (lines.size / 4).coerceAtLeast(1)
            lines = lines.drop(excess)
            dropped += excess
        }
    }

    private fun render(lines: List<CouncilTimeline.Line>, dropped: Int): String {
        val arr = JSONArray()
        lines.forEach { l ->
            arr.put(
                JSONArray().apply {
                    put(l.atMs)
                    put(l.who)
                    put(l.kind)
                    put(l.detail)
                },
            )
        }
        return JSONObject().apply {
            put("version", VERSION)
            put("dropped", dropped)
            put("lines", arr)
        }.toString()
    }

    /**
     * Bozuk/eksik/anlaşılmaz metinde `null` döner — **istisna fırlatmaz**.
     *
     * Çağıran bu `null`'ı görünce dosyayı `.bad` olarak yana alır; sessizce
     * silmez. Bir bozuk dosya yüzünden koşu listesinin tamamı kullanılamaz
     * hâle gelmemeli (`TeamStore` kalıbı).
     */
    fun decode(text: String): CouncilTimeline.State? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        if (root.optInt("version", -1) != VERSION) return null
        val lines = root.optJSONArray("lines") ?: return null
        val out = ArrayList<CouncilTimeline.Line>(lines.length())
        for (i in 0 until lines.length()) {
            val row = lines.optJSONArray(i) ?: return null
            // Damgasız satır yazılmaz (bellekteki `append` ile aynı kural):
            // yanlış saat, eksik satırdan kötüdür.
            val atMs = row.optLong(0, 0L)
            if (atMs <= 0L) return null
            out.add(
                CouncilTimeline.Line(
                    atMs = atMs,
                    who = row.optString(1),
                    kind = row.optString(2),
                    detail = row.optString(3),
                ),
            )
        }
        return CouncilTimeline.State(lines = out, dropped = root.optInt("dropped", 0))
    }
}
