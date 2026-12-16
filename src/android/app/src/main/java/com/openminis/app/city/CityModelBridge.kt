// ============================================================================
//  OpenMinis City v5 — 31 · Model çağrısı köprüsü
//  Kural: cevap UYDURULMAZ. Model istemcisi yoksa çağrı Err döner ("model yok");
//  model varsa cevap HAM haliyle kanıt olarak kaydedilir. Varsayılan istemci
//  `CliModelClient` (v4, `minis-model-use run`), testte sahte istemci enjekte edilir.
//  Zaman aşımı ayardan gelir: models.probeTimeoutSeconds.
// ============================================================================
package com.openminis.app.city

class CityModelBridge(
    private val v5: CityV5,
    /** null = model istemcisi bağlı değil → çağrılar dürüstçe Err döner. */
    private val client: ModelClient? = null,
) {
    private fun router(): ModelRouter? {
        val c = client ?: return null
        val timeout = v5.probeTimeoutSeconds() * 1000L
        return ModelRouter(listOf(c), timeout.coerceAtLeast(1_000))
    }

    /** Vatandaşa atanmış ilk model koltuğunu çözer (yoksa Err). */
    fun modelFor(citizen: CitizenId): Outcome<ModelId> {
        val seat = v5.board.value.seatsOf(citizen).firstOrNull()
            ?: return err("NO_MODEL_ASSIGNED", "${citizen.value} üyesine model atanmamış (Sağlayıcılar → seçili koltuk → üyeye ata)")
        return Outcome.Ok(seat.modelId)
    }

    /** Tek çağrı: model + istem → ham yanıt. İstemci yoksa Err("MODEL_NOT_CONFIGURED"). */
    suspend fun call(model: ModelId, prompt: String): Outcome<ModelAnswer> {
        val r = router() ?: return err("MODEL_NOT_CONFIGURED", "model istemcisi bağlı değil (ModelClient yok)")
        return r.firstSuccess(model, prompt)
    }

    /**
     * Üye sohbeti: kullanıcı mesajı kaydedilir → model çağrılır → cevap HAM olarak eklenir.
     * Model yoksa mesaj kaydı düşer ama cevap yazılmaz (uydurma yok).
     */
    suspend fun chat(citizen: CitizenId, text: String): Outcome<ChatLine> {
        val said = v5.sayTo(citizen, text)
        if (said is Outcome.Err) return said
        val model = when (val m = modelFor(citizen)) {
            is Outcome.Err -> return m
            is Outcome.Ok -> m.value
        }
        val c = v5.engine.state.value.citizen(citizen)
        val prompt = buildString {
            appendLine("Sen şehirdeki bir üyesin: ${c?.name ?: citizen.value}.")
            appendLine("Rol: ${c?.roleId?.value ?: "?"}. Enerji: ${c?.energy?.level ?: "?"}.")
            appendLine("Kullanıcı sordu: $text")
            append("Kısa ve doğrudan cevap ver. Bilmediğin sayıyı uydurma; 'ölçülmedi' de.")
        }
        return when (val ans = call(model, prompt)) {
            is Outcome.Err -> ans
            is Outcome.Ok -> v5.replyFrom(citizen, ans.value.text)
        }
    }

    /**
     * Çoklu model odası: koltuk için o fazın talimatı + isteğe bağlı ek not → taslak/revizyon.
     * Cevabın ham hali kanıt olarak da geçirilir (kanıt kapısı bunu denetler).
     */
    suspend fun multiDraft(sessionId: String, seatKey: String, extra: String = ""): Outcome<MultiModelSession> {
        val session = v5.multi.value.firstOrNull { it.id == sessionId } ?: return err("MM_NOT_FOUND", "oturum yok: $sessionId")
        val slot = session.slotOf(seatKey) ?: return err("MM_NO_SLOT", "koltuk yok: $seatKey")
        val prompt = MultiModelEngine.instructions(session, seatKey) + (if (extra.isBlank()) "" else "\nEk: $extra")
        return when (val ans = call(slot.modelId, prompt)) {
            is Outcome.Err -> ans
            is Outcome.Ok -> when (session.phase) {
                MultiPhase.DRAFT -> v5.multiDraft(sessionId, seatKey, ans.value.text, evidence = ans.value.text)
                MultiPhase.REVISION -> v5.multiRevision(sessionId, seatKey, ans.value.text, evidence = ans.value.text)
                else -> err("MM_WRONG_PHASE", "${session.phase} fazında taslak çağrısı yapılmaz")
            }
        }
    }

    /** Oda konuşması: koltuktaki vatandaşın modeliyle konuşur (koltukta vatandaş yoksa Err). */
    suspend fun roomSpeak(roomId: String, speakerLabel: String, extra: String = ""): Outcome<DeliberationRoom> {
        val room = v5.rooms.value.firstOrNull { it.id == roomId } ?: return err("ROOM_NOT_FOUND", "oda yok: $roomId")
        val seat = room.seats.firstOrNull { it.label == speakerLabel } ?: return err("ROOM_NO_SEAT", "koltuk yok: $speakerLabel")
        val model = seat.modelId ?: seat.citizenId?.let { modelFor(it).valueOrNull() }
            ?: return err("NO_MODEL_ASSIGNED", "'$speakerLabel' koltuğunda model/atanmış üye yok")
        val prompt = "Oda: ${room.title} (${room.phase})\nKonu: ${room.topic}\n" +
            "Son konuşmalar:\n" + room.transcript.takeLast(4).joinToString("\n") { "${it.speaker}: ${it.text}" } +
            "\nŞimdi '$speakerLabel' olarak konuş. Sayı iddia edersen ham çıktıyı da yaz." +
            (if (extra.isBlank()) "" else "\nEk: $extra")
        return when (val ans = call(model, prompt)) {
            is Outcome.Err -> ans
            is Outcome.Ok -> v5.speakInRoom(roomId, speakerLabel, ans.value.text, evidence = ans.value.text)
        }
    }
}
