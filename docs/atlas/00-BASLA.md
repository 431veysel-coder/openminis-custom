<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->

# Başla — depoyu 5 dakikada tanı

Bu klasör **kaynaktan üretilir**; elle düzenlenmez. Bayatlarsa
`kapi.py atlas` kırmızı yanar.

## 5 dakikada depoyu tanı

| Sıra | Dosya | Ne anlatır |
|---|---|---|
| 1 | [`../../README.md`](../../README.md) | Bu depo nedir, neden var, nasıl kurulur |
| 2 | [`../../FORK.md`](../../FORK.md) | Upstream'den farkı + sürüm geçmişi |
| 3 | [`../harita/00-GIRIS.md`](../harita/00-GIRIS.md) | "Ne arıyorsan → şu dosya" |
| 4 | [`../harita/10-KOD.md`](../harita/10-KOD.md) | Paket ağacı, dosya sayıları |
| 5 | bu klasör | Ayar, araç, şablon, bağlantı haritaları |

## Bu klasörde ne var

| Dosya | Soruya cevap |
|---|---|
| [`10-AYAR.md`](10-AYAR.md) | "Bu ayar nerede? Hangi ekran, hangi rota, hangi depo?" |
| [`20-ARAC.md`](20-ARAC.md) | "Bir aracı kim kullanabilir? Hangi rolde var?" |
| [`30-SABLON.md`](30-SABLON.md) | "Hazır ekip hangi yuvalardan, hangi rollere çıkıyor?" |
| [`40-BAGLANTI.md`](40-BAGLANTI.md) | "Rota nereye gidiyor? Özellik anahtarını kim okuyor?" |
| [`50-OZELLIK-FAYDA.md`](50-OZELLIK-FAYDA.md) | "Bu özellik ne işe yarıyor, kim okuyor?" |

## Ölçülen büyüklükler (bu üretimde)

| Ölçüm | Değer |
|---|---|
| Ekran (`*Screen.kt`) | 90 |
| Test sınıfı (`*Test.kt`) | 864 |
| Ajan aracı tanımı | 14 |
| Hazır ekip şablonu | 8 |
| Özellik anahtarı | 25 |
| Navigasyon rotası | 103 |

## Bir şey eklerken

1. Yeni **ekran**: `ui/` altına koy, rotasını `AppNavigation.kt`'ye yaz,
   `docs/ozel/katalog.json`'a bölümünü ekle (kapı: `katalog`).
2. Yeni **araç**: `tools/` altında `AgentToolDefinition`, sonra
   `MemberToolBelt.kt`'de rolün kemerine ekle (kapı: `rol-kapsam`).
3. Yeni **özellik anahtarı**: `OzelFeatures.kt` + en az bir tüketici
   (`40-BAGLANTI.md` sıfır gösterirse kapı değil, **okuyan** eksik).
4. Sonra: `python3 scripts/ozel/atlas.py && python3 scripts/ozel/harita.py`.
