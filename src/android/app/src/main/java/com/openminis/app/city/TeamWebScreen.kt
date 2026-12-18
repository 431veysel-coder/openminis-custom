// ============================================================================
//  OpenMinis City — Ekip web köprüsü (TEAMS_WEB)
//  Ekip bölümünün web siteleri (alan siteleri · canlı diyagram · simülasyon ·
//  sanal ofis) cihaz içi yerel sunucuda (127.0.0.1:8810) çalışır. Bu ekran
//  onu uygulama içinde WebView ile açar; sunucu kapalıysa ne yapılacağını
//  söyler ve "tekrar dene" verir.
//  Ağ izni: cleartext 127.0.0.1 için network_security_config zaten açık.
// ============================================================================
package com.openminis.app.city

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.openminis.app.R

/** Yerel sunucu adresi. Sunucu `istasyon-sistem/basla.sh` ile açılır. */
const val TEAM_WEB_BASE = "http://127.0.0.1:8810"

@SuppressLint("SetJavaScriptEnabled")
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TeamWebScreen(onBack: () -> Unit, baseUrl: String = TEAM_WEB_BASE) {
    val context = LocalContext.current
    var yukleniyor by remember { mutableStateOf(true) }
    var hata by remember { mutableStateOf<String?>(null) }
    var anahtar by remember { mutableStateOf(0) }
    var baslatiliyor by remember { mutableStateOf(false) }
    var sunucuNotu by remember { mutableStateOf<String?>(null) }
    val kapsam = rememberCoroutineScope()

    val webView = remember(anahtar) {
        WebView(context.applicationContext).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    yukleniyor = true
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    yukleniyor = false
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?,
                ) {
                    // Yalnız ana sayfa hatası ekranı değiştirir; alt kaynak hataları yutulur.
                    if (request?.isForMainFrame == true) {
                        hata = error?.description?.toString() ?: "bağlanamadı"
                        yukleniyor = false
                    }
                }
            }
            loadUrl(baseUrl)
        }
    }

    DisposableEffect(webView) {
        onDispose { webView.destroy() }
    }

    androidx.compose.material3.Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text(stringResource(R.string.city_web_title), fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    androidx.compose.material3.TextButton(onClick = onBack) {
                        Text(stringResource(R.string.common_back), fontSize = 14.sp)
                    }
                },
                actions = {
                    androidx.compose.material3.TextButton(onClick = { webView.reload() }) {
                        Text(stringResource(R.string.city_web_reload), fontSize = 14.sp)
                    }
                },
            )
        },
    ) { pad ->
        Column(modifier = Modifier.fillMaxSize().padding(pad)) {
            if (hata != null) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.city_web_offline),
                        fontWeight = FontWeight.SemiBold,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = hata ?: "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = baseUrl,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(16.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = {
                            hata = null
                            yukleniyor = true
                            anahtar += 1
                        }) { Text(stringResource(R.string.city_web_retry)) }
                        // Yerel sunucuyu PRoot kabuğundan başlatmayı dene.
                        // Sunucu zaten açıksa bir şey yapmaz (basla.sh idempotent).
                        Button(
                            enabled = !baslatiliyor,
                            onClick = {
                                baslatiliyor = true
                                sunucuNotu = null
                                kapsam.launch {
                                    try {
                                        if (!com.openminis.app.sandbox.PRootKernel.isBooted) {
                                            com.openminis.app.sandbox.PRootKernel.boot(context)
                                        }
                                        val sonuc = com.openminis.app.sandbox.ShellExecutor.execute(
                                            context = context,
                                            command = "sh /var/minis/shared/istasyon-sistem/basla.sh",
                                            timeout = 90_000L,
                                        )
                                        sunucuNotu = sonuc.output.trim().takeLast(200)
                                        if (sonuc.exitCode == 0) {
                                            hata = null
                                            yukleniyor = true
                                            webView.loadUrl(baseUrl)
                                        }
                                    } catch (e: Exception) {
                                        sunucuNotu = e.message ?: "başlatılamadı"
                                    } finally {
                                        baslatiliyor = false
                                    }
                                }
                            },
                        ) { Text(stringResource(R.string.city_web_start)) }
                    }
                    if (sunucuNotu != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = sunucuNotu ?: "",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                return@Column
            }
            if (yukleniyor) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(8.dp),
                    horizontalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
            AndroidView(
                factory = { webView },
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}
