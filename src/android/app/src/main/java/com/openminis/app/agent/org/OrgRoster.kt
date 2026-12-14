package com.openminis.app.agent.org

/**
 * [2026-12-14] **Kadro — her alan için ekip, her ekibe lider, her üyeye alt ajan.**
 *
 * ## Kullanıcının isteği
 *
 * *"her alan için üye her alan için ekip olmalı; her ekip kendi alanında üyeler
 * beslenmeli, rolleri kuralları buna göre olmalı, araçları buna göre olmalı,
 * şemada da belirtilmeli. Planlayıcı ekibi için roller belirleyelim, üyeler
 * belirleyelim. Ekipler arası sinerji, her ekibe özel lideri, tüm ekiplerin
 * lideri, şemada görünümleri, karşılıkları diyagramda. Alt ajanlar ile
 * ilişkileri üyelerin."*
 *
 * ## Neden ayrı dosya
 *
 * `OrgSchema` **yapıyı** tutar (kutu, konum, bağ). Kadro **içeriği** tutar
 * (kim, hangi rol, hangi kural, hangi araç, kime delege eder). İkisini tek
 * dosyaya koymak `sorumluluk` kapısının kırmızı yakaladığı sınıf: iki
 * sorumluluk, tek dosya.
 *
 * ## Rol anahtarları — uydurma yok
 *
 * Her `role` alanı `TeamRoles` kataloğunda **var olan** 18 anahtardan biri
 * olmak zorunda. Uydurma anahtar üyeyi "genel" kemere düşürür ve güvenlik
 * üyesi tam yetkiyle çalışır — bu depoda ölçülmüş bir hata sınıfı (bkz.
 * `TeamTemplateCatalog` KDoc'u). `OrgRosterTest` bunu zorunlu tutar.
 *
 * ## Lider — iki düzey
 *
 * 1. **Ekip lideri**: her ekibin bir `leader` üyesi var. İşi alır, üyelerin
 *    çıktısını inceler (`TeamRework` ile kabul / gerekçeli red).
 * 2. **Tüm ekiplerin lideri**: `OrgSchema`'daki `genel-yonetici` düğümü.
 *    Karar mercii **değil** — sırayı kurar, çakışmayı işaretler, çözmez.
 *
 * ## Alt ajan ilişkisi
 *
 * Bir üye işi bölüp `subagent_task` ile **alt ajan** çalıştırabilir. Burada
 * yalnız **hangi işi delege ettiği** yazılı: alt ajanın kendi kimliği yoktur,
 * üyenin kimliği altında koşar. `subagents` boşsa üye delege etmez — bu bir
 * eksik değil, tercih (herkes delege ederse denetim izi kaybolur).
 *
 * ## Sinerji — doğrudan çağrı değil
 *
 * `synergy` listesi "bu ekiple ortak iş yapar" demek; **doğrudan çağrı yetkisi
 * vermez**. Çağrı her zaman Planlayıcı üzerinden yürür (n² bağ çökmesini
 * önleyen kural). Şemada `SYNERGY` bağı bu yüzden kesikli ve "planlayıcı
 * üzerinden" etiketlidir.
 */
object OrgRoster {

    /**
     * Alt ajan tanımı — üyenin delege ettiği iş.
     *
     * @param handles tek cümle: neyi devralır
     */
    data class SubAgent(val name: String, val role: String, val handles: String)

    /**
     * Tek üye.
     *
     * @param rules emir kipi, tek cümle — `TeamMember.rules` ile aynı biçim
     * @param tools üyenin kemeri; `MemberToolBelt` anahtarlarıyla uyumlu
     */
    data class Member(
        val name: String,
        val role: String,
        val rules: List<String> = emptyList(),
        val tools: List<String> = emptyList(),
        val subagents: List<SubAgent> = emptyList(),
    ) {
        val delegates: Boolean get() = subagents.isNotEmpty()
    }

    /**
     * Alan + ekip.
     *
     * @param field bu ekibin **alanı** (`yazilim`, `finans`, `tasarim`…)
     * @param leader ekip lideri — `members` içinde **de olmalı**
     * @param synergy ortak iş yapılan ekip kimlikleri (doğrudan çağrı değil)
     */
    data class TeamSpec(
        val id: String,
        val field: String,
        val leader: Member,
        val members: List<Member>,
        val synergy: List<String> = emptyList(),
        /** Geniş mod ise hangi Anayasa grubunun büyük kadrosu. */
        val wideOf: String? = null,
    ) {
        /** Lider + üyeler; lider listede yoksa **iki kez** sayılmaz. */
        val roster: List<Member>
            get() = if (members.any { it.name == leader.name }) members
            else listOf(leader) + members

        val size: Int get() = roster.size
        val subagentCount: Int get() = roster.sumOf { it.subagents.size }
    }

