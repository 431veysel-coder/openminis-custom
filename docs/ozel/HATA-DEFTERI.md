# HATA DEFTERİ — Minis Özel

> **Bu dosya bir özür listesi değil, bir kapı listesidir.** Her kayıt şu soruya
> cevap vermek zorunda: *bu hata bir daha olursa hangi otomatik kontrol
> yakalar?* Cevabı "insan dikkat ederse" olan kayıt, kayıt değildir.
>
> Kural (bu depoda bağlayıcı): **yeni bir hata sınıfı keşfedildiğinde, önce
> buraya kayıt, sonra o kaydı yakalayan kapı.** Kapısı yazılamayan bir kayıt
> `KAPSIZ` olarak işaretlenir ve `YAPILACAKLAR.md`'ye taşınır — sessizce
> kabul edilmiş sayılmaz.
>
> Denetim: `python3 scripts/ozel/hata-defteri.py` (Ozel Guard içinde çalışır).
> Her kayıtta `Kapı:` satırı zorunlu; işaret ettiği dosya gerçekten yoksa kapı
> kırmızı olur. Böylece defter zamanla çürüyemez.

---

## Kayıt biçimi

```
## H-XXX · Kısa ad
- **Sürüm / tarih:** hangi sürümde ortaya çıktı
- **Belirti:** kullanıcının gördüğü şey
- **Kök neden:** nedensel zinciri, tahmin değil kanıt
- **Kanıt:** dosya:satır, CI çalışması, ekran görüntüsü
- **Neden hiçbir kapı görmedi:** asıl ders burada
- **Düzeltme:** ne değişti
- **Kapı:** kontrol eden betik/adım
- **Kural:** gelecekte bu sınıfa girmemek için tek cümle
```

---

## H-001 · Veritabanı sürümü iki yerde yazılıydı

- **Sürüm / tarih:** `1.15-ozel.53` (37133), 2026-11-26
- **Belirti:** Uygulama kuruluyor, ilk açılış çalışıyor; **ikinci** açılışta
  "Verileriniz daha yeni bir sürümden geliyor" ekranı. "Kapat" dışında hiçbir
  şey yapılamıyor. Kullanıcı için görüntü: bütün sohbetler kaybolmuş.
- **Kök neden:** `AppDatabase`'in `@Database(version = 16)` değeri ile
  `DatabaseVersionGuard.CODE_DB_VERSION = 15` birbirinden ayrışmıştı.
  İlk açılış v16 dosyası yazıyor, koruma `16 > 15` görüp Room'u hiç
  açmıyordu. Veri kaybı yoktu — dosya hiç dokunulmadan reddediliyordu.
- **Kanıt:** `DatabaseVersionGuard.kt` (tek kaynak öncesi) `CODE_DB_VERSION = 15`;
  `AppDatabase.kt` `version = 16`. Kapı ekranındaki sayı da `15`.
- **Neden hiçbir kapı görmedi:** İki taraf da geçerli Kotlin'di; sayılar
  derleyici için anlamsız. `DatabaseVersionGuard`'daki yorum
  "`AppDatabaseVersionTest` ikisinin aynı olduğunu doğrular" diyordu ama
  **o dosya depoda hiç yoktu** — güvenlik ağı bir cümleydi, test değildi.
  Bu, deponun en pahalı dersi: *yorumda vaat edilen test, olmayan testtir.*
- **Düzeltme:** `DB_SCHEMA_VERSION` tek sabit; hem `@Database` hem muhafız onu
  okuyor. `AppDatabaseVersionTest.kt` gerçekten yazıldı (annotation ↔ sabit,
  muhafız ↔ sabit, `DOWNGRADE_PAIRS` ↔ migration alanları).
- **Kapı:** `scripts/ozel/db-surum.py` (+ Ozel Guard adımı "Veritabanı sürümü")
- **Kural:** Aynı bilgi iki dosyada yazılıysa, biri diğerini **okumak**
  zorunda; iki literal asla.

---

## H-002 · Commit edilmemiş şema json'ları

- **Sürüm / tarih:** `.15`'ten beri, 2026-11-27'de tespit
- **Belirti:** Doğrudan kullanıcı hatası değil — sessiz yetenek kaybı.
- **Kök neden:** `exportSchema = true` olmasına rağmen depoda yalnız
  `12.json`, `13.json`, `14.json` var. `15` ve `16` yok. `MigrationTestHelper`
  olmayan bir baseline'a karşı hiçbir şeyi doğrulayamaz: 15→16 ve 16→15
  zinciri bugün **hiçbir otomatik testin kapsamında değil**.
- **Kanıt:** `src/android/app/schemas/com.openminis.app.data.db.AppDatabase/`
  içeriği `[12, 13, 14]`; `DB_SCHEMA_VERSION = 16`.
  `apk.yml`'daki "Upload Room schemas" adımının yorumu da bunu itiraf ediyor
  ("it is not in the repo for version 15").
- **Neden hiçbir kapı görmedi:** Şema json'u bir *derleme çıktısı*; artefakt
  olarak yükleniyordu ama kimse indirip commit etmiyordu. "Sonra bakarız"
  dosyası hâline gelmişti.
- **Düzeltme:** `db-surum.py` eksikleri sayıyor ve listeliyor (uyarı; `--strict`
  ile hata). Artefakt `room-schemas` zaten üretiliyor → indirip commit etmek
  tek seferlik iş. Ayrıntı: `YAPILACAKLAR.md` → şema devri.
- **Kapı:** `scripts/ozel/db-surum.py` (uyarı seviyesi)
- **Kural:** `exportSchema = true` yazan bir depo, şema json'larını da
  sürümle birlikte taşımak zorunda; yoksa o bayrak bir yalandır.

---

## H-003 · `DROP COLUMN` — Android 8'de çalışmayan downgrade

- **Sürüm / tarih:** `.53`'te yazıldı, 2026-11-27'de tespit (henüz kimseye
  çarpmadı: kimse downgrade denemedi)
- **Belirti:** Sürüm düşüren kullanıcıda açılışta
  `SQLiteException: near "DROP": syntax error`.
- **Kök neden:** `MIGRATION_16_15` → `ALTER TABLE sessions DROP COLUMN team_id`.
  `DROP COLUMN` SQLite **3.35.0** (2021-03) ile geldi. `minSdk = 26` →
  Android 8.0 → **SQLite 3.18.2**.
- **Kanıt:** `minSdk = 26` (`app/build.gradle.kts`); migration gövdesi.
  Aynı depoda `MIGRATION_15_14` bu tuzağı *doğru* çözmüş (gölge tablo) —
  yani bilgi vardı, uygulanmamıştı.
- **Neden hiçbir kapı görmedi:** SQL geçerli *metin*; 3.35 desteği
  derlemede görünmez. Migration testi de 16.json olmadığı için (H-002)
  zinciri çalıştıramıyor.
- **Düzeltme:** Gölge tablo: `CREATE TABLE sessions_v15` → `INSERT SELECT` →
  `DROP TABLE` → `RENAME` + indeksler. `CREATE TABLE` metni `14.json`'dan
  birebir alındı (Room canlı şemayı entity ile karşılaştırır).
- **Kapı:** `scripts/ozel/db-surum.py` (SQL taraması) + H-002 çözülünce
  `MigrationTestHelper`
- **Kural:** `minSdk 26` bir SQLite sürümü kısıtıdır. `DROP COLUMN`, `RENAME
  COLUMN`, `STRICT` tablolar, `RETURNING` — hiçbiri güvenli değil.

---

## H-004 · Muhafızın bildiği downgrade yolları, kayıtlı olanlardan azdı

- **Sürüm / tarih:** `.16`–`.53`, 2026-11-27'de tespit
- **Belirti:** Sürüm düşüren kullanıcı, elinde **çalışan** bir downgrade
  migration'ı varken rehber ekranını görüyordu.
- **Kök neden:** `isHandledDowngrade` elle yazılmış iki karşılaştırmaydı
  (12→11, 13→12) ve orada donmuştu. `MIGRATION_14_13`, `15_14`, `16_15`
  `addMigrations`'a kayıtlıydı ama muhafız onları bilmiyordu → `evaluate()`
  `SHOW_NEWER_DB_GUIDANCE` dönüyordu.
- **Kanıt:** `AppDatabase.getInstance()` migration listesi vs
  `isHandledDowngrade` gövdesi.
- **Neden hiçbir kapı görmedi:** İki liste arasında hiçbir bağ yoktu;
  ikisi de tek tek doğru görünüyordu.
