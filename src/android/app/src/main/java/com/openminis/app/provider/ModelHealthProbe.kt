package com.openminis.app.provider

import android.content.Context
import com.openminis.app.provider.ModelHealth.Health
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Request
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/**
 * [F0.5 · 37139] Sağlık yoklamasının **Android tarafı** — yalnızca ölçer.
 *
 * Kararı [ModelHealth] verir; burası HTTP'yi yapar ve sonucu önbelleğe yazar.
 * Ayırmanın sebebi: sınıflandırma kuralları (410 ölü, 429 ölü değil) testte
 * koşarken, ağ kodunun test edilmesi gerekmiyor.
 *
 * ## Neden iki tur, neden ucuzdan pahalıya
 *
 * 1. `GET /v1/models` **bedava**. Listede olmayan model tek token harcamadan
 *    ölü sayılır. NVIDIA'da bu uç 30 model veriyor; gömülü katalogdaki 103'e
 *    karşı — yani katalog şişkinliği burada kapanıyor.
 * 2. Yalnız katalogda **kalan** modellere `max_tokens: 1` çağrısı. Yanıtın
 *    **metni okunmaz**; 200/410/429 ayrımı yeter. İlk denemede metne bakmak
 *    11 sağlıklı modeli "boş" göstermişti (reasoning bütçesi).
 *
 * ## Neden eşzamanlılık 3
 *
 * Sağlayıcı hız sınırı (429) ve tek radyo. 3'ten fazlası, yoklama sırasında
 * sağlayıcının kendi kotasını yakıp yanlış 429 üretiyor — yani ölçüm aleti
 * ölçtüğü şeyi bozuyor.
 */
object ModelHealthProbe {

    private const val TIMEOUT_MS = 60_000L
    private const val CONCURRENCY = 3
    private const val HISTORY_KEEP = 400

    @Serializable
    data class Record(
        val entryId: String,
        val health: String,
        val status: Int? = null,
        val atMs: Long = 0L,
        val note: String = "",
    ) {
        fun toHealth(): Health = runCatching { Health.valueOf(health) }.getOrDefault(Health.UNPROBED)
    }

    private val JSON = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    /**
     * Paylaşılan istemci: her yoklamada yeni `OkHttpClient()` kurmak,
     * bağlantı havuzunu ve TLS oturumlarını çöpe atmak demek. Yoklama onlarca
     * istek attığı için bu ölçülebilir bir fark.
     */
    private val baseClient = okhttp3.OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        .readTimeout(TIMEOUT_MS, java.util.concurrent.TimeUnit.MILLISECONDS)
        .build()

    private fun client(netTag: String?) =
        com.openminis.app.network.NetworkHttp.client(netTag, baseClient)

    private fun file(ctx: Context) = File(ctx.applicationContext.filesDir, "model-health.json")

    fun load(ctx: Context): Map<String, Record> = runCatching {
        val f = file(ctx)
        if (!f.isFile) return@runCatching emptyMap()
        JSON.decodeFromString<List<Record>>(f.readText()).associateBy { it.entryId }
    }.getOrDefault(emptyMap())

    private fun save(ctx: Context, records: Collection<Record>) {
        runCatching {
            // [İ3] Sınırlı tutulur: günlerce yoklama yapan bir kullanıcıda dosya
            // büyümesin. En yeni 400 kayıt; düşen kayıt **sessizce** değil,
            // yalnız "eski" olduğu için düşer — kayıt kimliği bazlı olduğundan
            // her girişin tek satırı vardır.
            val trimmed = records.sortedByDescending { it.atMs }.take(HISTORY_KEEP)
            file(ctx).writeText(JSON.encodeToString(trimmed))
        }
    }

    // ── tur 1: katalog (bedava) ─────────────────────────────────────────────

