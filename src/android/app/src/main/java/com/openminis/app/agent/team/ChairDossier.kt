package com.openminis.app.agent.team

/**
 * [2026-12-05] **Başkan dosyası** — ekip liderinin, üyelerin *her şeyini*
 * okumadan onları takip etmesini sağlayan defter.
 *
 * ## Kullanıcının sorusu
 *
 * "Ekip üyeleri çok; başkan hepsinin bilgisini okursa kendi penceresi dolar.
 * Bunun için özel bir sistem kurmalıyız. Başkan üyelerin yazılarını, sonuçlarını,
 * işlemlerini okuyabilmeli; ama pencere dolunca otomatik yeni bir sohbete
 * geçebilmeli, bilgi kaybolmadan."
 *
 * ## Neden "özet" değil "defter"
 *
 * Özet, kaynağı yok eder: ikinci nesil özet birincinin yanlışını da unutur
 * (bu depoda bir kez yaşandı, `HandoffPlan` başlığına bak). Buradaki defter
 * **kayıt** tutar: her satır kime, hangi tura, hangi türe ait — ve **tam metin
 * diskte kalır**. Başkan özeti okur, gerekirse tam metne iner.
 *
 * ## Üç sınır, üç ayrı iş
 *
 * | Sınır | Ne yapar |
 * |---|---|
 * | [MAX_PER_MEMBER] | bir üyenin defterde en fazla kaç satırı olur (adil pay) |
 * | [MAX_PER_KIND] | aynı türden (ör. `finding`) kaç satır tutulur — tek konuşkan üye defteri kaplamasın |
 * | [MAX_ENTRIES] | toplam satır — pencere tavanı |
 *
 * Taşan satır **silinmez**: [droppedCount] artar ve render'da "n satır tam
 * metinde" yazar. Sessiz kırpma, "hiç söylememiş" gibi okunur; bu depoda
 * `digest` fonksiyonunun açık işaretiyle aynı kural.
 *
 * ## Devir (nesil)
 *
 * [carryOver] defterin kendisini **yeni bir nesle** taşır: kararlar, açık
 * uyuşmazlıklar ve üye durumları kalır; ham satırlar düşer. Nesil numarası
 * artar (`g1` → `g2`) — aynı dosyanın üzerine yazmak, geçmişi yeniden yazmak
 * olurdu.
 */
