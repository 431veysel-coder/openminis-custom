package com.openminis.app.tools

import com.openminis.app.agent.plan.PlanKind
import com.openminis.app.agent.plan.PlanNode
import com.openminis.app.agent.plan.PlanState
import com.openminis.app.agent.plan.PlanDocStore
import com.openminis.app.agent.plan.PlanStore
import com.openminis.app.agent.plan.PlanSync
import com.openminis.app.agent.plan.TaskPlan
import com.openminis.app.data.model.AgentToolDefinition
import com.openminis.app.data.model.AgentToolParam
import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-05] `plan` — sohbetin görev sırası. Kullanıcı ekranda **sağ altta**
 * görür: ne bitiyor, ne sırada, hangi iş bir alt göreve ayrıldı.
 *
 * ## Neden tek araç, dört eylem
 *
 * `plan_set` / `plan_done` / `plan_next` ayrı araçlar olsaydı her istemde üç
 * şema taşınırdı ve model hangisini çağıracağını bilemezdi. Tek araç + `action`
 * bu depodaki `note`, `browser_use` kalıbıyla aynı.
 *
 * ## Neden `set` **tam ağacı** alır
 *
 * Parça parça düzenleme (`add_task`, `move_task`, `rename`…) modelin ağacı
 * kafasında tutmasını gerektirir; 7 görevden sonra tutamaz ve liste çöker.
 * Tam ağacı her seferinde vermek modelin işini basitleştirir: **kararlı kimlik
 * eşlemesi** (aynı başlık = aynı düğüm) sayesinde bitmiş görevlerin durumu ve
 * kanıtı korunur, model yalnızca ekleme/çıkarma yapar.
 *
 * Sınırlar: 60 düğüm, 4 derinlik, 120 karakter başlık. Bunlar keyfî değil:
 * çipin açtığı sayfa telefon ekranıdır, 60 satır okunmaz.
 */
object PlanTool {

    const val NAME = "plan"

    private const val MAX_NODES = 60
    private const val MAX_DEPTH = 4
    private const val MAX_TITLE = 120
    private const val MAX_PROOF = 160

    fun definition(): AgentToolDefinition = AgentToolDefinition(
        name = NAME,
        description = "The task order shown to the user at the bottom-right of the chat. " +
            "Use it for any job with more than two steps, and keep it updated as you go: " +
            "the user watches it to know what is done, what is next and what you split off. " +
            "Actions: " +
            "set (replace the whole tree — pass `tasks`, each {title, kind, group, children:[...]}; " +
            "the same title keeps its id, state and proof, so re-sending the tree does not reset progress), " +
            "done (finish one task: pass `title` and a short `proof` — a task never completes without proof), " +
            "start (mark one task as being worked on — pass `title` and a short `detail` of what you are " +
            "doing right now, e.g. 'reading ChatViewModel'; the user sees this line live), " +
            "pick (choose one variant in a group: pass `title`; the other variants of the same group are skipped), " +
            "next (returns the task to do now), " +
            "clear (delete the plan). " +
            "kinds: main (spine of the order), side (came up on the way; never jumps ahead of main), " +
            "variant (an alternative route for the same job — give the alternatives the SAME `group`).",
        parameters = mapOf(
            "tool_title" to AgentToolParam(
                "string",
                "A concise 5-10 word summary shown to the user, e.g. 'Update the task order'. " +
                    "Use the same language as the user.",
            ),
            "action" to AgentToolParam(
                "string",
                "What to do",
                enumValues = listOf("set", "done", "start", "pick", "next", "clear"),
            ),
            "tasks" to AgentToolParam(
                "string",
                "For action=set: JSON array of {title, kind?, group?, children?:[...]}. " +
                    "Example: [{\"title\":\"Build\",\"children\":[{\"title\":\"Core\"},{\"title\":\"UI\"}]}]",
            ),
            "title" to AgentToolParam(
                "string",
                "For done / start / pick: the task title exactly as it appears in the plan.",
            ),
            "detail" to AgentToolParam(
                "string",
                "For action=start (and optional for set): one short line of what is happening RIGHT NOW " +
                    "('running tests', 'waiting for CI', 'writing PlanDoc'). Max 80 chars. " +
                    "Leave empty to keep the previous line.",
            ),
            "proof" to AgentToolParam(
                "string",
                "For action=done: a short checkable result — 'CI green', '24 tests pass', " +
                    "'file written: docs/X.md'. Never 'done' or a summary of intent.",
            ),
        ),
        required = listOf("tool_title", "action"),
        propertyOrdering = listOf("tool_title", "action", "tasks", "title", "detail", "proof"),
    )

    data class ToolResult(val success: Boolean, val output: String)

