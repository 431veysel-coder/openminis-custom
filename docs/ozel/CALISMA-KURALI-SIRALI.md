# Çalışma Kuralı — sıralı tek görev (2026-12-06 kararı)

> Bu belge **kuralın kendisidir**. Önceki "toplu paket" kuralının yerine geçer.
> Değişmedi: bölme/paketleme elle yapılmaz, plan **defterden türer**
> (`docs/ozel/YONLENDIRME-VE-PAKETLEME.md` · `plan-uret.py` · `paket-denetim.py`).

---

## 1. Yeni kural (T1–T6)

| # | Kural |
|---|---|
| **T1** | Derleme biter → **sıradaki tek görevi** çıkar → yap → derle → biter → tekrar. |
| **T2** | Bir turda **tek görev** koda dönüşür. İki görev aynı commit'e girmez. |
| **T3** | Her görev **kendi kanıtını** yazar: test sayısı, dosya, kapı adı, APK baytı. |
| **T4** | Kanıt yoksa görev **kapanmaz** (defter `bitir` çağrılmaz). |
| **T5** | Derleme kırmızıysa **sıradakine geçilmez** — düzeltme, aynı görevin parçasıdır. |
| **T6** | Kullanıcı "devam" dediğinde sıra **defterden** okunur, sohbetten değil. |

Sıra tek kaynak: `gorevler.json` + `plan-uret.py` (kimlik sırası, risk sırası).
Çip her turda aynı soruyu cevaplar: **"şimdi hangi tek iş?"**

---

## 2. Neden değişti — ölçülmüş gerekçe

**Eski kural (toplu paket) neyi çözmüştü:** 5–10 işi tek commit'te bitirip tek
derleme ödemek. Doğruydu, ama iki maliyeti vardı:

| Ölçüm | Değer |
|---|---|
| Bir derleme turu | **16 dk 46 sn** (.148, iş iş ölçüldü) |
| Son 14 sürüm | 20 derleme → **%50 ilk denemede yeşil** |
| Toplu pakette kırmızı | **5 iş birden bekler** — hangisinin bozduğu belli değil |
| Toplu pakette kurulum | Kullanıcı 5 işi birlikte görür, hangisinin çalışmadığını ayıramaz |

**Yeni kuralın bedeli, dürüstçe:** 29 görev × ~13 dk ≈ **6,3 saat CI**.
Eski kuralda aynı iş ~4 paket × 16,5 dk ≈ 1,1 saat + kırmızı düzeltmeleri.

Yani T1 **daha pahalı**. Kabul edildi, çünkü karşılığında üç şey alınıyor:
1. Kırmızı çıktığında **hangi iş** olduğu kesin.
2. Kullanıcı her turda **kurulabilir bir APK** alır.
3. Geri alma (`git revert`) tek commit'e dokunur.

---

## 3. Maliyeti düşüren kaldıraç (g89) — ölçülmüş

`.148` iş bazında süreler:

| İş | Süre | Neyi yakalar |
|---|---|---|
| Preflight | 24 sn | sır, yasak desen, sürüm |
| Native | 67 sn | proot/rclone (Gradle bağımlılığı) |
| **Compile** | **230 sn** | **eksik import, olmayan enum, zorunlu parametre, composable lambda** |
| Unit tests | 262 sn | davranış |
| **Lint** | **669 sn** | kaynak/çeviri/manifest |
| APK | 436 sn | paketleme |

**En pahalı iş APK değil, lint (11 dk).** Son 7 kırmızının **6'sı** tip hatasıydı ve
hepsini **Compile** yakaladı; lint hiçbirini yakalamadı. Bu yüzden workflow'a
`gate` girdisi eklendi:

```
gate=fast  → Preflight + Native + Compile          ≈ 5 dk   (geliştirme turu)
gate=full  → + Lint + Unit + APK                   ≈ 17 dk  (yayın turu)
```

Kural: **her görevde `fast`, yayına çıkacak sürümde `full`.** `fast` yeşilse ve
görev kanıtını yazdıysa `full` koşar; kırmızıysa 12 dakika kazanılmış olur.

> Not: `compile` hâlâ `native`e bağlı — `rclone.aar` Gradle bağımlılığı, onsuz
> "Could not find :rclone:" ile düşüyor. 67 sn kaçınılmaz.

---

## 4. Bir görevin tam döngüsü

```
1. sıradaki = defterden oku            plan-uret.py --snapshot
2. kodu yaz + testini yaz              (test-kalite kapısı: test var mı)
3. yerel kapılar                       kapi.py kotlin test-kalite ceviri harita
4. sürüm bump + tek commit             versionCode +1 (her turda)
5. hızlı derleme                       gate=fast   (~5 dk)
6. yeşilse tam derleme                 gate=full   (~17 dk)
7. yayın + APK baytı kaydet            apk-boyut.json
8. defteri kapat                       gorev.py bitir <gid> --kanit "..."
9. çipi güncelle                       plan-uret snapshot → plan set
```

Adım 3'te **kırmızı varsa 4'e geçilmez** (T5). Adım 5 yeşil değilse 6 hiç koşmaz.

---

## 5. Sınırlar (bilinen)

- **Yerel tip denetimi yok** (H-029, JVM bu cihazda çalışmıyor) → hızlı kapı bile
  5 dk CI ister. Gerçek çözüm Ubuntu konuğunda `kotlinc` (defterde g53/g68).
- **Her görevde sürüm bump** → sürüm numarası hızlı artar. Kabul: `versionCode`
  zaten tek artan sayaç, etiketler ucuz.
- **Uzun görevlerde** (g43 ChatViewModel bölme gibi) "tek görev" bir turda bitmez;
  alt görevlere bölünür ve her alt görev kendi turudur (T2 hâlâ geçerli).
- **6,3 saat gerçek.** Kullanıcı ortasında durdurmak isterse sıra defterde durur;
  hiçbir şey yarım kalmaz — her commit kendi başına yeşildir.
