# Aileler — her kavramın bir evi, ailelerin akrabaları

> Üretilir: `scripts/ozel/aile.py`. Elle düzenlenmez.
> 1122 dosya · 24 aile · 33 akrabalık bağı

Bir dosyanın ailesi **adının sonundan** okunur. Tanınmayan ad
`sınıflandırılmamış` listesine düşer — tahmin edilmez.

## Aile tablosu

| Aile | Dosya | Ne yapar | Ne değildir |
|---|---|---|---|
| **ariza**  | 6 | Bir şeyin **neden** bozulduğu: sınıf, sebep, geri dönüş yolu. | arızayı yutan değil, adıyla yazan sınıf |
| **eksik** ⚠️ | 0 | Ölçülmüş **boşluk**: olmayan şey, sayısıyla. | '38 ekranın testi yok' gibi ölçüm |
| **kapi**  | 25 | Ölçütü uygular: **geçti/kaldı** der, düzeltmez. | kapı onarmaz — onarım `cozum` ailesinde |
| **islem**  | 19 | Bir işi **yapar**: yan etkisi olan tek adım. | dosya yaz, istek at, kaydı sil |
| **yonetim**  | 49 | İşi **yürütür**: hangi adım ne zaman, kim sorumlu. | işi kendisi yapmaz, adımları yürütür |
| **olay**  | 5 | Dışarıdan gelen **olayı karşılar** (tık, bildirim, yayın). | olayı karşılamak ≠ işi yapmak; iş `islem`'e devredilir |
| **olcum**  | 20 | Sayı üretir; üretemezse **null** döner, 0 değil. | jpeg boyutu, boş RAM, model sayısı |
| **durum**  | 26 | Şu anki hâli tutar; geçmişi değil. | hangi oturum çalışıyor, hangi yuva dolu |
| **rapor**  | 6 | Ölçümleri **insan okuyacağı** biçime çevirir. | günlük özet, üye karnesi |
| **kayit**  | 86 | Kalıcı/yarı kalıcı **veriyi** tutar, iş yapmaz. | ekip tanımı, model kataloğu, kadro |
| **log**  | 16 | Zaman sırasıyla **olan biteni** yazar; karar vermez. | iş bitiş kaydı, hata günlüğü |
| **cozum**  | 12 | Arızayı **onarır**; arızayı sınıflandırmak başka iş. | bozuk kaydı at, planı yeniden yaz |
| **kural**  | 27 | İzin/sınır tanımı — yaptırım değil, **ölçüt**. | hangi rol hangi aracı kullanır, üst sınır kaç |
| **plan**  | 13 | Sırayı ve atamayı kurar; **yürütmez**. | işi böl, kime gideceğini söyle |
| **sema**  | 36 | Verinin **şekli**; davranış taşımaz. | şema düğümü, JSON ayrıştırıcı |
| **kopru**  | 21 | İki katmanı **bağlar**; iki tarafın da dilini bilir. | bağlanmamış çekirdek = `cakisma` kapısının konusu |
| **ayar**  | 18 | Kullanıcı/ortam **ayarını** tutar; davranışı değiştirir. | ayar bir değerdir, ayar okumak `kayit`'tır |
| **ag**  | 17 | Ağ üzerinden **konuşur**; yanıtı şemaya çevirir. | istek atar, yanıtı ayrıştırır (`sema` ile ortak) |
| **eksen**  | 4 | Sınıflandırmanın **ekseni**: hangi katman, hangi alan. | eksen bir ölçüdür, sınıflandırma değil |
| **aktarim**  | 8 | Veriyi bir yerden alıp **başka biçimde** yazar. | kopyalar, kırpar, sürüm yükseltir |
| **kimlik**  | 1 | Kim olduğunu ve **yetkisini** bilir. | anahtar saklar — değer sızdırmaz |
| **zaman**  | 2 | Zamana bağlı **karar**: ne zaman başlar, ne zaman pes eder. | süre ölçer — süre tahmin etmez |
| **metin**  | 15 | İnsan/makine **metnini** üretir veya temizler. | uygulama dili, i18n anahtarı |
| **guvenlik**  | 1 | Sınırı **korur**: ne sızar, ne yasak. | parola saklamaz, sızdırmaz |

## Akrabalık

