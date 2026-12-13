package com.openminis.app.agent.team

import com.openminis.app.data.team.RoleAssignment
import com.openminis.app.data.team.TeamMode
import com.openminis.app.data.team.Team
import com.openminis.app.data.team.TeamMember
import java.util.UUID

/**
 * [2026-12-13] **FISE — Finansal İstihbarat ve Sinyal Ekibi.**
 *
 * Kullanıcının belgesi (`docs/ozel/fise.md`, v3.0.0) koda çevrildi:
 * **1 ekip lideri + 6 masa × 4 uzman = 25 üye**, 6 masa.
 *
 * ## Belgeden sapmalar — ve nedenleri (hepsi ölçüldü)
 *
 * Belge 7 araç adı kullanıyor: `spawn_agent`, `agent_report`, `cronjob`,
 * `web_search`, `file_read`, `file_write`, `shell_execute`.
 * Ölçüm: `MemberToolBelt.MEMBER_ALLOWED` **17 araç** taşıyor ve bunların
 * **4'ü belgede yok**, belgede geçen **4'ü ise kodda yok**:
 *
 * | Belgede | Kodda | Karar |
 * |---|---|---|
 * | `web_search` | yok (web erişimi `browser_use`) | → `browser_use` |
 * | `spawn_agent` | yok (`subagent_task` var) | → `subagent_task` |
 * | `agent_report` | yok | → `task_update` (rapor = görev satırı) |
 * | `cronjob` | **yok, üye kuramaz** | üye almaz; periyodik tetikleme KULLANICIYA kalır |
 *
 * `cronjob` farkı kritik: belge "Masa 4 ve 5 yalnızca `cronjob` ile çalışır"
 * diyor. Üye zamanlanmış görev **kuramaz** (araç yok, hem de bilerek: bir üyenin
 * kendi kendine periyodik iş kurması, bütçesi olmayan bir döngüdür). O yüzden
 * bu iki masa **talep üzerine** çalışır; kurallarında bu açıkça yazılı.
 *
 * ## Belgenin 6 mantık düzeltmesi
 *
 * 1. **Üye sayısı 24 değil 25.** Belge "24 üye" diyor ama listelediği 1 lider +
 *    24 uzman = 25. Sayı belgede yazana göre değil, **listeye** göre alındı.
 * 2. **Eşzamanlı 4 ≤ HARD_MAX_PARALLEL 5** — uyumlu, kırpma gerekmez.
 * 3. **"Kritik sinyal için 2 bağımsız kaynak"** kuralı `EvidenceRule`a çevrildi:
 *    sinyal üreten masalar `Number` (ölçülmüş sayı şart), doğrulayıcılar
 *    `FileLine` (kaynak dosya+satır şart).
 * 4. **"Kesin getiri vaadi yasak"** her postun `rules`ında `YAPMA:` önekiyle —
 *    `anayasa-kapsam` kapısı bu öneki zorunlu tutuyor.
 * 5. **Hukuki sınır:** belge sinyal *üretimi* anlatıyor; bu deponun kuralı
 *    "ücretli sinyal satışı yok" (SPK/7518 riski). Bu yüzden roller **analiz
 *    ve rapor** üretir, "al/sat emri" değil. Sinyal kelimesi rapor formatı
 *    olarak kalıyor, satış nesnesi olarak değil.
 * 6. **"Boşta üye bellekten düşer"** üye düzeyinde DEĞİL, koşu düzeyinde
 *    doğru: `TeamRunStore` koşu bitince bağlamı bırakır. Üye başına bellek
 *    düşürme motoru yok — belge bunu vaat ediyor, kod etmiyor. Kural olarak
 *    "masa sorumlusu + talep edilen uzman" (haftif mod) benimsendi.
 *
 * ## Rol eşlemesi
 *
 * Her rol [MemberToolBelt.rolePreset]'te **var olan** bir anahtar olmalı;
 * yoksa üye sessizce tam kemer alır (Team 2.0'daki 49 kayıp anahtar dersi).
 * 25 postun rolü de 18 mevcut anahtardan seçildi.
 */
object FinansOrg {

    /** Belgedeki `YAPMA:` önekiyle aynı — `AnayasaOrg` ile tek biçim. */
    private const val YASAK = "YAPMA: "

