# Karar Defteri — Minis X

Bu dosya, **benim verdiğim** ve geri alınabilir teknik kararların kaydıdır.
Amaç: kullanıcıya "hangisini seçelim" diye sormamak; kararı gerekçesiyle verip buraya yazmak.
Geri dönüşü olmayan şeyler (veri silme, yayın etiketi taşıma, para harcama, dış servise veri gönderme)
buraya yazılıp yine de onay istenir.

Format: `K-<no> · tarih · karar · gerekçe · geri alma`

---

## K-001 · 2026-11-29 · `test-kalite` kapısı `kapi.py`'ye bağlandı
- **Karar:** `scripts/ozel/test-kalite.py` `GATES` tablosuna `zorunlu=False` (uyarı kapısı) olarak eklendi.
- **Gerekçe:** Ölçüldü — gerçek repoda **0 ihlal · 2 uyarı**. Zorunlu yapmak bugün kırmızı üretmez ama
  mevcut 2 tanılama testi bilinçli olarak uyarı seviyesinde kalmalı. Uyarı kapısı yeni ihlali bildirir,
  tur yakmaz.
- **Doğrulama:** `python3 scripts/ozel/kapi.py test-kalite -v` → `1/1 geçti · 0 uyarı · 1.8s`.
- **Geri alma:** `kapi.py` içindeki `test-kalite` satırını sil.

## K-002 · 2026-11-29 · `imagerepro/` 17 `@Ignore` **olduğu gibi bırakıldı**
- **Karar:** Hiçbirine dokunulmadı.
- **Gerekçe:** İlk hipotezim ("unutulmuş olabilir") **yanlıştı** — elle bakıldı: 17'sinin tamamı
  `@Ignore("known gap P-a1: …")` biçiminde, kayıt kimliğiyle gerekçeli. Bunlar "bugün geçmeyen,
  istenen davranış" testleri; kasıtlı olarak kırmızıya dönmez hâlde tutuluyor. Bu **doğru desen**,
  kaldırmak CI'da kırmızı üretir ve bilgi kaybettirir.
- **Geri alma:** Gerek yok.

