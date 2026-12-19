import androidx.compose.foundation.background
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.dominator.hud.*
import java.io.File
import javax.imageio.ImageIO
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
            listOf(3858, 3873, 4183, 4198, 4521, 4536).map(::warningReading)
        )
    }

    private fun render(mode: StudioMode, frames: Iterable<Int>, width: Int, check: (Int, ByteArray) -> Unit) {
        val frame = mutableIntStateOf(0)
        val scene = ImageComposeScene(width, width*9/16) {
            StudioFrame(mode, Modifier.background(Color.Black)) { frame.intValue }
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
            val settled = mode.start + 330
            render(mode,listOf(mode.start,mode.scan+8,mode.scan+60,settled),1280) { f, bytes ->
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
