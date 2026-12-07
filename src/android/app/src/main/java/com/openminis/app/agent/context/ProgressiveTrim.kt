package com.openminis.app.agent.context

/**
 * [2026-12-06 · g63] **Kademeli budama** — hepsini birden kesme.
 *
 * ## Ölçülen arıza
 *
 * `ContextTrimPlanner` eşik aşılınca **tek adımda** büyük kesim yapıyordu:
 * 40 mesaj birden düşüyor, model bağlamı kaybediyor, cevap kalitesi çöküyor.
 * Kullanıcının şikâyeti: "sıkıştırma uzun sürüyor ve konuyu kaybediyor".
 *
 * ## Kademeler (sırayla, her biri **yeterliyse durur**)
 *
 * | Kademe | Ne atar | Neden önce bu |
 * |---|---|---|
 * | 1 | Araç çıktılarının **gövdeleri** (baş+son 200 karakter kalır) | En hacimli, en az bilgi taşıyan |
 * | 2 | Tekrar eden araç çağrılarının eski sonuçları | Aynı bilgi ikinci kez |
 * | 3 | Eski asistan **akıl yürütme** blokları (sonuç kalır) | Sonuç önemli, süreç değil |
 * | 4 | En eski **tamamlanmış** turlar (özet satırı bırakılır) | Son çare, konu kaybı burada |
 *
 * Kural: **her kademeden sonra ölç**, yeterliyse dur. Tek adımda %40 kesmek
 * yerine 4 küçük adımda hedefe inmek, modelin gördüğü bilgiyi korur.
 *
 * ## Neden saf sınıf
 *
 * Girdi: mesaj listesi (rol + içerik + tür). Çıktı: kırpılmış liste + **ne
 * yapıldığının kaydı**. Ağ, veritabanı, UI yok — bu yüzden test edilebilir ve
 * aynı girdi aynı çıktıyı verir.
 */
object ProgressiveTrim {

    /** Mesaj türü — kademeler buna göre seçer. */
    enum class Kind {
        USER, ASSISTANT, TOOL_OUTPUT, REASONING, SUMMARY,
    }

    data class Msg(
        val id: String,
        val kind: Kind,
        val text: String,
        /** Araç çağrısı kimliği (varsa) — tekrar tespiti için. */
        val toolKey: String? = null,
        /** Tur numarası: eskiden yeniye. */
        val turn: Int = 0,
        /** Tamamlanmış tur mu (özetlenebilir). */
        val closed: Boolean = false,
    )

    /** Bir kademenin raporu. */
    data class Step(
        val level: Int,
        val name: String,
        val removedChars: Int,
        val changed: Int,
    )

    data class Result(
        val messages: List<Msg>,
        val steps: List<Step>,
        val charsBefore: Int,
        val charsAfter: Int,
        /** Hedefe ulaşıldı mı. Ulaşılmadıysa en agresif kademe de yetmedi. */
        val reached: Boolean,
    ) {
        fun summary(): String = buildString {
            append("$charsBefore → $charsAfter karakter")
            if (reached) append(" · hedefe ulaşıldı") else append(" · hedefe ULAŞILMADI")
            steps.filter { it.changed > 0 }.forEach {
                append("\n  kademe ${it.level} (${it.name}): ${it.changed} mesaj, ${it.removedChars} karakter")
            }
        }
    }

    /** Kademe adları — ekranda ve logda aynı sözcükler. */
    private val NAMES = listOf(
        "araç gövdesi",
        "tekrar eden araç sonucu",
        "akıl yürütme bloğu",
        "eski tamamlanmış tur",
    )

    fun chars(msgs: List<Msg>): Int = msgs.sumOf { it.text.length }

    /**
     * Kademeli kırp.
     *
     * @param targetChars hedef toplam karakter
     * @param headKeep araç gövdesinden korunacak baş/son karakter (kademe 1)
     */
    fun trim(
        msgs: List<Msg>,
        targetChars: Int,
        headKeep: Int = 200,
    ): Result {
        val before = chars(msgs)
        if (before <= targetChars) {
            return Result(msgs, emptyList(), before, before, true)
        }

        var cur = msgs
        val steps = mutableListOf<Step>()

        fun record(level: Int, prev: List<Msg>) {
            steps += Step(
                level = level,
                name = NAMES[level - 1],
                removedChars = chars(prev) - chars(cur),
                changed = prev.indices.count { i -> i < cur.size && prev[i] != cur[i] },
            )
        }

        // Kademe 1: araç gövdeleri
        if (chars(cur) > targetChars) {
            val prev = cur
            cur = cur.map { m ->
                if (m.kind == Kind.TOOL_OUTPUT && m.text.length > headKeep * 2) {
                    m.copy(
                        text = m.text.take(headKeep) +
                            "\n… ${m.text.length - headKeep * 2} karakter kırpıldı …\n" +
                            m.text.takeLast(headKeep),
                    )
                } else {
                    m
                }
            }
            record(1, prev)
        }

        // Kademe 2: aynı toolKey'in eski çıktıları
        if (chars(cur) > targetChars) {
            val prev = cur
            val seen = HashSet<String>()
            cur = cur.reversed().map { m ->
                val k = m.toolKey
                if (m.kind == Kind.TOOL_OUTPUT && k != null) {
                    if (seen.add(k)) m else m.copy(text = "[aynı araç sonucu: $k — öncekiyle aynı]")
                } else {
                    m
                }
            }.reversed()
            record(2, prev)
        }

        // Kademe 3: akıl yürütme blokları (sonuç kalır)
        if (chars(cur) > targetChars) {
            val prev = cur
            cur = cur.map { m ->
                if (m.kind == Kind.REASONING) m.copy(text = "[akıl yürütme özetlendi]") else m
            }
            record(3, prev)
        }

        // Kademe 4: en eski tamamlanmış turlar
        if (chars(cur) > targetChars) {
            val prev = cur
            val closedTurns = cur.filter { it.closed }.map { it.turn }.distinct().sorted()
            var drop = closedTurns.toMutableSet()
            while (drop.isNotEmpty() && chars(cur) > targetChars) {
                // En eski tamamlanmış turu özet satırına indir.
                val t = drop.first()
                cur = cur.map { m ->
                    if (m.turn == t && m.kind != Kind.USER) {
                        m.copy(kind = Kind.SUMMARY, text = "[tur $t: ${m.text.length} karakter özetlendi]")
                    } else {
                        m
                    }
                }
                drop = drop.drop(1).toMutableSet()
            }
            record(4, prev)
        }

        return Result(cur, steps, before, chars(cur), chars(cur) <= targetChars)
    }
}
