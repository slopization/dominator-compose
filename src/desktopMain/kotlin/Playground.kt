import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.foundation.text.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import dev.dominator.hud.*
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val panel = Color(0xff0b1214)
private val raised = Color(0xff162125)
private val edge = Color(0xff2b3b40)
private val accent = Color(0xff66f7fa)
private val bright = Color(0xffe8f4f5)
private val muted = Color(0xff8fa5a9)
private val wrong = Color(0xffff7474)

/** A live HUD beside controls for everything it reports. */
@Composable
internal fun Playground() {
    var mode by remember { mutableStateOf(StudioMode.Paralyzer) }
    val edits = remember { mutableStateMapOf<StudioMode, StudioValues>() }
    val values = edits[mode] ?: mode.values
    var startup by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var resets by remember { mutableIntStateOf(0) }
    // Frames since the sequence began.
    var position by remember { mutableFloatStateOf(0f) }
    var wait by remember { mutableIntStateOf(randomWait()) }
    val opening = if (startup) BOOT_FRAMES else 0
    val length = opening+sequenceLength(mode,values)+wait

    fun edit(change: StudioValues.() -> StudioValues) { edits[mode] = (edits[mode] ?: mode.values).change() }
    fun replay() { position = 0f; playing = true; wait = randomWait() }
    fun choose(next: StudioMode) { mode = next; replay() }

    LaunchedEffect(playing) {
        if (!playing) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            position += (now-last)*STUDIO_FPS/1e9f
            last = now
            // Past the sequence, the idle HUD keeps repeating the same stretch.
            val end = opening+60*STUDIO_FPS+sequenceLength(mode,edits[mode] ?: mode.values)+wait
            if (position > end) position -= 720f
        }
    }

    Row(Modifier.fillMaxSize().background(Color.Black)) {
        Column(Modifier.weight(1f).fillMaxHeight()) {
            StudioFrame(mode, Modifier.weight(1f), values, lingering = null, booted = startup, wait = { wait }) {
                val f = position.toInt()
                if (f < opening) f else mode.start+f-opening
            }
            Row(Modifier.fillMaxWidth().background(panel).padding(16.dp,10.dp), Arrangement.spacedBy(10.dp), Alignment.CenterVertically) {
                Choice(if (playing) "Pause" else "Play",false) { playing = !playing }
                Choice("Replay",false) { replay() }
                Slide("Position in the sequence",position.coerceAtMost(length.toFloat()),length.toFloat(),Modifier.weight(1f)) { playing = false; position = it }
                Note("%.1f s".format(position.coerceAtMost(length.toFloat())/STUDIO_FPS),Modifier.width(44.dp))
                Choice("Startup",startup) { startup = !startup; replay() }
            }
        }
        Box(Modifier.width(336.dp).fillMaxHeight().background(panel)) {
            val scroll = rememberScrollState()
            Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(20.dp,16.dp), Arrangement.spacedBy(12.dp)) {
                Heading("Crime coefficient")
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val shown = values.reading.toDoubleOrNull()?.takeIf { it.isFinite() && mode != StudioMode.SG }
                    Slide("Crime coefficient",(shown ?: 0.0).toFloat().coerceIn(0f,400f),400f,Modifier.weight(1f)) {
                        val coefficient = (it*10).roundToInt()/10.0
                        val next = studioModeFor(coefficient)
                        // Crossing a threshold changes the mode. Skip to its reading so the number stays in view,
                        // before Warning's later readings replace it.
                        val settled = opening+OPENING+wait+110f
                        val replaced = next == StudioMode.Warning && position > opening+updateFrame(0)+next.delay+wait-next.start-60
                        if (next != mode || position < settled || replaced) position = settled
                        mode = next
                        edit { copy(reading = studioValuesFor(coefficient).reading) }
                    }
                    Note(shown?.let { "%.2f".format(it) } ?: "–",Modifier.width(44.dp))
                }
                Heading("Mode")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (each in StudioMode.entries) Choice(each.name,each == mode) { choose(each) }
                }
                // Fields start over when they show another mode, or the same one reset.
                key(mode,resets) {
                    Heading("Gauge")
                    if (mode == StudioMode.SG) Entry("Readings, up to ${StudioValues.MAX_TARGETS}",values.targets,::written,{ listed(it).takeIf { all -> all.size <= StudioValues.MAX_TARGETS } }) { edit { copy(targets = it) } }
                    else Words("Reading",values.reading) { edit { copy(reading = it) } }
                    if (mode == StudioMode.Warning) Entry("Later readings",values.updates,::written,::listed) { edit { copy(updates = it) } }
                    Words("Threshold, empty for none",values.threshold.orEmpty()) { edit { copy(threshold = it.ifBlank { null }) } }
                    Words("Verdict",values.verdict) { edit { copy(verdict = it) } }
                    // Decomposer's gauge drops its bars as soon as it opens.
                    if (mode != StudioMode.Decomposer) Entry("Bar color, empty for the mode's own",values.color,::hex,::colorOf,valid = { it.isBlank() || colorOf(it) != null }) { edit { copy(color = it) } }
                    if (mode != StudioMode.Decomposer) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (each in swatches) Swatch(each,each == values.color) { edit { copy(color = each) } }
                    }
                    if (mode == StudioMode.Permission) Words("Notice",values.notice) { edit { copy(notice = it) } }
                    Heading("Area")
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Entry("Level, 0 to 99",values.area,Int::toString,{ it.trim().toIntOrNull()?.takeIf { n -> n in 0..99 } },Modifier.weight(1f)) { edit { copy(area = it) } }
                        Words("Code",values.areaCode,Modifier.weight(1f)) { edit { copy(areaCode = it) } }
                    }
                    Heading("Officer")
                    OfficerFields(values.officer) { edit { copy(officer = it) } }
                    values.formerOfficer?.let { former ->
                        Heading("Officer during startup")
                        OfficerFields(former) { edit { copy(formerOfficer = it) } }
                    }
                }
                Row(Modifier.padding(top = 8.dp), Arrangement.spacedBy(8.dp)) {
                    var copied by remember { mutableIntStateOf(0) }
                    Choice(if (copied > 0) "Copied" else "Copy as Kotlin",false) {
                        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(kotlinFor(mode,values)),null)
                        copied++
                    }
                    LaunchedEffect(copied) { if (copied > 0) { delay(1500); copied = 0 } }
                    Choice("Reset ${mode.name}",false) { edits.remove(mode); resets++ }
                }
            }
            VerticalScrollbar(rememberScrollbarAdapter(scroll),Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp),
                style = defaultScrollbarStyle().copy(unhoverColor = edge, hoverColor = muted))
        }
    }
}

