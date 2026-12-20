package dev.dominator.hud

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import kotlin.math.roundToInt
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import dev.dominator.resources.*
import org.jetbrains.compose.resources.Font

private val white = Color(0xfff9f6f0)
private val teal = Color(0xff28d5de)
private val pink = Color(0xffff506b)
private val smoke = Color.Black.copy(.38f)

internal enum class Mode(val label: String, val threshold: String, val verdict: String) {
    Locked("SAFETY", "< 100", "Exempt"),
    Paralyzer("PARALYZER", "≥ 100", "Execution"),
    Eliminator("ELIMINATOR", "≥ 300", "Execution"),

    /** Only in [DominatorStyle.Flat]. */
    Decomposer("DECOMPOSER", "", "Eliminate Target")
}

// YouTube rhmh3tyEEfs, 36.507–40.274 s. The sample at 40.240 is the last HUD frame.
internal const val HUD_FRAMES = 113
internal const val HUD_FPS = 30
internal const val STEP_FRAMES = 66
// One turn of the default quick trigger list.
internal const val IDLE_FRAMES = STEP_FRAMES * 5

/**
 * Plays a scan that ends in a reading of [coefficientTenths], drawn in the given [style].
 * With [DominatorValues.threat], [DominatorStyle.Flat] shows that instead of a coefficient.
 * Changing [values] updates the HUD in place, while changing the coefficient or the threat plays the sequence again.
 */
@Composable
fun DominatorHud(coefficientTenths: Int, modifier: Modifier = Modifier, animate: Boolean = true,
                 values: DominatorValues = DominatorValues(), style: DominatorStyle = DominatorStyle.Flat) {
    val threat = values.threat.takeIf { style == DominatorStyle.Flat }
    val clock = remember(coefficientTenths, threat, animate) { Animatable(if (animate) 0f else IDLE_FRAMES.toFloat()) }
    val idle = STEP_FRAMES * values.triggers.size
    val opening = if (style == DominatorStyle.Flat) FLAT_FRAMES else HUD_FRAMES
    LaunchedEffect(clock, idle, opening) {
        if (!animate) return@LaunchedEffect
        // A list of another length needs a new loop, but the opening must not play again.
        if (clock.value < opening) clock.animateTo(
            opening.toFloat(), tween(((opening - clock.value) * 1000f / HUD_FPS).roundToInt(), easing = LinearEasing)
        ) else clock.snapTo(opening.toFloat())
        // Loop the side displays without restarting the verdict or safety release.
        clock.animateTo(
            (opening + idle).toFloat(),
            infiniteRepeatable(tween(idle * 1000 / HUD_FPS, easing = LinearEasing))
        )
    }
    HudFrame(coefficientTenths, modifier, values, style) { clock.value }
}

