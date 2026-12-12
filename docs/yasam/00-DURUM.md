<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Durum — tek bakışta

| Ölçüm | Değer |
|---|---|
| Çalışma ağacı sürümü | `1.15-ozel.206` / `versionCode 37286` |
| Son yayın | `v1.15-ozel.93` |
| Son commit | c87cf030 2026-12-12 feat(yasam): kalici belge katmani + gecikme/iddia kapilari + docs-live otomasyonu |
| Kapı sayısı | 83 |
| Ekran (`*Screen.kt`) | 90 |
| Birim test sınıfı | 864 |

> **Not:** GitHub Releases okunamadı (yerel mod (git etiketleri kullanıldı)); yayın satırı git etiketinden.
## Bu klasördeki sayfalar

| Sayfa | Soru |
|---|---|
| [`10-SURUMLER.md`](10-SURUMLER.md) | Ne yayınlandı, ne zaman? |
| [`20-DEGISIKLIK.md`](20-DEGISIKLIK.md) | Son 60 günde ne tür iş yapıldı? |
| [`30-BAGIMLILIK.md`](30-BAGIMLILIK.md) | Neye bağlıyız, kim bizi okuyor? |
| [`40-SEMA.md`](40-SEMA.md) | Depo ve uygulama nasıl katmanlanmış? |
| [`50-YENILIK.md`](50-YENILIK.md) | Son yayından bu yana ne değişti? |
| [`60-ISTEK.md`](60-ISTEK.md) | Bu depo neyi kabul eder? |
| [`45-MIMARI.md`](45-MIMARI.md) | Uygulama nasıl katmanlanmış, bir mesaj nasıl akıyor? |
| [`70-DOSYA.md`](70-DOSYA.md) | Hangi dosya ne işe yarar? |
| [`15-KARARLAR.md`](15-KARARLAR.md) | Neye neden karar verildi, nasıl geri alınır? |
| [`25-HATA.md`](25-HATA.md) | Geçmiş hatalar ve her birini yakalayan kapı |
| [`80-KAPILAR.md`](80-KAPILAR.md) | Depoyu hangi otomatik denetimler koruyor? |
| [`85-ISLER.md`](85-ISLER.md) | Açık işler: plan maddeleri, issue'lar, dalda bekleyen commit |
| [`90-SAGLIK.md`](90-SAGLIK.md) | Kırık bağlantı, yetim belge, 90 gündür değişmeyen |

## Güncellik

Bu klasörün tamamı `python3 scripts/ozel/yasam.py` ile **koddan** üretilir.
GitHub Actions (`docs-live.yml`) her push'ta üretip değişen varsa kendisi
commit eder; `kapi.py yasam` bayat sayfa görürse kırmızı yanar.
