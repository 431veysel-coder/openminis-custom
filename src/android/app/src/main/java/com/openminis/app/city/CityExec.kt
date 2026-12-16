// ============================================================================
//  OpenMinis City v4 — 07 · Çalıştırıcılar (araç, MCP, model, beceri)
//  Kural: her yürütme bir Evidence üretir. Kanıt yoksa sonuç yok.
// ============================================================================
package com.openminis.app.city

import java.lang.ProcessBuilder
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.File
import java.time.Instant

private val rpcJson = Json { ignoreUnknownKeys = true }

// ─────────────────────────────────────────────────────────── araç ──────────

interface ToolRunner {
    val id: ToolId
    suspend fun run(tree: Map<String, String>): Outcome<Evidence>
}

private fun shell(vararg cmd: String, dir: String? = null, timeoutMs: Long = 60_000): Outcome<String> {
    return try {
        val pb = ProcessBuilder(*cmd)
        if (dir != null) pb.directory(File(dir))
        val p = pb.start()
        val out = p.inputStream.bufferedReader().readText()
        val err = p.errorStream.bufferedReader().readText()
        val finished = p.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) { p.destroyForcibly(); return Outcome.Err("TIMEOUT", "komut zaman aşımı: ${cmd.joinToString(" ")}") }
        val text = if (err.isBlank()) out else "$out\n[stderr]\n$err"
        if (p.exitValue() == 0) Outcome.Ok(text) else Outcome.Ok(text)
    } catch (e: Throwable) {
        Outcome.Err("SHELL", e.message ?: "çalıştırılamadı", e)
    }
}

class ShellTool : ToolRunner {
    override val id = ToolId("shell")
    override suspend fun run(tree: Map<String, String>): Outcome<Evidence> {
        val command = tree["command"] ?: return Outcome.Err("ARGS", "command gerekli")
        val r = shell("sh", "-c", command)
        val raw = when (r) {
            is Outcome.Ok -> r.value
            is Outcome.Err -> r.message
        }
        return Outcome.Ok(Evidence(EvidenceKind.TOOL, "shell: $command", raw, ok = r.isOk, at = Instant.now()))
    }
}

class FileReadTool : ToolRunner {
    override val id = ToolId("file_read")
    override suspend fun run(tree: Map<String, String>): Outcome<Evidence> {
        val path = tree["path"] ?: return Outcome.Err("ARGS", "path gerekli")
        return withContext(Dispatchers.IO) {
            val f = File(path)
            if (!f.exists()) return@withContext Outcome.Err("NOT_FOUND", "dosya yok: $path")
            val text = f.readText()
            Outcome.Ok(Evidence(EvidenceKind.FILE, "read $path", text, ok = true, detail = "hash=${text.hashCode()}"))
        }
    }
}

class FileWriteTool : ToolRunner {
    override val id = ToolId("file_write")
    override suspend fun run(tree: Map<String, String>): Outcome<Evidence> {
        val path = tree["path"] ?: return Outcome.Err("ARGS", "path gerekli")
        val content = tree["content"] ?: ""
        return withContext(Dispatchers.IO) {
            val f = File(path)
            f.parentFile?.mkdirs()
            val before = if (f.exists()) f.readText().hashCode().toString() else "new"
            f.writeText(content)
            Outcome.Ok(Evidence(EvidenceKind.FILE, "write $path",
                "yazıldı ${content.length} karakter", ok = true,
                detail = "beforeHash=$before afterHash=${content.hashCode()}"))
        }
    }
}

class RgTool : ToolRunner {
    override val id = ToolId("rg")
    override suspend fun run(tree: Map<String, String>): Outcome<Evidence> {
        val pattern = tree["pattern"] ?: return Outcome.Err("ARGS", "pattern gerekli")
        val path = tree["path"] ?: "."
        val r = shell("rg", "-n", "--no-heading", pattern, path)
        val raw = if (r is Outcome.Ok) r.value else (r as Outcome.Err).message
        return Outcome.Ok(Evidence(EvidenceKind.TOOL, "rg $pattern $path", raw, ok = raw.isNotBlank()))
    }
}

