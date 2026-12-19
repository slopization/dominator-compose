package dev.dominator.hud

import androidx.compose.ui.geometry.Offset
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

// Frame zero is the start of BL_Xc48OuiQ. Chapter offsets are in the player's 30 fps clock.
internal const val STUDIO_FPS = 30
internal const val BOOT_FRAMES = 18 * STUDIO_FPS

/** The video's chapters. [values] are the readings each one shows there. */
enum class StudioMode(val values: StudioValues, internal val start: Int, internal val scan: Int, internal val unlock: Int) {
    Paralyzer(StudioValues("102.98", "100"), 540, 632, 711),
    Eliminator(StudioValues("305.98", "300"), 990, 1016, 1095),
    Decomposer(StudioValues("A+", verdict = "Eliminate Target"), 1350, 1443, 1566),
    SG(StudioValues(threshold = "100", targets = listOf("249.62", "278.74", "284.78", "262.82", "296.98", "102.98")), 1950, 2040, 2130),
    Permission(StudioValues("ERROR"), 2400, 2459, Int.MAX_VALUE),
    Zero(StudioValues("0", "0"), 2850, 2976, Int.MAX_VALUE),
    Warning(StudioValues("45.62", "40", updates = listOf("27.10", "7.0", "0.0"),
        officer = StudioOfficer(role = "ENFORCER", formerRole = "INSPECTOR")), 3240, 3354, Int.MAX_VALUE)
}

internal fun Int.ramp(start: Int, end: Int) = ((this - start).toFloat() / (end - start)).coerceIn(0f, 1f)

internal fun Int.ease(start: Int, end: Int): Float {
    val t = ramp(start, end)
    return t*t*(3f-2f*t)
}

/** Fast at first, then slowing to a stop. */
internal fun Int.settle(start: Int, end: Int) = (1-2f.pow(-8*ramp(start, end)))/(1-2f.pow(-8))

// The compilation returns to the startup footage under YouTube's end cards.
internal const val STUDIO_END = 156 * STUDIO_FPS
internal fun modeAt(frame: Int) = StudioMode.entries.lastOrNull { frame >= it.start } ?: StudioMode.Paralyzer

/** The frame at which Warning starts counting toward its [index]th update. */
internal fun updateFrame(index: Int) = 3858+(index*324.5f).roundToInt()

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
private const val LOOP_START = 3710
private const val LOOP = 324

// The frame at which each chapter's level bar restarts. Other periodic parts keep time with it.
private fun epoch(mode: StudioMode, frame: Int) = when {
    frame < BOOT_FRAMES -> 456
    mode == StudioMode.Warning && frame >= LOOP_START -> 3775
    else -> mapOf(StudioMode.Paralyzer to 620, StudioMode.Eliminator to 1070, StudioMode.Decomposer to 1378, StudioMode.SG to 2032,
        StudioMode.Permission to 2482, StudioMode.Zero to 2933, StudioMode.Warning to 3324).getValue(mode)
}

/** Frames since the chapter's clock started. */
internal fun beats(mode: StudioMode, frame: Int): Int {
    val local = if (mode == StudioMode.Warning && frame >= LOOP_START) LOOP_START+(frame-LOOP_START)%LOOP else frame
    return local-epoch(mode, frame)
}

/** The level bar fills at a constant rate for two seconds, then drops to empty. */
internal fun level(mode: StudioMode, frame: Int) = beats(mode, frame).mod(60)/60f

/** Status marks stay lit for two seconds out of every three. */
internal fun lit(mode: StudioMode, frame: Int) =
    (beats(mode, frame)-(if (mode == StudioMode.Decomposer) 58 else 6)).mod(90) < 59

// The sights' irregular drift, measured as x, y pairs at a fixed spacing.
private val idle = floatArrayOf(-.5f,.8f, .2f,1.3f, 0f,-.3f, -.5f,-2.1f, -.9f,-2.8f, .1f,-2.9f, .1f,-3.6f, -2.4f,-4.2f, -3.4f,-3.6f, -3.5f,-3.1f,
    -3.5f,-3.2f, -3.4f,-4.4f, -3f,-5.4f, -2f,-4.3f, -.4f,-1.9f, -.2f,0f, .5f,.7f, .8f,1.3f, 1.4f,.1f, 1.9f,.4f, 3.5f,1.6f, 4.1f,3.1f, 3.2f,4.2f,
    2.3f,4.1f, 1.6f,3.5f, 1.6f,3.3f, 3f,2.5f, 3.6f,1.9f, 2.8f,.9f, 1.6f,-.1f, 1.2f,.3f, 1.8f,0f, 2.1f,-.5f, 1.3f,-1.3f, -1.2f,-.4f, -2.6f,.5f,
    -2.9f,-.2f, -2.9f,-1.7f, -2.6f,-1.8f, -1.5f,-.6f)
private val wary = floatArrayOf(1.6f,.9f, 4f,.7f, 5.7f,-.4f, 5.1f,-1f, 4.4f,-1.1f, 2.6f,-1f, .7f,-1.4f, -.2f,-2f, -2.3f,-2.6f, -4.6f,-3.1f, -4.8f,-2f,
    -2.6f,-.2f, -.8f,.6f, -1.1f,.7f, -1f,.2f, -1.5f,1f, -.3f,1.1f, 1.6f,-.8f, 3.6f,-1.8f, 3.1f,-1.3f, .3f,.1f, .1f,.1f, .8f,.3f, 1.2f,.9f, 1.6f,.4f,
    2.7f,-.6f, 3.1f,-1.9f, 3f,-2.2f, 3.3f,-1.4f, 2.3f,-1.2f, .2f,-1.8f, -2.4f,-2.2f, -5f,-2.2f)

internal fun wander(mode: StudioMode, frame: Int): Offset {
    val warned = mode == StudioMode.Warning
    val points = if (warned) wary else idle
    val count = points.size/2
    val at = when {
        warned -> (frame-3282).coerceAtLeast(0)/18f
        mode == StudioMode.Zero -> (frame-2765).coerceAtLeast(0)/15f
        mode == StudioMode.Permission -> (frame-2400)/15f
        else -> (frame-462).coerceAtLeast(0)/15f
    }
    // Warning keeps repeating the last 324 frames; everything else runs the whole path again.
    fun index(i: Int) = if (warned && i >= count) count-18+(i-count)%18 else i.mod(count)
    val i = at.toInt()
    val t = at-i
    fun axis(o: Int): Float {
        val (a,b,c,d) = List(4) { points[index(max(0,i-1+it))*2+o] }
        return b+.5f*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)))
    }
    return Offset(axis(0),axis(1))
}

/** How far a gauge has flown from the sight to its resting place, [this] frames after launch. */
internal fun Int.travel() = track(0 to .1f, 1 to .38f, 2 to .62f, 3 to .77f, 4 to .88f, 5 to .95f, 7 to 1f)
