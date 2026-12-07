# Çalışma Kuralı — toplu, kesintisiz döngü (2026-12-06 · DÜZELTİLDİ)

> **Önceki hata:** bu belgenin ilk sürümü "bir turda tek görev" diyordu. Kullanıcı
> düzeltti: **toplu çalışma sürüyor.** Yanlış olan tek şey, derleme bitince
> **durup beklemek**. Doğrusu: derleme bitince sıradaki işi **hemen** al, o bitince
> bir sonrakini — hepsi bitene kadar **döngü**.

---

## 1. Kural (D1–D7)

| # | Kural |
|---|---|
| **D1** | İş **toplu** yapılır: bir paketin işleri birlikte yazılır, birlikte commit edilir. |
| **D2** | Derleme bitince **durulmaz**. Yeşilse sıradaki paket **aynı turda** başlar. |
| **D3** | Kırmızıysa sıradakine geçilmez; düzeltme aynı paketin parçasıdır, sonra devam. |
| **D4** | Sıra **defterden** okunur (`plan-uret.py`), sohbetten değil. |
| **D5** | Her paket **kendi kanıtını** yazar: test sayısı, dosya:satır, kapı adı, APK baytı. |
| **D6** | Kanıtsız görev kapanmaz; "bitti" demek için ölçüm şart. |
| **D7** | Defter bitince **kullanıcı beklemeden** yeni görev çıkarılır (ölçülen arıza + açık iş). |

**Tek "dur" noktası:** geri dönüşü olmayan iş (silme, yayın, para) veya kullanıcının
karar vermesi gereken bir çatal. Onun dışında döngü kendiliğinden ilerler.

---

## 2. Tur sayısı nasıl hesaplanır (ölçülmüş)

| Ölçüm | Değer |
|---|---|
| `gate=fast` (Preflight+Native+Compile) | **4 dk 31 sn** (koşu 47719189602 doğrulandı) |
| `gate=full` (Lint+Unit+APK dahil) | **16 dk 46 sn** (koşu 47710813221) |
| Son 14 sürüm | 20 derleme → **%50 ilk denemede yeşil** |

Tur formülü:

```
tur_sayısı(paket) = 1 + (kırmızı_sayısı × 1)
süre(paket)      = tur_sayısı × 4.5 dk (fast)  +  1 × 16.8 dk (yayın/full)
```

29 açık iş, 4 paket, tahmini %50 kırmızı → 4 paket × ~2 hızlı tur + 4 tam tur
≈ **4×(2×4,5) + 4×16,8 ≈ 103 dk**. Kırmızı sayısı düşerse süre de düşer.

**Kırmızıyı düşüren kaldıraç:** hataların %86'sı tip hatası (eksik import, olmayan
enum, zorunlu parametre, composable lambda). Yerelde tip denetimi yok (H-029).
Kural: **yeni dosya = import listesini elle gözden geçir** + composable dışı
lambda'larda `LocalContext.current` kullanma.

---

## 3. Bir paketin tam döngüsü (durma yok)

```
1. sıradaki paketi defterden oku        plan-uret.py --snapshot
2. işleri toplu yaz + testlerini yaz    (D1)
3. yerel kapılar                        kapi.py kotlin test-kalite ceviri harita
4. sürüm bump + tek commit              (D5 için kanıt satırları commit mesajında)
5. hızlı derleme                        gate=fast   ~4,5 dk
6. yeşilse HEMEN sıradaki paket         (D2) — bekleme yok
   kırmızıysa düzelt → 5'e dön           (D3)
7. son pakette: tam derleme + yayın     gate=full   ~17 dk
8. defteri kapat + çipi güncelle + yeni görev çıkar (D7)
```

---

## 4. Sınırlar (dürüst)

- **Kullanıcı araya girerse** döngü durur; sıra defterde durur, hiçbir şey yarım
  kalmaz (her commit kendi başına yeşil).
- **Uzun görevler** (g43 ChatViewModel bölme 22 001 satır) bir turda bitmez; alt
  görevlere bölünür — ama alt görevler de aynı döngüde, beklemeden koşar.
- **APK kurulumu** bende değil (Shizuku kapalı, `/sdcard` yok) — kullanıcı kurar.
  Bu bir "dur" noktası değil: kurulum beklemeden sıradaki paket yazılır.
