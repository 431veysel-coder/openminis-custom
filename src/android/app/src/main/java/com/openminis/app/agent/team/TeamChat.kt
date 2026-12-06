package com.openminis.app.agent.team

/**
 * [2026-12-06 · g8] **Ekip sohbeti — canlı konuşma, görev verme, sıraya alma.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Ekip sohbetinde hatalar: üye/lider ile canlı konuşma, görev verme, sıraya
 * alma."*
 *
 * ## Sorun
 *
 * Bugün ekip koşusu tek yönlü: plan → üyeler → rapor. Kullanıcı koşu **sürerken**
 * müdahale edemiyor; bir üye hata verince sohbet susuyor, kullanıcı ancak sonuçta
 * görüyor. Üç eksik: (1) mesajın kime gittiği belli değil, (2) hata raporun
 * içinde kayboluyor, (3) sonradan verilen görev sıraya girmiyor.
 *
 * ## Model: **posta kutusu**, akış değil
 *
 * Mesajın bir alıcısı vardır (`to`); o üyenin kutusuna düşer. Kimse "akan"
 * durumda değil, böylece koşu kesilmeden müdahale edilir. Üç kural:
 *
 *  1. **Tek sahip**: her mesajın alıcısı var (`@lider`, `@herkes` ya da üye).
 *  2. **Cevapsız görünür**: cevaplanmayan mesaj kutuda bekler; süre aşılırsa
 *     [problems] söyler. Sessizlik "tamam" değildir.
 *  3. **Hata satır olur**: üye hatası `ERROR` tipiyle sohbete düşer — raporun
 *     içinde değil, kullanıcının baktığı yerde.
 */
object TeamChat {

    /** Alıcı kısayolları: tek yerde, ekran bunları kullanır. */
    const val TO_ALL = "@herkes"
    const val TO_LEADER = "@lider"

    enum class Kind { QUESTION, ANSWER, TASK, REPORT, ERROR }

    data class Msg(
        val id: Int,
        val from: String,
        val to: String,
        val text: String,
        val atMs: Long,
        val kind: Kind = Kind.QUESTION,
        /** Hata teşhisi ya da cevabın bağlı olduğu mesaj kimliği (metin). */
        val detail: String = "",
        /** ANSWER ise hangi mesaja cevap. */
        val replyTo: Int? = null,
    )

    data class Queued(
        val id: Int,
        val task: String,
        val assignee: String,
        val priority: Int = 1,
        val dependsOn: Set<Int> = emptySet(),
    )

    data class State(
        val messages: List<Msg> = emptyList(),
        val queue: List<Queued> = emptyList(),
        val completed: Set<Int> = emptySet(),
        val seq: Int = 0,
    ) {
        fun nextId(): Int = seq + 1
    }

    fun post(
        state: State,
        from: String,
        to: String,
        text: String,
        atMs: Long,
        kind: Kind = Kind.QUESTION,
        detail: String = "",
        replyTo: Int? = null,
    ): State {
        if (text.isBlank()) return state
        val id = state.nextId()
        return state.copy(
            messages = state.messages + Msg(id, from, to.trim(), text.trim(), atMs, kind, detail, replyTo),
            seq = id,
        )
    }

    /** Üye hata verdi — sohbette görünür satır. */
    fun error(state: State, member: String, text: String, detail: String, atMs: Long): State =
        post(state, member, "@herkes", text, atMs, Kind.ERROR, detail)

    /** Üye rapor verdi (görev sonucu). */
    fun report(state: State, member: String, text: String, atMs: Long, queuedId: Int? = null): State {
        val s = post(state, member, "@lider", text, atMs, Kind.REPORT)
        return if (queuedId != null) {
            s.copy(
                queue = s.queue.filterNot { it.id == queuedId },
                completed = s.completed + queuedId,
            )
        } else s
    }

