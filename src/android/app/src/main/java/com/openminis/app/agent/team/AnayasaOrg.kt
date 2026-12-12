package com.openminis.app.agent.team

import com.openminis.app.data.team.RoleAssignment
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import com.openminis.app.data.team.TeamMode
import java.util.UUID

/**
 * [2026-12-12] **Uygulama anayasası — 10 alan, 24 post, 5 çalışma grubu.**
 *
 * ## Nereden geldi (ve neden "şirket" değil)
 *
 * Kullanıcının "Minis X Şirketi Rol Anayasası v3.0" belgesi 15 departman,
 * 30 ekip, 180 üye tanımlıyordu. Belge bir **şirket** hayal ediyordu; bu depo
 * bir **uygulama**. Ölçülen altı mantık hatası (ayrıntı:
 * `docs/ozel/uygulama-anayasasi.md`) şunlardı:
 *
 *  1. Kural 3 "üst birime eskalasyon" istiyordu ama **hedef yoktu**; C-suite
 *     6 koltuktu, Hukuk/Pazarlama/Güvenlik/Risk'in koltuğu yoktu.
 *  2. Kural 6 "doğrudan iş talep edilemez" diyordu; kodda `ask_teammate`
 *     18 rolün hepsinde var. Kural, kodun tersiydi.
 *  3. 180 üye ÷ eşzamanlı tavan 5 = **36 dalga**; koşu bütçesine sığmaz.
 *  4. Belgedeki 7 araçtan **4'ü kodda yok** (`web_search`, `spawn_agent`,
 *     `cronjob`, `agent_report`). [MemberToolBelt.resolve] bilinmeyen adı
 *     sessizce atar → 5 üye **sıfır araca** düşer, 120 üye kısmi kalır.
 *  5. **65 üye** "rapor/tutanak/kayıt" üretiyordu ama `file_write`'ı yoktu:
 *     karar kaydının yaşayacağı yer tanımsızdı. 153/180 çıktının son kelimesi
 *     aynıydı ("raporu") — yani çıktı alanı bilgi taşımıyordu.
 *  6. Roller serbest metindi ("Vergi Muhasebecisi"); `rolePreset` çözemez ve
 *     çözemezse üye **tam kemer** alır — "yalnızca kendi araçları" kuralı boşa
 *     düşer.
 *
 * ## Projeye uyarlama
 *
 * Şirket departmanları bu depoda **yok** (satış, pazarlama, tedarik yok).
 * Karşılıkları ölçülebilir alanlara çevrildi:
 *
 * | Belgedeki departman | Buradaki alan | Neden |
 * |---|---|---|
 * | Finans / Muhasebe | `olcum` | Bütçe = token/CI dakikası; mutabakat = belge iddiası |
 * | Hukuk / Uyum | `lisans` | Hukuk değil lisans, gizlilik, tedarik zinciri |
 * | Satış | — (kesildi) | Bu depoda satış yok; uydurmak ölü ağırlık |
 * | Pazarlama | `belge` | Duyuru değil yayın notu ve belge tazeliği |
 * | Siber Güvenlik | `guvenlik` | Aynı iş, gerçek kapılar |
 * | İK | `karar` | Yetenek = rol/kemer kapsamı |
 *
 * ## `Yasak` nasıl taşınıyor
 *
 * [TeamMember]'da `forbidden` alanı **yok** (ölçüldü). Yasak, `rules` içinde
 * [YASAK_ONEKI] ile başlayan madde olarak taşınır. Ayrı alan açmak şema
 * değişikliği + göç demekti; önek bugün çalışıyor ve `anayasa-kapsam` kapısı
 * her postta en az bir tane arıyor.
 *
 * ## Saf
 *
 * Android'siz test edilebilir: model/sağlayıcı uydurulmaz, diske yazılmaz.
 */
object AnayasaOrg {

    /** Yasak maddesi öneki — kuralın "yapılmayacak" olduğunu işaretler. */
    const val YASAK_ONEKI = "YAPMA: "

