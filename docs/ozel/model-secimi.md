# Model seçimi — ölçülmüş döküm (2026-12-13)

> Ölçüm: 33 modelin hepsine gerçek istek atıldı (`minis-model-use run`),
> ardından adaylar **sıralı** olarak gecikme için ölçüldü.
> Paralel ölçüm kirli çıktı (aynı sağlayıcıya 8 istek → kuyruk, birçoğu tam
> 82.7 s); aşağıdaki süreler tek tek koşulmuş ölçümlerdir.

## Durum: 33 model · 25 çalışıyor · 8 hatalı

### Çalışmayanlar (nedeniyle)

| Model | Sağlayıcı | Hata | Karar |
|---|---|---|---|
| DeepSeek V4.1 Flash | NVIDIA NIM 1 | **410 Gone** | listeden çıkar |
| Kimi K2.6 | NVIDIA NIM 1 | **410 Gone** | listeden çıkar |
| Llama 3.1 Nemotron Ultra 253B | NVIDIA NIM 1 | **410 Gone** | listeden çıkar |
| Qwen Image | NVIDIA NIM 1 | 404 (görsel üretim yolu yok) | listeden çıkar |
| Qwen Image Edit | NVIDIA NIM 1 | 404 | listeden çıkar |
| Z AI GLM 5.3 Flash | NVIDIA NIM 1 | 120 s TTFB yok | beklet |
| GLM 5.3 | evren 1 | 503 "model dolu" | evren 2 kopyası çalışıyor, yedek |
| Gemini 3.6 Flash | Google | 503 (sağlayıcı tarafı) | beklet |

**Not:** evren 1'deki GLM 5.3 sürekli 503 veriyor ama **evren 2'deki kopyası
çalışıyor** — aynı model, iki sağlayıcı. Yedekliliğin değeri burada görünüyor.

### Çalışanlar — sıralı gecikme (aynı görev: "yalnızca 4 yaz")

| # | Model | Sağlayıcı | Süre | Hız | Not |
|---|---|---|---|---|---|
| 1 | Gemini 3.5 Flash Lite | Google | **0.7 s** | — | en hızlı |
| 2 | Poolside Laguna Xs 2.1 | NIM 2 | 1.3 s | — | |
| 3 | Nemotron 3 Ultra 550b | NIM 1 | **3.4 s** | 9.5 tok/s | 550b'ye göre çok hızlı |
| 4 | Nemotron 3.5 Lightning 30b | NIM 2 | 4.4 s | 38 tok/s | en yüksek tok/s |
| 5 | Minimax M3.1 Flash | NIM 1 | 12.7 s | 3.8 tok/s | 1M ctx, video |
| 6 | Qwen3.8 Flash Next | evren 1 | 14.7 s | 3.1 tok/s | görüntü |
| 7 | DeepSeek V4.1 Flash | evren 2 | 16.6 s | 2.6 tok/s | 1M ctx |
| 8 | DeepSeek V4.1 Flash | evren 1 | 22.4 s | 2.1 tok/s | 1M ctx |
| 9 | GLM 5.3 | evren 2 | 42.3 s | 1.9 tok/s | 524k ctx |
| 10 | Kimi K3.1 Pro | NIM 1 | 51.3 s | 1.8 tok/s | derin düşünme (93 tok) |
| 11 | Gemini 3.8 Flash | Google | 55.7 s | 1 tok çıktı | düşünme bütçesi büyük |

> "flash" adı **hız demek değil**: DeepSeek/GLM/Qwen "flash" varyantları 15-45 s
> sürüyor. Tek istisna Gemini Flash Lite (0.7 s).

---

## Rol kademesi → model ataması

Kademe, `TeamPresets.tierFor(role)` ile rolden gelir; model bu tablodan seçilir.

### REASONING — planlama · eleştirmen · sentez · güvenlik · mimar · hata ayıklama · inceleme · doğrulama

| Sıra | Model | Neden |
|---|---|---|
| 1 | **Nemotron 3 Ultra 550b** (NIM 1) | 3.4 s — güçlü modelin en hızlısı. Eleştirmen/denetçi gibi çok tur dönen roller için tek pratik seçim. |
| 2 | Kimi K3.1 Pro (NIM 1) | Derin düşünme; yavaş ama sentez/son söz için |
| 3 | DeepSeek V4.1 Flash (evren 2) | 1M ctx; uzun belge okuyan roller (mimari, kod inceleme) |

