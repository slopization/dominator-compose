package dev.dominator.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.*
import dev.dominator.resources.*
import org.jetbrains.compose.resources.Font
import kotlin.math.*
import kotlin.random.Random

private val aqua = Color(0xff66f7fa)
private val teal = Color(0xff38cbcb)
private val frost = Color(0xfff4ffff)
private val scarlet = Color(0xfff5140f)
private val coral = Color(0xffff7474)
private val cyan = Color(0xff08fafa)
private val violet = Color(0xffbe0adc)
private val azure = Color(0xff3c86f0)
private val purple = Color(0xff7a20e6)
private val amber = Color(0xfff5a623)
private val tick = Color(0xff2b3a4e)
private val origin = Offset.Zero

// The bundled Roboto Condensed is its italic cut; this shears it upright.
private val upright = Matrix().apply { values[Matrix.SkewX] = .21f }

/**
 * Standalone overlay inspired by UI Studio's Dominator compilation. It fills any shape of space and reports [values] in the style of [mode].
 *
 * The HUD keeps running for as long as it is shown. Changing [mode] scans a new target and dissolves from the current picture.
 * Every scan loads for a slightly different time before the gauge opens. Changing [values] alone updates the display in place.
 *
 * The red mark stays in the middle of the sight unless [aim] returns where the target is, in pixels from the HUD's top left corner.
 * It then follows the target from when the gauge opens, as far as the sight's inner edge. [aim] is read for every frame, without recomposing.
 */
@Composable
fun StudioHud(mode: StudioMode, modifier: Modifier = Modifier, startup: Boolean = true, values: StudioValues = mode.values, aim: () -> Offset? = { null }) {
    val play = remember(startup) { StudioPlay(startup,mode,values) }
    LaunchedEffect(play) { play.run() }
    LaunchedEffect(play,mode,values) { if (play.scan.mode != mode) play.show(mode,values) else play.report(values) }
    StudioFrame(modifier, { play.scan }, aim) { play.now }
}

/** Reports any crime [coefficient] in the mode it calls for. The mark follows [aim], if that returns a position. */
@Composable
fun StudioHud(coefficient: Double, modifier: Modifier = Modifier, startup: Boolean = true, aim: () -> Offset? = { null }) =
    StudioHud(studioModeFor(coefficient), modifier, startup, studioValuesFor(coefficient), aim)

