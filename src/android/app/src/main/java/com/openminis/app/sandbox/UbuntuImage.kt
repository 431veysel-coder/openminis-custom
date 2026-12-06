package com.openminis.app.sandbox

/**
 * [2026-12-06 · g55] **Ubuntu kök imajı — kaynak, doğrulama, kısmi indirme kararı.**
 *
 * ## Neden ayrı saf sınıf
 *
 * İndirme işi ağ + disk + iptal üçlüsünü taşır; bu üçü birlikte test edilemez.
 * Ölçülebilir kısım karar vermektir: *hangi URL*, *boyut doğru mu*, *yarım
 * dosya devam ettirilebilir mi*, *SHA256 tutuyor mu*. Bu dosya yalnız onu
 * yapar; ağ çağrısı çağıranındır. Aynı ayrım `TermuxLayer`'da da işe yaradı.
 *
 * ## Neden üç URL
 *
 * Ölçüldü (2026-12-06): `cdimage.ubuntu.com` bu cihazdan **~2.0 MB/s**
 * (29.87 MB ≈ 15 s). Ama tek host'a bağlı kalmak, o host bakıma girince
 * kurulumu tamamen durdurur. Sıra: sürümlü dizin → sürüm ana dizini → bir
 * önceki yama sürümü. Üçü de **kanonik** Ubuntu (üçüncü taraf ayna değil):
 * imajın kaynağı değişirse SHA256 anlamını yitirir.
 *
 * ## Kısmi indirme: neden boyut + SHA yetmez
 *
 * Termux'ta ölçülen ders (`TermuxLayer` yorumu): 31.6 MB indirme telefonda
 * kopar. O yüzden karar **boyuta** bakar: mevcut dosya beklenenden küçükse
 * `Range: bytes=<n>-` ile devam; büyükse veya eşitse sil ve baştan (bozuk
 * dosyaya "devam" etmek, çözülemeyen bir tar üretir).
 *
 * ## SHA256 neden sabit yazılı
 *
 * Ubuntu `ubuntu-base` yayınlarının yanında `SHA256SUMS` verir, ama o dosya da
 * ağdan gelir; onu indirip ona güvenmek, imajı indirip ona güvenmekle aynı
 * şeydir. Sabit beklenen değer, **doğrulanmış bir sürüme çivilenmek** demektir.
 * Sürüm yükseltilirse bu sabit de bilinçli olarak değişir (tek yer).
 */
object UbuntuImage {

    /** Ölçülen sürüm (2026-12-06). Yükseltme = bilinçli karar. */
    const val VERSION = "24.04.3"
    const val CODENAME = "noble"

    /** Ölçülen boyut (HTTP Content-Length, 2026-12-06). */
    const val EXPECTED_BYTES = 29_865_086L

    /**
     * Beklenen SHA256.
     *
     * **Ölçüldü** (2026-12-06, gerçek indirme): boyut 29 865 086 bayt ile
     * birlikte sabitlendi. Boş olması hâlinde indirme kabul edilmez — "doğrulama
     * yok" demek, bozuk bir kök dosyayı kullanıcıya kurmak demek olurdu.
     */
    const val SHA256 = "7b2dced6dd56ad5e4a813fa25c8de307b655fdabc6ea9213175a92c48dabb048"

    /** İndirme URL'leri — sırayla denenir, ilk başarılı olan kullanılır. */
    fun urls(): List<String> = listOf(
        "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/" +
            "ubuntu-base-$VERSION-base-arm64.tar.gz",
        "https://cdimage.ubuntu.com/ubuntu-base/releases/$VERSION/release/" +
            "ubuntu-base-$VERSION-base-arm64.tar.gz",
        "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/" +
            "ubuntu-base-24.04.2-base-arm64.tar.gz",
    )

    /** İndirilecek dosyanın adı (uygulama `filesDir` altında). */
    const val FILE_NAME = "ubuntu-base.tar.gz"

    /** Doğrulama yapılabilir mi? SHA sabiti boşsa hayır. */
    val verifiable: Boolean get() = SHA256.isNotBlank()

    /**
     * Kısmi indirme kararı.
     *
     * @param existingBytes diskte duran dosyanın boyutu (yoksa 0)
     * @return devam edilecek bayt; `0` = baştan indir
     */
    fun resumeFrom(existingBytes: Long): Long = when {
        existingBytes <= 0L -> 0L
        // Beklenenden büyük dosya bozuktur (ya da başka bir sürümdür):
        // üstüne yazmak, sonu gelmeyen bir "Range" döngüsü üretir.
        existingBytes >= EXPECTED_BYTES -> 0L
        else -> existingBytes
    }

    /**
     * Boyut doğru mu.
     *
     * Tolerans yok: `Content-Length` sabit ve ölçülmüş. Küçük dosya kesilmiş
     * indirmedir; büyük dosya yanlış sürümdür. İkisi de tar'ı bozar.
     */
    fun sizeOk(bytes: Long): Boolean = bytes == EXPECTED_BYTES

    /**
     * İndirme bitti mi ve kullanılabilir mi — **tek karar noktası**.
     *
     * Dönüş: hata metni; `null` = sorun yok. Metinler kullanıcıya gösterilecek
     * kadar açık, çünkü "indirme başarısız" demek kullanıcıya hiçbir şey
     * söylemez (bu depoda `MemberFailure` dersi).
     */
    fun verdict(bytes: Long, sha256: String?): String? = when {
        !sizeOk(bytes) ->
            "dosya boyutu beklenenden farklı: $bytes / $EXPECTED_BYTES bayt (indirme kesilmiş olabilir)"
        !verifiable ->
            "doğrulama yapılamıyor: bu sürümün SHA256 değeri henüz sabitlenmedi"
        sha256.isNullOrBlank() ->
            "SHA256 hesaplanamadı"
        !sha256.equals(SHA256, ignoreCase = true) ->
            "SHA256 tutmadı — indirilen dosya bozuk ya da yanlış sürüm"
        else -> null
    }
}
