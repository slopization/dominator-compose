package dev.dominator.hud

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp
import dev.dominator.resources.*
import org.jetbrains.compose.resources.Font
import kotlin.math.*
import kotlin.random.Random

private val aqua = Color(0xff86ffff)
private val frost = Color(0xffe3ffff)
private val scarlet = Color(0xffff392e)
private val violet = Color(0xffd537ff)
private val origin = Offset.Zero

/** Standalone 16:9 overlay inspired by UI Studio's Dominator compilation. */
@Composable
fun StudioHud(mode: StudioMode, modifier: Modifier = Modifier, startup: Boolean = true) {
    val timer = remember(mode, startup) { Animatable(0f) }
    LaunchedEffect(timer) {
        val duration = (if (startup) BOOT_FRAMES else 0) + 60 * STUDIO_FPS
        timer.animateTo(duration.toFloat(), tween(duration * 1000 / STUDIO_FPS, easing = LinearEasing))
        timer.animateTo(duration + 720f, infiniteRepeatable(tween(24000, easing = LinearEasing)))
    }
    StudioFrame(mode, modifier) {
        val elapsed = timer.value.toInt()
        if (startup && elapsed < BOOT_FRAMES) elapsed
        else mode.start + elapsed - (if (startup) BOOT_FRAMES else 0)
    }
}

@Composable
internal fun StudioFrame(mode: StudioMode, modifier: Modifier, frame: () -> Int) {
    val type = rememberTextMeasurer(96)
    val stencil = FontFamily(Font(Res.font.sairastencilone))
    val italic = FontFamily(Font(Res.font.robotocondensed))
    val dust = remember {
        val random = Random(42)
        List(1900) { Offset(random.nextFloat()*880f, random.nextFloat()*495f) }
    }
    Canvas(modifier.fillMaxSize().semantics { contentDescription = "Dominator, ${mode.name} ${mode.reading}" }) {
        val factor = min(size.width/880f, size.height/495f)
        translate(center.x, center.y) {
            scale(factor, origin) {
                clipRect(-440f,-247.5f,440f,247.5f) {
                    val panel = StudioPanel(this, mode, frame(), type, stencil, italic)
                    panel.draw(dust)
                }
            }
        }
    }
}

