package dev.dominator.hud

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

/** How the classic HUD is drawn. */
enum class DominatorStyle {
    /** Clean and even, after hoge's recreation of the old design. */
    Flat,

    /** Worn and dim, as the HUD is projected in a shot of the anime. */
    Projected
}

/**
 * What the classic HUD shows besides the crime coefficient. A value left null is the [DominatorStyle]'s own:
 *
 *     DominatorHud(3351, values = DominatorValues(verdict = "Stand down", color = Color(0xff3ddc84)))
 *
 * Text longer than the space it has is condensed to fit.
 *
 * @property threshold the limit announced before the reading and then beside it, such as "≥ 300", or null for the mode's own. Empty for none.
 * [DominatorStyle.Flat] spells a leading sign out as "OVER" or "UNDER".
 * @property verdict the line under the reading, or null for the mode's own. [DominatorStyle.Flat] shows up to two lines.
 * @property area the area level, from 0 to 99.
 * @property areaCode the code under the area level.
 * @property officer the identity card's holder.
 * @property triggers the quick trigger list at the right, with at least one entry. [DominatorStyle.Flat] moves from the first to the second
 * as the safety comes off; [DominatorStyle.Projected] keeps turning.
 * @property threat a threat status such as "A+". It turns the HUD into a Decomposer, whatever the coefficient. [threshold] is then the notice
 * before it, "NOT MEASURABLE" by default. Only in [DominatorStyle.Flat].
 * @property target who the sight is on, to show their identity card beside the reading. Only in [DominatorStyle.Flat].
 * @property color the color of the safety panel, the highlights and the officer's role, or null for the style's own. The Sibyl emblem keeps its own.
 * @property accent the color of the sight and of the bars beside the reading, or null for the mode's own.
 */
@Immutable
data class DominatorValues(
    val threshold: String? = null,
    val verdict: String? = null,
    val area: Int = 2,
    val areaCode: String = "00145A",
    val officer: DominatorOfficer = DominatorOfficer(),
    val triggers: List<String> = listOf("QT-01", "QT-02", "QT-03", "SEARCH", "ANALYSE"),
    val color: Color? = null,
    val accent: Color? = null,
    val threat: String? = null,
    val target: DominatorTarget? = null
) {
    init {
        require(area in 0..99) { "The area level must be from 0 to 99, not $area" }
        require(triggers.isNotEmpty()) { "The quick trigger list needs at least one entry" }
    }
}

/** The holder of the classic HUD's identity card. [DominatorStyle.Projected] shows only the name, role and department. */
@Immutable
data class DominatorOfficer(
    val name: String = "SHINYA KOGAMI",
    val role: String = "ENFORCER",
    val department: String = "CRIMINAL INVESTIGATION DEPARTMENT",
    val id: String = "00475-AEDF-52510-2",
    val serial: String = "001568-003",
    val control: String = "0457",
    val barcode: String = "0045-3531-5942-6226-4011"
)

/**
 * Whoever the sight is on, such as a runaway enforcer. [DominatorStyle.Flat] opens their identity card, then a record with the two lines below.
 *
 * @property alias the name in its own script. The system's font draws it.
 * @property born the line under it, with the date of birth and the age.
 */
@Immutable
data class DominatorTarget(
    val officer: DominatorOfficer = DominatorOfficer(name = "TOMOMI MASAOKA", id = "00475-AECI-00247-2"),
    val alias: String = "征陸 智己",
    val born: String = "2058年6月27日生 54歳"
)