class ChairDossier(
    /** Defterin ait olduğu koşu/oturum. Nesil dosya adına girer. */
    val runKey: String,
) {

    enum class Kind(val wire: String) {
        /** Bir iddia/duruş — tartışmanın hammaddesi. */
        CLAIM("claim"),

        /** Ölçüm, dosya, komut çıktısı — kanıt. */
        FINDING("finding"),

        /** Yapılan işlem (araç çağrısı, dosya yazımı, derleme). */
        ACTION("action"),

        /** Üyenin sorduğu/başkasına devrettiği şey. */
        QUESTION("question"),

        /** Üyenin kendi durumu: "başladım", "bitti", "takıldım". */
        STATUS("status"),
    }

    data class Entry(
        val member: String,
        val kind: Kind,
        val text: String,
        val round: Int,
        /** Kanıt/atıf (dosya yolu, komut, kaynak). Boş olabilir. */
        val ref: String = "",
        val atMs: Long = 0L,
    )

    private val entries = ArrayList<Entry>()
    private var dropped = 0
    private var generation = 1

    /** Devirde taşınan, ham satırlardan bağımsız özet alanları. */
    private val decisions = ArrayList<String>()
    private val disputes = ArrayList<String>()

    val size: Int get() = entries.size
    val droppedCount: Int get() = dropped
    val generationNumber: Int get() = generation
    val all: List<Entry> get() = entries.toList()

    fun record(entry: Entry) {
        val text = entry.text.trim()
        if (text.isEmpty()) return
        // Aynı üyenin aynı turdaki aynı cümlesi ikinci kez yazılmaz: model
        // yeniden gönderdiğinde defter şişmesin.
        val duplicate = entries.any { it.member == entry.member && it.round == entry.round && it.text == text }
        if (duplicate) return
        val sameMember = entries.count { it.member == entry.member }
        // [2026-12-05] Tür tavanı **üye başına**. Global tutulduğunda testin
        // yakaladığı şey oluyordu: ilk iki üye 40 "claim" yazınca sonraki üç
        // üye defterde HİÇ görünmüyordu — sessiz sansür, en kötü tür.
        val sameKind = entries.count { it.member == entry.member && it.kind == entry.kind }
        if (sameMember >= MAX_PER_MEMBER || sameKind >= MAX_PER_KIND || entries.size >= MAX_ENTRIES) {
            dropped++
            return
        }
        entries += entry.copy(text = text.take(MAX_TEXT))
    }

    fun decide(text: String) {
        val t = text.trim()
        if (t.isNotEmpty() && decisions.size < MAX_DECISIONS) decisions += t.take(MAX_TEXT)
    }

    fun dispute(text: String) {
        val t = text.trim()
        if (t.isNotEmpty() && disputes.size < MAX_DECISIONS) disputes += t.take(MAX_TEXT)
    }

    /**
     * Başkana verilecek metin. [budgetChars] aşılırsa **en eski** satırlar
     * düşer (yeni bilgi eskisinden değerlidir) ve düşen sayısı yazılır.
     */
    fun render(budgetChars: Int = DEFAULT_BUDGET_CHARS): String {
        val head = StringBuilder()
        head.appendLine("DOSSIER $runKey · generation g$generation · ${entries.size} entries")
        if (decisions.isNotEmpty()) {
            head.appendLine("DECIDED:")
            decisions.forEach { head.appendLine("- $it") }
        }
        if (disputes.isNotEmpty()) {
            head.appendLine("OPEN DISPUTES:")
            disputes.forEach { head.appendLine("- $it") }
        }
        if (entries.isEmpty()) {
            head.appendLine("(no member entries yet)")
            return head.toString().trimEnd()
        }
        // Üye bazında gruplama: başkan "Ayşe ne yaptı" diye arar, "ne zaman
        // ne oldu" diye değil.
        val grouped = entries.groupBy { it.member }.toList().sortedByDescending { it.second.size }
        val body = StringBuilder()
        var used = head.length
        var omitted = 0
        var shown = 0
        outer@ for ((member, list) in grouped) {
            body.appendLine("• $member (${list.size})")
            for (e in list.takeLast(MAX_SHOWN_PER_MEMBER)) {
                val line = "   [${e.kind.wire} r${e.round}] ${e.text}" +
                    (if (e.ref.isNotBlank()) " (${e.ref})" else "")
                if (used + line.length + 1 > budgetChars) {
                    // Kalan satırlar (bu üye + sonraki üyeler) sayılır: "kaç
                    // satır gösterilmedi" sorusunun cevabı tahmin olmamalı.
                    omitted += entries.size - shown
                    break@outer
                }
                body.appendLine(line)
                used += line.length + 1
                shown++
            }
        }
        val tail = StringBuilder()
        val hidden = dropped + omitted
        if (hidden > 0) {
            tail.appendLine("(+$hidden entries kept in the full dossier file, not shown)")
        }
        return head.toString() + body.toString() + tail.toString().trimEnd()
    }

    /**
     * Yeni nesle geçiş. Dönen defter **aynı içeriğin özeti**: ham satırlar
     * gitmez, yerine "kim ne yaptı" tek satırlık durum kalır.
     *
     * Neden ham satır gitmiyor: neslin amacı pencereyi boşaltmak. Ham satırları
     * taşımak, devri hiç yapmamakla aynı şey olurdu.
     */
    fun carryOver(): ChairDossier {
        val next = ChairDossier(runKey)
        next.generation = generation + 1
        decisions.forEach { next.decide(it) }
        disputes.forEach { next.dispute(it) }
        entries.groupBy { it.member }.forEach { (member, list) ->
            val kinds = list.groupingBy { it.kind }.eachCount()
                .entries.sortedByDescending { it.value }
                .joinToString(", ") { "${it.key.wire}×${it.value}" }
            next.record(
                Entry(
                    member = member,
                    kind = Kind.STATUS,
                    text = "carried from g$generation: ${list.size} entries ($kinds)",
                    round = 0,
                ),
            )
        }
        return next
    }

    companion object {
        const val MAX_PER_MEMBER = 12
        const val MAX_PER_KIND = 40
        const val MAX_ENTRIES = 80
        const val MAX_SHOWN_PER_MEMBER = 6
        const val MAX_TEXT = 220
        const val MAX_DECISIONS = 12
        const val DEFAULT_BUDGET_CHARS = 6_000

        /**
         * Başkan için ayrılan jeton oranı — pencere bütçesinin **en fazla** bu
         * kadarı deftere gider. %20, cevabın ve istemin geri kalanının yerini
         * korur: defter her şeyi yutarsa başkan düşünemez.
         */
        const val BUDGET_FRACTION = 0.20

        /** Defterin karakter bütçesi. `usableInput` 0/negatifse varsayılan. */
        fun budgetChars(usableInputTokens: Int): Int {
            if (usableInputTokens <= 0) return DEFAULT_BUDGET_CHARS
            // 1 jeton ≈ 3.5 karakter (Türkçe + kod karışık metinde ölçülü alt sınır)
            return (usableInputTokens * BUDGET_FRACTION * 3.5).toInt().coerceAtLeast(1_500)
        }
    }
}

