# 📁 REPO YAPISI VE KURAL KATALOĞU — TEK DOSYA SÜRÜMÜ
## openminis-custom (Minis X) için Eksiksiz Depo Rehberi

> **SÜRÜM**: 1.0
> **KAPSAM**: Dosya yapısı + kurallar + otomasyon + testler + tutarsızlık düzeltmeleri
> **KURAL**: Bu dosya deponun **tek doğruluk kaynağıdır**. Katalogda olmayan bir dosya/kural varsa, CI bunu "eksik kural" olarak işaretler ve PR'ı bloke eder.

---

## ⚠️ EN ÖNEMLİ KURAL (TÜM DOSYALAR İÇİN)

**Hiçbir dosya "yaz ve unut" değildir.**
Her dosya; **otomatik güncellenir, otomatik takip edilir, otomatik kontrol edilir ve otomatik test edilir.**
Manuel güncellemeye bırakılan her dosya **teknik borç** olarak işaretlenir ve CI'da uyarı üretir.
Bu katalogdaki her madde bir **KURAL**dır; ihlali PR'ı bloke eder.

---

# 🥇 KATEGORİ 1 — AJAN DOSTU DOKÜMANTASYON (Öncelikli 6 + 1)

### 1. `README.md`
- **Amaç**: Deponun ön kapısı. Ne olduğunu, neden var olduğunu, 5 dakikada nasıl çalıştırılacağını anlatır.
- **KURAL 1.1**: Tüm komutlar CI'da `scripts/verify-readme.sh` ile gerçekten çalıştırılır.
- **KURAL 1.2**: Kurulum değişince `CHANGELOG.md` otomatik güncellenir (release botu).
- **KURAL 1.3**: Bağlantılar `lychee` ile her PR'da kontrol edilir; kırık bağlantı = bloke.
- **Otomasyon**: `.github/workflows/docs-check.yml` → `markdownlint` + `lychee` + komut doğrulama.
- **Test**: `make docs-test`.

### 2. `AGENTS.md`
- **Amaç**: Ajanlara özel talimatlar, komutlar, yasaklar.
- **KURAL 2.1**: Her komut `scripts/verify-agents.sh` ile çalıştırılır; çalışmayan komut = bloke.
- **KURAL 2.2**: **150–200 satır** sınırı; aşarsa bölünmesi zorunlu (`scripts/check-agents-length.sh`).
- **KURAL 2.3**: `CLAUDE.md` varsa `AGENTS.md`'ye **symlink** olmalı; farklı içerik = bloke.
- **KURAL 2.4**: Her yeni dosya eklendiğinde "bu dosya şu rol tarafından okunur" satırı **otomatik eklenir** (`scripts/update-agents-map.sh`).
- **Otomasyon**: `check-agents-length.sh` + `verify-agents.sh` her PR'da.
- **Test**: `make agents-test`.

### 3. `docs/ARCHITECTURE.md`
- **Amaç**: Sistem mimarisi.
- **KURAL 3.1**: Diyagramlar Mermaid; `mmdc` ile her PR'da render edilir; hata = bloke.
- **KURAL 3.2**: Yeni modül/bağımlılık eklendiğinde `scripts/architecture-diff.sh` eksik bölümü tespit eder.
- **KURAL 3.3**: Belirtilen her bileşenin kodda karşılığı `scripts/verify-architecture.sh` ile doğrulanır.
- **Otomasyon**: `.github/workflows/docs-check.yml`.
- **Test**: `make arch-test`.

### 4. `docs/DECISIONS.md` + `docs/decisions/ADR-*.md`
- **Amaç**: Architecture Decision Records.
- **KURAL 4.1**: Her ADR ayrı dosya, şablon zorunlu.
- **KURAL 4.2**: Yeni mimari karar = PR şablonunda zorunlu checkbox + CI kontrolü.
- **KURAL 4.3**: ADR'ler **değiştirilemez**; yalnızca yeni ADR ile "superseded" işaretlenir (`scripts/check-adr-immutable.sh`).
- **Otomasyon**: Şablon doğrulama + immutability.
- **Test**: `make adr-test`.

