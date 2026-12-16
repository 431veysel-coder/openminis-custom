<!-- ÜRETİLDİ: scripts/ozel/harita.py — elle düzenlemeyin. -->

# Harita — giriş ve yönlendirme

**Ne arıyorsan, şuraya bak.** Her satır tek bir soruya cevap veriyor.

| Arıyorum | Yer |
|---|---|
| **Bu projeyi ilk kez açıyorum** | [`../atlas/00-BASLA.md`](../atlas/00-BASLA.md) → 5 dakikalık tur |
| Bir ayar hangi ekranda, hangi depoya yazıyor | [`../atlas/10-AYAR.md`](../atlas/10-AYAR.md) |
| Bir aracı kim kullanabilir (rol kemeri) | [`../atlas/20-ARAC.md`](../atlas/20-ARAC.md) |
| Hazır ekip şablonu hangi rollere çıkıyor | [`../atlas/30-SABLON.md`](../atlas/30-SABLON.md) |
| Rota nereye gidiyor / özellik anahtarını kim okuyor | [`../atlas/40-BAGLANTI.md`](../atlas/40-BAGLANTI.md) |
| Bir özellik ne işe yarıyor | [`../atlas/50-OZELLIK-FAYDA.md`](../atlas/50-OZELLIK-FAYDA.md) |
| Bir ekranın kodu | `ui/` → `10-KOD.md` |
| Bir özelliğin açma/kapama anahtarı | `40-OZELLIKLER.md` |
| "Bu komut kart açar mı?" | `30-KURALLAR.md` + `scripts/ozel/risk-corpus.py -v "<komut>"` |
| Hangi izin var, neden | `50-IZINLER.md` |
| Bir dilimin kodu/bağımlılığı | `20-DILIMLER.md` + `scripts/slices.json` |
| Test nerede | `80-TESTLER.md` |
| Bir sözleşme ne vaat ediyor | `70-SOZLESMELER.md` + `.ozel/sozlesmeler/` |
| Çeviri eksiği | `60-CEVIRI.md` + `scripts/ozel/ceviri-denetim.py` |
| "Bu belge ne anlatıyor" | `90-BELGELER.md` |
| **Yeni bir şey ekledim, ne güncellenir** | `99-NE-NEREYE.md` |
| Neden bu çatal var | `../ozel/HARITA.md` (insan yazımı, sabit) |

## Bu klasör otomatik

Her dosya `scripts/ozel/harita.py` tarafından **kaynaktan** üretilir. Elle
düzenleme bir sonraki üretimde silinir. Sayılar kaynaktan okunur; bayatlamaz,
çünkü bayatlarsa CI kırmızı olur (`--check`).

```
python3 scripts/ozel/harita.py          # üret
python3 scripts/ozel/harita.py --check  # bayat mı?
```

## Bugünkü ölçüm

| | |
|---|---|
| Kotlin dosyası (main) | 1118 · 367 255 satır |
| Ekran | 100 · UI paketi 22 |
| Dilim | 13 |
| Risk kuralı | 43 (DENY 5 · karta düşen 38) |
| Özellik anahtarı | 26 (açık 22) |
| İzin | 27 Android + 2 özel |
| Test | 7 965 birim (905 dosya) + 124 cihaz |
| Çeviri | en 3507 · tr 3067 · eksik 440 (yeni 0) |
| Sözleşme | 13 · kayıt 72 |
