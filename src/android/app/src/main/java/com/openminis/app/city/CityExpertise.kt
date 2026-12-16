// ============================================================================
//  OpenMinis City — Uzmanlık kataloğu (31 · alan → model → rol → ekip)
//  Kullanıcı: "hangi konuda ne uzmansa o kategoriye göre modeller, üyeler,
//  roller, ekipler olmalı."
//  Kural: her eşleşme bir KANIT satırı taşır (model kimliğindeki aile adı ya
//  da sağlayıcının bildirdiği yetenek). Ölçülmemiş "en iyi" iddiası yoktur.
// ============================================================================
@file:OptIn(kotlin.ExperimentalStdlibApi::class)
package com.openminis.app.city

import kotlin.OptIn

/** İş alanı: bir üye/rol/ekip ne yapıyorsa modeli o alana göre seçilir. */
enum class Domain(val label: String, val icon: String) {
    CODING("Kod", "💻"),
    REASONING("Muhakeme", "🧠"),
    WRITING("Yazı", "✍"),
    DESIGN("Tasarım", "🎨"),
    IMAGE_GEN("Görsel üretim", "🖼"),
    IMAGE_EDIT("Görsel düzenleme", "✏"),
    ANIMATION("Animasyon", "🎞"),
    VIDEO("Video", "🎬"),
    AUDIO("Ses", "🔊"),
    MUSIC("Müzik", "🎵"),
    TTS("Konuşma (TTS)", "🗣"),
    STT("Konuşma tanıma", "🎤"),
    OCR("Belge okuma", "📄"),
    VISION("Görüntü anlama", "👁"),
    SEARCH("Arama / gömme", "🔎"),
    SAFETY("Güvenlik / moderasyon", "🛡"),
    TRANSLATION("Çeviri", "🌐"),
    ANALYSIS("Veri / analiz", "📊"),
    PLANNING("Planlama", "🗺"),
    WORLD("3B / dünya modeli", "🌍"),
}

/** Eşleşmenin kanıtı: nereden biliyoruz? */
enum class ExpertiseBasis(val label: String) {
    MODEL_ID("model kimliği"),
    MODALITY("yetenek alanı"),
    CURATED("katalog"),
}

/**
 * Tek eşleşme: alan + güç (0..100) + gerekçe.
 * Güç bir "puan tahmini" değil, kuralın açık ağırlığıdır.
 */
data class ExpertiseHit(
    val domain: Domain,
    val strength: Int,
    val basis: ExpertiseBasis,
    val why: String,
)

/** Bir modelin tüm uzmanlıkları (güce göre sıralı). */
data class ModelExpertise(
    val modelId: String,
    val hits: List<ExpertiseHit>,
) {
    val primary: Domain? get() = hits.firstOrNull()?.domain
    fun has(d: Domain): Boolean = hits.any { it.domain == d }
    fun strength(d: Domain): Int = hits.firstOrNull { it.domain == d }?.strength ?: 0
}

object ExpertiseBook {

    data class Rule(
        val needle: String,
        val hits: List<Pair<Domain, Int>>,
        val why: String,
    )

    private fun r(needle: String, why: String, vararg hits: Pair<Domain, Int>) = Rule(needle, hits.toList(), why)