### 5. `CONVENTIONS.md`
- **Amaç**: Kodlama standartları, isimlendirme.
- **KURAL 5.1**: Her kural bir linter kuralına veya teste bağlı olmalı; bağlanmayan = "orphan rule" uyarısı.
- **KURAL 5.2**: Yeni lint kuralı = `CONVENTIONS.md`'ye otomatik yansıtılır (`scripts/sync-conventions.sh`).
- **KURAL 5.3**: `detekt.yml`/`lint.xml` ile **çift yönlü tutarlılık** her PR'da kontrol edilir.
- **Otomasyon**: `sync-conventions.sh` + lint eşleme.
- **Test**: `make conventions-test`.

### 6. `.aiignore`
- **Amaç**: Ajanların okumaması gereken dosyalar.
- **KURAL 6.1**: Asla manuel bırakılmaz; `scripts/update-aiignore.sh` her gece çalışır ve `.env`, `*.keystore`, `secrets/`, büyük binary'leri otomatik ekler.
- **KURAL 6.2**: `.gitignore`'a eklenen her dosya `.aiignore`'a da **otomatik** eklenir.
- **KURAL 6.3**: Listelenen dosya yine de ajan bağlamına girerse `scripts/check-aiignore-breach.sh` uyarı üretir.
- **Otomasyon**: Gece cron + PR kontrolü.
- **Test**: `make aiignore-test`.

### 7. `llms.txt` (isteğe bağlı)
- **Amaç**: Yalnızca `docs/` sitesi varsa LLM indeksi.
- **KURAL 7.1**: `scripts/gen-llms-txt.sh` ile **otomatik üretilir**.
- **KURAL 7.2**: Dokümantasyon yapısı değişince otomatik yenilenir.

---

# 🥈 KATEGORİ 2 — KÖK DİZİN ZORUNLU DOSYALAR

### 2.1 Mevcut Kök Öğeler (3)
| Öğe | KURAL |
|:----|:------|
| `.githooks/` | Her hook `scripts/install-hooks.sh` ile kurulur; `pre-commit` her commit'te otomatik çalışır; `--no-verify` atlatma CI'da tespit edilir ve bloke edilir. |
| `.github/` | Tüm workflow'lar `actionlint` ile otomatik doğrulanır; her PR'da çalışmayan workflow = bloke. |
| `.gitignore` | `scripts/check-gitignore.sh` her PR'da kontrol eder; sır içeren dosya listede değilse bloke. |

### 2.2 Kök Dizinde Bulunması Gereken Diğer Dosyalar (12)
| Dosya | KURAL |
|:------|:------|
| `LICENSE` | `scripts/check-license.sh` lisans türünü doğrular + her kaynak dosyada başlık kontrolü; eksik başlık = uyarı. |
| `NOTICE` | `scripts/gen-notice.sh` bağımlılıklardan otomatik üretir; her bağımlılık güncellemesinde yenilenir. |
| `CHANGELOG.md` | `release-please`/`semantic-release` ile otomatik; manuel düzenleme reddedilir. Format: Keep a Changelog. |
| `CONTRIBUTING.md` | PR şablonu CONTRIBUTING adımlarına otomatik bağlanır; eksik adım = uyarı. |
| `CODE_OF_CONDUCT.md` | `scripts/check-coc.sh` varlığını doğrular; yoksa uyarı. |
| `SECURITY.md` | `scripts/check-security-md.sh` iletişim bilgisini doğrular; eksikse bloke. |
| `SUPPORT.md` | Destek kanalları `scripts/check-support.sh` ile geçerli URL mi diye kontrol edilir. |
| `.editorconfig` | `editorconfig-checker` her PR'da çalışır; ihlal = bloke. |
| `.gitattributes` | `scripts/check-gitattributes.sh` binary/satır sonu tutarlılığını doğrular. |
| `.gitmodules` | Alt modüller `scripts/check-submodules.sh` ile güncellik kontrolü. |
| `VERSION` | Tek kaynak; `scripts/bump-version.sh` otomatik artırır ve tüm dosyalara yansıtır (build.gradle, README, CHANGELOG). |
| `FORK.md` | Upstream farkları `scripts/sync-upstream.sh` ile otomatik takip edilir; yeni commit varsa uyarı. |

---

# 🥉 KATEGORİ 3 — BUILD VE ANDROID YAPILANDIRMASI