// The time is in frames of HUD_FPS. Read the clock in the draw phase so animation doesn't recompose text and fonts.
@Composable
internal fun HudFrame(coefficientTenths: Int, modifier: Modifier, values: DominatorValues = DominatorValues(),
                      style: DominatorStyle = DominatorStyle.Flat, time: () -> Float) {
    require(coefficientTenths in 0..9999)
    val threat = values.threat.takeIf { style == DominatorStyle.Flat }
    val value = threat ?: "${coefficientTenths / 10}.${coefficientTenths % 10}"
    val mode = when {
        threat != null -> Mode.Decomposer
        coefficientTenths < 1000 -> Mode.Locked
        coefficientTenths < 3000 -> Mode.Paralyzer
        else -> Mode.Eliminator
    }
    val italic = FontFamily(Font(Res.font.robotocondensed))
    val stencil = FontFamily(Font(Res.font.sairastencilone))
    val condensed = FontFamily(listOf(300, 400, 500, 600, 700).map {
        Font(Res.font.robotocondensed, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    })
    val measurer = rememberTextMeasurer(96)
    Canvas(modifier.fillMaxSize().clipToBounds().graphicsLayer {
        // The incoming shot dissolves over another camera angle.
        alpha = ((time().toInt() + 1) / 34f).coerceIn(0f, 1f)
    }.semantics {
        contentDescription = "${if (threat != null) "Threat status" else "Crime coefficient"} $value, ${mode.label}"
    }) {
        if (size.minDimension <= 0f) return@Canvas
        // The side displays follow the window's corners. They may come this close to the center before the picture shrinks.
        val half = maxOf(640f, 540 * size.width / size.height)
        val shift = Offset(half - 960, half * size.height / size.width - 540)
        translate(center.x, center.y) {
            scale(size.width / (2 * half), pivot = Offset.Zero) {
                translate(-960f, -540f) {
                    clipRect(-shift.x, -shift.y, 1920 + shift.x, 1080 + shift.y) {
                        val frame = time().toInt()
                        if (style == DominatorStyle.Flat) {
                            FlatHud(this, measurer, condensed, time(), mode, values).draw(value, shift)
                            return@clipRect
                        }
                        val hud = Hud(this, measurer, italic, stencil, frame, values)
                        hud.rails(shift)
                        translate(-shift.x, -shift.y) { hud.power() }
                        translate(-shift.x, 0f) { hud.sibyl() }
                        translate(shift.x, 0f) { hud.triggers() }
                        translate(shift.x, shift.y) { hud.identity() }
                        translate(-shift.x, shift.y) { hud.area() }
                        translate(shift.x, -shift.y) { hud.safety(mode) }
                        hud.reading(value, mode)
                    }
                }
            }
        }
    }
}

private val faint = white.copy(.09f)
private val muted = white.copy(.55f)
private val middle = Offset(960f, 540f)

private class Hud(
    scope: DrawScope,
    private val measurer: TextMeasurer,
    private val italic: FontFamily,
    private val stencil: FontFamily,
    private val frame: Int,
    private val values: DominatorValues
) : DrawScope by scope {
    private val tint = values.color ?: teal

    // Clip the complete glyph run so earlier letters stay fixed as new ones appear.
    private fun reveal(text: String, x: Int, y: Int, width: Int, height: Int, fraction: Float,
                       color: Color = white, face: FontFamily = italic, cursor: Boolean = false) {
        val end = x + width * fraction.coerceIn(0f, 1f)
        if (fraction > 0f) clipRect(x - 3f, y - height.toFloat(), end + 1f, y + height.toFloat()) {
            this@Hud.label(text, x, y, width, height, color, face)
        }
        if (cursor && fraction < 1f)
            drawRect(white, Offset(end, y - height * .45f), Size(height * .38f, height * .9f))
    }

    // Widths follow the projected lettering in the source rather than font advances.
    private fun label(s: String, x: Int, y: Int, w: Int, h: Int,
                      color: Color = white, face: FontFamily = italic) {
        if (s.isBlank()) return
        val layout = measurer.measure(s, TextStyle(
            fontFamily = face, fontSize = h.sp, fontWeight = FontWeight.Bold,
            shadow = Shadow(Color.Black.copy(.7f), Offset(2f, 2f), 3f)
        ), density = Density(1f))
        translate(x.toFloat(), y.toFloat()) {
            scale(w.toFloat() / layout.size.width, 1f, Offset.Zero) {
                drawText(layout, color, Offset(0f, -layout.size.height / 2f))
            }
        }
    }

    private fun measure(s: String, h: Int, face: FontFamily) =
        measurer.measure(s, TextStyle(fontFamily = face, fontSize = h.sp, fontWeight = FontWeight.Bold), density = Density(1f)).size.width

    /** The size of [s] in the proportions of [sample], which is [w] wide and [h] high, kept within [limit]. */
    private fun fit(s: String, sample: String, w: Int, h: Int, limit: Int, face: FontFamily = italic): Pair<Int, Int> {
        if (s == sample || s.isBlank()) return w to h
        val natural = w.toFloat() * measure(s, h, face) / measure(sample, h, face)
        val width = natural.coerceIn(1f, limit.toFloat())
        // Letters narrow by up to a quarter, then shrink.
        val height = h * (width / natural / .75f).coerceAtMost(1f)
        return width.roundToInt().coerceAtLeast(1) to height.roundToInt().coerceAtLeast(1)
    }

    /** A [label] in the proportions of [sample]. */
    private fun fitted(s: String, sample: String, x: Int, y: Int, w: Int, h: Int, limit: Int,
                       color: Color = white, face: FontFamily = italic) {
        val (width, height) = fit(s, sample, w, h, limit, face)
        label(s, x, y, width, height, color, face)
    }

    private fun polygon(color: Color, vararg points: Int, stroke: Float = 0f) {
        drawPath(Path().apply {
            moveTo(points[0].toFloat(), points[1].toFloat())
            for (i in 2 until points.size step 2) lineTo(points[i].toFloat(), points[i+1].toFloat())
            close()
        }, color, style = if (stroke == 0f) Fill else Stroke(stroke))
    }


    /** The large rings. Each quarter moves with its corner of the window, and straight rails join them in tall ones. */
    fun rails(shift: Offset) {
        for (x in listOf(-1f, 1f)) {
            for (y in listOf(-1f, 1f)) translate(x * shift.x, y * shift.y) {
                clipRect(if (x < 0) -960f else 960f, if (y < 0) -540f else 540f, if (x < 0) 960f else 2880f, if (y < 0) 540f else 1620f) { this@Hud.rings() }
            }
            if (shift.y > 0f) translate(x * shift.x, 0f) {
                for ((r, width) in listOf(853f to 12f, 730f to 2f))
                    drawLine(faint, middle + Offset(x * r, -shift.y), middle + Offset(x * r, shift.y), width)
                // Evenly spaced, like the ticks on the rings.
                val count = (shift.y * 2 / 37).roundToInt()
                for (i in 1 until count) {
                    val at = middle + Offset(0f, shift.y * (2f * i / count - 1))
                    drawLine(faint, at + Offset(685 * x, 0f), at + Offset(725 * x, 0f), 8f)
                }
            }
        }
    }

    private fun rings() {
        drawCircle(faint, 853f, middle, style = Stroke(12f))
        drawCircle(faint, 730f, middle, style = Stroke(2f))
        for (angle in -48..48 step 3) {
            rotate(angle.toFloat(), middle) {
                for (side in listOf(-1f, 1f)) {
                    drawLine(faint, middle + Offset(685*side, 0f), middle + Offset(725*side, 0f), 8f)
                }
            }
        }
    }

    fun power() {
        label("OFF", 145, 40, 43, 25, muted)
        label("ON", 98, 128, 30, 25, muted)
        drawCircle(muted, 5f, Offset(83f,128f))
        polygon(muted, 180,52,197,60,209,89,193,88,177,117,185,129,157,133,140,123,162,116,186,76)
        polygon(muted, 182,119,197,110,198,93,209,100,205,118,192,125)
        for (x in listOf(154f,164f)) {
            val p = Offset(x, 97f - (x-154)*1.6f)
            drawLine(muted, p, p + Offset(6f,-10f), 7f)
        }
    }

    fun sibyl() {
        for (side in listOf(1f,-1f)) scale(side,1f,Offset(96f,536f)) {
            this@Hud.polygon(Color(0xbb089acd), 54,527,63,512,81,503,88,514,79,521,86,527,86,568,71,565,59,556,54,546)
        }
        label("SIBYL", 64,580,63,12,teal.copy(.55f),stencil)
        label("SYSTEM", 64,593,63,11,teal.copy(.55f),stencil)
        label("SET",212,528,37,26, muted)
    }

    fun triggers() {
        polygon(muted,1920,451,1886,451,1831,491,1861,507,1861,589,1831,605,1886,645,1920,645,1889,605,1889,491)
        polygon(muted,1848,516,1821,516,1805,536,1805,566,1821,587,1848,587,1833,566,1833,536)
        polygon(muted,1779,558,1793,558,1807,582,1793,582)
        quickTrigger()
    }

    fun identity() {
        val officer = values.officer
        rotate(3f,Offset(1560f,830f)) {
            this@Hud.polygon(white.copy(.22f),1555,1020,1563,900,1578,885,1578,860,1602,835,1760,835,
                1782,857,1903,857,1903,1046,1704,1046,1688,1062,1593,1062,stroke=2f)
            for (y in listOf(858f,984f,1004f)) drawLine(faint,Offset(1584f,y),Offset(1885f,y),2f)
            this@Hud.fitted(officer.department,"CRIMINAL INVESTIGATION DEPARTMENT",1588,875,279,18,295,white.copy(.37f))
            this@Hud.fitted(officer.name,"SHINYA KOGAMI",1590,917,102,17,290,white.copy(.36f))
            this@Hud.fitted(officer.role,"ENFORCER",1734,946,145,38,149,this@Hud.tint.copy(.35f),this@Hud.stencil)
        }
    }

    // The clip shows one change at 38.55–39.08 s. Repeat that motion for each row.
    private fun quickTrigger() {
        val tick = (frame + 5) % STEP_FRAMES
        val selected = (frame + 5) / STEP_FRAMES
        val travel = when (tick) {
            0 -> .16f
            1 -> .36f
            2, 3 -> .58f
            4 -> .83f
            else -> 1f
        }
        val focusAlpha = when (tick) {
            62, 65, 6 -> .08f
            63, 64 -> .45f
            7, 8 -> 1f
            else -> .88f
        }
        // Signed distance from the large center row. The bottom row wraps behind the chevron.
        for (row in -3..2) {
            val text = values.triggers[(selected + row).mod(values.triggers.size)]
            val position = row + 1 - travel
            val distance = kotlin.math.abs(position)
            if (distance >= 3f) continue
            val focus = (1 - distance).coerceAtLeast(0f)
            val outer = (distance - 1).coerceIn(0f, 1f)
            val height = (32 + 50 * focus).roundToInt()
            val width = ((if (text.startsWith("QT")) 76 else (text.length * 16).coerceAtMost(160)) * (1 + 1.28f * focus)).roundToInt()
            val right = 1750 + 78 * outer
            val y = 546 - 30 * position.coerceIn(-1f, 1f) - 28 * position
            val opacity = (.58f + (focusAlpha - .58f) * focus) * (3 - distance).coerceIn(0f, 1f)
            label(text, right.roundToInt() - width, y.roundToInt(), width, height, white.copy(opacity), stencil)
        }
    }

    fun area() {
        drawCircle(smoke,245f,Offset(219f,923f))
        drawCircle(white.copy(.43f),267f,Offset(234f,919f),style=Stroke(4f))
        val dots = listOf(122 to 786,188 to 786,186 to 739,260 to 738,273 to 770,
            341 to 820,382 to 851,344 to 918,379 to 918,268 to 966,181 to 1077)
        for ((x,y) in dots) drawCircle(Color(0x77cf8059),if(y==786) 9f else 6f,Offset(x.toFloat(),y.toFloat()))
        val fill = ((frame + 11) % STEP_FRAMES) / STEP_FRAMES.toFloat()
        clipRect(151f, 985f, 151f + 220f * fill, 1018f) {
            drawRect(this@Hud.tint.copy(.28f), Offset(151f,985f), Size(220f,28f))
        }
        polygon(white.copy(.48f),174,982,150,982,150,1015,174,1015,174,1011,154,1011,154,986,174,986)
        val ink = white.copy(.74f)
        label("AREA",46,818,78,36,ink)
        label("level",47,861,68,36,ink)
        label(values.area.toString().padStart(2, '0'),40,918,88,86,ink)
        label("mode:",50,975,51,21,ink)
        fitted(values.areaCode,"00145A",50,998,65,21,95,ink)
    }

    fun safety(mode: Mode) {
        drawCircle(smoke,138f,Offset(1774f,124f))
        drawCircle(white.copy(.74f),157f,Offset(1761f,134f),style=Stroke(3f))
        drawCircle(white.copy(.16f),166f,Offset(1753f,132f),style=Stroke(2f))
        polygon(white.copy(.5f),1600,112,1722,97,1733,108,1728,192,1717,203,1606,203,1599,192,stroke=3f)
        val c = tint.copy(when (frame) {
            in 47..49 -> .18f
            in 50..55 -> .86f
            else -> .55f
        })
        polygon(c,1608,132,1686,115,1708,120,1717,136,1706,146,1715,181,1695,190,
            1700,177,1692,155,1672,166,1657,164,1649,180,1624,195,1610,160,stroke=3f)
        for (i in 0..5) {
            drawLine(c,Offset(1610f+i*2,140f+i*8),Offset(1656f+i*3,126f+i*7),2f)
            drawLine(c,Offset(1650f,130f+i*4),Offset(1711f,122f+i*4),2f)
        }
        drawCircle(c,12f,Offset(1666f,151f),style=Stroke(2f))
        label("SAFETY",1742,109,54,18)
        if (frame < 46 || mode == Mode.Locked) {
            label("LOCK",1740,134,66,33,tint,stencil)
            label("NONLETHAL PARALYZER",1606,217,239,23,tint,stencil)
            return
        }
        // A one-frame preview precedes the cursor wipe. YouTube repeats two frames.
        val step = when (frame) {
            46 -> 8
            47 -> 0
            48, 49 -> 1
            50 -> 2
            51 -> 3
            52 -> 4
            53, 54 -> 5
            55 -> 6
            else -> 8
        }
        reveal("RELEASE",1740,134,118,33,step / 7f,tint,stencil,true)
        if (frame != 46) reveal(mode.label,1606,217,96,23,
            if (frame == 56) .85f else step / 8f,tint,stencil,true)
        if (frame in 56..57) {
            val left = if (frame == 56) 1804f else 1740f
            drawRect(white.copy(.68f),Offset(left,118f),Size(1860f-left,31f))
        }
        if (frame in 58..60) {
            val left = if (frame == 60) 1606f else 1654f
            drawRect(white.copy(.75f),Offset(left,205f),Size(1702f-left,24f))
        }
    }

    fun reading(value: String, mode: Mode) {
        val locked = mode == Mode.Locked
        val accent = values.accent ?: if (locked) tint else pink
        val threshold = values.threshold ?: mode.threshold
        val verdict = values.verdict ?: mode.verdict
        val target = Offset(956f,545f)
        val strength = when (frame) {
            in 0..25 -> 0f
            in 26..31 -> .2f
            else -> 1f
        }
        for ((width, alpha) in listOf(12f to .18f, 7f to .42f, 3f to .95f)) {
            drawRect(accent.copy(alpha*strength),target-Offset(18f,18f),Size(36f,36f),style=Stroke(width))
        }
        drawRect(accent.copy(.55f*strength),target-Offset(8f,8f),Size(16f,16f))
        val pivot = Offset(1128f,450f)
        drawCircle(smoke,102f,pivot)
        drawCircle(white.copy(.7f),102f,pivot,style=Stroke(3f))
        drawCircle(white.copy(.1f),99f,pivot,style=Stroke(9f))
        val mask = Path().apply { addOval(androidx.compose.ui.geometry.Rect(pivot, 101f)) }
        clipPath(mask) {
            for (i in 0..3) {
                val p = Offset(1054f,417f) + Offset(29f,41f) * i.toFloat()
                rotate(-35f,p) {
                    drawRect(accent.copy(.42f),p-Offset(17f,12f),Size(34f,24f))
                }
            }
        }
        drawRect(smoke,Offset(1118f,401f),Size(150f,17f))
        drawRect(smoke,Offset(1118f,466f),Size(123f,16f))
        label("CRIME COEFFICIENT:",1123,409,126,16)
        label("TARGET:",1123,473,50,14)
        if (frame < 22) {
            val (width, height) = fit(threshold,mode.threshold,110,44,170)
            reveal(threshold,1124,440,width,height,(frame - 13)/4f)
            if (frame in 18..19 && threshold.isNotBlank())
                drawRect(tint.copy(.62f),Offset(1120f,420f),Size(width+3f,41f))
            return
        }
        if (frame < 25) return
        val digits = when (frame) {
            25 -> .19f
            26 -> .215f
            27 -> .445f
            28, 29 -> .68f
            30 -> .81f
            else -> 1f
        }
        reveal(value,1124,440,119,46,digits)
        val (thresholdWidth, thresholdHeight) = fit(threshold,mode.threshold,61,27,120)
        val (verdictWidth, verdictHeight) = fit(verdict,mode.verdict,98,26,240)
        reveal(threshold,1246,446,thresholdWidth,thresholdHeight,(frame-29)/2f)
        reveal(verdict,1120,494,verdictWidth,verdictHeight,(frame-34)/5f)
        val flash = tint.copy(.56f)
        when (frame) {
            32 -> drawRect(flash,Offset(1118f,419f),Size(126f,44f))
            33, 34 -> if (threshold.isNotBlank()) drawRect(flash,Offset(1244f,432f),Size(thresholdWidth+5f,27f))
            in 40..44 -> if (verdict.isNotBlank())
                drawRect(flash.copy(.58f - (frame-40)*.1f),Offset(1119f,482f),Size(verdictWidth+29f,26f))
        }
    }
}
