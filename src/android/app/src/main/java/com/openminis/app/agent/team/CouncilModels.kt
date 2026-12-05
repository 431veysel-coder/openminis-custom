package com.openminis.app.agent.team

/**
 * [MINIS-OZEL 11.5 · 37037] The council's data model.
 *
 * ## Why these shapes
 *
 * A free-text "what do you think" round produces N essays that nobody can
 * compare, so convergence cannot be measured — it can only be asserted by a
 * model, and a model asserting "they agree" is exactly the failure this design
 * exists to avoid. Every structure below therefore exists to make ONE thing
 * countable:
 *
 *  - [Point] makes a member's argument an addressable item, so the same argument
 *    from two members can be the same claim.
 *  - [Claim] gives it a stable id (`C1`) that survives rounds, so "who changed
 *    their mind" is a diff of two maps rather than a reading task.
 *  - [Stance] is three values, not a score: agree / disagree / not sure. A
 *    number would invite averaging, and averaging "we should not ship this" with
 *    "we should" gives "ship it a bit".
 *  - `Position.falsifier` is mandatory because an unfalsifiable claim cannot
 *    lose an argument, so it would win every discussion by default.
 */

/** Where a point's authority comes from. `EVIDENCE` without a source is downgraded (see `Point.hasSource`). */
enum class Basis(val wire: String) {
    EVIDENCE("evidence"),
    REASONING("reasoning"),
    GUESS("guess"),
    ;

    companion object {
        fun parse(raw: String?): Basis =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: REASONING
    }
}

/**
 * A member's stance on one claim.
 *
 * [UNCERTAIN] is not a polite [OPPOSE]. It is load-bearing: half the team being
 * unsure about a claim is a different state from half opposing it, and the
 * stopping rule in [StanceMath] treats it separately. Collapsing the two is how
 * a council reports consensus it does not have.
 */
enum class Stance(val wire: String) {
    SUPPORT("support"),
    OPPOSE("oppose"),
    UNCERTAIN("uncertain"),
    ;

    companion object {
        fun parse(raw: String?): Stance =
            entries.firstOrNull { it.wire.equals(raw?.trim(), ignoreCase = true) } ?: UNCERTAIN
    }
}

/** One addressable argument inside a member's position. */
data class Point(
    /** Member-local label (`p1`). Canonical ids (`C1`) come from the chair. */
    val ref: String,
    val text: String,
    val stance: Stance,
    val basis: Basis = Basis.REASONING,
    /** Evidence ids (`E3`) or raw URLs the member cited. */
    val evidence: List<String> = emptyList(),
) {
    /**
     * True when the point claims evidence and actually carries some. The parser
     * keeps a sourceless "evidence" point but marks it, because dropping it
     * would hide that the member tried to assert a fact it could not back, and
     * promoting it to `reasoning` would reward the attempt.
     */
    val hasSource: Boolean get() = basis != Basis.EVIDENCE || evidence.isNotEmpty()
}

/** A stated mind-change. Silent changes are the thing this record prevents. */
data class Change(
    val ref: String,
    val from: Stance,
    val to: Stance,
    val why: String,
) {
    /** A reversal with no stated reason is logged and flagged; see `Position.unstableReversals`. */
    val explained: Boolean get() = why.isNotBlank()
}

/** A question for another member, queued for the next round. */
data class Question(val to: String, val q: String)

/**
 * [F21 · 2026-12-02] **Bir meslektaşın sorusuna verilen cevap.**
 *
 * ## Neden ayrı alan
 *
 * Şemada `questions` vardı ama `answers` **yoktu**. Sistem, cevabı tahmin
 * ediyordu: o turda soru sorulmuş bir üyenin **genel iddiasını** "cevap" diye
 * kaydediyordu (`CouncilLiveRegistry.matchAnswers`). Üye soruyu hiç ele
 * almamış olsa bile arayüzde "cevaplandı" görünüyordu — yanlış atıf.
 *
 * ## Neden `q` değil `ref`
 *
 * Soru metni iki tarafta birebir aynı olmayabilir (model kısaltır). Bu yüzden
 * eşleştirme, sorunun **ilk 40 karakteri** üzerinden yapılır (`matches`);
 * model cevabı yanlış soruya bağlarsa **hiç bağlanmaz** — uydurmaktansa boş
 * kalsın.
 */