private val swatches = listOf(0xfff5140f, 0xffff8a00, 0xffffd400, 0xff3ddc84, 0xff66f7fa, 0xff3d7bff, 0xffbe0adc, 0xfff4ffff).map(::Color)

/** [s], six hex digits with or without a #, as a color. */
internal fun colorOf(s: String): Color? =
    s.trim().removePrefix("#").takeIf { Regex("[0-9a-fA-F]{6}").matches(it) }?.let { Color(0xff000000 or it.toLong(16)) }

private fun hex(color: Color?) = if (color == null) "" else "#%06X".format(color.toArgb() and 0xffffff)

/** How many frames it takes a mode to show everything once. */
internal fun sequenceLength(mode: StudioMode, values: StudioValues) =
    if (mode == StudioMode.Warning && values.updates.isNotEmpty()) updateFrame(values.updates.lastIndex)+mode.delay+60-mode.start else 420

internal fun listed(s: String) = s.split(',').map(String::trim).filter(String::isNotEmpty)
private fun written(all: List<String>) = all.joinToString(", ")

/** The call that shows [values], listing only what differs from the mode's own. */
internal fun kotlinFor(mode: StudioMode, values: StudioValues): String {
    fun quoted(s: String) = "\"" + s.replace("\\","\\\\").replace("\"","\\\"").replace("$","\\$") + "\""
    fun list(all: List<String>) = if (all.isEmpty()) "emptyList()" else all.joinToString(", ","listOf(",")",transform=::quoted)
    fun changes(vararg all: Triple<String, Any?, Any?>, write: (Any?) -> String) =
        all.filter { it.second != it.third }.joinToString(", ") { "${it.first} = ${write(it.third)}" }
    val own = mode.values
    val source = "StudioMode.${mode.name}.values"
    fun officer(path: String, a: StudioOfficer, b: StudioOfficer) = "$source.$path.copy(" + changes(
        Triple("name",a.name,b.name), Triple("role",a.role,b.role), Triple("id",a.id,b.id), Triple("serial",a.serial,b.serial),
        Triple("control",a.control,b.control), Triple("department",a.department,b.department)) { quoted("$it") } + ")"
    val parts = listOf(
        changes(Triple("reading",own.reading,values.reading), Triple("threshold",own.threshold,values.threshold)) { if (it == null) "null" else quoted("$it") },
        if (own.updates != values.updates) "updates = ${list(values.updates)}" else "",
        if (own.targets != values.targets) "targets = ${list(values.targets)}" else "",
        changes(Triple("verdict",own.verdict,values.verdict), Triple("notice",own.notice,values.notice)) { quoted("$it") },
        values.color?.let { "color = Color(0xFF${hex(it).drop(1)})" }.orEmpty(),
        changes(Triple("area",own.area,values.area)) { "$it" },
        changes(Triple("areaCode",own.areaCode,values.areaCode)) { quoted("$it") },
        if (own.officer != values.officer) "officer = ${officer("officer",own.officer,values.officer)}" else "",
        values.formerOfficer.let { now -> val was = own.formerOfficer; if (was != null && now != null && was != now) "formerOfficer = ${officer("formerOfficer!!",was,now)}" else "" }
    ).filter(String::isNotEmpty)
    if (parts.isEmpty()) return "StudioHud(StudioMode.${mode.name})"
    return "StudioHud(\n    StudioMode.${mode.name},\n    values = $source.copy(\n        ${parts.joinToString(",\n        ")}\n    )\n)"
}