- **Düzeltme:** `AppDatabase.DOWNGRADE_PAIRS` tek kaynak; muhafız onu okuyor;
  `AppDatabaseVersionTest` her çifti karşılık gelen `MIGRATION_x_y` alanıyla
  eşleştiriyor.
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/data/db/AppDatabaseVersionTest.kt`, `scripts/ozel/db-surum.py`
- **Kural:** "Bildiğim yollar" listesi, "kayıtlı yollar" listesinden
  türetilmeli — ikinci bir liste yazmak bir gün ayrışır.

---

## H-005 · Vaadedilen test dosyası yoktu (sınıf dersi)

- **Sürüm / tarih:** yorum `.16`'da yazıldı, dosya hiç oluşmadı
- **Belirti:** H-001'in doğrudan sebebi.
- **Kök neden:** Bir yorum `[AppDatabaseVersionTest]` diye bir sınıfa atıf
  yaptı; kimse dosyanın varlığını kontrol etmedi. IDE'de kırık referans
  uyarısı vermez çünkü yorum içinde.
- **Kanıt:** `rg 'AppDatabaseVersionTest'` → yalnız yorumlar (düzeltme öncesi).
- **Neden hiçbir kapı görmedi:** Yorum, derleyicinin kör noktası.
- **Düzeltme:** Dosya yazıldı.
- **Kapı:** `scripts/ozel/hata-defteri.py` — `[XxxTest]` biçiminde atıf yapan
  her yorumun karşılığı olan bir `XxxTest.kt` aranıyor.
- **Kural:** Kod içinde `[SomeTest]` / `SomeTest.kt` diye atıf yapıyorsan,
  o dosya aynı commit'te var olmalı.

---

## H-006 · `.35`–`.43` hiç derlenmedi

- **Sürüm / tarih:** `.35`–`.43`, 2026-11-24
- **Belirti:** `.41`'de silinen `private fun DecisionTab` dokuz sürüm boyunca
  fark edilmedi; çağrısı duruyordu → o sürümler derlenemez hâldeydi.
- **Kök neden:** `apk.yml` push filtresi `ozel-*` (tire) idi, çalışma dalı
  `ozel/16-duzeltmeler` (**slash**). `Slice Gate` yalnız dilim dosyalarını
  derliyor, `ui/**` orada yok.
- **Kanıt:** `apk.yml` yorumu (37124 notu) olayı birebir anlatıyor.
- **Neden hiçbir kapı görmedi:** Desen ile gerçek dal adı uyuşmuyordu ve
  kimse "bu dalda CI koşuyor mu?" diye sormadı. Yeşil görünen bir depo,
  hiç koşmamış bir CI'dır.
- **Düzeltme:** Filtreye `ozel/**` eklendi.
- **Kapı:** `scripts/ozel/kapi.py` (dal ↔ workflow filtresi eşleşmesi)
- **Kural:** Yeni bir çalışma dalı açtığın gün, o dalın CI'da koştuğunu
  *çalışma listesinde* gör.

---

## H-007 · "Manuel indir" bağlantısı yanlış depoya gidiyordu

- **Sürüm / tarih:** `.12`'den beri, 2026-11-16'da tespit, hâlâ açık
- **Belirti:** Otomatik güncelleme başarısız olduğunda gösterilen bağlantı
  resmî `OpenMinis/OpenMinis` sürümlerine gidiyor; indirilen APK farklı
  imzayla imzalı olduğu için **kurulamıyor** ("Uygulama yüklenemedi").
- **Kök neden:** `UpdateChecker.RELEASES_URL` sabiti elle yazılmış upstream
  adresi; `BuildConfig.RELEASE_REPO` ise doğru (fork). İki kaynak yine.
- **Kanıt:** `UpdateChecker.kt` — `RELEASES_URL = "https://github.com/OpenMinis/OpenMinis/releases"`.
- **Neden hiçbir kapı görmedi:** Kimlik kapısı (`check_identity.sh`) yalnız
  `applicationId`/`app_name`/`RELEASE_REPO` sabitlerine bakıyor; serbest metin
  içindeki URL'yi görmüyor.
- **Düzeltme:** `RELEASES_URL` `BuildConfig.RELEASE_REPO`'dan türetilmeli.
- **Kapı:** `scripts/ozel/kimlik-url.py` (yeni — H-001 turunda eklendi)
- **Kural:** Depo adı bir yerde yazılır; her yerde `BuildConfig`'ten okunur.

---

## H-008 · `main` dalı 143 commit geride kaldı

- **Sürüm / tarih:** 2026-11-16'dan beri
- **Belirti:** Depoya GitHub'dan bakan biri (veya yeni bir klon) 16 Kasım
  hâlini görüyor. Release notlarındaki "FORK.md §10" bağlantısı `main`'e
  gidiyor, orada `.53` yok.
- **Kök neden:** Çalışma dalı `ozel/16-duzeltmeler`; birleştirme elle
  yapılıyor ve yapılmamış.
- **Kanıt:** `compare/main...ozel/16-duzeltmeler` → ahead 143, dosya 300.
- **Neden hiçbir kapı görmedi:** `upstream-sync.yml` yalnız *upstream* ile
  farkı izliyor; kendi dallarımız arasındaki sapmayı izleyen yok.
- **Düzeltme:** Otomatik ilerletme (aşağıdaki "Sürekli senkron" bölümü).
- **Kapı:** `.github/workflows/main-sync.yml` (yeni)
- **Kural:** `main` her zaman yayınlanabilir ve güncel olmalı; çalışma dalı
  bir günden fazla ileriyse bu bir arıza sayılır.

---

## H-009 · `applicationId` sessizce değişti

- **Sürüm / tarih:** `.44`–`.53` arasında bir yerde
- **Belirti:** `com.veysel.minis` → `com.minis.x`. Eski paket kurulu bir
  cihazda `.53` **güncelleme olarak kurulamaz**, ayrı uygulama olur; sohbetler
  yeni pakete taşınmaz.
- **Kök neden:** Tespit edilmedi; kimlik kapısı yeni değeri "doğru" kabul
  ediyor çünkü sabitler güncellenmiş.
- **Kanıt:** `app/build.gradle.kts` → `applicationId = "com.minis.x"`;
  `.53` release notu "Kurulum: com.minis.x".
- **Neden hiçbir kapı görmedi:** Kapı "kimlik = sabit" diyor, "kimlik =
  *yayınlanmış* kimlik" demiyor. Sabit değişince kapı da değişiyor.
- **Düzeltme:** Yayınlanmış kimliğin kaydı (`docs/ozel/KIMLIK.md`) ve
  kapının ona bakması. Karar kullanıcıya ait — bilinçli değişiklikse kayıt
  altına alınır.
- **Kapı:** `scripts/check_identity.sh` genişletmesi (yayın kimliği dosyası)
- **Kural:** `applicationId` bir *sözleşmedir*; değişikliği bir sürüm notu ve
  veri taşıma planı gerektirir.

---

## H-010 · Açıklanmamış sürüm atlamaları

- **Sürüm / tarih:** `.12`–`.53`
- **Belirti:** Release yok ama sürüm numarası ilerlemiş (1, 4, 9, 10, 11 gibi
  boşluklar). Kullanıcı "bu sürümler neydi" diye soramıyor.
- **Kök neden:** Her başarısız deneme de sürüm numarasını yakıyor; kaydı
  tutulmuyor.
- **Kanıt:** `gh release list` ile `versionCode` dizisi karşılaştırması.
- **Neden hiçbir kapı görmedi:** `tag-denetim.py` etiket ↔ sürüm eşleşmesine
  bakıyor, *boşluklara* bakmıyor.
- **Düzeltme:** `docs/ozel/SURUM-DEFTERI.md` — her versionCode tek satır
  (yayınlandı / yayınlanmadı / neden).
- **Kapı:** `scripts/ozel/tag-denetim.py` genişletmesi
- **Kural:** Numara yakmak serbest, **açıklamasız** yakmak değil.

---

## H-011 · 441 çeviri anahtarı Türkçede yok, kapı "yeşil" diyor

- **Sürüm / tarih:** `.34`'ten beri, 2026-11-27'de ölçüldü
- **Belirti:** Uygulama Türkçe'de 441 metni **İngilizce** gösteriyor
  (`agent_callback_result`, `agent_detail_current_tool`, `agent_settings_allow`…).
  Kullanıcı Türkçe kullandığı için bu doğrudan görünür.
- **Kök neden:** `values/` 3112 anahtar, `values-tr/` 2671 anahtar.
  `ceviri-denetim.py` farkı `taban.json`'daki 441 "upstream devralımı"
  anahtarıyla eşleştirip **hepsini affediyor** → `SONUC: YESIL`.
- **Kanıt:** `python3 scripts/ozel/ceviri-denetim.py` →
  "eksik: 441 (0 tanesi YENI)" / "SONUC: YESIL".
- **Neden hiçbir kapı görmedi:** Taban dosyası "upstream'den devralınan
  eksikler" için yazılmıştı; amacı yeni regresyonu yakalamaktı, birikmiş
  borcu değil. Ama 441 kalıcı borç hâline geldi ve sayı hiç düşmüyor.
- **Düzeltme:** Taban borcu eritilmeli (aşağıdaki plan); kapı bir "borç
  tavanı" tutmalı — sayı artarsa kırmızı.
- **Kapı:** `scripts/ozel/ceviri-denetim.py` (`.ozel/ceviri/taban.json` borç tavanı)
- **Kural:** Affedilen bir eksik listesi, **sayısı sabit** olduğu sürece
  affedilebilir; sayı sessizce artıyorsa affetme bitmiştir.

---

## H-012 · Beş yayın etiketi yanlış commit'i gösteriyor

- **Sürüm / tarih:** 2026-11-27'de tespit
- **Belirti:** `v1.15-ozel.13`, `.14`, `.15`, `11.3.1`, `11.4` etiketleri
  kendi sürümlerini içermeyen commit'lere işaret ediyor. Güncelleme kontrolü
  `RELEASE_REPO`'dan release okuduğu için kullanıcıyı doğrudan etkilemiyor,
  ama "bu sürümde ne değişti" sorusunun cevabı yanlış commit'te.
- **Kök neden:** Etiketler elle atılmış; CI'ın ürettiği etiketle çakışmış.
- **Kanıt:** `python3 scripts/ozel/tag-denetim.py` → "5 etiket yanlış
  commit'i gösteriyor".
- **Neden hiçbir kapı görmedi:** `tag-denetim.py` bunu **rapor ediyor** ama
  Ozel Guard'da `--strict` olmadan çağrılıyor ("yanlış etiket bir push
  problemidir, PR'ı engellememeli"). Yani kırmızı hiç olmuyor.
- **Düzeltme:** Beş etiket silinip doğru commit'e yeniden atanmalı; kapı
  yayın dalında `--strict` ile koşmalı.
- **Kapı:** `scripts/ozel/tag-denetim.py` (`--strict` yayın adımında)
- **Kural:** Rapor eden ama kırmızı olmayan kontrol, kapı değil günlüktür.

---

## H-013 · Geçici ağ hatası (Maven 429) "blocking test" olarak okundu

- **Sürüm / tarih:** `.54` derlemesi, 2026-11-27
- **Belirti:** `:app:kspGithubDebugUnitTestKotlin FAILED` → CI kırmızı.
  Oysa kod sağlamdı: `Could not resolve junit:junit:4.13.2 … status code 429
  from server: Too Many Requests`.
- **Kök neden:** Gradle bağımlılık indirmesi tek denemeli. Maven Central
  hız sınırı, test derlemesini kod hatası gibi gösteriyor.
- **Kanıt:** CI logu 45919073382, "Unit tests → Fork tests (blocking)".
- **Neden hiçbir kapı görmedi:** Bu bir kapı sorunu değil, kapının *yanlış
  renk* vermesi. Kırmızı gördüğünde insan "kod bozuk" diye bakmaya başlıyor;
  birkaç kez yaşanınca kırmızı ciddiye alınmıyor.
- **Düzeltme (`.58`'de tamamlandı):** iki savunma hattı —
  (1) `settings.gradle.kts` → Google'ın Maven Central **aynası** önce denenir;
  (2) `scripts/ci/gradle_retry.sh` → 429/5xx'te 3 deneme, kod hatasında hemen
  düş. Sarmalayıcı **üç** Gradle adımına bağlandı (`compile`, `fork tests`,
  `Assemble APK`). `.58` turunda APK derlemesi `reorderable-android:2.4.0`
  için 429 aldı: sarmalayıcı o adımda yoktu, artık var.
- **Kapı:** `scripts/ozel/ci-hata-ayir.py` — 429/5xx'i ayırt eder;
  çıkış 2 = "yeniden dene", 1 = "gerçekten bozuk"
- **Kural:** "Kırmızı" iki anlama gelebiliyorsa (kod bozuk / ağ),
  ikisini ayırmadan kimse kırmızıya bakmaz.

---

## Sürekli senkron (H-008'in çözümü)

`main` dalının elle ilerletilmesi bir alışkanlık değil, bir borçtur.
Hedef: **`main` her zaman son yayınlanan sürüme eşit.**

- `.github/workflows/main-sync.yml` — çalışma dalı yeşil bir yayın
  ürettiğinde `main`'i fast-forward eder; edemiyorsa (yani gerçekten
  çatallanmışsa) issue açar, zorla yazmaz.
- Kural: `main`'e doğrudan commit yok; `main` yalnız yayınlanmış bir
  commit'e hızlı ileri sarılır.
- Ölçüm: `git rev-list --count main..<çalışma dalı>` her zaman 0 olmalı.

---

## H-014 · Bağlamsız `glGetString` süreci öldürüyordu

- **Sürüm / tarih:** `1.15-ozel.55` (37135), 2026-11-27 04:46
- **Belirti:** Ayarlar → *Cihaz kaynakları* bölümü açılınca uygulama
  **hiçbir mesaj vermeden** kapanıyor. Kullanıcı için görüntü: "Ayarlar'a
  girince çöküyor."
- **Kök neden:** `AndroidDeviceProbe.gpuRenderer()` doğrudan
  `GLES20.glGetString(GL_RENDERER)` çağırıyordu. Geçerli bir GL bağlamı
  yokken sürücü **null döndürmüyor**, `0xdd0` adresine erişip SIGSEGV
  üretiyor: `#00 libGLESv1_CM.so (glGetString+44)`,
  `#04 base.vdex (I0.c.T+862)`.
- **Kanıt:** `logcat -b crash` 2026-11-27 04:46:19, iki ayrı PID'de aynı
  imza; `AndroidDeviceProbe.kt` eski gövdesi.
- **Neden hiçbir kapı görmedi:** Çağrı `runCatching { … }.getOrDefault("")`
  içindeydi — **istisna** yakalar, **sinyal** yakalamaz. Kod incelemesinde
  kusursuz görünüyor. Ayrıca yorum "bağlam yoksa boş döner, uydurma yok"
  diyordu: yorum doğru niyeti yazıyor, yanlış davranışı gizliyordu.
- **Düzeltme:** `device/GpuQuery.kt` — 1×1 pbuffer yüzeyli headless EGL
  bağlamı kurulur, `glGetString` **yalnız** `eglMakeCurrent` başarılıysa
  çağrılır, `finally`'de her kaynak serbest bırakılır. Bağlam kurulamazsa
  boş dize döner (uydurma GPU adı yok).
- **Kapı:** `scripts/ozel/kapi-cokme.py` (kural A) — `--kendini-sina` 6/6
- **Kural:** "Bu API bağlam ister" diyen bir yorum, bağlamın **kurulduğunu**
  kanıtlamaz. Bağlam gerektiren her çağrı, bağlamı kuran kodla aynı dosyada
  olmalı.

---

## H-015 · Yeniden kurulan servis `lateinit` alanı okuyup ikinci kez çöktü

- **Sürüm / tarih:** `1.15-ozel.51`…`.55`, 2026-11-27 02:10
- **Belirti:** `Unable to create service …AgentForegroundService:
  lateinit property backgroundSettingsRepository has not been initialized`.
  Süreç bir kez öldükten sonra sistem yapışkan ön plan servisini yeniden
  kuruyor ve süreç **ikinci kez** çöküyor.
- **Kök neden:** `MinisApp.backgroundSettingsRepository` bir `lateinit var`
  ve `init()` (onCreate sonunda) tarafından atanıyor. Servis oluşturma sırası
  garanti değil: `ToolOverlayController.<init>` alanı `init()` bitmeden
  okuyabiliyor.
- **Kanıt:** `logcat -b crash` 2026-11-27 02:09–02:11, üç ayrı PID, aynı
  `Caused by: lateinit property …`; `MinisApp.kt:163`.
- **Neden hiçbir kapı görmedi:** `lateinit`'in "atama sırası" derleme
  zamanında denetlenemez. Üstelik `AgentForegroundService.onCreate` bir
  safe-mode dalı içeriyordu — çökme **tespitini** koruyan kod, çökmenin
  kendisini üretiyordu.
- **Düzeltme:** alan `by lazy { BackgroundSettingsRepository(this) }` oldu.
  İlk okuma kim yaparsa yapsın değer kurulur; `init()` içindeki atama
  kaldırıldı (ikinci bir dinleyici kaydı üretmesin).
- **Kapı:** `scripts/ozel/kapi-cokme.py` (kural B) — yalnız `MinisApp`
  üzerinden erişim sayılır, çıplak kelime eşleşmesi yanlış pozitif üretiyordu
- **Kural:** Sistemin **yeniden kurabildiği** bir bileşen (servis, alıcı,
  işçi) `Application`'ın `lateinit` alanına sıra varsayarak dokunamaz.

---

## H-016 · Çökme raporları vardı ama okunamıyordu

- **Sürüm / tarih:** `.55`'e kadar, 2026-11-27'de ölçüldü
- **Belirti:** Ayarlar → Günlükler → *Crash Logs* yalnız dosya adı ve boyut
  listeliyordu. "Hangi hata, kaç kez, nerede" sorusu için her dosyayı tek tek
  açıp 200 satır logcat içinde gözle aramak gerekiyordu.
- **Kök neden:** Üç yazıcı (`CrashFileSender`, `crash_handler.cpp`,
  `ExitInfoCollector`) raporu **yazıyordu**, okuyan bir çözümleyici yoktu.
  Üretim ile tüketim arasındaki boşluk: bu depoda tekrar eden sınıf.
- **Kanıt:** `LogManagementScreen.kt` eski `Crash Logs` bölümü; `filesDir/logs`
  altında 3 farklı biçimde dosya.
- **Neden hiçbir kapı görmedi:** Hiçbiri veri kaybı ya da çökme değil; kapılar
  "çalışıyor mu" sorusuna bakıyor, "okunabiliyor mu" sorusuna bakmıyordu.
- **Düzeltme:** `crash/CrashDigest.kt` — üç biçimi de ayrıştırır, obfuscated
  çerçeveleri atlayıp **bizim** ilk çerçevemizi bulur, satır numarasını
  anahtardan çıkarıp aynı hatayı gruplar; ekran "3× java.lang.IllegalState…"
  diye en çok tekrar edeni üstte gösterir. Test: `CrashDigestTest` (6).
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/crash/CrashDigestTest.kt`
  — gerçek çökme metinleriyle
- **Kural:** Bir tanılama yazıcısı eklerken **okuyucusunu** da aynı turda yaz;
  yoksa dosya biriktirmek tanılama sayılmaz.

---

## H-017 · "Bir daha sorma" 180 gün sonra kendiliğinden iptal oluyordu

- **Sürüm / tarih:** `.55`, 2026-11-27
- **Belirti:** Kullanıcı "tüm izinleri verdim, bir daha sorma" dedi; bir süre
  sonra aynı sınıf iş için kart yeniden çıktı. Sayaç düzeltilmişti (`.49`),
  süre düzeltilmemişti.
- **Kök neden:** `ApprovalPolicy.grantFor(unlimited = true)` yalnız
  `maxUses`'ı kaldırıyordu. `expiresAtMs` hâlâ `ttlMs()`'ten geliyordu
  (Global: RECOVERABLE 90 gün, PERMANENT 180 gün). 90/180 gün sonra kayıt
  `live()` dönmüyor, kapı yeniden `Ask` üretiyordu.
- **Kanıt:** `ApprovalPolicy.kt` eski `val ttl = ttlMs(scope, v)` satırı;
  `Grant.expired()`.
- **Neden hiçbir kapı görmedi:** Süre dolumu **zamanla** olur; hiçbir test
  saati 180 gün ileri almıyordu. `ApprovalModeTest` sayaç ve mod kararını
  sınıyor, ömrü sınamıyordu.
- **Düzeltme:** `unlimited` artık "ömürsüz" demek: `ttl = if (unlimited) null
  else ttlMs(...)`. Soruya verilen cevap (`unlimited = false`) ömrünü korur —
  orada kullanıcı tek bir iş için izin verdi. Ayrıca
  `ozel/PermanentGrants.kt`: **hepsini bir kez** yazan düğme (tüm `RiskRules.ALL`
  → Global/ALLOW/ömürsüz/sayaçsız), `deny:` sınıfı hiç yazılmaz, açıkça
  reddedilmiş kural "hepsine izin ver" ile sessizce ALLOW'a dönmez.
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/ozel/PermanentGrantsTest.kt`
- **Kural:** "Bir daha sorma" bir **karardır**, bir **süre** değil. Süre
  eklemek kararı unutmaktır.

---

## H-018 · Termux arızaları beş yere dağılmıştı, tek cevap yoktu

- **Sürüm / tarih:** `.55`, 2026-11-27
- **Belirti:** `apt install` düşüyor, kullanıcı yalnız "apt çalışmıyor"
  görüyor. Sebep beş ayrı katmandan biri olabiliyor (yükleyici, kök, yer,
  apt dizinleri, yarım bootstrap) ve hiçbiri ekranda yazmıyordu.
- **Kök neden:** Kontroller `TermuxLayer.probe`, `spaceProblem`,
  `ensureAptDirs`, `TermuxInstaller`, `ExecutionCoordinator` arasında
  dağılmıştı; her biri kendi arızasını biliyor, birleşik bir karar yoktu.
- **Kanıt:** `.33`'te ölçülen `E: Archives directory …/cache/apt/archives/partial
  is missing` — `apt-get update` geçip `install` düşüyor yani katman
  "kurulu görünürken" bozuk.
- **Neden hiçbir kapı görmedi:** Bu bir kod hatası değil, **eksik yüzey**.
  Kapıların hiçbiri "kullanıcı arızayı görebiliyor mu" sorusunu sormuyordu.
- **Düzeltme:** `sandbox/TermuxDoctor.kt` — saf, `Snapshot` → sıralı
  `Finding` listesi (BLOCKING → WARNING → INFO), `nextStep()` tek bir onarım
  önerir. Ekran: Araç zincirleri → *Termux sağlığı*. Test:
  `TermuxDoctorTest` (6), gerçek arıza senaryolarıyla.
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/sandbox/TermuxDoctorTest.kt`
- **Kural:** Bir alt sistemin arızası beş yere dağılmışsa, kullanıcı için
  **tek** sıralı cevap üreten bir yer yazılmalı; aksi hâlde arıza "bilinmiyor"
  sayılır.

---

## H-019 · Konsey matrisi doğruydu, "sonuç ne" sorusu cevapsızdı

- **Sürüm / tarih:** `.55`, 2026-11-27
- **Belirti:** Konsey koşusu bitiyor, karşılaştırma odasında 5×5 hücrelik
  matris var. Kullanıcı "eee, sonuç?" diye bakıyor; kaç iddianın kapandığı
  hiçbir yerde sayı olarak yazmıyor.
- **Kök neden:** `ClaimMatrix` ve `ClaimVerdict` her iddia için kararı
  biliyordu, ama toplamı üreten bir sınıf yoktu. Rapor metni anlatıyor,
  matris ayrıntı veriyor, **özet** yoktu.
- **Kanıt:** `CouncilScreens.kt` `ComparisonRoom` eski gövdesi (yalnız matris);
  `Verdict` enum'ı kullanılıyor ama sayılmıyordu.
- **Neden hiçbir kapı görmedi:** Eksik yüzey sınıfı (H-018 ile aynı). Veri
  doğru, gösterim eksik; hiçbir şey "bozuk" değil.
- **Düzeltme:** `agent/team/CouncilDigest.kt` — **karar vermez, sayar**:
  unanimous/decided/contested/unresolved/orphan, açık kalanlar direnç
  sırasına göre, oy almamışlar ayrı. Duruş haritası sayaçlarla çelişirse
  harita kazanır (kim-kim sorusunun tek kaynağı). Ekran: matrisin üstünde tek
  satır. Test: `CouncilDigestTest` (6).
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDigestTest.kt`
- **Kural:** Bir tabloyu çizen ekran, tablonun **toplamını** da yazmalı;
  aksi hâlde kullanıcı 25 hücreyi zihinde toplamak zorunda kalır.

---

## H-020 · Eksik import üç CI turu yedi, yerel kapı göremedi

- **Sürüm / tarih:** `1.15-ozel.57` / `.58`, 2026-11-28
- **Belirti:** CI "Compile only" kırmızı: `Unresolved reference 'Box'`,
  `'Spacer'`, `'StopConfirmDialog'`. Kod yerelde 13/13 yeşil.
- **Kök neden:** `kotlin-hizli` **kullanılmayan** importu denetliyordu,
  **eksik** importu denetlemiyordu. Eksik import bir sözdizimi hatası değil,
  bir **ad çözümleme** hatası; ayrıştırıcı (derleyici) olmadan da yakalanabilir
  ama kimse yazmamıştı.
- **Kanıt:** CI 2026-11-28 01:26 `e: …CouncilScreens.kt:415:17 Unresolved
  reference 'Box'`; 01:38 aynı satır. İki ayrı tur, aynı sınıf.
- **Neden hiçbir kapı görmedi:** Kapı "yazdığım kod doğru mu" sorusuna
  bakıyordu, "yazdığım kod **derlenir mi**" sorusuna değil. Bu depoda
  tekrar eden cümle: **kapı ≠ derleyici**.
- **Düzeltme:** `scripts/ozel/_eksik_import.py` — sabit bir tablo (yalnız bu
  projede kullanılan, adı başka yerde tanımlı olmayan simgeler) üzerinden
  "kullanılıyor ama import edilmemiş ve dosyada tanımlı değil" durumunu
  yakalar. `kotlin-hizli`'ye KESİN kural olarak bağlandı. İlk koşuda gerçek
  bir eksiği buldu (`Box`), yani kapı değil süs olduğunu kanıtladı.
- **Kapı:** `scripts/ozel/_eksik_import.py` (kotlin-hizli içinde)
- **Kural:** Tablo küçük ve kesin kalmalı. Yanlış pozitif ekleyen her satır,
  kapıyı bir gün susturur.

---

## Kapı → kayıt eşlemesi (özet)

| Kapı | Yakaladığı kayıtlar |
|---|---|
| `scripts/ozel/db-surum.py` | H-001, H-002, H-003 |
| `AppDatabaseVersionTest` | H-001, H-004 |
| `scripts/ozel/hata-defteri.py` | H-005 (+ defterin kendisi) |
| `scripts/ozel/kapi.py` | H-006 |
| `scripts/ozel/kimlik-url.py` | H-007 |
| `.github/workflows/main-sync.yml` | H-008 |
| `scripts/check_identity.sh` + `KIMLIK.md` | H-009 |
| `scripts/ozel/tag-denetim.py` | H-010, H-012 |
| `scripts/ozel/kapi-cokme.py` | H-014, H-015 |
| `CrashDigestTest` | H-016 |
| `PermanentGrantsTest` | H-017 |
| `TermuxDoctorTest` | H-018 |
| `CouncilDigestTest` | H-019 |
| `scripts/ozel/_eksik_import.py` | H-020 |

## H-021 · Yorum, olmayan bir TODO'yu "hâlâ var" diye anlatıyordu

- **Sürüm / tarih:** `1.15-ozel.60` öncesi, 2026-12-01
- **Belirti:** Yok — kullanıcı hiçbir şey görmedi. Hata yalnız **ajana** görünür:
  `SettingsScreen.kt` "About row below still has a TODO onClick in HEAD" diyordu.
- **Kök neden:** `onAboutClick` gerçekten bağlanmıştı (satır 476 → `AppNavigation`
  `Routes.ABOUT`); yorum kablolamadan önce yazılmış ve güncellenmemişti. Kodu okuyan
  ajan için bu bir davettir: "bitmemiş iş var" sanıp olmayan işi araştırır.
- **Kanıt:** `rg -n onAboutClick src/android` → 3 kullanım (tanım, satır 476, AppNavigation:933).
- **Neden hiçbir kapı görmedi:** Kapılar derlenmiş davranışı ölçer; **yorumun doğruluğunu**
  ölçen kapı yoktu. Yorum derlenmez, test edilmez, ama okunur.
- **Düzeltme:** Yorum gerçeğe çevrildi (bağlı olduğu ve varsayılanın yalnız geriye dönük
  uyumluluk için olduğu yazıldı).
- **Kapı:** `scripts/ozel/serpinti.py` — TODO/FIXME izlerini üç kovaya ayırır (ÖLÜ / SAHİPSİZ /
  DIŞ) ve "hâlâ var" diyen yorumları `HAYALET` diye işaretler.
- **Kural:** Bir yorum, kodun durumu hakkında iddia kuruyorsa ya kanıtı (dosya:satır) yanında
  olur ya da yazılmaz. "TODO var" demek, kodda TODO olmadığında da yanlış bilgidir.


## H-022 · Süslü sayaç, dizge içindeki `${...}` şablonunda yanlış sayıyordu

- **Sürüm / tarih:** `1.15-ozel.62` (F10 turu), 2026-12-01
- **Belirti:** `HandoffPlan.kt` için dört kez "süslü dengesi +1" — dosya fiilen dengesizdi
  ama **sebebi sayaçtı**. Kullanıcı ekran görüntüsünde de aynı teşhisi gördü.
- **Kök neden:** `strip_code` dizge gövdesini boşaltırken `${` şablon ifadesini bilmiyordu.
  `"... ${x.ifBlank { "yok" }}"` satırında içteki `"` dizgeyi kapatıyor, kalan `{` kod
  sayılıp sayaca ekleniyordu.
- **Kanıt:** `HandoffPlan.kt:111` (eski hâl). Düzeltmeden sonra tüm ağaçta dengesiz
  dosya sayısı **0**; dört kasıtlı vaka (şablon/iç içe/gerçek fazla/gerçek eksik) geçiyor.
- **Neden hiçbir kapı görmedi:** Kapının kendisi arızalıydı; arızasını raporladığı şeyle
  karıştırdık. "Kesin kural" iddiası yalnız denenen vaka kümesi kadar doğru.
- **Düzeltme:** `_skip_template_expr()` — `${` den başlayıp derinlik sayarak kapanış `}` ye
  atlar, içteki dizge/karakter sabitlerini de atlar.
- **Kapı:** `scripts/ozel/kotlin-hizli.py` (kendisi). Dört vaka elle doğrulandı.
- **Kural:** Bir kapı "kesin" diyorsa, dilin **tüm** sözdizimi biçimleriyle sınanmalı —
  özellikle şablon/dizge iç içeliği.

## H-023 · Münazara: tahmin kanıtla eşit oy taşıyordu

- **Sürüm / tarih:** `1.15-ozel.68` sonrası (F19 turu), 2026-12-02
- **Belirti:** Konsey "anlaştı" diyor, ama anlaşma beş modelin **tahmininden** çıkıyor.
- **Kök neden:** Şema her üyeden `basis: evidence|reasoning|guess` ve `falsifier`
  istiyor; `Basis` ayrıştırılıyor (`PositionParser`) ve **karneye** giriyor
  (`MemberScorecard`) — ama `Claim.stances` yalnız duruş taşıdığı için **oy sayımına
  hiç girmiyordu**. "Tahmin" diyen üye, URL gösteren üyeyle birebir aynı ağırlıktaydı.
- **Kanıt:** `StanceMath.verdictOf` yalnız `support/oppose/uncertain` sayıyordu;
  `CouncilModels.kt` `Claim` alanlarında `basis` yok.
- **Neden hiçbir kapı görmedi:** Toplamı doğru hesaplıyordu. Kapılar sayının
  **doğruluğunu** ölçer, **neyi saydığını** değil.
- **Düzeltme:** `Claim.guessVoters` + `StanceMath.markGuesses` (üyenin o iddiadaki
  bütün puanları `guess` ise işaretlenir) + kural: **karşıt oy yokken** çoğunluk
  tamamen tahminden oluşuyorsa karar sayılmaz → `UNRESOLVED`. Payda **küçültülmez**
  (1 kanıtlı oy çoğunluk olmasın diye).
- **Kapı:** ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDebateDefectsTest.kt` (5 vaka: hepsi tahmin, tek zeminli oy,
  muhakeme zeminlidir, puan yoksa cezalandırma, karşıt oy varsa çekişme).
- **Kural:** Bir alan toplanıyorsa, o alanın **neyi temsil ettiği** de karara girmeli.
  Ayrıştırılan ama karar verirken okunmayan alan, süs verisidir.

## H-024 · Başkanın düşürdüğü iddia "anlaşma" sayılıyordu

- **Sürüm / tarih:** aynı tur, 2026-12-02
- **Belirti:** Konsey bir konuda anlaşamıyorken ekran "anlaştılar" diyor ve koşu erken duruyor.
- **Kök neden:** `ClaimMatrix.dropped` (başkanın yerleştiremediği argümanlar) vardı ve
  rapora yazılıyordu; ama `Consensus.converged` onu **okumuyordu**. Tartışmalı iddia
  düşürülünce `contested` boşalıyor, koşu yakınsamış sayılıyordu.
- **Kanıt:** `Consensus.converged` = verdicts + contested + unresolved + ORPHAN kontrolü;
  `dropped` yoktu. `StanceMath.evaluate` matrix.dropped'ı Consensus'a taşımıyordu.
- **Neden hiçbir kapı görmedi:** `dropped` "görünürlük" için eklenmişti, "karar" için
  değil. İki farklı soru tek alanla cevaplanmaya çalışıldı.
- **Düzeltme:** `Consensus.dropped` eklendi, `StanceMath` taşıyor, `converged`/`settled`
  boş olmasını şart koşuyor.
- **Kapı:** ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDebateDefectsTest.kt` (3 vaka).
- **Kural:** Bir şey "kayboldu" diye işaretleniyorsa, o işaret **kararı** da etkilemeli;
  yoksa kayıp sadece rapor süsüdür.

## H-025 · Soru-cevap: cevap tahmin ediliyordu, kanal yoktu

- **Sürüm / tarih:** `1.15-ozel.68` sonrası (F19/F21 turu), 2026-12-02
- **Belirti:** "İletişim" odasında bir soru "cevaplandı" görünüyor, ama üye o soruya
  hiç değinmemiş. Tartışma kapanmış sanılıyor.
- **Kök neden:** Şemada `questions` vardı, `answers` **yoktu**. Sistem cevabı
  uyduruyordu: `matchAnswers(runId, round, member, claim)` — imzası bile `claim` alıyor;
  o turda soru sorulmuş her üyenin **genel iddiası** cevap diye yazılıyordu. Eşleşme
  soru metnine hiç bakmıyordu (`q.to == member && q.round < round` yeterliydi).
- **Kanıt:** `CouncilLiveRegistry.matchAnswers` eski gövdesi; `positionSchema()` eski hâli.
- **Neden hiçbir kapı görmedi:** `question.answer` alanı **doluydu**. Doluluk ölçüldü,
  doğruluk değil.
- **Düzeltme:** `Answer(to,q,a)` + `Answer.matches` (uzun metinde ilk 40 karakter);
  şemaya `answers` + istem satırı; `PositionParser.parseAnswers` (üç alan zorunlu);
  olay zinciri `Position.answers → Positioned.answers → matchAnswers(..., answers)`.
  Eşleşme yoksa cevap **boş kalır**.
- **Kapı:** ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilAnswersTest.kt` (10 vaka).
- **Kural:** Bir alanı sistem **tahmin ederek** doldurabiliyorsa, o alan bir kanal
  değil bir süs. Kanal, kaynağın kendi beyanıdır.

## H-026 · Alan adı hafızadan yazıldı: `q.q` yerine `q.question`

- **Sürüm / tarih:** `1.15-ozel.69` derlemesi, 2026-12-02
- **Belirti:** CI Compile kırmızı: `CouncilLiveRegistry.kt:387:64 Unresolved reference 'q'`.
- **Kök neden:** `QuestionLine` alanı `question`; ben `q.q` yazdım. Veri sınıfını
  açıp okumadan, çağrı yerlerinden **tahminle** alan adı yazdım.
- **Kanıt:** `QuestionLine(round, from, to, question, answer, answeredRound)`.
- **Neden hiçbir kapı görmedi:** `kotlin` kapısı **tip denetimi yapmıyor**
  (K-009: bu cihazda Gradle/JVM yok). `check_calls_for` yalnız **kurucu**
  argümanlarını denetliyor, üye erişimini (`.alan`) değil. Üye erişimi için
  güvenilir bir kural, `it`/lambda alıcısının tipini çözmeyi gerektirir; o
  çözüm olmadan yazılacak kural yanlış-pozitif üretir ve kapıyı susturur.
- **Düzeltme:** `q.question`.
- **Kapı:** YOK — bu kayıt `KAPSIZ`. Telafi: yeni bir veri sınıfının alanına
  dokunmadan önce `rg 'data class <Ad>' -A10` ile **oku**.
- **Kural:** Alan adını çağrı yerinden tahmin etme. Veri sınıfı bir kez okunur,
  sonra yazılır. 13 dakikalık CI turu, 10 saniyelik bir `rg` ile önlenirdi.

## H-027 · Kapıyı denetleyen kapı yoktu: ölü stub + 6 yinelenen yardımcı

- **Sürüm / tarih:** `1.15-ozel.69` turu, 2026-12-02 (H-027)
- **Belirti:** Yok — bu yüzden tehlikeli. `kotlin-hizli.py` **930 → 772 satır**
  indi ve tek bir davranış değişmedi: silinen her şey ölü koddu.
- **Kök neden:** `check_named_args` **iki kez** tanımlıydı (satır 367 ve 503);
  her ikisinin gövdesi de yalnız `return`. Gerçek denetim `check_calls_for`'da
  yaşıyor ve o da **bilerek** uyarı seviyesinde (veri sınıfı alanları ağaç
  genelinde birleştiği için yanlış pozitif üretiyor). Ayrıca 6 yardımcı
  (`_split_top_level`, `_param_list`, `collect_*`) iki kopya hâlinde duruyordu;
  Python'da ikinci kopya kazanır, birinci sessizce ölür.
- **Kanıt:** `python3 scripts/ozel/cift-tanim.py` → 6 çift tanım. Silme sonrası
  `cift-tanim: temiz`; `kapi.py kotlin yapisal test-kalite` yeşil.
- **Neden hiçbir kapı görmedi:** `check_duplicate_members` yalnız **Kotlin**
  dosyalarına bakıyor. `scripts/` dizinini denetleyen hiçbir araç yoktu —
  kapıyı denetleyen kapı.
- **Düzeltme:** Ölü iki stub + 6 yinelenen kopya silindi. Yeni kapı:
  `scripts/ozel/cift-tanim.py` (AST ile `scripts/**/*.py` içinde çift tanım arar,
  `_` ve `__dunder__` hariç). `kapi.py`'ye **zorunlu** kapı olarak bağlandı.
- **Kapı:** `scripts/ozel/cift-tanim.py`
- **Kural:** Bir kapı "kesin kural" diyorsa o kapının **gövdesi** de sınanmalı.
  Boş gövde (`return` ile başlayan fonksiyon) bir kapı değil, bir vaattir.

### Yan düzeltme — aynı turda bulunan gerçek kusur

`check_duplicate_members` **dosya** kapsamlıydı: aynı dosyadaki iki ayrı sınıfın
`prefs`/`key`/`defaultValue` alanları "yeniden tanımlama" sanılıyordu
(`PrefsFields.kt`: `PrefsIntField` + `PrefsLongField`). Ölçüm: `--all` modunda
2 400+ "KESİN sorun", neredeyse tamamı bu yüzden yanlış pozitif.
Düzeltme: karşılaştırma artık **sınıf gövdesi** kapsamında (tür bildirimi
kendi kapsamını açar). `PrefsFields.kt` temizlendi.

## H-028 · Ad tabanlı argüman denetimi denendi ve REDDEDİLDİ (ölçümle)

- **Sürüm / tarih:** `1.15-ozel.70` sonrası, 2026-12-02
- **Belirti:** Yerelde görünmeyen hata: `CouncilRoomsTest` `claim = …` yazıyordu,
  imza `answers` olmuştu; 13 dakikalık CI turu yandı.
- **Amaç:** `matchAnswers(…, claim = …)` (imzası `answers`) sınıfını **yerelde**
  yakalamak. `check_calls_for` bunu görmüyor; `check_named_args` zaten boş stub.
- **Denenen:** `scripts/ozel/cagri-denetimi.py` — ağaçtaki tüm `fun X(…)` ve
  `class X(…)` parametrelerini toplar; bir çağrıda yazılan ad **hiçbir** tanımda
  yoksa ihlal der. Teori: ad çakışması kümeyi büyütür, kural daha çok susar,
  yani yanlış pozitif olmaz.
- **ÖLÇÜM (teori yanlış):**

  | Aşama | İhlal |
  |---|---|
  | ilk hâli | **5 730** |
  | `@ColumnInfo(name = …)` annotasyonu silindikten sonra | **5 274** |
  | ad **tek** tanımlıysa konuş kısıtı | **177** |

  Kalan 177 de yanlış: `number(page = …)`, `ex(params = …)`, `request(url = …)`
  gibi **kütüphane / yerel lambda / yansıma** çağrıları bizim ağaçta aynı adlı
  bir fonksiyona denk geliyor.
- **Kanıt:** üç ölçüm (5 730 → 5 274 → 177) ve kalan örneklerin hepsi
  kütüphane/lambda çağrısı: `number(page=)`, `ex(params=)`, `request(url=)`,
  `sig(exit=)`, `voices(raw=)`.
- **Kök neden:** ad çözümlemesi (hangi `request`?) **tip bilgisi** ister.
  Tipli çözümleme olmadan bu kural yanlış pozitif üretir; yanlış pozitif üreten
  kapı geliştirici tarafından kapatılır — o zaman hiçbir şey yakalamaz
  (koddaki eski yorum bunu zaten söylüyordu, ben tekrar öğrendim).
- **Karar:** kapı **yazılmadı**, dosya silindi. `--all` sayısı 177 olsaydı bile
  %100'ü yanlış pozitif olduğu için kırmızı yapılamazdı.
- **Kapı:** YOK — bu kayıt `KAPSIZ`. Telafi: `matchAnswers` gibi **imza
  değiştiren** bir düzenlemede `rg '<eskiParametre>' src/android/app/src/test`
  ile testleri tara (10 saniye, bugünün 13 dakikasını önlerdi).
- **Kural:** Ad tabanlı denetim, tip çözümlemesi olmadan **kapı olamaz**.
  Bu sınıf için tek gerçek çözüm `kotlinc`. Ve `kotlinc` bu cihazda çalışmıyor
  (H-029).

## H-029 · `kotlinc` bu cihazda çalışmıyor: yerel tip denetimi İMKÂNSIZ

- **Sürüm / tarih:** `1.15-ozel.70` sonrası, 2026-12-02
- **Belirti:** `java -version` bile çalışmıyor:
  `Failed to mark memory page as executable - check if grsecurity/PaX is enabled`
- **Ölçüm (tahmin değil):**

  | Deneme | Sonuç |
  |---|---|
  | `java -version` | ❌ aynı hata |
  | `java -Xint -version` | ❌ |
  | `-XX:+UseSerialGC` / `-XX:-UseCompressedOops` / `-XX:TieredStopAtLevel=1` / `-Xms16m` | ❌ hepsi |
  | Python'da `mmap(PROT_EXEC)` | ✅ **çalışıyor** |

  Yani kısıt Python'un `mmap`'inde değil; JVM'in kendi bellek yönetiminde
  (kod önbelleğini W^X geçişiyle `mprotect` etmesi PRoot altında düşüyor).
- **Kök neden:** JVM kod önbelleğini `mprotect(PROT_EXEC)` ile açıyor; PRoot
  bu geçişi düşürüyor (başlangıç mesajı PaX/grsecurity'ye işaret ediyor).
  Python'un `mmap`'i aynı bayrağı başarabiliyor — yani kısıt JVM'e özgü.
- **Kanıt:** üstteki 4 satırlık ölçüm tablosu; `java` `/usr/bin/java`
  (java-21-openjdk) ve `/opt/kotlinc` mevcut ama hiçbiri başlamıyor.
- **Sonuç:** `/opt/kotlinc` **var** ama ölü. `kotlinc`'e dayanan **hiçbir** plan
  bu cihazda yürütülemez. `06-TAM-DENETIM.md` §11'deki **1. madde** (*"kotlinc
  ile yerel tip denetimi"*) bu yüzden **geçersiz** — belge düzeltildi.
- **Kapı:** YOK — bu kayıt `KAPSIZ`. Telafi: tip hataları **yalnız** CI'da
  görünür; bu yüzden CI turu = 13 dk. Azaltmanın tek yolu yerel değil,
  **commit öncesi `rg` ile imza kontrolü** (H-028 telafisi).
- **Kural:** "Yerel derleme yok" (K-009) bir tercih değil, **ölçülmüş bir
  zorunluluk**. K-009'un gerekçesi artık kanıtlı: JVM çalışmıyor.

## H-030 · CI önbelleği: 10 GB boşa akıyordu (ölçüm 4 koşu)

- **Sürüm / tarih:** `1.15-ozel.72`→`.75`, 2026-12-02
- **Belirti:** GitHub Actions önbelleği **9,97 GB / 10 GB** — tavanın %99,7'si.
  14 önbelleğin 11'i Gradle'dı, hiçbiri bir diğeriyle eşleşmiyordu.
- **Kök neden (tek satır):** `key: gradle-${{ hashFiles('src/android/**/*.gradle.kts', …) }}`
  `**` her build dosyasını hashler; `app/build.gradle.kts` içindeki `versionCode`
  her sürümde değişir → **her commit yeni 1 GB'lık klasör**. `restore-keys: gradle-`
  zaten eşleştiği için geri yükleme çalışıyordu: yalnız **yazma** boşa gidiyordu.
- **Kendi hatam:** `apk.yml`'de **üç** `actions/cache` adımı var (Compile/Unit/APK);
  yalnız birini düzelttim → 3 farklı formül → 3 ayrı kopya. Tam olarak
  düzeltmeye çalıştığım hatayı yeniden ürettim.
- **Ölçüm (dört koşu, aynı runner sınıfı):**

  | Deney | Önbellek | Compile | Unit | APK | Toplam |
  |---|---|---|---|---|---|
  | A · eski anahtar 3 formülde, `build/` her işte | 10,0 GB | 2,5 | 3,0 | 8,5 | 15,0 dk |
  | B · yeni anahtar, `build/` yalnız APK | 3,6–5,1 GB | 3,6 | 2,4 | 10,7 | 18,1 dk |
  | C · yeni anahtar, `build/` yalnız APK (2.) | 5,1 GB | 3,5 | 4,7 | 10,5 | 19,9 dk |
  | **D · anahtar TEK, `build/` her işte** | **5,1 GB** | **2,3** | **2,7** | **6,5** | **~11,5 dk** |

- **Ders:** disk tasarrufu **anahtar formülünden** gelir, `build/`i dışlamaktan
  değil. Dışlamanın bedeli 5 dakikaydı. Anahtar aynı olunca üç iş **aynı**
  önbelleği okur → tek kopya, hem hız hem tasarruf.
- **Düzeltme:** üç anahtar tek formüle eşitlendi; `build/` her işte;
  `org.gradle.caching=true` repo `gradle.properties`'e taşındı (CI'da 3 kopyaydı);
  Xmx 2048→4096; audit/ozel-guard/slice-gate'e `paths-ignore` (security.yml'e
  **eklenmedi**: dokümana yapıştırılmış anahtar gerçek sızıntı).
- **Yeni kapı:** `ci-saglik.py` §3b — aynı önekli önbellek anahtarları **farklı
  formülde** ise uyarır. Kasıtlı bozuk girdiyle (`git show 26f98c9`) sınandı.
- **Kanıt:** 14 önbellek silindi (9,97 → 0,00 GB), ardından 4 ölçüm koşusu.
- **Kapı:** ölçüm betiği cihazda (var/minis/shared/araclar/ci-saglik.py — depoda tutulmuyor), ama kuralın kendisi depoda: `.github/workflows/apk.yml` (önbellek anahtarları). 2026-12-03: atıf yalnız cihaz yolunu gösterdiği için CI'da `scripts/ozel/hata-defteri.py` kırmızı yandı — kapı yolu **depo içinde** olmak zorunda.
- **Kural:** Önbellek anahtarı yalnız **bağımlılıkla** dönmeli, sürüm numarasıyla
  değil. Ve aynı iş akışındaki tüm cache adımları **tek** formül kullanmalı —
  aksi hâlde her formül ayrı bir 1 GB kopya üretir.

## H-031 · Kısmi akış düşmesinde sohbet yarım kalıyordu (otomatik devam yok)

- **Sürüm / tarih:** `1.15-ozel.71` (37151), 2026-12-02
- **Belirti:** *"arada bir stream closed hatası"* — yanıtın bir kısmı geldikten
  sonra soket düşüyor, sohbet yarım kalıyor. Kullanıcı ekranda değilse bunu
  ancak çok sonra fark ediyor.
- **Ölçüm (tahmin değil):** sağlayıcı katmanı **iyi**: aynı sağlayıcıda
  1/2/4 sn tekrar (`AUTO_RETRY_DELAYS_SEC`), hesap soğuma (`ProviderPool`),
  grup yedeği (`buildFallbackProviders`), ve kısmi düşme `canResume` bırakıyor.
  Eksik olan tek şey: **kendiliğinden devam**. Yalnızca "Devam et" düğmesi vardı.
- **Kök neden:** `canResume` üç ayrı durumda `true` olur — (1) kısmi düşme,
  (2) kullanıcı Durdur, (3) tur tavanı. Otomatik devam **yalnız** (1)'de
  doğrudur ama kod "hangi durum" bilgisini tutmuyordu, yalnız "devam edilebilir
  mi" bayrağını tutuyordu.
- **Düzeltme:** `agent/PartialDropResume.kt` (saf çekirdek, 7 test) +
  `ChatViewModel._lastRunExit` + `maybeAutoResumePartialDrop()` — bir kez dener,
  1,5 sn bekler (sağlayıcı tekrar merdiveniyle aynı mantık).
- **Kanıt:** `PartialDropResumeTest` 7/7; CI Compile ✅ Unit ✅ APK ✅.
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/agent/PartialDropResumeTest.kt`
- **Kural:** Bir bayrak birden çok nedenden `true` oluyorsa, karar bayrağa değil
  **nedene** bakmalı. `canResume` tek başına yetmez.

