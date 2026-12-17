// ============================================================================
//  OpenMinis City v5 — 30 · Ayarların çalışma zamanına uygulanması
//  Kural: her ayarın bir TÜKETİCİSİ vardır. Ayar okunmuyorsa "bağlanmadı" deriz;
//  burada 58 ayarın tamamı ya motora, ya ekrana, ya bildirime bağlanır.
//  Saf dönüşümler burada; motor/ekran yalnız bunları çağırır.
// ============================================================================
package com.openminis.app.city

import java.time.Instant

// ─────────────────────────────────────────────────────────── yapılandırma ──

object SettingsRuntime {

    /** Ayar haritası → CityConfig. Değer yoksa mevcut config korunur. */
    fun toCityConfig(settings: Map<String, SettingEntry>, base: CityConfig): CityConfig {
        fun i(key: String, def: Int) = SettingsBook.int(settings, key).takeIf { it != 0 || settings.containsKey(key) } ?: def
        fun b(key: String, def: Boolean) = if (settings.containsKey(key)) SettingsBook.bool(settings, key) else def
        val tickSec = i("sim.tickSeconds", (base.tickMillis / 1000).toInt()).coerceIn(1, 60)
        val drain = SettingsBook.double(settings, "sim.energyDrainPerHour").takeIf { it > 0 } ?: base.energy.workDrainPerHour
        val rest = SettingsBook.double(settings, "sim.energyRestPerHour").takeIf { it > 0 } ?: base.energy.restRecoveryPerHour
        val tz = SettingsBook.get(settings, "city.timezone").takeIf { it.isNotBlank() && settings.containsKey("city.timezone") } ?: base.timezone
        val tzSafe = if (tz == "system") java.time.ZoneId.systemDefault().id else tz
        val maxTasks = i("sim.maxTasksPerTick", base.maxTasksPerTick)
        val hist = i("data.eventHistoryLimit", base.eventHistoryLimit)
        return base.copy(
            tickMillis = tickSec * 1000L,
            timezone = tzSafe,
            energy = base.energy.copy(workDrainPerHour = drain, restRecoveryPerHour = rest),
            maxTasksPerTick = maxTasks,
            autoPauseOnBudget = b("sim.autoPauseOnBudget", base.autoPauseOnBudget),
            eventHistoryLimit = hist,
            reassignOnLeave = b("members.reassignOnLeave", base.reassignOnLeave),
            maxConcurrentMembers = SettingsBook.int(settings, "concurrency.maxMembers").takeIf { it > 0 && settings.containsKey("concurrency.maxMembers") } ?: base.maxConcurrentMembers,
            maxConcurrentPerTeam = SettingsBook.int(settings, "concurrency.perTeam").takeIf { it > 0 && settings.containsKey("concurrency.perTeam") } ?: base.maxConcurrentPerTeam,
            queuePolicy = if (settings.containsKey("concurrency.queuePolicy")) SettingsBook.get(settings, "concurrency.queuePolicy").takeIf { it in setOf("FIFO", "PRIORITY") } ?: base.queuePolicy else base.queuePolicy,
        )
    }

    /** Çalışma saatlerini vatandaşlara işle (city.workStartHour / city.workEndHour). */
    fun withWorkHours(state: CityState, settings: Map<String, SettingEntry>): CityState {
        if (!settings.containsKey("city.workStartHour") && !settings.containsKey("city.workEndHour")) return state
        val start = SettingsBook.int(settings, "city.workStartHour").coerceIn(0, 23)
        val end = SettingsBook.int(settings, "city.workEndHour").coerceIn(0, 23)
        if (start >= end) return state // geçersiz aralık: dokunma (uydurma düzeltme yok)
        return state.copy(citizens = state.citizens.mapValues { (_, c) ->
            if (c.workStartHour == start && c.workEndHour == end) c else c.copy(workStartHour = start, workEndHour = end)
        })
    }

    /** Bağımlılık: eşzamanlılık ayarları → ConcurrencySettings türetimi. */
    fun concurrencyFrom(settings: Map<String, SettingEntry>, cur: ConcurrencySettings): ConcurrencySettings {
        if (settings.keys.none { it.startsWith("concurrency.") }) return cur
        val max = SettingsBook.int(settings, "concurrency.maxMembers").takeIf { it > 0 } ?: cur.maxConcurrentMembers
        val team = SettingsBook.int(settings, "concurrency.perTeam").takeIf { it > 0 } ?: cur.maxConcurrentPerTeam
        val prov = SettingsBook.int(settings, "concurrency.perProvider").takeIf { it > 0 } ?: cur.maxConcurrentPerProvider
        val queued = SettingsBook.int(settings, "concurrency.maxQueued")
        val pol = runCatching { QueuePolicy.valueOf(SettingsBook.get(settings, "concurrency.queuePolicy")) }.getOrNull() ?: cur.queuePolicy
        return cur.copy(
            maxConcurrentMembers = max, maxConcurrentPerTeam = team,
            maxConcurrentPerProvider = prov, maxQueued = queued, queuePolicy = pol,
        )
    }