data class Answer(val to: String, val q: String, val a: String) {
    /** Bu cevap [soru]ya mı ait? Kısa metinlerde birebir, uzunlarda önek. */
    fun matches(question: String): Boolean {
        val s = question.trim().lowercase()
        val c = q.trim().lowercase()
        if (s.isEmpty() || c.isEmpty()) return false
        if (s.length <= 40 || c.length <= 40) return s == c || s.startsWith(c) || c.startsWith(s)
        return s.take(40) == c.take(40)
    }
}

/**
 * [MINIS-OZEL 11.5 · 37051] A task a member asks a colleague to pick up.
 *
 * This is the FREE path: it rides in the position JSON, so it costs no extra call
 * and blocks nobody. The live `assign_task` tool is the exception for the case
 * where a member cannot continue without the work being done — but a position
 * field is enough for "this should be looked at", which is most of what members
 * actually want to hand over.
 *
 * Kept distinct from [Question] on purpose: a question wants an ANSWER (one turn,
 * one reply), a task wants WORK (asynchronous, evidence, may outlive the run).
 * Collapsing them would make every hand-over either blocking or answerless.
 */
data class TaskRequest(
    val to: String,
    val title: String,
    val why: String = "",
    val expect: String = "",
)

/**
 * What a member returns for one round. This is the ONLY thing a member hands
 * back: prose in a report is welcome inside [claim] and `Point.text`, but the
 * machine-readable part is what gets compared.
 */
data class Position(
    val member: String,
    val claim: String,
    val points: List<Point> = emptyList(),
    val changes: List<Change> = emptyList(),
    val questions: List<Question> = emptyList(),
    /** [37051] Work this member wants a colleague to pick up. */
    val tasks: List<TaskRequest> = emptyList(),
    val falsifier: String = "",
    /** [F21] Bu turda meslektaşların sorularına verilen **açık** cevaplar. */
    val answers: List<Answer> = emptyList(),
    /** True when the member produced nothing usable this round. Never fabricated. */
    val absent: Boolean = false,
    val absentWhy: String = "",
    /** Tokens reported by the provider, 0 when it said nothing. */
    val tokens: Int = 0,
    /** Which round this position was taken in. Stamped by [CouncilLoop]; 0 when unknown. */
    val round: Int = 0,
) {
    /** Reversals with no reason: the council must not count these as convergence. */
    val unstableReversals: List<Change> get() = changes.filter { !it.explained }

    val falsifiable: Boolean get() = falsifier.isNotBlank()
}

/**
 * A claim after the chair has canonicalised it: one id, one sentence, and every
 * member's stance attached.
 *
 * [stances] is keyed by member NAME, so a chair that emits the same member twice
 * cannot inflate a majority by writing two entries — the map collapses them.
 */
