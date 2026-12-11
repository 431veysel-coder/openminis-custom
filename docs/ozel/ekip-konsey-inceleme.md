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

## Sağlayıcı katmanı — ölçülmüş inceleme (2026-12-10)

| Katman | Satır |
|---|---|
| `provider/` toplam | **17 197** |
| `openai/OpenAIProvider.kt` | 4 395 |
| `anthropic/AnthropicProvider.kt` | 1 277 |
| `gemini/GeminiProvider.kt` | 708 |

**10 sağlayıcı türü**: anthropic · gemini · openAI · openRouter · xAI · kimiCode ·
githubCopilot · openAIResponses · antigravity · unsupported.

### S1 — Boşta kalma aşımı yalnız bir yolda okunuyordu *(düzeltildi)*

`ResponseIdleTimeoutSetting` (30–3600 sn, varsayılan 120) **yalnız OpenAI-uyumlu
Chat Completions** yolunda uygulanıyordu. Anthropic ve Gemini'de
`readTimeout(10, MINUTES)` **sabitti**:

- kullanıcı ayarlayamıyordu,
- uzun bağlam prefill'i ya da uzun akıl yürütme sessizliği 10 dakikayı aşınca
  istek "bağlantı ölmüş" gibi düşüyordu.

OkHttp okuma zaman aşımı her **bayt**ta sıfırlanır — yani ölçtüğü şey tam olarak
"parçalar arası sessizlik"tir. Ayar artık `LLMProvider` arayüzünde; üç sağlayıcı
da aynı değeri okuyor, taşıma zaman aşımı asla düşürülmüyor.

### S2 — `withIdleTimeout` tanımlı, **0 tüketici**

`LLMProvider.kt:201` akış bazlı boşta-kalma yardımcısı var (kanal üzerinden,
temiz). Hiçbir sağlayıcı çağırmıyor: üçü de bloke `readLine()` döngüsü kullanıyor.
Bugün işlevi OkHttp okuma zaman aşımı karşılıyor, ama bu **iki ayrı mekanizma**
aynı işi yapıyor — biri ölü. Ya bağlanmalı ya silinmeli.

### S3 — TTFB (ilk bayt) bütçesi yalnız OpenAI'da

`STREAM_TTFB_TIMEOUT_MS = 120 000` OpenAI yolunda ayrı bir bütçe. Anthropic ve
Gemini'de eşdeğeri yok; orada ilk bayt da genel okuma zaman aşımına bağlı.
Yerel/uzun-bağlam sağlayıcılarında ilk bayt 10 dakikaya kadar sürebilir.

### S4 — Model ailesi kavramı yok

Model kimliğinden marka çıkarma mantığı **11 ayrı yerde** prefix kuralı olarak
duruyor (`ThinkingLevelCatalog`, model API'leri, `ContextPolicy`). Tek bir
`ModelFamily` kaynağı yok; "bu model hangi aile" sorusunun tek cevabı bulunmuyor.
Aynı aile aynı tokenizer/thinking lehçesini paylaştığı için bu, tekrar eden
işin kaynağı.

### S5 — Sağlayıcı ailesi (protokol tablosu) yok

"Bu sağlayıcı thinking destekliyor mu, SSE mi, kota başlığı döndürüyor mu,
boşta aşımı ayarlanabilir mi" sorularının cevabı `when(providerType)` bloklarına
dağılmış. `ProviderType` yalnız görünen ad taşıyor.

### S6 — Sağlık yoklaması iyi, ama karar ile ölçüm ayrımı tek yönlü

`ModelHealthProbe` (240 satır) + `ModelHealth` sınıflandırması sağlam:
404/410 = GONE, 429 = RATE_LIMITED (ölü değil), eşzamanlılık 3 (yoklama
kendi kotasını yakmasın). Eksik: **aile düzeyinde** toplulaştırma yok — bir
aile ölüyse 30 model tek tek yoklanıyor.

## Üye ilişkileri — "rakip" kavramı (p16)

Kullanıcının istediği "üyeler arası rakipler / ekip düşmanları" bugüne kadar
role sıkıştırılmıştı: `critic` (eleştirmen) genel kanıyı tartıyordu ama
**belirli bir iddiayı çürütmekle görevli** bir üye yoktu.

Eklenen: **`adversary` (Rakip)** rolü —
- katalogda görünür (`TeamRoles`, "Rakip"),
- Türkçe/İngilizce eş adları çözülür (`rakip`, `düşman`, `karşıt`, `adversary`),
- kemeri **dar ve üretimsiz**: `browser_use`, `file_read`, `read_image`,
  `memory_get`, `note`, `verify`, `ask_teammate` — **`file_write` yok**.

Neden üretimsiz: itirazı yapan kişi aynı zamanda sonucu yazarsa çekişme
kaybolur; rakip, başka bir üyenin çıktısına karşı konumlanır.

Açık kalan (tasarım): **kalıcı rakip çifti** (üye A ↔ üye B) ve **ekip
düşmanlığı** hâlâ yok. Bugün çekişme rol düzeyinde; çift düzeyinde değil.

## Sıradaki işler (öneri)

| # | İş | Neden |
|---|---|---|
| p9 | Üye karnesi geçmişi (E1) | Ekip kalibrasyonu; koşu verisi zaten diskte |
| p10 | HANDOFF/FANOUT karnesi (E2) | Varsayılan modda görünürlük |
| p11 | Üye eklemlerinden eylem (E3) | Bilgi var, eylem yok |
| p12 | Hedef ↔ ekip bağı (E4) | Ölçütler artık var, koşuya bağlanmalı |
| p13 | Üye bütçesi (E5) | Maliyet kontrolü |
| p14 | Konsey ayar ekranı (E6) | Keşif yükü |
| p15 | Boşta aşımı üç sağlayıcıda *(düzeltildi)* | S1 |
| p16 | Rakip rolü *(eklendi)* | Üye ilişkileri |
| p17 | `withIdleTimeout` ya bağla ya sil (S2) | Ölü mekanizma |
| p18 | TTFB bütçesi Anthropic/Gemini (S3) | Zaman aşımı sınıfı |
| p19 | `ModelFamily` tek kaynak (S4) | 11 yerde prefix kuralı |
| p20 | Sağlayıcı protokol tablosu (S5) | `when(providerType)` dağınıklığı |
