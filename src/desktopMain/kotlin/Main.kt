import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import dev.dominator.hud.*

fun main() = application {
    var studio by remember { mutableStateOf(true) }
    var frame by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var replay by remember { mutableIntStateOf(0) }
    val samples = remember { listOf(3351, 1936, 724) }
    var index by remember { mutableIntStateOf(0) }
    val mode by remember { derivedStateOf { modeAt(frame) } }
    val name by remember { derivedStateOf {
        when {
            !studio -> "Classic"
            frame < BOOT_FRAMES -> "Startup"
            else -> mode.name
        }
    } }
    fun seek(to: Int, freeze: Boolean = false) {
        frame = to.coerceIn(0, STUDIO_END-1)
        paused = freeze
        replay++
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = "Dominator  ·  $name" + (if (studio && paused) "  ·  Frame $frame" else "") +
            "    |    1 Classic    2 Studio    R Replay    Space Pause    ← → Step    Click Next",
        state = rememberWindowState(width = 1152.dp, height = 680.dp),
        onPreviewKeyEvent = {
            when {
                it.type != KeyEventType.KeyDown -> false
                it.key == Key.One -> { studio = false; true }
                it.key == Key.Two -> { studio = true; seek(0); true }
                it.key == Key.R -> { seek(0); true }
                !studio -> false
                it.key == Key.Spacebar -> { paused = !paused; true }
                it.key == Key.DirectionLeft -> { seek(frame-1,true); true }
                it.key == Key.DirectionRight -> { seek(frame+1,true); true }
                else -> false
            }
        }
    ) {
        val surface = Modifier.fillMaxSize().background(Color.Black)
            .clickable(onClickLabel = "Next mode") {
                if (studio) {
                    val next = if (frame < BOOT_FRAMES) 0 else (mode.ordinal + 1) % StudioMode.entries.size
                    seek(StudioMode.entries[next].start)
                } else index = (index+1) % samples.size
            }
        if (studio) {
            LaunchedEffect(paused, replay) {
                if (paused) return@LaunchedEffect
                val start = frame
                val epoch = withFrameNanos { it }
                while (true) {
                    val elapsed = withFrameNanos { it-epoch }
                    frame = ((start + elapsed * STUDIO_FPS / 1_000_000_000L) % STUDIO_END).toInt()
                }
            }
            StudioFrame(mode, surface) { frame }
        } else key(replay) {
            DominatorHud(samples[index], surface)
        }
    }
}
