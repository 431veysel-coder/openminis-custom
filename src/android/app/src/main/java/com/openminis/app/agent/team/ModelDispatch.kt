package com.openminis.app.agent.team

/**
 * [2026-12-15] **Model dağıtımı — sıra, meşguliyet, hesap farkı.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Bir model herhangi bir üyede ya da ekipte ya da sohbette kullanıyorsa
 * başka modele geçiş yapmalı… aynı URL sağlayıcısı ama farklı anahtarlar ile
 * birçok hesap ekledik; her hesap aynı limit demek, ayrı modeller demek…
 * en önemli modelleri sıramızın en üstüne eklemeliyiz, ihtiyaç olduğunda
 * kontrollü bir şekilde kullanılabilir."*
 *
 * ## Ölçülen iki kusur (bu dosya onları kapatır)
 *
 * 1. **`exclude` hiç dolmuyordu.** `TeamPresets.pick(cands, tier, emptySet())`
 *    çağrılıyor — yani her üye **aynı** modeli alıyor. Yorumda "paylaştırır"
 *    yazıyordu, kod paylaştırmıyordu. 8 üyeli bir takımda 8 eş modelin
 *    kotası tek modelin kotası kadar.
 *
 * 2. **Hesap farkı yoktu.** `Candidate(providerInstanceId, modelId)` modeli
 *    hesaba bağlıyordu; ama aynı URL'ye iki farklı **anahtar** = iki farklı
 *    hesap = **iki ayrı kota**. Bu ayrım görülmeden "12 model var" demek,
 *    "12 kotam var" demek değildir.
 *
 * ## Sıra kuralı (kullanıcı: "en önemli modeller en üstte")
 *
 * `rank`, modeli **öncelik sırasına** koyar. Daha iyi olan önce denenir.
 * Sıra; muhakeme yeteneği → bağlam → ücretsizlik → kullanım sayısı.
 * Kullanım sayısı **son** sırada değil, **eşitlik bozucu** (yük dağıtımı).
 *
 * ## Meşguliyet
 *
 * Aynı modele iki eşzamanlı çağrı, sağlayıcının dakika kotasını iki kat
 * hızlı tüketir ve 429 üretir. `pick` bu yüzden **şu an meşgul** olanı atlar.
 * Meşguliyet çağıran tarafından verilir (`inUse`), burada tutulmaz — durum
 * tek yerde yaşamalı.
 */
object ModelDispatch {

    /**
     * Aday = **hesap + model**. Aynı model iki hesapta iki ayrı adaydır:
     * kota ayrı, limit ayrı.
     *
     * @param accountKey anahtarı ayırt eden kimlik. Aynı `providerInstanceId`
     *   altında farklı anahtar **yoktur** (her anahtar kendi örneğidir), ama
     *   çağıran yine de açıkça verir — ileride tek örnek çok anahtar taşırsa
     *   burası hazır olur.
     */
    data class Seat(
        val providerInstanceId: String,
        val accountKey: String,
        val modelId: String,
        /** Modelin önceliği; büyük = daha önemli. */
        val priority: Int = 0,
        val contextWindow: Int? = null,
        val free: Boolean? = null,
        /** Bu model bu çalıştırmada kaç kez kullanıldı — yük dengeler. */
        val used: Int = 0,
    ) {
        /** Hesap + model kimliği: "aynı model mi" sorusunun doğru cevabı. */
        val key: String get() = "$providerInstanceId#$modelId"
    }

    /** Sıralama anahtarı — yüksek olan önce. */
    private fun rank(s: Seat): Int {
        var p = s.priority
        p += when {
            s.contextWindow == null -> 0
            s.contextWindow >= 1_000_000 -> 40
            s.contextWindow >= 200_000 -> 25
            s.contextWindow >= 100_000 -> 12
            else -> 0
        }
        if (s.free == true) p += 5
        return p
    }

    /**
     * Sıraya diz: önemli önce, eşitlikte **az kullanılmış** önce.
     *
     * @param inUse şu an çağrı yapan modeller (`Seat.key`); bunlar **en sona**
     *   düşer, atılmaz — hepsi meşgulse yine de birini seçmek gerekir.
     */
    fun order(seats: List<Seat>, inUse: Set<String> = emptySet()): List<Seat> =
        seats.sortedWith(
            // [2026-12-15] Meşgul olan SONA: `inUse` true olanın sıralama
            // anahtarı 1 olur; ARTAN sıralamada 1 sonra gelir. (İlk sürümde
            // `compareByDescending` yazmıştım — meşgulü ÖNE alıyordu; test
            // yakaladı.)
            compareBy<Seat> { if (it.key in inUse) 1 else 0 }
                .thenByDescending { rank(it) }
                .thenBy { it.used }
                .thenBy { it.key },
        )

