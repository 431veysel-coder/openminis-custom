# Sürüm Notu — 1.15-ozel.60 / 37140

Tarih: 2026-12-01 · Dal: `ozel/60-f8-kapanis` · Zemin: `1.15-ozel.59` (37139)

---

## Ne değişti — kullanıcı ne görecek

### 1. Yarıda kalan koşular artık kaybolmuyor

Uygulama bir konsey koşusunun ortasında kapatılırsa (Android bellek baskısı,
süpürgeyle kapatma, çökme) **geriye hiçbir şey kalmıyordu**: koşu listesinde
görünmüyordu, çünkü sonuç dosyası (`run.json`) yalnız koşu **bitince**
yazılıyor.

Artık her turun sonunda tek satırlık bir iz diske yazılıyor (~200 bayt).
Uygulama yeniden açıldığında Konsey ekranında **"Yarıda kalan koşular"**
bölümü şunu söylüyor:

> Konsey · tur 3/5'te kesildi · 42 000 jeton · son yazım 12dk

Satır **tıklanamaz** — bilerek: koşunun sonucu yok, açılacak oda yok.
Tıklanabilir göstermek "sonuç var" vaadi olurdu; bu depoda kınanan sınıf.

İzler 7 günden eski olunca silinir: bir hafta önce kesilmiş bir koşuyu
"şimdi devam et" diye sunmak yanlış olurdu.

### 2. Jeton bütçesi uyarısı görünür oldu

Konsey koşusu jeton tavanının %80'ine gelince ofis şeridinde bir uyarı satırı
çıkıyor; tavan aşılınca koşu duruyor ve **sebep yazılıyor** ("Koşu bütçesi
doldu: 401 000 / 400 000 jeton…"). Önceden bu olay üretiliyordu ama hiçbir
yere yazılmıyordu — üreten vardı, gösteren yoktu.

### 3. Ajan serpintisi kapısı (iç bakım, kullanıcıya görünmez)

Kod içindeki `TODO/FIXME` izlerini üç kovaya ayıran bir denetim eklendi
(ölü / sahipsiz / dış referans) ve "hâlâ var" diyen eski yorumları işaretliyor.
İlk çalıştırmada **gerçek bir vakayı** yakaladı: bir yorum, bağlı olan bir
düğmeyi "TODO" diye anlatıyordu. Düzeltildi (H-021).

### 4. Kabuk bellek kapısı (F8)

Konsey üyeleri kabuk açarken cihazın boş belleği 600 MB'ın altındaysa yeni
kabuk **sıraya giriyor** (reddedilmiyor). 1 GB sert tavan, cihaz sınıfına göre
2/3/4 eşzamanlı slot.

---

## Ölçüm

| Kapı | Sonuç |
|---|---|
| Yerel `kapi.py` | 16/16 yeşil (serpinti: uyarı) |
| `RunJournalTest` | 5 vaka |
| `RoomContractTest` | +1 vaka (bütçe uyarısı Kat odasında) |
| Compile / Unit / APK | CI'da koşuyor |

---

## Bilinen sınırlar

- **Devam etme yok**: kesilen koşu *gösterilir*, kaldığı yerden **sürdürülmez**.
  Sürdürme, yarım turun yan etkilerini (görev panosu, üye çalışma alanları)
  yeniden kurmayı gerektirir; bilinçli olarak bu sürümün dışında.
- İz yalnız **tur sonunda** yazılır: tur ortasında ölüm, son tamamlanan turu
  gösterir — uydurma bir ara durum göstermekten iyidir.
- Serpinti kapısı yorumun **doğruluğunu** ölçmez, yalnız sahipliğini.

---

## Kayıtlar

- `H-021` — yorum, olmayan bir TODO'yu "hâlâ var" diye anlatıyordu
- `K-018` — ajan serpintisi ölçüldü, kapı uyarı seviyesinde
- Commit: `47bed62` (journal), `65ebaf4` (bütçe uyarısı kablolaması)
