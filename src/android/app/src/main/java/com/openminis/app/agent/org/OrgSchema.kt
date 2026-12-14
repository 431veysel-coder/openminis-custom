package com.openminis.app.agent.org

/**
 * [2026-12-14] **Kurum şeması — düğümler, bağlar, sabit konumlar.**
 *
 * ## Neden var
 *
 * Kullanıcı: *"hazır ekipler ve anayasa ekipleri var, bunları bir düzenleyelim;
 * planlayıcı bölümünü en başına ekleyelim; bire diyagram yapmamız gerek, şema
 * yani — hem görsel olarak hem iletişimleri, bağları, bağlantıları, bilgileri
 * sabitleyelim."*
 *
 * Bugün bağlantılar `when` bloklarına gömülü (`ReadyTeamsScreen.install`), yani
 * **çizilemez**. Bu dosya kurumu **veriye** çevirir; çizim ayrı katman.
 *
 * ## Sabit konum — keyfî değil
 *
 * Her ekip ızgarada **sabit** bir hücrede durur. Gerekçe `IsoOffice`'in kendi
 * KDoc'unda yazılı: *"mekânsal hafıza 3B efektten değil, sabit konumdan doğar."*
 * Kuvvet-yönlü grafik her yeniden düzenlemede düğüm taşır; kullanıcı "Ada
 * nerede" sorusunun cevabını **öğrenemez**.
 *
 * ## Bağ türleri — biri hariç hepsi akış
 *
 * `ASSIGN` (planlayıcı → ekip), `REPORT` (ekip → yönetici), `REVIEW`
 * (lider → ekip) akış taşır. `FORBIDDEN` taşımaz: **yasağı çizmek** onu
 * görünür kılar. Ekipler birbirini doğrudan çağırırsa bağ sayısı n² olur ve
 * iletişim ağı çöker — kural kâğıtta kalmasın, diyagramda kesikli kırmızı
 * çizgi olarak dursun.
 *
 * ## Uydurma yasası
 *
 * `memberCount` **ölçülmüş** sayıdır (Anayasa/FISE post sayısı, şablon yuva
 * sayısı). Bir düğümün üye sayısı bilinmiyorsa `null` — `0` yazmak "boş ekip"
 * demek olurdu, oysa ölçülmemiştir.
 */
object OrgSchema {

    /** Görsel küme — renk ve gruplama buradan. */
    enum class Group(val label: String) {
        PLAN("Planlayıcı"),
        ANAYASA("Anayasa departmanı"),
        FISE("FISE masası"),
        OZGUN("Özgün şablon"),
    }

    /** Düğümün durumu — canlı takip bunu okur. */
    enum class Status(val label: String) {
        /** Kurulu, iş bekliyor. */
        IDLE("bekliyor"),
        /** Şu an bir iş koşuyor. */
        WORKING("çalışıyor"),
        /** Watchdog hüküm verdi (donma/boş laf/kaçma). */
        BLOCKED("takıldı"),
        /** Hiç kurulmamış — ofiste yer var ama masa boş. */
        NOT_INSTALLED("kurulmadı"),
    }

    /** Izgarada sabit konum. */
    data class GridPos(val col: Int, val row: Int)

    /**
     * Kurumdaki tek bir düğüm.
     *
     * @param id kararlı kimlik: `"planlayici"`, `"anayasa:yazilim"`, `"fise:borsa"`,
     *   `"sablon:android_app"`. Kimlik **değişmez** — ofiste masa kimliğe bağlı.
     * @param memberCount ölçülmüş üye sayısı; bilinmiyorsa `null` (uydurma yok)
     * @param wideOf geniş mod: hangi departmanın büyük kadrosu (`null` = bağımsız)
     */
    data class Node(
        val id: String,
        val title: String,
        val group: Group,
        val layer: Int,
        val seat: GridPos,
        val memberCount: Int?,
        val wideOf: String? = null,
        val status: Status = Status.NOT_INSTALLED,
    )

    /** İki düğüm arasındaki bağ. */
    data class Edge(val from: String, val to: String, val kind: EdgeKind, val label: String)

    enum class EdgeKind(val label: String) {
        ASSIGN("atama"),
        REPORT("rapor"),
        REVIEW("inceleme"),
        FORBIDDEN("yasak"),
    }

