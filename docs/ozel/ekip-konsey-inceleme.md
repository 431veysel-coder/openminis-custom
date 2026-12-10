# Ekip ve Konsey — ölçülmüş inceleme (2026-12-10)

Bu belge **tahmin değil**; her sayı ya `wc -l` ya kod okumasıdır. Amaç: bu
bölümde yapılacak işleri büyükten küçüğe sıralamak.

## Envanter

| Katman | Dosya | Satır |
|---|---|---|
| `agent/team/` (çekirdek) | 25 | **14 477** |
| `ui/team/` (arayüz) | 13 | 4 657 |
| `data/team/` (depo) | 2 | 512 |

En büyükler: `AndroidCouncilRuntime` 1 166 · `TeamEditorScreen` 891 ·
`CouncilLoop` 807 · `CouncilLiveRegistry` 640 · `CouncilModels` 596.

## Çalışıyor gibi görünen, gerçekten çalışan

- **3 mod**: `HANDOFF` (iş böl, tekrar birleştir) · `FANOUT` (aynı iş herkese,
  yan yana) · `COUNCIL` (tartış, tek sentez). Varsayılan `HANDOFF`.
- **4 hazır ekip**: Ürün · Araştırma Masası · Sürüm · (dördüncü katalogda).
- **Bütçe**: 4 tur / 12 dk / 250k jeton varsayılan; tavanlar 12 / 60 dk / dalga 5.
- **10 durma nedeni** ayrı etiketli — `CHAIR_FAILED` ile `NO_POSITIONS`
  ayrılmış, yani "üyeler konuşmadı" ile "başkan iddia üretemedi" karışmıyor.
  Bu, dürüstlük açısından iyi bir tasarım.
- **Koşu deposu**: her koşu için rapor, jurnal, zaman çizelgesi, üye klasörleri,
  yetim klasör süpürme.

## Ölçülen boşluklar (öncelik sırası)

### E1 — Üyenin geçmişi yok, yalnız "son koşu" var

`MemberDetailSheet` (89 satır) **tek** koşunun karne satırını çiziyor.
`TeamRunStore` koşuları tek tek tutuyor ama **üye ekseninde birleştiren bir
okuyucu yok**. Sonuç: "bu eleştirmen 10 koşuda kaç kez haklı çıktı" sorusunun
cevabı hiçbir yerde yok. Ekip kalibrasyonu için en değerli sinyal bu.

### E2 — Karne yalnız konseyde üretiliyor

`MemberScorecard.Row` konsey koşusundan geliyor. `HANDOFF` ve `FANOUT`
koşularında üyenin ne yaptığı, kaç kural taşıdığı **görünmüyor**. Varsayılan mod
`HANDOFF` olduğu için kullanıcı çoğu zaman karnesiz bir ekip görüyor.

### E3 — Üye detayı salt-okunur

`MemberDetailSheet` hiçbir eylem sunmuyor: duraklat, arşivle, model değiştir,
kural ekle — hepsi başka ekranda. `dokunulmaz` mantığıyla aynı sınıf: bilgi var,
**eylem yok**.

### E4 — Hedef ile ekip bağı yok

`GoalStore` hedefi `filesDir/goal/goal.json` içinde **tek** tutuyor; tüm
oturumlar aynı hedefi görüyor. Ekip koşusuna hedef geçmiyor: koşu raporu
"bitirdi" derken hedefin ölçütlerine bakmıyor. (Ölçüt kavramı bugün eklendi:
`Goal.Target`.)

### E5 — Bütçe yalnız global

`CouncilBudget` ekip düzeyinde tek. Bir üyeye "bu tur en fazla 8k" demenin yolu
yok; tek kaldıraç `maxMemberTokens` (global).

### E6 — Konsey ayarları 77 ayar ekranı içinde dağınık

`CouncilBudget`, `CouncilMode`, `waveSize`, `maxStableStreak` — hiçbiri tek bir
ekranda değil. Kullanıcı "konseyi nasıl hızlandırırım" sorusuna cevap bulamıyor.

## Bu turda yapılan

- **Hedef ölçütleri** (`Goal.Target`, en çok 5, işaretlenebilir). Hedef artık
  modele `HEDEF: X — kabul ölçütleri: [x] a; [ ] b` olarak gider; çipte
  `(2/5)` görünür. `promptLine` üzerinden **her oturuma** otomatik.
- **Görev sonrası bağlam temizliği** (`PostRunCompact` + ayar, varsayılan
  kapalı) ve **Bakım Yolu** ekranı: bağlam · hafıza · dosya · klasör · depolama
  tek sırada.

## Sıradaki işler (öneri)

| # | İş | Neden |
|---|---|---|
| p9 | Üye karnesi geçmişi (E1) | Ekip kalibrasyonu; koşu verisi zaten diskte |
| p10 | HANDOFF/FANOUT karnesi (E2) | Varsayılan modda görünürlük |
| p11 | Üye eklemlerinden eylem (E3) | Bilgi var, eylem yok |
| p12 | Hedef ↔ ekip bağı (E4) | Ölçütler artık var, koşuya bağlanmalı |
| p13 | Üye bütçesi (E5) | Maliyet kontrolü |
| p14 | Konsey ayar ekranı (E6) | Keşif yükü |