@Composable
private fun OfficerFields(officer: StudioOfficer, change: (StudioOfficer) -> Unit) {
    Words("Name",officer.name) { change(officer.copy(name = it)) }
    Words("Role",officer.role) { change(officer.copy(role = it)) }
    Words("Department",officer.department) { change(officer.copy(department = it)) }
    Words("ID",officer.id) { change(officer.copy(id = it)) }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Words("Serial",officer.serial,Modifier.weight(1f)) { change(officer.copy(serial = it)) }
        Words("Control",officer.control,Modifier.weight(1f)) { change(officer.copy(control = it)) }
    }
}

@Composable
private fun Heading(text: String) = BasicText(text,Modifier.padding(top = 6.dp).semantics { heading() },TextStyle(accent,14.sp))

@Composable
private fun Note(text: String, modifier: Modifier = Modifier) = BasicText(text,modifier,TextStyle(muted,12.sp),maxLines = 1)

@Composable
private fun Choice(text: String, chosen: Boolean, act: () -> Unit) {
    val shape = RoundedCornerShape(4.dp)
    BasicText(text,Modifier.clip(shape).background(if (chosen) accent else raised).border(1.dp,if (chosen) accent else edge,shape)
        .clickable(role = Role.Button,onClick = act).semantics { selected = chosen }.padding(10.dp,6.dp),
        TextStyle(if (chosen) Color.Black else bright,13.sp),maxLines = 1)
}

@Composable
private fun Words(name: String, value: String, modifier: Modifier = Modifier, change: (String) -> Unit) = Entry(name,value,{ it },{ it },modifier,change = change)

@Composable
private fun Swatch(color: Color, chosen: Boolean, act: () -> Unit) = Box(Modifier.size(26.dp).clip(CircleShape)
    .border(2.dp,if (chosen) bright else edge,CircleShape).clickable(role = Role.Button,onClick = act)
    .semantics { contentDescription = hex(color); selected = chosen }.padding(5.dp).background(color,CircleShape))

/** A labelled text field. Text that is not [valid] stays in the field, marked, and changes nothing. */
@Composable
private fun <T> Entry(name: String, value: T, format: (T) -> String, parse: (String) -> T?, modifier: Modifier = Modifier,
                      valid: (String) -> Boolean = { parse(it) != null }, change: (T) -> Unit) {
    var text by remember { mutableStateOf(format(value)) }
    val good = valid(text)
    // Something else, such as the slider, may have changed the value.
    if (good && parse(text) != value) text = format(value)
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    Column(modifier,Arrangement.spacedBy(4.dp)) {
        BasicText(name,style = TextStyle(if (!good) wrong else muted,12.sp),maxLines = 1)
        BasicTextField(text,{ typed ->
            text = typed
            @Suppress("UNCHECKED_CAST")
            if (valid(typed)) change(parse(typed) as T)
        },Modifier.fillMaxWidth().semantics { contentDescription = name },textStyle = TextStyle(bright,13.sp),singleLine = true,
            interactionSource = source,cursorBrush = SolidColor(accent)) { field ->
            val shape = RoundedCornerShape(4.dp)
            Box(Modifier.background(raised,shape).border(1.dp,if (!good) wrong else if (focused) accent else edge,shape).padding(8.dp,7.dp)) { field() }
        }
    }
}

/** A slider from 0 to [end]. Click or drag it. */
@Composable
private fun Slide(name: String, value: Float, end: Float, modifier: Modifier = Modifier, change: (Float) -> Unit) {
    val latest by rememberUpdatedState(change)
    val limit by rememberUpdatedState(end)
    Box(modifier.height(24.dp).semantics {
        contentDescription = name
        progressBarRangeInfo = ProgressBarRangeInfo(value,0f..end)
        setProgress { latest(it.coerceIn(0f,limit)); true }
    }.pointerInput(Unit) {
        val knob = 7.dp.toPx()
        fun at(x: Float) = ((x-knob)/(size.width-2*knob)).coerceIn(0f,1f)*limit
        awaitEachGesture {
            val down = awaitFirstDown()
            latest(at(down.position.x))
            drag(down.id) { latest(at(it.position.x)); it.consume() }
        }
    }.drawBehind {
        val knob = 7.dp.toPx()
        val x = knob+(size.width-2*knob)*(value/end).coerceIn(0f,1f)
        drawLine(edge,Offset(knob,center.y),Offset(size.width-knob,center.y),3.dp.toPx(),StrokeCap.Round)
        drawLine(accent,Offset(knob,center.y),Offset(x,center.y),3.dp.toPx(),StrokeCap.Round)
        drawCircle(accent,knob,Offset(x,center.y))
    })
}
