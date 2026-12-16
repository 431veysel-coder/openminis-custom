// ============================================================================
//  OpenMinis City v5 — 20 · Sağlayıcı / model takip panosu
//  Kural: tüm modeller LİSTELENİR; kullanılacaklar SEÇİLİR (koltuk = hesap × model);
//  seçilenler ÜYELERE ATANIR. Ölçülmemiş sayı null'dır — uydurma yok.
//  Aynı model iki hesapta = iki ayrı koltuk (kota ayrı, kaynak ayrı).
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class ProviderKind {
    OPENAI, ANTHROPIC, GEMINI, GROQ, CEREBRAS, OPENROUTER, NVIDIA_NIM,
    MISTRAL, DEEPSEEK, TOGETHER, FIREWORKS, HYPERBOLIC, SAMBANOVA,
    GITHUB_MODELS, CLOUDFLARE, OLLAMA, OTHER,
}

@Serializable
enum class ModelCapability { REASONING, CODING, ANALYSIS, PLANNING, VISION, TOOL_USE, LONG_CONTEXT, AUDIO, FAST }

/** Üç değerli: var / yok (doğrulandı) / bilinmiyor. "Bilmiyorum"u "yok" saymak yanlış olur. */
@Serializable
enum class Tier { YES, NO, UNKNOWN }

@Serializable
data class ModelCard(
    val id: ModelId,
    val provider: ProviderKind,
    val name: String,
    val capabilities: Set<ModelCapability> = emptySet(),
    /** null = ölçülmedi. Bir sayı yazılıyorsa `source` da yazılır. */
    val contextWindow: Int? = null,
    val inputMicroUsdPerMToken: Long? = null,
    val outputMicroUsdPerMToken: Long? = null,
    val freeTier: Tier = Tier.UNKNOWN,
    /** null = henüz yoklanmadı. true/false = yoklama sonucu. */
    val healthy: Boolean? = null,
    /** Sayıların kaynağı (URL notu). null = bu kartta ölçülmüş sayı yok. */
    val source: String? = null,
) {
    val measured: Boolean get() = contextWindow != null || inputMicroUsdPerMToken != null || outputMicroUsdPerMToken != null
}

@Serializable
data class ProviderAccount(
    val id: String,
    val provider: ProviderKind,
    val label: String,
    /** Yalnız ortam değişkeninin ADI tutulur — değer ASLA saklanmaz. */
    val envVar: String,
    val enabled: Boolean = true,
    val note: String = "",
)

/** Koltuk = hesap × model. Aynı model, farklı hesap → ayrı koltuk. */
@Serializable
data class Seat(val accountId: String, val modelId: ModelId)

@Serializable
data class ProviderBoard(
    val models: List<ModelCard> = emptyList(),
    val accounts: List<ProviderAccount> = emptyList(),
    val selected: Set<Seat> = emptySet(),
    val assignments: Map<CitizenId, Set<Seat>> = emptyMap(),
) {
    fun model(id: ModelId): ModelCard? = models.firstOrNull { it.id == id }
    fun account(id: String): ProviderAccount? = accounts.firstOrNull { it.id == id }
    val selectedModels: List<ModelCard> get() = models.filter { m -> selected.any { it.modelId == m.id } }
    fun seatsOf(citizen: CitizenId): Set<Seat> = assignments[citizen] ?: emptySet()
    fun membersOf(seat: Seat): Set<CitizenId> = assignments.filterValues { seat in it }.keys
}

@Serializable
data class SeatLoad(
    val seat: Seat,
    val modelName: String,
    val accountLabel: String,
    val memberCount: Int,
    val accountEnabled: Boolean,
)

@Serializable
data class UsageSample(
    val at: Instant,
    val seat: Seat,
    val tokensIn: Long,
    val tokensOut: Long,
    val microUsd: Long,
    val ok: Boolean,
)

@Serializable
data class UsageSummary(
    val seat: Seat,
    val calls: Int,
    val okCalls: Int,
    val failedCalls: Int,
    val tokensIn: Long,
    val tokensOut: Long,
    val microUsd: Long,
) {
    val successRate: Double? get() = if (calls == 0) null else okCalls.toDouble() / calls
    val avgMicroUsdPerCall: Long? get() = if (calls == 0) null else microUsd / calls
}

@Serializable
data class ProviderSummary(
    val provider: ProviderKind,
    val accountCount: Int,
    val modelCount: Int,
    val selectedCount: Int,
    val anyHealthy: Boolean?,
)

object ProviderBoardOps {

