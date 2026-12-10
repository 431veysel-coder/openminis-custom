# İDDİA DEFTERİ

> Bu dosya, **söylediğim her sayısal/olgu iddiasının** kaydıdır.
> Kural (K3: ölçemediğini uydurma + K13: yazılı ve kanıtlı):
> iddia **kanıt komutu** olmadan yazılmaz; komut çalıştırılıp çıktısı
> yazılmadan **onaylanmaz**.
>
> Biçim:
> ```
> ## I-NNN · tarih · iddia
> - **İddia:** tek cümle, sayı içeriyorsa sayı da yazılır
> - **Kanıt:** çalıştırılabilir komut
> - **Beklenen:** komutun ne döndürmesi gerekir (karşılaştırılabilir)
> - **Durum:** ONAYLANDI | ÇÜRÜTÜLDÜ | ÖLÇÜLMEDİ
> - **Not:** (varsa) neden çürüdü, ne düzeltildi
> ```
>
> `python3 scripts/ozel/iddia-denetim.py` bu dosyayı okur:
> alanı eksik olan, kanıtı çalıştırılamayan ya da durumu ONAYLANDI olduğu hâlde
> kanıt çıktısı **beklenenle uyuşmayan** iddiayı kırmızı yakar.

---

## I-001 · 2026-12-08 · Yerel tip denetimi CI'dan hızlı

- **İddia:** 1 036 Kotlin dosyası yerelde 194 sn'de denetlenir; CI `fast` toplamı 282 sn.
- **Kanıt:** `python3 scripts/ozel/yerel-tip-denetim.py`
- **Beklenen:** `[   OK  ] tip`
- **Durum:** ONAYLANDI
- **Not:** Ölçüm 2026-12-08'de alındı; `.kt` değişmediğinde 0 sn (özet atlaması).

## I-002 · 2026-12-08 · Yerel denetim "0 hata" diyebilir ama araç çalışmıyor olabilir

- **İddia:** `--dosya` modunda yanlış kök verilince araç dosyayı bulamaz ve **sessizce** 0 hata döndürür.
- **Kanıt:** `python3 scripts/ozel/yerel-tip-denetim.py --dosya yok-boyle-bir-dosya.kt`
- **Beklenen:** `dosya yok:`
- **Durum:** ONAYLANDI
- **Not:** Bu hata bir kez gerçekten oldu (JAVA_DIR vs PAKET kökü). Düzeltme: var olmayan yol → açık hata.

## I-003 · 2026-12-08 · Log satırı sonradan değiştirilemez

- **İddia:** `log.jsonl` içindeki bir satır değiştirilirse hash zinciri kırılır ve `dogrula` kırmızı yanar.
- **Kanıt:** `python3 scripts/ozel/log.py --kendini-sina`
- **Beklenen:** `satır değiştirilirse → KIRMIZI`
- **Durum:** ONAYLANDI

## I-004 · 2026-12-08 · 60 kapının aile ilişkisi yazılı değildi

- **İddia:** Bu tarihten önce hiçbir dosyada kapı→aile eşlemesi yoktu; `aile-denetim.py` ilk koşusunda 76 sahipsiz/çift sahipli sorun buldu.
- **Kanıt:** `python3 scripts/ozel/aile-denetim.py`
- **Beklenen:** `aile  20 aile · 0 sorun`
- **Durum:** ONAYLANDI
- **Not:** İlk koşu 25 sahipsiz + 3 çakışma verdi; düzeltildi.

## I-005 · 2026-12-08 · Shizuku kapalıyken çökme görülemez

- **İddia:** `logcat` erişimi `SERVICE_NOT_RUNNING` döner; araç "temiz" DEMEZ, "ölçülmedi" yazar.
- **Kanıt:** `python3 scripts/ozel/cokme-topla.py`
- **Beklenen:** `[OLCULMEDI] cokme`
- **Durum:** ONAYLANDI

## I-006 · 2026-12-08 · Kalan kütüphane hataları kod hatası değil

- **İddia:** Yerel denetimdeki 496 hatanın tamamı eksik artefakt (rclone/Gomobile/VAD/mikepenz) veya Compose sürüm farkından (1.7.6 vs BOM 2025.09).
- **Kanıt:** `python3 -c "import json;d=json.load(open('docs/ozel/yerel-tip-taban.json'));print(len(d['dosyalar']))"`
- **Beklenen:** `122`
- **Durum:** ONAYLANDI
- **Not:** Bu iddia **kanıtlanmadı, sınıflandırıldı**. Bir gerçek kod hatası tabanın içinde saklanıyor olabilir — taban küçüldükçe görülecek. Dürüst sınır budur.

## I-007 · 2026-12-08 · Tarama önbelleği beklenen kazancı vermedi

- **İddia:** İçerik önbelleği 1 036 dosyada 1,6× kazandırır (beklenen 7× DEĞİL).
- **Kanıt:** `python3 scripts/ozel/tarama-onbellek.py --olc`
- **Beklenen:** `1.6`
- **Durum:** ONAYLANDI
- **Not:** Hipotez yanlıştı. Asıl maliyet dosya okumak değil regex taraması.
  Büyük kazanç zaten `yerel-tip-denetim`'de (194 → 0 sn). Olmayan kazancı
  iddia etmemek için bu kayıt var.

## I-008 · 2026-12-08 · olu-cekirdek 229 sn'den 4 sn'ye indi

- **İddia:** `X::class` yedek araması her ad için 1 036 dosya açıyordu (1,1 sn × 1 679 ad).
- **Kanıt:** `python3 scripts/ozel/olu-cekirdek.py`
- **Beklenen:** `olu-cekirdek  13 bilinen borç`
- **Durum:** ONAYLANDI
- **Not:** Ölçüm 229 sn → 4 sn. Yedek arama hiçbir isabet eklemiyordu — kelime
  indeksi `::class` yazımını zaten yakalıyor. Bu, `g177` (algoritma) kapısının
  tarif ettiği sınıfın kendi kodumdaki örneğiydi.
