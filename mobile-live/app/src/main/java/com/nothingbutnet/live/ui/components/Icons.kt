package com.nothingbutnet.live.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// Drawn here rather than pulled in from material-icons-extended, which added tens of megabytes to
// the debug build of mobile/. Line icons in the style of lucide, which the website uses.
object Icons {
    val Back = icon("M15 5 L8 12 L15 19")
    val Close = icon("M6 6 L18 18 M18 6 L6 18")
    val ChevronRight = icon("M9 6 L15 12 L9 18")
    val Settings = icon("M4 8 H14 M18 8 H20 M4 16 H6 M10 16 H20 M16 6 A2 2 0 1 1 16 10 A2 2 0 1 1 16 6 M8 14 A2 2 0 1 1 8 18 A2 2 0 1 1 8 14")
    val Clip = icon("M4 6 H20 V18 H4 Z M10 9.5 L15 12 L10 14.5 Z")
    val Play = icon("M7 4.5 L19 12 L7 19.5 Z", fill = true)
    val VoiceOn = icon("M4 10 V14 H7 L12 18 V6 L7 10 Z M15.5 9 A4.5 4.5 0 0 1 15.5 15 M18 6.5 A8 8 0 0 1 18 17.5")
    val VoiceOff = icon("M4 10 V14 H7 L12 18 V6 L7 10 Z M16 10 L20 14 M20 10 L16 14")
    val Target = icon("M4 12 A8 8 0 1 1 20 12 A8 8 0 1 1 4 12 M12 2 V6 M12 18 V22 M2 12 H6 M18 12 H22")
    val Trash = icon("M5 7 H19 M9 7 V5 H15 V7 M7 7 L8 20 H16 L17 7")
    val Cloud = icon("M7 18 A4 4 0 0 1 7 10 A5 5 0 0 1 16.5 9 A4.5 4.5 0 0 1 17 18 Z")
    val Activity = icon("M22 12 H18 L15 21 L9 3 L6 12 H2")
    val Flame = icon("M8.5 14.5 A2.5 2.5 0 0 0 11 12 C11 10.62 10.5 10 10 9 C8.93 6.86 9.78 4.95 12 3 C12.5 5.5 14 7.9 16 9.5 C18 11.1 19 13 19 15 A7 7 0 1 1 5 15 C5 13.85 5.43 12.71 6 12 A2.5 2.5 0 0 0 8.5 14.5 Z")
    val Zap = icon("M13 2 L4 14 H12 L11 22 L20 10 H12 Z")
    val SwitchCamera = icon("M11 19 H4 A2 2 0 0 1 2 17 V7 A2 2 0 0 1 4 5 H9 M13 5 H20 A2 2 0 0 1 22 7 V17 A2 2 0 0 1 20 19 H15 M15 12 A3 3 0 1 1 9 12 A3 3 0 1 1 15 12 M18 22 L15 19 L18 16 M6 2 L9 5 L6 8")
    val Camera = icon("M14.5 4 H9.5 L7 7 H4 A2 2 0 0 0 2 9 V18 A2 2 0 0 0 4 20 H20 A2 2 0 0 0 22 18 V9 A2 2 0 0 0 20 7 H17 Z M15 13 A3 3 0 1 1 9 13 A3 3 0 1 1 15 13")
    val User = icon("M20 21 V19 A4 4 0 0 0 16 15 H8 A4 4 0 0 0 4 19 V21 M16 7 A4 4 0 1 1 8 7 A4 4 0 1 1 16 7")
    val Mail = icon("M4 5 H20 A2 2 0 0 1 22 7 V17 A2 2 0 0 1 20 19 H4 A2 2 0 0 1 2 17 V7 A2 2 0 0 1 4 5 Z M22 7 L12 13.5 L2 7")
    val Lock = icon("M7 11 H17 A2 2 0 0 1 19 13 V20 A2 2 0 0 1 17 22 H7 A2 2 0 0 1 5 20 V13 A2 2 0 0 1 7 11 Z M8 11 V7 A4 4 0 0 1 16 7 V11")
    val Eye = icon("M2 12 C2 12 5 5 12 5 C19 5 22 12 22 12 C22 12 19 19 12 19 C5 19 2 12 2 12 Z M15 12 A3 3 0 1 1 9 12 A3 3 0 1 1 15 12")
    val EyeOff = icon("M10.7 5.1 A10 10 0 0 1 12 5 C19 5 22 12 22 12 A17 17 0 0 1 20.2 14.8 M6.6 6.6 C3.6 8.5 2 12 2 12 C2 12 5 19 12 19 A9.6 9.6 0 0 0 17.4 17.4 M9.9 9.9 A3 3 0 0 0 14.1 14.1 M3 3 L21 21")
    val Plus = icon("M12 5 V19 M5 12 H19")
    val Minus = icon("M5 12 H19")
    val Sync = icon("M21 3 V8 H16 M3 12 A9 9 0 0 1 18.4 6.6 L21 8 M3 21 V16 H8 M21 12 A9 9 0 0 1 5.6 17.4 L3 16")
    val SignOut = icon("M9 21 H5 A2 2 0 0 1 3 19 V5 A2 2 0 0 1 5 3 H9 M16 17 L21 12 L16 7 M21 12 H9")
    val Hoop = icon("M3 8 H21 M5.5 8 L8 20 M18.5 8 L16 20 M10 8 L11 20 M14 8 L13 20 M6.8 14 H17.2")
    val Height = icon("M12 3 V21 M8 7 L12 3 L16 7 M8 17 L12 21 L16 17")
    val Angle = icon("M4 20 H20 M4 20 L15 5 M10 20 A6 6 0 0 0 8.4 14.2")
    val Vibrate = icon("M9 3 H15 A1 1 0 0 1 16 4 V20 A1 1 0 0 1 15 21 H9 A1 1 0 0 1 8 20 V4 A1 1 0 0 1 9 3 Z M4 8 V16 M20 8 V16")
    val Gauge = icon("M12 14 L16 9 M3.3 19 A10 10 0 1 1 20.7 19")
    val Alert = icon("M12 9 V13 M12 17 H12.01 M10.3 3.9 L1.8 18 A2 2 0 0 0 3.5 21 H20.5 A2 2 0 0 0 22.2 18 L13.7 3.9 A2 2 0 0 0 10.3 3.9 Z")
    val Sun = icon("M16 12 A4 4 0 1 1 8 12 A4 4 0 1 1 16 12 M12 2 V4 M12 20 V22 M4.9 4.9 L6.3 6.3 M17.7 17.7 L19.1 19.1 M2 12 H4 M20 12 H22 M4.9 19.1 L6.3 17.7 M17.7 6.3 L19.1 4.9")
    val Check = icon("M5 12.5 L10 17.5 L19 7")
    val Ball = icon("M22 12 A10 10 0 1 1 2 12 A10 10 0 1 1 22 12 M2 12 H22 M12 2 V22 M5 5 C8 8 8 16 5 19 M19 5 C16 8 16 16 19 19")

    private fun icon(path: String, fill: Boolean = false): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
            .addPath(
                pathData = addPathNodes(path),
                fill = if (fill) SolidColor(Color.Black) else null,
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.8f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            )
            .build()
}
