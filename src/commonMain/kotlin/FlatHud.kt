package dev.dominator.hud

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private val cyan = Color(0xff00ffff)
private val coral = Color(0xffff6060)
private val ink = Color.White.copy(.7f)
private val middle = Offset(960f, 540f)
private val dial = Offset(1092f, 352.5f)

// When the gauge opens and when all is still. In frames of HUD_FPS.
internal const val GAUGE_FRAME = 83
internal const val FLAT_FRAMES = 160

// When the sight locks on, once the HUD has faded in, and when the analysis starts. In ticks before the gauge opens.
internal const val LOCK = -89
internal const val ANALYSE = -51

// When the target's card and the one over it open. In ticks after the gauge opens.
internal const val CARD = 77
internal const val RECORD = 107

// The bundled Roboto Condensed is its italic cut, whose stems lean by 10 degrees. This shears it upright.
private const val LEAN = .177f
private const val HALO = 20
private val upright = Matrix().apply { values[Matrix.SkewX] = LEAN }

// Lays the identity card, drawn flat, into the corner. Fitted to eight of its points in the video.
private val corner = Matrix().apply {
    values[Matrix.ScaleX] = .366276f
    values[Matrix.SkewX] = -.226907f
    values[Matrix.TranslateX] = 1149.12f
    values[Matrix.SkewY] = -.121371f
    values[Matrix.ScaleY] = .381585f
    values[Matrix.TranslateY] = 668.958f
    values[Matrix.Perspective0] = -.0000892f
    values[Matrix.Perspective1] = -.00013854f
}

// The same card beside the reading. Fitted to 38 of its points.
private val front = Matrix().apply {
    values[Matrix.ScaleX] = .3494932f
    values[Matrix.SkewX] = -.1374837f
    values[Matrix.TranslateX] = 926.8238f
    values[Matrix.SkewY] = -.1078299f
    values[Matrix.ScaleY] = .4694293f
    values[Matrix.TranslateY] = 413.1001f
    values[Matrix.Perspective0] = -.0001227267f
    values[Matrix.Perspective1] = -.00009578121f
}

// Grain of the bar on the target's record.
private val grain = kotlin.random.Random(1).let { r -> List(700) { Offset(502 + 392 * r.nextFloat(), 426 + 23 * r.nextFloat()) } }

/** Splits a limit such as "≥ 300" into the word the gauge prints for its sign and the rest. */
internal fun limitParts(limit: String): Pair<String, String> {
    val text = limit.trim()
    val word = when (text.firstOrNull()) {
        '≥', '>' -> "OVER"
        '≤', '<' -> "UNDER"
        else -> return "" to text
    }
    return word to text.drop(1).removePrefix("=").trim()
}