## H-034 · `check_duplicate_members`: kapsam + uzantı fonksiyonu yanlış pozitifi

- **Sürüm / tarih:** `1.15-ozel.82` (37162), 2026-12-03
- **Belirti:** `NativeOffload.kt` "temiz" derlenirken kapı KIRMIZI:
  `` `DataInputStream()` bu dosyada zaten tanimli ``. Dosyada öyle bir üye yok —
  dört **uzantı fonksiyonu** var (`private fun DataInputStream.readLEInt()`).
- **Kök neden (iki kusur):**
  1. **Uzantı fonksiyonu:** regex `fun` sonrası ilk tanımlayıcıyı ad sanıyordu;
     `fun DataInputStream.readLEInt()` satırında ad `DataInputStream` çıkıyordu.
     Dört uzantı aynı "ad"a düştüğü için birbirini eziyordu.
  2. **Kapsam:** karşılaştırma **dosya** kapsamlıydı; aynı dosyadaki iki ayrı
     sınıfın aynı adlı alanları çakışma sayılıyordu (`PrefsFields.kt`).
- **Kanıt:** sentetik vaka (`probe/T1.kt`): aynı sınıfta `fun foo()` iki kez →
  yakalandı; iki ayrı sınıfta `foo` → yakalanmadı (doğru); iki uzantı
  fonksiyonu → yakalanmadı (doğru). Düzeltme öncesi üçü de yanlıştı.
