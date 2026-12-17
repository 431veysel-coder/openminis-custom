package com.openminis.app.city


data class StationMark(val at: Long, val citizenId: String, val roomId: String)

data class StationSnapshot(
    val label: String,
    val at: Long,
    val citizenRoom: Map<String, String>,
    val citizenStatus: Map<String, String>,
    val workState: Map<String, String>
) {
    fun diffFrom(older: StationSnapshot): List<String> {
        val out = mutableListOf<String>()
        out += diffLines(older.citizenRoom, this.citizenRoom, "vatandaş", "oda")
        out += diffLines(older.citizenStatus, this.citizenStatus, "vatandaş", "durum")
        out += diffLines(older.workState, this.workState, "iş", "")
        return if (out.isEmpty()) listOf("değişiklik yok") else out
    }
}

private fun diffLines(
    older: Map<String, String>,
    newer: Map<String, String>,
    prefix: String,
    label: String
): List<String> {
    val keys = (older.keys + newer.keys).toSortedSet()
    val out = mutableListOf<String>()
    for (k in keys) {
        val o = older[k]
        val n = newer[k]
        if (o != n) {
            val oStr = o ?: "-"
            val nStr = n ?: "-"
            out.add(
                if (label.isEmpty()) "$prefix $k: $oStr → $nStr"
                else "$prefix $k: $label $oStr → $nStr"
            )
        }
    }
    return out
}

data class StationEvent(val at: Long, val type: String, val actor: String, val message: String)

object StationTrail {
    fun append(trail: List<StationMark>, mark: StationMark, limit: Int): List<StationMark> {
        if (limit <= 0) return emptyList()
        val combined = trail + mark
        return if (combined.size > limit) combined.takeLast(limit) else combined
    }

    fun pathFor(marks: List<StationMark>, citizenId: String): List<StationMark> =
        marks.filter { it.citizenId == citizenId }
}

object StationCompare {
    fun changedRooms(a: StationSnapshot, b: StationSnapshot): List<String> =
        diffLines(a.citizenRoom, b.citizenRoom, "vatandaş", "oda")

    fun changedWork(a: StationSnapshot, b: StationSnapshot): List<String> =
        diffLines(a.workState, b.workState, "iş", "")
}

object StationLog {
    fun filter(
        events: List<StationEvent>,
        query: String = "",
        actor: String? = null,
        type: String? = null
    ): List<StationEvent> = events.filter { e ->
        (query.isEmpty() || e.message.contains(query, ignoreCase = true)) &&
            (actor == null || e.actor == actor) &&
            (type == null || e.type == type)
    }

    fun toCsv(events: List<StationEvent>): String {
        val lines = mutableListOf("at,type,actor,message")
        for (e in events) {
            lines.add("${e.at},${csvEsc(e.type)},${csvEsc(e.actor)},${csvEsc(e.message)}")
        }
        return lines.joinToString("\n")
    }

    fun toJson(events: List<StationEvent>): String =
        events.joinToString(prefix = "[", postfix = "]", separator = ",") { e ->
            "{\"at\":${e.at},\"type\":\"${jsonEsc(e.type)}\",\"actor\":\"${jsonEsc(e.actor)}\",\"message\":\"${jsonEsc(e.message)}\"}"
        }

    private fun csvEsc(s: String): String {
        val needsQuote = s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuote) "\"" + s.replace("\"", "\"\"") + "\"" else s
    }

    private fun jsonEsc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
}
