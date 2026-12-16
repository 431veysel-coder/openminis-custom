// ============================================================================
//  OpenMinis City v5 — 22 · Ayarlar (şema + doğrulama + arama)
//  Kural: her ayarın başlığı, YARDIM metni, türü, varsayılanı ve sınırı vardır.
//  Geçersiz değer sessizce kırpılmaz — REDDEDİLİR ve nedenini söyler.
//  Varsayılanlar `default` kaynağıyla işaretlenir; değişen ayrı listelenir.
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class, kotlin.ExperimentalStdlibApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class SettingSection { GENERAL, CITY, SIMULATION, MEMBERS, MODELS, CONCURRENCY, ROOMS, COMPLAINTS, NOTIFICATIONS, DATA, ADVANCED }

@Serializable
enum class SettingKind { BOOLEAN, INTEGER, DECIMAL, TEXT, CHOICE, DURATION }

@Serializable
data class SettingDef(
    val key: String,
    val section: SettingSection,
    val title: String,
    val help: String,
    val kind: SettingKind,
    val default: String,
    val min: Double? = null,
    val max: Double? = null,
    val choices: List<String> = emptyList(),
    val unit: String? = null,
    /** Gelişmiş ayar: ana ekranda değil, "Gelişmiş" katmanında gösterilir. */
    val advanced: Boolean = false,
)

@Serializable
data class SettingEntry(
    val key: String,
    val value: String,
    /** "default" | "user" | "env" */
    val source: String = "default",
    val updatedAt: Instant? = null,
)

object SettingsBook {

    private fun b(key: String, section: SettingSection, title: String, help: String, default: Boolean = false, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.BOOLEAN, default.toString(), advanced = adv)

    private fun i(key: String, section: SettingSection, title: String, help: String, default: Int, min: Double = 0.0, max: Double = 1000.0, unit: String? = null, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.INTEGER, default.toString(), min, max, unit = unit, advanced = adv)

    private fun d(key: String, section: SettingSection, title: String, help: String, default: Double, min: Double, max: Double, unit: String? = null, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.DECIMAL, default.toString(), min, max, unit = unit, advanced = adv)

    private fun t(key: String, section: SettingSection, title: String, help: String, default: String, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.TEXT, default, advanced = adv)

    private fun c(key: String, section: SettingSection, title: String, help: String, default: String, choices: List<String>, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.CHOICE, default, choices = choices, advanced = adv)

    private fun dur(key: String, section: SettingSection, title: String, help: String, defaultSeconds: Int, min: Double = 0.0, max: Double = 604_800.0, adv: Boolean = false) =
        SettingDef(key, section, title, help, SettingKind.DURATION, defaultSeconds.toString(), min, max, unit = "sn", advanced = adv)