- **Düzeltme:** ad `(` öncesindeki **son** tanımlayıcı; kapsam sınıf gövdesi
  (tür bildirimi kendi kapsamını açar). `_rel()` ile repo dışı yol çökmüyor.
- **Kapı:** `scripts/ozel/kotlin-hizli.py` (`check_duplicate_members`)
- **Kural:** Kapsamlı bir kural yazarken "aynı ad iki kez geçebilir mi?"
  sorusu **her iki eksende** sorulur: hangi kapsamda (dosya/sınıf) ve hangi
  ad (alıcı tipi mi, üye adı mı).

## H-035 · Kaynak dosyada HAM NUL baytı (2 dosya)

- **Sürüm / tarih:** `1.15-ozel.83` (37163), 2026-12-03
- **Belirti:** Yok — bu yüzden tehlikeli. `grep` bu dosyalar için
  "binary file matches" diyor ve **içeriği hiç göstermiyordu**; iki dosya
  aramalarda görünmez kalıyordu (`MountedFoldersStore.kt`, `MarkdownClipboard.kt`).
- **Ölçüm:** `src/` altında 2 dosya, toplam 3 ham `\x00` baytı.
- **Kök neden:** Yer tutucu/ayırıcı olarak string içine gerçek NUL yazılmış
  (`"\x00CODE\x00"`, `trimmed.contains('\x00')`). Kotlin derliyor, ama dosya
  artık "metin" değil: `sed`/`patch` satırı bozabilir, editör çöp sayabilir.