/** [DominatorStyle.Flat], after hoge's recreation. Coordinates are those of its 1920 × 1080 picture. */
internal class FlatHud(
    scope: DrawScope,
    private val measurer: TextMeasurer,
    private val condensed: FontFamily,
    private val scan: HudScan,
    private val now: Int
) : DrawScope by scope {
    private val mode = scan.mode
    private val values = scan.values
    private val tint = values.color ?: cyan

    // The scan and the gauge follow the video frame by frame, at its 60 a second. The gauge opens at 0.
    private val tick = tick(scan)

    private fun tick(scan: HudScan) = floor((scan.time(now, DominatorStyle.Flat) - GAUGE_FRAME) * 2).toInt()

    fun draw(shift: Offset) {
        ring(shift)
        translate(-shift.x, -shift.y) { this@FlatHud.power() }
        translate(-shift.x, 0f) { this@FlatHud.sibyl() }
        translate(shift.x, 0f) { this@FlatHud.triggers() }
        translate(shift.x, shift.y) { this@FlatHud.identity() }
        translate(-shift.x, shift.y) { this@FlatHud.area() }
        translate(shift.x, -shift.y) { this@FlatHud.safety() }
        sight()
        analysis()
        gauge(scan.reading)
        values.target?.let { target(it, shift) }
        if (mode == Mode.Decomposer) glow(shift)
    }

    private fun measure(s: String, weight: Int, face: FontFamily = condensed) = measurer.measure(
        s, TextStyle(fontFamily = face, fontSize = 40.sp, fontWeight = FontWeight(weight)), density = Density(1f)
    )

    /**
     * Draws [s] with capitals [cap] high around [y], as wide as it is in proportion to [sample], which spans [width].
     * Beyond [limit] its letters narrow by up to a quarter, then shrink. Only the first [letters] are drawn, or the share [shown]
     * of the width. Returns the full width.
     */
    private fun text(s: String, sample: String, x: Float, y: Float, cap: Float, width: Float, limit: Float = width, color: Color = Color.White,
                     weight: Int = 500, italic: Boolean = false, right: Boolean = false, shown: Float = 1f, letters: Int = s.length,
                     face: FontFamily = condensed): Float {
        if (s.isBlank()) return 0f
        val layout = measure(s, weight, face)
        val natural = width * layout.size.width / measure(sample, weight, face).size.width
        val span = min(natural, limit)
        val height = cap * min(1f, span / natural / .75f)
        if (shown <= 0f || letters <= 0) return span
        val written = if (letters < s.length) measure(s.take(letters), weight, face) else layout
        // Italics lean as far as the video's, however wide they are.
        val skew = if (italic) Matrix().apply { values[Matrix.SkewX] = LEAN - .32f * height / 28.4f * layout.size.width / span }
            else if (face == condensed) upright else Matrix()
        translate(if (right) x - span else x, y + height / 2) {
            // At a font size of 40, capitals are 28.4 high.
            scale(span / layout.size.width, height / 28.4f, Offset.Zero) {
                clipRect(-8f, -60f, if (shown >= 1f) layout.size.width + 40f else layout.size.width * shown, 24f) {
                    withTransform({ transform(skew) }) { drawText(written, color, Offset(0f, -written.firstBaseline)) }
                }
            }
        }
        return span
    }

    private fun path(vararg xy: Float, close: Boolean = true) = Path().apply {
        moveTo(xy[0], xy[1])
        for (i in 2 until xy.size step 2) lineTo(xy[i], xy[i + 1])
        if (close) close()
    }

    private fun shape(color: Color, vararg xy: Float) = drawPath(path(*xy), color)

    private fun line(color: Color, width: Float, vararg xy: Float) = drawPath(path(*xy, close = false), color, style = Stroke(width))

    private fun box(color: Color, left: Float, top: Float, right: Float, bottom: Float) =
        drawRect(color, Offset(left, top), Size(right - left, bottom - top))

    /** Each quarter moves with its corner of the window, and straight rows of ticks join them in tall ones. */
    private fun ring(shift: Offset) {
        val ticks = Color.White.copy(.4f)
        for (x in listOf(-1f, 1f)) {
            for (y in listOf(-1f, 1f)) translate(x * shift.x, y * shift.y) {
                clipRect(if (x < 0) -960f else 960f, if (y < 0) -540f else 540f, if (x < 0) 960f else 2880f, if (y < 0) 540f else 1620f) {
                    for (i in 0..13) {
                        val angle = (1.8f + 3.6f * i) * PI.toFloat() / 180
                        val out = Offset(x * cos(angle), y * sin(angle))
                        drawLine(ticks, middle + out * 687f, middle + out * 714f, 7f)
                    }
                    // The band breaks off at a different height in each corner and runs out of the picture. The lower left has none.
                    val end = if (y < 0) (if (x < 0) 11.3f else 7.3f) else if (x > 0) 28.5f else return@clipRect
                    this@FlatHud.band(x, y, end)
                }
            }
            if (shift.y > 0f) {
                val count = (shift.y * 2 / 44).roundToInt()
                for (i in 0 until count) {
                    val at = middle + Offset(x * shift.x, shift.y * ((2 * i + 1f) / count - 1))
                    drawLine(ticks, at + Offset(x * 687, 0f), at + Offset(x * 714, 0f), 7f)
                }
            }
        }
    }

    private fun band(x: Float, y: Float, end: Float) {
        fun angle(a: Float) = if (x > 0) y * a else 180 - y * a
        val r = 805.5f
        val tip = end * PI.toFloat() / 180
        val at = middle + Offset(x * r * cos(tip), y * r * sin(tip))
        drawPath(Path().apply {
            arcTo(Rect(middle, r), angle(48f), angle(end) - angle(48f), true)
            lineTo(at.x + x * 1200, at.y + y * 248)
        }, Color.White.copy(.2f), style = Stroke(19f))
    }

    private fun power() {
        text("OFF", "OFF", 105f, 47.5f, 19f, 38f, color = ink, weight = 400, italic = true)
        text("ON", "ON", 65f, 149.5f, 19f, 27f, color = ink, weight = 400, italic = true)
        drawCircle(ink, 5f, Offset(42f, 149f))
        shape(ink, 161f,43f, 195f,96f, 193f,101f, 179f,101f, 159f,139f, 165f,150f, 163f,155f, 99f,157f, 110f,137f, 141f,133f, 164f,90f, 150f,62f)
        shape(ink, 183f,106f, 195f,112f, 201f,122f, 190f,145f, 174f,145f, 164f,140f, 179f,138f, 190f,117f)
    }

    private fun sibyl() {
        val color = cyan.copy(.5f)
        for (side in listOf(1f, -1f)) scale(side, 1f, Offset(116.8f, 540f)) {
            drawPath(Path().apply {
                moveTo(104f, 572f)
                quadraticTo(104f, 576f, 99f, 576f)
                cubicTo(80f, 573f, 67f, 558f, 67f, 540f)
                cubicTo(67f, 522f, 80f, 507f, 99f, 504f)
                quadraticTo(104f, 504f, 104f, 509f)
                cubicTo(104f, 517f, 94f, 517f, 94f, 523f)
                cubicTo(94f, 528f, 104f, 528f, 104f, 536f)
                close()
            }, color)
        }
        text("SIBYL", "SIBYL", 76f, 598.5f, 15f, 81f, color = color)
        for ((i, letter) in "SYSTEM".withIndex()) text("$letter", "S", 78f + i * 13f, 616.5f, 11f, 8f, color = color, weight = 400)
    }

    /**
     * The trigger list's position during [scan]. It stays where the last scan left it until the safety comes off, then moves to
     * the mode's own entry: the first while locked, the third for a Decomposer, the second otherwise.
     */
    private fun row(scan: HudScan): Float {
        val (row, start) = when (scan.mode) {
            Mode.Locked -> 0f to 113
            Mode.Paralyzer -> 1f to 137
            Mode.Eliminator -> 1f to 64
            Mode.Decomposer -> 2f to 38
        }
        if (scan.settled) return row
        val from = scan.last?.let(::row) ?: 0f
        fun step(start: Int) = ((tick(scan) - start) / 7f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
        // Two entries take two steps.
        val moved = if (abs(row - from) > 1.01f) (step(start) + step(start + 16)) / 2 else step(start)
        return from + (row - from) * moved
    }

    private fun triggers() {
        val color = Color.White.copy(.8f)
        shape(color, 1808f,466f, 1920f,401f, 1920f,459f, 1874f,486f, 1874f,594f, 1920f,621f, 1920f,679f, 1808f,613f, 1808f,601f, 1833f,588f, 1833f,487f, 1808f,474f)
        shape(color, 1791f,496f, 1825f,496f, 1795f,514f, 1795f,564f, 1825f,582f, 1791f,582f, 1768f,569f, 1768f,512f)
        shape(color, 1728f,587f, 1774f,587f, 1802f,603f, 1757f,603f)
        val turn = row(scan)
        // From above to below: right edge, center and height of each row, with one more out of sight at either end.
        val rows = listOf(
            Offset(1838f, 398f) to 20f, Offset(1790f, 437f) to 27f, Offset(1742f, 485f) to 35f, Offset(1712f, 551f) to 63f,
            Offset(1737f, 627f) to 35f, Offset(1792f, 679f) to 28f, Offset(1842f, 718f) to 20f
        )
        for (entry in -2..4) {
            val place = 3 - entry + turn
            val i = place.toInt()
            if (i !in 0..5) continue
            val share = place - i
            val (from, small) = rows[i]
            val (to, large) = rows[i + 1]
            val at = from + (to - from) * share
            val cap = small + (large - small) * share
            val opacity = .8f * (3 - abs(place - 3)).coerceIn(0f, 1f)
            text(values.triggers[entry.mod(values.triggers.size)], "QT-02", at.x, at.y, cap, cap * 3.06f, cap * 5.4f, Color.White.copy(opacity), right = true)
        }
    }

    private fun identity() {
        card(values.officer, corner, Color.White.copy(.44f), tint.copy(.52f), 1f, Int.MAX_VALUE / 8)
        rotate(-3.5f, Offset(1765f, 1010f)) { with(this@FlatHud) { barcode(values.officer.barcode, .2f) } }
    }

    /** An identity card laid out by [place], as it is [since] ticks after it opened. The crest is [strength] times as strong as in the corner. */
    private fun card(officer: DominatorOfficer, place: Matrix, white: Color, color: Color, strength: Float, since: Int) {
        fun letters(s: String, start: Int, pace: Float) = if (since < start) 0 else ((since - start) * pace + 1).coerceAtMost(s.length.toFloat()).toInt()
        val black = Color.Black.copy(.9f)
        withTransform({ transform(place) }) {
            with(this@FlatHud) {
                crest(Offset(737f, 590f), strength)
                line(if (strength > 1) white.copy(.6f) else white, 3f, 609f,393f, 609f,540f, 576f,559f, 576f,702f, 611f,735f, 886f,735f, 930f,693f, 1294f,693f, 1342f,665f, 1342f,554f, 1320f,539f,
                    1320f,455f, 1342f,440f, 1342f,385f, 1062f,385f, 1016f,345f, 661f,345f, 609f,393f, 609f,400f)
                shape(white, 548f,325f, 558f,311f, 785f,311f, 801f,333f, 1016f,333f, 1016f,337f, 553f,337f)
                text("TS NO:${officer.serial}", "TS NO:001568-003", 563f, 324f, 17f, 188f, 215f, black)
                shape(white, 666f,350f, 680f,350f, 644f,386f, 630f,386f)
                box(white, 648f, 384f, 1055f, 388f)
                text("ID-CTRL ${officer.control}", "ID-CTRL 0457", 684f, 369f, 20f, 179f, 320f, white)
                shape(white, 1325f,458f, 1345f,445f, 1374f,445f, 1352f,458f)
                if (since >= 13) box(white, 621f, 410f, 642f, 431f)
                text(officer.department, "CRIMINAL INVESTIGATION DEPARTMENT", 650f, 420.5f, 21f, 450f, 650f, white, 300, letters = letters(officer.department, 13, 5.4f))
                if (since >= 15) tag("NAME", 631f, 471f, 747f, 55f, white)
                text(officer.name, "SHINYA KOGAMI", 650f, 518f, 27f, 247f, 340f, white, letters = letters(officer.name, 15, 1.9f))
                if (since >= 17) tag("ID", 631f, 544f, 747f, 17f, white)
                text(officer.id, "00475-AEDF-52510-2", 650f, 595.5f, 27f, 332f, 345f, white, letters = letters(officer.id, 17, 1.75f))
                if (since >= 21) tag("POSITION", 1007f, 513f, 1126f, 86f, white)
                text(officer.role, "ENFORCER", 1009f, 568f, 38f, 290f, 305f, color, letters = letters(officer.role, 23, 1.15f))
                if (since < 26) return@with
                drawRect(white, Offset(633f, 632f), Size(657f, 34f), style = Stroke(2.5f))
                line(white, 2.5f, 618f,627f, 632f,627f, 632f,615f)
                line(white, 2.5f, 618f,672f, 632f,672f, 632f,684f)
                line(white, 2.5f, 1306f,627f, 1292f,627f, 1292f,615f)
                line(white, 2.5f, 1306f,672f, 1292f,672f, 1292f,684f)
                box(Color(0xff00c0ff).copy((.5f * strength).coerceAtMost(.95f)), 637f, 673f, 726f, 692f)
                text("HD smp", "HD smp", 638f, 683f, 13f, 61f, color = black)
            }
        }
    }

    /** Who the sight is on: their identity card and, over it, their record. */
    private fun target(target: DominatorTarget, shift: Offset) {
        val since = tick - CARD
        if (since < 0) return
        val later = tick - RECORD
        val role = tint.copy(.95f)
        // Both grow from their upper left, ever slower.
        fun grown(ticks: Int, rest: Float, pace: Float) = if (ticks > 12) 1f else 1 - rest * pace.pow(ticks)
        // Where the window is narrow, they shrink toward its edge to stay clear of the sight.
        val aside = min(shift.x, 0f)
        translate(aside, 0f) {
            scale(1 + aside / 960, Offset(1895f, 800f)) {
                scale(grown(since, .69f, .68f), Offset(1161f, 424f)) {
                    withTransform({ transform(front) }) {
                        with(this@FlatHud) {
                            shape(Color.Black.copy(.55f), 609f,393f, 609f,540f, 576f,559f, 576f,702f, 611f,735f, 886f,735f, 930f,693f, 1294f,693f, 1342f,665f, 1342f,554f,
                                1320f,539f, 1320f,455f, 1342f,440f, 1342f,385f, 1062f,385f, 1016f,345f, 661f,345f)
                        }
                    }
                    this@FlatHud.card(target.officer, front, Color.White.copy(.95f), role, 2.5f, since)
                }
                if (later >= 5) translate(-208f, -221f) { rotate(-1f, Offset(1765f, 1010f)) { with(this@FlatHud) { barcode(target.officer.barcode, .3f) } } }
                if (later >= 0) scale(grown(later, .534f, .54f), Offset(1479f, 700f)) { this@FlatHud.record(target) }
            }
        }
    }

    /** Drawn 2.44 times as large as it appears. */
    private fun record(target: DominatorTarget) {
        val color = tint.copy(.9f)
        val white = Color.White.copy(.95f)
        translate(1410f, 680f) {
            scale(1 / 2.441f, Offset.Zero) {
                with(this@FlatHud) {
                    val edge = path(90f,128f, 90f,322f, 48f,350f, 48f,549f, 95f,597f, 478f,599f, 540f,538f, 1097f,540f, 1169f,488f, 1155f,327f, 1117f,305f,
                        1108f,182f, 1141f,159f, 1135f,80f, 710f,96f, 642f,42f, 155f,62f)
                    drawPath(edge, Color(0xff0c0c0c).copy(.7f))
                    drawPath(edge, color.copy(.75f), style = Stroke(3f))
                    shape(color, 163f,68f, 180f,68f, 133f,116f, 116f,116f)
                    line(color, 5f, 140f,116f, 700f,96f)
                    val control = "ID-CTRL ${target.officer.control}"
                    rotate(-1.8f, Offset(187f, 91f)) { with(this@FlatHud) { text(control, "ID-CTRL 0457", 187f, 91f, 28f, 241f, 420f, color) } }
                    // The portrait's frame. The recreation leaves it empty, too.
                    drawPath(path(118f,140f, 433f,128f, 446f,578f, 119f,575f), color, style = Stroke(4.5f))
                    rotate(90f, Offset(71f, 350f)) { with(this@FlatHud) { text("IDENTIFICATION", "IDENTIFICATION", 71f, 350f, 14f, 171f, color = color) } }
                    drawPath(path(488f,161f, 1070f,143f, 1076f,224f, 491f,238f), white, style = Stroke(4.5f))
                    rotate(-1f, Offset(500f, 201f)) {
                        with(this@FlatHud) { text("ID:${target.officer.id}", "ID:00475-AECI-00247-2", 500f, 201f, 37f, 562f, color = white) }
                    }
                    // Names and dates may need letters that the bundled font lacks, so these lines use the system's.
                    text(target.alias, "征陸 智己", 493f, 327f, 50f, 312f, 600f, white, 300, face = FontFamily.Default)
                    text(target.born, "2058年6月27日生 54歳", 497f, 388f, 30f, 450f, 600f, Color.White.copy(.75f), 300, face = FontFamily.Default)
                    box(tint.copy(.6f), 501f, 425f, 895f, 450f)
                    drawPoints(grain, PointMode.Points, Color.White.copy(.35f), 4f)
                }
            }
        }
    }

    /** A Decomposer's red light: an arc across each corner, joined along the sides. */
    private fun glow(shift: Offset) {
        val strength = ((tick - 62) / 14f).coerceIn(0f, 1f)
        if (strength == 0f) return
        val red = Color(1f, .106f, .106f)
        // Fade it as a whole: each stroke alone is too faint for that.
        val canvas = drawContext.canvas
        val fading = strength < 1f
        if (fading) canvas.saveLayer(Rect(-shift.x, -shift.y, 1920 + shift.x, 1080 + shift.y), Paint().apply {
            alpha = strength
            blendMode = BlendMode.Plus
        })
        for (side in listOf(1f, -1f)) scale(side, 1f, middle) {
            val arcs = Path().apply {
                val upper = Offset(-202f, -315f) - shift
                arcTo(Rect(upper, 761f), 20f, 54.7f, true)
                arcTo(Rect(Offset(upper.x, 1080 - upper.y), 761f), -74.7f, 54.7f, false)
            }
            fun light(alpha: Float, width: Float) =
                drawPath(arcs, red.copy(alpha), style = Stroke(width, join = StrokeJoin.Round), blendMode = BlendMode.Plus)
            light(.24f, 32f)
            // The halo is the sum of ever wider strokes, dense where it falls off fastest.
            for (i in 0..<HALO) {
                val x = (i + .5f) / HALO
                light(.24f / HALO, 32 + 220 * (.5f - sin(asin(1 - 2 * x) / 3)))
            }
        }
        if (fading) canvas.restore()
    }

    private fun tag(s: String, left: Float, top: Float, right: Float, width: Float, color: Color) {
        box(color, left, top, right, top + 24)
        text(s, s, left + 2, top + 12.5f, 16f, width, color = Color.Black.copy(.9f))
    }

    /** The bureau's seal behind the card: a winged staff with two snakes. */
    private fun crest(at: Offset, strength: Float) {
        val teal = cyan.copy(.14f * strength)
        val dark = Color.Black.copy(.75f)
        drawCircle(teal, 90f, at)
        drawCircle(teal.copy(.1f), 103f, at, style = Stroke(18f))
        drawCircle(teal.copy(.18f), 112f, at, style = Stroke(2f))
        translate(at.x, at.y) {
            with(this@FlatHud) {
                shape(dark, -12f,-32f, 12f,-32f, 5f,86f, -5f,86f)
                for (side in listOf(-1f, 1f)) {
                    for (y in listOf(-41f, -33f)) box(dark, min(side * 14, side * 76), y, maxOf(side * 14, side * 76), y + 5)
                    drawArc(dark, 0f, 180f, true, Offset(if (side < 0) -74f else 30f, -42f), Size(44f, 34f))
                    drawOval(dark, Offset(if (side < 0) -44f else 14f, -10f), Size(30f, 17f))
                }
                for ((y, r) in listOf(21f to 30f, 52f to 20f))
                    drawOval(dark, Offset(-r, y - r * .62f), Size(2 * r, r * 1.24f), style = Stroke(10f))
                drawCircle(dark, 14f, Offset(0f, -38f), style = Stroke(5f))
            }
        }
    }

    private fun barcode(code: String, strength: Float) {
        val color = Color.White.copy(strength)
        for (x in listOf(1694f, 1698f, 1832f, 1836f)) box(color, x, 985f, x + 1.5f, 1038f)
        // Every character takes four bars, as wide as its code's bits say.
        var x = 1702f
        val widths = code.flatMap { c -> List(4) { if (c.code shr it and 1 == 1) 2.6f else 1.2f } }
        val unit = 126f / widths.sum().coerceAtLeast(1f)
        for ((i, w) in widths.withIndex()) {
            if (i % 2 == 0) box(color, x, 985f, x + w * unit, 1026f)
            x += w * unit
        }
        text(code, "0045-3531-5942-6226-4011", 1701f, 1034f, 9f, 130f, color = color, weight = 300)
    }

    private fun area() {
        drawCircle(ink, 222f, Offset(226f, 922f), style = Stroke(2.5f))
        val dots = tint.copy(.7f)
        for ((x, y, r) in listOf(
            Triple(170f, 795f, 21f), Triple(317f, 812f, 21f), Triple(354f, 916f, 23f), Triple(261f, 983f, 21f),
            Triple(209f, 797f, 7f), Triple(273f, 758f, 7f), Triple(391f, 832f, 7f), Triple(391f, 929f, 7f), Triple(248f, 884f, 7f),
            Triple(171f, 739f, 3f), Triple(258f, 732f, 3f), Triple(99f, 793f, 3f)
        )) drawCircle(dots, r, Offset(x, y))
        text("AREA", "AREA", 31f, 855.5f, 22f, 75f, color = ink)
        text("level", "level", 31f, 884f, 21f, 57f, color = ink, weight = 400)
        text(values.area.toString().padStart(2, '0'), "02", 27f, 940.5f, 70f, 100f, color = ink)
        text("mode:", "mode:", 31f, 987f, 14f, 45f, color = ink, weight = 400)
        text(values.areaCode, "00145A", 31f, 1010f, 14f, 55f, 95f, ink, 400)
        box(tint.copy(.35f), 136f, 1022f, 136 + 352f * meter(now / HUD_TICKS.toFloat()), 1046f)
        line(ink, 3f, 145f,1015f, 131f,1015f, 131f,1053f, 145f,1053f)
        line(ink, 3f, 479f,1015f, 493f,1015f, 493f,1053f, 479f,1053f)
    }

    private fun safety() {
        val edge = Color.White.copy(.65f)
        shape(Color.White.copy(.145f), 1525f,60f, 1650f,60f, 1675f,93f, 1675f,158f, 1650f,190f, 1546f,188f, 1525f,162f)
        line(edge, 3f, 1562f,60f, 1525f,60f, 1525f,162f, 1546f,188f, 1562f,189f)
        line(edge, 3f, 1637f,60f, 1650f,60f, 1675f,93f, 1675f,158f, 1650f,190f, 1637f,190f)
        drawCircle(ink, 170f, Offset(1762f, 126f), style = Stroke(3f))
        text("SAFETY", "SAFETY", 1682f, 100f, 18f, 58f, color = Color.White.copy(.63f), weight = 400)
        val color = tint.copy(.82f)
        val since = released()
        if (since < 0) text("LOCK", "LOCK", 1682f, 134.5f, 38f, 85f, color = color)
        else rewritten("RELEASE", 1682f, 134.5f, 38f, 147f, since, 33, color)
        rotate(1f, Offset(1531f, 224f)) {
            with(this@FlatHud) {
                if (since < 0 || mode == Mode.Paralyzer) text("NON-LETHAL PARALYZER", "NON-LETHAL PARALYZER", 1531f, 224f, 24f, 251f, color = color)
                else rewritten(mode.label, 1531f, 224f, 24f, if (mode == Mode.Decomposer) 138f else 117f, since, 54, color)
            }
        }
    }

    /** How many ticks ago the safety began to come off, or a negative number while it is on. */
    private fun released() = when (mode) {
        Mode.Locked -> -1
        Mode.Paralyzer -> tick - 113
        // The panel is already halfway through when it changes.
        Mode.Eliminator -> if (tick < 74) -1 else tick - 53
        Mode.Decomposer -> tick - 39
    }

    /** Writes [s] behind a cursor, a letter every six ticks, until the whole word lights up at [done] for another six. */
    private fun rewritten(s: String, x: Float, y: Float, cap: Float, width: Float, since: Int, done: Int, color: Color) {
        val white = Color.White.copy(.82f)
        val lit = since in done until done + 6
        if (lit) box(white, x - 3, y - cap / 2 - 3, x + width + 4, y + cap / 2 + 3)
        val share = if (since >= done) 1f else ((since + 3) / 6) / s.length.toFloat()
        text(s, s, x, y, cap, width, color = if (lit) color.copy(1f) else color, shown = share)
        if (since < done) box(white, x + width * share, y - cap / 2, x + width * share + cap * .42f, y + cap / 2)
    }

    private fun sight() {
        val own = values.accent ?: coral
        // It vanishes for a tick, then closes in on the target from beyond the window, flashes white and cools down.
        val color = when {
            tick < LOCK -> tint.copy(.6f)
            tick == LOCK -> return
            tick <= LOCK + 12 -> lerp(own, Color.White, listOf(0f, 0f, 0f, 0f, 0f, 0f, .2f, .28f, .4f, .6f, .85f, 1f)[tick - LOCK - 1])
                .copy(((tick - LOCK) * .12f).coerceAtMost(1f))
            else -> lerp(Color.White, own, ((tick - LOCK - 13) / 12f).coerceAtMost(1f))
        }
        val searching = tick < ANALYSE - 1
        scale(sightScale(tick), middle) {
            drawRect(color, middle - Offset(17.5f, 17.5f), Size(35f, 35f), style = Stroke(5f))
            if (searching) for (d in listOf(Offset(100f, 0f), Offset(-100f, 0f), Offset(0f, 100f), Offset(0f, -100f)))
                drawRect(color, middle + d - Offset(7.5f, 7.5f), Size(15f, 15f))
        }
    }

    /** The bar that fills beside the sight until the gauge opens. Its panel swings open and shut. */
    private fun analysis() {
        if (tick !in ANALYSE..4) return
        // Where the panel's sides are while it turns.
        val (left, right) = when (tick) {
            ANALYSE -> 1093f to 1239f
            ANALYSE + 1 -> 1052f to 1275f
            0 -> 1109f to 1221f
            1 -> 1143f to 1180f
            2 -> 1154f to 1166f
            3, 4 -> 1160f to 1162f
            else -> 1042f to 1277f
        }
        val white = Color.White.copy(if (tick < 3) .95f else .4f)
        translate(left, 0f) {
            scale((right - left) / 235f, 1f, Offset.Zero) {
                with(this@FlatHud) {
                    text("Analyse", "Analyse", 1f, 492.5f, 17f, 70f, color = white, weight = 400)
                    line(white, 2f, 17f,507f, 0f,507f, 0f,533f, 17f,533f)
                    line(white, 2f, 218f,507f, 235f,507f, 235f,533f, 218f,533f)
                    // Paler than the rest: in plain RGB, as lerp would mix it differently.
                    fun pale(part: Float) = .3f + .52f * part
                    val color = if (tick >= -4) Color.White else Color(pale(tint.red), pale(tint.green), pale(tint.blue))
                    if (tick < -1) box(color, 7f, 515f, 7 + 221 * analysed(tick), 525f)
                }
            }
        }
    }

    private fun gauge(reading: String) {
        val decomposer = mode == Mode.Decomposer
        if (tick < if (decomposer) 1 else 0) return
        // A Decomposer's ring grows from beside the sight. The others are there at once.
        val size = if (decomposer) listOf(.04f, .2f, .395f, .605f, .8f, .945f).getOrElse(tick - 1) { 1f } else 1f
        fun arc(start: Float, sweep: Float) = scale(size, Offset(1003f, 481f)) {
            drawArc(Color.White.copy(.9f), start, sweep, false, dial - Offset(124f, 124f), Size(248f, 248f), style = Stroke(3f))
        }
        // The ring opens on either side of the smaller arc that faces the limit, the upper gap first.
        when {
            tick < 9 -> arc(0f, 360f)
            tick < 11 -> arc(-22f, 350f)
            else -> { arc(23f, 305f); arc(-22f, 34.5f) }
        }
        bars()
        val flash = tint.copy(.78f)
        val label = Color.White.copy(.95f)
        if (decomposer && tick >= 66) {
            if (tick >= 73) text("THREAT STATUS", "THREAT STATUS", 1049f, 299f, 14f, 91.5f, color = label, weight = 300, italic = true)
        } else if (tick >= 11) text("CRIME COEFFICIENT", "CRIME COEFFICIENT", 1048f, 299f, 14f, 114f, color = label, weight = 300, italic = true)
        if (tick >= 14) text("TARGET", "TARGET", 1049f, 389.5f, 13f, 41f, color = label, weight = 300, italic = true)

        if (decomposer) {
            threat(reading, flash)
            return
        }

        val (word, limit) = limitParts(values.threshold ?: mode.threshold)
        // The limit is announced inside the ring, then slips away to the left.
        if (tick in 42..64 && limit.isNotEmpty()) {
            if (tick in 59..60) box(flash, 1043f, 311f, 1226f, 372f)
            val away = when (tick) { 63 -> 78f; 64 -> 88f; else -> 0f }
            val color = Color.White.copy(when (tick) { 63 -> .7f; 64 -> .3f; else -> 1f })
            text(word, "OVER", 1047f - away, 324.5f, 14f, 44f, 64f, color, 500, letters = typed(word, 42, 7))
            text(limit, "300", 1113f - away, 345f, 52f, 101f, 118f, color, 700, italic = true, letters = typed(limit, 49, 5))
        }

        if (tick in 85..86) box(flash, 1038f, 314f, 1206f, 371f)
        text(reading, "335.1", 1046f, 345f, 52f, 143f, weight = 700, italic = true, letters = typed(reading, 73, 7))
        if (limit.isNotEmpty()) {
            val start = if (word.isEmpty()) 1228f else 1255f + if (word == "UNDER") 4 else 0
            val letters = typed(limit, 80, 5)
            val end = start + text(limit, "300", start, 352.5f, 29f, 55f, 150f, weight = 700, italic = true, letters = 0)
            if (tick in 86..87) box(flash, 1219f, 335f, end + 13, 372f)
            text(word, "OVER", 1224f, 345f, 8f, 24f, 34f, weight = 400, letters = typed(word, 73, 7))
            text(limit, "300", start, 352.5f, 29f, 55f, 150f, weight = 700, italic = true, letters = letters)
        }

        val verdict = (values.verdict ?: when (mode) {
            Mode.Locked -> "Not Target"
            Mode.Paralyzer -> "Execution at\nthe discretion"
            else -> mode.verdict
        }).lines().take(2)
        val single = verdict.size == 1
        fun lines(draw: Boolean) = verdict.withIndex().maxOf { (i, s) ->
            val letters = if (draw) typed(s, 91, 17) else 0
            if (single) text(s, "Execution", 1043f, 422f, 22f, 120f, 200f, weight = 500, italic = true, letters = letters)
            else text(s, "the discretion", 1043f, 421f + 24.5f * i, 19f, 133f, 200f, weight = 500, italic = true, letters = letters)
        }
        val width = lines(draw = false)
        if (tick in 111..112 && width > 0f) box(flash, 1040f, if (single) 405f else 408f, 1065 + width, if (single) 434f else 458f)
        lines(draw = true)
    }

    /** A Decomposer's gauge finds that there is nothing to measure, and grades the threat instead. */
    private fun threat(grade: String, flash: Color) {
        val notice = values.threshold ?: "NOT MEASURABLE"
        if (tick in 42..64 && notice.isNotBlank()) {
            val away = when (tick) { 62 -> 72f; 63, 64 -> 84f; else -> 0f }
            val color = Color.White.copy(when (tick) { 62 -> .7f; 63 -> .5f; 64 -> .15f; else -> 1f })
            val letters = typed(notice, 42, 14)
            val width = text(notice, "NOT MEASURABLE", 1049f - away, 339.5f, 30f, 349.5f, color = color, weight = 600, letters = 0)
            if (tick in 59..60) box(flash, 1045f, 314f, 1048 + width, 360f)
            text(notice, "NOT MEASURABLE", 1049f - away, 339.5f, 30f, 349.5f, color = color, weight = 600, letters = letters)
        }
        val width = text(grade, "A+", 1056f, 344f, 52.6f, 77f, 150f, weight = 700, italic = true, letters = 0)
        if (tick in 85..86 && width > 0f) box(flash, 1050f, 311f, 1062 + width, 371f)
        text(grade, "A+", 1056f, 344f, 52.6f, 77f, 150f, weight = 700, italic = true, letters = typed(grade, 73, 7))
        val lines = (values.verdict ?: mode.verdict).lines().take(2)
        fun verdict(draw: Boolean) = lines.withIndex().maxOf { (i, s) ->
            text(s, "Eliminate Target", 1041f, 415f + 23f * i, 18f, 167f, 220f, italic = true, letters = if (draw) typed(s, 91, 11) else 0)
        }
        val span = verdict(draw = false)
        if (tick in 111..112 && span > 0f) box(flash, 1038f, 400.5f, 1053 + span, 429f + 23f * (lines.size - 1))
        verdict(draw = true)
    }

    /** How much of [s] is written by now: from [start], a letter every 1.75 ticks, or faster if that would take more than [span]. */
    private fun typed(s: String, start: Int, span: Int) = lettersAt(tick - start, s.length, span)

    /** Bars run down through the ring from its upper left, ever slower, until three of them fill it. */
    private fun bars() {
        val lead = barLead(tick) ?: return
        val accent = values.accent ?: when (mode) {
            Mode.Locked -> Color(0xff47b9ff)
            Mode.Paralyzer -> Color(0xffffdd06)
            Mode.Eliminator -> Color(0xffff00a8)
            Mode.Decomposer -> Color.Red
        }
        // A Decomposer's go out with the notice.
        val left = if (mode != Mode.Decomposer) 1f else when { tick < 62 -> 1f; tick == 62 -> .5f; tick == 63 -> .25f; else -> return }
        val color = accent.copy(left * when {
            values.accent != null || mode == Mode.Paralyzer || mode == Mode.Eliminator -> .5f
            mode == Mode.Locked -> .4f
            else -> .255f
        })
        // They fade toward the ring.
        val brush = Brush.radialGradient(0f to color, .73f to color, 1f to color.copy(color.alpha * .08f), center = dial, radius = 120f)
        clipPath(Path().apply { addOval(Rect(dial, 120f)) }) {
            for (i in 0..3) {
                val (x, y) = Offset(53.5f, 50.5f) * (lead - i)
                drawPath(this@FlatHud.path(1019 + x,296 + y, 1043 + x,318 + y, 997 + x,367 + y, 974 + x,345 + y), brush)
            }
        }
        // The line of the target stays clear of them.
        if (tick >= 14) box(Color.Black, 1043f, 380f, 1160f, 400f)
    }
}

/** How much larger than its final size the sight is at [tick]. */
internal fun sightScale(tick: Int) = listOf(36f, 35f, 32.6f, 28.3f, 24.5f, 19.7f, 15.1f, 10.5f, 6.85f, 3.9f, 1.85f).getOrElse(tick - LOCK - 1) { 1f }

/** The share of the analysis bar filled at [tick]. It slows down near its end. */
internal fun analysed(tick: Int) = (if (tick <= -9) (tick + 50) / 45f else .911f + (tick + 9) * .0127f).coerceIn(0f, 1f)

/** How many of [length] letters are written [elapsed] ticks after the first one began. */
internal fun lettersAt(elapsed: Int, length: Int, span: Int): Int {
    if (elapsed < 0) return 0
    val pace = min(1.75f, span / (length - 1f).coerceAtLeast(1f))
    return (elapsed / pace + 1.001f).toInt().coerceAtMost(length)
}

/** How far the leading bar has come at [tick], in gaps between bars from the place of the uppermost, or null before it enters. */
internal fun barLead(tick: Int): Float? = when {
    tick < 25 -> null
    // Each tick covers 22% of what is left.
    tick < 43 -> 3 - 2.9f * .78f.pow(tick - 25)
    else -> 3f
}
