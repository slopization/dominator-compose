package dev.dominator.hud

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.PathParser

// Squared HUD lettering on a 6.2 x 10 cell. Strokes are centerlines; ';' lifts the pen.
private val letters = mapOf(
    '0' to ".9,5 .9,.9 5.3,.9 5.3,9.1 .9,9.1 .9,5",
    '1' to ".9,2.4 3.2,.9 3.2,10",
    '2' to ".9,2.8 .9,.9 5.3,.9 5.3,4.4 .9,7.8 .9,9.1 5.6,9.1",
    '3' to ".9,2.2 .9,.9 5.3,.9 5.3,4.9 2.3,4.9;5.3,4.9 5.3,9.1 .9,9.1 .9,7.8",
    '4' to ".9,0 .9,6.2 5.6,6.2;4.3,3.4 4.3,10",
    '5' to "5.3,.9 .9,.9 .9,4.6 5.3,4.6 5.3,9.1 .9,9.1 .9,7.8",
    '6' to "5.3,2.4 5.3,.9 .9,.9 .9,9.1 5.3,9.1 5.3,4.6 .9,4.6",
    '7' to ".5,.9 5.3,.9 5.3,2.4 2.6,10",
    '8' to ".9,5 .9,.9 5.3,.9 5.3,9.1 .9,9.1 .9,5 5.3,5",
    '9' to ".9,7.6 .9,9.1 5.3,9.1 5.3,.9 .9,.9 .9,5.4 5.3,5.4",
    '-' to ".5,5.6 4.3,5.6",
    '.' to "2.6,9.1 3.6,9.1",
    ' ' to "",
    'B' to ".9,5 .9,.9 4.8,.9 4.8,5 .9,5 .9,9.1 5.3,9.1 5.3,5 4.8,5",
    'D' to ".9,5 .9,.9 4.1,.9 5.3,2.3 5.3,7.7 4.1,9.1 .9,9.1 .9,5",
    'G' to "5.3,2.7 5.3,.9 .9,.9 .9,9.1 5.3,9.1 5.3,5.2 3.3,5.2",
    'J' to "5.3,0 5.3,9.1 .9,9.1 .9,7",
    'K' to ".9,0 .9,10;5.4,0 1.5,5 5.5,10",
    'M' to ".9,10 .9,.6 3.1,5.4 5.3,.6 5.3,10",
    'Q' to ".9,5 .9,.9 5.3,.9 5.3,9.1 .9,9.1 .9,5;3.4,7.4 5.6,10.6",
    'U' to ".9,0 .9,9.1 5.3,9.1 5.3,0",
    'V' to ".5,0 3.1,9.6 5.7,0",
    'W' to ".7,0 1.7,9.4 3.1,3.6 4.5,9.4 5.5,0",
    'X' to ".6,0 5.6,10;5.6,0 .6,10",
    'Z' to ".7,.9 5.3,.9 .9,9.1 5.5,9.1",
    'A' to ".5,10 2.5,.6 3.7,.6 5.7,10;1.4,7.2 4.8,7.2",
    'C' to "5.3,3 5.3,.9 .9,.9 .9,9.1 5.3,9.1 5.3,7",
    'E' to "5.4,.9 .9,.9 .9,9.1 5.4,9.1;.9,5 4.8,5",
    'F' to ".9,10 .9,.9 5.4,.9;.9,5.2 4.8,5.2",
    'H' to ".9,0 .9,10;5.3,0 5.3,10;.9,5 5.3,5",
    'I' to ".9,0 .9,10",
    'L' to ".9,0 .9,9.1 5.4,9.1",
    'N' to ".9,10 .9,.5 5.3,9.5 5.3,0",
    'O' to ".9,5 .9,.9 5.3,.9 5.3,9.1 .9,9.1 .9,5",
    'P' to ".9,10 .9,.9 5.3,.9 5.3,5.8 .9,5.8",
    'R' to ".9,10 .9,.9 5.3,.9 5.3,5.4 .9,5.4;3.6,5.4 5.5,10",
    'S' to "5.3,2.7 5.3,.9 .9,.9 .9,4.4 5.3,5.6 5.3,9.1 .9,9.1 .9,7.3",
    'T' to "0,.9 6.2,.9;3.1,.9 3.1,10",
    'Y' to ".4,0 3.1,5.4 5.8,0;3.1,5.4 3.1,10"
)
private val stencils = letters + mapOf(
    '0' to "2.75,.9 .9,.9 .9,9.1 2.75,9.1;3.45,.9 5.3,.9 5.3,9.1 3.45,9.1",
    'O' to "2.75,.9 .9,.9 .9,9.1 2.75,9.1;3.45,.9 5.3,.9 5.3,9.1 3.45,9.1",
    'Q' to "2.75,.9 .9,.9 .9,9.1 2.75,9.1;3.45,.9 5.3,.9 5.3,9.1 3.45,9.1;3.4,9.1 5.6,11",
    'C' to "2.5,.9 .9,.9 .9,9.1 2.5,9.1;3.7,.9 5.3,.9 5.3,3;3.7,9.1 5.3,9.1 5.3,7",
    'B' to ".9,0 .9,10;2.4,.9 4.8,.9 4.8,5 2.4,5;4.8,5 5.3,5 5.3,9.1 2.4,9.1",
    'D' to ".9,0 .9,10;2.4,.9 3.7,.9 5.3,2.9 5.3,7.1 3.7,9.1 2.4,9.1",
    'E' to ".9,0 .9,10;2.4,.9 5.4,.9;2.4,5 4.9,5;2.4,9.1 5.4,9.1",
    'F' to ".9,0 .9,10;2.4,.9 5.4,.9;2.4,5.2 4.9,5.2",
    'P' to ".9,0 .9,10;2.4,.9 5.3,.9 5.3,5.8 2.4,5.8",
    'R' to ".9,0 .9,10;2.4,.9 5.3,.9 5.3,5.4 2.4,5.4;3.6,5.4 5.5,10"
)
private val wide = mapOf(
    'S' to "8,0 1,0 1,4 8,4 8,9 0,9", 'I' to "1,0 1,9", 'B' to "0,0 8,0 8,9 0,9;2,4.4 8,4.4",
    'Y' to "1,0 1,4.4 8,4.4;8,0 8,9 1,9", 'L' to "1,0 1,9 9,9", 'T' to "0,0 9,0;4.5,0 4.5,9",
    'E' to "8,0 1,0 1,9 8,9;1,4.4 7,4.4", 'M' to "1,9 1,0 9,0 9,9;5,0 5,9"
)