    // ── 0 · PLANLAMA ────────────────────────────────────────────────────
    //
    // Kullanıcı: *"planlayıcı ekibi için roller belirleyelim, üyeler belirleyelim."*
    // Dört aşama (çözümle → böl → eşle → eleştir) korunur; üstüne **lider** ve
    // **kaynak planlayıcı** eklenir. Lider olmadan işi kimin kabul edeceği
    // belirsizdi; kaynak planlayıcı olmadan "hangi araçla yapılacak" plana
    // yazılmıyordu.
    private val planlama = TeamSpec(
        id = "planlayici",
        field = "planlama",
        leader = Member(
            name = "Plan Lideri",
            role = "synthesizer",
            rules = listOf(
                "Planı sen kapatırsın: her parça bir ekibe ve bir kabul ölçütüne bağlanmadan plan bitmiş sayılmaz.",
                "Gerekçesiz red yasak — reddederken kusuru tek cümlede yaz.",
                "Kendi işini plana yazma; lider planı yapar, planı yürütmez.",
            ),
            tools = listOf("file_read", "task_update", "assign_task", "ask_teammate"),
            subagents = listOf(
                SubAgent("Parça Denetçisi", "reviewer", "her parçanın tek başına bitirilebilir olup olmadığını denetler"),
            ),
        ),
        members = listOf(
            Member(
                name = "İş Çözümleyici",
                role = "analyst",
                rules = listOf(
                    "Kapsamı tek cümleye, kısıtları madde listesine indir.",
                    "Yapılmayacakları da yaz — kapsamı büyütmek plan değil.",
                ),
                tools = listOf("file_read", "browser_use", "note"),
                subagents = listOf(
                    SubAgent("Kapsam Tarayıcısı", "researcher", "istekte geçen dosya ve ekran adlarını repoda arar"),
                ),
            ),
            Member(
                name = "Görev Bölücü",
                role = "synthesizer",
                rules = listOf(
                    "Her parça tek başına bitirilebilir olmalı; bağımlılığı `dependsOn` ile yaz.",
                    "Parça sayısını eşzamanlı tavanla karşılaştır, sırayı ona göre kur.",
                ),
                tools = listOf("file_read", "note", "task_update", "assign_task"),
            ),
            Member(
                name = "Ekip Eşleştirici",
                role = "product",
                rules = listOf(
                    "Atamayı karnedeki benzer işe göre yap; gerekçeyi tek satırda yaz.",
                    "Hiçbir üye yoksa atamayı boş bırak, uydurma atama yapma.",
                ),
                tools = listOf("file_read", "task_update", "assign_task", "ask_teammate"),
            ),
            Member(
                name = "Kaynak Planlayıcı",
                role = "researcher",
                rules = listOf(
                    "Her parçaya gereken **araçları** yaz; araçsız parça plana girmez.",
                    "Ölçülmemiş süre/bütçe yazma — süre yalnız geçmiş koşulardan gelir.",
                ),
                tools = listOf("file_read", "browser_use", "note"),
                subagents = listOf(
                    SubAgent("Araç Kâşifi", "researcher", "parçaya uygun aracı `tools/` altında arar"),
                ),
            ),
            Member(
                name = "Plan Eleştirmeni",
                role = "critic",
                rules = listOf(
                    "Planı çürütmeye çalış: hangi parça belirsiz, hangi bağımlılık eksik.",
                    "En az iki somut kusur yaz; genel kanı ('iyi görünüyor') kusur değil.",
                ),
                tools = listOf("file_read", "browser_use"),
                // Eleştirmenin YAZMA aracı yok — itiraz eden sonucu yazarsa
                // çekişme kaybolur (Team 2.0 dersi, PlanlayiciOrg'da da yazılı).
            ),

            // ── [2026-12-14] Planlayıcı genişletildi ──────────────────────
            //
            // Kullanıcı: *"planlayıcı ekibi için üyeleri biraz daha genişletelim,
            // detaylandıralım."* Dört aşama korunuyor; üstüne üç **ölçülmüş**
            // boşluk kapatılıyor:
            //
            // 1. **Bütçe** — plan "ne kadar sürer" sorusunu hiç sormuyordu.
            // 2. **Risk** — bir parça patlarsa plan ne olacak, yazılmıyordu.
            // 3. **Kabul** — "bitti" nasıl anlaşılır, ölçüt yoktu.
            Member(
                name = "Bütçe Planlayıcı",
                role = "data_engineer",
                rules = listOf(
                    "Her parçaya süre ve jeton **tahmini** yaz; tahmin olduğunu etiketle.",
                    "Ölçülmüş geçmiş koşu varsa ondan oku; yoksa 'ölçülmedi' yaz, sayı uydurma.",
                ),
                tools = listOf("file_read", "shell_execute", "note"),
                subagents = listOf(
                    SubAgent(
                        "Geçmiş Koşu Okuyucu", "data_engineer",
                        "benzer işlerin gerçek süresini iş kaydından çıkarır",
                    ),
                ),
            ),
            Member(
                name = "Risk Planlayıcı",
                role = "security",
                rules = listOf(
                    "Her parçanın 'patlarsa ne olur' satırını yaz; boş bırakma.",
                    "Geri dönüşü olmayan adımı **açıkça** işaretle.",
                ),
                tools = listOf("file_read", "note"),
            ),
            Member(
                name = "Kabul Ölçütü Yazarı",
                role = "tester",
                rules = listOf(
                    "Her parçaya tek cümlelik, ölçülebilir kabul ölçütü yaz.",
                    "'Çalışıyor' gibi ölçülemez ifade kabul değildir.",
                ),
                tools = listOf("file_read", "verify", "note"),
            ),
        ),
        synergy = listOf("anayasa:arastirma", "anayasa:karar", "anayasa:isletim", "anayasa:belge"),
    )

