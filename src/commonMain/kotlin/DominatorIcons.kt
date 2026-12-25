package dev.dominator.hud

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser

// Local dial units. The three front assemblies share a receiver and grip.
private class Assembly(shell: String, seams: String, lamps: String) {
    val shell = PathParser().parsePathString(shell).toPath()
    val seams = PathParser().parsePathString(seams).toPath()
    val lamps = PathParser().parsePathString(lamps).toPath()
}

private val receiver = Assembly(
    shell = """
        M-12 -8 L-5 -12 H5 L8 -16 L29 -18 L34 -15 L42 -13 L34 5
        Q46 18 43 28 L36 29 L30 33 L27 32 Q34 21 25 8 L14 10 L9 9
        L5 10 L4 12 L-2 9 L-9 9 L-16 2 Z
        M6 -2 Q3 7 10 8 Q18 9 18 4 Q17 -3 6 -2 Z
    """,
    seams = """
        M7 -13 L33 -15 M6 -12 L9 -6 L15 -6 L22 -9 H34 L40 -7
        M12 -5 L18 -2 L21 -3 L23 -2 L26 -4 L29 -3 L32 -5 L38 -5
        M21 7 L19 1 L24 -1 L34 -3 L29 8 Z M23 2 L31 0 L28 6 Z
        M33 6 Q42 17 41 26 L36 27 L31 30 Q36 20 29 9 Z
        M26 10 L29 10 L31 15 L29 16 M11 -2 Q16 3 11 6 L14 5 Q17 2 14 -2
        M-9 8 L-2 7 L4 -3 L5 -7 L2 -11 L-7 -8 L-14 2 Z
        M-7 6 L-7 2 L-1 -7 L2 -7 L2 -4 L-5 6 Z M4 -5 L13 -4
    """,
    lamps = """
        M-6 5 Q-10 3 -7 -1 L-3 -7 Q0 -10 3 -7 L2 -6 Q0 -8 -2 -6 L-6 0 Q-8 3 -5 4 Z
        M3 -6 Q5 -4 3 -1 L-2 5 Q-4 7 -6 6 L-5 4 Q-4 5 -3 4 L1 -2 Q3 -4 2 -5 Z M32 12 L34 12 L38 23 L36 23 Z
        M14 -7 L22 -10 H34 L39 -8 H22 L16 -6 Z M23 -14 L25 -16 H31 L29 -14 Z
    """
)

