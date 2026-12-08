# Ayrıştırma eksenleri — 7 çekirdek + 8 koşullu

> Kullanıcı kararı (2026-12-08): "7 ekseni çoğaltmamız gerek bence; beklememiz
> gereken şeyler var."
>
> Genişletme kuralı: **her eksen bu depoda yaşanmış bir arızaya bağlanır.**
> Arızası olmayan eksen eklenmez — çünkü 15 ekseni her göreve zorlamak, sığ bir
> göreve 50 başlık uydurmakla aynı hatadır: liste şişer, gerçek iş kaybolur.
>
> Bu yüzden eksenler **iki katmanlı**: 7'si her görevde zorunlu, 8'i iş türüne
> göre tetiklenir. Tetiklenmeyen eksen "yok" yazılır — sessizce atlanamaz.

## Çekirdek 7 (her görevde)

| Eksen | Soru | Doğduğu arıza |
|---|---|---|
| **alt** | Parçaları neler, hangi dosyaya/kapıya düşer? | g141: dispatch+watch tek dosyaya sığmadı |
| **yan** | Kardeş iş var mı, ikisi çakışır mı? | `release.yml` ↔ `release-hygiene.yml` |
| **ust** | Hangi üst amaca hizmet eder — tek cümle? | yayın sayfası 14 sürüm gerideydi, "amaç" yazılı değildi |
| **capraz** | Başka hangi alanı etkiler? | concurrency düzeltmesi → CI süresi → maliyet |
| **paralel** | Eşzamanlı çalışırsa ne bozulur? | aynı dala 2 dispatch → **yayınlayacak koşu iptal edildi** |
| **karsilikli** | Tersi de doğru mu? | `--apply` ↔ kuru çalışma; aç ↔ kapa |
| **tekli** | Tek başına da anlamlı mı? | `force` bayrağı olmadan `release.yml` çalışmalı |

## Koşullu 8 (tetiklenince zorunlu)

### 1. **veri** — tetik: dosya/DB/ayar okuyup yazan her iş
- Hangi veri okunur/yazılır, **kaybı ne**, yedeği nerede?
- **Arıza:** `/var/minis/workspace/` oturumluktu; 2 545 satır kripto kodu kayboldu.

### 2. **zaman** — tetik: cron, timeout, önbellek, "son N gün"
- Saat dilimi, gün ışığı, **kaçırılan koşu**, bayat veri.
- **Arıza:** dev sunucusu 30 dk sabit idle timeout — kullanımla uzamıyordu, kimse görmedi.

### 3. **ölçek** — tetik: liste, döngü, her-kullanıcı-verisi
- 10× veri/görev olursa ne kırılır? **Doğrusal mı, karesel mi?**
- **Arıza:** `olu-cekirdek` O(n²) tarama yapıyordu (4 sn); 47 maddelik plan kimlik çakışmasıyla çöktü (g73).

### 4. **hata** — tetik: ağ, harici servis, çok adımlı akış
- Hata yolunda ne olur: **kısmi başarı**, yarım dosya, kilit kalmış mı? Geri alma var mı?
- **Arıza:** `TaskStore.write` `renameTo` hatasını yutuyordu → "yazıldı" yalanı.

### 5. **gözlem** — tetik: sessizce bozulabilecek her şey
- Bozulduğunu **nereden** anlarız: log satırı, kapı, ekran, alarm?
- **Arıza:** yayın sayfası 14 sürüm geride kaldı — bunu söyleyen **hiçbir** adım yoktu.

### 6. **maliyet** — tetik: CI, depolama, API çağrısı, jeton
- Para / dakika / kota / bayt. Tavan ne, tüketim ne?
- **Arıza:** 102 yayın 4,66 GB + 1 400 artefakt 6,9 GB; ücretsiz plan 2 000 dk/ay.

### 7. **insan** — tetik: elle çalıştırılan komut, form, ayar
- Kullanıcı **yanlış yaparsa** ne olur? Geri alabilir mi? Hata mesajı ne diyor?
- **Arıza:** `sed -i 116s/` satır numarasıyla sürüm artırma — dosya kayarsa yanlış satır.

### 8. **uyum** — tetik: veri biçimi, sürüm, API, çeviri
- Eski veri/eski APK/eksik çeviri. **Geri uyum** kırılıyor mu? Migration var mı?
- **Arıza:** sürüm etiketi `ozel.NNN` ile `versionCode 37255` karşılaştırıldı → "sapma 37094" (elma-armut).

## İş türüne göre zorunlu roller

| İş türü | Zorunlu eksenler | Zorunlu roller |
|---|---|---|
| Kod silme / bölme | çekirdek 7 | Cerrah + Mühendis |
| CI / workflow / yayın | çekirdek 7 + **gözlem, maliyet, insan** | Siber + Mühendis |
| UI / ekran / metin | çekirdek 7 + **uyum** | SEO + Ürün |
| Veri / dosya / yedek | çekirdek 7 + **veri, hata, gözlem** | Cerrah + Siber |
| Kapı yazma | çekirdek 7 + **ölçek** | Mühendis + Cerrah |
| Otomasyon / zamanlayıcı | çekirdek 7 + **zaman, paralel, gözlem** | Mühendis + Siber |
| Bağlam / hafıza | çekirdek 7 + **veri, ölçek** | Mühendis + Ürün |

## Kapı

`scripts/ozel/ayristirma-denetim.py` — her açık görev için dosya arar, eksenleri
denetler, "sığ ayrıştırma"yı (3'ten az dolu eksen) kırmızı sayar.

**Bilinçli sınır:** kapı *sayıyı* değil *varlığı* ölçer. Kaliteli ayrıştırmayı
makine denetleyemez; denetlediği şey "kör nokta tarandı mı" sorusudur.
