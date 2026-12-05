package com.openminis.app.agent.team

/**
 * [EYS · §5.7 / §11.3-11.5] **Görev kuyruğu** — saf sıralama ve hazırlık kararı.
 *
 * ## Neden ayrı sınıf
 *
 * Kuyruk üç ayrı ekranda birden sorulacak ("sırada ne var", "neden bekliyor",
 * "hangi iş hangisini bekliyor"). Kural ekranda yazılırsa iki ekran iki farklı
 * cevap verir — bu depoda bir kez yaşandı (`.56`, iki ayrı özet).
 *
 * ## Kurallar
 *
 * 1. **Bağımlılık önce gelir.** Bağımlılığı kapanmamış görev "hazır" değildir,
 *    önceliği ne olursa olsun.
 * 2. **Öncelik sıralar, aclığa yenilir.** Bekleyen bir görev her turda biraz
 *    öne gelir: sürekli kritik iş üreten bir ekip, düşük öncelikli işi sonsuza
 *    kadar bekletemez (§5.7 "adil kuyruk"). Yaşlanma, öncelik farkını
 *    [AGING_PER_MINUTE] dakikada bir kademe kapatır.
 * 3. **Döngü sessizce kaybolmaz.** A→B→A gibi kapalı bir bağımlılık hiçbir
 *    zaman hazır olmaz; [blocked] bunu `CYCLE` diye adlandırır ve kullanıcı
 *    "neden hiç başlamıyor" sorusunun cevabını görür.
 * 4. **Aynı görev iki kez sayılmaz.** Bağımlılık listesinde kendini gösteren
 *    görev de döngü sayılır.
 *
 * ## Zaman
 *
 * `nowMs` dışarıdan verilir: testte saat donmuş olmalı, yoksa "yaşlanma
 * çalışıyor mu" sorusu koşuya göre değişen bir cevap üretir.
 */
object TaskQueue {

    /** Yaşlanma: her bu kadar dakikada bir öncelik kademesi kapanır. */
    const val AGING_PER_MINUTE = 30

    /** Yaşlanmanın kapatabileceği en fazla kademe — kritik'e kadar yükselmez. */
    const val AGING_MAX_STEPS = 3

    enum class BlockReason {
        /** Bağımlılığı henüz kapanmadı. */
        WAITING,

        /** Bağımlılık grafiğinde kapalı döngü var — hiçbir zaman açılmaz. */
        CYCLE,

        /** Bağımlı olduğu görev düşürüldü (yapılmayacak); karar kullanıcının. */
        DROPPED_DEPENDENCY,
    }

    data class Entry(
        val task: TeamTask,
        val blocked: Boolean,
        val reason: BlockReason? = null,
        /** Hazır olanlar için sıralama anahtarı; küçük = önce. */
        val effectiveRank: Int = task.priority.rank,
        /** Güne bağlı yaşlanma kademesi (0..AGING_MAX_STEPS). */
        val agedSteps: Int = 0,
        /** Bekleme süresi, dakika. */
        val waitingMinutes: Long = 0L,
    )

    private fun isOpen(task: TeamTask): Boolean =
        task.state == TaskState.OPEN || task.state == TaskState.DOING

    private fun isDone(task: TeamTask): Boolean = task.state == TaskState.DONE