// The top rail stays in place while the lower housing unfolds.
private val fronts = listOf(
    Assembly(
        shell = "M-48 -18 L3 -16 L8 -12 L-5 -10 L-9 9 L-40 16 L-45 -3 L-48 -6 Z",
        seams = """
            M-47 -6 L-41 -14 L-36 -13 L-33 -7 L-43 -5 L-46 -3
            M-46 -16 L-39 -14 M-43 -8 L-40 -11 L-37 -9 Z
            M-42 -3 L-12 -10 L-10 -13 L1 -14 M-37 -17 H-13 L-10 -13
            M-27 -17 L-30 -12 L-28 -6 M-22 -17 L-25 -12 L-23 -7 M-17 -17 L-20 -12 L-18 -8
            M-36 -5 L-32 6 L-35 14 M-29 -6 L-26 4 L-20 11
            M-25 -7 L-22 3 L-16 10 M-21 -8 L-18 2 L-12 9
            M-40 14 L-35 7 L-28 6 M-44 -3 L-40 -1 L-37 11 L-40 14
        """,
        lamps = """
            M-44 -2 L-38 -5 L-34 -5 L-38 -3 Z M-11 -11 L-8 -14 H-3 L-6 -11 Z
            M-43 -1 H-41 V1 H-43 Z M-42 2 H-40 V4 H-42 Z M-41 5 H-39 V7 H-41 Z M-40 8 H-38 V10 H-40 Z
        """
    ),
    Assembly(
        shell = """
            M-49 -20 L5 -18 L22 -22 L30 -20 L31 -17 L6 -9 L-16 -6 L-44 -4 L-49 -8 Z
            M-43 0 L-14 -10 L-6 -10 L-6 7 L-19 11 L-34 26 L-40 16 L-36 12 L-45 14 L-41 7 Z
        """,
        seams = """
            M-48 -9 L-42 -16 L-36 -15 L-33 -9 L-44 -5 M-34 -18 L-10 -17 L-5 -13
            M-30 -19 L-33 -14 L-31 -8 M-25 -19 L-28 -14 L-26 -8 M-20 -19 L-23 -14 L-21 -9
            M-10 -13 L22 -20 L28 -19 L17 -16 M-43 1 L-38 6 L-43 13 L-30 6
            M-40 1 L-17 -7 L-13 -4 L-30 4 Z M-36 12 L-30 8 L-24 14
            M-34 4 L-30 10 L-27 18 M-29 2 L-26 8 L-23 14 M-24 0 L-21 6 L-18 11
            M-19 -2 L-16 4 L-13 8 M-39 16 L-34 23 L-26 15
        """,
        lamps = """
            M-35 15 L-29 12 L-26 16 L-33 21 Z M-28 11 L-22 8 L-21 12 L-25 15 Z
            M-44 -6 L-29 -10 L-27 -9 L-40 -5 Z M-25 -10 L-16 -14 L-10 -12 L-23 -9 Z
            M-20 7 L-14 5 L-18 10 Z M-17 -4 H-15 V-2 H-17 Z M-16 0 H-14 V2 H-16 Z
        """
    ),
    // In Decomposer mode the outer panels swing apart around a narrow central rail.
    Assembly(
        shell = """
            M-50 -23 L-21 -20 L-10 -13 L2 -12 L-12 -7 L-32 -10 L-49 -9 L-54 -14 Z
            M-56 -5 L-43 -8 L-23 -7 L-8 -12 L-4 -5 L-25 0 L-46 4 L-54 1 Z
            M-52 4 L-38 4 L-22 1 L-10 -5 L-6 8 L-17 18 L-34 26 L-54 8 Z
        """,
        seams = """
            M-49 -22 L-44 -15 L-46 -11 M-45 -22 L-40 -16 L-41 -12
            M-41 -21 L-37 -16 L-39 -12 L-24 -14 L-16 -12
            M-54 -4 L-44 -5 L-38 -1 L-27 -3 L-22 -6 M-51 1 L-43 -2 L-40 1
            M-48 5 L-32 19 L-14 10 M-43 4 L-33 12 L-19 7
            M-32 2 L-24 6 L-14 1 M-37 23 L-33 17 L-31 24
            M-26 0 Q-28 7 -22 15 M-22 -1 Q-24 6 -18 13 M-18 -3 Q-20 4 -14 10
        """,
        lamps = """
            M-50 -21 L-48 -21 L-44 -15 L-46 -11 H-49 L-47 -15 Z
            M-45 -21 L-43 -20 L-40 -16 L-42 -12 H-44 L-42 -16 Z
            M-39 -20 L-23 -18 L-16 -13 L-31 -16 Z
            M-53 -3 L-47 -6 L-40 -4 L-44 -2 L-47 -4 Z M-50 0 L-45 -2 L-41 0 L-46 2 Z
            M-34 -7 L-16 -11 L-12 -10 L-27 -5 Z
            M-46 5 L-40 4 L-32 11 L-35 14 Z M-36 5 L-32 4 L-24 9 L-30 11 Z
            M-33 16 L-23 12 L-21 15 L-30 20 Z M-20 10 L-14 7 L-18 13 Z
        """
    )
)

// Short exposed fins run along both edges of the unfolded shroud.
private val fins = PathParser().parsePathString(buildString {
    repeat(9) { i ->
        append("M${-49+3*i} ${-23+i*.32f} l1 -3 l1 3.2 ")
        append("M${-53+2*i} ${9+i*1.8f} l-2 1 l3 .3 ")
    }
}).toPath()

internal fun DrawScope.drawDominatorIcon(id: Int, ink: Color, large: Float) {
    val edge = Stroke(1.35f-.65f*large,join=StrokeJoin.Round)
    val seams = Stroke(1f-.55f*large,join=StrokeJoin.Round)
    if (id == 2) drawPath(fins,ink.copy(.8f),style=edge)
    fun drawAssembly(part: Assembly) {
        drawPath(part.shell,Color(0xff03151b).copy(.88f))
        drawPath(part.shell,ink.copy(.25f-.16f*large))
        drawPath(part.shell,ink.copy(.15f),style=Stroke(2.4f,join=StrokeJoin.Round))
        drawPath(part.shell,ink.copy(.78f),style=edge)
        drawPath(part.seams,ink.copy(.52f),style=seams)
        drawPath(part.lamps,ink.copy(.22f),style=Stroke(1.5f))
        drawPath(part.lamps,ink.copy(.86f))
    }
    drawAssembly(fronts[id])
    drawAssembly(receiver)
}
