package com.openminis.app.agent.team

/**
 * [2026-12-06 · g77] **Konsey sohbet odası (heyet).**
 *
 * ## Kullanıcının tarifi
 *
 * *"Konsey (heyet) sohbet odası olacak"* · *"üyeler canlı konuşur, müdahale
 * edilebilir"* · *"görev verince onları denetleyebilmelisin"*.
 *
 * ## Bugün ne var, ne yok
 *
 * Var: `CouncilLiveRegistry` (faz, pozisyon, araç, tur nedeni) ve
 * `CouncilTimeline`. İkisi de **olay akışı** — tek yönlü, kimseye cevap
 * verilemez. Oda ise **karşılıklı**: kullanıcı yazar, bir üye cevap verir,
 * başka üye itiraz eder.
 *
 * ## Neden ayrı bir model gerekiyor
 *
 * Bir olay akışına "kullanıcı mesajı" eklemek onu bozar: olayların sırası
 * koşunun kendi mantığına bağlı (faz → tur → pozisyon), mesajın sırası ise
 * **zamana**. İki sıra tek listede karışırsa "hangi cevap hangi soruya" sorusu
 * cevapsız kalır. Bu yüzden oda, mesajları **kendi zaman çizgisi** ve
 * **kime hitap** bilgisiyle tutar.
 *
 * ## Müdahale kuralları (hepsi ölçülebilir)
 *
 *  - Kullanıcı **herkese** ya da **tek üyeye** yazabilir (`to = null` = herkes).
 *  - Bir üyeye yazılan mesaj, o üyenin **sıradaki** cevabına eklenir; koşu
 *    durdurulmaz (durursa 20 dakikalık iş çöpe gider).
 *  - Üye cevabı **kendi adıyla** işaretlenir; adsız mesaj yok — kimin ne dediği
 *    raporun temeli (`TeamReport`).
 *  - Oda **sınırlı**: son N mesaj tutulur, eskiler özet satırına düşer. Sınırsız
 *    oda, bağlamı sessizce şişirir.
 */
