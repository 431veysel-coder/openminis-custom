package com.openminis.app.agent.plan

import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-05] **Görev sırası** — sohbetin kendi iş listesi.
 *
 * ## Neden `TeamTask`'tan ayrı
 *
 * `TaskBoard` ekip koşusunun çıktısıdır: bir koşu açar, görevler konseyin
 * kararlarından doğar, KOŞU biter ama pano kalır. Buradaki liste başka bir şey:
 * **kullanıcının bu sohbetteki işi**. Tek bir koşuya bağlı değil, koşular
 * arasında yaşıyor, ekranda sağ altta duruyor ve model her turda ilerletiyor.
 *
 * İkisini birleştirmek cazipti; yapılmadı çünkü `TeamTask` düz (ağaç yok) ve
 * `runId` ile anlam kazanıyor. Buradaki listenin tam tersi özelliği var:
 * **ağaç** (alt görev, yan görev, varyant) ve koşu kimliği yok.
 *
 * ## Üç tür düğüm — kullanıcı istedi
 *
 * - [PlanKind.MAIN] ana görev: sıranın bel kemiği.
 * - [PlanKind.SIDE] yan görev: ana işi bitirmek için değil, yolda çıkan iş.
 *   Sırayı **durdurmaz**; ana görev bitince yan görevler kendi aralarında koşar.
 * - [PlanKind.VARIANT] varyant: aynı işin alternatif yolu (A yöntemi / B yöntemi).
 *   Varyantlar bir grupta yaşar; biri seçilince diğerleri `SKIPPED` olur —
 *   böylece "iki yolu da bitirdim" gibi olmayan bir durum listeye yazılmaz.
 *
 * ## Kural: `DONE` kanıt ister
 *
 * `TaskBoard`'daki kural burada da geçerli, ama ölçüsü farklı: bu liste
 * kullanıcının gözü önünde. Kanıt **kısa bir not** olabilir ("CI yeşil"),
 * boş olamaz. `complete()` notsuz çağrılırsa düğüm `DONE` olmaz — `DOING`
 * kalır ve model bir sonraki turda not yazmak zorunda kalır. Bu, listenin
 * "her şey bitti" görünüp hiçbir şeyin bitmediği hâline karşı tek savunma.
 *
 * ## Neden saf
 *
 * Dosya yok, Android yok, saat yok. Aynı kalıp `TaskQueue`, `RunJournal`,
 * `ClipPlanCodec` ile: karar JVM testinde sınanır, yazma [PlanStore]'da.
 */
enum class PlanState(val wire: String) {
    /** Sırada, kimse dokunmadı. */
    PENDING("pending"),

    /** Şu an üzerinde çalışılıyor. Aynı anda birden fazla olabilir (yan görev). */
    DOING("doing"),

    /** Bitti — [PlanNode.proof] dolu olmak zorunda. */
    DONE("done"),

    /** Yapılmayacak: ya varyant seçilmedi ya da kullanıcı vazgeçti. */
    SKIPPED("skipped"),
    ;

    val isOpen: Boolean get() = this == PENDING || this == DOING

    companion object {
        fun parse(raw: String?): PlanState =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: PENDING
    }
}

/**
 * Düğümün sıradaki işle ilişkisi.
 *
 * [VARIANT] düğümleri **kardeş** olmak zorunda değil: bir varyant başka bir
 * görevin altında da durabilir. Grup anahtarı [PlanNode.variantGroup]'tur, konum
 * değil — böylece "A yolu" ve "B yolu" farklı dallarda olsa da biri seçilince
 * diğeri kapanır.
 */
enum class PlanKind(val wire: String) {
    MAIN("main"),
    SIDE("side"),
    VARIANT("variant"),
    ;

    companion object {
        fun parse(raw: String?): PlanKind =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: MAIN
    }
}

/**
 * Bir düğüm. `id` **kararlı**: model güncelleme yaparken eskisini değil aynısını
 * taşır; kimlik üretimi [TaskPlan.childId]'de, düğümün kendi içinde değil —
 * böylece `copy()` kimliği bozmaz.
 */