- **Kanıt:** `python3 -c` ile `src/` taraması: 2 dosya / 3 bayt; düzeltme
  sonrası 0 dosya. Kasıtlı NUL'lu `probe/N.kt` kapıyı kırmızıya çevirdi.
- **Düzeltme:** `\u0000` kaçışı — **çalışma anındaki değer aynı**, dosya metin
  kalıyor.
- **Yeni kapı:** `kotlin-hizli.check_foreign` ham NUL'u yakalar (kasıtlı
  bozuk dosyayla sınandı).
- **Kapı:** `scripts/ozel/kotlin-hizli.py`
- **Kural:** Kaynak dosya her zaman düz metin olmalı. İkili yer tutucu
  gerekiyorsa kaçış dizisiyle yaz.

## H-036 · Ölü kod kapısı 337 dedi, gerçek 239 — yorum silici kodu yiyordu

- **Sürüm / tarih:** `1.15-ozel.88` (37168), 2026-12-03
- **Belirti:** `olu-kod.py` "337 fonksiyonun üretimde çağrısı yok" dedi.
  İlk örneği elle açtım: `PRootKernel.installMountWriteGuards` — **satır 391'de
  çağrılıyor**. Kapı yanlış söylüyordu.
- **Ölçüm:** `PRootKernel.kt` 1 188 satır; `strip_comments` sonrası **809**.
  Yani **379 satır gerçek kod** yorum sanılıp silinmiş.
