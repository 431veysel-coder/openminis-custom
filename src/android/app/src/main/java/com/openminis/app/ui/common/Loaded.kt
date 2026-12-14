package com.openminis.app.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * [2026-12-14] **Composition içinde disk okumayı yasaklayan yardımcı.**
 *
 * ## Ölçülen arıza
 *
 * Kullanıcı: *"bazı bölümler açılınca uygulamayı otomatik kapatıyor."*
 * Logcat'te `FATAL EXCEPTION` **yok** — yani çökme değil, **ANR**:
 * ekran açılırken ana thread'de disk okunuyor ve süre 5 sn'yi aşıyor.
 *
 * Ölçüldü — composition gövdesinde disk okuyan 6 yer:
 *
 * | Ekran | Çağrı |
 * |---|---|
 * | `ControlPanelScreen` | `JobCloseObserver.read` · `DeviceResourceSnapshot.read` |
 * | `ReadyTeamsScreen` | `JobCloseObserver.read` (her `generation` değişiminde) |
 * | `TeamsScreen` | `TeamStore.list` |
 * | `RunningTeamsScreen` | `TeamStore.list` · `DeviceResourceSnapshot.read` |
 *
 * `JobCloseObserver.read` bir **jsonl** dosyasını baştan sona okuyor. İş sayısı
 * arttıkça süre de artıyor — yani arıza **zamanla** ortaya çıkıyor, ilk gün
 * görünmüyor. En sinsi sınıf: yeni kullanıcıda çalışır, bir hafta sonra kapanır.
 *
 * ## Çözüm
 *
 * `Composable` içinde disk **okunmaz**. Okuma `Dispatchers.IO`'da, `LaunchedEffect`
 * içinde yapılır; bitene kadar ekran **iskelet** gösterir.
 *
 * İskelet "boş" değil: `Loading` durumu ayrı bir durumdur. "Veri yok" ile
 * "henüz gelmedi" aynı ekranda aynı görünmemeli — kullanıcının ikinci şikâyeti
 * tam buydu (*"sadece yazı olarak görünüyor, arka planında hiçbir veri yok"*).
 */
sealed interface Loaded<out T> {
    /** Yükleniyor — veri hakkında henüz bir şey söylenemez. */
    data object Loading : Loaded<Nothing>

    /** Yüklendi; içerik boş olabilir (bu artık **ölçülmüş** bir boşluktur). */
    data class Ready<T>(val value: T) : Loaded<T>

    /** Okuma başarısız — sebep **yazılır**, yutulmaz. */
    data class Failed(val reason: String) : Loaded<Nothing>
}

/**
 * Diskte okuyan bir bloğu arka planda çalıştırır.
 *
 * @param key değişince yeniden yüklenir (ör. `generationSayaci`)
 * @return `Loading` → `Ready`/`Failed`. ASLA `null` dönmez: "yükleniyor" ile
 *   "yok" ayrımı kaybolmasın.
 */
@Composable
fun <T> rememberIo(key: Any? = Unit, load: () -> T): Loaded<T> {
    var durum by remember(key) { mutableStateOf<Loaded<T>>(Loaded.Loading) }
    LaunchedEffect(key) {
        durum = try {
            Loaded.Ready(withContext(Dispatchers.IO) { load() })
        } catch (t: Throwable) {
            // Yutma yok: sebep ekranda görünür. Sessiz varsayılan, kullanıcının
            // "veri yok" sanmasına yol açar — bu turun şikâyeti.
            Loaded.Failed(t.message ?: t::class.simpleName ?: "bilinmeyen hata")
        }
    }
    return durum
}

/** Yüklenmiş değeri kolay okumak için: hazır değilse `null`. */
fun <T> Loaded<T>.valueOrNull(): T? = (this as? Loaded.Ready)?.value

/** Ekranda tek satıra sığan durum metni — iskelet ve hata için ortak. */
fun <T> Loaded<T>.statusLine(yukleniyor: String = "yükleniyor…"): String? = when (this) {
    is Loaded.Loading -> yukleniyor
    is Loaded.Failed -> "okunamadı: $reason"
    is Loaded.Ready -> null
}