    /** Bütün ayarların tek listesi. Sıra = ekran sırası. */
    val defs: List<SettingDef> = listOf(
        // ── GENEL ──
        c("gen.language", SettingSection.GENERAL, "Dil", "Arayüz dili. Değişiklik sonraki açılışta etkin olur.", "tr", listOf("tr", "en")),
        c("gen.theme", SettingSection.GENERAL, "Tema", "Açık, koyu veya sistem.", "system", listOf("light", "dark", "system")),
        b("gen.showOnboarding", SettingSection.GENERAL, "İlk açılış kılavuzu", "Uygulama ilk açıldığında 5 adımlı tanıtımı göster.", true),
        i("gen.fontScale", SettingSection.GENERAL, "Yazı boyutu (%)", "Arayüz yazı boyutu ölçeği.", 100, 80.0, 150.0, unit = "%"),
        c("gen.dateFormat", SettingSection.GENERAL, "Tarih biçimi", "Günlük ve olay kayıtlarında tarih.", "dd.MM.yyyy", listOf("dd.MM.yyyy", "yyyy-MM-dd")),
        c("gen.accent", SettingSection.GENERAL, "Vurgu rengi", "Düğmelerin, seçili sekmelerin ve bağlantıların rengi.", "default", listOf("default", "violet", "green", "amber", "rose", "teal")),
        b("gen.compact", SettingSection.GENERAL, "Sıkı yerleşim", "Liste satırlarının dikey boşluğunu azaltır; ekrana daha çok satır sığar.", false),

        // ── ŞEHİR ──
        c("city.timezone", SettingSection.CITY, "Saat dilimi", "İş saatleri ve enerji hesabında kullanılır.", "Europe/Istanbul", listOf("Europe/Istanbul", "UTC", "system")),
        i("city.workStartHour", SettingSection.CITY, "İş başlangıcı (saat)", "Vatandaşlar bu saatten önce iş alamaz.", 9, 0.0, 23.0, unit = "saat"),
        i("city.workEndHour", SettingSection.CITY, "İş bitişi (saat)", "Bu saatten sonra üretilmiş iş verilmez; dinlenme önceliklidir.", 17, 0.0, 23.0, unit = "saat"),
        b("city.showFloorLabels", SettingSection.CITY, "Kat etiketleri", "Haritada kat numaralarını göster.", true),
        b("city.showRoomNames", SettingSection.CITY, "Oda adları", "Haritada oda adlarını göster.", true),
        b("city.showInteriors", SettingSection.CITY, "İç mekân nesneleri", "Bir odaya girince nesneleri ve etkileşimleri göster.", true),

        // ── SİMÜLASYON ──
        dur("sim.tickSeconds", SettingSection.SIMULATION, "Tick aralığı", "Simülasyon bir adımının süresi. Kısa = canlı, uzun = pil dostu.", 1, 1.0, 60.0),
        b("sim.autoStart", SettingSection.SIMULATION, "Otomatik başlat", "Uygulama açılınca motor kendiliğinden başlasın.", true),
        i("sim.energyDrainPerHour", SettingSection.SIMULATION, "Enerji tükenmesi (saat)", "Çalışırken saatte düşen enerji puanı.", 12, 1.0, 100.0),
        i("sim.energyRestPerHour", SettingSection.SIMULATION, "Enerji toparlanması (saat)", "Dinlenirken saatte gelen enerji puanı.", 20, 1.0, 100.0),
        i("sim.maxTasksPerTick", SettingSection.SIMULATION, "Tick başına en fazla iş", "Bir adımda en fazla kaç iş dağıtılır.", 8, 1.0, 100.0, adv = true),
        b("sim.autoPauseOnBudget", SettingSection.SIMULATION, "Bütçe aşılınca duraklat", "Ekip bütçesi aşılınca ekibi duraklat ve uyarı üret.", true),

        // ── ÜYELER ──
        i("members.defaultMaxParallel", SettingSection.MEMBERS, "Üye başına eşzamanlı iş", "Rolünde değer yoksa bir üyeye verilebilecek en fazla açık iş.", 1, 1.0, 8.0, unit = "iş"),
        i("members.minEnergyToWork", SettingSection.MEMBERS, "Çalışmak için asgari enerji", "Bu puanın altındaki üyeye yeni iş verilmez.", 20, 0.0, 100.0, unit = "puan"),
        b("members.avatarShowTeamEmblem", SettingSection.MEMBERS, "Avatar takım rozeti", "Avatarın köşesinde takım armasını göster.", true),
        b("members.avatarShowStatusRing", SettingSection.MEMBERS, "Avatar durum halkası", "Avatar çerçevesi durumu (meşgul/boşta/acil) göstersin.", true),
        c("members.avatarSize", SettingSection.MEMBERS, "Avatar boyutu", "Kişi listesindeki avatar çapı.", "md", listOf("sm", "md", "lg")),
        c("members.assignmentPolicy", SettingSection.MEMBERS, "Dağıtım kuralı", "İş dağıtımında hangi ölçüt ağır bassın.", "balanced", listOf("balanced", "skills_first", "role_first", "least_loaded")),
        b("members.reassignOnLeave", SettingSection.MEMBERS, "İzindeyken yeniden ata", "İzne ayrılan üyenin açık işlerini uygun başkasına devret.", false),

        // ── MODELLER ──
        b("models.showOnlySelected", SettingSection.MODELS, "Yalnız seçili modeller", "Model listesinde varsayılan olarak yalnız seçilenleri göster.", false),
        b("models.requireSingleAccountPerMember", SettingSection.MODELS, "Üye başına tek koltuk", "Bir üyeye yalnız bir model koltukla atanabilsin.", false),
        i("models.overloadWarning", SettingSection.MODELS, "Koltuk uyarı eşiği", "Bir koltukta bu sayıdan fazla üye varsa uyarı ver.", 3, 1.0, 100.0, unit = "üye"),
        c("models.defaultPurpose", SettingSection.MODELS, "Varsayılan amaç", "Yeni atamada model için varsayılan kullanım amacı.", "REASONING", listOf("REASONING", "CODING", "ANALYSIS", "PLANNING", "COMMUNICATION", "VISION", "TOOL_USE")),
        b("models.probeOnStart", SettingSection.MODELS, "Açılışta yokla", "Sağlayıcı sağlık yoklamasını uygulama açılışında yap.", false),
        dur("models.probeTimeoutSeconds", SettingSection.MODELS, "Yoklama zaman aşımı", "Tek model yoklamasının en fazla süresi.", 10, 1.0, 120.0, adv = true),
        b("models.useFreeFirst", SettingSection.MODELS, "Önce ücretsiz", "Ücretsiz olduğu DOĞRULANMIŞ modeller öncelikli listelensin.", false),

        // ── EŞZAMANLILIK ──
        i("concurrency.maxMembers", SettingSection.CONCURRENCY, "Eşzamanlı üye tavanı", "Aynı anda çalışabilecek tur sayısı. Artınca bekleyen hemen başlar.", 8, 1.0, 32.0, unit = "tur"),
        i("concurrency.perTeam", SettingSection.CONCURRENCY, "Ekip başına tavan", "Tek ekipten aynı anda en fazla kaç tur.", 4, 1.0, 32.0, unit = "tur"),
        i("concurrency.perProvider", SettingSection.CONCURRENCY, "Sağlayıcı başına tavan", "Tek sağlayıcıya aynı anda en fazla kaç istek.", 4, 1.0, 32.0, unit = "istek"),
        i("concurrency.maxQueued", SettingSection.CONCURRENCY, "Kuyruk tavanı", "Bekleyebilecek en fazla iş.", 100, 0.0, 10000.0, unit = "iş"),
        c("concurrency.queuePolicy", SettingSection.CONCURRENCY, "Kuyruk sırası", "Kuyruktaki işler hangi sırayla başlar.", "FIFO", listOf("FIFO", "PRIORITY", "SHORTEST_FIRST")),

        // ── ODALAR ──
        i("rooms.maxRounds", SettingSection.ROOMS, "En fazla tur", "Konsey/tartışma/çoklu model odasında tur tavanı.", 3, 1.0, 10.0, unit = "tur"),
        b("rooms.requireEvidence", SettingSection.ROOMS, "Kanıt zorunlu", "Odada verilen sonuç ham kanıt taşımıyorsa kabul etme.", true),
        b("rooms.saveTranscript", SettingSection.ROOMS, "Konuşma kaydı", "Oda konuşmaları zaman çizelgesine yazılsın.", true),
        i("rooms.voteQuorumPercent", SettingSection.ROOMS, "Oy yetersayısı (%)", "Konsey kararı için oy verenlerin oranı.", 50, 1.0, 100.0, unit = "%"),
        b("rooms.autoCloseOnConsensus", SettingSection.ROOMS, "Uzlaşınca kapat", "Çoklu model odası görüş birliğine varınca kendiliğinden kapansın.", true),

        // ── ŞİKAYETLER ──
        b("complaints.requireDetail", SettingSection.COMPLAINTS, "Ayrıntı zorunlu", "Şikayet başvurusunda ayrıntı alanı boş bırakılamasın.", true),
        dur("complaints.escalateAfter", SettingSection.COMPLAINTS, "Otomatik yükseltme süresi", "Bu süre açık kalan şikayet yükseltilsin (0 = kapalı).", 172800, 0.0, 2_592_000.0),
        i("complaints.defaultSla", SettingSection.COMPLAINTS, "Hedef çözüm süresi (saat)", "Şikayetin hedef kapanma süresi.", 48, 1.0, 720.0, unit = "saat"),
        b("complaints.allowAnonymous", SettingSection.COMPLAINTS, "Anonim başvuru", "Başvuran adı gizlenebilsin.", false),

        // ── BİLDİRİM ──
        b("notify.budgetAlert", SettingSection.NOTIFICATIONS, "Bütçe uyarısı", "Bütçe eşiği aşılınca bildirim.", true),
        b("notify.complaintAssigned", SettingSection.NOTIFICATIONS, "Şikayet atandı", "Bir şikayet üye atandığında bildirim.", true),
        b("notify.complaintOverdue", SettingSection.NOTIFICATIONS, "Geciken şikayet", "Hedef süreyi aşan şikayet için bildirim.", true),
        b("notify.roomDecision", SettingSection.NOTIFICATIONS, "Oda kararı", "Bir odada karar çıktığında bildirim.", true),
        b("notify.providerFailed", SettingSection.NOTIFICATIONS, "Sağlayıcı hatası", "Model yoklaması başarısız olunca bildirim.", true),
        b("notify.sound", SettingSection.NOTIFICATIONS, "Ses", "Bildirimlerde ses çal.", false, adv = true),

        // ── VERİ ──
        b("data.autoSave", SettingSection.DATA, "Otomatik kaydet", "Her tick sonrası durumu diske yaz.", true),
        dur("data.saveIntervalSeconds", SettingSection.DATA, "Kaydetme aralığı", "Otomatik kaydetme sıklığı.", 30, 1.0, 3600.0, adv = true),
        i("data.eventHistoryLimit", SettingSection.DATA, "Olay geçmişi", "Bellekte tutulacak en fazla olay kaydı.", 300, 10.0, 5000.0, unit = "kayıt"),
        b("data.exportOnClose", SettingSection.DATA, "Kapanırken dışa aktar", "Uygulama kapanırken durumu dışa aktar.", false, adv = true),

        // ── GELİŞMİŞ ──
        b("adv.debugOverlay", SettingSection.ADVANCED, "Hata ayıklama katmanı", "Tick süresi ve kuyruk sayılarını ekranda göster.", false, adv = true),
        b("adv.motionEnabled", SettingSection.ADVANCED, "Hareket animasyonları", "Avatar kayma animasyonu (420 ms). Kapalıysa anında zıplar.", true, adv = true),
        b("adv.strictEvidence", SettingSection.ADVANCED, "Sıkı kanıt kapısı", "Sayı içeren her sonuçta ham çıktı zorunlu olsun.", true, adv = true),
        i("adv.logLevel", SettingSection.ADVANCED, "Günlük ayrıntısı", "0=sessiz 1=hata 2=uyarı 3=bilgi 4=ayrıntı.", 2, 0.0, 4.0, adv = true),
    )

