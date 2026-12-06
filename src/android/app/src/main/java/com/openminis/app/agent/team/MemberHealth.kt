package com.openminis.app.agent.team

/**
 * [2026-12-06 · g76] **Üye sağlığı — çalışmayan üyeyi anında fark et, modeli değiştir.**
 *
 * ## Kullanıcının tarifi
 *
 * *"Çalışmayan ekip üyelerini anında fark etme, modeli değiştirebilme olmalı."*
 *
 * ## Neden "anında" önemli
 *
 * Ölçülen koşu (`run_a66f2f32`): 5 üyeden biri iki turda da boş döndü, koşu
 * süresinin **~%40'ı** onu beklemekle geçti. Karar koşu **sonunda** verilince
 * maliyet ödenmiş oluyor. Teşhis tur içinde verilmeli.
 *
 * ## Karar kuralı — üç ayrı arıza, üç ayrı eylem
 *
 * Tek bir "sağlıksız" bayrağı yanıltıcı: hasta üyeye model değiştirmek, modeli
 * sağlam ama cevabı bozuk üyede hiçbir şey düzeltmez. Bu yüzden:
 *
 *  - **SESSİZ** (hiç cevap yok) → model değiştir (en olası neden: sağlayıcı/model).
 *  - **BOZUK** (cevap var, ayrıştırılamıyor) → model değiştirme; biçim kuralı
 *    düzelt ([MemberSpec.format]). Modeli değiştirmek sorunu gizler.
 *  - **YAVAŞ** (geldi ama geç) → model değiştirme; sıralamayı değiştir
 *    (`ProviderConcurrency`/tur başlatma).
 *
 * ## Neden skor eşiği değil, olay sayısı
 *
 * Skor (kanıt oranı, destek sayısı) **yargı** taşır ve gürültülüdür. Sağlık
 * kararı ise olay sayar: "üst üste kaç turda cevap gelmedi". Sayılan şey
 * tartışılmaz; yorumlanan şey tartışılır.
 */
object MemberHealth {

    /** Üst üste bu kadar tur cevapsız kalan üye "ölü" sayılır. */
    const val DEAD_STREAK = 2

    /** Bir turda bu süreyi aşan üye "yavaş" sayılır (ms). */
    const val SLOW_MS = 60_000L

    data class Signal(
        val member: String,
        /** Bu turda cevap geldi mi. */
        val answered: Boolean,
        /** Üst üste cevapsız tur sayısı (bu tur dahil). */
        val absentStreak: Int = if (answered) 0 else 1,
        /** Cevap geldi ama ayrıştırılamadı. */
        val unparseable: Boolean = false,
        /** Cevabın gelme süresi (ms); bilinmiyorsa null. */
        val latencyMs: Long? = null,
        /** Bu üye için kullanılan model. */
        val modelId: String? = null,
        val providerInstanceId: String? = null,
    )

    enum class Condition {
        /** Her şey yolunda. */
        HEALTHY,

        /** Hiç cevap yok — model/kimlik değiştirilmeli. */
        SILENT,

        /** Cevap var ama biçim bozuk — kural düzeltilmeli. */
        MALFORMED,

        /** Cevap geldi ama yavaş — sıralama değiştirilmeli. */
        SLOW,
    }

    data class Diagnosis(
        val member: String,
        val condition: Condition,
        /** Kullanıcıya gösterilecek tek cümle — sayıyla. */
        val reason: String,
        /** Yapılacak iş; HEALTHY ise null. */
        val action: Action?,
    )

    sealed class Action {
        /** Modeli değiştir. [toModelId] null ise "kullanıcı seçsin" demektir. */
        data class SwitchModel(val toModelId: String?, val toProviderId: String?) : Action()

        /** Biçim kuralı düzelt (model değişmez). */
        data object FixFormat : Action()

        /** Tur başlatma sırasını değiştir (önden başlat). */
        data object Reorder : Action()
    }

