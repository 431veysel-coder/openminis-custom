# SIRADAKİ İŞLER — tek tek tanımlı (2026-12-06 · .118 sonrası)

> Bu belge **iş tanımı** listesidir: her madde için amaç, çıktı, kabul ölçütü
> (kanıt) ve risk. Uygulamadaki **görev sırası çipi** bu 23 maddeyi gösteriyor.
> Kural: kanıtı olmayan madde kapanmaz (`durum` kapısı kırmızı yanar).

---

## DALGA 11 — Ortam: Ubuntu geçişi

**Neden bu dalga ilk:** bugünkü en pahalı kısıt "JVM yok → her özellik 1–2 ek
CI turu". Bu kısıt libc seçiminden doğuyor (Alpine musl). Ubuntu glibc ile
kalkabilir. Ama **önce ölçüm**, sonra kod — bu depoda kural.

### g58 — ÖLÇÜM: misafirde `assembleDebug` süresi

| | |
|---|---|
| Amaç | "Yerel derleme mümkün mü" sorusunun **sayıyla** cevabı. Kararın tamamı buna bağlı. |
| Yöntem | PRoot + `ubuntu-base-24.04.3` (`29.87 MB`, ağ ölçüldü: ~15 sn indirme) → `apt install openjdk-21 gradle unzip` (843 MB, ölçülmüş) → depoyu kopyala → `./gradlew assembleDebug --offline`. |
| Çıktı | Süre (dakika), RAM tepe noktası, başarılı/başarısız, engel varsa tam hata. |
| Kanıt | Ekran/log çıktısı + `time` sonucu. Sayı yazılı olmadan madde kapanmaz. |
| Risk | Gradle dosya kilidi/PRoot yavaşlığı; `aapt2` aarch64 gerekebilir (bizde var mı ölçülür). |
| Eşik | **<10 dk** → yerel derleme gerçek. **10–30** → yalnız apt/python değeri. **>30** → Ubuntu isteğe bağlı, Alpine varsayılan kalır. |

### g54 — `GuestDistro` arayüzü + `AlpineDistro`

| | |
|---|---|
| Amaç | 49 `apk` referansını (14 dosya) **tek seçim noktasına** indirmek. `if` serpmek bu depoda daha önce çürüdü (g35 dersi). |
| Çıktı | `interface GuestDistro { packageManager; installCmd(pkgs); mirrorHost; rootfsDirName; libc; userAddCmd }` + `AlpineDistro` uygulaması + `Distros.current`. |
| Kabul | Davranış **değişmez**: tüm mevcut testler yeşil, `kapi.py` yeşil, APK boyutu ±20 KB. |
| Risk | `ChatViewModel` içindeki 8 istem metni ("apk add …") — bunlar arayüzden metin üretmeli. |

### g55 — Ubuntu kök boru hattı

| | |
|---|---|
| Amaç | Alpine APK'ya gömülü (3.68 MB); Ubuntu gömülürse +26 MB. **İndirmeli** kur (Termux deseni kanıtlı). |
| Çıktı | İndirme (kısmi devam + `Range`), SHA256 doğrulama, boyut kontrolü, iptal, ilerleme akışı. |
| Kabul | Sahte sunucu testi: yarım indirme → devam; bozuk SHA → red + anlaşılır hata; ağ kesintisi → tekrar dene. |
| Risk | 30 MB mobil veride kopabilir (Termux yorumunda aynı dert yazılı). Kısmi devam zorunlu. |

### g56 — İki kök dizin + seçim ekranı + çıkarma ölçümü

| | |
|---|---|
| Amaç | Alpine ve Ubuntu yan yana; kullanıcı seçer. Varsayılan **Alpine** (APK davranışı değişmesin). |
| Çıktı | `files/alpine-rootfs` + `files/ubuntu-rootfs`, seçim ekranı (boyut + "ne kazanırım" satırı), çıkarma ilerlemesi, süre kaydı. |
| Kabul | İki kök arasında geçiş yapılınca shell doğru rootfs'te açılıyor; çıkarma süresi **sayı olarak** ekranda. |
| Risk | Eski kullanıcı verisi (`/var/minis` bağları) iki kökte de aynı olmalı — `SessionMounts` değişmez. |

