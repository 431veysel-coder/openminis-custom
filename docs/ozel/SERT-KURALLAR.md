# SERT KURALLAR

> Kullanıcı kararı (2026-12-08). Bu dosyadaki kurallar **pazarlık konusu değil**.
> Her biri ölçülmüş bir arızadan doğdu; hangi arızadan doğduğu yanında yazılı.
> Kural eklemek için: arıza + ölçüm + kapı. Arızasız kural yazılmaz.

## K1 — Kanıtsız iş kapanmaz

Bir görev "bitti" diyorsa yanında **bir yabancının doğrulayabileceği** kanıt var:
CI koşu numarası, test sayısı, dosya yolu, ölçüm satırı.
"Yaptım" kanıt değildir.
**Arıza:** g73'te tek `done` 9 maddeyi bitti gösterdi, hiçbiri yapılmamıştı.

## K2 — Sabit ≠ kapı

Bir sayıyı (bütçe, tavan, "son 10 sürüm") yazdıysan, onu **okuyan ve kırmızı yanan**
bir adım da yazacaksın. Yoksa o sayı yoktur.
**Arıza:** "son 10 sürüm kalır" bir niyetti; 102 yayın / 4,66 GB birikti.

## K3 — Ölçemediğin şeyi uydurma

Araç bir değeri okuyamıyorsa **"ölçülmedi"** der ve geçer; tahmin yazmaz.
Bu bir başarısızlık değil, dürüstlüktür — ve kapıyı yanlış kırmızıya boyamaz.
**Arıza:** `MemberScorecard` hiçbir sağlayıcı jeton söylemediğinde "0" yazıyordu;
"0 jeton" ile "bilinmiyor" aynı şey değil.

## K4 — Kırmızıda gönderme, kırmızıyı gizleme

Kapı kırmızıysa tur gönderilmez. Kırmızıyı geçmek için kural gevşetilmez;
**gerekçe yazılır ve izin dosyasına** (`mimari-izinler.json` gibi) kaydedilir.
**Arıza:** `.163`'te `defter` kapısı CI'da vardı, yerelde yoktu → 2 kırmızı tur.

## K5 — En az yetki

Yazma izni (`contents: write`, `actions: write`) yalnız **yazan** işe verilir.
Okuyan iş (compile, test, native, lint) yazma jetonu taşımaz.
**Arıza:** 37094 — `apk.yml`'in tamamı `contents: write` taşıyordu.

## K6 — Tedarikçi sabitlenir

Üçüncü taraf GitHub action **40 karakterlik SHA**'ya sabitlenir; `@v2` yürüyen
etiket demektir ve o etiketi kontrol eden kişi, kullanıcının kurduğu APK'yı
yayınlayan kodu değiştirebilir.
**Arıza:** `action-gh-release` bir kez `@v2` idi; şimdi SHA + gerekçe yorumu.

## K7 — Geri alınamaz işlem kuru çalışır

Silme/geri alma işlemleri varsayılan **rapor** modunda; gerçek silme `--apply` ister.
Silmeden önce ne silineceği listelenir.
**Arıza:** 92 yayın silindi — doğruydu, ama plan olmadan yapılsaydı kullanıcı
kurulu sürümünü kaybedebilirdi (bu yüzden `--keep` + kurulu sürüm koruması var).

## K8 — Tek kaynak

Aynı olgu iki yerde tutulmaz; biri türetilir. İki kopya varsa biri güncellenince
diğeri **sessizce** eskir.
**Arıza:** `providerDotColor` iki dosyada ayrı `when` bloğuydu; `tools/BrowserUseTool.kt`
eski bir şema kopyasıydı ("up to 3 tabs" diyordu, gerçek dinamik).

## K9 — Yazılan kod görünmüyorsa yoktur

Bir çekirdek yazıldıysa onu çağıran bir yol (UI, araç, boot) aynı turda bağlanır.
Yoksa R8 onu atar ve kullanıcı hiçbir şey görmez.
**Arıza:** 38 "ölü çekirdek" — `SyntaxHighlighter`, `StaleTempSweeper`, `ApprovalQueue`
yazılmış, hiç çağrılmamış. (Sonra ölçüldü: 16'sı yanlış pozitifti — K3.)

## K10 — Kapı kendi kendini sınar

Her yeni kapı `--kendini-sina` taşır: uydurma girdiyle **kırmızı**, doğru girdiyle
**yeşil**. Sınamayan kapı, ilk gün yanlış pozitif üretir ve güvenilirliğini yitirir.
**Arıza:** `olu-cekirdek` 38 borç dedi, 16'sı yanlıştı; 4 düzeltme gerekti.

## K11 — Her görevde 7 eksen taranır

Her görev için **alt · yan · üst · çapraz · paralel · karşılıklı · tekli** eksenleri
taranır. Bulgu varsa başlık doğar, yoksa "yok" yazılır — sessizce atlanamaz.
Kapı: `scripts/ozel/ayristirma-denetim.py`.
**Neden 50 değil (kullanıcı önerisi):** 24 görev × 50 = 1 200 başlık; `g73`'te plan
aracı **47 maddede** kimlik çakışmasıyla çöktü. Ölçek değil **yön** kurala çevrildi;
derinlik görevin gerçekten kapsadığı yerden gelir.

## K12 — İki rol çakışırsa karar yazılır

SEO "daha çok metin" ile Ürün "daha az gürültü" çakışırsa, biri sessizce terk edilmez;
**hangi rolün kazandığı ve neden** yazılır. Sessiz terk, sonraki turda geri gelir.
**Arıza:** `ChatViewModel` bölünmesi 3 kez yarım kaldı çünkü kapsam kararı yazılmadı.

---

## K13 — İstisna yazılı ve kanıtlıdır

Bir kurala uymamanın tek yolu **yazılı istisna**dır; sessiz istisna yoktur.
Her istisna dört alan taşır: **NEDEN** (ne için) · **DAYANAK** (neye dayanarak) ·
**DOĞRULAMA** (denetlenebilir kanıt: koşu numarası ya da sayı ölçümü) ·
**SINIR** (nereye kadar geçerli). Tarihsiz istisna yaşlanır, kabul edilmez.
"Test edildi" gibi **kanıtsız iddia** kırmızıdır: bu kuralın varlık sebebi o.

**Kapı:** `istisna-denetim.py` (g185). İlk koşuda kendi istisnamın
`DOĞRULAMA` alanının eksik olduğunu yakaladı — kural kendini ispatladı.

**Arıza:** 2026-12-08'de `kapi.py`'ye kilit anahtarı yazdım; istisna metni
docstring'in İÇİNE düştü ve kanıtsız kaldı. Kapı bunu kırmızı yaktı.

---

## Uygulama sırası

1. `docs/ozel/ROLLER-VE-BAKIS-ACILARI.md` — hangi rolde hangi soru.
2. `docs/ozel/SERT-KURALLAR.md` — bu dosya.
3. `scripts/ozel/ayristirma-denetim.py` — K11'in kapısı.
4. `scripts/ozel/kapi.py` — kapılar kayıtlı.
5. `GLOBAL.md` — yalnız kullanıcı izniyle (kural orada tek satıra bağlanır).
