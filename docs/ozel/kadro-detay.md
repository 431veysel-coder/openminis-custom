# Kadro detayı — her ekip, her üye, her araç

> Üretilir: `scripts/ozel/kadro-detay.py`. Kaynak: `agent/org/OrgRoster.kt`.
> **17 ekip · 101 üye · 24 alt ajan**

## Araç kullanımı

| Araç | Kaç üyede |
|---|---|
| `file_read` | 80 |
| `shell_execute` | 31 |
| `note` | 25 |
| `browser_use` | 23 |
| `file_write` | 20 |
| `task_update` | 7 |
| `verify` | 7 |
| `ask_teammate` | 4 |
| `file_edit` | 3 |
| `assign_task` | 3 |
| `memory_get` | 1 |
| `memory_write` | 1 |
| **toplam atama** | **205** |

## Ekipler

| Ekip | Alan | Lider | Üye | Alt ajan |
|---|---|---|---|---|
| **anayasa:arastirma** | arastirma | Araştırma Lideri | 4 | 2 |
| **anayasa:belge** | belge | Belge Lideri | 6 | 1 |
| **anayasa:isletim** | isletim | İşletim Lideri | 6 | 3 |
| **anayasa:karar** | yonetim | Genel Müdür | 6 | 2 |
| **anayasa:risk** | risk | Risk Lideri | 7 | 2 |
| **anayasa:yazilim** | yazilim | Yazılım Lideri | 7 | 5 |
| **fise:borsa** | finans | Borsa Lideri | 5 | 0 |
| **fise:doviz** | finans | Döviz Lideri | 5 | 0 |
| **fise:grafik** | finans | Grafik Lideri | 5 | 0 |
| **fise:haber** | finans | Haber Lideri | 5 | 0 |
| **fise:kripto** | finans | Kripto Lideri | 5 | 0 |
| **fise:lider** | finans | FISE Lideri | 3 | 1 |
| **fise:sinyal** | finans | Sinyal Lideri | 5 | 0 |
| **planlayici** | planlama | Plan Lideri | 9 | 4 |
| **sablon:android_app** | mobil | Android Lideri | 8 | 2 |
| **sablon:data_analysis** | veri | Veri Lideri | 6 | 1 |
| **sablon:product_design** | tasarim | Tasarım Lideri | 9 | 1 |

---

## Üye üye

### anayasa:arastirma · arastirma (4 üye)

