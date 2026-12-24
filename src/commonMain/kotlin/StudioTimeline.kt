package dev.dominator.hud

import kotlin.math.min
import kotlin.math.max
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

// Everything runs at the 30 fps of BL_Xc48OuiQ, from which the animation was measured.
internal const val STUDIO_FPS = 30
internal const val BOOT_FRAMES = 18 * STUDIO_FPS

// Every mode opens on the schedule of a scan in "Sinners of the System" Case 1, from 2:03 to 2:07: the sight locks on and loads,
// then the gauge leaves it. Eliminator's zoom follows the one from 50:05. Measured at 23.976 fps and converted.
internal const val OPENING = 44

// A scan may take up to this many frames longer to load than the film's, chosen at random.
internal const val LONGEST_WAIT = 45

/** How many extra frames one scan spends loading. */
internal fun randomWait() = Random.nextInt(LONGEST_WAIT+1)

/** A moment when little moves, in the film's frames after the gauge opens, and how many frames a scan may add to it. */
internal class Pause(val from: Int, val to: Int, val extra: IntRange)

// Only these vary from scan to scan. Whatever moves between them keeps the film's speed, so no scan plays out of order.
internal val PAUSES = listOf(
    // The color wheel spins before the result is known,
    Pause(11,15,-2..8),
    // the plate stays empty before the reading, once the threshold has settled,
    Pause(33,34,0..6),
    // the enlarged reading holds once the verdict has finished flashing,
    Pause(63,68,-3..8),
    // and it settles before the safety and the sight react.
    Pause(75,77,0..5)
)

/** How many frames one scan adds to each of the [PAUSES]. */
internal fun randomHolds() = PAUSES.map { it.extra.random() }

/** The film's frame shown [age] frames after a gauge opens, when each of the [PAUSES] is longer by its share of [holds]. */
internal fun filmFrame(age: Int, holds: List<Int>): Int {
    var late = 0
    for ((pause, extra) in PAUSES.zip(holds)) {
        val into = age-late-pause.from
        if (into <= 0) break
        val length = pause.to-pause.from
        if (into < length+extra) return pause.from+into*length/(length+extra)
        late += extra
    }
    return age-late
}

/**
 * The video's chapters. [values] are the readings each one shows there.
 * [scan], when the gauge opens, and [unlock] are frames of the video.
 */
enum class StudioMode(val values: StudioValues, internal val scan: Int, internal val unlock: Int) {
    Paralyzer(StudioValues("102.98", "100"), 632, 712),
    Eliminator(StudioValues("305.98", "300"), 1016, 1116),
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

// The opening titles show the trigger list twice. It passes SEARCH and ANALYSE before QT-01.
internal fun startupRow(frame: Int) = frame.track(163 to -3f, 166 to -2f, 169 to -2f, 170 to -1f, 171 to -1f, 173 to 0f)

/** The video's frame at which the list leaves ANALYSE for that entry. */
internal val StudioMode.turn get() = scan+when (this) { StudioMode.Decomposer -> 111; StudioMode.Eliminator -> 93; StudioMode.Paralyzer, StudioMode.SG -> 84; else -> 55 }

/** The video's frame at which the dials leave to trade places. */
internal val StudioMode.swap get() = scan+when (this) { StudioMode.Decomposer -> 95; StudioMode.Eliminator -> 93; else -> 57 }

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

/** How far the threshold has shrunk into its corner [t] frames after the gauge opens. It has to be done before the pause that follows. */
internal fun shrunk(t: Int) = t.track(28 to 0f, 29 to .35f, 30 to .69f, 31 to .95f, 32 to 1f)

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
internal fun Int.travel() = track(-3 to 0f, -2 to .03f, -1 to .11f, 0 to .31f, 1 to .47f, 2 to .6f, 3 to .74f, 4 to .9f, 5 to 1f)

/** How far the dials have traded places, [this] frames after they leave. They set off at once and hardly slow down, as at 50:08 in the film. */
internal fun Int.swapped() = track(0 to 0f, 1 to .1f, 2 to .2f, 4 to .37f, 6 to .52f, 8 to .63f, 10 to .74f, 12 to .85f, 14 to .95f, 15 to 1f)

/** How far the dial in use has been pushed in, and the next one has come out, [this] frames after they leave. Most of it comes late in their way. */
internal fun Int.pushed() = track(0 to 0f, 3 to .05f, 5 to .16f, 8 to .34f, 10 to .53f, 13 to .8f, 15 to 1f)

/**
 * How far dial [id] is pressed in at the HUD's frame [now]. The dials work like buttons: only the one in use stands out. It is pressed
 * flat just before they trade places, and the next one pops out once it lands, as at 50:07 in the film.
 */
internal fun Scan.pressed(id: Int, now: Int): Float {
    fun rest(active: Int) = if (id == active) 0f else 1f
    if (settled) return rest(mode.dial)
    val before = last?.pressed(id,now) ?: rest(0)
    if ((last?.mode?.dial ?: 0) == mode.dial) return before
    val moving = clock(now)-mode.swap
    // A scan that takes over late still takes a moment to press it.
    val pressing = max(before,min(moving.ramp(-15,-1),(now-since).ramp(0,5)))
    if (id != mode.dial) return pressing
    val landed = min(moving,now-since)
    return pressing*if (mode == StudioMode.Decomposer) landed.track(13 to 1f, 19 to .63f, 31 to .32f, 40 to 0f) else 1-landed.ramp(15,30)
}