    /**
     * Tek yazma noktası: sırayı kaydeder, sonra belgeyi türetir.
     *
     * Neden tek nokta: `execute` içinde beş ayrı `store.save` vardı; belgeyi her
     * birine eklemek birini unutmak demekti (bu depoda ölçülmüş sınıf).
     */
    private suspend fun save(next: TaskPlan, store: PlanStore, docs: PlanDocStore?): Boolean {
        val ok = store.save(next)
        if (!ok || docs == null) return ok
        val now = System.currentTimeMillis()
        val previous = docs.docs.value.firstOrNull { it.id == PlanSync.autoId() }
        val doc = PlanSync.render(next, previous, now) ?: return ok
        docs.save(PlanSync.merge(docs.docs.value, doc))
        return ok
    }

    /**
     * [P1 · 2026-12-06] `docs` verilirse plan belgesi **her** başarılı yazmadan
     * sonra türetilir. Kullanıcının şikâyeti: "Planlar 0 görünüyor, yaptığımız
     * hiçbir şey buraya yansımıyor". Kök neden: araç yalnız `TaskPlan`'a
     * yazıyordu, `PlanDoc` ayrı ve hep boş bir liste kalıyordu.
     *
     * Belge **türetilir** (tek kaynak ağaç); ters yön yalnız kullanıcı
     * istediğinde ([PlanDoc.export]) çalışır.
     */
    suspend fun execute(
        argsJson: String,
        store: PlanStore,
        docs: PlanDocStore? = null,
    ): ToolResult {
        val args = runCatching { JSONObject(argsJson) }.getOrElse {
            return ToolResult(false, "Geçersiz JSON: ${it.message}")
        }
        val action = args.optString("action", "").trim()
        val current = store.plan.value

        return when (action) {
            "set" -> {
                val raw = args.optString("tasks", "").trim()
                if (raw.isEmpty()) return ToolResult(false, "action=set için `tasks` gerekli")
                val parsed = runCatching { JSONArray(raw) }.getOrElse {
                    return ToolResult(false, "`tasks` bir JSON dizisi olmalı: ${it.message}")
                }
                val title = current.title
                val roots = buildRoots(parsed, current.roots, depth = 1)
                if (roots.isEmpty()) return ToolResult(false, "Plan boş olamaz: en az bir görev başlığı gerekli")
                val next = TaskPlan(title = title, roots = roots)
                val ok = save(next, store, docs)
                if (!ok) return ToolResult(false, "Plan yazılamadı — disk hatası; kullanıcıya söyle")
                ToolResult(true, summary(next))
            }

            "done" -> {
                val node = resolve(current, args.optString("title", ""))
                    ?: return ToolResult(false, "Görev bulunamadı: '${args.optString("title", "")}'")
                val proof = args.optString("proof", "").trim().take(MAX_PROOF)
                if (proof.isEmpty()) {
                    // Kanıtsız bitti yok. Düğüm DOING'e geçer ki kullanıcı
                    // "üzerinde çalışılıyor" görsün, "bitti" sanmasın.
                    save(current.update(node.id) { it.copy(state = PlanState.DOING) }, store, docs)
                    return ToolResult(
                        false,
                        "'${node.title}' bitmedi: `proof` boş. Kısa ve denetlenebilir bir sonuç yaz " +
                            "(ör. 'CI yeşil', '12 test geçti', 'dosya: docs/X.md').",
                    )
                }
                val (closed, ok) = current.complete(node.id, proof, System.currentTimeMillis())
                // [P2] Bitti -> sıradaki açık görev DOING olur. Kullanıcının
                // sözü: "sıradaki göreve otomatik olarak geçiş yapacak".
                val (next, auto) = if (ok) closed.advance(System.currentTimeMillis()) else closed to null
                save(next, store, docs)
                ToolResult(
                    ok,
                    summary(next) + (auto?.let { "\nSıradaki: ${it.title}" } ?: ""),
                )
            }

            "start" -> {
                val node = resolve(current, args.optString("title", ""))
                    ?: return ToolResult(false, "Görev bulunamadı")
                // [2026-12-05] `detail` canlı satırdır: kullanıcı "hangi işlemde"
                // sorusunun cevabını buradan görür. Boşsa önceki satır korunur.
                val next = current.start(
                    node.id,
                    detail = args.optString("detail", ""),
                    nowMs = System.currentTimeMillis(),
                )
                save(next, store, docs)
                ToolResult(true, summary(next))
            }

            "pick" -> {
                val node = resolve(current, args.optString("title", ""))
                    ?: return ToolResult(false, "Görev bulunamadı")
                if (node.variantGroup.isBlank()) {
                    return ToolResult(false, "'${node.title}' bir varyant grubunda değil (group boş)")
                }
                val next = current.pickVariant(node.id)
                save(next, store, docs)
                ToolResult(true, summary(next))
            }

            "next" -> {
                val node = current.next()
                    ?: return ToolResult(true, "Sırada iş yok (plan boş ya da hepsi bitti).")
                val p = current.progress()
                ToolResult(
                    true,
                    "Sıradaki: ${node.title}  [${node.kind.wire}]  · ilerleme ${p.done}/${p.total}",
                )
            }

            "clear" -> {
                save(TaskPlan(), store, docs)
                ToolResult(true, "Plan silindi.")
            }

            else -> ToolResult(false, "Bilinmeyen action: '$action'")
        }
    }

