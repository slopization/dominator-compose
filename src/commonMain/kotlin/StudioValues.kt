package dev.dominator.hud

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Everything the Studio HUD reports. [StudioMode.values] holds each mode's readings from the reference video;
 * start from those and copy in your own:
 *
 *     StudioHud(StudioMode.Paralyzer, values = StudioMode.Paralyzer.values.copy(reading = "187.4"))
 *
 * Text longer than the space it has is condensed to fit.
 *
 * @property reading the gauge's result. A number such as "187.4" counts up; anything else, such as "A+" or "ERROR", is shown as it is.
 * @property threshold the limit announced before the reading, or null for none.
 * @property updates later readings for the same target, each replacing the last. Only [StudioMode.Warning] scans again.
 * @property targets one reading per gauge, up to [MAX_TARGETS]. Only [StudioMode.SG] shows several.
 * @property verdict the line under the reading.
 * @property notice the large message across the center in [StudioMode.Permission].
 * @property area the area level on the globe, from 0 to 99.
 * @property areaCode the code under the area level.
 * @property officer the identity card's holder.
 * @property formerOfficer the holder during startup, replaced by [officer] as the mode begins, or null if it is the same one.
 * @property color the color of the bars around the gauge and of its reading's blinks, or null for the mode's own.
 */
@Immutable
data class StudioValues(
    val reading: String = "",
    val threshold: String? = null,
    val updates: List<String> = emptyList(),
    val targets: List<String> = emptyList(),
    val verdict: String = "EXECUTION",
    val notice: String = "Need Permission",
    val area: Int = 2,
    val areaCode: String = "00145A",
    val officer: StudioOfficer = StudioOfficer(),
    val formerOfficer: StudioOfficer? = null,
    val color: Color? = null
) {
    init {
        require(area in 0..99) { "The area level must be from 0 to 99, not $area" }
        require(targets.size <= MAX_TARGETS) { "There is room for $MAX_TARGETS targets, not ${targets.size}" }
    }

    companion object {
        const val MAX_TARGETS = 6
    }
}

/** The identity card's holder. */
@Immutable
data class StudioOfficer(
    val name: String = "ARATA SHINDO",
    val role: String = "INSPECTOR",
    val id: String = "00475-AEMS-47395-1",
    val serial: String = "001568-003",
    val control: String = "0457",
    val department: String = "CRIMINAL INVESTIGATION DEPARTMENT"
)

/** The mode whose threshold [coefficient] has reached: 300, 100, 40 or 0. */
fun studioModeFor(coefficient: Double): StudioMode {
    require(coefficient.isFinite() && coefficient >= 0) { "Not a crime coefficient: $coefficient" }
    return when {
        coefficient >= 300 -> StudioMode.Eliminator
        coefficient >= 100 -> StudioMode.Paralyzer
        coefficient >= 40 -> StudioMode.Warning
        else -> StudioMode.Zero
    }
}

/** The values for a single reading of [coefficient], in the mode chosen by [studioModeFor]. */
fun studioValuesFor(coefficient: Double): StudioValues {
    val values = studioModeFor(coefficient).values
    // Rounding must not carry a reading over the next mode's threshold.
    val n = (coefficient*100+1e-6).toLong()
    return values.copy(reading = if (n == 0L) "0" else decimal(n, 2), updates = emptyList())
}

private val number = Regex("""\d{1,9}(\.\d{1,4})?""")
internal fun String.isNumber() = number.matches(this)

/** Text too long to be a grade such as "A+". */
internal fun String.isWord() = length > 3 && !isNumber()

private fun places(s: String) = s.substringAfter('.', "").length

/** [n] units of 10^-[places], written out. */
internal fun decimal(n: Long, places: Int): String {
    if (places == 0) return "$n"
    val unit = 10.0.pow(places).toLong()
    return "${n/unit}.${(n%unit).toString().padStart(places,'0')}"
}

/**
 * The number [s] with [left] frames still to count. Its whole part climbs by the share [rate] each frame;
 * its decimals climb on their own from about .4.
 */
internal fun counting(s: String, rate: Float, left: Int): String {
    if (left <= 0) return s
    val whole = (s.substringBefore('.').toLong()*(1-rate.toDouble()*left).coerceAtLeast(0.0)).roundToLong()
    val places = places(s)
    if (places == 0) return "$whole"
    val unit = 10.0.pow(places)
    val end = s.substringAfter('.').toLong()/unit
    val from = min(end,.373+.058*end)
    val part = ((end+(from-end)*left/14)*unit).roundToLong().coerceIn(0,unit.toLong()-1)
    return "$whole.${part.toString().padStart(places,'0')}"
}

/** A reading [share] of the way from one value to the next. The whole part and the decimals move separately. */
internal fun between(from: String, to: String, share: Float): String {
    if (share <= 0f) return from
    if (share >= 1f || !from.isNumber() || !to.isNumber()) return to
    fun mix(a: Long, b: Long) = a+floor((b-a)*share.toDouble()+1e-6).toLong()
    val whole = mix(from.substringBefore('.').toLong(),to.substringBefore('.').toLong())
    val places = places(to)
    if (places == 0) return "$whole"
    val part = mix(from.substringAfter('.',"0").toLong(),to.substringAfter('.').toLong())
    return "$whole.${part.toString().padStart(places,'0')}"
}
