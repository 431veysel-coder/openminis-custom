package com.openminis.app.data

import android.content.Context
import com.openminis.app.agent.context.SharedDirs
import com.openminis.app.agent.goal.Goal
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * [2026-12-07 · g92] **Hedefin tek sahibi** — çip, istem ve kalıcılık aynı yerden.
 *
 * ## Ölçülen arıza
 * `Goal` çekirdeği yazıldı (durum makinesi + kanıt zorunluluğu + 13 test) ama
 * **hiçbir yerden çağrılmıyordu**: R8 onu ölü koda attı. Kullanıcı "hedef koy"
 * ekranını hiç görmedi. Yani "özellik var" iddiası APK'da yanlıştı.
 *
 * ## Neden Store, doğrudan çekirdek değil
 * İstem kurucusu (ChatViewModel) ve çip (ChatScreen) **aynı** değeri görmeli.
 * İki ayrı kopya olsaydı kullanıcı çipte "duraklatıldı" görürken model hâlâ
 * "HEDEF: ..." satırını alırdı — sessiz çelişki.
 *
 * ## Dosya yeri
 * `filesDir/goal/goal.json` (uygulama özel). `/var/minis` değil: hedef kişisel
 * bir niyet, paylaşılan dizin değil.
 */
object GoalStore {

    private fun dir(c: Context): File = File(c.applicationContext.filesDir, "goal")

    private val _goal = MutableStateFlow<Goal.Item?>(null)
    val goal: StateFlow<Goal.Item?> = _goal.asStateFlow()

    private var loaded = false

    /** İlk okuma — açılışta bir kez. */
    @Synchronized
    fun ensureLoaded(c: Context) {
        if (loaded) return
        loaded = true
        _goal.value = Goal.load(dir(c))
    }

    /** Diskteki değeri yeniden oku (dışarıdan değişmiş olabilir). */
    fun reload(c: Context) {
        _goal.value = Goal.load(dir(c))
    }

    private fun apply(c: Context, r: Goal.Result): String? = when (r) {
        is Goal.Result.Ok -> {
            _goal.value = r.goal
            Goal.save(dir(c), r.goal)
            null
        }
        is Goal.Result.Rejected -> r.why
    }

    fun set(c: Context, text: String, nowMs: Long = System.currentTimeMillis()): String? {
        ensureLoaded(c)
        return apply(c, Goal.set(text, nowMs))
    }

    fun pause(c: Context, nowMs: Long = System.currentTimeMillis()): String? {
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.pause(g, nowMs))
    }

    fun resume(c: Context, nowMs: Long = System.currentTimeMillis()): String? {
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.resume(g, nowMs))
    }

    /** [p9] Ölçüt ekle — doğrulama `Goal.addTarget`'ta (tek kaynak). */
    fun addTarget(c: Context, text: String, nowMs: Long = System.currentTimeMillis()): String? {
        ensureLoaded(c)
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.addTarget(g.copy(updatedAtMs = nowMs), text))
    }

    /** [p9] Ölçütü işaretle/kaldır. */
    fun toggleTarget(c: Context, index: Int, nowMs: Long = System.currentTimeMillis()): String? {
        ensureLoaded(c)
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.toggleTarget(g.copy(updatedAtMs = nowMs), index))
    }

    fun done(c: Context, proof: String, nowMs: Long = System.currentTimeMillis()): String? {
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.done(g, proof, nowMs))
    }

    fun abandon(c: Context, why: String, nowMs: Long = System.currentTimeMillis()): String? {
        val g = _goal.value ?: return "hedef yok"
        return apply(c, Goal.abandon(g, why, nowMs))
    }

    /** İsteme girecek satır — açık hedef yoksa null. */
    fun promptLine(c: Context): String? {
        ensureLoaded(c)
        return Goal.promptLine(_goal.value)
    }

    /** Dört paylaşılan kökün hedefle ilgisi yok; yine de tek yerde hatırlatma. */
    fun hint(): String = "yollar: ${SharedDirs.describe()}"
}