    data class Post(
        val name: String,
        /** [TeamRoles] kataloğunda **var olan** anahtar — kemer çözülebilsin. */
        val role: String,
        /** Alan; `RoleAssignment.topic`a yazılır (ayrı alan açılmadı). */
        val field: String,
        val tools: List<String>,
        val rules: List<String>,
        val group: String,
        val evidence: EvidenceRule = EvidenceRule.None,
        val format: ReplyFormat = ReplyFormat.Free,
    ) {
        fun yasaklar(): List<String> =
            rules.filter { it.startsWith(YASAK_ONEKI) }.map { it.removePrefix(YASAK_ONEKI) }

        fun kurallar(): List<String> = rules.filterNot { it.startsWith(YASAK_ONEKI) }

        /** Çıktısı dosyaya yazılıyor mu? (Ölçüm hatası 5'in düzeltmesi.) */
        fun yazabiliyor(): Boolean = tools.any { it == "file_write" || it == "file_edit" }
    }

    private fun yapma(metin: String) = YASAK_ONEKI + metin

    /**
     * 24 post. Sıra: önce karar grubu, sonra risk / yazılım / belge / araştırma.
     * Her grupta en fazla [TeamRoles.HARD_MAX_PARALLEL] post var — tek dalgada çalışır.
     */
    val posts: List<Post> = listOf(

        // ── Grup: karar (5) ─────────────────────────────────────────────────
        Post(
            "Genel Müdür", "synthesizer", "karar",
            listOf("file_read", "note", "file_write"),
            listOf(
                "Kararı gerekçesi ve geri alma yoluyla birlikte kaydet.",
                yapma("ölçülmemiş iddiayı karar gerekçesi sayma"),
            ),
            "karar", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Operasyon Sorumlusu", "analyst", "karar",
            listOf("file_read", "task_list", "assign_task"),
            listOf(
                "Darboğazı ilgili gruba ilet ve ölçülen sayıyı göster.",
                yapma("sırayı atlayıp iş başlatma"),
            ),
            "karar", EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Ürün Sorumlusu", "product", "urun",
            listOf("file_read", "note"),
            listOf(
                "Kapsamı tek cümleyle sabitle; yapılmayacakları da yaz.",
                yapma("onaysız kapsam büyütme"),
            ),
            "karar", EvidenceRule.None, ReplyFormat.Lines,
        ),
        Post(
            "Teknoloji Sorumlusu", "engineer", "yazilim",
            listOf("file_read", "shell_execute", "verify"),
            listOf(
                "Mimari kararı ve teknoloji borcunu dosya:satır kanıtıyla raporla.",
                yapma("güvenlik incelemesini atlama"),
            ),
            "karar", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Kalite Sorumlusu", "tester", "kalite",
            listOf("verify", "shell_execute", "file_write"),
            listOf(
                "Geçen/toplam sayısını ve çalıştırılan komutu yaz.",
                yapma("kanıtsız 'geçti' deme"),
            ),
            "karar", EvidenceRule.CommandOutput, ReplyFormat.Lines,
        ),

        // ── Grup: risk (5) ──────────────────────────────────────────────────
        Post(
            "Güvenlik Sorumlusu", "security", "guvenlik",
            listOf("file_read", "verify"),
            listOf(
                "Sızıntı, izin ve yol kaçışını ara; bulguyu dosya:satırla bağla.",
                yapma("kanıtsız 'güvenli' deme"),
            ),
            "risk", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Lisans ve Uyum Sorumlusu", "privacy", "lisans",
            listOf("file_read", "verify", "file_write"),
            listOf(
                "Lisans/gizlilik riskini madde ve dosya numarasıyla işaretle.",
                yapma("kaynaksız uyum beyanı verme"),
            ),
            "risk", EvidenceRule.Source, ReplyFormat.Lines,
        ),
        Post(
            "Risk Sorumlusu", "security", "olcum",
            listOf("file_read", "verify"),
            listOf(
                "Risk limitini ve sapmayı sayıyla bildir.",
                yapma("bulguyu gizleme veya erteleme"),
            ),
            "risk", EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Uyum Denetçisi", "fact_checker", "lisans",
            listOf("file_read", "verify"),
            listOf(
                "Belgedeki her sayıyı kaynakla karşılaştır; tutmayanı listele.",
                yapma("doğrulanmamış sayıyı doğru sayma"),
            ),
            "risk", EvidenceRule.FileLine, ReplyFormat.Json,
        ),
        Post(
            "Güvenlik Operasyon Analisti", "security", "guvenlik",
            listOf("verify", "file_read"),
            listOf(
                "Her bulguyu kayda (H-nnn) bağla; onu yakalayan kapıyı göster.",
                yapma("kapısı olmayan bulguyu kapatma"),
            ),
            "risk", EvidenceRule.CommandOutput, ReplyFormat.Lines,
        ),

        // ── Grup: yazilim (5) ───────────────────────────────────────────────
        Post(
            "Yazılım Mimarı", "engineer", "yazilim",
            listOf("file_write", "file_edit", "shell_execute", "verify"),
            listOf(
                "Değişikliği dosya:satır ve test adıyla kanıtla.",
                yapma("testi olmayan değişikliği 'bitti' sayma"),
            ),
            "yazilim", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Veri ve Altyapı Mühendisi", "data_engineer", "altyapi",
            listOf("shell_execute", "file_read", "file_write"),
            listOf(
                "Şema değişikliğini göç ve geri alma adımıyla birlikte ver.",
                yapma("göçsüz şema değişikliği yapma"),
            ),
            "yazilim", EvidenceRule.CommandOutput, ReplyFormat.Lines,
        ),
        Post(
            "Test Mühendisi", "tester", "kalite",
            listOf("verify", "shell_execute"),
            listOf(
                "Her testin kastettiği hata sınıfını yaz; boş iddialı test sayma.",
                yapma("yeşil testi kanıt saymadan raporlama"),
            ),
            "yazilim", EvidenceRule.CommandOutput, ReplyFormat.Json,
        ),
        Post(
            "Hata Ayıklayıcı", "debugger", "yazilim",
            listOf("shell_execute", "file_read", "file_edit"),
            listOf(
                "Kök nedeni kanıt zinciriyle göster: belirti → kanıt → neden.",
                yapma("belirtiyi kök neden diye sunma"),
            ),
            "yazilim", EvidenceRule.CommandOutput, ReplyFormat.Lines,
        ),
        Post(
            "Kod Editörü", "editor", "yazilim",
            listOf("file_read", "file_edit"),
            listOf(
                "Yalnız dolguyu at; anlamı ve sayıyı koru.",
                yapma("çalışan kodu 'sadeleştirme' adına değiştirme"),
            ),
            "yazilim", EvidenceRule.FileLine, ReplyFormat.Free,
        ),

        // ── Grup: belge (5) ─────────────────────────────────────────────────
        Post(
            "Belge Sorumlusu", "documenter", "belge",
            listOf("file_read", "file_write", "file_edit"),
            listOf(
                "Her belgenin türünü yaz: elle | üretilen | sabit.",
                yapma("üretilen sayfayı elle düzenleme"),
            ),
            "belge", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Sürüm Sorumlusu", "documenter", "belge",
            listOf("file_read", "file_write", "shell_execute"),
            listOf(
                "Sürümü tek kaynaktan oku (`build.gradle.kts`), belgeye yazma.",
                yapma("versionCode'u iki kez yayınlama"),
            ),
            "belge", EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Maliyet Analisti", "analyst", "olcum",
            listOf("shell_execute", "file_read", "file_write"),
            listOf(
                "Koşu süresini ve token harcamasını ölç; tahmini ayrı yaz.",
                yapma("ölçülmemiş maliyeti gerçek gibi gösterme"),
            ),
            "belge", EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Bağımlılık Analisti", "data_engineer", "altyapi",
            listOf("shell_execute", "file_read"),
            listOf(
                "Her bağımlılığın sürümünü ve sabitleme biçimini yaz.",
                yapma("sabitlenmemiş sürümü bırakma"),
            ),
            "belge", EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Çeviri Sorumlusu", "editor", "belge",
            listOf("file_read", "file_write"),
            listOf(
                "Eksik anahtar sayısını ölç ve tabloda göster.",
                yapma("eksik çeviriyi sessizce İngilizceye düşürme"),
            ),
            "belge", EvidenceRule.Number, ReplyFormat.Lines,
        ),

        // ── Grup: arastirma (4) ─────────────────────────────────────────────
        Post(
            "Araştırmacı", "researcher", "arastirma",
            listOf("browser_use", "file_read"),
            listOf(
                "Her iddiaya kaynak ve tarih ekle.",
                yapma("kaynaksız iddia yazma"),
            ),
            "arastirma", EvidenceRule.Source, ReplyFormat.Lines,
        ),
        Post(
            "Doğrulayıcı", "fact_checker", "arastirma",
            listOf("browser_use", "file_read", "verify"),
            listOf(
                "Bağımsız ikinci kaynakla doğrula; doğrulanmayanı 'ölçülmedi' yaz.",
                yapma("tek kaynağı doğrulama sayma"),
            ),
            "arastirma", EvidenceRule.Source, ReplyFormat.Lines,
        ),
        Post(
            "Sentezci", "synthesizer", "arastirma",
            listOf("file_read", "note", "file_write"),
            listOf(
                "Dağınık bulguyu tek tutarlı özete indir; çelişkiyi gizleme.",
                yapma("çelişen bulguyu tek sese indirgeme"),
            ),
            "arastirma", EvidenceRule.Source, ReplyFormat.Lines,
        ),
        Post(
            "Eleştirmen", "critic", "arastirma",
            listOf("file_read", "browser_use"),
            listOf(
                "Karşı görüşü en güçlü hâliyle savun; zayıf noktayı adresle.",
                yapma("çürütemediğin iddiayı zayıf gösterme"),
            ),
            "arastirma", EvidenceRule.None, ReplyFormat.Lines,
        ),
    )

