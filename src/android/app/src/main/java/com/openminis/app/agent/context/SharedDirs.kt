package com.openminis.app.agent.context

import java.io.File

/**
 * [2026-12-06 · g10] **`/var/minis/{dosyalar,ekip,ortamlar,sohbetler}`** —
 * paylaşılan dizinler, tek yerde tanımlı.
 *
 * ## Neden
 *
 * Bugün her özellik kendi yolunu uyduruyor: `team-board`, `bolumler`, `logs`,
 * `undo-journal`. Kullanıcı "ekip verisi nerede" diye sorduğunda cevap yok.
 * Dört kök, anlamlı dört soru:
 *
 * | Dizin | Hangi soru |
 * |---|---|
 * | `dosyalar/` | Ajanın ürettiği/okuduğu belgeler |
 * | `ekip/` | Ekip, pano, devir, koşu kayıtları |
 * | `ortamlar/` | Sandbox kancaları, kurulum çıktıları |
 * | `sohbetler/` | Oturum bazlı dışa aktarımlar |
 *
 * ## Kural
 *
 * 1. **Tek tanım**: yollar burada; başka dosya dizge olarak yol yazmaz (kapı
 *    bunu ölçer).
 * 2. **Oluşturma sessiz**: çağıran `ensure()` der, dizin varsa dokunulmaz.
 * 3. **Yetki yoksa yalan yok**: yazamıyorsak `Ok(false)` döner ve neden yazar.
 */
object SharedDirs {

    const val ROOT = "/var/minis"

    /** Dört kök — sıra kullanıcıya gösterilen sıradır. */
    val ALL: List<String> = listOf("dosyalar", "ekip", "ortamlar", "sohbetler")

    fun path(name: String): String = if (name.startsWith("/")) name else "$ROOT/$name"

    fun file(name: String, rel: String): File = File(path(name), rel)

    data class Result(val created: List<String>, val failed: List<Pair<String, String>>) {
        val ok: Boolean get() = failed.isEmpty()
        fun line(): String = if (ok) {
            "${created.size} dizin hazır"
        } else {
            "${failed.size} dizin yazılamadı: " + failed.joinToString(", ") { it.first }
        }
    }

    /**
     * Dört dizini de hazırla.
     *
     * @param root test için değiştirilebilir; üretimde [ROOT]
     */
    fun ensure(root: String = ROOT): Result {
        val created = mutableListOf<String>()
        val failed = mutableListOf<Pair<String, String>>()
        ALL.forEach { name ->
            val d = File(root, name)
            if (d.isDirectory) return@forEach
            if (d.mkdirs()) {
                created += name
            } else {
                // Neden yazılamadı: izin ya da üst dizin yok. İkisini ayır.
                val why = when {
                    !File(root).exists() -> "kök yok: $root"
                    !File(root).canWrite() -> "yazma izni yok: $root"
                    else -> "oluşturulamadı"
                }
                failed += name to why
            }
        }
        return Result(created, failed)
    }

    /** Hangi kök bir yola ait — "bu dosya nereye yazılmalı". */
    fun ownerOf(absPath: String): String? = ALL.firstOrNull { absPath.startsWith("$ROOT/$it/") }

    /** Tek satır özet — ayarlar satırının alt metni. */
    fun describe(): String = ALL.joinToString(" · ") { "$it/" }
}