| Dosya / Klasör | KURAL |
|:---------------|:------|
| `build.gradle` (kök) | `gradle-versions-plugin` bağımlılıkları otomatik takip eder; Dependabot/Renovate PR açar. |
| `settings.gradle` | `scripts/check-settings.sh` modül listesini doğrular; eksik modül = bloke. |
| `gradle.properties` | `scripts/check-gradle-props.sh` hassas değerleri tarar; sır = bloke. |
| `gradlew`, `gradlew.bat` | `scripts/check-wrapper.sh` sürümü doğrular ve günceller. |
| `gradle/wrapper/` | `gradle-wrapper.jar` checksum'ı `check-wrapper.sh` ile doğrulanır. |
| `local.properties.example` | `scripts/check-local-props.sh` gerçek `local.properties`'in gitignore'da olduğunu doğrular. |
| `app/build.gradle` | `scripts/check-app-gradle.sh` imzalama yapılandırmasını kontrol eder; keystore sırrı koda gömülüyse bloke. |
| `app/proguard-rules.pro` | Release derlemesinde `scripts/check-proguard.sh` otomatik test eder; eksik kural = uyarı. |
| `app/src/main/AndroidManifest.xml` | `scripts/check-manifest.sh` izinleri denetler; gereksiz izin = uyarı. |
| `app/src/main/res/` | `scripts/check-resources.sh` kullanılmayan kaynakları tespit eder. |
| `app/src/main/assets/` | Büyük varlıklar `.aiignore`'a otomatik eklenir; boyut limiti aşılırsa uyarı. |
| `app/src/main/jniLibs/` | `scripts/check-jni.sh` ABI tutarlılığını doğrular. |
| `app/src/test/` | Her PR'da otomatik çalışır; kapsam düşerse uyarı. |
| `app/src/androidTest/` | Gece build'inde emülatörde otomatik çalışır. |
| `app/src/itest/` | Entegrasyon testleri otomatik çalışır; `itest` APK'sının kurulu uygulamayı ezmesi engellenir. |

---

# 🏅 KATEGORİ 4 — CI/CD VE OTOMASYON

| Dosya / Klasör | KURAL |
|:---------------|:------|
| `.github/workflows/build.yml` | Her PR'da otomatik; başarısız = merge bloke. |
| `.github/workflows/release.yml` | Etiket push'unda otomatik tetiklenir; APK imzalanır ve yayınlanır. |
| `.github/workflows/codeql.yml` | Haftalık otomatik güvenlik taraması; yeni açık = issue. |
| `.github/dependabot.yml` | Haftalık otomatik bağımlılık güncellemesi; PR otomatik açılır. |
| `.github/workflows/docs-check.yml` | Doküman doğrulama + Mermaid render + link kontrol. |
| `.github/workflows/docs-health.yml` | Haftalık sağlık raporu; skor < %90 = uyarı. |
| `.github/workflows/staleness.yml` | 90 günden eski dosyaları "stale" işaretler; issue açar. |
| `.github/ISSUE_TEMPLATE/*` | `scripts/check-templates.sh` şablon geçerliliğini doğrular. |
| `.github/PULL_REQUEST_TEMPLATE.md` | Checkbox'lar CI tarafından kontrol edilir; işaretlenmemişse bloke. |
| `.githooks/pre-commit` | Lint/format otomatik; hata = commit bloke. |
| `.githooks/pre-push` | Hızlı testler otomatik; hata = push bloke. |

---

# 🎖️ KATEGORİ 5 — DOKÜMANTASYON KLASÖRÜ (`docs/`)

| Dosya | KURAL |
|:------|:------|
| `docs/ARCHITECTURE.md` | Kategori 1 kuralları geçerli. |
| `docs/DECISIONS.md` | Kategori 1 kuralları geçerli. |
| `docs/ROLES.md` | `scripts/check-roles.sh` rol kataloğunun `AGENTS.md` ile tutarlılığını doğrular; yeni rol = AGENTS.md güncellemesi zorunlu. |
| `docs/BUILD.md` | `scripts/verify-build-doc.sh` komutları çalıştırır. |
| `docs/TESTING.md` | `scripts/verify-testing-doc.sh` test komutlarını doğrular. |
| `docs/DEPLOYMENT.md` | `scripts/verify-deploy-doc.sh` adımları kontrol eder. |
| `docs/TROUBLESHOOTING.md` | `scripts/check-troubleshooting.sh` bağlantı/komut geçerliliği. |
| `docs/UPSTREAM.md` | `scripts/sync-upstream.sh` senkron politikasını takip eder. |
| `docs/GLOSSARY.md` | `scripts/check-glossary.sh` terimlerin kodda tutarlılığını kontrol eder. |
| `docs/PRIVACY.md` | `scripts/check-privacy.sh` veri toplama izinleriyle karşılaştırır. |
| `docs/diagrams/` | Mermaid dosyaları render edilir; PNG'ler `scripts/render-diagrams.sh` ile üretilir. |