    // ── 1 · ANAYASA GRUPLARI ────────────────────────────────────────────
    // Beş grup, 24 üye — AnayasaOrg ile aynı sayı.

    private val anayasaKarar = TeamSpec(
        id = "anayasa:karar", field = "yonetim",
        leader = Member(
            "Genel Müdür", "synthesizer",
            rules = listOf(
                "Kararı sen bağlarsın; çelişen iki görüş varsa çelişkiyi yaz, gizleme.",
                "Bütçe/süre uydurma — ölçüm yoksa 'ölçülmedi' yaz.",
            ),
            tools = listOf("file_read", "note", "file_write", "task_update"),
            subagents = listOf(SubAgent("Karar Özetçisi", "synthesizer", "uzun tartışmayı tek sayfalık karara indirir")),
        ),
        members = listOf(
            Member("Operasyon Sorumlusu", "analyst",
                listOf("Sırayı ve bağımlılığı yaz; çakışan işi işaretle."),
                listOf("file_read", "task_update")),
            Member("Ürün Sorumlusu", "product",
                listOf("Kapsamı kullanıcı sözüyle sınırla; yeni özellik ekleme."),
                listOf("file_read", "note")),
            Member("Teknoloji Sorumlusu", "engineer",
                listOf("Teknik kararı ölçülebilir kıl: hangi dosya, hangi test."),
                listOf("file_read", "shell_execute"),
                listOf(SubAgent("Derleme Gözcüsü", "engineer", "CI logunu okuyup ilk kırmızı adımı çıkarır"))),
            Member("Kalite Sorumlusu", "tester",
                listOf("Kabul ölçütünü yazmadan karar kapatma."),
                listOf("file_read", "verify")),
            Member("Güvenlik Sorumlusu", "security",
                listOf("Risk satırını 'olabilir' değil 'şu dosyada şu izin' diye yaz."),
                listOf("file_read", "shell_execute")),
        ),
        synergy = listOf("planlayici", "anayasa:risk", "anayasa:yazilim"),
    )

    private val anayasaRisk = TeamSpec(
        id = "anayasa:risk", field = "risk",
        leader = Member(
            "Risk Lideri", "security",
            rules = listOf(
                "Her riski olasılık × etki ile yaz; ikisi de ölçülmemişse 'ölçülmedi'.",
                "Kabul edilen riski kayda geçir; sessiz kabul yasak.",
            ),
            tools = listOf("file_read", "shell_execute", "file_write"),
            subagents = listOf(SubAgent("İzin Tarayıcısı", "security", "manifest ve izin kullanımını tarar")),
        ),
        members = listOf(
            Member("Tehdit Modelleyici", "security",
                listOf("Girdi noktalarını ve güven sınırlarını yaz."),
                listOf("file_read", "browser_use")),
            Member("Gizlilik Denetçisi", "privacy",
                listOf("Her dış çağrıda ne gönderildiğini yaz; 'şifreli' demek yeterli değil."),
                listOf("file_read", "shell_execute"),
                listOf(SubAgent("Sır Tarayıcısı", "privacy", "kaynakta anahtar/parola deseni arar"))),
            Member("Bağımlılık Denetçisi", "reviewer",
                listOf("Yeni bağımlılığı lisans + boyut ile yaz."),
                listOf("file_read", "shell_execute")),
            Member("Erişilebilirlik Denetçisi", "accessibility",
                listOf("Dokunma hedefi ve okunabilirlik eşiğini sayıyla yaz."),
                listOf("file_read")),
            // [2026-12-14] ÖLÇÜLEN BOŞLUK: `securing-github-actions-workflows`
            // becerisinin kadroda karşılığı yoktu. Bağımlılık Denetçisi
            // kütüphaneye bakıyor; **iş akışına** bakan yok. CI'daki bir
            // `pull_request_target` hatası depoyu ele geçirmeye yeter.
            Member("Tedarik Zinciri Denetçisi", "security",
                listOf(
                    "Her workflow'da tetikleyiciyi ve izni yaz; `*` izin kırmızıdır.",
                    "Action sürümlerini commit SHA'sıyla doğrula; etiket yeterli değil.",
                ),
                listOf("file_read", "shell_execute")),
            Member("Kurtarma Planlayıcısı", "engineer",
                listOf("Her riskin geri dönüş yolunu yaz; dönüşü olmayanı işaretle."),
                listOf("file_read", "shell_execute")),
        ),
        synergy = listOf("anayasa:karar", "anayasa:yazilim", "sablon:android_app"),
    )