/** Draws the HUD at its frame [now]. Before [BOOT_FRAMES] it starts up, and [scan] follows. */
@Composable
internal fun StudioFrame(modifier: Modifier, scan: () -> Scan, aim: () -> Offset? = { null }, now: () -> Int) {
    val type = rememberTextMeasurer(512)
    val condensed = FontFamily(listOf(300, 400, 500).map {
        Font(Res.font.robotocondensed, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    })
    val layers = List(64) { rememberGraphicsLayer() }
    val field = remember { Field() }
    val description by remember(scan) { derivedStateOf {
        val (mode, values) = scan()
        "Dominator, ${mode.name} ${(if (mode == StudioMode.SG) values.targets else listOf(values.reading)).joinToString()}"
    } }
    Canvas(modifier.fillMaxSize().semantics { contentDescription = description }) {
        if (size.minDimension <= 0f) return@Canvas
        val view = viewFor(size.width/size.height)
        translate(center.x, center.y) {
            scale(size.width/view.width, origin) {
                clipRect(view.left,view.top,view.right,view.bottom) {
                    val kit = Kit(type, condensed, layers, field, view)
                    // The pictures that dissolve into each other agree on the sight's size.
                    val grip = grip(scan(),now())
                    val target = aim()?.let { (it-Offset(size.width/2,size.height/2))*(view.width/size.width) }
                    dissolve(pictures(scan(),now()).map { (scan, boot, share) -> StudioPanel(this,scan,now(),kit,boot,successor(scan(),scan,now()),grip,target) to share },view) { it.scene() }
                    for ((scan, share) in locks(scan(),now())) StudioPanel(this,scan,now(),kit,grip = grip).lockOn(share)
                }
            }
        }
    }
}

/** What is on screen at [now]: each scan, whether it is the startup that precedes it, and its share of the picture. */
internal fun pictures(scan: Scan, now: Int): List<Triple<Scan, Boolean, Float>> {
    if (now < BOOT_FRAMES) return listOf(Triple(scan,true,1f))
    return scan.shares(now).flatMap { (at, share) ->
        // Only the startup came before the first scan. If there was none, the first scan simply appears.
        val own = if (at.last == null && !at.settled && at.since == BOOT_FRAMES) opened(at.age(now)) else 1f
        listOf(Triple(at,false,share*own),Triple(at,true,share*(1-own))).filter { it.third > 0f }
    }
}

/** How long ago a new target took over from the scan [at], or 0 if nothing or only an update has. [newest] leads the chain. */
private fun successor(newest: Scan, at: Scan, now: Int): Int =
    generateSequence(newest) { it.last }.takeWhile { it !== at }.filter { it.change == null }.maxOfOrNull { it.age(now) } ?: 0

/** The sight's size at [now]. It opens up for a new target, closes in on the target as the arc fills, then eases back to 1. Only the mark keeps its size. */
internal fun grip(scan: Scan, now: Int): Float {
    if (scan.settled) return 1f
    val f = scan.clock(now)-scan.mode.scan
    val t = f+scan.wait
    // A longer wait slows it along with the arc. In tenths of a frame, so that it stays smooth.
    val tenths = if (t < -31 || f >= -7) 10*(if (t < -31) t else f) else (-310+235*(t+31)/(23.5f+scan.wait)).roundToInt()
    val own = tenths.track(-440 to 1f, -340 to 1.12f, -310 to 1.112f, -290 to 1.087f, -260 to 1.054f, -210 to 1.005f, -190 to .98f, -160 to .955f, -140 to .957f, -90 to .97f, -40 to .985f, 0 to .993f, 60 to 1f)
    val last = scan.last ?: return own
    val from = grip(last,now)
    return from+(own-from)*(now-scan.since).ease(0,6)
}

/** The scans whose sights are still locking on, each with its strength. They don't wait for the dissolve, but fade as another scan takes over. */
internal fun locks(scan: Scan, now: Int): List<Pair<Scan, Float>> = buildList {
    if (now < BOOT_FRAMES) return@buildList
    var left = 1f
    var at: Scan? = scan
    while (at != null && left > 0f) {
        if (!at.settled && at.clock(now) < at.mode.scan) add(at to left)
        left *= 1-opened(at.age(now))
        at = at.last
    }
}

/** The picture is laid out for 16:9, this far from the center to its edges. */
private val drawn = Offset(440f,247.5f)

// The reticle's rings are this much smaller while it finds a target than while it reads one again.
private const val SNUG = .88f
private const val SIGHT_SCALE = 1.45f

// How far the mark can get from the middle of the sight without touching its arcs.
private const val INSIDE = 24f

// The points of the side panels nearest to the sight. Each keeps at least the distance it has at 16:9.
private val nearest = listOf(Offset(339.6f,137.5f), Offset(334f,62f), Offset(376f,0f), Offset(311f,33f), Offset(298f,87f), Offset(258f,209f))

/**
 * The part of the HUD's plane that a window of this [aspect] ratio shows. Wider windows show more at the sides.
 * Taller ones come closer instead, as far as the side panels, which follow the window's corners, stay clear of the sight.
 */
internal fun viewFor(aspect: Float): Rect {
    fun around(half: Float) = Rect(-half,-half/aspect,half,half/aspect)
    if (aspect >= drawn.x/drawn.y) return around(drawn.y*aspect)
    var close = 300f
    var far = drawn.x
    repeat(16) {
        val half = (close+far)/2
        val shift = Offset(half,half/aspect)-drawn
        if (nearest.all { (it+shift).getDistance() >= it.getDistance() }) far = half else close = half
    }
    return around(far)
}

/** Seeded point clouds shared by every frame. */
private class Field {
    private val random = Random(42)
    val squares = List(111) { Offset(random.nextFloat()*880f, random.nextFloat()*495f) }
    // Background dot grid, outside the aperture only.
    private var covered = Rect.Zero
    private var dots = emptyList<Offset>()
    fun grid(view: Rect): List<Offset> {
        if (view != covered) {
            covered = view
            val columns = ceil(view.right/38f).toInt()
            val rows = ceil(view.bottom/25.4f).toInt()
            dots = buildList {
                for (i in -columns..columns) for (j in -rows..rows) {
                    val p = Offset(i*38f-2f, j*25.4f+13f)
                    if (p.getDistance() > 196f) add(p)
                }
            }
        }
        return dots
    }
    // Bright landmasses on the globe: x, y, radius.
    val land = listOf(
        Triple(4f,-58f,30f), Triple(28f,-66f,30f), Triple(-6f,-82f,28f), Triple(44f,-40f,26f), Triple(-8f,-34f,17f),
        Triple(2f,66f,30f), Triple(-18f,92f,36f), Triple(20f,88f,28f),
        Triple(84f,34f,32f), Triple(96f,4f,28f), Triple(70f,72f,34f), Triple(88f,-34f,24f), Triple(48f,104f,26f),
        Triple(-84f,80f,30f)
    )
    val dust = buildList {
        fun gauss() = (random.nextFloat()+random.nextFloat()+random.nextFloat()-1.5f)/1.5f
        for ((x,y,r) in land) repeat(330) { add(Offset(x+gauss()*r*1.6f, y+gauss()*r*1.6f)) }
        repeat(1700) { add(Offset(38f+gauss()*120f, gauss()*150f)) }
    }.filter { it.getDistance() < 117f }.shuffled(random)
    val blue = dust.filter { it.y > 45f && it.x < 45f }
    /** Cracks of light around the sight, as chains of points running outward, each with its strength. */
    val veins by lazy {
        val random = Random(7)
        fun at(r: Float, degrees: Float) = Offset(r*cos(degrees*PI.toFloat()/180),r*sin(degrees*PI.toFloat()/180))
        buildList {
            fun grow(from: Float, start: Float, until: Float, strength: Float, forks: Boolean) {
                var r = from
                var angle = start
                add(strength to buildList {
                    add(at(r,angle))
                    while (r < until) {
                        r += 8f+32f*random.nextFloat()
                        // Every kink is about as wide wherever it is, so the angle changes less further out.
                        angle += (random.nextFloat()-.5f)*1100f/r
                        add(at(r,angle))
                        if (forks && random.nextFloat() < .25f) grow(r,angle,r+30f+60f*random.nextFloat(),strength*.7f,false)
                    }
                })
            }
            repeat(72) { grow(50f+30f*random.nextFloat(),it*5f+4f*random.nextFloat(),150f+170f*random.nextFloat(),.3f+.7f*random.nextFloat(),true) }
        }
    }
    val coarse = dust.filterIndexed { i, _ -> i%9 == 1 }
    val nodes = listOf(154,82, 279,38, 278,128, 374,113, 399,9, 460,86, 407,171, 474,191, 457,263, 495,32, 506,5,
        524,21, 551,37, 565,63, 573,93, 554,120, 579,116, 596,132, 602,153, 576,139, 548,154, 576,160, 545,180, 576,181).chunked(2, ::node)
    val sparks = listOf(343,14, 343,57, 328,64, 351,76, 418,64, 465,142, 599,189, 399,280, 445,311, 430,323).chunked(2, ::node)
    private fun node(p: List<Int>) = Offset((p[0]-320)*.375f-2.4f, (p[1]-180)*.375f+7.5f)
}

/** Where a point of the globe's face ends up after [degrees] of spin. Points leaving on the right come back on the left. */
private fun Offset.turned(degrees: Float): Offset {
    val r = sqrt((14161f-y*y).coerceAtLeast(1f))
    val longitude = asin((x/r).coerceIn(-1f,1f))+degrees*PI.toFloat()/180
    val half = PI.toFloat()
    return Offset(r*sin((longitude+half/2).mod(half)-half/2),y)
}

private class Kit(val type: TextMeasurer, val condensed: FontFamily, val layers: List<GraphicsLayer>, val field: Field, val view: Rect) {
    var used = 0
}

// The officer's serial number takes the place of the #.
private val filler = listOf(
    "SYSTEM INITIALIZATION COMPLETE DATA STREAM CONNECTED TO SIBYL",
    "DOMINATOR PLATFORM SESSION VALIDATED",
    "IDENTITY CHECK PASSED INSPECTOR RECORD # LOADED",
    "AREA INFORMATION RECEIVED FROM PUBLIC SAFETY BUREAU NODE",
    "COMMUNICATION STATUS ONLINE, LATENCY WITHIN TOLERANCE, RELAY OPEN",
    "CYMATIC SCAN MODULE STANDING BY",
    "ENFORCEMENT MODE SET TO NON-LETHAL PARALYZER",
    "AUTHORIZATION COMPLETE SAFETY LOCK ENGAGED",
    "TARGET LOCK SYSTEM CALIBRATED AGAINST LOCAL MAP",
    "THREAT STATUS MONITOR ACTIVE, ALERT LEVEL NOMINAL",
    "CRIME COEFFICIENT THRESHOLD TABLE UPDATED FROM ARCHIVE",
    ""
)

/** The picture of one [scan] at the HUD's frame [now], or of the startup that precedes it, [boot]. The sight turned to a new target [left] frames ago, and [grip] is its size. Its mark follows the [target], if there is one. */
private class StudioPanel(scope: DrawScope, val scan: Scan, val now: Int, val kit: Kit, val boot: Boolean = false, val left: Int = 0, val grip: Float = 1f, val target: Offset? = null) : DrawScope by scope {
    val mode = if (boot) StudioMode.Paralyzer else scan.mode
    val values = scan.values
    // One-time events follow the scan's own clock, in frames of the video. Whatever never stops follows [now].
    val f = if (boot) now else scan.clock(now)
    val wait = scan.wait
    val time = now / STUDIO_FPS.toFloat()
    val field = kit.field
    val view = kit.view
    // How far the window's edges are from where they are at 16:9.
    val shift = Offset(view.right,view.bottom)-drawn
    val scanFrame = f - mode.scan
    val rescan = if (boot) null else scan.rescan(now)
    // Whether the reading grows, counts and shrinks again. Afterwards it looks as it did before.
    val again = rescan != null && rescan > -18
    // Warning raises the alarm only for a target it goes on to scan again. A single reading stays calm.
    val alarmed = mode == StudioMode.Warning && values.updates.isNotEmpty()
    // How far the interface has turned from its usual color to the alert color.
    val turned = when (mode) {
        StudioMode.Decomposer -> f.ramp(1523,1527)
        StudioMode.Permission -> f.ramp(2710,2713)
        StudioMode.Warning -> if (alarmed) f.ramp(3481,3484) else 0f
        else -> 0f
    }
    val alert = if (mode == StudioMode.Decomposer) amber else coral
    // The turn to red flashes through white.
    val ink = when {
        mode == StudioMode.Permission || alarmed -> {
            val late = f-(if (mode == StudioMode.Warning) 3484 else 2713)
            lerp(lerp(aqua,Color.White,late.track(-5 to 0f, -4 to .6f, -3 to 1f)),alert,late.track(-3 to 0f, -2 to .2f, -1 to .55f, 0 to 1f))
        }
        else -> lerp(aqua,alert,turned)
    }
    val trim = if (mode == StudioMode.Decomposer || ink == aqua) cyan else ink
    val fine = frost.copy(.4f)
    // The sight starts to drift as it opens, and never stops or starts over.
    val wander = Offset(4.4f*sway(now.toFloat(),1f),4.2f*sway(now.toFloat(),5f))*now.ease(450,540)

    // DrawScope's transforms re-scope their receiver; these keep the panel's own helpers in reach.
    fun translate(x: Float, y: Float, block: () -> Unit) = withTransform({ translate(x,y) }) { block() }
    fun rotate(degrees: Float, pivot: Offset, block: () -> Unit) = withTransform({ rotate(degrees,pivot) }) { block() }
    fun scale(x: Float, y: Float, pivot: Offset, block: () -> Unit) = withTransform({ scale(x,y,pivot) }) { block() }
    fun scale(size: Float, pivot: Offset, block: () -> Unit) = scale(size,size,pivot,block)
    fun clipRect(l: Float, t: Float, r: Float, b: Float, block: () -> Unit) = withTransform({ clipRect(l,t,r,b) }) { block() }
    fun clipPath(path: Path, block: () -> Unit) = withTransform({ clipPath(path) }) { block() }

    /** Draws [block] through a layer covering only [area]; blurring the whole canvas is far too slow. [upright] is the vertical blur. */
    fun soft(blur: Float, alpha: Float = 1f, area: Rect = view, upright: Float = blur, block: () -> Unit) {
        if (alpha <= 0f) return
        val sharp = max(blur,upright) < .05f
        if (sharp && alpha >= 1f || kit.used >= kit.layers.size) return block()
        val layer = kit.layers[kit.used++]
        layer.alpha = alpha
        layer.renderEffect = if (sharp) null else BlurEffect(max(blur,.01f), max(upright,.01f), TileMode.Decal)
        layer.record(IntSize(ceil(area.width).toInt(),ceil(area.height).toInt())) {
            this@StudioPanel.translate(-area.left,-area.top) { block() }
        }
        // The clip also bounds the offscreen buffer behind the effect.
        clipRect(area.left,area.top,area.right,area.bottom) { translate(area.left,area.top) { drawLayer(layer) } }
    }

    fun measure(s: String, weight: Int, font: FontFamily) = kit.type.measure(s,
        TextStyle(color=frost, fontSize=40.sp, fontFamily=font, fontWeight=FontWeight(weight)), softWrap=false, maxLines=1, density=Density(1f))

    /** How wide [s] is when set like [sample], which spans [width], without exceeding [limit]. */
    fun extent(s: String, sample: String, width: Float, limit: Float, weight: Int = 400, font: FontFamily = kit.condensed) =
        min(limit,if (s == sample) width else width*measure(s,weight,font).size.width/measure(sample,weight,font).size.width)

    /** A [label] for text that can vary, in the proportions [sample] has when it spans [width]. */
    fun fitted(s: String, sample: String, x: Float, y: Float, cap: Float, width: Float, limit: Float, color: Color = frost, weight: Int = 400,
               font: FontFamily = kit.condensed, centered: Boolean = false, typed: Int = s.length) {
        if (s.isEmpty()) return
        val span = extent(s,sample,width,limit,weight,font)
        // Letters narrow by up to a quarter, then shrink.
        val squeeze = span/extent(s,sample,width,Float.MAX_VALUE,weight,font)
        val left = if (centered) x-span/2 else x
        label(s,left,y,cap*min(1f,squeeze/.75f),color,left+span,weight,font,typed=typed)
    }

    /** Text fitted to measured caps height and horizontal extent. */
    fun label(s: String, x: Float, y: Float, cap: Float, color: Color = frost, right: Float? = null,
              weight: Int = 400, font: FontFamily = kit.condensed, centered: Boolean = false, typed: Int = s.length) {
        if (s.isEmpty() || typed <= 0) return
        val layout = measure(s,weight,font)
        // Letters being typed take their final places at once.
        val visible = if (typed < s.length) measure(s.take(typed),weight,font) else layout
        val sy = cap/28.4f
        val slanted = font == kit.condensed
        val sx = right?.let { (it-x)/layout.size.width } ?: sy
        translate(if (centered) x-layout.size.width*sx/2 else x, y+cap/2) {
            scale(sx,sy,origin) {
                withTransform({ if (slanted) transform(upright) }) { drawText(visible, color, Offset(0f,-layout.firstBaseline)) }
            }
        }
    }

    fun ring(r: Float, color: Color, width: Float = .6f, start: Float = 0f, sweep: Float = 360f, effect: PathEffect? = null) {
        drawArc(color,start,sweep,false,Offset(-r,-r),Size(2*r,2*r),style=Stroke(width,pathEffect=effect))
    }

    /** A ring of [count] dashes, [length] deep, beginning at [r]. */
    fun ticks(r: Float, count: Int, length: Float, color: Color, width: Float = .55f, start: Float = 0f, sweep: Float = 360f, slant: Float = 0f) {
        repeat((count*sweep/360f).roundToInt()) { i ->
            rotate(start+i*360f/count,origin) { drawLine(color,Offset(r,0f),Offset(r+length,slant),width) }
        }
    }

    fun line(color: Color, vararg xy: Float, width: Float = .6f) {
        val path = Path().apply {
            moveTo(xy[0],xy[1])
            for (i in 2 until xy.size step 2) lineTo(xy[i],xy[i+1])
        }
        drawPath(path,color,style=Stroke(width))
    }

    fun glow(p: Offset, radius: Float, color: Color) {
        drawCircle(Brush.radialGradient(listOf(color,color.copy(0f)),p,radius),radius,p)
    }

    fun mirror(block: () -> Unit) {
        for (x in listOf(-1f,1f)) for (y in listOf(-1f,1f)) scale(x,y,origin,block)
    }

    fun brackets(l: Float, t: Float, r: Float, b: Float, size: Float, color: Color = frost) {
        for ((x,dx) in listOf(l to size, r to -size)) for ((y,dy) in listOf(t to size, b to -size))
            line(color,x+dx,y,x,y,x,y+dy,width=size*.22f)
        val c = (l+r)/2
        line(color,c-size*.6f,t,c+size*.6f,t,width=size*.15f)
        line(color,c-size*.6f,b,c+size*.6f,b,width=size*.15f)
    }

    fun scene() {
        if (f < 28) return
        val warm = if (mode == StudioMode.Decomposer) turned else 0f
        if (warm > 0f) drawRect(Brush.radialGradient(.12f to Color(0xff060000), .24f to Color(0xff0f0001), .4f to Color(0xff2d0001), .6f to Color(0xff540000), .68f to Color(0xff5a0001),
            center=origin, radius=500f), view.topLeft, view.size, alpha=warm)

        val focus = if (f in 238..328) f.track(238 to 0f, 247 to 1.3f, 319 to 1.3f, 326 to 0f) else 0f
        val bright = 1-.28f*focus
        // Eliminator's zoom floods the rim with light.
        val flood = if (mode == StudioMode.Eliminator) scanFrame.track(75 to 0f, 78 to .7f, 81 to .62f, 88 to .3f, 102 to 0f) else 0f
        if (flood > 0f) drawRect(Brush.radialGradient(.3f to Color.Transparent,1f to cyan.copy(flood),center=origin,radius=500f),view.topLeft,view.size)
        if (shift.x <= 0f) surround(warm)
        // In a wide window each half follows its side. The cut lies beyond the top and bottom edges.
        else for (side in listOf(-1f,1f)) translate(side*shift.x,0f) {
            clipRect(min(0f,side*view.right),view.top,max(0f,side*view.right),view.bottom) { surround(warm) }
        }
        soft(focus,bright) { aperture() }
        if (f in 62..106) {
            // Grows fast and settles, then bursts past the viewer.
            val zoom = f.track(61 to 0f, 66 to .3f, 68 to .47f, 70 to .65f, 72 to .82f, 74 to .92f, 76 to .98f, 79 to 1.02f, 88 to 1.02f, 89 to 1.18f,
                90 to 1.62f, 91 to 2.42f, 92 to 3.6f, 93 to 4.9f, 94 to 6.9f, 95 to 9.5f, 96 to 12.3f, 97 to 16f, 98 to 21f, 100 to 33f, 102 to 50f)
            soft(0f,f.track(61 to 0f, 65 to .28f, 66 to .34f, 68 to .5f, 70 to .65f, 72 to .8f, 74 to .9f, 77 to 1f, 91 to 1f, 94 to .75f, 97 to .58f, 100 to .42f, 103 to .22f, 107 to 0f)) { scale(zoom,origin) { sibyl() } }
        }
        if (f in 91..330) wave((f-91)%30)
        if (f in 94..330) soft(focus*.4f,area=if (f < 180) view else Rect(-180f,-180f,180f,180f)) { activation() }
        if (f >= 166) {
            corner(-1,-1) { soft(focus,bright,Rect(-440f,-248f,-305f,-110f)) {
                translate(-372.6f,-178.7f) { scale(f.track(166 to .05f, 167 to .1f, 168 to .17f, 169 to .26f, 170 to .35f, 171 to .44f, 172 to .54f, 173 to .63f, 174 to .71f, 175 to .79f, 176 to .86f, 177 to .91f, 178 to .95f, 179 to .98f, 180 to 1f),origin) { position() } }
            } }
            if (f >= 168) corner(1,1) { translate(f.track(168 to 108f, 170 to 84f, 172 to 60f, 174 to 37f, 176 to 19f, 177 to 11f, 178 to 6f, 179 to 2f, 180 to 0f),
                f.track(168 to -30f, 170 to -23f, 172 to -16f, 174 to -11f, 176 to -5f, 178 to -2f, 180 to 0f)) { menu() } }
        }
        if (f >= 172) identity(focus)
        if (f >= 121) corner(-1,1) { translate(-401f+f.track(121 to -60f, 122 to -50f, 123 to -38f, 124 to -27f, 125 to -17f, 126 to -8f, 127 to -2f, 128 to 0f),0f) { sibyl() } }
        if (f in 240..325) corner(-1,1) { settings() }
        if (f >= 339) {
            val dock = f.track(369 to 0f, 370 to .08f, 371 to .2f, 372 to .34f, 373 to .47f, 374 to .61f, 375 to .76f, 376 to .88f, 377 to .96f, 379 to 1f)
            val grow = f.track(338 to 0f, 340 to .325f, 341 to .48f, 342 to .633f, 343 to .8f, 344 to .95f, 345 to 1.08f, 346 to 1.18f, 347 to 1.24f, 349 to 1.29f, 352 to 1.3f,
                369 to 1.3f, 372 to 1.33f, 374 to 1.2f, 376 to 1.08f, 378 to 1f)
            val spin = f.track(338 to -190f, 341 to -110f, 343 to -62f, 344 to -40f, 345 to -25f, 346 to -12f, 347 to -5f, 349 to 0f)
            translate((-339.6f-shift.x)*dock,(137.5f+shift.y)*dock) {
                rotate(spin,origin) {
                    scale(grow,origin) { soft(1.5f*f.track(368 to 0f,372 to 1f,377 to 0f),f.track(338 to 0f, 341 to .25f, 343 to .5f, 345 to .7f, 347 to 1f),area=Rect(-132f,-132f,132f,132f)) { globe() } }
                }
            }
        }
        if (f >= 371) dials()
        if (f >= 450) sights()
        if (f in 1523..1529) drawRect(Color.White.copy(f.track(1523 to 0f, 1524 to .13f, 1525 to .37f, 1526 to .48f, 1527 to .37f, 1528 to .13f, 1529 to 0f)),view.topLeft,view.size)
    }

    /** The broad ticked bands behind the side panels. */
    fun surround(warm: Float) {
        ring(394f,lerp(aqua,coral,turned*(1-warm)).copy(.075f),107f)
        if (f < 32) return
        // The outer ticks close in with the rings, hold, and open again.
        val spread = f.track(32 to 1.45f, 38 to 1.28f, 42 to 1.1f, 44 to .965f, 46 to .86f, 48 to .8f, 52 to .785f, 58 to .75f, 60 to .755f,
            62 to .8f, 64 to .86f, 66 to .91f, 68 to .945f, 70 to .97f, 72 to .988f, 76 to 1f)
        scale(spread,origin) {
            ticks(347f,300,30f,tick.copy(.34f*(1-warm*.6f)),3f)
            ticks(341f,300,3f,tick.copy(.55f*(1-warm*.6f)),3f)
            rotate(now*.155f,origin) { ticks(384f,250,62f,tick.copy(.42f*(1-warm*.6f)),3.6f) }
        }
    }

    /** Draws [block] as far from the window's left or right and top or bottom edges as it is at 16:9. */
    fun corner(x: Int, y: Int, block: () -> Unit) = translate(x*shift.x,y*shift.y,block)

    fun aperture() {
        if (f >= 38) drawPoints(field.grid(view),PointMode.Points,frost.copy(.2f),1f,StrokeCap.Round)
        // The rings collapse quickly, hold, then open and settle. The outermost never reopens; it grows out of the center.
        val outer = f.track(39 to .21f, 40 to .44f, 41 to .58f, 42 to .67f, 43 to .74f, 44 to .79f, 46 to .87f, 48 to .92f, 50 to .957f, 52 to .98f, 56 to 1f)
        val inner = f.track(34 to 2.46f, 36 to 2.12f, 38 to 1.75f, 39 to 1.56f, 40 to 1.38f, 41 to 1.2f, 42 to 1.04f, 43 to .89f, 44 to .76f, 45 to .65f, 46 to .57f, 47 to .516f, 48 to .5f, 50 to .49f, 53 to .457f, 55 to .452f, 58 to .452f,
            59 to .489f, 60 to .53f, 62 to .61f, 64 to .69f, 66 to .77f, 68 to .84f, 70 to .895f, 72 to .925f, 74 to .95f, 76 to .968f, 80 to .985f, 88 to 1f)
        if (f >= 39) scale(outer,origin) {
            ring(253f,frost.copy(.75f),.8f)
            ticks(253f,180,-5f,frost.copy(.45f),.5f)
        }
        if (f >= 39) scale(f.track(39 to 440f, 40 to 391f, 41 to 343f, 42 to 295f, 43 to 253f, 44 to 215f, 45 to 185f, 46 to 161f, 47 to 146f, 48 to 142f, 50 to 139f, 52 to 133f, 55 to 128f, 58 to 128f, 59 to 139f, 60 to 149f, 61 to 161f, 62 to 173f, 63 to 185f, 64 to 199f, 65 to 211f, 67 to 232f, 68 to 241f, 69 to 248f, 71 to 259f, 73 to 266f, 75 to 272f, 77 to 277f, 80 to 280f, 83 to 283f)/283f,origin) {
            ticks(279f,450,11f,frost.copy(.5f),.65f)
        }
        if (f in 31..73) {
            val r = f.track(31 to 494f, 32 to 475f, 33 to 450f, 34 to 422f, 35 to 392f, 36 to 359f, 37 to 325f, 38 to 290f, 39 to 256f, 40 to 223f, 41 to 190f, 42 to 160f, 43 to 138f, 44 to 118f, 45 to 98f, 46 to 83f, 47 to 74f, 48 to 71f, 58 to 71f, 59 to 73f, 60 to 80f, 61 to 92f, 62 to 109f, 63 to 131f, 64 to 160f, 65 to 191f, 66 to 229f, 67 to 268f, 68 to 308f, 69 to 350f, 70 to 391f, 71 to 430f, 72 to 467f, 73 to 493f)
            for (i in 0..2) if (r-12*i > 0f) {
                ring(r-12*i,trim.copy(.6f),.8f)
                repeat(4) { ring(r-12*i,trim,2.2f,it*90f+i*38f,20f) }
            }
        }
        if (f >= 71) {
            val r = 259f*f.track(70 to .2f, 72 to .32f, 73 to .48f, 74 to .62f, 76 to .776f, 78 to .865f, 80 to .923f, 82 to .961f, 84 to .985f, 86 to .992f, 88 to 1f)
            val shown = f.ramp(70,75)
            for (start in listOf(-18f,162f)) {
                ring(r,trim.copy(shown),3f,start,18.5f)
                ring(r,trim.copy(.6f*shown),.9f,start+36f,40f)
                ring(r,trim.copy(.4f*shown),.8f,start+128f,26f)
            }
        }
        val settled = f.ramp(70,80)
        if (f >= 34) scale(inner,origin) {
            ring(218f,frost.copy(.1f),19f,-18f,75f)
            for (q in 0..3) ring(188f,frost.copy(.33f),.6f,q*90f-(if (q%2==0) 43.1f else 43.7f),if (q%2==0) 86.2f else 87.4f)
            if (settled > 0f) soft(0f,settled) { mirror {
                line(frost.copy(.33f),129.6f,135.7f,129.6f,128.7f,137.5f,128.7f)
                line(fine,179f,179.9f,146f,179.9f)
                line(frost.copy(.6f),174.7f,173.8f,161f,159.8f,width=.9f)
                line(fine,169f,168f,137.5f,168f)
                line(fine,161f,159.8f,129.6f,159.8f)
                line(fine,181f,77.5f,140f,77.5f)
                line(fine,171f,73f,137.5f,73f)
                line(fine,160f,68.3f,129.6f,68.3f)
            } }
            repeat(4) { rotate(it*90f,origin) {
                line(frost.copy(.6f),245f,0f,229f,0f,width=.8f)
                if (it%2 == 0) line(frost.copy(.2f),184f,0f,129f,0f)
                for (x in listOf(190f,186.5f)) line(trim.copy(.6f),x,-4f,x-3,0f,x,4f,width=.8f)
            } }
        }
    }

    fun wave(age: Int) {
        // It crosses the whole window in the same time.
        val r = (1+age/22f*(max(1f,view.bottomRight.getDistance()/drawn.getDistance())-1))*age.track(0 to 10f, 3 to 106f, 5 to 178f, 7 to 239f, 9 to 293f, 11 to 339f, 14 to 397f, 16 to 429f, 18 to 457f, 22 to 506f)
        if (age !in 3..21) return
        for (i in -20..20) {
            val y = r*i*.031f
            val x = sqrt(r*r-y*y)
            val half = 6f+r*.027f
            for (side in listOf(-x,x)) drawLine(aqua.copy(if (age == 3) .35f else .78f),Offset(side-half,y),Offset(side+half,y),r*.0115f)
        }
    }

    fun sibyl() {
        val ink = if (mode == StudioMode.Decomposer) lerp(aqua,Color(0xffffe83a),turned) else ink
        for (side in listOf(-1f,1f)) scale(side,1f,origin) {
            val lobe = Path().apply {
                moveTo(8.3f,-16.5f)
                lineTo(5.4f,-18f)
                cubicTo(2.5f,-22f,6f,-25.4f,10f,-25.4f)
                cubicTo(19f,-25.4f,22.7f,-17f,22.7f,-8f)
                cubicTo(22.7f,3f,15f,9.5f,8f,10.7f)
                cubicTo(5.5f,11f,4.7f,9f,4.7f,7f)
                lineTo(4.7f,-10f)
                cubicTo(4.7f,-13f,6f,-14.5f,8.3f,-14.5f)
                close()
            }
            drawPath(lobe,ink.copy(.25f),style=Stroke(2.2f))
            drawPath(lobe,ink)
        }
        logotype.draw(this,"SIBYL",0f,17f,5f,ink,36f,true,2.1f,.25f)
        logotype.draw(this,"SYSTEM",0f,24f,3.6f,ink,36f,true,2.1f,.25f)
    }

    fun seal() {
        val tint = lerp(Color(0xff2d6b6f),if (mode == StudioMode.Decomposer) Color(0xff7a4a10) else Color(0xff7c2a26),turned)
        ring(55f,tint,1f)
        ring(53.4f,tint,.5f)
        ring(44.6f,tint,1.7f)
        val words = "MINISTRY OF WELFARE PUBLIC SAFETY BUREAU CRIMINAL INVESTIGATION DEPARTMENT "
        words.forEachIndexed { i, c ->
            if (c != ' ') rotate(i*360f/words.length-62f,origin) { label(c.toString(),0f,-49.2f,5.6f,tint,font=FontFamily.Serif,centered=true) }
        }
        drawCircle(tint,6f,Offset(0f,-20.6f),style=Stroke(2f))
        line(tint,-6f,-20.6f,6f,-20.6f,width=1f)
        line(tint,0f,-26.6f,0f,-14.6f,width=1f)
        for (side in listOf(-1f,1f)) scale(side,1f,origin) {
            for (i in 0..2) drawRect(tint,Offset(6f+i*.8f,-28.6f+i*3.4f),Size(29f-i*.6f,2.5f))
            drawPath(Path().apply {
                moveTo(7f,-18.2f); lineTo(34.5f,-18.2f)
                cubicTo(33f,-11f,24f,-9.5f,16f,-13f); lineTo(7f,-14.2f); close()
            },tint)
            drawCircle(tint,3.1f,Offset(13.5f,-5f))
            drawPath(Path().apply {
                moveTo(13f,-5.5f)
                cubicTo(22f,0f,15f,7f,2f,9f)
                cubicTo(-15f,12f,-13f,21f,-2f,22f)
                cubicTo(9f,23.5f,10f,30f,1f,32f)
            },tint,style=Stroke(3f))
        }
        drawPath(Path().apply { moveTo(-3f,-15f); lineTo(3f,-15f); lineTo(1.8f,36f); lineTo(0f,39f); lineTo(-1.8f,36f); close() },tint)
    }

    fun activation() {
        val fade = f.track(328 to 1f, 329 to .65f, 330 to .4f, 331 to 0f)
        val close = f.track(328 to 1f, 329 to .91f, 330 to .81f)
        soft(0f,fade) {
            scale(f.settle(95,108)*(1-.07f*f.settle(168,180)),origin) { seal() }
            if (f >= 110) {
                // Two fast openings, each easing to a stop. Full circles at first, they soon outgrow the gaps at top and bottom.
                val r = close*f.track(110 to 27f, 111 to 40f, 112 to 58f, 113 to 70f, 114 to 82f, 115 to 88f, 116 to 93f, 118 to 100f, 120 to 104f, 122 to 107f, 126 to 111f, 132 to 113f, 157 to 115f,
                    158 to 117f, 160 to 122f, 162 to 131f, 164 to 139f, 166 to 144f, 168 to 147f, 172 to 153f, 176 to 157f, 186 to 160f, 200 to 163f)
                val expand = ((r-64)/44).coerceIn(0f,1f)
                val widen = ((r-115)/48).coerceIn(0f,1f)
                if (r > 64f) ring(62+28*expand+12*widen,teal.copy(.8f),.7f)
                if (r > 64f) ring(57+26*expand+11*widen,fine,.8f,effect=PathEffect.dashPathEffect(floatArrayOf(.9f,1.4f)))
                for (side in listOf(0f,180f)) {
                    val gap = max(r,115f)
                    clipRect(-200f,-gap*.62f,200f,gap*.62f) { ring(r,ink,min(8f,r*.12f)+6*widen,side-90f,180f) }
                    val follow = if (f >= 140) r-8-4*widen else f.track(116 to 17f, 117 to 26f, 118 to 35f, 119 to 43f, 120 to 50f, 121 to 57f, 122 to 62f, 123 to 67f, 124 to 71f, 125 to 75f, 126 to 78f, 127 to 81f, 129 to 86f, 130 to 88f, 134 to 96f, 140 to 105f)
                    if (f >= 116) clipRect(-200f,-gap*.31f,200f,gap*.31f) { ring(follow,frost.copy(f.ramp(114,122)),min(7f,follow*.16f)+5*widen,side-90f,180f) }
                }
            }
            if (f < 174) {
                val filled = f.ease(137,161)
                if (filled > 0f) {
                    val r = 82f*filled
                    val alpha = 1-f.ramp(167,174)
                    drawCircle(Color(0xff2a7076).copy(.6f*alpha),r,origin)
                    val mask = Path().apply { addOval(Rect(origin,r)) }
                    clipPath(mask) {
                        for (i in -41..41) {
                            drawLine(aqua.copy(.25f*alpha),Offset(-r,i*2f),Offset(r,i*2f),.7f)
                            drawLine(Color.Black.copy(.3f*alpha),Offset(i*2f,-r),Offset(i*2f,r),.7f)
                        }
                    }
                }
            }
        }
        if (f > 174) return
        // One large block leads the rest in from the right.
        if (f in 93..150) {
            val from = f.track(92 to 450f, 94 to 391f, 96 to 340f, 98 to 296f, 100 to 262f, 102 to 231f, 104 to 206f, 106 to 183f, 110 to 148f, 114 to 122f, 118 to 99f,
                124 to 64f, 130 to 42f, 150 to 20f)
            val y = f.track(92 to -180f, 94 to -149f, 96 to -123f, 98 to -101f, 100 to -84f, 102 to -70f, 104 to -57f, 106 to -44f, 110 to -26f, 114 to -11f, 118 to -2f, 150 to 0f)
            val x = from+max(0f,shift.x)*f.ramp(150,92)
            val half = f.track(94 to 41f, 97 to 36f, 100 to 30f, 106 to 22f, 112 to 16f, 120 to 13f, 150 to 6f)
            drawRect(Color(0xff8df3ee).copy(f.track(118 to 1f, 124 to .45f, 150 to 0f)),Offset(x-half,y-half),Size(2*half,2*half))
        }
        field.squares.forEachIndexed { i, p ->
            // They stream in one after another, a few at first, and each takes about a second.
            val order = i/field.squares.size.toFloat()
            val born = 98+(40*order.pow(.37f)).toInt()
            val u = f.ramp(born,born+26-(8*order).toInt())
            if (u > 0f && u < 1f) {
                val at = (p-Offset(440f,247f))*(1.6f*(1-u))
                val half = 5.5f+p.x%7f
                val depth = ((at.getDistance()-35f)/55f).coerceIn(0f,1f)
                drawRect(Color(0xff8df3ee).copy(if (depth < 1f) .6f*depth else 1f),at-Offset(half,half),Size(2*half,2*half))
            }
        }
        if (f >= 136) {
            val alpha = 1-f.ramp(167,174)
            val text = "INITIALIZING//"
            val landed = if (f < 151) (f-137).coerceIn(0,12) else if (f < 154) 13 else 14
            scale(1+.4f*(1-alpha),origin) {
                label(text,-81f,0f,18f,frost.copy(alpha),73f,300,FontFamily.SansSerif,typed=landed)
                // The next letter is still flying in from the right.
                if (landed < 12) {
                    val wide = 154f/measure(text,300,FontFamily.SansSerif).size.width
                    val x = -41f+(if (landed == 0) 0f else wide*measure(text.take(landed),300,FontFamily.SansSerif).size.width)
                    val letter = text[landed].toString()
                    label(letter,x,0f,18f,frost.copy(.6f*alpha),x+wide*measure(letter,300,FontFamily.SansSerif).size.width,300,FontFamily.SansSerif)
                }
            }
        }
    }

    fun position() {
        // Four marks fade in at the rim, hold, then shrink into the center.
        val cycle = (now-405).mod(90)
        val shown = cycle.ramp(0,10)
        val near = cycle.track(58 to 1f, 59 to .95f, 60 to .88f, 61 to .8f, 62 to .71f, 63 to .62f, 64 to .52f, 65 to .43f, 66 to .34f, 67 to .25f, 68 to 0f)
        rotate(38f,origin) { scale(.94f,1.08f,origin) {
            drawCircle(Color.Black.copy(.45f),42f,origin)
            ring(42.5f,fine)
            ring(45f,ink.copy(.55f),.7f)
            for (q in 0..3) {
                ticks(38f,130,2.6f,frost.copy(.9f),.75f,q*90f+12f,66f,1.1f)
                rotate(q*90f+time*8.3f,origin) {
                    ring(50f,ink.copy(.85f),2f,-10f,36f)
                    ring(54f,fine,.5f,38f,30f)
                }
                if (near > 0f && shown > 0f) rotate(q*90f+35f,origin) { scale(near,origin) { line(lerp(teal,alert,turned).copy(shown),36f,0f,48f,0f,width=2f) } }
                rotate(q*90f+20f,origin) { line(fine,27f,0f,34f,0f) }
            }
        } }
        rotate(24f,origin) {
            stencil.draw(this,"ON",0f,0f,14f,frost,23f,true)
            line(frost,-4f,21f,0f,17.5f,4f,21f,width=1.3f)
            line(frost,-2f,23f,0f,21f,2f,23f,width=1.3f)
            label("POSITION",0f,31f,4.4f,frost,centered=true)
        }
    }

    /** The quick trigger list's position during [scan]. It goes to ANALYSE once the last picture is gone, and on to the mode's entry after the reading. */
    fun row(scan: Scan): Float {
        if (boot) return 0f
        if (scan.settled) return scan.mode.row
        val arrived = arrival(scan,scan.mode.turn,if (scan.mode == StudioMode.Decomposer) 18 else 5)
        // An update has nothing new to analyse.
        val analysing = if (scan.change == null) -1f else scan.last?.let(::row) ?: 0f
        return analysing+(scan.mode.row-analysing)*arrived
    }

    /** How far a move that starts at the [scan]'s frame [start] has come. It takes [length] frames even if the scan was joined later. */
    fun arrival(scan: Scan, start: Int, length: Int) = min(scan.clock(now).ease(start,start+length),(now-scan.since).ease(0,length))

    fun menu() {
        val names = listOf("QT-01","QT-02","QT-03","SEARCH","ANALYSE")
        val step = row(scan)
        val base = floor(step).toInt()
        val shift = step-base
        // The label in focus blinks off three times before the list moves, and so does the next one once it is there.
        val flicker = if (!boot && mode.row >= 0f && f-mode.turn in listOf(-6,-4,-1,6,9,11)) .12f else 1f
        // The list has another layout around ANALYSE.
        val aside = (-step).coerceIn(0f,1f)
        val awake = now.ease(BOOT_FRAMES,BOOT_FRAMES+40)
        val grow = .87f+.13f*awake
        // Slot offset from the focused row: center x, center y, caps height, blur.
        val slots = listOf(
            listOf(436f,-28f,9f,1.6f), listOf(419f,-12f,13f,1.1f), listOf(397f,3.5f,17f,.5f), listOf(364f,33f,26.5f,0f),
            listOf(389.5f,64.6f,16f,.5f), listOf(437f,84f,13f,1.1f), listOf(452f,98f,9f,1.6f)
        )
        translate(400f,33f) { scale(grow,origin) { translate(-400f,-33f) {
            for (i in -2..3) {
                // The modes are listed once; they do not come around again.
                if (base+i !in -2..2) continue
                val at = (3-i+shift).coerceIn(0f,6f)
                val a = slots[at.toInt()]
                val b = slots[min(6,at.toInt()+1)]
                val (x,y,cap,blur) = List(4) { a[it]+(b[it]-a[it])*(at-at.toInt()) }
                val name = names[(base+i+10)%5]
                val word = name.length > 5
                val alpha = min(1f,min(at,6-at))*(if (i == 0) flicker else 1f)
                // Words keep one size; only the QT labels swell in focus.
                val size = if (word) min(cap,16f) else cap+(min(cap,17f)-cap)*aside
                // The ANALYSE menu sits further left than the QT one.
                val center = x+aside*when (i) { 1 -> -26f; 0 -> -4f; -1 -> -11f; else -> -22f }
                val shown = if (blur > .05f) frost.copy(alpha*.9f) else frost.copy(alpha)
                val font = if (word) plain else stencil
                soft(blur,area=Rect(center-size*3.5f,y-size,center+size*3.5f,y+size)) { font.draw(this,name,center,y,size,shown,size*(if (word) name.length*.75f else 3.35f),true,1.6f) }
            }
        } } }
        translate(-14f*(1-awake),0f) {
            line(frost,431f,29f,427f,33f,431f,37f,width=1.6f)
            line(frost,435f,30.5f,432.5f,33f,435f,35.5f,width=1.6f)
        }
        brackets(363-53*grow,33-22*grow,363+53*grow,33+21*grow,5f,fine)
    }

    fun identity(blur: Float) {
        // Centered while it loads, then thrown down to the lower right.
        val x = f.track(333 to 2f, 334 to 34f, 335 to 72f, 336 to 104f, 337 to 124f, 338 to 165f, 339 to 193f, 340 to 219f, 341 to 238f,
            342 to 258f, 343 to 278f, 344 to 295f, 346 to 328f, 348 to 350f, 351 to 355.3f)*(1+shift.x/355.3f)
        val y = f.track(333 to 2f, 334 to 26f, 335 to 52f, 338 to 88f, 341 to 124f, 344 to 148f, 347 to 168f, 350 to 173.1f)*(1+shift.y/173.1f)
        val tilt = f.track(328 to 0f, 329 to 4f, 330 to 7f, 331 to 9f, 332 to 13f, 333 to 16f, 334 to 20f, 336 to 27f, 340 to 28f, 344 to 24f, 350 to 18f)
        val w = f.track(232 to 1f, 236 to .97f, 240 to .92f, 244 to .89f, 334 to .89f, 336 to .85f, 341 to .8f, 344 to .77f, 346 to .65f, 348 to .61f, 350 to .593f)
        val h = f.track(232 to 1f, 236 to .97f, 240 to .92f, 244 to .89f, 334 to .89f, 341 to .84f, 350 to .83f)
        val moving = f.track(333 to 0f, 334 to 1.2f, 336 to 1.4f, 344 to .8f, 350 to 0f)
        soft(max(blur,moving),area=Rect(x-150f,y-110f,x+150f,y+110f)) {
            // It opens out of the seal.
            val open = f.track(170 to .3f, 172 to .47f, 174 to .65f, 176 to .81f, 178 to .94f, 180 to .99f, 182 to 1f)
            translate(x,y) { rotate(tilt,origin) { scale(w*open,h*open,origin) { soft(0f,f.ramp(170,178),Rect(-150f,-110f,150f,110f)) { card() } } } }
        }
    }

    fun card() {
        // Each heading's mark shows up before its word.
        fun marked(s: String, x: Float, y: Float, from: Int, word: Int = from+1) {
            if (f >= from) line(ink,x,y-3.2f,x,y+3.2f,width=2f)
            if (f >= word) label(s,x+3.6f,y,4.8f)
        }
        if (f in 201..205) drawRect(Color(0xff003007).copy(1-abs(f-203)/3f),Offset(-128f,-74f),Size(256f,146f),blendMode=BlendMode.Plus)
        if (mode == StudioMode.Decomposer) drawRect(Color(0xff2a0c0c).copy(.75f*turned),Offset(-128f,-74f),Size(256f,146f))
        translate(72.7f,10f) { scale(.85f,origin) { seal() } }
        val l = -137f
        drawPath(Path().apply {
            moveTo(l,-77.3f); lineTo(-22f,-77.3f); lineTo(-22f,-71f); lineTo(-24f,-70f); lineTo(-24f,-63f); lineTo(-22f,-62f)
            lineTo(-22f,-56.3f); lineTo(l+3,-56.3f); lineTo(l+3,-60f); lineTo(l,-61f); lineTo(l,-69f); lineTo(l+2,-71f); close()
        },lerp(cyan,ink,turned))
        val officer = values.formerOfficer.takeIf { boot } ?: values.officer
        fitted("TSNo:${officer.serial}","TSNo:001568-003",-127f,-66.6f,9f,93f,100f,if (alarmed) frost else lerp(frost,Color(0xff3a0c08),turned*.6f),500)
        if (f < 173) return
        for (o in listOf(-5f,0f)) line(ink,o,-62.6f,o+4,-58.6f,o,-54.6f,width=2f)
        if (f >= 180) fitted("ID-CTRL:${officer.control}","ID-CTRL:0457",8f,-58.6f,8.6f,72f,108f)
        line(frost.copy(.85f),-117f,-46.9f,113f,-46.9f,width=.8f)
        line(frost,119f,-74f,128f,-74f,128f,-65f,width=1.6f)
        line(frost,-129f,63f,-129f,72f,-120f,72f,width=1.6f)
        line(frost,128f,63f,128f,72f,119f,72f,width=1.6f)
        if (f >= 184) fitted(officer.department,"CRIMINAL INVESTIGATION DEPARTMENT",-117f,-35f,8f,186f,230f)
        marked("NAME",-115.5f,-20.6f,186)
        marked("ID",3f,-20.6f,190)
        if (f >= 188) fitted(officer.name,"ARATA SHINDO",-116f,-9.8f,7.2f,58.3f,110f)
        if (f >= 191) fitted(officer.id,"00475-AEMS-47395-1",2f,-10.3f,6.4f,82f,114f)
        marked("POSITION",-115.5f,10.8f,191,189)
        if (f >= 191) {
            val title = officer.role
            val role = title.uppercase()
            val wide = min(130f,15.25f*role.length)
            if (!stencil.covers(role)) {
                fitted(title,"INSPECTOR",-116f,29.3f,18.4f,130f,130f,ink,500,FontFamily.SansSerif)
            } else if (f < 194) {
                // Letters arrive from the right, the next one always in flight.
                val landed = (f.track(190 to 0f, 191 to 2f, 192 to 4f, 193 to 6f, 194 to 8f)*role.length/9).toInt()
                stencil.draw(this,role,-116f,29.3f,18.4f,ink,wide,glow=.2f,only=0 until landed)
                val away = f.track(190 to 160f, 191 to 123f, 192 to 83f, 193 to 47f)-stencil.place(role,landed,wide)
                stencil.draw(this,role,away,29.3f,18.4f,ink,wide,glow=.2f,only=landed..landed)
            } else {
                val picked = f.track(194 to 0f, 195 to .4f, 196 to .75f, 197 to .3f, 198 to 0f)
                if (f in 195..197) drawRect(lerp(teal,Color(0xffffd9d9),f.ramp(195,196)).copy(picked),Offset(-119f,17f),Size(wide+6f,24f))
                stencil.draw(this,role,-116f,29.3f,18.4f,ink,wide,glow=.2f)
            }
        }
        marked("HR",-115.5f,47.8f,193,195)
        if (f >= 195) label("BPM",-103f,48.4f,3.2f)
        val beat = Path().apply {
            moveTo(-117f,58.6f)
            for (i in 1..90) lineTo(-117f+i*1.42f,58.6f+sin(i*2.1f+time*3)*sin(i*.37f)*3.4f*(if (i > 86) 0f else 1f))
        }
        if (f >= 200) drawPath(beat,frost.copy(.6f),style=Stroke(.6f))
        val code = Random(7)
        var x = 18.7f
        while (x < 109f) {
            val bar = .5f+code.nextInt(3)*.6f
            drawRect(frost.copy(.55f),Offset(x,53.4f),Size(bar,8.6f))
            x += bar+.8f+code.nextInt(2)*.6f
        }
        if (f < 201) return
        label("TERS-00789-5687-22",67f,49f,3.2f,frost.copy(.8f),110f)
        label("0045-5598-3369-7781-1158",56f,65.3f,3.2f,frost.copy(.8f),110f)
    }

    fun settings() {
        val alpha = f.track(240 to 0f, 241 to .2f, 244 to .65f, 246 to 1f, 320 to 1f, 321 to .8f, 322 to .55f, 323 to .35f, 324 to .2f, 325 to 0f)
        val size = f.track(241 to .38f, 242 to .49f, 243 to .6f, 244 to .73f, 245 to .84f, 246 to .92f, 247 to .975f, 248 to 1f, 318 to 1f, 319 to .92f, 320 to .8f, 321 to .66f, 322 to .49f, 323 to .3f, 324 to .21f)
        soft(0f,alpha) { scale(size,origin) {
            drawRect(Color.Black.copy(.5f),Offset(-440f,18f),Size(434f,230f))
            val flash = max(1-abs(f-277)/3f,1-abs(f-318)/3f)
            if (flash > 0f) drawRect(Color(0xff003007).copy(flash),Offset(-440f,18f),Size(434f,230f),blendMode=BlendMode.Plus)
            drawPath(Path().apply {
                moveTo(-480f,22f); lineTo(-286f,22f); lineTo(-286f,30f); lineTo(-289f,32f); lineTo(-289f,54f); lineTo(-286f,56f)
                lineTo(-286f,64.6f); lineTo(-480f,64.6f); close()
            },teal)
            fitted("TSNo:${values.officer.serial}","TSNo:001568-003",-466f,42.5f,14f,162f,172f,weight=500)
            for (o in listOf(-252f,-241f)) line(aqua,o,40f,o+9,49.5f,o,59f,width=3.6f)
            label("ALERT SETTING",-223f,49f,15f,right=-95f,weight=500)
            line(frost,-286f,62.6f,-8f,62.6f,width=1.1f)
            line(frost,-248f,18.5f,-234f,18.5f)
            line(frost,-34f,71f,-14f,71f,-14f,98f,-21f,106f,-21f,248f)
            drawPath(Path().apply { moveTo(-13f,19f); lineTo(-5f,19f); lineTo(-5f,31f); close() },frost)
            clipRect(-430f,74f,-24f,248f) {
                // A console dump: whole lines jump up once per frame, and the log runs out at the end.
                val first = (f-247).coerceAtLeast(0)
                for (i in 0..24) {
                    val y = 81f+i*10.05f
                    val s = filler[(i+first)%filler.size].replace("#",values.officer.serial)
                    if (i+first < 80) label(s,-416.6f,y,6f,right=-416.6f+s.length*4.1f,weight=500)
                }
            }
        } }
    }

    fun globe() {
        // Its light and color keep changing slowly, whatever the mode.
        val awake = now.ease(BOOT_FRAMES,BOOT_FRAMES+120)
        val level = if (awake == 0f) now.track(343 to 0f, 350 to .12f, 366 to .34f, 385 to .5f, 539 to .85f) else .85f+awake*(.2f*sway(now/3f,2f)-.15f)
        val green = now.ramp(343,345)*(1-awake*(.65f-.25f*sway(now/4f,3f)))
        val warm = if (mode == StudioMode.Decomposer) turned else 0f
        val water = lerp(lerp(Color(0xff3fd3da),Color(0xff35d6a8),green),Color(0xffc98a1e),warm)
        val disc = Path().apply { addOval(Rect(origin,119f)) }
        drawCircle(Color.Black.copy(.72f),120f,origin)
        clipPath(disc) {
            drawCircle(Brush.radialGradient(.55f to Color.Transparent,1f to water.copy(.12f+.2f*level),center=origin,radius=120f),120f,origin)
            glow(Offset(-70f,85f),80f,Color(0xff1c5fb0).copy(.35f*(1-warm)))
            if (turned > 0 && warm == 0f) glow(Offset(-90f,0f),70f,coral.copy(.25f*turned))
            // The map turns under the fixed markers, left to right. It spins up quickly when the globe first opens.
            val turn = now.track(340 to -40f, 346 to -18f, 352 to -7f, 360 to -1.5f, 370 to 0f)+(now-370).coerceAtLeast(0)*.065f
            // The earth's dots swell into place after the ring.
            val swell = now.track(343 to .1f, 346 to .45f, 348 to .75f, 352 to 1f)
            if (now >= 343) scale(swell,origin) {
            // Higher levels fuse the point cloud into bright landmasses.
            for ((x,y,r) in field.land) {
                val at = Offset(x,y).turned(turn)
                val edge = sqrt((1-at.getDistanceSquared()/14161f).coerceAtLeast(0f))
                glow(at,r*1.3f,water.copy((1.1f*(level-.2f).coerceAtLeast(0f)*min(1f,edge*3)).coerceAtMost(1f)))
            }
            drawPoints(field.dust.map { it.turned(turn) },PointMode.Points,water.copy(.3f+.6f*level),1.05f,StrokeCap.Round)
            drawPoints(field.coarse.map { it.turned(turn) },PointMode.Points,lerp(water,Color.White,.25f).copy(.45f+.5f*level),1.6f,StrokeCap.Round)
            if (warm < 1f) drawPoints(field.blue.map { it.turned(turn) },PointMode.Points,Color(0xff3d8fe0).copy((.2f+.3f*level)*(1-warm)),.9f,StrokeCap.Round)
            }
            val halo = if (mode == StudioMode.Permission || alarmed) .55f else 0f
            val hot = if (warm > 0) lerp(aqua,Color(0xffff7a1f),warm) else lerp(aqua,coral,turned)
            for (p in field.nodes) {
                if (halo > 0f) glow(p,11f,hot.copy(halo*(1-.45f*turned)))
                drawCircle(hot.copy(if (halo > 0f) .85f else 1f),3.7f,p)
            }
            for (p in field.sparks) drawCircle(hot,1.8f,p)
            // Once a second, a ping spreads from the northern landmass.
            val ping = now.mod(30)
            drawCircle(frost.copy(.8f*(1-ping/30f)),3.3f*ping,Offset(40f,-77f),style=Stroke(.6f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(1f,1.4f))))
        }
        ring(120.5f,frost,1.6f)
        ring(124.5f,fine)
        ring(127.5f,fine,.5f,200f,170f,PathEffect.dashPathEffect(floatArrayOf(1f,1.2f)))
        for (y in listOf(-1f,1f)) scale(1f,y,origin) {
            line(ink,-9f,-118f,0f,-112f,9f,-118f,width=2f)
            line(ink.copy(.6f),-9f,-114f,0f,-108f,9f,-114f,width=1f)
        }
        label("AREA",-72f,22.7f,6.6f,right=-51.5f)
        label("LEVEL",-72f,33f,6.6f,right=-48f)
        plain.draw(this,values.area.toString().padStart(2,'0'),-75.6f,58.8f,37.5f,frost,50f,stroke=1.7f)
        fitted("MODE:${values.areaCode}","MODE:00145A",-73f,86f,5.6f,48f,51f)
        line(frost,-20.6f,20.3f,-2.7f,20.3f,width=1f)
        // The bar is a live meter: it rises as the globe opens, then keeps moving up and down.
        val top = 88f-67f*meter(now.toFloat())*now.ease(345,400)
        val tint = if (alarmed) f.ramp(3550,3555) else 0f
        val fill = when (mode) {
            StudioMode.Decomposer -> SolidColor(lerp(cyan,amber,turned))
            StudioMode.Warning -> Brush.verticalGradient(listOf(lerp(cyan,Color(0xffff9191),tint),lerp(cyan,Color(0xffcde1de),tint)),21f,88f)
            else -> SolidColor(lerp(cyan,Color(0xffffc9c4),turned))
        }
        drawRect(fill,Offset(-20.6f,top),Size(18f,88f-top),alpha=.95f)
    }

    /** Where dial [id] is during [scan] at the HUD's frame [now], its size, and how nearly it is the large one. It stays put until the new reading arrives. */
    fun seat(id: Int, scan: Scan, now: Int): Triple<Offset, Float, Float> {
        fun seated(active: Int): Triple<Offset, Float, Float> {
            val slot = (id-active+3)%3
            val corner = Offset(shift.x,-shift.y)
            return Triple(listOf(Offset(356f,-173f),Offset(334f,-62f),Offset(412f,-58f))[slot]+corner,listOf(1f,.47f,.56f)[slot],if (slot == 0) 1f else 0f)
        }
        if (boot) return seated(0)
        val to = seated(scan.mode.dial)
        if (scan.settled) return to
        val from = scan.last?.let { seat(id,it,now) } ?: seated(0)
        val since = min(scan.clock(now)-scan.mode.swap,now-scan.since)
        val moved = since.swapped()
        // The dial in use is pushed in while the next one comes out.
        val depth = since.pushed()
        // The dials orbit one another as they trade places.
        val half = androidx.compose.ui.geometry.lerp(from.first,to.first,.5f)-Offset(367f+shift.x,-98f-shift.y)
        val bulge = 20f*sin(PI.toFloat()*moved)*min(1f,(to.first-from.first).getDistance()/40)
        return Triple(androidx.compose.ui.geometry.lerp(from.first,to.first,moved)+half*(bulge/half.getDistance().coerceAtLeast(1f)),
            from.second+(to.second-from.second)*depth,from.third+(to.third-from.third)*depth)
    }

    fun dials() {
        val home = Offset(356f+shift.x,-173f-shift.y)
        // The nearest dial, which is the largest, covers the others.
        for (id in if (f < 400) listOf(0,1,2) else listOf(1,2,0).sortedBy { seat(it,scan,now).second }) {
            if (id != 0 && f < 393) continue
            val (seat,size,large) = seat(id,scan,now)
            // It tumbles open in the center, spinning down to upright, then swings out with the small ones in tow.
            val away = f.track(389 to 0f, 390 to .087f, 391 to .18f, 392 to .36f, 393 to .48f, 394 to .59f, 395 to .74f, 396 to .88f, 397 to .94f, 398 to .97f, 400 to 1f)
            val flat = f.track(373 to .38f, 374 to .47f, 375 to .54f, 376 to .6f, 377 to .68f, 378 to .75f, 380 to .86f, 382 to .93f, 385 to .98f, 388 to 1f)
            val grow = f.track(371 to .25f, 372 to .34f, 373 to .46f, 375 to .66f, 377 to .87f, 378 to .99f, 380 to 1.18f, 382 to 1.4f, 385 to 1.6f, 388 to 1.7f, 390 to 1.62f, 392 to 1.55f,
                394 to 1.3f, 396 to 1.15f, 398 to 1.05f, 400 to 1f)
            val spin = f.track(372 to 715f, 374 to 600f, 376 to 480f, 378 to 360f, 379 to 308f, 380 to 255f, 381 to 200f, 382 to 155f, 383 to 113f, 384 to 83f, 385 to 45f,
                386 to 18f, 387 to 6f, 388 to 0f)
            val blur = max(.75f*(1-large),
                f.track(388 to 0f, 392 to 1.2f, 399 to 0f))
            // Trading places smears them along their way.
            val rush = if (boot) origin else (seat-seat(id,scan,now-1).first)*.3f
            val across = max(blur,abs(rush.x))
            val upright = max(blur,abs(rush.y))
            val scale = size*grow
            val reach = 92f*scale+2*max(across,upright)
            val (x,y) = home*away+(seat-home)*(if (id == 0) 1f else f.ramp(391,397))
            // Its contents slide to their places only once it has landed.
            val loose = if (f >= 400) scan.pressed(id,now) else if (id == 0) 1-away else 1f
            val solid = if (id == 0) f.track(393 to 1f, 394 to .6f, 395 to .5f, 396 to .5f, 398 to 1f) else 1f
            soft(across,solid,Rect(x-reach,y-reach,x+reach,y+reach),upright) {
                translate(x,y) {
                    scale(scale,scale*flat,origin) { rotate(spin-12f*away,origin) { dial(id,large,loose) } }
                }
            }
        }
    }

    /** Pressed in, a dial's face lies flat on its back. Otherwise it floats toward the lower left and its back shows at the upper right. */
    fun dial(id: Int, large: Float, loose: Float) {
        val out = 1-loose
        scale(.97f,1.03f,origin) {
            translate(9f*out,-4f*out) {
                drawCircle(lerp(Color(0xff02090b),Color(0xff1a0604),turned).copy(.5f*out),79f,origin)
                for (side in listOf(-50f,128f)) ticks(69f,150,3.4f,frost.copy(.9f),1f,side,94f,1.2f)
            }
            drawCircle(lerp(Color(0xff02090b),Color(0xff1a0604),turned).copy(.9f),68f,origin)
            glow(Offset(-14f,12f),62f,ink.copy(.17f))
            ring(62f,ink.copy(.55f),.7f)
            ring(66f,frost.copy(.8f),.8f)
            translate(-10f*out,3f*out) { ring(48f,fine,.5f,effect=PathEffect.dashPathEffect(floatArrayOf(.8f,.8f))) }
            translate(-5f*out,1.5f*out) { ring(56f,fine,.5f,effect=PathEffect.dashPathEffect(floatArrayOf(.8f,.8f))) }
            translate(9f*out,-4f*out) {
                rotate(time*18f,origin) {
                    for (a in listOf(20f,150f,205f,310f)) ring(66f+4f*out,frost,4f,a,13f)
                    for (a in listOf(80f,255f)) rotate(a,origin) { line(frost,60f,0f,66f,0f,width=2f) }
                    ring(82f,fine,.6f,0f,50f)
                    ring(82f,fine,.6f,170f,60f)
                }
            }
            rotate(-time*16f,origin) {
                // Uneven bright segments. The white markers behind them turn the other way.
                for ((start,sweep) in listOf(0f to 30f, 33f to 12f, 52f to 16f, 80f to 34f, 117f to 8f, 138f to 22f, 163f to 10f, 190f to 38f, 231f to 9f, 254f to 18f, 290f to 30f, 323f to 12f)) {
                    ring(74.5f,ink.copy(.22f),10f,start-1,sweep+2)
                    ring(74.5f,ink,6f,start,sweep)
                }
            }
        }
        label("SAFETY",-11f+10f*loose,-39f-4f*loose,6.4f,centered=true)
        // SG frees its third dial as well, a little later.
        val unlock = when {
            id == mode.dial -> mode.unlock
            mode == StudioMode.SG && id == 2 -> mode.unlock+40
            else -> Int.MAX_VALUE
        }
        label(if (f >= unlock) "RELEASE" else "LOCK",-19f+19f*loose,-19.5f-5f*loose,10f,frost,centered=true)
        brackets(-42f+19f*loose,-28f-5f*loose,4f+19f*loose,-11f-5f*loose,3f,fine)
        val iconX = if (id == 2) -9f else -18f
        translate(iconX*out,13f-9f*loose) {
            rotate(-5f*out,origin) { scale(.91f,origin) { drawDominatorIcon(id,ink,large) } }
        }
        val name = listOf("NON-LETHAL PARALYZER","ELIMINATOR","DECOMPOSER")[id]
        val middle = -25f+24f*loose
        // The released Paralyzer's name plate goes blank, narrows, and is typed again without NON-LETHAL.
        val freed = if (id == 0 && f >= unlock) f-unlock else -1
        val shown = if (freed >= 0) "PARALYZER" else name
        val half = shown.length*1.7f
        val plate = (if (freed >= 0) freed.track(0 to 1.7f*name.length, 4 to half) else half)+3f
        drawRect(lerp(Color(0xff124352),Color(0xff4a1a14),turned).copy(.92f),Offset(middle-plate,46.5f-7f*loose),Size(2*plate,10.8f))
        label(shown,middle-half,51.9f-7f*loose,6f,ink.copy(.9f),middle+half,typed=if (freed < 0) shown.length else freed-4)
        translate(-14f*out,0f) { line(frost,-5f,61f,0f,57f,5f,61f,width=1.6f) }
    }

    fun sights() {
        // SG's sights take the reticle's place once it has loaded.
        val gone = if (mode == StudioMode.SG) scanFrame.ramp(-4,0) else 0f
        val drift = if (gone == 1f) origin else wander
        val entrance = f.track(449 to 0f, 450 to .15f, 451 to .3f, 452 to .43f, 453 to .6f, 454 to .75f, 455 to .86f, 456 to .95f, 458 to 1f)
        val heavy = mode == StudioMode.Decomposer
        translate(drift.x,drift.y) {
            // Eliminator and Decomposer replace the reticle by flying through it. Eliminator's stays faintly behind the zoom at first.
            val zooming = mode == StudioMode.Eliminator && scanFrame >= 78
            if (mode == StudioMode.Eliminator) veins()
            val cue = if (mode == StudioMode.Eliminator) scanFrame-88 else if (heavy) f-1446 else -1
            val through = if (heavy) cue.track(0 to 1f, 1 to 1.08f, 2 to 1.55f, 3 to 2.3f, 4 to 3.1f, 5 to 4.3f, 6 to 5.7f, 7 to 7f, 8 to 8.5f, 9 to 10.4f, 10 to 12f, 11 to 14f, 12 to 17f)
                else cue.track(0 to 1f, 2 to 1.5f, 4 to 2.4f, 6 to 3.8f, 8 to 5.6f, 10 to 8f, 13 to 13f)
            if (gone < 1f && cue < 13) {
                // Decomposer's rushes past dim and blurred.
                val rush = if (heavy && cue > 0) min(6f,.7f*through) else 0f
                val alpha = if (mode == StudioMode.Eliminator) scanFrame.track(77 to 1f, 86 to .4f, 94 to .25f, 101 to 0f) else if (cue > 0) .4f else 1-gone
                soft(rush) { scale(entrance*through,origin) {
                    reticle(alpha,if (cue > 0) through.pow(.18f) else 1f,cue <= 0 && !zooming,if (heavy) null else hunt)
                    scale(SIGHT_SCALE,origin) { sweep() }
                } }
            }
            if (heavy && cue in 1..28) {
                val r = cue.track(0 to 11f, 4 to 25f, 6 to 41f, 8 to 62f, 10 to 87f, 12 to 113f, 14 to 135f, 17 to 152f)
                for ((w,a) in listOf(.34f to .2f, .2f to .7f)) line(scarlet.copy(a*(1-cue.ramp(9,17))),-r,0f,0f,-r,r,0f,0f,r,-r,0f,0f,-r,width=w*min(r,90f))
            }
            if (zooming) zoom()
            if (heavy && f >= 1447) for (a in listOf(0f,90f)) rotate(a,origin) { line(scarlet.copy(.7f),-12f,0f,12f,0f) }
            if (mode == StudioMode.SG) swarm()
        }
        // Only the center mark drifts once Decomposer's sight is in place.
        if (heavy && f >= 1452) {
                destruct(f.track(1453 to 4.4f, 1458 to 3f, 1460 to 2.4f, 1462 to 1.92f, 1464 to 1.55f, 1466 to 1.28f, 1468 to 1.1f, 1470 to .98f, 1472 to .9f, 1475 to .85f,
                    1480 to .88f, 1488 to .97f, 1500 to 1f))
        }
        if (mode == StudioMode.Permission && f >= 2702) permission()
        if (mode == StudioMode.SG) {
            val places = listOf(Offset(-210.5f,12.5f),Offset(-184.5f,-105.5f),Offset(-80.5f,-169.5f),Offset(91.5f,-182.5f),Offset(177.5f,-96f),Offset(204f,27f))
            val delays = listOf(0,4,2,4,6,3)
            scan.readings(now).forEachIndexed { i, reading ->
                val age = scanFrame-delays[i]
                val out = age.travel()
                translate(places[i].x*out,places[i].y*out) { flying(age) { gauge(reading,age) } }
            }
        } else {
            val travel = scanFrame.travel()
            val compact = mode == StudioMode.Paralyzer || mode == StudioMode.Eliminator || mode == StudioMode.Warning || mode == StudioMode.Zero
            val home = when {
                heavy -> Offset(183f+2.6f*sway(now/2f,6f),-19f+2f*sway(now/2f,7f))
                compact -> Offset(196f,-65f)
                else -> Offset(178f,-70f)
            }
            val gaugeScale = if (compact) .82f else 1f
            translate(home.x*travel,home.y*travel) {
                scale(gaugeScale,origin) { flying(scanFrame) { gauge(scan.readings(now).firstOrNull().orEmpty(),scanFrame) } }
            }
        }
    }

    /** How long the sight has been reading the target again. Negative if it isn't. */
    val rereading = if (rescan == null) -1 else rescan+(if (scan.change != null && f < scan.change.at+LATER) scan.change.lead else LATER)

    /** The bright arc that runs around the reticle while a target is being read again. */
    fun sweep() {
        // It grows from the bottom at a constant rate, turns white once complete, and fades.
        if (rereading <= 0 || rereading > 40) return
        arc(rereading*5.14f,rereading.ramp(35,38),1-rereading.ramp(38,41))
    }

    fun arc(reach: Float, white: Float, alpha: Float) = min(180f,reach).let { ring(34.5f,lerp(teal,frost,white).copy(alpha),6.5f,90f-it,it) }

    /** The sight finds a new target and reads it: a diamond and four beams close in on the mark, then the arc fills. */
    fun lockOn(share: Float) = translate(wander.x,wander.y) {
        // A longer wait only slows the arc.
        val t = scanFrame+wait
        val size = t.track(-43 to 63f, -41 to 47f, -40 to 33f, -39 to 18f)
        fun diamond(r: Float, color: Color, width: Float) = line(color,-r,0f,0f,-r,r,0f,0f,r,-r,0f,0f,-r,width=width)
        if (t in -43..-39) diamond(size,cyan.copy(.85f*share),1.8f)
        // The mark waits in teal and turns red through violet.
        if (t in -43..-39 || t == -44 && scan.last == null) diamond(7f,(if (t < -39) cyan else violet).copy(share),3.4f)
        if (t in -41..-37) {
            val inner = t.track(-41 to 138f, -40 to 100f, -39 to 66f, -38 to 32f, -37 to 24f)
            val outer = t.track(-41 to 480f, -40 to 330f, -39 to 230f, -38 to 87f, -37 to 60f)
            repeat(4) { rotate(it*90f,origin) {
                drawLine(cyan.copy(t.track(-39 to .9f, -37 to .4f)*share),Offset(outer,0f),Offset(inner,0f),t.track(-39 to 2f, -37 to .8f),pathEffect=PathEffect.dashPathEffect(floatArrayOf(34f,9f,14f,9f)))
            } }
        }
        // The rest keeps the reticle's size.
        scale(SNUG*grip*SIGHT_SCALE,origin) {
            // A wide ring falls onto the reticle's own.
            if (t in -43..-32) for (side in listOf(0f,180f))
                ring(t.track(-38 to 101f, -36 to 66f, -35 to 56f, -34 to 48f, -32 to 41.5f),frost.copy(.7f*t.ramp(-44,-42)*share),1f,side-58f,116f)
            val fade = scanFrame.track(-4 to 1f, -2 to .7f, -1 to .3f, 0 to 0f)*share
            if (t >= -38) label("ANALYSE",-10.5f,44.2f,3.9f,cyan.copy(fade),10.5f,500)
            if (t > -31) arc(180f*(t+31)/(23.5f+wait),scanFrame.ramp(-6,-4),fade)
        }
    }

    /** The mark leaves the center to follow the target once the gauge is out, and returns for Eliminator's zoom or the next scan. */
    val hunt = target?.let {
        val away = it-wander
        away*(min(1f,INSIDE/max(1f,away.getDistance()))*scanFrame.ease(4,16)*(1-left.ease(0,3))*(if (mode == StudioMode.Eliminator) 1-scanFrame.ease(68,77) else 1f))
    } ?: origin

    /** A sight whose mark follows its target, [at] some distance from the center, shows its inner rings only while it reads. Others have no [at]. */
    fun reticle(alpha: Float, thin: Float, marked: Boolean, at: Offset?) {
        scale(grip*SIGHT_SCALE,origin) { outline(alpha,thin*SIGHT_SCALE,at) }
        if (!marked) return
        val mark = if (mode == StudioMode.Permission) teal else scarlet
        translate(at?.x ?: 0f,at?.y ?: 0f) {
            line(mark.copy(.25f*alpha),-7f,0f,0f,-7f,7f,0f,0f,7f,-7f,0f,0f,-7f,width=3.4f)
            line(mark.copy(alpha),-7f,0f,0f,-7f,7f,0f,0f,7f,-7f,0f,0f,-7f,width=1.3f)
        }
    }

    /** The reticle without its mark. */
    fun outline(alpha: Float, thin: Float, at: Offset?) {
        val white = frost.copy(alpha)
        val dim = frost.copy(.6f*alpha)
        // Everything is wider while a target is being read again.
        val wide = rereading.track(0 to 0f, 5 to 1f, 36 to 1f, 41 to 0f)
        val rings = if (at == null) 1f else maxOf(1-scanFrame.ramp(-3,0),wide,left.ease(0,3))
        if (rings > 0f) scale(if (wide > 0f) 1f else SNUG,origin) {
            ring(30.4f,dim.copy(dim.alpha*rings),.7f/thin)
            ring(29.3f,white.copy(alpha*rings),1.3f/thin,90f,180f)
            ring(27.6f,dim.copy(dim.alpha*rings),.6f/thin,100f,60f)
            line(white.copy(alpha*rings),0f,-37.5f,0f,-30f,width=.9f/thin)
            line(white.copy(alpha*rings),0f,37.5f,0f,30f,width=.9f/thin)
        }
        // The arcs on either side always stay.
        for (side in listOf(0f,180f)) ring(36.5f+5f*wide,white.copy(alpha*(.75f+.25f*rings)),.9f/thin,side-46f+10f*wide,92f-20f*wide)
        mirror {
            line(white,17f,47.4f,9f,47.4f,width=1.4f/thin)
            line(white.copy(.8f*alpha),17.5f,47f,34.7f,28.7f,43.4f,28.7f,69.4f,4.4f,78f,4.4f,width=.75f/thin)
            line(white,71f,4.4f,78f,4.4f,width=1.4f/thin)
            line(teal.copy(.6f*alpha),45f,27.8f,70.6f,6f,78f,6f,width=.7f/thin)
            for (i in 0..2) drawLine(frost.copy(.28f*alpha),Offset(44f,i*7.3f),Offset(60f-i*4,i*7.3f),.5f/thin,
                pathEffect=PathEffect.dashPathEffect(floatArrayOf(1.6f,1f)))
        }
        for (side in listOf(-1f,1f)) line(dim,25f*side,39f,13f*side,39f,width=.6f/thin)
    }

    /** Four arrows pointing away from a solid core. [barbs] are the distances of their tips, and [tail] is where the shafts end. */
    fun arrows(barbs: List<Float>, size: Float, tail: Float, core: Float, tint: Color, width: Float = (tail*.02f).coerceIn(.7f,2.4f)) {
        repeat(4) { rotate(it*90f,origin) {
            line(tint,barbs.min(),0f,tail,0f,width=width)
            for (tip in barbs) line(tint,tip-size,-size,tip,0f,tip-size,size,width=width)
        } }
        drawPath(Path().apply { moveTo(-core,0f); lineTo(0f,-core); lineTo(core,0f); lineTo(0f,core); close() },tint)
    }

    fun crosshair() {
        val reach = scanFrame.track(78 to 73f, 79 to 54f, 80 to 44f, 81 to 38f, 83 to 34f, 85 to 30f,
            88 to 25f, 91 to 21f, 94 to 18f, 100 to 16f, 110 to 18f)
        val core = scanFrame.track(78 to 11f, 80 to 7f, 83 to 5f, 90 to 3f, 100 to 2f, 110 to 2.6f)
        val width = scanFrame.track(78 to 7f, 81 to 4f, 88 to 2.6f, 100 to 1.3f, 110 to 1.5f)
        val tips = listOf(reach)
        val tail = reach*1.46f
        arrows(tips,reach*.29f,tail,core,scarlet.copy(.2f),width*2.4f)
        arrows(tips,reach*.29f,tail,core,scarlet,width)
    }

    /** Light cracks outward from the sight just before Eliminator's zoom, and has left its center by the time that hits. */
    fun veins() {
        if (scanFrame !in 57..79) return
        val head = scanFrame.track(56 to 60f, 60 to 130f, 64 to 230f, 69 to 340f)
        val tail = scanFrame.track(67 to 0f, 71 to 32f, 76 to 62f)
        val shown = scanFrame.track(56 to 0f, 60 to .7f, 64 to .9f, 68 to 1.1f, 72 to 1.2f, 76 to 1.2f, 79 to 0f)
        field.veins.forEachIndexed { i, (strength, points) ->
            points.zipWithNext().forEachIndexed { j, (a, b) ->
                val r = a.getDistance()
                val lit = ((head-r)/40f).coerceIn(0f,1f)*((r-tail)/40f).coerceIn(0f,1f)
                // They are hairlines, faint except close to the sight and where a bright spot runs along them.
                val spark = max(0f,sin(i*2.1f+j*1.3f-scanFrame*.6f)).pow(6)
                val near = 1-.45f*((r-60)/120f).coerceIn(0f,1f)
                if (lit > 0f) drawLine(azure.copy(strength*(.55f+.32f*spark)*near*lit*shown),a,b,.5f)
            }
        }
    }

    /** The bright arcs close first. The arms overshoot while the side brackets are still coming in. */
    fun zoom() {
        crosshair()
        val arc = scanFrame.track(78 to 266f, 79 to 171f, 80 to 122f, 81 to 98f, 83 to 80f, 84 to 69f,
            85 to 62f, 86 to 53f, 88 to 48f, 90 to 42f, 93 to 40f, 94 to 43f, 96 to 57f, 98 to 64f,
            100 to 78f, 103 to 90f, 105 to 99f, 108 to 107f, 110 to 110f)
        val width = scanFrame.track(78 to 18f, 79 to 11f, 81 to 6f, 86 to 3f, 93 to 2f, 100 to 3.5f, 110 to 5f)
        val sideRadius = scanFrame.track(78 to 480f, 83 to 324f, 86 to 250f, 90 to 183f, 94 to 144f,
            98 to 123f, 103 to 110f, 108 to 114f, 115 to 115f)
        val tickRadius = scanFrame.track(78 to 380f, 81 to 246f, 85 to 180f, 88 to 138f, 90 to 121f,
            94 to 95f, 100 to 88f, 110 to 90f)
        for (side in listOf(0f,180f)) {
            ring(sideRadius,frost.copy(.06f),16f,side-41f,82f)
            ring(sideRadius,frost.copy(.15f),10f,side-40f,80f)
            ring(sideRadius-5f,teal.copy(.7f),1f,side-44f,88f)
            ticks(tickRadius,164,4.5f,frost.copy(.48f),.8f,side-81f,162f)
            ticks(tickRadius,16,4.5f,cyan.copy(.65f),1f,side-68f,136f)
            ring(tickRadius-5f,frost.copy(.8f),1.1f,side+45f,90f)
            for (i in 1..5) ring(arc,frost.copy(.08f*i),width*(3.6f-.5f*i),side+53f,74f)
            ring(arc,frost,width*.86f,side+53f,74f)
        }
        soft(scanFrame.track(78 to 2.5f, 82 to 0f)) { zoomArms() }
    }

    fun zoomArms() {
        // Measure the elbows and the inner tips separately so the arms stay at 45 degrees.
        val open = scanFrame.track(78 to 230f, 81 to 123f, 83 to 85f, 85 to 53f, 86 to 44f, 88 to 36f,
            90 to 24f, 91 to 16f, 93 to 8f, 94 to 5f, 95 to 10f, 96 to 15f, 98 to 20f, 100 to 29f,
            103 to 36f, 106 to 41f, 110 to 44f)
        val corner = scanFrame.track(78 to 460f, 81 to 260f, 83 to 194f, 85 to 148f, 86 to 126f, 88 to 109f,
            90 to 83f, 91 to 72f, 93 to 59f, 94 to 54f, 96 to 64f, 98 to 70f, 100 to 77f, 104 to 86f, 110 to 94f)
        val tip = scanFrame.track(78 to 140f, 83 to 80f, 85 to 46f, 88 to 22f, 90 to 7f, 93 to 0f, 94 to -2f,
            96 to 5f, 98 to 11f, 100 to 22f, 104 to 34f, 110 to 38f)
        val height = corner+open-tip
        val stroke = scanFrame.track(78 to 15f, 83 to 9f, 88 to 6f, 94 to 4.5f, 102 to 3.5f, 110 to 4f)
        val end = corner+scanFrame.track(78 to 110f, 85 to 48f, 90 to 32f, 94 to 23f, 110 to 26f)
        mirror {
            line(cyan.copy(.2f),tip,height,corner,open,end,open,width=stroke*2)
            line(cyan,tip,height,corner,open,end,open,width=stroke)
            line(aqua.copy(.6f),tip,height-5f,corner-2f,open-3f,end,open-3f,width=.9f)
            line(frost.copy(.85f),end+15f,open,end-8f,open,end-23f,open-15f,width=1f)
            if (tip > 0f) line(frost.copy(.8f),tip,height,0f,height,width=1.5f)
        }
        // The range scale and fine guide lines come to rest independently of the arms.
        val guides = scanFrame.track(78 to 4.8f, 81 to 2.6f, 85 to 1.8f, 88 to 1.5f, 90 to 1.28f,
            94 to 1.12f, 100 to .98f, 106 to 1f)
        scale(guides,origin) { zoomGuides() }
        // The small dial rides the upper right arm through the rebound.
        translate(corner-.36f*open,-open) {
            scale(guides,origin) {
                drawCircle(frost.copy(.68f),10.5f,origin,style=Stroke(1f))
                drawCircle(frost.copy(.4f),9f,origin,style=Stroke(.6f))
                rotate(-24f,origin) {
                    for (i in -2..2) line(if (i == 0) scarlet else fine,-2f,i*2.6f,2f,i*2.6f,width=.8f)
                }
            }
        }
    }

    fun zoomGuides() {
        mirror {
            line(frost.copy(.7f),75f,0f,62f,13f,55f,13f,width=.9f)
            line(frost.copy(.7f),113f,38f,75f,0f,width=.9f)
            line(fine,61f,61f,49f,49f,38f,44f)
            line(fine,115f,115f,95f,95f,width=1.2f)
            line(fine,90f,80f,77f,80f,77f,73f)
        }
        line(frost.copy(.65f),-127f,-78f,-135f,-78f,-135f,78f,-127f,78f)
        for (i in -4..4) line(fine,-135f,i*15f,if (i%2 == 0) -131f else -133f,i*15f)
        label("ZOOM",-135f,-84f,3.5f,right=-124f)
        line(teal,-127f,-3.5f,-130f,0f,-127f,3.5f,width=1.2f)
        label("×5",-125f,0f,5.6f,weight=500)
        label("TARGET LOCK SYSTEM",84f,0f,3.4f,right=122f)
    }

    /** One of SG's small sights, drawn large. Its arms, [open] from the axis, slide [apart] as it reaches its target. */
    fun lock(open: Float, apart: Float) {
        for (side in listOf(0f,180f)) {
            ring(94f,frost,6f,side+57.5f,65f)
            ticks(88f,200,7f,frost.copy(.2f+.4f*apart),1f,side-32f,64f)
        }
        mirror {
            val corner = 130.4f+(18.8f-open)*1.02f
            line(teal,20.5f,126.7f,corner,open,corner+35f,open,width=5.5f)
            line(frost.copy(.8f),corner+35f,open,corner+45f,open,width=2f)
            line(frost.copy(.6f),24f,116f,124f,18f,width=1.4f)
            // These cross on the axis.
            val cross = 47f+88f*apart
            line(frost.copy(.85f),cross+50f*(1-apart)+13f*apart,48f*(1-apart)+15f*apart,cross,0f,width=2.2f)
            line(frost.copy(.85f*apart),cross,0f,cross-49f,50f,cross-61f,50f,width=2.2f)
            line(frost.copy(.6f),43f,30f,82f,64f,width=1.6f)
            line(fine,112f,104f,124f,104f,124f,92f,width=1.4f)
            for (i in 0..8) line(fine.copy(.4f*apart),32f,i*7f,38f,i*7f,width=1.2f)
        }
        for (y in listOf(-126.7f,126.7f)) for (x in listOf(-20f,-5f,10f)) line(frost,x,y,x+10f,y,width=2.4f)
        label("TARGET LOCK SYSTEM",86f,0f,5f,fine,147f)
        drawCircle(Color(0xffd98a88).copy(.3f),15f,Offset(60f,-36f),style=Stroke(1.2f))
        if (apart > 0f) arrows(listOf(16f),7f,30f,2f,scarlet.copy(.35f*apart))
    }

    /** Six sights fall in on top of each other, then fan out onto their targets. */
    fun swarm() {
        val places = listOf(Offset(-88.5f,-2.5f),Offset(-93f,-44.5f),Offset(-33.5f,-77.5f),Offset(34f,-78f),Offset(74.5f,-33.5f),Offset(95.8f,8.5f))
        val starts = listOf(2149,2152,2153,2151,2150,2151)
        if (f < 2118) return
        places.take(values.targets.size).forEachIndexed { i, place ->
            val age = f-i*4/5+1
            if (age >= 2120) {
                val k = f-starts[i]
                val size = if (k <= 0) age.track(2120 to 14f, 2122 to 11f, 2125 to 7.5f, 2128 to 5.2f, 2131 to 3.65f, 2133 to 2.9f, 2134 to 2.57f, 2135 to 2.28f, 2136 to 2.02f, 2137 to 1.78f, 2138 to 1.56f, 2139 to 1.37f, 2140 to 1.18f, 2141 to 1.02f, 2142 to .87f, 2143 to .74f, 2144 to .61f, 2145 to .49f, 2146 to .38f, 2147 to .3f, 2148 to .258f)
                    else k.track(0 to .258f, 3 to .271f, 5 to .282f, 7 to .293f, 8 to .298f, 9 to .303f)
                val spread = k.track(0 to 0f, 1 to .03f, 2 to .08f, 3 to .155f, 4 to .24f, 5 to .33f, 6 to .42f, 7 to .51f, 8 to .6f, 9 to .69f, 10 to .77f, 11 to .84f, 12 to .9f, 13 to .955f, 14 to .99f, 15 to 1f)
                translate(place.x*spread,place.y*spread) {
                    scale(size,origin) { lock(if (k <= 0) age.track(2135 to -45f, 2141 to -30f, 2145 to -18f, 2149 to -8f) else k.track(0 to -8f, 9 to 18.8f),k.ramp(0,9)) }
                }
            }
        }
        // One barb closes in, and its last five positions stay visible behind it.
        fun tip(at: Int) = at.track(2118 to 101f, 2119 to 83f, 2120 to 73f, 2121 to 64.6f, 2122 to 58.7f, 2123 to 53.6f, 2124 to 47.2f, 2125 to 43f, 2126 to 39.4f, 2127 to 36.2f, 2128 to 33.5f, 2129 to 30.7f, 2130 to 28f, 2132 to 23.4f, 2134 to 19.7f, 2136 to 16.5f, 2138 to 14.7f, 2140 to 12.8f, 2142 to 10.1f, 2144 to 8.7f, 2146 to 7.3f, 2148 to 4.1f)
        if (f < 2150) translate(f.track(2123 to -1.8f, 2124 to -.9f, 2136 to -.9f, 2140 to -1.8f, 2148 to -.9f),f.track(2123 to -4.6f, 2136 to -4f, 2140 to -3.7f, 2148 to -1.4f)) {
            val tail = f.track(2122 to 148f, 2123 to 123f, 2124 to 105f, 2125 to 94f, 2126 to 85f, 2128 to 71f, 2130 to 60f, 2132 to 50f, 2134 to 42f, 2136 to 35f, 2138 to 31f, 2140 to 27f, 2142 to 22f, 2144 to 17f, 2146 to 14f, 2148 to 8f)
            arrows((max(2118,f-4)..f).map(::tip),.135f*tail,tail,
                f.track(2122 to 13.5f, 2123 to 12f, 2124 to 8.7f, 2126 to 6.9f, 2128 to 6f, 2130 to 5f, 2132 to 4f, 2134 to 3.2f, 2140 to 2.8f, 2144 to 1.4f),scarlet)
        }
    }

    fun destruct(size: Float) {
        soft(0f,f.track(1472 to 0f, 1474 to .1f, 1484 to 1f)) { hatching() }
        val outer = frost.copy(f.ramp(1454,1461))
        scale(size,origin) { for (side in listOf(0f,180f)) {
            ring(148f,outer.copy(outer.alpha*.16f),16f,side-64f,128f)
            ring(148f,outer,9f,side-64f,128f)
        } }
        scale(f.track(1458 to 5f, 1461 to 4.2f, 1465 to 3f, 1470 to 1.68f, 1475 to .93f, 1488 to .96f, 1500 to 1f),origin) {
            for (side in listOf(0f,180f)) ring(103f,scarlet,6.5f,side-39f,78f)
        }
        // The diagonals fly in first. The frame follows, blurred until it lands.
        scale(f.track(1453 to 8f, 1457 to 5.3f, 1459 to 4.55f, 1461 to 3.8f, 1466 to 2.2f, 1470 to 1.35f, 1474 to 1f),origin) { diagonals() }
        val landing = f.track(1462 to 3.3f, 1464 to 2.75f, 1466 to 2.25f, 1469 to 1.62f, 1470 to 1.35f, 1471 to 1.17f, 1472 to 1.06f, 1473 to .96f, 1474 to .88f, 1475 to .848f, 1476 to .851f, 1478 to .861f, 1480 to .879f, 1482 to .904f, 1484 to .929f, 1486 to .957f, 1488 to .982f, 1490 to 1f)
        soft(f.track(1463 to 5f, 1472 to 2.5f, 1476 to 0f),f.track(1462 to 0f, 1469 to .5f, 1472 to .6f, 1476 to 1f)) { scale(landing,origin) { blueprint() } }
    }

    fun diagonals() = mirror {
        line(frost.copy(.75f),46.7f,38f,107f,96f,150f,106f,width=.7f)
        line(frost.copy(.75f),56f,62f,104f,112f,width=.7f)
        drawCircle(scarlet,1.4f,Offset(46.7f,38f))
        drawCircle(scarlet,1.4f,Offset(56f,62f))
    }

    fun hatching() {
        ring(141f,scarlet,1f)
        ticks(133f,230,6f,scarlet.copy(.85f),2f,slant=1.5f)
        ring(131.5f,scarlet.copy(.7f),.7f)
        val words = "DESTRUCTION AREA"
        for (half in listOf(0f,180f)) {
            // Lettering that follows the ring.
            words.forEachIndexed { i, c -> rotate(half+(i-(words.length-1)/2f)*2.15f,origin) { label("$c",0f,-124f,5.5f,scarlet,weight=500,centered=true) } }
            ring(126f,scarlet.copy(.7f),.6f,half-124f,20f)
            ring(126f,scarlet.copy(.7f),.6f,half-76f,20f)
        }
        // Notched arcs creep around the ring.
        rotate(now*-.34f,origin) {
            for (a in listOf(310f,130f)) ring(140f,frost.copy(.8f),.8f,a+2f,40f)
            for (a in listOf(37f,130f,174f,217f,310f,354f)) rotate(a,origin) { line(frost.copy(.8f),140f,-4.5f,135f,0f,140f,4.5f,width=.8f) }
        }
    }

    fun blueprint() {
        for (side in listOf(0f,180f)) {
            ring(120f,scarlet.copy(.45f),.6f,side-45f,90f)
            ring(108f,frost.copy(.75f),.8f,side+50f,80f)
            ticks(110f,200,3f,frost.copy(.7f),.6f,side-38f,76f)
            ring(185.6f,frost.copy(.85f),.9f,side-35f,70f)
            for ((a,s) in listOf(-17f to "50",0f to "100",17f to "50")) {
                val angle = (side+a)*PI.toFloat()/180
                label(s,cos(angle)*200f,sin(angle)*186f,4f,frost.copy(.8f),centered=true)
            }
            // A labelled tab closes the gap between the white arcs.
            ring(154f,frost.copy(.8f),.8f,side+67f,46f)
        }
        for (y in listOf(-1f,1f)) {
            label("TARGET LOCK SYSTEM",-20f,145f*y,4f,frost.copy(.85f),20f)
            for (x in listOf(-1f,1f)) {
                line(frost.copy(.8f),60f*x,141.8f*y,60f*x,133f*y,width=.8f)
                for (i in 0..4) line(fine,(26f+i*4)*x,147f*y,(29f+i*4)*x,143f*y)
            }
        }
        mirror {
            line(frost,46.7f,82f,77.7f,82f,198f,20.6f,198f,0f,width=1f)
            for (y in listOf(114f,96f,78f)) line(fine,146f,y,172f,y)
            line(frost.copy(.85f),152f,107f,168f,107f,width=1f)
        }
        for (side in listOf(-1f,1f)) scale(side,1f,origin) {
            for (o in listOf(-178f,-172f)) line(frost,o,-6f,o+6,0f,o,6f,width=1.8f)
            line(fine,43f,0f,39f,0f)
        }
    }

    /** Blurs a gauge by its speed until it lands, [t] frames after it leaves the sight. */
    fun flying(t: Int, block: () -> Unit) = soft(if (t < 5) t.track(-3 to 2f, 3 to 4f, 5 to 1f) else 0f,area=Rect(-90f,-90f,90f,90f),block=block)

    /**
     * The blurred reflection of a gauge's border on the glass behind it, a little to the left and below. Outside the gauge it is
     * a bright crescent, and it shows faintly through the dial on the other side.
     */
    fun reflection(t: Int, color: Color) {
        // It flashes white as the border closes, then cools while it slides out from behind.
        val shown = t.track(25 to 0f, 26 to .9f, 30 to 1f, 40 to .8f)
        if (shown <= 0f) return
        val light = lerp(Color.White,Color(0xffa3b6ff),t.ramp(27,40))
        translate(t.track(26 to -9f, 31 to -12f, 44 to -14.3f),t.track(26 to 2f, 44 to 5f)) {
            // Only its sides catch the light, the right one less. The gauge's color shows in the left one and runs on below it.
            fun sides(r: Float, width: Float, tint: Color, right: Float, below: Float = 0f) {
                val off = tint.copy(0f)
                val dim = tint.copy(tint.alpha*right)
                val brush = Brush.sweepGradient(0f to dim, .08f to dim, .135f to off, .36f-below to off, .41f to tint, .58f to tint, .65f to off,
                    .86f to off, .92f to dim, 1f to dim, center=origin)
                // Stacked strokes blur it across without a layer for each gauge.
                val steps = 5
                for (i in 1..steps) drawCircle(brush,r,origin,style=Stroke(width*i/steps))
            }
            sides(54f,8f,color.copy(.13f*shown),0f,.12f)
            sides(58f,5.5f,light.copy(.32f*shown),.45f)
            sides(50f,5.5f,light.copy(.26f*shown),.45f)
        }
        ring(60.4f,aqua.copy(.7f*shown),1f,126f,46f)
    }

    /**
     * What surrounds a gauge while its reading is enlarged: a comb of bars that slides out to its left, and a thin arc far around
     * it, which breaks into dashes that shrink to nothing. Measured from the scans at 2:06, 24:43 and 50:07 in the film.
     * SG's gauges are too close together for it, and Decomposer's is too close to the sight.
     */
    fun halo(value: String, t: Int, color: Color, calm: Boolean) {
        if (t !in 48..74 || value.isEmpty() || value.isWord() || mode == StudioMode.SG || mode == StudioMode.Decomposer) return
        val shown = t.track(47 to 0f, 48 to .12f, 49 to .4f, 50 to .85f, 51 to 1f, 66 to .9f, 71 to .6f, 73 to .35f, 75 to 0f)
        // Warnings shift in hue from the top of the comb to its bottom.
        val (top,middle,bottom) = when {
            values.color != null || color == frost -> listOf(color,color,lerp(color,Color.White,.25f))
            calm -> lerp(teal,aqua,.4f).let { listOf(it,it,aqua) }
            mode == StudioMode.Eliminator -> listOf(Color(0xff4a36e8),Color(0xffa02ce6),Color(0xfff028b4))
            else -> listOf(Color(0xffe628c8),Color(0xfff02864),Color(0xffff8264))
        }
        val spine = t.track(48 to -56f, 49 to -58f, 50 to -65f, 51 to -66.7f, 60 to -67.2f, 73 to -71f)
        val height = t.track(48 to .4f, 49 to .6f, 50 to .95f, 51 to 1f)
        // Zero's is barely there.
        val strength = shown*(if (mode == StudioMode.Zero) .45f else 1f)
        val rows = 33
        for (i in 0 until rows) {
            // Together they fill the gap beside the dial, and only their tips flicker.
            val reach = i.track(0 to 6f, 3 to 8.5f, 6 to 13.5f, 9 to 17.5f, 12 to 17f, 16 to 13f, 20 to 10.5f, 26 to 11f, 30 to 10f, 32 to 7f)
            val length = reach*(.94f+.05f*sin(i*2.4f)+.05f*sin(now*.45f+i*1.9f))
            val down = i/(rows-1f)
            val tint = if (down < .4f) lerp(top,middle,down/.4f) else lerp(middle,bottom,(down-.4f)/.6f)
            val y = (-61f+i*2.3f)*height
            drawRect(tint.copy(.5f*strength),Offset(spine,y),Size(length,1.5f*height))
            drawRect(tint.copy(.6f*strength),Offset(spine,y),Size(length*.88f,2.3f*height))
        }
        // The arc isn't centered on the gauge. Both its ends have a notch and fade out beyond it.
        val center = Offset(37.5f,12.5f)
        val bounds = Rect(center,134f)
        val path = Path().apply {
            arcTo(bounds,163f,11.6f,true)
            lineTo(-89f,16.6f)
            arcTo(bounds,182.6f,84.6f,false)
            lineTo(40.5f,-111f)
            lineTo(50f,-121f)
        }
        val light = (if (calm) lerp(color,Color.White,.65f) else color).let { it.copy(.85f*shown) }
        val off = light.copy(0f)
        val brush = Brush.sweepGradient(0f to off, .453f to off, .485f to light, .69f to light, .77f to off, 1f to off, center=center)
        val dash = 9f*t.track(51 to 1f, 53 to .93f, 57 to .8f, 60 to .62f, 65 to .45f, 68 to .32f, 71 to .15f, 74 to .06f)
        // It bursts out of the dial as a blur.
        soft(t.track(48 to 5f, 49 to 4f, 50 to .6f, 51 to 0f),area=Rect(-115f,-135f,65f,60f)) {
            scale(t.track(48 to .6f, 49 to .75f, 50 to .96f, 51 to 1f),origin) {
                drawPath(path,brush,style=Stroke(t.track(48 to 5f, 49 to 4f, 50 to 1.2f, 51 to 1f),
                    pathEffect=if (t <= 51) null else PathEffect.dashPathEffect(floatArrayOf(dash,9f-dash))))
            }
        }
    }

    /** A gauge [t] frames after it leaves the sight. */
    fun gauge(score: String, t: Int) {
        if (t < -2) return
        val decompose = mode == StudioMode.Decomposer
        val color = values.color ?: when (mode) {
            StudioMode.Zero -> frost
            StudioMode.Eliminator -> purple
            StudioMode.Warning -> if (alarmed) scarlet else teal
            StudioMode.Permission -> ink
            else -> scarlet
        }
        // These readings call for nothing, so they stay white.
        val calm = color == frost || values.color == null && mode == StudioMode.Warning && !alarmed
        val closed = t.ramp(30,31)
        drawCircle(Color.Black.copy(.5f*closed),56f,origin)
        reflection(t,color)
        halo(score,t,color,calm)
        val shown = t.track(-3 to 0f, -2 to .12f, -1 to .3f, 0 to .5f, 2 to .7f, 5 to 1f)
        // A solid wheel with long spikes, which hollows out from the center once the result is known.
        val inner = t.track(15 to 0f, 16 to 4f, 19 to 14f, 21 to 26f, 24 to 40f, 26 to 49f, 31 to 53f, 34 to 53.2f)
        val outer = t.track(-4 to 1f, -2 to 5f, 0 to 12f, 4 to 28f, 5 to 36f, 8 to 41f, 12 to 45f, 16 to 47f, 22 to 50f, 25 to 55f, 26 to 57.5f, 30 to 57f, 34 to 55.9f)
        val rough = t.track(-2 to 1.5f, 0 to 5f, 4 to 11f, 5 to 14f, 8 to 17f, 16 to 19f, 20 to 17f, 22 to 14f, 24 to 10f, 25 to 6f, 26 to 3.2f, 34 to 2.2f)
        // Once open, the bars share an outer radius and only reach inward.
        val even = t.ramp(24,28)
        val shortest = t.track(28 to 5f, 31 to 4f, 34 to 2f)
        val depth = t.track(28 to 3f, 34 to 3.4f, 60 to 3.9f)
        val pale = mode == StudioMode.Permission || mode == StudioMode.Zero
        // It holds every color until the result is known, listed clockwise from the right. Then it warms, and settles on the gauge's own.
        val wheel = listOf(0xffd2dc3c, 0xffb4d23c, 0xff78c878, 0xff468cd2, 0xff7850d2, 0xffd22896, 0xffdc3c5a, 0xffe69646).map(::Color)
        val flare = when {
            mode == StudioMode.Permission -> listOf(0xffeedc62, 0xffd2ee8c, 0xffc4ece0, 0xff7c8ce6, 0xffb4a0ea, 0xffd8a0d0, 0xfff4c090, 0xfff2d074)
            // Nothing to warn of: the wheel only fades.
            pale -> listOf(0xffdce28c, 0xffcddc8c, 0xffaad7b4, 0xff8cb4dc, 0xffaa96dc, 0xffdc82be, 0xffe18ca0, 0xffe6b996)
            mode == StudioMode.Warning && !alarmed -> listOf(0xff78d282, 0xff64d296, 0xff3cc8b4, 0xff32aad2, 0xff3c82d2, 0xff5078d2, 0xff50a0c8, 0xff64c8a0)
            mode == StudioMode.Eliminator -> listOf(0xffd07896, 0xffa050c8, 0xff6e46e6, 0xff5a28dc, 0xff8c14d2, 0xffa014be, 0xffbe28a0, 0xffd05a8c)
            else -> listOf(0xffe69632, 0xffe68c32, 0xffd25a3c, 0xffb42850, 0xffbe1e50, 0xffc81e46, 0xffdc2837, 0xffe66e2d)
        }.map(::Color)
        val warmed = t.ramp(15,17)
        val cooled = t.ramp(17,22)
        if (!decompose || t < 32) repeat(360) { i ->
            val angle = i*1f
            val turn = angle*PI.toFloat()/180
            // Each spike flickers in place; the ring itself does not turn.
            val noise = sin(turn*9)*.3f+sin(turn*23+1)*(.25f+.2f*sin(now*.21f+i*.7f))+sin(turn*61+1)*(.2f+.2f*sin(now*.33f+i*1.9f))+sin(turn*143)*.25f
            val clump = .5f+.22f*sin(turn*5+now*.11f)+.18f*sin(turn*11-now*.155f+1)+.1f*sin(turn*23+now*.24f)+.08f*sin(i*2.4f)
            val start = lerp(around(wheel,angle),around(flare,angle),warmed)
            // The longest spikes point up to the left, to the right, and down to the right.
            val lobe = listOf(0f to 14f, 62f to 9f, 184f to 12f, 230f to 16f).maxOf { (at, wide) -> exp(-((angle-at+540).mod(360f)-180).pow(2)/(2*wide*wide)) }
            val spike = noise*rough*(1-even)*(if (noise > 0f) .7f+.9f*lobe else 1f)
            rotate(angle,origin) {
                drawLine(lerp(start,color,cooled).copy(if (decompose) 1-t.ramp(22,32) else shown),
                    Offset(max(0f,inner+(outer-shortest-depth*clump-inner)*even-noise*rough*(if (t < 28) .35f else 1f)*(1-.85f*even)),0f),
                    Offset(min(82f,outer+spike),0f),(.25f+outer*.011f)*(1-.25f*even))
            }
        }
        // Two arcs above and below grow in with the gauge and hold while the ring swells past them.
        val grown = t.travel()
        val fade = shown*t.track(24 to 1f, 26 to .5f, 28 to 0f)
        if (fade > 0f) scale(grown,origin) {
            for (a in listOf(-135f,45f)) ring(54f,frost.copy(fade),2.4f,a,90f)
            ring(54f,aqua.copy(.7f*fade),.8f,120f,60f)
            ring(53f,frost.copy(.12f*fade),.6f)
        }
        // A plate behind the text dims whatever it covers, except the box that flares in a first scan.
        val plate = t.ramp(30,31)
        if (again) flash(score,t,color,calm)
        drawRoundRect(Color.Black.copy(.35f*plate),Offset(-43.4f,-32.8f),Size(95.4f,64.8f),CornerRadius(3f))
        if (!again) flash(score,t,color,calm)
        // The outer border fades in oversized, then closes onto the ring with its arrows.
        val border = t.track(25 to 0f, 26 to .85f, 28 to 1f)
        if (border > 0f) scale(t.track(25 to 1.2f, 26 to 1.16f, 28 to 1.11f, 29 to 1.06f, 30 to 1.02f, 31 to 1f),origin) {
            for (q in 0..3) ring(58f,frost.copy(border),1.2f,q*90f+7f,76f)
            ring(61.5f,frost.copy(.22f*border),.6f)
            for (a in listOf(0f,90f,180f,270f)) rotate(a,origin) {
                val tint = if (decompose) teal else lerp(teal,coral,if (mode == StudioMode.Permission) turned else 0f)
                line(tint.copy(border),59f,-5.5f,55f,0f,59f,5.5f,width=2.2f)
                line(tint.copy(.6f*border),62f,-5.5f,58f,0f,62f,5.5f,width=.6f)
            }
        }
        if (t < 16) return
        brackets(-43.4f,-32.8f,52f,32f,4.5f,frost.copy(plate))
        val mark = if (decompose) teal else if (mode == StudioMode.Permission) ink else aqua
        line(mark,-37.5f,-29f,-37.5f,-23.6f,width=2.1f)
        val title = if (decompose) "THREAT STATUS" else "CRIME COEFFICIENT"
        label(title,-35.2f,-26.4f,3.9f,right=-35.2f+(if (decompose) 35f else 43.6f),font=FontFamily.SansSerif)
        line(frost.copy(.18f),-40f,-4f,10f,-4f,width=.5f)
        line(frost.copy(.18f),-46f,1f,-15f,1f,width=.5f)

        val threshold = values.threshold.orEmpty()
        if (threshold.isNotEmpty()) {
            // OVER and the threshold are typed one after the other. Each digit makes the number flicker, and a box flares behind the last.
            if (t in 26..28) drawRect(teal.copy(t.track(26 to .85f, 28 to .5f)),Offset(-5f,-22f),Size(50f,25f))
            // Then they shrink together into the corner under the reading.
            val shrink = shrunk(t)
            val rolling = mode == StudioMode.Warning && threshold.length == 2 && threshold.all { it in '0'..'9' }
            val digits = if (rolling) warningThreshold(threshold,t) else threshold
            val typed = if (rolling) digits.length else (0..threshold.lastIndex).count { t >= typedAt(it,threshold.length) }
            val fresh = if (rolling) t == 23 else t < 26 && (0..threshold.lastIndex).any { t == typedAt(it,threshold.length) }
            val wide = min(50f,16.7f*threshold.length)
            scale(1-.78f*shrink,Offset(44.1f,14.9f)) {
                val tint = frost.copy(if (fresh) .45f else 1-.2f*shrink)
                val pitch = wide/threshold.length
                if (threshold.all { it in '0'..'9' }) numerals(digits.take(typed),47f-wide+pitch/2,.5f,21f*min(1f,pitch/14.4f),pitch,tint)
                else label(threshold,47f-wide,-10f,21f,tint,47f,500,FontFamily.SansSerif,typed=typed)
                label("OVER",-25f,-18f,5f,frost.copy(t.track(28 to .8f, 30 to .5f, 32 to .4f)),-8f,300,FontFamily.SansSerif,typed=t.track(15 to 0f, 16 to 1f, 17 to 2f, 19 to 3f, 20 to 4f).toInt())
            }
        }
        if (score.isNotEmpty() && t >= (if (score.isWord()) READING-1 else READING)) reading(score,t,color,calm)
        if (t < 48) return
        line(mark,-37.5f,10.3f,-37.5f,15.7f,width=2.1f)
        label("TARGET",-35.2f,13f,3.9f,right=-18.5f,font=FontFamily.SansSerif)
        val verdict = values.verdict
        val (sample,span) = if (decompose) "Eliminate Target" to 52.5f else "EXECUTION" to 35.8f
        // It is typed while the number finishes, then flares.
        val typed = ceil(verdict.length*t.ramp(54,59)).toInt()
        if (verdict.isNotEmpty() && t in 60..62) drawRect(teal.copy(t.track(60 to .75f, 62 to .5f)),Offset(-40.2f,19f),Size(extent(verdict,sample,span,88f,300,FontFamily.SansSerif)+3.2f,8f))
        fitted(verdict,sample,-38.6f,23f,5.2f,span,88f,weight=300,font=FontFamily.SansSerif,typed=typed)
    }

    /** When digit [i] of a threshold [length] digits long appears. The last one always comes at the same time. */
    fun typedAt(i: Int, length: Int) = if (length == 1) 25 else 20+5*i/(length-1)

    /** Clockwise interpolation between [colors] spaced evenly around the dial. */
    fun around(colors: List<Color>, degrees: Float): Color {
        val at = degrees/360f*colors.size
        val i = at.toInt()
        return lerp(colors[i%colors.size],colors[(i+1)%colors.size],at-i)
    }

    /** The box that flares behind a new reading. Teal first, then the gauge's color. */
    fun flash(value: String, t: Int, color: Color, calm: Boolean) {
        if (value.isEmpty() || value.isWord()) return
        val grade = !value.isNumber()
        val whole = if (grade) extent(value,"A+",39.3f,80f,500,FontFamily.SansSerif)*2.31f else 181f
        val full = if (mode == StudioMode.Eliminator) .65f else .5f
        if (again) {
            // Its right edge runs out while it brightens. Warning's stays teal.
            val shown = rescan!!.track(-9 to 0f, -8 to .05f, -7 to .2f, -6 to .37f, -5 to .6f, -4 to .8f, -3 to .9f, -2 to 1f, 9 to 1f, 10 to .68f, 11 to .4f, 12 to .21f, 13 to .07f, 14 to 0f)
            if (shown <= 0f) return
            val run = rescan+61
            val width = whole*run.track(53 to .47f, 54 to .62f, 55 to .735f, 56 to .835f, 57 to .918f, 58 to .97f, 59 to 1f)
            val turn = if (mode == StudioMode.Warning) 0f else run.track(55 to 0f, 56 to .1f, 58 to .7f, 59 to 1f)
            val fade = if (color == frost) run.track(59 to 1f, 69 to .78f) else 1f
            drawRect(lerp(teal,color,turn).copy(full*shown*fade),Offset(-37.4f,-47.5f),Size(width,49.8f))
            return
        }
        // A small one ends the first count.
        if (t in 48..49) drawRect(aqua.copy(t.track(48 to .85f, 49 to .3f)),Offset(-39f,-21f),Size(whole/2,25f))
        val wiped = t.track(55 to 0f, 56 to .1f, 58 to .55f, 59 to 1f)
        if (t in 56..59) drawRect(lerp(aqua,Color.White,.3f).copy(.92f),Offset(-37.4f,-47.5f),Size(whole*wiped,49.8f))
        // The gauge's color takes over and turns pinker to the right.
        val light = if (values.color != null || color == frost) color else when (mode) {
            StudioMode.Eliminator -> lerp(color,Color(0xffe878ff),.55f)
            StudioMode.Warning -> if (calm) lerp(aqua,Color.White,.45f) else lerp(color,Color(0xfff05078),.4f)
            else -> lerp(color,Color(0xfff05078),.4f)
        }
        // White and teal ones fade slowly, the others at once.
        val left = if (calm) t.track(64 to 1f, 68 to .75f, 71 to .3f, 73 to 0f) else t.track(68 to 1f, 69 to .55f, 70 to .35f, 72 to 0f)
        if (t in 60..72) drawRect(Brush.horizontalGradient(listOf(light,lerp(light,Color(0xffd250dc),if (calm) 0f else .6f)),-37.4f,whole-37.4f),
            Offset(-37.4f,-47.5f),Size(whole,49.8f),alpha=.92f*left)
        if (t in 60..73) brackets(-39.4f,-49.5f,whole-35.4f,4.3f,7f)
    }

    fun reading(score: String, t: Int, color: Color, calm: Boolean) {
        val sans = FontFamily.SansSerif
        val value = if (score.isNumber()) counting(score,counted(t)) else score
        // Grades are set large like numbers. Longer words snap on, blink off three times, and stay.
        val grade = !value.isNumber() && !value.isWord()
        if (value.isWord()) {
            val alpha = if (t in 34..45) (t-36).beat(4) else 1f
            val span = extent(value,"ERROR",41.9f,80f,500,sans)
            val cap = 10.6f*min(1f,span/extent(value,"ERROR",41.9f,Float.MAX_VALUE,500,sans)/.75f)
            label(value,-34.4f,-12.9f,cap,Color(0xffd80c0c).copy(alpha),-34.4f+span,500,sans)
            label(value,-34.4f,-12.9f,cap,Color(0xffd80c0c).copy(.25f*alpha),-34.4f+span,900,sans)
            return
        }
        // The reading doubles for its second count, flashes, then drops into the dial and blinks twice more.
        val size = if (again) rescan!!.track(-10 to 1f, -9 to 1.18f, -8 to 1.4f, -7 to 1.61f, -6 to 1.76f, -5 to 1.88f, -4 to 1.95f, 18 to 1.95f, 19 to 1.8f, 20 to 1.65f, 21 to 1.46f, 22 to 1.23f, 23 to 1.09f, 24 to 1.02f, 25 to 1f)
            else t.track(48 to 1f, 49 to 1.35f, 50 to 1.95f, 57 to 1.98f, 71 to 1.98f, 73 to 1.85f, 74 to 1.4f, 75 to 1f)
        val blink = when {
            again || calm -> 0f
            t in 69..76 -> t.track(68 to 0f, 69 to .4f, 70 to 1f)
            t == 79 || t == 81 -> 1f
            else -> 0f
        }
        // It is dim as long as it is large and colored.
        val dim = if (again || calm && t > 39) 1f else t.track(34 to 0f, 35 to .3f, 36 to .5f, 38 to .75f, 39 to 1f, 69 to 1f, 70 to .7f, 74 to .6f, 76 to .9f, 78 to 1f)
        val tint = if (calm) frost.copy(dim) else lerp(frost,lerp(color,Color.White,.2f),blink).copy(dim)
        val span = if (grade) extent(value,"A+",39.3f,80f,500,sans) else 0f
        // The first enlarged frame still shows the result of the small count underneath.
        if (t == 49 && !again && !grade) {
            soft(0f,.36f,Rect(-46f,-28f,58f,10f)) { reading(score,48,color,calm) }
        }
        val blur = if (again || grade) 0f else t.track(48 to 0f, 49 to 2.6f, 50 to 0f, 73 to 0f, 74 to 1.8f, 75 to 0f)
        soft(blur,area=Rect(-54f,-60f,157f,18f),upright=blur*.55f) {
            scale(size,Offset(-38f,5.8f)) {
                if (grade) label(value,-35.3f,-7.4f,22f,tint,-35.3f+span,500,sans)
                else if (value.contains('.')) {
                    val whole = value.substringBefore('.')
                    val part = value.substringAfter('.')
                    // Digits keep their pitch until the number outgrows the dial.
                    val pitch = min(17.8f,53.4f/whole.length)
                    val tail = min(11.8f,23.6f/part.length)
                    numerals(whole,20.3f-pitch*(whole.length-.5f),2.9f,min(24f,1.45f*pitch),pitch,tint)
                    drawRect(tint,Offset(23f,-1.3f),Size(4.2f,4.2f))
                    numerals(part,27.3f+tail/2,2.9f,min(15.6f,1.45f*tail),tail,tint)
                } else {
                    val pitch = min(17.8f,78f/value.length)
                    numerals(value,43f-pitch*(value.length-.5f),2.9f,min(24f,1.45f*pitch),pitch,tint)
                }
            }
        }
    }

    /** Permission's warning text, drawn over everything else in the center. */
    fun permission() {
        // The corners slide apart, then the words rise out of the baseline.
        val c = Color(0xfff81010)
        val edge = f.track(2703 to 0f, 2704 to 18f, 2705 to 60.5f, 2706 to 111f, 2707 to 155f, 2708 to 172f)
        if (edge > 0f) for ((blur,width) in listOf(3f to 2.4f, 0f to 1.4f)) soft(blur,area=Rect(-185f,25f,185f,117f)) {
            for (x in listOf(-1f,1f)) translate(edge*x,71f) { scale(x,1f,origin) {
                for (y in listOf(-35f,35f)) {
                    val inward = if (y < 0) 1f else -1f
                    line(c,-12f,y,0f,y,0f,y+7f*inward,width=width)
                    drawCircle(c,width*.6f,Offset(-17f,y))
                    drawCircle(c,width*.6f,Offset(0f,y+9.5f*inward))
                }
                line(c,0f,-1.8f,0f,1.8f,width=width)
            } }
            for (y in listOf(36f,106f)) line(c,-5.5f,y,5.5f,y,width=width)
        }
        if (f < 2710) return
        val sunk = f.track(2710 to 39.5f, 2711 to 21.6f, 2712 to 6.5f, 2713 to 0f)
        clipRect(-200f,-40f,200f,98.8f) {
            soft(4f,area=Rect(-170f,40f,170f,102f)) { fitted(values.notice,"Need Permission",-1f,71f+sunk,30f,308f,330f,c,500,FontFamily.SansSerif,centered=true) }
            fitted(values.notice,"Need Permission",-1f,71f+sunk,30f,308f,330f,c,500,FontFamily.SansSerif,centered=true)
        }
    }
}
