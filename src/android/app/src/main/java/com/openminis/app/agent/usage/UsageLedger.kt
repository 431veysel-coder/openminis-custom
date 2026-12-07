package com.openminis.app.agent.usage

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-07 · g94] **Jeton çağrı kaydı** — atfın besleyicisi.
 *
 * ## Ölçülen arıza
 * `UsageAttribution` çekirdeği yazıldı (6 test) ve ekranı yazıldı ama ekran
 * **boş listeyle** açılıyordu: hiçbir yer çağrı kaydı üretmiyordu. Yani "kime
 * kaç jeton" sorusunun cevabı yoktu; ekran dürüstçe "kayıt yok" diyordu.
 *
 * ## Ne yapar
 * Her model çağrısında `input+output+cache` jetonunu **tek satır** olarak yazar:
 * kim (üye/ana ajan), hangi model, kaç jeton, ne zaman. Halka tampon (son
 * [MAX] çağrı): sınırsız büyüyen bir defter, telefon için bellek sızıntısıdır.
 *
 * ## Neden dosya değil, bellek + toplamlar
 * Yazma sıcak yolda (her API çağrısı). Her çağrıda disk yazmak, ölçtüğümüz
 * gecikmeyi ölçülen şeye ekler. Kural: **bellek tut, kalıcı toplamı ayrı yaz**.
 * Kalıcı taraf `flushTo` ile toplamları (üye → jeton) yazar, ham satırları değil.
 */
object UsageLedger {

    /** Halka tampon boyu — son 200 çağrı eğilim için yeter, bellek için sınır. */
    const val MAX = 200

    private val calls = ArrayDeque<UsageAttribution.Call>()
    private val lock = Any()

    /** Bugünkü toplamlar: who → tokens (kalıcı, ham satır değil). */
    private val totals = HashMap<String, Int>()

    fun record(who: String, modelId: String?, tokens: Int?, atMs: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            calls.addLast(UsageAttribution.Call(who.ifBlank { UsageAttribution.MAIN }, modelId, tokens, atMs))
            while (calls.size > MAX) calls.removeFirst()
            if (tokens != null) {
                val k = who.ifBlank { UsageAttribution.MAIN }
                totals[k] = (totals[k] ?: 0) + tokens
            }
        }
    }

    fun snapshot(): List<UsageAttribution.Call> = synchronized(lock) { calls.toList() }

    fun report(): UsageAttribution.Report = UsageAttribution.report(snapshot())

    fun totalFor(who: String): Int = synchronized(lock) { totals[who] ?: 0 }

    fun clear() = synchronized(lock) {
        calls.clear()
        totals.clear()
    }

    /**
     * Toplamları diske yaz — ham satır değil.
     *
     * Neden: ham satırlar 200'lük pencere, uygulama ölürse kaybolur ama
     * **toplamlar** kaybolmamalı; kullanıcı "bu ay ne kadar harcadım" sorusunu
     * yeniden başlatmada da soruyor.
     */
    fun flushTo(dir: File) {
        runCatching {
            dir.mkdirs()
            val o = JSONObject()
            synchronized(lock) { totals.forEach { (k, v) -> o.put(k, v) } }
            File(dir, "usage-totals.json").writeText(o.toString())
        }
    }

    fun loadFrom(dir: File) {
        val f = File(dir, "usage-totals.json")
        if (!f.exists()) return
        runCatching {
            val o = JSONObject(f.readText())
            synchronized(lock) {
                totals.clear()
                o.keys().forEach { k -> totals[k] = o.optInt(k) }
            }
        }
    }

    /** Tek satır — durum çubuğu/çip için. */
    fun line(): String = report().line()

    /** Üye × model kırılımı (ekran bunu çizer). */
    fun byModel(): List<Triple<String, String, Int>> = UsageAttribution.byModel(snapshot())

    /** Eğilim: son N çağrı. */
    fun trend(window: Int = 30): Pair<List<Int>, Int> = UsageAttribution.trend(snapshot(), window)

    internal fun dumpJson(): String {
        val arr = JSONArray()
        snapshot().forEach { c ->
            arr.put(
                JSONObject().put("who", c.who).put("model", c.modelId ?: JSONObject.NULL)
                    .put("tokens", c.tokens ?: JSONObject.NULL).put("at", c.atMs),
            )
        }
        return arr.toString()
    }
}
