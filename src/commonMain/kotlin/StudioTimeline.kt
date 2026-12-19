package dev.dominator.hud

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

// Frame zero is the start of BL_Xc48OuiQ. Chapter offsets are in the player's 30 fps clock.
internal const val STUDIO_FPS = 30
internal const val BOOT_FRAMES = 18 * STUDIO_FPS

// Every mode opens on the first one's schedule: the sight finishes loading, then the gauge leaves it.
internal const val OPENING = 92

// A play may take up to this many frames longer to load.
internal const val LONGEST_WAIT = 45

/** How many extra frames one play spends loading. */
internal fun randomWait() = Random.nextInt(LONGEST_WAIT+1)

/**
 * The video's chapters. [values] are the readings each one shows there.
 *
 * [start] is a frame on the HUD's timeline. [scan], when the gauge opens, and [unlock] are frames of the video.
 */
enum class StudioMode(val values: StudioValues, internal val start: Int, internal val scan: Int, internal val unlock: Int) {
    Paralyzer(StudioValues("102.98", "100"), 540, 632, 710),
    Eliminator(StudioValues("305.98", "300"), 990, 1016, 1097),
    Decomposer(StudioValues("A+", verdict = "Eliminate Target"), 1350, 1443, 1562),
    SG(StudioValues(threshold = "100", targets = listOf("249.62", "278.74", "284.78", "262.82", "296.98", "102.98")), 1950, 2042, 2122),
    Permission(StudioValues("ERROR"), 2400, 2459, Int.MAX_VALUE),
    Zero(StudioValues("0", "0"), 2850, 2976, Int.MAX_VALUE),
    Warning(StudioValues("45.62", "40", updates = listOf("27.10", "7.0", "0.0"),
        officer = StudioOfficer("SYO HINAKAWA", "ENFORCER", "00475-AEYT-12580-2", "000983-011", "AEYT-12580"), formerOfficer = StudioOfficer()), 3240, 3354, Int.MAX_VALUE);

    /** How much later than in the video everything after the dissolve happens, so that all gauges open after [OPENING] frames. */
    internal val delay get() = start+OPENING-scan
}

internal fun Int.ramp(start: Int, end: Int) = ((this - start).toFloat() / (end - start)).coerceIn(0f, 1f)

internal fun Int.ease(start: Int, end: Int): Float {
    val t = ramp(start, end)
    return t*t*(3f-2f*t)
}

/** Fast at first, then slowing to a stop. */
internal fun Int.settle(start: Int, end: Int) = (1-2f.pow(-8*ramp(start, end)))/(1-2f.pow(-8))

/** How much of this chapter's picture has replaced the last one's: each dissolves into the next. */
internal fun StudioMode.arrived(frame: Int) = when (this) {
    StudioMode.Paralyzer -> opened(frame-start)
    StudioMode.Eliminator -> frame.ramp(996,1029)
    StudioMode.Decomposer -> frame.ramp(1350,1370)
    StudioMode.SG -> 1f
    StudioMode.Permission -> frame.ramp(2408,2421)
    StudioMode.Zero -> frame.ramp(2858,2888)
    StudioMode.Warning -> frame.ramp(3252,3278)
}

/** The same for the startup's picture, [elapsed] frames after it ends. */
internal fun opened(elapsed: Int) = elapsed.track(5 to 0f, 10 to .19f, 15 to .41f, 20 to .63f, 25 to .8f, 30 to .93f, 35 to 1f)

// The compilation returns to the startup footage under YouTube's end cards.
internal const val STUDIO_END = 156 * STUDIO_FPS
internal fun modeAt(frame: Int) = StudioMode.entries.lastOrNull { frame >= it.start } ?: StudioMode.Paralyzer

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

// Warning repeats one 324-frame clip after its first reading.
internal const val LOOP_START = 3710
internal const val LOOP = 324

// The frame at which each chapter's level bar restarts. Other periodic parts keep time with it.
private fun epoch(mode: StudioMode, frame: Int) = when {
    mode == StudioMode.Warning && frame >= LOOP_START -> 3775
    else -> mapOf(StudioMode.Paralyzer to 620, StudioMode.Eliminator to 1070, StudioMode.Decomposer to 1371, StudioMode.SG to 2032,
        StudioMode.Permission to 2482, StudioMode.Zero to 2933, StudioMode.Warning to 3324).getValue(mode)
}

/** [frame] within the clip that Warning repeats. */
internal fun looped(frame: Int) = if (frame >= LOOP_START) LOOP_START+(frame-LOOP_START)%LOOP else frame

