package com.openminis.app.ui.chat

import com.openminis.app.data.model.LLMMessage

/**
 * ChatViewModel.kt'ten ayrıldı (g105, 2026-12-07).
 * İstek hattının küçük veri tipleri (ısınma budaması, hız uygunluğu).
 *
 * Bu bildirimler zaten `internal` top-level'dı: sınıfla özel durum
 * paylaşmıyorlardı, yalnız aynı dosyada duruyorlardı. Taşımak
 * davranış değiştirmez — 22k satırlık dosyadan 1 750 satır çıktı.
 */
/**
 * [T-ctx-warmup-trim-undecided] Result of [ChatViewModel]'s warm-up trim.
 * [decided] is false when no budget could be computed, in which case [kept] is
 * the warm-up unchanged and the per-marker cache must NOT record it.
 */
internal data class WarmUpTrim(val kept: List<LLMMessage>, val decided: Boolean)

/**
 * [T-ctx-warmup-trim-undecided] The raw-estimate token budget a compaction's
 * warm-up must fit under, or null when it cannot be known yet:
 *  - [window] unknown (null / <= 0),
 *  - [compactThreshold] null (no active entry, so no context policy),
 *  - [fixedTokens] not yet seeded (<= 0): system prompt + tool schemas are
 *    counted on every request, so a budget without them over-promises and
 *    would decide "fits" for a warm-up that does not.
 * A threshold of 0 means "compact at the window" (same as before).
 */
internal fun warmUpBudget(window: Int?, compactThreshold: Int?, ratio: Double, fixedTokens: Int): Int? {
    val w = window?.takeIf { it > 0 } ?: return null
    val threshold = compactThreshold ?: return null
    if (fixedTokens <= 0) return null
    val line = if (threshold > 0) threshold else w
    return (line / ratio).toInt() - fixedTokens
}

/** [T-speed-tier] Which speed tiers the active model offers. */
internal data class SpeedEligibility(val fast: Boolean, val ultrafast: Boolean)
