package com.openminis.app.ui.chat

import android.net.Uri
import android.util.Log
import androidx.compose.material.icons.outlined.Build
import com.openminis.app.data.model.AgentContentPart
import com.openminis.app.data.model.LLMMessage
import com.openminis.app.logging.AppLogger
import com.openminis.app.provider.ImageBudget
import com.openminis.app.sandbox.FsSpace
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).
 * Yapıştırılan metin, ekler ve bunların isteğe dönüşmesi.
 *
 * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum
 * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak
 * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.
 */
/**
 * [T-android-paste-mediaref] What a message's `[Pasted#N]` markers turned
 * into once each was written to disk.
 *
 * @param partsJson the message's parts, in order, with each marker replaced
 *   by a `text/plain` mediaRef part and the surrounding prose kept as
 *   separate text parts.
 * @param modelText the same body with every marker expanded back to its full
 *   text — what the model must see on THIS turn. (Later turns rebuild it
 *   from disk via toLLMMessage.)
 * @param uiNames / [uiUris] the pasted blocks as attachment-style entries so
 *   the sent bubble shows a file card, exactly like a picked document.
 * @param consumedIds buffer entries actually referenced, for the caller to
 *   clear once the send is committed.
 */
internal data class PastedParts(
    val partsJson: List<String>,
    val modelText: String,
    val uiNames: List<String>,
    val uiUris: List<Uri>,
    val consumedIds: Set<Int>,
)

/**
 * Bundle of everything derived from a user-message's input attachments:
 * the resized in-memory image bytes for the LLM, file:// URIs of the
 * persisted copies (for stable rendering across app restarts), the
 * filenames in original attachment order (images first, then non-image
 * files — matches the rendering convention in UserAttachmentList), and
 * the mediaRef JSON parts that need to be embedded in parts_json so the
 * attachments survive a session reload (T128).
 */
internal data class PreparedAttachments(
    val imageParts: List<LLMMessage.ImagePart>,
    val imageUris: List<Uri>,
    val attachmentNames: List<String>,
    val mediaRefPartsJson: List<String>,
    // T132: iOS-parity additions so the model sees the attachment as
    // a real file in the agent's sandbox (read_image / shell_execute can
    // open these paths).
    //   imageUploadPaths: one /var/minis/attachments/uploads/<safe> per
    //     inlined image, in the same order as `imageParts`.
    //   attachedFilesXml:  null when no attachments, otherwise the
    //     <user-attached-files> XML block iOS appends to the user turn.
    val imageUploadPaths: List<String>,
    val attachedFilesXml: String?,
    // T150: file:// URIs of persisted non-image attachments, in the same
    // order as the non-image suffix of `attachmentNames`. Carried into
    // ChatMessage so the user-bubble file chip can route a tap directly
    // to FilePreviewScreen without re-resolving by filename.
    val nonImageUris: List<Uri>,
    /** [T-android-image-downscale-parity] Parallel to [imageParts]; see downscaleNote. */
    val imageModelNotes: List<String?> = emptyList(),
)

/**
 * [T-image-real-tests] User image attachments on the way into the history:
 * the per-image ingest of prepareUserAttachments, the model-facing shape of one
 * attached image, and the live user turn sendMessage appends. Moved verbatim
 * from ChatViewModel, which now delegates here.
 */
internal object ChatAttachmentIngest {
    private const val TAG = ChatViewModel.TAG

    fun uniqueUploadFileName(dir: java.io.File, original: String): String {
        val raw = original.substringAfterLast('/').substringAfterLast('\\').ifBlank { "image.jpg" }
        // Sanitize control / path-hostile chars without going overboard;
        // safe POSIX path chars are kept.
        val sanitized = raw.replace(Regex("[^A-Za-z0-9._-]"), "_")
        if (!java.io.File(dir, sanitized).exists()) return sanitized
        val dot = sanitized.lastIndexOf('.')
        val base = if (dot > 0) sanitized.substring(0, dot) else sanitized
        val ext = if (dot > 0) sanitized.substring(dot) else ""
        var n = 1
        while (true) {
            val candidate = "${base}_$n$ext"
            if (!java.io.File(dir, candidate).exists()) return candidate
            n++
        }
    }