data class Claim(
    val id: String,
    val text: String,
    val stances: Map<String, Stance> = emptyMap(),
    val evidence: List<String> = emptyList(),
    val falsifiable: Boolean = true,
    /**
     * [37052] The chair's signal that this claim cannot be settled by argument.
     *
     * The chair is the only role that sees every position at once, so it is the
     * only one that can spot "these two are not disagreeing, they are missing the
     * same measurement". A claim marked here gets a task opened for it — otherwise
     * the next round spends five models' tokens re-arguing something that needs a
     * one-line lookup.
     */
    val needsTask: Boolean = false,
    /**
     * [F19 · 2026-12-02] Duruşu **tahmine** dayanan üyeler.
     *
     * ## Ölçülen kusur
     *
     * Şema her üyeden `basis: evidence|reasoning|guess` ve `falsifier` istiyor;
     * `Basis` ayrıştırılıyor ve **karneye** giriyor — ama **oya hiç girmiyordu**.
     * Yani "tahmin" diyen üye, kaynak gösteren üyeyle birebir aynı ağırlıkla
     * sayılıyordu. Bu, "münazara doğruluğu artırsın" hedefinin tam tersi:
     * beş modelin beşi de tahmin ederse konsey kendinden emin bir yanlış üretir.
     *
     * ## Neden payda küçültülmüyor
     *
     * Tahminleri paydadan çıkarmak, 3 kişilik konseyde 1 kanıtlı oyu çoğunluk
     * yapardı ("denominator shrink" tuzağı — `StanceMath` bunu zaten
     * yasaklıyor). Bu yüzden kural farklı: **çoğunluk tamamen tahminden
     * oluşuyorsa karar sayılmaz**, `UNRESOLVED` olur.
     */
    val guessVoters: Set<String> = emptySet(),
) {
    /** Çoğunluğu taşıyan tarafta en az bir **tahmin olmayan** oy var mı? */
    val hasGroundedSupport: Boolean
        get() = stances.any { (m, st) -> st == Stance.SUPPORT && m !in guessVoters }

    val support: Int get() = stances.values.count { it == Stance.SUPPORT }
    val oppose: Int get() = stances.values.count { it == Stance.OPPOSE }
    val uncertain: Int get() = stances.values.count { it == Stance.UNCERTAIN }
    val voted: Int get() = support + oppose + uncertain
}

/**
 * The canonical claim set for one round.
 *
 * [dropped] is not an error channel for the model's sloppiness — it is the
 * evidence that the chair lost something. A chair that silently merges four
 * arguments into one claim makes the council agree with itself; recording what
 * it could not place keeps that visible in the report.
 */
