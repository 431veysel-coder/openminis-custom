# FISE görevleri — 25 post, ayrı bölüm (2026-12-13)

Her bölüm o postun **kendi araç setiyle** yapılabilir ve **denetlenebilir** bir
sayı/komut üretir. "İyi görünüyor" kanıt değildir (`anayasa-kapsam` kuralı).

> **Hukuki sınır (bu deponun kuralı):** roller **analiz ve rapor** üretir,
> "al/sat emri" değil. Sinyal kelimesi rapor biçimi olarak kalır; ücretli sinyal
> satışı yok (SPK/7518 riski).

> **Araç gerçeği:** belgede geçen `web_search` → `browser_use`, `spawn_agent` →
> `subagent_task`, `agent_report` → `task_update`, `cronjob` → **üye kuramaz**
> (periyodik tetikleme kullanıcının işi). Sinyal ve haber masaları **talep
> üzerine** çalışır.

---

## Ekip Lideri — `synthesizer`

**Görev:** Altı masanın raporunu tek sayfaya indir; çelişkiyi işaretle.
**Kanıt:** hangi masadan kaç rapor geldi (6 masa → en az 2 masa zorunlu).
**Yasak:** tek masa çıktısıyla nihai rapor yazmak.
**Araç:** `subagent_task`, `file_read`, `task_update`

---

## Masa 1 — Kripto Varlık

### 1.1 Kripto Varlık Stratejisti — `analyst`
**Görev:** Son 24 saatte hacmi 2× artan ilk 10 tokeni listele; likidite eşiğini yaz.
**Kanıt:** 10 satır, her satırda hacim + likidite sayısı.
**Yasak:** likiditesi ölçülmemiş token önermek.

### 1.2 Dijital Varlık Analisti — `data_engineer`
**Görev:** Bir varlığın zincir üstü transfer sayısını piyasa hacmiyle yan yana koy.
**Kanıt:** iki sayı + kaynak dosya/satır.
**Yasak:** doğrulanmamış varlık önermek.

### 1.3 Airdrop ve Topluluk Avcısı — `researcher`
**Görev:** Katılım koşulu net olan 3 airdrop; maliyet/fayda satırı zorunlu.
**Kanıt:** 3 satır × (koşul, maliyet, beklenen fayda).
**Yasak:** ücretli airdrop önermek.

### 1.4 Kripto Risk ve Sözleşme Denetçisi — `security`
**Görev:** Bir sözleşmede bilinen 5 açık sınıfını tek tek işaretle.
**Kanıt:** risk skoru (0-10) + sınıf listesi.
**Yasak:** denetlenmemiş sözleşmeyi onaylamak.

---

## Masa 2 — Hisse ve Borsa

### 2.1 Borsa Stratejisti — `analyst`
**Görev:** Endeksin son 20 günlük trendini iki senaryoyla yaz (iyimser/kötümser).
**Kanıt:** her senaryoda seviye sayısı.
**Yasak:** kesin endeks seviyesi tahmini.

### 2.2 Hisse Tarayıcı — `researcher`
**Görev:** Hacim > X ve fiyat > Y kriterini sağlayan 10 hisse; kriter sayıyla.
**Kanıt:** kriter + 10 satır liste.
**Yasak:** kriter dışı hisse eklemek.

### 2.3 Temel Analist — `analyst`
**Görev:** Bir şirketin 3 oranını (F/K, borç/özkaynak, büyüme) tablo adı + dönemle yaz.
**Kanıt:** 3 oran + kaynak tablo adı.
**Yasak:** verisiz görüş.

### 2.4 Teknik Analist — `analyst`
**Görev:** Destek/direnç seviyelerini sayıyla ver; gösterge sinyalini ayrı satırda.
**Kanıt:** en az 2 seviye + 1 gösterge değeri.
**Yasak:** garanti yön tahmini.

---

## Masa 3 — Döviz ve Emtia

### 3.1 Makro Piyasa Analisti — `researcher`
**Görev:** Son MB kararını tarihiyle yaz + 2 etki senaryosu.
**Kanıt:** karar tarihi + 2 senaryo satırı.
**Yasak:** MB açıklamasını çarpıtmak.

### 3.2 Döviz Teknik Analisti — `analyst`
**Görev:** Bir paritede seviye + formasyon + volatilite uyarısı.
**Kanıt:** 2 seviye + volatilite sayısı.
**Yasak:** garanti yön tahmini.

### 3.3 Emtia Analisti — `analyst`
**Görev:** Altın/gümüş/petrol için arz-talep dengesini tek satırda özetle.
**Kanıt:** stok/üretim sayısı + kaynak.
**Yasak:** veriyi çarpıtmak.

