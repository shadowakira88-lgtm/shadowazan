package com.shadowparent.azan

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** One line-icon set (24 grid, 1.5 stroke, round caps), tinted by the caller. */
object AzanIcons {
    private fun line(name: String, vararg paths: String): ImageVector {
        val b = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f)
        paths.forEach {
            b.addPath(
                pathData = addPathNodes(it), fill = null,
                stroke = SolidColor(Color.Black), strokeLineWidth = 1.5f,
                strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round
            )
        }
        return b.build()
    }

    val Calendar = line("calendar",
        "M8 2v4M16 2v4M3 10h18",
        "M5 4h14a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2z")
    val Pin = line("pin",
        "M20 10c0 6-8 12-8 12s-8-6-8-12a8 8 0 0 1 16 0z",
        "M12 7a3 3 0 1 0 0 6 3 3 0 0 0 0-6z")
    val Settings = line("settings",
        "M21 4h-7M10 4H3M21 12h-9M8 12H3M21 20h-5M12 20H3",
        "M14 2v4M8 10v4M16 18v4")
    val Refresh = line("refresh",
        "M21 12a9 9 0 1 1-3-6.7L21 8M21 3v5h-5")
    val Compass = line("compass",
        "M12 2a10 10 0 1 0 0 20 10 10 0 0 0 0-20z",
        "M16.2 7.8l-2 6.3-6.3 2 2-6.3z")
    val Sound = line("sound",
        "M11 5L6 9H2v6h4l5 4V5z",
        "M15.5 8.5a5 5 0 0 1 0 7M19 5a10 10 0 0 1 0 14")
    val Bell = line("bell",
        "M6 8a6 6 0 0 1 12 0c0 7 3 9 3 9H3s3-2 3-9",
        "M10.3 21a1.94 1.94 0 0 0 3.4 0")
    val BellOff = line("bell-off",
        "M8.7 3A6 6 0 0 1 18 8c0 2.7.4 4.6 1 6M17 17H3s3-2 3-9c0-.7.1-1.3.3-1.9",
        "M10.3 21a1.94 1.94 0 0 0 3.4 0M2 2l20 20")
}
