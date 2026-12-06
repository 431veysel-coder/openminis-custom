# ÖLÇÜM — Ubuntu konuğu, JVM ve kurulum süreleri (2026-12-06)

> Yer: Minis sandbox (Alpine aarch64 PRoot, `-0` sahte kök). Yöntem: ubuntu-base
> kök dosyası açıldı, `chroot` ile konuğa girildi. **Uygulamanın kendi PRoot
> yolu değil** — farkı aşağıda 4. maddede yazılı.

| # | Ölçüm | Sonuç |
|---|---|---|
| 1 | `ubuntu-base-24.04.3-base-arm64.tar.gz` indirme | 29 865 086 bayt · **28.5 s** (≈1.05 MB/s) |
| 2 | Açılmış boyut | **105 MB** (ölçülen; tahmin 110'a yakın) |
| 3 | Tar çıkarma | **5.0 s** |
| 4 | `apt-get update` (ports.ubuntu.com, main+universe+updates) | **29 s** |
| 5 | `apt-get install openjdk-21-jdk-headless gradle unzip` (getir+aç) | **146 s** · disk **1.1 GB** |
| 6 | **JVM çalışıyor mu** | **EVET** — OpenJDK 21.0.13.1, `java -version` **0.127 s** |
| 7 | dpkg postinst | **BAŞARISIZ** — `/dev/pts` ve `/proc` yok (`posix_openpt`) |

## En önemli iki bulgu

**(a) JVM gerçekten çalışıyor.** Alpine musl'da `java` açılmıyordu; glibc konuğunda
0.13 saniyede açılıyor. "Bu cihazda JVM imkânsız" sınırı **libc seçiminden**
kaynaklıydı — artık ölçülmüş bir gerçek, varsayım değil.

**(b) Konuk `/dev` ister.** dpkg/apt postinst betikleri `posix_openpt` çağırıyor ve
`/dev/pts` olmadan ölüyor; `/proc` de yok. Uygulamanın PRoot yolu `/dev`, `/proc`,
`/sys` **zaten bağlıyor** (PRootArgv) — yani uygulama içinde bu hata çıkmaz, ama
`/dev/pts` ayrıca doğrulanmalı (bugün `-b /dev` var; `pts` onun içinde gelir).

## Ne ölçülmedi (ve neden)

`gradle assembleDebug` süresi **ölçülmedi**: gradle paketi postinst'i `/dev/pts`
olmadan yapılandırılamadı, ayrıca depo kopyası + gradle daemon + aapt2 gerekir.
Bu ölçüm **uygulamanın kendi spawn yoluyla** yapılmalı (g68).

## Karar etkisi

- Ubuntu **teknik olarak mümkün** ve konuk hızlı (apt update 29 s, çıkarma 5 s).
- Kurulum maliyeti: 30 MB indirme + 105 MB disk; +jdk/gradle = **1.1 GB**.
- JVM süresi bilinmeden "yerel derleme yaparız" denmez. Kalan tek sayı bu.

## Temizlik

Ölçüm dosyaları (`/tmp/ubuntu`, `/tmp/jdk`, `.tar.gz`, ≈1.2 GB) silindi;
sayılar bu belgede.

---

## EK ÖLÇÜM (aynı gün, g68) — iki engelin çözümü

| # | Ölçüm | Sonuç |
|---|---|---|
| 8 | `/dev/pts` durumu (cihaz) | **BAĞLI ama açılamıyor**: devpts `mode=600`, `ls /dev/pts` → Permission denied (SELinux untrusted_app) |
| 9 | apt + `-o APT::Command::Debian::No-Pty=true` | **ÇALIŞTI** — `apt-get install jq` **5 sn**, `jq --version` → `jq-1.7` |
| 10 | `dpkg --configure openjdk-21-jre-headless` | **DÜŞTÜ**: "the java command requires a mounted proc fs (/proc)" |
| 11 | chroot'ta `/proc` bağlama | **İMKÂNSIZ** — `mount --bind` → "Function not implemented" (PRoot emülasyonu) |
| 12 | jdk paketi getir+aç (No-Pty) | 87 sn, disk 724 MB |

**Sonuç:** apt'nin pty engeli **çözüldü** (No-Pty bayrağı koda işlendi). Java
kurulumunun son engeli `/proc`; uygulamanın PRoot yolu `/proc`'u bağlıyor, bu
yüzden doğrulama **cihazda** yapılmalı — sandbox chroot'unda mount yok, ölçüm
burada bitiyor. "Sandbox'ta ölçüldü" demek bu adım için yanlış olurdu.

**Gradle `assembleDebug` süresi hâlâ ölçülmedi** — jdk configure /proc'a takıldı.
Sıradaki adım: cihazda misafir içinde ölçüm (g68 kalanı).
