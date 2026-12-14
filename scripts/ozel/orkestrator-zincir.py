#!/usr/bin/env python3
"""[2026-12-14] Orkestratör yedek zincirini AndroidTeamRuntime.kt'ye uygular.

Neden betik: aynı değişikliği elle yazmak iki kez kayboldu (rebase çakışması
`git checkout --theirs` ile dosyayı eski hâline döndürdü). Betik **idempotent**:
zincir zaten varsa hiçbir şey yapmaz, yoksa ekler. Her koşuda sonucu yazar.
"""
import sys
from pathlib import Path

P = Path("/var/minis/shared/mxrepo/src/android/app/src/main/java/"
         "com/openminis/app/agent/team/AndroidTeamRuntime.kt")

ESKI = '''    fun orchestrator(): TeamOrchestrator = object : TeamOrchestrator {
        override suspend fun ask(prompt: String, json: Boolean): String = withContext(Dispatchers.IO) {
            val repository = app?.providerRepositoryOrNull
                ?: throw IllegalStateException("provider repository unavailable")
            val entry = resolveOrchestratorEntry()
                ?: throw IllegalStateException("no usable model for the orchestrator")
            val instance = repository.instance(entry.providerInstanceId)
                ?: throw IllegalStateException("orchestrator provider instance missing")
            val apiKey = repository.requestCredential(instance)
                ?: throw IllegalStateException("no credential for ${instance.label}")
            val provider = ProviderFactory.create(
                instance, apiKey, entry.model, context,
                sessionId = ProviderFactory.oneOffSessionId(), overrides = entry.overrides,
            )
            // No tools, no history, low temperature: a ledger is a structured
            // answer, not a creative one, and a "helpful" orchestrator that
            // starts narrating is exactly what the parser has to reject.
            val response = provider.sendMessage(
                messages = listOf(LLMMessage(role = LLMMessage.Role.USER, content = prompt)),
                systemPrompt = if (json) {
                    "You are a precise planning component. You answer with a single JSON object " +
                        "and nothing else. No markdown fences, no explanations."
                } else {
                },
                maxTokens = ORCHESTRATOR_MAX_TOKENS,
                temperature = 0.0,
                thinkingLevel = ThinkingLevel.OFF,
            )
            response.text
        }
    }'''

YENI = '''    /**
     * [2026-12-14] **Orkestratör yedek zinciri.**
     *
     * ## Ölçülen arıza
     *
     * `team_run` dört kez denendi, dördü de durdu:
     * `Plan üretilemedi: model çağrısı başarısız: Rate limited`
     *
     * Orkestratöre **tek** model atanıyordu. O model kotaya takılınca,
     * kullanıcının onlarca modeli dururken ekip hiç plan kuramıyordu.
     *
     * ## Zincir kuralı
     *
     * 1. Ekibe **pinlenmiş** model (kullanıcının seçimi, en önce)
     * 2. Aynı model başka sağlayıcıda
     * 3. Görünür diğer modeller
     *
     * Her aday **bir kez** denenir. Biri başarırsa log'a "N model düştü,
     * X ile devam edildi" yazılır. Hepsi düşerse **son hata** fırlatılır —
     * "plan üretilemedi" tek başına teşhis değil.
     */
    private fun resolveOrchestratorCandidates(): List<ModelEntry> {
        val repository = app?.providerRepositoryOrNull ?: return emptyList()
        val gorulen = HashSet<String>()
        val out = ArrayList<ModelEntry>()
        fun ekle(e: ModelEntry) {
            if (gorulen.add("${e.providerInstanceId}#${e.baseModel.id}")) out += e
        }
        val instId = team.orchestratorProviderInstanceId
        val modelId = team.orchestratorModelId
        if (!instId.isNullOrBlank() && !modelId.isNullOrBlank()) {
            repository.entriesFor(instId)
                .firstOrNull { it.baseModel.id == modelId }
                ?.let(::ekle)
        }
        repository.allVisibleEntries().forEach(::ekle)
        return out
    }

    fun orchestrator(): TeamOrchestrator = object : TeamOrchestrator {
        override suspend fun ask(prompt: String, json: Boolean): String = withContext(Dispatchers.IO) {
            val repository = app?.providerRepositoryOrNull
                ?: throw IllegalStateException("provider repository unavailable")
            val adaylar = resolveOrchestratorCandidates()
            if (adaylar.isEmpty()) {
                throw IllegalStateException("no usable model for the orchestrator")
            }
            // No tools, no history, low temperature: a ledger is a structured
            // answer, not a creative one, and a "helpful" orchestrator that
            // starts narrating is exactly what the parser has to reject.
            val systemPrompt = if (json) {
                "You are a precise planning component. You answer with a single JSON object " +
                    "and nothing else. No markdown fences, no explanations."
            } else {
                ""
            }
            // Son hata korunur: hangi modelin neden düştüğü kullanıcıya lazım.
            var sonHata: Throwable? = null
            val denenen = ArrayList<String>()
            for (entry in adaylar) {
                try {
                    val instance = repository.instance(entry.providerInstanceId) ?: continue
                    val apiKey = repository.requestCredential(instance) ?: continue
                    val provider = ProviderFactory.create(
                        instance, apiKey, entry.model, context,
                        sessionId = ProviderFactory.oneOffSessionId(),
                        overrides = entry.overrides,
                    )
                    val response = provider.sendMessage(
                        messages = listOf(LLMMessage(role = LLMMessage.Role.USER, content = prompt)),
                        systemPrompt = systemPrompt,
                        maxTokens = ORCHESTRATOR_MAX_TOKENS,
                        temperature = 0.0,
                        thinkingLevel = ThinkingLevel.OFF,
                    )
                    if (denenen.isNotEmpty()) {
                        AppLogger.info(
                            TAG,
                            "[orkestratör] ${denenen.size} model düştü, " +
                                "'${entry.baseModel.id}' ile devam edildi",
                        )
                    }
                    return@withContext response.text
                } catch (t: Throwable) {
                    denenen += entry.baseModel.id
                    sonHata = t
                }
            }
            throw IllegalStateException(
                "tüm orkestratör modelleri düştü (${denenen.size}): " +
                    (sonHata?.message ?: "bilinmeyen hata"),
                sonHata,
            )
        }
    }'''


def main() -> int:
    s = P.read_text(encoding="utf-8")
    if "resolveOrchestratorCandidates" in s:
        print("zincir ZATEN var — dokunulmadı")
        return 0
    # [2026-12-14] Boşluk farkına dayanıklı: bloğu işaretlerle bul.
    bas_isaret = "    fun orchestrator(): TeamOrchestrator = object : TeamOrchestrator {"
    son_isaret = "\n    // ── Members ──"
    i = s.find(bas_isaret)
    j = s.find(son_isaret, i)
    if i < 0 or j < 0:
        print("[KIRMIZI] hedef blok bulunamadı — dosya beklenenden farklı", file=sys.stderr)
        return 2
    s = s[:i] + YENI + s[j:]
    P.write_text(s, encoding="utf-8")
    s2 = P.read_text(encoding="utf-8")
    ok = "resolveOrchestratorCandidates" in s2 and s2.count("{") == s2.count("}")
    print(f"zincir eklendi · parantez dengeli={s2.count('{') == s2.count('}')}")
    return 0 if ok else 1


if __name__ == "__main__":
    sys.exit(main())