    /**
     * Kural tablosu: model kimliğinde geçen aile adı → alanlar.
     * Sıra önemlidir: daha belirgin kural önce yazılır.
     * Adı geçen aileler 2026-12 cihaz envanterinde ölçülenlerdir.
     */
    val rules: List<Rule> = listOf(
        // ── görsel düzenleme (önce: "qwen-image-edit" → "qwen-image"dan daha belirgin) ──
        r("image-edit", "düzenleme modeli: mevcut görseli değiştirir", Domain.IMAGE_EDIT to 95, Domain.IMAGE_GEN to 40),
        r("kontext", "FLUX.1 Kontext: bağlam içi yerel düzenleme", Domain.IMAGE_EDIT to 95, Domain.IMAGE_GEN to 40),
        // ── görsel üretim ──
        r("flux", "FLUX ailesi: görsel üretim", Domain.IMAGE_GEN to 90, Domain.DESIGN to 30),
        r("qwen-image", "Qwen-Image: görsel üretim", Domain.IMAGE_GEN to 90, Domain.DESIGN to 30),
        r("nano-banana", "Nano Banana (Gemini görsel): görsel üretim", Domain.IMAGE_GEN to 90, Domain.IMAGE_EDIT to 50, Domain.DESIGN to 30),
        r("-image", "görsel modeli (ad sonu -image)", Domain.IMAGE_GEN to 80, Domain.IMAGE_EDIT to 40),
        r("diffusiongemma", "difüzyon görsel modeli", Domain.IMAGE_GEN to 80),
        // ── müzik / ses / konuşma ──
        r("lyria", "Lyria: müzik üretimi", Domain.MUSIC to 95, Domain.AUDIO to 40),
        r("-tts", "metin → konuşma (TTS)", Domain.TTS to 95, Domain.AUDIO to 40),
        r("voxcpm", "VoxCPM: çok dilli TTS + ses klonlama", Domain.TTS to 90, Domain.AUDIO to 30),
        r("studiovoice", "StudioVoice: seslendirme", Domain.TTS to 80, Domain.AUDIO to 30),
        r("magpie-tts", "Magpie TTS: çok dilli seslendirme", Domain.TTS to 80, Domain.AUDIO to 30),
        r("voicechat", "sesli sohbet modeli", Domain.AUDIO to 70, Domain.TTS to 60),
        r("whisper", "Whisper: konuşma tanıma (STT)", Domain.STT to 95, Domain.AUDIO to 30),
        r("asr", "konuşma tanıma (ASR)", Domain.STT to 90, Domain.AUDIO to 30),
        r("transcribe", "yazıya dökme", Domain.STT to 90, Domain.AUDIO to 30),
        r("active-speaker", "konuşmacı tespiti (ses/video)", Domain.AUDIO to 60, Domain.VIDEO to 40),
        // ── belge okuma ──
        r("ocr", "OCR: belge/görselden yazı okuma", Domain.OCR to 95, Domain.VISION to 40),
        // ── gömme / arama / sıralama ──
        r("embed", "gömme vektörü: anlamsal arama", Domain.SEARCH to 90),
        r("rerank", "yeniden sıralama: arama kalitesi", Domain.SEARCH to 85),
        r("nvclip", "CLIP: görsel-metin eşleme", Domain.SEARCH to 70, Domain.VISION to 50),
        // ── güvenlik / moderasyon ──
        r("guard", "güvenlik sınıflandırıcı", Domain.SAFETY to 90),
        r("safety", "içerik güvenliği", Domain.SAFETY to 90),
        r("content-safety", "içerik güvenliği", Domain.SAFETY to 90),
        r("pii", "kişisel veri tespiti", Domain.SAFETY to 80, Domain.OCR to 20),
        r("jailbreak", "jailbreak tespiti", Domain.SAFETY to 80),
        r("topic-control", "konu denetimi", Domain.SAFETY to 70),
        // ── 3B / dünya modeli / video sentezi ──
        r("usd", "USD (3B sahne) aracı", Domain.WORLD to 80),
        r("cosmos", "Cosmos dünya modeli (fizik uyumlu video)", Domain.WORLD to 85, Domain.VIDEO to 70, Domain.ANIMATION to 40),
        r("synthetic-video", "sentetik video dedektörü", Domain.VIDEO to 60, Domain.SAFETY to 40),
        r("streampetr", "otonom sürüş algısı", Domain.WORLD to 60, Domain.VISION to 40),
        r("bevformer", "otonom sürüş algısı (BEV)", Domain.WORLD to 60, Domain.VISION to 40),
        r("sparsedrive", "otonom sürüş planlama", Domain.WORLD to 60, Domain.PLANNING to 30),
        // ── çeviri ──
        r("translate", "çeviri modeli", Domain.TRANSLATION to 90),
        // ── kod ──
        r("starcoder", "kod modeli (StarCoder)", Domain.CODING to 80),
        r("laguna", "kod ajanı modeli (Poolside)", Domain.CODING to 80),
        r("coder", "kod modeli", Domain.CODING to 80),
        r("codex", "kod modeli", Domain.CODING to 80),
        // ── sohbet / muhakeme aileleri ──
        r("claude", "Claude: uzun yazı, kod, muhakeme", Domain.WRITING to 85, Domain.CODING to 80, Domain.REASONING to 80),
        r("gemini-omni", "Gemini Omni: çok kipli üretim", Domain.VIDEO to 70, Domain.ANIMATION to 60, Domain.IMAGE_GEN to 40),
        r("gemini", "Gemini: geniş bağlam, çok kipli", Domain.REASONING to 75, Domain.VISION to 60, Domain.WRITING to 60, Domain.ANALYSIS to 60),
        r("deepseek", "DeepSeek: kod + muhakeme", Domain.CODING to 85, Domain.REASONING to 80),
        r("kimi", "Kimi: muhakeme + araç kullanımı", Domain.REASONING to 85, Domain.CODING to 70, Domain.PLANNING to 60),
        r("glm", "GLM: kod + genel", Domain.CODING to 75, Domain.REASONING to 70),
        r("minimax", "MiniMax: video anlama + genel", Domain.VIDEO to 60, Domain.VISION to 50, Domain.REASONING to 60),
        r("qwen", "Qwen: genel + görüntü anlama", Domain.REASONING to 65, Domain.VISION to 55, Domain.ANALYSIS to 55),
        r("nemotron", "Nemotron: muhakeme + çok kipli", Domain.REASONING to 75, Domain.ANALYSIS to 60, Domain.VISION to 50),
        r("mistral", "Mistral: genel + kod", Domain.REASONING to 65, Domain.CODING to 60),
        r("magistral", "Magistral: muhakeme", Domain.REASONING to 70),
        r("gpt-oss", "gpt-oss: açık ağırlık genel model", Domain.REASONING to 60, Domain.CODING to 55),
        r("gemma", "Gemma: küçük verimli genel model", Domain.REASONING to 50, Domain.WRITING to 45),
        r("llama", "Llama: genel model", Domain.REASONING to 55, Domain.WRITING to 45),
        r("inkling", "Inkling: genel model", Domain.REASONING to 55, Domain.ANALYSIS to 45),
        r("step-5", "Step: genel model", Domain.REASONING to 55, Domain.CODING to 50),
        r("deep-research", "derin araştırma ajanı", Domain.ANALYSIS to 80, Domain.SEARCH to 70, Domain.WRITING to 50),
        r("antigravity", "Antigravity ajan modeli", Domain.CODING to 70, Domain.PLANNING to 60),
        r("computer-use", "bilgisayar kullanımı ajanı", Domain.PLANNING to 70, Domain.CODING to 50),
        r("robotics", "robotik akıl yürütme", Domain.WORLD to 50, Domain.PLANNING to 50),
        r("paligemma", "görüntü dili (PaliGemma)", Domain.VISION to 70),
        r("riva", "konuşma çeviri", Domain.TRANSLATION to 60, Domain.STT to 40),
    )

