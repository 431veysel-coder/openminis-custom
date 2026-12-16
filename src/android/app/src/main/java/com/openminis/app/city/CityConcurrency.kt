// ============================================================================
//  OpenMinis City v5 — 21 · Eşzamanlılık ayarı ve kuyruk kapısı
//  Kural: tavan değişikliği ANINDA etki eder; ARTIRMA bekleyeni hemen alır,
//  AZALTMA çalışanı KESMEZ (yarım iş bırakmamak için) yeni girişi durdurur.
//  Aralık dışı değer sessizce kırpılmaz — REDDEDİLİR (uydurma yok).
// ============================================================================
@file:OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlin.OptIn
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.UseContextualSerialization

import kotlinx.serialization.Serializable
import java.time.Instant

@Serializable
enum class QueuePolicy { FIFO, PRIORITY, SHORTEST_FIRST }

@Serializable
data class ConcurrencySettings(
    /** Aynı anda çalışabilecek üye (tur) sayısı. */
    val maxConcurrentMembers: Int = DEFAULT_MAX,
    /** Bir ekipten aynı anda en fazla kaç tur. */
    val maxConcurrentPerTeam: Int = 4,
    /** Bir sağlayıcıdan aynı anda en fazla kaç istek. */
    val maxConcurrentPerProvider: Int = 4,
    /** Kuyrukta bekleyebilecek en fazla iş. */
    val maxQueued: Int = 100,
    val queuePolicy: QueuePolicy = QueuePolicy.FIFO,
) {
    fun validate(): List<String> {
        val bad = mutableListOf<String>()
        if (maxConcurrentMembers !in MIN..MAX) bad += "eşzamanlı üye tavanı $MIN..$MAX dışında: $maxConcurrentMembers"
        if (maxConcurrentPerTeam !in 1..MAX) bad += "ekip tavanı 1..$MAX dışında: $maxConcurrentPerTeam"
        if (maxConcurrentPerProvider !in 1..MAX) bad += "sağlayıcı tavanı 1..$MAX dışında: $maxConcurrentPerProvider"
        if (maxQueued !in 0..MAX_QUEUED) bad += "kuyruk tavanı 0..$MAX_QUEUED dışında: $maxQueued"
        if (maxConcurrentPerTeam > maxConcurrentMembers) bad += "ekip tavanı ($maxConcurrentPerTeam) toplam tavanı ($maxConcurrentMembers) aşıyor — etkisiz değer"
        return bad
    }

    companion object {
        const val MIN = 1
        const val MAX = 32
        const val MAX_QUEUED = 10_000
        const val DEFAULT_MAX = 8
        val DEFAULT = ConcurrencySettings()
    }
}

@Serializable
enum class QueueReason { ADMITTED, GLOBAL_CAPACITY, TEAM_CAPACITY, PROVIDER_CAPACITY, QUEUE_FULL }

@Serializable
data class QueueEntry(
    val id: String,
    val priority: Priority = Priority.NORMAL,
    val teamId: TeamId? = null,
    val provider: ProviderKind? = null,
    /** Tahmini süre (dakika) — yalnız SHORTEST_FIRST sıralamasında kullanılır. */
    val estimatedMinutes: Int = 10,
    val queuedAt: Instant = Instant.now(),
)

data class Admission(
    val admitted: List<String>,
    val waiting: List<String>,
    val reasons: Map<String, QueueReason>,
    val freeSlots: Int,
    val overQueueLimit: Boolean,
)

object ConcurrencyGate {

    /** Sıralama: politika tek yerde. Eşitlikte kuyruk zamanı, sonra id. */
    fun order(queue: List<QueueEntry>, policy: QueuePolicy): List<QueueEntry> = when (policy) {
        QueuePolicy.FIFO -> queue.sortedWith(compareBy<QueueEntry> { it.queuedAt }.thenBy { it.id })
        QueuePolicy.PRIORITY -> queue.sortedWith(
            compareByDescending<QueueEntry> { it.priority.rank }.thenBy { it.queuedAt }.thenBy { it.id }
        )
        QueuePolicy.SHORTEST_FIRST -> queue.sortedWith(
            compareBy<QueueEntry> { it.estimatedMinutes }
                .thenByDescending { it.priority.rank }
                .thenBy { it.queuedAt }
                .thenBy { it.id }
        )
    }

