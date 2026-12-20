package dev.dominator.hud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * One scan of a target. It began at the HUD's frame [start] and loads for [wait] extra frames.
 *
 * [since] is when it appeared on screen. That is later than [start] if the scan was joined partway through.
 * [last] is the scan it takes over from, or null for the first one, which follows the startup.
 */
internal data class Scan(
    val mode: StudioMode, val values: StudioValues, val start: Int, val wait: Int = 0,
    val since: Int = start, override val last: Scan? = null, override val settled: Boolean = false
) : Chained<Scan> {
    /** The video's frame that this scan has reached at the HUD's frame [now]. */
    fun clock(now: Int) = if (settled) Int.MAX_VALUE/2 else mode.scan-OPENING-wait+now-start

    override fun age(now: Int) = now-since
    override fun finished(now: Int) = now-start > sequenceLength(mode,values)+wait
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
    var scan by mutableStateOf(Scan(mode,values,if (startup) BOOT_FRAMES else AWAKE,randomWait()))
        private set

    val booting get() = now < BOOT_FRAMES

    /** How many frames of the current scan have played. Negative during the startup. */
    val elapsed get() = now-scan.start

    /** Scans a new target, or the same one again. The last picture dissolves into it. */
    fun show(mode: StudioMode, values: StudioValues = mode.values) {
        // The startup still has to finish. It leads into whichever target comes last.
        scan = if (booting) Scan(mode,values,BOOT_FRAMES,randomWait()) else Scan(mode,values,now,randomWait(),last = scan.kept(now))
    }

    /** Changes what the current scan reports. */
    fun report(values: StudioValues) {
        if (scan.values != values) scan = scan.copy(values = values)
    }

    /** Moves the scan, but not the HUD around it, to [frame]. With [seen], the last picture's dissolve moves along. */
    fun seek(frame: Int, seen: Boolean = true) {
        if (startup && scan.last == null && (booting || frame < 0)) now = (BOOT_FRAMES+frame).coerceAtLeast(0)
        else (now-frame.coerceAtLeast(0)).let { scan = scan.copy(start = it, since = if (seen) it else scan.since) }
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
    if (mode == StudioMode.Warning && values.updates.isNotEmpty()) updateFrame(values.updates.lastIndex)-mode.scan+OPENING+60 else 420