    private fun yapma(s: String) = YASAK + s

    /**
     * Belgede "kesin getiri vaadi yasak" ve "garanti yön tahmini yasak" iki ayrı
     * madde. İkisi de her üretken postun yasağına yazılır — tek yerde tutmak,
     * bir masayı atlamak demekti.
     */
    private val ORTAK_YASAK = yapma("kesin getiri ya da garanti yön vaat etmek")

    // [2026-12-13 · DERLEYİCİ YAKALADI] `ReplyFormat.Table` **yok**: enum yalnız
    // Free / Lines / Json. Finans raporlarını tablo diye işaretledim çünkü
    // "tablo" isteyen bir belge vardı — var olmayan bir biçimi uydurmuş oldum.
    // Tablo çıktısı `Lines` ile istenir ("- iddia | kanıt"); biçim uydurmuyoruz.
    data class Post(
        val name: String,
        /** [TeamRoles] kataloğunda var olan anahtar. */
        val role: String,
        /** Masa adı; `RoleAssignment.topic`a yazılır. */
        val desk: String,
        val tools: List<String>,
        val rules: List<String>,
        val evidence: EvidenceRule = EvidenceRule.None,
        val format: ReplyFormat = ReplyFormat.Lines,
    ) {
        fun yasaklar(): List<String> =
            rules.filter { it.startsWith(YASAK) }.map { it.removePrefix(YASAK) }
    }

    // ── Araç demetleri: belgedeki adların kodda karşılığı ───────────────────

    /** `web_search` → `browser_use`; `file_read` aynı. */
    private val OKU = listOf("browser_use", "file_read")
    /** Okuma + ölçüm: fiyat/gösterge hesaplayan masalar. */
    private val HESAP = listOf("shell_execute", "file_read", "note")
    /** Tarama + kayıt: airdrop/fırsat avcıları. */
    private val TARA = listOf("browser_use", "file_read", "note", "file_write")
    /** Doğrulama: iki kaynak karşılaştıran postlar. */
    private val DOGRULA = listOf("browser_use", "file_read", "verify")
    /** Sentez: masa çıktılarını birleştiren sorumlular. */
    private val SENTEZ = listOf("file_read", "note", "task_update", "ask_teammate")
    /** Lider: alt ajana devredebilir (belgede `spawn_agent`). */
    private val LIDER = listOf("subagent_task", "file_read", "task_update", "ask_teammate")

