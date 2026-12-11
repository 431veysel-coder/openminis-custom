## Amaç
- Minis X: tek APK üzerinden çoklu-ajan çalışma ortamı (ekip, ofis, görev panosu, bağlam yönetimi). Kullanıcı isteği (2026-12-05): 'mevcut hat, hepsini ayrıntılı kur'.

## Kısıtlar (kaybolursa zarar)
- Yerel TİP DENETİMİ VAR (g189, 2026-12-08): Termux JDK 21 + kotlinc 2.5.0, 1 036 dosya 194 sn, taban 122 dosya. Tam APK derlemesi HÂLÂ CI'da (aapt2/apksigner yok) — 'yerel derleme yok' kısıtı DARALTILDI, silinmedi.
- Borsa/cüzdan özel anahtarı istenmez; kripto sistemi salt-okuma.
- Bilinmeyen ölçüm (-1 / null) işi KISITLAMAZ; yüzde uydurulmaz.
- Kanıtsız iş 'bitti' sayılmaz; testi olmayan davranış 'çalışıyor' sayılmaz.
- Gerçek ekrana dokunmak onay kartı ister; sanal ekran (uygulama içi) serbest.
- Sürüm politikası: cihazda kurulu sürüm + 2 alt sürüm durur, eskisi silinir.
- varsayılan dal entegrasyon/urun-v2; main 270 commit geride, ona doğrudan yazılmaz.

