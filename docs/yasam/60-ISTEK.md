<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# İstek şeması — ne kabul edilir

Bu sayfa deponun **ne kabul ettiğini** kaynaktan okur: `CONTRIBUTING.md` tabloları, `.github/` şablonları, issue biçimleri.

## CONTRIBUTING.md — kabul tabloları

| Kabul | Kabul değil |
|---|---|
| Somut bir ihtiyacı kapatan özellik | "Daha güzel olsun" yeniden tasarımları |
| Hata düzeltmesi (yeniden üretme adımlarıyla) | Upstream'de zaten çözülmüş sorunların yeniden çözümü |
| Belge düzeltmesi, çeviri | Kullanılmayan kod, ileride lazım olur dosyaları |
| Performans iyileştirmesi (ölçümle) | Ölçümsüz "optimizasyon" |
| Erişilebilirlik düzeltmesi | Yeni bağımlılık (gerekçesiz) |

## PR şablonu alanları

- Ne değişti
- Neden
- Ne yapmadım
- Test
- Kontrol listesi
- Ekran görüntüsü

## Issue biçimleri

| Dosya |
|---|---|
| `bug_report.md` |
| `bug_report.yml` |
| `feature_request.yml` |

## CI'nin zorunlu tuttuğu adımlar

| İş akışı | Ne zaman |
|---|---|
| `androidtest.yml` | push, elle |
| `apk.yml` | push, zamanlanmış, elle |
| `audit.yml` | PR, push, elle |
| `build-digest.yml` | push, zamanlanmış, elle |
| `docs-health.yml` | push, zamanlanmış, elle |
| `docs-live.yml` | push, elle |
| `main-sync.yml` | push, elle |
| `ozel-guard.yml` | PR, push, elle |
| `release-hygiene.yml` | zamanlanmış, elle |
| `release.yml` | push, elle |
| `rollback.yml` | push, elle |
| `security.yml` | PR, push, zamanlanmış, elle |
| `slice-gate.yml` | PR, push, elle |
| `upstream-sync.yml` | push, zamanlanmış, elle |
| `upstream-tests.yml` | push, zamanlanmış, elle |