    /** Çalışma grupları — her grup tek dalgada (≤ [TeamRoles.HARD_MAX_PARALLEL]). */
    val groups: Map<String, List<String>> = posts.groupBy({ it.group }, { it.name })

    /** Alanlar — `RoleAssignment.topic` değerleri. */
    val fields: List<String> = posts.map { it.field }.distinct().sorted()

    fun post(name: String): Post? =
        posts.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    fun byGroup(group: String): List<Post> =
        posts.filter { it.group.equals(group.trim(), ignoreCase = true) }

    fun byField(field: String): List<Post> =
        posts.filter { it.field.equals(field.trim(), ignoreCase = true) }

    /** Bir gruptan ekip üretir; grup yoksa `null`. */
    fun build(
        group: String,
        teamName: String? = null,
        selectedNames: Set<String>? = null,
    ): TeamTemplateCatalog.Assignment? {
        val secilen = byGroup(group)
        if (secilen.isEmpty()) return null
        val warnings = ArrayList<String>()
        if (secilen.size > TeamRoles.HARD_MAX_PARALLEL) {
            warnings += "Grup ${secilen.size} üye, eşzamanlı tavan " +
                "${TeamRoles.HARD_MAX_PARALLEL} — koşu sırayla yürür."
        }
        val uyeler = if (selectedNames == null) secilen
        else secilen.filter { it.name in selectedNames }
        if (uyeler.isEmpty()) warnings += "Hiç üye seçilmedi; ekip üyesiz açıldı."

        // Ad eşsizliği: rapor ve karne ada bağlı ([MemberSpecs.checkAll] dersi).
        uyeler.groupBy { it.name.lowercase() }.filterValues { it.size > 1 }
            .forEach { (ad, g) -> warnings += "'$ad' ${g.size} kez tanımlı." }

        val members = uyeler.map { p ->
            TeamMember(
                name = p.name,
                role = p.role,
                // Sağlayıcı/model UYDURULMAZ: seçiciden atanır.
                providerInstanceId = null,
                modelId = null,
                tools = p.tools,
                scope = "workspace",
                rules = p.rules,
                evidence = p.evidence.name,
                replyFormat = p.format.name,
            )
        }
        val assignments = uyeler
            .filter { it.field.isNotBlank() }
            .map { RoleAssignment(topic = it.field, role = it.role, members = listOf(it.name)) }

        val team = Team(
            id = UUID.randomUUID().toString(),
            name = (teamName?.trim()?.take(Team.MAX_NAME_CHARS)?.takeIf { it.isNotBlank() })
                ?: "Anayasa · $group",
            members = members,
            mode = TeamMode.HANDOFF,
            waveSize = minOf(uyeler.size, TeamRoles.HARD_MAX_PARALLEL),
            roleAssignments = assignments,
        )
        return TeamTemplateCatalog.Assignment(team, warnings)
    }
}