    /** Ayar değerlerinden ekran bayrakları. */
    fun avatarShowEmblem(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("members.avatarShowTeamEmblem")) SettingsBook.bool(settings, "members.avatarShowTeamEmblem") else true
    fun avatarShowRing(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("members.avatarShowStatusRing")) SettingsBook.bool(settings, "members.avatarShowStatusRing") else true
    fun motionEnabled(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("adv.motionEnabled")) SettingsBook.bool(settings, "adv.motionEnabled") else true
    fun strictEvidence(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("adv.strictEvidence")) SettingsBook.bool(settings, "adv.strictEvidence") else true
    fun showInteriors(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("city.showInteriors")) SettingsBook.bool(settings, "city.showInteriors") else true
    fun showRoomNames(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("city.showRoomNames")) SettingsBook.bool(settings, "city.showRoomNames") else true
    fun showFloorLabels(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("city.showFloorLabels")) SettingsBook.bool(settings, "city.showFloorLabels") else true
    fun debugOverlay(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("adv.debugOverlay")) SettingsBook.bool(settings, "adv.debugOverlay") else false
    fun showOnboarding(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("gen.showOnboarding")) SettingsBook.bool(settings, "gen.showOnboarding") else true
    fun autoSave(settings: Map<String, SettingEntry>): Boolean =
        if (settings.containsKey("data.autoSave")) SettingsBook.bool(settings, "data.autoSave") else true
    fun logLevel(settings: Map<String, SettingEntry>): Int = SettingsBook.int(settings, "adv.logLevel")
    fun fontScale(settings: Map<String, SettingEntry>): Float = (SettingsBook.int(settings, "gen.fontScale").takeIf { it > 0 } ?: 100) / 100f
    fun theme(settings: Map<String, SettingEntry>): String = SettingsBook.get(settings, "gen.theme").ifBlank { "system" }
    fun language(settings: Map<String, SettingEntry>): String = SettingsBook.get(settings, "gen.language").ifBlank { "tr" }

    /** Tarih biçimi (gen.dateFormat): dd.MM.yyyy veya yyyy-MM-dd. */
    fun formatTime(at: Instant, settings: Map<String, SettingEntry>): String {
        val z = java.time.ZoneId.systemDefault()
        val d = at.atZone(z).toLocalDateTime()
        val date = if (SettingsBook.get(settings, "gen.dateFormat") == "yyyy-MM-dd")
            "${d.year}-${d.monthValue.toString().padStart(2, '0')}-${d.dayOfMonth.toString().padStart(2, '0')}"
        else "${d.dayOfMonth.toString().padStart(2, '0')}.${d.monthValue.toString().padStart(2, '0')}.${d.year}"
        return "$date ${d.hour.toString().padStart(2, '0')}:${d.minute.toString().padStart(2, '0')}"
    }

    /** İki dilli etiket: gen.language "en" ise İngilizce, değilse Türkçe. */
    fun t(settings: Map<String, SettingEntry>, tr: String, en: String): String =
        if (language(settings) == "en") en else tr

    fun queuePolicy(settings: Map<String, SettingEntry>): QueuePolicy =
        runCatching { QueuePolicy.valueOf(SettingsBook.get(settings, "concurrency.queuePolicy")) }.getOrNull() ?: QueuePolicy.FIFO

    fun assignmentPolicy(settings: Map<String, SettingEntry>): AssignmentPolicy =
        AssignmentPolicy.of(SettingsBook.get(settings, "members.assignmentPolicy").ifBlank { "balanced" })

    fun minEnergyToWork(settings: Map<String, SettingEntry>): Int =
        if (settings.containsKey("members.minEnergyToWork")) SettingsBook.int(settings, "members.minEnergyToWork") else AssignEngine.MIN_ENERGY

    fun defaultMaxParallel(settings: Map<String, SettingEntry>): Int =
        SettingsBook.int(settings, "members.defaultMaxParallel").takeIf { it > 0 } ?: 1
}

// ─────────────────────────────────────────────────────────── bildirimler ───

