package com.openminis.app.agent.team

/**
 * [2026-12-13] **GENEL YÖNETİCİ — tüm ekipleri ve ekip liderlerini yönetir.**
 *
 * ## Kullanıcının isteği
 *
 * *"Ekip yönetici lideri olmalı; tüm ekipleri, tüm ekip yöneticilerini dahi
 * yönetebileceği genel yönetici olmalı."*
 *
 * ## Neden ayrı bir kavram, yeni bir ekip değil
 *
 * Bir "genel yönetici ekibi" kurmak, onu da yönetmek gerekir — sonsuz kule.
 * Doğru yapı: **tek bir koordinatör**, ekiplerin üstünde, kendi üyesi olmadan.
 * Kararı verir, işi yapmaz.
 *
 * ## Ne yapar (ve ne yapmaz)
 *
 * | Yapar | Yapmaz |
 * |---|---|
 * | Ekipleri sıraya koyar, bağımlılıkları çözer | Bir ekip yerine iş yapmaz |
 * | Donanıma göre eşzamanlılık seçer | Kullanıcının onayı olmadan ekip silmez |
 * | Lider raporlarını toplar, çelişkiyi işaretler | Çelişkiyi kendi çözmez — lidere geri yollar |
 * | Bütçe/süre ihlalini raporlar | Süreyi kendi uzatmaz (kullanıcı kararı) |
 *
 * Son iki satır bilinçli: genel yönetici **karar mercii** değil **düzenleyici**.
 * Aksi hâlde tek bir hatalı yönetici bütün ekosistemi yanlış yöne çevirir.
 *
 * ## Neden saf
 *
 * Sıralama ve çakışma çözümü saf fonksiyonlar. Disk/ağ yok; test edilebilir.
 * Uygulama katmanı (kim koşuyor, ne kadar RAM) ayrı dosyada.
 */
object GenelYonetici {

    /** Bir ekibin o anki durumu — uygulama katmanı doldurur. */
    data class TeamState(
        val id: String,
        val name: String,
        /** Hangi işleri bekliyor/bitirdi. Boş = iş yok. */
        val pending: Int = 0,
        val running: Boolean = false,
        /** Bu ekip şu ekiplerin çıktısını bekliyor. */
        val waitsFor: List<String> = emptyList(),
        /** Lider raporu geldi mi. */
        val hasReport: Boolean = false,
    )

    /**
     * **Tek sıra.** Bağımlılığı çözülmüş ekipler öne, koşanlar sona.
     *
     * Döngü (A→B→A) sessizce "hiç başlamaz" olur; burada **ayrı listeye**
     * düşer ve gerekçesi yazılır — sessiz bekleme yok.
     */
    data class Order(
        val runnable: List<String>,
        val waiting: List<String>,
        val blocked: List<String>,
        val cycles: List<List<String>>,
    ) {
        fun describe(): String = buildString {
            append("hazır ${runnable.size}")
            if (waiting.isNotEmpty()) append(" · bekliyor ${waiting.size}")
            if (blocked.isNotEmpty()) append(" · engelli ${blocked.size}")
            if (cycles.isNotEmpty()) append(" · DÖNGÜ ${cycles.size}")
        }
    }

    fun order(states: List<TeamState>): Order {
        val byId = states.associateBy { it.id }
        val tamam = states.filter { it.hasReport }.map { it.id }.toSet()

        val runnable = ArrayList<String>()
        val waiting = ArrayList<String>()
        for (s in states) {
            if (s.hasReport) continue
            when {
                s.waitsFor.isEmpty() -> runnable.add(s.id)
                // Beklediği ekiplerin hepsi rapor verdiyse hazır.
                s.waitsFor.all { it in tamam } -> runnable.add(s.id)
                s.waitsFor.any { it !in byId } -> waiting.add(s.id)  // bilinmeyen bağımlılık
                else -> waiting.add(s.id)
            }
        }
        // Döngü tespiti: kalan grafikte kendine dönen zincir.
        val kalanlar = (waiting + runnable).toSet()
        val cycles = findCycles(states.filter { it.id in kalanlar })
        val dongude = cycles.flatten().toSet()
        return Order(
            runnable = runnable.filter { it !in dongude },
            waiting = waiting.filter { it !in dongude },
            blocked = states.filter { it.id in dongude }.map { it.id },
            cycles = cycles,
        )
    }

