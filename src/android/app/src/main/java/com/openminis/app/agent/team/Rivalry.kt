package com.openminis.app.agent.team

import com.openminis.app.data.team.TeamMember

/**
 * [p22 · 2026-12-11] **Karşıtlık** — ekip içinde düşman/karşıt/rakip üyeler.
 *
 * ## Kullanıcının tarifi
 *
 * "Üyeler için düşmanları, karşıt üyeler, rakip üyeler olmalı."
 *
 * ## Bugünkü durum (ölçüldü)
 *
 * Çekişme yalnız **rol** düzeyinde vardı: `critic` (eleştirmen) ve — p16'da
 * eklenen — `adversary` (rakip) rolleri. Ama **kim kime** karşı olduğu
 * yazılı değil. Konseyde herkes herkesi eleştirir; "A'nın çıktısını özellikle
 * B çürütsün" denemiyor. Sonuç: eleştiri dağılıyor, hiçbir iddia **sistemli**
 * olarak sınanmıyor.
 *
 * ## Kural — üç şey
 *
 * 1. **Yön**: A, B'yi karşıt gösterebilir. Simetri **zorunlu değil** (tek
 *    yönlü denetim meşrudur) ama asimetri **uyarı** üretir: B de A'yı
 *    yazmadıysa çekişme tek taraflı, karşı görüş kendini savunamaz.
 * 2. **Var olma**: karşıt olarak yazılan ad kadroda yoksa uyarı — sessizce
 *    yok sayılan bir "düşman" sahte güvence verir.
 * 3. **Kendine karşıtlık yok**: A kendini karşıt gösteremez.
 *
 * ## Neden saf
 *
 * `TeamLoop`/`CouncilLoop` ağ çağrısı yapar; bu kurallar JVM'de sınanmalı.
 * `TaskBoard`/`ExitRule` ile aynı desen.
 */
object Rivalry {

    /** Denetim hedefi: kim kime karşı. */
    data class Pair(val challenger: String, val target: String)

    /** Denetim sonucu — uyarılar boş değilse UI bunları göstermeli. */
    data class Result(
        val pairs: List<Pair>,
        val warnings: List<String>,
    )

    /** Üye başına karşıt tavanı — 4'ten fazlası raporu gürültüye çevirir. */
    const val MAX_RIVALS = 4

    /**
     * @param members kadro (ad + karşıt listesi)
     * @return çiftler (tek yönlü, yazıldığı gibi) + uyarılar
     */
    fun resolve(members: List<TeamMember>): Result {
        val adlar = members.map { it.name.trim() }.filter { it.isNotEmpty() }.toSet()
        val pairs = mutableListOf<Pair>()
        val uyarilar = mutableListOf<String>()

        for (m in members) {
            val ben = m.name.trim()
            if (ben.isEmpty()) continue
            val hedefler = m.rivals.map { it.trim() }.filter { it.isNotEmpty() }
            if (hedefler.isEmpty()) continue

            if (hedefler.size > MAX_RIVALS) {
                uyarilar += "$ben: ${hedefler.size} karşıt yazılmış (tavan $MAX_RIVALS) — " +
                    "fazlası denetimi dağıtır"
            }
            for (h in hedefler.take(MAX_RIVALS)) {
                when {
                    h.equals(ben, ignoreCase = true) ->
                        uyarilar += "$ben kendini karşıt gösteriyor — yok sayıldı"
                    h !in adlar ->
                        uyarilar += "$ben → '$h' karşıtı kadroda yok — yok sayıldı"
                    else -> pairs += Pair(challenger = ben, target = h)
                }
            }
        }

        // Simetri uyarısı: A→B var, B→A yok (tek taraflı çekişme).
        for (p in pairs) {
            val ters = pairs.any {
                it.challenger.equals(p.target, true) && it.target.equals(p.challenger, true)
            }
            if (!ters && adlar.contains(p.target)) {
                uyarilar += "${p.challenger} → ${p.target} tek yönlü: " +
                    "${p.target} karşı görüş üretmiyor"
            }
        }

        // Tekrar eden çifti bir kez tut (aynı ad iki kez yazılmışsa).
        val benzersiz = pairs.distinctBy { it.challenger.lowercase() to it.target.lowercase() }
        return Result(benzersiz, uyarilar.distinct())
    }

    /**
     * A'nın çıktısını denetleyecek üyeler. Konseyde bu üyelerin duruşu
     * `OPPOSE` olmak **zorunda**: aksi hâlde "karşıt" etiketi süstür.
     */
    fun challengersOf(target: String, result: Result): List<String> =
        result.pairs.filter { it.target.equals(target, true) }
            .map { it.challenger }

    fun isRivalPair(a: String, b: String, result: Result): Boolean =
        result.pairs.any {
            it.challenger.equals(a, true) && it.target.equals(b, true)
        }
}
