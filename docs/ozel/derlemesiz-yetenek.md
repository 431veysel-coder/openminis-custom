# Derlemesiz yetenek — ne APK ister, ne istemez

> [p23 · 2026-12-11] Kullanıcının gözlemi: "bazı şeyleri derleme yapmadan da
> kullanabiliyoruz; gerekmedikçe derleme sistemini buna göre ayarlamalıyız."
> Bu belge o ayrımı yazılı hâle getirir. **Ölçülmüş sayılar** 2026-12-11'de
> bu cihazda alındı.

## Kural (tek cümle)

**Bir iş APK'sız yapılabiliyorsa APK'sız yapılır.** Derleme yalnız
*uygulamanın içinde çalışması gereken* kod için.

## Sınıflandırma

| Katman | Ne verir | Derleme | Nasıl eklenir |
|---|---|---|---|
| **Skill** | Yöntem bilgisi, kontrol listesi, uzmanlık | **YOK** | `/var/minis/skills/<ad>/SKILL.md` |
| **Python aracı** | Ölçüm, denetim, dönüştürme, rapor | **YOK** | `shared/araclar/*.py` |
| **Alpine paketi** | Dil, CLI aracı, kütüphane | **YOK** | `apk add <paket>` |
| **Termux paketi** | JVM, Android'e yakın araç | **YOK** | `apt install <paket>` (onay kartı) |
| **Zamanlanmış görev** | Tekrarlayan iş, hatırlatma | **YOK** | `minis-scheduled create` |
| **Uzaktan MCP** | Dış servis aracı | **YOK** | ayarlardan sunucu ekle |
| **Hafıza / kural** | Davranış, tercih, süreç | **YOK** | `GLOBAL.md`, günlük log |
| **Doküman** | Bilgi, tasarım, karar kaydı | **YOK** | `shared/bolumler/`, `docs/` |
| **İstem metni** | Modelin nasıl davranacağı | **YOK** | SOUL.md, rol/kural alanları |
| Compose ekranı | Yeni görünür arayüz | **VAR** | `ui/` + CI |
| Android izni / servisi | Kameraya, sensöre, arka plana erişim | **VAR** | manifest + CI |
| Sağlayıcı protokolü | Yeni LLM API'si | **VAR** | `provider/` + CI |
| Ajan döngüsü | Araç çağırma, planlama, doğrulama | **VAR** | `agent/` + CI |

## Ölçülen envanter (2026-12-11)

| Şey | Sayı |
|---|---|
| Skill | **70** |
| Python aracı (`shared/araclar`) | **11** |
| Alpine paketi (kurulu) | **347** |
| Termux paketi (kurulu) | **460** |
| Bağlam bölümü | **5** |

Yani bugün kullanılan yeteneklerin **büyük çoğunluğu** APK'da değil. Buna
rağmen önceki turlarda refleks "önce kod yaz, sonra derle" oldu — her tur
8–12 dakika CI.

## Karar akışı (yeni yetenek isteği geldiğinde)

1. **Veri mi, davranış mı?** → hafıza / kural / istem metni. Derleme yok.
2. **Dışarıdan çağrılabilir bir iş mi?** (ölçüm, dönüştürme, tarama, rapor)
   → Python aracı + kapı. Derleme yok.
3. **Hazır bir araç mı var?** → `apk search` / `apt search`, kur. Derleme yok.
4. **Zamanlanmış mı?** → `minis-scheduled`. Derleme yok.
5. **Uygulamanın İÇİNDE, kullanıcının elinde olmalı mı?** (ekran, düğme,
   bildirim, arka plan) → **ancak burada derleme**.

## Tuzaklar

- **Python aracı "uygulamada yok".** Kullanıcı onu görmez; yalnız ben
  çağırabilirim. Kullanıcının kendi başına kullanması gerekiyorsa bu madde
  5'e girer ve APK ister. Bu ayrımı kullanıcıya açıkça söyle.
- **Skill "kendiliğinden çalışmaz".** Yönlendirme gerekir (`skill-routing`).
- **Paket kurulumu kalıcı değil sanılabilir.** `apk add` rootfs içinde
  yaşar; rootfs sıfırlanırsa gider. Kalıcı olması gereken şey
  `shared/` altındaki betik olsun.
- **Derlemesiz iş "sınanmamış" demek değildir.** Python aracı da test
  ister (`--kendini-sina`); yoksa sessiz yanlış cevap üretir (bu depoda
  3 kez yaşandı).

## Neden bu kural CI maliyetinden daha önemli

Her turda tek derleme kuralı zaten var (toplu paket). Ama asıl kazanç
şu: **derleme gerektirmeyen iş, geri alınabilir.** Yanlış bir Python
aracını silmek 1 saniye; yanlış bir APK'yı geri almak yeni bir sürüm
demek.
