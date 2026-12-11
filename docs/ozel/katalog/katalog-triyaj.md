# Katalog Kural Triyajı — 85 kural × Android kod

- **Kaynak belge:** `/var/minis/shared/bolumler/uygulama/kaynaklar/katalog-cihaz-v1.md` (85 kural satırı)
- **Kod kökü:** `/var/minis/shared/mxrepo/src/android/app/src/main/java/com/openminis/app/`
- **Kod commit:** `31141a13 fix(ci): yayin adimi artefakti olcsun, kosu kimligini degil`
- **Ölçüm tarihi:** 2026-12-12
- **Yöntem:** her kural için `rg` ile İngilizce kod adları arandı; "VAR" yalnız dosya:satır kanıtı varsa verildi.

## Sayım tablosu

| Durum | Adet |
|---|---|
| VAR | 15 |
| KISMI | 36 |
| YOK | 28 |
| DOGRULANMADI | 6 |
| **Toplam** | **85** |

Kural kimliği toplamı: 75 (KURAL x.y.z) + 10 (C.1–C.10) = 85 ✓

## Tam tablo

| Kural | Kısa metin (≤60) | Durum | Kanıt / eksik |
|---|---|---|---|
| 1.1.1 | Gönderimde ön kontrol; hatalı giriş engellenir | KISMI | Boş mesaj engeli var (`ui/chat/ChatViewModel.kt:10391` `empty_prompt`); "çok uzun mesaj" eşiği ve ek boyutu kapısı aynı yolda yok. |
| 1.1.2 | Geçmiş her mesajda kaydedilir, debounce 500 ms | KISMI | Kayıt akışı `sendMessage` içinde (`ui/chat/ChatViewModel.kt:10247`); 500 ms debounce ve "kayıt başarısız" bildirimi doğrulanmadı. |
| 1.1.3 | Uzun sohbette otomatik bağlam sıkıştırma + bilgi | VAR | `ui/chat/ChatScreen.kt:670` `compactProgress`; eşik kapısı `ui/chat/ChatViewModel.kt:10402` `session_compacting`; sıkıştırma ayırıcısı `ui/chat/ChatIndicators.kt:107`. |
| 1.1.4 | En fazla 3 otomatik deneme, artan bekleme, taslak korunur | KISMI | `ui/chat/ChatViewModel.kt:697` `AUTO_RETRY_DELAYS_SEC = intArrayOf(1, 2, 4)` + `ui/chat/RetryBadge.kt:83` rozet; taslağın otomatik korunduğu yol bulunamadı. |
| 1.2.1 | Giriş alanı 1–8 satır arası otomatik boyutlanır | KISMI | `maxLines = 12` (`ui/chat/ChatComposerWidgets.kt:525` ve 720/804/848) — kural 1–8 diyor. |
| 1.2.2 | Yapıştırılan içerik sır/API anahtarı için taranır | YOK | `paste`+`secret|scan|apiKey` aramaları yalnız `ui/chat/PastedTextBuffer.kt` (boyut) veriyor; sır taraması sadece araç çıktısında (`data/EnvVarRedactor.kt:21`), panoda değil. |
| 1.2.3 | Ek dosya boyut/format kontrolü, ret nedenli | KISMI | Görsel bütçesi var (`ui/chat/ChatAttachments.kt:174` `ImageBudget.sniffFormat`); reddetme nedeni gösterimi doğrulanmadı. |
| 1.3.1 | Zaman aşımı parçalar arası sessizlikten, sağlayıcı bazlı | VAR | `provider/ResponseIdleTimeoutSetting.kt:31` `DEFAULT_SECONDS = 120`, `:44` `provider.responseIdleTimeout.$instanceId` (kullanıcı ayarlanabilir). |
| 1.3.2 | Sessizlikte 1 kez otomatik devam; olmazsa "kesildi"+"devam et" | VAR | `agent/PartialDropResume.kt:40` `shouldResume(exitReason, canResume, alreadyTried)`; tek deneme kuralı ve "Devam et" düğmesi aynı dosyanın başlığında tanımlı. |
| 1.3.3 | Akış sırasında kayıt sürer, kısmi yanıt korunur | DOGRULANMADI | `canResume`/kısmi akış altyapısı var ama akış sırasında kalıcı yazma yolunu kanıtlayamadım. |
| 2.1.1 | Durum satırı her eylemde güncellenir; 2 sn uyarı | KISMI | Durum satırı var: `service/ToolOverlayController.kt:916` `showStatusRow`; 2 saniyelik "bekliyor" uyarısı bulunamadı. |
| 2.1.2 | Durum metni yerelleştirilir, eksik çeviri İngilizceye düşer | VAR | Durum metinleri `stringResource` ile (`ui/chat/ScheduledTaskDetailSheet.kt:348`); varsayılan `res/values/strings.xml` İngilizce (3456 anahtar) → eksik anahtar İngilizceye düşer. |
| 2.2.1 | Çip bitince Tamamlandı/Hata durumuna geçer | VAR | `ui/chat/ChatAgentLoopBody.kt:1910` `toolStatus = ToolBlockStatus.SUCCESS`, `:2705` `FAILED`. |
| 2.2.2 | Çip detayı varsayılan kapalı, açınca tam çıktı | VAR | `ui/chat/ToolFoldRows.kt:138` `ToolFoldPlanner.foldedRuns(message)` — koşular katlanmış blok olarak çizilir (`ui/chat/ToolFoldPlanner.kt`). |
| 2.2.3 | Hata çipi kırmızı + "Yeniden Dene" butonu | KISMI | Kırmızı işaret var: `ui/chat/ChatToolDetailUI.kt:1197` `ToolBlockStatus.FAILED -> Icons.Default.Error to ToolErrorColor`; yeniden dene yalnız mesaj düzeyinde (`ui/chat/ChatUserMessageUI.kt:508`), çip düzeyinde yok. |
| 2.3.1 | Onay kartı ekranın en fazla 2/3'ü, butonlar hep görünür | KISMI | `ui/chat/ApprovalSheet.kt:107` `heightIn(max = 420.dp)` — sabit dp, ekran oranı değil; butonlar AlertDialog'da. |
| 2.3.2 | Uzun komutlar katlanır, "Tümünü Göster" ile açılır | KISMI | `ui/chat/ToolFoldPlanner.kt` katlama var; "Tümünü Göster" etiketi yalnız sohbet listesinde (`ui/sessions/SessionListScreen.kt:2789`). |
| 2.3.3 | Onay verilmezse iptal + ajana "kullanıcı reddetti" | VAR | `ozel/PolicyGate.kt:200` `GateDecision.Deny(verdict.ruleId, answer.note.ifBlank { "kullanıcı reddetti" })`; `ui/chat/ApprovalSheet.kt:79` kapatma = DENY. |
| 2.3.4 | Aynı onay 60 sn içinde tekrar sorulmaz | KISMI | Kalıcı/oturum izinleri var (`ozel/PermanentGrants.kt:79`, `policy/ApprovalScope.kt:130`) ama 60 saniyelik pencere yok. |
| 3.1.1 | Aktif sekme vurgulanır, son sekme hatırlanır | YOK | `NavigationBarItem|bottomBar` aramaları alt navigasyon çubuğu bulmadı; yalnız tarayıcı sekmesi hafızası var (`browser/BrowserTabPool.kt:224` `lastTabByOwner`). |
| 3.1.2 | Sekme içerikleri arka planda ön yüklenir | YOK | `preload|prefetch|warmUp` yalnız model indeksi (`provider/ModelReleaseIndex.kt:102`) ve ses düzeltme; sekme ön yükleme yok. |
| 3.2.1 | Yeni etkinlikler akışa eklenir, "yeni öğeler" rozeti | YOK | `\bfeed\b` aramaları sadece terminal/akış ayrıştırıcıları (`ui/terminal/emulator/AnsiParser.kt:41`); Feed ekranı yok. |
| 3.2.2 | Akış son 30 günle sınırlanır, eskiler arşive | YOK | Feed bölümü olmadığı için sınırlama/arşiv yok. |
| 3.3.1 | Her fikir durum etiketi alır (taslak/aktif/arşiv) | YOK | `\bideas?\b|fikir` → yalnız yorumlar (`agent/team/RosterAudit.kt:12`); Fikirler ekranı yok. |
| 3.3.2 | Fikirler günlük yedeklenir | YOK | Fikir veri modeli olmadığı için yedeği de yok. |
| 3.4.1 | Hedef ilerlemesi alt görevlerden otomatik hesaplanır | KISMI | `data/GoalStore.kt:32` hedef durumu ve `agent/goal/Goal.kt:73` `targetProgress()` var; alt görev bağlantısı doğrulanmadı. |
| 3.4.2 | Hedef tamamlanınca kutlama + arşiv önerisi | YOK | `Goal`/`GoalSheet` içinde kutlama veya arşiv önerisi yok (`ui/chat/GoalSheet.kt`). |
| 3.5.1 | Kütüphane aranabilir indekslenir | YOK | Kütüphane bölümü yok; `LibraryScreen|LibraryIndex` 0 eşleşme. |
| 3.5.2 | Silinen öğeler 30 gün çöp kutusunda | YOK | Çöp kutusu/soft-delete mekanizması yok (yalnız oturum silme: `data/session/SessionDeleter`). |
| 4.1.1 | `spawn_agent` role zorunlu, boşsa "genel" + uyarı | YOK | `spawn_agent|spawnAgent` 0 eşleşme; ajan açma `agent/jobs/AgentJobRegistry` üzerinden, `role` parametresi yok. |
| 4.1.2 | Boş araç beyaz listesi = tüm araçlar + "geniş yetki" uyarısı | KISMI | `agent/team/MemberToolBelt.kt:191` "Empty = use the role preset" — boş liste tüm araçlar demek değil; uyarı yok. |
| 4.1.3 | Eşzamanlı alt ajan sınırı ayarlanabilir (3), aşınca kuyruk | KISMI | `agent/jobs/AgentJobRegistry.kt:190` `MAX_CONCURRENT_CHILD_JOBS_PER_PARENT = 3`, `:425` kuyruk; ayar yalnız DEV_TOOLS'ta (`:206`). |
| 4.2.1 | Rol eklerken ad zorunlu, prompt şablonu | KISMI | `ui/team/TeamEditorScreen.kt:538` boş adda yalnız yer tutucu metin; zorunluluk doğrulaması ve otomatik şablon yok. |
| 4.2.2 | Silinen roller arşive, 30 gün geri alma | KISMI | Arşiv bayrağı var (`ui/team/TeamEditorScreen.kt:309` `m.copy(archived = !m.archived)`); 30 günlük geri alma/otomatik süre yok. |
| 4.2.3 | Rolün araç listesi değişince aktif görevler uyarılır | DOGRULANMADI | `MemberToolBelt` değişimini aktif görevlere yayan bir yol bulamadım. |
| 4.3.1 | Rakip rolü kod yazma araçlarına erişemez | YOK | `Rivalry` yalnız kim kime karşı olduğunu denetler (`agent/team/Rivalry.kt:34`); araç kısıtı yok. |
| 4.3.2 | Rakip çıktısı ana ajana "karşı argüman" olarak iletilir | YOK | `Rivalry` karşı argüman iletmiyor; `agent/team/ResponseCompare.kt` karşılaştırma yapar, iletim yok. |
| 4.4.1 | Ajan hiyerarşisi spawn/bitişte otomatik güncellenir | DOGRULANMADI | `ui/team/office/OfficeScreen.kt` ızgarası canlı üyeleri çiziyor; hiyerarşi güncellemesi kanıtlanamadı. |
| 4.4.2 | 10'dan fazla ajanda görselleştirme gruplanır | YOK | `group|cluster` aramaları CPU kümesi/CPU frekansı veriyor (`device/AndroidDeviceProbe.kt:106`); ajan gruplaması yok. |
| 5.1.1 | API anahtarı girişinde format doğrulaması, hatalıysa engel | KISMI | Format kontrolü yok; hata yalnız çalışma anında `LLMError.InvalidApiKey` (`data/model/LLMError.kt:4`). |
| 5.1.2 | Anahtarlar şifreli saklanır, düz metin loglanmaz | VAR | `util/EncryptedPrefsFactory.kt:150` `KeyStore.getInstance("AndroidKeyStore")` + EncryptedSharedPreferences (`:6`); `data/repository/VaultCrypto.kt:43`. |
| 5.1.3 | Sağlayıcı bağlantısı kayıt sonrası + günlük test edilir | KISMI | `provider/ProviderConnectionTest.kt:43` test var; günlük tekrar ve başarısızlık bildirimi doğrulanmadı. |
| 5.2.1 | Model listesi API'den güncellenir, çevrimdışı önbellek | KISMI | `provider/openrouter/OpenRouterModelsApi.kt:40` `fetchModels`, `provider/ModelReleaseIndex.kt:102` `warmUp` (indeks önbelleği); model listesi çevrimdışı önbelleği doğrulanmadı. |
| 5.2.2 | Model kullanılamazsa otomatik yedek modele geçilir | KISMI | Deneme sırasında model değişimi kaydediliyor (`ui/chat/RetryBadge.kt:60` `switched`); otomatik "yedek model" seçimi bulunamadı. |
| 5.3.1 | Geçersiz aralık girişi min/max'a sabitlenir + uyarı | DOGRULANMADI | Parametre aralığı doğrulaması (clamp + uyarı) kanıtlanamadı. |
| 5.3.2 | Parametre değişiklikleri otomatik kaydedilir | DOGRULANMADI | Model parametresi otomatik kayıt yolu bulunamadı. |
| 6.1.1 | Her araç açılışta sürüm kontrolünden geçer | KISMI | `sandbox/ToolchainManager.kt:453` `ToolchainProbe.parse` ile varlık tespiti var; bu açılışta değil, araç zinciri ekranında çalışır; sürüm karşılaştırması yok. |
| 6.1.2 | Eksik/bozuk araç önbellekten yeniden kurulur | YOK | `repair|selfHeal|reinstall` aramaları sonuç vermedi; kurulum yalnız kullanıcı eylemiyle (`sandbox/ToolchainManager.kt:13`). |
| 6.1.3 | Araç güncellemeleri haftalık kontrol edilir | YOK | Haftalık araç güncelleme kontrolü yok. |
| 6.2.1 | Tehlikeli komutlar (rm -rf/dd/mkfs) onay ister | VAR | `policy/RiskRules.kt:49-53` `RM`, `RM_RECURSIVE`, `DD`, `MKFS` kalıpları; onay `ozel/PolicyGate.kt`. |
| 6.2.2 | Komut çıktısı 1 MB ile sınırlı, kesilirse uyarı | KISMI | `sandbox/TerminalSanitizer.kt:86` `truncateIfNeeded(output, maxChars = 50_000)` — 50k karakter, 1 MB değil. |
| 6.2.3 | Uzun komutlar 10 dk sonra zaman aşımına uğrar | VAR | `sandbox/ShellTimeoutPolicy.kt:25` `DEFAULT_TIMEOUT_MS = 600_000L // 10 min`; süreç sonlandırma `sandbox/ExecutionCoordinator.kt`. |
| 6.3.1 | Yazma işlemleri üzerine yazmadan önce yedek alır | YOK | `tools/FileWriteTool.kt:124` yalnız yorum; `.bak`/sürüm kopyası üreten kod yok. |
| 6.3.2 | Büyük dosyalar parçalanır, sığmazsa kullanıcıya bildirilir | VAR | `tools/FileReadTool.kt:20` `offset`/`lines`/`direction` ile pencereli okuma ve `:94` "Read a smaller range with offset/lines" hatası. |
| 6.3.3 | `.aiignore` dosyalarına erişim engellenir + loglanır | YOK | `aiignore` 0 eşleşme. |
| 7.1.1 | Görev durumu 2 sn'de otomatik yenilenir | KISMI | Durum Flow/StateFlow ile canlı akıyor (`service/AgentForegroundService.kt`); 2 saniyelik yenileme aralığı kanıtlanamadı. |
| 7.1.2 | 5 dk hareketsiz görev tespit edilir, "müdahale gerekli" | KISMI | Ekip tarafında takılma tespiti var (`ui/team/TeamBoardScreen.kt:151` `MemberTrace.stuck`); görev panelinde 5 dk kuralı yok. |
| 7.1.3 | Tamamlanan görevler 7 gün sonra arşivlenir | YOK | Görev arşivleme yok (`archive` aramaları ekip üyesi arşivi veriyor). |
| 7.2.1 | Geçici dosyalar görev bitiminde silinir | YOK | `cleanupTemp|deleteTemp|purge` aramaları sonuç vermedi. |
| 7.2.2 | Başarısız görev logları 7 gün saklanır | KISMI | Log saklama var ama 15 gün: `logging/AppLogger.kt:24` `15 days`, `:607` `pruneOldLogs()`. |
| 7.3.1 | Her görev için otomatik başarı ölçütü | KISMI | Ölçüt altyapısı var (`data/verify/TaskChecks.kt:55` `Check`, `:87` `Report`; `tools/VerifyTool.kt:100`); görev başına otomatik tanım yok. |
| 7.3.2 | Ölçüt karşılanmazsa "kısmi başarı" raporu | YOK | `Report` yalnız geçti/kaldı döndürüyor (`data/verify/TaskChecks.kt:85`); kısmi başarı kavramı yok. |
| 8.1.1 | Workspace günlük yedeklenir, son 7 sürüm | KISMI | Otomatik yedek politikası var (`ozel/AutoBackupTrigger.kt:18`, `backup/AutoBackupPolicy.kt`); "son 7 sürüm" saklama kuralı doğrulanmadı. |
| 8.1.2 | Disk %90'ı aşarsa uyarı + temizlik önerisi | YOK | `usableSpace|freeBytes|lowStorage` aramaları sonuç vermedi. |
| 8.2.1 | Önizleme format algılar, desteklenmeyende "aç" seçeneği | KISMI | Harici açma var (`ui/preview/WebPreviewBottomSheet.kt:485` `Intent.ACTION_VIEW`); otomatik format algılama/etiketli "aç" seçeneği yok. |
| 8.2.2 | Büyük dosyalar kısaltılır ("ilk 1000 satır") | KISMI | Okuma katmanında `max_length`/offset penceresi var (`tools/FileReadTool.kt:20`); önizleme ekranında 1000 satır sınırı yok. |
| 9.1.1 | Ayar değişiklikleri otomatik kaydedilir ve uygulanır | DOGRULANMADI | Ayar kaydetme yolları ekran bazında dağınık; "yeniden başlatma gerekmez" garantisini tek yerden kanıtlayamadım. |
| 9.1.2 | Dil değişince yeniden yükleme; yarım çeviri İngilizceye düşer | KISMI | `i18n/LocaleWrap.kt:55` `config.setLocales(list)` + `MainActivity.kt:120` `attachBaseContext(wrap(...))`; dil değişiminde Activity `recreate` çağrısı doğrulanmadı. |
| 9.2.1 | Hassas veriler Android Keystore ile şifrelenir | VAR | `data/repository/VaultCrypto.kt:43` `KEYSTORE = "AndroidKeyStore"`; `util/EncryptedPrefsFactory.kt:150` `KeyStore.getInstance("AndroidKeyStore")`. |
| 9.2.2 | İzinler kullanım bağlamında istenir, gereksiz izin yok | KISMI | Bağlam içi rasyonal `MainActivity.kt:332` `shouldShowRequestPermissionRationale`; manifest düzeyinde "gereksiz izin yok" iddiası doğrulanmadı. |
| 9.2.3 | `--no-verify` benzeri atlatmalar loglanır ve bildirilir | YOK | `no-verify|bypass` aramaları yalnız kota/vekil baypası veriyor; güvenlik atlatma logu yok. |
| 9.3.1 | Yedekleme otomatik (günlük) + manuel (tek tık) | VAR | `ozel/AutoBackupTrigger.kt:40` otomatik tetik + `backup/BackupRunController.kt` manuel koşu. |
| 9.3.2 | Dışa aktarma formatı doğrular, bozuk dosya = uyarı | VAR | `backup/BackupImporter.kt:1235` "Prove it decodes before keeping it, so a malformed sibling is..." + `:1176` tek bozuk örneğin dosyayı bozmasını engelleme. |
| 9.4.1 | Güncelleme günde 1 kontrol edilir, bildirim | KISMI | `data/UpdateChecker` var (`debug/DebugRPCHandler.kt:1116` çağırıyor); günlük periyot ve bildirim yolu doğrulanmadı. |
| 9.4.2 | Güncelleme öncesi otomatik yedek | YOK | Güncelleme öncesi yedek tetikleyicisi bulunamadı. |
| C.1 | Açılışta bölüm sağlık kontrolü, sorunlu bölüm kısıtlı moda | KISMI | Açılış döngüsü kaydı var (`MinisApp.kt:550` `LaunchCycleBeacon.recordLaunch`); bölüm bazlı sağlık taraması/kısıtlı mod yok. |
| C.2 | Bölüm son kullanımı izlenir, 30 gün pasif işaretlenir | YOK | Bölüm kullanım sayaçları/pasif işaretleme yok. |
| C.3 | Kritik işlem öncesi ön kontrol (girdi, izin, kaynak) | KISMI | Kabuk komutları için var (`policy/RiskRules.kt`, `policy/ApprovalPolicy.kt:39`); tüm kritik işlemleri kapsayan genel kapı yok. |
| C.4 | Ayarlar → Tanılama, bölüm testi + rapor dışa aktarma | YOK | `Tanılama|DiagnosticsScreen` 0 eşleşme; yalnız ağ tanılaması var (`ui/settings/NetworkSettingsScreen.kt:801`). |
| C.5 | Düzeltilemeyen sorun tek tıkla düzeltmeyle bildirilir | KISMI | Arka plan kapıları `fixIntent` taşıyor (`diagnostics/BackgroundGates.kt:77`); genel sorun bildirimi/tek tık düzeltme yok. |
| C.6 | Tüm veri günlük otomatik yedeklenir, son 7 sürüm | KISMI | Otomatik yedek var (`ozel/AutoBackupTrigger.kt:18`); "son 7 sürüm" saklama doğrulanmadı. |
| C.7 | Kritik olaylar loglanır, 7 gün, sır içermez | KISMI | Saklama 15 gün (`logging/AppLogger.kt:24`); sır maskeleme araç çıktısında (`data/EnvVarRedactor.kt:21`), tüm loglarda değil. |
| C.8 | Çeviri eksikse sessizce İngilizceye düşer | VAR | Varsayılan dil İngilizce `res/values/strings.xml` (3456 anahtar) vs `values-tr` (3007) → eksik 449 anahtar Android kaynak çözümlemesiyle İngilizceye düşer; `i18n/LocaleWrap.kt:41` yalnız kayıtlı dili uygular. |
| C.9 | Sağlık kontrolünü geçemeyen bölüm otomatik kısıtlı moda | YOK | `restricted|kısıtlı mod` kodda yok; yalnız `isBackgroundRestricted` sistem bayrağı (`diagnostics/BackgroundGates.kt:71`). |
| C.10 | Haftalık cihaz sağlık raporu (yerel, dışa aktarılabilir) | YOK | Haftalık rapor üreteci yok. |

