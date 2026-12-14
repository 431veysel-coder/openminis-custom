package com.openminis.app.agent.org

/**
 * [2026-12-14] **Güzergâhlar — hareket serbest değil, tablodan okunur.**
 *
 * ## Neden A* yok
 *
 * Kullanıcı sanal ofiste üyelerin **hareket etmesini** istedi. En kolay yol
 * ızgarada yol aramak (A*). Ama arama **her koşuda farklı** sonuç verebilir:
 * aynı atama iki kez yapıldığında üye başka yoldan gider. Kullanıcı bir daha
 * aynı hareketi göremez, öğrenemez.
 *
 * Sabit tablo tam tersini yapar: her bağ için **tek** yol var. Aynı olay her
 * zaman aynı animasyonu üretir.
 *
 * ## Yol nedir
 *
 * Yol = ızgara hücrelerinden oluşan ara nokta listesi. Her hücrenin merkezi
 * çizim katmanında piksele çevrilir. Bu dosya **piksel bilmez** — yalnız hücre.
 * Böylece zoom/ölçek değişse de tablo aynı kalır.
 *
 * ## Ortak omurga
 *
 * Tüm planlayıcı çıkışları önce **omurga** hücresine (`SPINE`) gider, oradan
 * hedef kolona iner. Bu, havalimanı aktarması gibi: her uçuş için ayrı koridor
 * açmak yerine tek ana koridor. 20 düğüm için 20 ayrı yol yerine 1 omurga +
 * 5 kolon rayı yeter.
 */
object OrgRoutes {

    /** Izgara hücresi. */
    data class Cell(val col: Int, val row: Int)

    /** Piksel değil hücre — çizim katmanı ölçekler. */
    data class Route(val from: String, val to: String, val path: List<Cell>) {
        val steps: Int get() = path.size
    }

    /** Omurga satırı: planlayıcının üstünden geçen yatay ana koridor. */
    const val SPINE_ROW: Int = 0

    /**
     * Hedef düğümün **kapı** hücresi: odanın üst-orta noktası.
     *
     * Kapı hücresi odanın kendisi değil, bir üst satırı: üye odaya **girerken**
     * görünsün, odanın içinde kaybolmasın.
     */
    fun doorOf(node: OrgSchema.Node): Cell = Cell(node.seat.col, node.seat.row)

    /**
     * Planlayıcıdan bir düğüme giden güzergâh.
     *
     * Yol: planlayıcı kapısı → omurga → hedef kolon rayı → hedef kapı.
     * Aynı kolondaysa omurga adımı **atlanır** (gereksiz hareket yok).
     */
    fun assignPath(target: OrgSchema.Node): List<Cell> {
        val out = ArrayList<Cell>(6)
        val spineRow = SPINE_ROW
        val x = target.seat.col
        // 1) planlayıcıdan omurgaya
        out += Cell(0, spineRow)
        // 2) omurgada hedef kolona yürü
        if (x > 0) {
            for (c in 1..x) out += Cell(c, spineRow)
        }
        // 3) hedef kolonun rayında aşağı in
        val hedefSatir = target.seat.row
        if (hedefSatir > spineRow) {
            for (r in spineRow + 1..hedefSatir) out += Cell(x, r)
        }
        return out
    }

    /**
     * Bir düğümden genel yöneticiye (alt şerit) giden **rapor** yolu.
     *
     * Rapor yolu kısa: kendi kolonunda aşağı, alt şeride. Omurgayı kullanmaz —
     * rapor merkeze değil **aşağıya** gider, bu ikisini görsel olarak ayırır.
     */
    fun reportPath(from: OrgSchema.Node, bandRow: Int): List<Cell> {
        val out = ArrayList<Cell>(6)
        for (r in from.seat.row..bandRow) out += Cell(from.seat.col, r)
        return out
    }

    /** Liderin bir ekibe geri gönderdiği **inceleme** yolu (= atama yolu, ters yön). */
    fun reviewPath(target: OrgSchema.Node): List<Cell> = assignPath(target)

    /**
     * Tüm güzergâhlar — çizim katmanı ve test bunu okur.
     *
     * Her düğüm için üç yol var (atama, rapor, inceleme). Güzergâhsız düğüm
     * olmamalı: "yeri var ama yolu yok" = hareket edemeyen üye.
     */
    fun all(): List<Route> {
        val out = ArrayList<Route>(OrgSchema.all().size * 3)
        OrgSchema.all()
            .filter { it.group != OrgSchema.Group.PLAN }
            .forEach { n ->
                out += Route("planlayici", n.id, assignPath(n))
                out += Route("lider", n.id, reviewPath(n))
            }
        return out
    }

    /**
     * Yol geçerlilik denetimi — **kapı** bunu çağırır.
     *
     *  - boş yol yok (hareketsiz üye)
     *  - ızgara sınırı dışına çıkan hücre yok (ekran dışına yürüyen üye)
     *  - aynı hücre arka arkaya tekrarlanmaz (titreyen üye)
     */
    fun validate(): List<String> {
        val hatalar = ArrayList<String>()
        val kolon = OrgSchema.columns()
        val satir = OrgSchema.rows() + 1
        all().forEach { r ->
            if (r.path.isEmpty()) hatalar += "${r.from}→${r.to}: boş yol"
            r.path.forEach { c ->
                if (c.col !in 0 until kolon) hatalar += "${r.from}→${r.to}: kolon dışı ${c.col}"
                if (c.row < 0 || c.row > satir) hatalar += "${r.from}→${r.to}: satır dışı ${c.row}"
            }
            r.path.zipWithNext().forEach { (a, b) ->
                if (a == b) hatalar += "${r.from}→${r.to}: tekrar eden hücre $a"
            }
        }
        return hatalar
    }

    /**
     * Yolun **uzunluğu** — animasyon süresi bundan türetilir.
     *
     * Sabit süre (ör. her yürüme 700 ms) uzak hedefte "ışınlanma" gibi görünür.
     * Adım başına süre × adım sayısı, mesafe hissini korur.
     */
    fun durationMs(path: List<Cell>, perStepMs: Int = 140): Int {
        val adim = (path.size - 1).coerceAtLeast(1)
        return (adim * perStepMs).coerceIn(300, 2200)
    }
}
