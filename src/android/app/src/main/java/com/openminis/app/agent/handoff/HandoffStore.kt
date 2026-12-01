package com.openminis.app.agent.handoff

import com.openminis.app.logging.AppLogger
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * [F9 · 2026-12-01] **Devir dosyalarını diske yaz.**
 *
 * Kök: `/var/minis/shared/bolumler/<bolum>/`. `shared` bilerek seçildi:
 * 2026-12-01'de kanıtlandı ki `/var/minis/workspace` **oturumluktur** — yeni
 * sohbette boşalır. Devir dosyası oraya yazılsaydı, devrettiğimiz bağlam tam
 * ihtiyaç anında kaybolurdu.
 *
 * ## Ne yazar
 *
 * `gNN-baglam/OZET.md` (beş bölüm) + `KISA-YOLLAR.md` + `DOSYALAR.md` +
 * boş `notlar/`. `INDEX.md` yeniden üretilir.
 *
 * ## Değişmezlik
 *
 * Var olan klasöre **yazmaz**: numara çakışırsa bir sonrakine geçer. Geçmiş bir
 * devri sessizce ezmek, bu özelliğin tek gerçek kaybı olurdu.
 *
 * Bütün işlemler `runCatching` ile: yazma başarısızsa sohbet akışı etkilenmez,
 * çağıran `null` alır ve kullanıcıya "yazılamadı" der.
 */
object HandoffStore {

    private const val TAG = "HandoffStore"

    /** Bölüm kimlikleri — `devret.py` ile aynı liste. */
    const val SECTION_CHAT = "sohbet"

    fun root(): File = File("/var/minis/shared/bolumler")

    fun sectionDir(section: String): File = File(root(), section)

    /** Var olan bağlam klasörü adları (`gNN-baglam`). */
    fun existing(section: String): List<String> =
        sectionDir(section).listFiles { f -> f.isDirectory }?.map { it.name } ?: emptyList()

    /**
     * Yeni bir bağlam yazar ve `OZET.md`'nin yolunu döndürür; yazamazsa `null`.
     */
    fun write(section: String, input: HandoffPlan.Input, atMs: Long): File? = runCatching {
        val dizin = sectionDir(section)
        if (!dizin.exists() && !dizin.mkdirs()) return null
        val no = HandoffPlan.nextNumber(existing(section))
        val hedef = File(dizin, HandoffPlan.dirName(no))
        // Değişmezlik: var olan numaranın üstüne yazma.
        if (hedef.exists()) return null
        if (!hedef.mkdirs()) return null
        File(hedef, "notlar").mkdirs()

        val tarih = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(atMs))
        val ozet = File(hedef, "OZET.md")
        ozet.writeText(HandoffPlan.render(input, no, atMs, tarih))

        File(hedef, "KISA-YOLLAR.md").writeText(
            "# Kısa yollar — bağlam ${HandoffPlan.dirName(no)}\n\n" +
                "> Yeniden üretmesi pahalı olan şey burada. Özet değil, kopyala-çalıştır.\n\n" +
                "## Yollar\n\n| Ne | Yol |\n|---|---|\n| Devir kökü | `/var/minis/shared/bolumler/$section` |\n",
        )
        File(hedef, "DOSYALAR.md").writeText(
            "# Dosyalar — bağlam ${HandoffPlan.dirName(no)}\n\n" +
                "> Yollar aynen yazılır; özetlenirse devralan ajan yanlış dosyaya gider.\n\n" +
                "| Yol | Ne | Neden önemli |\n|---|---|---|\n",
        )

        // [v2] Yapısal eş: makine doğrular, insan okumaz. Markdown'da eksik
        // bölüm sessizce geçer; JSON'da geçmez. `denetle` ikisini karşılaştırır.
        runCatching { File(hedef, "state.json").writeText(stateJson(input, no, atMs)) }

        runCatching { yenileIndex(section) }
        AppLogger.info(TAG, "handoff written: ${ozet.absolutePath}")
        ozet
    }.onFailure {
        AppLogger.warning(TAG, "handoff write failed: ${it.message}")
    }.getOrNull()

    /**
     * `INDEX.md` — her sohbette yüklenen tek dosya. En fazla 60 satır: indeks
     * şişerse "her zaman yüklenen" olmaktan çıkar ve özetin aynısı olur.
     */
    fun yenileIndex(section: String): Boolean = runCatching {
        val dizin = sectionDir(section)
        val satirlar = mutableListOf(
            "# Sohbet — bağlam indeksi",
            "",
            "> Bu dosya her sohbette yüklenir. ≤60 satır. Ayrıntı: `gNN-baglam/OZET.md`.",
            "",
            "| # | Bağlam | Tarih |",
            "|---|---|---|",
        )
        existing(section)
            .filter { it.startsWith("g") }
            .sorted()
            .take(MAX_INDEX_ROWS)
            .forEach { ad ->
                val ozet = File(File(dizin, ad), "OZET.md")
                val (baslik, tarih) = runCatching {
                    val ilk = ozet.readLines().take(6)
                    val b = ilk.firstOrNull().orEmpty().removePrefix("# Bağlam ").substringAfter("— ").trim()
                    val t = ilk.firstOrNull { it.contains("Açıldı:") }
                        ?.substringAfter("Açıldı:")?.trim()?.take(10).orEmpty()
                    b to t
                }.getOrDefault("" to "")
                satirlar += "| ${ad.take(3).drop(1)} | [$baslik]($ad/OZET.md) | $tarih |"
            }
        File(dizin, "INDEX.md").writeText(satirlar.joinToString("\n") + "\n")
        true
    }.getOrDefault(false)


    /** [v2] `state.json` — şema sürümlü, alanları tipli. */
    fun stateJson(input: HandoffPlan.Input, number: Int, atMs: Long): String =
        org.json.JSONObject().apply {
            put("schema_version", 2)
            put("number", number)
            put("opened_at", atMs)
            put("turns", input.turns)
            put("tokens_used", input.usedTokens)
            put("tokens_window", input.windowTokens)
            put("model", input.model)
            put("done", org.json.JSONArray(input.done))
            put("doing", org.json.JSONArray(input.doing))
            put("todo", org.json.JSONArray(input.openEnds))
            put("constraints", org.json.JSONArray(input.constraints))
            put("pointers", org.json.JSONArray(input.pointers))
            put("identifiers", org.json.JSONObject().apply {
                input.identifiers.forEach { (k, v) -> put(k, v) }
            })
            put("evidence", org.json.JSONArray().apply {
                input.evidence.forEach { p3 ->
                    val i = p3.first
                    val k = p3.second
                    val t = p3.third
                    val o = org.json.JSONObject()
                    o.put("claim", i)
                    o.put("source", k)
                    o.put("kind", t)
                    put(o)
                }
            })
        }.toString(2)

    /** İndekste en fazla bu kadar satır: 60 sınırından başlıklar düşüldükten sonra kalan. */
    private const val MAX_INDEX_ROWS = 50
}
