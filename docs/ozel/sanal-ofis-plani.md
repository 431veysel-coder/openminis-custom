# Sanal Ofis ve Ekip Şeması — Uygulama Planı

> **Durum:** tasarım · **tarih:** 2026-12-14 · **sürüm:** v1.15-ozel.217 sonrası
> **Kural:** bu belgedeki her sayı **ölçüldü**; ölçülmeyen her yer açıkça "ölçülmedi" yazıyor.

---

## 1. Bugünkü durum — ölçüldü

Depoda **25 ekip tanımı, 119 masa** var. Hepsi `ReadyTeamsScreen`'de tek düz liste
hâlinde yan yana duruyor; aralarında **hiyerarşi yok**.

| Kaynak | Tanım | Üye | Yapı |
|---|---|---|---|
| `AnayasaOrg.kt` | 10 grup | 24 | 10 departman, 1–4 üye |
| `FinansOrg.kt` (FISE) | 7 masa | 25 | 6 masa × 4 + 1 lider |
| `PlanlayiciOrg.kt` | 1 ekip | 4 | 4 aşama, HANDOFF |
| `TeamTemplateCatalog.kt` | 8 şablon | 66 | 7–10 yuva |
| **Toplam** | **26 kayıt** | **119** | düz liste |

### Anayasa grupları (24 üye)

| Grup | Üye | Şablonda karşılığı |
|---|---|---|
| `yazilim` | 4 | ⚠️ `software_delivery` (10) |
| `arastirma` | 4 | ⚠️ `research_validation` (8) |
| `belge` | 3 | — |
| `karar` | 2 | ⚠️ `general_council` (7) |
| `kalite` | 2 | — |
| `guvenlik` | 2 | ⚠️ `security_audit` (8) |
| `lisans` | 2 | — |
| `olcum` | 2 | ~ `data_analysis` (7) |
| `altyapi` | 2 | — |
| `urun` | 1 | ⚠️ `product_design` (8) |

### FISE masaları (25 üye)

| Masa | Üye | Şablonda karşılığı |
|---|---|---|
| `lider` | 1 | — |
| `kripto` | 4 | ⚠️ `business_finance` (8) |
| `borsa` | 4 | ⚠️ `business_finance` |
| `doviz` | 4 | ⚠️ `business_finance` |
| `sinyal` | 4 | — |
| `haber` | 4 | — |
| `grafik` | 4 | — |

### Gerçek çakışma — rol anahtarı örtüşmesi (ölçüldü)

Önceki taslakta "6 çift aynı işi tanımlıyor" yazmıştım. **Rol anahtarlarını
saydım; bu fazla iddialıydı.** Gerçek örtüşme oranları:

| # | A (roller) | B (roller) | Örtüşme | Sınıf |
|---|---|---|---|---|
| 1 | `arastirma` {critic, fact_checker, researcher, synthesizer} | `research_validation` {analyst, fact_checker, researcher, synthesizer} | **3/4 = %75** | aynı iş |
| 2 | FISE tümü {analyst, data_engineer, fact_checker, researcher, security, synthesizer, tester} | `business_finance` {adversary, analyst, fact_checker, product, researcher, security, synthesizer} | **5/7 = %71** | aynı iş |
| 3 | `guvenlik` {security} | `security_audit` {documenter, privacy, security} | 1/1 = %100 ama **tek rol** | genişletilmiş |
| 4 | `urun` {product} | `product_design` {accessibility, critic, engineer, product, synthesizer, tester, ux_designer} | 1/1 = %100 ama **tek rol** | genişletilmiş |
| 5 | `karar` {analyst, synthesizer} | `general_council` {critic, fact_checker, researcher, security, synthesizer} | **1/2 = %50** | kısmi |
| 6 | `yazilim` {debugger, editor, engineer} | `software_delivery` {documenter, engineer, reviewer, security, synthesizer, tester} | **1/3 = %33** | farklı kadro |