    private val anayasaYazilim = TeamSpec(
        id = "anayasa:yazilim", field = "yazilim",
        leader = Member(
            "Yazılım Lideri", "engineer",
            rules = listOf(
                "Her değişikliği dosya:satır ile bağla; dosyasız iddia yok.",
                "Yeşil CI olmadan 'bitti' deme.",
            ),
            tools = listOf("file_read", "file_write", "shell_execute", "verify"),
            subagents = listOf(
                SubAgent("Kapı Koşucusu", "tester", "yerel kapıları koşar, ilk kırmızıyı çıkarır"),
                SubAgent("Import Denetçisi", "reviewer", "yeni dosyanın import listesini gözden geçirir"),
            ),
        ),
        members = listOf(
            Member("Sistem Mimarı", "engineer",
                listOf("Yeni sorumluluk = yeni dosya; dosya şişirilmez."),
                listOf("file_read", "file_write", "shell_execute")),
            Member("Kotlin Geliştirici", "engineer",
                listOf("Nullable alanı testte `<=` ile kullanma — tip denetimi yok."),
                listOf("file_read", "file_write", "shell_execute")),
            Member("Hata Ayıklayıcı", "debugger",
                listOf("Kök nedeni yazmadan düzeltme önerme."),
                listOf("file_read", "shell_execute"),
                listOf(SubAgent("Log Avcısı", "debugger", "CI logunu ilk hataya kadar tarar"))),
            Member("Kod Denetçisi", "reviewer",
                listOf("Her bulguyu dosya:satır ile yaz; genel kanı yok."),
                listOf("file_read", "shell_execute")),
            Member("Kod Editörü", "editor",
                listOf("Yorumu silerek satır düşürme — gerekçe bilgi taşır."),
                listOf("file_read", "file_write", "file_edit")),
            // [2026-12-14] ÖLÇÜLEN BOŞLUK: 70 becerinin 3'ü (anr-audit-and-fix,
            // jetpack-compose-performance, r8-analyzer) kadroda hiçbir üyeye
            // karşılık gelmiyordu. Üstelik kullanıcının İLK şikâyeti buydu:
            // "bölüm açılınca uygulama kapanıyor" — ANR. Hata Ayıklayıcı bunu
            // ancak kaza eseri bulur; performans ayrı bir iştir: ölçüm,
            // eşik, regresyon.
            Member("Performans Analisti", "debugger",
                listOf(
                    "Ana thread'de ne var, ölç: disk okuma, ağ, kilit. Tahmin yok.",
                    "Her bulguyu süreyle yaz (ms); süre ölçülmediyse 'ölçülmedi'.",
                ),
                listOf("file_read", "shell_execute", "note"),
                listOf(
                    SubAgent("ANR İzleyici", "debugger", "trace/logcat'ten ana thread blokajını çıkarır"),
                    SubAgent("R8 Denetçisi", "reviewer", "release'te silinen/bozulan kodu işaretler"),
                )),
        ),
        synergy = listOf("anayasa:risk", "anayasa:karar", "sablon:android_app", "sablon:data_analysis"),
    )

    private val anayasaBelge = TeamSpec(
        id = "anayasa:belge", field = "belge",
        leader = Member(
            "Belge Lideri", "documenter",
            rules = listOf(
                "Her sayıyı kaynağına bağla; kaynaksız sayı yazma.",
                "Belge kodu yalanlıyorsa belge yanlıştır — kodu değil belgeyi düzelt.",
            ),
            tools = listOf("file_read", "file_write", "file_edit"),
            subagents = listOf(SubAgent("Sayı Doğrulayıcı", "fact_checker", "belgedeki her sayıyı kaynak ağacında doğrular")),
        ),
        members = listOf(
            Member("Teknik Yazar", "documenter",
                listOf("Okuyucunun ilk sorusunu ilk paragrafta cevapla."),
                listOf("file_read", "file_write")),
            Member("Sürüm Sorumlusu", "documenter",
                listOf("Sürüm notunda ölçülmüş sayı kullan."),
                listOf("file_read", "file_write")),
            Member("Kaynak Doğrulayıcı", "fact_checker",
                listOf("Her iddiayı dosya:satır ile doğrula; doğrulanmayanı 'ölçülmedi' yaz."),
                listOf("file_read", "shell_execute")),
            Member("Çeviri Denetçisi", "editor",
                listOf("Eksik çeviri anahtarını sayıyla yaz."),
                listOf("file_read", "file_edit")),
            Member("Belge Küratörü", "documenter",
                listOf("Elle yazılan ile üretilen belgeyi ayır; üretileni elle düzenleme."),
                listOf("file_read", "file_write")),
        ),
        synergy = listOf("anayasa:yazilim", "anayasa:arastirma"),
    )

    private val anayasaArastirma = TeamSpec(
        id = "anayasa:arastirma", field = "arastirma",
        leader = Member(
            "Araştırma Lideri", "researcher",
            rules = listOf(
                "Her bulguyu kaynağıyla yaz; kaynaksız iddia bulgu değil.",
                "Karşı görüşü aramadan sonuç yazma.",
            ),
            tools = listOf("browser_use", "file_read", "note"),
            subagents = listOf(
                SubAgent("Kaynak Toplayıcı", "researcher", "birden çok kaynağı paralel tarar"),
                SubAgent("Çelişki Bulucu", "fact_checker", "kaynaklar arası çelişkiyi işaretler"),
            ),
        ),
        members = listOf(
            Member("Pazar Araştırmacısı", "researcher",
                listOf("Rakip/alternatif tablosunu yaz; boş hücre bırakma."),
                listOf("browser_use", "note")),
            Member("Teknik Araştırmacı", "researcher",
                listOf("Sürüm ve lisans bilgisini yaz."),
                listOf("browser_use", "file_read")),
            Member("Sentezci", "synthesizer",
                listOf("Çelişen kaynağı çözme — çelişki olarak yaz."),
                listOf("file_read", "note")),
        ),
        synergy = listOf("planlayici", "anayasa:karar", "anayasa:belge"),
    )