    // ── Sabit ızgara ────────────────────────────────────────────────────
    //
    // Sıra bilinçli: Planlayıcı sol üstte (akış oradan başlar, göz oraya gider),
    // Anayasa departmanları ortada, FISE sağ altta (alan ekibi), özgün en sağda.
    //
    //   col: 0         1         2         3         4
    //   row0: planlayici yazilim  arastirma belge     karar
    //   row1: kalite    guvenlik  lisans    olcum     altyapi
    //   row2: urun      fise:kripto fise:borsa fise:doviz  sablon:android_app
    //
    private const val COLS = 5

    /**
     * Bugünkü **ölçülmüş** kurum: 15 düğüm.
     *
     * Kaynaklar: `PlanlayiciOrg.posts` (4) · `AnayasaOrg.posts` grupları (24) ·
     * `FinansOrg.posts` masaları (25) · `TeamTemplateCatalog` özgün şablonlar.
     *
     * **Geniş mod** düğümleri burada **yok**: onlar ayrı ekip değil,
     * departmanın büyük kadrosu ([Node.wideOf] ile departmana bağlanır, çizimde
     * aynı odanın ikinci katı olur).
     */
    val nodes: List<Node> = listOf(
        // Katman 0 — orkestratör
        Node("planlayici", "Planlayıcı", Group.PLAN, layer = 0,
            seat = GridPos(0, 0), memberCount = 4),

        // Katman 1 — Anayasa departmanları (10 grup, toplam 24 üye)
        Node("anayasa:yazilim", "yazilim", Group.ANAYASA, 1, GridPos(1, 0), 4),
        Node("anayasa:arastirma", "arastirma", Group.ANAYASA, 1, GridPos(2, 0), 4),
        Node("anayasa:belge", "belge", Group.ANAYASA, 1, GridPos(3, 0), 3),
        Node("anayasa:karar", "karar", Group.ANAYASA, 1, GridPos(4, 0), 2),
        Node("anayasa:kalite", "kalite", Group.ANAYASA, 1, GridPos(0, 1), 2),
        Node("anayasa:guvenlik", "guvenlik", Group.ANAYASA, 1, GridPos(1, 1), 2),
        Node("anayasa:lisans", "lisans", Group.ANAYASA, 1, GridPos(2, 1), 2),
        Node("anayasa:olcum", "olcum", Group.ANAYASA, 1, GridPos(3, 1), 2),
        Node("anayasa:altyapi", "altyapi", Group.ANAYASA, 1, GridPos(4, 1), 2),
        Node("anayasa:urun", "urun", Group.ANAYASA, 1, GridPos(0, 2), 1),

        // Katman 1 — FISE masaları (6 masa + lider; burada 3 görünür masa,
        // diğerleri aynı odanın katları — saat/haber/grafik sığmıyor, kat açılır)
        Node("fise:kripto", "FISE · kripto", Group.FISE, 1, GridPos(1, 2), 4),
        Node("fise:borsa", "FISE · borsa", Group.FISE, 1, GridPos(2, 2), 4),
        Node("fise:doviz", "FISE · doviz", Group.FISE, 1, GridPos(3, 2), 4),

        // Katman 1 — özgün şablonlar (Anayasa'da karşılığı YOK)
        Node("sablon:android_app", "android_app", Group.OZGUN, 1, GridPos(4, 2), 10),
    )

    /**
     * Ölçülmüş ama ızgaraya sığmayan düğümler — **saklanmaz, sayılır**.
     *
     * FISE'nin `sinyal`, `haber`, `grafik` masaları ve lider; Anayasa dışı
     * `data_analysis` şablonu. Katmanlı zoom'da "aynı odanın diğer katı"
     * olarak açılırlar. Burada tutulmaları sayının dürüst kalması için:
     * 15 düğüm görünür, ama kurumda **21 düğüm** var.
     */
    val offGrid: List<Node> = listOf(
        Node("fise:lider", "FISE · lider", Group.FISE, 1, GridPos(0, 3), 1),
        Node("fise:sinyal", "FISE · sinyal", Group.FISE, 1, GridPos(1, 3), 4),
        Node("fise:haber", "FISE · haber", Group.FISE, 1, GridPos(2, 3), 4),
        Node("fise:grafik", "FISE · grafik", Group.FISE, 1, GridPos(3, 3), 4),
        Node("sablon:data_analysis", "data_analysis", Group.OZGUN, 1, GridPos(4, 3), 7),
        // Geniş mod düğümleri: ayrı ekip değil, departmanın üst katı.
        Node("genis:security_audit", "Güvenlik Denetim (geniş)", Group.ANAYASA, 2,
            GridPos(1, 4), 8, wideOf = "guvenlik"),
        Node("genis:product_design", "Ürün+Tasarım (geniş)", Group.ANAYASA, 2,
            GridPos(0, 4), 8, wideOf = "urun"),
    )