### g57 — apt yolu

| | |
|---|---|
| Amaç | Ubuntu'da `apt` gerçekten çalışsın. |
| Çıktı | `sources.list` → `ports.ubuntu.com` (TR aynası ölçüldü: 200/1.42 s), `ca-certificates`, `dpkg -f install` onarımı, kök olmayan kullanıcı profili, `TZ`/`localtime`. |
| Kabul | Misafirde `apt-get update && apt-get install -y python3` başarılı; ekran görüntüsü + çıktı. |
| Risk | Üç klasik hata: yanlış ayna / DNS / `TMPDIR`. Üçü için de teşhis satırı yazılmalı (`TermuxDoctor` sınıfı). |

---

## DALGA 12 — Arayüz: sohbet ekranı

**Neden:** kullanıcı "onların sohbet ekranı daha gelişmiş" dedi; ölçüm de bunu
doğruluyor — ama eksik çoğunlukla **sunum**, yetenek değil.

### g60 — Alt ajan canlı çubuğu

| | |
|---|---|
| Amaç | Bizde alt ajan **görünmüyor**; kullanıcı ne çalıştığını bilmiyor (güven kaybı). |
| Çıktı | Besteci üstünde ince şerit: aktif alt ajan sayısı, adı, son aracı, geçen süre; dokununca liste. |
| Kabul | Bir alt ajan koşarken şerit görünür, bitince kaybolur; iki ajan adları ayrı. |
| Risk | `AgentJobRegistry` üyeyi görmüyor — `SubAgentActivityTracker` üzerinden beslenecek (g42 ile aynı iş). |

### g61 — Kullanım grafiği + jeton atfı

| | |
|---|---|
| Amaç | "Kime kaç jeton gitti" sorusu her hafta soruluyor; bugün yalnız toplam sayı var. |
| Çıktı | Zaman serisi (gün/hafta), oturum/ model / üye kırılımı; maliyet tahmini opsiyonel. |
| Kabul | Grafik boş veride "veri yok" der, sıfır çizmez (bu depoda yasak: 0 ≠ ölçüm). |
| Risk | Veri kaynağı `MemberScorecard.reportedTokens` **null** olabilir — "sağlayıcı söylemedi" ayrı satır. |

### g62 — GoalSheet (hedef)

| | |
|---|---|
| Amaç | Plan adımları var, **amaç** yok. Uzun soluklu iş "ne için" bağlamını kaybediyor. |
| Çıktı | Hedef metni + tamamlanma ölçütü + duraklat/devam/tamamla; plan çipiyle bağ. |
| Kabul | Hedef yokken çip görünmez; hedef varken her istem turunda tek satır olarak girer. |
| Risk | İstem şişmesi — tek satır + 200 karakter tavanı. |

### g63 — ProgressiveTrim (kademeli budama)

| | |
|---|---|
| Amaç | Bugün eşikte **toplu** budama: ya hep ya hiç. Sonuç: bağlam bir anda %90→%60 düşüyor, model bağlamı kaybediyor. |
| Çıktı | Her turda en az değerli parçayı seçip azar azar at; korunanları işaretle (son N tur, araç sonuçları, kanıtlar). |
| Kabul | %70→%90 arasında en az 3 kademe; tek hamlede %20'den fazla düşüş yok. |
| Risk | "En az değerli" yanlış seçilirse kanıt kaybolur — `ContextThresholds` + kanıt işareti zorunlu. |

### g64 — ModelBrandResolver

| | |
|---|---|
| Amaç | Aynı sağlayıcı 3 ekranda 3 farklı renk/ikonla görünüyor. |
| Çıktı | Tek çözümleyici: sağlayıcı adı → renk + ikon + kısa ad; tüm ekranlar oradan. |
| Kabul | `rg` ile 3 eski renk tablosunun kaldığı doğrulanır; ekran görüntüsü. |