    /** Sağlayıcının bildirdiği yetenek → alan (kanıt: MODALITY). */
    private val CAPABILITY_DOMAINS: Map<ModelCapability, Pair<Domain, Int>> = mapOf(
        ModelCapability.CODING to (Domain.CODING to 60),
        ModelCapability.REASONING to (Domain.REASONING to 55),
        ModelCapability.ANALYSIS to (Domain.ANALYSIS to 55),
        ModelCapability.PLANNING to (Domain.PLANNING to 50),
        ModelCapability.VISION to (Domain.VISION to 60),
        ModelCapability.AUDIO to (Domain.AUDIO to 50),
        ModelCapability.TOOL_USE to (Domain.PLANNING to 40),
        ModelCapability.LONG_CONTEXT to (Domain.ANALYSIS to 40),
    )

    /**
     * Modelin uzmanlığı: önce kimlik kuralları, sonra yetenek alanları.
     * Aynı alan birden çok kaynaktan gelirse **en yüksek güç** kalır; gerekçe
     * güçlü olanınkidir. Hiç eşleşme yoksa boş liste (uydurma alan yok).
     */
    fun of(modelId: String, name: String = "", capabilities: Set<ModelCapability> = emptySet()): ModelExpertise {
        val hay = "$modelId $name".lowercase()
        val best = LinkedHashMap<Domain, ExpertiseHit>()
        fun put(d: Domain, s: Int, b: ExpertiseBasis, why: String) {
            val cur = best[d]
            if (cur == null || s > cur.strength) best[d] = ExpertiseHit(d, s, b, why)
        }
        rules.forEach { rule ->
            if (hay.contains(rule.needle)) {
                rule.hits.forEach { (d, s) -> put(d, s, ExpertiseBasis.MODEL_ID, rule.why) }
            }
        }
        capabilities.forEach { c ->
            CAPABILITY_DOMAINS[c]?.let { (d, s) -> put(d, s, ExpertiseBasis.MODALITY, "yetenek: ${c.name.lowercase()}") }
        }
        return ModelExpertise(modelId, best.values.sortedWith(compareByDescending<ExpertiseHit> { it.strength }.thenBy { it.domain.ordinal }))
    }