    /**
     * Sağlayıcının **canlı** model listesi; alınamazsa `null`.
     *
     * `null` ile boş küme aynı şey DEĞİL: `null` = "soramadım" (ağ/anahtar),
     * boş küme = "sordu, hiç model yok". İkisini birleştirmek, ağ hatasında
     * bütün modelleri birden "ölü" saymak olurdu.
     */
    suspend fun listedModelIds(
        baseURL: String?,
        apiKey: String?,
        netTag: String? = null,
    ): Set<String>? = withContext(Dispatchers.IO) {
        runCatching {
            val url = endpoint(baseURL, "models")
            val builder = Request.Builder().url(url).get()
            if (!apiKey.isNullOrBlank()) builder.header("Authorization", "Bearer $apiKey")
            client(netTag).newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val body = resp.body?.string() ?: return@runCatching null
                val data = JSONObject(body).optJSONArray("data") ?: return@runCatching null
                // `buildSet` burada tip çıkarımını bozuyordu (Kotlin 2.x
                // NewConstraintError): iç içe `runCatching` + `use` arasında
                // `Nothing?` ile birleşiyor. Açık `mutableSetOf` bunu kesin
                // çözer ve okumayı da sadeleştirir.
                val ids: MutableSet<String> = mutableSetOf()
                for (i in 0 until data.length()) {
                    val id = data.optJSONObject(i)?.optString("id").orEmpty()
                    if (id.isNotBlank()) ids.add(id)
                }
                ids
            }
        }.getOrNull()
    }

    // ── tur 2: 1 token'lık kanıt ────────────────────────────────────────────

    /**
     * Tek modeli çağır: `max_tokens: 1`. **Yanıt metni okunmaz.**
     *
     * Bu bilinçli: reasoning modelleri 1 token'ı düşünmeye harcayıp boş metin
     * döndürür, ama 200 yanıtı "çağrılabilir" demektir ve yoklamanın sorduğu
     * soru tam olarak budur.
     */
    suspend fun probe(
        baseURL: String?,
        apiKey: String?,
        modelId: String,
        netTag: String? = null,
    ): Pair<Health, Int?> = withContext(Dispatchers.IO) {
        val result = runCatching {
            val url = endpoint(baseURL, "chat/completions")
            val payload = JSONObject()
                .put("model", modelId)
                .put("max_tokens", 1)
                .put(
                    "messages",
                    org.json.JSONArray().put(
                        JSONObject().put("role", "user").put("content", "hi"),
                    ),
                )
                .toString()
            val builder = Request.Builder()
                .url(url)
                .post(payload.toRequestBody(JSON_MEDIA))
            if (!apiKey.isNullOrBlank()) builder.header("Authorization", "Bearer $apiKey")
            client(netTag).newCall(builder.build()).execute().use { resp ->
                // Gövdeyi oku ve at: bağlantı havuzuna dönsün. İçeriği
                // kullanmıyoruz — durum kodu tek kanıt.
                runCatching { resp.body?.string() }
                resp.code
            }
        }.getOrNull()
        ModelHealth.classify(result) to result
    }

    // ── toplu yoklama ───────────────────────────────────────────────────────

    /**
     * Bir sağlayıcının bütün girişlerini yokla.
     *
     * @param catalogueIds tur 1'den gelen canlı liste; `null` ise tur 1
     *   atlanır ve her model doğrudan denenir (ağ hatasında tek yol bu).
     */
    suspend fun probeEntries(
        baseURL: String?,
        apiKey: String?,
        entries: List<Pair<String, String>>, // entryId -> modelId
        catalogueIds: Set<String>?,
        netTag: String? = null,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): List<Record> = coroutineScope {
        val done = AtomicInteger(0)
        val total = entries.size
        val gate = Semaphore(CONCURRENCY)
        val out = java.util.Collections.synchronizedList(mutableListOf<Record>())
        entries.forEach { (entryId, modelId) ->
            launch(Dispatchers.IO) {
                gate.withPermit {
                    val record = if (catalogueIds != null && modelId !in catalogueIds) {
                        // [Tur 1] Katalogda yok: token harcamadan ölü.
                        Record(
                            entryId = entryId,
                            health = Health.GONE.name,
                            status = null,
                            atMs = System.currentTimeMillis(),
                            note = "katalogda listelenmiyor",
                        )
                    } else {
                        val (health, status) = probe(baseURL, apiKey, modelId, netTag)
                        Record(
                            entryId = entryId,
                            health = health.name,
                            status = status,
                            atMs = System.currentTimeMillis(),
                            note = "",
                        )
                    }
                    out.add(record)
                    onProgress(done.incrementAndGet(), total)
                }
            }
        }
        // [2026-12-14] Yazma BURADA YAPILMAZ. İlk sürüm burada `save`,
        // çağıranda da `merge` çağırıyordu: iki yazma, ve arada ekran
        // yeniden çizilince sayaç sıfırlanmış görünüyordu ("tekrar başa
        // atıyor" şikâyeti). Tek sahip: çağıran.
        out.toList()
    }

    /** Mevcut kayıtlarla birleştir (yalnız bu sağlayıcının girişlerini tazele). */
    fun merge(ctx: Context, fresh: List<Record>): Map<String, Record> {
        val current = load(ctx).toMutableMap()
        fresh.forEach { current[it.entryId] = it }
        save(ctx, current.values.toList())
        return current
    }

    /** `/v1` ekini iki kez eklemeyen tek yer. */
    private fun endpoint(baseURL: String?, path: String): String {
        val root = baseURL?.trimEnd('/')?.takeIf { it.isNotBlank() } ?: "https://api.openai.com"
        val withV1 = if (root.endsWith("/v1")) root else "$root/v1"
        return "$withV1/$path"
    }
}
