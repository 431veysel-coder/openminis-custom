package com.openminis.app.agent.team

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-06 · g87/g88] **Ekip panosunun tek durumu** — izler + sohbet + sıra.
 *
 * ## Neden depo
 *
 * [MemberTrace] ve [TeamChat] saf (pure) nesneler: hesabı yaparlar, saklamazlar.
 * Arayüz onları okuyabilmeli ve **yeniden başlatmadan sonra da** görebilmeli.
 * Depo, saf çekirdek ile ekran arasındaki tek nokta: ekran yalnız buradan okur.
 *
 * ## Saklama sınırı
 *
 * Halka tampon: en çok [MAX_EVENTS] olay ve [MAX_MESSAGES] mesaj. Sınır yoksa
 * uzun bir koşuda dosya büyür, ekran yavaşlar. Taşma **sessiz değil**:
 * `dropped` sayacı düşen satır sayısını tutar, ekran bunu yazar.
 *
 * ## Sır
 *
 * Dosyaya yazarken de [MemberTrace.mask] uygulanır — diskte düz metin anahtar
 * kalmasın. Bu, "log sır sızdırma yolu olmasın" kuralının depo tarafı.
 */
object TeamBoardStore {

    const val MAX_EVENTS = 600
    const val MAX_MESSAGES = 300

    private val lock = Any()

    private var events: MutableList<MemberTrace.Event> = mutableListOf()
    private var chat: TeamChat.State = TeamChat.State()
    var droppedEvents: Int = 0
        private set

    /** Gözlemci: ekran her değişimde yeniden çizer. */
    private var version: Int = 0
    fun version(): Int = synchronized(lock) { version }

    fun addEvent(e: MemberTrace.Event) {
        synchronized(lock) {
            events += e
            if (events.size > MAX_EVENTS) {
                val cut = events.size - MAX_EVENTS
                events = events.drop(cut).toMutableList()
                droppedEvents += cut
            }
            version++
        }
    }

    /** Üye olayı — tek satır; `detail` maskelenir. */
    fun record(member: String, kind: MemberTrace.Kind, text: String, detail: String = "", atMs: Long = System.currentTimeMillis()) {
        addEvent(MemberTrace.Event(atMs, member, kind, text, detail))
    }

    fun events(): List<MemberTrace.Event> = synchronized(lock) { events.toList() }

    fun chat(): TeamChat.State = synchronized(lock) { chat }

    fun updateChat(f: (TeamChat.State) -> TeamChat.State) {
        synchronized(lock) {
            chat = f(chat)
            if (chat.messages.size > MAX_MESSAGES) {
                chat = chat.copy(messages = chat.messages.takeLast(MAX_MESSAGES))
            }
            version++
        }
    }

    fun clear() {
        synchronized(lock) {
            events = mutableListOf()
            chat = TeamChat.State()
            droppedEvents = 0
            version++
        }
    }

    // ── kalıcılık ──────────────────────────────────────────────────────────

    fun save(dir: File) {
        val (ev, st) = synchronized(lock) { events.toList() to chat }
        runCatching {
            dir.mkdirs()
            val arr = JSONArray()
            ev.forEach {
                arr.put(
                    JSONObject()
                        .put("at", it.atMs)
                        .put("m", it.member)
                        .put("k", it.kind.name)
                        .put("t", MemberTrace.mask(it.text))
                        .put("d", MemberTrace.mask(it.detail)),
                )
            }
            val msgs = JSONArray()
            st.messages.forEach {
                msgs.put(
                    JSONObject()
                        .put("id", it.id).put("f", it.from).put("to", it.to)
                        .put("t", MemberTrace.mask(it.text)).put("at", it.atMs)
                        .put("k", it.kind.name).put("r", it.replyTo ?: -1),
                )
            }
            val queue = JSONArray()
            st.queue.forEach {
                queue.put(JSONObject().put("id", it.id).put("t", it.task).put("a", it.assignee).put("p", it.priority))
            }
            File(dir, "board.json").writeText(
                JSONObject()
                    .put("v", 1).put("events", arr).put("messages", msgs).put("queue", queue)
                    .put("seq", st.seq)
                    .toString(),
            )
        }
    }

    fun load(dir: File) {
        val f = File(dir, "board.json")
        if (!f.exists()) return
        runCatching {
            val o = JSONObject(f.readText())
            val ev = mutableListOf<MemberTrace.Event>()
            val arr = o.optJSONArray("events") ?: JSONArray()
            for (i in 0 until arr.length()) {
                val e = arr.getJSONObject(i)
                ev += MemberTrace.Event(
                    atMs = e.optLong("at"),
                    member = e.optString("m"),
                    kind = runCatching { MemberTrace.Kind.valueOf(e.optString("k")) }
                        .getOrDefault(MemberTrace.Kind.MEASURE),
                    text = e.optString("t"),
                    detail = e.optString("d"),
                )
            }
            val msgs = mutableListOf<TeamChat.Msg>()
            val ma = o.optJSONArray("messages") ?: JSONArray()
            for (i in 0 until ma.length()) {
                val m = ma.getJSONObject(i)
                msgs += TeamChat.Msg(
                    id = m.optInt("id"),
                    from = m.optString("f"),
                    to = m.optString("to"),
                    text = m.optString("t"),
                    atMs = m.optLong("at"),
                    kind = runCatching { TeamChat.Kind.valueOf(m.optString("k")) }
                        .getOrDefault(TeamChat.Kind.QUESTION),
                    replyTo = m.optInt("r", -1).takeIf { it >= 0 },
                )
            }
            val q = mutableListOf<TeamChat.Queued>()
            val qa = o.optJSONArray("queue") ?: JSONArray()
            for (i in 0 until qa.length()) {
                val x = qa.getJSONObject(i)
                q += TeamChat.Queued(x.optInt("id"), x.optString("t"), x.optString("a"), x.optInt("p", 1))
            }
            synchronized(lock) {
                events = ev.toMutableList()
                chat = TeamChat.State(msgs, q, emptySet(), o.optInt("seq", msgs.size))
                version++
            }
        }
    }

    /**
     * Panonun tek metni — rapor/sohbet için.
     *
     * Kullanıcının istediği "geniş kapsamlı" görünüm: üyeler tek tek, sonra
     * karşılaştırma, sonra sohbet ve sıra.
     */
    fun renderMembers(members: List<String>, maxChars: Int = 1_400): String = buildString {
        if (droppedEvents > 0) append("_not: tampon taştı, $droppedEvents eski satır düştü_\n\n")
        append(MemberTrace.all(events(), members, maxChars))
        append('\n')
        append(TeamChat.render(chat(), 20))
    }
}
