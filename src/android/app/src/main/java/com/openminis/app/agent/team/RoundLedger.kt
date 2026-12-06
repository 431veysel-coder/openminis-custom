package com.openminis.app.agent.team

/**
 * [2026-12-06 · g75] **Canlı tur defteri — kim erken, kim geç, kim hiç cevap vermedi.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Ekip üyeleri bazıları erken cevap verir bazıları geç cevap verir; cevap
 * verenleri algılayıp kontrol etme ve buna göre yeni görevler çıkarabilme.
 * Bu bir döngü hâlinde olmalı."*
 *
 * ## Neden `AttendanceLine` yetmiyor
 *
 * `AttendanceLine` **koşu sonunda** tek satır yazıyor ("geldi/gelmedi"). Bu, karar
 * vermek için geç: erken gelen üyenin cevabı 40 saniye bekliyor, ölü üye ise
 * zaman aşımına kadar turu kilitliyor. Ölçülen arıza: 8 üyeli koşuda bir üye
 * yanıt vermedi ve bütün tur 60-90 saniyelik model çağrısını bekledi.
 *
 * ## Karar: tur **kademeli** kapanır
 *
 * Defter her cevap geldiğinde "bu tur için anlamlı çoğunluk geldi mi" sorusunu
 * cevaplar. Geldiyse tur **kapanır** ve geç kalanlar bir sonraki tura devredilir.
 * Bu, en yavaş üyenin turu belirlemesini engeller.
 *
 * ## Döngü: durumdan görev çıkarma
 *
 * [derive] koşu durumunu **görev listesine** çevirir — kullanıcının istediği
 * "buna göre yeni görev çıkar". Her çıkarım bir *eylem* taşır; "sorun var"
 * demek görev değildir.
 */
