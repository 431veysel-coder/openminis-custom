package com.openminis.app.agent.team

/**
 * [2026-12-05] **Rol kataloğu — kategori kategori.**
 *
 * ## Neden tek liste yetmiyor
 *
 * Bugün altı rol var (`researcher`, `engineer`, `reviewer`, `critic`,
 * `debugger`, `documenter`) ve hepsi **yazılım** işine ait. Kullanıcının
 * itirazı ölçümle doğru: *"her konu için her kategori için roller olmalı"*.
 * Bir hukuk metni okuturken "mühendis" rolü anlamsız; bir tasarım
 * eleştirisinde "hata ayıklayıcı" yanlış uzmanlık.
 *
 * ## Neden kategori + rol, düz 30 rol değil
 *
 * Düz liste, seçim ekranını 30 çipli bir duvara çevirir; kullanıcı hangi
 * rolün ne verdiğini okuyamaz. Kategori, **aynı işi** yapan rolleri gruplar
 * (araştırma / kod / tasarım / veri / güvenlik / ürün / yazı). Üye eklerken
 * önce kategori seçilir, sonra o kategorinin rolleri görünür.
 *
 * ## Neden saf ve neden burada
 *
 * Kemer çözümü ([MemberToolBelt.rolePreset]) rol adına bakıyor; yeni roller
 * kemer tanımlamazsa **sessizce genel sete** düşer — bu depoda adlandırılmış
 * tuzak ("silently get the generalist belt"). Katalog saf olduğu için her
 * rolün kemer eşlemesi test edilebilir (`TeamRolesTest`).
 */
object TeamRoles {

    /** Bir rol: anahtar (makine adı) + kısa açıklama (insan dili). */
    data class Role(
        val key: String,
        /**
         * Görünen ad. Neden burada: 20 rolün 14'ü yeni ve `strings.xml`'e
         * yazılsaydı ekran yarısı çevrili yarısı anahtar görünürdü. Katalog
         * Türkçe (uygulamanın birincil dili); başka dil eklenirse bu alan
         * `strings.xml`'e taşınır — tek yerden.
         */
        val label: String,
        /** Ne yapar — çipin altında tek satır. Boş bırakılmaz: açıklamasız rol, seçimi tahmine çevirir. */
        val does: String,
    )

    /** Bir kategori: konu başlığı + rolleri. */
    data class Category(val key: String, val roles: List<Role>)

    /**
     * Katalog. Sıra anlamlı: ilk kategori en sık kullanılan.
     *
     * Her rolün `key`'i `MemberToolBelt` kemerine bağlanabilir olmalı; yeni bir
     * anahtar eklerken kemer tanımlamayı unutma (test bunu yakalar).
     */
    val categories: List<Category> = listOf(
        Category(
            "arastirma",
            listOf(
                Role("researcher", "Araştırmacı", "Kaynakları okur, ne dediklerini özetler"),
                Role("fact_checker", "Doğrulayıcı", "İddiaları bağımsız kaynakla doğrular"),
                Role("synthesizer", "Sentezci", "Dağınık bulguları tek tutarlı özete indirir"),
            ),
        ),
        Category(
            "kod",
            listOf(
                Role("engineer", "Mühendis", "Kodu yazar ve düzeltir"),
                Role("debugger", "Hata ayıklayıcı", "Arızayı kök nedene kadar izler"),
                Role("reviewer", "Gözden geçiren", "Değişikliği riskiyle birlikte okur"),
                Role("tester", "Testçi", "Testle kanıtlar, kanıtsızı kabul etmez"),
            ),
        ),
        Category(
            "tasarim",
            listOf(
                Role("ux_designer", "Arayüz tasarımcısı", "Akışı ve kullanıcı yolunu tasarlar"),
                Role("accessibility", "Erişilebilirlik", "Erişilebilirlik ve okunabilirlik denetler"),
            ),
        ),
        Category(
            "veri",
            listOf(
                Role("analyst", "Analist", "Sayıyı ölçer, oranı yorumlar"),
                Role("data_engineer", "Veri mühendisi", "Veri akışını ve şemayı kurar"),
            ),
        ),
        Category(
            "guvenlik",
            listOf(
                Role("security", "Güvenlik", "Sızıntı, izin ve yol kaçışı arar"),
                Role("privacy", "Gizlilik", "Kişisel veri ve saklama süresini denetler"),
            ),
        ),
        Category(
            "urun",
            listOf(
                Role("product", "Ürün", "Neyin yapılacağını ve neyin yapılmayacağını söyler"),
                Role("critic", "Eleştirmen", "Karşı görüşü en güçlü hâliyle savunur"),
                // [p16] Rakip: eleştirmenden farkı, belirli bir iddiayı çürütmekle
                // görevli olması — kullanıcının istediği "üyeler arası rakip".
                Role("adversary", "Rakip", "Bir iddiayı çürütmekle görevlidir; üretmez, itiraz eder"),
            ),
        ),
        Category(
            "yazi",
            listOf(
                Role("documenter", "Dokümantasyon", "Yazılanı başkasının okuyabileceği hâle getirir"),
                Role("editor", "Editör", "Metni kısaltır, dolguyu atar, anlamı korur"),
            ),
        ),
    )

