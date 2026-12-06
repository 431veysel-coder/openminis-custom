package com.openminis.app.agent.plan

/**
 * [2026-12-05] **Görev sırasının sistem istemine giren kısmı.**
 *
 * ## Neden bu dosya var — ölçülen arıza
 *
 * Çip, `PlanStore`, `PlanTool` yazıldı ve sürüme girdi. Kullanıcı güncelledi:
 * "görev sırası hâlâ hareket etmemiş". Sebep bir hata değil, bir **eksiklikti**:
 * sistem istemi `plan` aracından tek kelime söz etmiyordu. Model şemada gördüğü
 * aracı, ne işe yaradığını bilmediği için çağırmadı; sıra hiç yazılmadı.
 *
 * Bu depoda aynı sınıf üç kez yaşandı (`VirtualScreenHost.brief()` çağrılmıyordu,
 * FANOUT modu motoru yoktu, `TeamStore.delete` ölüydü). Adı: **araç var, haber
 * yok = özellik yok.**
 *
 * ## Neden durum satırı da yazılıyor
 *
 * Kural tek başına yetmez: model her turda listeyi yeniden yazmaya kalkarsa
 * jeton yakar. Kısa bir "şu an" satırı (ilk 8 açık iş) hem modele hem kullanıcıya
 * aynı şeyi söyler ve model yalnız **değişeni** günceller.
 *
 * ## Neden Türkçe iskelet + İngilizce araç adları
 *
 * İstem metni bu depoda İngilizce yazılıyor (model talimatı), ama kullanıcı
 * listeyi Türkçe okuyor: görev başlıkları kullanıcının dilinde kalır. Bu bölüm
 * kuralları anlatır, içerik üretmez.
 */
object PlanPrompt {

    /**
     * Araç kapalıysa boş dize döner: kapalı bir özelliği anlatmak, modele
     * yapamayacağı bir şeyi düşündürür (`.14` STATION dersi).
     */
    fun section(plan: TaskPlan, enabled: Boolean): String {
        if (!enabled) return ""
        return RULES + "\n" + stateLine(plan)
    }

    private val RULES = """

**Task order (the `plan` tool).** Finishing a task with a proof moves the next
open task to "in progress" automatically, and the plan is mirrored into the
Plans section of the chat — you do not need to create a plan document by hand.
Keep `start` details short and current: that line is what the user watches. The user watches a task list in this chat. Keep it truthful.
- Use it for any job with more than two steps. `set` replaces the WHOLE tree as `tasks` JSON; the same
  title keeps its id, state and proof, so re-sending the tree never resets progress — do that instead of
  inventing per-task edits.
- When you begin a task, call `start` with the exact `title` and a short `detail` of what you are doing
  right now ("reading ChatViewModel", "waiting for CI"). This is the live status line the user sees.
- When a task is finished, call `done` with the SAME `title` and a `proof` that a stranger could check:
  "CI green", "12 tests pass", "file written: docs/X.md". Without proof the task does NOT complete.
- Sub-steps go in `children`; a step that came up on the way is `kind: "side"` (never jumps ahead of the
  main spine); alternatives for one job are `kind: "variant"` with the SAME `group`, then `pick` one.
- Update it as you work, not only at the end: a list that is written once and never touched is a wish,
  not a plan.
""".trimIndent()

    /**
     * "Şu an" satırı: açık işler, en çok [MAX] tane. Kapalı işler yazılmaz —
     * model onları zaten bitirdi, tekrar göstermek jeton israfı.
     */
    fun stateLine(plan: TaskPlan, max: Int = MAX): String {
        if (plan.roots.isEmpty()) return "Task order: empty — create it when the job needs more than two steps."
        val p = plan.progress()
        val open = plan.leaves().filter { it.first.state.isOpen }.take(max)
        if (open.isEmpty()) return "Task order: all ${p.total} done."
        val lines = ArrayList<String>()
        lines += "Task order now (${p.done}/${p.total} done" +
            (if (p.skipped > 0) ", ${p.skipped} skipped" else "") + "):"
        open.forEach { (n, d) ->
            val mark = if (n.state == PlanState.DOING) "doing" else "pending"
            val kind = if (n.kind == PlanKind.MAIN) "" else ", ${n.kind.wire}"
            val detail = if (n.detail.isNotBlank()) " — ${n.detail}" else ""
            lines += "  - [${n.id}] ${n.title} ($mark$kind)$detail"
        }
        plan.next()?.let { lines += "Next: ${it.title}" }
        return lines.joinToString("\n")
    }

    private const val MAX = 8
}