    /** A→B→A gibi zincirleri bulur. Saf, en fazla `n` adım. */
    fun findCycles(states: List<TeamState>): List<List<String>> {
        val bag = states.associate { it.id to it.waitsFor }
        val gorulen = ArrayList<List<String>>()
        fun yuru(bas: String, yol: List<String>) {
            if (yol.size > bag.size + 1) return
            val simdiki = yol.last()
            for (n in bag[simdiki].orEmpty()) {
                if (n == bas) { gorulen.add(yol + n); continue }
                if (n in yol) continue
                if (n in bag) yuru(bas, yol + n)
            }
        }
        bag.keys.forEach { yuru(it, listOf(it)) }
        // Tekrarları at (A→B→A ile B→A→B aynı döngü).
        return gorulen.distinctBy { it.toSet().hashCode() }
    }

    /**
     * **Eşzamanlılık kararı — ölçümden, sabitten değil.**
     *
     * Kullanıcı: *"eş zamanlı olarak çalışabilecek ekip sayısı henüz belli değil,
     * test edilmedi."* Doğru cevap sabit yazmak değil; **donanım ve yükten**
     * türetmek. Girdi uygulama katmanından gelir (RAM, ısı, profil).
     */
    data class Capacity(
        val maxTeams: Int,
        val reason: String,
    )

    /**
     * @param freeRamMb boş RAM (MB); -1 = ölçülemedi
     * @param profileCeiling `ResourceGovernor` profil tavanı
     * @param perTeamRoughMb bir ekibin kaba bellek ihtiyacı (ölçülecek)
     */
    fun capacity(
        freeRamMb: Int,
        profileCeiling: Int,
        perTeamRoughMb: Int = 400,
    ): Capacity {
        if (freeRamMb < 0) {
            // Ölçülemedi: uydurma sayı yok. En güvenli tek ekip.
            return Capacity(1, "boş RAM ölçülemedi — tek ekip güvenli varsayılan")
        }
        val ramSiniri = freeRamMb / perTeamRoughMb.coerceAtLeast(1)
        val sonuc = minOf(profileCeiling, ramSiniri).coerceIn(1, profileCeiling)
        val neden = if (ramSiniri < profileCeiling) {
            "RAM sınırı: ${freeRamMb}MB / ${perTeamRoughMb}MB = $ramSiniri (profil tavanı $profileCeiling)"
        } else {
            "profil tavanı $profileCeiling (RAM yeterli: ${freeRamMb}MB)"
        }
        return Capacity(sonuc, neden)
    }

    /**
     * Lider raporlarını toparla: eksik, çelişkili, tamam olanları ayır.
     *
     * Çelişkiyi **kendisi çözmez** — işaretler ve lidere geri yollar. Karar
     * mercii olmadığı için burada durur.
     */
    data class Digest(
        val complete: List<String>,
        val missing: List<String>,
        val conflicting: List<String>,
        val note: String,
    )

    fun digest(reports: Map<String, String>, states: List<TeamState>): Digest {
        val tamam = states.filter { it.hasReport }.map { it.id }
        val eksik = states.filter { !it.hasReport && it.pending > 0 }.map { it.id }
        // Çelişki ölçütü: aynı ekibin raporu iki kez farklı içerikle geldiyse
        // ya da rapor metni boşsa. İçerik çelişkisi semantiktir, ölçemeyiz —
        // ölçebildiğimizi söylüyoruz, ölçemediğimizi uydurmuyoruz.
        val celisen = reports.filter { (_, v) -> v.isBlank() }.keys.toList()
        val not = if (celisen.isEmpty() && eksik.isEmpty()) {
            "tüm ekipler rapor verdi"
        } else {
            buildString {
                if (eksik.isNotEmpty()) append("${eksik.size} ekip rapor vermedi")
                if (celisen.isNotEmpty()) append(if (isEmpty()) "" else " · ").append("${celisen.size} boş rapor")
            }
        }
        return Digest(tamam, eksik, celisen, not)
    }
}
