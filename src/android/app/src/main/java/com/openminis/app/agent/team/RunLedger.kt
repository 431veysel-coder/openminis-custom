package com.openminis.app.agent.team

/**
 * F8 · 2026-11-30 — **Koşu muhasebecisi.** Jeton ve bütçe defteri, saf.
 *
 * ## Neden ayrı sınıf
 *
 * Bugüne kadar her tur kendi `max_tokens`ını harcıyordu ama **hiçbir yerde
 * toplam yoktu**. 24 üyeli, 4 turlu ve üyelerin alt ajan doğurabildiği bir
 * koşuda (F6+F7 sonrası bu mümkün) üst sınır **çarpımsal** büyüyor:
 * 24 üye × 4 tur × 2 alt ajan ≈ 200 model çağrısı. Hiçbiri tek başına "çok"
 * değil; toplamları kullanıcının parasını sessizce bitirir.
 *
 * Ölçülemeyen şey yönetilemez: bu sınıf tek bir yerde sayar, tavanı geçince
 * **durdurur ve nedenini yazar**.
 *
 * ## Neden saf ve neden `Context` yok
 *
 * Fiyat tablosu, model başına maliyet ve "kaç jeton" bilgisi çağırandan gelir.
 * Bu sınıf yalnız **karar** verir. Sonuç: 9 vakalık tablo JVM testinde koşuyor
 * ve karar ağ bağlantısı olmadan doğrulanabiliyor — harcama kuralını test
 * etmenin tek makul yolu bu.
 *
 * ## Neden üç durum, iki değil
 *
 * `OK`/`STOP` yeterdi ama kullanıcı **%80'de bir uyarı** görmeli: koşu
 * ortasında hiç haber vermeden kesmek, "konsey bozuldu" dedirtir (İ4).
 * Uyarı **bir kez** döner (`warned` bayrağı) — her turda tekrar eden bir
 * uyarı, uyarı değil gürültüdür.
 */
class RunLedger(
    /** Bu koşunun toplam jeton tavanı. */
    val ceiling: Int = DEFAULT_CEILING,
    /** Bu orandan sonra kullanıcı uyarılır (0..1). */
    val warnAt: Double = DEFAULT_WARN_AT,
) {
    init {
        require(ceiling > 0) { "bir koşunun jeton tavanı olmalı; sınırsız bütçe muhasebe değil" }
        require(warnAt > 0.0 && warnAt < 1.0) { "uyarı eşiği 0 ile 1 arasında olmalı" }
    }

    /** Şu ana kadar harcanan jeton. */
    var spent: Int = 0
        private set

    /** Uyarı verildi mi — aynı uyarıyı iki kez söylememek için. */
    var warned: Boolean = false
        private set

    /** Koşu durduruldu mu (tavan aşıldı). Bir kez `true` olur, geri dönmez. */
    var stopped: Boolean = false
        private set

    /** Bir turun/üyenin harcaması. */
    data class Spend(
        /** Girdi + çıktı jetonu. */
        val tokens: Int,
        /** Harcamanın kime ait olduğu — gerekçe cümlesinde geçer. */
        val by: String = "",
    )

    /** Karar. `reason` **hiçbir zaman boş değil** — sessiz kesinti yok. */
    data class Decision(
        val state: State,
        val reason: String,
    )

    enum class State {
        /** Normal. */
        OK,

        /** Tavanın [warnAt] kısmı geçildi; koşu sürer, kullanıcı bilgilendirilir. */
        WARN,

        /** Tavan doldu; **yeni çağrı başlamaz**. */
        STOP,
    }

    /** Kalan jeton (negatife düşmez). */
    fun remaining(): Int = (ceiling - spent).coerceAtLeast(0)

    /** Harcanan oran, 0..1+. */
    fun ratio(): Double = spent.toDouble() / ceiling

    /**
     * Harcamayı işle ve kararı döndür.
     *
     * Sıra önemli: **önce** eklenip **sonra** karar verilir. Harcamayı
     * "önce sormak" imkânsız (çağrı yapılmadan jeton bilinmez) ve bir çağrının
     * maliyeti tavanı aşabilir; o çağrıyı geri alma şansı yok, o yüzden
     * aşım **sonradan** tespit edilir ve bir sonraki çağrı engellenir.
     */
    fun charge(spend: Spend): Decision {
        if (stopped) return Decision(State.STOP, stopReason())
        if (spend.tokens > 0) spent += spend.tokens
        if (spent >= ceiling) {
            stopped = true
            return Decision(State.STOP, stopReason())
        }
        if (!warned && ratio() >= warnAt) {
            warned = true
            val who = spend.by.ifBlank { "koşu" }
            return Decision(
                State.WARN,
                "Bütçenin %${(ratio() * 100).toInt()}'i harcandı ($spent / $ceiling jeton, son: $who). " +
                    "Kalan ${remaining()} jeton — koşu sürmeye devam ediyor.",
            )
        }
        return Decision(State.OK, "")
    }

    /** Tek çağrı için ön kontrol: bu harcama yapılabilir mi? */
    fun canSpend(estimate: Int): Boolean = !stopped && spent + estimate <= ceiling

    /**
     * Durdurma gerekçesi — içeride `charge()` döndürürken de, dışarıda
     * `CouncilLoop` "stop" sınırını okurken de **aynı** cümle olmalı.
     * İki yerde iki farklı metin, aynı durum için iki farklı hikâye olurdu.
     */
    fun stopReason(): String =
        "Koşu bütçesi doldu: $spent / $ceiling jeton. Yeni model çağrısı başlatılmıyor. " +
            "Sonuçlar elde olduğuyla yazıldı — devam etmek için bütçeyi artırın ya da " +
            "koşuyu küçültün (daha az üye / daha az tur)."

    companion object {
        /**
         * Varsayılan tavan. Hesap: 24 üye × 4 tur ≈ 96 üye turu; tur başına
         * ~4k jeton (istem + araç tanımları + cevap) ≈ 384k. 400k bu üst sınırı
         * kapsıyor ve tipik bir 5-8 üyeli koşuda (~120k) hiç devreye girmiyor.
         */
        const val DEFAULT_CEILING = 400_000

        /** %80 — kesmeden önce bir uyarı. */
        const val DEFAULT_WARN_AT = 0.8
    }
}