class GitTool : ToolRunner {
    override val id = ToolId("git")
    override suspend fun run(tree: Map<String, String>): Outcome<Evidence> {
        val command = tree["command"] ?: return Outcome.Err("ARGS", "command gerekli")
        val repo = tree["repo"] ?: "."
        // git komutunu kelimelere bölerek çağır
        val parts = listOf("git", "-C", repo) + command.split(" ").filter { it.isNotBlank() }
        val r2 = shell(*parts.toTypedArray())
        val raw = when (r2) {
            is Outcome.Ok -> r2.value
            is Outcome.Err -> r2.message
        }
        return Outcome.Ok(Evidence(EvidenceKind.TOOL, "git $command", raw, ok = r2.isOk))
    }
}

/** Araç kutusu: id → çalıştırıcı. Bilinmeyen araç =Err, sessiz yutma yok. */
class ToolBox(runners: List<ToolRunner>) {
    private val byId = runners.associateBy { it.id }
    suspend fun run(tool: ToolId, args: Map<String, String>): Outcome<Evidence> =
        byId[tool]?.run(args) ?: Outcome.Err("NO_TOOL", "araç yok: $tool")
    fun available(): Set<ToolId> = byId.keys
    companion object {
        fun default(): ToolBox = ToolBox(listOf(ShellTool(), FileReadTool(), FileWriteTool(), RgTool(), GitTool()))
    }
}

// ─────────────────────────────────────────────────────────── MCP ───────────

/**
 * Tek MCP istemcisi. JSON-RPC 2.0; STDIO için child process, HTTP için POST.
 * Sır okuma: endpoint'te değil, env'de — auth.envVar adı verir.
 */
class McpClient(private val server: McpServer, private val env: (String) -> String? = { System.getenv(it) }) {

    private var nextId = 1L

    private fun authHeader(): String? = when (server.auth.kind) {
        AuthKind.NONE -> null
        AuthKind.ENV_API_KEY -> env(server.auth.envVar ?: "")?.let { "X-Api-Key: $it" }
        AuthKind.ENV_BEARER, AuthKind.ENV_OAUTH -> env(server.auth.envVar ?: "")?.let { "Authorization: Bearer $it" }
    }

    private fun request(capability: String, args: Map<String, String>): String = buildJsonObject {
        put("jsonrpc", "2.0")
        put("id", nextId++)
        put("method", "tools/call")
        putJsonObject("params") {
            put("name", capability)
            putJsonObject("arguments") { args.forEach { (k, v) -> put(k, v) } }
        }
    }.toString()

    suspend fun call(capability: String, args: Map<String, String>): Outcome<Evidence> = withContext(Dispatchers.IO) {
        val cap = server.capability(capability)
            ?: return@withContext Outcome.Err("NO_CAPABILITY", "${server.id} üzerinde $capability yok")
        val missing = cap.requiredArgs.filter { it !in args }
        if (missing.isNotEmpty()) {
            return@withContext Outcome.Err("ARGS", "eksik argüman: ${missing.joinToString(",")}")
        }
        val body = request(capability, args)
        val start = System.currentTimeMillis()
        val raw = when (server.transport) {
            McpTransport.STDIO -> runStdio(body)
            McpTransport.HTTP_SSE, McpTransport.WEBSOCKET -> runHttp(body)
        }
        val millis = System.currentTimeMillis() - start
        when (raw) {
            is Outcome.Err -> Outcome.Err(raw.code, "${server.id}/$capability: ${raw.message}", raw.cause)
            is Outcome.Ok -> Outcome.Ok(Evidence(
                kind = EvidenceKind.MCP,
                source = "${server.id.value}/$capability",
                raw = raw.value,
                ok = true,
                cost = Cost(millis = millis),
                at = Instant.now(),
            ))
        }
    }