class RoundLedger(
    /** Turda beklenen üye adları. */
    private val expected: List<String>,
    /** Kaç yanıt gelince tur anlamlı sayılır (çoğunluk). */
    private val quorum: Int = (expected.size / 2) + 1,
    /** Bu süreden sonra gelen cevap "geç" sayılır (ms). */
    private val onTimeLimitMs: Long = 45_000L,
) {

    data class Answer(
        val member: String,
        val arrivedAtMs: Long,
        val ok: Boolean = true,
        /** Üyenin cevabı ayrıştırılabildi mi (biçim kuralı). */
        val parseable: Boolean = true,
        val note: String = "",
    )

    class RoundRecorder(private val round: Int) {
        private val answers = ArrayList<Answer>()
        private var openedAtMs = 0L
        private var closedAtMs = 0L

        fun open(nowMs: Long) { if (openedAtMs == 0L) openedAtMs = nowMs }

        fun close(nowMs: Long) { if (closedAtMs == 0L) closedAtMs = nowMs }

        fun record(a: Answer): RoundLedger.Answer {
            answers += a
            return a
        }

        fun answers(): List<Answer> = answers.toList()
        fun openedAt(): Long = openedAtMs
        fun closedAt(): Long = closedAtMs
    }

    private val rounds = LinkedHashMap<Int, RoundRecorder>()

    fun round(index: Int): RoundRecorder =
        rounds.getOrPut(index) { RoundRecorder(index) }

    // ── Sınıflandırma ───────────────────────────────────────────────────────

    enum class Arrival { EARLY, ON_TIME, LATE, ABSENT }

    /**
     * Bir üyenin bu turdaki durumu.
     *
     * **Erken** eşiği turun ilk cevabına göre: ilk cevaptan itibaren
     * `onTimeLimitMs/3` içinde gelenler erken. Sabit bir "3 saniye" yazmak
     * yanıltıcı olurdu — turların süresi model hızına göre değişiyor.
     */
    fun arrival(roundIndex: Int, member: String): Arrival {
        val rec = rounds[roundIndex] ?: return Arrival.ABSENT
        val mine = rec.answers().firstOrNull { it.member == member } ?: return Arrival.ABSENT
        val first = rec.answers().minOfOrNull { it.arrivedAtMs } ?: return Arrival.ON_TIME
        val fast = onTimeLimitMs / 3
        return when {
            !mine.ok -> Arrival.ABSENT
            mine.arrivedAtMs - first <= fast -> Arrival.EARLY
            mine.arrivedAtMs - first <= onTimeLimitMs -> Arrival.ON_TIME
            else -> Arrival.LATE
        }
    }

    /** Tur anlamlı çoğunluğa ulaştı mı (kapanabilir mi). */
    fun canClose(roundIndex: Int): Boolean {
        val rec = rounds[roundIndex] ?: return false
        return rec.answers().count { it.ok } >= quorum
    }

    /** Hâlâ cevap vermeyenler — kapatma kararından sonra devredilecekler. */
    fun stillWaiting(roundIndex: Int): List<String> {
        val got = rounds[roundIndex]?.answers()?.map { it.member }?.toSet().orEmpty()
        return expected.filterNot { got.contains(it) }
    }

    /** Turun tek satırlık durumu (canlı gösterim). */
    fun snapshot(roundIndex: Int): Snapshot {
        val rec = rounds[roundIndex]
        val ans = rec?.answers().orEmpty()
        val early = expected.count { arrival(roundIndex, it) == Arrival.EARLY }
        val onTime = expected.count { arrival(roundIndex, it) == Arrival.ON_TIME }
        val late = expected.count { arrival(roundIndex, it) == Arrival.LATE }
        val absent = stillWaiting(roundIndex).size
        val unparseable = ans.count { !it.parseable }
        return Snapshot(
            round = roundIndex,
            expected = expected.size,
            answered = ans.size,
            early = early,
            onTime = onTime,
            late = late,
            absent = absent,
            unparseable = unparseable,
            canClose = canClose(roundIndex),
        )
    }

    data class Snapshot(
        val round: Int,
        val expected: Int,
        val answered: Int,
        val early: Int,
        val onTime: Int,
        val late: Int,
        val absent: Int,
        val unparseable: Int,
        val canClose: Boolean,
    ) {
        /** Yüzde — "kaçı cevap verdi". Sıfır beklentiye bölme yapılmaz. */
        val percent: Int get() = if (expected <= 0) 0 else Math.round(answered * 100f / expected)
    }

    // ── Döngü: durumdan görev çıkarma ───────────────────────────────────────

    enum class FollowUpKind {
        /** Hiç cevap vermedi → model/kimlik değiştirilerek yeniden sorulmalı. */
        RETRY_WITH_OTHER_MODEL,

        /** Cevap ayrıştırılamadı → biçim kuralı düzeltilmeli. */
        FIX_REPLY_FORMAT,

        /** Geç geldi ama geldi → sonraki turda daha erken başlatılmalı. */
        SPEED_UP_MEMBER,

        /** Kanıtsız cevap → kanıt istenmeli. */
        DEMAND_EVIDENCE,

        /** Üyeler çelişti → çelişki ayrı bir görev olarak çözülmeli. */
        RESOLVE_CONFLICT,
    }

    data class FollowUp(
        val kind: FollowUpKind,
        val member: String?,
        /** Görev başlığı — plana doğrudan yazılabilir. */
        val title: String,
        /** Neden çıktı: kanıt. */
        val why: String,
    )

    /**
     * Turdan çıkan yeni görevler.
     *
     * Boş liste de bir cevaptır: her şey yolundaysa **görev uydurulmaz**.
     * Bu depoda ölçülen ders: "her turda görev üret" diyen bir döngü, planı
     * gürültüyle doldurur ve kullanıcı çipe bakmayı bırakır.
     */
    fun derive(
        roundIndex: Int,
        unparseableMembers: List<String> = emptyList(),
        contradictory: List<String> = emptyList(),
        evidenceMissing: List<String> = emptyList(),
    ): List<FollowUp> {
        val out = ArrayList<FollowUp>()

        stillWaiting(roundIndex).forEach { m ->
            out += FollowUp(
                kind = FollowUpKind.RETRY_WITH_OTHER_MODEL,
                member = m,
                title = "$m cevap vermedi — başka modelle tekrar sor",
                why = "tur $roundIndex: ${expected.size} üyeden cevap gelmedi",
            )
        }
        unparseableMembers.forEach { m ->
            out += FollowUp(
                kind = FollowUpKind.FIX_REPLY_FORMAT,
                member = m,
                title = "$m cevap biçimini düzelt (JSON/satır kuralı)",
                why = "cevap ayrıştırılamadı — rapor metne düştü",
            )
        }
        evidenceMissing.forEach { m ->
            out += FollowUp(
                kind = FollowUpKind.DEMAND_EVIDENCE,
                member = m,
                title = "$m kanıt sunsun (dosya:satır / komut çıktısı / sayı)",
                why = "iddia var, kanıt yok",
            )
        }
        expected.filter { arrival(roundIndex, it) == Arrival.LATE }.forEach { m ->
            out += FollowUp(
                kind = FollowUpKind.SPEED_UP_MEMBER,
                member = m,
                title = "$m yavaş — sonraki turda önden başlat",
                why = "tur $roundIndex'de zaman sınırından sonra geldi",
            )
        }
        if (contradictory.isNotEmpty()) {
            out += FollowUp(
                kind = FollowUpKind.RESOLVE_CONFLICT,
                member = null,
                title = "Çelişkiyi çöz: ${contradictory.joinToString(", ")}",
                why = "aynı konuda karşıt iddialar geldi",
            )
        }
        return out
    }
}
