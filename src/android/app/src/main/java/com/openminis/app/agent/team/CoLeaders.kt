package com.openminis.app.agent.team

/**
 * [p21 · 2026-12-11] **İki ortak** — planı birlikte kurar, işi bölüşür, biri
 * diğerinin planını denetler.
 *
 * ## Kullanıcının tarifi
 *
 * "Ekip lideri tek başına her şey yetişmeyebilir; ekip lideri için ikinci bir
 * ortak lazım. İki ortak görevleri denetlemeli, işleri kendi aralarında bölüp
 * ortak şekilde yapmalı."
 *
 * ## Bugünkü durum (ölçüldü)
 *
 * `Team` yalnız **tek** orkestratör taşıyor (`orchestratorProviderInstanceId` /
 * `orchestratorModelId`). `TeamLoop` planı tek çağrıda alıyor
 * (`planTask(...)`) ve plan boşsa koşu `NO_PLAN` ile bitiyor. Yani:
 *
 *  - planın **ikinci bir gözden** geçmesi yok: yanlış plan doğrudan yürür,
 *  - orkestratörün bağlamı tek; uzun görevde plan kalitesi düşer,
 *  - "hangi adımı kim denetler" sorusunun cevabı yok.
 *
 * ## Neden bu sınıf saf (I/O yok)
 *
 * `TeamLoop` bir `TeamOrchestrator` arayüzü alıyor; ağ çağrısı orada. Karar
 * kuralları (kim planlar, kim onaylar, hangi adım kimin) **saf** olmalı ki
 * JVM'de sınanabilsin ve model çağrısı olmadan test edilebilsin. Bu depoda
 * `ExitRule`, `EmptyTurnRecovery`, `TaskBoard` aynı desende.
 *
 * ## Dürüstlük — ikinci ortak "her zaman" değil
 *
 * Tek ortak bugünkü davranıştır ve çalışıyor. İkinci ortak **isteğe bağlı**:
 * tanımlı değilse [plan] tek ortakla, bugünkü gibi döner. Sessizce ikinci bir
 * model çağrısı yapıp maliyeti ikiye katlamak yanlış olurdu.
 */
object CoLeaders {

    /** İki ortak rolleri. Ad, kayıtta saklanan üye/etiket adıdır. */
    enum class Role(val label: String) {
        /** Planı ilk yazan ortak. */
        LEAD("Lider"),

        /** Planı denetleyen, gerektiğinde veto eden ortak. */
        CO_LEAD("Ortak"),
    }

    /** B planı onayladı mı, yoksa gerekçeli veto mu. */
    data class Review(
        val approved: Boolean,
        /** Reddedildiyse **zorunlu** gerekçe; onayda boş olabilir. */
        val reason: String = "",
        /** Reddedilen maddeler — plan indeksleri. Boş = hepsi. */
        val rejectedSteps: List<Int> = emptyList(),
    ) {
        /** Red gerekçesiz olamaz: sessiz veto, sessiz kayıptır. */
        fun valid(): Boolean = approved || reason.isNotBlank()
    }

    /** Onay turu tavanı — sonsuz döngü yok. */
    const val MAX_REVIEW_ROUNDS = 2

    /**
     * Bu tur kimin? **Dengeli**: adım sayısı çift ise yarı yarıya, tek ise
     * sırayla. Amaç iki ortağın da **yürütmede** görünmesi — biri yalnız
     * planlayıp kaybolmasın.
     *
     * @param stepIndex 0-tabanlı adım indeksi
     * @param hasCoLead ikinci ortak tanımlı mı (değilse hepsi LEAD)
     */
    fun ownerOf(stepIndex: Int, hasCoLead: Boolean): Role {
        if (!hasCoLead) return Role.LEAD
        return if (stepIndex % 2 == 0) Role.LEAD else Role.CO_LEAD
    }

    /**
     * Plan adımlarını iki ortağa böl. Sıra **korunur** (plan sırası anlamlı:
     * ikinci adım birincinin çıktısına dayanır); yalnız etiketler dağıtılır.
     *
     * @return adım indeksi → sahip
     */
    fun divide(stepCount: Int, hasCoLead: Boolean): Map<Int, Role> =
        (0 until stepCount.coerceAtLeast(0)).associateWith { ownerOf(it, hasCoLead) }

    /**
     * Denetimi kabul etmeli miyiz? Üç kural:
     *
     * 1. Gerekçesiz veto **geçersizdir** (sessiz kayıp) — onay sayılır ve
     *    çağıran bunu günlüğe "geçersiz denetim" olarak yazmalı.
     * 2. Onay → bitti.
     * 3. Red → yeniden plan; [MAX_REVIEW_ROUNDS] sonunda **son plan yürür**
     *    ve koşu bunu `CO_LEAD_DISSENT` olarak raporlar. Sonsuz tur yok.
     */
    fun nextAction(review: Review, round: Int): Action = when {
        review.approved -> Action.PROCEED
        !review.valid() -> Action.PROCEED_INVALID_REVIEW
        round >= MAX_REVIEW_ROUNDS -> Action.PROCEED_WITH_DISSENT
        else -> Action.REPLAN
    }

    enum class Action {
        /** Plan onaylandı, yürü. */
        PROCEED,

        /** Veto geçersiz (gerekçe yok) — onay sayıldı, günlüğe yazılmalı. */
        PROCEED_INVALID_REVIEW,

        /** Onay turu bitti, plan yürüyor ama anlaşmazlık rapora girer. */
        PROCEED_WITH_DISSENT,

        /** Yeniden planla (aynı ortaklar, reddetme gerekçesi isteme eklenir). */
        REPLAN,
    }
}
