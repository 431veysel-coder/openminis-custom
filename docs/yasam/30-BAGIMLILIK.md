<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Bağımlılık haritası

## Dış bağımlılıklar (`src/android/app/build.gradle.kts`)

46 bildirim, 46 ayrı bağımlılık.

| Grup | Koordinat |
|---|---|
| `androidx.activity` | `androidx.activity:activity-compose:1.9.3` |
| `androidx.browser` | `androidx.browser:browser:1.8.0` |
| `androidx.compose.material` | `androidx.compose.material:material-icons-extended:(sürüm katalogdan)` |
| `androidx.compose.material3` | `androidx.compose.material3:material3-window-size-class:(sürüm katalogdan)` |
| `androidx.compose.material3` | `androidx.compose.material3:material3:(sürüm katalogdan)` |
| `androidx.compose.material3.adaptive` | `androidx.compose.material3.adaptive:adaptive-layout:1.2.0` |
| `androidx.compose.material3.adaptive` | `androidx.compose.material3.adaptive:adaptive-navigation:1.2.0` |
| `androidx.compose.material3.adaptive` | `androidx.compose.material3.adaptive:adaptive:1.2.0` |
| `androidx.compose.ui` | `androidx.compose.ui:ui-tooling-preview:(sürüm katalogdan)` |
| `androidx.compose.ui` | `androidx.compose.ui:ui-tooling:(sürüm katalogdan)` |
| `androidx.compose.ui` | `androidx.compose.ui:ui:(sürüm katalogdan)` |
| `androidx.core` | `androidx.core:core-ktx:1.15.0` |
| `androidx.datastore` | `androidx.datastore:datastore-preferences:1.1.1` |
| `androidx.exifinterface` | `androidx.exifinterface:exifinterface:1.3.7` |
| `androidx.lifecycle` | `androidx.lifecycle:lifecycle-process:2.8.7` |
| `androidx.lifecycle` | `androidx.lifecycle:lifecycle-runtime-ktx:2.8.7` |
| `androidx.lifecycle` | `androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7` |
| `androidx.navigation` | `androidx.navigation:navigation-compose:2.8.5` |
| `androidx.profileinstaller` | `androidx.profileinstaller:profileinstaller:1.4.0` |
| `androidx.room` | `androidx.room:room-compiler:2.6.1` |
| `androidx.room` | `androidx.room:room-ktx:2.6.1` |
| `androidx.room` | `androidx.room:room-runtime:2.6.1` |
| `androidx.room` | `androidx.room:room-testing:2.6.1` |
| `androidx.security` | `androidx.security:security-crypto:1.1.0-alpha06` |
| `androidx.test` | `androidx.test:rules:1.6.1` |
| `androidx.test` | `androidx.test:runner:1.6.2` |
| `androidx.test.ext` | `androidx.test.ext:junit:1.2.1` |
| `androidx.webkit` | `androidx.webkit:webkit:1.12.1` |
| `ch.acra` | `ch.acra:acra-core:5.12.0` |
| `com.github.helloooideeeeea` | `com.github.helloooideeeeea:RealTimeCutVADLibraryForAndroid:1.0.5@aar` |
| `com.mikepenz` | `com.mikepenz:multiplatform-markdown-renderer-android:0.33.0` |
| `com.mikepenz` | `com.mikepenz:multiplatform-markdown-renderer-m3-android:0.33.0` |
| `com.squareup.okhttp3` | `com.squareup.okhttp3:mockwebserver:4.12.0` |
| `com.squareup.okhttp3` | `com.squareup.okhttp3:okhttp-sse:4.12.0` |
| `com.squareup.okhttp3` | `com.squareup.okhttp3:okhttp:4.12.0` |
| `dev.rikka.shizuku` | `dev.rikka.shizuku:api:13.1.5` |
| `dev.rikka.shizuku` | `dev.rikka.shizuku:provider:13.1.5` |
| `io.coil-kt` | `io.coil-kt:coil-compose:2.7.0` |
| `junit` | `junit:junit:4.13.2` |
| `org.jetbrains.kotlinx` | `org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0` |
| `org.jetbrains.kotlinx` | `org.jetbrains.kotlinx:kotlinx-coroutines-test:1.9.0` |
| `org.jetbrains.kotlinx` | `org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3` |
| `org.json` | `org.json:json:20231013` |
| `org.robolectric` | `org.robolectric:robolectric:4.17` |
| `org.xerial` | `org.xerial:sqlite-jdbc:3.41.2.2` |
| `sh.calvin.reorderable` | `sh.calvin.reorderable:reorderable:2.4.0` |

## İç bağımlılık — en çok kim okunuyor

Her satır: *bu paketi kaç `import` satırı hedefliyor.* Yüksek sayı, değişikliğin geniş yankı yapacağı anlamına gelir.

| Paket | Onu import eden satır |
|---|---|
| `data` | 788 |
| `logging` | 202 |
| `agent` | 164 |
| `provider` | 81 |
| `sandbox` | 69 |
| `ui` | 51 |
| `tools` | 43 |
| `policy` | 42 |
| `network` | 41 |
| `offload` | 39 |
| `backup` | 39 |
| `quota` | 39 |
| `scheduled` | 36 |
| `browser` | 29 |
| `speech` | 22 |

## En ağır bağlar (ilk 20)

| Kaynak → hedef | Import |
|---|---|
| `ui` → `data` | 431 |
| `ui` → `agent` | 116 |
| `provider` → `data` | 79 |
| `agent` → `data` | 73 |
| `ui` → `logging` | 50 |
| `ui` → `provider` | 49 |
| `tools` → `data` | 45 |
| `ui` → `tools` | 41 |
| `ui` → `quota` | 39 |
| `ozel` → `policy` | 34 |
| `config` → `data` | 31 |
| `ui` → `sandbox` | 30 |
| `ui` → `scheduled` | 28 |
| `ui` → `backup` | 26 |
| `backup` → `data` | 25 |
| `debug` → `data` | 24 |
| `MinisApp.kt` → `sandbox` | 23 |
| `sandbox` → `logging` | 20 |
| `ui` → `offload` | 20 |
| `agent` → `logging` | 19 |

## Bağımsızlık

Kimsenin import etmediği paketler (yaprak, 5): `city`, `plan`, `providers`, `share`, `webapp`

> Yaprak olmak kötü değil: `ui` ve `MainActivity` gibi giriş katmanları doğal olarak yapraktır. Ama `data/` gibi bir çekirdek yapraksa kimse onu kullanmıyor demektir.
