package com.openminis.app.agent.team

import com.openminis.app.agent.jobs.AgentJob
import com.openminis.app.agent.jobs.AgentJobState
import java.util.UUID

/**
 * [2026-12-12] **Üye karnesi — her biten iş bir puan.**
 *
 * ## Kullanıcının istediği
 *
 * *"Üye başarıları, model başarıları, hataları kayıt altına alınacak: her
 * başarılı biten görev +1, her yanlış biten görev −1. Kim hangi üye nerede
 * başarılıysa o konu hakkında ona görevler verilebilir. Rastgele görev vermek
 * yok."*
 *
 * ## Neden yeni bir defter değil
 *
 * Projede zaten iki kayıt var: `RunLedger` (jeton/koşu) ve `MemberScorecard`
 * (konsey içi pozisyon sayımı). İkisi de **koşu içi** ölçüm yapar ve süreç
 * belleğinde yaşar. Buradaki fark: puan **kalıcı** ve **iş sonucuna** bağlı
 * (`AgentJobState`), koşu içi davranışa değil.
 *
 * ## Puan kuralı (saf, test edilebilir)
 *
 * | Sonuç | Puan |
 * |---|---|
 * | `DONE` | **+1** |
 * | `FAILED` | **−1** |
 * | `TIMEOUT` | **−1** (iş bitmedi; bütçe planlaması da bir başarısızlıktır) |
 * | `CANCELLED` | **0** — kullanıcı durdurdu, üyenin hatası değil |
 * | Yarım kalan (`NO_DELIVERABLE`) | **0** — iş bitti ama teslim yok; ayrı sayılır |
 *
 * `0` puan "kötü" değil "ölçülmedi"dir: iptal edilen işi üyeye yazmak, karneyi
 * yanlış yönde şişirir.
 *
 * ## Neden saf
 *
 * Diske yazma çağıranda; burada yalnız toplama/okuma mantığı var, böylece
 * Android'siz test edilebilir.
 */
object MemberScore {

    /** Tek bir olay — defter satırı. */
    data class Entry(
        val id: String = UUID.randomUUID().toString(),
        /** Üye adı (karne ada bağlı — `TeamAdminTool` dersi). */
        val member: String,
        /** Hangi model koştu; model karnesi de buradan çıkar. */
        val modelId: String? = null,
        val providerId: String? = null,
        /** Ekip kimliği; aynı ad iki ekipte olabilir. */
        val teamId: String? = null,
        /** Görev başlığı — "nerede başarılı" sorusunun cevabı. */
        val task: String,
        val outcome: AgentJobState,
        val delta: Int,
        val atMs: Long = System.currentTimeMillis(),
    )

    /** Üye ya da model bazında toplam. */
    data class Tally(
        val name: String,
        val score: Int,
        val wins: Int,
        val losses: Int,
        val neutral: Int,
    ) {
        val total: Int get() = wins + losses + neutral
        /** Kazanma oranı; hiç iş yoksa `null` — sıfır yazmak "hepsi kaybetti" der. */
        val ratio: Double? get() = if (wins + losses == 0) null else wins.toDouble() / (wins + losses)
    }

    /** `AgentJobState` → puan. Kural tek yerde. */
    fun deltaOf(state: AgentJobState): Int = when (state) {
        AgentJobState.DONE -> 1
        AgentJobState.FAILED, AgentJobState.TIMEOUT -> -1
        // İptal kullanıcı kararı; PENDING/RUNNING henüz sonuç değil.
        AgentJobState.CANCELLED, AgentJobState.PENDING, AgentJobState.RUNNING -> 0
    }

    /**
     * Bir işi karneye çevirir. Üye adı işten okunamıyorsa `null` — uydurma yok.
     */
    fun entryFor(job: AgentJob, member: String, modelId: String? = null, teamId: String? = null): Entry =
        Entry(
            member = member,
            modelId = modelId,
            teamId = teamId,
            task = job.title,
            outcome = job.state,
            delta = deltaOf(job.state),
        )

    /** Üye bazında toplamlar; puan büyükten küçüğe. */
    fun byMember(entries: List<Entry>): List<Tally> =
        tally(entries.groupBy { it.member }) { it.member }

    /** Model bazında toplamlar — "hangi model nerede iyi" sorusu. */
    fun byModel(entries: List<Entry>): List<Tally> =
        tally(entries.filter { !it.modelId.isNullOrBlank() }.groupBy { it.modelId!! }) { it.modelId!! }

    private fun tally(gruplar: Map<String, List<Entry>>, ad: (Entry) -> String): List<Tally> =
        gruplar.map { (_, satirlar) ->
            Tally(
                name = ad(satirlar.first()),
                score = satirlar.sumOf { it.delta },
                wins = satirlar.count { it.delta > 0 },
                losses = satirlar.count { it.delta < 0 },
                neutral = satirlar.count { it.delta == 0 },
            )
        }.sortedWith(compareByDescending<Tally> { it.score }.thenByDescending { it.wins })

    /**
     * Görev ataması için üye seçimi.
     *
     * Kullanıcının kuralı: *"rastgele görev vermek yok; kim nerede başarılıysa
     * o konuda ona görev verilebilir."* Bu yüzden seçim **görev benzerliği +
     * puan** üzerinden yapılır, sırayla değil.
     *
     * @param eligible aday üyeler (kadrodan, çalışan)
     * @param requires anahtar kelimeler (görevden); boşsa yalnız puan bakılır
     */
    fun choose(
        entries: List<Entry>,
        eligible: List<String>,
        requires: Set<String> = emptySet(),
    ): String? {
        if (eligible.isEmpty()) return null
        val aday = eligible.associateWith { ad ->
            entries.filter { it.member == ad }
        }
        // 1) Görev benzerliği: aynı anahtar kelimeyi taşıyan geçmiş işlerin net puanı.
        if (requires.isNotEmpty()) {
            val benzer = aday.mapValues { (_, gecmis) ->
                gecmis.filter { e ->
                    val t = e.task.lowercase()
                    requires.any { k -> t.contains(k.lowercase()) }
                }.sumOf { it.delta }
            }
            val en = benzer.maxByOrNull { it.value }
            if (en != null && en.value > 0) return en.key
        }
        // 2) Genel puan; eşitlikte hiç iş yapmamış üye öne geçer (keşif).
        return aday.entries
            .sortedWith(
                compareByDescending<Map.Entry<String, List<Entry>>> { e -> e.value.sumOf { it.delta } }
                    .thenBy { e -> e.value.size },
            )
            .firstOrNull()?.key
    }

    /** Tek satır özet — ekranın başlığı ve loglar. */
    fun summary(t: Tally): String {
        val oran = t.ratio?.let { "%.0f%%".format(it * 100) } ?: "ölçülmedi"
        return "${t.name}: ${t.score} puan · ${t.wins}✓ ${t.losses}✗ ${t.neutral}– · $oran"
    }
}
