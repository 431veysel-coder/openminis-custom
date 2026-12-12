<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Yenilik — son yayından bu yana

Son etiket: `v1.15-ozel.93` · çalışma ağacı: `1.15-ozel.206`

**187 commit** yayınlanmadı.

| Tür | Adet |
|---|---|
| `feat` | 76 |
| `fix` | 57 |
| `docs` | 27 |
| `chore` | 6 |
| `diğer` | 6 |
| `test` | 4 |
| `olcum` | 3 |
| `refactor` | 3 |
| `merge` | 3 |
| `perf` | 1 |
| `plan` | 1 |

## Dosya alanına göre

| Alan | Dosya değişikliği |
|---|---|
| — | src/ios/Agent/BrowserUse/BrowserUseManager.swift   /     2 +- |
| — | src/ios/Providers/OpenAI/OpenAIAgentProvider.swift /     2 +- |
| — | 480 files changed, 62753 insertions(+), 10688 deletions(-) |

## Başlıklar

- docs: üretilen haritalar tazelendi (harita · atlas · yasam · sözleşmeler)
- fix(docs-live): yasam.py'de --api bayragi tanimli degildi
- feat(yasam): kalici belge katmani + gecikme/iddia kapilari + docs-live otomasyonu
- feat(atlas): ayar/arac/sablon/baglanti haritalari — kaynaktan uretilir
- fix(depo): ayni yolun iki harf bicimi — upstream PR sablonu silindi
- fix(belge): surum iddiasi 199 surum geriydi — okuyan kapi eklendi
- feat(ekip): Team 2.0 sablon katalogu — roller cevrilmis, kadro cihaza uygun
- feat(katalog): cihaz katalogu envanter kapisi — iki yonlu denetim
- fix(ci): yayin adimi artefakti olcsun, kosu kimligini degil
- perf(p24): estimateTokens onbellegi (%99,8 olculdu) + native karar kurali
- chore: surum .204 — yayinlanmis versionCode yeniden kullanilamaz
- feat(p23): SIGNAL 9 bellek butcesi + derlemesiz yetenek belgesi
- fix(team): TeamLoop ctor parametresi sona alindi — pozisyonel cagrilar kaymasin
- feat(p19,p21,p22): iki ortak + uye karsitligi + model ailesi tek kaynak
- feat(p15..p20): saglayici zamanasimi + rakip rolu + saglayici incelemesi
- feat(p7,p8,p9): hedef olcutleri, gorev sonrasi temizlik, Bakim Yolu
- feat(p5,p1): soluk gonder dugmesi sebebini soyluyor + v1.15-ozel.200
- fix(p1): sed|head -1 -> awk — pipefail altinda SIGPIPE (preflight [ci-shell] yakaladi)
- feat(p3,p2): kesif kapisi + itest varyanti + test kosum olcumu
- fix(p2): testBuildType=itest — Android androidTest varyantini yalniz testBuildType icin uretir
- feat(p2): itest varyanti — test APK'si kurulu uygulamanin UZERINE YAZMASIN
- fix(p2): androidTest APK yolu — modulde 'github' flavor var, sabit yol tutmadi
- feat(p1,p2): yayin notu kullanici dili + androidTest APK derleme
- chore: yayin onbellegi tazele (v1.15-ozel.199 yayinlandi)
- feat(g186,g196): kilitli bolge akisi + 50 action SHA40
- feat(g105): data<>ui dongusu KIRILDI — ChatViewModel bolmesinin gercek sebebi
- feat(g180): tarama onbellegi + olu-cekirdek 229sn -> 4sn
- feat(g176-g178): kok, algoritma, ayiklama — uc kapi + uc gercek bulgu
- chore(.194): tur kosusu — g173/g174/g175 kapilari + g129 duzeltmesi
- feat(g175): iliski-denetim — modul grafigi, dongu ve katman ihlali
- feat(g173/g174): risk ailesi + sabitleyici envanteri
- feat(g129): oturum catallama TEK uygulama — kopya artik kategori tasiyor
- feat(g188): plan DEFTERDEN uretilir — elle yazma bitti
- feat(g184): iddia defteri — 'olctum' dedigim her cumlenin kaniti
- chore: surum .189 (version gate: .188 zaten yayinlanmis)
- feat(g193-g195): log ailesi tamamlandi — uretici beyani, aile tablosu, 4 yeni kanal
- feat(g190-g192): log ailesi — tek JSONL, 11 kanal, kirilmaz zincir
- feat(g183/g187/g179): kural->kapi eslemesi, bag zinciri, karar kapisi
- feat(g189): YEREL TIP DENETIMI CALISIYOR — H-029'un ilaci
- fix(g186): Anthropic API-key cagrilari OAuth onegi yuzunden oluyordu
