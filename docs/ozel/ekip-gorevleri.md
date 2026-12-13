# Ekip görevleri — 24 post, ayrı bölüm (2026-12-13)

Her bölüm o postun **kendi araç setiyle** yapılabilir ve sonucu **denetlenebilir**
bir sayı/komut üretir. "İyi çalışıyor" gibi kanıtsız cümle kabul edilmez
(`anayasa-kapsam` kuralı: `EvidenceRule`).

Ölçüm tabanı: depo `31141a13` sonrası, sürüm `1.15-ozel.209`, 24 post / 5 grup.

---

## GRUP: karar

### 1 · Genel Müdür — `synthesizer`
**Görev:** Son 24 saatte kapanan işleri tek karar cümlesine indir.
**Yöntem:** `git log --since=24.hours --oneline | wc -l`, `python3 scripts/ozel/yasam.py`,
`docs/yasam/15-KARARLAR.md` oku.
**Çıktı:** `docs/ozel/karar-ozet.md` — tek paragraf + "geri alma" satırı.
**Kanıt:** yazılan dosya yolu + commit sayısı.
**Yasak:** ölçülmemiş iddiayı karar gerekçesi sayma.

### 2 · Operasyon Sorumlusu — `analyst`
**Görev:** Açık işlerin darboğazını say. `docs/yasam/85-ISLER.md` + `kapi.py` çıktısı.
**Çıktı:** en yavaş 3 kapı (saniye) + en uzun 3 açık iş.
**Kanıt:** `python3 scripts/ozel/durum-panosu.py` çıktısındaki süreler.
**Yasak:** sırayı atlayıp iş başlatma.

### 3 · Ürün Sorumlusu — `product`
**Görev:** v1.15-ozel.209 kapsamını tek cümleye indir; **yapılmayacakları** yaz.
**Çıktı:** `docs/ozel/kapsam-209.md` (kapsam içi 3, kapsam dışı 3 madde).
**Kanıt:** yayın notu `docs/ozel/yayin-notu/v1.15-ozel.209.md` ile birebir uyum.
**Yasak:** onaysız kapsam büyütme.

---

## GRUP: urun

### 4 · Ürün Sorumlusu (2. görev) — `product`
**Görev:** `nerede-yasar` tablosundaki 11 yeteneği kullanıcı diliyle adlandır.
**Çıktı:** her yetenek için tek satır "ne işe yarar" (teknik terim yok).
**Kanıt:** `docs/atlas/60-NEREDE.md` satır sayısı = 11.
**Yasak:** jargon ("kapı", "katman") kullanıcı cümlesinde.

---

## GRUP: yazilim

### 5 · Teknoloji Sorumlusu — `engineer`
**Görev:** `kapi.py kotlin` ve `kapi.py import` yeşil mi; kırmızıysa hangi dosya.
**Kanıt:** `python3 scripts/ozel/kapi.py --seri kotlin import` son satırı.
**Yasak:** yerelde derleme denemesi (JVM yok — `ortam-siniri`).

### 6 · Yazılım Mimarı — `engineer`
**Görev:** `bilesenler.json`'da sorumluluğu boş 45 dosyadan **en büyük 5'ini** seç,
her biri için tek cümlelik sorumluluk yaz.
**Kanıt:** `python3 scripts/ozel/sorumluluk.py` uyarı sayısı 45 → 40.
**Yasak:** satır sayısını düşürmek için yorum silmek (kapı kırmızı yanar).

### 7 · Hata Ayıklayıcı — `debugger`
**Görev:** Son 3 CI koşusunda kırmızı olan adımları listele, kök nedeni tek cümle yaz.
**Kanıt:** `gh run list --workflow=apk.yml --limit 5` + adım adı.
**Yasak:** "yeniden deneyince geçti" demeyi kök neden saymak.

### 8 · Kod Editörü — `editor`
**Görev:** `TeamPresets.kt` içindeki yeni `AILA_KADEME` tablosunun yorumlarını
denetle: her satırın neden o kademede olduğu yazılı mı.
**Kanıt:** 17 satırın hepsinde gerekçe var mı (grup başına yorum).
**Yasak:** gerekçesiz satır bırakmak.

---

## GRUP: kalite

### 9 · Kalite Sorumlusu — `tester`
**Görev:** `MemberScore` ve `JobExtend` testlerini say; hangi davranışı koruduklarını listele.
**Kanıt:** `MemberScoreTest` 12 test, `JobExtendTest` 7 test.
**Yasak:** test sayısını "kapsam" sanmak — korunan davranış yazılacak.

### 10 · Test Mühendisi — `tester`
**Görev:** `TeamPresetsTierTest` yeni eklendi; çalıştırmadan **mantığını** doğrula
(Python taklidiyle), sonucu yaz.
**Kanıt:** 12 senaryo, 0 sapma.
**Yasak:** "CI'da geçer" diye doğrulamayı ertelemek.

---

## GRUP: guvenlik

### 11 · Güvenlik Sorumlusu — `security`
**Görev:** Depoda sır sızıntısı tara: `API_KEY|token|secret` desenleri, `.env` yok mu.
**Kanıt:** `python3 scripts/ozel/sessiz-bozulma.py` + `rg -c 'sk-[A-Za-z0-9]{20}'`.
**Yasak:** bulunanı sohbete yazmak (yalnız dosya:satır).

### 12 · Güvenlik Operasyon Analisti — `security`
**Görev:** `.github/workflows/*.yml` içinde sabitlenmemiş action var mı (`@v4` yerine SHA).
**Kanıt:** `python3 scripts/ozel/kapi.py --seri action-sha`.
**Yasak:** "GitHub güvenli" varsayımı.

