<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Mimari — katmanlar, yön, veri akışı

## Giriş noktaları

| Tür | Sınıf | Dosya |
|---|---|---|
| Uygulama | `MinisApp` | `MinisApp.kt` |
| Etkinlik | `MainActivity` | `MainActivity.kt` |

## Katmanlar (büyükten küçüğe)

| Paket | Dosya | Satır | Pay |
|---|---|---|---|
| `ui` | 366 | 163330 | %44.2 |
| `agent` | 149 | 32289 | %8.7 |
| `sandbox` | 74 | 26454 | %7.2 |
| `data` | 108 | 26390 | %7.1 |
| `provider` | 52 | 17396 | %4.7 |
| `city` | 33 | 11475 | %3.1 |
| `speech` | 42 | 11106 | %3.0 |
| `config` | 28 | 8707 | %2.4 |
| `backup` | 27 | 8567 | %2.3 |
| `debug` | 17 | 7679 | %2.1 |
| `service` | 16 | 6878 | %1.9 |
| `browser` | 13 | 6164 | %1.7 |
| `auth` | 17 | 4731 | %1.3 |
| `quota` | 6 | 4397 | %1.2 |
| `scheduled` | 17 | 3836 | %1.0 |
| `tools` | 16 | 3607 | %1.0 |
| `network` | 15 | 3221 | %0.9 |
| `ozel` | 16 | 2768 | %0.7 |
| `diagnostics` | 13 | 2718 | %0.7 |
| `offload` | 13 | 2461 | %0.7 |
| `policy` | 10 | 1954 | %0.5 |
| `crash` | 6 | 1713 | %0.5 |
| `share` | 7 | 1593 | %0.4 |
| `mcp` | 7 | 1579 | %0.4 |
| `webapp` | 5 | 1316 | %0.4 |
| `screen` | 6 | 1063 | %0.3 |
| `accessibility` | 4 | 897 | %0.2 |
| `usage` | 6 | 805 | %0.2 |
| `notification` | 6 | 797 | %0.2 |
| `logging` | 2 | 714 | %0.2 |
| `power` | 5 | 587 | %0.2 |
| `device` | 3 | 430 | %0.1 |
| `shared` | 4 | 376 | %0.1 |
| `deeplink` | 2 | 327 | %0.1 |
| `util` | 2 | 266 | %0.1 |
| `providers` | 1 | 224 | %0.1 |
| `remote` | 2 | 214 | %0.1 |
| `budget` | 1 | 183 | %0.0 |
| `i18n` | 2 | 148 | %0.0 |
| `replay` | 1 | 129 | %0.0 |
| `terminal` | 2 | 126 | %0.0 |
| `plan` | 1 | 106 | %0.0 |

## Katman yönü

```
MainActivity / MinisApp
        │
        ▼
      ui/          Compose ekranları, state (ekran başına ViewModel)
        │  çağırır
        ▼
     agent/        ajan döngüsü, ekip, konsey, araç yönlendirme
        │
        ▼
  data/  provider/  sandbox/   kalıcılık · sağlayıcı protokolleri · Linux kabuğu
        │
        ▼
  util/  logging/  config/     en alt katman: kimseyi import etmez
```

Kural: **yukarıdan aşağı** bağımlılık. Aşağı katman yukarıyı import ederse o bağ bir sızıntıdır; tablo onu gösterir.

| Kaynak | Hedef | Yön |
|---|---|---|
| `data` | `logging` | **geri** (18) |

## Bir mesajın yolu

| Adım | Nerede |
|---|---|
| Kullanıcı yazar | `ui/chat/` (besteci) |
| Oturuma yazılır | `data/repository/` (oda) |
| Bağlam kurulur | `ui/chat/RequestContextBuilder.kt` |
| Sağlayıcıya gider | `provider/` (10 sağlayıcı türü) |
| Akış geri gelir | `provider/StreamingClient.kt` (parçalar arası sessizlik ölçer) |
| Araç çağrısı | `agent/router/` → `tools/` |
| Sonuç yazılır | `data/repository/` + `docs/ozel/log.jsonl` (kanal kaydı) |

## Dizin yapısı — nerede ne var

| Yol | İçerik |
|---|---|
| `src/android/` | Android uygulaması (Kotlin/Compose) + JNI |
| `src/ios/` | iOS uygulaması (Swift) — bu çatalda ikincil |
| `src/shared/` | İki platformun paylaştığı varlıklar |
| `scripts/ozel/` | Kapılar ve üreteçler (bu dosya dahil) |
| `docs/harita/` | Üretilen kod haritası |
| `docs/atlas/` | Üretilen ayar/araç/şablon haritaları |
| `docs/yasam/` | Üretilen canlı durum sayfaları (bu klasör) |
| `docs/ozel/sozlesmeler/` | Sözleşme ailesi (üretilir) |