- **Kök neden:** iki regex:
  ```python
  re.sub(r"/\*.*?\*/", " ", text, flags=re.S)   # blok yorum
  re.sub(r"//[^\n]*", " ", text)                # satır yorum
  ```
  `/*` bir **dizge** içinde de geçebilir (`"${'$'}prefix"/*)` — bir shell `case`
  kalıbı) ya da bir **satır yorumunun içinde** (`// /* keys not in desired`).
  Regex bunu ayırt edemez; bir sonraki `*/`e kadar her şeyi siler — dosyada
  120 satırlık bir blok dahil.
  Silinen kod içindeki **çağrılar** kayboldu → fonksiyonlar "ölü" göründü.
- **Kanıt:** düzeltme sonrası `strip_comments` satır sayısını **birebir** koruyor
  (`1188 → 1188`, `22073 → 22073`); 337 → **239**'a düştü; üç sandbox kurulum
  fonksiyonu listeden çıktı.
- **Düzeltme:** tek geçişli **durum makinesi** — dizge (`"` / `'` / `"""`),
  satır yorumu, iç içe blok yorumu ayrı izlenir; blok yorumu satır sayısını
  koruyacak şekilde `\n` ile değiştirilir.
- **Kapı:** `scripts/ozel/olu-kod.py` (bilgi kapısı — kırmızı yapmaz)
- **Kural:** Metin işleyen her araç **dizgeyi ve yorumu** ayırt etmek zorunda.
  H-022 (Kotlin `${}` sayacı) ile aynı sınıf; bu ikinci kez. Regex ile "yorum
  sil" yazmak, en sık tekrarlanan kendi hatamız.

