package dev.dominator.hud

import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope

/**
 * One of the scans of a HUD that never stops running. Each takes over from its [last], which is null for the first one.
 * A [settled] scan has long finished, and stands in for everything before it.
 */
internal interface Chained<S : Chained<S>> {
    val last: S?
    val settled: Boolean

    /** How many frames ago, at 30 a second, this scan appeared. */
    fun age(now: Int): Int

    /** Whether nothing in this scan changes any more. */
    fun finished(now: Int): Boolean
    fun after(last: S): S
    fun settle(): S
}

/** What a new scan takes over from: this one, or the one before if this one hasn't begun to show. Forgets whatever no longer matters. */
internal fun <S : Chained<S>> S.kept(now: Int): S {
    val before = last ?: return this
    return if (opened(age(now)) == 0f) before.kept(now) else trimmed(now)
}

private fun <S : Chained<S>> S.trimmed(now: Int): S {
    val before = last ?: return this
    return after(if (opened(age(now)) == 1f && before.finished(now)) before.settle() else before.trimmed(now))
}

/** The scans on screen at [now], each with its share of the picture. The shares add up to 1. */
internal fun <S : Chained<S>> S.shares(now: Int): List<Pair<S, Float>> = buildList {
    var left = 1f
    var at = this@shares
    while (left > 0f) {
        val before = at.last
        val share = if (before == null) 1f else opened(at.age(now))
        if (share > 0f) add(at to left*share)
        left *= 1-share
        at = before ?: break
    }
}

/** Adds the pictures up in their shares, which keeps whatever they have in common at full strength. */
internal fun <P> DrawScope.dissolve(pictures: List<Pair<P, Float>>, view: Rect, draw: (P) -> Unit) {
    if (pictures.size == 1) return draw(pictures.single().first)
    val canvas = drawContext.canvas
    canvas.saveLayer(view,Paint())
    for ((picture, share) in pictures) {
        canvas.saveLayer(view,Paint().apply { alpha = share; blendMode = BlendMode.Plus })
        draw(picture)
        canvas.restore()
    }
    canvas.restore()
}

/** Counts time at [rate] a second until cancelled, passing on how much went by whenever it is at least one. */
internal suspend fun count(rate: Int, pass: (Int) -> Unit) {
    var fraction = 0.0
    var last = withFrameNanos { it }
    while (true) withFrameNanos {
        fraction += (it-last)*rate/1e9
        last = it
        val whole = fraction.toInt()
        fraction -= whole
        if (whole > 0) pass(whole)
    }
}