enum class NoticeKind { BUDGET_ALERT, COMPLAINT_ASSIGNED, COMPLAINT_OVERDUE, ROOM_DECISION, PROVIDER_FAILED }

data class CityNotice(
    val kind: NoticeKind,
    val message: String,
    val at: Instant = Instant.now(),
    val sound: Boolean = false,
)

object NotificationBook {

    /**
     * Bildirim taslaklarını mevcut durumdan TÜRETİR (kayıt tutmaz, çift yazmaz).
     * Her bildirim türü `notify.*` ayarıyla aç/kapa; ses `notify.sound`e bağlı.
     */
    fun plan(
        state: CityState,
        complaints: List<Complaint>,
        board: ProviderBoard,
        settings: Map<String, SettingEntry>,
        now: Instant = Instant.now(),
    ): List<CityNotice> {
        val out = mutableListOf<CityNotice>()
        val sound = if (settings.containsKey("notify.sound")) SettingsBook.bool(settings, "notify.sound") else false
        fun on(k: String): Boolean = if (settings.containsKey(k)) SettingsBook.bool(settings, k) else true

        if (on("notify.budgetAlert")) {
            state.teams.values.filter { t -> !t.budget.allows(state.ledger.total(team = t.id)) }.forEach { t ->
                out += CityNotice(NoticeKind.BUDGET_ALERT, "${t.name}: bütçe aşıldı", now, sound)
            }
        }
        if (on("notify.complaintAssigned")) {
            complaints.filter { it.status == ComplaintStatus.ASSIGNED }.forEach { c ->
                out += CityNotice(NoticeKind.COMPLAINT_ASSIGNED, "${c.id} atandı: ${c.title}", now, sound)
            }
        }
        if (on("notify.complaintOverdue")) {
            val sla = SettingsBook.int(settings, "complaints.defaultSla").takeIf { it > 0 } ?: 48
            ComplaintDesk.overdue(complaints, sla * 3600_000L, now).forEach { c ->
                out += CityNotice(NoticeKind.COMPLAINT_OVERDUE, "${c.id} gecikmiş (${c.ageMillis(now) / 3600_000L} sa)", now, sound)
            }
        }
        if (on("notify.providerFailed")) {
            board.models.filter { it.healthy == false }.forEach { m ->
                out += CityNotice(NoticeKind.PROVIDER_FAILED, "${m.name}: yoklama başarısız", now, sound)
            }
        }
        return out
    }

    /** Oda/oturum kararları eklenmiş tam plan. */
    fun planWith(
        state: CityState,
        complaints: List<Complaint>,
        board: ProviderBoard,
        rooms: List<DeliberationRoom>,
        multi: List<MultiModelSession>,
        settings: Map<String, SettingEntry>,
        now: Instant = Instant.now(),
    ): List<CityNotice> {
        val out = plan(state, complaints, board, settings, now).toMutableList()
        val sound = if (settings.containsKey("notify.sound")) SettingsBook.bool(settings, "notify.sound") else false
        val on = if (settings.containsKey("notify.roomDecision")) SettingsBook.bool(settings, "notify.roomDecision") else true
        if (on) {
            rooms.filter { !it.decision.isNullOrBlank() && (!it.open || it.phase == RoomPhase.DECISION) }.forEach { r ->
                out += CityNotice(NoticeKind.ROOM_DECISION, "${r.title}: ${r.decision}", now, sound)
            }
            multi.filter { !it.consensus.isNullOrBlank() }.forEach { s ->
                out += CityNotice(NoticeKind.ROOM_DECISION, "${s.topic}: ${s.consensus}", now, sound)
            }
        }
        return out
    }
}

// ─────────────────────────────────────────────────────────── sağlayıcı ─────

object ProviderProbe {

    /**
     * Yerel anahtar yoklaması: hesabın ortam değişkeni tanımlı mı?
     * Tanımsız hesabın bütün modelleri `healthy=false` işaretlenir (sağlık yoklaması
     * başarısız = çağrı yapılamaz). Değer okunmaz, yalnız VARLIĞI sorulur.
     */
    fun probe(board: ProviderBoard, envNames: Set<String>): Pair<ProviderBoard, List<String>> {
        val missing = board.accounts.filter { it.enabled && it.envVar !in envNames }.map { it.id }
        val failedProviders = board.accounts.filter { it.enabled && it.envVar !in envNames }.map { it.provider }.toSet()
        if (failedProviders.isEmpty()) return board to emptyList()
        val models = board.models.map { m ->
            if (m.provider in failedProviders) m.copy(healthy = false) else m
        }
        return board.copy(models = models) to missing
    }
}