    private fun runStdio(body: String): Outcome<String> = try {
        val pb = ProcessBuilder(server.endpoint.split(" ").filter { it.isNotBlank() })
        val proc = pb.start()
        proc.outputStream.use { it.write((body + "\n").toByteArray()) }
        if (!proc.waitFor(server.timeoutMillis, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            proc.destroyForcibly()
            Outcome.Err("TIMEOUT", "MCP ${server.id} zaman aşımı")
        } else {
            val out = proc.inputStream.bufferedReader().readText()
            proc.errorStream.close()
            Outcome.Ok(out.ifBlank { "boş çıktı (exit=${proc.exitValue()})" })
        }
    } catch (e: Throwable) {
        Outcome.Err("STDIO", e.message ?: "stdio başlatılamadı", e)
    }

    private fun runHttp(body: String): Outcome<String> = try {
        val conn = java.net.URL(server.endpoint).openConnection() as java.net.HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 5_000
        conn.readTimeout = server.timeoutMillis.toInt()
        conn.setRequestProperty("Content-Type", "application/json")
        authHeader()?.split(": ", limit = 2)?.let { (k, v) -> conn.setRequestProperty(k, v) }
        conn.outputStream.use { it.write(body.toByteArray()) }
        val code = conn.responseCode
        val text = (if (code < 400) conn.inputStream else conn.errorStream)?.bufferedReader()?.readText() ?: ""
        if (code >= 400) Outcome.Err("HTTP_$code", text) else Outcome.Ok(text)
    } catch (e: Throwable) {
        Outcome.Err("HTTP", e.message ?: "HTTP çağrısı başarısız", e)
    }

    /** capability çağrısı için JSON-RPC yanıtını ayrıştır. */
    fun parseResponse(raw: String): JsonObject? = runCatching { rpcJson.parseToJsonElement(raw).jsonObject }.getOrNull()

    companion object {
        fun resultText(obj: JsonObject?): String? =
            obj?.get("result")?.jsonObject?.get("content")?.let { it.jsonPrimitive.content }
    }
}

/** Sunucu havuzu: sağlık durdurucu, çağrı defteri. */
class McpHub(
    servers: Map<McpServerId, McpServer>,
    private val env: (String) -> String? = { System.getenv(it) },
) {
    private val clients = servers.associateKeys { McpClient(it, env) }
    private val health = java.util.concurrent.ConcurrentHashMap<McpServerId, Boolean>()

    private fun Map<McpServerId, McpServer>.associateKeys(make: (McpServer) -> McpClient): Map<McpServerId, McpClient> =
        this.mapValues { (_, v) -> make(v) }

    suspend fun call(server: McpServerId, capability: String, args: Map<String, String>): Outcome<Evidence> {
        val client = clients[server] ?: return Outcome.Err("NO_SERVER", "MCP sunucusu yok: $server")
        val r = client.call(capability, args)
        health[server] = r.isOk
        return r
    }

    fun isHealthy(server: McpServerId): Boolean = health[server] ?: true
    fun healthMap(): Map<McpServerId, Boolean> = clients.keys.associateWith { isHealthy(it) }
    fun serverIds(): Set<McpServerId> = clients.keys
}

// ─────────────────────────────────────────────────────────── model ─────────

data class ModelAnswer(val text: String, val cost: Cost, val model: ModelId)

interface ModelClient {
    val id: String
    suspend fun complete(model: ModelId, prompt: String): Outcome<ModelAnswer>
}

/**
 * Model yönlendirici: tüm istemciler PARALEL çağrılır, İLK başarılı yanıt kazanır.
 * Parse edilemeyen/hata veren yanıtlar elenir; hepsi düşerse son hata döner.
 */
class ModelRouter(
    private val clients: List<ModelClient>,
    private val timeoutMillis: Long = 30_000,
) {
    suspend fun firstSuccess(model: ModelId, prompt: String): Outcome<ModelAnswer> {
        if (clients.isEmpty()) return Outcome.Err("NO_MODEL", "model istemcisi yok")
        val ch = Channel<Outcome<ModelAnswer>>(clients.size)
        val jobs = clients.map { c ->
            CoroutineScope(Dispatchers.IO).launch {
                val r = try { c.complete(model, prompt) } catch (e: Throwable) { Outcome.Err("MODEL", e.message ?: "?", e) }
                ch.trySend(r)
            }
        }
        val outcome = withTimeoutOrNull(timeoutMillis) {
            var last: Outcome<ModelAnswer>? = null
            var received = 0
            while (received < clients.size) {
                val r = ch.receive()
                received++
                if (r is Outcome.Ok) return@withTimeoutOrNull r
                last = r
            }
            last ?: Outcome.Err("MODEL", "yanıt yok")
        } ?: Outcome.Err("TIMEOUT", "tüm modeller ${timeoutMillis}ms içinde yanıt vermedi")
        jobs.forEach { it.cancel() }
        return outcome
    }
}

/** Komut satırı tabanlı model istemcisi: `minis-model-use run --model ... --input ...` */
class CliModelClient(
    override val id: String,
    private val command: List<String> = listOf("minis-model-use", "run"),
) : ModelClient {
    override suspend fun complete(model: ModelId, prompt: String): Outcome<ModelAnswer> = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val args = command + listOf("--model", model.value, "--input", prompt)
        val r = shell(*args.toTypedArray(), timeoutMs = 120_000)
        val millis = System.currentTimeMillis() - start
        when (r) {
            is Outcome.Err -> r
            is Outcome.Ok -> if (r.value.isBlank()) Outcome.Err("EMPTY", "model boş yanıt verdi")
            else Outcome.Ok(ModelAnswer(r.value.trim(), Cost(millis = millis), model))
        }
    }
}

