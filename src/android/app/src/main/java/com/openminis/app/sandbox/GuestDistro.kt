package com.openminis.app.sandbox

/**
 * [2026-12-06 · g54] **Konuk dağıtımı — tek seçim noktası.**
 *
 * ## Neden bu arayüz
 *
 * Ölçüm: `apk` (Alpine paket yöneticisi) **14 dosyada 49 yerde** elle yazılı.
 * Ubuntu desteği eklemek, her birine `if (isUbuntu)` serpmek demek olurdu; bu
 * depoda aynı hata bir kez yaşandı (bağlam eşikleri 5 yerde, biri değişince
 * diğerleri sessizce eski kaldı — g35). Kural: **aynı kavram iki yerde
 * yaşıyorsa, kararı veren tek yer olur.**
 *
 * ## Ne arayüzde, ne değil
 *
 * Arayüz yalnız **dağıtıma göre değişen** şeyleri taşır: paket yöneticisi
 * komutları, ayna ana bilgisayarı, kök dizin adı, libc kimliği, kök olmayan
 * kullanıcı profili. Çalışma alanı, DNS, tar, seccomp gibi **jenerik** parçalar
 * buraya girmez — onlar zaten iki dağıtımda aynı.
 *
 * ## Davranış değişmezliği
 *
 * Bu turda yalnız `AlpineDistro` var ve ürettiği komut **birebir** bugünkü
 * metinle aynı (`apk update >/dev/null 2>&1; apk add --no-cache …`). Amaç
 * geçişi kolaylaştırmak; bu turda hiçbir davranış değişmiyor. Ubuntu sınıfı
 * (g55) eklendiğinde yalnız bu dosyaya bir uygulama daha yazılır.
 */
interface GuestDistro {

    /** Kısa kimlik; dosya adı/tercih anahtarı olarak kullanılabilir. */
    val id: String

    /** Ekranda görünen ad. */
    val displayName: String

    /** Kök dosya sisteminin `filesDir` altındaki adı. */
    val rootfsDirName: String

    /** libc kimliği — "musl" | "glibc". Teşhis ekranlarında ayırt edici. */
    val libc: String

    /** Paket aynasının ana bilgisayarı (teşhis + ayar ekranı). */
    val mirrorHost: String

    /** Kurulu paketleri tazeleyen komut; çıktısı yutulur. */
    fun refreshIndexSilently(): String

    /** Paket kurulum komutu. [packages] çağıran tarafından doğrulanmış olmalı. */
    fun installCmd(packages: List<String>): String

    /** Paket kaldırma komutu. */
    fun removeCmd(packages: List<String>): String

    /**
     * Kök olmayan kimlik gerekiyor mu?
     *
     * Ölçülmüş: Termux'un `apt`/`apt-get`'i kök olarak çalışmayı kalıcı olarak
     * reddediyor ("Ability to run this command as root has been disabled
     * permanently"), bu yüzden o komutlar `-i <kullanıcı>` ile koşuyor. Alpine
     * `apk`'sı kök ister (`-0`).
     */
    fun needsNonRootIdentity(command: String): Boolean { return false }

    /** Kök olmayan kimlik adı (yalnız [needsNonRootIdentity] true ise). */
    val nonRootUser: String get() = ""
}

/**
 * Alpine (musl) — **bizim bugünkü ve varsayılan** konuğumuz.
 *
 * Komutlar `TermuxLayer`'daki bugünkü metinlerle aynı; taşınma davranışı
 * değiştirmedi (bkz. `DistroTest`).
 */
object AlpineDistro : GuestDistro {
    override val id = "alpine"
    override val displayName = "Alpine Linux"
    override val rootfsDirName = "alpine-rootfs"
    override val libc = "musl"
    override val mirrorHost = "dl-cdn.alpinelinux.org"

    override fun refreshIndexSilently(): String = "apk update >/dev/null 2>&1"

    override fun installCmd(packages: List<String>): String =
        "${refreshIndexSilently()}; apk add --no-cache ${packages.joinToString(" ")} 2>&1"

    override fun removeCmd(packages: List<String>): String =
        "apk del ${packages.joinToString(" ")} 2>&1"
}

/**
 * Ubuntu 24.04 LTS (glibc) — **indirmeli** konuk (g55).
 *
 * ## Neden var
 *
 * Ölçüldü (2026-12-06): Alpine musl'da `java` açılmıyor; aynı cihazda Ubuntu
 * glibc konuğunda OpenJDK 21 **0.127 s**'de çalıştı. Yerel derleme (ve JDK'ya
 * bağlı her araç) bu dağıtımda mümkün. APK'ya gömülmez, çalışma anında iner.
 *
 * ## Komut farkları — ölçülmüş, tahmin değil
 *
 * - **`/dev/pts` yoksa apt ölür** — ölçüldü (2026-12-06): apt log yazmak için
 *   bir pty açar ve Android'de devpts `mode=600` olduğu için açamaz
 *   ("Can not write log"). Çözüm: `-o APT::Command::Debian::No-Pty=true`.
 *   Bu bayrakla `apt-get install jq` **5 sn**'de kuruldu.
 * - `apt-get` **kök olarak çalışmayı reddeder**: `-i <kullanıcı>` şart.
 * - `apt-get install` sessiz çalışmaz: `DEBIAN_FRONTEND=noninteractive` ve
 *   `-y` gerekir, yoksa `dpkg` soru sorup asılır.
 * - Ayna **ports.ubuntu.com**: `archive.ubuntu.com` arm64'te boş (klasik hata).
 */
object UbuntuDistro : GuestDistro {
    override val id = "ubuntu"
    override val displayName = "Ubuntu 24.04 LTS"
    override val rootfsDirName = "ubuntu-rootfs"
    override val libc = "glibc"
    override val mirrorHost = "ports.ubuntu.com"

    /**
     * apt'nin ortak bayrakları — **tek yer**.
     *
     * `No-Pty`: Android'de devpts açılamıyor; apt log için pty açmaya çalışınca
     * kurulum düşüyor. Ölçüldü: bu bayrakla kurulum çalışıyor.
     */
    private const val APT_FLAGS = "-o APT::Command::Debian::No-Pty=true"

    override fun refreshIndexSilently(): String = "apt-get $APT_FLAGS update >/dev/null 2>&1"

    override fun installCmd(packages: List<String>): String =
        "DEBIAN_FRONTEND=noninteractive " +
            "${refreshIndexSilently()}; " +
            "DEBIAN_FRONTEND=noninteractive apt-get $APT_FLAGS install -y --no-install-recommends " +
            packages.joinToString(" ") + " 2>&1"

    override fun removeCmd(packages: List<String>): String =
        "DEBIAN_FRONTEND=noninteractive apt-get $APT_FLAGS remove -y " +
            packages.joinToString(" ") + " 2>&1"

    override fun needsNonRootIdentity(command: String): Boolean =
        command.contains("apt-get") || command.contains("apt ")

    override val nonRootUser: String = "minis"
}

/** Dağıtım kaydı — kodun tek okuma noktası. */
object Distros {

    /** Varsayılan. APK'ya gömülü olan budur (3.68 MB); davranış değişmesin. */
    val default: GuestDistro = AlpineDistro

    private val all: List<GuestDistro> = listOf(AlpineDistro, UbuntuDistro)

    fun byId(id: String?): GuestDistro = all.firstOrNull { it.id == id } ?: default

    /** Ayar ekranı için: kullanıcıya sunulabilecek dağıtımlar. */
    fun available(): List<GuestDistro> = all

    /** Şu an seçili olan (g56'da tercih deposuna bağlanacak). */
    fun current(): GuestDistro = default
}