Sinerji: planlayici · anayasa:karar · anayasa:belge (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Araştırma Lideri** — 👑 lider · rol `researcher`

- araç: `browser_use`, `file_read`, `note`
- kural: Her bulguyu kaynağıyla yaz; kaynaksız iddia bulgu değil.
- kural: Karşı görüşü aramadan sonuç yazma.
- ↳ alt ajan: **Kaynak Toplayıcı** (`researcher`)
- ↳ alt ajan: **Çelişki Bulucu** (`fact_checker`)

**Pazar Araştırmacısı** — üye · rol `researcher`

- araç: `browser_use`, `note`
- kural: Rakip/alternatif tablosunu yaz; boş hücre bırakma.

**Teknik Araştırmacı** — üye · rol `researcher`

- araç: `browser_use`, `file_read`
- kural: Sürüm ve lisans bilgisini yaz.

**Sentezci** — üye · rol `synthesizer`

- araç: `file_read`, `note`
- kural: Çelişen kaynağı çözme — çelişki olarak yaz.

### anayasa:belge · belge (6 üye)

Sinerji: anayasa:yazilim · anayasa:arastirma (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Belge Lideri** — 👑 lider · rol `documenter`

- araç: `file_read`, `file_write`, `file_edit`
- kural: Her sayıyı kaynağına bağla; kaynaksız sayı yazma.
- kural: Belge kodu yalanlıyorsa belge yanlıştır — kodu değil belgeyi düzelt.
- ↳ alt ajan: **Sayı Doğrulayıcı** (`fact_checker`)

**Teknik Yazar** — üye · rol `documenter`

- araç: `file_read`, `file_write`
- kural: Okuyucunun ilk sorusunu ilk paragrafta cevapla.

**Sürüm Sorumlusu** — üye · rol `documenter`

- araç: `file_read`, `file_write`
- kural: Sürüm notunda ölçülmüş sayı kullan.

**Kaynak Doğrulayıcı** — üye · rol `fact_checker`

- araç: `file_read`, `shell_execute`
- kural: Her iddiayı dosya:satır ile doğrula; doğrulanmayanı 'ölçülmedi' yaz.

**Çeviri Denetçisi** — üye · rol `editor`

- araç: `file_read`, `file_edit`
- kural: Eksik çeviri anahtarını sayıyla yaz.

**Belge Küratörü** — üye · rol `documenter`

- araç: `file_read`, `file_write`
- kural: Elle yazılan ile üretilen belgeyi ayır; üretileni elle düzenleme.

### anayasa:isletim · isletim (6 üye)

Sinerji: planlayici · anayasa:karar · anayasa:belge · anayasa:risk (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**İşletim Lideri** — 👑 lider · rol `synthesizer`

- araç: `file_read`, `note`, `shell_execute`, `task_update`
- kural: Her satırı ölçümle bağla: disk, RAM, süre, hata sayısı.
- kural: Bir arıza varsa önce TEŞHİS yaz, sonra düzeltme öner.
- ↳ alt ajan: **Durum Toplayıcısı** (`data_engineer`)

**Hafıza Bekçisi** — üye · rol `analyst`

- araç: `file_read`, `memory_get`, `memory_write`, `note`
- kural: Hangi katman doldu, hangisi sıkıştırıldı — adıyla yaz.
- kural: Kesilen bilgi varsa kaybı açıkça yaz; sessiz kırpma yasak.
- ↳ alt ajan: **Katman Tarayıcısı** (`researcher`)

**Gözcü Sorumlusu** — üye · rol `debugger`

- araç: `file_read`, `shell_execute`, `note`
- kural: Donma/boş laf/kaçma hükmünü gerekçesiyle yaz — 'takıldı' tek başına yeterli değil.
- kural: Aynı üye üç turda aynı hatayı verdiyse döngü olarak işaretle.
- ↳ alt ajan: **Log Avcısı** (`debugger`)

**Bakım Sorumlusu** — üye · rol `engineer`

- araç: `shell_execute`, `file_read`, `file_write`
- kural: Yedek yaşı ve boyutu yazılmadan 'yedek var' deme.
- kural: Log saklama süresini ve silinen satır sayısını yaz.

**Bütçe Sorumlusu** — üye · rol `data_engineer`

- araç: `file_read`, `shell_execute`, `note`
- kural: Jeton/kota harcamasını model bazında yaz; tahmini değil ölçüm.
- kural: Sınır yoksa 'sınırsız' deme — 'ölçülmedi' yaz.

**Kullanıcı Temsilcisi** — üye · rol `product`

- araç: `file_read`, `note`, `ask_teammate`
- kural: Her isteği kullanıcının kendi cümlesiyle bağla; yorum katma.
- kural: İstenmeyen işi kapsama ekleme — kapsamı büyütmek plan değil.

### anayasa:karar · yonetim (6 üye)

Sinerji: planlayici · anayasa:risk · anayasa:yazilim (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Genel Müdür** — 👑 lider · rol `synthesizer`

- araç: `file_read`, `note`, `file_write`, `task_update`
- kural: Kararı sen bağlarsın; çelişen iki görüş varsa çelişkiyi yaz, gizleme.
- kural: Bütçe/süre uydurma — ölçüm yoksa 'ölçülmedi' yaz.
- ↳ alt ajan: **Karar Özetçisi** (`synthesizer`)

**Operasyon Sorumlusu** — üye · rol `analyst`

- araç: `file_read`, `task_update`
- kural: Sırayı ve bağımlılığı yaz; çakışan işi işaretle.

**Ürün Sorumlusu** — üye · rol `product`

- araç: `file_read`, `note`
- kural: Kapsamı kullanıcı sözüyle sınırla; yeni özellik ekleme.

**Teknoloji Sorumlusu** — üye · rol `engineer`

- araç: `file_read`, `shell_execute`
- kural: Teknik kararı ölçülebilir kıl: hangi dosya, hangi test.
- ↳ alt ajan: **Derleme Gözcüsü** (`engineer`)

**Kalite Sorumlusu** — üye · rol `tester`

- araç: `file_read`, `verify`
- kural: Kabul ölçütünü yazmadan karar kapatma.

**Güvenlik Sorumlusu** — üye · rol `security`

- araç: `file_read`, `shell_execute`
- kural: Risk satırını 'olabilir' değil 'şu dosyada şu izin' diye yaz.

### anayasa:risk · risk (7 üye)

Sinerji: anayasa:karar · anayasa:yazilim · sablon:android_app (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Risk Lideri** — 👑 lider · rol `security`

- araç: `file_read`, `shell_execute`, `file_write`
- kural: Her riski olasılık × etki ile yaz; ikisi de ölçülmemişse 'ölçülmedi'.
- kural: Kabul edilen riski kayda geçir; sessiz kabul yasak.
- ↳ alt ajan: **İzin Tarayıcısı** (`security`)

**Tehdit Modelleyici** — üye · rol `security`

- araç: `file_read`, `browser_use`
- kural: Girdi noktalarını ve güven sınırlarını yaz.

**Gizlilik Denetçisi** — üye · rol `privacy`

- araç: `file_read`, `shell_execute`
- kural: Her dış çağrıda ne gönderildiğini yaz; 'şifreli' demek yeterli değil.
- ↳ alt ajan: **Sır Tarayıcısı** (`privacy`)

**Bağımlılık Denetçisi** — üye · rol `reviewer`

- araç: `file_read`, `shell_execute`
- kural: Yeni bağımlılığı lisans + boyut ile yaz.

**Erişilebilirlik Denetçisi** — üye · rol `accessibility`

- araç: `file_read`
- kural: Dokunma hedefi ve okunabilirlik eşiğini sayıyla yaz.

**Tedarik Zinciri Denetçisi** — üye · rol `security`

- araç: `file_read`, `shell_execute`
- kural: Her workflow'da tetikleyiciyi ve izni yaz; `*` izin kırmızıdır.
- kural: Action sürümlerini commit SHA'sıyla doğrula; etiket yeterli değil.

**Kurtarma Planlayıcısı** — üye · rol `engineer`

- araç: `file_read`, `shell_execute`
- kural: Her riskin geri dönüş yolunu yaz; dönüşü olmayanı işaretle.

### anayasa:yazilim · yazilim (7 üye)

Sinerji: anayasa:risk · anayasa:karar · sablon:android_app · sablon:data_analysis (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Yazılım Lideri** — 👑 lider · rol `engineer`

- araç: `file_read`, `file_write`, `shell_execute`, `verify`
- kural: Her değişikliği dosya:satır ile bağla; dosyasız iddia yok.
- kural: Yeşil CI olmadan 'bitti' deme.
- ↳ alt ajan: **Kapı Koşucusu** (`tester`)
- ↳ alt ajan: **Import Denetçisi** (`reviewer`)

**Sistem Mimarı** — üye · rol `engineer`

- araç: `file_read`, `file_write`, `shell_execute`
- kural: Yeni sorumluluk = yeni dosya; dosya şişirilmez.

**Kotlin Geliştirici** — üye · rol `engineer`

- araç: `file_read`, `file_write`, `shell_execute`
- kural: Nullable alanı testte `<=` ile kullanma — tip denetimi yok.

**Hata Ayıklayıcı** — üye · rol `debugger`

- araç: `file_read`, `shell_execute`
- kural: Kök nedeni yazmadan düzeltme önerme.
- ↳ alt ajan: **Log Avcısı** (`debugger`)

**Kod Denetçisi** — üye · rol `reviewer`

- araç: `file_read`, `shell_execute`
- kural: Her bulguyu dosya:satır ile yaz; genel kanı yok.

**Kod Editörü** — üye · rol `editor`

- araç: `file_read`, `file_write`, `file_edit`
- kural: Yorumu silerek satır düşürme — gerekçe bilgi taşır.

**Performans Analisti** — üye · rol `debugger`

- araç: `file_read`, `shell_execute`, `note`
- kural: Ana thread'de ne var, ölç: disk okuma, ağ, kilit. Tahmin yok.
- ↳ alt ajan: **ANR İzleyici** (`debugger`)
- ↳ alt ajan: **R8 Denetçisi** (`reviewer`)

### fise:borsa · finans (5 üye)

**Borsa Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Hisse Analisti** — üye · rol `analyst`

- araç: `browser_use`, `file_read`
- kural: Her hisseyi sayıyla yaz; hedef fiyat verme.

**Sektör Araştırmacısı** — üye · rol `researcher`

- araç: `browser_use`
- kural: Sektör karşılaştırmasını tablo yap.

**Makro Analist** — üye · rol `analyst`

- araç: `browser_use`, `note`
- kural: Makro veriyi tarihiyle yaz.

**Veri Mühendisi** — üye · rol `data_engineer`

- araç: `shell_execute`
- kural: Veri aralığını ve kaynağını yaz.

### fise:doviz · finans (5 üye)

**Döviz Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Kur Analisti** — üye · rol `analyst`

- araç: `browser_use`
- kural: Kuru zaman damgasıyla yaz.

**Merkez Bankası İzleyicisi** — üye · rol `researcher`

- araç: `browser_use`
- kural: Kararı kaynağıyla yaz.

**Veri Mühendisi** — üye · rol `data_engineer`

- araç: `shell_execute`
- kural: Seriyi eksiksiz tut; eksik günü işaretle.

**Karşı Görüş Analisti** — üye · rol `adversary`

- araç: `file_read`, `note`
- kural: Ana senaryonun tersini yaz.

### fise:grafik · finans (5 üye)

**Grafik Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Baş Teknik Analist** — üye · rol `analyst`

- araç: `browser_use`, `file_read`
- kural: Seviyeyi sayıyla ver; garanti yön yazma.

**Gösterge Analisti** — üye · rol `analyst`

- araç: `file_read`
- kural: RSI/MACD/MA değerlerini sayıyla yaz.

**Mum ve Hacim Analisti** — üye · rol `analyst`

- araç: `file_read`
- kural: Formasyonu adlandır, hacim onayını ayrı satırda yaz.

**Grafik Testçisi** — üye · rol `tester`

- araç: `file_read`, `verify`
- kural: Grafikteki her seviyeyi veriyle doğrula.

### fise:haber · finans (5 üye)

**Haber Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Haber Tarayıcı** — üye · rol `researcher`

- araç: `browser_use`
- kural: Haberi tarih ve kaynakla yaz.

**Kaynak Doğrulayıcı** — üye · rol `fact_checker`

- araç: `browser_use`, `file_read`
- kural: Tek kaynaklı haberi 'doğrulanmadı' diye işaretle.

**Etki Analisti** — üye · rol `analyst`

- araç: `file_read`, `note`
- kural: Haberin etkisini ölçülebilir yaz.

**Sentezci** — üye · rol `synthesizer`

- araç: `file_read`
- kural: Günün haberlerini tek özete indir.

### fise:kripto · finans (5 üye)

**Kripto Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Zincir Analisti** — üye · rol `analyst`

- araç: `browser_use`, `file_read`
- kural: Zincir üstü metrikleri sayıyla yaz.

**Protokol Araştırmacısı** — üye · rol `researcher`

- araç: `browser_use`
- kural: Protokol değişikliğini kaynağıyla yaz.

**Veri Mühendisi** — üye · rol `data_engineer`

- araç: `shell_execute`, `file_read`
- kural: Veriyi normalize et; boşluk varsa işaretle.

**Güvenlik Analisti** — üye · rol `security`

- araç: `browser_use`, `file_read`
- kural: Akıllı sözleşme riskini yaz.

### fise:lider · finans (3 üye)

Sinerji: fise:kripto · fise:borsa · fise:doviz · fise:sinyal (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**FISE Lideri** — 👑 lider · rol `synthesizer`

- araç: `file_read`, `note`, `ask_teammate`, `task_update`
- kural: Altı masanın çıktısını tek karara indir; çelişkiyi yaz.
- kural: Yatırım tavsiyesi yazma — sinyal üretirsin, tavsiye değil.
- ↳ alt ajan: **Masa Özetçisi** (`synthesizer`)

**Sinyal Denetçisi** — üye · rol `fact_checker`

- araç: `browser_use`, `file_read`
- kural: Kritik sinyal için iki bağımsız kaynak iste; tek kaynakla sinyal yok.

**Risk Sorumlusu** — üye · rol `security`

- araç: `file_read`, `note`
- kural: Her sinyalin ters senaryosunu yaz.

### fise:sinyal · finans (5 üye)

**Sinyal Lideri** — 👑 lider · rol `analyst`

- araç: ölçülmedi

**Sinyal Analisti** — üye · rol `analyst`

- araç: `file_read`, `note`
- kural: Her sinyale güven düzeyi yaz.

**Kaynak Doğrulayıcı** — üye · rol `fact_checker`

- araç: `browser_use`
- kural: İki bağımsız kaynak yoksa sinyal yayınlama.

**Sentezci** — üye · rol `synthesizer`

- araç: `file_read`
- kural: Sinyalleri çakışma varsa çakışma olarak yaz.

**İzleme Analisti** — üye · rol `researcher`

- araç: `browser_use`
- kural: Sinyalin geçerlilik süresini yaz.

### planlayici · planlama (9 üye)

Sinerji: anayasa:arastirma · anayasa:karar · anayasa:isletim · anayasa:belge (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Plan Lideri** — 👑 lider · rol `synthesizer`

- araç: `file_read`, `task_update`, `assign_task`, `ask_teammate`
- kural: Planı sen kapatırsın: her parça bir ekibe ve bir kabul ölçütüne bağlanmadan plan bitmiş sayılmaz.
- kural: Gerekçesiz red yasak — reddederken kusuru tek cümlede yaz.
- ↳ alt ajan: **Parça Denetçisi** (`reviewer`)

**İş Çözümleyici** — üye · rol `analyst`

- araç: `file_read`, `browser_use`, `note`
- kural: Kapsamı tek cümleye, kısıtları madde listesine indir.
- kural: Yapılmayacakları da yaz — kapsamı büyütmek plan değil.
- ↳ alt ajan: **Kapsam Tarayıcısı** (`researcher`)

**Görev Bölücü** — üye · rol `synthesizer`

- araç: `file_read`, `note`, `task_update`, `assign_task`
- kural: Her parça tek başına bitirilebilir olmalı; bağımlılığı `dependsOn` ile yaz.
- kural: Parça sayısını eşzamanlı tavanla karşılaştır, sırayı ona göre kur.

**Ekip Eşleştirici** — üye · rol `product`

- araç: `file_read`, `task_update`, `assign_task`, `ask_teammate`
- kural: Atamayı karnedeki benzer işe göre yap; gerekçeyi tek satırda yaz.
- kural: Hiçbir üye yoksa atamayı boş bırak, uydurma atama yapma.

**Kaynak Planlayıcı** — üye · rol `researcher`

- araç: `file_read`, `browser_use`, `note`
- kural: Her parçaya gereken **araçları** yaz; araçsız parça plana girmez.
- kural: Ölçülmemiş süre/bütçe yazma — süre yalnız geçmiş koşulardan gelir.
- ↳ alt ajan: **Araç Kâşifi** (`researcher`)

**Plan Eleştirmeni** — üye · rol `critic`

- araç: `file_read`, `browser_use`
- kural: Planı çürütmeye çalış: hangi parça belirsiz, hangi bağımlılık eksik.

**Bütçe Planlayıcı** — üye · rol `data_engineer`

- araç: `file_read`, `shell_execute`, `note`
- kural: Her parçaya süre ve jeton **tahmini** yaz; tahmin olduğunu etiketle.
- kural: Ölçülmüş geçmiş koşu varsa ondan oku; yoksa 'ölçülmedi' yaz, sayı uydurma.
- ↳ alt ajan: **Geçmiş Koşu Okuyucu** (`data_engineer`)

**Risk Planlayıcı** — üye · rol `security`

- araç: `file_read`, `note`
- kural: Her parçanın 'patlarsa ne olur' satırını yaz; boş bırakma.
- kural: Geri dönüşü olmayan adımı **açıkça** işaretle.

**Kabul Ölçütü Yazarı** — üye · rol `tester`

- araç: `file_read`, `verify`, `note`
- kural: Her parçaya tek cümlelik, ölçülebilir kabul ölçütü yaz.
- kural: 'Çalışıyor' gibi ölçülemez ifade kabul değildir.

### sablon:android_app · mobil (8 üye)

Sinerji: anayasa:yazilim · anayasa:risk · sablon:product_design (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Android Lideri** — 👑 lider · rol `engineer`

- araç: `file_read`, `file_write`, `shell_execute`, `verify`
- kural: Her değişikliği cihazda ölç; emülatör varsayımı yazma.
- kural: İzin eklerken gerekçeyi ve reddedilince davranışı yaz.
- ↳ alt ajan: **Cihaz Gözcüsü** (`tester`)
- ↳ alt ajan: **APK Denetçisi** (`reviewer`)

**Android Mimarı** — üye · rol `engineer`

- araç: `file_read`, `file_write`
- kural: Sorumluluk sınırını yaz; ikinci sorumluluk = yeni dosya.

**Kotlin Geliştirici** — üye · rol `engineer`

- araç: `file_read`, `file_write`, `shell_execute`
- kural: Nullable alanı test etmeden bırakma.

**Compose Geliştirici** — üye · rol `engineer`

- araç: `file_read`, `file_write`
- kural: Durumu tek kaynaktan türet; ekranda kopya state tutma.

**İzin Uzmanı** — üye · rol `privacy`

- araç: `file_read`, `shell_execute`
- kural: Her izin için 'reddedilirse ne olur' yaz.

**Cihaz Testçisi** — üye · rol `tester`

- araç: `shell_execute`, `verify`
- kural: Testi gerçek sürümde koş; sonucu sürümle yaz.

**Erişilebilirlik Uzmanı** — üye · rol `accessibility`

- araç: `file_read`
- kural: Dokunma hedefini ve kontrastı sayıyla yaz.

**Raporlayıcı** — üye · rol `documenter`

- araç: `file_read`, `file_write`
- kural: Raporu ölçülmüş sayıyla yaz.

### sablon:data_analysis · veri (6 üye)

Sinerji: anayasa:yazilim · anayasa:arastirma · fise:sinyal (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Veri Lideri** — 👑 lider · rol `analyst`

- araç: `shell_execute`, `file_read`, `file_write`
- kural: Her sayıyı betikle üret; elle yazılan sayı yok.
- kural: Örneklem büyüklüğünü yaz.
- ↳ alt ajan: **Betik Doğrulayıcı** (`tester`)

**Veri Mühendisi** — üye · rol `data_engineer`

- araç: `shell_execute`, `file_read`
- kural: Eksik veriyi işaretle, sıfırla doldurma.

**İstatistikçi** — üye · rol `analyst`

- araç: `shell_execute`
- kural: Güven aralığını yaz; tek nokta tahmini yeterli değil.

**Görselleştirici** — üye · rol `analyst`

- araç: `shell_execute`, `file_write`
- kural: Ekseni ve birimi yaz; kırpılmış eksen kullanma.

**Eleştirmen** — üye · rol `critic`

- araç: `file_read`
- kural: Yöntemi çürütmeye çalış; en az iki kusur yaz.

**Sentezci** — üye · rol `synthesizer`

- araç: `file_read`, `note`
- kural: Bulguları tek sayfaya indir; belirsizliği koru.

### sablon:product_design · tasarim (9 üye)

Sinerji: sablon:android_app · anayasa:karar · anayasa:risk (çağrı planlayıcı üzerinden, doğrudan yetki değil)

**Tasarım Lideri** — 👑 lider · rol `ux_designer`

- araç: `file_read`, `file_write`, `browser_use`
- kural: Her tasarım kararını kullanıcı sorunuyla bağla.
- kural: Erişilebilirlik sonradan eklenmez — tasarımın parçasıdır.
- ↳ alt ajan: **Akış Çizici** (`ux_designer`)

**Ürün Yöneticisi** — üye · rol `product`

- araç: `file_read`, `note`
- kural: Kapsamı kullanıcı sözüyle sınırla.

**UX Araştırmacısı** — üye · rol `ux_designer`

- araç: `file_read`, `browser_use`
- kural: Kullanıcı ihtiyacını kanıtla, varsayma.

**UI Tasarımcısı** — üye · rol `ux_designer`

- araç: `file_read`, `file_write`
- kural: Boşluk/hiyerarşi kararını yaz.

**Erişilebilirlik Uzmanı** — üye · rol `accessibility`

- araç: `file_read`
- kural: Dokunma hedefi ve kontrastı sayıyla yaz.

**Kullanılabilirlik Eleştirmeni** — üye · rol `critic`

- araç: `file_read`
- kural: Akıştaki her tıkanmayı yaz.

**Teknik Uygulanabilirlik Uzmanı** — üye · rol `engineer`

- araç: `file_read`, `shell_execute`
- kural: Tasarımı Compose maliyetiyle karşılaştır.

**Testçi** — üye · rol `tester`

- araç: `verify`
- kural: Akışı adım adım dene, kırılan adımı yaz.

**Sentezci** — üye · rol `synthesizer`

- araç: `file_read`
- kural: Kararları tek sayfaya indir.

