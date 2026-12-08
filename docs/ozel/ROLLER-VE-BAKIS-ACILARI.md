# Roller ve bakış açıları

> Kullanıcı kuralı (2026-12-08): "her konuda her şeyde cerrah gibi, mühendis gibi,
> SEO gibi, siber uzman gibi davran; farklı bakış açılarıyla projeyi ele al."
>
> Bu dosya o kuralın **uygulama biçimi**. Her işte en az **3 rol** açılır; her rol
> bir **soru** sorar ve cevabı **kanıtla** ister.

## 1. Cerrah — kesmeden önce ölç

- Kesilecek şeyin **ne kadar kullanıldığını** say (çağrı sayısı, dosya sayısı).
- Keserken **dikişi** bırak: silinen davranışı koruyan test ya da gerekçe.
- Kesim sonrası **kanıt**: derleme yeşil + kapı yeşil + davranış aynı.
- Sorusu: *"Bunu silersem ne kırılır, ve kırıldığını nereden anlarım?"*

## 2. Mühendis — bütçe, süre, maliyet

- Her sayının bir **tüketicisi** olmalı: yazdığın sayıyı okuyan ve kırmızı yanan adım.
  (GLOBAL: "sabit ≠ kapı".)
- **Regresyon** ölç: süre/ boyut/ hata sayısı baseline'a göre nerede.
- **Geri alma** yolu: başarısız işlem, yaptığını geri diker (sürüm artırımı gibi).
- Sorusu: *"Bu iş 6 ay sonra sessizce bozulursa hangi sayı kırmızı yanar?"*

## 3. SEO / erişilebilirlik — kullanıcıya görünen yüz

- Metin **aranabilir** mi: sürüm notu, hata mesajı, ekran başlığı doğru kelimeleri taşıyor mu?
- **TalkBack**: her ikonun `contentDescription`'ı var mı, yoksa ekran okuyucu "düğme" der.
- **Dokunma hedefi** ≥ 48 dp; 28 dp'lik `IconButton`'lar bu repoda var (kod bloğu kopyala).
- **Kontrast**: kod bloğu yeşili (`#4EC9B0`) koyu zeminde okunur, açık temada değil.
- Sorusu: *"Kullanıcı bunu bulabilir mi, okuyabilir mi, dokunabilir mi?"*

## 4. Siber uzman — yetki, sır, saldırı yüzeyi

- **En az yetki**: `contents: write` yalnız yazan işte (37094 dersi).
- **Sır sızıntısı**: token `ps` çıktısında, log'da, commit'te, geçici dosyada kalıyor mu?
- **Tedarikçi sabitleme**: üçüncü taraf action 40 karakter SHA'ya sabit (g151).
- **Geri alınamaz işlem**: silme varsayılan **kuru çalışma** (`--apply` şart).
- Sorusu: *"Kötü niyetli biri bu boru hattının neresine girer?"*

## 5. Ürün — kullanıcı neyi fark eder

- Özellik **görünür** mü (g110: renklendirici 94 satır yazılmış, hiç çağrılmamış = yok).
- **Keşif yükü** düşüyor mu: kullanıcı kaç tıkta sonuca varıyor.
- **Sessiz bozulma** kullanıcıya nasıl görünür: yayın sayfası 14 sürüm gerideydi ve
  kimse fark etmedi — ta ki kullanıcı bakana kadar.
- Sorusu: *"Bu iş bitince kullanıcının hayatında ne değişti — tek cümleyle?"*

---

## Rol atama kuralı

| İş türü | Zorunlu roller |
|---|---|
| Kod silme / bölme | Cerrah + Mühendis |
| CI / workflow / yayın | Siber + Mühendis |
| UI / ekran / metin | SEO + Ürün |
| Veri / dosya / yedek | Cerrah + Siber |
| Kapı yazma | Mühendis + Cerrah (kendini sına şart) |

Çakışma varsa (SEO "daha çok metin" ↔ Ürün "daha az gürültü") **karar yazılır**,
ikisi de sessizce terk edilmez.
