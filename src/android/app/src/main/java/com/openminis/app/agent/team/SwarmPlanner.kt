package com.openminis.app.agent.team

/**
 * [F7 · 2026-11-30] **Sürü planlayıcısı** — görev → küçük ağaç.
 *
 * ## Neden "100 ajan" değil
 *
 * Plan kararı (2026-11-28) iptal etti: maliyet doğrusal, fayda logaritmik.
 * Aynı dosyaları okuyan 20 işçi aynı şeyi söyler; 100 işçi telefonu ısıtır ve
 * toplam süreyi **uzatır**. Bu yüzden tavan **12 işçi, 2 seviye**.
 *
 * ## Neden saf
 *
 * Planlama bir **karar**; ağacın kendisi veri. Saf tutmak, testte "şu görev,
 * şu 12 işçi → şu ağaç" iddiasını kurmayı mümkün kılıyor. Model çağrısı yok:
 * bu sınıf LLM'e sormaz, **böler**. İçerik atamasını liderler yapar.
 *
 * ## Neden çakışma kontrolü
 *
 * Küçük ağaçta bile "aynı işi iki işçiye vermek" mümkün — ve bu, kullanıcı
 * için görünmez bir israf: iki işçi aynı dosyayı okur, iki rapor aynı cümleyi
 * yazar, orkestratör ikisini de okur. [plan] bu yüzden **başlık benzerliğini**
 * kontrol eder ve uyarır (hata değil uyarı: bazen aynı başlık gerçekten iki
 * ayrı iştir, ama söylemek zorunda).
 */
object SwarmPlanner {

    /** Bir işçinin lidere göndereceği raporun üst sınırı (bayt). */
    const val MAX_REPORT_BYTES = 300

    /** Derinlik: TOP(0) → lider(1) → işçi(2). Üçüncü seviye yok. */
    const val MAX_DEPTH = 2

    /** Bir ağaçta en çok lider. */
    const val MAX_LEADERS = 3

    data class Node(
        /** Kısa ad, ör. "L1" ya da "L1.W2". */
        val id: String,
        /** Kime rapor verir; kök için boş. */
        val parentId: String,
        /** 0 = orkestratör (kök), 1 = lider, 2 = işçi. */
        val depth: Int,
        /** Bu düğümün işi (görev diliminin başlığı). */
        val assignment: String,
    )

    data class Tree(
        val nodes: List<Node>,
        /** Gösterilecek uyarılar; boşsa plan temiz. */
        val warnings: List<String>,
        /** İşçi sayısı (liderler hariç). */
        val workers: Int,
        val leaders: Int,
    ) {
        /**
         * Plan **kullanılabilir** mi: işçi var VE ret uyarısı yok.
         *
         * Yalnız "RET yok" demek yetmezdi: boş görev listesi de ret değil ama
         * açılacak sürü yok. `ok` çağırana "kur" ya da "kurma" diyen tek bayrak
         * olmalı.
         */
        val ok: Boolean get() = workers > 0 && warnings.none { it.startsWith("RET") }
    }

