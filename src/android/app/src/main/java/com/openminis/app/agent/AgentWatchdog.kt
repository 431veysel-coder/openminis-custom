package com.openminis.app.agent

import kotlin.math.abs

/**
 * [2026-12-13] **Bekçi — alt ajanın "çalışıyor gibi" görünmesini yakalar.**
 *
 * ## Kullanıcının saydığı dört arıza
 *
 * *"Boş laf göndermemesi gerek; projeden kaçmamış olması gerek; donmamış olması
 * gerek; bazen çalışmama gibi — çalışıyormuş gibi... kontrolünü yapmamız gerek."*
 *
 * Bunlar dört ayrı ölçüm, tek bir "başarılı/başarısız" bayrağı değil. Bu yüzden
 * teşhis **sınıf** olarak döner, ikili değil.
 *
 * ## Neden saf
 *
 * Bekçi her turda çağrılır. İçinde disk/ağ olursa hem yavaşlar hem test
 * edilemez. Girdi: son turların metni + iş durumu. Çıktı: hüküm.
 *
 * ## Neden "boş laf" ölçülebilir
 *
 * Ölçüt **somut iz**: sayı, dosya yolu, komut, komut çıktısı. "İnceledim,
 * güzel görünüyor" cümlesi bunların hiçbirini taşımaz. Bu deponun kuralı zaten
 * aynı: kanıtsız iddia kanıt değil. Bekçi onu **söyleyenden** yakalar.
 */
object AgentWatchdog {

    /** Bekçinin gördüğü tek an — çağıran doldurur. */
    data class Frame(
        /** Tur numarası (1'den). */
        val turn: Int,
        /** O turda üretilen metin. */
        val text: String = "",
        /** O turda yapılan araç çağrısı adları. Boş = hiç iş yapılmadı. */
        val tools: List<String> = emptyList(),
        /** Son canlılık izinden bu yana geçen (ms). */
        val sinceHeartbeatMs: Long = 0,
        /** Görevin anahtar kelimeleri — "projeden kaçma" ölçüsü. */
        val taskKeywords: Set<String> = emptySet(),
    )

    /** Hüküm sınıfı. `OK` dışındakiler müdahale ister. */
    enum class Verdict(val label: String) {
        OK("normal"),

        /** Çalışıyor görünüyor ama canlılık izi yok. */
        FROZEN("donmuş"),

        /** Araç çağırmadan uzun metin: iş yapmıyor, konuşuyor. */
        EMPTY_TALK("boş laf"),

        /** İçerikte görevle ilgili tek iz yok: konu kaymış. */
        DRIFTED("konudan kaçmış"),

        /** Aynı çıktı tekrar ediyor: döngü. */
        LOOPING("döngüde"),

        /** Kanıt izi (sayı/dosya/komut) hiç yok. */
        NO_EVIDENCE("kanıtsız"),
    }

    /** Donma eşiği: 3 dakika canlılık izi yoksa iş durmuş sayılır. */
    const val FROZEN_MS: Long = 3 * 60_000L

    /** Boş laf eşiği: araçsız ve bu uzunlukta metin. */
    const val EMPTY_TALK_CHARS: Int = 600

    /** Döngü: son kaç tur aynı sayılır. */
    const val LOOP_WINDOW: Int = 3

    /** Kanıt izleri — sayı, dosya yolu, komut, çıktı satırı. */
    private val KANIT_IZLERI = listOf(
        Regex("""\d"""),                                    // herhangi bir sayı
        Regex("""[\w./-]+\.(kt|py|md|json|yml|yaml|gradle|txt|sh)"""), // dosya
        Regex("""(python3?|git|curl|rg|gradle|kapi\.py)\s"""),          // komut
        Regex("""(başarı|kirmizi|KIRMIZI|OK|exit=|:\d+:)"""),           // sonuç
    )

    /** Görevle ilgili tek iz var mı. */
    fun hasEvidence(text: String): Boolean = KANIT_IZLERI.any { it.containsMatchIn(text) }

