package com.openminis.app.data

/**
 * [2026-12-05 · g35] **Bağlam eşikleri — TEK KAYNAK.**
 *
 * ## Neden bu dosya var
 *
 * Ölçüm (2026-12-05): aynı kavram **beş ayrı dosyada** ayrı ayrı yazılıydı:
 *
 * | Yer | Sabit | Değer |
 * |---|---|---|
 * | `ContextUsageHint.WARNING_FRACTION` | gösterge uyarı bandı | 0.70 |
 * | `ContextUsageHint.CRITICAL_FRACTION` | gösterge kritik bandı | 0.80 |
 * | `ContextTrimPlanner.TRIGGER_SHARE` | ıskartacı tetiği | 0.90 |
 * | `HandoffPlan.SUGGEST_FRACTION` | oturum devri önerisi | 0.70 |
 * | `ChairDossier.COMPACT/HANDOFF` | başkan dosyası | 0.70 / 0.90 |
 * | `HelperRunner.WRAPUP_FRACTION` | alt ajan sarmalaması | 0.85 |
 * | `TeamContextBudget` | üye bütçesi | 0.60/0.75/0.85/0.95 |
 *
 * Değerler **bugün** çelişmiyor. Tehlike başka: biri değişince diğerleri
 * sessizce eski kalır ve kimse fark etmez — bu depoda bir kez yaşandı
 * (gösterge pencereye bölüyordu, ıskartacı rezerve). O yüzden kural:
 *
 * > **Aynı kavram iki yerde yaşıyorsa, sayı burada yaşar.**
 *
 * ## Neden delegasyon, neden silme değil
 *
 * Mevcut sabitler **silinmedi**; buraya delege edildi (`const val` delege
 * edemez, o yüzden `val` oldular). Sebep: kullanıcı davranışı bu turda
 * değişmesin — bu bir *kaynak birleştirme* işi, ayar değişikliği değil.
 * Davranışı değiştirmek isteyen tek yerden değiştirir.
 *
 * ## Neden bazıları bilerek farklı
 *
 * - **0.85 sarmalama** ≠ 0.90 ıskarta: ilki *zaman* bütçesi (dakika), ikincisi
 *   *jeton* bütçesi. Aynı sayıya zorlamak, birini yanlış yere oturtmak olurdu.
 * - **üye bütçesi 0.60/0.75/0.85/0.95** dört kademe: gösterge iki kademe,
 *   çünkü üye kartında çubuk değil renk var.
 *
 * Ayrım **kodda** yazılı olsun diye her sabitin yanına birim/amaç yazıldı;
 * test (`ContextThresholdsTest`) sıralamayı ve kapsamı denetler.
 */
object ContextThresholds {

    // ── Gösterge (kullanıcının gördüğü bantlar) ────────────────────────────

    /** Gösterge sarıya döner. Ölçü: kullanıcı bu noktadan sonra "yer azalıyor" der. */
    const val METER_WARNING = 0.70

    /** Gösterge kırmızıya döner. */
    const val METER_CRITICAL = 0.80

    // ── Oturum ─────────────────────────────────────────────────────────────

    /**
     * Oturum devri (handoff) önerisi. Gösterge uyarı bandıyla **aynı** olması
     * bilinçli: kullanıcı sarıyı gördüğü anda devir seçeneğini de görsün.
     */
    const val HANDOFF_SUGGEST = METER_WARNING

    /** Iskartacı tetiği (geçmiş budanır). Devirden sonra: devir önce denenir. */
    const val TRIM_TRIGGER = 0.90

    // ── Başkan dosyası (ekip) ──────────────────────────────────────────────

    /** Dosya kısalır (ham satırlar dosyada kalır). */
    const val DOSSIER_COMPACT = METER_WARNING

    /** Dosya yeni nesle geçer (g1 → g2). */
    const val DOSSIER_HANDOFF = TRIM_TRIGGER

    // ── Alt ajan ───────────────────────────────────────────────────────────

    /**
     * Sarmalama (teslim yazma) **zaman** bütçesinin bu oranında başlar.
     *
     * 0.85, 0.90'dan **küçük** olmalı: sarmalama ıskartadan önce başlamalı,
     * yoksa "yaz" talimatı geçmişi budanmış bir bağlamla verilir.
     */
    /**
     * [g41 · 2026-12-06] Alt ajan sarmalama oranı — **[WorkerSpec] türetir**.
     *
     * Önceden burada 0.85, `HelperRunner`'da ayrıca 0.20/90sn/180sn sabitleri
     * vardı; ekip üyesi tarafı üçüncü bir set kullanıyordu. Aynı olgunun üç
     * tanımı → biri değişince diğerleri sessizce eski kalır. Artık tek kaynak.
     */
    const val WRAPUP = 1.0 - com.openminis.app.agent.team.WorkerSpec.WRAPUP_FRACTION

    // ── Üye bütçesi (ekip) ─────────────────────────────────────────────────

    /** Üyeye "bağlam doluyor" notu eklenir. */
    const val MEMBER_NOTICE = 0.60

    /** Üyeye kısıt hatırlatılır (kısa cevap). */
    const val MEMBER_TIGHT = 0.75

    /** Cevap rezervi kontrol edilir; sığmıyorsa tur atlanır. */
    const val MEMBER_RESERVE_CHECK = 0.85

    /** Baskı olayı: oda + ofis şeridi + timeline. */
    const val MEMBER_PRESSURE = 0.95

    /**
     * Bir eşiğin geçerli olup olmadığını **tek yerden** söyler.
     *
     * Neden: iki ayrı dosyada `>= 0.70` ve `> 0.70` yazmak, tam eşikte iki
     * farklı davranış üretir; kullanıcı "neden bazen çalışıyor" diye sorar.
     * Kural: **dahil** (`>=`).
     */
    fun atLeast(fraction: Double, threshold: Double): Boolean = fraction >= threshold

    /** Yüzde gösterimi — ekran ve rapor aynı yuvarlamayı kullansın. */
    fun percent(fraction: Double): Int = Math.round(fraction * 100).toInt()
}