    // ── Yardımcılar ─────────────────────────────────────────────────────────

    /**
     * JSON ağacını [PlanNode] ağacına çevirir ve **kararlı kimlik** uygular:
     * aynı üst düğüm altında aynı başlık varsa eski düğümün kimliği, durumu ve
     * kanıtı korunur. Böylece model planı yeniden gönderdiğinde ilerleme
     * sıfırlanmaz — listenin en can sıkıcı hatası olurdu.
     */
    /**
     * JSON ağacını [PlanNode] ağacına çevirir; kimlikler **ağaç genelinde** eşsiz.
     *
     * ## Ölçülen arıza (2026-12-06)
     *
     * `used` her özyineleme çağrısında `allIds(existing)`ten **yeniden**
     * kuruluyordu. Kökler `t1..t9` aldıktan sonra her grubun çocukları da
     * `t1..tN` alıyordu — yani **her grubun ilk çocuğu birinci kökle aynı
     * kimliği** taşıyordu. Tek bir `done` çağrısı 9 maddeyi birden "bitti"
     * işaretledi; kullanıcı çipte "9/47 bitti" gördü ve hiçbirini yapmamıştı.
     * Bu, planın en temel sözünü (her satır tek iş) bozan bir hataydı.
     *
     * ## Kural
     *
     * `used` **tek** küme: kökler ve tüm torunlar ondan pay alır. Aynı başlıklı
     * düğüm eski kimliğini korur, ama o kimlik de kümeye eklenir ki başka bir
     * yeni düğüm onu ikinci kez alamasın.
     */
    private fun buildRoots(
        arr: JSONArray,
        existing: List<PlanNode>,
        depth: Int,
        used: MutableSet<String> = TaskPlan.allIds(existing).toMutableSet(),
    ): List<PlanNode> {
        if (depth > MAX_DEPTH) return emptyList()
        val out = ArrayList<PlanNode>()
        for (i in 0 until arr.length()) {
            if (out.size >= MAX_NODES) break
            val o = arr.optJSONObject(i) ?: continue
            val title = o.optString("title", "").trim().take(MAX_TITLE)
            if (title.isEmpty()) continue
            val kind = PlanKind.parse(o.optString("kind", null))
            val group = o.optString("group", "").trim().take(40)
            val old = existing.firstOrNull { it.title.equals(title, ignoreCase = true) }
            val id = old?.id?.also { used += it } ?: TaskPlan.childId(used).also { used += it }
            val kids = o.optJSONArray("children")
            // [g73] `used` ÖZYİNELEMEYE GEÇİRİLİR: sıfırlanırsa her seviye
            // t1'den başlar ve kimlikler ağaç genelinde çakışır.
            val children = if (kids != null) {
                buildRoots(kids, old?.children.orEmpty(), depth + 1, used)
            } else {
                emptyList()
            }
            out += PlanNode(
                id = id,
                title = title,
                // Durum **yalnız eski düğümden** gelir; model JSON'da state
                // gönderse bile kabul edilmez — "bitti" yalnız `done` ile olur.
                state = old?.state ?: PlanState.PENDING,
                kind = kind,
                children = children,
                proof = old?.proof.orEmpty(),
                variantGroup = if (group.isNotEmpty()) group else old?.variantGroup.orEmpty(),
            )
        }
        return out
    }

    private fun resolve(plan: TaskPlan, rawTitle: String): PlanNode? {
        val t = rawTitle.trim()
        if (t.isEmpty()) return null
        plan.find(t)?.let { return it }
        val leaves = plan.leaves().map { it.first }
        return leaves.firstOrNull { it.title == t }
            ?: leaves.firstOrNull { it.title.equals(t, ignoreCase = true) }
            ?: leaves.firstOrNull { it.title.contains(t, ignoreCase = true) }
    }

    private fun summary(plan: TaskPlan): String {
        val p = plan.progress()
        val next = plan.next()
        val lines = ArrayList<String>()
        lines += "Plan: ${p.done}/${p.total} bitti" + if (p.skipped > 0) " (${p.skipped} atlandı)" else ""
        plan.leaves().take(MAX_NODES).forEach { (n, d) ->
            val mark = when (n.state) {
                PlanState.DONE -> "[x]"
                PlanState.DOING -> "[~]"
                PlanState.SKIPPED -> "[-]"
                PlanState.PENDING -> "[ ]"
            }
            val kind = if (n.kind == PlanKind.MAIN) "" else " (${n.kind.wire})"
            val detail = if (n.detail.isNotBlank()) " — ${n.detail}" else ""
            lines += "  ".repeat(d) + "$mark ${n.title}$kind$detail"
        }
        next?.let { lines += "Sıradaki: ${it.title}" }
        return lines.joinToString("\n")
    }
}