    /**
     * [tasks] başlıklarından ağaç üretir. `workerCount` verilmezse görev
     * sayısından türetilir (en çok `CouncilScaling.MAX_SWARM_WORKERS`).
     *
     * Bölme kuralı: görevler sırayla liderlere paylaştırılır (round-robin),
     * çünkü görevler arasında bilinen bir bağımlılık yok — bu sınıf görev
     * içeriğini anlamaz, yalnızca sayar.
     */
    fun plan(tasks: List<String>, workerCount: Int? = null): Tree {
        val titles = tasks.map { it.trim() }.filter { it.isNotEmpty() }
        val warnings = mutableListOf<String>()

        if (titles.isEmpty()) {
            return Tree(
                nodes = listOf(Node(id = "ROOT", parentId = "", depth = 0, assignment = "")),
                warnings = listOf("Planlanacak görev yok — sürü açılmaz."),
                workers = 0,
                leaders = 0,
            )
        }

        val requested = workerCount ?: titles.size
        val capped = requested.coerceAtMost(CouncilScaling.MAX_SWARM_WORKERS)
        if (requested > CouncilScaling.MAX_SWARM_WORKERS) {
            // RET ile başlayan uyarı "plan reddedildi" demek: sessiz küçültme yok.
            warnings += "RET: ${CouncilScaling.swarmRefusal(requested)}"
        }

        // İşçi başına bir görev; görev azsa bazı işçiler boş kalır ve açılmaz.
        val usedWorkers = minOf(capped, titles.size)
        val leaderCount = when {
            usedWorkers <= 2 -> 1
            usedWorkers <= 8 -> if (usedWorkers <= 4) 1 else 2
            else -> MAX_LEADERS
        }

        // Aynı başlık iki kez: uyarı (hata değil), çünkü bazen gerçekten ayrı iştir.
        val dup = titles.groupingBy { it.lowercase() }.eachCount().filterValues { it > 1 }
        dup.keys.forEach { key ->
            warnings += "'${key}' ${dup[key]} kez verildi — iki işçi aynı dosyayı okursa " +
                "aynı raporu yazar. Başlıkları ayırın ya da tek işçiye verin."
        }

        val nodes = mutableListOf(Node("ROOT", "", 0, ""))
        // `+= mutableListOf()` Kotlin 2.x'te List<MutableList> aşırı yüklemesine
        // düşüyor ('val' cannot be reassigned). Açık `add` bunu kesinleştirir.
        val perLeader: MutableList<MutableList<String>> = mutableListOf()
        repeat(leaderCount) { perLeader.add(mutableListOf()) }
        titles.take(usedWorkers).forEachIndexed { i, title ->
            perLeader[i % leaderCount] += title
        }

        perLeader.forEachIndexed { li, slice ->
            val leaderId = "L${li + 1}"
            nodes += Node(
                id = leaderId,
                parentId = "ROOT",
                depth = 1,
                assignment = slice.firstOrNull()?.let { "lider: $it" }.orEmpty(),
            )
            slice.forEachIndexed { wi, title ->
                nodes += Node(
                    id = "$leaderId.W${wi + 1}",
                    parentId = leaderId,
                    depth = 2,
                    assignment = title,
                )
            }
        }

        return Tree(
            nodes = nodes,
            warnings = warnings,
            workers = perLeader.sumOf { it.size },
            leaders = leaderCount,
        )
    }

    /**
     * Bir düğümün altındaki raporu kısaltır. İşçi **ham transcript göndermez**:
     * 12 işçinin tam metni orkestratörün bağlamını patlatır (planın kabul
     * ölçütü: 12 işçide orkestratör bağlamı ≤ 8k token).
     */
    fun trimReport(text: String, limit: Int = MAX_REPORT_BYTES): String {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= limit) return text.trim()
        // Bayt sınırında kesmek UTF-8 karakterini bölebilir: karakter karakter ilerle.
        var used = 0
        val out = StringBuilder()
        for (ch in text.trim()) {
            val size = ch.toString().toByteArray(Charsets.UTF_8).size
            if (used + size > limit - 3) break
            out.append(ch)
            used += size
        }
        return out.toString().trimEnd() + "…"
    }

    /** Verilen derinlikte `delegate_task` görünür mü? (F7 kuralı) */
    fun canDelegate(depth: Int): Boolean = depth < MAX_DEPTH

    /**
     * F7 · 2026-11-30 — **Bugün açık olan** derinlik; ağacın kuralı değil.
     *
     * `MAX_DEPTH = 2` ağacın şekli: orkestratör → lider → işçi. `ACTIVE_DEPTH`
     * ise bir **maliyet ayarı**: kaçıncı kademeye kadar gerçekten devredilsin.
     *
     * Değer `2` (kullanıcı onayı, 2026-11-30). Öncesi `1`'di ve gerekçesi
     * şuydu: ikinci kademe **çarpımsal** maliyet demek (4 işçi × 4 torun = 16
     * eşzamanlı çağrı, akış yuvası 6). Açıldığında bu tavan kendiliğinden
     * uygulanmıyor; onu `CouncilScaling`/`SessionConcurrencyManager` sınırları
     * ve `delegate_task` tur bütçesi tutuyor.
     *
     * Ayar tek sabitte duruyor ki kapatmak tek satır olsun: `1` yazınca
     * davranış eski hâline döner, hiçbir çağrı yeri değişmez.
     */
    const val ACTIVE_DEPTH = 2

    /** [ACTIVE_DEPTH] sınırına göre: bu derinlikteki ajan devredebilir mi? */
    fun mayDelegate(depth: Int): Boolean = depth < ACTIVE_DEPTH

    /**
     * Ret metni. `depth` çağıranın kendi derinliği: sebep "sen zaten çocuksun"
     * değil, "bu dalda devretme kapalı, işi kendin yap ya da yukarı raporla"
     * olmalı — modelin elindeki tek eylem yukarı raporlamak.
     */
    fun delegateRefusal(depth: Int): String =
        "Error: delegate_task is not available at depth $depth — delegation is open " +
            "only at depth < $ACTIVE_DEPTH (the tree is at most $MAX_DEPTH levels: " +
            "you → leader → worker). Do the work yourself, or report upward."
}