    /** Bir üyenin cevap bekleyen mesajları (en eski önce). */
    fun inbox(state: State, member: String): List<Msg> {
        val answered = state.messages.filter { it.kind == Kind.ANSWER }.mapNotNull { it.replyTo }.toSet()
        return state.messages.filter { m ->
            (m.to == member || m.to == "@herkes") &&
                m.from != member &&
                m.kind != Kind.ANSWER &&
                m.kind != Kind.REPORT &&
                m.id !in answered
        }
    }

    /** Üye cevap verdi — kutusundaki en eski mesaja. */
    fun answer(state: State, member: String, text: String, atMs: Long): State {
        val open = inbox(state, member).firstOrNull()
        return post(
            state = state,
            from = member,
            to = open?.from ?: "@lider",
            text = text,
            atMs = atMs,
            kind = Kind.ANSWER,
            replyTo = open?.id,
        )
    }

    /**
     * Görevi sıraya al.
     *
     * Öncelik **sayı**: 0 = yüksek. Bağımlılığı bitmemiş görev başa geçemez —
     * bağımlılık, önceliği yener (aynı kural `TaskQueue`'da da var).
     */
    fun enqueue(
        state: State,
        task: String,
        assignee: String,
        priority: Int = 1,
        dependsOn: Set<Int> = emptySet(),
    ): State {
        if (task.isBlank() || assignee.isBlank()) return state
        val id = state.nextId()
        return state.copy(queue = state.queue + Queued(id, task.trim(), assignee.trim(), priority, dependsOn), seq = id)
    }

    /** Sıradaki iş — bağımlılığı bitmiş, en yüksek öncelikli, en eski. */
    fun next(state: State): Queued? = state.queue
        .filter { q -> q.dependsOn.all { it in state.completed } }
        .sortedWith(compareBy<Queued> { it.priority }.thenBy { it.id })
        .firstOrNull()

    fun complete(state: State, queuedId: Int): State =
        state.copy(queue = state.queue.filterNot { it.id == queuedId }, completed = state.completed + queuedId)

    /**
     * **Sorunlar** — kullanıcının görmesi gereken üç şey.
     *
     * @param staleMs bu süreyi geçen cevapsız mesaj "takıldı" sayılır
     */
    fun problems(state: State, nowMs: Long, staleMs: Long = 180_000L): List<String> {
        val out = mutableListOf<String>()
        state.messages.filter { it.kind == Kind.ERROR }.forEach {
            out += "hata · ${it.from}: ${MemberTrace.mask(it.text)}"
        }
        state.messages
            .filter { m -> m.kind != Kind.ANSWER && m.kind != Kind.REPORT && inbox(state, m.to).any { it.id == m.id } }
            .filter { nowMs - it.atMs > staleMs }
            .take(3)
            .forEach { out += "cevapsız ${(nowMs - it.atMs) / 1000}sn · ${it.to}: ${it.text.take(60)}" }
        if (state.queue.size > 6) out += "sıra uzun: ${state.queue.size} görev"
        return out
    }

    /** Sohbet görünümü — en yeni sonda, kırpma **baştan** (son konuşma kalsın). */
    fun render(state: State, maxLines: Int = 40): String = buildString {
        append("### Ekip sohbeti\n\n")
        val lines = state.messages.map { m ->
            val tag = when (m.kind) {
                Kind.QUESTION -> "?"
                Kind.ANSWER -> "→"
                Kind.TASK -> "▸"
                Kind.REPORT -> "="
                Kind.ERROR -> "!"
            }
            "$tag ${m.from} → ${m.to}: ${MemberTrace.mask(m.text)}" +
                if (m.detail.isNotBlank()) " (${MemberTrace.mask(m.detail)})" else ""
        }
        val shown = if (lines.size > maxLines) {
            append("… ${lines.size - maxLines} satır kırpıldı …\n")
            lines.takeLast(maxLines)
        } else lines
        shown.forEach { append(it).append('\n') }
        if (state.queue.isNotEmpty()) {
            append("\nsıra: ").append(state.queue.joinToString(" · ") { "${it.assignee}:${it.task.take(28)}" })
        }
    }
}