/**
 * [2026-12-05] **Pencere dolunca ne olacak** — başkanın devir kararı.
 *
 * Kullanıcının istediği "otomatik yeni sohbete geçiş" burada karara bağlanıyor.
 * Üç seçenek var ve üçü de **açıkça** raporlanır:
 *
 * | Karar | Ne olur |
 * |---|---|
 * | [Decision.KEEP] | yer var, devam |
 * | [Decision.COMPACT] | %70–%90: dosya defteri kısalt, ham metin dosyaya |
 * | [Decision.HANDOFF] | %90+: yeni nesil, sıfır ham satır, kararlar taşınır |
 * | [Decision.STOP] | devir hakkı bitti (`maxHandoffs`): dur, raporu yaz |
 *
 * `STOP` neden var: sonsuz devir, sonsuz koşu demektir. Üç devirden sonra hâlâ
 * bitmeyen iş, "daha çok pencere" sorunu değil **kapsam** sorunudur; durup
 * rapor yazmak dürüst olandır.
 */
object ChairContinuation {

    enum class Decision(val wire: String) {
        KEEP("keep"),
        COMPACT("compact"),
        HANDOFF("handoff"),
        STOP("stop"),
    }

    data class Verdict(val decision: Decision, val reason: String)

    val COMPACT_FRACTION = com.openminis.app.data.ContextThresholds.DOSSIER_COMPACT
    val HANDOFF_FRACTION = com.openminis.app.data.ContextThresholds.DOSSIER_HANDOFF

    /**
     * @param usedTokens başkanın o anki istem büyüklüğü
     * @param usableTokens gönderilebilir bütçe (pencere − cevap rezervi)
     * @param handoffsLeft kalan devir hakkı
     */
    fun decide(usedTokens: Int, usableTokens: Int?, handoffsLeft: Int): Verdict {
        if (usableTokens == null || usableTokens <= 0) {
            return Verdict(Decision.KEEP, "pencere bilinmiyor: engellemez, yüzde uydurulmaz")
        }
        if (usedTokens <= 0) return Verdict(Decision.KEEP, "ölçüm yok")
        val f = usedTokens.toDouble() / usableTokens.toDouble()
        return when {
            f < COMPACT_FRACTION -> Verdict(Decision.KEEP, "%%%.0f dolu".format(f * 100))
            f < HANDOFF_FRACTION -> Verdict(
                Decision.COMPACT,
                "%%%.0f dolu: defter kısalır, ham metin dosyada kalır".format(f * 100),
            )
            handoffsLeft > 0 -> Verdict(
                Decision.HANDOFF,
                "%%%.0f dolu: yeni nesil açılır (kalan hak %d)".format(f * 100, handoffsLeft),
            )
            else -> Verdict(
                Decision.STOP,
                "%%%.0f dolu ve devir hakkı bitti: koşu raporlanır, iş bölünmeli".format(f * 100),
            )
        }
    }
}
