package com.openminis.app.agent

/**
 * [H-031] Kısmi akış düşmesinden sonra otomatik devam kararı.
 *
 * ## Ölçülen sorun
 *
 * Yanıtın bir kısmı geldikten sonra soket düşerse ChatViewModel bunu
 * "kesildi" olarak işaretliyor ve kullanıcıya Devam et düğmesi sunuyor.
 * Kullanıcı o anda ekranda değilse sohbet yarım kalıyor.
 *
 * ## Neden "devam edilebilir" tek başına yetmez
 *
 * canResume üç ayrı durumda true olur:
 *  1. kısmi akış düşmesi        -> kendiliğinden devam DOGRU
 *  2. kullanıcı Durdur'a bastı  -> kendiliğinden devam YANLIS (hiçe sayma)
 *  3. tur tavanı aşıldı         -> kendiliğinden devam YANLIS (kaçak koşuyu besler)
 *
 * Bu yüzden karar canResume'a değil çıkış nedenine bakar.
 *
 * ## Neden bir kez
 *
 * Ağ sürekli düşüyorsa her seferinde yeniden denemek sonsuz döngü ve jeton
 * israfı olur. İkinci düşmede karar kullanıcıya kalır.
 *
 * Saf: zaman/ağ/dosya yok. JVM'de sınanır.
 */
object PartialDropResume {

    /** Yalnız bu çıkış nedeni otomatik devamı hak eder. */
    const val EXIT_REASON: String = "stream-dropped-partial"

    /**
     * Kendiliğinden devam edilmeli mi?
     *
     * @param exitReason son kosunun bitis nedeni.
     * @param canResume  oturumda devam edilebilir bir yanıt var mı.
     * @param alreadyTried bu kesinti için bir kez denendi mi.
     */
    fun shouldResume(exitReason: String?, canResume: Boolean, alreadyTried: Boolean): Boolean {
        if (exitReason != EXIT_REASON) return false
        if (alreadyTried) return false
        return canResume
    }
}
