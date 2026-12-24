package dev.dominator.hud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.max

// The gauge prints its reading this many frames after it opens, and everything has come to rest by the second.
internal const val READING = 35
private const val RESTING = 270

// How long the sight reads the target again before the reading changes, and how long the change then takes.
private const val RESCAN = 50
private const val CHANGE = 25

/** New readings that replace those [from] before. They start to count at the video's frame [at], [lead] frames after the update. */
internal data class Change(val from: List<String>, val at: Int, val lead: Int)

/**
 * One scan of a target. It began at the HUD's frame [start] and loads for [wait] extra frames. [holds] are the extra frames of its later pauses.
 *
 * [since] is when it appeared on screen. That is later than [start] if the scan was joined partway through.
 * [last] is the scan it takes over from, or null for the first one, which follows the startup.
 */
internal data class Scan(
    val mode: StudioMode, val values: StudioValues, val start: Int, val wait: Int = 0,
    val since: Int = start, override val last: Scan? = null, override val settled: Boolean = false, val change: Change? = null,
    val holds: List<Int> = emptyList()
) : Chained<Scan> {
    /** The video's frame that this scan has reached at the HUD's frame [now]. */
    fun clock(now: Int) = if (settled) Int.MAX_VALUE/2 else mode.scan+filmFrame(now-start-OPENING-wait,holds)

    /** How many frames longer than the film's this scan takes. */
    val delay get() = wait+holds.sum()

    /** What every gauge reads at the HUD's frame [now]. */
    fun readings(now: Int): List<String> {
        val f = clock(now)
        val all = if (mode == StudioMode.SG) values.targets else listOf(values.reading)
        return when {
            mode == StudioMode.Warning && values.updates.isNotEmpty() && f >= updateFrame(0) -> listOf(warningReading(values,f))
            change == null -> all
            else -> all.mapIndexed { i, to -> between(change.from.getOrElse(i) { "" },to,f.ramp(change.at,change.at+15)) }
        }
    }

    /** How many frames ago the reading began to change, negative while the sight still reads the target again. Null if neither has begun. */
    fun rescan(now: Int): Int? {
        val f = clock(now)
        val later = if (mode == StudioMode.Warning) values.updates.indices.map(::updateFrame).lastOrNull { f >= it-LATER } else null
        return (later ?: change?.at?.takeIf { f >= it-change.lead })?.let { f-it }
    }

    /** How many frames this scan takes to show everything once. */
    val length get() = max(sequenceLength(mode,values),if (change == null) 0 else change.at+CHANGE-mode.scan+OPENING)+delay

    override fun age(now: Int) = now-since
    override fun finished(now: Int) = now-start > length
    override fun after(last: Scan) = copy(last = last)
    override fun settle() = copy(last = null, settled = true)
}

/**
 * A running HUD. [now] counts its frames and never starts over, so whatever follows it, such as the sight's drift, the globe
 * and the area level, carries on from one [scan] to the next.
 */
internal class StudioPlay(val startup: Boolean, mode: StudioMode, values: StudioValues = mode.values) {
    var now by mutableIntStateOf(if (startup) 0 else AWAKE)
        private set
    var scan by mutableStateOf(Scan(mode,values,if (startup) BOOT_FRAMES else AWAKE,randomWait(),holds = randomHolds()))
        private set

    val booting get() = now < BOOT_FRAMES

    /** How many frames of the current scan have played. Negative during the startup. */
    val elapsed get() = now-scan.start

    /** Scans a new target, or the same one again. The last picture dissolves into it. */
    fun show(mode: StudioMode, values: StudioValues = mode.values) {
        scan = when {
            // The startup still has to finish. It leads into whichever target comes last.
            booting -> Scan(mode,values,BOOT_FRAMES,randomWait(),holds = randomHolds())
            // The sight has only just begun to lock on, so it goes on to the new target.
            scan.last != null && scan.change == null && opened(scan.age(now)) == 0f -> scan.copy(mode = mode,values = values)
            else -> Scan(mode,values,now,randomWait(),last = scan.kept(now),holds = randomHolds())
        }
    }

    /**
     * Changes the reading on the open gauge, as [StudioMode.Warning] does with its later ones.
     * If that calls for another [mode], the sight and the dials dissolve into that mode's meanwhile.
     */
    fun update(mode: StudioMode, values: StudioValues) {
        val open = scan.clock(now)-scan.mode.scan
        // Without a reading to change, the scan just goes on to the new one.
        val same = mode == scan.mode && values.targets.size == scan.values.targets.size
        if (booting || open < READING) return if (same) report(values) else show(mode,values)
        // Several gauges cannot become one.
        if (mode != scan.mode && StudioMode.SG in listOf(mode,scan.mode)) return show(mode,values)
        val resting = open >= RESTING && opened(scan.age(now)) == 1f && scan.rescan(now).let { it == null || mode != StudioMode.Warning && it >= CHANGE }
        val seamless = resting && same
        // Only the reticle shows that the sight reads again. The other sights would seem to ignore the update.
        val lead = if (seamless && mode in listOf(StudioMode.Eliminator,StudioMode.Decomposer,StudioMode.SG)) 12 else RESCAN
        val change = Change(scan.readings(now),mode.scan+RESTING+lead,lead)
        val start = now-OPENING-scan.delay-RESTING
        scan = if (seamless) scan.copy(values = values,start = start,change = change)
            else Scan(mode,values,start,scan.wait,now,scan.kept(now),change = change,holds = scan.holds)
    }

    /** Changes what the current scan reports. */
    fun report(values: StudioValues) {
        if (scan.values != values) scan = scan.copy(values = values)
    }

    /** Moves the scan, but not the HUD around it, to [frame]. */
    fun seek(frame: Int) {
        if (startup && scan.last == null && (booting || frame < 0)) now = (BOOT_FRAMES+frame).coerceAtLeast(0)
        else (now-frame.coerceAtLeast(0)).let { scan = scan.copy(start = it, since = it) }
    }

    /** Moves everything by [frames], but not back past the current scan's beginning. */
    fun step(frames: Int) {
        now = (now+frames).coerceAtLeast(if (startup && scan.last == null) 0 else scan.since)
    }

    /** Keeps the HUD running until cancelled, calling [onFrame] after every step. */
    suspend fun run(onFrame: () -> Unit = {}) = count(STUDIO_FPS) {
        now += it
        onFrame()
    }
}

// Without a startup the HUD begins as if it had been on for a while.
private const val AWAKE = BOOT_FRAMES+10*STUDIO_FPS

/** How many frames it takes a mode to show everything once. */
internal fun sequenceLength(mode: StudioMode, values: StudioValues) =
    if (mode == StudioMode.Warning && values.updates.isNotEmpty()) updateFrame(values.updates.lastIndex)-mode.scan+OPENING+60 else 372
