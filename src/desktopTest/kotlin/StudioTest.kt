import androidx.compose.foundation.background
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import dev.dominator.hud.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.min
import kotlin.test.*

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class StudioTest {
    @Test
    fun warningRescans() {
        assertEquals(540, BOOT_FRAMES)
        assertEquals(
            listOf("45.62", "27.10", "27.10", "7.0", "7.0", "0.0"),
            listOf(3859, 3874, 4183, 4198, 4507, 4522).map { warningReading(StudioMode.Warning.values, it) }
        )
    }

    @Test
    fun coefficientsChooseTheirMode() {
        val expected = listOf(
            Triple(0.0, StudioMode.Zero, "0"), Triple(39.999, StudioMode.Zero, "39.99"), Triple(40.0, StudioMode.Warning, "40.00"),
            Triple(99.999, StudioMode.Warning, "99.99"), Triple(100.0, StudioMode.Paralyzer, "100.00"), Triple(187.4, StudioMode.Paralyzer, "187.40"),
            Triple(299.999, StudioMode.Paralyzer, "299.99"), Triple(300.0, StudioMode.Eliminator, "300.00"), Triple(1024.5, StudioMode.Eliminator, "1024.50")
        )
        for ((coefficient, mode, reading) in expected) {
            assertEquals(mode, studioModeFor(coefficient))
            assertEquals(reading, studioValuesFor(coefficient).reading)
        }
        assertEquals(listOf("90","100","400"),listOf(99.0,218.0,421.0).map { studioValuesFor(it).threshold })
        assertEquals(listOf("", "3", "5", "72", "90"), (22..26).map { warningThreshold("90",it) })
        for (bad in listOf(-1.0, Double.NaN, Double.POSITIVE_INFINITY)) assertFailsWith<IllegalArgumentException> { studioModeFor(bad) }
    }

    @Test
    fun updatesReplaceTheReading() {
        val none = StudioValues("88.8")
        assertEquals("88.8", warningReading(none, 4600))
        val mixed = StudioValues("88", updates = listOf("120.5", "CLEAR", "3", "2", "1"))
        assertEquals(listOf("88", "120.5", "CLEAR", "3", "2", "1"), listOf(3859, 3874, 4198, 4522, 4846, 5170).map { warningReading(mixed, it) })
        assertFailsWith<IllegalArgumentException> { StudioValues(area = 100) }
        assertFailsWith<IllegalArgumentException> { StudioValues(targets = List(7) { "1" }) }
    }

    @Test
    fun arbitraryValuesRender() {
        val officer = StudioOfficer("AKANE TSUNEMORI-KOGAMI THE SECOND", "Detective", id = "X-1", serial = "987654321-000042", control = "99", department = "MWPSB")
        val readings = listOf("", "7", "0.5", "187.4", "1024.50", "123456789.1234", "F", "OFFLINE", "A.B", "NOT A NUMBER AT ALL")
        for (mode in StudioMode.entries) for (reading in readings) {
            val values = StudioValues(reading, "1000", listOf("12", "", "LOST"), List(3) { reading }, "STAND DOWN", "Access Granted", 47, "FFFF", officer)
            render(mode, listOf(192, 210, 280, BOOT_FRAMES+OPENING+35, BOOT_FRAMES+OPENING+53, BOOT_FRAMES+OPENING+65, BOOT_FRAMES+400), 440, values) { _, _ -> }
        }
        for (role in listOf("", "I", "감시관", "CHIEF OF THE BUREAU"))
            render(StudioMode.Paralyzer, 190..198, 440, StudioValues("1", officer = StudioOfficer(role = role))) { _, _ -> }
    }

    /** Draws the first scan after the startup. [frames] before [BOOT_FRAMES] are of the startup itself. */
    private fun render(mode: StudioMode, frames: Iterable<Int>, width: Int, values: StudioValues = mode.values, wait: Int = 0, check: (Int, ByteArray) -> Unit) =
        render(Scan(mode, values, BOOT_FRAMES, wait), frames, width, check = check)

    private fun render(scan: Scan, frames: Iterable<Int>, width: Int, aim: () -> Offset? = { null }, check: (Int, ByteArray) -> Unit) {
        val frame = mutableIntStateOf(0)
        val scene = ImageComposeScene(width, width*9/16) {
            StudioFrame(Modifier.background(Color.Black), { scan }, aim) { frame.intValue }
        }
        try {
            for (i in frames) {
                frame.intValue = i
                Snapshot.sendApplyNotifications()
                scene.render(i * 1_000_000_000L / STUDIO_FPS).use { check(i,it.encodeToData()!!.bytes) }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun studioModes() {
        val states = mutableSetOf<Int>()
        for (mode in StudioMode.entries) {
            val settled = BOOT_FRAMES + OPENING + 270
            render(mode,listOf(BOOT_FRAMES,BOOT_FRAMES+OPENING+8,BOOT_FRAMES+OPENING+60,settled),1280) { f, bytes ->
                if (f == settled) {
                    assertTrue(states.add(bytes.contentHashCode()))
                    File("build/studio-$mode.png").writeBytes(bytes)
                    val image = ImageIO.read(bytes.inputStream())
                    val dial = image.getRGB(1060, 0, 210, 215, null, 0, 210)
                    val red = dial.count { (it shr 16 and 255) - (it shr 8 and 255) > 105 }
                    assertEquals(mode == StudioMode.Permission || mode == StudioMode.Warning, red > 100, mode.name)
                }
            }
        }
    }

    /** Warning turns red for a target it scans again, but not for a single reading. */
    @Test
    fun singleReadingsRaiseNoAlarm() {
        fun red(values: StudioValues): Int {
            var count = 0
            render(StudioMode.Warning,listOf(BOOT_FRAMES+OPENING+270),1280,values) { _, bytes ->
                val image = ImageIO.read(bytes.inputStream())
                count = image.getRGB(0,0,1280,720,null,0,1280).count { (it shr 16 and 255) - (it shr 8 and 255) > 105 }
            }
            return count
        }
        // Only the mark in the sight is red.
        assertTrue(red(studioValuesFor(99.0)) < 300)
        assertTrue(red(StudioMode.Warning.values) > 3000)
    }

    /** A gauge's reflection stands out to the left of its border. */
    @Test
    fun gaugesCastAReflection() {
        for (mode in listOf(StudioMode.Paralyzer,StudioMode.Eliminator,StudioMode.Zero)) render(mode,listOf(-10,28,150).map { BOOT_FRAMES+OPENING+it },1280) { f, bytes ->
            val age = f-BOOT_FRAMES-OPENING
            File("build/studio-reflection-$mode-$age.png").writeBytes(bytes)
            val image = ImageIO.read(bytes.inputStream())
            val brightest = (135..140).maxOf { image.getRGB((640+it*1280/880f).toInt(),(360-61*1280/880f).toInt()) and 255 }
            assertEquals(age > 0,brightest > 120,"$mode $age: $brightest")
        }
    }

    /** The dials keep moving for as long as the film's do, without a jump or a rest. */
    @Test
    fun dialsSwapSteadily() {
        assertEquals(0f,0.swapped())
        assertEquals(1f,15.swapped())
        assertTrue((0..14).all { it.inc().swapped()-it.swapped() in .04f..(.13f) })
    }

    /** The dial in use stays in front for the first half of the swap, and both are in place once they stop. */
    @Test
    fun dialsPushInLate() {
        assertEquals(0f,0.pushed())
        assertEquals(1f,15.pushed())
        assertTrue((1..14).all { it.pushed() < it.swapped() && it.pushed() < it.inc().pushed() })
    }

    /** Like buttons, the dial in use is pressed flat before a swap and only the next one pops out after it, whichever way they go. */
    @Test
    fun dialsPressLikeButtons() {
        for (from in listOf(StudioMode.Paralyzer,StudioMode.Eliminator,StudioMode.Decomposer)) for (to in listOf(StudioMode.Paralyzer,StudioMode.Eliminator,StudioMode.Decomposer)) {
            val scan = Scan(to,to.values,0,0,last = Scan(from,from.values,0,0,settled = true))
            fun pressed(now: Int) = (0..2).map { scan.pressed(it,now) }
            fun only(id: Int) = (0..2).map { if (it == id) 0f else 1f }
            val leaves = (0..400).first { scan.clock(it) == to.swap }
            assertEquals(only(from.dial),pressed(0))
            assertEquals(if (from == to) only(to.dial) else listOf(1f,1f,1f),pressed(leaves),"$from to $to")
            assertEquals(only(to.dial),pressed(leaves+60))
        }
    }

    /** Every digit is drawn, and none looks like another. */
    @Test
    fun digitsDiffer() {
        val pictures = mutableSetOf<Int>()
        for (digit in 0..9) render(StudioMode.Paralyzer,listOf(BOOT_FRAMES+OPENING+150),1280,StudioValues("$digit",color = Color.Black)) { _, bytes ->
            val image = ImageIO.read(bytes.inputStream())
            // The last digit's cell, from the left edge of the gauge's reading.
            val cell = image.getRGB(963,238,22,32,null,0,22)
            assertTrue(cell.count { it and 255 > 200 } > 100,"$digit")
            assertTrue(pictures.add(cell.contentHashCode()),"$digit")
        }
        render(StudioMode.Eliminator,listOf(55,150).map { BOOT_FRAMES+OPENING+it },2560,StudioValues("421.00","400")) { f, bytes -> File("build/studio-digits-421-${f-BOOT_FRAMES-OPENING}.png").writeBytes(bytes) }
        for (reading in listOf("358.02","679.14")) render(StudioMode.Paralyzer,listOf(BOOT_FRAMES+OPENING+150),2560,StudioValues(reading,"100")) { _, bytes -> File("build/studio-digits-$reading.png").writeBytes(bytes) }
    }

    /** The middle of the red mark, and of the sight around it. */
    private fun marked(bytes: ByteArray): Pair<Offset, Offset> {
        val image = ImageIO.read(bytes.inputStream())
        fun middle(lit: (Int, Int, Int) -> Boolean): Offset {
            // Sample the ends of both axes without including the gauge above the right arm.
            val at = (248 until 472).flatMap { y ->
                val range = if (abs(y-360) < 24) 465 until 815 else 590 until 690
                range.map { x -> x to y }
            }
                .filter { (x, y) -> image.getRGB(x,y).let { lit(it shr 16 and 255,it shr 8 and 255,it and 255) } }
            return Offset((at.minOf { it.first }+at.maxOf { it.first })/2f,(at.minOf { it.second }+at.maxOf { it.second })/2f)
        }
        return middle { r, g, b -> r > 150 && g < 90 && b < 90 } to middle { _, g, b -> g > 190 && b > 190 }
    }

    /** The sight drifts as a whole, but its mark stays in the middle unless it is given a target. */
    @Test
    fun markStaysBetweenTheArcs() {
        for (mode in listOf(StudioMode.Paralyzer,StudioMode.Zero,StudioMode.Warning)) render(mode,listOf(20,40,150,400).map { BOOT_FRAMES+OPENING+it },1280) { f, bytes ->
            val (mark, sight) = marked(bytes)
            assertTrue((mark-sight).getDistance() <= 1.5f,"$mode $f: $mark in $sight")
            // An arc stands on either side of it, inside the dashes.
            val image = ImageIO.read(bytes.inputStream())
            for (side in listOf(-1,1)) assertTrue((73..81).any { d ->
                image.getRGB((sight.x+side*d).toInt(),sight.y.toInt()) and 255 > 120
            },"$mode $f: no arc on side $side")
        }
    }

    @Test
    fun markFollowsItsAim() {
        val scan = Scan(StudioMode.Paralyzer,StudioMode.Paralyzer.values,BOOT_FRAMES)
        fun at(aim: Offset?): Pair<Offset, Offset> {
            lateinit var found: Pair<Offset, Offset>
            render(scan,listOf(BOOT_FRAMES+OPENING+150),1280,{ aim }) { _, bytes -> found = marked(bytes) }
            return found
        }
        val near = Offset(660f,350f)
        assertTrue((at(near).first-near).getDistance() <= 1.5f)
        // It points toward a target outside the sight, but doesn't leave it.
        val (mark, sight) = at(Offset(1200f,360f))
        assertEquals(24*1280/880f,mark.x-sight.x,2f)
        assertEquals(sight.y,mark.y,2f)
    }

    @Test
    fun startupDissolvesIntoAnyMode() {
        for (mode in StudioMode.entries) {
            val pictures = mutableSetOf<Int>()
            render(mode,listOf(300,BOOT_FRAMES+4,BOOT_FRAMES+18,BOOT_FRAMES+36),880) { f, bytes ->
                assertTrue(pictures.add(bytes.contentHashCode()),"$mode $f")
                if (f == BOOT_FRAMES+18) File("build/studio-from-startup-$mode.png").writeBytes(bytes)
            }
        }
    }

    /** The film's scan takes 35 frames at 23.976 fps from locking on to the gauge, and 38 more to finish its first count. */
    @Test
    fun scansKeepTheFilmsPace() {
        fun frames(film: Int) = Math.round(film*STUDIO_FPS*1001/24000.0).toInt()
        assertEquals(OPENING,frames(35))
        val play = StudioPlay(false,StudioMode.Paralyzer)
        play.step(700)
        play.show(StudioMode.Paralyzer)
        assertTrue(play.scan.wait in 0..LONGEST_WAIT)
        assertEquals(listOf(play.scan),locks(play.scan,play.now).map { it.first })
        // Only the loading takes longer.
        play.step(OPENING+play.scan.wait)
        assertEquals(StudioMode.Paralyzer.scan,play.scan.clock(play.now))
        assertEquals(emptyList(),locks(play.scan,play.now))
        assertEquals(1f,counted(frames(38)))
        assertTrue(counted(frames(38)+1) < .7f)
        assertEquals(1f,counted(frames(45)))
        // Eliminator's list and dials move 74 frames after the gauge leaves, and its safety is off 6 frames later.
        assertEquals(StudioMode.Eliminator.scan+frames(74),StudioMode.Eliminator.turn)
        assertEquals(StudioMode.Eliminator.scan+frames(80),StudioMode.Eliminator.unlock)
    }

    /** Scans differ in their pauses, but each shows the film's beats in order, and none strays far from its pace. */
    @Test
    fun pausesVaryWithoutLosingTheOrder() {
        assertEquals((-44..400).toList(),(-44..400).map { filmFrame(it,emptyList()) })
        val extremes = listOf(PAUSES.map { it.extra.first },PAUSES.map { it.extra.last })
        for (holds in extremes+List(500) { randomHolds() }) {
            val shown = (-44..400).map { filmFrame(it,holds) }
            // The clock never turns back, and skips frames only inside a pause.
            for ((a,b) in shown.zipWithNext()) assertTrue(b >= a && (b-a <= 1 || PAUSES.any { a >= it.from && b <= it.to }),"$holds: $a to $b")
            val moving = (-44..370).filter { f -> PAUSES.none { f in it.from..it.to } }
            for (f in moving) assertEquals(1,shown.count { it == f },"$holds: $f")
            assertEquals(400-holds.sum(),shown.last())
            // The first count ends 1.5 to 2.1 seconds after the gauge opens, and the safety is off 2.5 to 3.6 seconds after.
            assertTrue(shown.indexOf(48)-44 in 45..63,"$holds")
            assertTrue(shown.indexOf(80)-44 in 75..108,"$holds")
        }
        assertTrue(List(50) { randomHolds() }.distinct().size > 20)
    }

    /** The sight opens up for a new target and closes in on it as the arc fills, however long that takes. */
    @Test
    fun sightClosesInWhileAnalyzing() {
        for (wait in listOf(0,LONGEST_WAIT)) {
            val first = Scan(StudioMode.Paralyzer,StudioMode.Paralyzer.values,BOOT_FRAMES,wait)
            val opens = BOOT_FRAMES+OPENING+wait
            val sizes = (BOOT_FRAMES-20..opens+80).map { grip(first,it) }
            assertEquals(1f,sizes.first())
            assertEquals(1f,sizes.last())
            assertEquals(1.12f,sizes.max(),.005f)
            assertEquals(.955f,sizes.min(),.005f)
            assertTrue(sizes.indexOf(sizes.max()) < sizes.indexOf(sizes.min()) && sizes.indexOf(sizes.min()) < opens-(BOOT_FRAMES-20))
            // It never jumps, not even when another scan interrupts it.
            for (at in listOf(opens-25,opens-14,opens+200)) {
                val both = (BOOT_FRAMES-20 until at).map { grip(first,it) }+(at..at+300).map { grip(Scan(StudioMode.Zero,StudioMode.Zero.values,at,last = first),it) }
                assertTrue(both.zipWithNext().all { (a, b) -> abs(a-b) < .04f },"$wait $at: ${both.zipWithNext().maxOf { (a, b) -> abs(a-b) }}")
            }
        }
    }

    /** The threshold snaps into its corner at the film's speed, however long the pause after it is. */
    @Test
    fun thresholdSettlesAtOnce() {
        for (holds in listOf(PAUSES.map { it.extra.first },PAUSES.map { it.extra.last })) {
            val sizes = (0..100).map { shrunk(filmFrame(it,holds)) }
            assertEquals(3,sizes.count { it > 0f && it < 1f },"$holds: $sizes")
        }
    }

    /** The same schedule everywhere: the sight loads while the gauge's place stays empty, then the gauge opens. */
    @Test
    fun gaugesOpenTogetherAfterLoading() {
        for (mode in StudioMode.entries) if (mode != StudioMode.SG) for (wait in listOf(0,LONGEST_WAIT)) {
            val at = listOf(13,37+wait,OPENING+wait-4,OPENING+wait+30)
            val loaded = mutableListOf<Int>()
            val opened = mutableListOf<Int>()
            render(mode,at.map { BOOT_FRAMES+it },880,wait=wait) { f, bytes ->
                val image = ImageIO.read(bytes.inputStream())
                fun lit(x: Int, y: Int, w: Int, h: Int) = image.getRGB(x,y,w,h,null,0,w).count { (it shr 8 and 255) > 110 || (it shr 16 and 255) > 110 }
                loaded += lit(395,200,90,95)
                // The gauge's left half, clear of the dials beside it.
                opened += lit(560,125,60,105)
                if (f == BOOT_FRAMES+37) File("build/studio-loading-$mode.png").writeBytes(bytes)
                if (f == BOOT_FRAMES+OPENING+30) File("build/studio-opened-$mode.png").writeBytes(bytes)
            }
            assertTrue(loaded[1] > loaded[0]+200,"$mode+$wait loads: $loaded")
            assertTrue(opened.take(3).max() < opened[3]/4,"$mode+$wait opens: $opened")
        }
    }

    @Test
    fun viewMatchesTheWindow() {
        for (aspect in listOf(.3f,.46f,.75f,1f,4/3f,1.6f,16/9f,2f,21/9f,4f)) {
            val view = viewFor(aspect)
            assertEquals(aspect,view.width/view.height,.001f*aspect)
            // The sight and its rings always fit.
            assertTrue(view.right >= 300f && view.bottom >= 247.4f,"$aspect $view")
        }
        assertEquals(440f,viewFor(16/9f).right,.01f)
        // Resizing never makes the picture jump.
        val sizes = (30..300).map { viewFor(it/100f).right }
        assertTrue(sizes.zipWithNext().all { (a,b) -> b >= a-.1f && b-a < 12f })
    }

    @Test
    fun panelsFollowTheWindowsCorners() {
        for ((width,height) in listOf(1050 to 450, 600 to 600, 400 to 800)) {
            val scene = ImageComposeScene(width,height) {
                StudioFrame(Modifier.background(Color.Black), { Scan(StudioMode.Paralyzer, StudioMode.Paralyzer.values, BOOT_FRAMES) }) { BOOT_FRAMES+300 }
            }
            val image = try { scene.render().use { ImageIO.read(it.encodeToData()!!.bytes.inputStream()) } } finally { scene.close() }
            val side = min(width,height)/4
            for (x in listOf(0,width-side)) for (y in listOf(0,height-side)) {
                val lit = image.getRGB(x,y,side,side,null,0,side).count { (it and 255) > 120 }
                assertTrue(lit > side*side/100,"$width x $height at $x, $y: $lit")
            }
        }
    }

    @Test
    fun combFollowsTheEnlargedReading() {
        for ((coefficient, warm) in listOf(99.0 to false, 218.0 to true)) {
            val at = BOOT_FRAMES+OPENING
            render(studioModeFor(coefficient), listOf(at+45, at+55, at+62, at+80), 1920, studioValuesFor(coefficient)) { frame, png ->
                // Beside the dial's upper left, where nothing else is drawn.
                val image = ImageIO.read(png.inputStream())
                val pixels = (1268..1276).flatMap { x -> (335..350).map { y -> java.awt.Color(image.getRGB(x,y)) } }
                val lit = pixels.count { if (warm) it.red > 120 && it.red > 2*it.green else it.green > 120 && it.green > 2*it.red }
                // The box behind the reading covers the dark plate.
                val box = java.awt.Color(image.getRGB(1326,371))
                assertEquals(frame == at+62, box.red > 150 && (warm || box.green > 200), "$coefficient at ${frame-at}: $box")
                if (frame == at+55 || frame == at+62) assertTrue(lit > pixels.size/2, "$coefficient: $lit of ${pixels.size}")
                else assertEquals(0, lit, "$coefficient at ${frame-at}")
            }
        }
    }

    @Test
    fun pausesPreserveBothCounts() {
        val mode = StudioMode.Eliminator
        for (holds in listOf(PAUSES.map { it.extra.first },PAUSES.map { it.extra.last })) {
            val scan = Scan(mode,studioValuesFor(421.0),0,LONGEST_WAIT,holds = holds)
            val frames = (0..scan.length).map { scan.clock(it)-mode.scan }
            val digits = frames.filter { it in 35..56 }.map { (counted(it)*9).toInt() }
            assertEquals((0..9)+(3..9),digits.filterIndexed { i, digit -> i == 0 || digits[i-1] != digit })
            // Random holds must not shorten or stretch the verdict flash.
            assertEquals((56..62).toList(),frames.filter { it in 56..62 })
            // The zoom starts before the dials turn, and the safety releases during the swap.
            val zoom = frames.indexOf(78)
            assertEquals((78..108).toList(),frames.subList(zoom,zoom+31))
            assertEquals(zoom+15,frames.indexOf(mode.swap-mode.scan))
            assertEquals(zoom+22,frames.indexOf(mode.unlock-mode.scan))
        }
    }

    @Test
    fun eliminatorZoomClosesAndRebounds() {
        val scan = Scan(StudioMode.Eliminator,studioValuesFor(421.0),BOOT_FRAMES)
        val start = scan.start+OPENING
        render(scan,listOf(78,94,110,145).map { start+it },1280) { now, bytes ->
            val image = ImageIO.read(bytes.inputStream())
            // Sample the left arrow and the lower half of the sight, clear of the gauge.
            fun reach(width: Int, height: Int, lit: (Int,Int,Int) -> Boolean): Float {
                var far = 0
                for (x in -width..0) for (y in -12..height) {
                    val c = image.getRGB(640+x,360+y)
                    if (lit(c shr 16 and 255,c shr 8 and 255,c and 255)) far = maxOf(far,-x,y)
                }
                return far*880f/1280
            }
            val age = now-start
            val arrow = reach(170,12) { r,g,b -> r > 150 && g < 90 && b < 90 }
            assertEquals(if (age == 78) 107f else 26f,arrow,5f,"arrow at $age")
            if (age != 78) {
                // At closure, sample near the center to exclude the cyan scale ticks.
                val arms = reach(if (age == 94) 20 else 75,175) { r,g,b -> r < 100 && g > 195 && b > 195 }
                assertEquals(if (age == 94) 61f else 100f,arms,6f,"arms at $age")
                val arc = reach(14,if (age == 94) 78 else 180) { r,g,b -> minOf(r,g,b) > 190 }
                assertEquals(if (age == 94) 43f else 110f,arc,7f,"arc at $age")
            }
        }
    }

    @Test
    fun numbersCountTwice() {
        assertEquals(listOf("106.12", "118.55", "205.57", "218.00", "143.41", "218.00"), listOf(35, 38, 47, 48, 49, 56).map { counting("218.00", counted(it)) })
        assertEquals("0", counting("0", counted(40)))
        // Below 100 the count starts from almost nothing, as for the 99.00 at 24:42.
        assertEquals(listOf("0.12", "99.00"), listOf(35, 48).map { counting("99.00", counted(it)) })
        assertEquals("0.05", counting("0.05", counted(35)))
        // The film's 421.00 starts from the same number and climbs by about 35 a frame.
        val film = listOf(106.12, 141.11, 176.09, 211.08, 246.07, 281.05, 316.04, 351.03, 386.01, 421.00)
        film.forEachIndexed { i, shown -> assertEquals(shown, counting("421.00", counted(Math.round((i+29)*1.2513).toInt())).toDouble(), .01) }
        assertEquals(listOf("43.58", "28.13"), listOf(3860, 3873).map { warningReading(StudioMode.Warning.values, it) })
        assertEquals("25.9", warningReading(StudioMode.Warning.values, 4184))
    }

    /** Whatever keeps running must look the same a moment before and after a new scan begins. */
    @Test
    fun scansCarryOn() {
        val at = BOOT_FRAMES+700
        for (before in StudioMode.entries) for (after in StudioMode.entries) {
            val first = Scan(before,before.values,BOOT_FRAMES)
            val second = Scan(after,after.values,at,last = first)
            val images = mutableListOf<java.awt.image.BufferedImage>()
            render(first,listOf(at),440) { _, bytes -> images += ImageIO.read(bytes.inputStream()) }
            render(second,listOf(at,at+6),440) { _, bytes -> images += ImageIO.read(bytes.inputStream()) }
            fun apart(a: Int, b: Int): Double {
                val (p, q) = listOf(images[a],images[b]).map { it.getRGB(0,0,440,247,null,0,440) }
                return p.indices.sumOf { i -> listOf(0,8,16).sumOf { abs((p[i] shr it and 255)-(q[i] shr it and 255)) } }.toDouble()/p.size
            }
            assertEquals(0.0,apart(0,1),"$before to $after jumps")
            assertTrue(apart(1,2) < 12,"$before to $after changes by ${apart(1,2)}")
        }
    }

    private fun picture(play: StudioPlay): IntArray {
        var image = IntArray(0)
        render(play.scan,listOf(play.now),440) { _, bytes -> image = ImageIO.read(bytes.inputStream()).getRGB(0,0,440,247,null,0,440) }
        return image
    }

    private fun apart(a: IntArray, b: IntArray) =
        a.indices.sumOf { i -> listOf(0,8,16).sumOf { abs((a[i] shr it and 255)-(b[i] shr it and 255)) } }.toDouble()/a.size

    /** An update starts from the picture on screen, whenever it comes, and ends at the new reading. */
    @Test
    fun updatesChangeTheReadingInPlace() {
        val warning = StudioMode.Warning.values
        for (at in listOf(100,150,200,400,560,640,900,2000)) for ((mode, next, values) in listOf(
            Triple(StudioMode.Paralyzer,StudioMode.Paralyzer,StudioMode.Paralyzer.values.copy(reading = "187.4")),
            Triple(StudioMode.Paralyzer,StudioMode.Eliminator,StudioMode.Eliminator.values.copy(reading = "366.7")),
            Triple(StudioMode.Eliminator,StudioMode.Eliminator,StudioMode.Eliminator.values.copy(reading = "412")),
            Triple(StudioMode.Decomposer,StudioMode.Zero,StudioMode.Zero.values.copy(reading = "12.5")),
            Triple(StudioMode.SG,StudioMode.SG,StudioMode.SG.values.copy(targets = listOf("1","2"))),
            Triple(StudioMode.SG,StudioMode.Warning,warning.copy(reading = "60")),
            Triple(StudioMode.Warning,StudioMode.Warning,warning.copy(reading = "88.8"))
        )) {
            val play = StudioPlay(false,mode)
            play.step(at+play.scan.delay)
            val before = picture(play)
            play.update(next,values)
            val change = apart(before,picture(play))
            assertTrue(change < .05,"$mode to $next at $at jumps by $change")
            play.step(OPENING+play.scan.delay+60)
            assertEquals(if (next == StudioMode.SG) values.targets else listOf(values.reading),play.scan.readings(play.now),"$mode to $next at $at")
        }
    }

    @Test
    fun updatesCountLikeWarning() {
        val play = StudioPlay(false,StudioMode.Paralyzer)
        play.step(600)
        val start = play.now
        play.update(StudioMode.Eliminator,StudioMode.Eliminator.values.copy(reading = "366.70"))
        fun readingAt(frame: Int) = play.scan.readings(start+frame).single()
        assertEquals(listOf("102.98","102.98"),listOf(readingAt(0),readingAt(50)))
        val between = (51..64).map { readingAt(it).toDouble() }
        assertEquals(between.sorted().distinct(),between)
        assertEquals("366.70",readingAt(65))
        // Another one in the middle of it goes on from the number on screen.
        play.step(57)
        val middle = readingAt(57)
        play.update(StudioMode.Eliminator,StudioMode.Eliminator.values.copy(reading = "300.00"))
        assertEquals(middle,play.scan.readings(play.now).single())
        // Warning's own later readings follow the new one.
        val warning = StudioPlay(false,StudioMode.Warning)
        warning.step(5000)
        assertEquals("0.0",warning.scan.readings(warning.now).single())
        warning.update(StudioMode.Warning,StudioMode.Warning.values.copy(reading = "88.8"))
        warning.step(100)
        assertEquals("88.8",warning.scan.readings(warning.now).single())
        warning.step(250)
        assertEquals("27.10",warning.scan.readings(warning.now).single())
    }

    @Test
    fun swayIsSmooth() {
        for (seed in 1..7) for (t in 0..20000) {
            assertTrue(abs(sway(t+1f,seed.toFloat())-sway(t.toFloat(),seed.toFloat())) < .05f)
            assertTrue(abs(sway(t.toFloat(),seed.toFloat())) <= 1f)
        }
    }

    /** Changing the mode again and again, even before the last one has loaded, never makes anything jump. */
    @Test
    fun quickChangesDontJump() {
        for (pace in listOf(3,9,14,25)) {
            val play = StudioPlay(false,StudioMode.Paralyzer)
            repeat(12) { i ->
                play.step(pace)
                fun picture(): IntArray {
                    var image = IntArray(0)
                    render(play.scan,listOf(play.now),440) { _, bytes -> image = ImageIO.read(bytes.inputStream()).getRGB(0,0,440,247,null,0,440) }
                    return image
                }
                val before = picture()
                play.show(StudioMode.entries[(i+1)%7])
                val after = picture()
                val change = before.indices.sumOf { p -> listOf(0,8,16).sumOf { abs((before[p] shr it and 255)-(after[p] shr it and 255)) } }.toDouble()/before.size
                assertTrue(change < .05,"changes by $change at pace $pace, $i")
            }
        }
    }

    @Test
    fun quickChangesKeepTheWholePicture() {
        val play = StudioPlay(false,StudioMode.Paralyzer)
        repeat(12) { i ->
            play.show(StudioMode.entries[i%7])
            play.step(4)
            val shown = pictures(play.scan,play.now)
            assertEquals(1f,shown.sumOf { it.third.toDouble() }.toFloat(),.001f)
            assertTrue(shown.size <= 5)
        }
        // Replaying or scrubbing never moves the HUD's own clock.
        val now = play.now
        play.show(StudioMode.Zero)
        play.seek(200)
        assertEquals(now,play.now)
        assertEquals(200,play.elapsed)
        // During the startup, a new target only changes what follows it.
        val fresh = StudioPlay(true,StudioMode.Paralyzer)
        fresh.step(100)
        fresh.show(StudioMode.Warning)
        assertEquals(100,fresh.now)
        assertEquals(BOOT_FRAMES,fresh.scan.start)
    }

    @Test
    fun startup() {
        val export = System.getenv("STUDIO_EXPORT") == "1"
        val folder = File("build/studio").apply { mkdirs() }
        val keys = listOf(0,28,30,45,60,90,99,120,150,165,180,210,270,318,333,345,360,375,390,405,450,458,539,540,600,645,696,750)
        render(StudioMode.Paralyzer,if(export) 0..779 else keys, 880) { f,bytes ->
            File(folder,"$f.png").writeBytes(bytes)
            if (f !in keys) return@render
            val image = ImageIO.read(bytes.inputStream())
            fun bright(x:Int,y:Int,w:Int,h:Int) = image.getRGB(x,y,w,h,null,0,w).count { (it and 255)>135 }
            when(f) {
                0,28 -> assertEquals(0,bright(0,0,880,495))
                90 -> assertTrue(bright(408,211,64,72)>500)
                210 -> assertTrue(bright(300,155,280,180)>1500)
                360,390 -> assertTrue(bright(290,95,300,300)>1000)
                405,450 -> assertEquals(0,bright(430,237,20,20))
                458,539,540 -> assertTrue(bright(355,195,170,105)>15)
            }
        }
    }
}
