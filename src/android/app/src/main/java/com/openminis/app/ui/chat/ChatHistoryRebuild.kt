package com.openminis.app.ui.chat

import com.openminis.app.data.db.MessageEntity
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.logging.AppLogger
import com.openminis.app.provider.ImageBudget
import kotlinx.coroutines.flow.first
import org.json.JSONObject

/**
 * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).
 * Saklanan satırlardan ajan geçmişini yeniden kurma.
 *
 * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum
 * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak
 * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.
 */
/**
 * [T-image-real-tests] Rebuilds one persisted message (parts_json) into the
 * LLMMessage the agent loop sends: text, toolUse, toolResult, pasted blocks and
 * mediaRef images. Moved verbatim from ChatViewModel.toLLMMessage, which now
 * delegates here; [mediaBaseDir] and [visionPlaceholderFor] are the two
 * ChatViewModel members it read.
 */
internal object ChatHistoryRebuild {
    private const val TAG = ChatViewModel.TAG

    fun toLLMMessage(
        entity: MessageEntity,
        mediaBaseDir: java.io.File,
        visionPlaceholderFor: (String?) -> String?,
    ): LLMMessage {
        with(entity) {
            val r = if (role == "user") LLMMessage.Role.USER else LLMMessage.Role.ASSISTANT
            val contentParts = mutableListOf<AgentContentPart>()
            val imageParts = mutableListOf<LLMMessage.ImagePart>()
            var textContent = ""

            try {
                val array = org.json.JSONArray(partsJson)
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    when (obj.optString("type")) {
                        "text" -> {
                            val value = obj.optString("value", "")
                            // [T-android-retry-attachment-loss] The persisted
                            // <user-attached-files> XML must reach the model via a
                            // contentPart (provider prefers contentParts), but it
                            // must NOT fold into `content`. On a FRESH send the
                            // `content` field is the clean caption (`trimmed`) and
                            // the XML lives only in contentParts; keep restored
                            // messages byte-identical so `.content` consumers
                            // (summary, title fallback, edit) see the same string
                            // as a fresh turn and don't get the XML twice.
                            if (value.contains("<user-attached-files>")) {
                                contentParts.add(AgentContentPart.Text(value))
                            } else {
                                textContent += value
                                contentParts.add(AgentContentPart.Text(value))
                            }
                        }
                        "toolUse" -> {
                            val v = obj.getJSONObject("value")
                            val inputStr = v.optString("input", "{}")
                            val inputJson = try {
                                JSONObject(inputStr)
                            } catch (_: Exception) {
                                JSONObject()
                            }
                            contentParts.add(AgentContentPart.ToolUse(
                                id = v.optString("toolUseId", ""),
                                name = v.optString("name", ""),
                                input = inputJson,
                                // [T-android-gemini3-thoughtsig / #179] Restore the
                                // persisted Gemini 3.x signature so a reloaded session
                                // replays it (else the next gemini-3 turn 400s).
                                thoughtSignature = v.optString("thoughtSignature", "").ifEmpty { null },
                            ))
                        }
                        "toolResult" -> {
                            val v = obj.getJSONObject("value")
                            contentParts.add(AgentContentPart.ToolResult(
                                id = v.optString("toolUseId", ""),
                                name = v.optString("name", ""),
                                content = v.optString("output", ""),
                                isError = !v.optBoolean("success", true),
                            ))
                        }
                        "mediaRef" -> {
                            // T128: load persisted user-message images so the model
                            // sees them on subsequent turns after a session reload.
                            // T150: skip non-image mediaRefs here — their bytes
                            // shouldn't be re-inlined into the LLM payload (parity
                            // with the on-send path, which only inlines images).
                            // The original turn's <user-attached-files> XML stayed
                            // in the persisted text part, and the file is still
                            // on disk under attachments/uploads, so the agent can
                            // re-fetch via shell tools.
                            val v = obj.optJSONObject("value") ?: continue
                            val rel = v.optString("relativePath", "")
                            if (rel.isEmpty()) continue
                            val mime = v.optString("mimeType", "image/jpeg")
                            // [T-android-paste-mediaref] A pasted block is stored as
                            // a mediaRef but is CONTENT, not an attachment: read it
                            // back off disk and inline it here, restoring exactly
                            // the text the original send put in the prompt.
                            //
                            // This branch is what makes every history-replay path
                            // correct at once — session reload, retry, rerun,
                            // edit-resend and compaction all rebuild through this
                            // one converter, so none of them needs its own handling.
                            //
                            // An unreadable file degrades to skipping the part
                            // rather than aborting the message: losing one pasted
                            // block is recoverable, failing to build the request is
                            // not.
                            if (PastedMedia.isPastedRef(mime, v.optString("originalFileName", null))) {
                                val pf = java.io.File(mediaBaseDir, rel)
                                val body = try {
                                    if (pf.exists()) pf.readText(Charsets.UTF_8) else null
                                } catch (e: Exception) {
                                    AppLogger.warning(TAG, "[Paste] restore failed for $rel: ${e.message}")
                                    null
                                }
                                // [T-android-paste-missing-file] An unreadable
                                // pasted file degrades to an explicit marker, never
                                // to silence.
                                //
                                // The file can genuinely disappear — the user clears
                                // app storage, a sync pass prunes it as an orphan,
                                // the disk fills mid-write. Dropping the part on the
                                // floor would leave the model reading a sentence
                                // with a hole in the middle and no way to know
                                // content was ever there, so it would answer
                                // confidently about text it never saw. Saying so
                                // lets it ask, and leaves a searchable trace when a
                                // user reports a strange reply.
                                val resolved = body ?: PastedMedia.MISSING_PLACEHOLDER
                                if (body == null) {
                                    AppLogger.warning(
                                        TAG,
                                        "[Paste] missing pasted file for $rel — substituting placeholder",
                                    )
                                }
                                textContent += resolved
                                contentParts.add(AgentContentPart.Text(resolved))
                                continue
                            }
                            if (!mime.startsWith("image/")) continue
                            val file = java.io.File(mediaBaseDir, rel)
                            if (!file.exists()) continue
                            val original = try { file.readBytes() } catch (_: Exception) { continue }
                            val restoredPath = v.optString("linuxPath", "").ifEmpty { null }
                            // [T-android-image-downscale-parity] The saved file is the
                            // user's full-size original (T209 keeps it for the bubble and
                            // the shell). The model must get the same ≤2000 px copy the
                            // first send used — replaying the original made DeepSeek 400
                            // "unsupported image" on every turn after a restart for a
                            // 1264×23545 long screenshot. The note is rebuilt here, never
                            // persisted, so it cannot double up and old sessions get it.
                            val downscaled = ImageBudget.downscaleForModel(file, original)
                            val bytes = downscaled?.bytes ?: original
                            val sendMime = downscaled?.mimeType ?: mime
                            // [T-android-vision-group / GH#182] Seed the read_image
                            // hint on restored images too, so a non-vision main model
                            // with a Vision Group configured gets steered to read_image
                            // on subsequent turns after a session reload (not the bare
                            // "can't see it" literal).
                            val restoredPlaceholder = visionPlaceholderFor(restoredPath)
                            imageParts.add(LLMMessage.ImagePart(bytes, sendMime, linuxPath = restoredPath, noVisionPlaceholder = restoredPlaceholder))
                            contentParts.add(AgentContentPart.ImageData(bytes, sendMime, linuxPath = restoredPath, noVisionPlaceholder = restoredPlaceholder))
                            downscaled?.let { contentParts.add(AgentContentPart.Text(ImageBudget.downscaleNote(it, restoredPath))) }
                        }
                    }
                }
            } catch (_: Exception) {
                textContent = partsJson
                contentParts.add(AgentContentPart.Text(partsJson))
            }

            return LLMMessage(
                role = r,
                content = textContent,
                imageParts = imageParts,
                contentParts = contentParts,
                dbMessageId = id,
                reasoningContent = reasoningContent,
            )
        }
    }
}