## Ek ölçümler

### 1) UI ekranı sayısı
```
$ ls ui/*/ | rg -c 'Screen.kt$'
80
```
(Yalnız üst düzey `ui/*/` dizinleri. Özyinelemeli `rg --files ui | rg 'Screen\.kt$' | wc -l` = **90**; fark alt dizinlerdeki ekranlar — ör. `ui/settings/backup/`.)

### 2) "Tanılama" ekranı / ayar girişi
```
$ rg -n 'Tanılama|DiagnosticsScreen' --glob '*.kt'
(çıktı yok, exit code 1)
```
Sonuç: **Ayarlar → Tanılama diye bir giriş yok**. "Tanılama" kelimesi hiçbir Kotlin dosyasında geçmiyor. Var olan en yakın şey ağ sayfasındaki `DiagnosticsSection` (`ui/settings/NetworkSettingsScreen.kt:801`) ve arka plan kapıları (`ui/settings/LiveTasksScreen.kt:41-43`).

### 3) `diagnostics/` altındaki 13 dosyanın bağlılığı
Komut: `rg -l '\bSinifAdi\b' --glob '*.kt' | rg -v 'diagnostics/SinifAdi.kt' | wc -l` (kendi dosyası hariç, bu kökteki referans veren dosya sayısı).

