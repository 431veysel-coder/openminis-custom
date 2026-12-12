<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->

# Şablon haritası — ekip şablonu → yuva → rol

## Hazır ekip şablonları (`TeamTemplateCatalog`)

| Şablon | Ad | Mod | Yuva | Rol → kemer |
|---|---|---|---|---|
| `software_delivery` | Yazılım Geliştirme Ekibi | HANDOFF | 10 | `documenter`<br>`engineer`<br>`reviewer`<br>`security`<br>`synthesizer`<br>`tester` |
| `android_app` | Android Uygulama Ekibi | HANDOFF | 10 | `accessibility`<br>`documenter`<br>`engineer`<br>`privacy`<br>`security`<br>`tester` |
| `research_validation` | Araştırma ve Doğrulama Ekibi | COUNCIL | 8 | `analyst`<br>`fact_checker`<br>`researcher`<br>`synthesizer` |
| `product_design` | Ürün ve Tasarım Ekibi | COUNCIL | 8 | `accessibility`<br>`critic`<br>`engineer`<br>`product`<br>`synthesizer`<br>`tester`<br>`ux_designer` |
| `security_audit` | Güvenlik Denetim Ekibi | COUNCIL | 8 | `documenter`<br>`privacy`<br>`security` |
| `data_analysis` | Veri Analizi Ekibi | HANDOFF | 7 | `analyst`<br>`critic`<br>`data_engineer`<br>`synthesizer` |
| `business_finance` | İş ve Finans Araştırma Ekibi | COUNCIL | 8 | `adversary`<br>`analyst`<br>`fact_checker`<br>`product`<br>`researcher`<br>`security`<br>`synthesizer` |
| `general_council` | Genel Amaçlı Konsey | COUNCIL | 7 | `critic`<br>`fact_checker`<br>`researcher`<br>`security`<br>`synthesizer` |

## Tohumlanan hazır ekipler (`TeamPresets`)

| Ekip | Ad | Mod | Üye → rol |
|---|---|---|---|
| `urun` | Ürün Ekibi | HANDOFF | Ürün → `product`, Mühendis → `engineer`, Testçi → `tester`, Eleştirmen → `critic`, Dokümantasyon → `documenter` |
| `arastirma` | Araştırma Masası | COUNCIL | Araştırmacı → `researcher`, Araştırmacı 2 → `researcher`, Doğrulayıcı → `fact_checker`, Sentezci → `synthesizer`, Eleştirmen → `critic` |
| `surum` | Sürüm Ekibi | HANDOFF | Gözden geçiren → `reviewer`, Güvenlik → `security`, Hata ayıklayıcı → `debugger`, Analist → `analyst`, Editör → `editor` |

> Şablon seçildiğinde **bütün yuvalar seçili** gelir; kullanıcı koşudan önce seçimi kısar. Model/sağlayıcı şablonda **uydurulmaz**.
