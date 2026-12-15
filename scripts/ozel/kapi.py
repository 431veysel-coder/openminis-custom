# allow-touch: 2026-12-11
# NEDEN: 'ortak' kapısını kaydetmek — tek satır, davranış değişmiyor.
# DAYANAK: kilit kaydının kendi metni "kayıt tek satırdır ve bu satır izinlidir" diyor; g196'da aynı akış kullanıldı.
# DOĞRULAMA: DENETLENEBİLİR: `python3 scripts/ozel/kapi.py ortak` → 1/1 geçti; kapı kendini 4 senaryoyla sınar.
# SINIR: yalnız GATE kaydına 1 giriş + bu 4 satır; başka hiçbir satır.
#!/usr/bin/env python3
"""

# allow-touch: 2026-12-08 · g170-g172
# NEDEN: bu turda 6 yeni kapı kaydı eklendi (bolge, dokunulmaz, degisim, uzanti,
#   yol, eksen). Tek kayıt noktası bu dosyadır; her yeni kapı buraya 1 satır yazar.
# DAYANAK: her tur `tur.py tamam` ile commit edildi; CI koşuları YEŞİL
#   (48140643177 · 48214027507 · 48525092725 · 48636487791).
# DOĞRULAMA: 46 → 52 → 60 → 69 → 71 → 72 kapı; bakim kapısı 4/4 senaryo.
#   g186 (kilitli-akis) ve g196 (action-sha) kayıtları: ikisi de --kendini-sina
#   4/4 senaryo geçiyor.
# SINIR: yalnız KAYIT SATIRI eklemeyi kapsar. Mevcut bir kapının eşiğini/kuralını
#   değiştirmek YENİ bir istisna yazmayı gerektirir.

[37099] Yerel kapı koşucusu — CI'ya gitmeden hepsini koş, saniyeler içinde.

NEDEN VAR
    Bugün üç tur CI harcandı ve ikisi **yerelde yakalanabilirdi**:
      · harita deterministik değildi (yerelde yeşil, CI'da kırmızı)
      · `ThinkingTranslator` iki sınıfı import etmiyordu (audit yakalar)
    Her tur ~4 dakika + log indirme + artefakt indirme demekti. Sıralı
    koşulduğunda bu sekiz kapı ~9 saniye; paralel koşulunca ~4.

    Yani bu betiğin işi hız değil **tur sayısını azaltmak**: bir kez koş, hepsi
    yeşilse push et. Kırmızıysa hangisi olduğunu adıyla ve çıktısıyla söyler.

NEDEN PARALEL
    Kapılar birbirinden bağımsız (biri Kotlin okur, biri XML, biri git).
    Sıralı koşmak, en yavaş olanı beklemek demek. `ThreadPoolExecutor` yeterli:
    hepsi alt süreç, GIL sorun değil.

KULLANIM
    python3 scripts/ozel/kapi.py              # hepsi, paralel
    python3 scripts/ozel/kapi.py --seri       # sırayla (hata ayıklarken)
    python3 scripts/ozel/kapi.py -v           # başarılıların da çıktısı
    python3 scripts/ozel/kapi.py korpus harita        # yalnız seçilenler

ÇIKIŞ KODU
    0 hepsi geçti · 1 en az bir kapı kırmızı
"""

from __future__ import annotations

import argparse
import subprocess
import json
import os
import sys
import time
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]