class CouncilRoom(
    /** Odada konuşan üyelerin adları. */
    private val members: List<String>,
    /** Tutulacak en fazla mesaj; aşılan en eski düşer ve sayılır. */
    private val capacity: Int = 200,
) {

    enum class Speaker { USER, MEMBER, SYSTEM }

    data class Message(
        val seq: Int,
        val atMs: Long,
        val speaker: Speaker,
        /** Üye adı; USER/SYSTEM için null. */
        val author: String? = null,
        /** null = herkese. */
        val to: String? = null,
        val text: String,
        /** Bu mesaj bir koşu turuna mı bağlı (tur numarası), yoksa sohbet mi. */
        val round: Int? = null,
    ) {

        /** Kullanıcı mesajı mı. */
        val fromUser: Boolean get() = speaker == Speaker.USER

        /** Bu mesaj [name] üyesini hedefliyor mu (herkese yazılan da sayılır). */
        fun targets(name: String): Boolean = to == null || to.equals(name, ignoreCase = true)
    }

    sealed class Refusal {
        data class UnknownMember(val name: String, val known: List<String>) : Refusal()
        data object Blank : Refusal()

        fun message(): String = when (this) {
            is UnknownMember -> "'$name' odada yok. Üyeler: ${known.joinToString(", ")}"
            Blank -> "mesaj boş — yazılacak bir şey yok"
        }
    }

    private val log = ArrayList<Message>()
    private var nextSeq = 1
    private var dropped = 0

    fun messages(): List<Message> = log.toList()

    /** Kapasite nedeniyle düşen mesaj sayısı — sessiz kayıp olmasın. */
    fun droppedCount(): Int = dropped

    // ── Yazma ───────────────────────────────────────────────────────────────

    fun userSays(text: String, to: String? = null, atMs: Long = 0L): Refusal? {
        if (text.isBlank()) return Refusal.Blank
        if (to != null && members.none { it.equals(to, ignoreCase = true) }) {
            return Refusal.UnknownMember(to, members)
        }
        push(
            Message(
                seq = nextSeq,
                atMs = atMs,
                speaker = Speaker.USER,
                to = to,
                text = text.trim(),
            ),
        )
        return null
    }

    fun memberSays(name: String, text: String, round: Int? = null, atMs: Long = 0L): Refusal? {
        if (text.isBlank()) return Refusal.Blank
        if (members.none { it.equals(name, ignoreCase = true) }) {
            return Refusal.UnknownMember(name, members)
        }
        push(
            Message(
                seq = nextSeq,
                atMs = atMs,
                speaker = Speaker.MEMBER,
                author = members.first { it.equals(name, ignoreCase = true) },
                text = text.trim(),
                round = round,
            ),
        )
        return null
    }

    fun systemSays(text: String, atMs: Long = 0L) {
        push(Message(nextSeq, atMs, Speaker.SYSTEM, text = text.trim()))
    }

    private fun push(m: Message) {
        log += m
        nextSeq = m.seq + 1
        while (log.size > capacity) {
            log.removeAt(0)
            dropped++
        }
    }

    // ── Okuma ───────────────────────────────────────────────────────────────

    /** [name] üyesinin henüz cevaplamadığı kullanıcı mesajları (sıradaki turda görür). */
    fun pendingFor(name: String): List<Message> {
        val answeredSeq = log
            .filter { it.speaker == Speaker.MEMBER && it.author.equals(name, ignoreCase = true) }
            .maxOfOrNull { it.seq } ?: 0
        return log.filter { it.fromUser && it.seq > answeredSeq && it.targets(name) }
    }

    /** Cevaplanmayan kullanıcı mesajı sayısı — üye bazında. */
    fun pendingCounts(): Map<String, Int> = members.associateWith { pendingFor(it).size }

    /** Belirli bir tura ait mesajlar (canlı odada tur şeridi). */
    fun roundMessages(round: Int): List<Message> = log.filter { it.round == round }

    /**
     * Üyenin son cevabı — denetim için.
     *
     * Kullanıcının istediği "cevap verenleri algılayıp kontrol etme": bu metot
     * son cevabı verir, [RoundLedger] ise **zamanını** verir. İkisi birlikte
     * "kim konuştu, ne zaman" sorusunu cevaplar.
     */
    fun lastAnswerOf(name: String): Message? =
        log.lastOrNull { it.speaker == Speaker.MEMBER && it.author.equals(name, ignoreCase = true) }

    /** Oda özeti: kim kaç kez konuştu — raporun "kim ne yaptı" satırı. */
    fun speakCounts(): Map<String, Int> = members.associateWith { n ->
        log.count { it.speaker == Speaker.MEMBER && it.author.equals(n, ignoreCase = true) }
    }

    /**
     * Hiç konuşmamış üyeler.
     *
     * Boş dönerse kimse susturulmamış demektir. `MemberHealth.SILENT` ile
     * birlikte kullanılır: oda **konuşmayı**, sağlık **cevap gelmesini** ölçer;
     * ikisi ayrı şeydir (üye konuşup biçimi bozabilir).
     */
    fun silentMembers(): List<String> =
        members.filter { n -> log.none { it.speaker == Speaker.MEMBER && it.author.equals(n, true) } }

    // ── Canlı yayın metni ───────────────────────────────────────────────────

    /** Sohbet odası görünümü için tek satırlar. */
    fun transcript(limit: Int = 40): List<String> {
        val tail = log.takeLast(limit.coerceAtLeast(1))
        val out = ArrayList<String>(tail.size + 1)
        if (dropped > 0) out += "… $dropped eski mesaj düştü"
        tail.forEach { m ->
            val who = when (m.speaker) {
                Speaker.USER -> "Sen" + (m.to?.let { " → $it" } ?: "")
                Speaker.MEMBER -> m.author ?: "(adsız)"
                Speaker.SYSTEM -> "sistem"
            }
            val r = m.round?.let { " [tur $it]" } ?: ""
            out += "$who$r: ${m.text.replace("\n", " ")}"
        }
        return out
    }

    /**
     * Bir üyenin sıradaki istemine eklenecek oda bloğu.
     *
     * Neden yalnız o üyeye giden mesajlar: herkese yazılan "herkes daha kısa
     * yazsın" gibi bir talimat tüm istemlere girmeli, ama "Ayşe sen kaynak ver"
     * Mehmet'in istemine girmemeli — girseydi Mehmet kendi işini bırakıp
     * Ayşe'nin kuralına uyardı.
     */
    fun promptBlock(name: String, limit: Int = 8): String {
        val pending = pendingFor(name).takeLast(limit)
        if (pending.isEmpty()) return ""
        return buildString {
            append("KONSEY ODASI — sana gelen mesajlar:\n")
            pending.forEach { append("- ").append(it.text.replace("\n", " ")).append('\n') }
            append("Bu mesajları cevabında dikkate al.\n")
        }
    }
}