internal fun outline(data: String): Path = Path().apply {
    if (data.isNotEmpty()) for (stroke in data.split(';')) stroke.trim().split(' ').forEachIndexed { i, point ->
        val (x, y) = point.split(',').map(String::toFloat)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

internal class Lettering(source: Map<Char, String>, private val cell: Float, private val narrow: Float) {
    private val paths = source.mapValues { outline(it.value) }

    /** Whether every character of [s] has a glyph; the rest would leave gaps. */
    fun covers(s: String) = s.all(paths::containsKey)

    private fun advance(c: Char) = if (c == 'I') narrow else if (c == '1' || c == '-') cell-1.4f else cell

    /** Where letter [i] of [s] starts when the whole word spans [width]. */
    fun place(s: String, i: Int, width: Float): Float {
        fun reach(part: String) = part.sumOf { advance(it).toDouble() }.toFloat()
        return reach(s.take(i))*width/(reach(s)-1.2f)
    }

    /** Draws [s] with caps [cap] tall, centered on [y]. A null [width] keeps the natural proportions; [only] picks letters without moving them. */
    fun draw(scope: DrawScope, s: String, x: Float, y: Float, cap: Float, color: Color,
             width: Float? = null, centered: Boolean = false, stroke: Float = 1.75f, glow: Float = 0f, only: IntRange = s.indices) = with(scope) {
        val natural = s.sumOf { advance(it).toDouble() }.toFloat() - 1.2f
        val sy = cap/10f
        val sx = width?.div(natural) ?: sy
        translate(if (centered) x-natural*sx/2 else x, y-cap/2) {
            scale(sx, sy, Offset.Zero) {
                var pen = 0f
                for ((i, c) in s.withIndex()) {
                    if (i in only) translate(pen, 0f) {
                        val join = PathEffect.cornerPathEffect(1.7f)
                        paths[c]?.let {
                            if (glow > 0) drawPath(it, color.copy(color.alpha*glow), style=Stroke(stroke+1.8f, pathEffect=join))
                            drawPath(it, color, style=Stroke(stroke, pathEffect=join))
                        }
                    }
                    pen += advance(c)
                }
            }
        }
    }
}

internal val plain = Lettering(letters, 7.3f, 2.9f)
internal val stencil = Lettering(stencils, 7.3f, 2.9f)
internal val logotype = Lettering(wide, 11.5f, 4.5f)

// The gauges' digits, drawn after the ones at 50:05 in "Sinners of the System" Case 1. Each stands in a cell 61 wide and 100 tall.
// These are centerlines for a pen [PEN] wide, cut off at the cell's edges,
private const val PEN = 18.3f
private val penned = mapOf(
    '0' to "M9.2,30.5 A21.3,21.3 0 0 1 51.8,30.5 V69.5 A21.3,21.3 0 0 1 9.2,69.5 Z",
    '2' to "M9.2,29.5 A21.3,20.4 0 0 1 51.8,30.5 C51.8,36 50,40.6 46.4,44.8 L5,90.8 H61",
    '3' to "M9.2,28.5 A20.8,19.3 0 0 1 30,9.2 A20.4,19.9 0 0 1 50.4,29 A17,19.9 0 0 1 33.4,48.9 H24.5 H31 A20.8,20.95 0 0 1 51.8,69.9 A21.3,20.95 0 0 1 9.2,70.8",
    '5' to "M57,9.2 H12.6 V56 M15,48 C19,45.7 24,44.6 30.5,44.6 A21.3,21.3 0 0 1 51.8,65.9 V69.5 A21.3,21.3 0 0 1 9.2,70.5",
    '6' to "M40,-2 L11.3,59 A21.3,22.2 0 1 0 30.5,46.4 C24,46.4 17.5,49.5 13,55.5",
    '8' to "M30.5,9.2 A19.6,19.2 0 0 1 30.5,47.6 A19.6,19.2 0 0 1 30.5,9.2 Z M30.5,47.6 A21.3,21.6 0 0 1 30.5,90.8 A21.3,21.6 0 0 1 30.5,47.6 Z",
    '9' to "M21,102 L49.7,41 A21.3,22.2 0 1 0 30.5,53.6 C37,53.6 43.5,50.5 48,44.5"
).mapValues { PathParser().parsePathString(it.value).toPath() }
// and these are whole shapes.
private val solid = mapOf(
    '1' to "M28,0 H48.5 V100 H30.2 V18.5 L9.5,34 V16 Z",
    '4' to "M27.7,0 H48.6 L19.5,68.4 H35.3 V50 H53.8 V68.4 H64 V86.4 H53.8 V100 H35.3 V86.4 H-5.4 V70 Z",
    '7' to "M0,0 H61 V17 L32.5,100 H12 L40,18.3 H0 Z"
).mapValues { PathParser().parsePathString(it.value).toPath() }

/** Draws the digits [s], [cap] tall and [pitch] apart, standing on [baseline]. [center] is the middle of the first one. */
internal fun DrawScope.numerals(s: String, center: Float, baseline: Float, cap: Float, pitch: Float, color: Color) {
    for ((i, c) in s.withIndex()) withTransform({
        translate(center+i*pitch-.305f*cap,baseline-cap)
        scale(cap/100,cap/100,Offset.Zero)
    }) {
        solid[c]?.let { drawPath(it,color) }
        penned[c]?.let { clipRect(0f,0f,61f,100f) { drawPath(it,color,style=Stroke(PEN)) } }
    }
}

// Dominator silhouettes, traced in the dial's on-screen orientation.
internal val paralyzer = outline(
    "115,215 235,195 248,188 272,186 340,165 372,178 370,215 362,235 398,292 392,303 370,320 348,314 362,290 340,245 322,252 318,268 285,273 260,262 240,274 165,312 150,310 135,285 115,215;" +
    "240,215 262,213 272,235 256,264 228,266 218,242 240,215;246,222 257,222 260,236 250,256 238,256 235,244 246,222;" +
    "274,188 283,182 335,169 360,179 356,194 284,207 274,188;290,200 340,187;283,194 330,180;" +
    "345,252 356,248 382,290 368,306 360,304 370,290 345,252;352,256 372,288;322,215 352,207 356,226 330,236 322,215;" +
    "122,222 150,217 158,235 150,262 160,300;160,216 172,236 164,264 176,298;178,213 190,234 182,262 194,290;" +
    "196,210 206,232 200,258 212,282;132,240 210,222;138,262 216,244;146,284 222,262;128,226 140,300;118,228 232,206;" +
    "262,268 290,262 316,262;300,270 304,262 318,258"
)
internal val eliminator = outline(
    "110,218 235,190 252,180 262,168 345,155 365,172 358,186 380,200 376,226 408,290 400,305 376,326 362,320 376,296 350,246 326,262 290,270 262,264 250,296 185,352 168,340 135,290 128,258 110,218;" +
    "246,214 266,210 278,232 264,262 240,268 228,246 246,214;252,222 262,220 266,236 256,256 246,256 252,222;" +
    "262,180 338,168 350,178 344,192 270,206 262,180;276,194 340,182;110,218 160,240 228,228;120,236 170,246 220,240;" +
    "128,258 172,262 214,268 238,266;140,280 180,276 226,282;152,302 190,294 236,290;164,322 200,310 244,294;" +
    "172,248 166,276 182,304 178,336;190,250 188,278 204,300 198,330;206,252 208,276 224,296 218,318;" +
    "148,222 150,236;176,216 180,230;204,210 208,224;354,250 368,246 394,290 380,310 371,306 381,290 354,250;" +
    "330,212 362,204 366,224 338,234 330,212;130,250 240,216"
)
internal val decomposer = outline(
    "100,208 150,200 212,206 252,192 300,182 312,178 388,194 408,202 405,252 420,290 406,312 396,300 372,335 352,328 330,310 292,326 240,302 208,306 180,330 120,312 98,292 112,272 100,208;" +
    "106,216 230,208 290,192 384,204 396,212 392,246;112,228 200,222 240,212;118,244 180,240 214,250;114,262 190,262 222,276;" +
    "110,282 186,284 214,298;126,300 180,306;140,216 146,308;164,214 172,316;188,212 196,300;212,208 226,296;" +
    "244,256 262,250 274,268 262,300 242,298 232,276 244,256;290,204 330,196 350,214 344,236 310,244 290,232 290,204;" +
    "330,250 360,240 384,262 372,296 348,306 326,284 330,250;352,262 370,276 356,292;284,250 310,256 318,290 296,310;" +
    "388,262 412,270 402,296;300,188 306,200 380,212;270,206 276,240 306,250;240,216 250,246;392,230 372,236 366,216"
)
