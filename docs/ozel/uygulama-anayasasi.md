# Uygulama Anayasası (ekip anayasası)

> **Sürüm:** 4.0.0 · **Tarih:** 2026-12-12
> **Önceki:** "Minis X Şirketi Rol Anayasası v3.0" — 15 departman / 30 ekip / 180 üye
> **Kod:** `agent/team/AnayasaOrg.kt` · **Kapı:** `scripts/ozel/anayasa-kapsam.py`
> **Kapsam:** 10 alan · 24 post · 5 çalışma grubu

---

## 0. Adlandırma değişikliği

Belge "şirket anayasası" diyordu. Bu depo bir şirket değil, bir **uygulama**;
kadro da müşteriye hizmet eden bir organizasyon değil, **bu projeyi yürüten
ekip**. Bu yüzden:

| Eski | Yeni | Gerekçe |
|---|---|---|
| Şirket anayasası | **Uygulama anayasası / ekip anayasası** | Ortada şirket yok |
| Departman | **Alan** (`field`) | Satış/pazarlama yok; alanlar ölçülebilir |
| Üye / kadro | **Post** | 180 "üye" bir topluluktu; 24 "post" bir görev listesi |
| Ekip (6 kişilik, 30 tane) | **Çalışma grubu** (≤5) | Tek dalgada çalışır |

Belge artık **kural değil, karar** belgesidir: denetlenebilir kısmı kodda
(`AnayasaOrg`) ve kapıda; geri kalanı istem metnidir.

---

## 1. Senin belgende bulunan altı mantık hatası (ölçüldü)

Bunlar zevk meselesi değil; her biri koda çarptığında **gerçek arıza** üretir.

### H1 · Eskalasyon isteniyor, hedef yok
Kural 3 "kritik kararlarda üst birime eskalasyon zorunlu" diyor.
**Ölçüm:** belgede "eskalasyon" 2 kez geçiyor, "üst birim" tanımı **yok**,
tek somut hedef CEO (1 kez). C-suite 6 koltuk: CEO, COO, CFO, CTO, CSO, CHRO.
Hukuk, Pazarlama, **Siber Güvenlik** ve **Risk** departmanlarının üst yönetimde
koltuğu yok — oysa CTO'nun yasağı "güvenlik ekibini atlamak", Risk'in işi
zaten eskale etmek. **En riskli dört departmanın eskale edeceği kimse yok.**
→ v4: 10 koltuk; CISO, CLO, CMO, CRO eklendi.

### H2 · Kural 6 kodun tersini söylüyor
"Bir üye başka ekibin üyesinden **doğrudan iş talep edemez**; talepler ekip
yöneticisi üzerinden iletilir."
**Ölçüm:** kodda `ask_teammate` **18 rolün hepsinde** var; yönetici kenarı hiç
yok. Yani bu kural bugün uygulansa kod onu **reddeder**. Bir belge, kodun tersini
yazdığında okuyan kişi yanlış model öğrenir.
→ v4: kural silindi, yerine "gruplar arası iletişim `ask_teammate` ile açıktır
ve bu bilinçlidir" yazıldı.

### H3 · 180 üye, eşzamanlı tavan 5
**Ölçüm:** `TeamRoles.HARD_MAX_PARALLEL = 5` → 180 ÷ 5 = **36 dalga**.
Üye başına ~215 karakter istem → kadro tek başına ~9,7k token; koşu bütçesi
(`BUDGET_CAP`, `MAX_ROUNDS = 20`) bunu taşımaz. Kadro "sığmaz" değil, **koşuya
sığmaz**.
→ v4: 24 post, 5 grup, her grup ≤5 → her grup **tek dalgada**.

### H4 · Belgedeki 7 araçtan 4'ü kodda yok
`web_search`, `spawn_agent`, `cronjob`, `agent_report` bu projede yok.
`MemberToolBelt.resolve()` bilinmeyen adı **sessizce atar** (hata vermez).

