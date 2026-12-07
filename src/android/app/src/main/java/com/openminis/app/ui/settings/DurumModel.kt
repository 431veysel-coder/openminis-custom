package com.openminis.app.ui.settings

import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-06 · g32] **DURUM defterinin okunabilir hâli.**
 *
 * ## Neden ayrı bir sınıf
 *
 * `DURUM.json` betikle üretiliyor (`scripts/ozel/durum.py`); biçimi zamanla
 * büyüyor. Ekranın içinde `optJSONArray` çağrıları dağılırsa, biçim değişince
 * ekran sessizce boşalır. Ayrıştırma **tek** yerde: burada, test edilebilir.
 *
 * ## İki kural
 *
 * 1. **Bilinmeyen bölüm atılmaz.** Şema büyüdüğünde yeni bölüm ekranda
 *    görünmeli; sabit bir liste yeni bölümü sessizce yutar.
 * 2. **Kırpma söylenir.** Uzun listeler (129 "bitti" satırı) kırpılır ama
 *    "129 satırın 20'si gösteriliyor" yazılır — eksik görünüm tam sanılmasın.
 */
object DurumModel {

    /** Bir bölüm: başlık + satırlar + kırpma bilgisi. */
    data class Section(
        val key: String,
        val title: String,
        val lines: List<String>,
        val total: Int,
    ) {
        val truncated: Boolean get() = total > lines.size
    }

    data class Doc(
        val generatedAt: String,
        val version: String,
        val sections: List<Section>,
        val rawError: String? = null,
    )

    /** Bölüm anahtarı → Türkçe başlık. Bilinmeyen anahtar başlık olarak kalır. */
    private val TITLES = linkedMapOf(
        "amac" to "Amaç",
        "kisitlar" to "Kısıtlar",
        "bitti" to "Bitti",
        "siradaki" to "Sıradaki",
        "yapiliyor" to "Yapılıyor",
        "yapilmadi" to "Yapılmadı",
        "kontrol" to "Kontroller",
        "testler" to "Testler",
        "dosyalar" to "Dosyalar",
        "kararlar" to "Kararlar",
        "yanlis_varsayimlar" to "Yanlış varsayımlar",
        "olcumler" to "Ölçümler",
        "acik_sorular" to "Açık sorular",
        "riskler" to "Riskler",
    )

    /** İlk beş bölüm asla kırpılmaz (kullanıcının baktığı yer). */
    private val NEVER_TRIM = setOf("amac", "kisitlar", "bitti", "siradaki", "riskler")

    fun parse(json: String, maxLines: Int = 20): Doc {
        val root = runCatching { JSONObject(json) }
            .getOrElse { return Doc("", "", emptyList(), "DURUM.json okunamadı: ${it.message}") }

        val generated = root.optString("uretim")
        val version = root.optJSONObject("kimlik")?.optString("surum").orEmpty()

        val sections = mutableListOf<Section>()
        // 1) Bilinen sıra
        for ((key, title) in TITLES) {
            val arr = root.optJSONArray(key) ?: continue
            sections += section(key, title, arr, maxLines)
        }
        // 2) Tanımadığımız bölümler — atılmaz, sonuna eklenir.
        val known = TITLES.keys + setOf("sema", "uretim", "kimlik")
        for (k in root.keys()) {
            if (k in known) continue
            val arr = root.optJSONArray(k) ?: continue
            sections += section(k, k.replace('_', ' ').replaceFirstChar { it.uppercase() }, arr, maxLines)
        }
        return Doc(generated, version, sections)
    }

    private fun section(key: String, title: String, arr: JSONArray, maxLines: Int): Section {
        val all = (0 until arr.length()).map { i -> render(arr.opt(i)) }
        val limit = if (key in NEVER_TRIM) maxOf(maxLines, 40) else maxLines
        return Section(key, title, all.take(limit), all.size)
    }

    /** JSON değeri → tek satır metin. Nesne ise "k:v" alanları. */
    fun render(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is String -> v
        is JSONObject -> v.keys().asSequence()
            .joinToString(" · ") { k -> "$k: ${v.opt(k).toString().take(90)}" }
        is JSONArray -> (0 until v.length()).joinToString(" · ") { v.opt(it).toString() }
        else -> v.toString()
    }

    /**
     * [g33 · 2026-12-06] **Oturum başında isteme giren blok.**
     *
     * Kural: yalnız **kısa** üç bölüm girer (amaç, sıradaki, riskler) — tam
     * defter 44 KB, her turda göndermek bağlamı yakar. Kırpma yazılır.
     * Kullanıcı GLOBAL iznini kapatırsa [enabled] false döner ve hiç girmez.
     */
    fun promptBlock(json: String, enabled: Boolean, maxNext: Int = 8): String? {
        if (!enabled) return null
        val d = parse(json, maxLines = maxNext)
        if (d.rawError != null) return null
        val amac = d.sections.firstOrNull { it.key == "amac" }?.lines?.firstOrNull()
        val siradaki = d.sections.firstOrNull { it.key == "siradaki" }?.lines.orEmpty()
        val riskler = d.sections.firstOrNull { it.key == "riskler" }?.lines.orEmpty()
        if (amac == null && siradaki.isEmpty()) return null
        return buildString {
            append("## DEFTER (oturum başı anlık görüntüsü")
            if (d.generatedAt.isNotBlank()) append(": ").append(d.generatedAt)
            append(")\n")
            amac?.let { append("AMAÇ: ").append(it.take(240)).append('\n') }
            if (siradaki.isNotEmpty()) {
                append("SIRADAKİ (").append(siradaki.size).append("):\n")
                siradaki.take(maxNext).forEach { append("- ").append(it.take(120)).append('\n') }
            }
            if (riskler.isNotEmpty()) {
                append("RİSK: ").append(riskler.first().take(200)).append('\n')
            }
        }
    }

    /** Tek satır özet — ayarlar satırının alt metni. */
    fun summary(doc: Doc): String {
        if (doc.rawError != null) return doc.rawError
        val bitti = doc.sections.firstOrNull { it.key == "bitti" }?.total ?: 0
        val siradaki = doc.sections.firstOrNull { it.key == "siradaki" }?.total ?: 0
        val surum = doc.version.takeIf { it.isNotBlank() } ?: "?"
        return "$surum · $bitti bitti · $siradaki sıradaki"
    }
}