| Dosya | Referans veren dosya | Bağlı mı |
|---|---|---|
| BackgroundGates.kt | 1 | Evet — `ui/settings/LiveTasksScreen.kt` |
| ContentDiag.kt | 3 | Evet — `ui/chat/LargeContentGuard.kt` |
| EnvironmentBanner.kt | 1 | Evet (tek çağrı) |
| HangDetector.kt | 12 | Evet — MainActivity + ekranlar |
| JankDiag.kt | 15 | Evet |
| JankDiagStats.kt | 0 | Hayır — yalnız JankDiag içinden kullanılıyor |
| LargeAllocProbe.kt | 1 | Evet (tek çağrı) |
| LaunchCycleBeacon.kt | 3 | Evet — `MinisApp.kt:550`, `ui/chat/ChatMiscViews.kt:1027` |
| MemorySnapshot.kt | 6 | Evet — LiveTasksScreen |
| PerfLongCtx.kt | 6 | Evet |
| ResourceWatermark.kt | 5 | Evet |
| StreamJitterProbe.kt | 2 | Evet |
| StreamPerfMonitor.kt | 1 | Evet (tek çağrı) |

12/13 dosya bir akışa bağlı; **JankDiagStats.kt** doğrudan hiçbir yerden çağrılmıyor (yardımcı dosya).