    /** Sağlayıcı → standart ortam değişkeni adı (değer değil, ad). */
    private val ENV_VARS: Map<ProviderKind, String> = mapOf(
        ProviderKind.OPENAI to "OPENAI_API_KEY",
        ProviderKind.ANTHROPIC to "ANTHROPIC_API_KEY",
        ProviderKind.GEMINI to "GEMINI_API_KEY",
        ProviderKind.GROQ to "GROQ_API_KEY",
        ProviderKind.CEREBRAS to "CEREBRAS_API_KEY",
        ProviderKind.OPENROUTER to "OPENROUTER_API_KEY",
        ProviderKind.NVIDIA_NIM to "NVIDIA_API_KEY",
        ProviderKind.MISTRAL to "MISTRAL_API_KEY",
        ProviderKind.DEEPSEEK to "DEEPSEEK_API_KEY",
        ProviderKind.TOGETHER to "TOGETHER_API_KEY",
        ProviderKind.FIREWORKS to "FIREWORKS_API_KEY",
        ProviderKind.HYPERBOLIC to "HYPERBOLIC_API_KEY",
        ProviderKind.SAMBANOVA to "SAMBANOVA_API_KEY",
        ProviderKind.GITHUB_MODELS to "GITHUB_TOKEN",
        ProviderKind.CLOUDFLARE to "CLOUDFLARE_API_TOKEN",
        ProviderKind.OLLAMA to "OLLAMA_HOST",
    )

    fun envVarFor(provider: ProviderKind): String = ENV_VARS[provider] ?: ""

    /**
     * Ortamda tanımlı anahtarlardan hesap listesi türetir (değeri okumaz, YALNIZ varlığını sorar).
     * Aynı sağlayıcı için 2 anahtar ("GROQ_API_KEY", "GROQ_API_KEY_2") → 2 ayrı hesap.
     */
    fun accountsFromEnv(provider: ProviderKind, envNames: Collection<String>, has: (String) -> Boolean): List<ProviderAccount> {
        val base = envVarFor(provider)
        if (base.isEmpty()) return emptyList()
        return envNames.filter { name ->
            (name == base || name.startsWith(base + "_")) && has(name)
        }.sorted().mapIndexed { i, name ->
            ProviderAccount(
                id = "${provider.name.lowercase()}-${i + 1}",
                provider = provider,
                label = if (name == base) provider.name else "${provider.name} hesap ${i + 1}",
                envVar = name,
            )
        }
    }

    fun addAccount(board: ProviderBoard, account: ProviderAccount): Outcome<ProviderBoard> {
        if (account.id.isBlank()) return err("ACCOUNT_NO_ID", "hesap id boş olamaz")
        if (board.account(account.id) != null) return err("ACCOUNT_DUPLICATE", "hesap zaten var: ${account.id}")
        if (account.envVar.isBlank()) return err("ACCOUNT_NO_ENV", "${account.id}: ortam değişkeni adı boş olamaz")
        return Outcome.Ok(board.copy(accounts = board.accounts + account))
    }

    fun addModel(board: ProviderBoard, card: ModelCard): Outcome<ProviderBoard> {
        if (card.id.value.isBlank()) return err("MODEL_NO_ID", "model id boş olamaz")
        if (board.model(card.id) != null) return err("MODEL_DUPLICATE", "model zaten listede: ${card.id.value}")
        return Outcome.Ok(board.copy(models = board.models + card))
    }

    fun removeModel(board: ProviderBoard, id: ModelId): ProviderBoard {
        val goneSeats = board.selected.filter { it.modelId == id }.toSet()
        return board.copy(
            models = board.models.filterNot { it.id == id },
            selected = board.selected - goneSeats,
            assignments = board.assignments.mapValues { it.value - goneSeats }.filterValues { it.isNotEmpty() },
        )
    }

    /** Modele kapasite/tier bilgisi işle (ölçüm sonucu). Sayı yoksa null verilir. */
    fun annotateModel(
        board: ProviderBoard,
        id: ModelId,
        contextWindow: Int? = null,
        inputMicroUsdPerMToken: Long? = null,
        outputMicroUsdPerMToken: Long? = null,
        freeTier: Tier? = null,
        healthy: Boolean? = null,
        source: String? = null,
    ): Outcome<ProviderBoard> {
        val card = board.model(id) ?: return err("MODEL_NOT_FOUND", "model yok: ${id.value}")
        val updated = card.copy(
            contextWindow = contextWindow ?: card.contextWindow,
            inputMicroUsdPerMToken = inputMicroUsdPerMToken ?: card.inputMicroUsdPerMToken,
            outputMicroUsdPerMToken = outputMicroUsdPerMToken ?: card.outputMicroUsdPerMToken,
            freeTier = freeTier ?: card.freeTier,
            healthy = healthy ?: card.healthy,
            source = source ?: card.source,
        )
        return Outcome.Ok(board.copy(models = board.models.map { if (it.id == id) updated else it }))
    }

