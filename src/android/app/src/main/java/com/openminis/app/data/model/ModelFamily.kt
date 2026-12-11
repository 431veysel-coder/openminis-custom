package com.openminis.app.data.model

/**
 * [p19 · 2026-12-11] **Model ailesi** — "bu model hangi aile" sorusunun TEK cevabı.
 *
 * ## Ölçülen arıza
 *
 * Aynı bilgi (model kimliği → aile) **altı ayrı yerde** prefix kuralı olarak
 * yazılmıştı:
 *
 * | Yer | Ne yapıyor |
 * |---|---|
 * | `ui/util/ModelBrandResolver` | rozet/renk |
 * | `data/model/ModelContextWindowHeuristic` | pencere boyu |
 * | `provider/openai/OpenAIModelsApi` | reasoning mi |
 * | `provider/thinking/ThinkingRuleResolver` | thinking lehçesi |
 * | `provider/ThinkingLevelCatalog` | thinking seviyesi |
 * | `provider/voice/CloudAsrProtocols` | ASR modeli mi |
 *
 * Sonuç: `ModelBrandResolver` "claude" görür, `ThinkingRuleResolver` "gpt-5"
 * arar, `ContextWindowHeuristic` "claude-" ile başlayanı arar — **üçü farklı
 * cevap verebilir**. Yeni bir aile eklemek altı dosyayı gezmek demekti.
 *
 * ## Neden burada (`data/model`)
 *
 * Sağlayıcı katmanı `ui/` import ederse `ui ↔ provider` döngüsü açılır
 * (`iliski-denetim` bunu yakalar). `data/model` her iki tarafın da
 * kullanabildiği nötr katmandır — zaten `LLMModel` burada.
 *
 * ## Dürüstlük
 *
 * Tanınmayan kimlik [Family.UNKNOWN] döner; **uydurma aile yok**. Bu, yanlış
 * etiketin yanlış model seçtirmesini engeller (`ModelBrandResolver`'ın kuralı).
 *
 * ## Kapsam
 *
 * Bu dosya **yalnız sınıflandırır**. Her çağrı yeri kendi davranışını korur;
 * taşıma parça parça yapılır (tek turda altı dosyayı değiştirmek, altı davranış
 * değişikliği demek olurdu).
 */
object ModelFamily {

    enum class Family(val wire: String) {
        OPENAI("openai"),
        ANTHROPIC("anthropic"),
        GOOGLE("google"),
        XAI("xai"),
        META("meta"),
        MISTRAL("mistral"),
        DEEPSEEK("deepseek"),
        QWEN("qwen"),
        KIMI("kimi"),
        ZHIPU("zhipu"),
        LOCAL("local"),

        /** Tanınmadı. Uydurma yok — çağıran kendi varsayılanına düşer. */
        UNKNOWN("unknown"),
    }

    /**
     * Model kimliğinden aile. **Sıra önemli**: daha özel desenler önce.
     *
     * `o3`/`o4` gibi kısa adlar `contains` ile aranmaz — `openrouter/...` gibi
     * bir yol içinde kazara eşleşirler. Onlar `startsWith` + yol-sonu biçimiyle
     * aranır (aşağıdaki [id] normalizasyonu).
     */
    fun of(modelId: String?): Family {
        val raw = modelId?.trim()?.lowercase().orEmpty()
        if (raw.isEmpty()) return Family.UNKNOWN
        // "openrouter/anthropic/claude-3" → son parça asıl modeldir.
        val id = raw.substringAfterLast('/')

        return when {
            id.startsWith("claude") -> Family.ANTHROPIC
            id.startsWith("gemini") || id.startsWith("gemma") ||
                id.startsWith("palm") || id.startsWith("learnlm") -> Family.GOOGLE
            id.startsWith("grok") -> Family.XAI
            id.startsWith("llama") -> Family.META
            id.startsWith("mistral") || id.startsWith("mixtral") ||
                id.startsWith("codestral") || id.startsWith("magistral") -> Family.MISTRAL
            id.startsWith("deepseek") -> Family.DEEPSEEK
            id.startsWith("qwen") || id.startsWith("qwq") -> Family.QWEN
            id.startsWith("kimi") || id.startsWith("moonshot") -> Family.KIMI
            id.startsWith("glm") || id.startsWith("chatglm") -> Family.ZHIPU
            // OpenAI: gpt-*, chatgpt*, o1/o3/o4-* ve codex-*
            id.startsWith("gpt") || id.startsWith("chatgpt") ||
                id.startsWith("codex") || id.startsWith("davinci") ->
                Family.OPENAI
            O_SERIES.matches(id) -> Family.OPENAI
            else -> Family.UNKNOWN
        }
    }

    /** `o1`, `o3-mini`, `o4`, `o4-mini` — ama `openrouter` DEĞİL. */
    private val O_SERIES = Regex("^o[1-9](-.*)?$")

    /** Marka sinyali sağlayıcıdan da gelebilir; sağlayıcı daha güçlü. */
    fun of(providerId: String?, modelId: String?): Family {
        val p = providerId?.trim()?.lowercase().orEmpty()
        if (p.isNotEmpty()) {
            val byProvider = when {
                "anthropic" in p || "claude" in p -> Family.ANTHROPIC
                "google" in p || "gemini" in p || "vertex" in p -> Family.GOOGLE
                "xai" in p || "grok" in p -> Family.XAI
                "mistral" in p -> Family.MISTRAL
                "deepseek" in p -> Family.DEEPSEEK
                "qwen" in p || "alibaba" in p || "dashscope" in p -> Family.QWEN
                "ollama" in p || "llama.cpp" in p || "local" in p -> Family.LOCAL
                "moonshot" in p || "kimi" in p -> Family.KIMI
                "zhipu" in p || "bigmodel" in p -> Family.ZHIPU
                else -> null
            }
            if (byProvider != null) return byProvider
        }
        return of(modelId)
    }

    /**
     * Aynı aile aynı **thinking lehçesini** ve yaklaşık **tokenizer**'ı paylaşır.
     * Çağıran taraflar bunu kendi tablolarıyla eşler; burada yalnız gerçek var.
     */
    fun sharesDialect(a: String?, b: String?): Boolean {
        val fa = of(a)
        return fa != Family.UNKNOWN && fa == of(b)
    }
}