data class PlanNode(
    val id: String,
    val title: String,
    val state: PlanState = PlanState.PENDING,
    val kind: PlanKind = PlanKind.MAIN,
    /** Alt görevler, sırayla. Boş = yaprak. */
    val children: List<PlanNode> = emptyList(),
    /** Bitiş kanıtı: kısa, ölçülebilir bir cümle. `DONE` için zorunlu. */
    val proof: String = "",
    /** Varyant grubu: aynı anahtar = aynı işin alternatifleri. */
    val variantGroup: String = "",
    /**
     * [2026-12-05] **Şu an ne yapılıyor** — canlı durum satırı.
     *
     * Kullanıcının şikâyeti: "görevler görünüyor ama bitti mi devam mı ediyor,
     * hangi işlemde, belli değil". Durum (`state`) **hangi aşamada** olduğunu
     * söyler, `detail` **ne yapıldığını**. İkisi ayrı: `DOING` + "CI bekleniyor"
     * ile `DOING` + "dosya okunuyor" aynı renkte ama farklı iştir.
     *
     * Boş olabilir; boşsa satır gösterilmez (uydurma metin yazılmaz).
     */
    val detail: String = "",
    /** `DOING`'e geçiş anı (ms). 0 = bilinmiyor; süre uydurulmaz. */
    val startedAtMs: Long = 0L,
    /** `DONE`/`SKIPPED` anı (ms). 0 = bilinmiyor. */
    val closedAtMs: Long = 0L,
) {
    val isLeaf: Boolean get() = children.isEmpty()

    /** Varyant ise seçilmiş mi. Seçim, grupta `DONE`/`DOING` olan kardeşle anlaşılır. */
    val hasOpenWork: Boolean
        get() = when (state) {
            PlanState.PENDING, PlanState.DOING -> true
            else -> children.any { it.hasOpenWork }
        }
}

/**
 * Ağacın tamamı + ilerleme.
 *
 * Sayaçlar **yaprakları** sayar: "3/7" demek yedi iş kaldı demek. Bir ana görev
 * üç alt göreve ayrıldıysa ana görev kendisi sayılmaz — yoksa alt görevler
 * bitmeden ana görev "yarım" görünür ve ilerleme iki kez sayılır.
 */