| Aile | Akrabaları |
|---|---|
| **ariza** | **kapi** ← kapı kırmızısı arıza sınıfıdır; **cozum** → arıza onarımı tetikler; **log** → arızayı günlüğe yazar; **zaman** ← zaman aşımı arızadır |
| **eksik** | **kapi** ← kapı boşluğu sayar |
| **kapi** | **olcum** ← kapının girdisi sayıdır; **eksik** → kapı boşluğu sayar; **ariza** → kapı kırmızısı arıza sınıfıdır; **kural** ← kural kapının ölçütüdür; **guvenlik** ← güvenlik bir kapıdır |
| **islem** | **cozum** ← onarım bir işlemdir; **yonetim** ← yönetim adımı çalıştırır; **olay** ← olay işleme dönüşür |
| **yonetim** | **plan** ← plan yürütmeye devredilir; **islem** → yönetim adımı çalıştırır; **durum** → yönetim durumu günceller; **zaman** ← zaman yönetimi tetikler; **ayar** ← ayar yönetim davranışını değiştirir; **kopru** ← köprü yönetimi başlatır |
| **olay** | **islem** → olay işleme dönüşür |
| **olcum** | **rapor** → ölçümü rapora çevirir; **kapi** → kapının girdisi sayıdır; **kayit** ← ölçüm kayıttan okur; **durum** ← ölçüm durumu okur |
| **durum** | **yonetim** ← yönetim durumu günceller; **olcum** → ölçüm durumu okur |
| **rapor** | **olcum** ← ölçümü rapora çevirir; **log** ← geçmişi rapora verir; **eksen** ← eksen raporu gruplar |
| **kayit** | **sema** ← veri şemasını kayıt kullanır; **olcum** → ölçüm kayıttan okur; **ayar** ← ayar diske kaydedilir; **aktarim** ← aktarım kaydı taşır; **kopru** ← köprü kaydı okur |
| **log** | **rapor** → geçmişi rapora verir; **ariza** ← arızayı günlüğe yazar; **guvenlik** ← güvenlik olayı günlüğe yazar; **metin** ← metin günlüğe yazılır |
| **cozum** | **ariza** ← arıza onarımı tetikler; **islem** → onarım bir işlemdir |
| **kural** | **kapi** → kural kapının ölçütüdür; **plan** → kural planı sınırlar |
| **plan** | **yonetim** → plan yürütmeye devredilir; **kural** ← kural planı sınırlar |
| **sema** | **kayit** → veri şemasını kayıt kullanır; **ag** → ağ yanıtı şemaya çevirir; **aktarim** ← aktarım şemayı okur; **metin** ← metin ayrıştırılıp şemaya çevrilir |
| **kopru** | **yonetim** → köprü yönetimi başlatır; **kayit** → köprü kaydı okur |
| **ayar** | **yonetim** → ayar yönetim davranışını değiştirir; **kayit** → ayar diske kaydedilir |
| **ag** | **sema** ← ağ yanıtı şemaya çevirir; **kimlik** ← ağ kimlikle yetkilenir |
| **eksen** | **rapor** → eksen raporu gruplar |
| **aktarim** | **kayit** → aktarım kaydı taşır; **sema** → aktarım şemayı okur |
| **kimlik** | **ag** → ağ kimlikle yetkilenir; **guvenlik** → kimlik güvenlik sınırında denetlenir |
| **zaman** | **yonetim** → zaman yönetimi tetikler; **ariza** → zaman aşımı arızadır |
| **metin** | **sema** → metin ayrıştırılıp şemaya çevrilir; **log** → metin günlüğe yazılır |
| **guvenlik** | **kimlik** ← kimlik güvenlik sınırında denetlenir; **kapi** → güvenlik bir kapıdır; **log** → güvenlik olayı günlüğe yazar |

## Boş aileler

- **eksik** — boş ama **gerekçeli**: boşluk ölçümü `nerede-yasar.py` + `cakisma.py` + `katalog-denetim.py` kapılarında yaşıyor — Kotlin'de ikinci liste iki kaynak olurdu.

Yok: her ailenin en az bir dosyası var.

## Kırık akrabalık

Yok: her bağın iki ucunda da dosya var.

## Bileşenler

| Bileşen | Dosya | Ne |
|---|---|---|
| `ui` | 366 | ekran/bileşen |
| `agent` | 149 | ajan çekirdeği |
| `provider` | 52 | sağlayıcı katmanı |
| `data` | 108 | veri katmanı |
| `service` | 16 | servis katmanı |
| `power` | 5 | güç/kaynak |
| `network` | 15 | ağ |
| `backup` | 27 | yedek |
| `security` | 0 | güvenlik |

## Sınıflandırılmamış (378)

Adı hiçbir aileye uymayan dosyalar (`ui/` hariç — o ayrı eksen):

- `AppBuildInfo.kt`
- `MainActivity.kt`
- `MinisApp.kt`
- `accessibility/AccessibilityRecoveryManager.kt`
- `accessibility/MinisAccessibilityService.kt`
- `accessibility/RestrictedSettingsManager.kt`
- `agent/AgentKind.kt`
- `agent/JobCloseObserver.kt`
- `agent/PartialDropResume.kt`
- `agent/SoulIcon.kt`
- `agent/context/ProgressiveTrim.kt`
- `agent/context/SharedDirs.kt`
- `agent/goal/Goal.kt`
- `agent/jobs/JobExtend.kt`
- `agent/jobs/JobReaper.kt`
- `agent/jobs/SubAgentTermination.kt`
- `agent/plan/PlanDoc.kt`
- `agent/plan/PlanPacker.kt`
- `agent/plan/PlanSync.kt`
- `agent/provider/ModelRadar.kt`
- `agent/shell/BashismReminder.kt`
- `agent/shell/OnDemandBash.kt`
- `agent/team/AskTeammateQuota.kt`
- `agent/team/AttendanceLine.kt`
- `agent/team/ChairDossier.kt`
- `agent/team/CitationAudit.kt`
- `agent/team/CoLeaders.kt`
- `agent/team/CouncilLoop.kt`
- `agent/team/CouncilPreflight.kt`
- `agent/team/CouncilPrompts.kt`
- `agent/team/CouncilRoom.kt`
- `agent/team/CouncilScaling.kt`
- `agent/team/GenelYonetici.kt`
- `agent/team/MemberEvidence.kt`
- `agent/team/MemberScorecard.kt`
- `agent/team/ModelDispatch.kt`
- `agent/team/Pipeline.kt`
- `agent/team/ProviderConcurrency.kt`
- `agent/team/RecordedMatrix.kt`
- `agent/team/ResponseCompare.kt`
- … ve 338 tane daha
