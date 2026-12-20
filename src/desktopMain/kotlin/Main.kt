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

/**
 * Pass a crime coefficient to show it instead of the compilation: `./gradlew run --args="187.4"`.
 * Pass `playground` to start in the playground.
 */
fun main(args: Array<String>) {
    val playground = args.firstOrNull() == "playground"
    val coefficient = args.firstOrNull()?.takeUnless { playground }?.let {
        requireNotNull(it.toDoubleOrNull()?.takeIf { n -> n.isFinite() && n >= 0 }) { "Not a crime coefficient: $it" }
    }
    launch(coefficient, playground)
}

private fun launch(coefficient: Double?, startInPlayground: Boolean) = application {
    var playground by remember { mutableStateOf(startInPlayground) }
    var custom by remember { mutableStateOf(coefficient != null) }
    var studio by remember { mutableStateOf(true) }
    var frame by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var replay by remember { mutableIntStateOf(0) }
    // Every chapter loads for its own time, drawn anew with each play.
    fun draw() = StudioMode.entries.associateWith { randomWait() }
    var waits by remember { mutableStateOf(draw()) }
    val samples = remember { listOf(
        3351 to DominatorValues(), 1936 to DominatorValues(target = DominatorTarget()), 724 to DominatorValues(), 0 to DominatorValues(threat = "A+")
    ) }
    var index by remember { mutableIntStateOf(0) }
    val mode by remember { derivedStateOf { modeAt(frame) } }
    val name by remember { derivedStateOf {
        when {
            custom -> "$coefficient"
            !studio -> "Classic"
            frame < BOOT_FRAMES -> "Startup"
            else -> mode.name
        }
    } }
    fun seek(to: Int, freeze: Boolean = false) {
        frame = to.coerceIn(0, STUDIO_END-1)
        paused = freeze
        if (!freeze) waits = draw()
        replay++
    }
    Window(
        onCloseRequest = ::exitApplication,
        title = if (playground) "Dominator  ·  Playground    |    Esc Back" else "Dominator  ·  $name" + (if (studio && !custom && paused) "  ·  Frame $frame" else "") +
            "    |    1 Classic    2 Studio    " + (if (coefficient != null) "3 $coefficient    " else "") +
            "P Playground    R Replay" + (if (custom) "" else "    Space Pause    ← → Step    Click Next"),
        state = rememberWindowState(width = 1240.dp, height = 720.dp),
        onPreviewKeyEvent = {
            when {
                it.type != KeyEventType.KeyDown -> false
                // Every other key belongs to the playground's text fields.
                playground -> if (it.key == Key.Escape) { playground = false; true } else false
                it.key == Key.P -> { playground = true; true }
                it.key == Key.One -> { custom = false; studio = false; true }
                it.key == Key.Two -> { custom = false; studio = true; seek(0); true }
                it.key == Key.Three && coefficient != null -> { custom = true; replay++; true }
                it.key == Key.R -> { seek(0); true }
                custom || !studio -> false
                it.key == Key.Spacebar -> { paused = !paused; true }
                it.key == Key.DirectionLeft -> { seek(frame-1,true); true }
                it.key == Key.DirectionRight -> { seek(frame+1,true); true }
                else -> false
            }
        }
    ) {
        if (playground) {
            Playground()
            return@Window
        }
        val surface = Modifier.fillMaxSize().background(Color.Black)
            .clickable(onClickLabel = "Next mode") {
                if (studio) {
                    val next = if (frame < BOOT_FRAMES) 0 else (mode.ordinal + 1) % StudioMode.entries.size
                    seek(StudioMode.entries[next].start)
                } else index = (index+1) % samples.size
            }
        if (custom && coefficient != null) key(replay) {
            StudioHud(coefficient, Modifier.fillMaxSize().background(Color.Black))
        } else if (studio) {
            LaunchedEffect(paused, replay) {
                if (paused) return@LaunchedEffect
                val start = frame
                val epoch = withFrameNanos { it }
                while (true) {
                    val elapsed = withFrameNanos { it-epoch }
                    val next = ((start + elapsed * STUDIO_FPS / 1_000_000_000L) % STUDIO_END).toInt()
                    if (next < frame) waits = draw()
                    frame = next
                }
            }
            StudioFrame(mode, surface, wait = waits::getValue) { frame }
        } else key(replay) {
            val (sample, values) = samples[index]
            DominatorHud(sample, surface, values = values)
        }
    }
}