    /**
     * Konu kayması: görev anahtar kelimelerinden hiçbiri metinde yok.
     *
     * Neden "hiçbiri": model bir kavramı eşanlamlıyla anlatabilir; tek kelime
     * aramak yanlış pozitif üretir. Hiçbiri yoksa artık konu değişmiştir.
     * Anahtar küme boşsa ölçüm **yapılmaz** (uydurma yasağı: bilinmeyen ≠ kaymış).
     */
    fun drifted(frame: Frame): Boolean {
        if (frame.taskKeywords.isEmpty()) return false
        if (frame.text.isBlank()) return false
        val kucuk = frame.text.lowercase()
        return frame.taskKeywords.none { k -> kucuk.contains(k.lowercase()) }
    }

    /**
     * Tek turu yargıla.
     *
     * @param previous önceki turların metinleri (döngü ölçümü için)
     */
    fun judge(frame: Frame, previous: List<String> = emptyList()): Verdict {
        if (frame.sinceHeartbeatMs > FROZEN_MS) return Verdict.FROZEN

        // Döngü: son N turdaki aynı metin
        if (frame.text.isNotBlank()) {
            val tekrar = previous.takeLast(LOOP_WINDOW).count { benzer(it, frame.text) >= 0.95 }
            if (tekrar >= 2) return Verdict.LOOPING
        }

        val aracVar = frame.tools.isNotEmpty()

        // Boş laf: araç yok + uzun metin + kanıt izi yok
        if (!aracVar && frame.text.length >= EMPTY_TALK_CHARS && !hasEvidence(frame.text)) {
            return Verdict.EMPTY_TALK
        }

        if (drifted(frame)) return Verdict.DRIFTED

        // Kanıtsız: araç çalıştırmış ama metinde hiçbir iz yok (uzun metin)
        if (aracVar && frame.text.length >= EMPTY_TALK_CHARS && !hasEvidence(frame.text)) {
            return Verdict.NO_EVIDENCE
        }
        return Verdict.OK
    }

    /**
     * Tur listesini topluca yargıla — ekranın ve raporun tek satırı.
     *
     * Dönen liste: `tur → hüküm` (yalnız `OK` olmayanlar).
     */
    fun scan(frames: List<Frame>): List<Pair<Int, Verdict>> {
        val gecmis = ArrayList<String>()
        val out = ArrayList<Pair<Int, Verdict>>()
        frames.forEach { f ->
            val v = judge(f, gecmis)
            if (v != Verdict.OK) out.add(f.turn to v)
            if (f.text.isNotBlank()) gecmis.add(f.text)
        }
        return out
    }

    /** Ne yapılmalı — hüküm → tek cümlelik müdahale. Uydurma tavsiye yok. */
    fun advice(v: Verdict): String = when (v) {
        Verdict.OK -> "müdahale gerekmez"
        Verdict.FROZEN -> "iş durdu: kaldığı yerden sürdür ya da kapat (süre uzat)"
        Verdict.EMPTY_TALK -> "iş yapmadan konuşuyor: somut komut/dosya iste"
        Verdict.DRIFTED -> "görevden koptu: görevi tek cümleyle yeniden ver"
        Verdict.LOOPING -> "aynı cevabı tekrarlıyor: yaklaşımı değiştirt"
        Verdict.NO_EVIDENCE -> "kanıt yok: komut çıktısı ya da dosya yolu iste"
    }

    /** Kaba benzerlik: iki metnin ortak kelime oranı. Tokenizer gerekmez. */
    fun benzer(a: String, b: String): Double {
        if (a.isBlank() || b.isBlank()) return 0.0
        val ka = a.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
        val kb = b.lowercase().split(Regex("""\s+""")).filter { it.isNotBlank() }.toSet()
        if (ka.isEmpty() || kb.isEmpty()) return 0.0
        val ortak = ka.intersect(kb).size
        return ortak.toDouble() / maxOf(ka.size, kb.size).toDouble().coerceAtLeast(1.0)
    }

    /** İki metnin uzunluk farkı %5 içindeyse aynı sayılır (ek/eksik cümle). */
    fun lengthClose(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        return abs(a.length - b.length) <= maxOf(a.length, b.length) / 20
    }
}
