# 📱 CİHAZ TARAFI BÖLÜM KATALOĞU — TEK DOSYA SÜRÜMÜ
## Minis X (openminis-custom) Uygulama İçi Bölümler için Kural Rehberi

> **SÜRÜM**: 1.0
> **KAPSAM**: Uygulama içi tüm bölümler + kurallar + otomasyon + tanılama + testler
> **KURAL**: Bu dosya, cihaz tarafının **tek doğruluk kaynağıdır**. Katalogda olmayan bir bölüm/ayar eklenirse, uygulama "eksik kural" uyarısı verir ve ilgili bölüm **kısıtlı modda** çalışır.
> **NOT**: Repo tarafı kataloğu ayrıdır ve bu dosyayı etkilemez.

---

## ⚠️ EN ÖNEMLİ KURAL (TÜM CİHAZ BÖLÜMLERİ İÇİN)

**Hiçbir bölüm "kur ve unut" değildir.**
Her bölüm; **otomatik sağlık kontrolünden geçer, otomatik takip edilir, otomatik doğrulanır ve otomatik tanılanır.**
Manuel müdahale gerektiren her durum **kullanıcıya bildirilir** ve **tek tıkla düzeltme** sunulur.
Bu katalogdaki her madde bir **KURAL**dır; ihlali bölümü **kısıtlı moda** alır.

---

# 🥇 KATEGORİ 1 — ANA SOHBET VE ETKİLEŞİM

### 1.1 Sohbet Ekranı
- **Amaç**: Kullanıcı ile ajan arasındaki birincil etkileşim yüzeyi.
- **KURAL 1.1.1**: Her mesaj gönderiminde **otomatik ön kontrol** yapılır (boş mesaj, çok uzun mesaj, dosya eki boyutu). Hatalı giriş = gönderim engellenir + uyarı.
- **KURAL 1.1.2**: Sohbet geçmişi **otomatik kaydedilir** (her mesajdan sonra, debounce 500 ms). Kayıt başarısızsa kullanıcıya **anında bildirim**.
- **KURAL 1.1.3**: Uzun sohbetlerde **otomatik bağlam sıkıştırma** devreye girer; eşik aşıldığında kullanıcıya "bağlam sıkıştırıldı" bilgisi verilir.
- **KURAL 1.1.4**: Mesaj gönderimi başarısız olursa **otomatik yeniden deneme** (en fazla 3, artan bekleme) yapılır; sonrasında taslak **otomatik korunur**.
- **Otomasyon**: Otomatik kayıt, otomatik yeniden deneme, otomatik bağlam sıkıştırma, taslak koruma.
- **Tanılama/Test**: `Ayarlar → Tanılama → Sohbet Testi` → boş mesaj, uzun mesaj, kesintili ağ senaryolarını doğrular.

### 1.2 Mesaj Giriş Alanı
- **Amaç**: Metin, dosya ve komut girişi.
- **KURAL 1.2.1**: Giriş alanı **otomatik boyutlanır** (1–8 satır); daha uzun içerik kaydırılır.
- **KURAL 1.2.2**: Yapıştırılan içerik **otomatik taranır** (sır/API anahtarı deseni varsa uyarı).
- **KURAL 1.2.3**: Dosya eki **otomatik boyut/format kontrolünden** geçer; reddedilirse neden gösterilir.
- **Otomasyon**: Otomatik boyutlandırma, otomatik sır taraması, otomatik dosya doğrulama.
- **Tanılama/Test**: `Tanılama → Giriş Testi`.

### 1.3 Akış (Streaming) ve Zaman Aşımı
- **Amaç**: Yanıtların parça parça gösterimi; 202 sürümünde sağlayıcıdan bağımsız hale getirildi.
- **KURAL 1.3.1**: Zaman aşımı, **parçalar arası sessizlik** üzerinden ölçülür (toplam süre değil). Varsayılan: sağlayıcı bazlı, kullanıcı ayarlanabilir.
- **KURAL 1.3.2**: Sessizlik eşiği aşıldığında **otomatik yeniden bağlanma** denenir (1 kez); başarısızsa kullanıcıya "yanıt kesildi" bildirimi + "devam et" butonu.
- **KURAL 1.3.3**: Akış sırasında **otomatik kaydetme** devam eder; kesinti olsa bile kısmi yanıt korunur.
- **Otomasyon**: Otomatik yeniden bağlanma, kısmi yanıt koruma, sağlayıcı bazlı eşik.
- **Tanılama/Test**: `Tanılama → Akış Testi` → yavaş sağlayıcı, kesintili ağ, uzun sessizlik senaryoları.