### g66 — SoulPromptEditorScreen
Amaç: SOUL.md'yi uygulama içinde düzenleme (ikon, glif, önizleme). Bugün dosya
yolu + `minis-config`. Kabul: yazınca aynı oturumda geçerli olur; geri alınabilir.

### g65 — LogcatPanelScreen
Amaç: cihaz testi bugün `android-shizuku-cli` ile yapılıyor; uygulama içinde
olmalı. Kabul: filtre (tag/seviye), duraklat, paylaş; `com.minis.x` satırları
öne çıkar. Risk: log okuma izni — Shizuku yoksa "erişim yok" der, çökmez.

### g67 — LifecycleHooksScreen
Amaç: açılış/kapanış betiği. Kabul: kanca hata verirse **uygulama açılmaya
devam eder** (kanca uygulamayı bloklamaz), hata loglanır.

---

## DALGA 13 — Kapılar

### g48 — `check_announced_tools`
Amaç: istemde adı geçen araç şemada yoksa CI kırmızı. Bizde bu sınıf **üç kez**
ısırdı (`plan`, `VirtualScreenHost.brief`, `TeamStore.delete`). Kabul: kasıtlı
bozuk vaka kırmızı yanar (`--kendini-sina`), mevcut ağaç yeşil.

### g49 — Mimari cırcır
Amaç: yeni dosya ≤800 satır; tavandaki dosyalar baseline'da **yalnız küçülebilir**.
`ChatViewModel` 1 238 KB'yi büyütmek imkânsız olur. Kabul: baseline tek yönlü
(düşürmek ✅, yükseltmek ❌), `--update-baseline` sadece düşürür.

---

## ALTYAPI — sandbox sertleştirme

| # | İş | Kabul ölçütü |
|---|---|---|
| g46 | `StaleTempSweeper` | Yalnız `<rootfs>/tmp` + `/var/tmp`; symlink **takip edilmez**; 24 saatten yeni dosya korunur; 200 MB sahte çöp temizlenir, workspace'e dokunmaz. |
| g47 | `ShellDeathTail` | HEAD 1 KB + TAIL 2 KB; proot'un "error:" satırı ölü çıktının **başında** bulunur (tail-only bunu kaybediyordu). |
| g50 | `PRootArgv` tek kurucu | 4 elle yazılmış kopya → 1; argv eşitliği testi (parametreli). |
| g52 | androidTest | `PRootKernel` boot + `RootfsManager` kurulum cihazda koşar; g37'nin kanıtı olur. |
| g51 | `offload/` bölünmesi | 26 KB tek dosya → yetenek başına; her handler için en az 1 test. |

---

## ÖLÇEK — g43 `ChatViewModel` bölme

Bugün **1 238 KB / ~22 000 satır** tek dosya. Onlarda aynı kod **107 parça**
(en büyüğü 110 KB). Üç adım:

1. **Kavram haritası** — dosyayı kavramsal bloklara ayır (Prompt / Send /
   ToolTurn / Load / Persist / SubAgent / Shell), her bloğun satır aralığı yazılı.
2. **İlk parça: Prompt + Send** — en bağımsız ikisi; `ext` dosyasına taşı,
   davranış değişmez, testler yeşil.
3. **Kalan + cırcır baseline'ı** — g49 ile birlikte: taşındıkça baseline düşer,
   geri büyüme imkânsız.

---

## Sıra mantığı (neden bu sıra)

1. **g58 önce**: yanlış varsayımla 3 dalga yazmak en pahalı hata olurdu.
2. **g54 küçük ve davranışsız**: geçişin tüm yükünü taşıyan arayüz, riski sıfır.
3. **Arayüz dalgası ortada**: ortam işi CI'ya bağlı, arayüz işi yerel — paralel
   yürüyebilir; kullanıcıya görünen değer burada.
4. **Kapılar g48/g49 araya sıkıştırıldı**: her yeni dosyada tekrar etmesinler
   diye g43'ten **önce** gerekli.
5. **g43 en son**: bölme, taşınacak kodu sabitlemeden yapılmaz — önce özellikler
   yerine otursun.
