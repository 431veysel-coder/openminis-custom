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