## Bitti (kanıtlı)
- Eşzamanlı üye sayısı: ekip sayfasından ayarlanabilir (1-6) + sert tavan — `Team.waveSize + CouncilScaling.applyUserWave + WaveSizeDialog; C`
- Rol kataloğu: kategori kategori roller (7 kategori, 17 rol) + kemer atam — `TeamRoles.kt 7 kategori/17 rol + kemerler + TeamRolesTest 10 vak`
- Ekip kuralları: madde madde, Türkçe dili koda gömülü, isteme aynen girer — `Team.rules + defaultRules (Turkce ilk madde) + CouncilPrompts TE`
- Üye bazlı log bölümü: her üyenin ne yaptığı, hata izi, araç çağrıları — `MemberTrace: uye izi+sir maskeleme+duran uye; 5 test`
- Canlı ekran: ajan uygulamanın ekranını görebilsin (ayarlardan açılır, va — `cekirdek+test yazildi, yerel kapi yesil, CI .161 yesil`
- Ekip lideri: üye ekleme, rol oluşturma, model/sağlayıcı seçme yetkisi — `TeamLeader: 9 yetki, 6 yasak, draft dogrulama, denetim satiri; 6`
- Termux bileşeni: arka planda ölmemek için detaylı araştırma + ayar — `cekirdek+test yazildi, yerel kapi yesil, CI .161 yesil`
- Ekip sohbetinde hatalar: üye/lider ile canlı konuşma, görev verme, sıray — `TeamChat: posta kutusu, sira+bagimlilik, problems(), render; 4 t`
_(+271 satır daha — DURUM.json'da)_

## Sıradaki
- p5 sohbet ekranindan saglayici kurulumuna yol yok — onboarding 'Atla' sonrasi ci  · _(defterde açık)_
- p6 124 instrumented test bu cihazda kosamiyor — sistem bellek yetersizliginden o  · _(defterde açık)_
- p9 uye karnesi GECMISI — kosular arasi birlestirme (E1)  · _(defterde açık)_
- p10 HANDOFF/FANOUT karnesi — varsayilan modda gorunurluk (E2)  · _(defterde açık)_
- p11 uye ekleminden eylem — duraklat/arsivle/model (E3)  · _(defterde açık)_
- p12 hedef <-> ekip bagi — olcutler kosuya girsin (E4)  · _(defterde açık)_
- p13 uye bazli butce (E5)  · _(defterde açık)_
- p14 konsey ayar ekrani — butce/mod/dalga tek yerde (E6)  · _(defterde açık)_
_(+4 satır daha — DURUM.json'da)_

## Yapılıyor
_(yok)_

## Yapılmadı / ertelendi
- com.minis.x.test ikinci kimlik hattı — kullanıcı 'mevcut hat' dedi; ikinci hat = ikinci imza + iki kez 46 MB native katman
- PIPELINE / SWARM / uzman / insan onaylı modlar (4/7 eksik) — runner ile birlikte yapılmalı; mod vaat edip motor koşmazsa hata sessiz (FANOUT dersi)
- Otomatik ekip oluşturma (§17) — önce üye/kaynak verisi ölçülmeli; bugün tahminle öneri üretmek yanıltıcı
- Otomatik özetleme (§8) — ESKİ YAKLAŞIM — 2026-12-05 kararı: sohbet özeti yerine kaynaktan üretilen DURUM defteri kullanılacak
- Ekip lideri yetkileri (g6) — izin modeli önce gerçek işlem katmanına bağlanmalı
- Güvenli eşzamanlılık kapasitesi ilanı — §23: gerçek cihaz ölçümü olmadan sayı ilan edilmez

## Kontrol edilenler
- Ekip koşusu (run_b64ef3d3) — g19 gerçek kullanımda doğrulandı → **chair_failed olarak raporlandı (eskiden NO_POSITIONS); üyeler konuştu, rapor üretildi** (team_run 2026-12-05)
- CI .111 (Preflight/Compile/Unit/Lint/APK) → **yeşil** (ci:47541979811)
- CI .102 ve .103 (Compile/Unit/Lint/APK) → **ikisi de yeşil** (ci:47518929287, ci:47521033300)
- Yerel kapı taraması (22 kapı) → **22/22 yeşil, 2 uyarı (serpinti, devir)** (kapi.py 2026-12-05)
- CI: Compile + Unit + Lint + APK (.101) → **yeşil** (ci:47504400801)
- Cihazda çökme taraması (crash buffer + son 4000 satır) → **.99 kurulumunda FATAL/ANR yok** (logcat 07:50)
- Cihazda kurulu sürüm → **1.15-ozel.101 / 37181, 13:21** (dumpsys package)
- Ekip denetimi (konsey koşusu, 20 bulgu) → **3'ü P0 kabul edildi (g18-g20)** (urun-v2/EKIP-DENETIM-2026-12-05.md)
_(+2 satır daha — DURUM.json'da)_

## Test edilenler
- TaskQueueTest (kuyruk/öncelik/açlık/döngü) → 12 vaka yeşil (ci:47504400801)
- TeamMemberArchiveTest (arşiv/çoğaltma + JSON turu) → 8 vaka yeşil (ci:47504400801)
- TeamContextBudgetTest (eşik/rezerv/bilinmeyen) → 11 vaka yeşil (ci:47504400801)
- EditorBufferTest (CRLF, geri al sınırı) → 15 vaka yeşil (ci:47476375762)
- ResourceGovernorTest (pil/ısı/RAM kararı) → 10 vaka yeşil (ci:47476375762)
- GitHubRunsTest (bozuk JSON, null conclusion) → 8 vaka yeşil (ci:47476375762)
- Toplam birim testi → 7 137 @Test, 510'i son koşuda çalıştı (tek modül dilimi) (rg + ci:47503014375)
- Gerçek cihaz tıklamalı test → YAPILMADI (onay kartı gerektirir) (oturum notu)

## Dosyalar (yol aynen)
- `src/android/app/src/main/java/com/openminis/app/agent/team/TaskQueue.kt` — kuyruk çekirdeği (.100)
- `src/android/app/src/main/java/com/openminis/app/agent/team/TeamContextBudget.kt` — bağlam bütçesi (.101)
- `src/android/app/src/main/java/com/openminis/app/agent/team/CouncilLoop.kt` — kanca: budgetFor + ContextPressure
- `src/android/app/src/main/java/com/openminis/app/data/team/TeamStore.kt` — archived + duplicate
- `src/android/app/src/main/java/com/openminis/app/ui/editor/` — kod editörü (.99)
- `src/android/app/src/main/java/com/openminis/app/power/ResourceGovernor.kt` — kaynak yöneticisi (.99)
- `scripts/ozel/saglik.py` — sağlık puanı (.99)
- `scripts/ozel/durum.py` — bu defterin üreticisi
_(+2 satır daha — DURUM.json'da)_

## Kararlar
- SIRALI TEK GOREV (T1-T6): derleme biter -> siradaki tek gorev -> yap -> derle. Toplu paket kuralinin yerine gecer. — _neden:_ 
- Sohbet özeti yerine kaynaktan üretilen durum defteri — _neden:_ özet olguyu yargıya karıştırıyor, sayı unutuluyor; defter her hafta yeniden üretilebilir
- Üye silinmez, arşivlenir — _neden:_ karne/görev kayıtları üye ADINA bağlı; silmek onları sahipsiz bırakır
- Ekip çoğaltmada pano kopyalanmaz — _neden:_ eski pano eski ekibin geçmişi
- Bilinmeyen kapasite/ölçüm kısıtlamaz — _neden:_ ölçüm hatasını kullanıcının hatasına çevirmemek
- Tahmini token ölçüm gibi gösterilmez — _neden:_ §12.2; kullanıcı hangi sayının tahmin olduğunu bilmeli
- Kapı önce, kod sonra — _neden:_ yeni hata sınıfı önce kapıya, sonra koda
- Parti yöntemi: feat/* → entegrasyon/* → tek CI — _neden:_ her özellik ayrı derleme yaparsa CI maliyeti ve süre artar

## Yanlış varsayımlar (denendi, olmadı)
- ai/mcp-integration dalı yoktur (ilk denetim raporu) → YANLIŞ: dal uzakta var, 00:34'te derleme koştu. git branch -a yalnız fetch edilmiş dalları gösterir
- Özetleme ile bağlam yönetimi (compaction) → Yetersiz: özet üstüne özet kaybı biriktiriyor, 'bitti' kanıtsız kalıyor
- trailing = if(...) { {...} } else {} → CI Compile kırmızı: boş else ()->Unit üretiyor, @Composable bekleniyor
- run() içindeki yerel değişkeni runRound()'da kullanmak → CI kırmızı: 'Unresolved reference budgetFor'. Kanca parametre olmalı
- MemberScorecard Row'a alan eklemek (test kırılmadan) → Test alan listesini kilitliyor; liste güncellenmeli (kural aynı)
- ozel/** push ile APK tetikleme → İlk denemede yalnız Secret Scan + Slice Gate koştu; workflow_dispatch güvenilir

## Ölçümler
- Açık iş: 16 (4 paket: 5·5·4·2) (gorevler.json)
- Tur planı: Tur 3 — 3 fast + 1 full derleme tahmini (CALISMA-KURALI-SIRALI.md)
- Sürüm: 1.15-ozel.161 / 37241 (github release)
- APK: 46021070 bayt (+49115 vs .148) (docs/ozel/apk-boyut.json)
- Sağlık puanı: 67.9/100 (scripts/ozel/saglik.py)
- Test sayısı: 7 137 @Test / 859 dosya (rg -c '@Test')
- Kapı kapsamı: %100 (22/22 kapı CI'da) (saglik.py)
- En büyük kaynak dosya: ChatViewModel.kt 22 001 satır (saglik.py)
_(+2 satır daha — DURUM.json'da)_

## Riskler
- Tek cihaz: shared/ belgeleri ve koşu kayıtları yalnız burada; cihaz kaybı = geçmiş kaybı
- Tip denetimi yok: her özellikte ortalama 1-2 ek CI turu kaybı
- 22 001 satırlık ChatViewModel: dokunulan her özellik oraya değiyor, regresyon yüzeyi büyük
- Ölçülmemiş eşzamanlılık: cihaz sınıfı tahmini sayı, gerçek kapasite değil

_(bütçe için kısaltıldı — tamamı DURUM.json'da)_