    /** Tüm roller, düz liste — arama ve doğrulama için. */
    val all: List<Role> = categories.flatMap { it.roles }

    /** Tüm rol anahtarları. */
    val keys: List<String> = all.map { it.key }

    /** Anahtardan rol; yoksa null. */
    fun byKey(key: String): Role? =
        all.firstOrNull { it.key.equals(key.trim(), ignoreCase = true) }

    /** Kategori anahtarından kategori; yoksa null. */
    fun category(key: String): Category? =
        categories.firstOrNull { it.key.equals(key.trim(), ignoreCase = true) }

    /**
     * Serbest metinden rol anahtarı — kullanıcı "Araştırmacı" yazarsa
     * `researcher` dönmeli. Eşleşme yoksa metnin kendisi döner (serbest rol
     * cümlesi yasak değil).
     */
    fun keyFromText(text: String, labels: Map<String, String>): String {
        val t = text.trim()
        if (t.isEmpty()) return ""
        val hit = all.firstOrNull { r ->
            r.key.equals(t, ignoreCase = true) ||
                labels[r.key]?.equals(t, ignoreCase = true) == true
        }
        return hit?.key ?: t
    }

    /** Bir rolün hangi kategoride olduğu — çipte bağlam göstermek için. */
    fun categoryOf(key: String): Category? =
        categories.firstOrNull { c -> c.roles.any { it.key.equals(key, ignoreCase = true) } }

    /**
     * **Sert eşzamanlılık tavanı — TEK KAYNAK.**
     *
     * Akış havuzu 6 yuva (`SessionConcurrencyManager.MAX_CONCURRENT`) ve bir
     * yuva **uygulamanın kendisi için** ayrılıyor: ekip altısını da alırsa
     * kullanıcının açık sohbeti kilitlenir. Bu yüzden 5.
     *
     * Neden burada duruyor: bir ara iki ayrı sabit vardı (`MAX_WAVE_SIZE = 5`
     * ve burada 6). İki kaynak = iki cevap; "6 seçtim ama 5 çalışıyor"
     * sorusu tam olarak bu çelişkiden doğar. `Team.MAX_WAVE_SIZE` artık buna
     * işaret eder, test ikisini ve havuz sayısını birlikte doğrular.
     */
    const val HARD_MAX_PARALLEL = 5

    /**
     * [2026-12-14] **Yürürlükteki dalga tavanı — sabit değil, ayardan türer.**
     *
     * Kullanıcı eşzamanlılığı artırdığında dalga tavanı da artmalı; yoksa
     * "12 yuvaya çıkardım ama ekip hâlâ 5'te kalıyor" olur ve ayar yalan söyler.
     *
     * Kural: bir yuva **uygulamanın kendisi** için ayrılır (kullanıcının açık
     * sohbeti kilitlenmesin) → tavan = yuva − 1.
     */
    fun effectiveMaxParallel(): Int =
        (com.openminis.app.service.SessionConcurrencyManager.maxConcurrent - 1)
            .coerceIn(MIN_PARALLEL, com.openminis.app.service.SessionConcurrencyManager.HARD_CEILING)

    /** Kullanıcının seçebileceği en küçük dalga. */
    const val MIN_PARALLEL = 1

    /**
     * Kullanıcı isteğini sert sınıra oturt.
     *
     * `null` = dokunma (cihaz karar verir). Sınır dışı değer **kırpılır** ve
     * kırpıldığı söylenir; sessizce kırpmak, "6 seçtim, 4 çalışıyor" sorusunu
     * doğurur.
     */
    fun clampWave(requested: Int?): Pair<Int?, String> {
        if (requested == null) return null to ""
        val tavan = effectiveMaxParallel()
        val c = requested.coerceIn(MIN_PARALLEL, tavan)
        val why = if (c != requested) {
            "İstenen $requested eşzamanlı üye, yürürlükteki tavan $tavan'ye çekildi " +
                "(akış yuvası ${com.openminis.app.service.SessionConcurrencyManager.maxConcurrent} − 1)."
        } else {
            ""
        }
        return c to why
    }
}
