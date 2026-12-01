# YOL HARİTASI — Minis X

> **Damga:** 2026-12-01 · zemin sürüm `1.15-ozel.60` / 37140
> Etiketler: `ÖLÇÜLDÜ` (komutla doğrulandı) · `HESAP` (ölçümden türetildi) · `TAHMİN`.
> Bu belge **plan**; `PLAN-57-64-OFIS-OLCEK.md` onun **bir dilimi** (ürün/faz tarafı).
> Sıra bağlayıcıdır: bir faz, kabul kriteri ölçülmeden "bitti" sayılmaz (K-001…K-005 dersi).

---

## 0 · Ölçülen zemin (tahmin değil)

| Alan | Değer | Etiket |
|---|---|---|
| Android sürüm | `1.15-ozel.60` / 37140 | ÖLÇÜLDÜ |
| Kotlin/KTS dosya | 1 733 | ÖLÇÜLDÜ |
| Android test | 784 `src/test` + 11 `src/androidTest` · 6 821 `@Test` | ÖLÇÜLDÜ |
| **iOS** | **1 040 Swift dosya · 377 test dosyası** | ÖLÇÜLDÜ |
| Ortak Kotlin (`src/shared`) | **0 dosya** → KMP yok, iki bağımsız kod tabanı | ÖLÇÜLDÜ |
| Python kapı betiği | 22 (`scripts/ozel/`) + 60 toplam | ÖLÇÜLDÜ |
| CI workflow | 10 | ÖLÇÜLDÜ |
| Kapı sayısı | 13 (`kapi.py`), yeni `test-kalite` uyarı kapısı | ÖLÇÜLDÜ |
| Açık borç | 441 çeviri · Termux P4/P5 · TotalPss ölçülmedi · canlı içerik yok | ÖLÇÜLDÜ (PLAN §8) |
| Plan durumu | F1 ✅ (.57) · F2 ✅ (.58) · **F3…F8 açık** | ÖLÇÜLDÜ |

**Zeminden çıkan iki gerçek:**
1. `.59` numarası F3'e ayrılmıştı ama model-sağlığı işine gitti → **faz numarası ile sürüm numarası ayrıştı.**
   Bundan sonra sürüm = "bir sonraki boş numara", faz = plan kimliği. Karıştırılmayacak.
2. **iOS 1 040 dosyalık gerçek bir ikinci ürün.** Bugüne kadarki hiçbir plan iki platformu birlikte ele almadı.
   Bu, yol haritasının en büyük kör noktasıydı — kapatıyorum.

---

## 1 · Kuzey yıldızı (tek cümle) ve ölçülebilir kabul

> **Konsey bir rapor değil, izlenebilir bir toplantı olsun; iki platform aynı ürünü aynı kurallarla çalıştırsın;
> hiçbir "bitti" iddiası kanıtsız olmasın.**

| # | Hedef | Ölçülebilir kabul |
|---|---|---|
| N1 | Koşu izlenebilir | Koşu sürerken 5 sn içinde "takıldı mı" cevabı · uygulama kapanıp açılınca sarılabilir |
| N2 | Ölçek güvenli | 24 kadro / 8 eşzamanlı model / 3–4 kabuk; 600 MB boş RAM altında dalga **kendi küçülür ve sebebini yazar** |
| N3 | Platform paritesi | İki platformda aynı 20 davranış testi yeşil, aynı ekran aynı 5 durumu gösteriyor |
| N4 | Kanıt kültürü | Yayın öncesi `kapi.py` tam yeşil + `verification` kaydı; "yerel yeşil ≠ derlenir" sınıfı 3 turdan 0'a |
| N5 | Bakım borcu kontrollü | Çeviri borcu 441 → 0 veya tavan gerekçeli; kapılar borç **affetmez**, **sayar** |

---

## 2 · Dört katman (her iş bir katmana ait, katmansız iş yok)

| Katman | Ne | Bugünkü durum |
|---|---|---|
| **A · Ürün** | Ofis, kayıt, karne, müdahale, ölçek, sürü | F1–F2 bitti, F3–F8 açık |
| **B · Platform paritesi** | Android ↔ iOS aynı davranış, aynı kurallar | **Hiç ele alınmadı** — en büyük boşluk |
| **C · Kalite & otomasyon** | Kapılar, test kalitesi, CI sertleştirme, skill indeksi | 13 kapı + test-kalite kurulu, parite kapısı yok |
| **D · Altyapı & araç** | Cihaz ölçümü (PSS/ısı), Termux, canlı içerik, yayın hattı | Kısmi; TotalPss ölçülmedi |

---

