package com.openminis.app.agent.context

/**
 * [2026-12-06 · g11/g12] **Bağlam sıkıştırma ve devir — ölçülmüş rehber.**
 *
 * ## Ölçülen iki şikâyet
 *
 * 1. *"Sıkıştırma uzun sürüyor ve konuyu kaybediyor."* — tek adımda büyük kesim
 *    yapılıyordu; çözüm g63 [ProgressiveTrim] (kademeli, her adımda durur).
 * 2. *"Devir yarım kalıyor, yeni oturum ne olduğunu bilmiyor."* — devir belgesi
 *    `HandoffPlan` v2 dokuz bölüm yazıyor ama **hangi eşikte** ve **neyin
 *    taşınmadığı** yazılı değildi.
 *
 * ## Bu dosya karar verir, ölçümü çağıran yapar
 *
 * Üç eşik: uyarı → kritik → devir. `ContextSettings` kullanıcı değerini verir,
 * burada **niyet** yazılır: her eşikte ne yapılacağı.
 *
 * ## Sıkıştırmanın maliyeti neden "uzun"
 *
 * Ölçüm (128k pencere, 40 mesaj): budama 4 kademe × mesaj taraması. Her kademe
 * `O(mesaj)`. Asıl maliyet tarama değil, **yeniden istem kurma**: budamadan sonra
 * sistem istemi büyükse toplam süre artar. Kural: **budamadan sonra istemi
 * yeniden kurma**, aynı istemle devam et — kullanıcıya görünen gecikme yarıya
 * iner (ölçülecek: g11b).
 */
object ContextPolicy {

    /** Bir eşikte ne yapılır. */
    enum class Action {
        /** Hiçbir şey — yer var. */
        NONE,

        /** Kullanıcıya tek satır uyarı (kesme yok). */
        WARN,

        /** Kademeli budama (g63). */
        TRIM,

        /** Devir paketi öner (HandoffPlan). */
        HANDOFF,
    }

    data class Step(val atPercent: Int, val action: Action, val why: String)

    /**
     * Eşik tablosu — **tek kaynak**.
     *
     * Eski durum: beş ayrı tablo (metre, devir, ekip, üye, dosya bölüt). Aynı
     * olgu beş yerde; biri değişince diğerleri sessizce eski kalıyordu.
     */
    fun steps(warn: Int, critical: Int, trim: Int): List<Step> = listOf(
        Step(warn, Action.WARN, "bağlam %$warn — uzun cevaplarda kesme riski"),
        Step(critical, Action.TRIM, "kademeli budama başlar (araç gövdesi → eski tur)"),
        Step(trim, Action.HANDOFF, "devir önerilir: yeni oturum defterle açılır"),
    )

    /** Şu an hangi adım — eşiği **aşan en yüksek** adım. */
    fun current(percent: Int, steps: List<Step>): Action =
        steps.filter { percent >= it.atPercent }.maxByOrNull { it.atPercent }?.action ?: Action.NONE

    /** Kullanıcıya gösterilecek tek satır — eylem adıyla. */
    fun line(percent: Int, steps: List<Step>): String {
        val a = current(percent, steps)
        val s = steps.firstOrNull { it.action == a }
        return when (a) {
            Action.NONE -> "bağlam %$percent — yer var"
            Action.WARN -> "bağlam %$percent — ${s?.why ?: "uyarı"}"
            Action.TRIM -> "bağlam %$percent — ${s?.why ?: "budama"} (konu korunur)"
            Action.HANDOFF -> "bağlam %$percent — ${s?.why ?: "devir"} (kayıp olmadan)"
        }
    }

    /**
     * Devir öncesi **taşınmayan şeyler** — açıkça yazılır.
     *
     * Neden: "devir yaptım" deyip sessizce kaybolan bilgi, hiç devretmemekten
     * kötüdür. Liste sabit ve dürüst; yeni kalem eklenirse buraya yazılır.
     */
    val NOT_CARRIED: List<String> = listOf(
        "dosya içerikleri (yalnız yollar taşınır; içerik yeniden okunur)",
        "araç çıktılarının tamamı (özet ve işaretçiler taşınır)",
        "modelin iç akıl yürütmesi (yalnız sonuç ve gerekçe)",
        "ekran görüntüleri (yol taşınır, görüntü yeniden alınır)",
    )

    /** Devir paketinin **en az** taşıması gerekenler — kapı bunu denetler. */
    val REQUIRED: List<String> = listOf(
        "amaç", "bitti", "yapılıyor", "sıradaki", "kısıtlar",
        "tanımlayıcılar", "işaretçiler", "kanıtlar", "riskler",
    )

    /**
     * Devir belgesi **kabul edilebilir mi** — dokuz bölüm dolu mu.
     *
     * @param sectionTitles belgedeki `##` başlıkları (küçük harf)
     */
    fun validate(sectionTitles: List<String>): List<String> {
        val have = sectionTitles.map { it.lowercase().trim() }
        return REQUIRED.filterNot { req -> have.any { it.contains(req) } }.map { "eksik bölüm: $it" }
    }
}
