package com.openminis.app.agent.team

import com.openminis.app.agent.plan.PlanNode

/**
 * [2026-12-06 · g40/g41] **WorkerSpec — bir işin nasıl yapılacağının tek kaydı.**
 *
 * ## Kullanıcının sözü
 *
 * *"Her şeyi sen tek başına üstleniyorsun, bu büyük sıkıntı olma yolunda.
 * Görevin ihtiyacı temeli neyse ona göre ekip üyesine verilip sonucu alabilmek,
 * alt ajanlara görevleri verebilmek."*
 *
 * ## Neden tek kayıt
 *
 * Bugün aynı üç olgu üç yerde: kemer (`MemberToolBelt`), bütçe
 * (`HelperRunner` içinde `%85`/`%20` sabitleri), kural/kanıt (`MemberSpec`).
 * Bir işi "kime, ne kadar süreyle, hangi kuralla" vereceğimizi sorduğumuzda
 * cevap üç dosyada dağınık. [WorkerSpec] bunları **tek** nesneye toplar:
 * rol + kemer + bütçe + kurallar + kanıt + çıktı biçimi.
 *
 * ## Bütçe neden burada
 *
 * Ölçülen arıza (2026-12-05): 18 dakikalık alt ajan 19m30s'de kesildi, **sıfır
 * teslim**. Sarmalama bütçe bitince başlıyordu; tek model çağrısı 60-90 sn
 * sürdüğü için "yaz" talimatı fiziksel olarak yetişemedi. Kural: teslim için
 * bütçenin **%15'i** ayrılır, ek süre **%20** (taban 3 dk). Bu sayılar artık
 * tek yerde — ekip üyesi ile alt ajan aynı kuralı kullanır.
 */
data class WorkerSpec(
    /** Kim: görünen ad ("Ayşe", "alt ajan", "ben"). */
    val name: String,
    val role: String = "",
    /** Araç kemeri: boş = oturumun varsayılanı. */
    val tools: List<String> = emptyList(),
    /** Davranış kuralları (tek cümle, emir kipi). */
    val rules: List<String> = emptyList(),
    val evidence: EvidenceRule = EvidenceRule.None,
    val format: ReplyFormat = ReplyFormat.Free,
    /** Toplam süre bütçesi (dk). 0 = sınırsız (yalnız ana ajan). */
    val budgetMinutes: Int = 0,
    /** Model bağlama. */
    val providerInstanceId: String? = null,
    val modelId: String? = null,
    /** Yazabileceği dizinler (boş = oturum varsayılanı). */
    val writableRoots: List<String> = emptyList(),
) {

    /** Sarmalama başlar (ms). Bütçe yoksa 0. */
    val wrapUpAtMs: Long get() = wrapUpAt(budgetMinutes)

    /** Sarmalamadan sonra ek süre (ms). */
    val graceMs: Long get() = grace(budgetMinutes)

    /** Sert kesilme anı: bütçe + ek süre. */
    val hardStopMs: Long get() = budgetMinutes.coerceAtLeast(0) * 60_000L + graceMs

    /**
     * Alt ajana verilecek **tam brifing**.
     *
     * Kullanıcının istediği "görevi alt ajana verebilmek" ancak brifing
     * eksiksizse işe yarar: alt ajan bu sohbeti görmez. Eksik brifing =
     * yanlış iş + boşa jeton. Bu yüzden brief, spec'in **tek** üreticisi.
     */
    fun brief(goal: String, context: String = "", returnShape: String = ""): String = buildString {
        append("GÖREV: ").append(goal.trim()).append('\n')
        if (role.isNotBlank()) append("ROL: ").append(role).append('\n')
        if (context.isNotBlank()) {
            append("\nBAĞLAM (sen bu sohbeti görmüyorsun, hepsi burada):\n")
            append(context.trim()).append('\n')
        }
        if (rules.isNotEmpty()) {
            append("\nKURALLAR:\n")
            rules.forEach { append("- ").append(it.trim()).append('\n') }
        }
        if (writableRoots.isNotEmpty()) {
            append("\nYAZABİLECEĞİN YERLER: ").append(writableRoots.joinToString(", ")).append('\n')
        }
        when (evidence) {
            EvidenceRule.None -> Unit
            EvidenceRule.FileLine -> append("\nKANIT: dosya:satır biçiminde göster.\n")
            EvidenceRule.CommandOutput -> append("\nKANIT: komutu ve çıktısını yaz.\n")
            EvidenceRule.Number -> append("\nKANIT: ölçülmüş sayı ver (tahmin yazma).\n")
            EvidenceRule.Source -> append("\nKANIT: kaynak bağlantısı ver.\n")
        }
        append("\nTESLİM: ").append(
            returnShape.ifBlank {
                when (format) {
                    ReplyFormat.Free -> "kısa, düz metin"
                    ReplyFormat.Lines -> "her satır `- iddia | kanıt`"
                    ReplyFormat.Json -> """JSON {"position":…,"claims":[…],"evidence":[…]}"""
                }
            },
        ).append('\n')
        if (budgetMinutes > 0) {
            append("SÜRE: ").append(budgetMinutes).append(" dk. ")
            append("Son ").append((wrapUpAtMs / 60_000.0)).append(" dk'da teslim yazmaya geç.\n")
        }
        append("Çalışmayı açıkta yap: her anlamlı adımdan sonra bulguyu tek satır not dosyasına ekle.\n")
    }

    companion object {
        /** Teslim için ayrılan pay: bütçenin %15'i. */
        const val WRAPUP_FRACTION = 0.15

        /** Sarmalama için ek süre: bütçenin %20'si. */
        const val GRACE_FRACTION = 0.20

        /** Küçük bütçelerde taban: tek bir cevap turu sığsın. */
        const val MIN_WRAPUP_MS = 90_000L
        const val MIN_GRACE_MS = 180_000L

        /**
         * Sarmalamanın başladığı an.
         *
         * `total * (1 - WRAPUP_FRACTION)` ama tabanla korunur ve bütçenin
         * tamamını yemez: en az [MIN_WRAPUP_MS] çalışma kalmalı.
         */
        fun wrapUpAt(minutes: Int): Long {
            if (minutes <= 0) return 0L
            val total = minutes * 60_000L
            val wrap = (total * (1.0 - WRAPUP_FRACTION)).toLong()
            return wrap.coerceAtMost(total - MIN_WRAPUP_MS / 2).coerceAtLeast(MIN_WRAPUP_MS)
        }

        fun grace(minutes: Int): Long {
            if (minutes <= 0) return 0L
            val total = minutes * 60_000L
            return maxOf((total * GRACE_FRACTION).toLong(), MIN_GRACE_MS)
        }

        /** Ekipten gelen üyeyi worker'a çevirir. */
        fun of(member: com.openminis.app.data.team.TeamMember, budgetMinutes: Int = 0): WorkerSpec =
            WorkerSpec(
                name = member.name,
                role = member.role,
                tools = member.tools,
                rules = member.rules,
                evidence = MemberHealth.parseEvidence(member.evidence),
                format = MemberHealth.parseFormat(member.replyFormat),
                budgetMinutes = budgetMinutes,
                providerInstanceId = member.providerInstanceId,
                modelId = member.modelId,
            )
    }
}

