package com.openminis.app.agent.screen

/**
 * [2026-12-06 · g5] **Canlı ekran — ajanın uygulama ekranını görmesi.**
 *
 * ## Ne yapar / ne yapmaz
 *
 * Ajan **yapısal** ekran özetini okur: hangi ekran, hangi düğme, hangi metin.
 * Piksel görmez; ekran görüntüsü çekmez. Bu bilinçli: piksel okumak ağır ve
 * kırılgan, yapısal ağaç hem hafif hem kararlı.
 *
 * ## Üç sınır (gizlilik ve güvenlik)
 *
 * 1. **Varsayılan kapalı.** Kullanıcı ayardan açmadıkça hiçbir okuma yapılmaz.
 * 2. **Sır maskesi.** Ekranda bir parola/anahtar görünüyorsa özete **girmez**.
 *    `password`, `token`, `anahtar` içeren alanların değeri `***` olur.
 * 3. **Okuma ≠ dokunma.** Bu dosya yalnız *özet çıkarır*. Dokunma ayrı bir
 *    yetkidir ve geri dönüşü olmadığı için her seferinde onay ister.
 *
 * ## Neden "özet" ve neden sınırlı
 *
 * 200 düğmelik bir ekranı olduğu gibi isteme koymak bağlamı yakar. Kural:
 * **en çok [MAX_NODES] düğüm**, en çok [MAX_CHARS] karakter; kırpma yazılır.
 */
object ScreenSnapshot {

    const val MAX_NODES = 60
    const val MAX_CHARS = 2_000

    /** Ekrandaki tek öğe — görünür metin + rol + dokunulabilirlik. */
    data class Node(
        val text: String,
        val role: String = "text",
        val clickable: Boolean = false,
        /** Gizli alan mı (parola/anahtar). */
        val sensitive: Boolean = false,
    )

    data class Snapshot(
        val screen: String,
        val nodes: List<Node>,
        val truncated: Int = 0,
    ) {
        fun render(): String = buildString {
            append("### Ekran: ").append(screen).append('\n')
            nodes.forEach { n ->
                append("- ")
                append(if (n.clickable) "[" + n.role + "] " else n.role + ": ")
                append(if (n.sensitive) "***" else n.text.take(80))
                append('\n')
            }
            if (truncated > 0) append("… ").append(truncated).append(" öğe kırpıldı\n")
        }
    }

    /**
     * Özet çıkar.
     *
     * @param enabled kullanıcı izni; false ise **hiçbir şey** dönmez
     */
    fun build(screen: String, nodes: List<Node>, enabled: Boolean): Snapshot? {
        if (!enabled) return null
        val visible = nodes.filter { it.text.isNotBlank() || it.clickable }
        // Sır alanı: metin ne olursa olsun maskelenir, kırpma sayılmaz.
        val sanitized = visible.map { n ->
            if (n.sensitive || looksSensitive(n.text)) n.copy(text = "***", sensitive = true) else n
        }
        var chars = 0
        val kept = mutableListOf<Node>()
        for (n in sanitized) {
            val len = n.text.length
            if (kept.size >= MAX_NODES || chars + len > MAX_CHARS) break
            kept += n
            chars += len
        }
        return Snapshot(screen, kept, sanitized.size - kept.size)
    }

    /** Metin sır gibi mi görünüyor — rol etiketi değil, **desen**. */
    fun looksSensitive(text: String): Boolean {
        val t = text.lowercase()
        if (listOf("parola", "şifre", "password", "anahtar", "api key", "token").any { t.contains(it) }) {
            return true
        }
        // Uzun, boşluksuz, karışık dizge: anahtar benzeri.
        return text.length >= 24 && !text.contains(' ') && text.any { it.isDigit() } && text.any { it.isLetter() }
    }

    /**
     * Ekran okumasının **ne zaman** yapılacağı — her turda değil.
     *
     * Kural: yalnız ajan **ekran hakkında** bir soru sorduğunda. Her turda
     * ekran okumak, bağlamı kullanıcının görmediği metinle doldurur.
     */
    fun shouldRead(userAskedAboutScreen: Boolean, enabled: Boolean): Boolean =
        enabled && userAskedAboutScreen
}
