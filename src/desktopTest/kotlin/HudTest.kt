import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import dev.dominator.hud.DominatorHud
import dev.dominator.hud.HudFrame
import dev.dominator.hud.HUD_FRAMES
import dev.dominator.hud.IDLE_FRAMES
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

class HudTest {
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    @Test
    fun renderTransparentModes() {
        for (value in listOf(999, 1000, 1936, 2999, 3000, 3351)) {
            val scene = ImageComposeScene(1920, 1080) {
                DominatorHud(value, Modifier.fillMaxSize(), animate = false)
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
            HudFrame(3351, Modifier.background(Color(0xff01070b))) { time.intValue }
        }
        try {
            val export = System.getenv("HUD_EXPORT") == "1"
            val loopEnd = HUD_FRAMES + IDLE_FRAMES
            val frames = if (export) (0..loopEnd).toList() else listOf(0, 15, 31, 32, 33, 34, 35, 39, 40, 45, 46, 47, 57, 60, 63, 112, HUD_FRAMES, HUD_FRAMES + 66, loopEnd)
            val folder = File("build/frames").apply { mkdirs() }
            var settledRing: IntArray? = null
            var firstIdle: ByteArray? = null
            for (frame in frames) {
                time.intValue = frame
                androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
                val bytes = scene.render(frame * 1_000_000_000L / 30).use { it.encodeToData()!!.bytes }
                when (frame) {
                    HUD_FRAMES -> firstIdle = bytes
                    HUD_FRAMES + 66 -> assertFalse(bytes.contentEquals(firstIdle))
                    loopEnd -> assertContentEquals(firstIdle, bytes, "idle sequence did not wrap cleanly")
                }
                if (export) File(folder, "$frame.png").writeBytes(bytes)
                // The full coefficient panel stays still while the safety panel changes.
                if (frame in listOf(45, 47, 57, 63, 75, 112, HUD_FRAMES + 66, loopEnd)) {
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
}