    private val byKey: Map<String, SettingDef> by lazy { defs.associateBy { it.key } }

    /**
     * Motora GERÇEKTEN bağlı ayarlar. Listede olmayan ayar ekranda "henüz motora bağlanmadı"
     * etiketiyle görünür (uydurma yok: çalışmayan düğmeyi çalışıyor gibi göstermeyiz).
     * Kapsam kapısı: bu küme dışında kalan anahtar sayısı `v5-denetim.py`'de raporlanır.
     */
    val wiredKeys: Set<String> = setOf(
        // eşzamanlılık (ConcurrencySettings)
        "concurrency.maxMembers", "concurrency.perTeam", "concurrency.perProvider",
        "concurrency.maxQueued", "concurrency.queuePolicy",
        // odalar
        "rooms.maxRounds", "rooms.voteQuorumPercent", "rooms.requireEvidence", "rooms.saveTranscript", "rooms.autoCloseOnConsensus",
        // genel (ekran)
        "gen.language", "gen.theme", "gen.showOnboarding", "gen.fontScale", "gen.dateFormat",
        "gen.accent", "gen.compact",
        // şehir (motor + gez)
        "city.timezone", "city.workStartHour", "city.workEndHour", "city.showFloorLabels", "city.showRoomNames", "city.showInteriors",
        // simülasyon (motor config)
        "sim.tickSeconds", "sim.autoStart", "sim.energyDrainPerHour", "sim.energyRestPerHour", "sim.maxTasksPerTick", "sim.autoPauseOnBudget",
        // üyeler (dağıtım + avatar)
        "members.defaultMaxParallel", "members.minEnergyToWork", "members.avatarShowTeamEmblem", "members.avatarShowStatusRing",
        "members.avatarSize",
        "members.assignmentPolicy", "members.reassignOnLeave",
        // modeller (pano + yoklama)
        "models.showOnlySelected", "models.requireSingleAccountPerMember", "models.overloadWarning", "models.defaultPurpose",
        "models.probeOnStart", "models.probeTimeoutSeconds", "models.useFreeFirst",
        // şikayetler
        "complaints.requireDetail", "complaints.escalateAfter", "complaints.defaultSla", "complaints.allowAnonymous",
        // bildirimler
        "notify.budgetAlert", "notify.complaintAssigned", "notify.complaintOverdue", "notify.roomDecision",
        "notify.providerFailed", "notify.sound",
        // veri
        "data.autoSave", "data.saveIntervalSeconds", "data.eventHistoryLimit", "data.exportOnClose",
        // gelişmiş
        "adv.debugOverlay", "adv.motionEnabled", "adv.strictEvidence", "adv.logLevel",
    )

