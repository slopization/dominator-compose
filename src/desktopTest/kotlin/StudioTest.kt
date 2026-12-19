import androidx.compose.foundation.background
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.dominator.hud.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.min
import kotlin.test.*

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
class StudioTest {
    @Test
    fun chapterCutsAndRescans() {
        assertEquals(540, BOOT_FRAMES)
        assertEquals(BOOT_FRAMES, StudioMode.Paralyzer.start)
        val cuts = listOf(540, 990, 1350, 1950, 2400, 2850, 3240, 4680)
        StudioMode.entries.forEachIndexed { index, mode ->
            assertEquals(mode, modeAt(cuts[index]))
            assertEquals(mode, modeAt(cuts[index + 1] - 1))
        }
        assertEquals(cuts.last(), STUDIO_END)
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
            render(mode, listOf(192, 210, 280, mode.start+OPENING+35, mode.start+OPENING+53, mode.start+OPENING+65, mode.start+400), 440, values) { _, _ -> }
        }
        for (role in listOf("", "I", "감시관", "CHIEF OF THE BUREAU"))
            render(StudioMode.Paralyzer, 190..198, 440, StudioValues("1", officer = StudioOfficer(role = role))) { _, _ -> }
    }

    private fun render(mode: StudioMode, frames: Iterable<Int>, width: Int, values: StudioValues = mode.values, booted: Boolean = mode == StudioMode.Paralyzer, wait: Int = 0, check: (Int, ByteArray) -> Unit) {
        val frame = mutableIntStateOf(0)
        val scene = ImageComposeScene(width, width*9/16) {
            StudioFrame(mode, Modifier.background(Color.Black), values, booted = booted, wait = { wait }) { frame.intValue }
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
            val settled = mode.start + OPENING + 270
            render(mode,listOf(mode.start,mode.start+OPENING+8,mode.start+OPENING+60,settled),1280) { f, bytes ->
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

    @Test
    fun startupDissolvesIntoAnyMode() {
        for (mode in StudioMode.entries) {
            val pictures = mutableSetOf<Int>()
            render(mode,listOf(300,mode.start+4,mode.start+18,mode.start+36),880,booted=true) { f, bytes ->
                assertTrue(pictures.add(bytes.contentHashCode()),"$mode $f")
                if (f == mode.start+18) File("build/studio-from-startup-$mode.png").writeBytes(bytes)
            }
        }
    }

    /** The same schedule everywhere: the sight loads while the gauge's place stays empty, then the gauge opens. */
    @Test
    fun gaugesOpenTogetherAfterLoading() {
        for (mode in StudioMode.entries) if (mode != StudioMode.SG) for (wait in listOf(0,LONGEST_WAIT)) {
            val at = listOf(49,70+wait/2,OPENING+wait-4,OPENING+wait+30)
            val loaded = mutableListOf<Int>()
            val opened = mutableListOf<Int>()
            render(mode,at.map { mode.start+it },880,booted=true,wait=wait) { f, bytes ->
                val image = ImageIO.read(bytes.inputStream())
                fun lit(x: Int, y: Int, w: Int, h: Int) = image.getRGB(x,y,w,h,null,0,w).count { (it shr 8 and 255) > 110 || (it shr 16 and 255) > 110 }
                loaded += lit(395,200,90,95)
                // The gauge's left half, clear of the dials beside it.
                opened += lit(560,125,60,105)
                if (f == mode.start+70) File("build/studio-loading-$mode.png").writeBytes(bytes)
                if (f == mode.start+OPENING+30) File("build/studio-opened-$mode.png").writeBytes(bytes)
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
                StudioFrame(StudioMode.Paralyzer, Modifier.background(Color.Black)) { StudioMode.Paralyzer.start+300 }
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
    fun numbersCountInTwoParts() {
        assertEquals(listOf("81.43", "84.51", "102.98"), listOf(14, 12, 0).map { counting("102.98", .015f, it) })
        assertEquals("0", counting("0", .015f, 9))
        assertEquals(listOf("43.58", "28.13"), listOf(3860, 3873).map { warningReading(StudioMode.Warning.values, it) })
        assertEquals("25.9", warningReading(StudioMode.Warning.values, 4184))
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
