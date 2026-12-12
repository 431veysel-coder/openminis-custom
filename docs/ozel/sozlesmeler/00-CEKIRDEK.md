<!-- ÜRETİLDİ: scripts/sozlesme_uret.py — elle düzenlemeyin -->

# 00 · Çekirdek — bütün sözleşmelerin ortak zemini

Bu dosya **kaynaktan üretilir** (`scripts/sozlesme_uret.py`): kanıt biçimleri ve kademeler `sozlesmeler.json`'dan okunur. Tek tek sözleşmeler bunu tekrar etmez, buraya bağlanır.

## 1. Kanıt biçimi — bir işin bittiğini ne gösterir

Kanıt **dört biçimden** biriyle yazılır; düz cümle kanıt değildir.

| Biçim | Nasıl yazılır | Örnek |
|---|---|---|
| `komut:` | `komut: <komut>` + çıktısının ölçülebilir satırı | — |
| `test:` | `test: <sınıf>` + geçen/toplam sayısı | — |
| `dosya:` | `dosya: <yol>:<satır>` — iddia kodda orada duruyor | — |
| `kosu:` | `kosu: <CI koşu no>` + sonuç | — |

### Reddedilen kanıtlar

Aşağıdaki ifadeler **kanıt sayılmaz** — ölçüm değil, izlenim:

`derlendi`, `testler gecti`, `calisiyor`, `kontrol ettim`, `ok`, `tamam`

## 2. Kademe

Her sözleşmenin bir ağırlığı var; kapatma koşulu buna göre.

| Kademe | Ad | Ne zaman |
|---|---|---|
| `K0` | küçük | — |
| `K1` | normal | — |
| `K2` | sürüm | — |

## 3. Defter (JSONL)

Kayıtlar tek bir **append-only JSONL** dosyasına yazılır (`docs/ozel/log.jsonl`); kanal alanıyla ayrılır (`log.py`: 11 kanal, hash zincirli). Ayrı ayrı dosya açmak, her birine kendi biçimini verir ve üç ay sonra hiçbiri diğeriyle konuşamaz.

| Kural | Ne demek |
|---|---|
| Append-only | Geçmiş satır silinmez; düzeltme yeni satırla olur |
| Hash zinciri | Her satır öncekinin özetini taşır; sessiz silme görünür olur |
| Kanal | `kanal` alanı: ölçüm, karar, hata, sürüm, … |
| Sır yok | Değer değil **ad** yazılır (`IZN` sözleşmesi İ4) |

## 4. Bitiş kapısı

Bir iş 'bitti' sayılmadan önce dört soru:

| # | Soru | Kapı |
|---|---|---|
| 1 | Kanıt biçimlerden biriyle yazıldı mı? | `iddia-denetim` |
| 2 | İddia defterde kayıtlı mı, kanıt komutu çalışıyor mu? | `iddia-denetim --calistir` |
| 3 | Harita/atlas/yaşam sayfaları tazelendi mi? | `harita`, `atlas`, `yasam` |
| 4 | Sürüm iddiası gerçek sürümle aynı mı? | `surum-iddia` |

## 5. Bağ zorunluluğu

Her sözleşme en az bir bağ kurar; bağsız sözleşme ölü ağırlıktır. Bağ grafiği: [`BAGLANTI.md`](BAGLANTI.md). Tam liste: [`DIZIN.md`](DIZIN.md).
