# Nerede yaşar — yetenek katmanları

> Elle yazılır. Üretilen tablo: `docs/atlas/60-NEREDE.md`.
> Araç: `python3 scripts/ozel/nerede-yasar.py` (kapı: `nerede-yasar`).

## Sorun

Kullanıcının sözü: *"her şey kodda olmaz; bazı şeylerin ekrana ihtiyacı vardır."*

Ölçülen iki arıza bu yüzden oldu:

| Arıza | Ne eksikti |
|---|---|
| `AnayasaOrg` (24 post) yazıldı, hiçbir ekranda görünmedi | **ekran** |
| `TeamAgentBridge` yazıldı, hiçbir yerden çağrılmadı | **tüketici** |

İkisi de "kodu var, yeri yok" sınıfı. Hiçbir belge bunu bir arada göstermiyordu.

## Dört katman

| Katman | Ne işe yarar | Yoksa |
|---|---|---|
| `kod` | davranış değişir | özellik yok |
| `ekran` | kullanıcı görür ve kullanır | özellik var ama **erişilemez** |
| `test` | kırıldığında fark edilir | sessiz bozulma |
| `kapı` | ayrışma büyümeden yakalanır | belge/kod kayması |
| `belge` | sonraki kişi *neden* böyle olduğunu bilir | karar kaybolur |

Bir yetenek dört katmanın hepsine ihtiyaç duymaz — ama hangisinin **gerekmediği**
yazılı olmalı. Bir CLI kapısında ekran anlamsızdır; "ekran eksik" demek yanlış
olur, "gerekmez" demek ise bir iddiadır ve tabloda görünür.

## Kayıt

`docs/ozel/yetenekler.json` — **elle** yazılır. Biçim:

```json
"yetenek-adi": ["Baslik", ["KaynaktaGecenDizgi"], ["gerekmez-katmanlar"], kendi_sinasi]
```

`kendi_sinasi = true` yalnız araç `--kendini-sina` taşıyorsa yazılır. Bu alan
sezgiyle tahmin edilmez: ölçüldü — sınav taşıyan bir betikte ekran adı geçtiği
için sezgi "testi var" demişti, oysa o ekranın testi yoktu.

## Kural

Yeni bir yetenek eklerken bu dosyaya bir satır yazılır. Yazılmazsa hiçbir yer
onu aramaz — ve tam olarak `TeamAgentBridge`'in başına gelen olur.
