import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import dev.dominator.hud.DominatorHud
import dev.dominator.hud.DominatorOfficer
import dev.dominator.hud.DominatorStyle
import dev.dominator.hud.DominatorTarget
import dev.dominator.hud.DominatorValues
import dev.dominator.hud.limitParts
import dev.dominator.hud.HudFrame
import dev.dominator.hud.HudPlay
import dev.dominator.hud.HudScan
import dev.dominator.hud.hudScan
import dev.dominator.hud.shares
import dev.dominator.hud.GAUGE_FRAME
import dev.dominator.hud.ANALYSE
import dev.dominator.hud.LOCK
import dev.dominator.hud.analysed
import dev.dominator.hud.barLead
import dev.dominator.hud.lettersAt
import dev.dominator.hud.IDLE_FRAMES
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

/** A single scan of a HUD that has just been switched on, at [time] in frames. */
@androidx.compose.runtime.Composable
private fun HudFrame(coefficient: Int, modifier: Modifier, values: DominatorValues = DominatorValues(), style: DominatorStyle = DominatorStyle.Flat, time: () -> Float) =
    HudFrame(modifier, { hudScan(coefficient, values, style) }, style) { (time() * 2).toInt() }

class HudTest {
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun renderTransparentModes() {
        for (value in listOf(999, 1000, 1936, 2999, 3000, 3351)) {
            val scene = ImageComposeScene(1920, 1080) {
                DominatorHud(value, Modifier.fillMaxSize(), animate = false, style = DominatorStyle.Projected)
            }
            try {
                val png = scene.render().use { it.encodeToData()!!.bytes }
                val image = ImageIO.read(png.inputStream())
                assertEquals(0, image.getRGB(0, 0))
                assertTrue(image.getRGB(938, 545) ushr 24 > 200)
                fun hasRed(x: Int, y: Int, w: Int, h: Int) =
                    image.getRGB(x, y, w, h, null, 0, w).any {
                        (it ushr 24 > 180) && (it and 255 < 135) && (it shr 16 and 255 > 200)
                    }
                assertEquals(value >= 1000, hasRed(930, 520, 52, 52))
                File("build/hud-$value.png").writeBytes(png)
                if (value == 3351) {
                    val preview = java.awt.image.BufferedImage(1920, 1080, java.awt.image.BufferedImage.TYPE_INT_RGB)
                    val graphics = preview.createGraphics()
                    graphics.drawImage(image, 0, 0, java.awt.Color(1, 7, 11), null)
                    graphics.dispose()
                    ImageIO.write(preview, "png", File("build/preview.png"))
                }
            } finally {
                scene.close()
            }
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun scanSequence() {
        val time = mutableIntStateOf(0)
        val scene = ImageComposeScene(1280, 720) {
            HudFrame(3351, Modifier.background(Color(0xff01070b)), style = DominatorStyle.Projected) { time.intValue.toFloat() }
        }
        try {
            val export = System.getenv("HUD_EXPORT") == "1"
            val frames = if (export) (0..IDLE_FRAMES).toList() else listOf(0, 15, 31, 32, 33, 34, 35, 39, 40, 45, 46, 47, 57, 60, 63, 112, 179, IDLE_FRAMES)
            val folder = File("build/frames").apply { mkdirs() }
            var settledRing: IntArray? = null
            for (frame in frames) {
                time.intValue = frame
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                val bytes = scene.render(frame * 1_000_000_000L / 30).use { it.encodeToData()!!.bytes }
                if (export) File(folder, "$frame.png").writeBytes(bytes)
                // The full coefficient panel stays still while the safety panel changes.
                if (frame in listOf(45, 47, 57, 63, 75, 112, 179, IDLE_FRAMES)) {
                    val ring = ImageIO.read(bytes.inputStream()).getRGB(680, 228, 200, 146, null, 0, 200)
                    if (frame == 45) settledRing = ring
                    assertContentEquals(settledRing, ring, "coefficient panel moved at frame $frame")
                }
                // Probe the clear margins of the two cyan highlight rectangles.
                if (frame in 31..35 || frame in listOf(39, 40, 45)) {
                    val image = ImageIO.read(bytes.inputStream())
                    fun cyanAt(x: Int, y: Int): Boolean {
                        val pixel = java.awt.Color(image.getRGB(x,y))
                        return pixel.green - pixel.red > 50
                    }
                    assertEquals(frame == 32, cyanAt(747, 281), "coefficient flash at $frame")
                    assertEquals(frame in 33..34, cyanAt(872, 289), "threshold flash at $frame")
                    assertEquals(frame in 40..43, cyanAt(825, 330), "verdict flash at $frame")
                }
                if (frame in listOf(0, 15, 32, 63, 112)) {
                    val pixel = java.awt.Color(ImageIO.read(bytes.inputStream()).getRGB(637, 363))
                    when (frame) {
                        0, 15 -> assertTrue(pixel.red < 10 && pixel.green < 10)
                        else -> assertTrue(pixel.red > pixel.green)
                    }
                }
            }
        } finally {
            scene.close()
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun render(coefficient: Int, values: DominatorValues, frames: Iterable<Int>, style: DominatorStyle = DominatorStyle.Projected, width: Int = 1920, height: Int = 1080, check: (Int, ByteArray) -> Unit) {
        val time = mutableIntStateOf(0)
        val scene = ImageComposeScene(width, height) {
            HudFrame(coefficient, Modifier.background(Color(if (style == DominatorStyle.Flat) 0xff000000 else 0xff01070b)), values, style) { time.intValue.toFloat() }
        }
        try {
            for (frame in frames) {
                time.intValue = frame
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                scene.render(frame * 1_000_000_000L / 30).use { check(frame, it.encodeToData()!!.bytes) }
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun customValues() {
        val green = Color(0xff3ddc84)
        fun sight(coefficient: Int, values: DominatorValues): java.awt.Color {
            var pixel = java.awt.Color.BLACK
            render(coefficient, values, listOf(IDLE_FRAMES)) { _, png -> pixel = java.awt.Color(ImageIO.read(png.inputStream()).getRGB(938, 545)) }
            return pixel
        }
        fun isGreen(c: java.awt.Color) = c.green > c.red + 80 && c.green > c.blue + 50
        assertTrue(isGreen(sight(3351, DominatorValues(accent = green))))
        assertTrue(isGreen(sight(724, DominatorValues(color = green))), "the sight follows the color below 100")
        assertFalse(isGreen(sight(3351, DominatorValues(color = green))), "the sight stays pink from 100")

        val custom = DominatorValues(
            "≥ 250", "Stand down", 47, "FFFF01", DominatorOfficer("AKANE TSUNEMORI", "INSPECTOR", "PUBLIC SAFETY BUREAU"),
            listOf("SCAN", "TRACE", "REPORT"), green, Color(0xffffb000)
        )
        render(3351, custom, listOf(18, 42, IDLE_FRAMES)) { frame, png -> File("build/hud-custom-$frame.png").writeBytes(png) }
    }

    @Test
    fun arbitraryValuesRender() {
        val frames = listOf(0, 15, 18, 33, 42, 63, 110, 127, 139, IDLE_FRAMES)
        for (style in DominatorStyle.entries) for (text in listOf("", " ", "I", "감시관", "CHIEF OF THE PUBLIC SAFETY BUREAU AND EVERYTHING ELSE")) for (coefficient in listOf(724, 3351))
            render(coefficient, DominatorValues(text, text, 99, text, DominatorOfficer(text, text, text), listOf(text)), frames, style) { frame, png ->
                if (text.length > 9 && frame == IDLE_FRAMES) File("build/hud-long-$style-$coefficient.png").writeBytes(png)
            }
        assertFailsWith<IllegalArgumentException> { DominatorValues(area = 100) }
        assertFailsWith<IllegalArgumentException> { DominatorValues(triggers = emptyList()) }
    }

    @Test
    fun flatStyle() {
        // Points of the recreation, with the color it has there.
        fun check(image: java.awt.image.BufferedImage, x: Int, y: Int, r: Int, g: Int, b: Int) {
            val pixel = java.awt.Color(image.getRGB(x, y))
            val off = maxOf(kotlin.math.abs(pixel.red - r), kotlin.math.abs(pixel.green - g), kotlin.math.abs(pixel.blue - b))
            assertTrue(off <= 14, "$x, $y is $pixel, not $r, $g, $b")
        }
        for ((coefficient, red, green, blue) in listOf(listOf(521, 28, 73, 101), listOf(1274, 126, 109, 3), listOf(3351, 126, 0, 83)))
            render(coefficient, DominatorValues(), listOf(0, 60, GAUGE_FRAME + 40, GAUGE_FRAME + 68, IDLE_FRAMES), DominatorStyle.Flat) { frame, png ->
                File("build/flat-$coefficient-$frame.png").writeBytes(png)
                if (frame != IDLE_FRAMES) return@render
                val image = ImageIO.read(png.inputStream())
                check(image, 1010, 340, red, green, blue)
                check(image, 80, 540, 0, 127, 128)
                check(image, 160, 130, 178, 178, 178)
                check(image, 170, 795, 0, 178, 178)
                check(image, 1580, 100, 37, 37, 37)
                check(image, 1870, 500, 204, 204, 204)
                check(image, 258, 517, 102, 102, 102)
                check(image, 360, 2, 51, 51, 51)
                check(image, 960, 523, 255, 96, 96)
            }
        for ((width, height) in listOf(2400 to 800, 1000 to 1000, 600 to 1200))
            render(3351, DominatorValues(), listOf(IDLE_FRAMES), DominatorStyle.Flat, width, height) { _, png -> File("build/flat-${width}x$height.png").writeBytes(png) }
    }

    @Test
    fun limitsAreSpelledOut() {
        assertEquals("OVER" to "300", limitParts("≥ 300"))
        assertEquals("UNDER" to "60", limitParts("<= 60"))
        assertEquals("" to "300", limitParts("300"))
        assertEquals("" to "", limitParts(" "))
    }

    /** The gauge at the video's own frames, counted from the first one with its ring. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun flatGaugeFollowsTheVideo() {
        val time = androidx.compose.runtime.mutableFloatStateOf(0f)
        val scene = ImageComposeScene(1920, 1080) {
            HudFrame(3351, Modifier.background(Color.Black)) { time.floatValue }
        }
        val folder = File("build/gauge").apply { deleteRecursively(); mkdirs() }
        try {
            for (tick in -1..126) {
                time.floatValue = GAUGE_FRAME + tick / 2f
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                val png = scene.render((tick + 1) * 1_000_000_000L / 60).use { it.encodeToData()!!.bytes }
                val image = ImageIO.read(png.inputStream())
                ImageIO.write(image.getSubimage(950, 215, 400, 278), "png", File(folder, "%03d.png".format(tick + 1)))
                fun at(x: Int, y: Int) = java.awt.Color(image.getRGB(x, y))
                fun lit(x: Int, y: Int) = at(x, y).red > 150
                fun cyan(x: Int, y: Int) = at(x, y).let { it.green > 150 && it.red < 60 }
                assertEquals(tick >= 0, lit(1092, 229), "ring at $tick")
                assertEquals(tick in 0..8, lit(1202, 296), "upper gap at $tick")
                assertEquals(tick in 0..10, lit(1210, 391), "lower gap at $tick")
                assertEquals(tick in 59..60, cyan(1100, 365) && cyan(1215, 314), "announced limit's flash at $tick")
                assertEquals(tick in 85..86, cyan(1041, 317), "reading's flash at $tick")
                assertEquals(tick in 86..87, cyan(1250, 368), "limit's flash at $tick")
                assertEquals(tick in 111..112, cyan(1172, 431), "verdict's flash at $tick")
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun lettersAndBarsKeepTime() {
        // The first tick with each further letter of "335.1", "300" and "Execution" in the video.
        fun ticks(length: Int, span: Int) = (1..length).map { n -> (0..60).first { lettersAt(it, length, span) == n } }
        assertEquals(listOf(0, 2, 4, 6, 7), ticks(5, 7))
        assertEquals(listOf(0, 2, 4), ticks(3, 5))
        assertEquals(listOf(0, 2, 4, 6, 7, 9, 11, 13, 14), ticks(9, 17))
        assertEquals(40, lettersAt(17, 40, 17))
        assertEquals(0, lettersAt(5, 0, 17))
        assertNull(barLead(24))
        for ((tick, lead) in listOf(25 to .1f, 26 to .75f, 27 to 1.23f, 29 to 1.9f, 32 to 2.49f, 43 to 3f)) assertEquals(lead, barLead(tick)!!, .05f, "bars at $tick")
    }

    /** The lock-on and the analysis bar at the video's own frames, counted back from the first one with the gauge's ring. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun flatScanFollowsTheVideo() {
        val time = androidx.compose.runtime.mutableFloatStateOf(0f)
        val scene = ImageComposeScene(1920, 1080) {
            HudFrame(3351, Modifier.background(Color.Black)) { time.floatValue }
        }
        val folder = File("build/scan").apply { deleteRecursively(); mkdirs() }
        try {
            for (tick in LOCK - 2..6) {
                time.floatValue = GAUGE_FRAME + tick / 2f
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                val png = scene.render((tick - LOCK + 2) * 1_000_000_000L / 60).use { it.encodeToData()!!.bytes }
                val image = ImageIO.read(png.inputStream())
                File(folder, "%03d.png".format(tick - LOCK + 2)).writeBytes(png)
                fun at(x: Int, y: Int) = java.awt.Color(image.getRGB(x, y))
                val sight = at(960, 523)
                when (tick) {
                    in LOCK - 2 until LOCK -> assertTrue(sight.red < 20 && sight.green > 130, "waiting sight at $tick")
                    LOCK -> assertEquals(java.awt.Color.BLACK, sight, "the sight vanishes")
                    -77 -> assertTrue(sight.green > 245, "white sight")
                    -67 -> assertEquals(133, sight.green, 16, "cooling sight")
                    in -64..6 -> assertEquals(96, sight.green, 3, "locked sight at $tick")
                }
                if (tick >= -77) assertEquals(tick < -52, at(1060, 540).red > 200, "dots at $tick")
                // The far bracket is in its place only while the panel faces us.
                if (tick >= -77) assertEquals(tick in ANALYSE + 2..-1, at(1277, 520).red > 100, "panel at $tick")
                if (tick == -27) {
                    assertTrue(at(1159, 520).green > 190 && at(1159, 520).red < 100)
                    assertEquals(java.awt.Color.BLACK, at(1165, 520))
                }
                if (tick in -4..-2) assertEquals(java.awt.Color.WHITE, at(1100, 520), "full bar at $tick")
            }
        } finally {
            scene.close()
        }
        for ((tick, share) in listOf(-50 to 0f, -45 to .11f, -33 to .38f, -21 to .64f, -9 to .91f, -2 to 1f)) assertEquals(share, analysed(tick), .01f)
    }

    private fun assertEquals(expected: Int, actual: Int, tolerance: Int, message: String) =
        assertTrue(kotlin.math.abs(expected - actual) <= tolerance, "$message: $actual instead of $expected")

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun ticks(coefficient: Int, values: DominatorValues, ticks: Iterable<Int>, check: (Int, java.awt.image.BufferedImage) -> Unit) {
        val time = androidx.compose.runtime.mutableFloatStateOf(0f)
        val scene = ImageComposeScene(1920, 1080) { HudFrame(coefficient, Modifier.background(Color.Black), values) { time.floatValue } }
        try {
            for (tick in ticks) {
                time.floatValue = GAUGE_FRAME + tick / 2f
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                check(tick, scene.render((tick + 200) * 1_000_000_000L / 60).use { ImageIO.read(it.encodeToData()!!.bytes.inputStream()) })
            }
        } finally {
            scene.close()
        }
    }

    @Test
    fun decomposerFollowsTheVideo() {
        val folder = File("build/decomposer").apply { deleteRecursively(); mkdirs() }
        ticks(0, DominatorValues(threat = "A+"), listOf(0, 3, 7, 20, 41, 45, 58, 59, 60, 61, 62, 65, 66, 69, 72, 73, 76, 84, 85, 86, 87, 93, 98, 99, 110, 111, 112, 113, 150)) { tick, image ->
            ImageIO.write(image, "png", File(folder, "%03d.png".format(tick)))
            fun at(x: Int, y: Int) = java.awt.Color(image.getRGB(x, y))
            fun cyan(x: Int, y: Int) = at(x, y).let { it.green > 150 && it.red < 60 }
            assertEquals(tick >= 7, at(1092, 229).red > 150, "full ring at $tick")
            assertEquals(tick in 59..60, cyan(1047, 355), "notice's flash at $tick")
            assertEquals(tick in 85..86, cyan(1052, 368), "grade's flash at $tick")
            assertEquals(tick in 111..112, cyan(1212, 404), "verdict's flash at $tick")
            // The arcs' light, at two of the video's points in each corner.
            val red = ((tick - 62) / 14f).coerceIn(0f, 1f) * 122
            for ((x, y) in listOf(431 to 108, 307 to 250)) for (p in listOf(x to y, 1919 - x to y, x to 1079 - y, 1919 - x to 1079 - y)) {
                val light = at(p.first, p.second)
                if (light.green < 30) assertEquals(red.toInt(), light.red, 8, "light at $p, $tick")
            }
        }
    }

    @Test
    fun targetsCardOpensBesideTheReading() {
        val folder = File("build/target").apply { deleteRecursively(); mkdirs() }
        ticks(1274, DominatorValues(target = DominatorTarget()), listOf(76, 77, 78, 80, 84, 90, 95, 100, 106, 107, 108, 110, 115, 125, 154)) { tick, image ->
            ImageIO.write(image, "png", File(folder, "%03d.png".format(tick)))
            // A white corner of the card's serial tag, and an edge of the portrait's frame.
            assertEquals(tick >= 90, image.getRGB(1200, 553) and 255 > 200, "card at $tick")
            assertEquals(tick >= 115, java.awt.Color(image.getRGB(1458, 830)).let { it.green > 150 && it.red < 80 }, "record at $tick")
        }
        for ((width, height) in listOf(2400 to 800, 1000 to 1000, 600 to 1200)) for (values in listOf(DominatorValues(target = DominatorTarget()), DominatorValues(threat = "A+")))
            render(1274, values, listOf(IDLE_FRAMES), DominatorStyle.Flat, width, height) { _, png ->
                File("build/flat-${if (values.threat == null) "target" else "threat"}-${width}x$height.png").writeBytes(png)
            }
    }

    @Test
    fun arbitraryTargetsAndThreatsRender() {
        for (text in listOf("", " ", "감시관", "CHIEF OF THE PUBLIC SAFETY BUREAU AND EVERYTHING ELSE\nAND MORE")) {
            val officer = DominatorOfficer(text, text, text, text, text, text, text)
            render(1274, DominatorValues(text, text, threat = text, target = DominatorTarget(officer, text, text)), listOf(0, 90, 105, 115, 125, 139, 150, IDLE_FRAMES), DominatorStyle.Flat) { _, _ -> }
        }
        // The earlier style has neither.
        var plain: ByteArray? = null
        for (values in listOf(DominatorValues(), DominatorValues(threat = "A+", target = DominatorTarget()))) render(1274, values, listOf(IDLE_FRAMES)) { _, png ->
            if (plain == null) plain = png else assertContentEquals(plain, png)
        }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun pictures(style: DominatorStyle, at: List<Pair<HudScan, Int>>): List<IntArray> {
        var now = at[0]
        val tick = mutableIntStateOf(0)
        val scene = ImageComposeScene(480, 270) {
            HudFrame(Modifier.background(Color.Black), { tick.intValue; now.first }, style) { tick.intValue; now.second }
        }
        try {
            return at.mapIndexed { i, it ->
                now = it
                tick.intValue = i + 1
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                scene.render(i * 1_000_000_000L / 60).use { ImageIO.read(it.encodeToData()!!.bytes.inputStream()).getRGB(0, 0, 480, 270, null, 0, 480) }
            }
        } finally {
            scene.close()
        }
    }

    private fun apart(a: IntArray, b: IntArray) =
        a.indices.sumOf { i -> listOf(0, 8, 16).sumOf { kotlin.math.abs((a[i] shr it and 255) - (b[i] shr it and 255)) } }.toDouble() / a.size

    /** Nothing jumps when a new scan begins, whether the last one has finished or not. */
    @Test
    fun scansCarryOn() {
        val samples = listOf(hudScan(3351), hudScan(1936, DominatorValues(target = DominatorTarget())), hudScan(724), hudScan(0, DominatorValues(threat = "A+")))
        for (style in DominatorStyle.entries) for ((i, before) in samples.withIndex()) for ((j, after) in samples.withIndex()) for (at in listOf(150, 230, 900)) {
            // Scans cut short need only one successor each.
            if (at < 900 && j != (i + 1) % samples.size) continue
            val play = HudPlay(before)
            play.advance(at)
            val shown = mutableListOf(play.scan to play.now)
            play.show(after)
            // Right after these, the sight flies in to lock on.
            repeat(38) { shown += play.scan to play.now; play.advance(2) }
            val images = pictures(style, shown)
            // The last scan may still be busy, so compare with how much it would have moved by itself.
            val alone = pictures(style, shown.map { (_, now) -> before to now })
            assertEquals(0.0, apart(images[0], images[1]), "$style ${before.mode} to ${after.mode} at $at jumps")
            for (i in 2 until images.size) {
                val change = apart(images[i - 1], images[i])
                assertTrue(change < 4 + apart(alone[i - 1], alone[i]), "$style ${before.mode} to ${after.mode} at $at changes by $change after $i frames")
            }
        }
    }

    @Test
    fun onlyNewReadingsScanAgain() {
        val play = HudPlay(hudScan(3351))
        play.advance(500)
        play.update(hudScan(3351, DominatorValues(area = 40)))
        assertNull(play.scan.last)
        assertEquals(40, play.scan.values.area)
        play.update(hudScan(724))
        assertEquals(500, play.scan.start)
        // Scans that never came into view leave nothing behind.
        repeat(50) { play.show(hudScan(1936)); play.advance(1) }
        assertEquals("335.1", play.scan.last!!.reading)
        repeat(50) { play.show(hudScan(1936)); play.advance(20); assertEquals(1f, play.scan.shares(play.now).map { it.second }.sum(), .001f) }
        play.advance(1000)
        play.show(hudScan(724))
        play.advance(1000)
        play.show(hudScan(724))
        assertTrue(play.scan.last!!.last!!.settled)
    }
}
