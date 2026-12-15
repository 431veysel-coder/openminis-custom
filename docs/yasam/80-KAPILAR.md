<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Kapılar — depoyu ne koruyor

Tek kayıt noktası: `scripts/ozel/kapi.py` (`GATES`). Her satır bir kapı: betik, zorunlu mu, neyi yakalıyor.

| Kapı | Tür | Betik | Kendini sına | Yakaladığı sınıf |
|---|---|---|---|---|
| `cift-tanim` | zorunlu | `cift-tanim.py` | yok | cift-tanim.py — `scripts/` içinde aynı adlı fonksiyon iki kez tanımlı mı? |
| `devir` | uyarı | `—` | yok | — |
| `yapilacaklar` | uyarı | `yapilacaklar.py` | yok | yapilacaklar.py — plan dosyası bayat mı? |
| `varlik-parite` | zorunlu | `varlik-parite.py` | yok | varlik-parite.py — iOS ve Android'in PAYLAŞTIĞI varlıklar aynı mı? |
| `olu-kod-sina` | zorunlu | `olu-kod.py` | var | Ölü kod denetimi — tanımlı ama **üretimde hiç çağrılmayan** fonksiyonlar. |
| `korpus` | zorunlu | `risk-corpus.py` | yok | [37096] Risk kural tablosunun hızlı aynası — JVM olmadan davranış kontrolü. |
| `yapisal` | zorunlu | `kotlin-denetim.py` | yok | [37096] Kotlin kaynak denetimi — derleyici olmadan yakalanabilenler. |
| `ceviri` | zorunlu | `ceviri-denetim.py` | yok | [37099] Ceviri kapisi — "her metin iki dilde" kuralini olcen arac. |
| `apk-butce` | zorunlu | `apk-butce.py` | var | [2026-12-04] APK boyut denetimi — **artefaktı** ölçer. |
| `hata-alani` | zorunlu | `hata-alani.py` | var | Derleme hatasını ALANA bağla — "hangi özellik kırdı" sorusuna cevap. |
| `harita` | zorunlu | `harita.py` | yok | [37099] Harita üreteci — belgeleri **elle değil, kaynaktan** üretir. |
| `atlas` | zorunlu | `atlas.py` | var | atlas.py — "bunu nereden okuyayım" sorusunun kaynaktan üretilen cevabı. |
| `yasam` | zorunlu | `yasam.py` | var | yasam.py — depo hakkında "her zaman güncel" sayfaların üreteci. |
| `build-iddia` | zorunlu | `build-iddia.py` | var | build-iddia.py — BUILDING.md'deki sürüm tablosu gerçekten gerçek mi? |
| `belge-gecikme` | zorunlu | `belge-gecikme.py` | var | belge-gecikme.py — "belge bayat mı" değil, "belge **geç kaldı** mı"? |
| `katalog` | zorunlu | `katalog-denetim.py` | var | katalog-denetim.py — cihaz kataloğu ile gerçek ekran ağacı aynı şeyi mi söylüyor |
| `org-kapsam` | zorunlu | `org-kapsam.py` | var | [2026-12-14] **org-kapsam kapısı** — kurum şeması kaynakla uyuşuyor mu? |
| `repo-sema` | zorunlu | `repo-sema.py` | var | [2026-12-14] **Repo şeması üreteci.** |
| `org-sema` | zorunlu | `org-sema.py` | var | [2026-12-14] **Kurum şeması üreteci** — `OrgSchema.kt` + `OrgRoster.kt` → HTML. |
| `cakisma` | zorunlu | `cakisma.py` | var | [2026-12-14] **Çakışma ve bağsızlık denetimi** — "aynı şeyi iki dosya mı yapıyor |
| `kadro-detay` | zorunlu | `kadro-detay.py` | var | [2026-12-15] **Kadro detay raporu** — her ekip, her üye, her araç, her ilişki. |
| `model-semasi` | zorunlu | `model-semasi.py` | var | [2026-12-15] **Model kullanım şeması** — hangi model, hangi hesapta, hangi üyede |
| `kaynak-aile` | zorunlu | `aile.py` | var | [2026-12-14] **Aile mimarisi — her kavramın bir evi, ailelerin akrabaları var.** |
| `rol-kapsam` | zorunlu | `rol-kapsam.py` | var | rol-kapsam.py — şablon yuvaları gerçek role ve gerçek kemere çıkıyor mu? |
| `anayasa-kapsam` | zorunlu | `anayasa-kapsam.py` | var | anayasa-kapsam.py — anayasa kadrosu gerçekten çalıştırılabilir mi? |
| `yetim-kapi` | uyarı | `yetim-kapi.py` | var | yetim-kapi.py — kayıtlı ama CI'da hiç koşmayan kapı var mı? |
| `bagimlilik-kaymasi` | zorunlu | `bagimlilik-kaymasi.py` | var | bagimlilik-kaymasi.py — sürümler sabit mi, iki modülde çakışıyor mu? |
| `nerede-yasar` | uyarı | `nerede-yasar.py` | var | nerede-yasar.py — her yeteneğin **yaşam yeri** ve eksik katmanları. |
| `uydurma` | uyarı | `uydurma-denetim.py` | var | uydurma-denetim.py — uydurma sınıfını yakalar. |
| `surum-iddia` | zorunlu | `surum-iddia.py` | var | surum-iddia.py — README/FORK "mevcut sürüm" satırı gerçekten mevcut mu? |
| `harf-cakismasi` | zorunlu | `harf-cakismasi.py` | var | harf-cakismasi.py — yalnız büyük/küçük harfte farklı iki yol var mı? |
| `entegrasyon` | zorunlu | `—` | yok | — |
| `denetim` | zorunlu | `—` | yok | — |
| `etiket` | uyarı | `tag-denetim.py` | yok | [37096] Yayın etiketi denetimi — "bu etiket gerçekten o sürümü mü gösteriyor? |
| `kotlin` | zorunlu | `kotlin-hizli.py` | yok | Kotlin hızlı denetimi — derleme olmadan yakalanabilecek hatalar. |
| `oda-sozlesmesi` | zorunlu | `kural_oda_sozlesmesi.py` | yok | Oda sözleşmesi (37131). |
| `durum` | zorunlu | `durum.py` | var | Durum defteri — sohbet özeti yerine MAKİNEDEN türetilen durum. |
| `olu-kod` | uyarı | `olu-kod.py` | var | Ölü kod denetimi — tanımlı ama **üretimde hiç çağrılmayan** fonksiyonlar. |
| `test-kalite` | uyarı | `test-kalite.py` | var | Test kalitesi denetimi — "her zaman yeşil" test sınıfı. |
| `serpinti` | uyarı | `serpinti.py` | var | serpinti.py — ajan serpintisi (agent distraction) tarayıcısı. |
| `xml` | zorunlu | `xml-kapi.py` | yok | [2026-12-06 · g90] **xml-kapi** — dizeler dosyaları gerçekten XML mi? |
| `proot-argv` | zorunlu | `proot-argv-denetim.py` | yok | [2026-12-06 · g50] **proot-argv-denetim** — aynı argv dört yere kopyalanmasın. |
| `olu-cekirdek` | zorunlu | `olu-cekirdek.py` | yok | [2026-12-07 · g91] **olu-cekirdek** — hiç bağlanmamış sınıfı yakala. |
| `defter` | zorunlu | `hata-defteri.py` | yok | [H-005] Hata defterinin kendisini denetleyen kapı. |
| `uye` | zorunlu | `uye-denetim.py` | yok | [2026-12-07 · g106] **uye-denetim** — yanlış üye/enum erişimini derlemeden yakal |
| `import` | zorunlu | `import-denetim.py` | var | [2026-12-07 · g105] **import-denetim** — eksik import'u CI'ya gitmeden yakala. |
| `depo` | uyarı | `depo-temizlik.py` | yok | [2026-12-07] **depo-temizlik** — GitHub yayın ve artefakt hacmini ölç, fazlasını |
| `apk-arsiv` | uyarı | `apk-arsiv.py` | yok | [2026-12-07 · g100] **apk-arsiv** — kurulu sürüm + 2 alt sürüm daim durur. |
| `bakim` | zorunlu | `bakim-denetim.py` | var | [2026-12-10 · p8] **bakim** — Bakım Yolu ölü satır taşımaz, kural tüketicisiz ka |
| `kesif` | zorunlu | `kesif-denetim.py` | var | [2026-12-10 · p3] **kesif** — ilk açılış ve "neden çalışmıyor" yolunu ölçer. |
| `yayin-notu` | zorunlu | `yayin-notu.py` | var | [2026-12-10 · p1] **yayin-notu** — yayın notu kullanıcı dili konuşmalı. |
| `yayin` | zorunlu | `yayin-denetim.py` | var | [2026-12-08 · g140] **yayin** — yayın sayfası ile depo sürümü arasındaki farkı ö |
| `is-akisi` | zorunlu | `is-akisi-denetim.py` | var | [2026-12-08 · g151] **is-akisi** — GitHub iş akışlarının güvenlik ve geçerlilik  |
| `derleme-sure` | uyarı | `derleme-saglik.py` | var | [2026-12-08 · g152/g153/g154] **derleme-saglik** — CI süresi, önbellek ve maliye |
| `io` | zorunlu | `io-denetim.py` | var | [2026-12-08 · g155/g156/g157] **io-denetim** — okuma/yazma akışlarının bütçesi. |
| `ayristirma` | zorunlu | `ayristirma-denetim.py` | var | [2026-12-08 · K11] **ayristirma** — her açık görev 7 eksende taranmış mı? |
| `ayristirma-sina` | zorunlu | `ayristirma-denetim.py` | var | [2026-12-08 · K11] **ayristirma** — her açık görev 7 eksende taranmış mı? |
| `sessiz` | uyarı | `sessiz-bozulma.py` | var | [2026-12-08 · g150] **sessiz-bozulma** — haftalık tek sayfa sağlık özeti. |
| `baglam` | zorunlu | `baglam-denetim.py` | var | [2026-12-08 · g158/g159/g160] **baglam-denetim** — bağlam, devir paketi ve hafız |
| `baglam-sina` | zorunlu | `baglam-denetim.py` | var | [2026-12-08 · g158/g159/g160] **baglam-denetim** — bağlam, devir paketi ve hafız |
| `uzanti` | zorunlu | `uzanti-denetim.py` | var | [2026-12-08 · g163] **uzanti** — extension fonksiyonu import eksikliği. |
| `yol` | zorunlu | `yol-denetim.py` | var | [2026-12-08 · g161] **yol** — dosya yolu varsayımlarının sessiz kırılması. |
| `eksen` | zorunlu | `eksen-denetim.py` | var | [2026-12-08 · g162/g164/g165/g166/g167] **eksen** — beş eksenin tek denetimi. |
| `bolge` | zorunlu | `bolge-denetim.py` | var | [2026-12-08 · g170] **bolge** — bölge sahipliği: aynı yere iki iş yazmasın. |
| `kilitli` | uyarı | `kilitli-akis.py` | var | [2026-12-08 · g186] **kilitli** — kilitli bölgede hata çıkınca izlenecek yol. |
| `dokunulmaz` | zorunlu | `dokunulmaz-denetim.py` | var | [2026-12-08 · g171] **dokunulmaz** — sabitlenmiş bölgeye yazma girişimini yakala |
| `degisim` | uyarı | `degisim-denetim.py` | var | [2026-12-08 · g172] **degisim** — içerik özeti: değişmeyeni yeniden işleme. |
| `sorumluluk` | zorunlu | `sorumluluk.py` | var | sorumluluk.py — dosya bütünlüğü kapısı. |
| `sayi` | zorunlu | `plan-uret.py` | yok | [2026-12-06 · g84] **Görev planını DEFTERDEN üret** — tek kaynak. |
| `paket` | zorunlu | `paket-denetim.py` | yok | [2026-12-06 · g86] **paket-denetim** — bölme/paketleme kuralının kapısı. |
| `durum-asset` | zorunlu | `durum-asset.py` | yok | [2026-12-06 · g32] DURUM.json'ı uygulama assets'ine kopyalar. |
| `duyuru` | zorunlu | `announced-tools.py` | yok | [2026-12-06 · g48] İstemde anılan araç şemada var mı? |
| `parite` | zorunlu | `parite.py` | var | Platform paritesi kapısı — Android ↔ iOS aynı kuralı taşıyor mu. |
| `gorunurluk` | zorunlu | `gorunurluk.py` | var | [37117] Görünürlük kapısı — "açık anahtar" ile "kullanıcının gördüğü şey" aynı m |
| `cokme` | zorunlu | `kapi-cokme.py` | var | [H-014 / H-015] Çökme-eğilimli iki deseni yakalar. |
| `cokme-veri` | uyarı | `cokme-topla.py` | var | [2026-12-08 · g192] **cokme** — cihazdaki gerçek çökmeyi log'a düşür. |
| `iddia` | zorunlu | `iddia-denetim.py` | var | [2026-12-08 · g184] **iddia** — "ölçtüm" dediğim her cümlenin kanıtı çalışıyor m |
| `algoritma` | zorunlu | `algoritma-denetim.py` | var | [2026-12-08 · g177] **algoritma** — sessiz yavaşlama: O(n²), sınırsız döngü, özy |
| `tarama` | uyarı | `tarama-onbellek.py` | var | [2026-12-08 · g180] **tarama** — dosyayı yeniden okuma, özetten karar ver. |
| `kok` | zorunlu | `kok-denetim.py` | var | [2026-12-08 · g176] **kok** — kök tanımı, sahipliği ve "tek kök" kuralı. |
| `iliski` | zorunlu | `iliski-denetim.py` | var | [2026-12-08 · g175] **iliski** — modül grafiği: döngü var mı, yön doğru mu? |
| `risk` | zorunlu | `risk-denetim.py` | var | [2026-12-08 · g173] **risk** — riskli / kırılgan / uyumsuz, tek ailede ayrı bölü |
| `ortak` | zorunlu | `ortak-denetim.py` | var | [2026-12-11 · p21/p22] **ortak** — iki ortak ve üye karşıtlığı gerçekten bağlı m |
| `action-sha` | uyarı | `action-sha.py` | var | [2026-12-08 · g196] **action-sha** — etiketli `uses:` → gerçek SHA40 (API ile). |
| `sabitleyici` | zorunlu | `sabitleyici-denetim.py` | var | [2026-12-08 · g174] **sabitleyici** — tedarikçi gerçekten dondurulmuş mu? |
| `aile` | zorunlu | `aile-denetim.py` | var | [2026-12-08 · g194] **aile** — her ailenin üyeleri, kapısı ve sağlığı tek tablod |
| `baglanti` | uyarı | `baglanti-dene.py` | var | [2026-12-08 · g195] **baglanti-dene** — ağ/API erişimini ölç ve log'a düşür. |
| `log` | zorunlu | `log.py` | var | [2026-12-08 · g190] **log** — tek kaynak, on bir kanal, kırılmaz zincir. |
| `bag` | zorunlu | `bag-denetim.py` | var | [2026-12-08 · g187] **bag** — defter ↔ DURUM ↔ plan: üçü aynı şeyi mi söylüyor? |
| `karar` | zorunlu | `karar-denetim.py` | var | [2026-12-08 · g179/K12] **karar** — yazılan karar defteri gerçekten dolu mu? |
| `kural` | zorunlu | `kural-denetim.py` | var | [2026-12-08 · g183] **kural** — yazılı kuralın UYGULAYANI var mı? |
| `tip` | zorunlu | `yerel-tip-denetim.py` | var | [2026-12-08 · g189] **tip** — yerel tip denetimi (CI'yı beklemeden). |
| `pano` | uyarı | `durum-panosu.py` | var | [2026-12-08 · g181/g182] **pano** — renk kodlu tek sayfa: sorunlar aramadan geli |
| `istisna` | zorunlu | `istisna-denetim.py` | var | [2026-12-08 · g185] **istisna** — her yazılı istisna gerçek mi, test edilmiş mi? |

> **94 kapı · 74 zorunlu · 20 uyarı seviyesi.** Uyarı kapısı kırmızı yansa da push'u durdurmaz; yeni ihlali bildirir.