### BALANCED — araştırma · test · analiz · veri · UX · erişilebilirlik

| Sıra | Model | Neden |
|---|---|---|
| 1 | **Qwen3.8 Flash Next** (evren 1) | 15 s, görüntü girişi, 262k ctx |
| 2 | Minimax M3.1 Flash (NIM 1) | 13 s, 1M ctx, video girişi |
| 3 | DeepSeek V4.1 Flash (evren 1) | 1M ctx, en güvenilir aile |

### FAST — belge · biçimlendirme · özet · editör

| Sıra | Model | Neden |
|---|---|---|
| 1 | **Gemini 3.5 Flash Lite** | 0.7 s — biçimlendirme/özet için birebir |
| 2 | Nemotron 3.5 Lightning 30b (NIM 2) | 38 tok/s, uzun çıktı yazımı |
| 3 | Poolside Laguna Xs 2.1 (NIM 2) | 1.3 s |

### Özel yetenekler

| İş | Model |
|---|---|
| Görüntü analizi | Gemini 3.8 Flash (1M ctx) → yedek: Kimi K3.1 Pro |
| Video | Minimax M3.1 Flash (NIM 1) |
| İçerik güvenliği | Nemotron 3.5 Content Safety |
| Ses | Gemini 3.7 / 3.8 Flash (audio girişi) |

---

## Kritik bulgu: kademe çıkarımı isimle yapılıyor ve yanılıyor

`TeamPresets.inferTier()` model **adına** bakıyor: içinde `-pro`, `ultra`,
`o3` varsa REASONING; `flash`, `mini`, `lite`, `nano`, `small` varsa FAST.

Ölçülen sonuç (16 çalışan model üzerinde):

| Kademe | Ad heuristiği ne diyor | Gerçek |
|---|---|---|
| REASONING | **2** (Kimi Pro, Nemotron Ultra) | 3 makul aday |
| FAST | **9** (DeepSeek, Qwen, GLM, Minimax, Gemini hepsi) | 3 |
| BALANCED | 5 | kalan |

Sonuç: **eleştirmen, sentezci, güvenlik, mimar, hata ayıklayıcı** rollerinin
hepsi tek sağlayıcıya (NVIDIA NIM 1) düşer; `deepseek-v4.1-flash` — 1M bağlamlı
ana modelimiz — "hızlı" sayılır ve belge yazımına atanır.

Düzeltme: aile tablosu + ölçüm. Aşağıdaki `tierForModel` bunu yapar.

```kotlin
// Ad değil AİLE + ölçüm. Yeni model eklenince buraya bir satır yazılır;
// yazılmazsa eski isim heuristiğine düşer (uyarı loglanır).
reasoning: kimi-k3.1-pro, nemotron-3-ultra, gemini-3.8-flash, deepseek-v4.1-flash(>200k ctx)
balanced : qwen3.8-flash-next, minimax-m3.1-flash, glm-5.3, gemini-3.7-flash
fast     : gemini-3.5-flash-lite, gemini-3.1-flash-lite, laguna-xs, lightning-30b, inkling-2-small, nano-omni
```

---

## Model grubu önerisi (uygulamaya yazılacak)

`Default Models` grubu bugün 41 üye taşıyor ve içinde **410 dönen 3 model**,
**404 dönen 2 model** var. Yedek zincirinde ölü model olması, sıradaki sağlıklı
modele geçmeyi geciktirir.

Öneri (12 üye, kademe sırasıyla):

1. Nemotron 3 Ultra 550b — NIM 1
2. DeepSeek V4.1 Flash — evren 2
3. Kimi K3.1 Pro — NIM 1
4. Qwen3.8 Flash Next — evren 1
5. Minimax M3.1 Flash — NIM 1
6. DeepSeek V4.1 Flash — evren 1
7. GLM 5.3 — evren 2
8. Gemini 3.8 Flash — Google
9. Gemini 3.5 Flash Lite — Google
10. Nemotron 3.5 Lightning 30b — NIM 2
11. Poolside Laguna Xs 2.1 — NIM 2
12. DeepSeek V4.1 Flash — evren 1 (ikinci kopya kaldırılacaksa 11'e iner)

**Çıkarılacaklar:** NIM 1'deki DeepSeek V4.1, Kimi K2.6, Llama 3.1 Nemotron
Ultra 253B (410); Qwen Image, Qwen Image Edit (404); evren 1 GLM 5.3 (503 sürekli).
