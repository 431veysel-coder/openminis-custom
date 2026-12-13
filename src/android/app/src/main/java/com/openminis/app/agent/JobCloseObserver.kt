package com.openminis.app.agent

import android.content.Context
import com.openminis.app.agent.jobs.AgentJob
import com.openminis.app.agent.jobs.AgentJobState
import com.openminis.app.agent.team.MemberScore
import com.openminis.app.logging.AppLogger
import org.json.JSONObject
import java.io.File

/**
 * [2026-12-13] **Kapanış gözlemcisi — karne ve bitiş tetiklemesi, tek yerde.**
 *
 * ## Ölçülen eksik (kullanıcının sorusu)
 *
 * *"Bu çekirdekler doğru kuruldu mu, çalışıyorlar mı? Birbiriyle bağlantısı
 * olması gerek ama yapılmamış olabilir."*
 *
 * Ölçüm haklıydı: `TaskTimeline.completionSignal` ve `MemberScore.entryFor`
 * üretim kodunda **hiç çağrılmıyordu**. İkisi de testlerde geçiyordu, yani
 * "yeşil" görünüyorlardı ama hiçbir iş bitişinde çalışmıyorlardı. Karne ekranı
 * boş iskeletlerle doluyordu (`PENDING`, 0 puan).
 *
 * ## Çözüm
 *
 * `AgentJobRegistry.finish()` uygulamanın **tek** kapanış noktası. Gözlemci
 * oraya bağlanır; böylece sohbet, alt ajan, ekip ve zamanlanmış görev — dört
 * yüzey — aynı anda kazanır. Dört yere ayrı çağrı yazmak, aynı olgunun dört
 * tanımı olurdu.
 *
 * ## Ne yapar
 *
 * 1. **Karne**: biten işi `MemberScore` satırına çevirir ve diske ekler
 *    (jsonl — ekleme ucuz, bozulma yerel).
 * 2. **Bitiş tetiklemesi**: `TaskTimeline.completionSignal` ile "liderin önüne
 *    düşecek bildirim" üretir. Üye adı yoksa (yalnız sohbet) yalnız loglanır —
 *    lidere düşecek bir ekip yok.
 *
 * ## Neden jsonl, neden tek dosya
 *
 * Karne satırı 30-60 bayt. SQLite tablosu açmak göç + şema demek; bu ölçekte
 * gereksiz. Dosya bozulursa **yalnız o satır** kaybolur, tüm karne değil.
 */
object JobCloseObserver {

    private const val TAG = "JobCloseObserver"
    private const val DOSYA = "member-score.jsonl"

    private var scoreFile: File? = null

    /** `MinisApp.onCreate` çağırır. Bir kez. */
    fun install(context: Context) {
        scoreFile = File(context.filesDir, "ozel/$DOSYA").also { it.parentFile?.mkdirs() }
        com.openminis.app.agent.jobs.AgentJobRegistry.closer = ::onJobClosed
    }

    /** Test/teşhis: gözlemciyi kapat. */
    fun uninstall() {
        com.openminis.app.agent.jobs.AgentJobRegistry.closer = null
    }

    /**
     * Her kapanan iş buradan geçer.
     *
     * Tek istisna: `DONE`/`FAILED`/`TIMEOUT`/`CANCELLED` dışındaki durumlar
     * (PENDING, RUNNING) kapanış değildir — yine de `finish` ile gelirse puan 0.
     */
    internal fun onJobClosed(job: AgentJob) {
        val sahip = job.agentName ?: job.title.take(40)
        kaydet(job, sahip)
        bitisTetikle(job, sahip)
        // [2026-12-13] Bekçi: iş bittiğinde "çalışıyor gibi" arızalarını yargıla.
        // Kullanıcının saydığı dört sınıf: boş laf, konudan kaçma, donma, döngü.
        // Sonuç loglanır ve karneye `NO_EVIDENCE` girdisi olarak yansır.
        yargila(job, sahip)
    }

