package com.openminis.app.ui.controlpanel


/**
 * [2026-12-14] **Minix Control Panel — modül sözleşmesi ve kayıt defteri.**
 *
 * ## Belge
 *
 * Kullanıcının `MINIX CONTROL PANEL` tasarım belgesi (v1.0) 8 modül, sekmeli işlem
 * merkezi ve kişiselleştirme istiyor. Belgenin kendi sınırı: *"mevcut kaynak kodu
 * değiştirilmeyecek; entegrasyon planı önce çıkarılacak."*
 *
 * ## Neden bu dosya önce
 *
 * Belgenin kendi öncelik sırası: **1) panel çekirdeği, 2) modül kayıt sistemi**.
 * Modülleri tek tek yazmadan önce onları **kaydeden** bir sözleşme olmalı; yoksa
 * her modül panele elle bağlanır ve 9. modül geldiğinde panel yeniden yazılır.
 *
 * ## Tasarım kuralı: panel modüllere BAĞIMLI DEĞİL
 *
 * Belgenin en önemli ilkesi: *"Control Panel, modüllerin birbiriyle kontrollü
 * şekilde iletişim kurmasını sağlayan bağımsız merkezi katman."* Bu yüzden
 * `PanelModule` yalnız `id/başlık/ikon/görünürlük/çizim` taşır; bir modül
 * `TeamStore`'u doğrudan çağırmaz — **panel onu çağırır**. Böylece modül
 * eklemek paneli değiştirmez.
 *
 * ## Uydurma yasası burada da geçerli
 *
 * Bir modülün verisi ölçülemiyorsa `PanelModule.availability` `MEASURING`
 * döner ve satır "ölçülmedi" yazar. Sahte sayı basılmaz.
 */
object PanelModules {

    /** Belgenin ilk sürüm modülleri — sıra belgeden. */
    enum class Id(val wire: String, val title: String, val emoji: String) {
        SYSTEM("system", "Sistem ve donanım", "📊"),
        AI("ai", "AI kontrol merkezi", "🤖"),
        TEAM("team", "Ekip yönetimi", "👥"),
        FILES("files", "Proje ve dosya", "📁"),
        TERMINAL("terminal", "Terminal", "⌨️"),
        MEMORY("memory", "Hafıza ve bağlam", "🧠"),
        TOOLS("tools", "Araçlar ve bağlantılar", "🔧"),
        BUILD("build", "Derleme ve yayın", "📦"),
    }

    /**
     * Modülün o an ne durumda olduğu.
     *
     * `MEASURING` önemli: ölçüm yapılmadıysa modül "0" göstermez, "ölçülmedi"
     * gösterir (belgenin açık şartı: *"tahmini değer gerçek ölçüm gibi
     * sunulmamalıdır"*).
     */
    enum class Availability(val label: String) {
        READY("hazır"),
        MEASURING("ölçülüyor…"),
        UNAVAILABLE("kullanılamıyor"),
        NOT_MEASURED("ölçülmedi"),
    }

    /**
     * Bir modülün panelde görünmesi için gereken tek sözleşme.
     *
     * @param badge sağ üstte tek satır özet (ör. "%72", "3 ekip", "2 iş").
     *   `null` = gösterilecek sayı yok — sahte "0" yazmıyoruz.
     */
    data class PanelModule(
        val id: Id,
        val availability: Availability = Availability.READY,
        val badge: String? = null,
        /** Hızlı erişim satırı — kullanıcıya tek cümle. */
        val summary: String = "",
        /** Modül tıklanınca gidilecek rota (uygulamanın mevcut rotalarından). */
        val route: String? = null,
        /** Belgenin öncelik sırası; küçük önce. */
        val priority: Int = 50,
    )

    /** Kayıt defteri — panel bunu okur, modüller kendini buraya ekler. */
    object Registry {
        private val modules = LinkedHashMap<Id, PanelModule>()

        /** Modülü kaydeder/günceller. Aynı id iki kez eklenirse **güncellenir**. */
        fun register(m: PanelModule) {
            modules[m.id] = m
        }

        fun all(): List<PanelModule> =
            modules.values.sortedWith(compareBy({ it.priority }, { it.id.ordinal }))

        fun get(id: Id): PanelModule? = modules[id]

        fun clear() = modules.clear()

        /** Panelde kaç modül var — belgede 8 olmalı. */
        fun count(): Int = modules.size
    }

    /**
     * Belgenin 8 modülü için **başlangıç kaydı**.
     *
     * Neden burada: panel açıldığında boş görünmemeli. Bu satırlar gerçek
     * rotalara bağlanır (uygulamada zaten var olan ekranlar); verisi ölçülmemiş
     * olanlar `NOT_MEASURED` işaretlenir.
     */
    fun seedRoutes(): List<PanelModule> = listOf(
        PanelModule(Id.SYSTEM, Availability.NOT_MEASURED, null,
            "CPU · RAM · depolama · pil", com.openminis.app.ui.navigation.Routes.SETTINGS, priority = 10),
        PanelModule(Id.AI, Availability.NOT_MEASURED, null,
            "Modeller, sağlayıcılar, yanıt süreleri", com.openminis.app.ui.navigation.Routes.MODEL_HEALTH, priority = 20),
        PanelModule(Id.TEAM, Availability.READY, null,
            "Ekipler, üyeler, görevler, kaynak", com.openminis.app.ui.navigation.Routes.TEAMS_RUNNING, priority = 30),
        PanelModule(Id.FILES, Availability.NOT_MEASURED, null,
            "Proje, dosya ağacı, son açılanlar", null, priority = 40),
        PanelModule(Id.TERMINAL, Availability.NOT_MEASURED, null,
            "Süreçler, komut geçmişi", null, priority = 50),
        PanelModule(Id.MEMORY, Availability.READY, null,
            "Katmanlar, bağlam yüzdesi", com.openminis.app.ui.navigation.Routes.MEMORY_LAYERS, priority = 60),
        PanelModule(Id.TOOLS, Availability.NOT_MEASURED, null,
            "MCP, araçlar, bağlantılar", null, priority = 70),
        PanelModule(Id.BUILD, Availability.NOT_MEASURED, null,
            "APK/web derleme durumu", null, priority = 80),
    )
}