/** Frames since the chapter's clock started. */
internal fun beats(mode: StudioMode, frame: Int) = (if (mode == StudioMode.Warning) looped(frame) else frame)-epoch(mode, frame)

/** The status marks' place in their three-second cycle: they fade in, hold, then fly into the center. */
internal fun marks(mode: StudioMode, beats: Int) = (beats-(if (mode == StudioMode.Decomposer) 62 else 3)).mod(90)

// The sights' irregular drift, measured as x, y pairs at a fixed spacing.
private val idle = floatArrayOf(-.5f,.8f, .2f,1.3f, 0f,-.3f, -.5f,-2.1f, -.9f,-2.8f, .1f,-2.9f, .1f,-3.6f, -2.4f,-4.2f, -3.4f,-3.6f, -3.5f,-3.1f,
    -3.5f,-3.2f, -3.4f,-4.4f, -3f,-5.4f, -2f,-4.3f, -.4f,-1.9f, -.2f,0f, .5f,.7f, .8f,1.3f, 1.4f,.1f, 1.9f,.4f, 3.5f,1.6f, 4.1f,3.1f, 3.2f,4.2f,
    2.3f,4.1f, 1.6f,3.5f, 1.6f,3.3f, 3f,2.5f, 3.6f,1.9f, 2.8f,.9f, 1.6f,-.1f, 1.2f,.3f, 1.8f,0f, 2.1f,-.5f, 1.3f,-1.3f, -1.2f,-.4f, -2.6f,.5f,
    -2.9f,-.2f, -2.9f,-1.7f, -2.6f,-1.8f, -1.5f,-.6f)
private val wary = floatArrayOf(1.6f,.9f, 4f,.7f, 5.7f,-.4f, 5.1f,-1f, 4.4f,-1.1f, 2.6f,-1f, .7f,-1.4f, -.2f,-2f, -2.3f,-2.6f, -4.6f,-3.1f, -4.8f,-2f,
    -2.6f,-.2f, -.8f,.6f, -1.1f,.7f, -1f,.2f, -1.5f,1f, -.3f,1.1f, 1.6f,-.8f, 3.6f,-1.8f, 3.1f,-1.3f, .3f,.1f, .1f,.1f, .8f,.3f, 1.2f,.9f, 1.6f,.4f,
    2.7f,-.6f, 3.1f,-1.9f, 3f,-2.2f, 3.3f,-1.4f, 2.3f,-1.2f, .2f,-1.8f, -2.4f,-2.2f, -5f,-2.2f,
    -4.8f,-.8f, -4.1f,0f, -2.1f,2.2f, .2f,3.7f, 1.5f,3.3f, 1.4f,3f, .8f,2.3f, 1f,.5f, 1.7f,-1.6f)

/** The sight's position at the video's [frame], in a play that loaded for [wait] extra frames. */
internal fun wander(mode: StudioMode, frame: Int, wait: Int): Offset {
    if (mode == StudioMode.Warning && frame >= LOOP_START+LOOP) {
        // Each repeat eases back onto the path.
        val local = looped(frame)
        return lerp(Offset(2.3f,-1.1f),drift(mode,local),local.ease(LOOP_START,LOOP_START+15))
    }
    // Eliminator's zoomed sight rejoins the path further along.
    // Until then it drifts with the timeline, in step with the sight it dissolves from.
    if (mode == StudioMode.Eliminator) {
        val at = frame+mode.delay+wait
        return lerp(drift(mode,at),drift(mode,at-448),frame.ease(1055,1075))
    }
    return drift(mode,frame+wait)
}

private fun drift(mode: StudioMode, frame: Int): Offset {
    val warned = mode == StudioMode.Warning
    val points = if (warned) wary else idle
    val count = points.size/2
    val at = when {
        warned -> (frame-3282).coerceAtLeast(0)/18f
        mode == StudioMode.Zero -> (frame-2765).coerceAtLeast(0)/15f
        mode == StudioMode.Permission -> (frame-2400)/15f
        else -> (frame-462).coerceAtLeast(0)/15f
    }
    fun index(i: Int) = if (warned) min(i,count-1) else i.mod(count)
    val i = at.toInt()
    val t = at-i
    fun axis(o: Int): Float {
        val (a,b,c,d) = List(4) { points[index(max(0,i-1+it))*2+o] }
        return b+.5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)))
    }
    return Offset(axis(0),axis(1))
}

/** How far a gauge has flown from the sight to its resting place, [this] frames after it opens. It sets off just before. */
internal fun Int.travel() = track(-3 to 0f, -2 to .1f, -1 to .21f, 0 to .35f, 1 to .49f, 2 to .645f, 3 to .78f, 4 to .89f, 5 to .965f, 6 to .99f, 7 to 1f)