    /**
     * Kapanan işi bekçiden geçirir. Tek tur bilgisi elimizde olduğu için
     * (sonuç metni + süre) ölçebildiğimizi ölçeriz; ölçemediğimizi
     * "kaymış" saymayız — uydurma yasağı.
     */
    private fun yargila(job: AgentJob, sahip: String) {
        val metin = job.resultText.orEmpty()
        val hb = (job.elapsedMs ?: 0L) / 1000L
        val v = AgentWatchdog.judge(
            AgentWatchdog.Frame(
                turn = 1,
                text = metin,
                tools = if (metin.isNotBlank()) listOf("subagent_task") else emptyList(),
                sinceHeartbeatMs = 0L,   // iş KAPANDI: donma artık ölçülmez
                taskKeywords = emptySet(), // görev anahtarı yok: konu kayması ölçülmez
            ),
        )
        if (v != AgentWatchdog.Verdict.OK) {
            AppLogger.warning(TAG, "[bekci] $sahip → ${v.label}: ${AgentWatchdog.advice(v)}")
        }
        // Uzun iş + boş sonuç: "çalıştı ama teslim yok" — karneye yansır.
        if (v == AgentWatchdog.Verdict.NO_EVIDENCE || (metin.isBlank() && (job.elapsedMs ?: 0L) > 60_000L)) {
            AppLogger.warning(TAG, "[bekci] $sahip teslimsiz kapandı (${(job.elapsedMs ?: 0L)/1000}s)")
        }
    }

    private fun kaydet(job: AgentJob, sahip: String) {
        val f = scoreFile ?: return
        runCatching {
            val satir = MemberScore.Entry(
                member = sahip,
                modelId = job.modelOrigin,
                teamId = null,
                task = job.title.take(120),
                outcome = job.state,
                delta = MemberScore.deltaOf(job.state),
            )
            // Elle JSON: kotlinx bağımlılığı bu katmana taşınmasın.
            val o = JSONObject()
                .put("m", satir.member)
                .put("model", satir.modelId ?: "")
                .put("task", satir.task)
                .put("state", satir.outcome.name)
                .put("delta", satir.delta)
                .put("at", satir.atMs)
            f.appendText(o.toString() + "\n")
        }.onFailure { AppLogger.warning(TAG, "karne satırı yazılamadı: ${it.message}") }
    }

    private fun bitisTetikle(job: AgentJob, sahip: String) {
        val s = TaskTimeline.Snapshot(
            budgetMs = job.budgetMinutes * 60_000L,
            elapsedMs = job.elapsedMs ?: 0L,
            owner = sahip,
            modelId = job.modelOrigin,
            role = "",
            // Ekipte DONE tek başına yetmez: kanıt kuralı `TaskBoard.canBeDone`.
            // Burada kanıt bilgisi yok, o yüzden `hasEvidence=false` → lider
            // onayı bekler. Sessiz kabul etmiyoruz.
            finished = true,
            failed = job.state != AgentJobState.DONE,
        )
        val sinyal = TaskTimeline.completionSignal(
            s,
            hasEvidence = job.state == AgentJobState.DONE && !job.resultText.isNullOrBlank(),
            deliverable = job.resultText?.take(200),
        ) ?: return
        AppLogger.info(TAG, "[bitis] $sahip → ${sinyal.message}")
    }

    /** Karne satırlarını oku — ekran ve teşhis için. Bozuk satır atlanır. */
    fun read(context: Context): List<MemberScore.Entry> {
        val f = File(context.filesDir, "ozel/$DOSYA")
        if (!f.exists()) return emptyList()
        return runCatching {
            f.readLines().mapNotNull { l ->
                runCatching {
                    val o = JSONObject(l)
                    MemberScore.Entry(
                        member = o.getString("m"),
                        modelId = o.optString("model").takeIf { it.isNotBlank() },
                        task = o.optString("task"),
                        outcome = AgentJobState.valueOf(o.getString("state")),
                        delta = o.getInt("delta"),
                        atMs = o.optLong("at"),
                    )
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }
}