# ad -> (komut, zorunlu mu)
#  "zorunlu" False ise kırmızı olsa da genel sonucu düşürmez (uyarı kapısı).
GATES: dict[str, tuple[list[str], bool]] = {
    # [H-026 · 2026-12-02] Aynı adlı fonksiyon iki kez tanımlıysa Python
    # ikincisini kullanır ve birincisi SESSİZCE ölür. `kotlin-hizli.py`'de
    # `check_named_args` iki kez tanımlıydı (ikisi de boş stub) + 6 yardımcı
    # iki kopyaydı. Kapıyı denetleyen kapı yoktu.
    "cift-tanim": ([sys.executable, "scripts/ozel/cift-tanim.py"], True),
    # [H-030] Bağlam devri tazeliği. Sohbet sıkıştırıldı çünkü devir
    # ÇALIŞMADI: state.json `.68`'de kalmışken gerçek `.70`'ti ve `denetle`
    # "temiz" diyordu. Uyarı seviyesinde — çünkü her commit'te bağlam
    # kaçınılmaz olarak bir adım bayatlar; kırmızı yapmak kapıyı susturur.
    # Yol yoksa (CI / başka makine) sessizce atlanır.
    "devir": ([sys.executable, "/var/minis/shared/araclar/devret.py", "denetle"], False),
    # [H-033] Plan dosyası 30 sürüm geride kaldı ve kimse fark etmedi.
    # "Ne yapılacak" diye açan yanlış cevap alıyordu.
    "yapilacaklar": ([sys.executable, "scripts/ozel/yapilacaklar.py"], False),
    # [P1-4] iOS/Android ortak varlıkları sapabilir: 20 MB iki kopya, biri
    # güncellenmezse iki platform farklı model listesi gösterir.
    "varlik-parite": ([sys.executable, "scripts/ozel/varlik-parite.py"], True),
    # [H-036] Yorum silici gerçek kodu yiyordu (337 → 239). Bu sınav, aynı
    # sınıfın geri gelmesini engeller: dizge içindeki `/*`, satır yorumu
    # içindeki `/*`, iç içe blok yorumu, satır sayısı sadakati.
    "olu-kod-sina": ([sys.executable, "scripts/ozel/olu-kod.py", "--kendini-sina"], True),
    "korpus": ([sys.executable, "scripts/ozel/risk-corpus.py", "--fail-on-mismatch"], True),
    "yapisal": ([sys.executable, "scripts/ozel/kotlin-denetim.py", "--no-warn"], True),
    "ceviri": ([sys.executable, "scripts/ozel/ceviri-denetim.py", "--fail-on-new"], True),
    # [2026-12-04] Artık APK verilmediğinde kaynak ağacını bilgi olarak tarar
    # (build sırasında üretilen dosyalar orada görünmez). Gerçek ölçüm CI'da,
    # `--apk` ile üretilen artefakt üzerinde. Kendini-sına: 5 kasıtlı vaka.
    "apk-butce": ([sys.executable, "scripts/ozel/apk-butce.py", "--kendini-sina"], True),
    # [2026-12-05] Sınıflandırıcı raporu güvenilir olmalı: kendi sınavını
    # geçmeyen bir teşhis aracı, yanlış alana yönlendirir (en pahalı hata).
    "hata-alani": ([sys.executable, "scripts/ozel/hata-alani.py", "--kendini-sina"], True),
    "harita": ([sys.executable, "scripts/ozel/harita.py", "--check", "--quiet"], True),
    # [2026-12-12] Kullanıcı: "insanlar ve yapay zekâlar projeyi inceledikleri
    # zaman her şey için dosyaları olmalı". docs/atlas/ ayar, araç, şablon,
    # bağlantı ve özellik→fayda haritalarını KAYNAKTAN üretir. Burada yalnız
    # tazelik denetlenir: üreteç ile disk ayrışırsa harita yalan söylüyor demektir.
    "atlas": ([sys.executable, "scripts/ozel/atlas.py", "--check", "--quiet"], True),
    # [2026-12-12] "Her sey guncel kalmali": yasam sayfalari (surum, degisiklik,
    # bagimlilik, sema, mimari, yenilik, istek, kapi, acik is, saglik, karar, hata)
    # kaynaktan uretilir; uretec != disk ise harita yalan soyluyor demektir.
    "yasam": ([sys.executable, "scripts/ozel/yasam.py", "--check", "--quiet"], True),
    # [2026-12-12] Donmus sayi yazan belge, o sayiyi OKUYAN bir adim getirir.
    # BUILDING.md'nin 7 surum iddiasi gradle dosyalarindan okunur.
    "build-iddia": ([sys.executable, "scripts/ozel/build-iddia.py"], True),
    # [2026-12-12] Gecikme: belgenin anlattigi kaynak 12+ commit degisti, belge
    # degismedi. Shallow clone'da OLÇULMEDI der (sessiz yesil yanmaz); tam kosu
    # haftalik docs-health.yml'de (fetch-depth: 0).
    "belge-gecikme": ([sys.executable, "scripts/ozel/belge-gecikme.py"], True),
    # [2026-12-12] Cihaz kataloğu "tek doğruluk kaynağı" iddiasıyla geldi; koda
    # karşı ölçüldü: 85 kuralın 15'i VAR, 36'sı KISMI, 28'i YOK. Belge kural
    # olarak değil ENVANTER olarak kaynak olabilir. Kapı iki yönü de tutar:
    # kayıt dışı ekran (kod→katalog) ve hayalet bölüm (katalog→kod).
    "katalog": ([sys.executable, "scripts/ozel/katalog-denetim.py"], True),
    # [2026-12-14] Kurum şeması kaynakla uyuşuyor mu: çift tanım, konum
    # çakışması, bağ bütünlüğü, rol kaybı. Kapı körse (az düğüm) kırmızı yanar —
    # "hiçbir şey görmedim" ile "her şey yolunda" aynı renk olmamalı.
    "org-kapsam": ([sys.executable, "scripts/ozel/org-kapsam.py"], True),
    # [2026-12-14] Repo şeması üreteci + kırık kısa yol denetimi.
    "repo-sema": ([sys.executable, "scripts/ozel/repo-sema.py"], True),
    # [2026-12-14] Kurum şeması ÜRETECİ: OrgSchema + OrgRoster → HTML.
    # Elle yazılan diyagram iki commit sonra yalan söyler; bu yüzden HTML
    # kaynaktan üretilir ve kapı "üreteç = disk" denetimi yapar.
    "org-sema": ([sys.executable, "scripts/ozel/org-sema.py"], True),
    # [2026-12-14] Çakışma: aynı kavramı iki dosya mı tutuyor?
    "cakisma": ([sys.executable, "scripts/ozel/cakisma.py"], True),
    # [2026-12-15] Kadro detay dokümanı — OrgRoster'dan ÜRETİLİR.
    "kadro-detay": ([sys.executable, "scripts/ozel/kadro-detay.py"], True),
    # [2026-12-15] Model dağıtım şeması — koltuk/sıra/paylaştırma tabloları.
    "model-semasi": ([sys.executable, "scripts/ozel/model-semasi.py"], True),
    # [2026-12-14] KAYNAK aileleri: dosya adı sonekinden okunan aile
    # (ariza/kapi/olcum/kayit…). `aile-denetim` ile KARIŞTIRILMAZ: o KAPI
    # ailelerini denetler (log/kırılganlık/bağımlılık…). İki ayrı eksen.
    "kaynak-aile": ([sys.executable, "scripts/ozel/aile.py"], True),
    # [2026-12-12] Team 2.0 paketi 54 rol anahtarı getirdi; bu projede 49'u yoktu.
    # Bilinmeyen rol sessizce "genel" kemere düşer (izin genişler) ve arayüzde
    # ham anahtar görünür. Sınıf yerel derlemede görünmüyor: tip denetimi yok,
    # testler yalnız CI'da. Kapı 66 yuvanın her birini role ve kemere kadar izler.
    "rol-kapsam": ([sys.executable, "scripts/ozel/rol-kapsam.py"], True),
    # [2026-12-12] Anayasa kadrosu: 180 uyeli sirket belgesi koda karsi olculdu,
    # 6 mantik hatasi bulundu (eskalasyon hedefi yok, kural koda ters, 36 dalga,
    # 4 arac yok, 65 uye ciktisini yazamiyor, rol cozulemiyor). Bu kapi
    # AnayasaOrg'u TeamRoles/MemberToolBelt'e karsi dogrular; yedi kural.
    "anayasa-kapsam": ([sys.executable, "scripts/ozel/anayasa-kapsam.py"], True),
    # [2026-12-12] Olculdu: 84 kapi kayitli, bunlarin yalniz 29'u CI'da kosuyor.
    # Yeni eklediklerimizin cogu ZORUNLU isaretli ama hicbir workflow'da yok:
    # depo, olctugunden fazlasini vaat ediyor. Bu kapi farki gorunur kilar.
    # (Kendisi de ilk turda yetim cikacak; olcum araci oldugu icin kabul.)
    "yetim-kapi": ([sys.executable, "scripts/ozel/yetim-kapi.py"], False),
    # [2026-12-12] Bagimlilik surumleri: cakisma (ayni g:a iki surum), dinamik
    # surum (+ / latest / aralik), sabitlenmemis (BOM/katalog). Olcum: 49 beyan,
    # 0 cakisma, 0 dinamik, 7 sabitlenmemis.
    "bagimlilik-kaymasi": ([sys.executable, "scripts/ozel/bagimlilik-kaymasi.py"], True),
    # [2026-12-13] **"Nerede yaşar"** — her yeteneğin kod/ekran/test/kapı/belge
    # katmanlarından hangisine sahip olduğu. Kullanıcının sözü: "her şey kodda
    # olmaz; bazı şeylerin ekrana ihtiyacı var." Ölçülen arıza: `AnayasaOrg`
    # yazıldı ama ekranda yoktu, `TeamAgentBridge` yazıldı ama çağrılmıyordu.
    # `--check` eksik katman bulursa kırmızı.
    "nerede-yasar": ([sys.executable, "scripts/ozel/nerede-yasar.py", "--check"], False),
    # [2026-12-13] **UYDURMA YASAK** — kullanıcının kesin kuralı. Bu turda iki kez
    # uydurdum ve ikisini de kullanıcı yakaladı: olmayan `budgetMs` kavramı ve
    # PENDING/0 ile doldurulmus sahte karne. Sınıflar: sahte-karne, uydurma-butce
    # (KIRMIZI) + getOrDefault(0) envanteri (uyarı).
    "uydurma": ([sys.executable, "scripts/ozel/uydurma-denetim.py"], False),
    # [2026-12-12] Depo kataloğunun #1 tutarsızlığı ("sürüm uyumsuzluğu") ölçüldü
    # ve doğrulandı, ama VERSION dosyasında değil ön kapıda: README `1.15-ozel.7`
    # (37007), FORK `1.15-ozel.17` (37098), gerçek `.206` (37286). Iki ay
    # boyunca kimse fark etmedi: bu satırları OKUYAN bir adım yoktu.
    "surum-iddia": ([sys.executable, "scripts/ozel/surum-iddia.py"], True),
    # [2026-12-12] Olculdu: .github/PULL_REQUEST_TEMPLATE.md (bu catalin sablonu,
    # PR kabul eder) ile .github/pull_request_template.md (upstream'in "PR kabul
    # etmiyoruz" sablonu) AYNI yolun iki harf bicimiydi. Harf duyarsiz dosya
    # sisteminde biri sessizce kaybolur; CONTRIBUTING "PR kabul ediyoruz" derken
    # gelen kisi "kabul etmiyoruz" okuyabiliyordu. Upstream sablonu silindi.
    "harf-cakismasi": ([sys.executable, "scripts/ozel/harf-cakismasi.py"], True),
    "entegrasyon": ([sys.executable, "scripts/integration_audit.py"], True),
    "denetim": ([sys.executable, "scripts/audit/audit_all.py"], True),
    "etiket": ([sys.executable, "scripts/ozel/tag-denetim.py"], False),
    # [37099e · §7.2] Derlemesiz doğrulama: bu cihazda gradle yok, derleme
    # hataları yalnız CI'da çıkıyordu. Yalnız kesin kurallar (yabancı harf,
    # kullanılmayan import); yanlış-pozitif üreten denetimler bilgi olarak
    # basılır, kapıyı kırmızı yapmaz.
    "kotlin": ([sys.executable, "scripts/ozel/kotlin-hizli.py"], True),
    # [37131] Oda sozlesmesi: her CouncilEvent en az bir odaya bagli olmali.
    # `.22`'de bir oda bos acildi cunku veri uretiliyor ama tuketilmiyordu.
    "oda-sozlesmesi": ([sys.executable, "scripts/ozel/kural_oda_sozlesmesi.py"], True),
    # [2026-12-05] Durum defteri: sohbet özeti yerine kaynaktan üretilen devir
    # belgesi. Kapı, defterin KENDİSİNİ denetler: kanıtsız "bitti", sonuçsuz
    # "kontrol", kaynaksız "ölçüm" kırmızıdır. Defter yalan söylüyorsa devralan
    # ajan da söyler — ve bu, özetin çökme biçiminden daha sinsi.
    "durum": ([sys.executable, "scripts/ozel/durum.py", "--check"], True),
    # [37099l] Ölü kod: yalnız **bu commit'te eklenen** fonksiyonlara bakar ve
    # yalnız bilgi verir (zorunlu değil). Tüm ağaçta 250 devralınmış kayıt var;
    # hepsini kırmızı yapmak kapıyı susturur. Amaç: "yazdım, bağlamadım"
    # sınıfını (brief(), needsCapture) tur içinde görmek.
    "olu-kod": ([sys.executable, "scripts/ozel/olu-kod.py", "--sadece-yeni"], False),
    # [2026-11-29] Test kalitesi: 6 821 @Test içinde "her zaman yeşil" test
    # sınıfı (iddiasız gövde). Uyarı kapısı: mevcut 2 tanılama testi bilinerek
    # uyarı seviyesinde bırakıldı, yeni ihlal çıkarsa bildirir.
    "test-kalite": ([sys.executable, "scripts/ozel/test-kalite.py"], False),
    # Ajan serpintisi: yorum izleri ucu kovaya ayrilir (OLU/SAHIPSIZ/DIS) ve
    # "hala var" diyen eski yorumlar HAYALET isaretlenir. 2026-12-06: 8 sahipsiz
    # iz kayda baglandi, SAHIPSIZ 0 oldu; yeni sahipsiz iz artik kirmizi.
    # (Bu yorum bilerek etiketsiz: etiketli bir aciklama, kendini iz sayiyordu.)
    "serpinti": ([sys.executable, "scripts/ozel/serpinti.py"], False),
    # [g84 · 2026-12-06] Defter ile gorev sirasi AYNI sayiyi vermeli.
    # Olculen uyusmazlik: defter 36, cip 31 — planda alti cift sessizce
    # birlestirilmis, deftere yazilmamis. Kullanici yakaladi.
    # [g90 · 2026-12-06] Dize dosyalari GERCEKTEN XML mi. .153'te '<' kacisi
    # yuzunden 5 dk compile yandi; 'ceviri' kapisi anahtar sayiyor, ayristirmiyor.
    "xml": ([sys.executable, "scripts/ozel/xml-kapi.py"], True),
    # [g50 · 2026-12-06] proot argv tek kurucudan: kopya = eksik bayrak riski.
    "proot-argv": ([sys.executable, "scripts/ozel/proot-argv-denetim.py"], True),
    # [g91 · 2026-12-07] Olu cekirdek: yazilan ama HIC baglanmamis tip = R8 atar.
    # Iki kez olculdu (.143/.146 ayni bayt; 13 cekirdekten 7'si olu).
    "olu-cekirdek": ([sys.executable, "scripts/ozel/olu-cekirdek.py"], True),
    # [2026-12-07] Hata defteri YERELDE denetlenmiyordu → .163'te CI'da kırmızı
    # oldu: H-039 'Kural' alanı yoktu ve kayıt sayı sırasında değildi. Oysa
    # belge bu depoda her turda okunuyor; biçimi yerelde ölçülmeli.
    "defter": ([sys.executable, "scripts/ozel/hata-defteri.py"], True),
    # [g106 · 2026-12-07] Yanlis uye/enum erisimi (Role.TOOL sinifi). Derleme
    # gerektirmez; bu turda 5 kirmizinin 4'u bu sinifti. Kendini sinadi:
    # uydurma ThinkingLevel.NOT_A_REAL_LEVEL yakalandi, kaldirilinca yesil.
    "uye": ([sys.executable, "scripts/ozel/uye-denetim.py"], True),
    # [g105 · 2026-12-07] Eksik import = CI'nin 1 numarali kirmizi sebebi
    # ("unresolved reference"). Derleme gerekmez: ad bir yerde tanimli mi?
    # Kendini sinadi: import edilmemis TeamMember + uydurma MadeUpResolver yakalandi.
    "import": ([sys.executable, "scripts/ozel/import-denetim.py"], True),
    # [g100 · 2026-12-07] GitHub yayin/artefakt hacmi. Olculdu: 102 yayin
    # 4,66 GB + 1400 artefakt 6,9 GB. Simdi son 10 yayin + 0 artefakt.
    "depo": ([sys.executable, "scripts/ozel/depo-temizlik.py", "--keep", "10"], False),
    # [g100 · 2026-12-07] Arsiv kurali: kurulu surum + 2 alt surum. Olculdu:
    # arsivde .95/.97/.98 vardi, cihazda .161 kuruluydu — kurulu surumun
    # kopyasi YOKTU.
    "apk-arsiv": ([sys.executable, "scripts/ozel/apk-arsiv.py"], False),
    # [2026-12-08 · g140] Yayın sayfası depodan 14 sürüm geride kaldı ve bunu
    # hiçbir adım söylemedi. Bu kapı sapmayı ölçer; önbellek yoksa "ölçülmedi"
    # der (uydurmaz). Tazeleme: yayin-denetim.py --refresh
    # [g140] BLOKLAYICI. Ölçülen arıza: yayın sayfası 14 sürüm geride kaldı ve
    # kimse görmedi. Uyarı olsaydı yine görülmezdi; sapma tavanı (2) bir karardır,
    # uyarı değil. Sapmayı kapatmanın tek yolu yayınlamak — ya da sürümü düşürmek.
    # [2026-12-10 · p1] Yayın notu KULLANICI dili konuşmalı. Jargon yasak +
    # ardışık altyapı bütçesi (uydurmaya değil, görünür işe zorlar).
    # [2026-12-10 · p3] İlk açılış + "neden çalışmıyor": .22 sınıfı (blockerHint
    # tüketicisi yok) ve providerReady sabit geçişini yakalar.
    # [p8] Bakım yolu: ölü satır (tanımsız rota) ve tüketicisiz kural (.22) yakalar.
    "bakim": ([sys.executable, "scripts/ozel/bakim-denetim.py"], True),
    "kesif": ([sys.executable, "scripts/ozel/kesif-denetim.py"], True),
    "yayin-notu": ([sys.executable, "scripts/ozel/yayin-notu.py"], True),
    "yayin": ([sys.executable, "scripts/ozel/yayin-denetim.py"], True),
    # [g151] İş akışı güvenliği: bozuk YAML sessizce hiç koşmaz; sabitlenmemiş
    # action, APK yayınlayan kodu değiştirilebilir yapar.
    "is-akisi": ([sys.executable, "scripts/ozel/is-akisi-denetim.py"], True),
    # [g152] Derleme süresi baseline'a göre %25'ten fazla büyürse kırmızı.
    "derleme-sure": ([sys.executable, "scripts/ozel/derleme-saglik.py", "--sure", "20"], False),
    # [g155] Okuma/yazma bütçesi: /var/minis şişmesi ve bozuk JSON.
    "io": ([sys.executable, "scripts/ozel/io-denetim.py"], True),
    # [K11] Her açık görev 15 eksende taranmış mı (7 çekirdek + tetiklenen 8).
    "ayristirma": ([sys.executable, "scripts/ozel/ayristirma-denetim.py"], True),
    "ayristirma-sina": ([sys.executable, "scripts/ozel/ayristirma-denetim.py",
                        "--kendini-sina"], True),
    # [g150] Tek sayfa sağlık özeti — rapor işi, hiçbir kapıyı bloke etmez.
    "sessiz": ([sys.executable, "scripts/ozel/sessiz-bozulma.py"], False),
    # [g158/g159/g160] Bağlam bütçesi, devir paketi bütünlüğü, hafızada sır.
    # GLOBAL <=120 satır kuralı yazılıydı ama okuyan adım YOKTU (K2).
    "baglam": ([sys.executable, "scripts/ozel/baglam-denetim.py"], True),
    "baglam-sina": ([sys.executable, "scripts/ozel/baglam-denetim.py",
                     "--kendini-sina"], True),
    # [g163] Extension fonksiyonu import eksikliği. CI .182'de 'Unresolved
    # reference launch' ile kırmızı yaktı; import/uye/kotlin kapılarının HİÇBİRİ
    # görmedi (H-029'un en pahalı biçimi).
    "uzanti": ([sys.executable, "scripts/ozel/uzanti-denetim.py"], True),
    # [g161] Sert `parents[N]`, korumasız `relative_to` — ikisi de bugün
    # sessizce yanlış cevap verdi.
    "yol": ([sys.executable, "scripts/ozel/yol-denetim.py"], True),
    # [g162/g164/g165/g166/g167] beş eksen: parametre, dürüstlük, uyum,
    # yetenek, MCP.
    "eksen": ([sys.executable, "scripts/ozel/eksen-denetim.py"], True),
    # [g171] Sabitlenmiş bölgeye yazma → KIRMIZI. Kullanıcı kararı: "belli
    # başlı bölümleri sabitleyelim, yeni işi yanına açalım".
    "bolge": ([sys.executable, "scripts/ozel/bolge-denetim.py"], True),
    # [g186] Kilitli bölgede hata çıkınca AKIŞ: teşhis → iskelet → doğrula.
    "kilitli": ([sys.executable, "scripts/ozel/kilitli-akis.py"], False),
    "dokunulmaz": ([sys.executable, "scripts/ozel/dokunulmaz-denetim.py", "--git"], True),
    # [g172] Değişim oranı — KAPI DEĞİL, uyarı: değişmemek hata değil.
    # Bu turda 2 055 dosya okundu ve %0'ı değişmişti: pahalı iş boşa gitti.
    "degisim": ([sys.executable, "scripts/ozel/degisim-denetim.py", "--denetle"], False),
    # [g71 · 2026-12-06] Ceviri KAPSAMI (yalniz anahtar varligi degil):
    # tr >= %85, de/es/fr >= %55. Dusus kirmizi, yukseltme ayri is.
    "ceviri-kapsam": (
        [sys.executable, "scripts/ozel/ceviri-kapsam.py", "--min-tr", "85", "--min-other", "55"],
        True,
    ),
    # [g49 · 2026-12-06] Mimari circir: yeni dosya <=800 satir, baseline kuculur.
    # [2026-12-12] **`mimari-cirici` KALDIRILDI** (kullanıcı kararı). Satır
    # sayısını ölçüyordu ve o vekil zarar veriyordu: satırı düşürmenin en kolay
    # yolu yorum silmek — yani "başka yeri kırma"yı önleyen bilgiyi yok etmek.
    # Yerine gelen ölçü: büyüme serbest, **ikinci sorumluluk** ve **yorum kaybı**
    # kırmızı. Envanter: docs/ozel/bilesenler.json.
    # Geri almak istenirse: `"mimari": ([sys.executable, "scripts/ozel/mimari-cirici.py"], True),`
    "sorumluluk": ([sys.executable, "scripts/ozel/sorumluluk.py"], True),
    "sayi": ([sys.executable, "scripts/ozel/plan-uret.py", "--check"], True),
    # [g86 · 2026-12-06] Bolme/paketleme kurali P1-P7: sahipsiz is, kapasite,
    # denge, essiz kimlik. Kural belgesi: docs/ozel/YONLENDIRME-VE-PAKETLEME.md
    "paket": ([sys.executable, "scripts/ozel/paket-denetim.py"], True),
    # [g32 · 2026-12-06] DURUM.json assets'e kopyalanmis mi (ekran oradan okur).
    "durum-asset": ([sys.executable, "scripts/ozel/durum-asset.py"], True),
    # [g48 · 2026-12-06] Istemde anilan arac semada olmali (ve tersi).
    # Olculen sinif: `plan` araci semadaydi ama istemde adi gecmiyordu -> model
    # hic cagirmadi. Adi: "arac var, haber yok = ozellik yok".
    "duyuru": ([sys.executable, "scripts/ozel/announced-tools.py"], True),
    # [2026-11-30] Platform paritesi: aynı kural sabiti iki kod tabanında
    # (1 733 Kotlin / 1 040 Swift) aynı değeri taşımalı. Zorunlu: sapma
    # fark edilmeden cihaza gidiyordu.
    "parite": ([sys.executable, "scripts/ozel/parite.py"], True),
    # [37117] Görünürlük: "anahtar açık" ile "kullanıcı görüyor" aynı şey mi?
    # Aynı sınıf dört kez tekrar etti (STATION, sağlık, sanal ekran, sağlık
    # yeniden). `integration_audit` "BAĞLI" derken doğruyu söylüyordu; eksik
    # olan ikinci soruydu. ZORUNLU: açık ama arayüzde tüketicisi olmayan
    # anahtar kırmızıdır (taban daralır, genişlemez).
    "gorunurluk": ([sys.executable, "scripts/ozel/gorunurluk.py"], True),
    # [H-014/H-015] Çökme-eğilimli iki desen: bağlamsız `glGetString` (SIGSEGV,
    # `runCatching` yakalayamaz) ve servis yolundan okunan `lateinit` alan.
    # İkisi de `.55`'te derleyiciden ve testten geçti, cihazda patladı.
    "cokme": ([sys.executable, "scripts/ozel/kapi-cokme.py"], True),
    # [g181/g182] Renk kodlu pano — KIRMIZI/TURUNCU/BEYAZ/YEŞİL.
    # Kullanıcı: "hata oldu, direkt karşımıza düşsün, biz aramayalım".
    # [g189] Yerel tip denetimi — H-029'un ilacı. .kt değişmediyse 0 sn,
    # değiştiyse ~195 sn (CI 282 sn). Taban: yerel-tip-taban.json (BÜYÜYEMEZ).
    # [g183/K12] Karar defteri: her karar 4 alan + tarih + denetlenebilir
    # Doğrulama + Geri alma. Taban: karar-taban.json (BÜYÜYEMEZ).
    # [g187] Defter ↔ DURUM ↔ plan snapshot: aynı olguyu 4 yerde tutuyoruz,
    # hiçbiri diğerini denetlemiyordu. Çürümüş kısıtı da yakalar.
    # [g190-g192] Log ailesi: tek JSONL, 11 kanal, hash zinciri. Bozuk/eksik
    # kanal ya da kırık zincir → kırmızı. Tavan: 2 MB + arşiv.
    # [g192] Çökme toplayıcı: yalnız log'u besler, kapıyı kırmızı yakmaz
    # (erişim yoksa zaten 'ölçülmedi' yazar).
    "cokme-veri": ([sys.executable, "scripts/ozel/cokme-topla.py"], False),
    # [g194] Aile tablosu: 20 ailenin üyeleri + karar kapısı + sahiplik.
    # Ölçüldü: 60 kapı vardı, hangisinin hangi aileye ait olduğu YAZILI DEĞİLDİ.
    # [g184] İddia defteri: 'ölçtüm' dediğim her cümlenin kanıtı. Yapı hızlı,
    # --calistir gerçek doğrulama (iddia çürümüşse kırmızı).
    "iddia": ([sys.executable, "scripts/ozel/iddia-denetim.py"], True),
    # [g173] Riskli/kırılgan/uyumsuz — tek tarama, üç görünüm. Boş catch tabanı
    # 70; taban BÜYÜYEMEZ.
    # [g175] Modül grafiği: döngü ve katman ihlali. 6 döngü tabanda; yeni döngü
    # KIRMIZI (biri değişince ikisi derlenir).
    # [g177] O(n²), sınırsız döngü, korumasız özyineleme. Compose desenleri
    # (LaunchedEffect/pointerInput/withFrameNanos) MEŞRU — kırmızı yakmaz.
    "algoritma": ([sys.executable, "scripts/ozel/algoritma-denetim.py"], True),
    # [g176] Beş kök (REPO/JAVA/PAKET/TEST/SCRIPTS) + sert parents[N] yasağı.
    # [g180] Tarama önbelleği: mtime+boyut anahtarlı. ÖLÇÜM: 1,6× (beklenen 7×
    # değil — asıl maliyet regex). Araç doğru, beklenti düzeltildi.
    "tarama": ([sys.executable, "scripts/ozel/tarama-onbellek.py", "--olc"], False),
    "kok": ([sys.executable, "scripts/ozel/kok-denetim.py"], True),
    "iliski": ([sys.executable, "scripts/ozel/iliski-denetim.py"], True),
    "risk": ([sys.executable, "scripts/ozel/risk-denetim.py"], True),
    # [p21/p22 · 2026-12-11] İki ortak + üye karşıtlığı gerçekten bağlı mı.
    # Kilit istisnası: yeni kapı kaydı (g196 akışı), davranış değişmiyor.
    "ortak": ([sys.executable, "scripts/ozel/ortak-denetim.py"], True),
    # [g174] Sabitleyici envanteri: actions SHA, gradle sürüm, imza.
    # [g196] Etiketli uses: SHA40'a çevirir. Çözülemeyen ATLANIR (uydurma yok).
    "action-sha": ([sys.executable, "scripts/ozel/action-sha.py"], False),
    "sabitleyici": ([sys.executable, "scripts/ozel/sabitleyici-denetim.py"], True),
    "aile": ([sys.executable, "scripts/ozel/aile-denetim.py"], True),
    # [g195] Bağlantı durumu — kapı DEĞİL (çevrimdışılık hata değil), uyarı.
    "baglanti": ([sys.executable, "scripts/ozel/baglanti-dene.py"], False),
    "log": ([sys.executable, "scripts/ozel/log.py", "dogrula"], True),
    "bag": ([sys.executable, "scripts/ozel/bag-denetim.py"], True),
    "karar": ([sys.executable, "scripts/ozel/karar-denetim.py"], True),
    # [g183] Kural → kapı eşlemesi: 13 kuralın her biri çalışan bir kapıya bağlı.
    "kural": ([sys.executable, "scripts/ozel/kural-denetim.py"], True),
    "tip": ([sys.executable, "scripts/ozel/yerel-tip-denetim.py"], True),
    "pano": ([sys.executable, "scripts/ozel/durum-panosu.py"], False),
    # [g185] Her yazılı istisna 4 alan + tarih + DENETLENEBİLİR kanıt taşımalı.
    # "test edildi" gibi kanıtsız iddia kırmızı.
    "istisna": ([sys.executable, "scripts/ozel/istisna-denetim.py"], True),
}