---

# 🥈 KATEGORİ 2 — AJAN GÖZLEMLENEBİLİRLİĞİ

### 2.1 Ajan Adımları Göstergesi
- **Amaç**: Ajanın o an ne yaptığını gösteren durum satırı ("Kabuk kullanıyor", "Yanıtı yazıyor").
- **KURAL 2.1.1**: Durum satırı **her eylem değişiminde otomatik güncellenir**; 2 saniyeden uzun süre "bekliyor" durumunda kalırsa **otomatik uyarı**.
- **KURAL 2.1.2**: Durum metni **yerelleştirilir**; çeviri eksikse İngilizceye **otomatik düşer**.
- **Otomasyon**: Otomatik güncelleme, otomatik dil düşürme.
- **Tanılama/Test**: `Tanılama → Adım Göstergesi Testi`.

### 2.2 Araç Çipleri (Tool Pills)
- **Amaç**: Araç çağrılarının sohbet içinde kompakt gösterimi.
- **KURAL 2.2.1**: Her çip, çağrı bittiğinde **otomatik olarak** "Tamamlandı/Hata" durumuna geçer.
- **KURAL 2.2.2**: Çip detayı **otomatik katlanır** (varsayılan kapalı); kullanıcı açtığında tam çıktı gösterilir.
- **KURAL 2.2.3**: Hata durumunda çip **otomatik olarak kırmızı** işaretlenir ve "Yeniden Dene" butonu eklenir.
- **Otomasyon**: Otomatik durum geçişi, otomatik katlama, otomatik hata işaretleme.
- **Tanılama/Test**: `Tanılama → Araç Çipi Testi`.

### 2.3 Onay Kartları
- **Amaç**: Kritik işlemler için kullanıcı onayı.
- **KURAL 2.3.1**: Onay kartı **ekranın en fazla 2/3'ünü** kaplar; "İzin Ver"/"Reddet" butonları **her zaman görünür**.
- **KURAL 2.3.2**: Uzun komutlar **otomatik katlanır**; "Tümünü Göster" ile açılır.
- **KURAL 2.3.3**: Onay verilmezse işlem **otomatik iptal** edilir ve ajana "kullanıcı reddetti" bilgisi döner.
- **KURAL 2.3.4**: Aynı tür onay **60 saniye içinde tekrar sorulmaz** (otomatik hatırlama, kullanıcı ayarı).
- **Otomasyon**: Otomatik katlama, otomatik iptal, otomatik hatırlama.
- **Tanılama/Test**: `Tanılama → Onay Kartı Testi`.

---

# 🥉 KATEGORİ 3 — NAVİGASYON VE BİLGİ BÖLÜMLERİ

### 3.1 Alt Navigasyon Çubuğu
- **Amaç**: Feed, Fikirler, Hedefler, Kütüphane arasında geçiş.
- **KURAL 3.1.1**: Aktif sekme **otomatik vurgulanır**; son aktif sekme **otomatik hatırlanır** (uygulama yeniden açıldığında).
- **KURAL 3.1.2**: Sekme içerikleri **otomatik ön yüklenir** (arka planda); boş sekme gösterilmez.
- **Otomasyon**: Otomatik hatırlama, otomatik ön yükleme.
- **Tanılama/Test**: `Tanılama → Navigasyon Testi`.

### 3.2 Feed (Akış)
- **Amaç**: Ajan etkinliklerinin ve önerilerin kronolojik akışı.
- **KURAL 3.2.1**: Yeni etkinlikler **otomatik olarak** akışa eklenir; kullanıcı aşağı kaydırmışsa **"yeni öğeler" rozeti** gösterilir.
- **KURAL 3.2.2**: Akış **otomatik olarak** son 30 günle sınırlanır; daha eskiler arşive taşınır.
- **Otomasyon**: Otomatik ekleme, otomatik rozet, otomatik arşivleme.
- **Tanılama/Test**: `Tanılama → Feed Testi`.

### 3.3 Fikirler (Ideas)
- **Amaç**: Kullanıcı ve ajanın ürettiği fikirlerin yönetimi.
- **KURAL 3.3.1**: Her fikir **otomatik olarak** durum etiketi alır (taslak/aktif/arşiv).
- **KURAL 3.3.2**: Fikirler **otomatik olarak** yedeklenir (günlük).
- **Otomasyon**: Otomatik etiketleme, otomatik yedekleme.
- **Tanılama/Test**: `Tanılama → Fikirler Testi`.

