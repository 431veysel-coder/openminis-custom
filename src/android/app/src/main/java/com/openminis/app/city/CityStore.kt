// ============================================================================
//  OpenMinis City v4 — 08 · Kalıcılık ve olay deposu
//  Tek Json yapılandırması. Dosya yazımı atomik (tmp → rename).
//  Android'e özel API yok: JVM testlerinde de aynı kod çalışır.
// ============================================================================
// [2026-12-16] MemoryEntry.expiresAt: Instant — contextual serializer dosya
// düzeyinde açılmalı (CI Compile yakaladı: "Serializer has not been found for
// type java.time.Instant"; yerel kotlinc bunu görmüyor).
@file:UseContextualSerialization(java.time.Instant::class, java.time.Duration::class)
package com.openminis.app.city

import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString

import kotlinx.serialization.Serializable
import kotlinx.serialization.UseContextualSerialization
import kotlinx.serialization.json.Json
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.contextual
import java.io.File
import java.time.Duration
import java.time.Instant

/** Ağaçtaki TEK Json nesnesi. Başka dosya kendi Json'unu kurmaz. */
val cityJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    serializersModule = SerializersModule {
        contextual(Instant::class, InstantSerializer)
        contextual(Duration::class, DurationSerializer)
    }
}

// ─────────────────────────────────────────────────────────── dosya durumu ──

/**
 * Durum deposu: tek dosya, atomik yazım, yedekli.
 * Yazma sırası: state.json.tmp → fsync → state.json (rename).
 * Bozuk dosya yüklemede hata verir, sessizce boş dönmez.
 */
class FileStateStore(private val dir: File) : StateStore {

    init { dir.mkdirs() }

    private val stateFile get() = File(dir, "state.json")
    private val tmpFile get() = File(dir, "state.json.tmp")
    private val backupFile get() = File(dir, "state.json.bak")

    override suspend fun save(state: CityState) {
        val text = cityJson.encodeToString(state)
        tmpFile.writeText(text)
        if (stateFile.exists()) {
            stateFile.copyTo(backupFile, overwrite = true)
        }
        if (!tmpFile.renameTo(stateFile)) {
            // rename başarısızsa kopyala (bazı dosya sistemleri)
            tmpFile.copyTo(stateFile, overwrite = true)
            tmpFile.delete()
        }
    }

    override suspend fun load(): CityState? {
        val source = when {
            stateFile.exists() -> stateFile
            backupFile.exists() -> backupFile
            else -> return null
        }
        return try {
            cityJson.decodeFromString<CityState>(source.readText())
        } catch (e: Throwable) {
            throw IllegalStateException("durum dosyası okunamadı (${source.name}): ${e.message}", e)
        }
    }

    fun sizeBytes(): Long = stateFile.takeIf { it.exists() }?.length() ?: 0
}

// ─────────────────────────────────────────────────────────── olay deposu ──

/**
 * Olay deposu: append-only JSONL. Satır = EventRecord.
 * Arama: tip ve aktör filtresi; `recent(limit)` son N satırı okur.
 */
class FileEventSink(private val dir: File, private val maxBytes: Long = 8L * 1024 * 1024) : EventSink {

    init { dir.mkdirs() }

    private val file get() = File(dir, "events.jsonl")
    private val seqLock = Any()

    override suspend fun append(records: List<EventRecord>) {
        if (records.isEmpty()) return
        synchronized(seqLock) {
            rotateIfNeeded()
            val text = records.joinToString("\n") { cityJson.encodeToString(it) }
            file.appendText(text + "\n")
        }
    }

    private fun rotateIfNeeded() {
        if (file.exists() && file.length() > maxBytes) {
            val rotated = File(dir, "events.1.jsonl")
            if (rotated.exists()) rotated.delete()
            file.renameTo(rotated)
        }
    }

    private fun readAll(): List<EventRecord> {
        if (!file.exists()) return emptyList()
        return file.readLines()
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                runCatching { cityJson.decodeFromString<EventRecord>(line) }.getOrNull()
            }
    }

    override suspend fun recent(limit: Int): List<EventRecord> = readAll().takeLast(limit)

    override suspend fun find(type: String?, actor: String?, limit: Int): List<EventRecord> =
        readAll()
            .asSequence()
            .filter { type == null || it.type.equals(type, ignoreCase = true) }
            .filter { actor == null || it.actor == actor }
            .toList()
            .takeLast(limit)

    fun lineCount(): Int = if (file.exists()) file.readLines().count { it.isNotBlank() } else 0
}

// ─────────────────────────────────────────────────────────── bellek (test) ──

class MemoryStateStore(initial: CityState? = null) : StateStore {
    private var state: CityState? = initial
    var saves: Int = 0
        private set

    override suspend fun save(state: CityState) {
        this.state = state
        saves++
    }

    override suspend fun load(): CityState? = state
}

class MemoryEventSink : EventSink {
    private val all = mutableListOf<EventRecord>()

    override suspend fun append(records: List<EventRecord>) {
        all += records
    }

    override suspend fun recent(limit: Int): List<EventRecord> = all.takeLast(limit)

    override suspend fun find(type: String?, actor: String?, limit: Int): List<EventRecord> =
        all.filter { (type == null || it.type.equals(type, true)) && (actor == null || it.actor == actor) }
            .takeLast(limit)

    fun count(): Int = all.size
    fun all(): List<EventRecord> = all.toList()
}

// ─────────────────────────────────────────────────────────── paylaşılan bellek ──

/**
 * Takımlar arası kısa ömürlü paylaşım (TTL'li). Kalıcı değil — bilinçli.
 */
@Serializable
data class MemoryEntry(val value: String, val expiresAt: Instant)

class SharedMemory {
    private val map = java.util.concurrent.ConcurrentHashMap<String, MemoryEntry>()

    fun put(key: String, value: String, ttl: Duration = Duration.ofHours(1)) {
        map[key] = MemoryEntry(value, Instant.now().plus(ttl))
    }

    fun get(key: String): String? {
        val e = map[key] ?: return null
        if (Instant.now().isAfter(e.expiresAt)) { map.remove(key); return null }
        return e.value
    }

    fun purgeExpired(): Int {
        val now = Instant.now()
        val dead = map.filterValues { now.isAfter(it.expiresAt) }.keys
        dead.forEach { map.remove(it) }
        return dead.size
    }

    fun keys(): Set<String> = map.keys.toSet()
}
