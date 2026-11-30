package com.nothingbutnet.live.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Drawn here rather than pulled in from material-icons-extended, which added tens of megabytes to
// the debug build of mobile/.
object Icons {
    val Back = icon("M15 5 L8 12 L15 19")
    val Close = icon("M6 6 L18 18 M18 6 L6 18")
    val Settings = icon("M4 8 H14 M18 8 H20 M4 16 H6 M10 16 H20 M16 6 A2 2 0 1 1 16 10 A2 2 0 1 1 16 6 M8 14 A2 2 0 1 1 8 18 A2 2 0 1 1 8 14")
    val Clip = icon("M4 6 H20 V18 H4 Z M10 9.5 L15 12 L10 14.5 Z")
    val VoiceOn = icon("M4 10 V14 H7 L12 18 V6 L7 10 Z M15.5 9 A4.5 4.5 0 0 1 15.5 15 M18 6.5 A8 8 0 0 1 18 17.5")
    val VoiceOff = icon("M4 10 V14 H7 L12 18 V6 L7 10 Z M16 10 L20 14 M20 10 L16 14")
    val Target = icon("M4 12 A8 8 0 1 1 20 12 A8 8 0 1 1 4 12 M12 2 V6 M12 18 V22 M2 12 H6 M18 12 H22")
    val Trash = icon("M5 7 H19 M9 7 V5 H15 V7 M7 7 L8 20 H16 L17 7")
    val Cloud = icon("M7 18 A4 4 0 0 1 7 10 A5 5 0 0 1 16.5 9 A4.5 4.5 0 0 1 17 18 Z")

    private fun icon(path: String): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
