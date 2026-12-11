# Triyaj düzeltmesi — 3 iddia çürüdü, 2 kural reddedildi

> Ölçüm: 2026-12-12 · kod commit `31141a13` · yazan: ana ajan (alt ajanın
> grep çıkarımı doğrulanmadan kullanılmadı)

Alt ajanın `katalog-triyaj.md` dosyasındaki "En ucuz 10 gerçek iş" listesi
**grep düzeyinde** doğru ama okuma düzeyinde üç yerde yanlış. Aşağıdakiler
gerçek dosyalardan okundu.

## Çürüyen iddialar

| İddia | Gerçek | Kanıt |
|---|---|---|
| 1.2.1 — "besteci `maxLines = 12`, 8'e çekilir" | `maxLines = 12` **araç kutucuğunun** önizleme metni, giriş alanı değil. Besteci `BasicTextField`'i `ChatComposerWidgets.kt`'de import ediliyor ama `maxLines` parametresi verilmiyor → kuralın "1–8 satır" kısmı **ölçülmemiş**, 12'yi 8 yapmak hiçbir şeyi düzeltmez. | `ui/chat/ChatComposerWidgets.kt:525,720,804,848` — hepsi `GenericThumbContent`/`ToolTextTail` yolunda |
| 9.4.1 — "günlük güncelleme kontrolü eklenecek (KISMI)" | Zaten var: **24 saatte en fazla bir istek**, beta 6 saat, hatadan 15 dk sonra. Kural karşılanıyor. | `data/UpdateAutoChecker.kt:17` + `UpdatePolicy.autoDecision` |
| 6.2.2 — "çıktı tavanı 50 000 → 1 MB" | **Yapılmaz.** 50k tavanı sahada ölçülmüş bir bellek düzeltmesi: 1 MB'a çıkarmak `Scudo ERROR: internal map failure` kendini-öldürmesini geri getirir. Kural yanlış, ölçüm doğru. | `sandbox/TerminalSanitizer.kt:45-59,86` |

## Reddedilen kural (kod değişmez, katalog düzeltilir)

- **C.8 — "çeviri eksikse sessizce İngilizceye düş, bildirme".** Projenin kendi
  dersi tersini söylüyor (SIGNAL 9: sessiz düşüş en tehlikeli cevap).
  Katalogdaki gerçek yara: `values/strings.xml` 3456, `values-tr` 3007 →
  **449 anahtar** sessizce İngilizce. Doğru davranış: düşsün, ama sayılsın.
- **C.2 — "30 gün kullanılmayan bölüm pasif işaretlenir".** Bölüm kullanım
  telemetrisi yok; sayaç eklemek `.22 sınıfı` (üreten var, tüketen yok) olur.

## Aynen kalan işler (doğrulanmış, tek dosya)

| Kural | İş | Kanıt |
|---|---|---|
| 2.3.1 | onay kartı `heightIn(max = 420.dp)` → ekranın 2/3'ü | `ui/chat/ApprovalSheet.kt:107` |
| 2.2.3 | çip düzeyinde "yeniden dene" (renk var, düğme yok) | `ui/chat/ChatToolDetailUI.kt:1197` |
| C.7 / 7.2.2 | log saklama 15 gün (`MAX_AGE_DAYS`) — katalog 7 diyor | `logging/AppLogger.kt:24,27` |
| 2.1.1 | durum satırı var, 2 sn "bekliyor" uyarısı yok | `service/ToolOverlayController.kt:916` |
| 2.3.4 | 60 sn onay hatırlama yok (yalnız zaman aşımı metni var) | `ozel/ApprovalInbox.kt:70` |

> Not: `ChatViewModel.kt` **dokunulmaz bölge**. 1.1.1 (uzun mesaj kapısı) ve
> 1.1.2 (debounce) oraya satır eklemek demek; yapılacaksa `ui/chat/state/`
> altında YENİ dosyaya.