    /** One image attachment after ingest: what prepareUserAttachments appends to its lists. */
    class IngestedImage(
        val ref: com.openminis.app.data.model.MediaRef,
        val imagePart: LLMMessage.ImagePart,
        val modelNote: String?,
        val linuxPath: String?,
        val mediaRefPartJson: String,
    )

    /**
     * The per-image core of prepareUserAttachments, moved verbatim: persist the
     * ORIGINAL to MediaStore, fit a copy for the model (downscaleForModel), copy
     * the ORIGINAL into the session's uploads dir, label the model copy with the
     * MIME of its bytes. Null when MediaStore could not persist it (the caller
     * skips the attachment, as before).
     */
    fun ingestImage(
        rawBytes: ByteArray,
        mimeType: String,
        fileName: String,
        sessionId: String,
        mediaStore: com.openminis.app.data.storage.MediaStore,
        uploadsHostDir: java.io.File,
    ): IngestedImage? {
                val ref = try {
                    mediaStore.saveMedia(
                        data = rawBytes,
                        mimeType = mimeType,
                        sessionId = sessionId,
                        originalFileName = fileName,
                    )
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to persist image attachment ${fileName}", e)
                    return null
                }
                // Resize only for the LLM payload — token-efficient and a
                // close-enough sketch of the picture for the model. Falls
                // back to raw bytes if the source is already small or the
                // decode/compress step fails.
                // [T-android-image-downscale-parity] The same function rebuilds
                // this copy from the saved original on reload (toLLMMessage), so
                // every turn sends the same ≤2000 px image, as iOS does.
                val downscaled = ImageBudget.downscaleForModel(rawBytes)
                val inferenceBytes = downscaled?.bytes ?: rawBytes

                // Mirror ORIGINAL bytes into the iSH uploads dir under a
                // unique safe name so agent shell tools see the full-res
                // image. Don't fail the send if this write fails —
                // image_url in the request still carries (resized) bytes;
                // the model just won't be able to ask the agent to re-read
                // the same file from shell.
                //
                // Done BEFORE ImagePart construction so the linuxPath is
                // attached to the part — request-level image budgeting
                // uses it to emit a re-fetchable text placeholder when
                // the cumulative payload would exceed the per-request cap.
                val safeName = uniqueUploadFileName(uploadsHostDir, fileName)
                val dest = java.io.File(uploadsHostDir, safeName)
                val uploadOk = try { dest.writeBytes(rawBytes); true } catch (e: Exception) {
                    Log.w(TAG, "uploads write failed for ${fileName}: ${e.message}")
                    false
                }
                val linuxPath = if (uploadOk) "/var/minis/attachments/uploads/$safeName" else null

                // [T-android-image-upload-format] Label the part with what
                // inferenceBytes ARE, not what the attachment was. downscaleForModel
                // re-encodes anything over 2000 px (a HEIC photo comes out JPEG),
                // and the old code kept "image/heic" on those JPEG bytes — which
                // DeepSeek rejects on the label alone. The provider boundary
                // re-derives the MIME too; this keeps the in-memory part honest
                // for every other consumer (Vision Group, model-use, audits).
                val inferenceMime = ImageBudget.sniffFormat(inferenceBytes).mimeType ?: mimeType
                return IngestedImage(
                    ref = ref,
                    imagePart = LLMMessage.ImagePart(inferenceBytes, inferenceMime, linuxPath = linuxPath),
                    modelNote = downscaled?.let { ImageBudget.downscaleNote(it, linuxPath) },
                    linuxPath = linuxPath,
                    mediaRefPartJson = ChatPartsJson.buildMediaRefPartJson(ref, linuxPath = linuxPath),
                )
    }

    fun addModelImage(
        parts: MutableList<AgentContentPart>,
        part: LLMMessage.ImagePart,
        path: String?,
        note: String?,
        visionPlaceholderFor: (String?) -> String?,
    ) = with(parts) {
        if (path != null) add(AgentContentPart.Text("[attached image: $path]"))
        add(AgentContentPart.ImageData(part.data, part.mimeType, linuxPath = path, noVisionPlaceholder = visionPlaceholderFor(path)))
        if (note != null) add(AgentContentPart.Text(note))
    }