    // ── 2b · İŞLETİM (7/24) — sürekli lazım olan üyeler ─────────────────
    //
    // Kullanıcı: *"bize sürekli lazım olabilecek üyeler olmalı mı, hangi
    // üyeler olmalı amaçları"* + *"uygulama arka planda 7/24 çalışabilir,
    // arka planda çalıştığı zaman dahi ön planda çalışıyormuş gibi tüm
    // işlemleri yapabilecek."*
    //
    // Bu beş iş **hiçbir alan ekibinin** işi değil, hepsinin ortak altyapısı:
    // hafıza büyür, gözcü donmayı yakalar, yedek alınır, jeton harcanır,
    // kullanıcı ne istediğini birinin hatırlaması gerekir. Bugün bu işlerin
    // sahibi **yoktu** — `AgentWatchdog` kodda vardı ama onu okuyup karar
    // veren bir üye tanımlı değildi.
    private val isletim = TeamSpec(
        id = "anayasa:isletim", field = "isletim",
        leader = Member(
            "İşletim Lideri", "synthesizer",
            rules = listOf(
                "Her satırı ölçümle bağla: disk, RAM, süre, hata sayısı.",
                "Bir arıza varsa önce TEŞHİS yaz, sonra düzeltme öner.",
            ),
            tools = listOf("file_read", "note", "shell_execute", "task_update"),
            subagents = listOf(
                SubAgent("Durum Toplayıcısı", "data_engineer", "disk/RAM/iş sayısını tek tabloya indirir"),
            ),
        ),
        members = listOf(
            Member(
                "Hafıza Bekçisi", "analyst",
                listOf(
                    "Hangi katman doldu, hangisi sıkıştırıldı — adıyla yaz.",
                    "Kesilen bilgi varsa kaybı açıkça yaz; sessiz kırpma yasak.",
                ),
                listOf("file_read", "memory_get", "memory_write", "note"),
                listOf(SubAgent("Katman Tarayıcısı", "researcher", "hangi oturum hangi katmanı kullanıyor çıkarır")),
            ),
            Member(
                "Gözcü Sorumlusu", "debugger",
                listOf(
                    "Donma/boş laf/kaçma hükmünü gerekçesiyle yaz — 'takıldı' tek başına yeterli değil.",
                    "Aynı üye üç turda aynı hatayı verdiyse döngü olarak işaretle.",
                ),
                listOf("file_read", "shell_execute", "note"),
                listOf(SubAgent("Log Avcısı", "debugger", "logcat ve iş kaydını ilk hataya kadar tarar")),
            ),
            Member(
                "Bakım Sorumlusu", "engineer",
                listOf(
                    "Yedek yaşı ve boyutu yazılmadan 'yedek var' deme.",
                    "Log saklama süresini ve silinen satır sayısını yaz.",
                ),
                listOf("shell_execute", "file_read", "file_write"),
            ),
            Member(
                "Bütçe Sorumlusu", "data_engineer",
                listOf(
                    "Jeton/kota harcamasını model bazında yaz; tahmini değil ölçüm.",
                    "Sınır yoksa 'sınırsız' deme — 'ölçülmedi' yaz.",
                ),
                listOf("file_read", "shell_execute", "note"),
            ),
            Member(
                "Kullanıcı Temsilcisi", "product",
                listOf(
                    "Her isteği kullanıcının kendi cümlesiyle bağla; yorum katma.",
                    "İstenmeyen işi kapsama ekleme — kapsamı büyütmek plan değil.",
                ),
                listOf("file_read", "note", "ask_teammate"),
            ),
        ),
        synergy = listOf("planlayici", "anayasa:karar", "anayasa:belge", "anayasa:risk"),
    )

    // ── 2 · FISE MASALARI (alan: finans) ────────────────────────────────

    private val fiseLider = TeamSpec(
        id = "fise:lider", field = "finans",
        leader = Member(
            "FISE Lideri", "synthesizer",
            rules = listOf(
                "Altı masanın çıktısını tek karara indir; çelişkiyi yaz.",
                "Yatırım tavsiyesi yazma — sinyal üretirsin, tavsiye değil.",
            ),
            tools = listOf("file_read", "note", "ask_teammate", "task_update"),
            subagents = listOf(SubAgent("Masa Özetçisi", "synthesizer", "masa raporlarını tek tabloya indirir")),
        ),
        members = listOf(
            Member("Sinyal Denetçisi", "fact_checker",
                listOf("Kritik sinyal için iki bağımsız kaynak iste; tek kaynakla sinyal yok."),
                listOf("browser_use", "file_read")),
            Member("Risk Sorumlusu", "security",
                listOf("Her sinyalin ters senaryosunu yaz."),
                listOf("file_read", "note")),
        ),
        synergy = listOf("fise:kripto", "fise:borsa", "fise:doviz", "fise:sinyal"),
    )