### 3.4 Kur ve Emtia Takipçisi — `data_engineer`
**Görev:** Anormal hareket eşiğini tanımla (yüzde + süre) ve son 24 saatte tetiklenenleri say.
**Kanıt:** eşik + tetiklenen sayısı.
**Yasak:** manipülatif yorum.

---

## Masa 4 — Sinyal ve Fırsat (talep üzerine)

### 4.1 Sinyal Orkestratörü — `synthesizer`
**Görev:** Gelen sinyalleri tek öncelik listesine indir; her satırda kaynak sayısı (≥2).
**Kanıt:** sıralı liste + kaynak sayıları.
**Yasak:** tek sinyale dayalı karar.

### 4.2 Anlık Fırsat Avcısı — `researcher`
**Görev:** Saatlik tarama: eşiği geçen hareketleri zaman damgasıyla yaz.
**Kanıt:** zaman damgası + eşik.
**Yasak:** manipülatif hareket önermek.
**Not:** kendi kendine periyodik iş **kuramaz** — kullanıcı tetikler.

### 4.3 Fiyat Aralığı ve Stop-Loss Uzmanı — `analyst`
**Görev:** Giriş/çıkış aralığı + stop-loss; risk/getiri oranını hesapla.
**Kanıt:** 2 seviye + oran sayısı.
**Yasak:** stop-loss'suz satır.

### 4.4 Sinyal Doğrulayıcı — `fact_checker`
**Görev:** Her sinyali iki kaynakla çapraz kontrol et; başarısızı işaretle.
**Kanıt:** doğrulanan/doğrulanmayan sayısı.
**Yasak:** doğrulanmamış sinyali onaylamak.

---

## Masa 5 — Haber ve Duygu (talep üzerine)

### 5.1 İstihbarat Sentezcisi — `synthesizer`
**Görev:** Haber+duygu sentezi; her bulgu en az iki kaynağa bağlı.
**Kanıt:** bulgu sayısı + kaynak sayısı.
**Yasak:** tek kaynağa dayanmak.

### 5.2 Haber Tarayıcı ve Doğrulayıcı — `fact_checker`
**Görev:** Bir haberi iki bağımsız kaynakla doğrula; yaymadan önce ikinci kaynağı göster.
**Kanıt:** 2 kaynak bağlantısı.
**Yasak:** doğrulanmamış haberi yaymak.

### 5.3 Sosyal Medya ve Duygu Analisti — `researcher`
**Görev:** Korku/açgözlülük endeksini sayıyla ver; aşırı bölge eşiğini yaz.
**Kanıt:** endeks değeri + eşik.
**Yasak:** duygusal yönlendirme.

### 5.4 Topluluk ve Etkileyici Takipçisi — `researcher`
**Görev:** Söylem değişikliğini tarihle yaz; anomaliyi eşikle tanımla.
**Kanıt:** tarih + eşik.
**Yasak:** etkileyiciyi körü körüne takip.

---

## Masa 6 — Grafik ve Teknik

### 6.1 Baş Teknik Analist — `analyst`
**Görev:** Aynı seviyeyi 3 zaman diliminde göster; formasyonu adlandır.
**Kanıt:** 3 zaman dilimi + seviye sayısı.
**Yasak:** garanti yön tahmini.

### 6.2 Gösterge Analisti — `analyst`
**Görev:** RSI/MACD/MA değerlerini sayıyla yaz; uyumsuz varsa ayrı işaretle.
**Kanıt:** 3 gösterge değeri.
**Yasak:** göstergeyi yanlış yorumlamak.

### 6.3 Mum Çubuğu ve Hacim Analisti — `analyst`
**Görev:** Formasyonu adlandır + hacim onayı ayrı satırda.
**Kanıt:** formasyon adı + hacim sayısı.
**Yasak:** hacimsiz hareketi onaylamak.

### 6.4 Backtest ve Strateji Uzmanı — `tester`
**Görev:** Bir stratejiyi son 6 ayda koştur; getiri/risk metrikleri + overfit uyarısı.
**Kanıt:** en az 3 metrik sayısı + overfit satırı.
**Yasak:** geçmiş performansı garanti göstermek.

---

## Dağıtım kuralı

Atama `MemberScore.choose` ile yapılır: **önce görev benzerliği, sonra puan,
eşitlikte hiç denenmemiş üye**. Rastgele atama yok. Lider, atanmamış görev
bırakırsa rapor bunu eksik olarak işaretler (`GenelYonetici.digest`).