## K-003 · 2026-11-29 · `Thread.sleep(150)` OAuth testleri **değiştirilmedi**
- **Karar:** `mcp/oauth/McpOAuthGuardsTest` ve `McpOAuthSignInTest` içindeki 150 ms beklemeler kaldı.
- **Gerekçe:** Toplam 4 dosyada 19 `Thread.sleep` var; en risklisi OAuth akışı. Koşul beklemeye çevirmek
  10 satır ama akışı ellediğimde regresyon riski, kazancın (CI'da 300 ms) çok üstünde. Politika olarak
  **yeni testlerde yasak**; mevcutlara dokunulmaz (bkz. K-004).
- **Geri alma:** Gerek yok.

## K-004 · 2026-11-29 · Test yığınında "politika, kod değil"
- **Karar:** 81 dosyadaki `runBlocking`, 33 dosyadaki duvar saati, 24 dosyadaki eksik `@Config`
  **toplu değiştirilmez**.
- **Gerekçe:** 6 821 testin dokunulması, tek tek doğrulanamayacak bir değişiklik. Kazanç yalnız
  gelecekteki testlerde. Politika: yeni testlerde `runTest` + `Clock` enjeksiyonu + `@Config(sdk=…)`
  zorunlu; `test-kalite` bunu zamanla ölçer.
- **Geri alma:** Gerek yok.

## K-005 · 2026-11-29 · Skill seçimi otomatikleştirildi
- **Karar:** 45 skill için makine-okunur indeks yazıldı (`/var/minis/workspace/skills/skills-index.json`,
  üretici `skill-index.py`). `skill-routing` skill'ine §0 eklendi: iş türü → faz → en fazla 3 skill,
  `gecersiz` olanlar hiç açılmaz.
- **Gerekçe:** Kullanıcı "şunu kullan" demeyecek; seçim benim sorumluluğumda olmalı ve **tekrarlanabilir**
  olmalı (aynı iş türü aynı skill kümesini açmalı). Markdown tablosu bunu garanti etmiyordu.
- **Doğrulama:** `skill-index.py --dogrula` → diskte 45 · indekste 45 · ölü yol yok.
- **Geri alma:** `skill-routing` §0 bloğunu sil; `skills/skills-index.json` dosyasını sil.

## K-006 · 2026-11-30 · Yol haritası dört katmana ayrıldı; parite kalıcı katman oldu
- **Karar:** `docs/ozel/YOL-HARITASI.md` yazıldı. Plan artık A (ürün: F3→F8), **B (platform paritesi)**, C (kalite/otomasyon),
  D (altyapı) olarak dört katman. Parite, tek seferlik iş değil **kalıcı faz (P3)**.
- **Gerekçe:** Ölçüm — `src/shared` **0 dosya**, yani KMP yok; iOS **1 040 Swift** / **377 test**, Android 1 733 Kotlin.
  Bugüne kadarki planların hiçbiri iki platformu birlikte ele almadı. Bu, tek başına en büyük kör noktaydı.
- **Yapılan (plan değil, kod):** `scripts/ozel/parite.py` yazıldı, `kapi.py`'ye **zorunlu** kapı olarak bağlandı.
  İlk 3 davranış ölçüldü ve **zaten eşit** çıktı: oturum yuvası 6=6 · ebeveyn başına alt iş 3=3 · kuyruk 10=10.
  `--kendini-sina` 1/1 (sapma senaryosu kırmızı veriyor). Gerçek koşu **3/3**.
- **Neden KMP'ye geçmiyoruz:** 1 733 Kotlin + 1 040 Swift'i tek modüle indirmek çalışan ürünü aylarca durdurur;
  parite kapıyla korunur, refactor'la değil (YOL-HARITASI §5).
- **Geri alma:** `kapi.py`'den `parite` satırını sil; `scripts/ozel/parite.py`'yi sil.

## K-007 · 2026-11-30 · Faz kimliği ile sürüm numarası ayrıldı
- **Karar:** Sürüm = bir sonraki boş `versionCode`; faz = plan kimliği (`F3`, `P3`…). İkisi eşlenmez.
- **Gerekçe:** `.59` numarası F3 (Kayıt diski) için ayrılmıştı ama model-sağlığı işine gitti; `1.15-ozel.59/37139`
  bugünkü gerçek. Numarayı plana bağlamak, her ara sürümde planı bozar.
- **Geri alma:** Gerek yok.

## K-008 · 2026-11-30 · F3 zaman çizgisi ayrı dosyaya, kırpma sayılarak
- **Karar:** `timeline.json` ayrı dosya (`run.json`'ın içine gömülmedi); `MAX_BYTES = 64 KB`,
  `DETAIL_LIMIT = 80`; tavan aşılırsa **en yeni satırlar** kalır, düşen sayısı `dropped`'a eklenir.
- **Gerekçe (ölçüm):** plan 500 satırı ~20 KB tahmin ediyordu; ölçüm **~110 bayt/satır → ≈55 KB**.
  `run.json` koşu listesinde her açılışta ayrıştırılıyor; 55 KB'ı oraya gömmek listeyi yavaşlatırdı.
  Ayrı dosya, ayrı maliyet. 900 satırlık sınır senaryosunda **507 korunur / 393 sayılır** (Python aynası).
- **Alternatifler ve neden elendi:** (a) gzip — CPU'ya yaz, kazanç 3×, koşu sonunda bir kez okunuyor, gereksiz;
  (b) Room tablosu — şema göçü riski, tek okuyucu için fazla; (c) sınırsız dosya — bellek/disk sızıntısı.
- **Geri alma:** `TIMELINE` sabitini ve iki fonksiyonu sil; `record()`/çağrı yerleri etkilenmez.

## K-009 · 2026-11-30 · Cihazda derleme/test imkânsız — telafi politikası
- **Karar:** Bu cihazda Kotlin derlemesi denenmeyecek (JVM PRoot'ta başlamıyor; ölçüm plan §9).
  Yerel doğrulama = `kapi.py` statik kapıları. Yeni **saf** algoritmalar ayrıca Python aynasıyla doğrulanır.
- **Gerekçe:** `java -version` → `Failed to mark memory page as executable`; `-Xint` de aynı.
  Bu, "yerel yeşil ≠ derlenir" sınıfının **kalıcı** sebebi; artık tahmin değil, ölçüm.
- **Sınırı:** Python aynası **davranışı** kanıtlar, **sözdizimini** kanıtlamaz. Bu yüzden yeni Kotlin'de
  KDoc/lenge tuzaklarına karşı `kotlin-hizli` kapısı zorunlu tutuldu.
- **Geri alma:** Gerek yok.

## K-010 · 2026-11-30 · Derleme GitHub'da; test filtresi `agent/team`'i de kapsıyor
- **Karar:** Cihazda JVM başlamadığı için (K-009) derleme ve test **GitHub Actions**'ta koşuyor.
  Doğrulama akışı: `compile-check/*` dalına push → `apk.yml` **debug** dispatch (yayın yapmaz, version-gate atlanır).
- **Düzeltilen boşluk:** `Fork tests` adımı yalnız `--tests 'com.openminis.app.ozel.*'` koşuyordu =
  785 test dosyasının 23'ü. `agent/team` (10 dosya, saf JVM, Android importu yok) kapsam dışıydı;
  F3'te yazılan `CouncilTimelineCodecTest` **hiç koşmadı** ama iş "yeşil" göründü (koşu 46329156593).
  Artık `--tests 'com.openminis.app.agent.team.*'` da var → 354 test.
- **Ölçüm:** önce 3 kırmızı çıktı (aşağıdaki K-011), düzeltmeden sonra **354 test · 0 kırmızı**,
  `Compile gate` ve `Assemble APK (debug)` yeşil (koşu 46331474659).
- **Kalan boşluk:** 785 testin **431'i** hâlâ yalnız gecelik `upstream-tests` işinde ve orası
  `continue-on-error` — yani hiçbir şeyi durdurmuyor. Kapsamı genişletmek ayrı bir karar (süre maliyeti).
- **Geri alma:** `apk.yml`'deki ikinci `--tests` satırını sil.

## K-011 · 2026-11-30 · `TaskLinks.orphans` ters çalışıyordu — kod düzeltildi, test değil
- **Karar:** `orphans` artık `createdBy != "user"` istiyor. Test **değiştirilmedi**, kod değişti.
- **Gerekçe:** Kullanıcının elle eklediği işin tek gerçek işareti `createdBy = "user"`
  (`TaskHallScreen:449`). Modelin açtığı kaynaksız iş `"chair"`/`"council"`/üye adı taşıyor.
  Eski kod `createdBy.isBlank()` istiyordu: modelin deliğini saklıyor, kullanıcının işini delik sayıyordu.
  Testin beklentisi (2 kaynaksız) niyetle uyuşuyordu.
- **İki bayat test de güncellendi** (kod değil): `CouncilDigestTest` settled 2→1 (kendi `open` iddiasıyla
  çelişiyordu; "kapalı+açık=toplam" iddiası eklendi), `CouncilTimelineTest` 24→25 (off-by-one).
- **Ders:** kırmızı bir test, "testi koda uydur" demek değildir. Her üçünde önce **hangisi doğru**
  sorusu soruldu; ikisinde test, birinde kod yanlıştı.
- **Geri alma:** `git revert` ilgili commit.

## K-012 · 2026-11-30 · F4 karne: yalnız sayar, veri yoksa `null`
- **Karar:** `MemberScorecard` hiçbir iddiayı "kapandı/açık" diye sınıflandırmaz (İ1). `sourcelessEvidence`/`points`
  pozisyon verisi yoksa **`null`** döner; ekran "bu koşuda kaynak ölçülmedi" yazar (İ4) — `0` yazmak
  "baktım, yok" demek olurdu.
- **Gerekçe:** Karar `StanceMath`'in işi; karneye kopyalanırsa raporla karne çelişir (`.56` dersi).
  Canlı koşu kaydında pozisyon verisi tutulmuyor → o yolda kanıt sütunu bilinmiyor, uydurulmuyor.
- **Ölçüm:** CI 361 test · 0 kırmızı; `Compile gate` + `Assemble APK (debug)` yeşil.

## K-013 · 2026-11-30 · `check_balance` tanımlıydı, çağrılmıyordu
- **Karar:** `kotlin-hizli.py` içindeki `check_balance` artık her dosyada çağrılıyor.
- **Gerekçe (ölçüldü):** F4'te `scoreLine` sonrası fazla bir `}` yerel kapıdan **geçti**; CI compile gate
  48 saniyede yakaladı = 1 boşa tur. Fonksiyon dosyada vardı, çağrısı yoktu.
  Kasıtlı hata ile sınandı: dosyaya `}` eklenince `süslü dengesi -1` veriyor.
- **Ders:** "kapı var" ≠ "kapı koşuyor". Her yeni kural, **kasıtlı ihlalle** sınanmalı; yoksa dekoratif.

## K-014 · 2026-11-30 · F5 müdahale: çekirdek saf tutuldu, UI ayrı iş
- **Karar:** F5'in riskli kısmı (kullanıcı notu → prompt → konsensüs) **saf** `UserSteer` olarak yazıldı ve
  `CouncilLoop`'a tek bir varsayılan parametreyle bağlandı. Alt panel (düğmeler, metin kutusu) **ayrı committe**.
- **Gerekçe:** Bu fazın tek gerçek riski İ2 ihlali. Onu negatif testle kilitlemek, UI'yi de aynı committe
  değiştirmekten daha değerli: UI hatası görünür (ekran bozulur), İ2 ihlali görünmez (rapor "konsensüs" der).
  `steer` varsayılanı boş olduğu için mevcut çağrı yerlerinin hiçbiri değişmedi.
- **Kanıt:** `UserSteerTest` negatif testi — aynı matris, görüşlü ve görüşsüz `StanceMath.evaluate` →
  aynı `unanimous/decided/contested`. `UserSteer`'ın `ClaimMatrix`'e yazan metodu yok.
- **Ölçüm:** CI koşusu — Compile ✅ · Unit tests ✅ · Assemble APK(debug) ✅.
- **Geri alma:** `CouncilLoop`'tan `steer` parametresini ve kullanımını sil; `UserSteer.kt` bağımsız kalır.

## K-015 · 2026-11-30 · F5 paneli: tek kaynak `LiveRun.steer`, "yeter" iki dokunuş
- **Karar:** Ekran ve koşu **aynı** `LiveRun.steer` nesnesini kullanır (`steerOf(runId)`). "Yeter, sentezle"
  düğmesi iki dokunuş ister. Panel yalnız canlı koşuda çizilir.
- **Gerekçe:** İki kopya tutmak (ekranın kendi state'i + koşunun okuduğu) "yazdım ama gitmedi" sınıfını üretir
  ve bu hata **sessizdir** — kullanıcı notunu yazdığını sanır, üyeler hiç görmez. Tek dokunuşla bitirmek ise
  yarım turun cevaplarını çöpe atar; iki dokunuş, `stopAsked` deseninin aynısı ve geri alınabilir.
- **Not:** "Yeter" mevcut turu **iptal etmez**, tur sonunda sentezle biter. Yarıda kesilen tur, kayıtta
  "3 tur sürdü" derken 3. turun cevabının olmaması demek olurdu.
- **Ölçüm:** CI Compile ✅ · Unit tests ✅ · Assemble APK(debug) ✅.

## K-016 · 2026-11-30 · F7 derinlik: kural hazır, kablolama **kapı yüzünden** ayrı tur
- **Karar:** `SwarmPlanner`'a `ACTIVE_DEPTH = 1` eklendi; devretme izni artık **tek** yerde
  (`mayDelegate(depth)`), ret metni de oradan geliyor. `HelperConfig.depth` alanı eklendi (varsayılan 1).
  **Kablolama (ChatViewModel'e yazmak) yapılmadı.**
- **Neden kablolanmadı — ölçüldü:** `ChatViewModel.kt`'ye dokunulduğu anda `kotlin` kapısı üç ayrı
  **yanlış pozitif** üretti ve push'u engelledi:
  1. `KDoc linki ayristirmayi bozar` × 24+ ad — hepsi HEAD'de de aynı; kapı yalnız **değişen** dosyayı
     taradığı için bugüne kadar görünmemişti (aynı sınıf: `HelperRunner.kt`'de 2 tane vardı, düzeltildi).
  2. `buildAssistantPartsJson bu dosyada zaten tanimli` — **hata değil, aşırı yükleme**: iki imza farklı
     (`(parts, toolBlockMeta)` ve `(parts)`); CI Compile gate aynı ağacı yeşil derledi.
  3. `parantez dengesi +3` / `süslü dengesi -2` — dosyada fiilen `3249/3249` süslü var; tarayıcı
     desenkronize oluyor.
- **Gerekçe:** 19 bin satırlık dosyayı, üçü de yanlış olan üç kapıyı memnun etmek için biçimlendirmek
  (24 KDoc linkini backtick'e çevirme denemesi 115 satır diff üretti) **kanıtsız bir onarım** olurdu.
  Kural ve alan hazır; sıradaki iş kapıyı düzeltmek, sonra tek satırlık kablolama.
- **Sıradaki adım (ölçülebilir):** (a) çift tanım kontrolü **imza** karşılaştırsın (ad + parametre listesi),
  (b) KDoc link kontrolü yalnız gerçekten çözülemeyen linki göstersin, (c) parantez tarayıcısı ham string
  ve yorumları doğru atlasın — her biri kasıtlı ihlal + kasıtlı aşırı yükleme vakasıyla sınanacak.
- **Kablolama planı (hazır, tek commit):** `HelperConfig.depth` → `ChatViewModel.agentDepth` →
  iki çocuk kurma yerinde `depth = agentDepth + 1` → dispatcher `mayDelegate(agentDepth)` →
  istemdeki `delegationOffered` aynı kuraldan.
- **Ölçüm (bu commit):** yerel `kapi.py` 15/15 yeşil.

## K-017 · 2026-11-30 · Kapı onarıldı, sonra kablolama yapıldı (K-016 kapandı)
- **Karar:** K-016'daki üç yanlış pozitif **kaynağında** düzeltildi; ardından derinlik kablolandı.
  `SwarmPlanner.ACTIVE_DEPTH = 2` (kullanıcı onayı: bir lider kendi işçisini açabilir, torun açamaz).
- **Kapı onarımları (her biri kasıtlı vakayla sınandı):**
  1. `_eksik_import.check_kdoc_links`: `[Foo.bar]` geçerli referanssa **artık kırmızı değil**;
     tuzak olan `[F0.5]` (noktayla ayrılan parça tanımlayıcı değil) hâlâ kırmızı. `[a..b]` aralık sayılır.
  2. `kotlin-hizli.check_duplicate_members`: anahtar **ad + parametre listesi**. `f(a, b)` ile `f(a)`
     aşırı yükleme sayılır; gerçek çift tanım (`f(a)` iki kez) kırmızı kalır.
  3. `kotlin-hizli.strip_code`: kaçış **tüketilerek** atlanıyor (eski `text[i-1] != "\\"` iki ters bölüde
     dizgeyi kapatmıyor, dosyanın kalanını yutuyordu → "parantez +3"). Doğrulandı: `"C:\\"` içeren dosyada
     denge 0; gerçek fazla `}` → −1; eksik `}` → +1.
- **Kablolama:** `HelperConfig.depth` → `ChatViewModel.agentDepth` → iki çocuk kurma yerinde `depth = +1`
  → çalıştırıcı `mayDelegate(agentDepth)` → `AgentTools.delegateAllowed` (şema) → istemdeki
  `delegationOffered`. Dört yer, **tek** fonksiyon.
- **Neden `delegateAllowed` şart oldu:** izin veren yer ile şemayı çizen yer ayrı kalsaydı, ikinci kademe
  açıldığında çalıştırıcı izin verirken şema aracı gizler, model "yok" sanardı — sessiz özellik kaybı.
- **Ölçüm:** yerel `kapi.py` 15/15; `ChatViewModel.kt` değişmişken `kotlin` kapısı **yeşil** (K-016'nın
  engellediği hâl).

## K-018 · 2026-12-01 · Ajan serpintisi ölçüldü, kapı uyarı seviyesinde

- **Kaynak:** Google Developers Blog, "Agent Distraction" (2026-11-06). Ölçüm: kodda kalan
  `TODO(bug/...)` izleri ajanı yanıltıyor; oturum başına +%70 adım, +%77 jeton, +%105 bekleme.
- **Bizde ölçüm:** `src/` içinde **9** yorum izi (satıcı dizinler `deps/`, `cppjieba`, `katex` hariç):
  0'ı bir kayda bağlı, 0'ı ölü, 9'u sahipsiz. Google'ın spesifik arıza sınıfı (kapalı bilet kovalamak)
  bizde **yok** — çünkü hata izleyicisi değil `HATA-DEFTERI.md` kullanıyoruz ve TODO'lar bilet numarası taşımıyor.
- **Gerçek arıza sınıfı bizde başka:** (a) sahipsiz etiket (ajan nereye gideceğini bilmiyor),
  (b) **eski yorum** (H-021). İkincisi gerçekleşmişti.
- **Karar:** `scripts/ozel/serpinti.py` yazıldı, `--kendini-sina` 7/7. `kapi.py`'ye **uyarı** olarak
  bağlanacak (zorunlu değil), çünkü 9 sahipsiz izin çoğu meşru (özellik anahtarı açıklaması).
  Zorunlu kapıya çevirmek için önce etiketlerin kayda bağlanması gerekir.
- **Etiket kuralı:** `TODO(ad)` / `TODO [ad]` biçimindeki ad bir **konudur**, kayıt değildir.
  Yük taşıyan TODO gerekçesini yazar (`sameSite` örneği: neden uygulanmadığı 3 satırda).

## K-019 · 2026-11-30 · F8 çekirdeği: muhasebe, kabuk havuzu, ofis ölçeği
- **Karar:** F8'in üç saf parçası yazıldı ve üretim yoluna bağlandı (RunLedger, ShellPool, OfficeGrid.folds).
- **Gerekçe:** F6 dersi — yazılıp çağrılmayan sınıf ölü koddur; üç parça da çağrı noktasıyla aynı turda geldi.
- **Doğrulama:** `python3 scripts/ozel/kapi.py --seri korpus` 1/1; yerel kapılar 15/16 (1 uyarı: serpinti, önceden var).
- **Geri alma:** Üç sınıfı ve çağrı noktalarını sil; `CouncilLoop` eski bütçe akışına döner.
- **Karar:** F8'in üç saf parçası yazıldı **ve üretim yoluna bağlandı** (F6'nın dersi: yazılıp
  çağrılmayan sınıf ölü koddur).
  1. `RunLedger` — koşu jeton defteri. `CouncilLoop` her turun harcamasını buraya yazar; `%80`de
     **bir kez** `CouncilEvent.BudgetWarned` yayılır, tavan aşılınca `CouncilStop.TOKENS` +
     `CouncilOutcome.stopReason` (rapora da girer: "kaç jeton, ne kadar kaldı").
  2. `ShellPool` — kabuk slotları + 1 GB **sert** bellek tavanı. `GlobalShellThrottle.awaitRoom`
     artık **önce bellek** sorar: boş RAM < 600 MB ise yeni kabuk sıraya girer. Prob `-1` ise
     (okunamadı) **engellemez** — ölçüm hatası kullanıcının hatasına çevrilmez. Ölçüm `MinisApp`'te
     bağlanır (kütüphane bağımsız sınıfa `Context` sızdırmadan).
  3. `OfficeGrid.folds/foldLabel/swarmHeader` — 24 üye ilk sayfada gösterilir, kalanı
     `13–24 üye (12)` diye **sayılarak** katlanır. `FloorTab` bunu kullanır.
- **Neden "reddetme" değil "sıraya alma":** reddetmek ajanı boş tur yakmaya iter; sıraya almak
  gerçekten çalışır. Yalnız sıra da dolarsa (`MAX_WAITING`) ret + sebep.
- **Kapı bir gerçek hata daha buldu:** `strip_code` ters tırnak (`` ` ``) dalı yoktu; test adındaki
  `'` karakter sabiti sanılıp süslü parantez yutuluyordu (`GlobalShellThrottleTest` "-1 süslü",
  dosyada 86/86). Düzeltildi, kasıtlı vakalarla sınandı.
- **Ölçüm:** yerel `kapi.py` 15/16 (1 uyarı: `serpinti` — önceden var olan TODO kayıtları).

## K-020 · 2026-12-12 · Cihaz kataloğu **envanter** olarak bağlandı, kural olarak değil
- **Karar:** Kullanıcının 85 kurallı cihaz kataloğu `docs/ozel/katalog/` altına arşivlendi; kapıya
  bağlanan kısmı yalnız **envanter**: `docs/ozel/katalog.json` + `katalog-denetim.py`.
- **Gerekçe:** Koda karşı ölçüldü — 85 kuralın **15'i VAR, 36'sı KISMI, 28'i YOK, 6'sı
  DOĞRULANMADI**. Katalog "katalogda olmayan bölüm kısıtlı moda alınır" diyor ama "kısıtlı mod"
  kodda yok; bu hâliyle yürürlüğe girse 90 ekranın hepsi kendi kuralıyla kısıtlı sayılırdı.
- **Kapı iki yönlü:** kod→katalog (kayıt dışı ekran) ve katalog→kod (hayalet bölüm). 80'den az
  ekran görürse KÖR (exit 2). `--kendini-sina` 5/5.
- **Geri alma:** `kapi.py`'den `katalog` satırını sil, `docs/ozel/katalog.json`'u bırak.

- **Doğrulama:** `python3 scripts/ozel/katalog-denetim.py` 90 ekran · 30 bolum · temiz; `--kendini-sina` 5/5.

## K-021 · 2026-12-12 · Team 2.0 rol anahtarları çevrildi, katalog çevrilmiş anahtar taşır
- **Karar:** Paketin 54 rol anahtarının 49'u bu projede yoktu; `TeamRoleAlias` tek çeviri noktası
  olarak yazıldı (55 giriş → 16 gerçek rol). `TeamTemplateCatalog` yalnız **çevrilmiş** anahtar taşır.
- **Gerekçe:** Doğrudan yazılsa (1) `MemberToolBelt.rolePreset` `null` döner → çağıran genel kemer
  verir ("güvenlik denetçisi" tam yetkiyle çalışır), (2) arayüzde `supply_chain_auditor` gibi ham
  anahtar görünür — şartnamenin kendi yasakladığı şey.
- **Kapı:** `rol-kapsam` — 66 yuva → `TeamRoles` rolü **ve** `MemberToolBelt` kemeri; `--kendini-sina` 4/4.
- **Geri alma:** üç dosyayı sil, `kapi.py`'den `rol-kapsam` satırını kaldır.

- **Doğrulama:** `python3 scripts/ozel/rol-kapsam.py` 66 yuva · 16 rol · temiz; `--kendini-sina` 4/4.

## K-022 · 2026-12-12 · "Yaz ve unut" yerine **okuyan adım**: dört yeni denetim
- **Karar:** Belge/kayıt yazmak yetmiyor; her sayıyı okuyan bir adım şart. Eklenenler:
  `surum-iddia` (README/FORK sürüm satırı ↔ `build.gradle.kts`), `harf-cakismasi` (aynı yolun iki
  harf biçimi), `build-iddia` (BUILDING.md sürüm tablosu ↔ gradle), `belge-gecikme`.
- **Gerekçe (ölçüldü):** README `1.15-ozel.7` (37007) derken gerçek `.206` (37286) idi — **199 sürüm**;
  FORK "73 commit ileride" derken gerçek 475; `.github/`'de `PULL_REQUEST_TEMPLATE.md` (bu çatal) ve
  `pull_request_template.md` (upstream: "PR kabul etmiyoruz") aynı yolun iki biçimiydi.
- **İlke:** bir sayıyı sabit yazdıysan onu **okuyan ve kırmızı yanan** bir adım yoksa o sayı yoktur.
- **Geri alma:** ilgili satırları `kapi.py`'den sil.

- **Gerekçe:** Olculdu: README .7 (37007) derken gercek .206 (37286) idi = 199 surum; FORK '73 commit' derken gercek 475.
- **Doğrulama:** `python3 scripts/ozel/kapi.py surum-iddia harf-cakismasi build-iddia` 3/3 geçti; 4835 dosya → 0 çakışma.

## K-023 · 2026-12-12 · Üretilen belge katmanı üçe ayrıldı: harita / atlas / yaşam
- **Karar:** `docs/harita` (kod ağacı, dilim, kural, izin), `docs/atlas` (ayar, araç, şablon, bağlantı,
  özellik→fayda), `docs/yasam` (sürüm, değişiklik, bağımlılık, şema, yenilik, istek, dosya, karar, hata,
  kapı, açık iş, sağlık, mimari). Üçü de **kaynaktan** üretilir; `--check` bayatsa kırmızı.
- **Gerekçe:** Kullanıcı "dışarıdan biri repo'ya baktığında her şeyi güncel görmeli" dedi. Elle yazılan
  harita ikinci günde yalan söyler; üretilen harita yalan söyleyemez çünkü üreteç ile disk ayrışırsa CI
  kırmızı yanar.
- **Ölçüm:** atlas ilk hâli 78 sn'ydi (28 anahtar × ~1000 dosya ayrı tarama). Tek geçiş + önbellek → 7 sn.
  **Kapı yavaşsa kapatılmaz, ölçülür.**
- **Geri alma:** `docs/atlas`, `docs/yasam` klasörlerini ve iki üreteci sil.

- **Doğrulama:** `python3 scripts/ozel/atlas.py --check` ve `yasam.py --check` temiz; 20 sayfa üretildi; koşu 49014870616.

## K-024 · 2026-12-12 · Belge politikası: elle / üretilen / sabit — ve **gecikme** ölçümü
- **Karar:** `docs/belge-politikasi.json` her belgeyi sınıflar. `elle` yazılan belgenin **kaynakları**
  listelenir; kaynak belgeden sonra 12+ commit (veya 14+ gün) değiştiyse belge **GEÇ KALMIŞ** sayılır.
- **Gerekçe:** "Bayat" ile "geç kalmış" aynı şey değil. Bayat = kimse bakmadı; geç kalmış = belgenin
  anlattığı kaynak değişti, belge değişmedi → belge artık **yanlış** şey söylüyor. README/FORK tam bu
  sınıftaydı.
- **Yalnız yaş kırmızı değil:** hiçbir şey anlatmayan belge kendiliğinden eskimez; yaşı tek başına
  kırmızı yapmak kapıyı gürültüye boğar.
- **Müdahale:** geç kalan belgeyi ölçüp yazmak ajanın işi; kullanıcı "şunu güncelle" demeyecek.

- **Doğrulama:** `python3 scripts/ozel/belge-gecikme.py --liste` → 2 belge geç kalmış (BUILDING, KARAR); shallow kopyada 0 ihlal.
- **Geri alma:** `docs/belge-politikasi.json` sil, `kapi.py` satirini kaldir.

## K-025 · 2026-12-12 · Sözleşmelerin çekirdeği artık üretiliyor (`00-CEKIRDEK.md`)
- **Karar:** 24 sözleşme "önce `00-CEKIRDEK.md` okunur" diyordu, o dosya hiç üretilmiyordu;
  içerik uydurulmadı, `sozlesmeler.json`'dan okunuyor.
- **Gerekçe:** 25 belgede 25 kırık bağlantı vardı; okuyan kişi olmayan dosyaya gönderiliyordu.
- **Doğrulama:** `sozlesme_uret.py --check` 28 dosya güncel; kırık bağ 25 → 0.
- **Geri alma:** `sozlesme_uret.py` içindeki `cekirdek_md()` çağrısını kaldır.

## K-026 · 2026-12-12 · "Şirket anayasası" → **uygulama/ekip anayasası**, 180 → 24 post
- **Karar:** Kullanıcının 180 üyeli şirket belgesi projeye uyarlandı: 10 alan, 24 post,
  5 çalışma grubu (`AnayasaOrg`). Adlandırma "şirket"ten çıktı — ortada şirket yok, uygulama var.
- **Gerekçe (altı ölçülmüş mantık hatası):** (1) kural 3 eskalasyon istiyor ama hedef yok,
  Hukuk/Pazarlama/Güvenlik/Risk'in üst yönetimde koltuğu yok; (2) kural 6 "doğrudan talep yok"
  diyor, kodda `ask_teammate` 18 rolün hepsinde; (3) 180 ÷ 5 = 36 dalga, bütçeye sığmaz;
  (4) 7 araçtan 4'ü kodda yok → 5 üye sıfır araca düşer, 120 üye kısmi; (5) 65 üye "rapor"
  üretiyor ama `file_write`'ı yok; (6) rol serbest metin → kemer çözülemez, üye tam kemer alır.
- **Korunan:** `Yasak:` fikri (belgenin en değerli alanı) — `rules` içinde `YAPMA:` önekiyle.
  Ayrı alan açmak şema+göç demekti; önek bugün çalışıyor ve kapı denetliyor.
- **Kapı:** `anayasa-kapsam` — yedi kural (rol, araç, yasak, grup tavanı, ad eşsizliği,
  belge postunun yazabilmesi, kural sayısı). `--kendini-sina` 6/6.
- **Kesilen 156 ünvan silinmedi:** her biri kalan bir postun kuralı/yasağı içinde alt görev.
- **Geri alma:** `AnayasaOrg.kt` + `anayasa-kapsam.py` sil, `kapi.py` satırını kaldır.

- **Gerekçe:** 180 uyeli sirket belgesi koda karsi olculdu: 6 mantik hatasi (eskalasyon hedefi yok, 36 dalga, 4 arac yok, 65 uye ciktiyi yazamiyor).
- **Doğrulama:** `python3 scripts/ozel/anayasa-kapsam.py --kendini-sina` 6/6 geçti; 24 post → 0 ihlal.