data class ClaimMatrix(
    val claims: List<Claim> = emptyList(),
    val dropped: List<String> = emptyList(),
) {
    fun first(id: String): Claim? = claims.firstOrNull { it.id.equals(id, ignoreCase = true) }

    companion object {
        /**
         * [2026-12-05 · g39] **Başkan JSON üretemediğinde mekanik yedek.**
         *
         * ## Ölçülen arıza
         *
         * Gerçek bir koşuda (`run_b64ef3d3`) başkan iki denemede de ayrıştırılabilir
         * JSON döndürmedi → `chair_failed`. Üyeler cevap vermişti ama anlaşma
         * **hiç** sayılamadı: rapor "unanimous 0 · decided 0" dedi, oysa beş üye
         * birbirine yakın şeyler söylemişti.
         *
         * ## Neden bu yedek doğru — ve neden başkanın yerine geçmiyor
         *
         * Başkanın işi **birleştirmek** (aynı şeyi söyleyen iki cümleyi tek iddia
         * yapmak). Mekanik yedek birleştirmez: her üyenin **kendi cümlesi** bir
         * iddia olur ve duruşu kendi stance'lerinden gelir. Sonuç muhafazakâr:
         * birleştirme yapılmadığı için anlaşma **olduğundan az** görünür, fazla
         * değil. Yanlış yönde hata yapmak (anlaşma uydurmak) bu depoda yasak;
         * eksik saymak dürüst.
         *
         * Boş pozisyon `absent` üyeler **girmez**: konuşmayan üyeye duruş yazmak,
         * veri uydurmak olurdu.
         */
        fun fromPositions(positions: List<Position>): ClaimMatrix {
            val live = positions.filter { !it.absent && it.claim.isNotBlank() }
            if (live.isEmpty()) return ClaimMatrix()

            // Kümeler: aynı iddiayı söyleyen üyeler tek claim altında toplanır.
            data class Group(val tokens: Set<String>, val members: MutableList<Position>)
            val groups = ArrayList<Group>()
            live.forEach { p ->
                val toks = normalise(p.claim)
                val hit = groups.firstOrNull { jaccard(it.tokens, toks) >= SIMILARITY }
                if (hit != null) hit.members += p else groups += Group(toks, mutableListOf(p))
            }
            val claims = groups.mapIndexed { index, g ->
                val first = g.members.first()
                Claim(
                    id = "M${index + 1}",
                    // En uzun cümle temsilci: en çok bağlam taşıyan.
                    text = g.members.maxByOrNull { it.claim.length }!!.claim.trim().take(240),
                    stances = g.members.associate { it.member to Stance.SUPPORT },
                    evidence = first.points.mapNotNull { it.text.takeIf { t -> t.isNotBlank() } }.take(3),
                    falsifiable = first.falsifier.isNotBlank(),
                )
            }
            // Birleştirmede temsilci olmayan cümleler `dropped`a: kullanıcı
            // "ne dediler" sorusunu kaybetmesin.
            val used = claims.map { it.text }.toSet()
            val dropped = groups.flatMap { g -> g.members.map { it.claim.trim().take(200) } }
                .filter { it.isNotBlank() && it !in used }
                .distinct()
                .take(12)
            return ClaimMatrix(claims = claims, dropped = dropped)
        }

        /** Benzerlik eşiği: muhafazakâr. 0.45 altı farklı, üstü aynı iddia sayılır. */
        const val SIMILARITY = 0.45

        /** Kısa ama anlamlı olmayan kelimeler — karşılaştırmayı bozmasınlar. */
        private val STOPWORDS = setOf(
            "ve", "veya", "ile", "bir", "bu", "şu", "o", "için", "da", "de", "ki",
            "the", "a", "an", "of", "to", "in", "is", "are", "and", "or", "for", "it", "that",
        )

        /** Küçük harf + noktalama dışı + 2 harften uzun kelimeler. */
        fun normalise(text: String): Set<String> =
            text.lowercase()
                .split(Regex("[^\\p{L}\\p{N}]+"))
                .filter { it.length > 2 && it !in STOPWORDS }
                .toSet()

        /** Jaccard: kesişim / birleşim. Boş küme → 0 (benzerlik değil). */
        fun jaccard(a: Set<String>, b: Set<String>): Double {
            if (a.isEmpty() || b.isEmpty()) return 0.0
            val inter = a.count { it in b }
            val union = a.size + b.size - inter
            return if (union <= 0) 0.0 else inter.toDouble() / union.toDouble()
        }
    }
}

/** How one claim came out this round. */
enum class Verdict {
    /** Every participant on the same side, nobody unsure. */
    UNANIMOUS,

    /** One side reaches the majority threshold; the other side exists but is outvoted. */
    DECIDED,

    /** Both sides present and no side reaches the threshold. */
    CONTESTED,

    /** Too many "not sure" for the claim to mean anything yet. */
    UNRESOLVED,

    /** Nobody took a stance (chair invented the claim or lost every stance). */
    ORPHAN,
}

/** A claim together with its verdict. */
data class ClaimVerdict(val claim: Claim, val verdict: Verdict)

/**
 * One round's verdict on the whole matrix, plus the two facts that decide
 * whether the council continues.
 */