### 3.4 Hedefler (Goals)
- **Amaç**: Uzun vadeli hedeflerin takibi.
- **KURAL 3.4.1**: Hedef ilerlemesi **otomatik hesaplanır** (alt görevlerden).
- **KURAL 3.4.2**: Hedef tamamlandığında **otomatik kutlama** + arşiv önerisi.
- **Otomasyon**: Otomatik ilerleme, otomatik kutlama/arşiv.
- **Tanılama/Test**: `Tanılama → Hedefler Testi`.

### 3.5 Kütüphane (Library)
- **Amaç**: Prompt'lar, şablonlar ve kayıtlı içerikler.
- **KURAL 3.5.1**: Kütüphane **otomatik olarak** aranabilir indekslenir.
- **KURAL 3.5.2**: Silinen öğeler **otomatik olarak** 30 gün çöp kutusunda tutulur.
- **Otomasyon**: Otomatik indeksleme, otomatik çöp kutusu.
- **Tanılama/Test**: `Tanılama → Kütüphane Testi`.

---

# 🏅 KATEGORİ 4 — EKİP (MULTI-AGENT)

### 4.1 Ekip Genel
- **Amaç**: Çoklu ajan iş birliğinin yönetimi (`spawn_agent` + `role`).
- **KURAL 4.1.1**: Her `spawn_agent` çağrısında `role` parametresi **zorunludur**; boşsa **otomatik olarak** "genel" rolüne düşer ve uyarı gösterilir.
- **KURAL 4.1.2**: Bir rolün araç beyaz listesi boşsa **tüm araçlar** kullanılabilir; bu durum **otomatik olarak** kullanıcıya bildirilir ("geniş yetki" uyarısı).
- **KURAL 4.1.3**: Aynı anda **maksimum eşzamanlı alt ajan** sayısı ayarlanabilir (varsayılan: 3); aşılırsa **otomatik kuyruklama**.
- **Otomasyon**: Otomatik rol düşürme, otomatik yetki uyarısı, otomatik kuyruklama.
- **Tanılama/Test**: `Tanılama → Ekip Testi`.

### 4.2 Rol Yönetimi
- **Amaç**: Rol ekleme, düzenleme, silme; araç beyaz listesi.
- **KURAL 4.2.1**: Yeni rol eklenirken **ad zorunlu**, **prompt önerilir**; eksikse **otomatik şablon** uygulanır.
- **KURAL 4.2.2**: Silinen roller **otomatik olarak** arşive taşınır (geri alma 30 gün).
- **KURAL 4.2.3**: Bir rolün araç listesi değiştirildiğinde, o rolü kullanan **tüm aktif görevler otomatik uyarılır**.
- **Otomasyon**: Otomatik şablon, otomatik arşiv, otomatik uyarı.
- **Tanılama/Test**: `Tanılama → Rol Yönetimi Testi`.

### 4.3 "Rakip" Rolü (202+)
- **Amaç**: İddiaları çürütmekle görevli, kod değiştirmeyen rol.
- **KURAL 4.3.1**: Rakip rolü **kod yazma araçlarına erişemez** (otomatik kısıt).
- **KURAL 4.3.2**: Rakip çıktısı **otomatik olarak** ana ajana iletilir; kullanıcıya "karşı argüman" olarak gösterilir.
- **Otomasyon**: Otomatik araç kısıtı, otomatik iletim.
- **Tanılama/Test**: `Tanılama → Rakip Testi`.

