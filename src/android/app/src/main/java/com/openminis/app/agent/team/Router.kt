package com.openminis.app.agent.team

/**
 * [2026-12-06 · g85] **Yönlendirme — bu işi kim yapar?**
 *
 * ## Kullanıcının sorusu
 *
 * *"Görevin ihtiyacı temeli neyse ona göre ekip üyesine verilip sonucu
 * alabilmek, alt ajanlara görevleri verebilmek. Her şeyi sen tek başına
 * üstleniyorsun."*
 *
 * ## Karar ölçütü: **bağlam**, yetenek değil
 *
 * Bir işi alt ajana vermenin tek gerçek kazancı, ana sohbetin bağlamını
 * kirletmemesidir. Ama bedeli var: alt ajan bu sohbeti görmez → brifing
 * yazmak, sonucu okumak ve doğrulamak gerekir. Bu yüzden:
 *
 * | Durum | Kim | Neden |
 * |---|---|---|
 * | Tek dosya, tek komut, sonucu 3 satır | **BEN** | brifing maliyeti işin kendisinden büyük |
 * | 20+ dosya okuma, log tarama, geniş arama | **ALT AJAN** | çıktı hacmi ana bağlamı şişirir |
 * | Farklı görüş/karşılaştırma gerekiyor | **EKİP ÜYESİ** | tek model tek görüş üretir |
 * | Determinist, tekrar eden, kanıtı çıktı | **BETİK** | model jetonu harcamaya değmez |
 * | Geri dönüşü olmayan (silme, yayın) | **BEN** | onay yetkisi devredilemez |
 *
 * ## Neden risk ilk kapı
 *
 * Geri dönüşü olmayan bir işi devretmek, onay yetkisini de devretmek demektir.
 * Bu depoda kural net: yıkıcı iş kullanıcıya sorulur. Alt ajan soramaz.
 */
object Router {

    enum class Who { ME, SUBAGENT, MEMBER, SCRIPT }

    data class Decision(
        val who: Who,
        /** Neden bu karar — tek cümle, sayıyla. */
        val why: String,
        val member: String? = null,
        val budgetMinutes: Int = 0,
        val script: String? = null,
    ) {
        fun line(): String = when (who) {
            Who.ME -> "ben · $why"
            Who.SUBAGENT -> "alt ajan · ${budgetMinutes}dk · $why"
            Who.MEMBER -> "${member ?: "üye"} · $why"
            Who.SCRIPT -> "betik · $why"
        }
    }

    /**
     * Bir görev için karar.
     *
     * @param profile görevin profili
     * @param members uygun ekip üyeleri (boş olabilir)
     * @param scriptAvailable bu iş için hazır betik var mı (ör. build-teshis)
     */
    fun decide(
        profile: TaskProfile,
        members: List<String> = emptyList(),
        scriptAvailable: Boolean = false,
    ): Decision {
        // 1) Yıkıcı iş devredilmez — onay yetkisi devredilemez.
        if (profile.risk == TaskProfile.Risk.IRREVERSIBLE) {
            return Decision(Who.ME, "geri dönüşü olmayan iş — kullanıcı onayı gerekir")
        }

        // 2) Hazır betik varsa model jetonu harcamaya değmez.
        if (scriptAvailable) {
            return Decision(Who.SCRIPT, "determinist iş, hazır betik var")
        }

        // 3) Araştırma/denetim: çıktı hacmi büyük → alt ajan.
        if (TaskProfile.Need.RESEARCH in profile.needs && profile.size != TaskProfile.Size.S) {
            return Decision(
                Who.SUBAGENT,
                "${profile.size.name} boyutunda araştırma — çıktı hacmi ana bağlamı şişirir",
                budgetMinutes = budgetFor(profile),
            )
        }

        // 4) Farklı görüş gerekiyorsa ekip.
        if (TaskProfile.Need.RESEARCH in profile.needs && members.size >= 2) {
            return Decision(
                Who.MEMBER,
                "farklı görüş gerekiyor — ${members.size} üye",
                member = members.first(),
            )
        }

        // 5) L boyut: çok dosya, çok tur → alt ajan.
        if (profile.size == TaskProfile.Size.L) {
            return Decision(
                Who.SUBAGENT,
                "L boyut (alt görev ${profile.childCount}) — tek sohbette bağlam yetmez",
                budgetMinutes = budgetFor(profile),
            )
        }

        // 6) Gerisi ben: brifing maliyeti işin kendisinden büyük.
        return Decision(
            Who.ME,
            when (profile.size) {
                TaskProfile.Size.S -> "S boyut — brifing maliyeti işten büyük"
                TaskProfile.Size.M -> "M boyut — tek sohbette sığar"
                TaskProfile.Size.L -> "L boyut ama araştırma değil"
            },
        )
    }

    /**
     * Alt ajan bütçesi — boyuta göre.
     *
     * Ölçüm (2026-12-05): 18 dk bütçeli alt ajan 19m30s'de kesildi, sıfır
     * teslim; tek model çağrısı 60-90 sn. Sarmalama payı [WorkerSpec]'ten
     * gelir — iki ayrı oran yok.
     */
    fun budgetFor(profile: TaskProfile): Int = when (profile.size) {
        TaskProfile.Size.S -> 6
        TaskProfile.Size.M -> 12
        TaskProfile.Size.L -> 20
    }

    /**
     * Bir paketi sıraya dizer.
     *
     * Kullanıcının istediği "toplu paket": görevler **risk sırasına** göre
     * dizilir (SAFE → WRITE → IRREVERSIBLE), sonra kimlik numarası. Aynı girdi
     * aynı çıktıyı verir — test edilebilirlik bunun üstünde durur.
     */
    fun order(profiles: List<TaskProfile>): List<TaskProfile> {
        fun rank(r: TaskProfile.Risk): Int = when (r) {
            TaskProfile.Risk.SAFE -> 0
            TaskProfile.Risk.WRITE -> 1
            TaskProfile.Risk.IRREVERSIBLE -> 2
        }
        return profiles.sortedWith(
            compareBy<TaskProfile> { rank(it.risk) }
                .thenBy { it.size.weight }
                .thenBy { p -> p.id.filter { c -> c.isDigit() }.toIntOrNull() ?: 999 },
        )
    }

    /**
     * Bir paketin **yürütme çizelgesi**: sıra + her adımın kime gittiği.
     *
     * Kullanıcıya gösterilen şey bu: "3 iş ben, 2 iş alt ajan, 1 iş betik".
     * Tek satır özet [summary] verir — 40 görevde tek tek karar okunmaz.
     */
    data class Schedule(val steps: List<Pair<TaskProfile, Decision>>) {
        fun summary(): String {
            val by = steps.groupingBy { it.second.who }.eachCount()
            val total = steps.size
            if (total == 0) return "çizelge boş"
            return buildString {
                append("$total iş: ")
                append(listOf(
                    Router.Who.ME to "ben", Router.Who.SUBAGENT to "alt ajan",
                    Router.Who.MEMBER to "üye", Router.Who.SCRIPT to "betik",
                ).filter { by.containsKey(it.first) }
                    .joinToString(" · ") { "${by[it.first]} ${it.second}" })
            }
        }
    }

    fun schedule(
        profiles: List<TaskProfile>,
        members: List<String> = emptyList(),
    ): Schedule = Schedule(
        order(profiles).map { it to decide(it, members) },
    )
}
