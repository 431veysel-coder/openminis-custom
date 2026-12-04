package com.openminis.app.ui.team.office

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * [İzometrik ofis · 2026-12-04] **Yerleşim matematiği — saf, çizim yok.**
 *
 * ## Neden ayrı dosya
 *
 * Ekranın kendisi Compose; ama "hangi masa nerede", "dokunulan masa hangisi",
 * "hangi sırayla çizilecek" sorularının cevabı **aritmetik**. Aritmetiği
 * Canvas'a gömmek, onu yalnız gözle doğrulanabilir kılar; burada ise test
 * edilebilir (bkz. `IsoOfficeTest`). Deponun kuralı: karar modelde, çizim
 * ekranda.
 *
 * ## Neden izometrik, neden kuvvet grafiği değil
 *
 * `agentgit` gibi kuvvet-yönlü grafikler her yeniden düzenlemede düğümleri
 * taşır: kullanıcı "Ada nerede" sorusunun cevabını **öğrenemez**. İzometrik
 * sabit ızgara tam tersini yapar — masa numarası üyeye bağlıdır, koşu boyunca
 * yer değiştirmez. Mekânsal hafıza 3B efektten değil, **sabit konumdan** doğar.
 *
 * ## Projeksiyon
 *
 * Klasik 2:1 izometri (oyunlarda standart):
 * ```
 * x = (col - row) * halfW
 * y = (col + row) * halfH       halfH = halfW / 2
 * ```
 * Tersinir: bir dokunuşun hangi masaya düştüğü **tahmin edilmeden** hesaplanır
 * ([hit]). Tersinirlik, dokunmanın doğruluğunun tek garantisi; bu yüzden test
 * her masa için gidiş-dönüş sınıyor.
 */
object IsoOffice {

    /** Bir masa: üye adı + ızgara konumu. `index` = üyenin koşudaki sırası. */
    data class Seat(
        val member: String,
        val index: Int,
        val col: Int,
        val row: Int,
    )

    /** İzometrik projeksiyonda bir nokta (piksel). */
    data class Pt(val x: Float, val y: Float)

    /** Çizim alanının sınırları — Canvas'ı ortalayabilmek için. */
    data class Bounds(val minX: Float, val minY: Float, val maxX: Float, val maxY: Float) {
        val width: Float get() = maxX - minX
        val height: Float get() = maxY - minY
    }

    /**
     * Üyeleri ızgaraya oturt. Sıra **kararlı**: aynı üye listesi her açılışta
     * aynı masayı alır — ekran yeniden çizildiğinde kimse yer değiştirmez.
     */
    fun seats(members: List<String>, columns: Int): List<Seat> {
        val cols = max(1, columns)
        return members.mapIndexed { i, name ->
            Seat(member = name, index = i, col = i % cols, row = i / cols)
        }
    }

    /** Izgara konumunun merkezi (projeksiyon). */
    fun project(col: Int, row: Int, halfW: Float): Pt =
        Pt(x = (col - row) * halfW, y = (col + row) * halfW / 2f)

    /**
     * Dokunuşu masaya çevir.
     *
     * Ters projeksiyon: `col = (x/halfW + y/halfH)/2`, `row = (y/halfH - x/halfW)/2`.
     * Yuvarlanır; ama yuvarlamanın **hangi masaya** denk geldiği tek başına
     * yetmez — masanın kendi eşkenar dörtgeni içinde mi diye de bakılır
     * ([tolerance]). Aksi hâlde ızgara dışına yapılan dokunuş en yakın masayı
     * açar: "boşluğa dokundum, bir üye açıldı" sınıfı.
     */
    fun hit(x: Float, y: Float, seats: List<Seat>, halfW: Float): Seat? {
        if (seats.isEmpty() || halfW <= 0f) return null
        val halfH = halfW / 2f
        val fc = (x / halfW + y / halfH) / 2f
        val fr = (y / halfH - x / halfW) / 2f
        val col = fc.roundToInt()
        val row = fr.roundToInt()
        val seat = seats.firstOrNull { it.col == col && it.row == row } ?: return null
        // Eşkenar dörtgen testi: |dx|/halfW + |dy|/halfH <= 1
        val c = project(seat.col, seat.row, halfW)
        val dx = abs(x - c.x) / halfW
        val dy = abs(y - c.y) / halfH
        return if (dx + dy <= tolerance) seat else null
    }

    /** Masa boyutuna göre dokunma payı — parmak izi masadan büyük. */
    const val tolerance = 1.0f

    /**
     * Çizim sırası: **arkadan öne**. İzometride derinlik `col + row` ile artar;
     * sıralamadan çizmek öndeki masanın arkadakini yutmasına yol açar.
     */
    fun drawOrder(seats: List<Seat>): List<Seat> =
        seats.sortedWith(compareBy({ it.col + it.row }, { it.col }))

    /** Tüm masaların kapladığı alan (yarıçap = masa yarı genişliği). */
    fun bounds(seats: List<Seat>, halfW: Float): Bounds? {
        if (seats.isEmpty()) return null
        val pts = seats.map { project(it.col, it.row, halfW) }
        return Bounds(
            minX = pts.minOf { it.x } - halfW,
            minY = pts.minOf { it.y } - halfW / 2f,
            maxX = pts.maxOf { it.x } + halfW,
            maxY = pts.maxOf { it.y } + halfW / 2f,
        )
    }

    /**
     * Masa kutusu için yüzey noktaları — çizim tarafının kullandığı dört köşe.
     * Saf: Canvas'ta `Path` kurmak için başka bir hesap gerekmiyor.
     */
    fun tileCorners(center: Pt, halfW: Float): List<Pt> {
        val h = halfW / 2f
        return listOf(
            Pt(center.x, center.y - h), // üst
            Pt(center.x + halfW, center.y), // sağ
            Pt(center.x, center.y + h), // alt
            Pt(center.x - halfW, center.y), // sol
        )
    }
}