    /** Kullanılacak model(ler)i seç: hesap ve model aynı sağlayıcıda olmalı. */
    fun select(board: ProviderBoard, accountId: String, modelId: ModelId): Outcome<ProviderBoard> {
        val account = board.account(accountId) ?: return err("ACCOUNT_NOT_FOUND", "hesap yok: $accountId")
        val card = board.model(modelId) ?: return err("MODEL_NOT_FOUND", "model yok: ${modelId.value}")
        if (account.provider != card.provider) {
            return err("PROVIDER_MISMATCH", "${account.id} (${account.provider}) ile ${card.id.value} (${card.provider}) aynı sağlayıcıda değil")
        }
        val seat = Seat(accountId, modelId)
        if (seat in board.selected) return Outcome.Ok(board)
        return Outcome.Ok(board.copy(selected = board.selected + seat))
    }

    fun deselect(board: ProviderBoard, seat: Seat): Outcome<ProviderBoard> {
        if (seat !in board.selected) return err("SEAT_NOT_SELECTED", "koltuk seçili değil: ${seat.accountId}/${seat.modelId.value}")
        return Outcome.Ok(
            board.copy(
                selected = board.selected - seat,
                assignments = board.assignments.mapValues { it.value - seat }.filterValues { it.isNotEmpty() },
            )
        )
    }

    fun setAccountEnabled(board: ProviderBoard, accountId: String, enabled: Boolean): Outcome<ProviderBoard> {
        if (board.account(accountId) == null) return err("ACCOUNT_NOT_FOUND", "hesap yok: $accountId")
        return Outcome.Ok(
            board.copy(accounts = board.accounts.map { if (it.id == accountId) it.copy(enabled = enabled) else it })
        )
    }

    /** Üyeye model ata: koltuk SEÇİLİ olmalı ve hesap etkin olmalı.
     *  `singlePerMember=true` ise üyenin başka koltuğu varsa atama reddedilir (ayar: models.requireSingleAccountPerMember). */
    fun assign(board: ProviderBoard, citizen: CitizenId, seat: Seat, singlePerMember: Boolean = false): Outcome<ProviderBoard> {
        if (singlePerMember) {
            val cur = board.assignments[citizen] ?: emptySet()
            if (cur.isNotEmpty() && seat !in cur) {
                return err("SINGLE_SEAT_ONLY", "${citizen.value} zaten bir koltukta: ${cur.joinToString(",") { it.modelId.value }} (tek koltuk kuralı açık)")
            }
        }
        if (seat !in board.selected) return err("SEAT_NOT_SELECTED", "önce modeli seç: ${seat.accountId}/${seat.modelId.value}")
        val account = board.account(seat.accountId) ?: return err("ACCOUNT_NOT_FOUND", "hesap yok: ${seat.accountId}")
        if (!account.enabled) return err("ACCOUNT_DISABLED", "hesap kapalı: ${account.id}")
        if (board.model(seat.modelId) == null) return err("MODEL_NOT_FOUND", "model yok: ${seat.modelId.value}")
        val current = board.assignments[citizen] ?: emptySet()
        if (seat in current) return Outcome.Ok(board)
        return Outcome.Ok(board.copy(assignments = board.assignments + (citizen to current + seat)))
    }

    fun unassign(board: ProviderBoard, citizen: CitizenId, seat: Seat): Outcome<ProviderBoard> {
        val current = board.assignments[citizen] ?: emptySet()
        if (seat !in current) return err("NOT_ASSIGNED", "${citizen.value} üyesine ${seat.modelId.value} atanmamış")
        val next = current - seat
        val map = if (next.isEmpty()) board.assignments - citizen else board.assignments + (citizen to next)
        return Outcome.Ok(board.copy(assignments = map))
    }

    /** Üyeye atanabilir koltuklar (= seçili + hesabı açık). */
    fun assignableSeats(board: ProviderBoard): List<Seat> =
        board.selected.filter { seat ->
            val acc = board.account(seat.accountId)
            acc != null && acc.enabled && board.model(seat.modelId) != null
        }.sortedWith(compareBy<Seat> { it.accountId }.thenBy { it.modelId.value })

