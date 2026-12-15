# Model dağıtımı ve kullanım şeması

> Üretilir: `scripts/ozel/model-semasi.py`. Elle düzenlenmez.
> 17 ekip · 101 üye

## Koltuk kuralı

**Koltuk = hesap + model.** Aynı model iki hesapta iki koltuktur:
kota ayrı, limit ayrı. `modelCount` ile `accountModelPairs` bu yüzden
iki ayrı sayıdır.

## Sıra

1. Öncelik (yüksek önce)
2. Bağlam: 1M +40 · 200K +25 · 100K +12
3. Ücretsiz +5
4. Eşitlikte **az kullanılmış** önce (yük dağıtımı)
5. Meşgul model **en sona** düşer, atılmaz

## Rol dağılımı

| Rol | Üye |
|---|---|
| `analyst` | 21 |
| `engineer` | 11 |
| `synthesizer` | 10 |
| `researcher` | 9 |
| `security` | 7 |
| `data_engineer` | 6 |
| `documenter` | 5 |
| `tester` | 5 |
| `fact_checker` | 4 |
| `product` | 4 |
| `debugger` | 3 |
| `accessibility` | 3 |
| `critic` | 3 |
| `ux_designer` | 3 |
| `editor` | 2 |
| `privacy` | 2 |
| `reviewer` | 2 |
| `adversary` | 1 |

## Üye listesi