    fun liveUserTurn(
        modelBody: String,
        imageParts: List<LLMMessage.ImagePart>,
        imageUploadPaths: List<String>,
        imageModelNotes: List<String?>,
        attachedFilesXml: String?,
        dbMessageId: String,
        visionPlaceholderFor: (String?) -> String?,
    ): LLMMessage {
            val userContentParts = mutableListOf<AgentContentPart>()
            if (modelBody.isNotEmpty()) userContentParts.add(AgentContentPart.Text(modelBody))
            imageParts.forEachIndexed { idx, part ->
                addModelImage(userContentParts, part, imageUploadPaths.getOrNull(idx), imageModelNotes.getOrNull(idx), visionPlaceholderFor)
            }
            attachedFilesXml?.let { userContentParts.add(AgentContentPart.Text(it)) }

            return LLMMessage(
                role = LLMMessage.Role.USER,
                content = modelBody,
                imageParts = imageParts,
                contentParts = userContentParts,
                dbMessageId = dbMessageId,
            )
    }

    /**
     * [T-ctx-builder] prepareUserAttachments, moved verbatim: each attachment →
     * MediaStore original + uploads copy + model image / <user-attached-files>
     * entry. The Android I/O is a parameter — [openStream] (production:
     * contentResolver.openInputStream(uri)), [filesDir], [clockMs], [fileUri]
     * (Uri.fromFile) — and the budget event + log run in [onBudgetMutated],
     * at the same point.
     */
    fun prepare(
        attachments: List<InputAttachment>,
        sessionId: String,
        filesDir: java.io.File,
        // [MINIS-OZEL 37070] Whose /var/minis/attachments the shell sees. Equal
        // to [sessionId] for an ordinary chat; a `project:<folderId>` key for a
        // chat inside a project. Kept separate from [sessionId] because the
        // latter also keys `media/<date>/<sessionId>/` (the delete path walks it
        // per chat), which must stay the real chat id.
        spaceKey: String = sessionId,
        mediaStore: com.openminis.app.data.storage.MediaStore,
        openStream: (InputAttachment) -> java.io.InputStream?,
        clockMs: () -> Long,
        onBudgetMutated: (ImageBudget.BudgetResult) -> Unit,
        fileUri: (java.io.File) -> Uri,
    ): PreparedAttachments {
        val imageParts = mutableListOf<LLMMessage.ImagePart>()
        val imageUris = mutableListOf<Uri>()
        val imageNames = mutableListOf<String>()
        val nonImageNames = mutableListOf<String>()
        val nonImageUris = mutableListOf<Uri>()
        // T150: separate buffers so the persisted mediaRefPartsJson is
        // image-first, matching the on-screen UserAttachmentList ordering
        // and `attachmentNames = imageNames + nonImageNames`. On restore,
        // `loadSessionMessages` walks parts_json in array order — keeping
        // the persisted order image-first means restoredAttachmentNames
        // and restoredAttachmentUris also come out image-first/non-image-suffix.
        val imageMediaRefPartsJson = mutableListOf<String>()
        val nonImageMediaRefPartsJson = mutableListOf<String>()
        val imageUploadPaths = mutableListOf<String>()
        // [T-android-image-downscale-parity] One entry per imageParts entry: the
        // "downscaled from W×H" note, or null when the image was sent as-is.
        val imageModelNotes = mutableListOf<String?>()
        // T132: also write the resized bytes into the space's shell-visible
        // attachments dir, which is bind-mounted at /var/minis/attachments/
        // inside the sandbox. This makes the same image accessible to the agent
        // via shell tools (read_image / cat / file) and matches the iOS
        // uploads-directory convention.
        // [MINIS-OZEL 37070] `spaceKey`, not `sessionId`: in a project chat the
        // shell's /var/minis/attachments IS the project's directory, so writing
        // under the chat id would put the file somewhere the agent cannot see.
        val uploadsHostDir = com.openminis.app.sandbox.FsSpace.subDir(
            filesDir,
            spaceKey,
            "attachments",
        ).let { java.io.File(it, "uploads") }.apply { mkdirs() }
        // Metadata captured per attachment for the <user-attached-files> XML.
        data class UploadMeta(val linuxPath: String, val size: Long, val modifiedIso: String)
        val metas = mutableListOf<UploadMeta>()
        val nowMs = clockMs()
        val isoFormatter = java.text.SimpleDateFormat(
            "yyyy-MM-dd'T'HH:mm:ss'Z'",
            java.util.Locale.US,
        ).apply { timeZone = java.util.TimeZone.getTimeZone("UTC") }
        val nowStr = isoFormatter.format(java.util.Date(nowMs))

        for (attachment in attachments) {
            if (attachment.isImage) {
                // T209: read the original image bytes once and reuse them
                // for storage + uploads dir; only the LLM inference payload
                // gets the resized copy. Pre-T209 the resized JPEG was used
                // for all three, so chat history fullscreen view and agent
                // shell tools (read_image / cat) saw a 1024px JPEG instead
                // of the user's original picture. Matches iOS canonical
                // (AIChatViewModel.swift L1595-1617).
                val rawBytes = try {
                    openStream(attachment)?.use { it.readBytes() }
                } catch (e: Exception) {
                    Log.w(TAG, "image read failed for ${attachment.fileName}: ${e.message}")
                    null
                } ?: continue
                val ingested = ChatAttachmentIngest.ingestImage(
                    rawBytes, attachment.mimeType, attachment.fileName, sessionId, mediaStore, uploadsHostDir,
                ) ?: continue
                val linuxPath = ingested.linuxPath
                if (linuxPath != null) {
                    imageUploadPaths.add(linuxPath)
                    metas.add(UploadMeta(linuxPath = linuxPath, size = rawBytes.size.toLong(), modifiedIso = nowStr))
                }
                imageParts.add(ingested.imagePart)
                imageModelNotes.add(ingested.modelNote)
                val savedFile = java.io.File(mediaStore.mediaBaseDir, ingested.ref.relativePath)
                imageUris.add(fileUri(savedFile))
                imageNames.add(attachment.fileName)
                imageMediaRefPartsJson.add(ingested.mediaRefPartJson)
                continue
            }

            // T150: non-image attachment — stream-copy to disk (no
            // resize), persist a mediaRef so the chip survives session
            // reload (T151), and put a copy in the iSH uploads dir so
            // the agent can `cat` it via shell tools. iOS parity: the
            // file content is NOT inlined into the LLM payload — it
            // only appears in <user-attached-files> XML metadata, the
            // model fetches content on demand.
            //
            // CRITICAL: we deliberately do NOT `readBytes()` the
            // attachment here. A 400MB APK shared in by the user would
            // OOM on a low-RAM device (heap growth limit ~500MB on
            // Pixel 4a); the file's not even going into the LLM
            // payload, so loading the full byte array is pointless.
            // Stream-copy to the uploads dest first, then hand that
            // file to MediaStore.saveMediaStreamed so a second
            // streaming pass produces the durable mediaRef.
            nonImageNames.add(attachment.fileName)
            val safeName = uniqueUploadFileName(uploadsHostDir, attachment.fileName)
            val dest = java.io.File(uploadsHostDir, safeName)
            val uploadOk = try {
                openStream(attachment)?.use { input ->
                    dest.outputStream().use { output -> input.copyTo(output) }
                } != null
            } catch (e: Exception) {
                Log.w(TAG, "non-image upload write failed for ${attachment.fileName}: ${e.message}")
                runCatching { dest.delete() }
                false
            }
            if (!uploadOk) continue

            val ref = try {
                dest.inputStream().use { input ->
                    mediaStore.saveMediaStreamed(
                        source = input,
                        mimeType = attachment.mimeType,
                        sessionId = sessionId,
                        originalFileName = attachment.fileName,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist non-image attachment ${attachment.fileName}", e)
                null
            }
            if (ref != null) {
                nonImageMediaRefPartsJson.add(ChatPartsJson.buildMediaRefPartJson(ref))
                nonImageUris.add(fileUri(java.io.File(mediaStore.mediaBaseDir, ref.relativePath)))
            }

            val linuxPath = "/var/minis/attachments/uploads/$safeName"
            metas.add(UploadMeta(linuxPath = linuxPath, size = dest.length(), modifiedIso = nowStr))
        }

        // T-imgsize: byte-level budget enforcement. The downscaleForModel pass
        // above caps *resolution* at 2000px but does nothing for the JPEG byte
        // size when the source is a 12-megapixel photo — Anthropic 413s once
        // cumulative inline image payload crosses ~30MB. ImageBudget walks
        // every image part, re-encodes oversize ones via the quality ladder,
        // and drops the tail when cumulative bytes would exceed 20MB. Result
        // is surfaced to the UI through _imageBudgetEvent so the Snackbar can
        // tell the user we touched their attachments.
        if (imageParts.isNotEmpty()) {
            val budgetResult = ImageBudget.applyMessageBudget(imageParts.map { it.data })
            // budgetResult.keptBytes.size <= imageParts.size; tail-drop the
            // parallel image-only lists symmetrically. Re-encoded bytes always
            // come out as JPEG so flip the mimeType on any part whose bytes
            // changed size (cheap proxy — never a false positive that hurts
            // semantics because the byte stream itself is the JPEG header).
            val newImageParts = budgetResult.keptBytes.mapIndexed { idx, kept ->
                val orig = imageParts[idx]
                if (kept === orig.data) orig
                else LLMMessage.ImagePart(kept, "image/jpeg", linuxPath = orig.linuxPath)
            }
            val newSize = newImageParts.size
            imageParts.clear()
            imageParts.addAll(newImageParts)
            while (imageUris.size > newSize) imageUris.removeAt(imageUris.size - 1)
            while (imageNames.size > newSize) imageNames.removeAt(imageNames.size - 1)
            while (imageMediaRefPartsJson.size > newSize) imageMediaRefPartsJson.removeAt(imageMediaRefPartsJson.size - 1)
            while (imageUploadPaths.size > newSize) imageUploadPaths.removeAt(imageUploadPaths.size - 1)
            while (imageModelNotes.size > newSize) imageModelNotes.removeAt(imageModelNotes.size - 1)
            if (budgetResult.mutated) {
                onBudgetMutated(budgetResult)
            }
        }

        // Build the <user-attached-files> XML block (iOS parity). One <file>
        // per attachment (image and non-image) that successfully landed in
        // the iSH uploads dir — gives the model a metadata-only inventory
        // it can resolve via shell tools when content is needed.
        val xml = if (metas.isEmpty()) null else buildString {
            append("<user-attached-files>\n")
            for (m in metas) {
                val urlPath = m.linuxPath.removePrefix("/var/minis/")
                append("  <file path=\"")
                append(m.linuxPath)
                append("\" url=\"minis://")
                append(urlPath)
                append("\" size=\"")
                append(m.size)
                append("\" modified=\"")
                append(m.modifiedIso)
                append("\" />\n")
            }
            append("</user-attached-files>")
        }

        // Order matches UserAttachmentList convention: images first, then files.
        return PreparedAttachments(
            imageParts = imageParts,
            imageUris = imageUris,
            attachmentNames = imageNames + nonImageNames,
            mediaRefPartsJson = imageMediaRefPartsJson + nonImageMediaRefPartsJson,
            imageUploadPaths = imageUploadPaths,
            imageModelNotes = imageModelNotes,
            attachedFilesXml = xml,
            nonImageUris = nonImageUris,
        )
    }

    /**
     * [T-ctx-builder] buildPastedParts, moved verbatim: each `[Pasted#N]` in
     * [text] written to its own text/plain media file. [buffer] stands for
     * the composer's paste buffer (read where the old code read it) and
     * [fileUri] for Uri.fromFile.
     */
    fun pastedParts(
        text: String,
        buffer: () -> List<PastedText>,
        sessionId: String,
        mediaStore: com.openminis.app.data.storage.MediaStore,
        fileUri: (java.io.File) -> Uri,
    ): PastedParts? {
        val (chunks, consumed) = splitPastePlaceholders(text, buffer())
        if (consumed.isEmpty()) return null
        val byId = buffer().associateBy { it.id }

        val parts = mutableListOf<String>()
        val model = StringBuilder()
        val names = mutableListOf<String>()
        val uris = mutableListOf<Uri>()
        for (chunk in chunks) {
            when (chunk) {
                is PasteChunk.Text -> {
                    parts.add("""{"type":"text","value":${ChatPartsJson.escapeJson(chunk.value)}}""")
                    model.append(chunk.value)
                }
                is PasteChunk.Pasted -> {
                    val entry = byId[chunk.id] ?: continue
                    val ref = try {
                        mediaStore.saveMedia(
                            data = entry.text.toByteArray(Charsets.UTF_8),
                            mimeType = PastedMedia.MIME,
                            sessionId = sessionId,
                            originalFileName = PastedMedia.fileNameFor(chunk.id),
                        )
                    } catch (e: Exception) {
                        // Disk full / unwritable: fall back to inlining this one
                        // block as text. The message is then shaped like the old
                        // behaviour — big, but complete. Losing the paste
                        // silently would be far worse than a heavy bubble.
                        AppLogger.warning(
                            TAG,
                            "[Paste] saveMedia failed for #${chunk.id}, inlining: ${e.message}",
                        )
                        parts.add("""{"type":"text","value":${ChatPartsJson.escapeJson(entry.text)}}""")
                        model.append(entry.text)
                        continue
                    }
                    parts.add(ChatPartsJson.buildMediaRefPartJson(ref))
                    model.append(entry.text)
                    names.add(ref.originalFileName ?: PastedMedia.fileNameFor(chunk.id))
                    uris.add(fileUri(java.io.File(mediaStore.mediaBaseDir, ref.relativePath)))
                }
            }
        }
        AppLogger.info(
            TAG,
            "[Paste] ${consumed.size} placeholder(s) -> mediaRef: " +
                "${text.length} chars in bubble, ${model.length} chars to model",
        )
        return PastedParts(parts, model.toString(), names, uris, consumed)
    }

    /** A queued batch's model parts (texts, then images, then the XML) and its joined text. */
    class QueuedTurn(val parts: MutableList<AgentContentPart>, val text: String)

    /**
     * [T-ctx-builder] The combined user turn of a queued batch, moved from
     * injectQueuedPromptsAsNewTurn / drainQueuedPrompts (identical in both):
     * one text part per non-empty prompt, joined with blank lines for the
     * persisted text, then every image via [addModelImage], then the XML.
     */
    fun queuedTurn(texts: List<String>, prepared: PreparedAttachments, visionPlaceholderFor: (String?) -> String?): QueuedTurn {
        val combinedParts = mutableListOf<AgentContentPart>()
        val combinedText = StringBuilder()
        for (text in texts) {
            if (text.isNotEmpty()) {
                if (combinedText.isNotEmpty()) combinedText.append("\n\n")
                combinedText.append(text)
                combinedParts.add(AgentContentPart.Text(text))
            }
        }
        prepared.imageParts.forEachIndexed { idx, part ->
            addModelImage(combinedParts, part, prepared.imageUploadPaths.getOrNull(idx), prepared.imageModelNotes.getOrNull(idx), visionPlaceholderFor)
        }
        prepared.attachedFilesXml?.let { combinedParts.add(AgentContentPart.Text(it)) }
        return QueuedTurn(combinedParts, combinedText.toString())
    }

    /**
     * [T-ctx-builder] The history message of a queued batch, moved from both
     * queue paths. [interruptReminder] is the mid-loop note (null when draining
     * or for a scheduled insert); [dbMessageId] is null on the drain path, as
     * before.
     */
    fun queuedHistoryMessage(
        userText: String,
        pastedModelText: String?,
        imageParts: List<LLMMessage.ImagePart>,
        combinedParts: List<AgentContentPart>,
        interruptReminder: String?,
        dbMessageId: String?,
    ): LLMMessage {
        val body = pastedModelText?.let { modelText ->
                    // Replace the whole LEADING RUN of text parts with the one
                    // expanded body, then keep everything after it.
                    //
                    // Not "index 0": each queued prompt contributes its own text
                    // part, and combinedText joined them with blank lines —
                    // modelText is the expansion of that join, so it stands
                    // for all of them. The image and <user-attached-files> parts
                    // that follow must survive untouched.
                    val bodyCount = combinedParts.takeWhile { it is AgentContentPart.Text }.size
                    listOf(AgentContentPart.Text(modelText)) + combinedParts.drop(bodyCount)
        } ?: combinedParts
        return LLMMessage(
                role = LLMMessage.Role.USER,
                // Expanded for the model; the persisted row above stays small.
                content = pastedModelText ?: userText,
                imageParts = imageParts,
                contentParts = if (interruptReminder == null) body else body + AgentContentPart.Text(interruptReminder),
                dbMessageId = dbMessageId,
            )
    }
}