---

# 🏆 KATEGORİ 6 — TEST VE KALİTE

| Dosya | KURAL |
|:------|:------|
| `app/src/test/...` | Her PR'da otomatik; kapsam eşiği altına düşerse bloke. |
| `app/src/androidTest/...` | Gece build'inde otomatik. |
| `app/src/itest/...` | Entegrasyon testleri otomatik. |
| `detekt.yml` / `lint.xml` | `CONVENTIONS.md` ile otomatik senkron; orphan = uyarı. |
| `.codecov.yml` | Kapsam raporu otomatik yüklenir; düşüş = PR yorumu. |
| `.sonarcloud.properties` | Sonar analizi otomatik. |

---

# 🎗️ KATEGORİ 7 — YERELLEŞTİRME VE VARLIKLAR

| Dosya / Klasör | KURAL |
|:---------------|:------|
| `res/values/strings.xml` | `scripts/check-strings.sh` eksik çevirileri tespit eder. |
| `res/values-tr/strings.xml` | Çeviri senkronizasyonu otomatik kontrol. |
| `res/values-*/strings.xml` | Tüm dillerde anahtar tutarlılığı otomatik. |
| `translations/` / `fastlane/metadata/` | `scripts/check-metadata.sh` mağaza metinlerini doğrular. |
| `assets/` (kök) | `scripts/optimize-images.sh` görselleri otomatik optimize eder. |
| `docs/images/` | Görsel boyut limiti otomatik kontrol. |

---

# 🎗️ KATEGORİ 8 — GÜVENLİK VE UYUM

| Dosya | KURAL |
|:------|:------|
| `SECURITY.md` | Kategori 2 kuralları geçerli. |
| `.aiignore` | Kategori 1 kuralları geçerli. |
| `.github/workflows/codeql.yml` | Haftalık otomatik tarama. |
| `LICENSES/` | `scripts/gen-licenses.sh` bağımlılıklardan otomatik üretir. |
| `sbom.json` / `cyclonedx.json` | Her release'de otomatik üretilir (CycloneDX Gradle plugin). |
| `docs/PRIVACY.md` | Kategori 5 kuralları geçerli. |

---

# 🎗️ KATEGORİ 9 — GELİŞTİRİCİ DENEYİMİ (DX)

| Dosya | KURAL |
|:------|:------|
| `.devcontainer/` | `scripts/check-devcontainer.sh` container build edilebilirliğini doğrular. |
| `.vscode/settings.json` | `.editorconfig` ile otomatik tutarlılık kontrolü. |
| `.vscode/extensions.json` | `scripts/check-extensions.sh` önerileri doğrular. |
| `.idea/` | `scripts/check-idea.sh` paylaşılan kod stilini kontrol eder. |
| `Makefile` | Her hedef `scripts/verify-makefile.sh` ile çalıştırılır. |
| `scripts/` | Tüm betikler `shellcheck` ile otomatik denetlenir; hata = bloke. |

---

# 🩹 KATEGORİ 10 — DEPO TUTARSIZLIKLARININ DÜZELTİLMESİ

> **Amaç**: Repo adresindeki mevcut tutarsızlıkları tespit etmek, belgelemek ve otomatik olarak düzeltmek.

### 10.1 Tespit Edilen Tutarsızlık Türleri

