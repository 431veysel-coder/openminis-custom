package com.openminis.app.sandbox

/**
 * [2026-12-06 · g57] **Ubuntu apt yolu — kurulum adımları ve üç klasik arıza.**
 *
 * ## Neden ayrı saf sınıf
 *
 * apt kurulumu ağ + dpkg + kullanıcı + saat dilimi dört sınırı taşır. Bunların
 * hepsi cihazda test edilemez; ama **üretilen metin** ve **verilen karar**
 * edilebilir. Önceki turda (`TermuxInstaller`) aynı ayrım işe yaradı: dosya
 * üretimi saf, uygulaması cihazda.
 *
 * ## Üç klasik arıza — hepsi bu depoda bir kez yaşandı
 *
 * 1. **Yanlış ayna.** `archive.ubuntu.com` üzerinde arm64 paketi **yok**;
 *    `apt-get update` 404 döner ve hata "paket bulunamadı" gibi görünür. arm64
 *    için ayna `ports.ubuntu.com`. (Ölçüldü: 2026-12-06, HTTP 200, 1.29 s.)
 * 2. **CA sertifikası.** Kök imaj `ca-certificates` olmadan gelir; HTTPS ayna
 *    kullanılırsa TLS doğrulaması patlar. Ölçüldü: tarball içinde
 *    `/etc/ssl/certs` var ama `/usr/share/ca-certificates/mozilla` boş —
 *    yani `https://` ile başlamak "sertifika yok" hatası verir. Çözüm: HTTP ile
 *    bir kez `apt-get update`, sonra `ca-certificates` kur, sonra HTTPS'e geç.
 * 3. **`/dev/pts` yok.** Ölçüldü (2026-12-06): `/dev/pts` **bağlı** ama
 *    Android'de `mode=600` — uygulama açamıyor ("Permission denied"). apt log
 *    için pty açmaya çalışınca "Can not write log (Is /dev/pts mounted?)" ile
 *    ölüyor. **Çözüm ölçüldü:** `-o APT::Command::Debian::No-Pty=true` ile
 *    `apt-get install jq` 5 sn'de kuruldu. Bu bayrak [APT_FLAGS] ile her
 *    komuta ekleniyor.
 *
 * 4. **`/proc` yoksa java kurulmuyor.** Ölçüldü: `dpkg --configure
 *    openjdk-21-jre-headless` → "the java command requires a mounted proc fs
 *    (/proc)". Uygulamanın PRoot yolu `/proc`'u bağlıyor; bu adım **cihazda**
 *    doğrulanmalı (g68).
 *
 * ## Kök olmayan kullanıcı
 *
 * Ölçüldü: `postgres` gibi sunucular kök kullanıcıyla başlamayı reddeder.
 * Bu yüzden kurulum içinde bir kullanıcı açılır (`minis`) ve komutlar `-i` ile
 * o kimlikle koşar. `RootPool`/`PersistentShell` bunu `needsNonRootIdentity`
 * üzerinden sorar (g54).
 */
object UbuntuSetup {

    /** Kök dosya sisteminde paket aynası — **ports**, archive değil. */
    private const val MIRROR = "http://ports.ubuntu.com/ubuntu-ports"

    /** Ölçülmüş zorunlu apt bayrakları — tek yer (bkz. sınıf yorumu, arıza 3). */
    const val APT_FLAGS = "-o APT::Command::Debian::No-Pty=true"

    /** Sürüm adı. Yükseltme = bilinçli karar (UbuntuImage.VERSION ile birlikte). */
    const val SERIES = "noble"

    /**
     * `sources.list` içeriği.
     *
     * Neden HTTP: kök imajda CA deposu boş (ölçüldü). HTTPS'e geçiş
     * [afterCaInstalled] ile yapılır — iki aşamalı olmasının nedeni bu.
     */
    fun sourcesList(https: Boolean = false): String {
        val scheme = if (https) "https" else "http"
        val host = MIRROR.removePrefix("http://")
        val base = "$scheme://$host"
        return buildString {
            appendLine("deb $base $SERIES main universe")
            appendLine("deb $base $SERIES-updates main universe")
            appendLine("deb $base $SERIES-security main universe")
        }
    }