## 3 · Fazlar (sürüm numarası değil, kimlik)

### P1 · `F3 — Son koşunun kaydı diskte` (A) — **KOD YAZILDI (2026-11-30)**, CI'da derlenmeyi bekliyor
- **Ne:** `TeamRunStore`'un disk kalıcılığı; koşu bitince rapor + matris + timeline diske; açılışta "son koşuya sarıl".
- **Kabul:** uygulamayı öldür → aç → son koşu Bakış/Kat/Kayıt'ta aynı görünür. `damga: yok` olan olay yazılmaz (İ4).
- **Kapı:** yeni `kosu-kalici.py` — disk şeması sürümlü mü, eksik alan sessiz mi düşüyor.
- **Risk:** Room şema göçü (DB sürümü tek kaynak kuralı, H-001).
- **Skill:** `android-data-layer` → `datastore`/Room → `compose-state-and-effects` → `verification-before-completion`

### P2 · `F4 — Üye karnesi` (A)
- **Ne:** üye başına katılım, direnç, kabul edilen iddia, tur maliyeti. **Karar vermez, sayar** (İ1).
- **Kabul:** karne sayıları timeline'dan yeniden üretilebilir (aynı girdi → aynı sayı, determinizm testi).
- **Skill:** `kotlin-api-design` → `compose-component-design` → `code-test-quality`

### P3 · `Parite kapısı` (B + C) — **yeni, plan dışı ama zorunlu**
- **Ne:** `scripts/ozel/parite.py` — iki platformda aynı ada sahip 20 davranışın varlığını ve aynı **kural sabitini**
  (örn. `MAX_CONCURRENT_MODELS = 8`, `SHELL_CAP = 4`, `MEM_FLOOR_MB = 600`) taşıdığını denetler. Sabit iki yerde farklıysa kırmızı.
- **Kabul:** kapı 20/20 yeşil; bilerek sabit bozulunca kırmızı (kendini sına).
- **Neden şimdi:** iOS 1 040 dosya; parite kayması birikince geri toplamak imkânsız. En ucuz anı **şimdi**.
- **Risk:** davranış eşlemesi yanlış kurulur → ilk 20, "kural sabitleri + ekran durumları" ile sınırlı tutulur, UI pikseli değil.
- **Skill:** `writing-plans` → `code-test-quality` → `securing-github-actions-workflows`

### P4 · `F5 — Müdahale (kullanıcı ekseni)` (A)
- **Ne:** kullanıcı not/görüş gönderir; konsensüse **girmez**, matriste ayrı sütun, kayıtta "kullanıcı yönlendirdi" (İ2).
- **Kabul:** kullanıcı görüşü gönderilince konsensüs yüzdesi **değişmiyor** (negatif test — bu, İ2'nin tek kanıtı).
- **Skill:** `kotlin-concurrency-and-flow` → `compose-state-and-effects` → `code-review`

### P5 · `F6 — Makul ölçek + adım modu` (A)
- **Ne:** 24 kadro, 8 eşzamanlı, adım adım ilerletme; bellek eşiğinde dalga küçültme + **sebep yazımı** (İ5).
- **Kabul:** 600 MB altı simülasyonunda dalga düşer ve gerekçe satırı çıkar; 8 eşzamanlıda ANR yok (2 saat koşu).
- **Kapı:** `anr-audit-and-fix` taraması 0 kanıtlanmış risk.
- **Risk:** ısı/radyo → koşu süresi uzar. Önlem: kabuk havuzu ayrı (İ6), eşzamanlılık tavana bağlı.

### P6 · `F7 — Sürü (≤12 işçi, 2 seviye)` + `F8 — Muhasebe`
- **Ne:** hiyerarşi, derinlik sınırı, maliyet muhasebesi, bellek kapısı, ofis ölçeği.
- **Kabul:** 3 ajan birbirine iş verip sonsuza gitmiyor (`depth` testi); maliyet raporu jeton sayısıyla uyuşuyor.

### P7 · `Altyapı kapanışı` (D) — paralel yürür, faz beklemez
| İş | Kabul |
|---|---|
| `TotalPss` ölçümü (Shizuku kapalı) | §2'deki TAHMİN satırları ÖLÇÜLDÜ'ye döner |
| Termux P4 (`sshd`) / P5 ölçüm | tablo dolar, "bilinmiyor" satırı kalmaz |
| 441 çeviri borcu | borç 0 ya da tavan **gerekçeli**; kapı borcu affetmez |
| Cihaz sınaması (ses, TalkBack, DNS) | her biri için tek satır kanıt |

---

## 4 · Sıra ve bağımlılık

```
P1 F3 Kayıt ──> P2 F4 Karne ──> P4 F5 Müdahale ──> P5 F6 Ölçek ──> P6 F7+F8 Sürü
      │                │
      └──> P3 Parite kapısı (P1'den sonra, P4'ten önce — ucuz an)
P7 Altyapı: her fazın yanında, sırayı beklemez
```

**Neden bu sıra:** F3 olmadan F4'ün sayıları diske yazılamaz (karne kayıtsız kalır); F4 olmadan F5'in etkisi ölçülemez
(kullanıcı müdahalesi karnede görünmeli); F5 olmadan F6 açılırsa 24 ajanı yönetecek insan arayüzü olmaz.

---

## 5 · Yapmayacaklarımız (PLAN §5 devamı)

| Yapmıyoruz | Neden |
|---|---|
| KMP'ye geçiş | 1 733 Kotlin + 1 040 Swift'i tek modüle indirmek, çalışan ürünü 6 ay durdurmak demek. Parite **kapıyla** korunur, refactor'la değil |
| iOS'ta Kotlin/SwiftUI karışık yeniden yazım | Aynı gerekçe |
| 100 ajan | PLAN §5'te iptal edilmiş (maliyet doğrusal, fayda 20'den sonra düz) |
| Piksel-avatar ofis | Soru cevaplamıyor, pil yakıyor, test edilemiyor |
| "Bitti" iddiası kanıtsız | K-001…K-005 dersi; `verification` skill'i bunu yasaklar |