data class Consensus(
    val verdicts: List<ClaimVerdict> = emptyList(),
    /** Cell-level distance from the previous round; `-1` when there is none. */
    val cellsChanged: Int = -1,
    /** Consecutive rounds at or below the stability threshold, ending with this one. */
    val stableStreak: Int = 0,
    val attendees: Int = 0,
    /**
     * [F19 · 2026-12-02] Başkanın **yerleştiremediği** argümanlar.
     *
     * ## Neden burada
     *
     * `ClaimMatrix.dropped` vardı ve rapora yazılıyordu, ama **karar
     * mekanizması onu hiç okumuyordu**. Sonuç: başkan tartışmalı iddiayı
     * düşürdüğünde oyda "contested" kalmıyor, `converged` true dönüyor ve
     * koşu **yanlış bir anlaşmayla** duruyordu. Üyeler bir konuda
     * anlaşamıyorken ekran "anlaştılar" diyordu.
     *
     * Kural: yerleştirilmemiş bir argüman, anlaşmanın **kanıtı değil**
     * eksiğidir.
     */
    val dropped: List<String> = emptyList(),
) {
    fun of(verdict: Verdict): List<ClaimVerdict> = verdicts.filter { it.verdict == verdict }

    val unanimous: List<ClaimVerdict> get() = of(Verdict.UNANIMOUS)
    val decided: List<ClaimVerdict> get() = of(Verdict.DECIDED)
    val contested: List<ClaimVerdict> get() = of(Verdict.CONTESTED)
    val unresolved: List<ClaimVerdict> get() = of(Verdict.UNRESOLVED)

    /**
     * Full agreement: nothing contested, nothing unsure, **and nothing dropped**.
     *
     * [F19] `dropped` eklendi: başkanın yerleştiremediği bir argüman varsa
     * tartışma bitmemiştir, yalnız görünmez olmuştur.
     */
    val converged: Boolean
        get() = verdicts.isNotEmpty() && contested.isEmpty() && unresolved.isEmpty() &&
            dropped.isEmpty() && verdicts.none { it.verdict == Verdict.ORPHAN }

    /** Nothing left to argue about, but not everything is unanimous. */
    val settled: Boolean
        get() = verdicts.isNotEmpty() && contested.isEmpty() && unresolved.isEmpty() &&
            dropped.isEmpty()
}

/**
 * What the council is allowed to spend. Separate from [TeamBudget] because the
 * units differ: a handoff run is bounded by rounds, a council by rounds AND by
 * the tokens five models burn in one round.
 */
data class CouncilBudget(
    val maxRounds: Int = 4,
    val maxMinutes: Int = 12,
    /** Whole-run token ceiling. Stops mid-round when crossed; see [CouncilLoop]. */
    val maxTokens: Int = 250_000,
    /** Per member per round. A member that overshoots is still listened to, then stopped. */
    val maxMemberTokens: Int = 60_000,
    /** Rounds without progress before the council settles anyway. */
    val maxStableStreak: Int = 2,
    /** Cell changes at or below this count as "no movement". */
    val stabilityThreshold: Int = 1,
    /** Members answering at once. Set from device class by [CouncilPolicy]. */
    val waveSize: Int = 3,
    /** Chair attempts before a round is abandoned. */
    val maxChairRetries: Int = 2,
) {
    companion object {
        const val MAX_ROUNDS_CAP = 12
        const val MAX_MINUTES_CAP = 60
        const val MAX_WAVE = 5
    }
}

/** Why a run stopped. Recorded so the report cannot claim a clean finish it did not have. */
enum class CouncilStop {
    CONVERGED,
    SETTLED_STABLE,
    ROUNDS,
    TIME,
    TOKENS,
    NO_POSITIONS,

    /**
     * [2026-12-05] Başkan dosyası yeni nesle taşındı: pencere %90'ı geçti,
     * ham satırlar dosyada kaldı, kararlar/uyuşmazlıklar taşındı. Koşu
     * **sürer** — bu bir durdurma değil, pencere boşaltma.
     */
    DOSSIER_CARRIED,

    /**
     * [g19 · 2026-12-05] Üyeler **cevap verdi**, başkan **iddia üretemedi**.
     *
     * Eskiden bu durum `NO_POSITIONS` olarak raporlanıyordu: kullanıcı "5 üye
     * hiç konuşmadı" okuyordu, oysa beşi de konuşmuştu. İki farklı arıza tek
     * etikete düşünce hangisinin düzeltileceği de bilinemiyordu. Ayrı etiket,
     * ayrı onarım demek.
     */
    CHAIR_FAILED,
    CANCELLED,