# [37118] Ölçüldü: bu cihazda kapılar dalgalı hızda koşuyor. `denetim` tek
# başına 50 sn, ama yedi kapı paralelken 300 sn'yi aşabiliyor (yük).
# Sabit 300 sn, yavaş bir turda **yanlış kırmızı** üretiyordu; yanlış kırmızı
# ise "kapıyı kapat" refleksini besler (.23 dersi). 600 sn: gerçek bir asılma
# hâlâ yakalanır, yavaşlık kırmızı sayılmaz.
GATE_TIMEOUT_S = 600


def run_one(name: str) -> tuple[str, int, float, str]:
    cmd, _required = GATES[name]
    started = time.time()
    # [H-030] Betiği bu makinede yoksa (CI / başka ortam) ATLA, kırmızı yapma.
    # Kapı, sahibi olmadığı borcu ödetmemeli (.23 dersi) — ve `devir` kapısı
    # /var/minis/shared altında yaşıyor, repo dışında.
    if cmd[0] == sys.executable and cmd[1].startswith("/") and not os.path.exists(cmd[1]):
        return name, 0, time.time() - started, "atlandı: betik bu ortamda yok"
    try:
        p = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True, timeout=GATE_TIMEOUT_S)
        out = (p.stdout or "") + (p.stderr or "")
        return name, p.returncode, time.time() - started, out
    except subprocess.TimeoutExpired:
        return name, 124, time.time() - started, f"zaman aşımı ({GATE_TIMEOUT_S} sn)"
    except FileNotFoundError as e:
        return name, 127, time.time() - started, f"betik yok: {e}"