    /**
     * Bir üyeye model seç.
     *
     * @param exclude bu ekibin **zaten aldığı** modeller (paylaştırma)
     * @param inUse şu an meşgul modeller
     * @return seçilen; boşsa `null` ("model yok" — uydurma atama yapılmaz)
     */
    fun pick(
        seats: List<Seat>,
        exclude: Set<String> = emptySet(),
        inUse: Set<String> = emptySet(),
    ): Seat? {
        val sirali = order(seats, inUse)
        // 1. Ne meşgul ne bu ekipte kullanılmış.
        sirali.firstOrNull { it.key !in inUse && it.key !in exclude }?.let { return it }
        // 2. Meşgul olmayan herhangi biri (paylaştırma kuralını gevşet).
        sirali.firstOrNull { it.key !in inUse }?.let { return it }
        // 3. Hepsi meşgulse en az kullanılmış (kota eşit dağılsın).
        return sirali.minByOrNull { it.used }
    }

    /**
     * Bir ekibin tamamına dağıt — `pick`'in paylaştırma kuralını **uygular**.
     *
     * Ölçülen kusur buydu: çağıranlar `exclude = emptySet()` veriyordu, yani
     * paylaştırma hiç olmuyordu.
     *
     * @return (üye indeksi → model) eşlemesi; model bulunamayan üye **yoktur**
     *   (eşlemede yer almaz — oturumun modelini devralır).
     */
    fun distribute(
        seats: List<Seat>,
        memberCount: Int,
        inUse: Set<String> = emptySet(),
    ): Map<Int, Seat> {
        if (seats.isEmpty()) return emptyMap()
        val secilen = LinkedHashMap<Int, Seat>()
        val kullanilan = HashSet<String>()
        for (i in 0 until memberCount) {
            val s = pick(seats, exclude = kullanilan, inUse = inUse) ?: continue
            secilen[i] = s
            kullanilan += s.key
            // Havuz dolduysa paylaştırma sıfırlanır: ikinci turda aynı
            // modeller yeniden dağıtılır (8 üye, 3 model → 3+3+2).
            if (kullanilan.size >= seats.size) kullanilan.clear()
        }
        return secilen
    }

    /**
     * "Kaç model var" sorusunun **dürüst** cevabı.
     *
     * İki sayı ayrı:
     * - `modelCount`: benzersiz model kimliği
     * - `accountModelPairs`: model × hesap — **kota** bu kadar
     *
     * Aynı URL'ye iki anahtar = bir model, iki kota. Bunları tek sayıya
     * indirmek kullanıcıyı yanıltır.
     */
    data class Inventory(
        val modelCount: Int,
        val accountModelPairs: Int,
        val accounts: Int,
        val freeCount: Int,
    ) {
        fun line(): String =
            "$modelCount model · $accountModelPairs model×hesap · " +
                "$accounts hesap · $freeCount ücretsiz"
    }

    fun inventory(seats: List<Seat>): Inventory = Inventory(
        modelCount = seats.map { it.modelId }.distinct().size,
        accountModelPairs = seats.map { it.key }.distinct().size,
        accounts = seats.map { it.providerInstanceId }.distinct().size,
        freeCount = seats.count { it.free == true },
    )

    /**
     * Meşguliyet defteri — **çağıran** tutar, burada yalnız sorgulanır.
     *
     * Neden burada değil: durum tek yerde yaşamalı. İki yerde tutulursa
     * biri güncellenir, diğeri eskir (`cakisma.py` kapısının konusu).
     */
    object Ledger {
        private val aktif = java.util.concurrent.ConcurrentHashMap<String, Int>()

        fun acquire(key: String) {
            aktif.merge(key, 1, Int::plus)
        }

        fun release(key: String) {
            aktif.computeIfPresent(key) { _, v -> if (v <= 1) null else v - 1 }
        }

        fun inUse(): Set<String> = aktif.keys.toSet()

        fun busyCount(key: String): Int = aktif[key] ?: 0
    }
}
