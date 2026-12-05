package com.openminis.app.ui.editor

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.openminis.app.R
import com.openminis.app.logging.AppLogger
import com.openminis.app.ui.components.MinisAlertDialog
import com.openminis.app.ui.settings.SettingsScaffold
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [urun-v2 · 10] Kod editörü.
 *
 * Kapsam bilerek dar: aç, düzenle, kaydet. Sözdizimi renklendirme, arama,
 * katlama yok — bunların her biri ayrı bir gün ve bu ekranın bugünkü değeri
 * "dosyayı telefonda düzeltebilmek".
 *
 * Üç somut kayıp kapısı:
 *  - Kaydedilmemiş değişiklik varken geri: onay ister ([BackHandler]).
 *  - 2 MB üstü dosya **açılmaz**, boş ekran gösterilmez: neden yazılır.
 *  - Yazma hatası (salt-okunur bağlama, disk dolu) kullanıcıya söylenir;
 *    eskiden `File.writeText` istisnası yutulup "kaydedildi" denebilirdi.
 */
@Composable
fun CodeEditorScreen(path: String, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var buffer by remember(path) { mutableStateOf<EditorBuffer?>(null) }
    var loadError by remember(path) { mutableStateOf<String?>(null) }
    var saveError by remember(path) { mutableStateOf<String?>(null) }
    var saving by remember(path) { mutableStateOf(false) }
    var confirmLeave by remember { mutableStateOf(false) }
    var text by remember(path) { mutableStateOf("") }

    LaunchedEffect(path) {
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                when {
                    !file.exists() -> Result.failure(IllegalStateException("missing"))
                    file.length() > EditorBuffer.MAX_EDIT_BYTES -> Result.failure(IllegalStateException("too_big"))
                    else -> {
                        val raw = file.readText()
                        val (body, eol) = EditorBuffer.detect(raw)
                        Result.success(EditorBuffer(path, body, eol))
                    }
                }
            }.getOrElse { Result.failure(it) }
        }
        result.fold(
            onSuccess = { buffer = it; text = it.text },
            onFailure = { loadError = it.message ?: "error" },
        )
    }

    val dirty = buffer?.dirty == true

    BackHandler(enabled = dirty) { confirmLeave = true }

    SettingsScaffold(
        title = File(path).name,
        onBack = { if (dirty) confirmLeave = true else onBack() },
        actions = {
            TextButton(
                enabled = buffer != null && dirty && !saving,
                onClick = {
                    val b = buffer ?: return@TextButton
                    saving = true
                    scope.launch {
                        val error = withContext(Dispatchers.IO) {
                            runCatching {
                                val target = File(path)
                                // Atomik yazma: yarım dosya bırakmadan değiştir.
                                val tmp = File(target.parentFile, "${target.name}.editing")
                                tmp.writeText(EditorBuffer.toDisk(b.text, b.eol))
                                if (!tmp.renameTo(target)) {
                                    tmp.delete()
                                    error("rename_failed")
                                }
                            }.exceptionOrNull()?.let { it.message ?: "error" }
                        }
                        saving = false
                        if (error == null) {
                            b.markSaved()
                            saveError = null
                            AppLogger.info("CodeEditor", "saved ${File(path).name} (${b.text.length} chars)")
                        } else {
                            saveError = error
                        }
                    }
                },
            ) {
                Text(
                    if (saving) stringResource(R.string.editor_saving) else stringResource(R.string.editor_save),
                )
            }
        },
    ) {
        when {
            loadError == "missing" -> CenteredNote(stringResource(R.string.editor_missing))
            loadError == "too_big" -> CenteredNote(stringResource(R.string.editor_too_big))
            loadError != null -> CenteredNote(stringResource(R.string.editor_load_failed, loadError.orEmpty()))
            buffer == null -> CenteredNote(stringResource(R.string.editor_loading))
            else -> {
                saveError?.let { CenteredNote(stringResource(R.string.editor_save_failed, it)) }
                EditorBody(
                    text = text,
                    onTextChange = { next ->
                        text = next
                        buffer?.setText(next)
                    },
                )
            }
        }
    }

    if (confirmLeave) {
        MinisAlertDialog(
            onDismissRequest = { confirmLeave = false },
            title = stringResource(R.string.editor_leave_title),
            text = stringResource(R.string.editor_leave_body),
            confirmText = stringResource(R.string.editor_leave_confirm),
            dismissText = stringResource(R.string.editor_leave_stay),
            onConfirm = {
                confirmLeave = false
                onBack()
            },
            onDismiss = { confirmLeave = false },
        )
    }
}

@Composable
private fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun EditorBody(text: String, onTextChange: (String) -> Unit) {
    val scroll = rememberScrollState()
    val lineCount = remember(text) { text.count { it == '\n' } + 1 }
    Row(Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f))
                .padding(horizontal = 6.dp, vertical = 8.dp)
                .verticalScroll(scroll)
                .padding(end = 2.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(0.dp),
        ) {
            // Satır numarası metnin satır sayısıyla birebir; yumuşak sarma
            // açık olduğu için görsel satır ile mantıksal satır ayrışabilir —
            // numara mantıksal satırı gösterir, bu bilinçli.
            repeat(lineCount) { index ->
                Text(
                    text = "${index + 1}",
                    style = MONO_STYLE,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f),
                )
            }
        }
        BasicTextField(
            value = text,
            onValueChange = onTextChange,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(8.dp)
                .verticalScroll(scroll),
            textStyle = MONO_STYLE.copy(color = MaterialTheme.colorScheme.onSurface),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        )
    }
}

private val MONO_STYLE = TextStyle(fontFamily = FontFamily.Monospace, fontSize = 13.sp, lineHeight = 19.sp)
