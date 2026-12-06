# Yönlendirme ve Paketleme Kuralı — ayrıntılı

> **2026-12-06 · g86.** Bu belge kuralın kendisidir; kapılar onu ölçer.
> Kural: **bölme ve paketleme elle yapılmaz.** Elle yapıldığında ölçülen sonuç:
> defter 36, görev sırası çipi 31 — altı çift sessizce birleşmiş, kaydı yok.

---

## 1. Neden elle bölme yasak — üç ölçülmüş arıza

| Arıza | Nasıl oldu | Sonuç |
|---|---|---|
| **Sessiz birleştirme** | Planda `g8+g60`, `g27+g31`, `g11+g12`, `g40+g41`, `g32+g33`, `g42+g60` çiftleri tek satıra indi; deftere yazılmadı | Kullanıcı ekranda 31 gördü, olması gereken 36 |
| **Kapasitesizlik** | "5 paket" dendi, bir pakete 25 iş kondu | Tur yetmez, "bitti" hissi yanlış |
| **Bağımlılık yok sayıldı** | Test, koddan önce paketlendi | Test boşa koşar, kırmızı görünür |

Ortak kök: **iki kaynak.** Defter bir sayı, plan başka sayı söylüyor. Çözüm tek
kaynak: **defter**; plan ondan **türetilir** (`plan-uret.py`), denetlenir
(`sayi` kapısı).

---

## 2. Paketleme kuralları (P1–P7)

| # | Kural | Neden | Ölçen |
|---|---|---|---|
| **P1** | Her açık işin `paket` alanı dolu | sahipsiz iş kaybolur | `paket-denetim` |
| **P2** | Paket adı izinli kümeden | yazım farkı yeni paket sanılır, sayı şişer | `paket-denetim` |
| **P3** | Paket başına **≤ 12 iş** | bir turda bitirilebilir büyüklük | `paket-denetim` |
| **P4** | Paket sayısı **≤ 8** | çipte 8'den fazlası okunmaz | `paket-denetim` |
| **P5** | Denge: en büyük / en küçük **≤ 3** | 25'e 2 olursa "bitti" hissi yanlış | `paket-denetim` |
| **P6** | Kimlikler **eşsiz** | aynı kimlik iki işi bir sayar (g73 arızası) | `paket-denetim` |
| **P7** | Boş paket yok | "0/0" gösteren kutu özellik yokluğu gibi okunur | `paket-denetim` |

**Paket sayısı kapasiteden türer, iş sayısından değil.** 35 iş → 5 paket
(4 · 4 · 8 · 9 · 10). Altıncı paketi uydurmak (Paket 0) ilk koşuda kapıyı
kırmızıya düşürdü — doğru davranış: kutu ihtiyaçtan gelir, simetriden değil.

### Bölme kuralı — paket tavanı aşılınca

```
part = ceil(n / maxPer)
chunk = ceil(n / part)
```
25 iş / tavan 12 → 3 parça → 9 · 8 · 8. **Eşit** bölünür, "12 + 12 + 1" değil:
son parçanın tek iş kalması, o paketi "kolay" gösterip ilerlemeyi yanıltır.

### Tavan aşılınca birleştirme

Paket sayısı 8'i geçerse **en küçük paket en büyüğe eklenir** (kapasite bozulmaz,
kimlik sırası korunur). Paketler asla "ortadan" birleştirilmez — bağımlılık
sırası sessizce bozulur.

---

## 3. Sıralama kuralları (S1–S4)

| # | Kural | Neden |
|---|---|---|
| **S1** | Bağımlılık önce: `A → B` ise A daima B'den önce | test koddan önce koşmasın |
| **S2** | Döngü varsa **paket kurulmaz** (`Failed`) | sessizce "bir sıraya" sokmak yanlış sırada koşar |
| **S3** | Eşitlikte risk: **SAFE → WRITE → IRREVERSIBLE** | yıkıcı iş en sona, en çok onay oraya |
| **S4** | Eşitlikte boyut (S→M→L), sonra kimlik numarası | **kararlı çıktı**: aynı girdi aynı plan |

