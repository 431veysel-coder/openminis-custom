package com.openminis.app.data

import com.openminis.app.data.repository.EnvVarRepository
import com.openminis.app.logging.AppLogger
import java.text.Normalizer
import java.util.Locale

/**
 * [2026-12-13] **Sağlayıcı anahtarını ortam değişkenine aynala.**
 *
 * ## Neden (kullanıcının fikri)
 *
 * *"Anahtar değişken adları ile sağlayıcıları birbirine eşitlesek — seni bu
 * sağlayıcıları daha iyi görebilmen için — yani sağlayıcıyı kaydettiğimiz zaman
 * otomatik olarak anahtar değişkenlerine de kayıt olacak, korunaklı bir şekilde."*
 *
 * ## Ölçülen engel
 *
 * 33 modelin hepsine istek atıldı; **25'i çalıştı, 8'i çalışmadı**. Ama daha
 * büyük sorun: NVIDIA'nın gerçek kataloğunda **33 model** var, uygulamada
 * **15** yapılandırılmış — 23 model (Mistral Large 4 1T dahil) hiç eklenmemiş,
 * 5 model katalogdan silinmiş. Katalog taraması **anahtar** ister; anahtar
 * uygulamanın şifreli deposunda ve ajan ona erişemiyor. Taşıma katmanı bu.
 *
 * ## Koruma (neden güvenli)
 *
 * 1. Değer **hiçbir zaman loglanmaz** — yalnız değişken adı yazılır.
 * 2. Aynalama **tek yönlü**: uygulama → env değişkeni. Env değişkeninde elle
 *    yazılmış bir değer varsa **ezilmez** (kullanıcı kararı üstündür).
 * 3. Kaynak işareti `note` alanında: `otomatik: provider:<instanceId>`.
 *    Böylece "bu satırı kim yazdı" sorusunun cevabı var; silme de bu işarete
 *    bakar (kullanıcının kendi satırı silinmez).
 * 4. Anahtar silinince env değişkeni de silinir.
 * 5. Ad kuralı `EnvVarRepository.KEY_REGEX` ile aynı; uymayan etiket atlanır
 *    (sessizce bozuk ad yazmak yerine açıkça atlanır).
 *
 * ## Neden `data` paketinde, `util` değil
 *
 * İki depo arasında köprü kuruyor ([ProviderRepository] → [EnvVarRepository]);
 * `util` altında olsa tek başına hiçbir şey yapamazdı.
 */
object ProviderKeyMirror {

    private const val TAG = "ProviderKeyMirror"

    /**
     * Uygulama açılışında `MinisApp` tarafından atanır (ExecutionCoordinator ve
     * EnvVarRedactor aynı deseni kullanıyor). `null` ise aynalama sessizce
     * atlanır — anahtar kaydı **hiçbir zaman** bu yüzden başarısız olmaz.
     */
    @Volatile
    var env: EnvVarRepository? = null
    private const val NOTE_PREFIX = "otomatik: provider:"

    /** Env değişkeni adı: `MINIS_P_<SLUG>_KEY` (ör. `MINIS_P_NVIDIA_NIM_1_KEY`). */
    fun envNameFor(label: String): String? {
        val slug = slug(label) ?: return null
        if (slug.isEmpty()) return null
        val ad = "MINIS_P_${slug}_KEY"
        // `EnvVarRepository.KEY_REGEX` ile aynı kural — uymayan ad yazılmaz.
        return if (Regex("^[A-Za-z][A-Za-z0-9_]*$").matches(ad)) ad else null
    }

    /**
     * Etiketi ASCII değişken adına çevirir.
     *
     * Türkçe karakterler **açıkça** eşlenir: `Normalizer` `ı`/`İ` için güvenilir
     * değil (`ı` → `i`, `İ` → `I` beklenir ama `I` + birleşik nokta üretebilir).
     * Yanlış slug, yanlış değişken adı demek — sessiz hata olurdu.
     */
    fun slug(label: String): String? {
        if (label.isBlank()) return null
        val tr = buildString {
            for (c in label) {
                append(
                    when (c) {
                        'ı', 'İ' -> 'i'
                        'ş', 'Ş' -> 's'
                        'ğ', 'Ğ' -> 'g'
                        'ü', 'Ü' -> 'u'
                        'ö', 'Ö' -> 'o'
                        'ç', 'Ç' -> 'c'
                        else -> c
                    },
                )
            }
        }
        val ascii = Normalizer.normalize(tr, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .uppercase(Locale.ROOT)
        return ascii.replace(Regex("[^A-Z0-9]+"), "_").trim('_')
    }

    /**
     * Kaydı aynalar. **İdempotent**: aynı anahtarla iki kez çağrılırsa ikinci
     * çağrı yeni satır açmaz, değeri günceller.
     *
     * @return yazıldıysa/atlandıysa `true` — yalnız test ve çağıran raporu için.
     */
    fun mirror(env: EnvVarRepository, instanceId: String, label: String, key: String): Boolean {
        val ad = envNameFor(label)
        if (ad == null) {
            AppLogger.warning(TAG, "env adı üretilemedi (etiket='$label') — aynalama atlandı")
            return false
        }
        val isaret = NOTE_PREFIX + instanceId
        // Aynı değişken adı iki sağlayıcıya düşerse (aynı etiket) ikincisi
        // birincinin satırını ELE GEÇİRMEMELİ: farklı instance ise farklı ad.
        val mevcut = env.entries.value.firstOrNull { it.key.equals(ad, ignoreCase = true) }
        if (mevcut != null && mevcut.note != isaret) {
            val ayniEtiket = labelSahibi(env, mevcut.key, instanceId)
            if (!ayniEtiket) {
                AppLogger.info(TAG, "$ad kullanıcıya ait (${mevcut.note}) — aynalama dokunmadı")
                return false
            }
        }
        return runCatching {
            if (mevcut != null) {
                // Değer güncellenir; `enabled` durumu korunur (update bunu yapıyor).
                env.update(mevcut.id, ad, key, isaret)
            } else {
                env.add(ad, key, isaret, enabled = true)
            }
        }.onFailure {
            AppLogger.warning(TAG, "$ad yazılamadı: ${it.message}")
        }.isSuccess
    }

    /** Anahtar silinince aynası da silinir — yalnız bizim yazdığımız satır. */
    fun forget(env: EnvVarRepository, instanceId: String, label: String) {
        val ad = envNameFor(label) ?: return
        val isaret = NOTE_PREFIX + instanceId
        val satir = env.entries.value.firstOrNull {
            it.key.equals(ad, ignoreCase = true) && it.note == isaret
        } ?: return
        // `remove` depolar katmanında; public API `delete(id)`.
        runCatching { env.delete(satir.id) }
            .onFailure { AppLogger.warning(TAG, "$ad silinemedi: ${it.message}") }
    }

    /** Etiketi değişen sağlayıcı: eski adı bırak, yeni adı yaz. */
    fun rename(env: EnvVarRepository, instanceId: String, oldLabel: String, newLabel: String, key: String): Boolean {
        if (oldLabel != newLabel) forget(env, instanceId, oldLabel)
        return mirror(env, instanceId, newLabel, key)
    }

    private fun labelSahibi(env: EnvVarRepository, key: String, instanceId: String): Boolean =
        env.entries.value.any { it.key.equals(key, ignoreCase = true) && it.note == NOTE_PREFIX + instanceId }
}
