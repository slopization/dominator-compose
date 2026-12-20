package dev.dominator.hud

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// Everything runs at the 30 fps of BL_Xc48OuiQ, from which the animation was measured.
internal const val STUDIO_FPS = 30
internal const val BOOT_FRAMES = 18 * STUDIO_FPS

// Every mode opens on the first one's schedule: the sight finishes loading, then the gauge leaves it.
internal const val OPENING = 92

// A scan may take up to this many frames longer to load.
internal const val LONGEST_WAIT = 45

/** How many extra frames one scan spends loading. */
internal fun randomWait() = Random.nextInt(LONGEST_WAIT+1)

/**
 * The video's chapters. [values] are the readings each one shows there.
 * [scan], when the gauge opens, and [unlock] are frames of the video.
 */
enum class StudioMode(val values: StudioValues, internal val scan: Int, internal val unlock: Int) {
    Paralyzer(StudioValues("102.98", "100"), 632, 710),
    Eliminator(StudioValues("305.98", "300"), 1016, 1097),
    Decomposer(StudioValues("A+", verdict = "Eliminate Target"), 1443, 1562),
    SG(StudioValues(threshold = "100", targets = listOf("249.62", "278.74", "284.78", "262.82", "296.98", "102.98")), 2042, 2122),
    Permission(StudioValues("ERROR"), 2459, Int.MAX_VALUE),
    Zero(StudioValues("0", "0"), 2976, Int.MAX_VALUE),
    Warning(StudioValues("45.62", "40", updates = listOf("27.10", "7.0", "0.0"),
        officer = StudioOfficer("SYO HINAKAWA", "ENFORCER", "00475-AEYT-12580-2", "000983-011", "AEYT-12580"), formerOfficer = StudioOfficer()), 3354, Int.MAX_VALUE)
}

/** The dial that this mode brings to the front, and its entry in the quick trigger list, where ANALYSE comes before QT-01. */
internal val StudioMode.dial get() = when (this) { StudioMode.Eliminator -> 1; StudioMode.Decomposer -> 2; else -> 0 }
internal val StudioMode.row get() = when (this) { StudioMode.Permission, StudioMode.Zero, StudioMode.Warning -> -1f; else -> dial.toFloat() }

/** The video's frame at which the list starts to move there. Decomposer takes its time. */
internal val StudioMode.turn get() = scan+(if (this == StudioMode.Decomposer) 111 else 55)

internal fun Int.ramp(start: Int, end: Int) = ((this - start).toFloat() / (end - start)).coerceIn(0f, 1f)

internal fun Int.ease(start: Int, end: Int): Float {
    val t = ramp(start, end)
    return t*t*(3f-2f*t)
}

/** Fast at first, then slowing to a stop. */
internal fun Int.settle(start: Int, end: Int) = (1-2f.pow(-8*ramp(start, end)))/(1-2f.pow(-8))

/** How much of a new picture has replaced the last one, [elapsed] frames after it appears. */
internal fun opened(elapsed: Int) = elapsed.track(5 to 0f, 10 to .19f, 15 to .41f, 20 to .63f, 25 to .8f, 30 to .93f, 35 to 1f)

// Warning scans the same target again at this interval.
internal const val LOOP = 324

// It starts to read the target this many frames before the reading changes.
internal const val LATER = 85

/** The video's frame at which Warning starts counting toward its [index]th update. */
internal fun updateFrame(index: Int) = 3859+index*LOOP

internal fun warningReading(values: StudioValues, frame: Int): String {
    val index = values.updates.indices.lastOrNull { frame >= updateFrame(it) } ?: return values.reading
    val from = if (index == 0) values.reading else values.updates[index-1]
    return between(from, values.updates[index], frame.ramp(updateFrame(index), updateFrame(index)+15))
}

/** Monotone cubic interpolation through measured (frame, value) pairs: smooth, but never past a key. */
internal fun Int.track(vararg keys: Pair<Int, Float>): Float {
    if (this <= keys.first().first) return keys.first().second
    if (this >= keys.last().first) return keys.last().second
    fun slope(i: Int) = (keys[i+1].second-keys[i].second)/(keys[i+1].first-keys[i].first)
    fun tangent(i: Int): Float {
        if (i == 0) return slope(0)
        if (i == keys.lastIndex) return slope(i-1)
        val a = slope(i-1)
        val b = slope(i)
        return if (a*b <= 0f) 0f else 2*a*b/(a+b)
    }
    val i = keys.indexOfLast { it.first <= this }
    val (start, from) = keys[i]
    val (end, to) = keys[i+1]
    if (from == to) return from
    val h = (end-start).toFloat()
    val t = (this-start)/h
    return from*(1+2*t)*(1-t)*(1-t) + h*tangent(i)*t*(1-t)*(1-t) + to*t*t*(3-2*t) + h*tangent(i+1)*t*t*(t-1)
}

/** A pulse of 1 at every [period] frames' midpoint, fading linearly to 0 on both sides. */
internal fun Int.beat(period: Int) = 1-abs(2f*mod(period)/period-1)

/**
 * An unhurried, irregular sway between -1 and 1. It never repeats noticeably and has no jumps at any [time], in frames.
 * Different [seed]s move independently.
 */
internal fun sway(time: Float, seed: Float) = .5f*sin(time/47+seed)+.3f*sin(time/29+seed*2.3f)+.2f*sin(time/13.7f+seed*3.7f)

/** The area bar, from 0 to 1: a live meter that keeps moving up and down. [time] is in frames. */
internal fun meter(time: Float) = .6f+.36f*sway(time*1.3f,4f)

/** How far a gauge has flown from the sight to its resting place, [this] frames after it opens. It sets off just before. */
internal fun Int.travel() = track(-3 to 0f, -2 to .1f, -1 to .21f, 0 to .35f, 1 to .49f, 2 to .645f, 3 to .78f, 4 to .89f, 5 to .965f, 6 to .99f, 7 to 1f)
