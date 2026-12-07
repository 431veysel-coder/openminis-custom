package com.openminis.app.ui.util

/**
 * [2026-12-06 · g64] **Model markası — tek renk/ikon kaynağı.**
 *
 * ## Ölçülen arıza
 *
 * Aynı modelin adı beş ekranda farklı görünüyordu: "GPT-4o" aramada mor,
 * sağlayıcı listesinde gri, ekip raporunda renksiz. Sebep, her ekranın kendi
 * `when (modelId.contains("gpt"))` yazması — ve biri güncellenince diğerlerinin
 * sessizce eski kalması.
 *
 * ## Kural
 *
 * Marka **kimlikten** çıkarılır: sağlayıcı kimliği > model kimliği. Bilinmeyen
 * model **nötr** döner (uydurma renk yok). Renk hex olarak verilir; Compose
 * tarafı `Color(brand.color)` yapar — bu sınıf saf kalır, test edilebilir.
 */
object ModelBrandResolver {

    enum class Brand(val label: String, val color: Long, val glyph: String) {
        OPENAI("OpenAI", 0xFF10A37F, "◆"),
        ANTHROPIC("Anthropic", 0xFFD97757, "✳"),
        GOOGLE("Google", 0xFF4285F4, "✦"),
        XAI("xAI", 0xFF111111, "𝕏"),
        META("Meta", 0xFF0866FF, "∞"),
        MISTRAL("Mistral", 0xFFFF7000, "▲"),
        DEEPSEEK("DeepSeek", 0xFF4D6BFE, "D"),
        QWEN("Qwen", 0xFF6A3DE8, "Q"),
        LOCAL("Yerel", 0xFF6B7280, "⌂"),
        NEUTRAL("Model", 0xFF6B7280, "●"),
    }

    /**
     * Marka seç.
     *
     * Sıra: sağlayıcı kimliği daha **güçlü** bir sinyal (aynı model farklı
     * sağlayıcıdan gelebilir, ör. OpenRouter üzerinden GPT). Sağlayıcı
     * tanınmıyorsa model kimliğine bakılır.
     */
    fun of(providerId: String?, modelId: String?): Brand {
        resolveProvider(providerId)?.let { return it }
        return resolveModel(modelId)
    }

    fun resolveProvider(providerId: String?): Brand? {
        val p = providerId?.lowercase() ?: return null
        return when {
            p.contains("openai") -> Brand.OPENAI
            p.contains("anthropic") || p.contains("claude") -> Brand.ANTHROPIC
            p.contains("google") || p.contains("gemini") || p.contains("vertex") -> Brand.GOOGLE
            p.contains("xai") || p.contains("grok") -> Brand.XAI
            p.contains("meta") || p.contains("llama") -> Brand.META
            p.contains("mistral") -> Brand.MISTRAL
            p.contains("deepseek") -> Brand.DEEPSEEK
            p.contains("qwen") || p.contains("alibaba") -> Brand.QWEN
            p.contains("local") || p.contains("ollama") || p.contains("llama.cpp") -> Brand.LOCAL
            else -> null
        }
    }

    fun resolveModel(modelId: String?): Brand {
        val m = modelId?.lowercase() ?: return Brand.NEUTRAL
        return when {
            m.startsWith("gpt") || m.contains("o1") || m.contains("o3") || m.contains("chatgpt") -> Brand.OPENAI
            m.contains("claude") -> Brand.ANTHROPIC
            m.contains("gemini") || m.startsWith("gemma") -> Brand.GOOGLE
            m.contains("grok") -> Brand.XAI
            m.contains("llama") -> Brand.META
            m.contains("mistral") || m.contains("mixtral") || m.contains("codestral") -> Brand.MISTRAL
            m.contains("deepseek") -> Brand.DEEPSEEK
            m.contains("qwen") -> Brand.QWEN
            else -> Brand.NEUTRAL
        }
    }

    /**
     * Gösterilecek ad — model kimliği insan okur hâle gelir.
     *
     * Kural: **tanınamayan kimlik olduğu gibi kalır**; uydurma isim yazılmaz
     * (yanlış etiket, yanlış modeli seçtirir).
     */
    fun displayName(modelId: String?): String {
        val m = modelId?.trim().orEmpty()
        if (m.isEmpty()) return Brand.NEUTRAL.label
        val known = mapOf(
            "gpt-4o" to "GPT-4o", "gpt-4o-mini" to "GPT-4o mini",
            "gpt-4.1" to "GPT-4.1", "o3" to "o3", "o3-mini" to "o3 mini",
            "claude-sonnet-4-5" to "Claude Sonnet 4.5",
            "claude-opus-4" to "Claude Opus 4",
            "gemini-2.5-pro" to "Gemini 2.5 Pro",
            "gemini-2.5-flash" to "Gemini 2.5 Flash",
            "grok-4" to "Grok 4",
        )
        return known[m.lowercase()] ?: m
    }

    /** Tek satır rozet metni: "◆ OpenAI · GPT-4o mini". */
    fun badge(providerId: String?, modelId: String?): String {
        val b = of(providerId, modelId)
        val name = displayName(modelId)
        return if (name == b.label) "${b.glyph} ${b.label}" else "${b.glyph} ${b.label} · $name"
    }
}
