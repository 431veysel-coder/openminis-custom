package com.openminis.app.agent.team

import kotlinx.coroutines.channels.Channel

/**
 * [F6 · 2026-11-30] **Adım modu — zaman kontrolü.**
 *
 * ## Neden müdahaleden ayrı
 *
 * `UserSteer` **içerik** kontrolü (not, görüş). Bu sınıf **zaman** kontrolü:
 * koşu kendiliğinden ilerlesin mi, yoksa her adımda kullanıcı mı bassın.
 * İkisini tek sınıfa koymak, "durdur" ile "duraklat"ı karıştırır.
 *
 * ## Neden kanal, neden bayrak değil
 *
 * Adım kapısı döngünün ortasında bir **bekleme noktası**. Bir `volatile var
 * proceed` bayrağı, kontrolü yoklayan bir uyku döngüsü gerektirir (CPU yakar,
 * gecikme ekler). `Channel.receive()` askıda bekler: ne CPU harcar ne gecikme
 * ekler, ve iptal edildiğinde `CancellationException` ile temiz kapanır —
 * koşunun `catch (CancellationException)` yolu zaten bunu bekliyor.
 *
 * ## Neden `AUTO` varsayılan
 *
 * Mevcut davranış (kendiliğinden koşan koşu) **değişmemeli**. Adım modu
 * kullanıcı istediğinde açılır; `gate()` o zaman askıya alır.
 *
 * ## ⏭ "Tümünü bitir"
 *
 * `runAll()` modu `AUTO`'ya çevirir **ve** bir izin bırakır: o an kapıda
 * bekleyen adım uyanır, sonraki adımlar zaten beklemez. Bu yüzden "tümünü
 * bitir" kaybolmuş bir izin bırakmaz.
 */
class StepController(initial: CouncilMode = CouncilMode.AUTO) {

    /** Volatile: UI iş parçacığı yazar, koşu iş parçacığı okur. */
    @Volatile
    var mode: CouncilMode = initial
        private set

    private val permits = Channel<Unit>(Channel.UNLIMITED)

    /** Kaç adım gerçekten basıldı. Kayıtta "adım 7" yazmak için. */
    @Volatile
    var stepsTaken: Int = 0
        private set

    /** ▶ Sıradaki adım: bir izin bırakır. */
    fun next() {
        permits.trySend(Unit)
    }

    /** ⏭ Tümünü bitir: otomatiğe dön, bekleyeni uyandır. */
    fun runAll() {
        mode = CouncilMode.AUTO
        permits.trySend(Unit)
    }

    /** ⏸ Duraklat: uçuştaki adım biter, sonra bekle. */
    fun pause() {
        mode = CouncilMode.STEP
    }

    /** ▶▶ Otomatiğe dön (duraklatmanın tersi), izin bırakmadan. */
    fun resume() {
        mode = CouncilMode.AUTO
    }

    /**
     * Kapı. Otomatik modda **anında** döner (maliyet: bir dal okuması).
     * Adım modunda kullanıcı basana kadar askıda kalır.
     *
     * Dönüş: bu adımın numarası (1'den), ya da `null` — otomatik modda
     * numara anlamsız, kayıt "adım" yazmaz.
     */
    suspend fun gate(): Int? {
        if (mode == CouncilMode.AUTO) return null
        permits.receive()
        // İzin beklerken "tümünü bitir" gelmiş olabilir: o zaman bu adım
        // numaralanmaz, koşu otomatik devam eder.
        if (mode == CouncilMode.AUTO) return null
        stepsTaken += 1
        return stepsTaken
    }
}
