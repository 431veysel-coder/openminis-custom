package com.openminis.app.agent.team

/**
 * [2026-12-14] **Lider incelemesi — biten işi kabul et ya da gerekçeyle geri gönder.**
 *
 * ## Kullanıcının isteği
 *
 * *"Üyeler görevleri bittiği zaman 'görev bitti' diye tetikleme yapacak, ekip
 * liderine 'görevi bitirdim' diyecek, raporu liderin önüne sunacak; lider bu
 * sonuçları inceleyebilecek, düzeltmesi gereken konularda tekrardan üye 'bu
 * konuyu düzelt, şurada hata var' diyebileceği şekilde olacak."*
 *
 * ## Neden `TeamLoop` içine gömülmedi
 *
 * `TeamLoop` 800+ satır ve tek sorumluluğu **turları koşturmak**. İnceleme
 * kararı (kabul/red + geri gönderme turu) ayrı bir sorumluluk: saf, testli ve
 * `TeamLoop`'un içinden çağrılabilir. Bu deponun kuralı: yeni sorumluluk =
 * yeni dosya.
 *
 * ## Neden gerekçesiz red imkânsız
 *
 * Ölçülmüş gözlem: "tekrar yap" tek başına üyeyi **aynı sonuca** götürür.
 * Gerekçe olmadan ikinci tur, ilk turun kopyasıdır; ikisi de token yakar.
 * Bu yüzden red yalnız **kusur listesiyle** geçerlidir ve kusur listesi
 * `TaskTimeline.Rework.reason` alanına yazılır.
 *
 * ## Neden tur tavanı
 *
 * Lider "beğenmedim" derse ve üye hiçbir zaman beğendiremezse sonsuz döngü
 * olur. Tavan aşılınca **kabul edilmemiş ama durdurulmuş** olarak kapanır ve
 * gerekçesi raporda görünür — sessizce kabul etmiyoruz.
 */
object TeamRework {

    /** İnceleme kararı — çağıranın uygulayacağı saf çıktı. */
    sealed interface Decision {
        /** İş kabul; sıradaki göreve geçilir. */
        data class Accept(val member: String, val deliverable: String) : Decision

        /**
         * İş geri gönderildi. [reason] **boş olamaz** — boşsa [Decision.Reject]
         * üretilmez, bu tip kurulamaz (aşağıdaki `require`).
         */
        data class Reject(val member: String, val reason: String, val round: Int) : Decision

        /**
         * Tavan aşıldı: kabul edilmedi, ama tur açılmıyor.
         * Rapor bunu **açıkça** yazar; kabul gibi görünmez.
         */
        data class Exhausted(val member: String, val lastReason: String, val rounds: Int) : Decision
    }

    /** Bir görevin izin verilen geri gönderme turu. */
    const val MAX_REWORK_ROUNDS: Int = 2

    /**
     * Liderin metninden kararı çıkarır.
     *
     * Modelin serbest metni **tahmin edilmez**: yalnız iki açık işaret aranır.
     * `KABUL` görülürse kabul; `RED:` görülürse sonrası gerekçedir. Hiçbiri
     * yoksa karar **verilmemiş** sayılır — uydurma yok.
     *
     * @return `null` = lider karar vermedi (çağıran bunu "onay bekliyor" diye
     *   göstermek zorunda; sessiz kabul yasak)
     */
    fun parse(reviewText: String): Parsed? {
        val t = reviewText.trim()
        if (t.isEmpty()) return null
        // Karar işaretleri büyük/küçük harf duyarsız; gerekçe olduğu gibi alınır.
        val kabul = Regex("""^\s*KABUL\b""", RegexOption.IGNORE_CASE).containsMatchIn(t) ||
            Regex("""\bKABUL\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(t)
        val red = Regex("""^\s*RED\s*:""", RegexOption.IGNORE_CASE).find(t)
            ?: Regex("""\bRED\s*:""", RegexOption.IGNORE_CASE).find(t)

        return when {
            red != null -> {
                val gerekce = t.substring(red.range.last + 1).trim()
                Parsed(accept = false, reason = gerekce)
            }
            kabul -> Parsed(accept = true, reason = "")
            else -> null
        }
    }

    data class Parsed(val accept: Boolean, val reason: String)

    /**
     * Kararı uygulanabilir hâle getirir.
     *
     * @param round bu görevde **şimdiye kadar** yapılan geri gönderme sayısı
     * @throws IllegalArgumentException gerekçesiz red verilirse (çağıranın hatası)
     */
    fun decide(
        member: String,
        deliverable: String,
        parsed: Parsed?,
        round: Int = 0,
        maxRounds: Int = MAX_REWORK_ROUNDS,
    ): Decision {
        if (parsed == null) {
            // Karar yok: kabul ETMİYORUZ, tur açmıyoruz; "onay bekliyor" durumu.
            return Decision.Exhausted(member, "lider karar vermedi", round)
        }
        if (parsed.accept) return Decision.Accept(member, deliverable)

        require(parsed.reason.isNotBlank()) {
            "gerekçesiz red: '$member' geri gönderilemez — gerekçesiz 'tekrar yap' " +
                "üyeyi aynı sonuca götürür ve turu boşa atar"
        }
        return if (round >= maxRounds) {
            Decision.Exhausted(member, parsed.reason, round)
        } else {
            Decision.Reject(member, parsed.reason, round + 1)
        }
    }

    /**
     * Geri gönderme turu için üyeye verilecek **tek cümlelik** talimat.
     *
     * Kusur listesiyle birlikte ilk görev metni de verilir; aksi hâlde üye
     * neyi düzelteceğini bilir ama neyi yaptığını unutur.
     */
    fun reworkInstruction(originalTask: String, reason: String): String = buildString {
        append("Önceki tesliminde şu kusur bildirildi:\n- ")
        append(reason.trim())
        append("\n\nYalnız bu kusuru düzelt. Görev: ")
        append(originalTask.trim())
        append("\n\nKanıt zorunlu: dosya yolu, komut çıktısı ya da sayı.")
    }

    /** Raporda tek satır: hangi üye, kaç tur, son gerekçe. */
    fun summary(decisions: List<Decision>): String {
        if (decisions.isEmpty()) return "inceleme yok"
        val kabul = decisions.count { it is Decision.Accept }
        val red = decisions.count { it is Decision.Reject }
        val tukendi = decisions.count { it is Decision.Exhausted }
        return buildString {
            append("$kabul kabul")
            if (red > 0) append(" · $red geri gönderildi")
            if (tukendi > 0) append(" · $tukendi tur tükendi")
        }
    }
}