## H-038 · "Ölü fonksiyon silindi" derken gövdesi kaldı — `main` derlenemez oldu

- **Sürüm / tarih:** `1.15-ozel.90` (37170), 2026-12-03
- **Belirti:** `main` ve `entegrasyon/urun-v2` CI'da **Compile kırmızı**:
  `ChatViewModel.kt:5570:13 Expecting member declaration` × 8,
  `:app:kspGithubDebugKotlin` düştü. Android lint de aynı dosyada çöktü.
  Yayın adımı hiç koşmadı → `.90` yayınlanamadı.
- **Kök neden:** `295fbb9` ("7 ölü private fonksiyon silindi") içinde
  `private fun effectiveAgentHistory(): List<LLMMessage> =` **tanım satırı**
  silindi, **gövde satırı** (`RequestContextBuilder.outbound(...)`) kaldı.
  Kalan satır sınıf gövdesinde çıplak ifade oldu.
- **İkinci kök neden:** fonksiyon "çağıransız" değildi — `CtxInvarianceTest`
  onu **yansımayla** çağırıyor (`F.callPrivate(vm, "effectiveAgentHistory")`).
  Ölü-kod taraması metinde arama yaptığı için yansıma çağrısını göremedi.
  Fonksiyon silinseydi test de düşerdi.
- **Neden hiçbir yerel kapı görmedi:** parantez/süslü dengesi bozulmadı
  (`kotlin` kapısı yeşil), `kapi.py` **19/21** dedi. Bu sınıfı yakalayan tek
  şey gerçek derleme — o da yalnız CI'da.
- **Düzeltme:** fonksiyon, "ölçüm kancası, üretim yolu değil" notuyla geri
  kondu; `FallbackTriggerClassificationTest`'te silinen `resolveNextFallbackProvider`
  metnini sabitleyen iddia kaldırıldı (o fonksiyonun gerçekten çağıranı yoktu).
- **Denenip vazgeçilen kapı:** yetim gövde denetimi (sınıf gövdesinde çıplak nitelikli
  çağrı). 943 dosyada sıfıra indirilemedi: önce 19 474, sonra 213, 164, 6, 2 —
  her tur yeni bir dilbilgisi biçimi (çok satırlı `class X(` başlığı, `= if (...)`
  devamı, `X::class` literali, `CancellationException("...")` sonrası üye).
  **Yanlış pozitif üreten kapı kapatılır** kuralı gereği eklenmedi.
- **Kanıt:** CI koşusu 47102535717 — Compile işi `144240304919` 8 hata satırı
  (`ChatViewModel.kt:5570`), lint işi `144240304812` aynı dosyada düştü, Unit
  tests ve APK adımları `skipped`. Düzeltmeden sonra yerel `kapi.py` 19/21 ve
  `harita` blokları yeniden üretildi; gerçek derleme kanıtı CI'da.
- **Kural:** (1) Yansımayla çağrılan üyeler ölü-kod taramasında "çağıransız"
  görünür — silmeden önce `callPrivate`/`getDeclaredMethod` ara.
  (2) "Tanım satırını sil" elle yapılan bir işlemse gözle doğrula; yerel kapı
  bunu görmez, CI derlemesi görür. (3) Yeşil `kapi.py` derleme demek değil.