    /**
     * Tek üyeyi teşhis eder.
     *
     * @param fallbackModels değiştirme sırasında denenecek modeller (öncelik sırası)
     */
    fun diagnose(signal: Signal, fallbackModels: List<Pair<String, String>> = emptyList()): Diagnosis {
        // 1) Sessiz — en ağır arıza, önce o.
        if (!signal.answered) {
            val dead = signal.absentStreak >= DEAD_STREAK
            val next = fallbackModels.firstOrNull { it.second != signal.modelId }
            return Diagnosis(
                member = signal.member,
                condition = Condition.SILENT,
                reason = if (dead) {
                    "üst üste ${signal.absentStreak} turda cevap yok"
                } else {
                    "bu turda cevap yok"
                },
                action = Action.SwitchModel(next?.second, next?.first).takeIf { dead || next != null },
            )
        }
        // 2) Bozuk biçim — model değiştirmek bunu GİZLER, düzeltmez.
        if (signal.unparseable) {
            return Diagnosis(
                member = signal.member,
                condition = Condition.MALFORMED,
                reason = "cevap geldi ama ayrıştırılamadı (biçim kuralı yok/yanlış)",
                action = Action.FixFormat,
            )
        }
        // 3) Yavaş.
        val latency = signal.latencyMs
        if (latency != null && latency > SLOW_MS) {
            return Diagnosis(
                member = signal.member,
                condition = Condition.SLOW,
                reason = "cevap ${latency / 1000} sn'de geldi (sınır ${SLOW_MS / 1000} sn)",
                action = Action.Reorder,
            )
        }
        return Diagnosis(signal.member, Condition.HEALTHY, "normal", null)
    }

    /** Ekip geneli: en acil üçü (SESSİZ → BOZUK → YAVAŞ). */
    fun triage(
        signals: List<Signal>,
        fallbackModels: List<Pair<String, String>> = emptyList(),
    ): List<Diagnosis> {
        val rank = mapOf(Condition.SILENT to 0, Condition.MALFORMED to 1, Condition.SLOW to 2, Condition.HEALTHY to 3)
        return signals
            .map { diagnose(it, fallbackModels) }
            .filter { it.condition != Condition.HEALTHY }
            .sortedBy { rank[it.condition] ?: 9 }
    }

    /**
     * [g85] Kayıtlı metni kanıt türüne çevirir.
     *
     * Neden burada: `TeamMember.evidence` metin olarak saklanıyor; çözen iki
     * yer olursa biri "file_line" diğerini tanımaz (bu depoda ölçülmüş sınıf).
     */
    fun parseEvidence(raw: String?): EvidenceRule = when (raw?.trim()?.lowercase()?.replace('-', '_')) {
        null, "" -> EvidenceRule.None
        "none" -> EvidenceRule.None
        "file_line", "fileline" -> EvidenceRule.FileLine
        "command_output", "command" -> EvidenceRule.CommandOutput
        "number", "sayi" -> EvidenceRule.Number
        "source", "kaynak" -> EvidenceRule.Source
        else -> EvidenceRule.None
    }

    /** [g85] Kayıtlı cevap biçimi metnini çözer. */
    fun parseFormat(raw: String?): ReplyFormat = when (raw?.trim()?.lowercase()) {
        null, "" -> ReplyFormat.Free
        "lines", "satir" -> ReplyFormat.Lines
        "json" -> ReplyFormat.Json
        else -> ReplyFormat.Free
    }

    /**
     * Koşu sürerken **durdurma** kararı gerekir mi?
     *
     * Kural: sağlıklı üye sayısı çoğunluğun altına düşerse koşu anlamsızlaşır
     * (matris tek kişinin görüşü olur). Bu durumda durdurmak, boşa jeton
     * yakmaktan iyidir — ama **sessizce** durdurulmaz, [reason] yazılır.
     */
    fun shouldAbort(signals: List<Signal>): Pair<Boolean, String> {
        if (signals.isEmpty()) return false to ""
        val healthy = signals.count { diagnose(it).condition == Condition.HEALTHY }
        val quorum = signals.size / 2 + 1
        return if (healthy < quorum) {
            true to "sağlıklı üye $healthy/${signals.size} — çoğunluk ($quorum) yok"
        } else {
            false to ""
        }
    }
}