private class StudioPanel(
    scope: DrawScope, val mode: StudioMode, val f: Int,
    val type: TextMeasurer, val stencil: FontFamily, val italic: FontFamily
) : DrawScope by scope {
    val time = f / STUDIO_FPS.toFloat()
    val scanFrame = f - mode.scan
    val rescan = if (mode != StudioMode.Warning) Int.MIN_VALUE else when {
        f >= 4456 -> f - 4521
        f >= 4118 -> f - 4183
        f >= 3793 -> f - 3858
        else -> Int.MIN_VALUE
    }
    val alert = mode == StudioMode.Permission || mode == StudioMode.Warning
    val ink = when {
        mode == StudioMode.Permission && f >= 2730 -> scarlet
        mode == StudioMode.Warning && f >= 3500 -> scarlet
        mode == StudioMode.Decomposer && f >= 1534 -> Color(0xffffac3d)
        else -> aqua
    }
    val fine = frost.copy(.48f)
    val pulse = .5f + .5f * sin(time * PI.toFloat())
    val active = when (mode) {
        StudioMode.Eliminator -> 1
        StudioMode.Decomposer -> 2
        else -> 0
    }

    fun text(s: String, x: Int, y: Int, h: Int, color: Color = frost, font: FontFamily = FontFamily.SansSerif) {
        val layout = type.measure(s, TextStyle(fontSize = h.sp, fontFamily = font,
            shadow = Shadow(color.copy(.42f),origin,h * .16f)), density = Density(1f))
        drawText(layout, color, Offset(x-layout.size.width*.5f, y-layout.size.height*.5f))
    }

    fun ring(r: Float, color: Color, width: Float = .6f, start: Float = 0f, sweep: Float = 360f) {
        drawArc(color,start,sweep,false,Offset(-r,-r),Size(2*r,2*r),style=Stroke(width))
    }

    fun ticks(r: Float, count: Int, length: Float, color: Color, width: Float = .55f) {
        repeat(count) { i ->
            rotate(i*360f/count,origin) {
                drawLine(color,Offset(r,0f),Offset(r+length*(if (i%5==0) 1.4f else 1f),0f),width)
            }
        }
    }

    fun line(color: Color, vararg xy: Int, width: Float = .7f) {
        val path = Path().apply {
            moveTo(xy[0].toFloat(),xy[1].toFloat())
            for (i in 2 until xy.size step 2) lineTo(xy[i].toFloat(),xy[i+1].toFloat())
        }
        drawPath(path,color,style=Stroke(width))
    }

    fun glow(p: Offset, radius: Float, color: Color) {
        drawCircle(Brush.radialGradient(listOf(color,Color.Transparent),p,radius),radius,p)
    }

    fun draw(dust: List<Offset>) {
        val panel = this
        if (f < 29) return
        if (mode==StudioMode.Decomposer && f>=1534) {
            drawRect(Brush.radialGradient(.3f to Color.Transparent, 1f to scarlet.copy(.5f),
                center=origin, radius=470f), Offset(-440f,-248f), Size(880f,496f))
        }
        ring(396f,ink.copy(.065f),107f)
        if (f < 32) return
        val outer = f.ease(31,46)
        ticks(354f+60*(1-outer),300,27f,ink.copy(.10f),3f)
        ticks(429f,300,20f,ink.copy(.10f),3f)
        if (f < 35) return
        translate(-440f,-247.5f) { drawPoints(dust,PointMode.Points,frost.copy(.18f),.8f) }
        val aperture = 2.34f - 1.85f*f.ease(34,49) + .51f*f.ease(61,77)
        scale(aperture,origin) { panel.aperture() }
        if (f in 65..103) {
            val zoom = .04f + f.ease(65,78) + 46f * f.ramp(90,103).pow(2)
            scale(zoom,origin) { panel.sibyl() }
        }
        if (f >= 113) translate(-401f,0f) { panel.sibyl() }
        if (f in 97..332) activation(dust)
        if (f >= 168) {
            translate(-373f,-178f) {
                scale(panel.f.ramp(167,179),origin) { rotate(24f,origin) {
                    panel.ring(42f,panel.fine)
                    panel.ticks(38f,90,3f,panel.fine)
                    repeat(4) { panel.ring(51f,panel.ink,2f,it*90f+panel.time*30f,51f) }
                    panel.text("ON",0,0,19,frost,panel.italic)
                }
            } }
            if (f >= 174) menu()
        }
        if (f >= 174) {
            val dock = f.ease(332,345)
            val size = 1.54f - .2f*f.ease(209,265) - .34f*dock
            val tilt = f.ease(329,337)*27 - dock*13
            translate(350f*dock,177f*dock) {
                rotate(tilt,origin) { scale(size,origin) { panel.identity() } }
            }
        }
        if (f in 241..325) settings()
        if (f >= 340) {
            val dock = f.ease(369,379)
            val size = (.08f+1.18f*f.ease(339,349))*(1-.21f*dock)
            val spin = -190f*(1-f.ease(339,349))
            translate(-342f*dock,145f*dock) {
                rotate(spin,origin) { scale(size,origin) { panel.map(dust) } }
            }
        }
        if (f >= 372) dials()
        if (f >= 450) sights()
    }

    fun aperture() {
        val panel = this
        ticks(276f,360,11f,frost.copy(.38f))
        ring(255f,fine)
        ring(188f,frost.copy(.28f))
        ring(218f,frost.copy(.085f),19f,-17f,73f)
        repeat(2) { i ->
            val start = i*180f - 17f + 75f*(1-f.ease(45,79))
            ring(259f,ink,3f,start,18f)
            ring(259f,ink.copy(.65f),.8f,start+18f,119f)
        }
        if (f < 74) repeat(4) {
            ring(133f,ink,1.2f,90*it+f*4f,18f)
            ring(116f,fine,1f,90*it-f*4f,65f)
        }
        for (sx in listOf(-1f,1f)) for (sy in listOf(-1f,1f)) scale(sx,sy,origin) {
            panel.line(panel.fine,129,0,178,0,185,0,190,5)
            panel.line(panel.fine,197,0,247,0)
            panel.line(panel.fine,138,76,169,76,181,65,200,65)
            panel.line(panel.fine,137,163,158,163,177,182,196,182)
            panel.line(panel.fine,0,184,5,189)
        }
    }

    fun sibyl() {
        val panel = this
        for (side in listOf(-1f,1f)) scale(side,1f,origin) {
            drawPath(Path().apply {
                moveTo(4f,-23f)
                cubicTo(29f,-22f,29f,13f,4f,13f)
                lineTo(4f,-7f)
                lineTo(8f,-11f)
                lineTo(4f,-14f)
                close()
            },panel.ink)
        }
        text("S I B Y L",0,18,7,ink,stencil)
        text("SYSTEM",0,25,6,ink)
    }

    fun seal() {
        val tint = aqua.copy(.44f)
        ring(56f,tint)
        ring(45f,tint)
        ticks(47f,120,6f,tint,1f)
        line(tint,0,-19,0,38,width=3f)
        drawCircle(tint,6f,Offset(0f,-20f),style=Stroke(2f))
        for (side in listOf(1f,-1f)) scale(side,1f,origin) {
            for (i in 0..4) drawLine(tint,Offset(7f,-18f+i*2),Offset(37f-i*3,-18f+i*2),1.4f)
            drawPath(Path().apply {
                moveTo(9f,-4f)
                cubicTo(27f,7f,-23f,7f,-8f,19f)
                cubicTo(-4f,23f,12f,20f,4f,32f)
            },tint,style=Stroke(3f))
        }
    }

    fun activation(dust: List<Offset>) {
        val panel = this
        val wave = when (f) {
            in 97..112 -> 310+(f-97)*10
            in 115..147 -> 95+(f-115)*10
            in 151..174 -> 210+(f-151)*12
            in 182..207 -> 95+(f-182)*13
            else -> 0
        }
        if (wave>0) {
            for (i in -20..20) for (d in listOf(-1,1)) {
                val y = wave*i*.034f
                val x = d*sqrt(wave*wave-y*y)
                drawLine(aqua.copy(.74f), Offset(x-11,y),Offset(x+11,y),wave*.009f)
            }
        }
        val show = f.ease(96,103)*(1-f.ease(327,333))
        if (show > 0f) scale(show,origin) { panel.seal() }
        if (f < 110) return
        val expand = f.ease(110,126)
        val widen = f.ease(155,188)
        val r = 70+45*expand+48*widen
        ring(62+40*expand,fine)
        ring(58+35*expand,aqua.copy(.44f))
        repeat(2) { i ->
            val arc = 180*i-39f
            ring(r,ink.copy(1-f.ramp(328,333)),7+6*widen,arc,78f)
            if (f >= 124) ring(r-12,frost,8+4*widen,arc+19,40f)
        }
        if (f > 174) return
        for (i in 0 until 111) {
            val p = dust[i]
            val born = 97+(p.y.toInt()%48)
            if (f < born) continue
            val u = f.ramp(born,155+i%12).pow(1.45f)
            val at = (p-Offset(440f,247f))*(1.75f*(1-u))
            val half = (4f+p.x%8f)*(1-u.pow(6))
            drawRect(ink.copy(.94f*(1-u.pow(6))), at-Offset(half,half),Size(2*half,2*half))
        }
        if (f < 137) return
        val fill = f.ease(137,163)*(1-f.ease(168,177))
        drawCircle(ink.copy(.20f),92f*fill,origin)
        val mask = Path().apply { addOval(Rect(origin,92f*fill)) }
        clipPath(mask) {
            for (i in -46..46) drawLine(aqua.copy(.24f),Offset(-92f,i*2f),Offset(92f,i*2f),.8f)
        }
        if (f < 141) return
        val alpha = 1-f.ramp(167,174)
        val magnify = 1+.35f*(1-alpha)
        val right = -83+166*f.ramp(140,155)
        scale(magnify,origin) {
            clipRect(-84f,-29f,right,29f) {
                drawRect(Color.Black.copy(.5f*alpha),Offset(-84f,-29f),Size(168f,58f))
                panel.text("INITIALIZING//",0,0,23,frost.copy(alpha))
            }
        }
    }

    fun settings() {
        val panel = this
        val open = f.ease(240,250)*(1-f.ease(320,326))
        if (open == 0f) return
        val scroll = (f-246)*5
        val messages = listOf(
            "SYSTEM INITIALIZATION   /   DATA STREAM CONNECTED",
            "DOMINATOR PLATFORM   /   SESSION VALIDATED",
            "IDENTITY CHECK   /   INSPECTOR   001568-003",
            "SIBYL SYSTEM   /   AREA INFORMATION RECEIVED",
            "COMMUNICATION STATUS    ONLINE",
            "ENFORCEMENT MODE    NON-LETHAL PARALYZER",
            "AUTHORIZATION COMPLETE    SAFETY LOCK ON"
        )
        translate(-4f,20f) {
            scale(open,origin) {
                drawRect(Color.Black.copy(.66f), Offset(-450f,0f), Size(450f,230f))
                if (panel.f in 317..321) drawRect(Color.Green.copy(.21f),Offset(-450f,0f),Size(450f,230f))
                drawRect(aqua.copy(.78f),Offset(-450f,0f),Size(166f,44f))
                panel.text("TSNo:001568-003",-372,22,17)
                panel.text("» ALERT SETTING",-167,29,18,frost,panel.italic)
                panel.line(frost,-450,44,-4,44,-4,77,-14,87,-14,239)
                clipRect(-430f,51f,-17f,226f) {
                    for (i in 0..48) {
                        val y = 78+i*10-scroll
                        if (y in 45..231) panel.text("SST-00 ${i+100}   /   "+messages[i%messages.size],-299,y,7,frost,panel.italic)
                    }
                }
            }
        }
    }

    fun map(dust: List<Offset>) {
        val panel = this
        ring(132f,fine)
        ring(128f,frost,1.2f)
        ring(122f,ink.copy(.4f))
        val mask = Path().apply { addOval(Rect(origin,121f)) }
        clipPath(mask) {
            panel.glow(origin,125f,aqua.copy(.22f))
            rotate(panel.time*15f,origin) {
                for (i in 0..7) {
                    val p = dust[i*17]
                    val center = (p-Offset(440f,247f))*.21f
                    translate(center.x,center.y) {
                        rotate(p.x,origin) {
                            scale(.125f,.095f,origin) {
                                translate(-440f,-247f) { drawPoints(dust,PointMode.Points,panel.ink.copy(.38f),4f) }
                            }
                        }
                    }
                }
                for (i in 0..5) {
                    val angle = i*2.4f
                    val point = Offset(cos(angle),sin(angle))*(i*17f)
                    panel.glow(point,55f,aqua.copy(.33f))
                }
                scale(.34f,.56f,origin) {
                    translate(-440f,-247f) { drawPoints(dust,PointMode.Points,aqua.copy(.4f),2f) }
                }
            }
            for (i in 0..46) {
                val p = dust[i]
                val angle = (-79 + i*3.4f) * PI.toFloat()/180f
                val at = if (i < 24) Offset(cos(angle),sin(angle))*(98f+p.x%16)
                    else (p-Offset(440f,247f))*.26f
                panel.glow(at,10f,panel.ink.copy(.52f))
                drawCircle(panel.ink,2.6f,at)
            }
        }
        val sweep = 1f+time%3f
        rotate(31f,origin) {
            drawOval(aqua.copy(.46f), Offset(-45*sweep,-32*sweep), Size(90*sweep,48*sweep),style=Stroke(.65f))
        }
        for (side in listOf(-1f,1f)) scale(1f,side,origin) {
            panel.line(panel.ink,-10,125,0,119,10,125,width=1.5f)
        }
        text("AREA",-57,14,8)
        text("LEVEL",-57,25,8)
        text("02",-48,51,44,frost,stencil)
        drawRect(ink,Offset(-17f,75f-58f*pulse),Size(17f,58f*pulse))
        text("MODE 00145A",-50,80,6)
    }

    fun identity() {
        val panel = this
        val role = if (f >= BOOT_FRAMES && mode == StudioMode.Warning) "ENFORCER" else "INSPECTOR"
        drawRect(ink.copy(.82f),Offset(-70f,-67f),Size(76f,15f))
        text("TSNo 001568-003",-32,-59,7,Color.Black,italic)
        line(fine,-70,-48,80,-48,80,42,-70,42)
        translate(44f,1f) { scale(.56f,origin) { panel.seal() } }
        if (f < 181) return
        text("» ID-CTRL-0457",45,-59,8)
        text("CRIMINAL INVESTIGATION DEPARTMENT",2,-37,7,frost,italic)
        if (f < 188) return
        text("ARATA SHINDO",-46,-19,7,frost,italic)
        text("00475-AEMS-47395-1",39,-19,6,frost,italic)
        if (f < 192) return
        clipRect(-76f,-6f,-76+105*f.ramp(191,200),28f) {
            panel.text(role,-28,13,18,panel.ink,panel.stencil)
        }
        for (i in 0..44) {
            val x = -65f+i*3
            drawLine(fine,Offset(x,30f),Offset(x,38f),1f+i%3*.4f)
        }
    }

    fun dials() {
        val panel = this
        val progress = if (active==0) 0f else f.ease(mode.unlock-22,mode.unlock-4)
        val dock = f.ease(389,401)
        val grow = f.ease(371,387)
        val positions = listOf(Offset(360f,-171f),Offset(335f,-63f),Offset(416f,-72f))
        val sizes = listOf(1f,.48f,.60f)
        for (id in 0..2) {
            val slot = (id-active+3)%3
            if (id != 0 && dock==0f) continue
            val p = androidx.compose.ui.geometry.lerp(positions[id],positions[slot],progress) *
                (if (id==0) dock else 1f)
            val s = sizes[id]+(sizes[slot]-sizes[id])*progress
            translate(p.x,p.y) {
                val size = if (id==0) s*dock+1.7f*grow*(1-dock) else s*dock
                rotate(240f*(1-grow)-19f*dock,origin) {
                    scale(size*(1-.11f*dock),size*(.32f+.68f*grow),origin) { panel.dial(id) }
                }
            }
        }
    }

    fun dial(id: Int) {
        drawCircle(Color(0xdc041018),72f,origin)
        glow(origin,70f,ink.copy(.26f))
        ring(73f,frost)
        ring(68f,fine)
        ticks(75f,120,3f,fine)
        repeat(9) {
            val a = it*40f+time*30f
            ring(74f,ink.copy(.2f),9f,a,28f)
            ring(74f,ink,4f,a,18f)
            ring(74f,ink,3f,a+22f,5f)
        }
        text("SAFETY",0,-41,8)
        val release = f>=mode.unlock && id==active && !alert && mode!=StudioMode.Zero
        text(if (release) "RELEASE" else "LOCK",0,-23,13,frost,italic)
        text(listOf("NON-LETHAL PARALYZER","ELIMINATOR","DECOMPOSER")[id],0,51,8,ink,italic)
        line(ink,-55,-11,-13,-16,4,-15,20,-12,25,-5,21,2,12,5)
        line(ink,-48,17,-44,21,-20,15,-18,10,-12,9)
        line(ink,-1,12,6,12,12,28,9,28,4,18)
        for (i in 0..6) line(ink.copy(.72f),-52+i*4,1,-48+i*4,14)
        drawCircle(ink.copy(.65f),12f,Offset(-8f,5f),style=Stroke(.65f))
        line(ink,-58,-9,4,-8,24,-4,24,8,13,11,17,33,7,33,-3,15,-28,19,-54,13,-58,-9)
        for (i in 0..4) line(ink.copy(.6f),-52, -6+i*4, 9-i*3,-4+i*4)
        drawCircle(ink,8f,Offset(-8f,5f),style=Stroke(1.3f))
    }

    fun menu() {
        val names = listOf("QT-01","QT-02","QT-03","SEARCH","ANALYSE")
        val step = when {
            f < 1060 -> 0f
            f < 1190 -> 1f
            f < 1370 -> 1.9f+f.ease(1350,1370)*.1f
            f < 1520 -> 0f
            f < 1580 -> 1f
            f < 1950 -> 2f
            else -> (time-65f)/4.8f
        }
        val shift = ((step%1f-.90f)*10).coerceIn(0f,1f)
        for (i in -3..2) {
            val y = i+shift
            val d = abs(y)
            if (d>=3) continue
            val name = names[(step.toInt()-i+5)%5]
            val focus = (1-d).coerceAtLeast(0f)
            text(name,(386-27*focus+16*(d-1).coerceAtLeast(0f)).roundToInt(),
                (32+29*y.coerceIn(-1f,1f)+14*(y-y.coerceIn(-1f,1f))).roundToInt(),
                (13+13*focus).roundToInt(),frost.copy(min(1f,3-d)),stencil)
        }
        text("«",431,30,17)
    }

    fun sights() {
        val panel = this
        val drift = Offset(sin(time*PI.toFloat()/3)*4f,cos(time*PI.toFloat()/2)*3f)
        val progress = f.ease(450,458)
        val zooming = mode==StudioMode.Eliminator && f>=1063
        val destructing = mode==StudioMode.Decomposer && f>=1454
        val scan = when {
            rescan != Int.MIN_VALUE -> rescan+90
            mode == StudioMode.Eliminator -> f-1045
            else -> scanFrame+40
        }
        if (progress>0f) translate(drift.x,drift.y) {
            if (!destructing && (!zooming || panel.f >= 1250)) scale(progress,origin) {
                panel.reticle()
                if (scan in 0..39) panel.ring(34f,if (scan>34) frost else aqua,7f,90f,-180f*scan/35f)
            }
            if (zooming) {
                val t = panel.f.ease(1063,1081)
                scale(5f-4f*t,origin) { panel.zoom() }
                val r = 68f*(1-t)
                if (r>0) rotate(45f,origin) {
                    drawRect(scarlet.copy(.7f),Offset(-r,-r),Size(2*r,2*r),style=Stroke(10f))
                }
            }
            if (destructing) {
                val t = panel.f.ease(1454,1481)
                scale(2.8f-1.8f*t,origin) { panel.destruct() }
            }
        }
        if (mode==StudioMode.Eliminator && scanFrame<0 && f>=mode.start) {
            translate(178f,-70f) { panel.gauge("102.98",120) }
        }
        if (scanFrame<0) return
        if (mode == StudioMode.SG) {
            val scores = listOf("249.62","278.74","284.78","262.82","296.98","102.98")
            scores.forEachIndexed { i, score ->
                val a = PI.toFloat()*(1+i/5f)
                val spread = 1f+.7f*f.ease(2160,2240)*(1-f.ease(2240,2350))
                if (scanFrame>=68) translate(spread*92f*cos(a),spread*68f*sin(a)) {
                    scale(.65f,origin) { panel.reticle() }
                }
                translate(206f*cos(a),13f+203f*sin(a)) { panel.gauge(score,panel.scanFrame-i) }
            }
        } else {
            val travel = scanFrame.ease(-1,6)
            translate(178f*travel,(if (mode==StudioMode.Decomposer) -19f else -70f)*travel) {
                scale(travel,origin) { panel.gauge(if (panel.mode==StudioMode.Warning) warningReading(panel.f)
                    else panel.mode.reading, panel.scanFrame) }
            }
        }
        if (mode==StudioMode.Permission && f>=2730) {
            glow(Offset(0f,70f),155f,scarlet.copy(.15f))
            text("Need Permission",0,72,40,scarlet.copy(.65f+.35f*pulse))
        }
    }

    fun reticle() {
        val panel = this
        ring(30f,fine)
        ring(41f,fine,1f,145f,70f)
        ring(41f,fine,1f,-35f,70f)
        for (x in listOf(-1f,1f)) for (y in listOf(-1f,1f)) scale(x,y,origin) {
            panel.line(frost,8,48,17,48,35,29,45,29,70,5,78,5)
            panel.line(panel.fine,45,32,72,6)
        }
        val r = 5f
        val mark = if(mode==StudioMode.Permission && f>=BOOT_FRAMES) aqua else scarlet
        rotate(45f,origin) {
            drawRect(mark.copy(.25f),Offset(-r,-r),Size(2*r,2*r),style=Stroke(5f))
            drawRect(mark,Offset(-r,-r),Size(2*r,2*r),style=Stroke(1.4f))
        }
    }

    fun zoom() {
        val panel = this
        ticks(92f,180,4f,fine)
        ring(114f,fine)
        for (side in listOf(1f,-1f)) {
            ring(128f,fine,11f,if(side>0) -39f else 141f,78f)
            ring(96f,frost,6f,if(side>0) 58f else 238f,64f)
            for (vertical in listOf(1f,-1f)) scale(side,vertical,origin) {
                panel.line(aqua,13,92,90,23,116,23,width=2f)
                panel.line(panel.fine,37,33,106,101,116,101)
                panel.line(panel.fine,65,87,87,87,114,114)
            }
        }
        line(fine,-160,-84,-160,84)
        repeat(25) { line(fine,-160,it*7-84,if (it%4==0) -149 else -155,it*7-84) }
        text("ZOOM",-151,-91,6)
        text("‹ × 5",-144,0,9)
        text("TARGET LOCK SYSTEM",116,0,6)
        drawCircle(scarlet.copy(.58f),14f+pulse*2,Offset(61f,-34f),style=Stroke(1f))
    }

    fun destruct() {
        val panel = this
        ring(148f,frost)
        ring(139f,scarlet,1.5f)
        ticks(133f,190,4f,scarlet,2f)
        repeat(2) {
            ring(149f,frost,9f,180f*it-64,128f)
            ring(105f,scarlet,6f,180f*it-38,76f)
            text("DESTRUCTION AREA",0,if(it==0) -126 else 126,8,scarlet)
        }
        for (x in listOf(-1f,1f)) for (y in listOf(-1f,1f)) scale(x,y,origin) {
            panel.line(frost,47,81,69,81,195,19,195,0)
            panel.line(frost,39,36,143,132,174,132)
            panel.line(panel.fine,74,64,144,114,166,114)
        }
    }

    fun gauge(score: String, t: Int) {
        if (t < 0) return
        val panel = this
        val color = when (mode) {
            StudioMode.Zero -> frost
            StudioMode.Eliminator -> if (f<mode.scan) scarlet else violet
            StudioMode.Permission -> ink
            else -> scarlet
        }
        if (t < 26) {
            val spread = t.ramp(0,26)
            repeat(120) { i ->
                val angle = i * 3f
                val noise = sin(i*73f+t*.41f)
                val hue = lerp(violet,Color(0xffffbd46),.5f+.5f*cos((angle+32)*PI.toFloat()/180))
                val inner = max(0f,60*spread-12+noise*5)
                val outer = 18+40*spread+noise*7
                rotate(angle,origin) {
                    drawLine(lerp(hue,color,spread), Offset(inner,0f),Offset(outer,0f),3f)
                }
            }
            repeat(2) { ring(54f,frost,1.6f,it*180f+42f,86f) }
            return
        }
        drawCircle(Color.Black.copy(.56f),58f,origin)
        ring(63f,fine)
        ring(58f,frost)
        ring(54f,color.copy(.24f),8f)
        ring(54f,color.copy(.86f),2f)
        repeat(4) {
            rotate(it*90f,origin) { panel.line(aqua,-6,-58,0,-54,6,-58) }
            ring(49f,color.copy(.35f),3f,it*90f+time*30f,58f)
        }
        val decompose = mode==StudioMode.Decomposer
        text(if(decompose) "THREAT STATUS" else "CRIME COEFFICIENT",-10,-27,5)
        val threshold = when(mode) {
            StudioMode.Eliminator -> "300"
            StudioMode.Warning -> "40"
            StudioMode.Zero -> "0"
            else -> "100"
        }
        if (!decompose && mode != StudioMode.Permission) {
            val shrink = t.ease(32,43)
            text(threshold, (15+22*shrink).roundToInt(), (-8+18*shrink).roundToInt(),
                (29-23*shrink).roundToInt())
            if (t<37) text("OVER",-29,-8,6)
        }
        if (t<44) return
        text("TARGET",-28,14,6)
        val elapsed = when {
            rescan >= 0 -> rescan
            decompose -> t-64
            mode==StudioMode.Eliminator -> t-64
            else -> t-54
        }
        val value = if(elapsed<0 && score.contains('.')) {
            val speed = if (mode==StudioMode.Eliminator) .003f else .035f
            val n = (score.toDouble()*100*(1+elapsed*speed)).roundToInt()
            "${n/100}.${(n%100).toString().padStart(2,'0')}"
        } else score
        val shrink = elapsed.ease(19,30)
        val size = if (score=="ERROR") 1f else 1.86f-.86f*shrink
        val highlight = if(mode==StudioMode.Warning) aqua else color
        val number = if (elapsed in 31..38 || value=="ERROR") color else frost
        translate(38*(size-1),-22*(size-1)) {
            scale(size,origin) {
                if (elapsed in 2..10) drawRect(highlight.copy(.42f),Offset(-48f,-22f),Size(98f,29f))
                if (value.contains('.')) {
                    panel.text(value.substringBefore('.'),-14,-7,28,number)
                    panel.text("."+value.substringAfter('.'),29,-5,21,number)
                } else panel.text(value,if(value=="0") 34 else -5,-6,if(value=="A+") 34 else 19,number)
            }
        }
        if (elapsed>=31 || rescan>=0) {
            val verdict = if (decompose) "Eliminate Target" else "EXECUTION"
            text(if (rescan>=0) verdict else verdict.take(elapsed-30),-16,24,7)
        }
    }
}