data class TaskPlan(
    val title: String = "",
    val roots: List<PlanNode> = emptyList(),
    /** Son değişiklik (ms). Sadece gösterim/karşılaştırma için, karar için değil. */
    val updatedAtMs: Long = 0L,
) {
    // ── Sayaçlar ────────────────────────────────────────────────────────────

    /** Tüm yapraklar, derinlik bilgisiyle. UI ve JSON aynı sırayı görsün. */
    fun leaves(): List<Pair<PlanNode, Int>> {
        val out = ArrayList<Pair<PlanNode, Int>>()
        fun walk(nodes: List<PlanNode>, depth: Int) {
            nodes.forEach { n ->
                if (n.isLeaf) out += n to depth else walk(n.children, depth + 1)
            }
        }
        walk(roots, 0)
        return out
    }

    /** İlerleme: biten / (biten + açık). `SKIPPED` paydaya **girmez**. */
    fun progress(): Progress {
        val leaves = leaves().map { it.first }
        val done = leaves.count { it.state == PlanState.DONE }
        val skipped = leaves.count { it.state == PlanState.SKIPPED }
        val total = leaves.size - skipped
        return Progress(done = done, total = total, skipped = skipped)
    }

    data class Progress(val done: Int, val total: Int, val skipped: Int) {
        /** 0..1. Payda 0 ise 0 — "bitmedi" demek, "%100" demek değil. */
        val fraction: Double get() = if (total <= 0) 0.0 else done.toDouble() / total.toDouble()
        val percent: Int get() = Math.round(fraction * 100).toInt()
        val allDone: Boolean get() = total > 0 && done >= total
    }

    /**
     * Sıradaki iş: derinlik-önce, **ana görevler önce**.
     *
     * Neden ana önce: yan görev tanımı gereği ana işi bitirmek için değil, yolda
     * çıkan iştir. Yan görevi ana görevin önüne koymak sırayı yan göreve
     * çevirir — ve kullanıcı "asıl iş neydi" diye sorar.
     */
    fun next(): PlanNode? {
        val depthFirst = leaves().firstOrNull {
            it.first.state.isOpen && it.first.kind != PlanKind.SIDE
        }
        if (depthFirst != null) return depthFirst.first
        return leaves().firstOrNull { it.first.state.isOpen }?.first
    }

    /**
     * [P2 · 2026-12-06] **Biten işten sıradakine otomatik geçiş.**
     *
     * Kullanıcının sözü: *"yapılan görev görev sırasında bitti olarak
     * işaretlenmeli, sıradaki göreve otomatik olarak geçiş yapacak."*
     *
     * `complete()` yalnız o düğümü kapatıyordu; sıradaki görev `PENDING`
     * kalıyordu ve çip "hiçbir şey olmuyor" gibi görünüyordu. Bu metot bir
     * sonraki açık yaprağı `DOING` yapar.
     *
     * Kurallar:
     *  - Aynı anda **tek** görev `DOING` (çip tek satır gösterir; iki "şu an"
     *    olmaz).
     *  - Yan görev varsa ve ana görev açıksa, `next()` ana görevi seçer.
     *  - Hepsi bittiyse dokunmaz (`null` döner) — plan kapanır, yeni görev
     *    uydurulmaz.
     */
    fun advance(nowMs: Long = 0L): Pair<TaskPlan, PlanNode?> {
        val target = leaves().firstOrNull { it.first.state.isOpen && it.first.kind != PlanKind.SIDE }
            ?.first
            ?: leaves().firstOrNull { it.first.state.isOpen }?.first
            ?: return this to null
        // Zaten DOING ise tekrar yazma (döngü/kilitlenme olmasın).
        if (target.state == PlanState.DOING) return this to target
        // `start()` rengi/durumu da yazar; burada elle kopyalamak iki kaynak olurdu.
        val nextPlan = start(target.id, detail = target.detail.ifBlank { "sıradaki" }, nowMs = nowMs)
        return nextPlan to target
    }

    // ── Güncellemeler ───────────────────────────────────────────────────────

    /** Tek düğümü değiştirir; ağacın geri kalanı aynı kalır. */
    fun update(id: String, change: (PlanNode) -> PlanNode): TaskPlan =
        copy(roots = roots.map { it.update(id, change) })

    /**
     * Görevi bitirir. **Kanıtsız bitmez**: boş `proof` → düğüm `DOING` olur.
     * Dönüş `false` ise çağıran modele "kanıt yaz" demeli.
     */
    fun complete(id: String, proof: String, nowMs: Long = 0L): Pair<TaskPlan, Boolean> {
        val clean = proof.trim()
        if (clean.isEmpty()) return update(id) { it.copy(state = PlanState.DOING) } to false
        return update(id) {
            it.copy(
                state = PlanState.DONE,
                proof = clean,
                detail = "",
                closedAtMs = if (nowMs > 0L) nowMs else it.closedAtMs,
            )
        } to true
    }

    /**
     * [2026-12-05] "Üzerinde çalışıyorum" — durumu ve **ne yapıldığını** yazar.
     *
     * `detail` kırpılır: canlı satır tek satırdır, paragraf değil. Boş metin
     * önceki açıklamayı SİLMEZ (model "durumu güncelle" derken cümleyi
     * unutmuşsa bilgi kaybı olmamalı).
     */
    fun start(id: String, detail: String = "", nowMs: Long = 0L): TaskPlan = update(id) {
        it.copy(
            state = PlanState.DOING,
            detail = detail.trim().take(80).ifEmpty { it.detail },
            startedAtMs = if (it.startedAtMs > 0L) it.startedAtMs else nowMs,
            closedAtMs = 0L,
        )
    }

    /**
     * Bekleyen bir işi yeniden açar (kullanıcı yanlış işaretlediyse).
     * `closedAtMs` sıfırlanır; kanıt **korunur** — silmek, kullanıcının
     * yazdığı cümleyi onayı olmadan yok etmek olurdu.
     */
    fun reopen(id: String): TaskPlan = update(id) {
        it.copy(state = PlanState.PENDING, closedAtMs = 0L, detail = "")
    }

    /**
     * [2026-12-05] **Sırayı değiştir** — kullanıcı "önce şu yapılsın" diyor.
     *
     * Kardeşleri arasında yer değiştirir; `-1` yukarı, `+1` aşağı. Ağacın
     * derinliği ve kimlikleri değişmez — sıra bir görüntüdür, kimlik değil.
     * Kenardaki düğüm aynı yerde kalır (döngüsel sarma yok: "en üste attım ama
     * listenin sonuna gitti" şaşkınlığı olmasın).
     */
    fun move(id: String, direction: Int): TaskPlan {
        if (direction == 0) return this
        fun walk(nodes: List<PlanNode>): List<PlanNode> {
            val idx = nodes.indexOfFirst { it.id == id }
            if (idx >= 0) {
                val target = idx + direction
                if (target !in nodes.indices) return nodes
                val copy = nodes.toMutableList()
                val moved = copy.removeAt(idx)
                copy.add(target, moved)
                return copy
            }
            return nodes.map { it.copy(children = walk(it.children)) }
        }
        return copy(roots = walk(roots))
    }

    /** Bir düğümün kardeşleri arasındaki sırası (0 tabanlı, yoksa -1). */
    fun positionOf(id: String): Int {
        fun walk(nodes: List<PlanNode>): Int {
            nodes.forEachIndexed { i, n ->
                if (n.id == id) return i
                val inner = walk(n.children)
                if (inner >= 0) return inner
            }
            return -1
        }
        return walk(roots)
    }

    /** Bu düğüm, kardeşleri arasında ilk mi / son mu (okları gizlemek için). */
    fun isFirst(id: String): Boolean = positionOf(id) == 0
    fun isLast(id: String): Boolean = positionOf(id) == siblingCount(id) - 1

    private fun siblingCount(id: String): Int {
        fun walk(nodes: List<PlanNode>): Int {
            if (nodes.any { it.id == id }) return nodes.size
            nodes.forEach { n -> val inner = walk(n.children); if (inner > 0) return inner }
            return 0
        }
        return walk(roots)
    }

    /** `DOING` başlangıcından bu yana geçen süre (dk); bilinmiyorsa null. */
    fun runningMinutes(id: String, nowMs: Long): Int? {
        val node = find(id) ?: return null
        if (node.state != PlanState.DOING || node.startedAtMs <= 0L || nowMs <= node.startedAtMs) return null
        return ((nowMs - node.startedAtMs) / 60_000L).toInt()
    }

    /** Açık iş sayısı — çipte "3/7" ile birlikte "2 çalışıyor" demek için. */
    fun doingCount(): Int = leaves().count { it.first.state == PlanState.DOING }

    /**
     * Bir varyantı seçer: aynı [PlanNode.variantGroup] içindeki diğer açık
     * varyantlar `SKIPPED` olur. Seçilen düğüm `DOING`'e geçer (henüz bitmedi).
     *
     * Grup anahtarı boşsa hiçbir şey yapılmaz: grupsuz varyant, varyant değil
     * sıradan bir görevdir; sessizce kardeş kapatmak veri kaybı olurdu.
     */
    fun pickVariant(id: String): TaskPlan {
        val chosen = find(id) ?: return this
        val group = chosen.variantGroup.trim()
        if (group.isEmpty()) return this
        fun walk(nodes: List<PlanNode>): List<PlanNode> = nodes.map { n ->
            val next = if (n.id == id) n.copy(state = PlanState.DOING) else n
            val closed = if (
                n.id != id &&
                n.variantGroup.trim() == group &&
                n.kind == PlanKind.VARIANT &&
                n.state.isOpen
            ) {
                next.copy(state = PlanState.SKIPPED)
            } else {
                next
            }
            closed.copy(children = walk(closed.children))
        }
        return copy(roots = walk(roots))
    }

    fun find(id: String): PlanNode? {
        fun walk(nodes: List<PlanNode>): PlanNode? {
            nodes.forEach { n ->
                if (n.id == id) return n
                walk(n.children)?.let { return it }
            }
            return null
        }
        return walk(roots)
    }

    // ── Kodlama ─────────────────────────────────────────────────────────────

    fun toJson(): String {
        val o = JSONObject()
        o.put("v", 1)
        o.put("title", title)
        o.put("at", updatedAtMs)
        o.put("roots", JSONArray().also { arr -> roots.forEach { arr.put(it.toJson()) } })
        return o.toString()
    }

    companion object {
        /** Kimlik üretimi: kararlı, çakışmasız, okunabilir. `t1`, `t2`… */
        fun childId(existing: Set<String>): String {
            var i = existing.size + 1
            while (existing.contains("t$i")) i++
            return "t$i"
        }

        fun allIds(roots: List<PlanNode>): Set<String> {
            val out = HashSet<String>()
            fun walk(nodes: List<PlanNode>) {
                nodes.forEach { out += it.id; walk(it.children) }
            }
            walk(roots)
            return out
        }

        /** Ayrıştırıcı **istisna atmaz**: bozuk dosya listeyi silmez, boş liste döner. */
        fun fromJson(raw: String?): TaskPlan {
            if (raw.isNullOrBlank()) return TaskPlan()
            return runCatching {
                val o = JSONObject(raw)
                val arr = o.optJSONArray("roots") ?: JSONArray()
                val roots = (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::nodeFrom) }
                TaskPlan(
                    title = o.optString("title", ""),
                    roots = roots,
                    updatedAtMs = o.optLong("at", 0L),
                )
            }.getOrElse { TaskPlan() }
        }

        private fun nodeFrom(o: JSONObject): PlanNode? {
            val id = o.optString("id", "").trim()
            val title = o.optString("title", "").trim()
            if (id.isEmpty() || title.isEmpty()) return null
            val kids = o.optJSONArray("children") ?: JSONArray()
            return PlanNode(
                id = id,
                title = title,
                state = PlanState.parse(o.optString("state", null)),
                kind = PlanKind.parse(o.optString("kind", null)),
                children = (0 until kids.length()).mapNotNull { kids.optJSONObject(it)?.let(::nodeFrom) },
                proof = o.optString("proof", ""),
                variantGroup = o.optString("group", ""),
                detail = o.optString("detail", ""),
                startedAtMs = o.optLong("startedAt", 0L),
                closedAtMs = o.optLong("closedAt", 0L),
            )
        }

        private fun PlanNode.toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("title", title)
            put("state", state.wire)
            put("kind", kind.wire)
            if (proof.isNotBlank()) put("proof", proof)
            if (detail.isNotBlank()) put("detail", detail)
            if (startedAtMs > 0L) put("startedAt", startedAtMs)
            if (closedAtMs > 0L) put("closedAt", closedAtMs)
            if (variantGroup.isNotBlank()) put("group", variantGroup)
            if (children.isNotEmpty()) {
                put("children", JSONArray().also { arr -> children.forEach { arr.put(it.toJson()) } })
            }
        }
    }
}

/** Ağaç araması — [PlanNode] içinde kardeşleriyle birlikte, kimlikle. */
private fun PlanNode.update(id: String, change: (PlanNode) -> PlanNode): PlanNode {
    val self = if (this.id == id) change(this) else this
    return self.copy(children = self.children.map { it.update(id, change) })
}
