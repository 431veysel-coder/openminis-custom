## Amaç
- Minis X: tek APK üzerinden çoklu-ajan çalışma ortamı (ekip, ofis, görev panosu, bağlam yönetimi). Kullanıcı isteği (2026-12-05): 'mevcut hat, hepsini ayrıntılı kur'.

## Kısıtlar (kaybolursa zarar)
- Yerel derleme YOK: JVM bu cihazda çalışmıyor; derleme yalnız CI'da (K-009, H-029). Yerel yeşil ≠ derleme.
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
- Kapı oranı denetçisi: %100 kırmızı / hiç koşmayan işi yakala — `slice-gate 18/18 kirmizi -> paths+paths-ignore cakismasi bulundu`
- Tek partide toplu entegrasyon + alan raporu (hata-alani.py kuruldu) — `hata-alani.py + kapi.py girdisi + CI ozet adimi; ilk gercek isin`
- 7 kapıyı CI'a bağla (21 kapının yalnız 7'si koşuyor) — `11 kapi apk.yml cagrisina eklendi; yerelde 17/17 OK`
- Kod editoru (EditorBuffer + ekran) — 1.15-ozel.99 — `15 test; CI .99 Compile+Unit+Lint+APK yesil`
- Resource Governor (pil/isi/RAM -> ajan tavani) — `10 test; externalCap kancasi; .99 yayinlandi`
_(+16 satır daha — DURUM.json'da)_

## Sıradaki
- g18 TaskStore yazma hatasını yüzeye çıkar  · _(kullanıcıya 'yazıldı' yalanı; en yüksek risk)_
- g19 başkan hatasını CHAIR_FAILED olarak ayır + testi düzelt  · _(yanlış sınıflandırma testle kilitli)_
- g20 silme uçlarını bağla (pano + koşu), süpürücüyü işler yap  · _(koşu dosyaları birikiyor, silme yolu yok)_
- g27 Devir paketi (HandoffPacket) — DURUM şemasıyla aynı  · _(uzun koşuların gerçek sorunu)_
- g23 Sağlayıcı bazlı tavan / ayrı kapasite havuzları  · _(yerel ve bulut aynı havuzu tüketiyor)_
- g29 Üye ayrıntı ekranı (jeton, görev, bağlam, geçmiş)  · _(veri var, gösteren yok)_
- ChatViewModel.kt bölme (22 001 satır)  · _(sağlık puanının tek sıfırı)_
- Canlı ekran: ajan uygulamanın ekranını görebilsin (ayarlardan açılır, varsayılan  · _(defterde açık)_
_(+16 satır daha — DURUM.json'da)_

## Yapılıyor
- Üye bazlı log bölümü: her üyenin ne yaptığı, hata izi, araç çağrıları

## Yapılmadı / ertelendi
- com.minis.x.test ikinci kimlik hattı — kullanıcı 'mevcut hat' dedi; ikinci hat = ikinci imza + iki kez 46 MB native katman
- PIPELINE / SWARM / uzman / insan onaylı modlar (4/7 eksik) — runner ile birlikte yapılmalı; mod vaat edip motor koşmazsa hata sessiz (FANOUT dersi)
- Otomatik ekip oluşturma (§17) — önce üye/kaynak verisi ölçülmeli; bugün tahminle öneri üretmek yanıltıcı
- Otomatik özetleme (§8) — ESKİ YAKLAŞIM — 2026-12-05 kararı: sohbet özeti yerine kaynaktan üretilen DURUM defteri kullanılacak
- Ekip lideri yetkileri (g6) — izin modeli önce gerçek işlem katmanına bağlanmalı
- Güvenli eşzamanlılık kapasitesi ilanı — §23: gerçek cihaz ölçümü olmadan sayı ilan edilmez

## Kontrol edilenler
- Yerel kapı taraması (22 kapı) → **22/22 yeşil, 2 uyarı (serpinti, devir)** (kapi.py 2026-12-05)
- CI: Compile + Unit + Lint + APK (.101) → **yeşil** (ci:47504400801)
- Cihazda çökme taraması (crash buffer + son 4000 satır) → **.99 kurulumunda FATAL/ANR yok** (logcat 07:50)
- Cihazda kurulu sürüm → **1.15-ozel.101 / 37181, 13:21** (dumpsys package)
- Ekip denetimi (konsey koşusu, 20 bulgu) → **3'ü P0 kabul edildi (g18-g20)** (urun-v2/EKIP-DENETIM-2026-12-05.md)
- Şartname denetimi (34 bölüm) → **19 VAR / 9 KISMEN / 4 YOK** (urun-v2/DENETIM-2026-12-05.md)
- APK boyut disiplini → **beyanlı (.101 +2 108 bayt)** (docs/ozel/apk-boyut.json)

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
- Sağlık puanı: 67.9/100 (.99'da 55.4) (scripts/ozel/saglik.py)
- Test sayısı: 7 137 @Test / 859 dosya (rg -c '@Test')
- Kapı kapsamı: %100 (22/22 kapı CI'da) (saglik.py)
- APK: 45 864 043 bayt (.99→.101 +12 868) (github release + apk-boyut.json)
- En büyük kaynak dosya: ChatViewModel.kt 22 001 satır (saglik.py)
- Depo: 420 commit, 571 dosya değişti (main→hat) (git rev-list)
- Ekran sayısı: 91 *Screen*.kt (rg --files)

## Açık sorular (kullanıcıya)
- PIPELINE modunun varsayılan sırası: araştırma → plan → kod → test → rapor. Onaylıyor musun?
- Ekip koşu kayıtları + panolar yedeğe (yedek.py) girsin mi?
- Üye ayrıntı ekranında 14 sekme mi, 5 sekme + 'gelişmiş' mi?
- ChatViewModel bölme bu hafta mı, yoksa ekip işleri bittikten sonra mı?

## Riskler
- Tek cihaz: shared/ belgeleri ve koşu kayıtları yalnız burada; cihaz kaybı = geçmiş kaybı
- Tip denetimi yok: her özellikte ortalama 1-2 ek CI turu kaybı
- 22 001 satırlık ChatViewModel: dokunulan her özellik oraya değiyor, regresyon yüzeyi büyük
- Ölçülmemiş eşzamanlılık: cihaz sınıfı tahmini sayı, gerçek kapasite değil

_(bütçe için kısaltıldı — tamamı DURUM.json'da)_