### 4.4 Ekip Görselleştirmesi
- **Amaç**: Hangi ajanın kimi yönettiğini gösterme.
- **KURAL 4.4.1**: Ajan hiyerarşisi **otomatik olarak** güncellenir (yeni spawn/bitiş).
- **KURAL 4.4.2**: Görselleştirme **otomatik olarak** sadeleşir (10'dan fazla ajan varsa gruplama).
- **Otomasyon**: Otomatik güncelleme, otomatik gruplama.
- **Tanılama/Test**: `Tanılama → Ekip Görünümü Testi`.

---

# 🎖️ KATEGORİ 5 — SAĞLAYICI VE MODEL YÖNETİMİ

### 5.1 Sağlayıcı Ayarları
- **Amaç**: Claude, Gemini, OpenAI uyumlu sağlayıcıların yapılandırılması.
- **KURAL 5.1.1**: API anahtarı girişinde **otomatik format doğrulaması**; hatalıysa kayıt engellenir.
- **KURAL 5.1.2**: Anahtarlar **otomatik olarak** şifreli saklanır; düz metin loglanmaz.
- **KURAL 5.1.3**: Sağlayıcı bağlantısı **otomatik test edilir** (kayıt sonrası + günlük); başarısızsa kullanıcıya bildirim.
- **Otomasyon**: Otomatik doğrulama, otomatik şifreleme, otomatik bağlantı testi.
- **Tanılama/Test**: `Tanılama → Sağlayıcı Testi`.

### 5.2 Model Seçimi
- **Amaç**: Sağlayıcı başına model ataması.
- **KURAL 5.2.1**: Model listesi **otomatik güncellenir** (sağlayıcı API'sinden); çevrimdışıysa **önbellekten** gösterilir.
- **KURAL 5.2.2**: Seçilen model kullanılamıyorsa **otomatik yedek modele** geçilir; kullanıcıya bildirilir.
- **Otomasyon**: Otomatik liste güncelleme, otomatik yedek model.
- **Tanılama/Test**: `Tanılama → Model Testi`.

### 5.3 Model Parametreleri
- **Amaç**: Temperature, max tokens vb.
- **KURAL 5.3.1**: Geçersiz aralık girişi **otomatik düzeltilir** (min/max'a sabitlenir) + uyarı.
- **KURAL 5.3.2**: Parametre değişiklikleri **otomatik kaydedilir**; "kaydet" butonu gerekmez.
- **Otomasyon**: Otomatik düzeltme, otomatik kayıt.
- **Tanılama/Test**: `Tanılama → Parametre Testi`.

---

# 🏆 KATEGORİ 6 — ARAÇLAR VE LİNUX ORTAMI

### 6.1 Linux Ortamı (Önceden Kurulu Araçlar)
- **Amaç**: `jq`, `ssh`, `sqlite3`, `openssl`, `adb`, `gradle`, `ruby`, `perl`, `php`, `uv`, `clang` vb.
- **KURAL 6.1.1**: Her araç **otomatik olarak** sürüm kontrolünden geçer (açılışta).
- **KURAL 6.1.2**: Eksik/bozuk araç **otomatik olarak** yeniden kurulur (yerel önbellekten); başarısızsa kullanıcıya bildirim.
- **KURAL 6.1.3**: Araç güncellemeleri **otomatik kontrol edilir** (haftalık); kullanıcı onayıyla uygulanır.
- **Otomasyon**: Otomatik sürüm kontrolü, otomatik onarım, otomatik güncelleme kontrolü.
- **Tanılama/Test**: `Tanılama → Linux Ortamı Testi`.

### 6.2 Terminal / Kabuk
- **Amaç**: Komut çalıştırma.
- **KURAL 6.2.1**: Tehlikeli komutlar (`rm -rf /`, `dd`, `mkfs` vb.) **otomatik onay ister**.
- **KURAL 6.2.2**: Komut çıktısı **otomatik olarak** boyut sınırına tabidir (varsayılan 1 MB); aşılırsa kesilir + uyarı.
- **KURAL 6.2.3**: Uzun süren komutlar **otomatik zaman aşımına** uğrar (varsayılan 10 dk); kullanıcıya bildirilir.
- **Otomasyon**: Otomatik onay, otomatik boyut sınırı, otomatik zaman aşımı.
- **Tanılama/Test**: `Tanılama → Terminal Testi`.

### 6.3 Dosya Araçları
- **Amaç**: Okuma/yazma/düzenleme.
- **KURAL 6.3.1**: Yazma işlemleri **otomatik yedek** oluşturur (üzerine yazmadan önce).
- **KURAL 6.3.2**: Büyük dosyalar **otomatik parçalanır**; tek seferde okunamazsa kullanıcıya bildirilir.
- **KURAL 6.3.3**: `.aiignore`'daki dosyalara erişim **otomatik engellenir** + loglanır.
- **Otomasyon**: Otomatik yedek, otomatik parçalama, otomatik engelleme.
- **Tanılama/Test**: `Tanılama → Dosya Araçları Testi`.

---

# 🎗️ KATEGORİ 7 — GÖREVLER VE OTOMASYON

### 7.1 Canlı Görevler Paneli
- **Amaç**: Aktif görevlerin gerçek zamanlı izlenmesi.
- **KURAL 7.1.1**: Görev durumu **otomatik yenilenir** (2 sn); kullanıcı müdahalesi gerekmez.
- **KURAL 7.1.2**: Takılan görev **otomatik tespit edilir** (5 dk hareketsizlik) ve "müdahale gerekli" işaretlenir.
- **KURAL 7.1.3**: Tamamlanan görevler **otomatik arşivlenir** (7 gün sonra).
- **Otomasyon**: Otomatik yenileme, otomatik takılma tespiti, otomatik arşiv.
- **Tanılama/Test**: `Tanılama → Görev Paneli Testi`.

### 7.2 Görev Sonrası Temizlik
- **Amaç**: Görev bitince geçici dosya/oturum temizliği.
- **KURAL 7.2.1**: Geçici dosyalar **otomatik silinir** (görev bitiminde).
- **KURAL 7.2.2**: Başarısız görevlerin logları **otomatik saklanır** (7 gün).
- **Otomasyon**: Otomatik silme, otomatik log saklama.
- **Tanılama/Test**: `Tanılama → Temizlik Testi`.

### 7.3 Hedef Ölçütleri
- **Amaç**: Görev başarısının otomatik değerlendirilmesi.
- **KURAL 7.3.1**: Her görev için **otomatik başarı ölçütü** tanımlanır (varsa).
- **KURAL 7.3.2**: Ölçüt karşılanmazsa **otomatik "kısmi başarı"** raporu.
- **Otomasyon**: Otomatik ölçüt, otomatik rapor.
- **Tanılama/Test**: `Tanılama → Ölçüt Testi`.

---

# 🎗️ KATEGORİ 8 — DOSYA VE WORKSPACE

### 8.1 Workspace Yönetimi
- **Amaç**: Proje dosyalarının düzenlenmesi.
- **KURAL 8.1.1**: Workspace **otomatik yedeklenir** (günlük, son 7 sürüm).
- **KURAL 8.1.2**: Disk alanı **otomatik izlenir**; %90'ı aşarsa uyarı + temizlik önerisi.
- **Otomasyon**: Otomatik yedek, otomatik disk izleme.
- **Tanılama/Test**: `Tanılama → Workspace Testi`.

### 8.2 Dosya Önizleme
- **Amaç**: Kod/metin/görsel önizleme.
- **KURAL 8.2.1**: Önizleme **otomatik olarak** format algılar; desteklenmeyen format = "aç" seçeneği.
- **KURAL 8.2.2**: Büyük dosyalar **otomatik olarak** kısaltılır ("ilk 1000 satır").
- **Otomasyon**: Otomatik format algılama, otomatik kısaltma.
- **Tanılama/Test**: `Tanılama → Önizleme Testi`.

---

# 🎗️ KATEGORİ 9 — AYARLAR VE GÜVENLİK

### 9.1 Genel Ayarlar
- **Amaç**: Tema, dil, bildirim tercihleri.
- **KURAL 9.1.1**: Ayar değişiklikleri **otomatik kaydedilir** ve **otomatik uygulanır** (yeniden başlatma gerekmez).
- **KURAL 9.1.2**: Dil değişikliğinde **otomatik yeniden yükleme**; yarım çeviri = İngilizceye düşer.
- **Otomasyon**: Otomatik kayıt, otomatik uygulama, otomatik dil düşürme.
- **Tanılama/Test**: `Tanılama → Ayar Testi`.

### 9.2 Güvenlik ve İzinler
- **Amaç**: API anahtarları, dosya erişimi, ağ izinleri.
- **KURAL 9.2.1**: Hassas veriler **otomatik şifrelenir** (Android Keystore).
- **KURAL 9.2.2**: İzinler **otomatik olarak** kullanım bağlamında istenir; gereksiz izin istenmez.
- **KURAL 9.2.3**: `--no-verify` benzeri güvenlik atlatmaları **otomatik loglanır** ve kullanıcıya bildirilir.
- **Otomasyon**: Otomatik şifreleme, otomatik bağlam izni, otomatik log.
- **Tanılama/Test**: `Tanılama → Güvenlik Testi`.

### 9.3 Yedekleme ve Dışa Aktarma
- **Amaç**: Verilerin korunması.
- **KURAL 9.3.1**: Yedekleme **otomatik** (günlük) + **manuel** (tek tık).
- **KURAL 9.3.2**: Dışa aktarma **otomatik olarak** format doğrular; bozuk dosya = uyarı.
- **Otomasyon**: Otomatik yedek, otomatik doğrulama.
- **Tanılama/Test**: `Tanılama → Yedek Testi`.

### 9.4 Sürüm ve Güncelleme
- **Amaç**: Uygulama sürümü ve güncelleme kontrolü.
- **KURAL 9.4.1**: Güncelleme **otomatik kontrol edilir** (günde 1); yeni sürüm varsa bildirim.
- **KURAL 9.4.2**: Güncelleme öncesi **otomatik yedek** alınır.
- **Otomasyon**: Otomatik kontrol, otomatik yedek.
- **Tanılama/Test**: `Tanılama → Güncelleme Testi`.

---

# 🤖 GENEL CİHAZ OTOMASYON KURALLARI (10 KURAL)

1. **KURAL C.1 — Otomatik Sağlık Kontrolü**: Uygulama açılışında tüm bölümler **otomatik sağlık kontrolünden** geçer; sorunlu bölüm "kısıtlı mod"a alınır ve kullanıcıya bildirilir.
2. **KURAL C.2 — Otomatik Takip**: Her bölümün son kullanım/sağlık durumu **otomatik izlenir**; 30 günden uzun süre kullanılmayan özellikler "pasif" işaretlenir.
3. **KURAL C.3 — Otomatik Kontrol**: Her kritik işlem öncesi **otomatik ön kontrol** (girdi doğrulama, izin, kaynak) yapılır.
4. **KURAL C.4 — Otomatik Tanılama**: `Ayarlar → Tanılama` altında her bölüm için **otomatik test** çalıştırılabilir; sonuç raporu dışa aktarılabilir.
5. **KURAL C.5 — Otomatik Bildirim**: Otomatik düzeltilemeyen her sorun kullanıcıya **tek tıkla düzeltme** seçeneğiyle bildirilir.
6. **KURAL C.6 — Otomatik Yedek**: Tüm kullanıcı verileri **günlük otomatik yedeklenir**; son 7 sürüm saklanır.
7. **KURAL C.7 — Otomatik Günlükleme**: Her bölümün kritik olayları **otomatik loglanır**; loglar 7 gün saklanır, sır içermez.
8. **KURAL C.8 — Otomatik Dil Düşürme**: Çeviri eksikse **otomatik İngilizceye** düşer; kullanıcıya bildirilmez (sessiz).
9. **KURAL C.9 — Otomatik Kısıtlı Mod**: Bir bölüm sağlık kontrolünü geçemezse **otomatik kısıtlı moda** alınır; diğer bölümler etkilenmez.
10. **KURAL C.10 — Otomatik Rapor**: Haftalık **cihaz sağlık raporu** oluşturulur (yerel, isteğe bağlı dışa aktarma).

---

# ✅ CİHAZ TARAFI KURAL KONTROL LİSTESİ

- [ ] Her bölümün bir **sağlık kontrolü** var mı?
- [ ] Her bölüm **otomatik tanılama** testine sahip mi?
- [ ] Kritik işlemler **otomatik ön kontrolden** geçiyor mu?
- [ ] Otomatik düzeltilemeyen sorunlar **kullanıcıya bildiriliyor** mu?
- [ ] Tüm kullanıcı verileri **günlük otomatik yedekleniyor** mu?
- [ ] Loglar **sır içermiyor** mu ve 7 gün sonra siliniyor mu?
- [ ] Çeviri eksikse **otomatik İngilizceye** düşüyor mu?
- [ ] Sorunlu bölüm **otomatik kısıtlı moda** alınıyor mu?
- [ ] `spawn_agent` çağrılarında **rol zorunlu** mu?
- [ ] `.aiignore` dosyalarına erişim **otomatik engelleniyor** mu?
- [ ] Haftalık **cihaz sağlık raporu** üretiliyor mu?

---

# 📌 KAPANIŞ KURALI

> Bu katalogdaki bir bölüm veya kural eksikse, uygulama **"eksik kural"** uyarısı verir ve ilgili bölümü **kısıtlı moda** alır. Cihaz tarafı kataloğu, uygulama içi davranışın **tek doğruluk kaynağıdır**.
>
> **Sıra**: Katalog → Bölüm → Otomasyon → Tanılama → Kullanıma açma. Ters sıra kabul edilmez.
>
> **Repo kataloğu ile ilişki**: Repo kataloğu **geliştirme ve dağıtım** tarafını, bu katalog ise **çalışma zamanı ve kullanıcı deneyimi** tarafını yönetir. İkisi birbirini **tamamlar**, birbirinin yerine geçmez.

---

**SON GÜNCELLEME**: 2026-12-12
**SONRAKİ DENETİM**: Haftalık otomatik (cihaz sağlık raporu)
**SÜRÜM SAHİBİ**: Uygulama yöneticisi