| Sonuç | Üye |
|---|---|
| Araçlarının tamamı gerçek | 55 |
| Bir kısmı sessizce düşüyor | 120 |
| **Sıfır araca düşen** | **5** (İş Geliştirme Müdürü, Mevzuat Takip Uzmanı, Kurumsal Satış Müdürü, Sosyal Medya Yöneticisi, Üniversite İlişkileri Uzmanı) |

Beş üye koşuya çıkar, hiçbir araç çağıramaz, rapor "sessiz" der; kimse nedenini
bilmez. → v4: araçlar gerçek adlarla, kapı `MEMBER_ALLOWED`'a karşı denetliyor.

### H5 · 65 üye çıktı üretiyor, yazacak aracı yok
**Ölçüm:** "Çıktı: … raporu / tutanağı / kaydı" diyen 180 üyenin **65'inde**
`file_write` **ve** `shell_execute` yok. Örneğin CEO'nun çıktısı "Karar kaydı"
ama araçları `spawn_agent, agent_report, file_read` — o kayıt **nereye** yazılacak?
Ayrıca 153/180 çıktının son kelimesi aynı ("raporu"): alan bilgi taşımıyor.
→ v4: çıktısı belge olan post yazabiliyor (kapı bunu zorunlu tutuyor); çıktı
türü 178 etiket yerine `ReplyFormat` (serbest / satır / JSON).