    /** Tüm modelleri listele + süz. "Tüm modelleri listeleyen bölüm" bunu çağırır. */
    fun listModels(
        board: ProviderBoard,
        query: String = "",
        provider: ProviderKind? = null,
        capability: ModelCapability? = null,
        freeOnly: Boolean = false,
        selectedOnly: Boolean = false,
        freeFirst: Boolean = false,
    ): List<ModelCard> {
        val q = query.trim().lowercase()
        val selectedIds = board.selected.map { it.modelId }.toSet()
        return board.models.filter { m ->
            (q.isEmpty() || m.name.lowercase().contains(q) || m.id.value.lowercase().contains(q)) &&
                (provider == null || m.provider == provider) &&
                (capability == null || capability in m.capabilities) &&
                (!freeOnly || m.freeTier == Tier.YES) &&
                (!selectedOnly || m.id in selectedIds)
        }.sortedWith(
            if (freeFirst) compareBy<ModelCard> { if (it.freeTier == Tier.YES) 0 else 1 }
                .thenBy { it.provider.ordinal }.thenBy { it.name }
            else compareBy<ModelCard> { it.provider.ordinal }.thenBy { it.name }
        )
    }

    /** Amaç → gereken yetenek eşlemesi (ayar: models.defaultPurpose bunu süzer). */
    val PURPOSE_CAPABILITY: Map<ModelPurpose, ModelCapability> = mapOf(
        ModelPurpose.REASONING to ModelCapability.REASONING,
        ModelPurpose.CODING to ModelCapability.CODING,
        ModelPurpose.ANALYSIS to ModelCapability.ANALYSIS,
        ModelPurpose.PLANNING to ModelCapability.PLANNING,
        ModelPurpose.VISION to ModelCapability.VISION,
        ModelPurpose.TOOL_USE to ModelCapability.TOOL_USE,
        ModelPurpose.COMMUNICATION to ModelCapability.FAST,
    )

    fun capabilityFor(purpose: ModelPurpose): ModelCapability? = PURPOSE_CAPABILITY[purpose]

    fun providerSummaries(board: ProviderBoard): List<ProviderSummary> =
        ProviderKind.entries.map { p ->
            val accounts = board.accounts.filter { it.provider == p }
            val models = board.models.filter { it.provider == p }
            val healths = models.mapNotNull { it.healthy }
            ProviderSummary(
                provider = p,
                accountCount = accounts.size,
                modelCount = models.size,
                selectedCount = board.selected.count { s -> board.model(s.modelId)?.provider == p },
                anyHealthy = if (healths.isEmpty()) null else healths.any { it },
            )
        }.filter { it.accountCount > 0 || it.modelCount > 0 }

    fun seatLoads(board: ProviderBoard): List<SeatLoad> = board.selected.map { seat ->
        SeatLoad(
            seat = seat,
            modelName = board.model(seat.modelId)?.name ?: seat.modelId.value,
            accountLabel = board.account(seat.accountId)?.label ?: seat.accountId,
            memberCount = board.membersOf(seat).size,
            accountEnabled = board.account(seat.accountId)?.enabled ?: false,
        )
    }.sortedWith(compareByDescending<SeatLoad> { it.memberCount }.thenBy { it.seat.modelId.value })

    /** Uyarılar: ölçülebilir durumlardan çıkarılır; tahmin cümlesi yazılmaz. */
    fun warnings(board: ProviderBoard, overloadThreshold: Int = 3): List<String> {
        val out = mutableListOf<String>()
        board.selected.forEach { seat ->
            val n = board.membersOf(seat).size
            if (n > overloadThreshold) out += "${seat.modelId.value} tek koltukta $n üye — kota paylaşımı (hesap eklemek ayrı koltuk açar)"
            val acc = board.account(seat.accountId)
            if (acc != null && !acc.enabled) out += "${seat.modelId.value} seçili ama hesap kapalı: ${acc.id}"
        }
        board.models.forEach { m ->
            if (m.healthy == false) out += "${m.name}: sağlık yoklaması BAŞARISIZ"
        }
        board.accounts.forEach { a ->
            val hasModel = board.models.any { it.provider == a.provider }
            if (!hasModel) out += "hesap ${a.id} (${a.provider}): listede model yok"
        }
        board.assignments.forEach { (citizen, seats) ->
            seats.filter { it !in board.selected }.forEach { s ->
                out += "${citizen.value}: ${s.modelId.value} atanmış ama koltuk seçili değil"
            }
        }
        return out
    }

    fun summarizeUsage(samples: List<UsageSample>): List<UsageSummary> =
        samples.groupBy { it.seat }.map { (seat, list) ->
            UsageSummary(
                seat = seat,
                calls = list.size,
                okCalls = list.count { it.ok },
                failedCalls = list.count { !it.ok },
                tokensIn = list.sumOf { it.tokensIn },
                tokensOut = list.sumOf { it.tokensOut },
                microUsd = list.sumOf { it.microUsd },
            )
        }.sortedBy { it.seat.modelId.value }