| # | Tutarsızlık | Örnek | Otomatik Düzeltme |
|:-:|:------------|:------|:------------------|
| 1 | **Sürüm uyumsuzluğu** | `VERSION` dosyası 1.15-ozel.202 iken `build.gradle` içinde `versionName` 1.15-ozel.201 | `scripts/sync-version.sh` `VERSION`'ı tek kaynak yapar, tüm dosyalara yansıtır. |
| 2 | **Paket adı tutarsızlığı** | `FORK.md`'de `com.minis.x` yazarken `app/build.gradle`'da `com.minis.custom` | `scripts/check-package-name.sh` üç yerde (FORK, build.gradle, manifest) aynı olmasını zorunlu kılar. |
| 3 | **Commit sayısı uyuşmazlığı** | README "73 custom commit" derken `FORK.md` "19" diyor | `scripts/check-fork-md.sh` git log'u okuyup FORK.md'deki sayıyı otomatik günceller. |
| 4 | **Kırık bağlantılar** | README'deki bir GitHub URL'si 404 dönüyor | `lychee` haftalık tarama; kırık link = otomatik issue. |
| 5 | **Eksik çeviri anahtarları** | `values/strings.xml`'de 200 anahtar, `values-tr`'de 187 | `scripts/check-strings.sh` eksik anahtarları listeler ve PR yorumu bırakır. |
| 6 | **README'deki komut çalışmıyor** | README'de `./gradlew buildX` yazıyor ama görev yok | `scripts/verify-readme.sh` komutları gerçekten çalıştırır. |
| 7 | **FORK.md ile gerçek fark uyuşmuyor** | FORK.md'de listelenen 5 özellik koddan kaldırılmış | `scripts/sync-upstream.sh` + `scripts/check-fork-features.sh` koddaki mevcudiyeti doğrular. |
| 8 | **Lisans başlığı eksik** | Yeni eklenen `ForkHelper.kt` dosyasında Apache başlığı yok | `scripts/check-license.sh` her kaynak dosyada başlık arar. |
| 9 | **Gradle wrapper sürümü eski** | `gradle-wrapper.properties` Gradle 8.0 derken proje 8.5 gerektiriyor | `scripts/check-wrapper.sh` uyumu doğrular ve güncelleme PR'ı açar. |
| 10 | **Bağımlılık sürüm çakışması** | İki farklı modül farklı `kotlinx-coroutines` sürümü kullanıyor | `gradle-versions-plugin` + `scripts/check-dependency-drift.sh` çakışmayı tespit eder. |
| 11 | **Manifest izni kodda kullanılmıyor** | `CAMERA` izni var ama kodda kamera yok | `scripts/check-manifest.sh` kullanılmayan izni işaretler. |
| 12 | **Ölü kod / kullanılmayan kaynak** | `res/drawable/old_icon.png` hiç referans edilmiyor | `scripts/check-resources.sh` kullanılmayanı siler (PR ile). |
| 13 | **Test kapsamı düşüşü** | Yeni özellik kapsamı %75'ten %60'a düşürdü | `.codecov.yml` eşik altı = PR bloke. |
| 14 | **AGENTS.md'de olmayan araç** | `AGENTS.md`'de "`npm test` çalıştır" diyor ama npm yok | `scripts/verify-agents.sh` komutları çalıştırır. |
| 15 | **ADR sonradan değiştirilmiş** | Bir ADR dosyası "superseded" işaretlenmeden doğrudan düzenlenmiş | `scripts/check-adr-immutable.sh` git history'yi kontrol eder. |

### 10.2 Tutarsızlık Düzeltme Kuralları