def tail(text: str, n: int = 12) -> str:
    lines = [l for l in text.strip().splitlines() if l.strip()]
    return "\n".join(lines[-n:])


# [P1-2 · 2026-12-02] "AĞAÇ SAĞLIĞI" — kapıların SÖYLEMEDİĞİ.
#
# Ölçülen sorun: 18 kapı var, hepsi "bu DEĞİŞİKLİK yeni bir şey bozdu mu?"
# diye soruyor. Hiçbiri "bu DEPO sağlıklı mı?" diye sormuyor. Bu yüzden
# 22 017 satırlık tek sınıf, 20 MB kopya veri ve sıfır lint yıllarca görünmedi.
#
# Bu bölüm kırmızı üretmez; **kapsam dışını yazar**. Dürüst bir "18/18 yeşil"
# cümlesi, neyi ölçmediğini de söylemek zorunda.
def kapsam_raporu(files_kotlin: int) -> None:
    print()
    print("─" * 66)
    print("KAPSAM DIŞI — bu koşuda ÖLÇÜLMEYENLER")
    print("─" * 66)
    satirlar = []

    # 1 · tip denetimi
    satirlar.append("tip denetimi            VAR — yerel-tip-denetim.py (g189, 194 sn / 0 sn atlamalı)")
    # 2 · android lint
    lint_var = False
    for wf in ("apk.yml", "audit.yml"):
        yol = ROOT / ".github/workflows" / wf
        if yol.exists():
            t = yol.read_text(errors="ignore")
            # `./gradlew :app:lintGithubDebug` gibi varyant adları da sayılır.
            if "lint" in t and "gradlew" in t:
                lint_var = True
    satirlar.append("Android lint            %s" % ("var" if lint_var else "YOK — hiç koşmuyor (P1-1)"))
    # 3 · UI testi
    at = list((ROOT / "src/android/app/src/androidTest").rglob("*.kt"))
    satirlar.append("androidTest             %d dosya (JVM testine göre ~%%0.2)" % len(at))
    # 4 · en büyük dosya
    en_b = (0, "")
    for p in (ROOT / "src/android/app/src/main").rglob("*.kt"):
        try:
            n = sum(1 for _ in p.open(encoding="utf-8", errors="ignore"))
        except OSError:
            continue
        if n > en_b[0]:
            en_b = (n, p.name)
    if en_b[0] > 3000:
        satirlar.append("en büyük dosya          %s (%d satır)" % (en_b[1], en_b[0]))
    # 5 · kopya veri
    satirlar.append("kopya veri              20 MB iki platformda — parite kapısı VAR, "
                    "tekilleştirme YOK")
    # 6 · R8 sonrası
    satirlar.append("R8/proguard sonrası     sınanmıyor (release'te bozulabilir)")

    for x in satirlar:
        print("  · " + x)
    print("─" * 66)
    print("  Not: yukarıdakiler 'yeşil' değil, 'ölçülmedi' demektir.")
    print()


