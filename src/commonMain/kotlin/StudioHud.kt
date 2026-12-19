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
private val teal = Color(0xff55c5cb)
private val frost = Color(0xfff4ffff)
private val scarlet = Color(0xffea321f)
private val coral = Color(0xffff4b45)
private val violet = Color(0xffa52ee0)
private val amber = Color(0xfff5a623)
private val tick = Color(0xff2b3a4e)
private val origin = Offset.Zero
private val canvas = Rect(-440f,-248f,440f,248f)

// The bundled Roboto Condensed is its italic cut; this shears it upright.
private val upright = Matrix().apply { values[Matrix.SkewX] = .21f }

/**
 * Standalone 16:9 overlay inspired by UI Studio's Dominator compilation. It reports [values] in the style of [mode].
 * Changing [values] updates the display in place; changing [mode] plays the sequence again.
 */
@Composable
fun StudioHud(mode: StudioMode, modifier: Modifier = Modifier, startup: Boolean = true, values: StudioValues = mode.values) {
    val timer = remember(mode, startup) { Animatable(0f) }
    // Long enough for every update to play before the idle part repeats.
    val length = if (mode == StudioMode.Warning) max(60*STUDIO_FPS,updateFrame(values.updates.size)-mode.start) else 60*STUDIO_FPS
    LaunchedEffect(timer) {
        val duration = (if (startup) BOOT_FRAMES else 0) + length
        timer.animateTo(duration.toFloat(), tween(duration * 1000 / STUDIO_FPS, easing = LinearEasing))
        timer.animateTo(duration + 720f, infiniteRepeatable(tween(24000, easing = LinearEasing)))
    }
    StudioFrame(mode, modifier, values, lingering = null) {
        val elapsed = timer.value.toInt()
        if (startup && elapsed < BOOT_FRAMES) elapsed
        else mode.start + elapsed - (if (startup) BOOT_FRAMES else 0)
    }
}

/** Reports any crime [coefficient] in the mode it calls for. */
@Composable
fun StudioHud(coefficient: Double, modifier: Modifier = Modifier, startup: Boolean = true) =
    StudioHud(studioModeFor(coefficient), modifier, startup, studioValuesFor(coefficient))

/** [lingering] is the chapter whose sights are still fading when this one begins. */
@Composable
internal fun StudioFrame(
    mode: StudioMode, modifier: Modifier, values: StudioValues = mode.values,
    lingering: StudioMode? = StudioMode.entries.getOrNull(mode.ordinal-1), frame: () -> Int
) {
    val type = rememberTextMeasurer(512)
    val condensed = FontFamily(listOf(300, 400, 500).map {
        Font(Res.font.robotocondensed, FontWeight(it), variationSettings = FontVariation.Settings(FontVariation.weight(it)))
    })
    val layers = List(14) { rememberGraphicsLayer() }
    val field = remember { Field() }
    Canvas(modifier.fillMaxSize().semantics { contentDescription = "Dominator, ${mode.name} ${(if (mode == StudioMode.SG) values.targets else listOf(values.reading)).joinToString()}" }) {
        val factor = min(size.width/880f, size.height/495f)
        translate(center.x, center.y) {
            scale(factor, origin) {
                clipRect(-440f,-247.5f,440f,247.5f) {
                    val kit = Kit(type, condensed, layers, field)
                    StudioPanel(this, mode, values, frame(), kit).draw(lingering)
                }
            }
        }
    }
}

