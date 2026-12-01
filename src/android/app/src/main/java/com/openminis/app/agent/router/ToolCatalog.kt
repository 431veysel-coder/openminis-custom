package com.openminis.app.agent.router

/**
 * [F12 · 2026-12-02] **Plan koşullu araç yükleme.**
 *
 * ## Ölçülen sorun
 *
 * Araç açıklamaları toplam **3 662 jeton** (53 tanesi 150+ karakter). Her
 * istekte tamamı gönderiliyor. `ToolRouter` niyete göre daraltıyor ama model
 * daraltılmış listede **kalanları göremiyor**; `closedCatalog()` bu iş için
 * yazılmış ve **hiç çağrılmıyordu** (`.22` sınıfı, üçüncü kez).
 *
 * ## Çözüm
 *
 * İki parça:
 *  1. **Kapalı katalog istemi**: şema daraltıldığında modele tek satır —
 *     "şu araçlar var ama yüklenmedi; `tool_catalog` ile aç".
 *  2. **`tool_catalog` aracı**: `list` isim+tek satır döndürür, `load` açar.
 *
 * ## Neden bu, "hepsini kırpmaktan" iyi
 *
 * Açıklamayı kısaltmak, modelin aracı **yanlış kullanmasına** yol açar; ölçülen
 * bir maliyet (hatalı çağrı = 1 tur) 3 662 jetondan pahalı. Yükleme ise bilgiyi
 * silmez: ihtiyaç anında gelir. Literatürdeki adı **progressive disclosure**.
 *
 * ## Neden bu sınıf saf
 *
 * Karar (hangi araçlar yüklü, katalogda ne görünür) dosya/ağ bilmez; JVM'de
 * sınanır. Yazma yok, sadece liste karşılaştırması.
 */
object ToolCatalog {

    /** Katalog aracının şemadaki adı. */
    const val TOOL_NAME = "tool_catalog"

    /** İstemde görünen tek satırlık çağrı. */
    const val PROMPT_HINT =
        "More tools exist but were not loaded for this request. " +
            "Call `tool_catalog` with action=\"list\" to see them, then action=\"load\" " +
            "with the names you need (they stay available for the rest of this chat)."

    /**
     * Yüklü olmayan araçlar — istemde sayı olarak geçer.
     * Sıra korunur: modelin gördüğü sıra her turda aynı olsun (önbellek dostu).
     */
    fun hidden(allLoaded: List<String>, catalog: List<String>): List<String> =
        catalog.filter { it !in allLoaded }

    /**
     * `tool_catalog(list)` çıktısı: isim + tek satır açıklama.
     *
     * Tek satır: model hangi aracı isteyeceğine karar vermek için **konuya**
     * ihtiyaç duyar, tam şemaya değil. Tam şema ancak `load` sonrası gelir.
     */
    fun listText(hidden: List<String>, oneLiner: Map<String, String>): String {
        if (hidden.isEmpty()) return "All tools are already loaded."
        return buildString {
            appendLine("${hidden.size} tool(s) not loaded. Load with action=\"load\" and a \"names\" array:")
            hidden.forEach { ad ->
                val ozet = oneLiner[ad]?.takeIf { it.isNotBlank() } ?: "(no description)"
                appendLine("- $ad — $ozet")
            }
        }.trimEnd()
    }

    /**
     * `tool_catalog(load)` yanıtı. Tanınmayan ad **sessizce yutulmaz**:
     * model olmayan bir aracı istediğini bilmeli, yoksa aynı hatayı tekrarlar.
     */
    fun loadText(requested: List<String>, known: List<String>): String {
        val gecerli = requested.filter { it in known }.distinct()
        val gecersiz = requested.filter { it !in known }.distinct()
        return buildString {
            if (gecerli.isNotEmpty()) {
                appendLine("Loaded: ${gecerli.joinToString(", ")}. They are available from your next message.")
            } else {
                appendLine("Nothing was loaded.")
            }
            if (gecersiz.isNotEmpty()) {
                appendLine("Unknown name(s): ${gecersiz.joinToString(", ")}. " +
                    "Use action=\"list\" to see the real names.")
            }
        }.trimEnd()
    }

    /** İstem satırı: gizli araç yoksa **hiç yazılmaz** (boş satır jeton israfı). */
    fun promptHint(hiddenCount: Int): String =
        if (hiddenCount <= 0) "" else "$PROMPT_HINT ($hiddenCount hidden)"
}