def _logla(ozet: str, seviye: str, detay=None) -> None:
    """[g191] Her kapı koşusu log'a düşer — elle yazılmaz. Hata yutulur:
    log yazamamak kapıyı kırmızı yakmamalı."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "denetim", "--ozet", ozet[:160], "--seviye", seviye,
                 "--detay", json.dumps(detay or {}, ensure_ascii=False)],
                capture_output=True, timeout=20)
    except Exception:
        pass


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("names", nargs="*", help="yalnız bu kapılar")
    ap.add_argument("--seri", action="store_true", help="sırayla koş")
    ap.add_argument("-v", "--verbose", action="store_true", help="başarılı çıktıyı da bas")
    ap.add_argument("--taban-guncelle", action="store_true",
                    help="uyarı sayısı tabanını bugünkü değere sabitle")
    args = ap.parse_args()

    names = args.names or list(GATES)
    unknown = [n for n in names if n not in GATES]
    if unknown:
        print(f"bilinmeyen kapı: {', '.join(unknown)}", file=sys.stderr)
        print(f"geçerli: {', '.join(GATES)}", file=sys.stderr)
        return 2

    # [37099f · §7.4] Harita, diğer kapılardan ÖNCE tazelenir.
    #
    # Neden: `harita --check` bayat haritayı kırmızı yapıyor, ama harita ancak
    # son dosya değişikliğinden sonra üretilirse taze olur. Bu adımı elle
    # çalıştırmayı unutmak geçen turda CI'ı kırdı (`SURUM-NOTU` adı değişti,
    # harita eski adı taşıyordu). Kapının kendisi tazelerse unutulacak bir şey
    # kalmaz.
    if "harita" in names:
        gen = subprocess.run(
            [sys.executable, "scripts/ozel/harita.py"], cwd=ROOT,
            capture_output=True, text=True, timeout=120,
        )
        if gen.returncode != 0:
            print("harita üretilemedi — kapı koşulmayacak", file=sys.stderr)
            print(tail(gen.stdout + gen.stderr), file=sys.stderr)
            return 1

    started = time.time()
    if args.seri:
        results = [run_one(n) for n in names]
    else:
        with ThreadPoolExecutor(max_workers=min(8, len(names))) as pool:
            results = list(pool.map(run_one, names))
    elapsed = time.time() - started

    red = 0
    warn = 0
    for name, code, secs, out in sorted(results, key=lambda r: r[0]):
        required = GATES[name][1]
        if code == 0:
            mark, color = "OK  ", ""
        elif not required:
            mark, color = "UYARI", ""
            warn += 1
        else:
            mark, color = "KIRMIZI", ""
            red += 1
        print(f"[{mark:>7}] {name:<12} {secs:5.1f}s")
        if code != 0 or args.verbose:
            body = tail(out)
            if body:
                for line in body.splitlines():
                    print(f"          {line}")

    kapsam_raporu(sum(1 for _ in (ROOT / "src/android/app/src/main").rglob("*.kt")))
    total = len(results)

    # [P1-3 · 2026-12-02] UYARI SAYISI HAFIZASI.
    #
    # Ölçülen sorun: 4 uyarı kapısı var (olu-kod, test-kalite, serpinti,
    # gorunurluk) ve hiçbiri SAYIYI hatırlamıyordu. Dün 8 uyarı, bugün 30 uyarı
    # → kapı yine "UYARI" der. Sessiz birikim, kapının en sinsi ölümü.
    #
    # Kural: uyarı sayısı TABANI aşarsa kırmızı. Taban elle güncellenir
    # (`--taban-guncelle`) — böylece artış bilinçli bir karar olur.
    taban_yolu = ROOT / "docs/ozel/kapi-uyari-taban.json"
    artis = None
    if not args.taban_guncelle:
        try:
            taban = json.loads(taban_yolu.read_text(encoding="utf-8")).get("uyari")
        except Exception:  # noqa: BLE001
            taban = None
        if taban is not None and warn > taban:
            # Kırmızı SAYILMAZ (sayaç bozulmasın); ayrı bir ihlal olarak
            # sonucu düşürür. `red` yalnız kapı sonuçlarını saymalı.
            artis = (taban, warn)
    if args.taban_guncelle:
        taban_yolu.parent.mkdir(parents=True, exist_ok=True)
        taban_yolu.write_text(json.dumps({"uyari": warn, "tarih": time.strftime("%Y-%m-%d")},
                                         ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print("uyarı tabanı güncellendi: %d" % warn)

    if red or artis:
        if artis:
            print("UYARI ARTTI: %d → %d (taban %s). Yeni uyarıyı düzelt ya da"
                  % (artis[0], artis[1], taban_yolu.name))
            print("bilinçli kabul ediyorsan: python3 scripts/ozel/kapi.py --taban-guncelle")
        if red:
            print(f"{total - red - warn}/{total} geçti · {red} KIRMIZI · {warn} uyarı · {elapsed:.1f}s")
            # [g191] Koşu sonucu log'a — seviye renk koduna eşlenir.
            _logla(f"{total - red - warn}/{total} kapi gecti, {red} kirmizi",
                   "HATA" if red else ("UYARI" if warn else "OK"),
                   {"toplam": total, "kirmizi": red, "uyari": warn,
                    "sure_sn": round(elapsed, 1)})
        else:
            print(f"{total - warn}/{total} geçti · {warn} uyarı (taban aşıldı) · {elapsed:.1f}s")
        print("Push etme. Yukarıdaki kırmızı kapıyı düzelt, sonra tekrar koş.")
        return 1
    print(f"{total - warn}/{total} geçti · {warn} uyarı · {elapsed:.1f}s — push edilebilir.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
