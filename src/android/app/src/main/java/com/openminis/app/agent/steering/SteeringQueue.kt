package com.openminis.app.agent.steering

/**
 * [2026-12-06 · g59 / U1] **Koşu sırasında yönlendirme kuyruğu.**
 *
 * ## Sorun (ölçülmüş davranış)
 *
 * Ajan bir turda model çağrısı + araç çağrıları yaparken kullanıcı bir şey
 * yazdığında bugün **tek yol** var: koşuyu iptal et, baştan gönder. İptal,
 * o ana kadar yapılan işi de atıyor — 10 dakikalık koşu 3 saniyelik bir not
 * yüzünden çöpe gidiyor.
 *
 * ## Çözüm: tur sınırında enjeksiyon
 *
 * Mesaj, süren turu **kesmez**; `tur N+1`'in isteğine düz kullanıcı sözü olarak
 * eklenir. Model, sürmekte olan işin içine notu katar. Semantik, `pi` ajanının
 * `steer()` modeliyle aynı (agent.ts: PendingMessageQueue + steer()):
 * "koşuyu bölme, bir sonraki turda söyle".
 *
 * ## Neden ayrı sınıf, neden `ChatViewModel` içinde değil
 *
 * Bu kural **teste tabi**: (a) tur sınırından önce drain edilmez, (b) drain
 * sırası korunur, (c) kapasite aşılınca **en eski** düşer ve düştüğü
 * bildirilir, (d) aynı metin arka arkaya iki kez yazılırsa tek satır olur.
 * Bunların hiçbiri 22 bin satırlık bir dosyada doğrulanamaz.
 *
 * ## Neden `StateFlow` değil
 *
 * Kuyruk kısa ömürlü ve drain atomik olmalı: iki tur aynı anda drain ederse
 * mesaj iki kez gider. `synchronized` + düz liste, niyeti açık tutar.
 * Arayüz için `pendingCount` yeter (çip üzerinde "1 bekliyor" göstermek).
 *
 * @param capacity tavan. Aşılırsa **en eski** düşer: kullanıcı son söylediğini
 *   önemser; sessizce atılan mesaj sayısı [drain] sonucunda `dropped` olarak
 *   döner, böylece arayüz "2 mesaj düştü" diyebilir.
 */
class SteeringQueue(private val capacity: Int = DEFAULT_CAPACITY) {

    companion object {
        /** 8: bir insanın bir turda yazacağından fazla; tavan da bir koruma. */
        const val DEFAULT_CAPACITY = 8
    }

    init {
        require(capacity > 0) { "capacity pozitif olmalı" }
    }

    private val lock = Any()
    private val items = ArrayDeque<String>()
    private var droppedCount = 0

    /** Kuyrukta bekleyen mesaj sayısı (arayüz çipi için). */
    val pendingCount: Int get() = synchronized(lock) { items.size }

    /** Şimdiye kadar tavan yüzünden düşen mesaj sayısı. */
    val dropped: Int get() = synchronized(lock) { droppedCount }

    /**
     * Mesajı kuyruğa alır. Dönüş: **kabul edildi mi**.
     *
     * Boş/boşluk mesaj kabul edilmez (kullanıcı yanlışlıkla Enter'a bastıysa
     * modelin bağlamına boş bir kullanıcı turu girmemeli).
     *
     * Aynı metin kuyruğun **sonundakiyle** aynıysa tekrar eklenmez: çift tıklama
     * iki kez "devam et" göndermek, modeli iki kez aynı işi yapmaya iter.
     */
    fun offer(text: String): Boolean {
        val clean = text.trim()
        if (clean.isEmpty()) return false
        synchronized(lock) {
            if (items.lastOrNull() == clean) return false
            while (items.size >= capacity) {
                items.removeFirst()
                droppedCount++
            }
            items.addLast(clean)
            return true
        }
    }

    /**
     * Tur sınırında çağrılır: bekleyenleri **sırayla** verir ve kuyruğu boşaltır.
     *
     * Boşsa boş liste döner (çağıran "enjekte edilecek bir şey yok" diye ayırt
     * edebilsin; `null` ile `emptyList` farkı burada anlamsız olurdu).
     */
    fun drain(): List<String> = synchronized(lock) {
        if (items.isEmpty()) return emptyList()
        val out = items.toList()
        items.clear()
        out
    }

    /**
     * Modelin göreceği tek metin bloğu.
     *
     * Neden etiketli: kuyruktan gelen söz, kullanıcının **o an** yazdığı söz
     * gibi görünmeli ama modelin "bu bir düzeltme mi, ek görev mi" ayrımını
     * yapabilmesi için bağlam taşımalı. Etiket kısa tutuldu — uzun önek her
     * turda jeton yakar.
     */
    fun format(messages: List<String>): String {
        if (messages.isEmpty()) return ""
        if (messages.size == 1) return messages.first()
        return buildString {
            appendLine("(çalışırken eklenen notlar — sırayla dikkate al)")
            messages.forEachIndexed { i, m -> appendLine("${i + 1}. $m") }
        }.trimEnd()
    }

    /** Koşu bitince / iptal edilince çağrılır: bekleyenler sessizce kaybolmasın. */
    fun clear(): List<String> = synchronized(lock) {
        val out = items.toList()
        items.clear()
        out
    }
}
