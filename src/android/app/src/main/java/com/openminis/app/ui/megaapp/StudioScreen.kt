package com.openminis.app.ui.megaapp

import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.openminis.app.ui.components.DocumentEditorField
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_STUDIO_DOCUMENT_BYTES = 1_048_576

private val EDITABLE_SOURCE_EXTENSIONS = setOf(
    "kt", "kts", "java", "xml", "json", "md", "txt", "html", "htm",
    "css", "js", "mjs", "ts", "tsx", "jsx", "py", "sh", "bash",
    "toml", "yaml", "yml", "properties", "gradle", "sql", "c", "h",
    "cpp", "hpp", "go", "rs", "dart", "ini", "conf", "env",
)

private fun readStudioText(uri: Uri, context: android.content.Context): String {
    val bytes = ByteArrayOutputStream()
    context.contentResolver.openInputStream(uri)?.use { input ->
        val buffer = ByteArray(8 * 1024)
        var total = 0
        while (true) {
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            require(total <= MAX_STUDIO_DOCUMENT_BYTES) {
                "Dosya 1 MB sınırını aşıyor. Büyük dosyalar için terminal/editör kullan."
            }
            bytes.write(buffer, 0, count)
        }
    } ?: error("Dosya okunamadı.")
    val data = bytes.toByteArray()
    require(data.none { it == 0.toByte() }) { "Bu dosya metin dosyası gibi görünmüyor." }
    return String(data, StandardCharsets.UTF_8)
}

private fun studioDisplayName(uri: Uri, context: android.content.Context): String {
    val name = context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }
    return name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Dosya"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(onBack: () -> Unit, onOpenLinuxFiles: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }

    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    var document by remember { mutableStateOf("") }
    var originalDocument by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }

    val openDocument = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                loading = true
                try {
                    val loaded = withContext(Dispatchers.IO) {
                        val name = studioDisplayName(uri, context)
                        val extension = name.substringAfterLast('.', "").lowercase()
                        val mime = context.contentResolver.getType(uri).orEmpty()
                        require(extension in EDITABLE_SOURCE_EXTENSIONS || mime.startsWith("text/") ||
                            mime in setOf("application/json", "application/xml", "application/javascript")) {
                            "Desteklenmeyen dosya türü. Metin/kod dosyası seç."
                        }
                        name to readStudioText(uri, context)
                    }
                    selectedUri = uri
                    fileName = loaded.first
                    document = loaded.second
                    originalDocument = loaded.second
                    runCatching {
                        context.contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                        )
                    }
                    snackbar.showSnackbar("Dosya açıldı.")
                } catch (error: Exception) {
                    snackbar.showSnackbar("Açılamadı: ${error.message ?: "bilinmeyen hata"}")
                } finally {
                    loading = false
                }
            }
        }
    }

    fun saveDocument() {
        val uri = selectedUri ?: return
        val snapshot = document
        scope.launch {
            saving = true
            try {
                withContext(Dispatchers.IO) {
                    val output = context.contentResolver.openOutputStream(uri, "wt")
                        ?: error("Dosya yazma akışı açılamadı.")
                    output.bufferedWriter(StandardCharsets.UTF_8).use { writer ->
                        writer.write(snapshot)
                    }
                }
                originalDocument = snapshot
                snackbar.showSnackbar("Dosya kaydedildi.")
            } catch (error: Exception) {
                snackbar.showSnackbar("Kaydedilemedi: ${error.message ?: "bilinmeyen hata"}")
            } finally {
                saving = false
            }
        }
    }

    val hasChanges = selectedUri != null && document != originalDocument

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Studio · Kod editörü")
                        Text(
                            fileName ?: "Henüz dosya açılmadı",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = { TextButton(onClick = onBack) { Text("Geri") } },
                actions = {
                    TextButton(
                        onClick = ::saveDocument,
                        enabled = hasChanges && !saving && !loading,
                    ) {
                        if (saving) CircularProgressIndicator()
                        else Text("Kaydet")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { insets ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(insets)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = { openDocument.launch(arrayOf("*/*")) },
                    enabled = !loading && !saving,
                ) {
                    Text("Cihazdan dosya aç")
                }
                OutlinedButton(
                    onClick = onOpenLinuxFiles,
                    enabled = !loading && !saving,
                ) {
                    Text("Linux dosyaları")
                }
                Button(
                    onClick = ::saveDocument,
                    enabled = hasChanges && !saving && !loading,
                ) {
                    Text(if (saving) "Kaydediliyor…" else "Değişiklikleri kaydet")
                }
            }
            Text(
                "Cihazdan açtığın metin/kod dosyaları Android dosya sağlayıcısına kaydedilir. Linux dosyaları " +
                    "uygulamanın PRoot dosya yöneticisinde açılır; burada düzenleyip kaydedebilirsin. " +
                    "Kod çalıştırma, web önizleme ve APK derleme henüz bağlı değildir.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (loading) {
                CircularProgressIndicator()
            } else if (selectedUri == null) {
                Text(
                    "Başlamak için Dosya aç'a dokun. Kotlin, Java, XML, JSON, HTML, CSS, JavaScript, Python, " +
                        "Shell ve diğer metin tabanlı kaynak dosyaları desteklenir. Dosya başına sınır 1 MB.",
                    style = MaterialTheme.typography.bodyMedium,
                )
            } else {
                Text(
                    if (hasChanges) "Kaydedilmemiş değişiklikler" else "Dosya güncel",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (hasChanges) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            DocumentEditorField(
                value = document,
                onValueChange = { document = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                placeholder = "Kaynak kod burada görüntülenir…",
                outlined = true,
                ownScroll = true,
            )
        }
    }
}
