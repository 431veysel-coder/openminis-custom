# Nerede yaşar — yetenek → katman haritası

> Üretilir: `python3 scripts/ozel/nerede-yasar.py`. Elle düzenlenmez.
> Kaynak: `docs/ozel/yetenekler.json`.

**Her şey kodda olmaz.** Bir yeteneğin kullanıcıya ulaşması için ekran,
bozulmaması için test, bilinmesi için belge gerekir. Aşağıdaki tablo hangi
yetenekte hangi katmanın **eksik** olduğunu söyler.

| Yetenek | Kod | Ekran | Test | Kapı | Belge | Eksik | Bu yetenekte gerekmez |
|---|---|---|---|---|---|---|---|
| Uygulama anayasasi — 24 post, 5 grup | ✅ | ✅ | ✅ | — | ✅ | — | — |
| Bagimlilik surum kaymasi denetimi | ✅ | — | ✅ | ✅ | ✅ | — | ekran |
| Ekip uyesi -> alt ajan koprusu | ✅ | — | ✅ | — | ✅ | — | ekran |
| Hazir ekipler ekrani (sablon sec, model ata, kur) | ✅ | ✅ | ✅ | — | ✅ | — | — |
| Olu is temizleyici (sessiz kalmis RUNNING) | ✅ | — | ✅ | — | ✅ | — | ekran |
| Suresi dolan isi uzatma | ✅ | ✅ | ✅ | — | ✅ | — | — |
| Model envanteri + yoklama | ✅ | ✅ | ✅ | — | ✅ | — | — |
| Yetenek -> katman haritasi (kod/ekran/test/kapi/belge) | ✅ | ✅ | ✅ | ✅ | ✅ | — | ekran |
| Dosya sorumlulugu / yorum kaybi kapisi | ✅ | ✅ | ✅ | ✅ | ✅ | — | ekran |
| Uye karnesi (+1/-1 puan, gorev atama) | ✅ | ✅ | ✅ | — | ✅ | — | — |
| Yetim kapi denetimi | ✅ | — | ✅ | ✅ | ✅ | — | ekran |

## Nasıl okunur

- **Ekran eksik** → özellik var ama kullanıcı ulaşamıyor. Ya ekran yazılır ya
  yetenek kaldırılır; sessizce durması en kötüsü.
- **Test eksik** → kod var, kırıldığında kimse fark etmez.
- **Kapı eksik** → belge/kod ayrışması sessizce büyür.
- **Belge eksik** → sonraki kişi (insan ya da ajan) neden böyle olduğunu bilmez.

