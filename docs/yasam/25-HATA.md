<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Hata defteri — hangi hata hangi kapıyla yakalanır

Tek doğruluk kaynağı: `docs/ozel/HATA-DEFTERI.md`. Kural: **her kaydın bir kapısı olmalı**; kapısı yazılamayan kayıt `KAPSIZ` işaretlenir.

| Kayıt | Ad | Onu yakalayan kapı |
|---|---|---|
| `H-001` | Veritabanı sürümü iki yerde yazılıydı | `scripts/ozel/db-surum.py` (+ Ozel Guard adımı "Veritabanı sürümü") |
| `H-002` | Commit edilmemiş şema json'ları | `scripts/ozel/db-surum.py` (uyarı seviyesi) |
| `H-003` | `DROP COLUMN` — Android 8'de çalışmayan downgrade | `scripts/ozel/db-surum.py` (SQL taraması) + H-002 çözülünce |
| `H-004` | Muhafızın bildiği downgrade yolları, kayıtlı olanlardan azdı | `src/android/app/src/test/java/com/openminis/app/data/db/AppDatabaseVersionTest.kt`, `scripts/ozel/db-surum.py` |
| `H-005` | Vaadedilen test dosyası yoktu (sınıf dersi) | `scripts/ozel/hata-defteri.py` — `[XxxTest]` biçiminde atıf yapan |
| `H-006` | `.35`–`.43` hiç derlenmedi | `scripts/ozel/kapi.py` (dal ↔ workflow filtresi eşleşmesi) |
| `H-007` | "Manuel indir" bağlantısı yanlış depoya gidiyordu | `scripts/ozel/kimlik-url.py` (yeni — H-001 turunda eklendi) |
| `H-008` | `main` dalı 143 commit geride kaldı | `.github/workflows/main-sync.yml` (yeni) |
| `H-009` | `applicationId` sessizce değişti | `scripts/check_identity.sh` genişletmesi (yayın kimliği dosyası) |
| `H-010` | Açıklanmamış sürüm atlamaları | `scripts/ozel/tag-denetim.py` genişletmesi |
| `H-011` | 441 çeviri anahtarı Türkçede yok, kapı "yeşil" diyor | `scripts/ozel/ceviri-denetim.py` (`.ozel/ceviri/taban.json` borç tavanı) |
| `H-012` | Beş yayın etiketi yanlış commit'i gösteriyor | `scripts/ozel/tag-denetim.py` (`--strict` yayın adımında) |
| `H-013` | Geçici ağ hatası (Maven 429) "blocking test" olarak okundu | `scripts/ozel/ci-hata-ayir.py` — 429/5xx'i ayırt eder; |
| `H-014` | Bağlamsız `glGetString` süreci öldürüyordu | `scripts/ozel/kapi-cokme.py` (kural A) — `--kendini-sina` 6/6 |
| `H-015` | Yeniden kurulan servis `lateinit` alanı okuyup ikinci kez çöktü | `scripts/ozel/kapi-cokme.py` (kural B) — yalnız `MinisApp` |
| `H-016` | Çökme raporları vardı ama okunamıyordu | `src/android/app/src/test/java/com/openminis/app/crash/CrashDigestTest.kt` |
| `H-017` | "Bir daha sorma" 180 gün sonra kendiliğinden iptal oluyordu | `src/android/app/src/test/java/com/openminis/app/ozel/PermanentGrantsTest.kt` |
| `H-018` | Termux arızaları beş yere dağılmıştı, tek cevap yoktu | `src/android/app/src/test/java/com/openminis/app/sandbox/TermuxDoctorTest.kt` |
| `H-019` | Konsey matrisi doğruydu, "sonuç ne" sorusu cevapsızdı | `src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDigestTest.kt` |
| `H-020` | Eksik import üç CI turu yedi, yerel kapı göremedi | `scripts/ozel/_eksik_import.py` (kotlin-hizli içinde) |
| `H-021` | Yorum, olmayan bir TODO'yu "hâlâ var" diye anlatıyordu | `scripts/ozel/serpinti.py` — TODO/FIXME izlerini üç kovaya ayırır (ÖLÜ / SAHİPSİZ / |
| `H-022` | Süslü sayaç, dizge içindeki `${...}` şablonunda yanlış sayıyordu | `scripts/ozel/kotlin-hizli.py` (kendisi). Dört vaka elle doğrulandı. |
| `H-023` | Münazara: tahmin kanıtla eşit oy taşıyordu | ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDebateDefectsTest.kt` (5 vaka: hepsi tahmin, tek zeminli oy, |
| `H-024` | Başkanın düşürdüğü iddia "anlaşma" sayılıyordu | ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilDebateDefectsTest.kt` (3 vaka). |
| `H-025` | Soru-cevap: cevap tahmin ediliyordu, kanal yoktu | ``src/android/app/src/test/java/com/openminis/app/agent/team/CouncilAnswersTest.kt` (10 vaka). |
| `H-026` | Alan adı hafızadan yazıldı: `q.q` yerine `q.question` | YOK — bu kayıt `KAPSIZ`. Telafi: yeni bir veri sınıfının alanına |
| `H-027` | Kapıyı denetleyen kapı yoktu: ölü stub + 6 yinelenen yardımcı | `scripts/ozel/cift-tanim.py` |
| `H-028` | Ad tabanlı argüman denetimi denendi ve REDDEDİLDİ (ölçümle) | YOK — bu kayıt `KAPSIZ`. Telafi: `matchAnswers` gibi **imza |
| `H-029` | `kotlinc` bu cihazda çalışmıyor: yerel tip denetimi İMKÂNSIZ | YOK — bu kayıt `KAPSIZ`. Telafi: tip hataları **yalnız** CI'da |
| `H-030` | CI önbelleği: 10 GB boşa akıyordu (ölçüm 4 koşu) | ölçüm betiği cihazda (var/minis/shared/araclar/ci-saglik.py — depoda tutulmuyor), ama kuralın kendisi depoda: `.github/workflows/apk.yml` (önbellek anahtarları). 2026-12-03: atıf yalnız cihaz yolunu gösterdiği için CI'da `scripts/ozel/hata-defteri.py` kırmızı yandı — kapı yolu **depo içinde** olmak zorunda. |
| `H-031` | Kısmi akış düşmesinde sohbet yarım kalıyordu (otomatik devam yok) | `src/android/app/src/test/java/com/openminis/app/agent/PartialDropResumeTest.kt` |
| `H-034` | `check_duplicate_members`: kapsam + uzantı fonksiyonu yanlış pozitifi | `scripts/ozel/kotlin-hizli.py` (`check_duplicate_members`) |
| `H-035` | Kaynak dosyada HAM NUL baytı (2 dosya) | `scripts/ozel/kotlin-hizli.py` |
| `H-036` | Ölü kod kapısı 337 dedi, gerçek 239 — yorum silici kodu yiyordu | `scripts/ozel/olu-kod.py` (bilgi kapısı — kırmızı yapmaz) |
| `H-038` | "Ölü fonksiyon silindi" derken gövdesi kaldı — `main` derlenemez oldu | yeni kapı yok (bilinçli, yanlış pozitif oranı yüksek). Yakalayan mevcut kapı: `.github/workflows/apk.yml` → `:app:kspGithubDebugKotlin`. |
| `H-039` | Sahipsiz TODO izleri (serpinti kapısı yeşil kalsın) | `scripts/ozel/serpinti.py` (CI: `kapi.py serpinti`). |
| `H-040` | "Tek doğruluk kaynağı" ilan edilen belge, koda karşı hiç ölçülmemişti | `scripts/ozel/katalog-denetim.py` (`scripts/ozel/kapi.py` katalog), `--kendini-sina` 5/5. |
| `H-041` | Aynı yolun iki harf biçimi: bir belge "PR kabul etmiyoruz" diyordu | `scripts/ozel/harf-cakismasi.py`; harf duyarlı ortamda senaryo kurulamazsa "atlandı" der, |
| `H-042` | Elle yazılan belgenin sayıları doğruydu ama **doğrulanmıyordu** | `scripts/ozel/build-iddia.py` (`scripts/ozel/kapi.py` build-iddia). |
| `H-043` | Ekip `NO_PLAN` ile hiç başlamıyordu: model rol yazıyordu, parser ada bakıyordu | `src/android/app/src/test/java/com/openminis/app/agent/team/PlanAssigneeTest.kt` |

> **40 kayıt · 3 kapsız.** Kapsız sayısı düşmedikçe yeni kayıt eklemek defteri büyütür, güvenliği değil.