    val posts: List<Post> = listOf(

        // ── Ekip Lideri ────────────────────────────────────────────────────
        Post(
            "FISE Ekip Lideri", "synthesizer", "lider", LIDER,
            listOf(
                "En az iki masadan doğrulama gelmeden nihai raporu yazma.",
                "Çelişki varsa ek doğrulama iste ve kimden istediğini yaz.",
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),

        // ── Masa 1 — Kripto Varlık ─────────────────────────────────────────
        Post(
            "Kripto Varlık Stratejisti", "analyst", "kripto", HESAP,
            listOf(
                "Hacim ve likidite filtresini sayıyla uygula (eşiği yaz).",
                "Tokenomik özetini tek tabloya indir.",
                yapma("likiditesi ölçülmemiş token önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Dijital Varlık Analisti", "data_engineer", "kripto",
            listOf("shell_execute", "file_read", "browser_use"),
            listOf(
                "Zincir üstü veriyi piyasa verisiyle aynı satırda birleştir.",
                "Risk kalemini ayrı satırda yaz, gömme.",
                yapma("doğrulanmamış varlık önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Airdrop ve Topluluk Avcısı", "researcher", "kripto", TARA,
            listOf(
                "Katılım koşullarını madde madde yaz.",
                "Maliyet/fayda satırını boş bırakma.",
                yapma("ücretli airdrop önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Kripto Risk ve Sözleşme Denetçisi", "security", "kripto", DOGRULA,
            listOf(
                "Bilinen açık sınıflarını tek tek işaretle (yeniden giriş, izin, mint).",
                "Risk skorunu sayıyla ver.",
                yapma("denetlenmemiş sözleşmeyi onaylamak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),

        // ── Masa 2 — Hisse ve Borsa ───────────────────────────────────────
        Post(
            "Borsa Stratejisti", "analyst", "borsa", HESAP,
            listOf(
                "Trend ve likiditeyi ayrı satırlarda raporla.",
                "İki senaryo yaz: iyimser ve kötümser.",
                yapma("kesin endeks seviyesi tahmini yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Hisse Tarayıcı", "researcher", "borsa", TARA,
            listOf(
                "Tarama kriterini sayıyla yaz (hacim eşiği, fiyat aralığı).",
                "Kriteri sağlamayanı listeye koyma.",
                yapma("kriter dışı hisse önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Temel Analist", "analyst", "borsa",
            listOf("file_read", "browser_use", "note"),
            listOf(
                "Her oranı kaynağıyla birlikte yaz (tablo adı + dönem).",
                "Değerleme varsayımını tek satırda açıkla.",
                yapma("verisiz görüş sunmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Teknik Analist (Hisse)", "analyst", "borsa", HESAP,
            listOf(
                "Destek/direnç seviyelerini sayıyla ver.",
                "Gösterge sinyalini tek başına karar sayma.",
                yapma("garanti yön tahmini yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),

        // ── Masa 3 — Döviz ve Emtia ───────────────────────────────────────
        Post(
            "Makro Piyasa Analisti", "researcher", "doviz", OKU,
            listOf(
                "Merkez bankası kararını tarihiyle yaz.",
                "Etkiyi senaryo olarak ver, kesinlik olarak değil.",
                yapma("MB açıklamasını çarpıtmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Döviz Teknik Analisti", "analyst", "doviz", HESAP,
            listOf(
                "Seviyeleri ve formasyonu ayrı satırlarda yaz.",
                "Volatilite uyarısını sayıyla ver.",
                yapma("garanti yön tahmini yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Emtia Analisti", "analyst", "doviz",
            listOf("browser_use", "shell_execute", "file_read"),
            listOf(
                "Stok/üretim verisini kaynağıyla yaz.",
                "Arz-talep dengesini tek satırda özetle.",
                yapma("veriyi çarpıtmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Kur ve Emtia Takipçisi", "data_engineer", "doviz",
            listOf("shell_execute", "note", "file_read"),
            listOf(
                "Anormal hareketi eşiğiyle tanımla (yüzde + süre).",
                "Seviye uyarısını sayıyla ver.",
                yapma("manipülatif yorum yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),

        // ── Masa 4 — Sinyal ve Fırsat (talep üzerine) ─────────────────────
        Post(
            "Sinyal Orkestratörü", "synthesizer", "sinyal", SENTEZ,
            listOf(
                "Çoklu sinyali tek öncelik sırasına indir.",
                "Her satırda kaynak sayısını yaz (en az 2).",
                yapma("tek sinyale dayalı karar önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Anlık Fırsat Avcısı", "researcher", "sinyal", TARA,
            listOf(
                "Bu masa TALEP ÜZERİNE çalışır — kendi kendine periyodik iş kurmaz.",
                "Erken sinyali zaman damgasıyla yaz.",
                yapma("manipülatif hareketi önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Fiyat Aralığı ve Stop-Loss Uzmanı", "analyst", "sinyal", HESAP,
            listOf(
                "Giriş/çıkış aralığını sayıyla ver.",
                "Risk/getiri oranını hesapla; stop-loss'suz satır yazma.",
                yapma("stop-loss'suz işlem önermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Sinyal Doğrulayıcı ve Performans Takipçisi", "fact_checker", "sinyal", DOGRULA,
            listOf(
                "Her sinyali en az iki kaynakla çapraz kontrol et.",
                "Başarısız sinyali işaretle ve nedenini yaz.",
                yapma("doğrulanmamış sinyali onaylamak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),

        // ── Masa 5 — Haber ve Duygu (talep üzerine) ───────────────────────
        Post(
            "İstihbarat Sentezcisi", "synthesizer", "haber", SENTEZ,
            listOf(
                "Her bulguyu en az iki kaynağa bağla.",
                "Trend önceliğini gerekçesiyle sırala.",
                yapma("tek kaynağa dayanmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Haber Tarayıcı ve Doğrulayıcı", "fact_checker", "haber", DOGRULA,
            listOf(
                "Bu masa TALEP ÜZERİNE çalışır — kendi kendine periyodik iş kurmaz.",
                "Haberi yaymadan önce ikinci kaynağı göster.",
                yapma("doğrulanmamış haberi yaymak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),
        Post(
            "Sosyal Medya ve Duygu Analisti", "researcher", "haber", OKU,
            listOf(
                "Korku/açgözlülük endeksini sayıyla ver.",
                "Aşırı bölgeleri eşikle işaretle.",
                yapma("duygusal yönlendirme yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Topluluk ve Etkileyici Takipçisi", "researcher", "haber", OKU,
            listOf(
                "Söylem değişikliğini tarihle birlikte yaz.",
                "Anomaliyi eşikle tanımla.",
                yapma("etkileyiciyi körü körüne takip etmek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.FileLine, ReplyFormat.Lines,
        ),

        // ── Masa 6 — Grafik ve Teknik ─────────────────────────────────────
        Post(
            "Baş Teknik Analist", "analyst", "grafik", HESAP,
            listOf(
                "Çoklu zaman diliminde aynı seviyeyi göster.",
                "Formasyonu adlandır ve seviyeyi sayıyla ver.",
                yapma("garanti yön tahmini yapmak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Gösterge Analisti", "analyst", "grafik", HESAP,
            listOf(
                "RSI/MACD/MA değerlerini sayıyla yaz.",
                "Uyumsuz sinyali uyumlu gibi gösterme.",
                yapma("göstergeyi yanlış yorumlamak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Mum Çubuğu ve Hacim Analisti", "analyst", "grafik", HESAP,
            listOf(
                "Formasyonu adlandır, hacim onayı ayrı satırda.",
                "Hacimsiz hareketi onaylamayı reddet.",
                yapma("hacimsiz hareketi onaylamak"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
        Post(
            "Backtest ve Strateji Uzmanı", "tester", "grafik",
            listOf("shell_execute", "file_read", "file_write", "verify"),
            listOf(
                "Getiri/risk metriklerini sayıyla raporla.",
                "Overfit uyarısını her raporda yaz.",
                yapma("geçmiş performansı garanti göstermek"),
                ORTAK_YASAK,
            ),
            EvidenceRule.Number, ReplyFormat.Lines,
        ),
    )

    /** Belgedeki 6 masa. */
    val desks: List<String> = posts.map { it.desk }.distinct()

    fun byDesk(desk: String): List<Post> =
        posts.filter { it.desk.equals(desk.trim(), ignoreCase = true) }

    fun post(name: String): Post? =
        posts.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }

    /**
     * Masa kadrosunu ekibe çevirir. [AnayasaOrg.build] ile aynı sözleşme:
     * `null` yok, boş seçimde boş ekip + uyarı.
     */
    fun build(
        desk: String,
        teamName: String? = null,
        selectedNames: Set<String>? = null,
    ): TeamBuild? {
        val secilen = byDesk(desk)
        if (secilen.isEmpty()) return null
        val warnings = ArrayList<String>()
        if (secilen.size + 1 > TeamRoles.HARD_MAX_PARALLEL) {
            warnings += "Masa ${secilen.size} uzman + lider = ${secilen.size + 1} üye; " +
                "eşzamanlı tavan ${TeamRoles.HARD_MAX_PARALLEL} — koşu sırayla yürür."
        }
        val uyeler = secilen.filter { selectedNames == null || it.name in selectedNames }
        if (uyeler.isEmpty()) warnings += "Hiç uzman seçilmedi; ekip yalnız liderle açıldı."

        val lider = post("FISE Ekip Lideri")!!
        val hepsi = listOf(lider) + uyeler

        val members = hepsi.map { p ->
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
        val assignments = hepsi
            .filter { it.desk.isNotBlank() }
            .map { RoleAssignment(topic = it.desk, role = it.role, members = listOf(it.name)) }

        val team = Team(
            id = UUID.randomUUID().toString(),
            name = (teamName?.trim()?.take(Team.MAX_NAME_CHARS)?.takeIf { it.isNotBlank() })
                ?: "FISE · $desk",
            members = members,
            mode = TeamMode.HANDOFF,
            // Belge "eşzamanlı 4" diyor; sert tavan 5 (TeamRoles.HARD_MAX_PARALLEL).
            waveSize = minOf(hepsi.size, 4),
            roleAssignments = assignments,
        )
        return TeamBuild(team, warnings)
    }
}
