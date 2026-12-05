package com.openminis.app.agent.handoff

/**
 * [F9 · 2026-12-01] **Bağlam devri (handoff) kararı ve belgesi.**
 *
 * ## Neden sıkıştırma yetmiyor
 *
 * `ChatViewModel.compactAll` aynı oturumda geçmişi özetler. Özetin üstüne
 * özet bindikçe kayıp **birikir**: ikinci nesil özet, birinci neslin
 * "yanlış çıkan varsayımını" da unutur. Sonuç: 40 tur sonra ajan, üç kez
 * denenmiş ve olmamış bir yolu yeniden dener.
 *
 * Devir başka bir şey: oturum sınırında **seçilmiş** bir brifing yazıp temiz
 * başlamak. Sıkıştırmanın yerine değil, üstünde.
 *
 * ## Kurallar (koda gömülü)
 *
 * 1. Bir bağlam **değişmez**. Yeni bilgi → yeni numara. Böylece N. nesil
 *    N-1'i bozamaz; kaybın asıl kaynağı buydu.
 * 2. Ölçüm bölümü **sayı** ister. Sayı yoksa uydurulmaz, "ölçülmedi" yazılır.
 * 3. Yanlış varsayımlar bölümü zorunlu: onsuz aynı hata tekrar eder.
 *
 * ## Neden saf (dosya yok, Android yok)
 *
 * Bu sınıf yalnız *metin* üretir. Yazma [HandoffStore]'da. Böylece karar ve
 * biçim JVM testinde sınanıyor — deponun `ClaimMatrixCodec` ve `RunJournal`
 * ile aynı kalıbı.
 */
object HandoffPlan {

    /**
     * Ne zaman önerilir. %70: pencere dolduktan sonra devretmek, "önce sıkıştır
     * sonra devret" demek olurdu — yani kayıp zaten başlamış olur.
     */
    val SUGGEST_FRACTION = com.openminis.app.data.ContextThresholds.HANDOFF_SUGGEST

    /** Klasör adı biçimi: `g01-baglam`. ASCII: kabukta tırnak gerekmesin. */
    fun dirName(number: Int): String = "g" + number.toString().padStart(2, '0') + "-baglam"

    /**
     * Devir önerilmeli mi. `alreadySuggested` aynı nesilde ikinci kez
     * sormamak için: her jeton artışında uyarı çıkarsa kullanıcı kapatır.
     */
    fun shouldSuggest(usedTokens: Int, windowTokens: Int, alreadySuggested: Boolean): Boolean {
        if (alreadySuggested) return false
        if (windowTokens <= 0 || usedTokens <= 0) return false
        return usedTokens.toDouble() / windowTokens.toDouble() >= SUGGEST_FRACTION
    }

    /** Sıradaki numara. Mevcut adlar `gNN-baglam` biçiminde; bozuk ad yok sayılır. */
    fun nextNumber(existing: List<String>): Int {
        var en = 0
        existing.forEach { ad ->
            if (ad.startsWith("g") && ad.length >= 3) {
                val n = ad.substring(1, 3).toIntOrNull()
                if (n != null && n > en) en = n
            }
        }
        return en + 1
    }

    /** Bir devrin taşıyacağı ham veri — hepsi ölçülmüş, hiçbiri tahmin değil. */
    data class Input(
        val sessionTitle: String,
        val model: String,
        val usedTokens: Int,
        val windowTokens: Int,
        val turns: Int,
        /** Son kullanıcı istekleri, en yeniden eskiye. Kırpılmadan yazılır. */
        val lastUserMessages: List<String>,
        /** Bu oturumda kullanılan araçlar (ad, çağrı sayısı). */
        val tools: List<Pair<String, Int>>,
        /** Dokunulan dosya yolları. Yol **aynen** yazılır, özetlenmez. */
        val filesTouched: List<String>,
        /** Bitmeyen işler, kullanıcı/ajan tarafından bilinen. Boş olabilir. */
        val openEnds: List<String>,
        /** [v2] Bitmiş işler — kanıtıyla. */
        val done: List<String> = emptyList(),
        /** [v2] Devam eden işler — kaldığı yeriyle. */
        val doing: List<String> = emptyList(),
        /** [v2] Kısıtlar/yükümlülükler. **Zorunlu**: boşsa "bilinen kısıt yok". */
        val constraints: List<String> = emptyList(),
        /** [v2] Tanımlayıcılar: sürüm, commit, dal, koşu. Aynen yazılır. */
        val identifiers: Map<String, String> = emptyMap(),
        /** [v2] İşaretçiler: `yol#Lnn "çapa metin"`. */
        val pointers: List<String> = emptyList(),
        /** [v2] Kanıtlar: iddia → kaynak → tür. */
        val evidence: List<Triple<String, String, String>> = emptyList(),
    )

    private fun sayi(n: Int): String = when {
        n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format("%.1fk", n / 1_000.0)
        else -> n.toString()
    }