    /**
     * Kuyruğu kur: hazır görevler sıralı, bekleyenler gerekçeli.
     *
     * Yalnız `OPEN`/`DOING` görevler kuyruğa girer; biten/iptal olan iş kuyruk
     * değildir. Girdi listesi değiştirilmez.
     */
    fun build(tasks: List<TeamTask>, nowMs: Long): List<Entry> {
        val byId = tasks.associateBy { it.id }
        val cycleMembers = findCycleMembers(tasks)
        return tasks.filter(::isOpen).map { task ->
            val waitingMinutes = ((nowMs - task.createdAtMs).coerceAtLeast(0L)) / 60_000L
            val aged = minOf(AGING_MAX_STEPS, (waitingMinutes / AGING_PER_MINUTE).toInt())
            // Yaşlanma yalnız NORMAL ve altını yukarı çeker; kritik iş zaten
            // en önde, ona dokunmak sıralamayı bozar.
            val effective = if (task.priority.rank >= TaskPriority.NORMAL.rank) {
                (task.priority.rank - aged).coerceAtLeast(TaskPriority.HIGH.rank)
            } else {
                task.priority.rank
            }

            val reason: BlockReason? = when {
                task.dependsOn.any { it == task.id } -> BlockReason.CYCLE
                task.id in cycleMembers -> BlockReason.CYCLE
                task.dependsOn.any { dep -> byId[dep]?.let { it.state == TaskState.DROPPED } == true } ->
                    BlockReason.DROPPED_DEPENDENCY
                task.dependsOn.any { dep -> byId[dep]?.let { !isDone(it) } ?: false } -> BlockReason.WAITING
                // Var olmayan bağımlılık: silinmiş bir göreve bağlanmış. Sonsuza
                // kadar beklemek yerine "bekliyor" demek dürüst olan — görev
                // gerçekten yok.
                task.dependsOn.any { dep -> byId[dep] == null } -> BlockReason.WAITING
                else -> null
            }
            Entry(
                task = task,
                blocked = reason != null,
                reason = reason,
                effectiveRank = effective,
                agedSteps = aged,
                waitingMinutes = waitingMinutes,
            )
        }.sortedWith(
            // Hazırlar önce, sonra etkin sıra, sonra eskiden yeniye (eşitlikte
            // bekleyen kazanır — aclık kuralının ikinci yarısı).
            compareBy<Entry>({ it.blocked }, { it.effectiveRank }, { it.task.createdAtMs }),
        )
    }

    /** Sıraya girecek hazır görevler, önceliğe göre. */
    fun ready(tasks: List<TeamTask>, nowMs: Long): List<TeamTask> =
        build(tasks, nowMs).filter { !it.blocked }.map { it.task }

    /** Bekleyenler, gerekçesiyle. */
    fun blocked(tasks: List<TeamTask>, nowMs: Long): List<Entry> =
        build(tasks, nowMs).filter { it.blocked }

    /**
     * Döngüye dahil görev kimlikleri.
     *
     * Ayrı hesap, çünkü "hazır mı" sorusu tek görev için yeterli değil: A→B→A
     * zincirinde A'nın B'si de B'nin A'sı da kapanmamış görünür ve ikisi de
     * "WAITING" diye listelenir; oysa hiçbiri asla açılmayacak. Kullanıcıya
     * "bekliyor" demek, olmayacak bir şeyi beklemek olurdu.
     */
    fun findCycleMembers(tasks: List<TeamTask>): Set<String> {
        val byId = tasks.associateBy { it.id }
        val color = HashMap<String, Int>() // 0 yok, 1 yolda, 2 bitti
        val inCycle = HashSet<String>()

        fun visit(id: String, path: MutableList<String>) {
            when (color[id]) {
                2 -> return
                1 -> {
                    // Yolda bulundu: yolun bu noktadan sonrası döngü.
                    val start = path.indexOf(id)
                    if (start >= 0) inCycle.addAll(path.subList(start, path.size))
                    inCycle.add(id)
                    return
                }
                else -> Unit
            }
            color[id] = 1
            path.add(id)
            byId[id]?.dependsOn?.forEach { dep -> if (byId.containsKey(dep)) visit(dep, path) }
            path.removeAt(path.size - 1)
            color[id] = 2
        }

        tasks.forEach { visit(it.id, mutableListOf()) }
        return inCycle
    }

    /** İnsan dili gerekçe; ekran kendi metnini yazmasın diye tek kaynak. */
    fun reasonKey(reason: BlockReason): String = when (reason) {
        BlockReason.WAITING -> "queue_reason_waiting"
        BlockReason.CYCLE -> "queue_reason_cycle"
        BlockReason.DROPPED_DEPENDENCY -> "queue_reason_dropped_dep"
    }
}
