import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.key.*
import dev.dominator.hud.*
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.ui.InternalComposeUiApi::class)
class PlaygroundTest {
    @Test
    fun writesOnlyWhatChanged() {
        assertEquals("StudioHud(StudioMode.Zero)", kotlinFor(StudioMode.Zero, StudioMode.Zero.values))
        val own = StudioMode.Warning.values
        val code = kotlinFor(StudioMode.Warning, own.copy(reading = "5$\"", threshold = null, updates = emptyList(), officer = own.officer.copy(name = "A")))
        for (part in listOf("reading = \"5\\$\\\"\"", "threshold = null", "updates = emptyList()", "officer = StudioMode.Warning.values.officer.copy(name = \"A\")"))
            assertContains(code, part)
        assertFalse("verdict" in code || "formerOfficer" in code)
    }

    @Test
    fun colorsAreHex() {
        assertEquals(Color(0xff3ddc84), colorOf(" #3DDC84"))
        assertEquals(colorOf("#3ddc84"), colorOf("3DDC84"))
        for (bad in listOf("", "#12345", "red", "#1234567")) assertNull(colorOf(bad))
        assertContains(kotlinFor(StudioMode.SG, StudioMode.SG.values.copy(color = Color(0xff3ddc84))), "color = Color(0xFF3DDC84)")
    }

    @Test
    fun listsIgnoreGaps() = assertEquals(listOf("1.5", "2"), listed(" 1.5,, 2 , "))

    @Test
    fun newReadingsWaitForUpdate() {
        val scene = ImageComposeScene(1240, 720) { Playground() }
        var time = 0L
        fun picture(frames: Int = 3): ByteArray {
            lateinit var bytes: ByteArray
            repeat(frames) {
                Snapshot.sendApplyNotifications()
                time += 33_333_333L
                scene.render(time).use { bytes = it.encodeToData()!!.bytes }
            }
            return bytes
        }
        fun click(x: Float, y: Float) {
            for (type in listOf(PointerEventType.Move, PointerEventType.Press, PointerEventType.Release)) scene.sendPointerEvent(type, Offset(x, y))
        }
        try {
            val first = picture(240)
            File("build/playground.png").writeBytes(first)
            fun hud(bytes: ByteArray = picture()) = ImageIO.read(bytes.inputStream()).getRGB(0, 0, 900, 670, null, 0, 900).toList()
            fun key(key: Key) = scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
            // Pausing holds the HUD still, so only a new scan can change it.
            click(44f, 697f)
            val still = hud()
            assertEquals(still, hud())
            // Neither the slider nor the field touches it before Update.
            click(1140f, 56f)
            val waiting = picture()
            File("build/playground-slider.png").writeBytes(waiting)
            assertEquals(still, hud(waiting))
            click(1000f, 259f)
            picture()
            key(Key.MoveEnd)
            key(Key.Backspace)
            assertEquals(still, hud())
            click(1180f, 259f)
            val loading = picture(60)
            File("build/playground-loading.png").writeBytes(loading)
            assertNotEquals(still, hud(loading))
            val scanned = picture(240)
            File("build/playground-updated.png").writeBytes(scanned)
            // Enter updates, too.
            click(44f, 697f)
            click(1000f, 259f)
            val before = hud()
            key(Key.Backspace)
            assertEquals(before, hud())
            key(Key.Enter)
            assertNotEquals(before, hud(picture(60)))
            picture(240)
            // The green swatch recolors the bars.
            click(1039f, 474f)
            val painted = picture()
            File("build/playground-color.png").writeBytes(painted)
            val ring = ImageIO.read(painted.inputStream()).getRGB(560, 190, 150, 145, null, 0, 150)
            assertTrue(ring.count { (it shr 8 and 255)-(it shr 16 and 255) > 80 && (it shr 8 and 255)-(it and 255) > 50 } > 300)
        } finally {
            scene.close()
        }
    }
}
