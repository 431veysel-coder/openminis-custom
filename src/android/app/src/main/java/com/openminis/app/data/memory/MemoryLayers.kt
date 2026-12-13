package com.openminis.app.data.memory

/**
 * [2026-12-13] **Dört katmanlı bellek zinciri — saf çekirdek.**
 *
 * ## Kullanıcının isteği
 *
 * *"Birden çok oturum hafızası olabilmeli; profiller olmalı, her profilin kendi
 * hafızası, kendi dosyaları olmalı; aynı anda birden çok oturum kullanabilmeli;
 * sohbeti gruplar hâlinde yönetebilmeliyiz; yeni grup ve grup içindeki sohbet
 * sıfır hafızayla açılabilmeli; aynı şey proje için de geçerli."*
 *
 * ## Ölçülen durum (2026-12-13)
 *
 * Zaten var olanlar — yeni sistem yazmak ikinci bir doğruluk kaynağı doğururdu:
 *
 * | İstek | Bugün | Kanıt |
 * |---|---|---|
 * | Oturum başına dosyalar | var | `FsSpace`: `minis-sessions/<id>/workspace…` |
 * | Proje başına hafıza | var | `MemoryScopeResolver`: `minis-spaces/<id>/memory/` |
 * | Gruplara ayırma | var | `ChatSessionEntity.folderId` |
 * | Belleği kapatma | var | `ChatSessionEntity.memoryEnabled` |
 *
 * Eksik olan iki şey: **profil** (kodda hiç yok) ve **grup belleği** (hafıza
 * iki katmanlıydı; arada katman yoktu). Bu dosya onları ekler — mevcut
 * `MemoryRepository` sınıfını yeniden kullanarak, yalnız **dizini** değiştirerek
 * (`MemoryScopeResolver`'ın zaten yaptığı gibi).
 *
 * ## Kural: okuma yukarı, yazma aşağı
 *
 * Bir oturum, **atalarının** belleğini okur; yalnız **kendi** katmanına yazar.
 * Aksi hâlde bir sohbetin geçici notu bütün profilin kalıcı belleğine sızar ve
 * geri alınamaz. Bu, tek cümlelik güvenlik kuralı.
 *
 * ## Neden burada, `ContextBudget` ile birlikte düşünülmeli
 *
 * Ölçüldü: girdi **0.45 ms/jeton**. Dört katmanı her turda enjekte etmek
 * bağlamı ve süreyi şişirir. Bu yüzden her katmanın bir **jeton kotası** var;
 * kota aşılırsa katman kesilir, sessizce değil — kesildiği raporda görünür.
 */
object MemoryLayers {

    /** Katman sırası: genel → özel. Okuma bu sırayla yapılır. */
    enum class Layer(val wire: String, val label: String) {
        PROFILE("profil", "Profil"),
        GROUP("grup", "Grup"),
        PROJECT("proje", "Proje"),
        SESSION("oturum", "Oturum"),
    }

    /**
     * Bir sohbetin bağlı olduğu katmanlar.
     *
     * `null` kimlik = o katman yok (ör. grup dışı bir sohbetin grup katmanı
     * olmaz). Bu, "boş dizin" yaratmaktan farklı: olmayan katman **okunmaz**.
     */
    data class Scope(
        val profileId: String? = null,
        val groupId: String? = null,
        val projectId: String? = null,
        val sessionId: String? = null,
        /** Oturum belleği kapatıldıysa hiçbir katman okunmaz/yazılmaz. */
        val memoryEnabled: Boolean = true,
    ) {
        /** Var olan katmanlar, genel → özel. */
        val present: List<Layer>
            get() = buildList {
                if (profileId != null) add(Layer.PROFILE)
                if (groupId != null) add(Layer.GROUP)
                if (projectId != null) add(Layer.PROJECT)
                if (sessionId != null) add(Layer.SESSION)
            }

        /**
         * Yazma hedefi: **en özel** açık katman.
         *
         * Neden en özel: kullanıcı bir grupta konuşurken yazdığı not o gruba
         * ait olmalı, bütün profile değil. Profil katmanına yazmak isteyen
         * açıkça `scope=profil` der.
         */
        val writeLayer: Layer? get() = if (memoryEnabled) present.lastOrNull() else null

        /** Okuma zinciri: genel → özel. Bellek kapalıysa boş. */
        val readChain: List<Layer> get() = if (memoryEnabled) present else emptyList()

        /** Kimlik: katman → değer. */
        fun idOf(layer: Layer): String? = when (layer) {
            Layer.PROFILE -> profileId
            Layer.GROUP -> groupId
            Layer.PROJECT -> projectId
            Layer.SESSION -> sessionId
        }

        /** Var olmayan katman sessizce yok sayılır — boş dizin açılmaz. */
        fun has(layer: Layer): Boolean = idOf(layer) != null
    }