    // ── rol → alan ────────────────────────────────────────────────────────

    /** Rol ailesinin iş alanları; sıra = önem sırası. */
    fun dutyOf(family: RoleFamily): List<Domain> = when (family) {
        RoleFamily.GOVERNANCE -> listOf(Domain.PLANNING, Domain.REASONING, Domain.WRITING, Domain.ANALYSIS)
        RoleFamily.ENGINEERING -> listOf(Domain.CODING, Domain.REASONING, Domain.ANALYSIS, Domain.PLANNING)
        RoleFamily.SECURITY -> listOf(Domain.SAFETY, Domain.REASONING, Domain.CODING, Domain.ANALYSIS)
        RoleFamily.DATA -> listOf(Domain.ANALYSIS, Domain.SEARCH, Domain.OCR, Domain.REASONING)
        RoleFamily.DESIGN -> listOf(Domain.DESIGN, Domain.IMAGE_GEN, Domain.IMAGE_EDIT, Domain.ANIMATION, Domain.VISION)
        RoleFamily.CONTENT -> listOf(Domain.WRITING, Domain.TRANSLATION, Domain.IMAGE_GEN, Domain.TTS, Domain.VISION)
        RoleFamily.OPERATIONS -> listOf(Domain.PLANNING, Domain.CODING, Domain.REASONING, Domain.TRANSLATION)
        RoleFamily.WELLBEING -> listOf(Domain.WRITING, Domain.TTS, Domain.REASONING)
        RoleFamily.COMMUNITY -> listOf(Domain.WRITING, Domain.TRANSLATION, Domain.VISION, Domain.SEARCH)
    }

    /**
     * Bir modelin bir rol ailesine uygunluğu: görev alanlarında en yüksek güç,
     * alan sırasına göre ağırlıklı (ilk alan en ağır). 0 = kanıtlanmış uyum yok.
     */
    fun fitScore(expertise: ModelExpertise, family: RoleFamily): Int {
        val duty = dutyOf(family)
        var score = 0
        duty.forEachIndexed { i, d ->
            val s = expertise.strength(d)
            if (s > 0) {
                val weight = maxOf(40, 100 - i * 15)
                score = maxOf(score, s * weight / 100)
            }
        }
        return score
    }

