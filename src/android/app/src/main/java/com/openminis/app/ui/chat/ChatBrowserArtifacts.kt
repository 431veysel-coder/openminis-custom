package com.openminis.app.ui.chat

import android.util.Log
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.data.repository.ChatRepository
import com.openminis.app.provider.ImageBudget
import com.openminis.app.sandbox.FsSpace
import com.openminis.app.tools.ToolExecutionResult

/**
 * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).
 * Tarayıcı çıktılarının sohbete yazılması.
 *
 * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum
 * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak
 * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.
 */
/**
 * [T-ctx-builder] A browser_use result → the tool result the agent loop wraps,
 * moved verbatim from ChatViewModel.executeBrowserUseTool (with
 * persistBrowserArtifact and linuxPathToMinisURL, which delegate here). The
 * clock, the Base64 decoder and the writer are parameters so a JVM test runs
 * the real naming / persisting / minis_url code; production passes
 * System.currentTimeMillis, android.util.Base64 (DEFAULT) and the session's
 * browser directory.
 */
internal object BrowserArtifacts {
    fun toolResult(
        result: com.openminis.app.browser.BrowserActionResult,
        toolTitle: String,
        decodeBase64: (String) -> ByteArray,
        clockMs: () -> Long,
        persist: (filename: String, data: ByteArray) -> String?,
    ): ToolExecutionResult {
        var output = result.text
        var persistentImagePath: String? = result.imageFilePath
        var inferenceBytes: ByteArray? = null

        // Persist browser screenshots to /var/minis/browser/<session>/ so the
        // agent can reference them via minis:// in subsequent tool calls
        // (mirrors iOS AIChatViewModel case "browser_use").
        val base64 = result.base64Image
        var linuxImagePath: String? = null
        if (base64 != null) {
            val raw = try {
                decodeBase64(base64)
            } catch (_: Exception) { null }
            if (raw != null) {
                // Anthropic supports up to 8000×8000 / 5MB; we standardize at 2000
                // long edge across attachments / browser / read_image.
                inferenceBytes = ImageBudget.resizeJpegToMaxEdge(raw, 2000) ?: raw
                val filename = "screenshot_${clockMs() / 1000}.jpg"
                val persistPath = persist(filename, raw)
                if (persistPath != null) {
                    persistentImagePath = persistPath
                    linuxImagePath = "/var/minis/browser/$filename"
                    linuxPathToMinisURL(linuxImagePath)?.let {
                        output = "$output\nminis_url: $it"
                    }
                }
            }
        }

        // Persist fetched files (fetch action) and append minis_url
        val fetchData = result.fetchedFileData
        val fetchName = result.fetchedFileName
        if (fetchData != null && fetchName != null) {
            persist(fetchName, fetchData)
            linuxPathToMinisURL("/var/minis/browser/$fetchName")?.let {
                output = "$output\nminis_url: $it"
            }
        }

        return ToolExecutionResult(
            output = output,
            success = result.success,
            imageData = inferenceBytes,
            imageMimeType = if (inferenceBytes != null) "image/jpeg" else null,
            toolTitle = toolTitle,
            pageURL = result.pageURL,
            imageFilePath = persistentImagePath,
            imageLinuxPath = linuxImagePath,
        )
    }

    /**
     * Write bytes to <filesDir>/minis-sessions/<sessionId>/browser/<filename>.
     * That directory is bind-mounted to `/var/minis/browser/` so the agent can
     * read it back via file_read / file_write / minis:// URLs.
     * Returns the host absolute path on success, null otherwise.
     */
    fun persist(sessionId: String, filesDir: () -> java.io.File, filename: String, data: ByteArray): String? {
        val sid = sessionId.takeIf { it.isNotEmpty() } ?: return null
        return try {
            // [MINIS-OZEL 37070] `sid` is a space key: a chat UUID or a
            // `project:<folderId>` key.
            val dir = com.openminis.app.sandbox.FsSpace.subDir(filesDir(), sid, "browser").apply { mkdirs() }
            val file = java.io.File(dir, filename)
            file.writeBytes(data)
            file.absolutePath
        } catch (e: Exception) {
            android.util.Log.w("ChatViewModel", "persistBrowserArtifact failed: ${e.message}")
            null
        }
    }

    /**
     * Convert a Linux path under /var/minis/ to a percent-encoded minis:// URL.
     * Mirrors iOS AIChatViewModel.linuxPathToMinisURL.
     */
    fun linuxPathToMinisURL(path: String): String? {
        val prefix = "/var/minis/"
        if (!path.startsWith(prefix)) return null
        val rest = path.removePrefix(prefix)
        val slash = rest.indexOf('/')
        if (slash < 0) return null
        val namespace = rest.substring(0, slash)
        val filename = rest.substring(slash + 1)
        val encoded = java.net.URLEncoder.encode(filename, "UTF-8").replace("+", "%20")
        return "minis://$namespace/$encoded"
    }
}

/**
 * [T-ctx-builder] How a tool's execution result enters the conversation, moved
 * from the agent loop and persistToolResultMessage: the ToolResult part (the
 * image rides as imageData, exactly as returned), the USER message appended to
 * history, and the row written for it. The writer is a parameter (production:
 * ChatRepository.appendMessage) so a test can persist into memory and rebuild.
 */
internal object ToolResultWrap {
    fun part(id: String, name: String, content: String, result: ToolExecutionResult): AgentContentPart.ToolResult =
        AgentContentPart.ToolResult(
                            id = id,
                            name = name,
                            content = content,
                            isError = !result.success,
                            imageData = result.imageData,
                            imageMimeType = result.imageMimeType,
                            imageLinuxPath = result.imageLinuxPath,
                        )

    fun historyMessage(resultParts: List<AgentContentPart>, dbMessageId: String?): LLMMessage =
            LLMMessage(
                role = LLMMessage.Role.USER,
                content = "",
                contentParts = resultParts,
                dbMessageId = dbMessageId,
            )

    /**
     * Persist tool results as a user-role message (mirrors iOS behavior).
     * [durationsMs] by tool_use id: written as iOS's `snapshot.duration`
     * (seconds) so the pill and fold times survive a reload. Returns the row id.
     */
    suspend fun persist(
        parts: List<AgentContentPart>,
        durationsMs: Map<String, Long>,
        sessionId: () -> String,
        append: suspend (sessionId: String, role: String, partsJson: String) -> String,
    ): String? {
        val results = parts.filterIsInstance<AgentContentPart.ToolResult>()
        if (results.isEmpty()) return null
        val partsJson = ChatPartsJson.toolResultPartsJson(results, durationsMs)
        return append(sessionId(), "user", partsJson)
    }
}