- **Kapı:** yeni kapı yok (bilinçli, yanlış pozitif oranı yüksek). Yakalayan mevcut kapı: `.github/workflows/apk.yml` → `:app:kspGithubDebugKotlin`.

## H-039 · Sahipsiz TODO izleri (serpinti kapısı yeşil kalsın)
- **Sürüm / tarih:** 1.15-ozel.119 (2026-12-06)
- **Belirti:** `serpinti.py` 8 izi SAHİPSİZ sayıyordu; kapı kırmızı. İzlerin
  yedisi **bilerek** açılmış TODO (WebApp girişi gizli; SameSite uygulanmıyor),
  biri iOS tarafında çevrimdışı çözülemez not.
- **Kök neden:** bilinçli erteleme, kayda bağlanmadığı için "sahipsiz" görünüyor.
  Sahipsiz iz = ajanın nereye gideceğini bilmediği iz.
- **Kanıt:** `scripts/ozel/serpinti.py` çıktısı 2026-12-06: 1 ÖLÜ + 8 SAHİPSİZ.
- **Neden hiçbir kapı görmedi:** kapı **vardı** (serpinti) ve tam da bunu yakaladı;
  eksik olan kayıttı, ölçüm değil.
- **Düzeltme:** her iz bu kayda bağlandı (H-039). WebApp girişi açıldığında /
  SameSite yazıldığında iz kaldırılır; kayıt kapanır.
- **Kapı:** `scripts/ozel/serpinti.py` (CI: `kapi.py serpinti`).
- **Kural:** Bilerek ertelenen her iz **kayda bağlanır**. Bir TODO'nun kimliği
  (H-nnn) yoksa ajan onu ya siler ya sonsuza erteler; ikisi de kayıp.
- **Durum:** açık (bilinçli erteleme) — KAPSIZ değil.


---

## H-040 · "Tek doğruluk kaynağı" ilan edilen belge, koda karşı hiç ölçülmemişti

- **Sürüm / tarih:** 1.15-ozel.206 (2026-12-12)
- **Belirti:** Kullanıcı 85 kurallı bir cihaz kataloğu ve 10 kategorili bir depo kataloğu getirdi;
  her ikisi de kendini "tek doğruluk kaynağı" ilan ediyor, kataloğa uymayan bölümü "kısıtlı moda"
  alacağını söylüyordu.
- **Kök neden:** Belge **niyeti** yazıyordu, **ölçümü** değil. Koda karşı ölçüldüğünde 85 kuralın
  15'i VAR, 36'sı KISMI, 28'i YOK, 6'sı doğrulanamadı. "Kısıtlı mod" kodda hiç yok; o hâliyle
  yürürlüğe girse 90 ekranın hepsi kendi kuralıyla kısıtlı sayılırdı.
- **Kanıt:** `docs/ozel/katalog/katalog-triyaj.md` (85 satır, her "VAR" için dosya:satır).
  Depo kataloğunda da aynı: "VERSION dosyası çelişiyor" dedi, VERSION dosyası yok; gerçek çelişki
  README/FORK'ta ve 199 sürüm derindi.
- **Neden hiçbir kapı görmedi:** belge ile kod arasında karşılaştırma yapan adım yoktu. `harita`
  kodu okuyordu ama **belgenin ne iddia ettiğini** okumuyordu.
- **Düzeltme:** katalog **envanter** olarak bağlandı (`katalog` kapısı, iki yönlü); triyaj ve
  düzeltme belgesi depoda; reddedilen iki kural (C.8 sessiz dil düşürme, C.2 30 gün pasiflik)
  gerekçesiyle katalogdan çıkarıldı.
- **Kapı:** `scripts/ozel/katalog-denetim.py` (`scripts/ozel/kapi.py` katalog), `--kendini-sina` 5/5.
- **Kural:** "Tek doğruluk kaynağı" diyen belge, koda karşı **tek komutla** ölçülebilir olmalı.
  Ölçülemiyorsa o belge kaynak değil, temennidir.

## H-041 · Aynı yolun iki harf biçimi: bir belge "PR kabul etmiyoruz" diyordu

- **Sürüm / tarih:** 1.15-ozel.206 (2026-12-12)
- **Belirti:** Depoya PR açmak isteyen kişi iki farklı şablon görebiliyordu: bu çatalın şablonu
  (PR kabul eder) ve upstream'in şablonu ("bu depo PR kabul etmiyor, aynadır").
- **Kök neden:** `.github/PULL_REQUEST_TEMPLATE.md` ve `.github/pull_request_template.md` aynı yolun
  iki harf biçimiydi. Harf duyarsız dosya sisteminde (macOS/Windows varsayılanı) biri sessizce
  ezilir; `git status` "değişmedi" der. GitHub hangisini göstereceğini belgelemiyor.
- **Kanıt:** `git ls-files | tr 'A-Z' 'a-z' | sort | uniq -d` → 1 çakışma; `CONTRIBUTING.md` ise
  "bu depo PR kabul ediyor" diyor.
- **Neden hiçbir kapı görmedi:** hiçbir denetim yolları **harf duyarsız** karşılaştırmıyordu.
- **Düzeltme:** upstream şablonu silindi; `harf-cakismasi` kapısı eklendi (4835 dosya, 0 çakışma).
- **Kapı:** `scripts/ozel/harf-cakismasi.py`; harf duyarlı ortamda senaryo kurulamazsa "atlandı" der,
  sahte "geçti" demez.
- **Kural:** iki yol yalnız harfte farklıysa biri **ölüdür**; hangisinin kalacağına insan karar verir,
  ama varlığı makine görür.

## H-042 · Elle yazılan belgenin sayıları doğruydu ama **doğrulanmıyordu**

- **Sürüm / tarih:** 1.15-ozel.206 (2026-12-12)
- **Belirti:** `belge-gecikme` BUILDING.md'yi gecikmiş işaretledi (kaynakları ondan sonra 272 kez
  değişmiş). Elle bakıldı: tablo **doğruydu** — JDK 17, compileSdk 36, targetSdk 35, minSdk 26,
  Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0.
- **Kök neden:** belge doğruydu ama onu **okuyan** bir adım yoktu; bir sonraki gradle sürümünde
  sessizce yanlışlanacaktı.
- **Neden hiçbir kapı görmedi:** gecikme ölçümü "kaynak değişti" der, "değer tutuyor mu" demez.
  İkisi farklı soru.
- **Kanıt:** `python3 scripts/ozel/build-iddia.py` → 7 iddia, 7 kaynak değeri, uyumlu;
  `belge-gecikme --liste` BUILDING.md'yi 217 kaynak commit ile işaretledi (2026-12-12).
- **Düzeltme:** `build-iddia` kapısı eklendi: BUILDING.md'deki 7 iddia gradle dosyalarından okunan
  7 değerle karşılaştırılır; `--kendini-sina` 3/3. Tabloya "bu tablo denetlenir" notu eklendi.
- **Kapı:** `scripts/ozel/build-iddia.py` (`scripts/ozel/kapi.py` build-iddia).
- **Kural:** donmuş sayı yazan belge, o sayıyı **okuyan** bir adım getirir. Gecikme ölçümü yetmez;
  gecikme "eskimiş olabilir" der, iddia kapısı "çelişiyor" der.

## H-043 · Ekip `NO_PLAN` ile hiç başlamıyordu: model rol yazıyordu, parser ada bakıyordu

- **Sürüm / tarih:** 1.15-ozel.216 (2026-12-14)
- **Belirti:** Kullanıcı "ekiplere görev ver" dedi; ekip hiç başlamadan
  *"The orchestrator produced no plan for this task."* ile kapandı.
- **Kök neden:** Orkestratör JSON'u **doğru** üretiyordu (üç modelle doğrulandı:
  `deepseek` ×2, `nemotron-ultra` — üçü de geçerli JSON döndü). Ama `assignee`
  alanına **rol anahtarı** (`engineer`, `researcher`) ya da sıra harfi (`A`, `B`)
  yazıyordu. `TaskLedgerParser` yalnız **üye adına** tam eşleşme arıyordu;
  hiçbir satır eşleşmeyince `plan` boş kaldı ve `TeamLoop` boş planı
  `NO_PLAN` saydı.
- **Kanıt:** `TeamLoop.kt:433` eski hâli `participants.firstOrNull { it == assignee }`.
  Model çıktısı: `{"plan":[{"step":"...","assignee":"engineer"}]}`.
- **Neden hiçbir kapı görmedi:** hata **çalışma zamanında** ve **model çıktısına
  bağlı**; derleme kapıları ve tip denetimi model çıktısını görmez. Testler de
  elle yazılmış `assignee` değerleri kullanıyordu (hep tam ad).
- **Düzeltme:** `PlanAssignee` (yeni, saf): dört kademeli eşleştirme —
  tam ad → ad içinde (≥3 krkt) → **rol** → tek üye. Rol eşleşmesi kilit:
  modelin "engineer" yazması doğru bir cevaptır, onu reddetmek kusurlu tasarımdı.
- **Yan bulgu:** "ad içinde geçme" kademesi **tek harfle** çalışınca yanlış
  atama yapıyordu: `"A"`, "Yazılım Mimarı" içinde `a` geçtiği için eşleşiyordu.
  En az 3 karakter koşulu eklendi. Yanlış atama, eşleşmemekten kötüdür.
- **Kapı:** `src/android/app/src/test/java/com/openminis/app/agent/team/PlanAssigneeTest.kt`
  (10 test) + `src/android/app/src/main/java/com/openminis/app/agent/team/PlanAssignee.kt`.
  Kalıcı kural: **modelin ürettiği
  serbest metin, koda bağlanmadan önce normalize edilmeli** — "ad yazar"
  varsayımı bir varsayımdır, ölçülmedikçe kural değildir.
- **Kural:** eşleşmeyen satır **sıradaki üyeye atanmaz**; rastgele atama
  uydurmadır (kullanıcının açık yasağı).
