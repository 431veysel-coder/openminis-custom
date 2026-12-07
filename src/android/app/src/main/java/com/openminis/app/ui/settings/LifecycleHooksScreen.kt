package com.openminis.app.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.openminis.app.R
import com.openminis.app.data.LifecycleHooks
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * [2026-12-06 · g67] **Açılış/kapanış betiği ekranı.**
 *
 * Kurallar [LifecycleHooks]'ta; ekran yalnız yazar/okur ve **test eder**.
 * "Test" düğmesi olmadan bu ekran tehlikeli olurdu: kullanıcı komutu yazar,
 * uygulamayı kapatır, hiçbir şey olmaz ve nedenini bilmez. Test, komutu
 * **şimdi** koşturur ve çıktıyı gösterir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LifecycleHooksScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var startHook by remember { mutableStateOf(LifecycleHooks.start(context)) }
    var stopHook by remember { mutableStateOf(LifecycleHooks.stop(context)) }
    var startCmd by remember { mutableStateOf(startHook.command) }
    var stopCmd by remember { mutableStateOf(stopHook.command) }
    var output by remember { mutableStateOf<String?>(null) }

    fun runNow(key: String) {
        scope.launch {
            val hook = if (key == "start") startHook.copy(command = startCmd) else stopHook.copy(command = stopCmd)
            val (code, text) = withContext(Dispatchers.IO) { LifecycleHooks.run(context, key, hook) }
            output = "çıkış $code\n$text"
            if (key == "start") startHook = LifecycleHooks.start(context) else stopHook = LifecycleHooks.stop(context)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.hooks_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_back))
                    }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
        ) {
            Text(stringResource(R.string.hooks_intro), style = MaterialTheme.typography.bodySmall)
            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            HookBlock(
                title = stringResource(R.string.hooks_start_title),
                enabled = startHook.enabled,
                onEnabled = {
                    startHook = startHook.copy(enabled = it)
                    LifecycleHooks.save(context, "start", it, startCmd)
                },
                command = startCmd,
                onCommand = { startCmd = it },
                last = startHook.lastExit?.let { e -> "son çıkış: $e" } ?: stringResource(R.string.hooks_never),
                onTest = {
                    LifecycleHooks.save(context, "start", true, startCmd)
                    startHook = startHook.copy(enabled = true, command = startCmd)
                    runNow("start")
                },
                onSave = { LifecycleHooks.save(context, "start", startHook.enabled, startCmd) },
            )

            HorizontalDivider(Modifier.padding(vertical = 12.dp))

            HookBlock(
                title = stringResource(R.string.hooks_stop_title),
                enabled = stopHook.enabled,
                onEnabled = {
                    stopHook = stopHook.copy(enabled = it)
                    LifecycleHooks.save(context, "stop", it, stopCmd)
                },
                command = stopCmd,
                onCommand = { stopCmd = it },
                last = stopHook.lastExit?.let { e -> "son çıkış: $e" } ?: stringResource(R.string.hooks_never),
                onTest = {
                    LifecycleHooks.save(context, "stop", true, stopCmd)
                    stopHook = stopHook.copy(enabled = true, command = stopCmd)
                    runNow("stop")
                },
                onSave = { LifecycleHooks.save(context, "stop", stopHook.enabled, stopCmd) },
            )
            Text(
                stringResource(R.string.hooks_stop_caveat),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )

            output?.let {
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Text(stringResource(R.string.hooks_output), style = MaterialTheme.typography.titleSmall)
                Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

@Composable
private fun HookBlock(
    title: String,
    enabled: Boolean,
    onEnabled: (Boolean) -> Unit,
    command: String,
    onCommand: (String) -> Unit,
    last: String,
    onTest: () -> Unit,
    onSave: () -> Unit,
) {
    Text(title, style = MaterialTheme.typography.titleMedium)
    Switch(checked = enabled, onCheckedChange = onEnabled)
    OutlinedTextField(
        value = command,
        onValueChange = onCommand,
        label = { Text(stringResource(R.string.hooks_command)) },
        modifier = Modifier.fillMaxWidth(),
    )
    Text(last, style = MaterialTheme.typography.bodySmall)
    TextButton(onClick = onSave) { Text(stringResource(R.string.common_save)) }
    TextButton(onClick = onTest) { Text(stringResource(R.string.hooks_test)) }
}