    fun headroom(settings: ConcurrencySettings, running: Int): Int =
        (settings.maxConcurrentMembers - running).coerceAtLeast(0)

    /**
     * Kuyruğu kapıdan geçir. Çalışan işler `runningTotal`/`runningByTeam`/`runningByProvider`
     * ile verilir; artırılan tavan bekleyeni HEMEN kabul eder.
     */
    fun admit(
        runningTotal: Int,
        runningByTeam: Map<TeamId, Int>,
        runningByProvider: Map<ProviderKind, Int>,
        queue: List<QueueEntry>,
        settings: ConcurrencySettings,
    ): Admission {
        val reasons = LinkedHashMap<String, QueueReason>()
        val admitted = mutableListOf<String>()
        val waiting = mutableListOf<String>()
        val teamCount = runningByTeam.toMutableMap()
        val providerCount = runningByProvider.toMutableMap()
        var free = headroom(settings, runningTotal)

        order(queue, settings.queuePolicy).forEach { e ->
            val teamFull = e.teamId != null && (teamCount[e.teamId] ?: 0) >= settings.maxConcurrentPerTeam
            val providerFull = e.provider != null && (providerCount[e.provider] ?: 0) >= settings.maxConcurrentPerProvider
            when {
                free <= 0 -> { reasons[e.id] = QueueReason.GLOBAL_CAPACITY; waiting += e.id }
                teamFull -> { reasons[e.id] = QueueReason.TEAM_CAPACITY; waiting += e.id }
                providerFull -> { reasons[e.id] = QueueReason.PROVIDER_CAPACITY; waiting += e.id }
                else -> {
                    reasons[e.id] = QueueReason.ADMITTED
                    admitted += e.id
                    free--
                    if (e.teamId != null) teamCount[e.teamId] = (teamCount[e.teamId] ?: 0) + 1
                    if (e.provider != null) providerCount[e.provider] = (providerCount[e.provider] ?: 0) + 1
                }
            }
        }
        val over = waiting.size > settings.maxQueued
        if (over) waiting.drop(settings.maxQueued).forEach { reasons[it] = QueueReason.QUEUE_FULL }
        val keptWaiting = waiting.take(settings.maxQueued)
        return Admission(admitted, keptWaiting, reasons, free, over)
    }

    /** Aralık denetimli tavan güncelleme: geçersiz değer Err döner (kırpma yok). */
    fun withMax(current: ConcurrencySettings, newMax: Int): Outcome<ConcurrencySettings> {
        if (newMax !in ConcurrencySettings.MIN..ConcurrencySettings.MAX) {
            return err("CONCURRENCY_RANGE", "eşzamanlı üye tavanı ${ConcurrencySettings.MIN}..${ConcurrencySettings.MAX} olmalı, verilen: $newMax")
        }
        val next = current.copy(maxConcurrentMembers = newMax)
        val bad = next.validate()
        if (bad.isNotEmpty()) return err("CONCURRENCY_INVALID", bad.joinToString("; "))
        return Outcome.Ok(next)
    }

    /**
     * Kullanıcıya gösterilecek etki cümlesi. Sayılar gerçek parametrelerden gelir.
     * Azaltma çalışanı kesmez — bu cümlede açıkça söylenir.
     */
    fun effect(old: ConcurrencySettings, new: ConcurrencySettings, running: Int, waiting: Int): String {
        if (old.maxConcurrentMembers == new.maxConcurrentMembers) return "değişiklik yok (tavan ${old.maxConcurrentMembers})"
        val o = old.maxConcurrentMembers
        val n = new.maxConcurrentMembers
        return if (n > o) {
            val start = minOf(waiting, (n - running).coerceAtLeast(0))
            if (start > 0) "tavan $o → $n · $start bekleyen tur hemen başladı"
            else "tavan $o → $n · bekleyen tur yok, ${(n - running).coerceAtLeast(0)} yuva boş"
        } else {
            if (running > n) "tavan $o → $n · çalışan $running tur KESİLMEZ; ${running - n} tur bitene kadar yeni giriş yok"
            else "tavan $o → $n · şu an $running çalışıyor, ${(n - running).coerceAtLeast(0)} yuva boş"
        }
    }
}