    fun isWired(key: String): Boolean = key in wiredKeys

    fun def(key: String): SettingDef? = byKey[key]

    /** Bölümlere göre gruplanmış tanımlar (boş bölüm listelenmez). */
    fun sections(): List<Pair<SettingSection, List<SettingDef>>> =
        SettingSection.entries.map { sec -> sec to defs.filter { it.section == sec } }.filter { it.second.isNotEmpty() }

    /** Şemanın kendisi tutarlı mı? (kapı bunu koşar) */
    fun validateDefs(): List<String> {
        val bad = mutableListOf<String>()
        val keys = defs.map { it.key }
        val dup = keys.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        if (dup.isNotEmpty()) bad += "tekrarlanan anahtar: ${dup.joinToString(", ")}"
        defs.forEach { d0 ->
            if (d0.key.isBlank()) bad += "boş anahtar"
            if (d0.title.isBlank()) bad += "${d0.key}: başlık boş"
            if (d0.help.isBlank()) bad += "${d0.key}: yardım metni boş"
            if (d0.kind == SettingKind.CHOICE && d0.choices.isEmpty()) bad += "${d0.key}: CHOICE ama seçenek yok"
            if (d0.kind == SettingKind.CHOICE && d0.default !in d0.choices) bad += "${d0.key}: varsayılan '${d0.default}' seçeneklerde yok"
            if (d0.min != null && d0.max != null && d0.min > d0.max) bad += "${d0.key}: min > max"
            val v = validate(d0, d0.default)
            if (v is Outcome.Err) bad += "${d0.key}: varsayılan geçersiz — ${v.message}"
        }
        return bad
    }