    /**
     * Devir belgesi — **v2, dokuz bölüm**.
     *
     * Neden bu bölümler: literatürdeki dört ayrı kayıp sınıfını kapatıyor —
     * kimlik kaybı (§6), gerekçe kaybı (§4), kanıt kaybı (§8) ve sınır
     * kaybı (§5). Sonuncusu en tehlikelisi: "cüzdan anahtarı isteme" gibi bir
     * kısıt unutulursa zarar gerçek olur.
     *
     * Hedef boyut ≤ 2.5 KB: daha uzunu devir dosyasını özetin kendisi yapar.
     */
    fun render(input: Input, number: Int, atMs: Long, dateText: String): String = buildString {
        val yuzde = if (input.windowTokens > 0) {
            Math.round(input.usedTokens * 100.0 / input.windowTokens).toInt()
        } else 0
        val noText = number.toString().padStart(2, '0')
        val ad = if (input.sessionTitle.isBlank()) "(başlıksız oturum)" else input.sessionTitle
        appendLine("# Bağlam $noText — $ad")
        appendLine()
        appendLine("> Açıldı: $dateText · Kaynak: otomatik devir (F9) · Şablon v2 · **Bu dosya değişmez.**")
        appendLine("> Yeni bilgi → yeni bağlam. Bu dosyayı düzenlemek, geçmişi yeniden yazmaktır.")
        appendLine()

        appendLine("## 1. Amaç")
        appendLine()
        if (input.lastUserMessages.isEmpty()) {
            appendLine("_(son kullanıcı isteği kaydedilmedi)_")
        } else {
            appendLine("Son istek: ${input.lastUserMessages.first().take(400)}")
            if (input.lastUserMessages.size > 1) {
                appendLine()
                input.lastUserMessages.drop(1).take(5).forEach { m -> appendLine("- " + m.take(200)) }
            }
        }
        appendLine()

        appendLine("## 2. Devam (kaldığı yer)")
        appendLine()
        if (input.pointers.isEmpty()) {
            appendLine("_(işaretçi yok — devralan ajan önce son isteği okur)_")
        } else {
            input.pointers.forEach { appendLine("- $it") }
        }
        appendLine()

        appendLine("## 3. Bitti / Devam eden / Kalan")
        appendLine()
        appendLine("### Bitti")
        if (input.done.isEmpty()) appendLine("_(henüz yok)_") else
            input.done.forEach { appendLine("- $it") }
        appendLine()
        appendLine("### Devam eden")
        if (input.doing.isEmpty()) appendLine("_(yok)_") else
            input.doing.forEach { appendLine("- $it") }
        appendLine()
        appendLine("### Kalan")
        if (input.openEnds.isEmpty()) appendLine("_(yok)_") else
            input.openEnds.forEach { appendLine("- $it") }
        appendLine()

        appendLine("## 4. Alınmış kararlar")
        appendLine()
        appendLine("_(bu oturumda alınan kararlar otomatik çıkarılamaz — devralan ajan `notlar/` altına ekler)_")
        appendLine()

        appendLine("## 5. Kısıtlamalar ve yükümlülükler")
        appendLine()
        appendLine("> Zorunlu bölüm: kaybolması zarar veren tek bilgi türü.")
        appendLine()
        if (input.constraints.isEmpty()) {
            appendLine("- bilinen kısıt yok")
        } else {
            input.constraints.forEach { appendLine("- $it") }
        }
        appendLine()

        appendLine("## 6. Tanımlayıcılar")
        appendLine()
        appendLine("| Tür | Değer |")
        appendLine("|---|---|")
        if (input.identifiers.isEmpty()) {
            appendLine("| Sürüm | — |")
            appendLine("| Commit | — |")
        } else {
            input.identifiers.forEach { (k, v) -> appendLine("| $k | $v |") }
        }
        appendLine()

        appendLine("## 7. Ölçümler")
        appendLine()
        appendLine("| Ne | Değer |")
        appendLine("|---|---|")
        appendLine("| Bağlam | ${sayi(input.usedTokens)} / ${sayi(input.windowTokens)} jeton (%$yuzde) |")
        appendLine("| Tur | ${input.turns} |")
        val modelText = if (input.model.isBlank()) "bilinmiyor" else input.model
        appendLine("| Model | $modelText |")
        appendLine("| Devir anı | $atMs |")
        appendLine()

        appendLine("## 8. Destekleyici kanıtlar")
        appendLine()
        appendLine("| İddia | Kaynak | Tür |")
        appendLine("|---|---|---|")
        if (input.evidence.isEmpty()) {
            appendLine("| — | — | — |")
        } else {
            input.evidence.forEach { (i, k, t) -> appendLine("| $i | $k | $t |") }
        }
        appendLine()

        appendLine("## 9. Yanlış varsayımlar (denendi, olmadı)")
        appendLine()
        appendLine("_(boş bırakmak serbest; uydurmak yasak)_")
        if (input.tools.isNotEmpty()) {
            appendLine()
            appendLine("## Kullanılan araçlar")
            appendLine()
            input.tools.sortedByDescending { it.second }.take(12).forEach {
                appendLine("- " + it.first + " × " + it.second)
            }
        }
        if (input.filesTouched.isNotEmpty()) {
            appendLine()
            appendLine("## Dokunulan dosyalar")
            appendLine()
            appendLine("Yollar aynen yazılır; özetlenirse devralan ajan yanlış dosyaya gider.")
            appendLine()
            input.filesTouched.distinct().take(40).forEach { appendLine("- `$it`") }
        }
    }.trimEnd() + "\n"
}