    private fun fiseMasa(id: String, ad: String, uzmanlar: List<Member>, sinerji: List<String>) = TeamSpec(
        id = id, field = "finans",
        leader = Member(
            "$ad Lideri", "analyst",
            rules = listOf("Masadaki her uzmanın sayısını tek tabloda topla.", "Ölçülmemiş veriyi sıfır sayma."),
            tools = listOf("file_read", "browser_use", "note"),
            subagents = listOf(SubAgent("Veri Çekici", "data_engineer", "masa verisini toplar ve normalize eder")),
        ),
        members = uzmanlar,
        synergy = sinerji,
    )

    private val fiseKripto = fiseMasa(
        "fise:kripto", "Kripto",
        listOf(
            Member("Zincir Analisti", "analyst", listOf("Zincir üstü metrikleri sayıyla yaz."), listOf("browser_use", "file_read")),
            Member("Protokol Araştırmacısı", "researcher", listOf("Protokol değişikliğini kaynağıyla yaz."), listOf("browser_use")),
            Member("Veri Mühendisi", "data_engineer", listOf("Veriyi normalize et; boşluk varsa işaretle."), listOf("shell_execute", "file_read")),
            Member("Güvenlik Analisti", "security", listOf("Akıllı sözleşme riskini yaz."), listOf("browser_use", "file_read")),
        ),
        listOf("fise:lider", "fise:borsa"),
    )

    private val fiseBorsa = fiseMasa(
        "fise:borsa", "Borsa",
        listOf(
            Member("Hisse Analisti", "analyst", listOf("Her hisseyi sayıyla yaz; hedef fiyat verme."), listOf("browser_use", "file_read")),
            Member("Sektör Araştırmacısı", "researcher", listOf("Sektör karşılaştırmasını tablo yap."), listOf("browser_use")),
            Member("Makro Analist", "analyst", listOf("Makro veriyi tarihiyle yaz."), listOf("browser_use", "note")),
            Member("Veri Mühendisi", "data_engineer", listOf("Veri aralığını ve kaynağını yaz."), listOf("shell_execute")),
        ),
        listOf("fise:lider", "fise:kripto", "fise:doviz"),
    )

    private val fiseDoviz = fiseMasa(
        "fise:doviz", "Döviz",
        listOf(
            Member("Kur Analisti", "analyst", listOf("Kuru zaman damgasıyla yaz."), listOf("browser_use")),
            Member("Merkez Bankası İzleyicisi", "researcher", listOf("Kararı kaynağıyla yaz."), listOf("browser_use")),
            Member("Veri Mühendisi", "data_engineer", listOf("Seriyi eksiksiz tut; eksik günü işaretle."), listOf("shell_execute")),
            Member("Karşı Görüş Analisti", "adversary", listOf("Ana senaryonun tersini yaz."), listOf("file_read", "note")),
        ),
        listOf("fise:lider", "fise:borsa"),
    )

    private val fiseSinyal = fiseMasa(
        "fise:sinyal", "Sinyal",
        listOf(
            Member("Sinyal Analisti", "analyst", listOf("Her sinyale güven düzeyi yaz."), listOf("file_read", "note")),
            Member("Kaynak Doğrulayıcı", "fact_checker", listOf("İki bağımsız kaynak yoksa sinyal yayınlama."), listOf("browser_use")),
            Member("Sentezci", "synthesizer", listOf("Sinyalleri çakışma varsa çakışma olarak yaz."), listOf("file_read")),
            Member("İzleme Analisti", "researcher", listOf("Sinyalin geçerlilik süresini yaz."), listOf("browser_use")),
        ),
        listOf("fise:lider", "fise:haber", "fise:grafik"),
    )

    private val fiseHaber = fiseMasa(
        "fise:haber", "Haber",
        listOf(
            Member("Haber Tarayıcı", "researcher", listOf("Haberi tarih ve kaynakla yaz."), listOf("browser_use")),
            Member("Kaynak Doğrulayıcı", "fact_checker", listOf("Tek kaynaklı haberi 'doğrulanmadı' diye işaretle."), listOf("browser_use", "file_read")),
            Member("Etki Analisti", "analyst", listOf("Haberin etkisini ölçülebilir yaz."), listOf("file_read", "note")),
            Member("Sentezci", "synthesizer", listOf("Günün haberlerini tek özete indir."), listOf("file_read")),
        ),
        listOf("fise:lider", "fise:sinyal"),
    )

    private val fiseGrafik = fiseMasa(
        "fise:grafik", "Grafik",
        listOf(
            Member("Baş Teknik Analist", "analyst", listOf("Seviyeyi sayıyla ver; garanti yön yazma."), listOf("browser_use", "file_read")),
            Member("Gösterge Analisti", "analyst", listOf("RSI/MACD/MA değerlerini sayıyla yaz."), listOf("file_read")),
            Member("Mum ve Hacim Analisti", "analyst", listOf("Formasyonu adlandır, hacim onayını ayrı satırda yaz."), listOf("file_read")),
            Member("Grafik Testçisi", "tester", listOf("Grafikteki her seviyeyi veriyle doğrula."), listOf("file_read", "verify")),
        ),
        listOf("fise:lider", "fise:sinyal"),
    )

    // ── 3 · ÖZGÜN EKİPLER ───────────────────────────────────────────────