    /** Tek değeri doğrula ve normalize et. Hata nedeni tek cümledir. */
    fun validate(d: SettingDef, raw: String): Outcome<String> {
        val v = raw.trim()
        return when (d.kind) {
            SettingKind.BOOLEAN -> if (v == "true" || v == "false") Outcome.Ok(v) else
                err("SETTING_BOOLEAN", "${d.key}: true/false olmalı, verilen '$raw'")
            SettingKind.INTEGER, SettingKind.DURATION -> {
                val n = v.toIntOrNull() ?: return err("SETTING_INTEGER", "${d.key}: tam sayı olmalı, verilen '$raw'")
                if (d.min != null && n < d.min) return err("SETTING_RANGE", "${d.key}: en az ${d.min.toInt()}, verilen $n")
                if (d.max != null && n > d.max) return err("SETTING_RANGE", "${d.key}: en çok ${d.max.toInt()}, verilen $n")
                Outcome.Ok(n.toString())
            }
            SettingKind.DECIMAL -> {
                val n = v.toDoubleOrNull() ?: return err("SETTING_DECIMAL", "${d.key}: sayı olmalı, verilen '$raw'")
                if (n.isNaN() || n.isInfinite()) return err("SETTING_DECIMAL", "${d.key}: sonlu sayı olmalı")
                if (d.min != null && n < d.min) return err("SETTING_RANGE", "${d.key}: en az ${d.min}, verilen $n")
                if (d.max != null && n > d.max) return err("SETTING_RANGE", "${d.key}: en çok ${d.max}, verilen $n")
                Outcome.Ok(n.toString())
            }
            SettingKind.CHOICE -> if (v in d.choices) Outcome.Ok(v) else
                err("SETTING_CHOICE", "${d.key}: seçenekler ${d.choices.joinToString("/")}, verilen '$raw'")
            SettingKind.TEXT -> if (v.isNotEmpty()) Outcome.Ok(v) else err("SETTING_EMPTY", "${d.key}: boş olamaz")
        }
    }