Kararlılık pazarlık konusu değil: sıra her koşuda değişirse test edilemez ve
kullanıcı "görev yer değiştirdi" der.

---

## 4. Yönlendirme kuralları (Y1–Y6) — kim yapar

Karar ölçütü **yetenek değil, bağlam**: bir işi devretmenin tek kazancı ana
sohbeti kirletmemesi; bedeli brifing + doğrulama.

| # | Kural | Elle |
|---|---|---|
| **Y1** | **Yıkıcı iş devredilmez** | silme/yayın/para → **ben** (onay yetkisi devredilemez) |
| **Y2** | Hazır betik varsa modele gitmez | determinist iş → **betik** |
| **Y3** | Araştırma + S değil → **alt ajan** | çıktı hacmi ana bağlamı şişirir |
| **Y4** | Araştırma + 2 üye → **ekip üyesi** | tek model tek görüş üretir |
| **Y5** | L boyut → **alt ajan** | çok dosya, çok tur |
| **Y6** | Gerisi **ben** | brifing maliyeti işin kendisinden büyük |

Bütçe (tek kaynak: `WorkerSpec`): S 6 dk · M 12 dk · L 20 dk. Sarmalama bütçenin
**%15**'inde başlar, ek süre **%20** (taban 90 sn / 180 sn). Ölçüm gerekçesi:
18 dk bütçeli alt ajan 19m30s'de kesildi, **sıfır teslim**; tek model çağrısı
60–90 sn.

### Brifing zorunluluğu

Alt ajan bu sohbeti **görmez**. `WorkerSpec.brief()` şunları taşımak zorunda:
amaç · rol · bağlam · kurallar · yazma dizinleri · kanıt türü · teslim biçimi ·
süre · "açıkta çalış" (her adımda not). Eksik brifing = yanlış iş + boşa jeton.

---

## 5. Denetim katmanı — dört kapı

| Kapı | Ne ölçer | Kırmızı olursa |
|---|---|---|
| `sayi` | defter = plan sayısı | iki kaynak yeniden doğdu |
| `paket-denetim` | P1–P7 | iş sahipsiz / kapasite aşımı / dengesizlik |
| `duyuru` | istemde anılan araç şemada var mı | "araç var, haber yok = özellik yok" |
| `durum` | kanıtsız "bitti" var mı | belge gerçeği söylemiyor |

Hepsi `kapi.py` içinde **zorunlu** (uyarı değil, kırmızı). Kapsam bekçisi var:
`paket-denetim` kaç işi gördüğünü yazar — kapı kör kalırsa (0 iş görüp yeşil
yanarsa) fark edilir.

---

## 6. Yeni görev geldiğinde akış (tek yol)

```
1. deftere ekle            araclar/gorev.py ekle <GID> "<başlık>"
2. paketi ata              paket alanı (izinli kümeden)
3. planı türet             python3 scripts/ozel/plan-uret.py --snapshot
4. kapıları koş            python3 scripts/ozel/kapi.py sayi paket
5. planı çipe ver          plan set  (üretilen JSON)
```

Elle yapılan tek adım **2**'dir (paket etiketi) ve o da `paket-denetim` ile
denetlenir. Bölme, sıralama, sayma, çip — hepsi türetilir.

---

## 7. Bilinen sınırlar (dürüst olalım)

- **Öncelik bilgisi defterde yok.** Sıra şimdilik risk + boyut + kimlikten
  türüyor; kullanıcı "şu önce" derse `paket` etiketiyle ifade edilir.
- **Bağımlılık elle yazılıyor.** `dependsOn` alanı defterde yok; otomatik
  çıkarım (başlıktaki "önce/sonra") yapılmıyor — yanlış çıkarım sessiz hata
  üretir, o yüzden hiç yapmıyoruz.
- **Süre tahmini yok.** Bütçe boyuta göre sabit; ölçülmüş geçmiş süre yok.
- **Denge kapısı yumuşak.** 3× oran bilerek gevşek: paketler farklı iş
  türlerinden oluşuyor, eşit bölmek zorlama olur.