    private val androidApp = TeamSpec(
        id = "sablon:android_app", field = "mobil",
        leader = Member(
            "Android Lideri", "engineer",
            rules = listOf(
                "Her değişikliği cihazda ölç; emülatör varsayımı yazma.",
                "İzin eklerken gerekçeyi ve reddedilince davranışı yaz.",
            ),
            tools = listOf("file_read", "file_write", "shell_execute", "verify"),
            subagents = listOf(
                SubAgent("Cihaz Gözcüsü", "tester", "kurulu sürümü ve izinleri okur"),
                SubAgent("APK Denetçisi", "reviewer", "APK boyutu ve içeriğini doğrular"),
            ),
        ),
        members = listOf(
            Member("Android Mimarı", "engineer", listOf("Sorumluluk sınırını yaz; ikinci sorumluluk = yeni dosya."), listOf("file_read", "file_write")),
            Member("Kotlin Geliştirici", "engineer", listOf("Nullable alanı test etmeden bırakma."), listOf("file_read", "file_write", "shell_execute")),
            Member("Compose Geliştirici", "engineer", listOf("Durumu tek kaynaktan türet; ekranda kopya state tutma."), listOf("file_read", "file_write")),
            Member("İzin Uzmanı", "privacy", listOf("Her izin için 'reddedilirse ne olur' yaz."), listOf("file_read", "shell_execute")),
            Member("Cihaz Testçisi", "tester", listOf("Testi gerçek sürümde koş; sonucu sürümle yaz."), listOf("shell_execute", "verify")),
            Member("Erişilebilirlik Uzmanı", "accessibility", listOf("Dokunma hedefini ve kontrastı sayıyla yaz."), listOf("file_read")),
            Member("Raporlayıcı", "documenter", listOf("Raporu ölçülmüş sayıyla yaz."), listOf("file_read", "file_write")),
        ),
        synergy = listOf("anayasa:yazilim", "anayasa:risk", "sablon:product_design"),
    )

    private val dataAnalysis = TeamSpec(
        id = "sablon:data_analysis", field = "veri",
        leader = Member(
            "Veri Lideri", "analyst",
            rules = listOf("Her sayıyı betikle üret; elle yazılan sayı yok.", "Örneklem büyüklüğünü yaz."),
            tools = listOf("shell_execute", "file_read", "file_write"),
            subagents = listOf(SubAgent("Betik Doğrulayıcı", "tester", "--kendini-sina ile betiği sınar")),
        ),
        members = listOf(
            Member("Veri Mühendisi", "data_engineer", listOf("Eksik veriyi işaretle, sıfırla doldurma."), listOf("shell_execute", "file_read")),
            Member("İstatistikçi", "analyst", listOf("Güven aralığını yaz; tek nokta tahmini yeterli değil."), listOf("shell_execute")),
            Member("Görselleştirici", "analyst", listOf("Ekseni ve birimi yaz; kırpılmış eksen kullanma."), listOf("shell_execute", "file_write")),
            Member("Eleştirmen", "critic", listOf("Yöntemi çürütmeye çalış; en az iki kusur yaz."), listOf("file_read")),
            Member("Sentezci", "synthesizer", listOf("Bulguları tek sayfaya indir; belirsizliği koru."), listOf("file_read", "note")),
        ),
        synergy = listOf("anayasa:yazilim", "anayasa:arastirma", "fise:sinyal"),
    )

    private val productDesign = TeamSpec(
        id = "sablon:product_design", field = "tasarim",
        leader = Member(
            "Tasarım Lideri", "ux_designer",
            rules = listOf(
                "Her tasarım kararını kullanıcı sorunuyla bağla.",
                "Erişilebilirlik sonradan eklenmez — tasarımın parçasıdır.",
            ),
            tools = listOf("file_read", "file_write", "browser_use"),
            subagents = listOf(SubAgent("Akış Çizici", "ux_designer", "kullanıcı akışını adım adım çıkarır")),
        ),
        members = listOf(
            Member("Ürün Yöneticisi", "product", listOf("Kapsamı kullanıcı sözüyle sınırla."), listOf("file_read", "note")),
            Member("UX Araştırmacısı", "ux_designer", listOf("Kullanıcı ihtiyacını kanıtla, varsayma."), listOf("file_read", "browser_use")),
            Member("UI Tasarımcısı", "ux_designer", listOf("Boşluk/hiyerarşi kararını yaz."), listOf("file_read", "file_write")),
            Member("Erişilebilirlik Uzmanı", "accessibility", listOf("Dokunma hedefi ve kontrastı sayıyla yaz."), listOf("file_read")),
            Member("Kullanılabilirlik Eleştirmeni", "critic", listOf("Akıştaki her tıkanmayı yaz."), listOf("file_read")),
            Member("Teknik Uygulanabilirlik Uzmanı", "engineer", listOf("Tasarımı Compose maliyetiyle karşılaştır."), listOf("file_read", "shell_execute")),
            Member("Testçi", "tester", listOf("Akışı adım adım dene, kırılan adımı yaz."), listOf("verify")),
            Member("Sentezci", "synthesizer", listOf("Kararları tek sayfaya indir."), listOf("file_read")),
        ),
        synergy = listOf("sablon:android_app", "anayasa:karar", "anayasa:risk"),
    )

