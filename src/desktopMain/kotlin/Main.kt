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
    // The HUD keeps running across modes, replays and visits to the other screens. Only a restart begins a new one.
    var play by remember { mutableStateOf(StudioPlay(true, StudioMode.Paralyzer)) }
    var paused by remember { mutableStateOf(false) }
    val samples = remember { listOf(
        hudScan(3351), hudScan(1936, DominatorValues(target = DominatorTarget())), hudScan(724), hudScan(0, DominatorValues(threat = "A+"))
    ) }
    var index by remember { mutableIntStateOf(0) }
    val classic = remember { HudPlay(samples[0]) }
    val name by remember { derivedStateOf {
        when {
            !studio -> "Classic"
            play.booting -> "Startup"
            custom -> "$coefficient"
            else -> play.scan.mode.name
        }
    } }
    fun show(mode: StudioMode) { play.show(mode); paused = false }
    fun showCoefficient() {
        if (coefficient != null) play.show(studioModeFor(coefficient), studioValuesFor(coefficient))
        paused = false
    }
    fun showNext() = show(StudioMode.entries[(play.scan.mode.ordinal+1) % StudioMode.entries.size])
    fun restart() {
        play = StudioPlay(true, play.scan.mode, play.scan.values)
        paused = false
    }
    LaunchedEffect(Unit) { if (custom) showCoefficient() }
    Window(
        onCloseRequest = ::exitApplication,
        title = if (playground) "Dominator  ·  Playground    |    Esc Back" else "Dominator  ·  $name" + (if (studio && paused) "  ·  Paused" else "") +
            "    |    1 Classic    2 Studio    " + (if (coefficient != null) "3 $coefficient    " else "") +
            "P Playground    R Replay" + (if (studio) "    S Startup    Space Pause    ← → Step" else "") + (if (custom) "" else "    Click Next"),
        state = rememberWindowState(width = 1240.dp, height = 720.dp),
        onPreviewKeyEvent = {
            when {
                it.type != KeyEventType.KeyDown -> false
                // Every other key belongs to the playground's text fields.
                playground -> if (it.key == Key.Escape) { playground = false; true } else false
                it.key == Key.P -> { playground = true; true }
                it.key == Key.One -> { custom = false; studio = false; true }
                it.key == Key.Two -> { if (custom) show(StudioMode.Paralyzer); custom = false; studio = true; true }
                it.key == Key.Three && coefficient != null -> { custom = true; studio = true; showCoefficient(); true }
                it.key == Key.R -> { if (studio) { play.show(play.scan.mode, play.scan.values); paused = false } else classic.show(samples[index]); true }
                !studio -> false
                it.key == Key.S -> { restart(); true }
                it.key == Key.Spacebar -> { paused = !paused; true }
                it.key == Key.DirectionLeft -> { paused = true; play.step(-1); true }
                it.key == Key.DirectionRight -> { paused = true; play.step(1); true }
                else -> false
            }
        }
    ) {
        if (playground) {
            Playground()
            return@Window
        }
        val surface = Modifier.fillMaxSize().background(Color.Black)
            .clickable(onClickLabel = "Next mode", enabled = !custom || !studio) {
                if (studio) showNext() else {
                    index = (index+1) % samples.size
                    classic.show(samples[index])
                }
            }
        if (studio) {
            LaunchedEffect(play, paused) {
                if (!paused) play.run {
                    // The compilation moves on once a mode has shown everything.
                    val scan = play.scan
                    if (!custom && play.elapsed > sequenceLength(scan.mode, scan.values)+scan.delay) showNext()
                }
            }
            StudioFrame(surface, { play.scan }) { play.now }
        } else {
            LaunchedEffect(classic) { classic.run() }
            HudFrame(surface, { classic.scan }, DominatorStyle.Flat) { classic.now }
        }
    }
}