    /**
     * Başlangıç kataloğu: bilinen model ADLARI ve nitelik etiketleri.
     * SAyısal alanların hepsi null — "ölçülmedi". Gerçek değerler yoklamayla
     * `annotateModel` üzerinden işlenir (kaynak notuyla birlikte).
     */
    fun seedModels(): List<ModelCard> = listOf(
        seed("gpt-4.1", ProviderKind.OPENAI, "GPT-4.1", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.TOOL_USE, ModelCapability.LONG_CONTEXT),
        seed("gpt-4.1-mini", ProviderKind.OPENAI, "GPT-4.1 mini", ModelCapability.CODING, ModelCapability.TOOL_USE, ModelCapability.FAST),
        seed("o4-mini", ProviderKind.OPENAI, "o4-mini", ModelCapability.REASONING, ModelCapability.CODING),
        seed("claude-sonnet-4", ProviderKind.ANTHROPIC, "Claude Sonnet 4", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.TOOL_USE, ModelCapability.LONG_CONTEXT),
        seed("claude-opus-4", ProviderKind.ANTHROPIC, "Claude Opus 4", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.VISION, ModelCapability.LONG_CONTEXT),
        seed("gemini-2.5-pro", ProviderKind.GEMINI, "Gemini 2.5 Pro", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.VISION, ModelCapability.LONG_CONTEXT),
        seed("gemini-2.5-flash", ProviderKind.GEMINI, "Gemini 2.5 Flash", ModelCapability.FAST, ModelCapability.VISION, ModelCapability.TOOL_USE),
        seed("llama-3.3-70b-versatile", ProviderKind.GROQ, "Llama 3.3 70B", ModelCapability.CODING, ModelCapability.FAST),
        seed("qwen-qwq-32b", ProviderKind.GROQ, "Qwen QwQ 32B", ModelCapability.REASONING),
        seed("llama-3.3-70b", ProviderKind.CEREBRAS, "Llama 3.3 70B (Cerebras)", ModelCapability.CODING, ModelCapability.FAST),
        seed("openrouter/auto", ProviderKind.OPENROUTER, "OpenRouter Auto", ModelCapability.REASONING, ModelCapability.CODING),
        seed("deepseek-ai/deepseek-r1", ProviderKind.NVIDIA_NIM, "DeepSeek R1 (NIM)", ModelCapability.REASONING, ModelCapability.ANALYSIS),
        seed("mistral-large-latest", ProviderKind.MISTRAL, "Mistral Large", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.TOOL_USE),
        seed("deepseek-chat", ProviderKind.DEEPSEEK, "DeepSeek Chat", ModelCapability.CODING, ModelCapability.ANALYSIS),
        seed("llama3.2", ProviderKind.OLLAMA, "Llama 3.2 (yerel)", ModelCapability.CODING),
        seed("qwen2.5", ProviderKind.OLLAMA, "Qwen 2.5 (yerel)", ModelCapability.CODING, ModelCapability.REASONING),
        // v4 katalogundaki ekip model eşlemeleri bu kimlikleri kullanıyor — listede bulunsun:
        seed("gpt-4o", ProviderKind.OPENAI, "GPT-4o", ModelCapability.REASONING, ModelCapability.CODING, ModelCapability.VISION, ModelCapability.TOOL_USE, ModelCapability.LONG_CONTEXT),
        seed("gpt-4o-mini", ProviderKind.OPENAI, "GPT-4o mini", ModelCapability.FAST, ModelCapability.TOOL_USE),
        seed("gpt-4v", ProviderKind.OPENAI, "GPT-4V", ModelCapability.VISION),
        seed("claude-3-opus", ProviderKind.ANTHROPIC, "Claude 3 Opus", ModelCapability.REASONING, ModelCapability.ANALYSIS, ModelCapability.LONG_CONTEXT),
        seed("claude-3-sonnet", ProviderKind.ANTHROPIC, "Claude 3 Sonnet", ModelCapability.CODING, ModelCapability.ANALYSIS, ModelCapability.TOOL_USE),
    )

    private fun seed(id: String, provider: ProviderKind, name: String, vararg caps: ModelCapability): ModelCard =
        ModelCard(ModelId(id), provider, name, caps.toSet(), freeTier = Tier.UNKNOWN, source = null)

    /** Kullanıcının ekleyebileceği örnek hesap (env değişkeni ADI ile). */
    fun exampleAccount(id: String, provider: ProviderKind, label: String): ProviderAccount =
        ProviderAccount(id, provider, label, envVarFor(provider))
}