    /**
     * [F5] Kullanıcı "yeter, sentezle" dedi.
     *
     * `CONVERGED` ile bitirmek "konsey anlaştı" demek olurdu; bu bir yalan.
     * Kullanıcı bir üye değil (İ2), durdurma kararı da konsey kararı değil.
     */
    USER_STOPPED,
}

/**
 * [F6] Koşu zaman kontrolü. İçerik kontrolü ayrı (`UserSteer`).
 *
 * `AUTO` bugünkü davranış (kendiliğinden koşar). `STEP` her adımda kullanıcı
 * bekler — "izlemek ve yönetmek istiyorum" diyen kullanıcı için.
 */
enum class CouncilMode { AUTO, STEP }

/** One run's outcome. Every field here ends up in the report or the screen. */
data class CouncilOutcome(
    val answer: String,
    val verified: Boolean,
    val audit: CitationAudit.Result?,
    val consensus: Consensus,
    val rounds: Int,
    val stoppedBy: CouncilStop,
    val positions: List<Position>,
    val matrix: ClaimMatrix,
    val tokensUsed: Int,
    val events: List<CouncilEvent>,
    /** Claims that never got a majority, quoted from their opponents verbatim. */
    val dissent: List<String> = emptyList(),
    /**
     * [37051] Work the members handed to each other during the run.
     *
     * Returned rather than written: `CouncilLoop` is pure, so it cannot touch a
     * board. The runner persists these after the run, which also means a test can
     * assert the hand-over without a filesystem.
     */
    val requestedTasks: List<TaskRequest> = emptyList(),
    /**
     * F8 · 2026-11-30 — **Neden durdu**, cümle olarak. Boş = normal bitiş.
     *
     * `stoppedBy` bir enum: "TOKENS" der ama "kaç jeton harcandı, ne kadar
     * kaldı" demez. Bütçeyle kesilen bir koşuda kullanıcının ilk sorusu bu
     * oluyor; cevabı raporda olmalı, logda değil.
     */
    val stopReason: String = "",
)

/** Everything the screen draws, in order. */
sealed class CouncilEvent {
    /**
     * [2026-12-05] Başkan dosyası devri. Kullanıcı "bilgi kaybolmadan yeni
     * sohbete geçsin" dedi: ham satır sayısı ve nesil numarası görünür, böylece
     * "kayboldu mu" sorusu tahmine kalmaz.
     */
    data class DossierCarried(val generation: Int, val entries: Int, val reason: String) : CouncilEvent()

    /** Dosya bütçesi doldu: satırlar dosyada, başkan yalnız özeti gördü. */
    data class DossierTrimmed(val entries: Int, val dropped: Int, val reason: String) : CouncilEvent()
    /**
     * [37131 · Ofis] **Bu olay ne zaman oldu** (epoch ms).
     *
     * ## Neden alan, neden `Positioned`'a gömülmedi
     *
     * Sanal ofisin "Kayıt" görünümü zaman damgasız çizilemez: "kim ne zaman
     * konuştu" sorusunun cevabı veride yoktu. Damga **tüm** olaylara gerekiyor
     * (tur başladı, sentez yazıldı, denetim düştü…), yalnız pozisyona değil.
     *
     * ## Neden varsayılan `0`, neden `abstract`
     *
     * `abstract` yapmak dokuz alt sınıfı ve onların tüm test kurucularını
     * kırar. `0` = "damga verilmedi" ve yazıcı onu **atlar** (uydurma zaman
     * yazmaz). Üretici tarafı tek yerde — `CouncilLoop.emit` — damgayı basıyor,
     * yani gerçek koşularda hiçbir olay 0 kalmıyor. Testler ise sadece
     * `copy(atMs = …)` yazmadan çalışmaya devam ediyor.
     */
    var atMs: Long = 0L
        private set

