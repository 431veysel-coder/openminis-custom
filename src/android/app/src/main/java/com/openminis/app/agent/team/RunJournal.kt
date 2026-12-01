package com.openminis.app.agent.team

import org.json.JSONObject

/**
 * [F8 · 2026-12-01] **Yarım kalan koşunun tek satırlık izi.**
 *
 * ## Neden var
 *
 * `TeamRunStore.record` koşu **bitince** yazılır. Uygulama koşu ortasında
 * öldürülürse (Android bellek baskısı, kullanıcı uygulamayı süpürgeyle
 * kapatması, süreç çökmesi) geriye **hiçbir şey** kalmaz: koşu listesinde
 * görünmez, ofiste görünmez, kullanıcı "ne oldu?" sorusunun cevabını bulamaz.
 * Bu, F8'in son ve tek eksik maddesiydi: *"nerede kaldım" bilgisi + açılışta
 * gösterim*.
 *
 * ## Neden `run.json` değil, ayrı küçük dosya
 *
 * Her turun sonunda yazılıyor (koşu başına ~4 satır). `run.json` yalnız bitmiş
 * koşunun **sonucudur**; yarım koşuya sonuç yazmak, olmayan bir kararı
 * varmış gibi göstermek olurdu. Ayrı dosya silinince geriye yanlış bir kayıt
 * kalmaz.
 *
 * ## Neden saf (dosya yok)
 *
 * `State <-> JSON` çevirisi burada; disk işleri `TeamRunStore`'da. Böylece
 * ayrıştırma JVM testinde dosya sistemi olmadan sınanıyor — `ClaimMatrixCodec`
 * ve `CouncilTimelineCodec` ile aynı kalıp.
 */
object RunJournal {

    /** Yazıldığı an itibarıyla koşunun durumu. Hepsi *gözlem*, tahmin değil. */
    data class Entry(
        val runId: String,
        val teamId: String,
        val teamName: String,
        /** Tamamlanan tur sayısı (0 = ilk tur başladı, henüz bitmedi). */
        val round: Int,
        val roundsPlanned: Int,
        val tokensUsed: Int,
        /** En son yazım anı (epoch ms) — "ne zaman kesildi" sorusunun cevabı. */
        val atMs: Long,
        val phase: String,
    ) {
        /**
         * Listede tek satır. "nerede kaldı" üç bilgiyle cevaplanır: kaçıncı tur,
         * kaç jeton harcanmış, ne zaman. Süre **yazılmaz** — süre ölçüm değil,
         * çağıran tarafta biçimlendirilir (dil bilmez kural: çekirdek cümle
         * kurmaz, kimlik verir).
         */
        fun isStale(nowMs: Long): Boolean = atMs <= 0L || nowMs - atMs > MAX_AGE_MS
    }

    /**
     * Bundan eski izler gösterilmez ve temizlenir. 7 gün: bir hafta önce
     * kesilmiş koşuyu "şimdi devam et" diye sunmak yanlış olur — kayıt defteri
     * çürümesin (bkz. `HATA-DEFTERI` kuralı: bayat kayıt, sessiz yalan).
     */
    const val MAX_AGE_MS: Long = 7L * 24 * 60 * 60 * 1000

    fun encode(e: Entry): String = JSONObject().apply {
        put("v", 1)
        put("runId", e.runId)
        put("teamId", e.teamId)
        put("teamName", e.teamName)
        put("round", e.round)
        put("roundsPlanned", e.roundsPlanned)
        put("tokensUsed", e.tokensUsed)
        put("atMs", e.atMs)
        put("phase", e.phase)
    }.toString()

    /**
     * Bozuk/eski biçim → `null`, istisna **yok**: bu bir kurtarma yolu, tehlike
     * anında çalışır. Burada patlayan bir ayrıştırıcı, kurtarmaya çalıştığı
     * koşudan daha çok zarar verir.
     */
    fun decode(text: String?): Entry? {
        if (text.isNullOrBlank()) return null
        return runCatching {
            val o = JSONObject(text)
            val runId = o.optString("runId")
            if (runId.isBlank()) return null
            if (o.optInt("v", 0) != 1) return null
            Entry(
                runId = runId,
                teamId = o.optString("teamId"),
                teamName = o.optString("teamName"),
                round = o.optInt("round"),
                roundsPlanned = o.optInt("roundsPlanned"),
                tokensUsed = o.optInt("tokensUsed"),
                atMs = o.optLong("atMs"),
                phase = o.optString("phase"),
            )
        }.getOrNull()
    }
}