| Ekip | Üye | Rol |
|---|---|---|
| anayasa:arastirma | 👑 Araştırma Lideri | researcher |
| anayasa:arastirma | Pazar Araştırmacısı | researcher |
| anayasa:arastirma | Teknik Araştırmacı | researcher |
| anayasa:arastirma | Sentezci | synthesizer |
| anayasa:belge | 👑 Belge Lideri | documenter |
| anayasa:belge | Teknik Yazar | documenter |
| anayasa:belge | Sürüm Sorumlusu | documenter |
| anayasa:belge | Kaynak Doğrulayıcı | fact_checker |
| anayasa:belge | Çeviri Denetçisi | editor |
| anayasa:belge | Belge Küratörü | documenter |
| anayasa:isletim | 👑 İşletim Lideri | synthesizer |
| anayasa:isletim | Hafıza Bekçisi | analyst |
| anayasa:isletim | Gözcü Sorumlusu | debugger |
| anayasa:isletim | Bakım Sorumlusu | engineer |
| anayasa:isletim | Bütçe Sorumlusu | data_engineer |
| anayasa:isletim | Kullanıcı Temsilcisi | product |
| anayasa:karar | 👑 Genel Müdür | synthesizer |
| anayasa:karar | Operasyon Sorumlusu | analyst |
| anayasa:karar | Ürün Sorumlusu | product |
| anayasa:karar | Teknoloji Sorumlusu | engineer |
| anayasa:karar | Kalite Sorumlusu | tester |
| anayasa:karar | Güvenlik Sorumlusu | security |
| anayasa:risk | 👑 Risk Lideri | security |
| anayasa:risk | Tehdit Modelleyici | security |
| anayasa:risk | Gizlilik Denetçisi | privacy |
| anayasa:risk | Bağımlılık Denetçisi | reviewer |
| anayasa:risk | Erişilebilirlik Denetçisi | accessibility |
| anayasa:risk | Tedarik Zinciri Denetçisi | security |
| anayasa:risk | Kurtarma Planlayıcısı | engineer |
| anayasa:yazilim | 👑 Yazılım Lideri | engineer |
| anayasa:yazilim | Sistem Mimarı | engineer |
| anayasa:yazilim | Kotlin Geliştirici | engineer |
| anayasa:yazilim | Hata Ayıklayıcı | debugger |
| anayasa:yazilim | Kod Denetçisi | reviewer |
| anayasa:yazilim | Kod Editörü | editor |
| anayasa:yazilim | Performans Analisti | debugger |
| fise:borsa | 👑 Borsa Lideri | analyst |
| fise:borsa | Hisse Analisti | analyst |
| fise:borsa | Sektör Araştırmacısı | researcher |
| fise:borsa | Makro Analist | analyst |
| fise:borsa | Veri Mühendisi | data_engineer |
| fise:doviz | 👑 Döviz Lideri | analyst |
| fise:doviz | Kur Analisti | analyst |
| fise:doviz | Merkez Bankası İzleyicisi | researcher |
| fise:doviz | Veri Mühendisi | data_engineer |
| fise:doviz | Karşı Görüş Analisti | adversary |
| fise:grafik | 👑 Grafik Lideri | analyst |
| fise:grafik | Baş Teknik Analist | analyst |
| fise:grafik | Gösterge Analisti | analyst |
| fise:grafik | Mum ve Hacim Analisti | analyst |
| fise:grafik | Grafik Testçisi | tester |
| fise:haber | 👑 Haber Lideri | analyst |
| fise:haber | Haber Tarayıcı | researcher |
| fise:haber | Kaynak Doğrulayıcı | fact_checker |
| fise:haber | Etki Analisti | analyst |
| fise:haber | Sentezci | synthesizer |
| fise:kripto | 👑 Kripto Lideri | analyst |
| fise:kripto | Zincir Analisti | analyst |
| fise:kripto | Protokol Araştırmacısı | researcher |
| fise:kripto | Veri Mühendisi | data_engineer |
| fise:kripto | Güvenlik Analisti | security |
| fise:lider | 👑 FISE Lideri | synthesizer |
| fise:lider | Sinyal Denetçisi | fact_checker |
| fise:lider | Risk Sorumlusu | security |
| fise:sinyal | 👑 Sinyal Lideri | analyst |
| fise:sinyal | Sinyal Analisti | analyst |
| fise:sinyal | Kaynak Doğrulayıcı | fact_checker |
| fise:sinyal | Sentezci | synthesizer |
| fise:sinyal | İzleme Analisti | researcher |
| planlayici | 👑 Plan Lideri | synthesizer |
| planlayici | İş Çözümleyici | analyst |
| planlayici | Görev Bölücü | synthesizer |
| planlayici | Ekip Eşleştirici | product |
| planlayici | Kaynak Planlayıcı | researcher |
| planlayici | Plan Eleştirmeni | critic |
| planlayici | Bütçe Planlayıcı | data_engineer |
| planlayici | Risk Planlayıcı | security |
| planlayici | Kabul Ölçütü Yazarı | tester |
| sablon:android_app | 👑 Android Lideri | engineer |
| sablon:android_app | Android Mimarı | engineer |
| sablon:android_app | Kotlin Geliştirici | engineer |
| sablon:android_app | Compose Geliştirici | engineer |
| sablon:android_app | İzin Uzmanı | privacy |
| sablon:android_app | Cihaz Testçisi | tester |
| sablon:android_app | Erişilebilirlik Uzmanı | accessibility |
| sablon:android_app | Raporlayıcı | documenter |
| sablon:data_analysis | 👑 Veri Lideri | analyst |
| sablon:data_analysis | Veri Mühendisi | data_engineer |
| sablon:data_analysis | İstatistikçi | analyst |
| sablon:data_analysis | Görselleştirici | analyst |
| sablon:data_analysis | Eleştirmen | critic |
| sablon:data_analysis | Sentezci | synthesizer |
| sablon:product_design | 👑 Tasarım Lideri | ux_designer |
| sablon:product_design | Ürün Yöneticisi | product |
| sablon:product_design | UX Araştırmacısı | ux_designer |
| sablon:product_design | UI Tasarımcısı | ux_designer |
| sablon:product_design | Erişilebilirlik Uzmanı | accessibility |
| sablon:product_design | Kullanılabilirlik Eleştirmeni | critic |
| sablon:product_design | Teknik Uygulanabilirlik Uzmanı | engineer |
| sablon:product_design | Testçi | tester |
| sablon:product_design | Sentezci | synthesizer |

## Ölçülmeyen

Üyelerin **gerçek model ataması** burada yok: cihazda `TeamStore`
dosyalarında yaşıyor ve PRoot oraya erişemiyor. Uydurma kimlik
yazmak yerine boş bırakıldı. Ekranda görünür (Ekipler → ekip).
