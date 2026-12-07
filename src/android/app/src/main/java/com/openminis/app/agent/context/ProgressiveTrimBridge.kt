package com.openminis.app.agent.context

import com.openminis.app.data.model.LLMMessage


/**
 * [2026-12-07 · g93] **Kademeli budama → mevcut planlayıcıya köprü.**
 *
 * ## Ölçülen arıza
 * `ProgressiveTrim` çekirdeği yazıldı (4 kademe, 8 test) ama **hiçbir yerden
 * çağrılmıyordu**. Budama hâlâ `ContextTrimPlanner`'ın tek adımlı, agresif
 * yolundan geçiyordu: eşik aşılınca eski turlar toptan düşüyor, konu kayboluyor.
 *
 * ## Bu köprü ne yapar
 * Planlayıcıdan **önce** çalışır ve yalnız iki geri dönüşsüz-az kademeyi uygular:
 *   1. araç çıktısı gövdesini kırp (baş + son korunur),
 *   2. aynı araç sonucunun tekrarını işaretle.
 *
 * Yeterliyse planlayıcı **hiç çağrılmaz** — asıl kazanç bu: en sık durumda
 * "eski turları sil" yoluna hiç girilmez, yani konu korunur.
 *
 * ## Neden 3. ve 4. kademe burada yok
 * Akıl yürütme silme ve eski tur özetleme **geri dönüşsüz**; onları planlayıcı
 * kendi muhasebesiyle yapıyor (trimState, marker, escalate). İki yerde yapmak
 * çift sayım ve tutarsız durum üretirdi. Bu yüzden kural: **kademe 1–2 burada,
 * 3–4 planlayıcıda.**
 */
object ProgressiveTrimBridge {

    /** Kırpma sonrası ne kadar kaldı — ölçüm için. */
    data class Outcome(
        val messages: List<LLMMessage>,
        val changed: Int,
        val removedChars: Int,
        /** Hedefe ulaşıldı mı: true ise planlayıcı çağrılmamalı. */
        val reached: Boolean,
        val summary: String,
    )

    /**
     * @param target hedef **karakter** (jeton değil) — çağıran ölçerle çevirir
     * @param headKeep araç gövdesinden korunacak baş/son karakter
     */
    fun trim(
        messages: List<LLMMessage>,
        targetChars: Int,
        headKeep: Int = 400,
    ): Outcome {
        val before = messages.sumOf { it.content.length }
        if (before <= targetChars) {
            return Outcome(messages, 0, 0, true, "budama gerekmedi ($before ≤ $targetChars)")
        }

        // Kademe 1: araç çıktıları. Araç sonucu = tool rolü ya da assistant
        // içinde araç bloğu; ikisini de aynı kuralla kırpıyoruz.
        val seen = HashSet<String>()
        var changed = 0
        val out = messages.map { m ->
            // LLMMessage.Role yalnız USER/ASSISTANT taşır — araç sonucu ayrı bir
            // rol değil, içerikte `ToolResult` parçası. Bu yüzden tespit
            // role değil PARÇAYA ve metin imzasına bakar.
            val hasToolPart = m.contentParts.any { it is com.openminis.app.data.model.AgentContentPart.ToolResult }
            val isTool = hasToolPart || m.content.startsWith("<tool_result")
            if (!isTool || m.content.length <= headKeep * 2) return@map m

            // Kademe 2: aynı aracın aynı sonucu tekrar geldiyse gövde tekrarı.
            val key = m.content.take(120)
            if (!seen.add(key)) {
                changed++
                return@map m.copy(content = "[aynı araç sonucu tekrarlandı — gövde atıldı]")
            }
            changed++
            m.copy(
                content = m.content.take(headKeep) +
                    "\n… ${m.content.length - headKeep * 2} karakter kırpıldı (kademeli budama) …\n" +
                    m.content.takeLast(headKeep),
            )
        }

        val after = out.sumOf { it.content.length }
        val reached = after <= targetChars
        return Outcome(
            messages = out,
            changed = changed,
            removedChars = before - after,
            reached = reached,
            summary = "$before → $after karakter · $changed mesaj · " +
                if (reached) "hedefe ulaştı (planlayıcı atlandı)" else "planlayıcıya devrediliyor",
        )
    }

    /**
     * Jeton ↔ karakter köprüsü.
     *
     * `ContextSizeMeter` kalibreli: TR/CJK karışık metinde 1 jeton ≈ 3–4 karakter.
     * Burada **sabit 3** kullanılıyor çünkü amaç kesinlik değil **ön eleme**:
     * hedefi tutturamazsak zaten planlayıcı devreye giriyor.
     */
    const val CHARS_PER_TOKEN = 3

    fun targetCharsFor(targetTokens: Int): Int = targetTokens.coerceAtLeast(0) * CHARS_PER_TOKEN
}
