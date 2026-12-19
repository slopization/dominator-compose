import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.*
import dev.dominator.hud.DominatorHud

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Dominator",
        state = rememberWindowState(width = 1152.dp, height = 680.dp)
    ) {
        val samples = remember { listOf(3351, 1936, 724) }
        var index by remember { mutableIntStateOf(0) }
        DominatorHud(
            samples[index],
            Modifier.fillMaxSize().background(Color(0xff01070b))
                .clickable(onClickLabel = "Cycle sample reading") { index = (index + 1) % samples.size }
        )
    }
}
