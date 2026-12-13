# Uygulama geneli bölüm planı (2026-12-13)

> Kullanıcının kuralı: *"şimdiye kadar konuştuğumuz her şey **uygulama genelinde**
> geçerli; ayrıntısına kadar her bölüm için ayrı ayrı düşünülüp yapalım."*
>
> Yani: ekip ekranına özel çözüm yok. Aynı davranış tek sohbet penceresinde,
> alt ajanda, ekipte ve zamanlanmış görevde geçerli olmalı. Bölümler bu yüzden
> **ortak katman** üzerinden tanımlanıyor.

## Bölümler ve durum

| # | Bölüm | Ortak katman (tek kaynak) | Durum |
|---|---|---|---|
| B1 | **Süre çizelgesi** — verilen / geçen / ek / bant / "bitti mi" | `agent/TaskTimeline.kt` (saf, 15 test) | ✅ yazıldı, sohbet çubuğuna bağlandı |
| B2 | **Bitiş tetiklemesi** — "görev bitti" → liderin önüne rapor | `TaskTimeline.completionSignal` + `TaskBoard.canBeDone` | ✅ çekirdek yazıldı · ⬜ ekip döngüsüne bağlanacak |
| B3 | **Lider geri gönderme** — "şurada hata var, düzelt" | `TaskTimeline.Rework` + `validateRework` | ✅ çekirdek · ⬜ `TeamLoop` turuna bağlanacak |
| B4 | **Bağlam bütçesi** — "bu iş kaç saniye sürer" | `agent/ContextBudget.kt` (ölçülmüş katsayı) | ✅ yazıldı, envantere bağlandı |
| B5 | **Model hızı** — darboğaz bağlam değil model | `TeamPresets.AILA_KADEME` + ölçüm tablosu | ✅ yazıldı · ⬜ ölçümün canlı tabloya dönüşmesi |
| B6 | **Sağlayıcı kataloğu** — gerçek model listesi | `scripts/ozel/saglayici-tarama.py` + `ProviderKeyMirror` | ✅ çalışıyor (NVIDIA anahtarsız) · ⬜ diğer 4 sağlayıcı anahtar aynası bekliyor |
| B7 | **FISE ekibi** — 6 masa × 4 uzman + lider | `team/FinansOrg.kt` (25 post, 14 test) | ✅ yazıldı, hazır ekipler ekranında |
| B8 | **Görev dağıtımı** — üye başına ayrı görev | `docs/ozel/ekip-gorevleri.md` (24 görev) | ✅ belge · ⬜ FISE görevleri eklenmeli |
| B9 | **Çalışan ekipler** — RAM/CPU/üye sayısı, sıra, durdur | yeni | ⬜ hiç yok |
| B10 | **Ekip sırası / bağımlılık** — "A bitmeden B başlamaz" | `TeamTask.dependsOn` (var) | ⬜ var ama ekrandan kurulamıyor |
| B11 | **CI fark etme** — hata çıkar çıkmaz | `scripts/ozel/ci-izle.py` | ✅ yazıldı (3 s'de teşhis) |
| B12 | **Bağlam yüzdesi** — "mini düşünüyor" yanında % | `ContextMeterChip` (var) | ✅ var · ⬜ yalnız sohbette, ekipte yok |

## Her bölüm için zorunlu dört adım

Bir bölüm "bitti" sayılmaz, şu dördü tamamlanmadan:

1. **Ölç** — iddia sayıyla: kaç saniye, kaç jeton, kaç üye, kaç model.
2. **Saf çekirdek + test** — Android'siz çalışan mantık.
3. **Tüketici** — `olu-cekirdek` kapısı: üreten var, kullanan yok → kırmızı.
4. **Ekran** — `nerede-yasar`: kullanıcı göremiyorsa "ekran eksik" uyarısı.

## Sıra (neden bu sıra)

**B1→B2→B3** aynı akışın üç parçası: süre görünür → bitiş tetiklenir → lider
denetler. Biri olmadan diğeri anlamsız.

**B9→B10** donanım sorusuna bağlı: *"eş zamanlı kaç ekip çalışabilir, henüz test
edilmedi."* Bu ölçülmeden 6 ekibi aynı anda başlatmak cihazı boğar. O yüzden
**önce tek ekip ölçülecek**, sonra sıra/liman kurulacak.

**B11** bağımsız ve ucuz — her turda kazanç sağlıyor.

## Ölçülmüş dayanaklar (tahmin değil)

| Ölçüm | Sayı | Kaynak |
|---|---|---|
| Model hızı farkı (aynı görev) | 1.1 s ↔ 69.6 s (**63×**) | `gemini-3.5-flash-lite` ↔ `qwen3.8-flash-next` |
| Girdi jetonu maliyeti | ~0.45 ms/jeton | `ContextBudget` 5 nokta |
| Çıktı jetonu maliyeti | ~120 ms/jeton (**250×** girdi) | aynı ölçüm |
| Kuyruk gürültüsü | 7.1 s ↔ 15.2 s | aynı istek iki kez |
| NVIDIA katalog / yapılandırılmış | 33 / 15 | `integrasyon/api/models` |
| Katalogdan silinmiş | 5 model (410/404) | yoklama |
| CI hatasının görünme süresi | 2 dk 40 sn (ben 9 dk bekledim) | koşu 49140309223 |
