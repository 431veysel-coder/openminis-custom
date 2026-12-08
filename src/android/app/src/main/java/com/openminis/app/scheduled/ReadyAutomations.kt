package com.openminis.app.scheduled

/**
 * [g147 · 2026-12-08] **Hazır otomasyonlar** — sıfırdan kural yazmak yerine
 * çalıştığı kanıtlanmış dört iş.
 *
 * ## Neden şablon, neden ayrı motor değil
 *
 * Otomasyonun **çalıştırıcısı** zaten var: `ScheduledTask` + `ScheduledTaskManager`
 * + alarm. Buradaki her şablon bir `ScheduledTask` üretir — kendi zamanlayıcısını
 * açmaz (K8). Şablonun değeri **metinde**: kullanıcı ne yazacağını bilmiyor,
 * biz biliyoruz çünkü bu işleri bu depoda elle yaptık.
 *
 * ## Doğruluk kuralı
 *
 * Her şablonun `prompt`'u **gerçekten çalışan bir komuta** dayanır. Uydurma
 * iş yazmak, üç hafta sonra sessizce hata veren bir otomasyon bırakır. Bu
 * yüzden her birinin yanında kaynak dosya yazılı.
 *
 * ## Ölçülen arıza
 *
 * Zamanlanmış görevler `enabled:false` doğuyor ve kimse açmıyordu: kullanıcı
 * "otomasyon" istiyor, boş bir form görüyor, bırakıyor. Şablon o boşluğu
 * doldurur — bir dokunuşla kurulmuş, açık, çalışan iş.
 */
object ReadyAutomations {

    /** Sağlık kontrolü sonucunun nereye yazılacağını da söyler. */
    data class Template(
        val id: String,
        val title: String,
        /** Kullanıcıya görünen tek cümle — ne yapar, neden. */
        val reason: String,
        /** `ScheduledTask.create`'e gidecek istem metni. */
        val prompt: String,
        val hour: Int,
        val minute: Int,
        val repeat: ScheduledRepeatMode,
        val days: Set<Int> = emptySet(),
        /** Şablonun dayandığı gerçek komut/dosya — gelecekteki okuyucu için. */
        val groundedIn: String,
    )

    // Calendar.DAY_OF_WEEK: 2=Pazartesi ... 7=Cumartesi
    private const val MONDAY = 2
    private const val SUNDAY = 1

    val ALL: List<Template> = listOf(
        Template(
            id = "tmp-sweep",
            title = "Konuk /tmp temizliği",
            reason = "Her apt/pip çağrısı /tmp'de dizin bırakır; rootfs güncellemesinde korunur, sızıntı kalıcıdır.",
            prompt = "Konuk /tmp dizininde 24 saatten eski girdileri listele ve " +
                "StaleTempSweeper kurallarına uyanları sil. Silmeden önce sayıyı ve " +
                "toplam boyutu yaz; beyaz liste (.X11-unix, tmp, .ice-unix) korunur.",
            hour = 4, minute = 10,
            repeat = ScheduledRepeatMode.DAILY,
            groundedIn = "sandbox/TempSweep.kt · StaleTempSweeper.kt",
        ),
        Template(
            id = "backup",
            title = "Günlük yedek",
            reason = "Yedek yoksa cihaz kaybı = veri kaybı. Bir kez kanıtlandı: workspace oturumluktu, 2 545 satır kod kayboldu.",
            prompt = "Günlük yedeği al: `araclar/yedek.py al` çalıştır, ardından " +
                "`denetle` ile sha256 manifestini doğrula. Sonuçta kaç dosya, kaç MB yaz.",
            hour = 9, minute = 10,
            repeat = ScheduledRepeatMode.DAILY,
            groundedIn = "shared/araclar/yedek.py",
        ),
        Template(
            id = "version-check",
            title = "Haftalık sürüm kontrolü",
            reason = "Yayın sayfası 14 sürüm geride kaldı ve kimse görmedi. Bu kontrol onu bir haftada yakalar.",
            prompt = "`scripts/ozel/yayin-denetim.py --refresh` çalıştır. Sapma 2'yi " +
                "geçtiyse kaç sürüm geride olduğunu ve yayınlamak için tek komutu yaz.",
            hour = 8, minute = 0,
            repeat = ScheduledRepeatMode.CUSTOM,
            days = setOf(MONDAY),
            groundedIn = "scripts/ozel/yayin-denetim.py",
        ),
        Template(
            id = "log-prune",
            title = "Log budama",
            reason = "Uzun oturumlar log'u şişirir; disk dolduğunda değil, dolmak üzereyken görülmeli.",
            prompt = "`scripts/ozel/io-denetim.py` çalıştır. Bütçe uyarısı varsa en " +
                "büyük 5 dosyayı ve hangisinin silinebilir olduğunu yaz.",
            hour = 3, minute = 30,
            repeat = ScheduledRepeatMode.CUSTOM,
            days = setOf(SUNDAY),
            groundedIn = "scripts/ozel/io-denetim.py",
        ),
    )

    fun byId(id: String): Template? = ALL.firstOrNull { it.id == id }

    /** Şablondan `ScheduledTask` — tek yönlü dönüşüm, yan etkisiz. */
    fun toTask(
        t: Template,
        label: String = t.title,
        nowMs: Long = System.currentTimeMillis(),
    ): ScheduledTask = ScheduledTask(
        label = label,
        timeOfDayHour = t.hour,
        timeOfDayMinute = t.minute,
        repeatMode = t.repeat,
        customDays = t.days,
        prompt = t.prompt,
        enabled = true,
        createdAt = nowMs,
    )

    /** Ekranda gösterilecek saat: "04:10" ya da "Pzt 08:00". */
    fun scheduleLabel(t: Template): String {
        val saat = "%02d:%02d".format(t.hour, t.minute)
        return when (t.repeat) {
            ScheduledRepeatMode.DAILY -> "Her gün $saat"
            ScheduledRepeatMode.WEEKDAYS -> "Hafta içi $saat"
            ScheduledRepeatMode.ONCE -> "Bir kez $saat"
            ScheduledRepeatMode.CUSTOM -> when (t.days) {
                setOf(MONDAY) -> "Pazartesi $saat"
                setOf(SUNDAY) -> "Pazar $saat"
                else -> saat
            }
        }
    }
}