/** Seeded point clouds shared by every frame. */
private class Field {
    private val random = Random(42)
    val squares = List(111) { Offset(random.nextFloat()*880f, random.nextFloat()*495f) }
    // Background dot grid, outside the aperture only.
    val grid = buildList {
        for (i in -12..12) for (j in -10..10) {
            val p = Offset(i*38f-2f, j*25.4f+13f)
            if (p.getDistance() > 196f) add(p)
        }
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

private class Kit(val type: TextMeasurer, val condensed: FontFamily, val layers: List<GraphicsLayer>, val field: Field) {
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

private class StudioPanel(scope: DrawScope, val mode: StudioMode, val values: StudioValues, val f: Int, val kit: Kit) : DrawScope by scope {
    val time = f / STUDIO_FPS.toFloat()
    val field = kit.field
    val scanFrame = f - mode.scan
    val rescan = if (mode != StudioMode.Warning) Int.MIN_VALUE
        else values.updates.indices.map(::updateFrame).lastOrNull { f >= it-84 }?.let { f-it } ?: Int.MIN_VALUE
    // How far the interface has turned from its usual color to the alert color.
    val turned = when (mode) {
        StudioMode.Decomposer -> f.ramp(1523,1527)
        StudioMode.Permission -> f.ramp(2708,2713)
        StudioMode.Zero -> 1-f.ramp(2860,2885)
        StudioMode.Warning -> f.ramp(3481,3484)
        else -> 0f
    }
    val alert = if (mode == StudioMode.Decomposer) amber else coral
    val ink = lerp(aqua, alert, turned)
    val trim = if (mode == StudioMode.Decomposer) aqua else ink
    val fine = frost.copy(.4f)
    val wander = wander(mode,f)

    // DrawScope's transforms re-scope their receiver; these keep the panel's own helpers in reach.
    fun translate(x: Float, y: Float, block: () -> Unit) = withTransform({ translate(x,y) }) { block() }
    fun rotate(degrees: Float, pivot: Offset, block: () -> Unit) = withTransform({ rotate(degrees,pivot) }) { block() }
    fun scale(x: Float, y: Float, pivot: Offset, block: () -> Unit) = withTransform({ scale(x,y,pivot) }) { block() }
    fun scale(size: Float, pivot: Offset, block: () -> Unit) = scale(size,size,pivot,block)
    fun clipRect(l: Float, t: Float, r: Float, b: Float, block: () -> Unit) = withTransform({ clipRect(l,t,r,b) }) { block() }
    fun clipPath(path: Path, block: () -> Unit) = withTransform({ clipPath(path) }) { block() }

    /** Draws [block] through a layer covering only [area]; blurring the whole canvas is far too slow. */
    fun soft(blur: Float, alpha: Float = 1f, area: Rect = canvas, block: () -> Unit) {
        if (alpha <= 0f) return
        if (blur < .05f && alpha >= 1f || kit.used >= kit.layers.size) return block()
        val layer = kit.layers[kit.used++]
        layer.alpha = alpha
        layer.renderEffect = if (blur < .05f) null else BlurEffect(blur, blur, TileMode.Decal)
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

    fun draw(previous: StudioMode?) {
        if (f < 29) return
        val shade = when {
            f in 1340..1420 -> f.track(1345 to 0f, 1362 to .72f, 1368 to .78f, 1420 to 0f)
            f in 1806..1990 -> f.track(1808 to 0f, 1821 to 1f, 1955 to 1f, 1988 to 0f)
            f in 2394..2450 -> f.track(2395 to 0f, 2415 to .72f, 2421 to .75f, 2446 to 0f)
            else -> 0f
        }
        if (shade >= 1f) return
        val warm = if (mode == StudioMode.Decomposer) turned else 0f
        if (warm > 0f) drawRect(Brush.radialGradient(.26f to Color(0xff060101), .5f to Color(0xff3a0d08), 1f to Color(0xff7a1d10),
            center=origin, radius=500f), Offset(-440f,-248f), Size(880f,496f), alpha=warm)

        val focus = if (f in 238..328) f.track(238 to 0f, 247 to 1.3f, 319 to 1.3f, 326 to 0f) else 0f
        val bright = 1-.28f*focus
        ring(394f,lerp(aqua,coral,turned*(1-warm)).copy(.075f),107f)
        if (f >= 32) {
            // The outer ticks close in with the rings, hold, and open again.
            val spread = f.track(32 to 1.45f, 38 to 1.28f, 42 to 1.1f, 44 to .965f, 46 to .86f, 48 to .8f, 52 to .785f, 58 to .75f, 60 to .755f,
                62 to .8f, 64 to .86f, 66 to .91f, 68 to .945f, 70 to .97f, 72 to .988f, 76 to 1f)
            scale(spread,origin) {
                ticks(347f,300,30f,tick.copy(.34f*(1-warm*.6f)),3f)
                ticks(341f,300,3f,tick.copy(.55f*(1-warm*.6f)),3f)
                ticks(384f,250,62f,tick.copy(.42f*(1-warm*.6f)),3.6f)
            }
        }
        soft(focus,bright) { aperture() }
        if (f in 62..106) {
            // Grows fast and settles, then bursts past the viewer.
            val zoom = f.track(61 to 0f, 66 to .3f, 68 to .47f, 70 to .65f, 72 to .82f, 74 to .92f, 76 to .98f, 79 to 1.02f, 88 to 1.02f, 89 to 1.18f,
                90 to 1.62f, 91 to 2.42f, 92 to 3.6f, 93 to 4.9f, 94 to 6.9f, 95 to 9.5f, 96 to 12.3f, 97 to 16f, 98 to 21f, 100 to 33f, 102 to 50f)
            soft(0f,f.track(91 to 1f, 94 to .75f, 97 to .58f, 100 to .42f, 103 to .22f, 107 to 0f)) { scale(zoom,origin) { sibyl() } }
        }
        if (f in 91..330) wave((f-91)%30)
        if (f in 95..331) soft(focus*.4f,area=if (f < 180) canvas else Rect(-180f,-180f,180f,180f)) { activation() }
        if (f >= 170) {
            soft(focus,bright,Rect(-440f,-248f,-305f,-110f)) {
                translate(-372.6f,-178.7f) { scale(f.settle(166,180),origin) { position() } }
            }
            translate(60f*(1-f.settle(168,179)),0f) { menu() }
        }
        if (f >= 172) identity(focus)
        if (f >= 122) translate(-401f,0f) { scale(f.settle(121,127),origin) { sibyl() } }
        if (f in 240..325) settings()
        if (f >= 339) {
            val dock = f.track(369 to 0f, 370 to .08f, 371 to .2f, 372 to .34f, 373 to .47f, 374 to .61f, 375 to .76f, 376 to .88f, 377 to .96f, 379 to 1f)
            val grow = f.track(338 to 0f, 340 to .28f, 342 to .52f, 343 to .75f, 344 to .95f, 345 to 1.08f, 346 to 1.18f, 347 to 1.24f, 349 to 1.29f, 352 to 1.3f,
                369 to 1.3f, 372 to 1.33f, 374 to 1.2f, 376 to 1.08f, 378 to 1f)
            val spin = f.track(338 to -190f, 341 to -110f, 343 to -62f, 344 to -40f, 345 to -25f, 346 to -12f, 347 to -5f, 349 to 0f)
            translate(-339.6f*dock,137.5f*dock) {
                rotate(spin,origin) {
                    scale(grow,origin) { soft(1.5f*f.track(368 to 0f,372 to 1f,377 to 0f),area=Rect(-132f,-132f,132f,132f)) { globe() } }
                }
            }
        }
        if (f >= 372) dials()

        // A chapter's sights linger while the next one begins.
        val linger = when (mode) {
            StudioMode.Eliminator -> 1-f.ramp(988,1020)
            StudioMode.Decomposer -> 1-f.ramp(1348,1368)
            StudioMode.Permission -> 1-f.ramp(2400,2422)
            StudioMode.Zero -> 1-f.ramp(2858,2884)
            StudioMode.Warning -> 1-f.ramp(3252,3276)
            else -> 0f
        }
        val swapsReticle = mode == StudioMode.Decomposer || mode == StudioMode.Permission
        if (previous != null && linger > 0f) soft(0f,linger) {
            StudioPanel(this,previous,previous.values,f,kit).sights(swapsReticle)
        }
        if (f >= 450) soft(0f,if (swapsReticle && linger > 0f) (1-linger).pow(2) else 1f) { sights(true) }

        if (shade > 0f) drawRect(Color.Black.copy(shade),Offset(-440f,-248f),Size(880f,496f))
        if (f in 1523..1529) drawRect(Color.White.copy(f.track(1522 to 0f,1525 to .42f,1529 to 0f)),Offset(-440f,-248f),Size(880f,496f))
    }

    fun aperture() {
        if (f >= 38) drawPoints(field.grid,PointMode.Points,frost.copy(.2f),1f,StrokeCap.Round)
        // The rings collapse quickly, hold, then open and settle. The outermost never reopens; it grows from the collapse.
        val outer = f.track(34 to 1.55f, 38 to 1.25f, 41 to .85f, 43 to .77f, 44 to .79f, 46 to .87f, 48 to .92f, 50 to .957f, 52 to .98f, 56 to 1f)
        val inner = f.track(36 to 2f, 39 to 1.36f, 40 to 1.14f, 41 to .97f, 42 to .8f, 43 to .66f, 44 to .57f, 45 to .48f, 47 to .395f, 49 to .38f, 58 to .38f,
            60 to .47f, 62 to .58f, 64 to .69f, 66 to .77f, 68 to .84f, 70 to .895f, 72 to .925f, 74 to .95f, 76 to .968f, 80 to .985f, 88 to 1f)
        if (f >= 34) scale(outer,origin) {
            ring(253f,frost.copy(.75f),.8f)
            ticks(253f,180,-5f,frost.copy(.45f),.5f)
        }
        if (f >= 74) ticks(279f,450,11f,frost.copy(.5f*f.ramp(74,86)),.65f)
        if (f in 33..73) {
            val r = f.track(33 to 460f, 34 to 422f, 37 to 325f, 40 to 229f, 42 to 168f, 44 to 120f, 46 to 83f, 49 to 59f, 54 to 48f, 58 to 48f, 60 to 68f,
                62 to 110f, 64 to 159f, 66 to 225f, 68 to 301f, 70 to 384f, 72 to 450f)
            ring(r,trim.copy(.7f),1f)
            ring(r*.93f,trim.copy(.4f),.7f)
            repeat(6) { ring(r*1.01f,trim,2.4f,it*60f+f*5f,16f) }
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
        if (f >= 37) scale(inner,origin) {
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
        val r = age.track(0 to 10f, 3 to 106f, 5 to 178f, 7 to 239f, 9 to 293f, 11 to 339f, 14 to 397f, 16 to 429f, 18 to 457f, 22 to 506f)
        if (age > 21 || age < 2) return
        for (i in -20..20) {
            val y = r*i*.031f
            val x = sqrt(r*r-y*y)
            val half = 6f+r*.027f
            for (side in listOf(-x,x)) drawLine(aqua.copy(.78f),Offset(side-half,y),Offset(side+half,y),r*.0115f)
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
        val tint = lerp(Color(0xff2d6b6f),Color(0xff7c2a26),turned)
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
        val fade = 1-f.ramp(327,332)
        soft(0f,fade) {
            scale(f.settle(95,108)*(1-.07f*f.settle(168,180)),origin) { seal() }
            if (f >= 111) {
                // Two fast openings, each easing to a stop.
                val r = f.track(111 to 60f, 112 to 66f, 114 to 78f, 116 to 90f, 118 to 100f, 120 to 104f, 122 to 107f, 126 to 111f, 132 to 113f, 157 to 115f,
                    158 to 117f, 160 to 122f, 162 to 131f, 164 to 139f, 166 to 144f, 168 to 147f, 172 to 153f, 176 to 157f, 186 to 160f, 200 to 163f)
                val expand = ((r-64)/44).coerceIn(0f,1f)
                val widen = ((r-115)/48).coerceIn(0f,1f)
                ring(62+28*expand+12*widen,teal.copy(.8f),.7f)
                ring(57+26*expand+11*widen,fine,.8f,effect=PathEffect.dashPathEffect(floatArrayOf(.9f,1.4f)))
                for (side in listOf(0f,180f)) {
                    clipRect(-200f,-r*.62f,200f,r*.62f) { ring(r,ink,8+6*widen,side-45f,90f) }
                    val white = f.ramp(114,138)
                    val follow = if (f >= 140) r-8-4*widen else f.track(114 to 8f, 118 to 30f, 122 to 52f, 128 to 77f, 134 to 94f, 140 to 105f)
                    if (white > 0f) clipRect(-200f,-r*.31f,200f,r*.31f) { ring(follow,frost.copy(white),7+5*widen,side-30f,60f) }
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
            val x = f.track(92 to 450f, 94 to 391f, 96 to 340f, 98 to 296f, 100 to 262f, 102 to 231f, 104 to 206f, 106 to 183f, 110 to 148f, 114 to 122f, 118 to 99f,
                124 to 64f, 130 to 42f, 150 to 20f)
            val y = f.track(92 to -180f, 94 to -149f, 96 to -123f, 98 to -101f, 100 to -84f, 102 to -70f, 104 to -57f, 106 to -44f, 110 to -26f, 114 to -11f, 118 to -2f, 150 to 0f)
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
        val typed = ((f-137)*.82f).toInt()
        if (typed > 0) {
            val alpha = 1-f.ramp(167,174)
            scale(1+.4f*(1-alpha),origin) { label("INITIALIZING//",-81f,0f,18f,frost.copy(alpha),73f,300,FontFamily.SansSerif,typed=typed) }
        }
    }

    fun position() {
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
                if (lit(mode,f)) rotate(q*90f+35f,origin) { line(teal,36f,0f,48f,0f,width=2f) }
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

    fun menu() {
        val names = listOf("QT-01","QT-02","QT-03","SEARCH","ANALYSE")
        val step = when {
            f < 1066 -> 0f
            f < 1363 -> f.ease(1069,1083)
            f < 1553 -> 0f
            f < 1990 -> if (f < 1900) 2*f.ease(1554,1572) else 0f
            f < 2412 -> 0f
            else -> 4f
        }
        val base = step.toInt()
        val shift = step-base
        // Labels flicker on alternate frames while the list moves.
        val flicker = if (shift > .02f && shift < .98f && f%2 == 1) .45f else 1f
        val grow = .87f+.13f*f.ease(540,556)
        // Slot offset from the focused row: center x, center y, caps height, blur.
        val slots = listOf(
            listOf(436f,-28f,9f,1.6f), listOf(419f,-12f,13f,1.1f), listOf(397f,3.5f,17f,.5f), listOf(364f,33f,26.5f,0f),
            listOf(389.5f,64.6f,16f,.5f), listOf(437f,84f,13f,1.1f), listOf(452f,98f,9f,1.6f)
        )
        translate(400f,33f) { scale(grow,origin) { translate(-400f,-33f) {
            for (i in -2..3) {
                val at = (3-i+shift).coerceIn(0f,6f)
                val a = slots[at.toInt()]
                val b = slots[min(6,at.toInt()+1)]
                val (x,y,cap,blur) = List(4) { a[it]+(b[it]-a[it])*(at-at.toInt()) }
                val name = names[(base+i+10)%5]
                val word = name.length > 5
                val alpha = min(1f,min(at,6-at))*(if (i in -1..0) flicker else 1f)
                // Words keep one size; only the QT labels swell in focus.
                val size = if (word) min(cap,16f) else if (step == 4f) min(cap,17f) else cap
                // The ANALYSE menu sits further left than the QT one.
                val center = if (step != 4f) x else x+when (i) { 1 -> -26f; 0 -> -4f; -1 -> -11f; else -> -22f }
                val shown = if (blur > .05f) frost.copy(alpha*.9f) else frost.copy(alpha)
                val font = if (word) plain else stencil
                soft(blur,area=Rect(center-size*3.5f,y-size,center+size*3.5f,y+size)) { font.draw(this,name,center,y,size,shown,size*(if (word) name.length*.75f else 3.35f),true,1.6f) }
            }
        } } }
        line(frost,431f,29f,427f,33f,431f,37f,width=1.6f)
        line(frost,435f,30.5f,432.5f,33f,435f,35.5f,width=1.6f)
        if (step != 4f) brackets(363-53*grow,33-22*grow,363+53*grow,33+21*grow,5f,fine)
    }

    fun identity(blur: Float) {
        // Centered while it loads, then thrown down to the lower right.
        val x = f.track(330 to 0f, 332 to 3f, 333 to 12f, 334 to 34f, 335 to 72f, 336 to 108f, 337 to 138f, 338 to 165f, 339 to 200f, 340 to 223f, 341 to 243f,
            342 to 262f, 343 to 285f, 344 to 304f, 346 to 336f, 348 to 350f, 351 to 355.3f)
        val y = f.track(330 to 0f, 332 to 8f, 334 to 52f, 337 to 85f, 340 to 124f, 343 to 148f, 346 to 168f, 350 to 173.1f)
        val tilt = f.track(327 to 0f, 331 to 14f, 334 to 26f, 340 to 27f, 343 to 25f, 350 to 18f)
        val w = f.track(209 to 1f, 265 to .89f, 330 to .89f, 335 to .72f, 341 to .65f, 350 to .593f)
        val h = f.track(209 to 1f, 265 to .89f, 330 to .89f, 335 to .78f, 341 to .8f, 350 to .83f)
        val moving = f.track(330 to 0f, 336 to 1.4f, 344 to .8f, 350 to 0f)
        soft(max(blur,moving),area=Rect(x-150f,y-110f,x+150f,y+110f)) {
            // It opens out of the seal.
            val open = f.track(170 to .3f, 172 to .47f, 174 to .65f, 176 to .81f, 178 to .94f, 180 to .99f, 182 to 1f)
            translate(x,y) { rotate(tilt,origin) { scale(w*open,h*open,origin) { soft(0f,f.ramp(170,178),Rect(-150f,-110f,150f,110f)) { card() } } } }
        }
    }

    fun card() {
        fun marked(s: String, x: Float, y: Float) {
            line(ink,x,y-3.2f,x,y+3.2f,width=2f)
            label(s,x+3.6f,y,4.8f)
        }
        if (f in 200..208) drawRect(Color(0xff3f9a35).copy(.35f*(1-abs(f-204)/5f)),Offset(-128f,-74f),Size(256f,146f))
        translate(72.7f,10f) { scale(.85f,origin) { seal() } }
        val l = -137f
        drawPath(Path().apply {
            moveTo(l,-77.3f); lineTo(-22f,-77.3f); lineTo(-22f,-71f); lineTo(-24f,-70f); lineTo(-24f,-63f); lineTo(-22f,-62f)
            lineTo(-22f,-56.3f); lineTo(l+3,-56.3f); lineTo(l+3,-60f); lineTo(l,-61f); lineTo(l,-69f); lineTo(l+2,-71f); close()
        },lerp(teal,ink,turned))
        val officer = values.officer
        fitted("TSNo:${officer.serial}","TSNo:001568-003",-127f,-66.6f,9f,93f,100f,lerp(frost,Color(0xff3a0c08),turned*.6f),500)
        if (f < 178) return
        for (o in listOf(-5f,0f)) line(ink,o,-62.6f,o+4,-58.6f,o,-54.6f,width=2f)
        fitted("ID-CTRL:${officer.control}","ID-CTRL:0457",8f,-58.6f,8.6f,72f,108f)
        line(frost.copy(.85f),-117f,-46.9f,-117f+230f*f.ramp(177,183),-46.9f,width=.8f)
        line(frost,119f,-74f,128f,-74f,128f,-65f,width=1.6f)
        line(frost,-129f,63f,-129f,72f,-120f,72f,width=1.6f)
        line(frost,128f,63f,128f,72f,119f,72f,width=1.6f)
        if (f >= 184) fitted(officer.department,"CRIMINAL INVESTIGATION DEPARTMENT",-117f,-35f,8f,186f,230f)
        if (f >= 187) { marked("NAME",-115.5f,-20.6f); marked("ID",3f,-20.6f) }
        if (f >= 188) fitted(officer.name,"ARATA SHINDO",-116f,-9.8f,7.2f,58.3f,110f)
        if (f >= 189) fitted(officer.id,"00475-AEMS-47395-1",2f,-10.3f,6.4f,82f,114f)
        if (f >= 191) {
            marked("POSITION",-115.5f,10.8f)
            val title = if (mode == StudioMode.Warning && f >= 3270) officer.role else officer.formerRole
            val role = title.uppercase()
            val wide = min(130f,15.25f*role.length)
            if (!stencil.covers(role)) {
                fitted(title,"INSPECTOR",-116f,29.3f,18.4f,130f,130f,ink,500,FontFamily.SansSerif)
            } else if (f < 194) {
                // Letters arrive from the right, the next one always in flight.
                val landed = (f.track(190 to 0f, 191 to 2f, 192 to 4f, 193 to 6f, 194 to 8f)*role.length/9).toInt()
                val pitch = wide/max(1,role.length)
                for (i in 0..min(landed,role.lastIndex)) {
                    val at = if (i < landed) -116f+i*pitch else f.track(190 to 160f, 191 to 123f, 192 to 83f, 193 to 47f)
                    stencil.draw(this,role[i].toString(),at,29.3f,18.4f,ink,if (role[i] == 'I') null else pitch*.8f,glow=.2f)
                }
            } else {
                val picked = f.track(194 to 0f, 195 to .4f, 196 to .75f, 197 to .3f, 198 to 0f)
                if (f in 195..197) drawRect(lerp(teal,Color(0xffffd9d9),f.ramp(195,196)).copy(picked),Offset(-119f,17f),Size(wide+6f,24f))
                stencil.draw(this,role,-116f,29.3f,18.4f,ink,wide,glow=.2f)
            }
        }
        if (f < 194) return
        marked("HR",-115.5f,47.8f)
        label("BPM",-103f,48.4f,3.2f)
        val beat = Path().apply {
            moveTo(-117f,58.6f)
            for (i in 1..90) lineTo(-117f+i*1.42f,58.6f+sin(i*2.1f+time*3)*sin(i*.37f)*3.4f*(if (i > 86) 0f else 1f))
        }
        drawPath(beat,frost.copy(.6f),style=Stroke(.6f))
        val code = Random(7)
        var x = 18.7f
        while (x < 109f) {
            val bar = .5f+code.nextInt(3)*.6f
            drawRect(frost.copy(.55f),Offset(x,53.4f),Size(bar,8.6f))
            x += bar+.8f+code.nextInt(2)*.6f
        }
        label("TERS-00789-5687-22",67f,49f,3.2f,frost.copy(.8f),110f)
        label("0045-5598-3369-7781-1158",56f,65.3f,3.2f,frost.copy(.8f),110f)
    }

    fun settings() {
        val alpha = f.track(241 to 0f, 242 to .2f, 244 to .65f, 246 to 1f, 319 to 1f, 320 to .8f, 321 to .5f, 322 to .3f, 323 to .1f, 324 to 0f)
        val size = f.track(241 to .2f, 242 to .4f, 243 to .58f, 244 to .75f, 245 to .9f, 246 to 1f, 318 to 1f, 319 to .93f, 320 to .8f, 321 to .62f, 322 to .48f, 324 to .3f)
        soft(0f,alpha) { scale(size,origin) {
            drawRect(Color.Black.copy(.5f),Offset(-440f,18f),Size(434f,230f))
            if (f in 276..278 || f in 315..321) drawRect(Color(0xff3f9a35).copy(.45f*(if (f < 300) .6f else 1f)),Offset(-440f,18f),Size(434f,230f))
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
        val level = f.track(343 to 0f, 350 to .12f, 366 to .34f, 385 to .5f, 539 to .85f, 540 to .85f, 552 to .18f, 572 to .18f, 600 to .6f,
            636 to .85f, 750 to 1f, 985 to .85f, 1012 to .42f, 1040 to .45f, 1080 to .9f, 1345 to .95f, 1368 to .12f, 1523 to .28f,
            1527 to .5f, 1820 to .4f, 1955 to .05f, 1990 to .05f, 2100 to .35f, 2400 to .3f, 2446 to .85f, 2700 to 1f, 2715 to .75f,
            2855 to .6f, 2890 to .28f, 2970 to .5f, 3240 to .42f, 3300 to .85f, 3480 to 1f, 3486 to .85f)
        val green = f.track(345 to 1f, 540 to 1f, 560 to .6f, 640 to .15f, 1990 to .2f, 2100 to .5f, 2400 to .4f, 2446 to .7f)
        val warm = if (mode == StudioMode.Decomposer) turned else 0f
        val water = lerp(lerp(Color(0xff3fd3da),Color(0xff35d6a8),green),Color(0xffc98a1e),warm)
        val disc = Path().apply { addOval(Rect(origin,119f)) }
        drawCircle(Color.Black.copy(.72f),120f,origin)
        clipPath(disc) {
            drawCircle(Brush.radialGradient(.55f to Color.Transparent,1f to water.copy(.12f+.2f*level),center=origin,radius=120f),120f,origin)
            glow(Offset(-70f,85f),80f,Color(0xff1c5fb0).copy(.35f*(1-warm)))
            if (turned > 0 && warm == 0f) glow(Offset(-90f,0f),70f,coral.copy(.25f*turned))
            // The map turns under the fixed markers, left to right. It spins up quickly when the globe first opens.
            val turn = if (f < BOOT_FRAMES) f.track(340 to -40f, 346 to -18f, 352 to -7f, 360 to -1.5f, 370 to 0f)+(f-370).coerceAtLeast(0)*.065f
                else (f-mode.start-240)*.065f
            // Higher levels fuse the point cloud into bright landmasses.
            for ((x,y,r) in field.land) {
                val at = Offset(x,y).turned(turn)
                val edge = sqrt((1-at.getDistanceSquared()/14161f).coerceAtLeast(0f))
                glow(at,r*1.3f,water.copy((1.1f*(level-.2f).coerceAtLeast(0f)*min(1f,edge*3)).coerceAtMost(1f)))
            }
            drawPoints(field.dust.map { it.turned(turn) },PointMode.Points,water.copy(.3f+.6f*level),1.05f,StrokeCap.Round)
            drawPoints(field.coarse.map { it.turned(turn) },PointMode.Points,lerp(water,Color.White,.25f).copy(.45f+.5f*level),1.6f,StrokeCap.Round)
            if (warm < 1f) drawPoints(field.blue.map { it.turned(turn) },PointMode.Points,Color(0xff3d8fe0).copy((.2f+.3f*level)*(1-warm)),.9f,StrokeCap.Round)
            val halo = f.track(2420 to 0f, 2446 to .55f, 2860 to .6f, 2884 to 0f, 3270 to 0f, 3300 to .55f)
            val hot = if (warm > 0) lerp(aqua,Color(0xffff7a1f),warm) else lerp(aqua,coral,turned)
            val shown = f.ramp(341,349)
            for (p in field.nodes) {
                if (halo > 0f) glow(p,11f,hot.copy(halo*(1-.45f*turned)))
                drawCircle(hot.copy(if (halo > 0f) .85f else 1f),3.7f*shown,p)
            }
            for (p in field.sparks) drawCircle(hot,1.8f*shown,p)
            // Once a second, a ping spreads from the northern landmass.
            val ping = (beats(mode,f)+4).mod(30)
            drawCircle(frost.copy(.8f*(1-ping/30f)),3.3f*ping,Offset(40f,-77f),style=Stroke(.6f,pathEffect=PathEffect.dashPathEffect(floatArrayOf(1f,1.4f))))
        }
        ring(120.5f,frost,1.6f)
        ring(124.5f,fine)
        ring(127.5f,fine,.5f,200f,170f,PathEffect.dashPathEffect(floatArrayOf(1f,1.2f)))
        for (y in listOf(-1f,1f)) scale(1f,y,origin) {
            line(trim,-9f,-118f,0f,-112f,9f,-118f,width=2f)
            line(trim.copy(.6f),-9f,-114f,0f,-108f,9f,-114f,width=1f)
        }
        label("AREA",-72f,22.7f,6.6f,right=-51.5f)
        label("LEVEL",-72f,33f,6.6f,right=-48f)
        plain.draw(this,values.area.toString().padStart(2,'0'),-75.6f,58.8f,37.5f,frost,50f,stroke=1.7f)
        fitted("MODE:${values.areaCode}","MODE:00145A",-73f,86f,5.6f,48f,51f)
        line(frost,-20.6f,20.3f,-2.7f,20.3f,width=1f)
        val bar = 67f*level(mode,f)
        val fill = if (warm > 0) amber else if (mode == StudioMode.Permission) lerp(aqua,Color(0xffffc9c4),turned) else aqua
        drawRect(fill.copy(.9f),Offset(-20.6f,88f-bar),Size(18f,bar))
    }

    fun dials() {
        val held = mode == StudioMode.Decomposer && f < 1363
        val active = if (held || mode == StudioMode.Eliminator) 1 else if (mode == StudioMode.Decomposer) 2 else 0
        val progress = if (active == 0) 0f else if (held) 1f else if (active == 2) f.ease(1538,1551) else f.ease(1073,1088)
        val homes = listOf(Offset(356f,-173f),Offset(334f,-62f),Offset(412f,-58f))
        val sizes = listOf(1f,.47f,.56f)
        for (id in listOf(1,2,0)) {
            if (id != 0 && f < 392) continue
            val slot = (id-active+3)%3
            val home = androidx.compose.ui.geometry.lerp(homes[id],homes[slot],progress)
            val size = sizes[id]+(sizes[slot]-sizes[id])*progress
            // It tumbles open in the center, spinning down to upright, then swings out with the small ones in tow.
            val away = f.track(389 to 0f, 390 to .087f, 391 to .18f, 392 to .36f, 393 to .48f, 394 to .59f, 395 to .74f, 396 to .88f, 397 to .94f, 398 to .97f, 400 to 1f)
            val flat = f.track(373 to .38f, 374 to .47f, 375 to .54f, 376 to .6f, 377 to .68f, 378 to .75f, 380 to .86f, 382 to .93f, 385 to .98f, 388 to 1f)
            val grow = f.track(372 to .34f, 373 to .46f, 375 to .66f, 377 to .87f, 378 to .99f, 380 to 1.18f, 382 to 1.4f, 385 to 1.6f, 388 to 1.7f, 390 to 1.62f, 392 to 1.55f,
                394 to 1.3f, 396 to 1.15f, 398 to 1.05f, 400 to 1f)
            val spin = f.track(372 to 715f, 374 to 600f, 376 to 480f, 378 to 360f, 379 to 308f, 380 to 255f, 381 to 200f, 382 to 155f, 383 to 113f, 384 to 83f, 385 to 45f,
                386 to 18f, 387 to 6f, 388 to 0f)
            // Decomposer's swap turns the third dial over on its way across.
            val flip = if (id == 1 && active == 2) abs(cos(PI.toFloat()*progress)).coerceAtLeast(.15f) else 1f
            val blur = max(if (slot == 0) .75f*(1-progress)*(if (id == 0) 0f else 1f) else .75f,
                f.track(388 to 0f, 392 to 1.2f, 399 to 0f))
            val scale = if (id == 0) size*grow else size*f.settle(391,400)
            val reach = 92f*scale
            val x = homes[0].x*away+(home.x-homes[0].x)*(if (id == 0) 1f else f.ramp(391,398))
            val y = homes[0].y*away+(home.y-homes[0].y)*(if (id == 0) 1f else f.ramp(391,398))
            soft(blur,area=Rect(x-reach,y-reach,x+reach,y+reach)) {
                translate(x,y) {
                    scale(scale,scale*flat*flip,origin) { rotate(spin-12f*away,origin) { dial(id,active,slot == 0) } }
                }
            }
        }
    }

    fun dial(id: Int, active: Int, front: Boolean) {
        scale(.97f,1.03f,origin) {
            drawCircle(lerp(Color(0xff02090b),Color(0xff1a0604),turned).copy(.9f),68f,origin)
            glow(Offset(-14f,12f),62f,ink.copy(.17f))
            ring(62f,ink.copy(.55f),.7f)
            ring(66f,frost.copy(.8f),.8f)
            translate(-6f,0f) { ring(48f,fine,.5f,effect=PathEffect.dashPathEffect(floatArrayOf(.8f,.8f))) }
            translate(-5f,0f) { ring(56f,fine,.5f,effect=PathEffect.dashPathEffect(floatArrayOf(.8f,.8f))) }
            for (side in listOf(-50f,128f)) ticks(69f,150,3.4f,frost.copy(.9f),1f,side,94f,1.2f)
            rotate(time*7.5f,origin) {
                // Uneven bright segments. The white markers turn the same way, but faster.
                for ((start,sweep) in listOf(0f to 30f, 33f to 12f, 52f to 16f, 80f to 34f, 117f to 8f, 138f to 22f, 163f to 10f, 190f to 38f, 231f to 9f, 254f to 18f, 290f to 30f, 323f to 12f)) {
                    ring(74.5f,ink.copy(.22f),10f,start-1,sweep+2)
                    ring(74.5f,ink,6f,start,sweep)
                }
            }
            rotate(time*13.2f,origin) {
                for (a in listOf(20f,150f,205f,310f)) ring(66f,frost,4f,a,13f)
                for (a in listOf(80f,255f)) rotate(a,origin) { line(frost,60f,0f,66f,0f,width=2f) }
                ring(82f,fine,.6f,0f,50f)
                ring(82f,fine,.6f,170f,60f)
            }
        }
        label("SAFETY",-11f,-39f,6.4f,centered=true)
        val release = f >= mode.unlock && id == active || mode == StudioMode.Eliminator && f < mode.scan && id == 0
        label(if (release) "RELEASE" else "LOCK",-19f,-19.5f,10f,centered=true)
        brackets(-42f,-28f,4f,-11f,3f,fine)
        rotate(12f,origin) { scale(.2656f,origin) { translate(-324f,-187f) {
            val gun = listOf(paralyzer,eliminator,decomposer)[id]
            drawPath(gun,ink.copy(if (front) .09f else .45f),style=Fill)
            drawPath(gun,ink.copy(.16f),style=Stroke(9f))
            drawPath(gun,ink.copy(.75f),style=Stroke(1.9f,join=StrokeJoin.Round))
            if (id != 2) for (r in listOf(22f,14f)) drawCircle(ink.copy(.75f),r,Offset(295f,242f),style=Stroke(1.8f))
            if (id == 2) for (y in listOf(216f,276f)) line(Color(0xffffc83a).takeIf { turned > .5f } ?: ink,150f,y,230f,y-10,width=6f)
        } } }
        val name = listOf("NON-LETHAL PARALYZER","ELIMINATOR","DECOMPOSER")[id]
        val half = name.length*1.7f
        label(name,-25f-half,51.9f,6f,ink.copy(.9f),-25f+half)
        line(frost,-5f,61f,0f,57f,5f,61f,width=1.6f)
    }

    fun sights(center: Boolean) {
        val drift = if (mode == StudioMode.SG) origin else wander
        val entrance = f.track(449 to 0f, 450 to .15f, 451 to .3f, 452 to .43f, 453 to .6f, 454 to .75f, 455 to .86f, 456 to .95f, 458 to 1f)
        if (center) translate(drift.x,drift.y) {
            // Eliminator and Decomposer replace the reticle by flying through it.
            val cue = when (mode) {
                StudioMode.Eliminator -> f-1051
                StudioMode.Decomposer -> f-1442
                else -> -1
            }
            val through = cue.track(0 to 1f, 3 to 1.2f, 5 to 1.5f, 7 to 2.2f, 9 to 3.5f, 11 to 5.6f, 13 to 7.9f, 15 to 12f, 17 to 18f)
            if (mode != StudioMode.SG && cue < 17) scale(entrance*through,origin) {
                reticle(1-cue.ramp(11,17),if (cue > 0) through.pow(.18f) else 1f)
                sweep()
            }
            if (cue in 4..28) {
                val heavy = mode == StudioMode.Decomposer
                val r = if (heavy) cue.track(4 to 11f, 8 to 25f, 10 to 41f, 12 to 62f, 14 to 87f, 16 to 113f, 18 to 135f, 21 to 152f)
                    else cue.track(3 to 9f, 5 to 14f, 7 to 22f, 9 to 36f, 11 to 60f, 13 to 92f, 15 to 116f, 17 to 140f, 19 to 170f, 21 to 225f, 23 to 300f, 26 to 420f)
                val alpha = if (heavy) 1-cue.ramp(13,21) else 1-cue.ramp(17,28)
                for ((w,a) in listOf(.34f to .2f, .2f to .7f)) line(scarlet.copy(a*alpha),-r,0f,0f,-r,r,0f,0f,r,-r,0f,0f,-r,width=w*min(r,90f))
            }
            if (mode == StudioMode.Eliminator && cue in 2..16) {
                val reach = cue.track(1 to 135f, 2 to 100f, 3 to 72f, 4 to 60f, 5 to 55f, 9 to 50f, 16 to 34f)
                arrows(reach,1,cue.track(2 to 12f, 3 to 11f, 4 to 8f, 6 to 5.5f, 9 to 4.5f, 16 to 3f),scarlet.copy(1-cue.ramp(10,16)))
            }
            if (mode == StudioMode.Eliminator && cue >= 6) {
                scale(f.track(1057 to 6f, 1060 to 4.6f, 1063 to 4.1f, 1066 to 3f, 1068 to 2.42f, 1070 to 1.95f, 1072 to 1.58f, 1074 to 1.26f, 1076 to 1.04f, 1078 to .89f,
                    1080 to .81f, 1082 to .8f, 1085 to .85f, 1090 to .95f, 1095 to 1f),origin) { zoom(true) }
            }
            if (mode == StudioMode.Decomposer && cue >= 10) {
                destruct(f.track(1453 to 4.4f, 1458 to 3f, 1460 to 2.4f, 1462 to 1.92f, 1464 to 1.55f, 1466 to 1.28f, 1468 to 1.1f, 1470 to .98f, 1472 to .9f, 1475 to .85f,
                    1480 to .88f, 1488 to .97f, 1500 to 1f))
            }
            if (mode == StudioMode.SG) swarm()
        }
        if (mode == StudioMode.Permission && f >= 2702) permission()
        if (scanFrame < 0) return
        if (mode == StudioMode.SG) {
            val places = listOf(Offset(-201f,12f),Offset(-183f,-106f),Offset(-81f,-173f),Offset(91f,-181f),Offset(174f,-104f),Offset(202f,18f))
            val delays = listOf(0,4,2,4,6,3)
            values.targets.forEachIndexed { i, reading ->
                val age = f-2041-delays[i]
                val out = age.travel()
                translate(places[i].x*out,places[i].y*out) { gauge(reading,age) }
            }
        } else {
            val travel = scanFrame.travel()
            val home = if (mode == StudioMode.Decomposer) Offset(183.6f,-19f) else Offset(178f,-70f)
            translate(home.x*travel,home.y*travel) { gauge(values.reading,scanFrame) }
        }
    }

    /** The bright arc that runs around the reticle while a target is being read. */
    fun sweep() {
        val age = when {
            rescan != Int.MIN_VALUE -> rescan+84
            mode == StudioMode.Eliminator -> f-1041
            mode == StudioMode.Warning -> scanFrame+40
            mode == StudioMode.Paralyzer -> scanFrame+40
            mode == StudioMode.Zero -> scanFrame+43
            else -> -1
        }
        // It grows from the bottom at a constant rate, flashes white once complete, and is gone.
        if (age !in 1..39) return
        val reach = min(180f,age*5f)
        ring(34.5f,if (age > 36) frost else teal,6.5f,90f-reach,reach)
    }

    fun reticle(alpha: Float, thin: Float) {
        val white = frost.copy(alpha)
        val dim = frost.copy(.6f*alpha)
        ring(30.4f,dim,.7f/thin)
        ring(29.3f,white,1.3f/thin,90f,180f)
        ring(27.6f,dim,.6f/thin,100f,60f)
        for (side in listOf(0f,180f)) ring(41.5f,white,.9f/thin,side-36f,72f)
        line(white,0f,-37.5f,0f,-30f,width=.9f/thin)
        line(white,0f,37.5f,0f,30f,width=.9f/thin)
        mirror {
            line(white,17f,47.4f,9f,47.4f,width=1.4f/thin)
            line(white.copy(.8f*alpha),17.5f,47f,34.7f,28.7f,43.4f,28.7f,69.4f,4.4f,78f,4.4f,width=.75f/thin)
            line(white,71f,4.4f,78f,4.4f,width=1.4f/thin)
            line(teal.copy(.6f*alpha),45f,27.8f,70.6f,6f,78f,6f,width=.7f/thin)
            for (i in 0..2) drawLine(frost.copy(.28f*alpha),Offset(44f,i*7.3f),Offset(60f-i*4,i*7.3f),.5f/thin,
                pathEffect=PathEffect.dashPathEffect(floatArrayOf(1.6f,1f)))
        }
        for (side in listOf(-1f,1f)) line(dim,25f*side,39f,13f*side,39f,width=.6f/thin)
        val cold = mode == StudioMode.Permission
        val mark = if (cold) teal else scarlet
        if (alpha < 1f) return
        line(mark.copy(.25f),-7f,0f,0f,-7f,7f,0f,0f,7f,-7f,0f,0f,-7f,width=3.4f)
        line(mark,-7f,0f,0f,-7f,7f,0f,0f,7f,-7f,0f,0f,-7f,width=1.3f)
    }

    /** Four arrows closing in on a solid core: [reach] is the distance of their outermost barbs. */
    fun arrows(reach: Float, barbs: Int, core: Float, tint: Color) {
        val width = (reach*.03f).coerceIn(.8f,2.4f)
        repeat(4) { rotate(it*90f,origin) {
            line(tint,reach*(1-.16f*(barbs-1)),0f,reach*1.5f,0f,width=width)
            for (i in 0 until barbs) {
                val tip = reach*(1-.16f*i)
                line(tint,tip-reach*.24f,-reach*.19f,tip,0f,tip-reach*.24f,reach*.19f,width=width)
            }
        } }
        drawPath(Path().apply { moveTo(-core,0f); lineTo(0f,-core); lineTo(core,0f); lineTo(0f,core); close() },tint)
    }

    /** The zoomed sight's fixed center mark. */
    fun crosshair(reach: Float, tint: Color) {
        repeat(4) { rotate(it*90f,origin) {
            line(tint,reach,0f,reach*1.5f,0f,width=reach*.06f)
            for (i in 0..1) line(tint,reach*(1.28f+i*.2f),-reach*.2f,reach*(1f+i*.2f),0f,reach*(1.28f+i*.2f),reach*.2f,width=reach*.06f)
        } }
        line(tint,-1.6f,0f,0f,-1.6f,1.6f,0f,0f,1.6f,-1.6f,0f,width=1.6f)
    }

    fun zoom(detail: Boolean) {
        for (side in listOf(0f,180f)) {
            if (detail) {
                // The side brackets trail behind the rest of the sight.
                val lag = f.track(1070 to 1.7f, 1076 to 1.58f, 1078 to 1.3f, 1082 to 1.18f, 1090 to 1f)
                ring(129f*lag,frost.copy(.12f),18f,side-41f,82f)
                ring(129f*lag,frost.copy(.4f),13f,side-40f,80f)
                ticks(92f,220,7f,frost.copy(.4f),.6f,side-55f,110f)
            }
            ring(116f,teal.copy(.65f),.8f,side-46f,92f)
            ring(94f,frost,if (detail) 9f else 6f,side+57.5f,65f)
        }
        mirror {
            line(teal,30f,87f,92f,23.6f,115f,23.6f,width=3f)
            line(aqua.copy(.45f),26f,87f,90f,21f,115f,21f,width=.8f)
            line(teal.copy(.7f),30f,94f,24f,98f,0f,98f,width=1.4f)
            line(frost.copy(.7f),53f,49f,31f,26f,width=.8f)
            line(frost.copy(.7f),100f,22f,77f,0f,width=.8f)
            line(fine,77f,0f,58f,20f,53f,20f)
            if (detail) {
                line(fine,112f,101f,90f,82f,82f,82f)
                line(fine,82f,84f,82f,78f)
            }
        }
        if (!detail) {
            label("TARGET LOCK SYSTEM",70f,0f,5f,fine,144f)
            drawCircle(coral.copy(.45f),15f,Offset(60f,-36f),style=Stroke(1.6f))
            return
        }
        crosshair(11f,scarlet.copy(.85f*f.ramp(1067,1075)))
        drawCircle(Color(0xffd98a88).copy(.8f),15f,Offset(60f,-36f),style=Stroke(1.4f))
        line(scarlet,58f,-38f,62f,-38f,62f,-34f,58f,-34f,58f,-38f,width=.7f)
        line(fine,-157f,-83f,-163.7f,-83f,-163.7f,81f,-157f,81f)
        repeat(24) { line(fine,-163.7f,-83f+it*7,if (it%4 == 0) -158f else -161f,-83f+it*7) }
        label("ZOOM",-163f,-90f,4.6f,right=-147f)
        line(teal,-153f,-3.5f,-156.5f,0f,-153f,3.5f,width=1.2f)
        label("× 5",-149f,0f,5.6f,weight=500)
        label("TARGET LOCK SYSTEM",83f,0f,4.4f,right=144f)
    }

    /** Six zoom sights fall in on top of each other, then fan out onto their targets. */
    fun swarm() {
        val places = listOf(Offset(-89f,-4.5f),Offset(-93f,-45f),Offset(-33.7f,-78f),Offset(33f,-78f),Offset(72.7f,-33.6f),Offset(95f,9.5f))
        if (f < 2118) return
        places.take(values.targets.size).forEachIndexed { i, place ->
            val age = f-i*4/5+1
            if (age >= 2121) {
                val size = age.track(2121 to 12f, 2124 to 7f, 2127 to 4.6f, 2131 to 3f, 2135 to 2.24f, 2137 to 1.95f, 2139 to 1.5f, 2141 to 1.2f, 2143 to .82f, 2145 to .5f, 2148 to .31f)
                val spread = f.track(2151 to 0f, 2154 to .2f, 2156 to .38f, 2158 to .56f, 2160 to .76f, 2162 to .9f, 2165 to .98f, 2168 to 1f)
                translate(place.x*spread,place.y*spread) { scale(size,origin) { zoom(false) } }
            }
        }
        // The arrows gain a barb per frame before they close in.
        val reach = f.track(2118 to 101f, 2122 to 99f, 2124 to 93f, 2126 to 78f, 2128 to 60f, 2131 to 42f, 2134 to 30f, 2140 to 23f, 2148 to 8f)
        if (f < 2150) arrows(reach,(f-2117).coerceAtMost(5),f.track(2122 to 12f, 2128 to 6f, 2140 to 5f, 2148 to 2f),scarlet.copy(1-f.ramp(2144,2150)))
    }

    fun destruct(size: Float) {
        val outer = frost.copy(f.ramp(1454,1461))
        scale(size,origin) { for (side in listOf(0f,180f)) {
            ring(148f,outer.copy(outer.alpha*.16f),16f,side-64f,128f)
            ring(148f,outer,9f,side-64f,128f)
        } }
        scale(f.track(1458 to 5f, 1461 to 4.2f, 1465 to 3f, 1470 to 1.68f, 1475 to .93f, 1488 to .96f, 1500 to 1f),origin) {
            for (side in listOf(0f,180f)) ring(103f,scarlet,6.5f,side-39f,78f)
        }
        soft(0f,f.ramp(1464,1482)) { scale(size,origin) { blueprint() } }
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
        }
        ring(149f,frost.copy(.8f),.8f)
        ring(141f,scarlet,1f)
        ticks(133f,230,6f,scarlet.copy(.85f),2f,slant=1.5f)
        ring(131.5f,scarlet.copy(.7f),.7f)
        for (side in listOf(-1f,1f)) label("DESTRUCTION AREA",-38f,124f*side,5.5f,scarlet,38f,500)
        mirror {
            line(frost,46.7f,82f,77.7f,82f,198f,20.6f,198f,0f,width=1f)
            line(frost.copy(.75f),46.7f,38f,107f,96f,150f,106f,width=.7f)
            line(frost.copy(.75f),56f,62f,104f,112f,width=.7f)
            drawCircle(scarlet,1.4f,Offset(46.7f,38f))
            drawCircle(scarlet,1.4f,Offset(56f,62f))
            for (y in listOf(114f,96f,78f)) line(fine,146f,y,172f,y)
            line(frost.copy(.85f),152f,107f,168f,107f,width=1f)
        }
        for (side in listOf(-1f,1f)) scale(side,1f,origin) {
            for (o in listOf(-178f,-172f)) line(frost,o,-6f,o+6,0f,o,6f,width=1.8f)
            line(fine,43f,0f,39f,0f)
        }
        line(scarlet.copy(.7f),-5f,0f,5f,0f)
        line(scarlet.copy(.7f),0f,-5f,0f,5f)
    }

    fun gauge(score: String, t: Int) {
        if (t < 0) return
        val decompose = mode == StudioMode.Decomposer
        val color = when (mode) {
            StudioMode.Zero -> frost
            StudioMode.Eliminator -> violet
            StudioMode.Permission -> ink
            else -> scarlet
        }
        val closed = t.ramp(20,28)
        drawCircle(Color.Black.copy(.5f*closed),56f,origin)
        // Soft refraction rings show through the dial face as the opening arcs fade.
        val settled = t.ramp(32,39)
        if (settled > 0f) {
            for ((x,a) in listOf(-9f to .13f, -5f to .07f)) translate(x,0f) { ring(55f,frost.copy(a*settled),7f,110f,140f) }
            ring(41f,frost.copy(.05f*settled),9f,-70f,120f)
            ring(45f,color.copy(.13f*settled),6f,-110f,200f)
        }
        val inner = t.track(2 to 0f, 8 to 14f, 14 to 26f, 16 to 31f, 18 to 35f, 20 to 39.5f, 22 to 44f, 24 to 47.5f, 26 to 50.5f, 28 to 52f, 31 to 53f, 34 to 53.2f)
        val outer = t.track(0 to 6f, 2 to 12f, 8 to 28f, 14 to 39f, 18 to 46f, 20 to 50f, 22 to 54f, 24 to 58.5f, 25 to 60f, 26 to 59.6f, 28 to 58.4f, 30 to 57f, 34 to 56.2f)
        val rough = t.track(2 to 9f, 8 to 12f, 14 to 5f, 20 to 3.4f, 25 to 3.2f, 28 to 2.4f, 34 to 2.2f)
        val pale = mode == StudioMode.Permission || mode == StudioMode.Zero
        if (!decompose || t < 32) repeat(360) { i ->
            val angle = i*1f
            val turn = angle*PI.toFloat()/180
            // Each spike flickers in place; the ring itself does not turn.
            val noise = sin(turn*9)*.3f+sin(turn*23+1)*(.25f+.2f*sin(t*.21f+i*.7f))+sin(turn*61+1)*(.2f+.2f*sin(t*.33f+i*1.9f))+sin(turn*143)*.25f
            val hot = lerp(Color(0xffe0a02a),Color(0xff6a2a96),(.5f-.5f*cos(turn-.7f)).pow(.7f))
            val tone = lerp(hot,Color(0xffee4323),(.5f-.5f*sin(turn+.3f)).pow(1.5f))
            val start = if (pale) lerp(tone,Color(0xffd9f2d8),.62f) else tone
            rotate(angle,origin) {
                drawLine(lerp(start,color,t.ramp(20,30)).copy(if (decompose) 1-t.ramp(22,32) else 1f),
                    Offset(max(0f,inner-noise*rough*(if (t < 28) .35f else 1f)),0f),Offset(min(if (t < 34) 64f else 57.5f,outer+noise*rough),0f),.25f+outer*.011f)
            }
        }
        // Two arcs above and below grow in with the gauge and hold while the ring swells past them.
        val grown = t.track(0 to .3f, 1 to .5f, 2 to .64f, 3 to .78f, 4 to .89f, 5 to .96f, 6 to 1f)
        val fade = t.track(0 to .3f, 1 to .6f, 3 to .9f, 4 to 1f, 30 to 1f, 31 to .88f, 33 to .66f, 34 to .5f, 36 to .22f, 38 to 0f)
        if (fade > 0f) scale(grown,origin) {
            for (a in listOf(-135f,45f)) ring(54f,frost.copy(fade),2.4f,a,90f)
            ring(54f,aqua.copy(.7f*fade),.8f,120f,60f)
            ring(53f,frost.copy(.12f*fade),.6f)
        }
        // The outer border fades in oversized, then closes onto the ring with its arrows.
        val border = t.track(25 to 0f, 26 to .08f, 27 to .17f, 28 to .42f, 29 to .52f, 30 to .68f, 31 to .9f, 33 to 1f)
        if (border > 0f) scale(t.track(25 to 1.22f, 26 to 1.19f, 27 to 1.17f, 28 to 1.135f, 30 to 1.08f, 31 to 1.052f, 32 to 1.034f, 33 to 1.017f, 34 to 1f),origin) {
            for (side in listOf(0f,180f)) ring(58f,frost.copy(border),1.2f,side+6f,168f)
            ring(61.5f,frost.copy(.22f*border),.6f)
            for (a in listOf(0f,90f,180f,270f)) rotate(a,origin) {
                val tint = if (decompose) teal else lerp(teal,coral,if (mode == StudioMode.Permission) turned else 0f)
                line(tint.copy(border),59f,-5.5f,55f,0f,59f,5.5f,width=2.2f)
            }
        }
        if (t < 21) return
        brackets(-43.4f,-32.8f,52f,32f,4.5f)
        if (t < 24) return
        val mark = if (decompose) teal else if (mode == StudioMode.Permission) ink else aqua
        line(mark,-37.5f,-29f,-37.5f,-23.6f,width=2.1f)
        val title = if (decompose) "THREAT STATUS" else "CRIME COEFFICIENT"
        label(title,-35.2f,-26.4f,3.9f,right=-35.2f+(if (decompose) 35f else 43.6f),font=FontFamily.SansSerif,typed=if (t < 28) 0 else title.length)
        line(frost.copy(.18f),-40f,-4f,10f,-4f,width=.5f)
        line(frost.copy(.18f),-46f,1f,-15f,1f,width=.5f)

        val threshold = values.threshold.orEmpty()
        if (threshold.isNotEmpty() && (mode != StudioMode.Zero || t < 44)) {
            val shrink = t.track(38 to 0f, 40 to .1f, 42 to .38f, 44 to .78f, 46 to 1f)
            val left = -3f+31f*shrink
            val wide = min(46.5f,15.5f*threshold.length)*(1-.8f*shrink)
            if (t in 29..37) drawRect(teal.copy(.75f*(t-29).beat(4)),Offset(-5f,-22f),Size(50f,25f))
            clipRect(-60f,-60f,-5f+52f*t.ramp(24,30)+10*shrink,60f) {
                label(threshold,left,-10f+19.4f*shrink,21f-16.2f*shrink,frost.copy(1-.2f*shrink),left+wide,300,FontFamily.SansSerif)
            }
            if (t >= 45 && mode != StudioMode.Zero) line(frost.copy(.5f),20f,8.6f,23f,8.6f,width=.7f)
            if (t in 27..42 && mode != StudioMode.Zero) label("OVER",-25f,-18f,5f,frost.copy(.8f*(1-shrink)),-8f,300,FontFamily.SansSerif)
        }
        if (t < 46) return
        if (t >= 50) {
            line(mark,-37.5f,10.3f,-37.5f,15.7f,width=2.1f)
            label("TARGET",-35.2f,13f,3.9f,right=-18.5f,font=FontFamily.SansSerif)
        }
        if (score.isNotEmpty()) reading(score,t,color)
        val verdict = values.verdict
        val (sample,span) = if (decompose) "Eliminate Target" to 52.5f else "EXECUTION" to 35.8f
        fitted(verdict,sample,-38.6f,23f,5.2f,span,88f,weight=300,font=FontFamily.SansSerif,typed=(t-83).coerceIn(0,verdict.length))
    }

    fun reading(score: String, t: Int, color: Color) {
        val sans = FontFamily.SansSerif
        val settled = t >= 58
        val value = when {
            mode == StudioMode.Warning && f >= updateFrame(0) -> warningReading(values,f)
            !score.isNumber() || settled -> score
            else -> {
                val rate = when {
                    mode == StudioMode.Eliminator -> .0067f
                    mode == StudioMode.Warning -> .035f
                    score.startsWith("10") -> .015f
                    else -> .0145f
                }
                scaled(score,1-rate*(58-t))
            }
        }
        // Grades are set large like numbers; longer words simply fade in.
        val grade = !value.isNumber() && value.length <= 3
        if (!value.isNumber() && !grade) {
            val alpha = t.ramp(48,58)
            val span = extent(value,"ERROR",41.9f,80f,500,sans)
            val cap = 10.6f*min(1f,span/extent(value,"ERROR",41.9f,Float.MAX_VALUE,500,sans)/.75f)
            label(value,-34.4f,-12.9f,cap,scarlet.copy(alpha),-34.4f+span,500,sans)
            label(value,-34.4f,-12.9f,cap,scarlet.copy(.25f*alpha),-34.4f+span,900,sans)
            return
        }
        val again = rescan > -18 && rescan != Int.MIN_VALUE
        // The reading grows to double size, flashes, then drops into the dial and blinks three times.
        val size = when {
            again -> rescan.track(-9 to 1f, -8 to 1.06f, -6 to 1.4f, -4 to 1.75f, -1 to 2f, 14 to 2f, 16 to 1.75f, 18 to 1.35f, 20 to 1.1f, 22 to 1f)
            grade -> t.track(49 to 1f, 51 to 1.3f, 53 to 1.75f, 55 to 2f, 76 to 2f, 78 to 1.75f, 80 to 1.3f, 82 to 1.05f, 84 to 1f)
            else -> t.track(48 to 1f, 51 to 1.35f, 54 to 1.75f, 57 to 1.95f, 60 to 2f, 76 to 2f, 78 to 1.75f, 80 to 1.35f, 82 to 1.1f, 84 to 1f)
        }
        val scanned = if (again) rescan.track(-7 to 0f, -1 to .6f, 9 to .6f, 13 to 0f) else t.track(52 to 0f, 56 to .35f, 58 to 0f)
        val judged = if (again) 0f else t.track(56 to 0f, 60 to .55f, 70 to .55f, 74 to 0f)
        val blink = when {
            again -> 0f
            t in 67..71 -> 1-abs(t-69)/2f
            t in 82..94 -> (t-82).beat(4)
            else -> 0f
        }
        val tint = if (t < 50 && !again) frost.copy(t.ramp(43,47)) else lerp(frost,color,blink)
        val span = if (grade) extent(value,"A+",39.3f,80f,300,sans) else 83.3f
        translate(-38f,2.8f) { scale(size,origin) { translate(38f,-2.8f) {
            for ((box,fade) in listOf(teal to scanned, color to judged)) if (fade > 0f)
                drawRect(box.copy(fade),Offset(-39f,-21.5f),Size(span+6.7f,26f))
            if (!grade && value.contains('.')) {
                val whole = value.substringBefore('.')
                val part = value.substringAfter('.')
                // Digits keep their pitch until the number outgrows the dial.
                val pitch = min(15.2f,45.6f/whole.length)
                val tail = min(12.3f,24.6f/part.length)
                label(whole,7f-pitch*whole.length,-8.3f,22.2f*min(1f,pitch/11.4f),tint,7f,300,sans)
                drawRect(tint,Offset(12f,.4f),Size(2.4f,2.4f))
                label(part,23.5f,-6f,17.4f*min(1f,tail/9.2f),tint,23.5f+tail*part.length,300,sans)
            } else if (grade) label(value,-35.3f,-7.4f,22f,tint,-35.3f+span,300,sans)
            else {
                val pitch = min(12f,80f/value.length)
                label(value,46f-pitch*value.length,-6f,17.4f*min(1f,pitch/9f),tint,46f,300,sans)
            }
        } } }
    }

    /** Permission's warning text, drawn over everything else in the center. */
    fun permission() {
        // The corners slide apart, then the words rise out of the baseline.
        val apart = f.track(2703 to 0f, 2704 to .14f, 2705 to .35f, 2706 to .62f, 2707 to .86f, 2708 to .97f, 2710 to 1f)
        val c = scarlet.copy(f.ramp(2702,2706))
        for (x in listOf(-157f*apart,0f,157f*apart)) for (y in listOf(39f,104f)) {
            line(c.copy(c.alpha*.35f),x-6,y,x+6,y,width=4f)
            line(c,x-5.5f,y,x+5.5f,y,width=1.4f)
        }
        if (f < 2710) return
        val sunk = f.track(2709 to 32f, 2710 to 24f, 2711 to 8f, 2712 to 0f)
        clipRect(-200f,-40f,200f,98f) {
            soft(4f,area=Rect(-170f,40f,170f,102f)) { fitted(values.notice,"Need Permission",-1f,71f+sunk,30f,308f,330f,c,500,FontFamily.SansSerif,centered=true) }
            fitted(values.notice,"Need Permission",-1f,71f+sunk,30f,308f,330f,c,500,FontFamily.SansSerif,centered=true)
        }
    }
}