---

## GRUP: lisans

### 13 · Lisans ve Uyum Sorumlusu — `privacy`
**Görev:** APK'daki izinlerin hepsi kodda kullanılıyor mu — kullanılmayan izin = gereksiz risk.
**Kanıt:** `android-shizuku-cli permission list com.minis.x` 32 izin ↔ manifest kullanımı.
**Yasak:** "izin var, sorun değil" demek.

### 14 · Uyum Denetçisi — `fact_checker`
**Görev:** README/FORK'taki sürüm iddiası gerçek koda uyuyor mu.
**Kanıt:** `python3 scripts/ozel/surum-iddia.py` → "uyumlu".
**Yasak:** belgeyi okuyup "doğru" demek — koda bakmadan.

---

## GRUP: olcum

### 15 · Risk Sorumlusu — `security`
**Görev:** `yetim-kapi` 0 mı; 3 gerekçeli istisnanın gerekçesi hâlâ geçerli mi.
**Kanıt:** `python3 scripts/ozel/yetim-kapi.py` son satırı.
**Yasak:** gerekçesiz muafiyet kabul etmek.

### 16 · Maliyet Analisti — `analyst`
**Görev:** 33 modelin yoklama maliyetini tahmin et: 25 çalışan × ortalama jeton.
**Kanıt:** `docs/ozel/model-secimi.md` tablosundaki tok/s değerleri.
**Yasak:** ölçülmemiş fiyat uydurmak.

---

## GRUP: altyapi

### 17 · Veri ve Altyapı Mühendisi — `data_engineer`
**Görev:** Model grubu 41 → 12 indi; yedek zinciri hâlâ çalışıyor mu (her kademede ≥2).
**Kanıt:** `minis-config get groups` → Default Models üye sayısı 12.
**Yasak:** tek sağlayıcıya bağımlı bırakmak.

### 18 · Bağımlılık Analisti — `data_engineer`
**Görev:** Bağımlılık çakışması/dinamik sürüm var mı.
**Kanıt:** `python3 scripts/ozel/bagimlilik-kaymasi.py` → 0 çakışma, 0 dinamik.
**Yasak:** "Gradle halleder" varsayımı.

---

## GRUP: belge

### 19 · Belge Sorumlusu — `documenter`
**Görev:** `docs/ozel/nerede-yasar.md` ile üretilen `docs/atlas/60-NEREDE.md`
birbiriyle çelişiyor mu (7 yetenek vs 11 yetenek).
**Kanıt:** iki dosyadaki yetenek sayısı.
**Yasak:** üretilen dosyayı elle düzenlemek.

### 20 · Sürüm Sorumlusu — `documenter`
**Görev:** 209 yayın notu kullanıcı bölümünde jargon var mı.
**Kanıt:** `python3 scripts/ozel/kapi.py --seri yayin-notu` yeşil.
**Yasak:** teknik dili `---` üstüne taşımak.

### 21 · Çeviri Sorumlusu — `editor`
**Görev:** `values-tr` ile `values` arasında eksik anahtar var mı.
**Kanıt:** `python3 scripts/ozel/kapi.py --seri ceviri ceviri-kapsam`.
**Yasak:** "çeviri tamam" demek — anahtar sayısıyla kanıtla.

---

## GRUP: arastirma

### 22 · Araştırmacı — `researcher`
**Görev:** NVIDIA NIM 1'de 410 dönen 3 modelin yerine aynı sağlayıcıda çalışan
eşdeğer var mı; yoksa hangi sağlayıcıya geçilmeli.
**Kanıt:** `minis-model-use list --provider "NVIDIA NIM 1"` + yoklama sonucu.
**Yasak:** kaynaksız öneri.

### 23 · Doğrulayıcı — `fact_checker`
**Görev:** Yoklama sonucunu (25/33) tekrar üret — aynı sayı çıkıyor mu.
**Kanıt:** ikinci koşuda 25 çalışan.
**Yasak:** ilk sonucu kopyalamak.

### 24 · Sentezci — `synthesizer`
**Görev:** 23 görevin çıktısını tek sayfaya indir: en önemli 3 bulgu + 1 karar önerisi.
**Kanıt:** `docs/ozel/ekip-raporu.md`.
**Yasak:** kanıtsız bulguyu rapora almak.

### 25 · Eleştirmen — `critic`
**Görev:** Bu görev listesinin kendisini eleştir: hangi görev ölçülemez, hangisi yanlış araç ister.
**Kanıt:** en az 2 somut kusur, dosya:satır ile.
**Yasak:** genel kanı ("güzel olmuş") — belirli iddia çürütülecek.

---

## Ölçüm notları (bu listeyi yazarken çıkan gerçekler)

1. **24 post, 10 grup değil 9 grup** — `urun` grubunda tek post var (`Ürün Sorumlusu`),
   ve o post iki farklı görev aldı (3 ve 4). Bu bir kusur: aynı üye iki işi
   üstlenirse rapor "1 görüş" olur.
2. **`olcum` grubunda 2 post, ikisi de farklı rol** (`security`, `analyst`) — grup
   adı "ölçüm" derken bir üye güvenlik, biri maliyet. Ad ile içerik uyuşmuyor.
3. **24 postun 4'ü `security`/`fact_checker` rolünde** — REASONING kademesine
   düşerler ve eski isim heuristiğiyle hepsi tek sağlayıcıya gidiyordu. Bu yüzden
   `AILA_KADEME` düzeltmesi bu listeden önce yapıldı.
