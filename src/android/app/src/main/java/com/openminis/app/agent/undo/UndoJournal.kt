package com.openminis.app.agent.undo

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * [2026-12-06 · g9] **Görev geri dönüşleri** — yapılan iş geri alınabilir mi?
 *
 * ## Ölçülen eksik
 *
 * Ajan 10 dosyayı değiştirdikten sonra kullanıcı "geri al" diyemiyordu. Tek yol
 * `git` bilmek ve elle uğraşmaktı. Oysa her yazmanın **önceki içeriği** elimizde
 * olabilir: o an diskte ne varsa.
 *
 * ## Kural (üç madde)
 *
 * 1. **Yalnız yazılanı geri alabiliriz.** Silinen dosyanın içeriği bizde yoksa
 *    geri dönüş **yok** — "olur" demek yalan olur. Kayıt `UNDOABLE/NOT_UNDOABLE`
 *    ayrımını **yazma anında** tutar.
 * 2. **Geri alma üzerine yazmaz.** Dosya, kayıttan sonra değişmişse geri alma
 *    reddedilir (`changedSince`). Kullanıcının sonradan yaptığı düzeltmeyi
 *    ezmek, geri almaktan kötüdür.
 * 3. **Sıra tersine.** Son yazma ilk geri alınır (`stack. reversed`): aksi halde
 *    aynı dosyaya iki yazma varsa arada durum kaybolur.
 */
object UndoJournal {

    /** Tek kayıt: ne, nerede, neydi, ne oldu. */
    data class Entry(
        val path: String,
        val kind: Kind,
        /** Geri almak için gereken içerik; `null` = geri alınamaz. */
        val previous: String?,
        /** Yazma sonrası içerik özeti (sha benzeri uzunluk+hash). */
        val after: String,
        val atMs: Long,
        val tool: String,
    ) {
        val undoable: Boolean get() = kind == Kind.OVERWRITE && previous != null || kind == Kind.CREATE
    }

    enum class Kind {
        /** Yeni dosya — geri alma = sil. */
        CREATE,

        /** Var olanın üzerine yazıldı — geri alma = eski içeriği geri koy. */
        OVERWRITE,

        /** Silindi — geri alma ancak içerik elimizdeyse. */
        DELETE,
    }

    sealed class Result {
        data class Ok(val path: String, val action: String) : Result()
        data class Refused(val path: String, val why: String) : Result()
    }

    fun fingerprint(text: String): String = "${text.length}:${text.hashCode()}"

    /**
     * Yeni kayıt üret — **yazmadan önce** çağrılır.
     *
     * @param previousBefore diskteki eski içerik (`null` = dosya yoktu)
     */
    fun record(
        path: String,
        previousBefore: String?,
        after: String,
        tool: String,
        atMs: Long,
    ): Entry = Entry(
        path = path,
        kind = when {
            previousBefore == null -> Kind.CREATE
            else -> Kind.OVERWRITE
        },
        previous = previousBefore,
        after = fingerprint(after),
        atMs = atMs,
        tool = tool,
    )

    /**
     * Son kaydı geri al.
     *
     * @param current diskteki **şimdiki** içerik
     * @return ne yapıldığı ya da neden yapılmadığı
     */
    fun undo(entry: Entry, current: String?): Result {
        if (!entry.undoable) {
            return Result.Refused(entry.path, "geri alınamaz (${entry.kind.name.lowercase()}: eski içerik kayıtlı değil)")
        }
        if (current != null && fingerprint(current) != entry.after) {
            return Result.Refused(
                entry.path,
                "kayıttan sonra değişmiş — geri almak son düzeltmeni ezerdi",
            )
        }
        return when (entry.kind) {
            Kind.CREATE -> Result.Ok(entry.path, "silinecek (bu iş oluşturmuştu)")
            Kind.OVERWRITE -> Result.Ok(entry.path, "eski içerik geri konacak (${entry.previous!!.length} karakter)")
            Kind.DELETE -> Result.Refused(entry.path, "silme geri alınamaz")
        }
    }

    /** Ters sırayla geri alınabilir kayıtlar — kullanıcıya listelenir. */
    fun undoableStack(entries: List<Entry>): List<Entry> =
        entries.filter { it.undoable }.sortedByDescending { it.atMs }

    /** Tek satır özet: "3 geri alınabilir · 2 alınamaz". */
    fun summary(entries: List<Entry>): String {
        if (entries.isEmpty()) return "bu turda yazma yok"
        val u = entries.count { it.undoable }
        return "$u geri alınabilir · ${entries.size - u} alınamaz"
    }

    // ── kalıcılık ─────────────────────────────────────────────────────────

    private const val FILE = "undo-journal.json"
    private const val MAX = 200

    fun save(dir: File, entries: List<Entry>) {
        runCatching {
            dir.mkdirs()
            val arr = JSONArray()
            entries.takeLast(MAX).forEach { e ->
                arr.put(
                    JSONObject()
                        .put("p", e.path).put("k", e.kind.name)
                        .put("prev", e.previous ?: JSONObject.NULL)
                        .put("after", e.after).put("at", e.atMs).put("tool", e.tool),
                )
            }
            File(dir, FILE).writeText(arr.toString())
        }
    }

    fun load(dir: File): List<Entry> {
        val f = File(dir, FILE)
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Entry(
                    path = o.optString("p"),
                    kind = runCatching { Kind.valueOf(o.optString("k")) }.getOrDefault(Kind.OVERWRITE),
                    previous = if (o.isNull("prev")) null else o.optString("prev"),
                    after = o.optString("after"),
                    atMs = o.optLong("at"),
                    tool = o.optString("tool"),
                )
            }
        }.getOrDefault(emptyList())
    }
}