// ─────────────────────────────────────────────────────────── beceri ────────

/**
 * Beceri yürütücü: rol yetkisi → MCP → kanıt.
 * Her yürütme TaskResult döner; kanıt kapısı ayrıca denetler.
 */
class SkillRunner(
    private val catalog: Catalog,
    private val mcp: McpHub,
    private val tools: ToolBox = ToolBox.default(),
) {
    suspend fun run(citizen: Citizen, skillId: SkillId, args: Map<String, String>): TaskResult {
        val started = Instant.now()
        val taskId = TaskId("skill-${skillId.value}-${started.toEpochMilli()}")
        val skill = catalog.skills[skillId]
            ?: return fail(taskId, citizen.id, started, "beceri yok: $skillId")

        val holding = citizen.skills[skillId]
            ?: return fail(taskId, citizen.id, started, "vatandaşta $skillId yok")
        if (holding.level == SkillLevel.NOVICE) return fail(taskId, citizen.id, started, "yetkinlik yetersiz: NOVICE")

        val role = catalog.roles[citizen.roleId]
        if (role == null || !role.can.hasAll(skill.needs)) {
            return fail(taskId, citizen.id, started, "yetki yok: ${skill.needs}")
        }

        val evidence: Outcome<Evidence> = when {
            skill.mcpServer != null && skill.capability != null ->
                mcp.call(skill.mcpServer, skill.capability, args)
            else ->
                tools.run(ToolId(skill.id.value), args)
        }

        val finished = Instant.now()
        return when (evidence) {
            is Outcome.Err -> TaskResult(
                taskId = taskId, citizenId = citizen.id, success = false, output = evidence.message,
                evidence = EvidenceBundle(listOf(Evidence(EvidenceKind.TOOL, skill.id.value, evidence.message, ok = false, at = finished))),
                startedAt = started, finishedAt = finished, error = evidence.code,
            )
            is Outcome.Ok -> TaskResult(
                taskId = taskId, citizenId = citizen.id, success = evidence.value.ok,
                output = evidence.value.raw, evidence = EvidenceBundle(listOf(evidence.value)),
                cost = evidence.value.cost, startedAt = started, finishedAt = finished,
            )
        }
    }

    private fun fail(taskId: TaskId, citizen: CitizenId, started: Instant, why: String) = TaskResult(
        taskId = taskId, citizenId = citizen, success = false, output = why,
        evidence = EvidenceBundle(listOf(Evidence(EvidenceKind.TOOL, "precheck", why, ok = false))),
        startedAt = started, finishedAt = started, error = "PRECHECK",
    )
}