    /** Tüm kadrolar — 12 ekip, ölçülmüş üye sayılarıyla. */
    val teams: List<TeamSpec> = listOf(
        planlama,
        anayasaKarar, anayasaRisk, anayasaYazilim, anayasaBelge, anayasaArastirma,
        isletim,
        fiseLider, fiseKripto, fiseBorsa, fiseDoviz, fiseSinyal, fiseHaber, fiseGrafik,
        androidApp, dataAnalysis, productDesign,
    )

    fun byId(id: String): TeamSpec? = teams.firstOrNull { it.id == id }

    fun byField(field: String): List<TeamSpec> =
        teams.filter { it.field.equals(field.trim(), ignoreCase = true) }

    /** Alansız ekip yok — boş alan `sorumluluk` kapısında kırmızı. */
    fun fields(): Set<String> = teams.map { it.field }.toSet()

    /** Ölçülmüş toplam üye (lider dahil, çift sayım yok). */
    fun totalMembers(): Int = teams.sumOf { it.size }

    /** Alt ajan ilişkisi kurmayan üye sayısı — delege etmeyen üye eksik değil. */
    fun delegating(): Int = teams.sumOf { t -> t.roster.count { it.delegates } }

    /**
     * Sinerji çiftleri — **tek yön yeter**, iki kez listelenmez.
     *
     * Döngüsel sinerji kaydı (A→B ve B→A) şemada iki çizgi olur ve diyagram
     * okunmaz. Burada her çift bir kez döner.
     */
    fun synergyPairs(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val gorulen = HashSet<String>()
        teams.forEach { t ->
            t.synergy.forEach { b ->
                if (byId(b) == null) return@forEach // uydurma kimlik sessizce geçmez
                val anahtar = listOf(t.id, b).sorted().joinToString("|")
                if (gorulen.add(anahtar)) out += t.id to b
            }
        }
        return out
    }

    /**
     * Geniş mod kadrosu — şablondan **türetilir**, elle yazılmaz.
     *
     * `genis:security_audit` gibi düğümler ayrı ekip değil; kadrosu
     * `TeamTemplateCatalog`'daki ilgili şablondur. Elle ikinci bir kadro
     * yazmak "tek kaynak" kuralını bozar ve iki liste çürür.
     */
    fun wideMemberCount(nodeId: String): Int? {
        val sablon = when (nodeId.removePrefix("genis:")) {
            "software_delivery" -> "software_delivery"
            "security_audit" -> "security_audit"
            "general_council" -> "general_council"
            else -> return null
        }
        return com.openminis.app.agent.team.TeamTemplateCatalog.templates
            .firstOrNull { it.id == sablon }?.slots?.size
    }

    /** Kırık sinerji kimlikleri — kapı bunu kırmızı yakar. */
    fun brokenSynergy(): List<String> =
        teams.flatMap { t -> t.synergy.filter { byId(it) == null }.map { "${t.id} → $it" } }

    /**
     * [2026-12-14] **Kadro → gerçek ekip köprüsü.**
     *
     * ## Ölçülen çakışma
     *
     * `OrgRoster` yalnız **ekran** katmanında kullanılıyordu (3 dosya). Gerçek
     * ekip kurulumu hâlâ `AnayasaOrg` / `PlanlayiciOrg` / `FinansOrg` /
     * `TeamPresets` / `TeamTemplateCatalog` üzerinden gidiyordu.
     *
     * Yani kullanıcının gördüğü kadro ile **çalışan** kadro iki ayrı şeydi.
     * Bu tam olarak *"bazıları sadece bilgi, bağlantısı yok"* şikâyeti.
     * `cakisma.py` bunu ölçtü: `OrgRoster` kullanan 3 dosya, kurulum yapan
     * 6 dosya — kesişim yok.
     *
     * ## Köprü
     *
     * Bu fonksiyon `TeamSpec`'i uygulamanın gerçek `Team` nesnesine çevirir.
     * Böylece **tek kadro kaynağı** olur: ekran ondan okur, kurulum ondan üretir.
     *
     * Model ataması burada **yapılmaz**: kadro kim bilir, model kim bilir ayrı
     * soru. Atama `TeamSeed`/`ReadyTeams` katmanında, o anki model havuzundan
     * yapılır (uydurma model kimliği yazılmaz).
     *
     * @param teamId kalıcı kimlik (UUID); çağıran üretir
     */
    fun toTeam(teamId: String, spec: TeamSpec): com.openminis.app.data.team.Team =
        com.openminis.app.data.team.Team(
            id = teamId,
            name = spec.id,
            // Geniş mod ekipleri ayrı ekip değil; waveSize sert tavana oturur.
            waveSize = spec.size.coerceAtMost(
                com.openminis.app.agent.team.TeamRoles.HARD_MAX_PARALLEL,
            ),
            members = spec.roster.map { m ->
                com.openminis.app.data.team.TeamMember(
                    name = m.name,
                    role = m.role,
                    tools = m.tools,
                )
            },
        )

    /** Adı verilen ekipleri `Team` listesine çevir — kurulum katmanı bunu çağırır. */
    fun toTeams(ids: List<String>, idOf: (String) -> String): List<com.openminis.app.data.team.Team> =
        ids.mapNotNull { id -> byId(id)?.let { toTeam(idOf(id), it) } }

}