    /** Ham değer → ekranda gösterilecek metin. */
    fun display(d: SettingDef, value: String): String = when (d.kind) {
        SettingKind.BOOLEAN -> if (value == "true") "açık" else "kapalı"
        SettingKind.DURATION -> "${value} ${d.unit ?: "sn"}"
        else -> if (d.unit != null) "$value ${d.unit}" else value
    }

    /** Değeri değiştir: doğrular, kaynağı "user" yapar. Geçersizse değer LİSTEYE GİRMEZ. */
    fun put(values: Map<String, SettingEntry>, key: String, raw: String, now: Instant = Instant.now()): Outcome<Map<String, SettingEntry>> {
        val d = byKey[key] ?: return err("SETTING_UNKNOWN", "bilinmeyen ayar: $key")
        return when (val v = validate(d, raw)) {
            is Outcome.Err -> v
            is Outcome.Ok -> Outcome.Ok(values + (key to SettingEntry(key, v.value, "user", now)))
        }
    }

    fun get(values: Map<String, SettingEntry>, key: String): String =
        values[key]?.value ?: byKey[key]?.default ?: ""

    fun bool(values: Map<String, SettingEntry>, key: String): Boolean = get(values, key) == "true"
    fun int(values: Map<String, SettingEntry>, key: String): Int = get(values, key).toIntOrNull() ?: 0
    fun double(values: Map<String, SettingEntry>, key: String): Double = get(values, key).toDoubleOrNull() ?: 0.0

    /** Varsayılana dön: kayıt kaldırılır, `get` yeniden varsayılanı döner. */
    fun reset(values: Map<String, SettingEntry>, key: String): Map<String, SettingEntry> = values - key

    /** Varsayılandan farklı ayarlar (ekranda "değiştirildi" işareti). */
    fun changed(values: Map<String, SettingEntry>): List<SettingEntry> =
        values.values.filter { e -> byKey[e.key]?.default != e.value }.sortedBy { it.key }

    /** Arama: anahtar, başlık, yardım, bölüm adı üzerinde. */
    fun search(query: String): List<SettingDef> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return defs.filter { d ->
            d.key.lowercase().contains(q) || d.title.lowercase().contains(q) ||
                d.help.lowercase().contains(q) || d.section.name.lowercase().contains(q)
        }
    }

    /** Tüm ayarların varsayılan haritası. */
    fun defaults(): Map<String, SettingEntry> = defs.associate { it.key to SettingEntry(it.key, it.default, "default") }

    /** Ayarları markdown tablosu olarak dışa aktar (kılavuz üretimi için). */
    fun exportMarkdown(): String = buildString {
        sections().forEach { (sec, list) ->
            appendLine("### ${sec.name}")
            appendLine()
            appendLine("| Ayar | Anahtar | Varsayılan | Açıklama |")
            appendLine("|---|---|---|---|")
            list.forEach { d ->
                appendLine("| ${d.title}${if (d.advanced) " (gelişmiş)" else ""} | `${d.key}` | ${display(d, d.default)} | ${d.help} |")
            }
            appendLine()
        }
    }
}