    /**
     * Kurulum adımları — **sıra bağlayıcı**.
     *
     * Her adım tek satır komut; çıktı yutulmaz (teşhis için saklanır).
     */
    fun steps(): List<Step> = listOf(
        Step(
            id = "pts",
            title = "pty durumu ölçüldü",
            command = "test -d /dev/pts && echo present || echo missing; " +
                "test -d /proc/self && echo proc-ok || echo proc-missing",
            whyItMatters = "apt pty açar (No-Pty ile atlanır), java /proc ister",
        ),
        Step(
            id = "sources",
            title = "ports.ubuntu.com yazıldı",
            command = "cat > /etc/apt/sources.list <<'EOF'\n${sourcesList()}\nEOF",
            whyItMatters = "archive.ubuntu.com arm64'te boş — klasik 404",
        ),
        Step(
            id = "update",
            title = "paket dizini okundu",
            command = "DEBIAN_FRONTEND=noninteractive apt-get $APT_FLAGS update",
            whyItMatters = "dizin okunmadan hiçbir paket kurulamaz",
        ),
        Step(
            id = "ca",
            title = "CA sertifikaları",
            command = "DEBIAN_FRONTEND=noninteractive apt-get $APT_FLAGS install -y --no-install-recommends ca-certificates",
            whyItMatters = "CA yoksa HTTPS ayna TLS doğrulamasında patlar",
        ),
        Step(
            id = "dpkg-repair",
            title = "yarım kalan dpkg onarıldı",
            command = "DEBIAN_FRONTEND=noninteractive dpkg --configure -a",
            whyItMatters = "önceki denemeden kalan yarım kurulum sonrakini kilitler",
        ),
        Step(
            id = "user",
            title = "kök olmayan kullanıcı",
            command = "id -u ${UbuntuDistro.nonRootUser} >/dev/null 2>&1 || " +
                "useradd -m -s /bin/bash ${UbuntuDistro.nonRootUser}",
            whyItMatters = "postgres gibi sunucular kök kimliğiyle başlamayı reddeder",
        ),
        Step(
            id = "tz",
            title = "saat dilimi",
            command = "ln -sf /usr/share/zoneinfo/Europe/Istanbul /etc/localtime",
            whyItMatters = "TZ yoksa log damgaları UTC kalır, kullanıcı 3 saat şaşırır",
        ),
    )

    data class Step(
        val id: String,
        val title: String,
        val command: String,
        val whyItMatters: String,
    )

    /** Geliştirici profili: JDK + Gradle + aarch64 Android araçları. */
    val devPackages: List<String> = listOf(
        "openjdk-21-jdk-headless",
        "gradle",
        "unzip",
        "curl",
        "git",
        "ca-certificates",
    )

    /** Hafif profil — 259 MB (ölçüldü). */
    val lightPackages: List<String> = listOf(
        "python3",
        "python3-pip",
        "git",
        "curl",
        "ca-certificates",
        "ripgrep",
        "jq",
    )

    // ── Teşhis ──────────────────────────────────────────────────────────────

    /**
     * Çıktıdan arızayı **adlandırır**.
     *
     * "apt-get update başarısız" demek kullanıcıya hiçbir şey söylemez. Bu
     * depoda öğrenilen ders: hata metni **eylem** söylemeli.
     */
    fun diagnose(output: String): String? {
        val o = output.lowercase()
        return when {
            o.contains("is /dev/pts mounted") || o.contains("posix_openpt") ->
                "apt pty açamadı (Android'de devpts mode=600). " +
                    "`-o APT::Command::Debian::No-Pty=true` bayrağı eklenmeli."

            o.contains("requires a mounted proc fs") ->
                "Konukta /proc bağlı değil — java kurulumu bu yüzden düşer. " +
                    "PRoot argümanlarına `-b /proc` eklenmeli."

            o.contains("404") && o.contains("archive.ubuntu.com") ->
                "Yanlış ayna: archive.ubuntu.com arm64 paketi vermez. " +
                    "ports.ubuntu.com kullanılmalı."

            o.contains("certificate") || o.contains("tls") || o.contains("ssl") ->
                "CA sertifikası yok. Önce http:// ile `apt-get update`, " +
                    "sonra ca-certificates kur, sonra https:// kullan."

            o.contains("temporary failure resolving") || o.contains("could not resolve") ->
                "/etc/resolv.conf boş ya da DNS çalışmıyor — konuk DNS'i bağlanmalı."

            o.contains("dpkg was interrupted") || o.contains("dpkg --configure -a") ->
                "Yarım kalan kurulum var: `dpkg --configure -a` çalıştırılmalı."

            o.contains("no space left") ->
                "Disk doldu — kök dizin boyutu ve boş alan kontrol edilmeli."

            o.contains("unable to lock") || o.contains("could not get lock") ->
                "Başka bir apt süreci çalışıyor (kilit) — bitmesi beklenmeli."

            else -> null
        }
    }

    /** Kurulum başarılı mı — tek karar noktası. */
    fun succeeded(output: String): Boolean {
        val o = output.lowercase()
        return diagnose(output) == null &&
            !o.contains("e: ") &&
            !o.contains("error")
    }
}
