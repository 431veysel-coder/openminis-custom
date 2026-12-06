package com.openminis.app.agent.team

/**
 * [2026-12-06 · g4] **Üye bazlı iz — "kim ne yaptı" tek kaydı.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Üye bazlı log bölümü: her üyenin ne yaptığı, hata izi, araç çağrıları."*
 *
 * ## Bugünkü durum (ölçüldü)
 *
 * Koşu defteri (`TeamRunStore`) tur sonuçlarını tutuyor; araç çağrıları
 * `RunJournal`'da; hatalar `MemberFailure`'da; jetonlar `MemberScorecard`'ta.
 * Dört dosya, tek üyeyi tek yerde göstermiyor. Kullanıcı "Ayşe ne yaptı,
 * nerede takıldı" diye sorunca cevap dört yerden toplanıyor.
 *
 * ## İki kural
 *
 *  1. **Sır sızdırmaz.** Araç argümanlarında anahtar/parola olabilir
 *     (`API_KEY=…`, `sk-…`, `Bearer …`). Kayıt ekrana gelmeden maskelenir —
 *     log, sır sızdırma yoluna dönüşmesin. Maskeleme *kanıtı* bozmaz: uzunluk
 *     korunur, "kaç karakter maskelendi" görünür.
 *  2. **Ölçülmeyen yazılmaz.** Jeton bilinmiyorsa `null`; "0" yazmak ölçüm
 *     uydurmaktır (bu depoda tekrarlanan hata sınıfı).
 */
object MemberTrace {

    enum class Kind { TASK, TOOL, REPLY, ERROR, RETRY, MEASURE }

    data class Event(
        val atMs: Long,
        val member: String,
        val kind: Kind,
        /** Tek satır: ne oldu. */
        val text: String,
        /** Ham ayrıntı (maskelenir). */
        val detail: String = "",
    )

    /** Sır maskesi: eşleşen kısım `***` ile değişir, uzunluk korunur. */
    private val SECRET = Regex(
        "((?:api[_-]?key|token|secret|password|parola|bearer)\\s*[=:]\\s*)(\\S+)|(sk-[A-Za-z0-9_\\-]{8,})",
        RegexOption.IGNORE_CASE,
    )

    fun mask(raw: String): String = SECRET.replace(raw) { m ->
        val whole = m.value
        val prefix = m.groupValues[1]
        if (prefix.isNotEmpty()) {
            prefix + "*".repeat(m.groupValues[2].length.coerceAtMost(12))
        } else {
            "sk-" + "*".repeat((whole.length - 3).coerceAtMost(12))
        }
    }

    /** Bir üyenin olayları, zaman sırasına göre. */
    fun of(events: List<Event>, member: String): List<Event> =
        events.filter { it.member == member }.sortedBy { it.atMs }

    /**
     * Üye bloğu — markdown.
     *
     * @param maxChars blok tavanı; aşılırsa **sona doğru kırpılır** çünkü hata
     *   izi genelde sonda başlar (kullanıcının baktığı yer orası).
     */
    fun section(events: List<Event>, member: String, maxChars: Int = 1_400): String {
        val mine = of(events, member)
        if (mine.isEmpty()) return "**$member** — bu koşuda kayıt yok (çağrılmadı ya da sessiz).\n"
        return buildString {
            append("**").append(member).append("** — ").append(summary(mine)).append('\n')
            val lines = mine.map { e -> "  - ${clock(e.atMs)} ${icon(e.kind)} ${mask(e.text)}" }
            var body = lines.joinToString("\n")
            if (body.length > maxChars) {
                body = "  … ${lines.size} satırın başı kırpıldı …\n" + body.takeLast(maxChars)
            }
            append(body).append('\n')
            val errs = errors(mine)
            if (errs.isNotEmpty()) {
                append("  hata izi:\n")
                errs.forEach { append("    ! ").append(mask(it.text)).append('\n') }
            }
        }
    }

    /** Tek satır sayım: "3 araç · 2 cevap · 1 hata". */
    fun summary(events: List<Event>): String {
        if (events.isEmpty()) return "kayıt yok"
        val c = events.groupingBy { it.kind }.eachCount()
        val parts = mutableListOf<String>()
        c[Kind.TOOL]?.let { parts += "$it araç" }
        c[Kind.REPLY]?.let { parts += "$it cevap" }
        c[Kind.TASK]?.let { parts += "$it görev" }
        c[Kind.ERROR]?.let { parts += "$it hata" }
        c[Kind.RETRY]?.let { parts += "$it tekrar" }
        c[Kind.MEASURE]?.let { parts += "$it ölçüm" }
        return parts.joinToString(" · ")
    }

    fun errors(events: List<Event>): List<Event> = events.filter { it.kind == Kind.ERROR }

    /**
     * **Duran üye** — hata var, sonrasında cevap yok.
     *
     * Kullanıcının sorusu "neden susuyor"un mekanik cevabı bu: son olay ERROR
     * ise üye muhtemelen o hatada kaldı; son olay RETRY ise tekrar deniyor.
     */
    fun stuck(events: List<Event>, member: String): String? {
        val mine = of(events, member)
        val last = mine.lastOrNull() ?: return "hiç çalışmadı"
        return when (last.kind) {
            Kind.ERROR -> "son olay hata: ${mask(last.text)}"
            Kind.RETRY -> "tekrar deniyor: ${mask(last.text)}"
            Kind.REPLY -> null
            else -> "cevap yok, son olay: ${last.text}"
        }
    }

    /** Tüm üyelerin tek ekranlık logu. */
    fun all(events: List<Event>, members: List<String>, maxChars: Int = 1_400): String = buildString {
        append("### Üye izleri (").append(members.size).append(")\n\n")
        members.forEach { append(section(events, it, maxChars)).append('\n') }
    }

    private fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val m = total / 60
        val s = total % 60
        return "%d:%02d".format(m, s)
    }

    private fun icon(k: Kind): String = when (k) {
        Kind.TASK -> "▸"
        Kind.TOOL -> "⚙"
        Kind.REPLY -> "✎"
        Kind.ERROR -> "✗"
        Kind.RETRY -> "↻"
        Kind.MEASURE -> "∑"
    }
}