### 4) i18n: eksik çeviride İngilizceye düşme nerede
- Varsayılan (dilsiz) dizin **İngilizce**: `res/values/strings.xml` — 3456 `name=` anahtarı, 3442 `<string>`.
- Türkçe: `res/values-tr/strings.xml` — 3007 anahtar. **449 anahtar TR'de yok.**
- Android kaynak çözümlemesi eksik anahtarı varsayılan `values/` dizininden okur; kodda ayrıca bir "fallback" mantığı yok, davranış platformun kendisinden geliyor.
- Dil uygulaması: `i18n/LocaleWrap.kt:55` `config.setLocales(list)`, çağrı yeri `MainActivity.kt:120` `super.attachBaseContext(LocaleWrap.wrap(newBase))`. API 33+ üzerinde `LocaleWrap` no-op (`:41`) — orada sistem `AppCompatDelegate`/per-app locale kullanılıyor.
- Kural C.8'in "sessiz" kısmı doğru: eksik çeviri için kullanıcıya hiçbir bildirim yok.

## En ucuz 10 gerçek iş (KISMI'lardan)

1. **1.2.1 — besteci satır sınırı.** `maxLines = 12` dört yerde 8'e çekilir; kural 1–8 diyor, tek dosya değişikliği.
2. **2.3.1 — onay kartı yüksekliği.** `heightIn(max = 420.dp)` → `fillMaxHeight(0.66f)`; kural "ekranın 2/3'ü" diyor, oran sabit ekran yüksekliğine bağlanır.
3. **2.2.3 — çip düzeyi yeniden dene.** `ToolErrorColor` zaten var; eksik olan, `ChatToolDetailUI` hata satırına `onRetry` bağlamak (mesaj düzeyindeki `ChatUserMessageUI.kt:508` deseni kopyalanır).
4. **2.3.4 — 60 sn onay hatırlama.** `ApprovalScope`'a son onay zaman damgası eklenip 60 sn içinde aynı `ruleId` sorulmaz; mevcut kalıcı izin altyapısı hazır.
5. **6.2.2 — çıktı sınırı.** `truncateIfNeeded` varsayılanı 50 000 karakter; kural 1 MB diyor, tek sabit değişikliği.
6. **C.7 / 7.2.2 — log saklama 7 gün.** `AppLogger` 15 gün tutuyor (`AppLogger.kt:24`); tek sabit + `pruneOldLogs` testi.
7. **1.1.1 — çok uzun mesaj kapısı.** `sendMessage`'da `empty_prompt` kontrolünün yanına uzunluk eşiği; ek boyutu kontrolü zaten var.
8. **4.2.1 — rol adı zorunluluğu.** `TeamEditorScreen` kaydet düğmesi boş adda pasifleştirilir; şablon metni tek string kaynağı.
9. **2.1.1 — 2 sn "bekliyor" uyarısı.** `ToolOverlayController.showStatusRow` yanına 2 sn'lik zamanlayıcı; durum metni zaten canlı.
10. **9.4.1 — günlük güncelleme kontrolü.** `UpdateChecker` çağrısına 24 saatlik son-kontrol damgası; çağrı yeri (`DebugRPCHandler.kt:1116`) hazır.