- **KURAL 10.1 — Tek Kaynak İlkesi**: Sürüm, paket adı, lisans gibi bilgiler **tek bir yerde** tutulur; diğerleri oradan türetilir. Türetilmiş dosya elle düzenlenirse bloke.
- **KURAL 10.2 — Otomatik Düzeltme PR'ı**: Tespit edilen her tutarsızlık için `scripts/fix-inconsistency.sh <id>` otomatik PR açar; PR başlığı `fix(inconsistency): <açıklama>` formatındadır.
- **KURAL 10.3 — Haftalık Denetim**: `docs-health.yml` workflow'u her Pazartesi tüm 15 tutarsızlık türünü tarar; rapor `docs/health-report.md`'ye yazılır.
- **KURAL 10.4 — Sıfır Tolerans**: Kritik tutarsızlıklar (#1, #2, #3, #7, #15) tespit edilirse merge **otomatik bloke** edilir; diğerleri uyarıdır.
- **KURAL 10.5 — Düzeltme Takibi**: Her düzeltme PR'ı bir issue'ya bağlanır; issue kapanmadan PR merge edilemez.

### 10.3 Tutarsızlık Düzeltme Betikleri

| Betik | İşlev |
|:------|:------|
| `scripts/check-all.sh` | Tüm tutarsızlık kontrollerini çalıştırır (15 tür). |
| `scripts/fix-inconsistency.sh` | Belirli bir tutarsızlığı düzeltir ve PR açar. |
| `scripts/sync-version.sh` | Sürüm numarasını `VERSION`'dan tüm dosyalara yayar. |
| `scripts/check-package-name.sh` | Paket adı tutarlılığını doğrular. |
| `scripts/check-fork-md.sh` | FORK.md'yi gerçek commit/kod durumuyla senkronlar. |
| `scripts/check-dependency-drift.sh` | Bağımlılık sürüm çakışmalarını bulur. |
| `scripts/fix-strings.sh` | Eksik çeviri anahtarlarını listeler ve boş şablon ekler. |
| `scripts/health-report.sh` | Haftalık sağlık raporunu üretir. |

---

# 🤖 GENEL OTOMASYON KURALLARI (TÜM DOSYALAR İÇİN)

1. **KURAL G.1 — Otomatik Güncelleme**: Hiçbir doküman manuel güncellenmez; `scripts/sync-all.sh` gece cron'unda çalışır, türetilmiş dosyaları (NOTICE, CHANGELOG, llms.txt, sbom, licenses) yeniler, değişiklik varsa otomatik PR açar.
2. **KURAL G.2 — Otomatik Takip**: `scripts/track-staleness.sh` her dosyanın son güncelleme tarihini izler; 90 günden eski = "stale" işaretlenir, issue açılır.
3. **KURAL G.3 — Otomatik Kontrol**: Her PR'da `scripts/check-all.sh` tüm doğrulamaları çalıştırır; herhangi biri başarısızsa merge bloke.
4. **KURAL G.4 — Otomatik Test**: `scripts/test-all.sh` tüm doğrulama betiklerini izole ortamda çalıştırır; doküman komutları gerçekten çalıştırılır.
5. **KURAL G.5 — Otomatik Raporlama**: Haftalık `docs-health.yml` workflow'u tüm dosyaların durumunu raporlar; sağlık skoru < %90 = uyarı.
6. **KURAL G.6 — Tek Kaynak İlkesi**: Her bilgi tek yerde; türetilmiş dosyalar (`NOTICE`, `sbom`, `llms.txt`, `CHANGELOG`) asla elle düzenlenmez.
7. **KURAL G.7 — Değişmezlik**: `docs/decisions/ADR-*.md` ve `CHANGELOG.md` geçmiş kayıtları değiştirilemez; yalnızca ekleme (`scripts/check-immutable.sh`).
8. **KURAL G.8 — Ajan Uyumu**: Her yeni dosya eklendiğinde `AGENTS.md`'ye "bu dosya şu rol tarafından okunur" satırı otomatik eklenir (`scripts/update-agents-map.sh`).
9. **KURAL G.9 — Tutarsızlık Sıfır Tolerans**: Kritik tutarsızlıklar (#1, #2, #3, #7, #15) tespit edilirse merge bloke.
10. **KURAL G.10 — Betik Güvenliği**: Tüm `scripts/*.sh` dosyaları `shellcheck` ile denetlenir; hata = bloke.

---

# ✅ ÖZET: KURAL KONTROL LİSTESİ

- [ ] Her dosyanın bir sahip betiği (`scripts/check-*.sh` veya `scripts/sync-*.sh`) var mı?
- [ ] Her dosya CI'da otomatik doğrulanıyor mu?
- [ ] Türetilmiş dosyalar elle düzenlenmiyor mu?
- [ ] 90 günden eski dosya "stale" olarak işaretleniyor mu?
- [ ] `AGENTS.md` 200 satırı geçmiyor mu?
- [ ] `.aiignore` gece otomatik güncelleniyor mu?
- [ ] ADR ve CHANGELOG değişmez mi?
- [ ] Her PR'da `check-all.sh` + `test-all.sh` çalışıyor mu?
- [ ] Sağlık skoru haftalık raporlanıyor mu?
- [ ] 15 tutarsızlık türü otomatik taranıyor mu?
- [ ] Kritik tutarsızlıklar (#1, #2, #3, #7, #15) merge'ü bloke ediyor mu?

---

# 📌 KAPANIŞ KURALI

> Bu katalogdaki bir dosya veya kural eksikse, CI **"eksik kural"** olarak işaretler ve PR'ı bloke eder. Katalog, deponun **tek doğruluk kaynağıdır**. Her yeni dosya eklendiğinde önce bu kataloğa kaydedilir, sonra koda eklenir.
>
> **Sıra**: Katalog → Betik → Otomasyon → Kod. Ters sıra kabul edilmez.

---

**SON GÜNCELLEME**: 2026-12-12
**SONRAKİ DENETİM**: Haftalık otomatik (`docs-health.yml`)
**SÜRÜM SAHİBİ**: Depo yöneticisi