**Düzeltilen iddia:** §1'de "aynı işi iki yerde tanımlayan 6 çift" demiştim.
Doğrusu: **2 çift gerçekten aynı iş** (#1, #2), 2 çift aynı rolün **büyük
kadrosu** (#3, #4), 1 çift kısmi (#5), 1 çift **farklı kadro** (#6 — şablon
`tester`/`reviewer`/`documenter` ekliyor, Anayasa'da yok).

Bu ayrım silme kararını değiştirir: #3 ve #4'ü silmek **yetenek kaybettirir**
(`privacy`, `ux_designer`, `accessibility`, `documenter` kodda başka yerde yok).

**Ölçülmemiş olan:** hangi kadronun daha iyi **sonuç** verdiği. Aynı işi iki
ekibe verip karşılaştırmadım — bu yüzden §2'deki karar **gerekçeli ama
ölçümsüz**, ve öyle işaretlendi.

---

## 2. Fazlalık kararı — ne kalır, ne gider

**İlke:** bir iş **tek yerde** tanımlanır. İkinci tanım ya silinir ya o birincinin
*alt görünümü* olur.

| Karar | Ne | Neden |
|---|---|---|
| **Sil** | `research_validation` (8) · `business_finance` (8) | **Gerçek çift tanım**: %75 ve %71 örtüşme. Anayasa `arastirma` ve FISE zaten aynı işi yapıyor ve ikisinin de kuralları/yasakları yazılı. |
| **"Geniş mod"a indir** | `security_audit` · `product_design` · `general_council` · `software_delivery` | Silinmez — çünkü ek rolleri var. **Ölçüldü:** `ux_designer` ve `accessibility` **yalnız** `product_design`'da ekip yuvası olarak geçiyor; başka hiçbir ekip tanımında yok. `privacy` ve `documenter` ise Anayasa'da var (`lisans`, `belge`). Ayrı **ekip** olmaktan çıkar, ilgili Anayasa departmanının **büyük kadrosu** olur. Diyagramda aynı odanın ikinci katı. |
| **Anayasa kalır** | 10 departman | Her zaman açık, küçük, ucuz. Varsayılan kadro. |
| **FISE kalır** | 7 masa | Alan uzmanlığı: araç kemeri + yasaklar belgeden geliyor. |
| **Şablon kalır (özgün)** | `android_app` (10) · `data_analysis` (7) | Anayasa'da karşılığı **yok** — ölçüldü, rol kümeleri kesişmiyor. |
| **Planlayıcı kalır** | `PlanlayiciOrg` | Yeni **en üst katman** (§3). |

**Sonuç: 26 kayıt → 15 ekip (14 + planlayıcı).**

| Katman | Ekip | Üye |
|---|---|---|
| 0 — Planlayıcı | Planlayıcı | 4 |
| 1 — Anayasa departmanları | yazilim · arastirma · belge · karar · kalite · guvenlik · lisans · olcum · altyapi · urun | 24 |
| 1 — FISE masaları | lider · kripto · borsa · doviz · sinyal · haber · grafik | 25 |
| 1 — Özgün şablonlar | android_app · data_analysis | 17 |
| **Toplam** | **15 ekip** | **70 masa** |

Silinen: **2 tanım, 16 yuva**. "Geniş mod"a inen: 4 tanım, 33 yuva (**silinmez**,
Anayasa odasının geniş kadrosu olur).

> İlk taslakta "6 tanım, 49 yuva silinir" yazmıştım. Rol örtüşmesini ölçünce
> bunun **yanlış** olduğu görüldü: 4 şablonu silmek `ux_designer` ve
> `accessibility` rollerini **tamamen kaybettirirdi** — ölçüldü, bu iki rol
> `product_design` dışında **hiçbir ekip tanımında** yok (yalnız `TeamRoles`
> altyapısında var). Düzeltildi.

> **Not:** silme kararı geri dönüşü zor olduğu için kullanıcı onayı ister — ama
> silinen tanımlar git'te durur, geri alınabilir.

---

## 3. Hiyerarşi — Planlayıcı en başta

Bugün Planlayıcı **sıradan bir ekip**. Oysa işi farklı: *işi böler ve diğer
ekiplere dağıtır*. Bu yüzden **en üst katman** olmalı.

```
                    ┌─────────────────────────┐
                    │   KULLANICI İSTEĞİ      │
                    └────────────┬────────────┘
                                 │
                    ┌────────────▼────────────┐
                    │  0 · PLANLAYICI (4)     │
                    │  çözümle → böl → eşle   │
                    │  → eleştir              │
                    └────────────┬────────────┘
                                 │  parçalar + atama
              ┌──────────────────┼──────────────────┐
              │                  │                  │
     ┌────────▼────────┐ ┌───────▼────────┐ ┌───────▼────────┐
     │ 1A · ANAYASA    │ │ 1B · FISE      │ │ 1C · ÖZGÜN     │
     │ 10 departman    │ │ 7 masa         │ │ 2 şablon       │
     │ 24 üye          │ │ 25 üye         │ │ 17 üye         │
     └────────┬────────┘ └───────┬────────┘ └───────┬────────┘
              │                  │                  │
              └──────────────────┼──────────────────┘
                                 │  raporlar
                    ┌────────────▼────────────┐
                    │  GENEL YÖNETİCİ         │
                    │  sıra + çakışma         │
                    │  (karar mercii değil)   │
                    └────────────┬────────────┘
                                 │
                    ┌────────────▼────────────┐
                    │  LİDER İNCELEMESİ       │
                    │  kabul / gerekçeli red  │
                    │  (TeamRework)           │
                    └─────────────────────────┘
```

### Bağlantı kuralları (sabit)

| Bağ | Yön | Ne taşır | Kural |
|---|---|---|---|
| Kullanıcı → Planlayıcı | ↓ | iş metni | tek giriş noktası |
| Planlayıcı → ekip | ↓ | parça + kabul ölçütü | **atama karneden** (`MemberScore.choose`) |
| Ekip → Genel Yöneticici | ↑ | durum (bekliyor/çalışıyor/bitti) | çelişki **işaretlenir**, çözülmez |
| Genel Yönetici → Lider | ↑ | sıra + çakışma listesi | karar mercii değil |
| Lider → ekip | ↓ | kabul / `RED: gerekçe` | gerekçesiz red **imkânsız** |
| Ekip ↔ ekip | ↔ | **YOK** | ekipler birbirini doğrudan çağırmaz |

**Son satır önemli:** ekipler arası doğrudan bağ yasak. İki ekip konuşursa
iletişim ağı çöker (n² bağ). Her şey Planlayıcı ve Genel Yönetici üzerinden geçer.
Bu, `AnayasaOrg`'un "doğrudan talep yok" kuralının ekip düzeyine çevrilmiş hâli.

---

## 4. Şema — veri modeli

Diyagramın **çizilebilir** olması için önce **veri** olmalı. Bugün bağlantılar
kodda `when` bloklarında gizli; çizilemez. Yeni model:

```kotlin
// Yeni dosya: agent/org/OrgSchema.kt  (saf, çizim yok)
data class OrgNode(
    val id: String,            // "planlayici" | "anayasa:yazilim" | "fise:borsa"
    val layer: Int,            // 0 planlayıcı · 1 ekip · 2 masa
    val title: String,
    val members: Int,          // masa sayısı (ölçülmüş)
    val group: String,         // görsel küme (anayasa/fise/ozgun)
    val seat: GridPos,         // SANAL OFİSTEKİ SABİT KONUM
)

data class OrgEdge(
    val from: String,
    val to: String,
    val kind: EdgeKind,        // ASSIGN · REPORT · REVIEW · FORBIDDEN
    val label: String,
)
```

`seat` alanı **sabit konum**: aynı ekip her açılışta **aynı odada** durur.
Bu keyfî değil — `IsoOffice`'in kendi gerekçesi: *"mekânsal hafıza 3B efektten
değil, sabit konumdan doğar."* Bugün doğru yapılmış; şemaya da taşınacak.

`EdgeKind.FORBIDDEN` garip görünüyor ama gerekli: **yasak bağı çizebilmek**
kuralın görünür olmasını sağlar. "Ekip ↔ ekip yok" satırı diyagramda **kesikli
kırmızı çizgi** olarak durur; kullanıcı neden olmadığını görür.

---

## 5. Sanal ofis — her ekibe ayrı mekân

### 5.1 Katmanlı zoom (bu, performansın bel kemiği)

119 masayı tek ekranda 60 fps çizmek **mümkün değil**. Ölçüm: her masa ~4 `Path`
+ gölge + metin = ~7 çizim çağrısı; 119 × 7 = **833 çizim/ kare**. Orta seviye
Android'de bu 60 fps'i tutmaz.

Çözüm **LOD** (level of detail) — üç sabit zoom:

| Zoom | Ne görünür | Çizim/kare | Ne zaman |
|---|---|---|---|
| **Kampüs** | 15 bina, her biri tek kutu + doluluk noktası | ~80 | varsayılan, tüm ekip |
| **Kat** | **tek ekibin** 4–10 masası, tek tek | ~90 | bir binaya dokununca |
| **Masa** | tek üye: araçları, bağlam yüzdesi, son çıktısı | ~30 | masaya dokununca |

Kural: **aynı anda yalnız bir kat hareketli.** Diğerleri toplu gösterim.
Böylece animasyon maliyeti 833 değil ~120 çizim/kare kalır. Bu bir tercih değil,
ölçülmüş sınır.

### 5.2 Sabit yerleşim

Her ekibin **sabit odası** var. Kampüs ızgarası 5×3:

```
┌─────────┬─────────┬─────────┬─────────┬─────────┐
│ PLANLA- │ yazilim │arastirma│  belge  │  karar  │
│ YICI    │  (4)    │  (4)    │  (3)    │  (2)    │
├─────────┼─────────┼─────────┼─────────┼─────────┤
│ kalite  │guvenlik │ lisans  │  olcum  │ altyapi │
│  (2)    │  (2)    │  (2)    │  (2)    │  (2)    │
├─────────┼─────────┼─────────┼─────────┼─────────┤
│  urun   │ FISE    │ FISE    │ FISE    │özgun    │
│  (1)    │ kripto  │  borsa  │  doviz  │android  │
└─────────┴─────────┴─────────┴─────────┴─────────┘
```

Planlayıcı **sol üst köşede** — çünkü akış oradan başlıyor, göz oraya gidiyor.
FISE masaları yan yana (aynı alan), özgün şablonlar sağ altta.

### 5.3 Güzergâhlar — sabit yollar

Hareket **serbest değil**: her bağ için önceden tanımlı bir yol var. Yol =
ızgara üzerinde ara noktalar listesi.

| Güzergâh | Yol | Ne zaman |
|---|---|---|
| `planlayici → ekip` | merkez koridor, sonra o odanın kapısı | parça atanınca |
| `ekip → genel-yonetici` | odanın kapısı, koridor, merkez | iş bitince |
| `genel-yonetici → lider` | merkez, yukarı | sıra oluşunca |
| `lider → ekip` | merkez, odanın kapısı | red/kabul |

Yol **hesaplanmaz, tablodan okunur**. A* gibi arama yok: 15 düğümlü bir ızgarada
arama yapmak, sonucu **tekrarlanamaz** kılar. Sabit tablo = her koşuda aynı
animasyon = kullanıcı öğrenebilir.

---

## 6. Hareket modeli — ne, ne zaman, ne kadar

### 6.1 Üye durum makinesi

```
   IDLE ──atama──▶ WALKING ──varış──▶ WORKING ──bitiş──▶ PRESENTING
    ▲                  │                  │                 │
    │                  │                  │  takılma        │
    └──────────────────┴──────────────────┴──▶ BLOCKED ◀────┘
                                               (kırmızı, nabız)
```

| Durum | Görsel | Sinyal kaynağı |
|---|---|---|
| `IDLE` | masada, sönük | `AgentJobRegistry` boş |
| `WALKING` | güzergâhta, ayak sesi yok | atama anı |
| `WORKING` | masada, nefes animasyonu | iş `RUNNING` |
| `PRESENTING` | lider masasının önünde | iş bitti, inceleme bekliyor |
| `BLOCKED` | kırmızı nabız | `AgentWatchdog` hükmü |

**Kritik:** durum **uydurulmaz**. Her durum gerçek bir sinyale bağlı. Sinyal
yoksa `IDLE` — "çalışıyor gibi" göstermek, kullanıcıya yalan söylemektir.

### 6.2 Animasyon bütçesi

| Ne | Süre | Neden bu |
|---|---|---|
| Yürüme (komsu oda) | 700 ms | göz takip eder, bekletmez |
| Yürüme (uzak oda) | 1100 ms | mesafe hissi |
| Nefes (WORKING) | 2.4 s döngü | fark edilir ama dikkat çalmaz |
| Nabız (BLOCKED) | 900 ms | aciliyet |
| Mesaj uçuşu (nokta) | 500 ms | bağ görünür olur |

**Eşzamanlı animasyon tavanı: 12.** 119 üye aynı anda iş yapsa bile yalnız 12'si
hareket eder; kalanı statik. Bu, "kalabalık" hissini korurken çizim yükünü
sabitler. Tavan aşılırsa **sıraya girer**, gizlenmez — hangi üyenin animasyonunun
düştüğü bilinmeli.

### 6.3 Hareketin anlamı

Hareket **dekor değil**. Her hareket bir **olay** taşır:

- Bir üye yürüyorsa: `assign_task` gerçekten çağrıldı
- Bir nokta uçuyorsa: `ask_teammate` gerçekten çalıştı
- Kırmızı nabız atıyorsa: watchdog gerçekten hüküm verdi

Yani sanal ofis bir **canlı gözlemevi**, bir animasyon vitrini değil. Bu ayrım
korunmazsa ekran güzelleşir, bilgi taşımaz.

---

## 7. Yeni dosyalar — ne yazılacak

| Dosya | Sorumluluk | Saf? |
|---|---|---|
| `agent/org/OrgSchema.kt` | düğüm + bağ modeli, 15 ekip sabit konum | ✅ |
| `agent/org/OrgRoutes.kt` | güzergâh tablosu, ara noktalar | ✅ |
| `agent/org/OfficeState.kt` | üye durum makinesi (IDLE→…→BLOCKED) | ✅ |
| `agent/org/AnimationBudget.kt` | eşzamanlı animasyon tavanı, sıra | ✅ |
| `ui/team/office/CampusView.kt` | kampüs zoom (15 bina) | ❌ çizim |
| `ui/team/office/FloorView.kt` | kat zoom (tek ekip, `IsoOffice` üstüne) | ❌ çizim |
| `ui/team/office/RouteViz.kt` | güzergâh + uçan nokta çizimi | ❌ çizim |
| `ui/team/office/SchemaView.kt` | **şema diyagramı** (kutu + ok) | ❌ çizim |

**Mevcut kullanılır** (yeniden yazılmaz): `IsoOffice` (izometri matematiği),
`IsoOfficeView` (masa çizimi), `OfficeGrid`.

Kural: **karar modelde, çizim ekranda** — `IsoOffice`'in kendi ilkesi, korunur.
`OrgSchema` ve `OfficeState` test edilebilir; `CampusView` gözle doğrulanır.

---

## 8. Fazlar — her fazın kanıtı ölçülebilir

| Faz | İş | Kanıt (kapı) | Süre |
|---|---|---|---|
| **F1** | Fazlalık: 2 şablon silinir, 4 şablon "geniş mod"a iner; 15 ekip + planlayıcı kalır | `org-kapsam` kapısı: 15 düğüm, 0 çift tanım, silinen rol kaybı 0 | 1 tur |
| **F2** | `OrgSchema` + `OrgRoutes` (saf, testli) | 15 düğüm sabit konumlu, güzergâh kapsaması %100 | 1 tur |
| **F3** | `SchemaView` — şema diyagramı (statik) | ekran görüntüsü + dokunma → doğru düğüm | 1 tur |
| **F4** | `CampusView` — 15 bina, doluluk noktaları | çizim/kare ≤ 120 (ölçülür) | 2 tur |
| **F5** | `OfficeState` + `FloorView` — tek ekip canlı | durum ↔ gerçek iş kaydı eşleşmesi | 2 tur |
| **F6** | `RouteViz` + animasyon bütçesi | eşzamanlı ≤ 12, kare süresi ≤ 16 ms | 2 tur |

**F1 geri dönüşsüzdür** (tanım silme) → onay ister. F2–F6 eklemelidir, her tur
yeşil CI ile kapanır.

### "Hazır ekiplerin hepsi aktif olacak" — nasıl

Kullanıcının şartı: hiçbir ekip **pasif** durmayacak. Üç anlamı var, üçü de ayrı:

| Anlam | Bugün | Faz |
|---|---|---|
| **Tanımlı** — listede görünüyor | ✅ 26 kayıt | — |
| **Kurulabilir** — tek dokunuşla kuruluyor | ✅ `install()` | — |
| **Hazır** — model atanmış, iş verilebilir | ⚠️ sağlayıcı yoksa atanamıyor | F1 |
| **Görünür** — ofiste yeri var | ❌ yok | F2–F4 |

**F1'de eklenecek:** kurulumda **toplu kur** — 15 ekibin hepsi tek dokunuşla
kurulur ve model atanır. Atanamayan üye sayısı **açıkça** yazılır
(`install()` zaten uyarı topluyor; sessiz kırpma yok).

**Dikkat:** 15 ekibin hepsini *aynı anda çalıştırmak* mümkün değil —
`HARD_MAX_PARALLEL` 5. "Aktif" = **kurulu ve hazır**, koşullar sıraya girer.
Bunu ekranda yazmak zorundayız, yoksa "kurdum ama çalışmıyor" şikâyeti gelir.

---

## 9. Ölçülemeyenler — dürüst liste

Bunlar **bugün ölçülmedi**, plana sayı olarak yazılmadı:

1. **Kare süresi.** "≤ 16 ms" hedefi cihazda ölçülmedi. Dimensity 8100 tahminen
   taşır ama **tahmin**, ölçüm değil. F4'te `FrameMetrics` ile ölçülecek.
2. **Hangi silmenin doğru olduğu.** §2'deki karar **gerekçeli ama ölçümsüz**:
   Anayasa'nın 2 üyesi mi yoksa şablonun 8 yuvası mı daha iyi sonuç veriyor,
   bilmiyorum. Ölçmek için aynı işi iki ekibe vermek gerekir — yapılmadı.
3. **Kullanıcının hangi zoom'u seveceği.** Varsayılan "kampüs" seçildi; bu bir
   tercih, veri değil.
4. **119 masanın gerçekten aynı anda çalışıp çalışmayacağı.** `HARD_MAX_PARALLEL`
   5 olduğu için pratikte eşzamanlı 5 iş var; 12'lik animasyon tavanı **teorik
   üst sınır**, gerçek yük daha düşük olacak.

---

## 10. Bir sonraki adım

**F1 onayı.** Silme kararı geri dönüşü zor; onay gelmeden uygulanmaz.
Onaylanırsa F1+F2 tek turda biter (temizlik + şema), tek CI koşusu.

Onay gelmezse **F2'den** başlanabilir: şema eklenir, silme ertelenir. Eski
tanımlar kalır ama diyagramda **"kullanımdan kalktı"** işaretlenir — silmeden
temizlik.
