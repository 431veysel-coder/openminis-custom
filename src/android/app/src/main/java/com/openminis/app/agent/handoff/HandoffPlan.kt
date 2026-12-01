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
    const val SUGGEST_FRACTION = 0.70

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
    )

    private fun sayi(n: Int): String = when {
        n >= 1_000_000 -> String.format("%.1fM", n / 1_000_000.0)
        n >= 1_000 -> String.format("%.1fk", n / 1_000.0)
        else -> n.toString()
    }

    /**
     * Devir belgesi. **Beş bölüm**, fazlası yok: uzun bir devir dosyası, özetin
     * ta kendisi olur ve aynı sorunu geri getirir.
     */
    fun render(input: Input, number: Int, atMs: Long, dateText: String): String = buildString {
        val yuzde = if (input.windowTokens > 0) {
            Math.round(input.usedTokens * 100.0 / input.windowTokens).toInt()
        } else 0
        appendLine("# Bağlam ${number.toString().padStart(2, '0')} — ${input.sessionTitle.ifBlank { "(başlıksız oturum)" }}")
        appendLine()
        appendLine("> Açıldı: $dateText · Kaynak: otomatik devir (F9) · **Bu dosya değişmez.**")
        appendLine("> Yeni bilgi → yeni bağlam. Bu dosyayı düzenlemek, geçmişi yeniden yazmaktır.")
        appendLine()
        appendLine("## Amaç")
        appendLine()
        if (input.lastUserMessages.isEmpty()) {
            appendLine("_(son kullanıcı isteği kaydedilmedi)_")
        } else {
            appendLine("Son istek: ${input.lastUserMessages.first().take(400)}")
            if (input.lastUserMessages.size > 1) {
                appendLine()
                appendLine("Önceki istekler (en yeniden eskiye):")
                input.lastUserMessages.drop(1).take(5).forEach { appendLine("- ${it.take(200)}") }
            }
        }
        appendLine()
        appendLine("## Kararlar ve gerekçe")
        appendLine()
        appendLine("_Bu oturumda alınan kararlar otomatik çıkarılamaz — devralan ajan `notlar/` altına ekler._")
        appendLine()
        appendLine("## Açık uçlar")
        appendLine()
        if (input.openEnds.isEmpty()) {
            appendLine("_(kayıtlı açık uç yok — devralan ajan önce son isteği okur)_")
        } else {
            input.openEnds.forEach { appendLine("- $it") }
        }
        appendLine()
        appendLine("## Ölçümler")
        appendLine()
        appendLine("| Ne | Değer |")
        appendLine("|---|---|")
        appendLine("| Bağlam | ${sayi(input.usedTokens)} / ${sayi(input.windowTokens)} jeton (%$yuzde) |")
        appendLine("| Tur | ${input.turns} |")
        appendLine("| Model | ${input.model.ifBlank { "bilinmiyor" }} |")
        appendLine("| Devir anı | $atMs |")
        appendLine()
        appendLine("## Yanlış varsayımlar (denendi, olmadı)")
        appendLine()
        appendLine("_(boş bırakmak serbest; uydurmak yasak)_")
        if (input.tools.isNotEmpty()) {
            appendLine()
            appendLine("## Kullanılan araçlar")
            appendLine()
            input.tools.sortedByDescending { it.second }.take(12).forEach {
                appendLine("- ${it.first} × ${it.second}")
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
    }
}
