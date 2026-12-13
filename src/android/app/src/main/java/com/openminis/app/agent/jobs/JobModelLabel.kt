package com.openminis.app.agent.jobs

/**
 * [2026-12-13] **Hangi model konuştu — kart ve şeritte görünür.**
 *
 * ## Kullanıcının isteği
 *
 * *"Alt ajan olarak hangi model konuşuyor onu göremiyorduk; artık hangi üye
 * alt ajanı olarak çağırdık, hangi modeli kullandık görebilelim."*
 *
 * ## Neden bu küçük dosya
 *
 * `AgentJob.modelOrigin` alanı **zaten var** (ölçüldü) ama hiçbir yerde
 * gösterilmiyordu. Eksik olan alan değil, **okuyan** — bu yüzden burada yeni
 * bir veri yapısı değil, `AgentJob`'dan **tek satır etiket** üreten saf bir
 * fonksiyon var. İkinci bir "model kaynağı" tutmak, iki tanım demek olurdu.
 *
 * ## Dürüstlük
 *
 * Model bilinmiyorsa "bilinmiyor" yazar. Sağlayıcı etiketi yoksa yalnız model
 * kimliği gösterilir; uydurma sağlayıcı adı eklenmez.
 */
object JobModelLabel {

    /**
     * Tek satır: `"deepseek-v4.1-flash · evren 1"` ya da `"model bilinmiyor"`.
     *
     * @param modelId `AgentJob.modelOrigin`
     * @param providerLabel sağlayıcı etiketi (varsa)
     */
    fun of(modelId: String?, providerLabel: String? = null): String {
        val m = modelId?.trim().orEmpty()
        if (m.isEmpty() || m.equals("null", true)) return "model bilinmiyor"
        val p = providerLabel?.trim().orEmpty()
        return if (p.isEmpty()) m else "$m · $p"
    }

    /** Üye adı varsa onu da ekler: `"Araştırmacı · deepseek · evren 1"`. */
    fun of(job: AgentJob, providerLabel: String? = null): String {
        val model = of(job.modelOrigin, providerLabel)
        val ad = job.agentName?.trim().orEmpty()
        return if (ad.isEmpty()) model else "$ad · $model"
    }

    /**
     * Şeritte kısa gösterim — 28 karakteri aşarsa kırpılır.
     *
     * `ChatSubAgentBar` tek satır; uzun model kimliği görev başlığını ekrandan
     * iter. Kırpma burada, tek yerde.
     */
    fun short(job: AgentJob, providerLabel: String? = null, max: Int = 28): String {
        val tam = of(job, providerLabel)
        return if (tam.length <= max) tam else tam.take(max - 1).trimEnd() + "…"
    }

    /** Ekran metni için tavanlı liste: 3'ten fazla model varsa "…". */
    fun summary(jobs: List<AgentJob>, max: Int = 3): String {
        val etiketler = jobs.map { of(it) }.distinct()
        if (etiketler.isEmpty()) return "model bilinmiyor"
        val ilk = etiketler.take(max).joinToString(" · ")
        return if (etiketler.size > max) "$ilk … (+${etiketler.size - max})" else ilk
    }
}
