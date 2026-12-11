# Performans: nereye native, nereye değil

> [p24 · 2026-12-11] Kullanıcı: "hızlandırmak için Rust bölümünü
> kullanabiliriz, ya da daha iyi daha hızlı bir dil varsa onu kullanabiliriz;
> hızlı olmasını istediğimiz bölümleri buraya taşıyabiliriz."
>
> Bu belge **tahmin değil ölçüm** içerir. Bütün sayılar bu cihazda alındı.

## Ölçüm yöntemi

`Bench.kt` (bu depoda `shared/workspace/`): Termux JDK 21, arm64, JIT ısınması
200 tur, ölçüm 300 tur, iki metin boyu. Fonksiyon `ContextPolicy.kt`'den
**birebir kopya** — benchmark üretimden kopmasın diye.

| 195 KB metin, 300 çağrı | µs/çağrı | Hız | Not |
|---|---|---|---|
| `estimateTokens` (çıplak) | **372** | 1,00× | JIT 510 MB/s |
| char döngüsü (`codePointAt` yok) | **326** | 1,14× | **native'in tavanı** |
| önbellek (uzunluk + hashCode) | **0,81** | **458×** | 50 satır Kotlin |

## Sonuç 1 — native burada tavan yapıyor

Elle yazılmış en iyi varyant **%12** kazandırıyor. Rust/C++ de bu sınıra
takılır: iş **tek geçişli sayaç**, bellek bant genişliğine bağlı değil, ART
JIT zaten iyi. Native, ancak **SIMD/kriptografi/sıkıştırma** gibi vektörleşen
ya da JVM'in yavaş olduğu işlerde fark yaratır.

## Sonuç 2 — asıl kazanç algoritmada

Önbellek **%99,8**. Aynı metin tekrar sayılmıyor. `RequestContextBuilder.kt:203`
aynı geçmişi iki kez sayıyordu → ikincisi artık bedava.

**Kural: önce algoritma, sonra dil.** Bu depoda 3 kez aynı şey yaşandı
(olu-cekirdek 229→4 sn, tarama-onbellek 1,6×, şimdi bu) — kazanç hep
algoritmadan geldi, dilden değil.

## Sonuç 3 — zaten düzeltilmiş sıcak noktalar var

`StreamingMarkdownText.kt` (satır ~4193) kendi belgeliyor: inline/math regex
**hang yığınlarının %81'iydi**, artımlı ayrıştırmayla çözüldü
(`inlineIncremental`, güvenli sınır + ön ek önbelleği). `ChatSearchEngine`'de
kod noktası başına fold önbelleği var.

**Bu iki yolu native'e taşımak = çözülmüş problemi yeniden çözmek.** Ayrıca
5036 satırlık markdown ayrıştırıcısını port etmek en büyük risk, en küçük
kazanç.

## Uygulama zaten native kullanıyor

```
libpty_bridge.so · libminis_crash_handler.so · libjieba_jni.so · libproot-loader.so
```

`JiebaEngine` (Çince tokenizasyon) zaten JNI. Yani "Rust eklersek yeni dünya"
değil — mevcut NDK hattına **ikinci bir toolchain** eklemek olur.

## Karar kuralı — native'e ancak ÜÇÜ birden

1. **Ölçümde kanıtlı sıcak nokta** (JankDiag / ContentDiag / benchmark sayısı;
   "hissediyorum" yetmez).
2. **Saf fonksiyon** — Android API'si yok, iki tarafta test edilebilir.
3. **Algoritmik kazanç tükendi** — önbellek/artımlılık/tek geçiş denendi ve
   yetmedi.

Üçü sağlanmıyorsa **Kotlin'de kal**.

## Dil tablosu (bizim maliyetlerimizle)

| Dil | Kazanç sınıfı | Maliyet | Hüküm |
|---|---|---|---|
| **Kotlin + önbellek** | algoritmaya bağlı, %99 ölçüldü | ~0 | **varsayılan** |
| Rust | bellek güvenli, `catch_unwind` | CI +6-10 dk, ABI başına +0,5-2 MB | **ancak kural 3 sağlanırsa** |
| C/C++ | en olgun NDK | bellek güvenliği yok (çökme = sohbet geçmişi riski) | **hayır** |
| Zig | C ABI temiz | toolchain yok, ekosistem yok | **hayır** |
| `kotlinx-serialization` | 2159 `org.json` çağrısı | 2159 yeri gezmek | **ayrı proje** |

## Açık kalan (dürüstçe)

- `org.json` çağrı sayısı **2159**; büyük araç çıktılarında gerçek sıcak nokta
  olabilir. **Ölçülmedi** — bu belge onu iddia etmiyor.
- JankDiag canlı akışta `parse(off-main) n=0` gösterdi: ölçülecek yük henüz
  üretilmedi. Uzun bir oturumda tekrar bakılmalı.
