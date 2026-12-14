package com.openminis.app.provider

/**
 * [2026-12-14] **Model tarama — katalog önce, yoklama sonra, tek yazma.**
 *
 * ## Ölçülen arıza
 *
 * Kullanıcı: *"model tarama sistemini çalıştırıyorum, tarıyor tekrar başa
 * atıyor, çok ağır ilerliyor, zaten hiçbir modeli de bulamıyor."*
 *
 * Üç ayrı kusur vardı, üçü de ölçüldü:
 *
 * ### 1. Ağırlık — N+1 istek
 *
 * `probeEntries` **her model için** ayrı `chat/completions` isteği atıyor
 * (`max_tokens=1`). 40 model × 3 eşzamanlı × 10 sn OkHttp zaman aşımı =
 * **en kötü 130 saniye**. Katalog bir istekte alınabiliyorken 40 istek
 * atmak, aynı bilgiyi 40 katı maliyetle toplamaktır.
 *
 * ### 2. Hiçbir modeli bulamıyor
 *
 * `listedModelIds` hata verirse `null` döner ve **tüm modeller tek tek
 * yoklanır**. Anahtar geçersizse hepsi 401 alır; sonuç: hiç bulunamadı.
 * Doğrusu: katalog alınamıyorsa o sağlayıcı **atlanır** ve sebebi yazılır.
 *
 * ### 3. Tekrar başa atıyor
 *
 * `probeEntries` kendi içinde `save()` çağırıyor, çağıran da `merge()` ile
 * **ikinci kez** yazıyor. İki yazma arasında ekran yeniden çizilince sayaç
 * sıfırlanmış görünüyor. Doğrusu: **tek yazma**, çağıran yapar.
 *
 * ## Yeni akış
 *
 * ```
 * sağlayıcı başına:
 *   1) GET /models          → 1 istek. Başarısızsa ATLA, sebebi yaz.
 *   2) katalog ∩ tanımlı modeller → aday liste (genelde 0 istek gerekir)
 *   3) yalnız `probeWanted` seçiliyse: adaylara max_tokens=1
 * ```
 *
 * `maxOutputTokens` gerçek modellerde 1 kabul etmiyor; bu yüzden yoklama
 * **isteğe bağlı**: katalog zaten "bu model var" diyorsa yoklama yalnız
 * "cevap veriyor mu" sorusunu yanıtlar. Kullanıcı isterse açar.
 */
object ModelScan {

    /** Bir sağlayıcının tarama sonucu — ekranda tek satır. */
    data class ProviderScan(
        val instanceId: String,
        val providerName: String,
        /** Katalogdan gelen model kimlikleri; alınamadıysa `null` (uydurma yok). */
        val catalogue: List<String>?,
        /** Yerelde tanımlı ama katalogda olmayan modeller (ölü kayıt). */
        val missing: List<String>,
        /** Katalogda var ama yerelde tanımlı olmayan (eklenebilir). */
        val available: List<String>,
        /** Tarama neden yapılamadı; başarılıysa `null`. */
        val failure: String?,
        val atMs: Long = System.currentTimeMillis(),
    ) {
        val ok: Boolean get() = catalogue != null
        /** Tek satır özet — ekran bunu basar, hesabı tekrar etmez. */
        fun line(): String = when {
            !ok -> "$providerName: $failure"
            catalogue!!.isEmpty() -> "$providerName: katalog boş"
            else -> "$providerName: katalogda ${catalogue.size} model · " +
                "${available.size} eklenebilir · ${missing.size} ölü kayıt"
        }
    }

    /**
     * Tek sağlayıcıyı tara — **yalnız katalog**, model başına istek atmadan.
     *
     * @return `ProviderScan`; ağ hatası **yutulmaz**, `failure` alanına yazılır.
     */
    suspend fun scanProvider(
        instanceId: String,
        providerName: String,
        baseURL: String?,
        apiKey: String?,
        definedModelIds: List<String>,
        netTag: String? = null,
    ): ProviderScan {
        if (apiKey.isNullOrBlank()) {
            return ProviderScan(
                instanceId, providerName, null, emptyList(), emptyList(),
                "API anahtarı yok — taranmadı",
            )
        }
        val listed = ModelHealthProbe.listedModelIds(baseURL, apiKey, netTag)
            ?: return ProviderScan(
                instanceId, providerName, null, emptyList(), emptyList(),
                "katalog alınamadı (anahtar ya da adres hatalı)",
            )

        val tanimli = definedModelIds.toSet()
        return ProviderScan(
            instanceId = instanceId,
            providerName = providerName,
            catalogue = listed.toList().sorted(),
            missing = tanimli.filter { it !in listed }.sorted(),
            available = listed.filter { it !in tanimli }.sorted(),
            failure = null,
        )
    }

    /**
     * Bir sağlayıcı için **yoklanacak** modeller.
     *
     * Kural: katalog varsa yalnız katalogda olanlar; yoksa hiçbiri.
     * "Katalog yok" durumunda model model denemek, bilinen bir başarısızlığı
     * N kez tekrar etmektir.
     */
    fun probeCandidates(scan: ProviderScan, definedModelIds: List<String>): List<String> {
        val kat = scan.catalogue ?: return emptyList()
        return definedModelIds.filter { it in kat }
    }

    /** Tüm sağlayıcılar için toplam eklenebilir model — ekranın tek satırı. */
    fun totalAvailable(scans: List<ProviderScan>): Int = scans.sumOf { it.available.size }

    /** Taranamayan sağlayıcı sayısı — "hepsi tarandı" yalanını engeller. */
    fun failedCount(scans: List<ProviderScan>): Int = scans.count { !it.ok }
}