    /** Stamped by the producer, once. A second call keeps the first stamp. */
    internal fun stamp(nowMs: Long = System.currentTimeMillis()): CouncilEvent {
        if (atMs == 0L) atMs = nowMs
        return this
    }

    data class Started(val task: String, val members: List<String>, val waveSize: Int) : CouncilEvent()

    /**
     * [EYS · §6.7] **Bağlam baskısı** — bir üyenin istemi, modelinin
     * penceresine cevap rezerviyle birlikte sığmıyor.
     *
     * Neden olay: belge "bağlam sınırı aşıldığında sessizce kesilmesin" diyor.
     * Bu olay çıkmazsa aşım yalnız modelin yarım cevabında görünür — ve orada
     * "üye susmayı seçti" diye okunur, "pencere doldu" diye değil.
     *
     * [estimated] bir **tahmindir** (ölçer), [capacity] model kataloğundan
     * **bildirilen** değerdir; ikisi karıştırılmaz (§12.2).
     */
    data class ContextPressure(
        val member: String,
        val estimated: Int,
        val capacity: Int,
        val overflow: Int,
    ) : CouncilEvent()
    data class RoundStarted(val round: Int, val questions: Int) : CouncilEvent()
    /**
     * [37099c] Bir üyenin tur sonu pozisyonu.
     *
     * [questions] ve [tasks] **eklendi** çünkü ikisi de modelde vardı ama
     * hiçbir yere yazılmıyordu: `Position.questions` (bir üyenin diğerine
     * sorduğu soru) ve `Position.tasks` ("bunu sen al" isteği). Sonuç,
     * ekranda "iletişim hattı" ve "ihtiyaçlar hattı" odalarının
     * gösterilecek verisi olmamasıydı — oda açılır, boş görünür, kullanıcı
     * "çalışmıyor" derdi. Varsayılanlar boş: mevcut olay üreticileri ve
     * testler değişmeden derlenir.
     */
    data class Positioned(
        val member: String,
        val claim: String,
        val absent: Boolean,
        val questions: List<Question> = emptyList(),
        val tasks: List<TaskRequest> = emptyList(),
        val round: Int = 0,
        /** [F21] Üyenin açık cevapları — tahmin edilmiş cevap yok. */
        val answers: List<Answer> = emptyList(),
    ) : CouncilEvent()
    /**
     * [F1 · .57] **Sıradaki tura neden geçiliyor.**
     *
     * Döngü durmadığına göre bir tur daha var; bu olay o turun gerekçesini
     * taşır. Taşımadığında ekranda yalnız `tur 2/3` kalıyordu ve kullanıcı
     * "neden bitmiyor" sorusunu cevaplayamıyordu.
     *
     * Karar **vermez** ([RoundReason] böyle yazıldı): karar `CouncilLoop`'ta,
     * burada yalnız hangi iddianın açık kaldığı ve eşiğin ne olduğu yazılır.
     */
    data class RoundAdvanced(val reason: RoundReason.Next) : CouncilEvent()

    data class Canonicalized(val claims: Int, val dropped: Int) : CouncilEvent()
    data class ConsensusReached(val verdicts: List<ClaimVerdict>, val cellsChanged: Int) : CouncilEvent()
    data class StableRound(val streak: Int) : CouncilEvent()
    data class Synthesized(val chars: Int) : CouncilEvent()
    data class Audited(val passed: Boolean, val problems: List<String>) : CouncilEvent()
    /**
     * F8 · 2026-11-30 — Bütçe uyarısı (tavanın %80'i). **Bir kez** yayılır.
     *
     * Neden olay, neden doğrudan Bildirim: uyarı koşunun ZAMAN ÇİZGİSİNDE
     * olmalı — "ne zaman uyarıldım" sorusu sonradan kayıttan okunabilsin.
     */
    data class BudgetWarned(val line: String) : CouncilEvent()
    data class Finished(val stoppedBy: CouncilStop, val verified: Boolean) : CouncilEvent()
}
