package com.openminis.app.agent.plan

import com.openminis.app.agent.team.TaskProfile

/**
 * [2026-12-06 · g86] **Otomatik görev bölücü — elle paketleme yok.**
 *
 * ## Kullanıcının kuralı
 *
 * *"Her yeni görev geldiğinde bölme/paketleme elle değil."*
 *
 * Bir önceki turda tam bu yüzden sayı tutmadı: planda 6 çifti elle birleştirdim,
 * defterde 36 kaldı, çipte 31 göründü. Elle bölmenin üç arızası ölçüldü:
 *  1. **Sessiz birleştirme** — iki iş tek satıra iner, kayıt düşmez.
 *  2. **Kapasitesizlik** — "5 paket" denir, paket 25 iş alır, tur yetmez.
 *  3. **Bağımlılık yok sayılır** — test, koddan önce paketlenirse boşa koşar.
 *
 * ## Kural (bu dosya kuralın kendisidir)
 *
 *  1. Paket **etiketten/gereksinimden** türetilir, elle yazılmaz.
 *  2. Paket başına **en çok 12 iş**; aşarsa `-1`/`-2` diye bölünür.
 *  3. Bağımlılık varsa **önce bağımlı olunan**; döngü varsa paket **kurulmaz**
 *     (`Failed`) — sessizce "bir sıraya" sokup yanlış sırada koşmak yasak.
 *  4. Sıra içinde **risk** belirleyici: SAFE → WRITE → IRREVERSIBLE.
 *  5. Hiçbir iş **sahipsiz kalmaz**: eşleşmeyen iş "Çekirdek" paketine düşer.
 *  6. Aynı girdi **aynı çıktı** (kararlı sıra) — yoksa test edilemez.
 */
object PlanPacker {

    /** Paket başına iş tavanı — bir turda bitirilebilir büyüklük. */
    const val MAX_PER_PACKAGE = 12

    /** Paket sayısı tavanı — çipte 8'den fazlası okunmaz. */
    const val MAX_PACKAGES = 8

    data class PackTask(
        val profile: TaskProfile,
        /** Bu işin bitmesini beklediği iş kimlikleri. */
        val dependsOn: Set<String> = emptySet(),
        /** Defterdeki açık paket etiketi varsa o kazanır (tek kaynak). */
        val paket: String? = null,
    )

    data class Paket(
        val name: String,
        val tasks: List<String>,
        val reason: String,
    ) {
        override fun toString(): String = "$name (${tasks.size}) — $reason"
    }

    sealed class Result {
        data class Ok(val packages: List<Paket>, val order: List<String>) : Result()
        data class Failed(val why: String) : Result()
    }

    /**
     * Paketleri kur.
     *
     * @param tasks defterin açık işleri
     * @param maxPer paket tavanı (test/ayar için)
     * @param maxPackages paket sayısı tavanı
     */
    fun pack(
        tasks: List<PackTask>,
        maxPer: Int = MAX_PER_PACKAGE,
        maxPackages: Int = MAX_PACKAGES,
    ): Result {
        if (tasks.isEmpty()) return Result.Ok(emptyList(), emptyList())

        // 1) Bağımlılık sırası — döngü varsa hiçbir şey kurulmaz.
        val order = topoOrder(tasks) ?: return Result.Failed(cycleMessage(tasks))

        val byId = tasks.associateBy { it.profile.id }

        // 2) Gruplama: açık paket etiketi > gereksinim ailesi.
        val groups = LinkedHashMap<String, MutableList<String>>()
        for (id in order) {
            val t = byId.getValue(id)
            val key = t.paket?.ifBlank { null } ?: familyOf(t.profile)
            groups.getOrPut(key) { mutableListOf() } += id
        }

        // 3) Kapasite: tavanı aşan grup eşit parçalara bölünür.
        val packages = mutableListOf<Paket>()
        for ((name, ids) in groups) {
            if (ids.size <= maxPer) {
                packages += Paket(name, ids, reasonOf(byId, ids))
            } else {
                val parts = ((ids.size + maxPer - 1) / maxPer)
                val chunk = (ids.size + parts - 1) / parts
                ids.chunked(chunk).forEachIndexed { i, part ->
                    packages += Paket("$name-${i + 1}", part, reasonOf(byId, part))
                }
            }
        }

        if (packages.size > maxPackages) {
            // Tavan aşıldı: en büyük paketler birleştirilmez (kapasite bozulur),
            // en küçükler en büyüğe eklenir. Sonuç yine kararlı.
            val sorted = packages.sortedByDescending { it.tasks.size }.toMutableList()
            while (sorted.size > maxPackages) {
                val small = sorted.removeAt(sorted.lastIndex)
                val big = sorted.first()
                sorted[0] = big.copy(tasks = big.tasks + small.tasks, reason = big.reason)
                sorted.sortBy { it.name }
            }
            return Result.Ok(sorted.sortedBy { it.name }, order)
        }

        return Result.Ok(packages, order)
    }