    /** Tüm düğümler: ızgaradakiler + ızgara dışı. Sayı bundan okunur. */
    fun all(): List<Node> = nodes + offGrid

    /**
     * Toplam masa sayısı — **ölçülmüş**, uydurma yok.
     *
     * Katman 2 (geniş mod) **sayılmaz**: onlar ayrı ekip değil, departmanın
     * büyük kadrosu. Sayılsaydı aynı üyeler iki kez toplanır ve 70 yerine 82
     * çıkardı — bu tam olarak "uydurma sayı" sınıfı.
     */
    fun totalSeats(): Int = all().filter { it.layer <= 1 }.mapNotNull { it.memberCount }.sum()

    /**
     * Bağlar — kullanıcının istediği "iletişimleri, bağları, bağlantıları sabitle".
     *
     * Kurallar:
     *  - Planlayıcı **her** ekip düğümüne atama bağ yapar (tek giriş noktası).
     *  - Her ekip **rapor** bağ yapar → `genel-yonetici` (sanal düğüm).
     *  - Genel yönetici → `lider` (inceleme mercii).
     *  - `lider` → her ekip (kabul/red geri döner).
     *  - `FORBIDDEN`: `ekip ↔ ekip` — **çizilir, taşınmaz**.
     */
    fun edges(): List<Edge> {
        val ekipler = all().filter { it.group != Group.PLAN }.map { it.id }
        val out = ArrayList<Edge>(ekipler.size * 3 + 4)
        ekipler.forEach { e ->
            out += Edge("planlayici", e, EdgeKind.ASSIGN, "parça + kabul ölçütü")
            out += Edge(e, "genel-yonetici", EdgeKind.REPORT, "durum + kanıt")
            out += Edge("lider", e, EdgeKind.REVIEW, "kabul / RED: gerekçe")
        }
        out += Edge("genel-yonetici", "lider", EdgeKind.REPORT, "sıra + çakışma")
        // Yasak bağ: temsili tek çizgi (tüm çiftleri çizmek ızgarayı boğar).
        out += Edge("anayasa:yazilim", "anayasa:guvenlik", EdgeKind.FORBIDDEN,
            "ekip ↔ ekip doğrudan çağrı YOK — her şey Planlayıcı üzerinden")
        return out
    }

    /** Sanal düğüm kimlikleri (ızgarada masa yok, akış var). */
    val virtualIds: Set<String> = setOf("genel-yonetici", "lider")

    /**
     * Kurumdaki **gerçek ekip** sayısı: planlayıcı + departmanlar + FISE + özgün.
     *
     * Ölçüldü: 1 + 10 + 7 + 2 = **20**. (Geniş mod düğümleri ekip sayılmaz.)
     */
    fun teamCount(): Int = all().count { it.layer <= 1 }

    /**
     * Ana ızgarada **görünen** düğüm sayısı: 15.
     *
     * `teamCount()` 20 der, bu 15 — fark uydurma değil: 5 ekip (FISE lider +
     * 3 masa + data_analysis) üst kata konmuş, ana ızgaraya sığmamıştır.
     * İki sayıyı karıştırmamak için ikisi de ayrı fonksiyon.
     */
    fun gridVisibleCount(): Int = nodes.size

    /**
     * Tek satır özet — panel ve ekip ekranı buradan okur.
     *
     * Neden burada: sayı iki yerde ayrı ayrı yazılırsa biri çürür (`DURUM` dersi:
     * tek kaynak kuralı). Ekranlar bu fonksiyonu çağırır.
     */
    fun summary(): String =
        "${teamCount()} ekip · ${totalSeats()} masa · ${edges().size} bağ"

    /** Izgara kolon sayısı — çizim katmanı bunu okur. */
    fun columns(): Int = COLS

    /** Satır sayısı — en alt düğümden türetilir, sabit yazılmaz. */
    fun rows(): Int = all().maxOfOrNull { it.seat.row + 1 } ?: 0

    /** Aynı hücreye iki düğüm düşerse çizim bozulur; bu sorgu onu yakalar. */
    fun collidingSeats(): List<GridPos> =
        all().groupBy { it.seat }.filterValues { it.size > 1 }.keys.toList()
}