### H6 · Rol serbest metin, kemer çözülemiyor
Roller "CEO", "Vergi Muhasebecisi" gibi serbest metin. `rolePreset()` bunları
çözemez; **çözemezse üye tam kemeri alır** (`shell_execute`, `file_write`,
`browser_use`, `subagent_task`). Yani "her üye yalnızca kendi araçlarını
kullanır" kuralını uygulayan şey belgenin niyeti değil, `tools` alanının
tesadüfen dolu olması.
→ v4: rol = `TeamRoles` anahtarı (18'den biri); kapı eşliyor.

### Ayrıca: ızgara simetrisi
15 departmanın **hepsi tam 12**, 30 ekibin **hepsi tam 6** üye. Gerçek bir
organizasyonda Satış 40, Hukuk 3 kişidir. Bu, belgenin ihtiyaçtan değil
tasarımdan doğduğunu gösteriyor: **şirket modeli değil, şirket şablonu**.

### Belgenin gerçekten iyi yaptığı üç şey
1. **`Yasak:` alanı** — 180/180 dolu. Yapılmayacak şeyi yazmak, yapılacak şeyi
   yazmaktan çok hata engeller. Bu depoda nadir ve değerli bir refleks.
2. **Üye başına 2 kural** — `MAX_RULES = 6` sınırının içinde; istem şişmiyor.
3. **180/180 tekil ad** — `MemberSpecs.checkAll` eşsizlik istiyor, belge uyuyor.

---

## 2. Projeye uyarlama: şirket departmanı → gerçek alan

| Belgedeki departman | Buradaki alan | Neden bu |
|---|---|---|
| Üst Yönetim | `karar` | Karar, sıra, kapsam |
| Finans / Muhasebe | `olcum` | Bütçe = token ve CI dakikası; mutabakat = **belge iddiası** |
| Hukuk / Uyum | `lisans` | Hukuk değil: lisans, gizlilik, tedarik zinciri |
| Yatırım ve Risk | `olcum` + `guvenlik` | Risk limiti = ölçüm; risk bulgusu = güvenlik |
| Satış | **kesildi** | Bu depoda satış yok; uydurmak ölü ağırlık |
| Pazarlama / Dijital | `belge` | Duyuru değil: yayın notu, belge tazeliği, çeviri |
| Ürün ve Ar-Ge | `urun` | Kapsam ve yapılmayacaklar |
| Yazılım | `yazilim` | Kod ve mimari |
| Altyapı, Veri, YZ | `altyapi` | Sandbox, sağlayıcı, şema |
| Siber Güvenlik | `guvenlik` | Sızıntı, izin, yol kaçışı |
| İnsan Kaynakları | `karar` | Yetenek = rol ve kemer kapsamı |
| Operasyon ve Tedarik | `altyapi` | Tedarik zinciri = bağımlılık, sabitlenmiş SHA |
| Kalite ve Araştırma | `kalite` + `arastirma` | Test kapıları + kaynak doğrulama |

Kesilen 156 ünvan silinmedi: her biri kalan bir postun kuralı/yasağı içinde
**alt görev**. Örnek: "Vergi Muhasebecisi" → Mali İşler Sorumlusu'nun *"vergi
beyanını mevzuata uygun hazırla"* kuralı. Özgün liste
`docs/ozel/katalog/katalog-cihaz-v1.md` ve yüklenen anayasa metninde duruyor.

---

## 3. Kadro: 24 post, 5 grup

### Grup `karar` (5)
| Post | Rol | Araçlar | Yapmaz |
|---|---|---|---|
| Genel Müdür | `synthesizer` | file_read, note, file_write | ölçülmemiş iddiayı karar gerekçesi saymaz |
| Operasyon Sorumlusu | `analyst` | file_read, task_list, assign_task | sırayı atlayıp iş başlatmaz |
| Ürün Sorumlusu | `product` | file_read, note | onaysız kapsam büyütmez |
| Teknoloji Sorumlusu | `engineer` | file_read, shell_execute, verify | güvenlik incelemesini atlamaz |
| Kalite Sorumlusu | `tester` | verify, shell_execute, file_write | kanıtsız "geçti" demez |

### Grup `risk` (5)
| Post | Rol | Araçlar | Yapmaz |
|---|---|---|---|
| Güvenlik Sorumlusu | `security` | file_read, verify | kanıtsız "güvenli" demez |
| Lisans ve Uyum Sorumlusu | `privacy` | file_read, verify, file_write | kaynaksız uyum beyanı vermez |
| Risk Sorumlusu | `security` | file_read, verify | bulguyu gizlemez |
| Uyum Denetçisi | `fact_checker` | file_read, verify | doğrulanmamış sayıyı doğru saymaz |
| Güvenlik Operasyon Analisti | `security` | verify, file_read | kapısı olmayan bulguyu kapatmaz |

### Grup `yazilim` (5)
| Post | Rol | Araçlar | Yapmaz |
|---|---|---|---|
| Yazılım Mimarı | `engineer` | file_write, file_edit, shell_execute, verify | testi olmayan değişikliği "bitti" saymaz |
| Veri ve Altyapı Mühendisi | `data_engineer` | shell_execute, file_read, file_write | göçsüz şema değişikliği yapmaz |
| Test Mühendisi | `tester` | verify, shell_execute | yeşil testi kanıt saymadan raporlamaz |
| Hata Ayıklayıcı | `debugger` | shell_execute, file_read, file_edit | belirtiyi kök neden diye sunmaz |
| Kod Editörü | `editor` | file_read, file_edit | çalışan kodu "sadeleştirme" adına değiştirmez |

### Grup `belge` (5)
| Post | Rol | Araçlar | Yapmaz |
|---|---|---|---|
| Belge Sorumlusu | `documenter` | file_read, file_write, file_edit | üretilen sayfayı elle düzenlemez |
| Sürüm Sorumlusu | `documenter` | file_read, file_write, shell_execute | versionCode'u iki kez yayınlamaz |
| Maliyet Analisti | `analyst` | shell_execute, file_read, file_write | ölçülmemiş maliyeti gerçek gibi göstermez |
| Bağımlılık Analisti | `data_engineer` | shell_execute, file_read | sabitlenmemiş sürümü bırakmaz |
| Çeviri Sorumlusu | `editor` | file_read, file_write | eksik çeviriyi sessizce İngilizceye düşürmez |

### Grup `arastirma` (4)
| Post | Rol | Araçlar | Yapmaz |
|---|---|---|---|
| Araştırmacı | `researcher` | browser_use, file_read | kaynaksız iddia yazmaz |
| Doğrulayıcı | `fact_checker` | browser_use, file_read, verify | tek kaynağı doğrulama saymaz |
| Sentezci | `synthesizer` | file_read, note, file_write | çelişen bulguyu tek sese indirgemez |
| Eleştirmen | `critic` | file_read, browser_use | çürütemediği iddiayı zayıf göstermez |

> Hiçbir post model/sağlayıcı **uydurmaz**: alanlar boş, atama seçiciden.

---

## 4. Belgeden çıkarılan yeni işler (bu projede eksikti)

Belge bir şirketi anlatıyordu ama rolleri **gerçek boşluklarımızı** işaret
ediyor. Karşılıkları:

| Belgedeki rol | İşaret ettiği boşluk | Durum |
|---|---|---|
| Mutabakat Uzmanı | Belge iddiası ↔ kaynak çelişkisi | **VAR**: `belge-gecikme`, `surum-iddia`, `build-iddia` |
| Vergi Muhasebecisi | Lisans/uyum taraması | **KISMİ**: `SECURITY.md` + lisans başlığı yok → açık iş |
| Teknoloji İzleme Uzmanı | Bağımlılık sürüm kayması | **YOK** → aday kapı (aşağıda) |
| Tedarik Zinciri Denetçisi | Sabitlenmemiş eylem sürümleri | **VAR**: `action-sha` (50/50 sabit) |
| Denetim Komitesi | Bağımsız denetim izi | **VAR**: `KARAR/HATA` defterleri + `iddia` kapısı |
| Bilgi Güvenliği (CISO) | Üst yönetimde güvenlik sesi | **YOK** → aşağıdaki aday |
| Kalite Sorumlusu | Test kapsamı | **VAR**: `test-kalite`, `80-TESTLER` |

### Aday işler (bu turda yapılmadı, sıraya yazıldı)
1. **`bagimlilik-kaymasi`** — `build.gradle.kts`'teki her bağımlılığın sürümü
   sabit mi, iki modülde aynı sürüm mü? (Teknoloji İzleme Uzmanı)
2. **`lisans-baslik`** — her kaynak dosyada lisans başlığı (Vergi/Uyum).
3. **`yetim-kapi`** — `kapi.py`'de kayıtlı ama hiçbir workflow'da koşmayan kapı
   (Denetim Komitesi). Bugün 83 kapının kaçı CI'da koşuyor, ölçülmedi.
4. **`kadir`/`yetki-devri`** — `subagent_task` ile açılan alt ajana hangi
   araçların geçtiği tanımsız (H4'ün kalıntısı). Belgede `spawn_agent` vardı,
   kodda `subagent_task` var ama **yetki daraltması yok**.

---

## 5. Bu belgenin kendi denetimi

| Denetim | Nerede |
|---|---|
| Her rol `TeamRoles`'da | `anayasa-kapsam` |
| Her araç `MEMBER_ALLOWED` içinde | `anayasa-kapsam` |
| Her postta `YAPMA:` maddesi | `anayasa-kapsam` |
| Grup ≤ `HARD_MAX_PARALLEL` | `anayasa-kapsam` |
| Ad eşsizliği (24/24) | `anayasa-kapsam` + `MemberSpecs.checkAll` |
| Belge postu yazabiliyor | `anayasa-kapsam` |
| Kural sayısı ≤ `MAX_RULES` | `anayasa-kapsam` |
| Sürüm iddiası | `surum-iddia` |
| Kotlin tarafı | `AnayasaOrgTest` (14 test) |

**Kural:** bu sayfadaki sayılar elle yazılmış hedef değil, `AnayasaOrg`'dan
okunmuş değerlerdir. Kadro değişirse kapı kırmızı yanar.
