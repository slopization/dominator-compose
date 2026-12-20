package dev.dominator.hud

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** The classic HUD's clock counts twice for each frame of [HUD_FPS]. */
internal const val HUD_TICKS = 2

// The earlier style writes its reading right away, so a later scan first lets the last reading fade.
private const val CLEARING = 20

/** One scan of the classic HUD, which shows [reading]. It began at the HUD's tick [start]. */
internal data class HudScan(
    val reading: String, val mode: Mode, val values: DominatorValues, val start: Int = 0,
    override val last: HudScan? = null, override val settled: Boolean = false
) : Chained<HudScan> {
    /** How many frames of its animation have played at the HUD's tick [now]. */
    fun time(now: Int, style: DominatorStyle): Float {
        if (settled) return 100_000f
        val delay = if (last != null && style == DominatorStyle.Projected) CLEARING else 0
        return ((now-start)/HUD_TICKS.toFloat()-delay).coerceAtLeast(0f)
    }

    override fun age(now: Int) = (now-start)/HUD_TICKS
    override fun finished(now: Int) = age(now) > FLAT_FRAMES
    override fun after(last: HudScan) = copy(last = last)
    override fun settle() = copy(last = null, settled = true)
}

/** The scan that reports [coefficientTenths], or the threat in [values] if the [style] shows one. */
internal fun hudScan(coefficientTenths: Int, values: DominatorValues = DominatorValues(), style: DominatorStyle = DominatorStyle.Flat): HudScan {
    require(coefficientTenths in 0..9999)
    val threat = values.threat.takeIf { style == DominatorStyle.Flat }
    val mode = when {
        threat != null -> Mode.Decomposer
        coefficientTenths < 1000 -> Mode.Locked
        coefficientTenths < 3000 -> Mode.Paralyzer
        else -> Mode.Eliminator
    }
    return HudScan(threat ?: "${coefficientTenths / 10}.${coefficientTenths % 10}", mode, values)
}

/** A running classic HUD. [now] counts its ticks and never starts over, so the area level and the trigger list carry on between scans. */
internal class HudPlay(first: HudScan) {
    var now by mutableIntStateOf(0)
        private set
    var scan by mutableStateOf(first)
        private set

    /** Scans a new target, or the same one again. The last picture dissolves into it. */
    fun show(next: HudScan) {
        scan = next.copy(start = now, last = scan.kept(now))
    }

    /** Scans again if [next] reads something else. Otherwise only changes what surrounds the reading. */
    fun update(next: HudScan) {
        if (next.reading != scan.reading || next.mode != scan.mode) show(next)
        else if (next.values != scan.values) scan = scan.copy(values = next.values)
    }

    fun advance(ticks: Int) { now += ticks }

    /** Keeps the HUD running until cancelled. */
    suspend fun run() = count(HUD_FPS*HUD_TICKS,::advance)
}
