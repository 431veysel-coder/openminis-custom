package com.openminis.app.agent.goal

import java.io.File
import org.json.JSONObject

/**
 * [2026-12-06 · g62] **Hedef (GoalSheet)** — hedef + duraklat/devam.
 *
 * ## Neden hedef
 *
 * Uzun bir işte kullanıcı "ne yapıyoruz" sorusunun cevabını sohbetten yeniden
 * çıkarmak zorunda kalıyor; model de her turda amacı yeniden yorumluyor.
 * Hedef tek satır olarak tutulduğunda ikisi de aynı şeye bakar.
 *
 * ## Durum makinesi (dört durum, üç geçiş)
 *
 * ```
 * ACTIVE ⇄ PAUSED        (duraklat / devam)
 * ACTIVE  → DONE         (bitti — kanıt şart)
 * ACTIVE  → ABANDONED    (bırakıldı — neden yazılır)
 * ```
 *
 * Kural: **bitti demek kanıt ister** (bu depoda ölçülmüş sınıf: kanıtsız "bitti"
 * işareti yalan söylüyordu). `abandon` neden ister, `pause` istemez.
 *
 * ## Neden kalıcı
 *
 * Hedef süreç yeniden başlayınca kaybolmamalı; dosyaya yazılır, bozuk dosya
 * uygulamayı düşürmez (tek kayıt, sessizce sıfırlanır ve bu yazılır).
 */
object Goal {

    enum class State { ACTIVE, PAUSED, DONE, ABANDONED }

    /**
     * [2026-12-10 · p9] **Hedef ölçütü** — hedefin "bitti" sayılma koşulu.
     *
     * ## Ölçülen arıza
     *
     * Hedef tek cümleydi ("sürümü çıkar") ve `promptLine` modele yalnız o
     * cümleyi veriyordu. Model kendi kendine "bitirdim" diyebiliyordu; denetim
     * yoktu. `done()` kanıt istiyor ama **kanıtın neye göre** olduğunu
     * bilmiyordu — serbest metin.
     *
     * Ölçüt, hedefin içinde yaşar: en çok [MAX_TARGETS] tane, her biri tek
     * satır, işaretlenebilir. `promptLine` ölçütleri de modele taşır; böylece
     * "HEDEF: X" yerine "HEDEF: X — ölçütler: a [ ], b [x]" gider.
     *
     * Dürüstlük: işaretlenmemiş ölçüt "yapılmadı" değil, "henüz kanıtlanmadı".
     * Cümle bunu söyler (`chip` ✓ yerine 2/5 yazar).
     */
    data class Target(val text: String, val met: Boolean = false)

    /** Ölçüt tavanı — 5'ten fazlası çipte okunmaz, modele de gürültü olur. */
    const val MAX_TARGETS = 5

    data class Item(
        val text: String,
        val state: State = State.ACTIVE,
        val createdAtMs: Long = 0,
        val updatedAtMs: Long = 0,
        /** Bitiş/iptal gerekçesi ya da kanıt. */
        val note: String = "",
        /** Duraklatma sayısı — "çok duraklatıldı" sinyali. */
        val pauses: Int = 0,
        /** [p9] Ölçütler — boş liste "ölçüt yok", sıfır değil. */
        val targets: List<Target> = emptyList(),
    ) {
        val active: Boolean get() = state == State.ACTIVE
        val open: Boolean get() = state == State.ACTIVE || state == State.PAUSED

        /** Ölçüt özeti: "2/5". Ölçüt yoksa boş — "0/0" yazmak yanıltıcı. */
        fun targetProgress(): String =
            if (targets.isEmpty()) "" else "${targets.count { it.met }}/${targets.size}"

        /** Tek satır çip metni. */
        fun chip(): String {
            val p = targetProgress()
            val s = if (p.isEmpty()) "" else " ($p)"
            return when (state) {
                State.ACTIVE -> "🎯 ${text.take(40)}$s"
                State.PAUSED -> "⏸ ${text.take(40)}$s"
                State.DONE -> "✓ ${text.take(40)}"
                State.ABANDONED -> "✕ ${text.take(40)}"
            }
        }
    }

    sealed class Result {
        data class Ok(val goal: Item) : Result()
        data class Rejected(val why: String) : Result()
    }

    /** Yeni hedef. Boş metin reddedilir. */
    fun set(text: String, nowMs: Long): Result {
        val t = text.trim()
        if (t.isEmpty()) return Result.Rejected("hedef boş olamaz")
        if (t.length > 300) return Result.Rejected("hedef çok uzun (${t.length} > 300)")
        return Result.Ok(Item(text = t, createdAtMs = nowMs, updatedAtMs = nowMs))
    }

    fun pause(g: Item, nowMs: Long): Result = when (g.state) {
        State.ACTIVE -> Result.Ok(g.copy(state = State.PAUSED, updatedAtMs = nowMs, pauses = g.pauses + 1))
        State.PAUSED -> Result.Rejected("zaten duraklatılmış")
        else -> Result.Rejected("kapalı hedef duraklatılamaz")
    }

