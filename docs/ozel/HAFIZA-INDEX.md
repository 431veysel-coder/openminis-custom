# HAFIZA — giriş (tek okunacak dosya)

> **Kural:** model önce **yalnız bu dosyayı** okur (~1.2k jeton). Bir konu
> gerekiyorsa **o satırdaki dosyayı** açar, gerisini açmaz.
> Hiçbir şey silinmez, hiçbir şey sıkıştırılmaz. Bu dosya **dizin**dir, özet değil.
> Elle yazılır; her satır "hangi soruya cevap verir" sütunu taşır.

---

## 1. Kalıcı kurallar

| Konu | Hangi soruya cevap verir | Dosya |
|---|---|---|
| Çalışma kuralları | "Önce ne yapılır, onay istenir mi, ölçüm nasıl yapılır" | `kural/00-calisma.md` |
| Sınırlar | "Bu cihazda ne çalışmaz" (JVM yok, ping asar, PRoot sınırı) | `kural/01-sinirlar.md` |
| Dil ve biçim | "Çekirdek dil bilir mi, cümle nerede durur" | `kural/02-dil.md` |

## 2. Ürün (Minis X)

| Konu | Hangi soruya cevap verir | Dosya |
|---|---|---|
| Güncel durum | "Bugün ne bitti, ne açık, hangi sürüm" — **makineden üretilen** | `urun/DURUM.md` (kopya) |
| Ekip motoru | "Konsey nasıl çalışır, hangi mod var, üye nedir" | `urun/10-ekip.md` |
| Bağlam ve hafıza | "Bağlam nasıl ölçülür, devir nasıl olur, üç sayı nedir" | `urun/20-baglam.md` |
| Arayüz haritası | "Hangi ekran nerede, hangi çip ne yapar" | `urun/30-arayuz.md` |
| Kapılar ve CI | "Hangi denetim var, neden kırmızı, CI ne koşar" | `urun/40-kapilar.md` |

## 3. Kararlar

| Konu | Hangi soruya cevap verir | Dosya |
|---|---|---|
| Alınmış kararlar | "Bu böyle neden yapıldı" (gerekçesiyle) | `karar/00-kararlar.md` |
| Yanlış varsayımlar | "Bu yol denendi mi" — tekrar denememek için | `karar/10-yanlislar.md` |
| Açık sorular | "Kullanıcı neye karar vermeli" | `karar/20-sorular.md` |

## 4. İş kayıtları

| Konu | Hangi soruya cevap verir | Dosya |
|---|---|---|
| İş sırası | "Şimdi ne yapılacak, hangi iş hangisini bekliyor" (ağaç) | `is/00-sira.md` |
| Biten işler | "Bu iş bitti mi, kanıtı ne" | `is/10-bitti.md` |
| Ölçümler | "Sayı kaç, hangi komutla ölçüldü" | `is/20-olcumler.md` |

## 5. Konu başlıkları (ayrı projeler)

| Konu | Hangi soruya cevap verir | Dosya |
|---|---|---|
| Kripto sistemi | "Sinyal/portföy/airdrop durumu" | `kripto/00-giris.md` |
| Araştırma | "Hangi araç/skill denendi, sonucu ne" | `arastirma/00-giris.md` |
| Oturum bağlamları | "Geçmiş oturumların numaralı devir dosyaları" | `/var/minis/shared/bolumler/uygulama/INDEX.md` |

---

## Okuma protokolü (model için)

1. Bu dosyayı oku. Başka bir şey okuma.
2. Kullanıcının sorusu hangi **satıra** düşüyorsa yalnız o dosyayı aç.
3. Açtığın dosya yeterli değilse **oradan** bir alt bağlantı aç (en fazla 2 kademe).
4. Cevap verirken hangi dosyadan okuduğunu söyle — yanlış dosya okunduysa düzeltilebilsin.

## Yazma protokolü

- Yeni bilgi **kendi dosyasına** eklenir; bu dizin dosyasına yalnız yeni bir
  **konu** açıldığında satır eklenir.
- Bir dosya 300 satırı geçerse **bölünür** (silinmez): `20-baglam.md` →
  `20-baglam/01-olcum.md` + `20-baglam/02-devir.md`, ve üst dosya dizin olur.
- Her satır bir **kaynak** taşır (dosya, komut, commit, CI koşusu).
