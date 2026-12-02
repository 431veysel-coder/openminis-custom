package com.openminis.app.provider

/**
 * [F15 · 2026-12-02] **Sağlayıcı havuzu — hesap düzeyinde yedeklilik.**
 *
 * ## Ölçülen durum
 *
 * Anahtar havuzunun **altyapısı zaten var**: her hesap ayrı bir
 * `ProviderInstance`; aynı modeli iki örnekte tanımlayıp ikisini aynı model
 * grubuna koymak mümkün, ve `buildFallbackProviders` üyeleri sırayla dener
 * (kodun kendi yorumu bile "iki örnek aynı model id'sini paylaşabilir" diyor).
 *
 * ## Eksik olan ne
 *
 * Sıra **sabitti**: limiti dolmuş bir hesap her turda yeniden birinci sırada
 * deneniyor, 429 alınıyor, sonra yedeğe geçiliyordu. Yani her mesaj bir
 * başarısız çağrı + gecikme ödüyordu.
 *
 * ## Çözüm
 *
 * Hesap başına **soğuma** kaydı. Bir hesap hata verirse belirli süre "soğuk"
 * sayılır ve sıranın **sonuna** düşer — **atılmaz**: hepsi soğuksa yine
 * denenecek bir aday kalmalı, yoksa kullanıcı "hiç model yok" görür.
 *
 * ## Neden saf
 *
 * Zaman ve sıralama dışarıdan verilir; dosya/ağ yok. JVM'de sınanır.
 */
object ProviderPool {

    /** Rate limit: sağlayıcılar genelde dakika ölçeğinde pencere kullanır. */
    const val COOLDOWN_RATE_LIMIT_MS: Long = 60_000L

    /** Kimlik doğrulama hatası: anahtar değişene kadar düzelmez, uzun soğuma. */
    const val COOLDOWN_AUTH_MS: Long = 30 * 60_000L

    /** Kalıcı hata (410 Gone): model/hesap gitmiş, soğuma uzun ama sonlu. */
    const val COOLDOWN_GONE_MS: Long = 6 * 60 * 60_000L

    /** Geçici hata (5xx, ağ): kısa soğuma — sıra değişsin diye. */
    const val COOLDOWN_TRANSIENT_MS: Long = 15_000L

    /** Bir hesabın o anki durumu. `until` geçmişse soğuk değildir. */
    data class Health(val untilMs: Long, val reason: String)

    /**
     * Hata sınıfına göre soğuma süresi. Bilinmeyen hata **soğutmaz**: ölçmediğimiz
     * bir arızayı cezalandırmak, sağlıklı hesabı dışarıda bırakır.
     */
    fun cooldownFor(kind: Kind): Long = when (kind) {
        Kind.RATE_LIMIT -> COOLDOWN_RATE_LIMIT_MS
        Kind.AUTH -> COOLDOWN_AUTH_MS
        Kind.GONE -> COOLDOWN_GONE_MS
        Kind.TRANSIENT -> COOLDOWN_TRANSIENT_MS
        Kind.UNKNOWN -> 0L
    }

    enum class Kind { RATE_LIMIT, AUTH, GONE, TRANSIENT, UNKNOWN }

    /**
     * Aday sırası: **soğuk olanlar sona**, aralarındaki sıra korunur.
     *
     * Neden atmıyoruz: hepsi soğuksa (ör. tüm hesaplar dakikalık limitte) ilk
     * adayı yine denemek gerekir. Boş liste döndürmek "model yok" demek olurdu
     * ve kullanıcı bunu bir yapılandırma hatası sanır.
     */
    fun order(candidates: List<String>, health: Map<String, Health>, nowMs: Long): List<String> {
        val sicak = mutableListOf<String>()
        val soguk = mutableListOf<String>()
        candidates.forEach { ad ->
            val h = health[ad]
            // Kayıt yok → sıcak. Kayıt varsa süresi geçmişse yine sıcak.
            if (h == null || h.untilMs <= nowMs) sicak += ad else soguk += ad
        }
        return sicak + soguk
    }

    /** Bu hata türü için yeni durum. `UNKNOWN` → `null` (kayıt yazılmaz). */
    fun afterFailure(kind: Kind, nowMs: Long): Health? {
        val ms = cooldownFor(kind)
        if (ms <= 0L) return null
        return Health(nowMs + ms, kind.name)
    }

    /** Başarılı çağrı soğumayı **siler**: kanıt, tahminden üstündür. */
    fun afterSuccess(): Health? = null

    /** Kullanıcıya tek satır: hangi hesap neden beklemede. */
    fun describe(entryId: String, health: Map<String, Health>, nowMs: Long): String? {
        val h = health[entryId] ?: return null
        if (h.untilMs <= nowMs) return null
        val kalanSn = (h.untilMs - nowMs) / 1000
        val neden = when (h.reason) {
            Kind.RATE_LIMIT.name -> "limit"
            Kind.AUTH.name -> "anahtar"
            Kind.GONE.name -> "model yok"
            Kind.TRANSIENT.name -> "geçici hata"
            else -> h.reason.lowercase()
        }
        return "$neden · ${kalanSn}sn bekliyor"
    }
}