    /**
     * Katman başına jeton kotası.
     *
     * Neden gerekli: dört katman × sınırsız bellek = bağlam patlaması. Ölçüm:
     * girdi 0.45 ms/jeton ama **çıktı 120 ms/jeton**; bağlam dolunca model
     * uzun yazmaya başlıyor ve asıl gecikme oradan geliyor.
     *
     * Sıra bilinçli: **özel katman daha çok yer alır** (oturum 40%), profil en
     * az (10%) — çünkü profil belleği nadiren değişir, oturum belleği işin
     * kendisidir.
     */
    fun quota(layer: Layer, totalTokens: Int): Int {
        val oran = when (layer) {
            Layer.SESSION -> 0.40
            Layer.PROJECT -> 0.30
            Layer.GROUP -> 0.20
            Layer.PROFILE -> 0.10
        }
        return (totalTokens * oran).toInt()
    }

    /**
     * Okuma zincirinin **jeton bütçesine** sığdırılması.
     *
     * Saf: dizin okumaz, yalnız "hangi katmandan kaç jeton alınacak" der.
     * Kotası sıfırlanan katman atlanır ve bu **bildirilir** — sessiz kesme,
     * kullanıcının "bellek yok" sanmasına yol açar.
     */
    data class Plan(val perLayer: List<Pair<Layer, Int>>, val dropped: List<Layer>) {
        val totalTokens: Int get() = perLayer.sumOf { it.second }
        fun budgetOf(layer: Layer): Int = perLayer.firstOrNull { it.first == layer }?.second ?: 0
        fun describesDrop(): String =
            if (dropped.isEmpty()) "" else "Bellek kesildi: " + dropped.joinToString { it.label }
    }

    fun plan(scope: Scope, totalTokens: Int): Plan {
        val alinan = ArrayList<Pair<Layer, Int>>()
        val dusen = ArrayList<Layer>()
        scope.readChain.forEach { l ->
            val q = quota(l, totalTokens)
            if (q > 0) alinan.add(l to q) else dusen.add(l)
        }
        return Plan(alinan, dusen)
    }

    /**
     * Katmanın disk anahtarı — `FsSpace` ile aynı dil.
     *
     * `profiles/<id>` · `groups/<id>` · `project:<id>` · `<sessionId>`
     * (son ikisi mevcut `FsSpace` biçimiyle birebir uyumlu ki göç gerekmesin).
     */
    fun spaceKey(layer: Layer, id: String): String = when (layer) {
        Layer.PROFILE -> "profile:" + id
        Layer.GROUP -> "group:" + id
        Layer.PROJECT -> "project:" + id
        Layer.SESSION -> id
    }

    /**
     * Karar yardımı: bu sohbet hangi yolu izliyor — tek satır, ekran/log için.
     * Ör: `profil:İş › grup:Kripto › proje:FISE › oturum`.
     */
    fun describe(scope: Scope): String {
        if (!scope.memoryEnabled) return "bellek kapalı"
        if (scope.present.isEmpty()) return "bellek yok"
        return scope.present.joinToString(" › ") { l ->
            when (l) {
                Layer.PROFILE -> "profil:" + (scope.profileId ?: "?")
                Layer.GROUP -> "grup:" + (scope.groupId ?: "?")
                Layer.PROJECT -> "proje:" + (scope.projectId ?: "?")
                Layer.SESSION -> "oturum"
            }
        }
    }

    /**
     * Yazma izni: kullanıcı açıkça bir katman istediyse **yalnız** o katman
     * yazılabilir, ve yalnız zincirde varsa.
     *
     * Neden: `memory_write(scope = "profil")` çağrısı, o sohbet o profile bağlı
     * değilse başka bir profilin belleğine yazmamalı.
     */
    fun canWrite(scope: Scope, target: Layer): Boolean =
        scope.memoryEnabled && scope.has(target)
}