    fun resume(g: Item, nowMs: Long): Result = when (g.state) {
        State.PAUSED -> Result.Ok(g.copy(state = State.ACTIVE, updatedAtMs = nowMs))
        State.ACTIVE -> Result.Rejected("zaten çalışıyor")
        else -> Result.Rejected("kapalı hedefe dönülmez — yeni hedef aç")
    }

    /** Bitti — kanıt zorunlu. */
    fun done(g: Item, proof: String, nowMs: Long): Result {
        if (!g.open) return Result.Rejected("hedef zaten kapalı")
        val p = proof.trim()
        if (p.isEmpty()) return Result.Rejected("kanıtsız 'bitti' yok — tek satır kanıt yaz")
        return Result.Ok(g.copy(state = State.DONE, note = p, updatedAtMs = nowMs))
    }

    /** Bırakıldı — neden zorunlu. */
    fun abandon(g: Item, why: String, nowMs: Long): Result {
        if (!g.open) return Result.Rejected("hedef zaten kapalı")
        val w = why.trim()
        if (w.isEmpty()) return Result.Rejected("bırakma nedeni yazılmalı")
        return Result.Ok(g.copy(state = State.ABANDONED, note = w, updatedAtMs = nowMs))
    }

    /**
     * İsteme giren tek satır.
     *
     * Kapalı hedef isteme **girmez** (model eski hedefe takılmasın); ama
     * rapor için [chip] kalır.
     */
    fun promptLine(g: Item?): String? = when {
        g == null -> null
        g.state == State.ACTIVE -> "HEDEF: ${g.text}" + targetBlock(g)
        g.state == State.PAUSED -> "HEDEF (duraklatıldı): ${g.text}" + targetBlock(g)
        else -> null
    }

    /**
     * [p9] Ölçütler modele bu blokla gider. Ölçüt yoksa boş dize — sahte
     * "ölçütler: yok" satırı istem şişirir.
     *
     * `[x]` = kullanıcı kanıtladı, `[ ]` = henüz kanıtlanmadı. Model bunu
     * "yapılacaklar" değil **kabul koşulu** olarak okur.
     */
    fun targetBlock(g: Item): String {
        if (g.targets.isEmpty()) return ""
        val satir = g.targets.joinToString("; ") {
            "${if (it.met) "[x]" else "[ ]"} ${it.text}"
        }
        return " — kabul ölçütleri: $satir"
    }

    /**
     * Ölçüt ekle. Boş/çok uzun/tavan aşımı reddedilir; aynı metin ikinci kez
     * eklenmez (çipte iki özdeş satır kafa karıştırır).
     */
    fun addTarget(g: Item, text: String): Result {
        val t = text.trim()
        if (t.isEmpty()) return Result.Rejected("ölçüt boş olamaz")
        if (t.length > 120) return Result.Rejected("ölçüt çok uzun (${t.length} > 120)")
        if (g.targets.size >= MAX_TARGETS) return Result.Rejected("en çok $MAX_TARGETS ölçüt")
        if (g.targets.any { it.text.equals(t, ignoreCase = true) }) {
            return Result.Rejected("bu ölçüt zaten var")
        }
        return Result.Ok(g.copy(targets = g.targets + Target(t)))
    }

    /** Ölçütü işaretle/kaldır. Sıra korunur — kullanıcı yazdığı sırayı görür. */
    fun toggleTarget(g: Item, index: Int): Result {
        if (index !in g.targets.indices) return Result.Rejected("ölçüt yok: $index")
        val yeni = g.targets.toMutableList()
        val t = yeni[index]
        yeni[index] = t.copy(met = !t.met)
        return Result.Ok(g.copy(targets = yeni))
    }

    // ── kalıcılık ─────────────────────────────────────────────────────────

    private const val FILE = "goal.json"

    fun save(dir: File, g: Item?) {
        runCatching {
            dir.mkdirs()
            val f = File(dir, FILE)
            if (g == null) {
                if (f.exists()) f.delete()
                return
            }
            f.writeText(
                JSONObject()
                    .put("text", g.text).put("state", g.state.name)
                    .put("created", g.createdAtMs).put("updated", g.updatedAtMs)
                    .put("note", g.note).put("pauses", g.pauses)
                    .toString(),
            )
        }
    }

    fun load(dir: File): Item? {
        val f = File(dir, FILE)
        if (!f.exists()) return null
        return runCatching {
            val o = JSONObject(f.readText())
            Item(
                text = o.optString("text"),
                state = runCatching { State.valueOf(o.optString("state")) }.getOrDefault(State.ACTIVE),
                createdAtMs = o.optLong("created"),
                updatedAtMs = o.optLong("updated"),
                note = o.optString("note"),
                pauses = o.optInt("pauses"),
            )
        }.getOrNull()?.takeIf { it.text.isNotBlank() }
    }
}