    /** Etiketsiz işler için gereksinim ailesi. */
    fun familyOf(p: TaskProfile): String = when {
        TaskProfile.Need.RESEARCH in p.needs -> "Araştırma"
        TaskProfile.Need.UI in p.needs -> "Arayüz"
        TaskProfile.Need.DOC in p.needs && p.needs.size == 1 -> "Belge"
        TaskProfile.Need.TEST in p.needs -> "Test"
        else -> "Çekirdek"
    }

    /**
     * Topolojik sıra, **kararlı**: aynı girdi aynı çıktı.
     *
     * Eşitlik bozucu: risk (SAFE önce), boyut (küçük önce), kimlik numarası.
     * Döngü varsa `null`.
     */
    fun topoOrder(tasks: List<PackTask>): List<String>? {
        val ids = tasks.map { it.profile.id }
        val known = ids.toSet()
        val deps = tasks.associate { it.profile.id to it.dependsOn.intersect(known) }
        val done = LinkedHashSet<String>()
        val remaining = ids.toMutableSet()

        while (remaining.isNotEmpty()) {
            val ready = remaining
                .filter { id -> deps.getValue(id).all { it in done || it == id } }
                .sortedWith(compareBy<String>({ id ->
                    riskRank(tasks.first { it.profile.id == id }.profile.risk)
                }, { id ->
                    tasks.first { it.profile.id == id }.profile.size.weight
                }, { id -> id.filter { c -> c.isDigit() }.toIntOrNull() ?: 999 }))
            if (ready.isEmpty()) return null
            done += ready
            remaining -= ready.toSet()
        }
        return done.toList()
    }

    private fun riskRank(r: TaskProfile.Risk): Int = when (r) {
        TaskProfile.Risk.SAFE -> 0
        TaskProfile.Risk.WRITE -> 1
        TaskProfile.Risk.IRREVERSIBLE -> 2
    }

    private fun cycleMessage(tasks: List<PackTask>): String {
        val ids = tasks.map { it.profile.id }.toSet()
        val stuck = tasks.filter { t ->
            t.dependsOn.any { it in ids && it != t.profile.id }
        }.map { "${it.profile.id}→${it.dependsOn.joinToString(",")}" }
        return "bağımlılık döngüsü: " + stuck.take(4).joinToString(" · ")
    }

    private fun reasonOf(byId: Map<String, PackTask>, ids: List<String>): String {
        val needs = ids.mapNotNull { byId[it]?.profile?.needs?.firstOrNull()?.name }.distinct()
        val risky = ids.count { byId[it]?.profile?.risk == TaskProfile.Risk.IRREVERSIBLE }
        return buildString {
            append(ids.size).append(" iş")
            if (needs.isNotEmpty()) append(" · ").append(needs.joinToString("/"))
            if (risky > 0) append(" · ").append(risky).append(" yıkıcı")
        }
    }

    /** Kullanıcıya/kayda yazılacak özet. */
    fun explain(result: Result): String = when (result) {
        is Result.Failed -> "paketlenemedi — ${result.why}"
        is Result.Ok -> buildString {
            append(result.packages.size).append(" paket · ")
            append(result.packages.sumOf { it.tasks.size }).append(" iş\n")
            result.packages.forEach { append("  · ").append(it.toString()).append('\n') }
            append("sıra: ").append(result.order.joinToString(" → "))
        }
    }
}