---

## 6 · Risk kaydı — erken sinyal + karşı önlem (ileri görüş)

| # | Risk | Erken sinyal | Önlem (şimdi kurulacak) |
|---|---|---|---|
| R1 | Yerel yeşil ≠ CI derlenir (3 tur yedi) | `kapi.py` yeşil + CI kırmızı | `_eksik_import` + `kotlin-hizli` + **yayın öncesi derleme zorunlu** (CI'da tek iş) |
| R2 | Android/iOS kural kayması (8 vs 12 eşzamanlı gibi) | iki tarafta farklı sabit | **P3 parite kapısı** |
| R3 | Bellek/ısı ile 8 ajan çöker | ANR, boş RAM < 600 MB | dalga küçültme + sebep yazımı (İ5), kabuk ayrı havuz (İ6) |
| R4 | Test yığını kırılgan (19 sleep, 81 runBlocking) | CI'da aralıklı kırmızı | politika: yeni testte `runTest`/`Clock`; `test-kalite` sayar |
| R5 | Ölçülmemiş sayı ekrana sızar | "TAHMİN" etiketli satır | İ4 kuralı + `gorunurluk.py` benzeri sayı denetimi |
| R6 | Skill/araç çürümesi (upstream değişir, biz fark etmeyiz) | skill metni eski API anlatıyor | `skill-index --dogrula` + `live-docs` ile imza doğrulama |
| **R7** | **Cihazda derleme/test yok (ÖLÇÜLDÜ)** | `java -version` → `Failed to mark memory page as executable` | yeni saf algoritmalar Python aynası + zorunlu statik kapılar; derleme yalnız CI (K-009, plan §9) |

---

## 7 · Ben nasıl çalışacağım (işletim protokolü — her tur aynı)

1. **Tür belirle** (discover/design/implement/verify/ship) → `skill-index.py --ara "<iş>"` → en fazla 3 skill.
2. **Ölç, sonra konuş.** Sayı üreten betiği kanıtlamadan raporlama (bu turda 4 kez yanlış sayı ürettim, yakaladım).
3. **Karar çıkarsa ben veririm** → `docs/ozel/KARAR-DEFTERI.md`'ye gerekçe + geri alma ile yaz.
4. **Tur sonu:** `simplify-changes` → `verification-before-completion` → `kapi.py`; kanıtsız "bitti" yok.
5. **Eksik varsa** `find-skills` → halka açık proje → kaynağı yaz.

---

## 8 · Ölçüm panosu (her turda güncellenecek 8 sayı)

| Sayı | Bugün | Hedef |
|---|---|---|
| Kapı yeşil / toplam | **15/15** | 15/15 korunacak |
| CI turu başına hata | ~1 (R1) | 0 |
| `@Test` / ihlal | 6 821 / 0 | 6 821+ / 0 |
| Uyarı seviyesi tanılama testi | 2 | 0 (iddia eklenince) |
| Çeviri borcu | 441 | 0 veya gerekçeli tavan |
| TAHMİN etiketli satır | 7 (bellek tablosu) | 0 |
| Parite denetlenen davranış | 0 | 20 |
| Faz | **F3 kod yazıldı** | F8 ✅ |
