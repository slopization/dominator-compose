package dev.dominator.hud

// Frame zero is the start of BL_Xc48OuiQ. Chapter offsets are in the player's 30 fps clock.
internal const val STUDIO_FPS = 30
internal const val BOOT_FRAMES = 18 * STUDIO_FPS

enum class StudioMode(val reading: String, val start: Int, val scan: Int, val unlock: Int) {
    Paralyzer("102.98", 540, 632, 711),
    Eliminator("305.98", 990, 1016, 1095),
    Decomposer("A+", 1350, 1450, 1566),
    SG("", 1950, 2040, 2130),
    Permission("ERROR", 2400, 2460, Int.MAX_VALUE),
    Zero("0", 2850, 2974, Int.MAX_VALUE),
    Warning("45.62", 3240, 3350, Int.MAX_VALUE)
}

internal fun Int.ramp(start: Int, end: Int) = ((this - start).toFloat() / (end - start)).coerceIn(0f, 1f)

internal fun Int.ease(start: Int, end: Int): Float {
    val t = ramp(start, end)
    return t*t*(3f-2f*t)
}

// The compilation returns to the startup footage under YouTube's end cards.
internal const val STUDIO_END = 156 * STUDIO_FPS
internal fun modeAt(frame: Int) = StudioMode.entries.lastOrNull { frame >= it.start } ?: StudioMode.Paralyzer

internal fun warningReading(frame: Int): String {
    val (from, to, start) = when {
        frame < 3858 -> return "45.62"
        frame < 4183 -> Triple(4562, 2710, 3858)
        frame < 4521 -> Triple(2710, 700, 4183)
        else -> Triple(700, 0, 4521)
    }
    val n = from + ((to - from) * frame.ramp(start, start+15)).toInt()
    return "${n/100}." + if (n <= 700 && n%100==0) "0" else (n%100).toString().padStart(2,'0')
}