/**
 * [2026-12-06] Plan düğümünden **iş profili** çıkarma.
 *
 * Neden ayrı: aynı bilgi (başlık, etiket, alt görev sayısı) hem paketlemede hem
 * yönlendirmede kullanılıyor. İki yerde ayrıştırmak, birinde "test" etiketini
 * unutmak demekti.
 */
data class TaskProfile(
    val id: String,
    val title: String,
    val size: Size,
    val needs: Set<Need>,
    val risk: Risk,
    /** Alt görev sayısı — 4+ ise kendi paketini hak eder. */
    val childCount: Int,
) {
    enum class Size(val weight: Int) {
        /** Tek dosya / tek komut. */
        S(1),

        /** Birkaç dosya + test. */
        M(2),

        /** Yeni modül, çok dosya, entegrasyon. */
        L(4),
    }

    enum class Need { CODE, TEST, DOC, RESEARCH, UI, OPS }

    enum class Risk {
        /** Okuma/ölçüm — hiçbir şeyi bozmaz. */
        SAFE,

        /** Yazma — geri alınabilir (commit). */
        WRITE,

        /** Geri dönüşü olmayan: silme, yayın, para, dış servis. */
        IRREVERSIBLE,
    }

    companion object {
        /** Başlıktan profil çıkarır. Kalıplar Türkçe ve İngilizce. */
        fun of(node: PlanNode): TaskProfile {
            val t = node.title.lowercase()
            val needs = HashSet<Need>()
            if (listOf("test", "kapsam", "spec").any { t.contains(it) }) needs += Need.TEST
            if (listOf("ekran", "arayüz", "ui", "çip", "panel", "sheet").any { t.contains(it) }) needs += Need.UI
            if (listOf("araştır", "incele", "denetim", "research", "ara ").any { t.contains(it) }) needs += Need.RESEARCH
            if (listOf("kapi", "kapı", "ci", "derleme", "ölçüm", "olcum", "göç").any { t.contains(it) }) needs += Need.OPS
            if (listOf("belge", "doküman", "doc", "rapor", "kural").any { t.contains(it) }) needs += Need.DOC
            if (needs.isEmpty()) needs += Need.CODE

            val size = when {
                node.children.size >= 4 -> Size.L
                node.children.isNotEmpty() -> Size.M
                listOf("böl", "ayır", "tüm", "hepsi", "motor", "pipeline", "tam").any { t.contains(it) } -> Size.L
                listOf("ekle", "yaz", "düzelt", "fix", "güncelle").any { t.contains(it) } -> Size.M
                else -> Size.S
            }

            val risk = when {
                listOf("sil", "kaldır", "yayın", "yayınla", "kur ", "para", "imza").any { t.contains(it) } ->
                    Risk.IRREVERSIBLE
                node.state.name == "DONE" -> Risk.SAFE
                else -> Risk.WRITE
            }

            return TaskProfile(node.id, node.title, size, needs, risk, node.children.size)
        }
    }
}