    /** Rol için uygun modeller: (model, uyum puanı) — yüksekten düşüğe. */
    fun modelsFor(family: RoleFamily, models: List<ModelCard>, minScore: Int = 35): List<Pair<ModelCard, Int>> =
        models.map { m -> m to fitScore(of(m.id.value, m.name, m.capabilities), family) }
            .filter { it.second >= minScore }
            .sortedWith(compareByDescending<Pair<ModelCard, Int>> { it.second }.thenBy { it.first.id.value })

    /** Bir alandaki en güçlü modeller: (model, güç). */
    fun modelsIn(domain: Domain, models: List<ModelCard>, minStrength: Int = 50): List<Pair<ModelCard, Int>> =
        models.map { m -> m to of(m.id.value, m.name, m.capabilities).strength(domain) }
            .filter { it.second >= minStrength }
            .sortedWith(compareByDescending<Pair<ModelCard, Int>> { it.second }.thenBy { it.first.id.value })
}

// ─────────────────────────────────────────────────────────── öneri ──────────

/**
 * Uzmanlığa göre koltuk önerisi: vatandaşın rol ailesi ne yapıyorsa o alanda
 * en güçlü **seçili** koltuk önerilir. Aynı model birden çok hesapta varsa
 * en az dolu olan hesap önerilir (kota ayrı — hesap çeşitliliği burada işe
 * yarar). Öneri bağlayıcı değildir; uygulamayı kullanıcı düğmeyle yapar.
 */
object ExpertiseAssign {

    data class Suggestion(
        val citizenId: CitizenId,
        val citizenName: String,
        val family: RoleFamily?,
        val seat: Seat?,
        val modelName: String,
        val score: Int,
        val domains: List<Domain>,
        /** Neden bu: alan gerekçeleri. */
        val why: String,
    )

    fun suggest(
        board: ProviderBoard,
        citizens: Collection<Citizen>,
        roles: Map<RoleId, Role>,
    ): List<Suggestion> {
        val seats = board.selected.toList()
        if (seats.isEmpty()) return emptyList()
        val cards = board.models.associateBy { it.id }
        val filled = HashMap<Seat, Int>()
        board.assignments.values.forEach { set -> set.forEach { filled[it] = (filled[it] ?: 0) + 1 } }

        val out = mutableListOf<Suggestion>()
        citizens.sortedBy { it.name }.forEach { c ->
            val family = roles[c.roleId]?.family
            if (family == null) {
                out += Suggestion(c.id, c.name, null, null, "", 0, emptyList(), "rol bilinmiyor")
                return@forEach
            }
            var best: Suggestion? = null
            seats.forEach { seat ->
                val card = cards[seat.modelId] ?: return@forEach
                val ex = ExpertiseBook.of(card.id.value, card.name, card.capabilities)
                val score = ExpertiseBook.fitScore(ex, family)
                if (score <= 0) return@forEach
                val cur = best
                val curFill = cur?.seat?.let { filled[it] ?: 0 } ?: Int.MAX_VALUE
                val myFill = filled[seat] ?: 0
                val better = cur == null || score > cur.score ||
                    (score == cur.score && (myFill < curFill || (myFill == curFill && seat.accountId < cur.seat!!.accountId)))
                if (better) {
                    best = Suggestion(
                        citizenId = c.id, citizenName = c.name, family = family,
                        seat = seat, modelName = card.name, score = score,
                        domains = ex.hits.map { it.domain },
                        why = ex.hits.filter { it.domain in ExpertiseBook.dutyOf(family) }.joinToString("; ") { "${it.domain.label}: ${it.why}" },
                    )
                }
            }
            best?.seat?.let { filled[it] = (filled[it] ?: 0) + 1 }
            out += best ?: Suggestion(c.id, c.name, family, null, "", 0, emptyList(), "seçili koltuklar arasında uyan model yok")
        }
        return out
    }
}
