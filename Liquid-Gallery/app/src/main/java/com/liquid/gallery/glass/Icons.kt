package com.liquid.gallery.glass

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

private fun icon(d: String, filled: Boolean = false): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .addPath(
            pathData = PathParser().parsePathString(d).toNodes(),
            fill = if (filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.8f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ).build()

object Icons {
    val Back = icon("M15 4 L7 12 L15 20")
    val Close = icon("M6 6 L18 18 M18 6 L6 18")
    val Check = icon("M4 13 L9 18 L20 6")
    val Share = icon("M12 15 V3 M8 7 L12 3 L16 7 M7 10 H5 V21 H19 V10 H17")
    val Heart = icon("M12 20 C5 15 3 12 3 8.5 C3 6 5 4 7.5 4 C9.5 4 11 5 12 7 C13 5 14.5 4 16.5 4 C19 4 21 6 21 8.5 C21 12 19 15 12 20 Z")
    val HeartFull = icon("M12 20 C5 15 3 12 3 8.5 C3 6 5 4 7.5 4 C9.5 4 11 5 12 7 C13 5 14.5 4 16.5 4 C19 4 21 6 21 8.5 C21 12 19 15 12 20 Z", true)
    val Pencil = icon("M4 20 L5 15.5 L16 4.5 C17 3.5 18.5 3.5 19.5 4.5 C20.5 5.5 20.5 7 19.5 8 L8.5 19 Z M14 6.5 L17.5 10")
    val Trash = icon("M4 6 H20 M9 6 V4 H15 V6 M6 6 L7 20 H17 L18 6 M10 10 V16 M14 10 V16")
    val Play = icon("M8 5 L19 12 L8 19 Z", true)
    val Pause = icon("M8 5 V19 M16 5 V19")
    val Back5 = icon("M6 7 C8 4.5 10 4 12 4 C16.5 4 20 7.5 20 12 C20 16.5 16.5 20 12 20 C7.500 20 4 16.5 4 12 M6 3 V7 H10 M14 9 H10.500 V12 C13 11 14.500 12.5 14 14 C13.500 15.500 11.500 15.500 10.500 14.500")
    val Fwd5 = icon("M18 7 C16 4.5 14 4 12 4 C7.500 4 4 7.500 4 12 C4 16.500 7.500 20 12 20 C16.500 20 20 16.500 20 12 M18 3 V7 H14 M14 9 H10.500 V12 C13 11 14.500 12.500 14 14 C13.500 15.500 11.500 15.500 10.500 14.500")
    val Full = icon("M4 9 V4 H9 M15 4 H20 V9 M20 15 V20 H15 M9 20 H4 V15")
    val Pip = icon("M3 5 H21 V19 H3 Z M13 12 H18 V16 H13 Z")
    val Sound = icon("M4 9 H8 L13 5 V19 L8 15 H4 Z M16 9 C17.500 10.500 17.500 13.500 16 15 M18.500 6.500 C21.500 9.500 21.500 14.500 18.500 17.500")
    val Mute = icon("M4 9 H8 L13 5 V19 L8 15 H4 Z M16 9 L21 15 M21 9 L16 15")
    val Photos = icon("M3 5 H21 V19 H3 Z M3 16 L9 11 L13 15 L16 13 L21 17 M15.500 8.500 H16")
    val Albums = icon("M5 8 H19 V20 H5 Z M7 5 H17 M9 2.500 H15")
    val Sparkles = icon("M10 4 L12 10 L18 12 L12 14 L10 20 L8 14 L2 12 L8 10 Z M18 3 V7 M16 5 H20")
    val Sliders = icon("M4 7 H14 M18 7 H20 M16 5 V9 M4 17 H6 M10 17 H20 M8 15 V19")
    val Phone = icon("M7 2.500 H17 V21.500 H7 Z M11 18.500 H13")
    val Rotate = icon("M5 11 H15 V21 H5 Z M9 3 C15 3 19 6 19 11 M16.500 9 L19 11.500 L21.500 9")
    val Flip = icon("M12 3 V21 M9 7 L3 17 H9 Z M15 7 L21 17 H15 Z")
    val Undo = icon("M8 5 L4 9 L8 13 M4 9 H14 C18 9 20 11.500 20 14.500 C20 17.500 18 20 14 20 H10")
    val Filter = icon("M4 7 H20 M7 12 H17 M10 17 H14")
    val More = icon("M5 12 H5.1 M12 12 H12.1 M19 12 H19.1")
    val Search = icon("M10.500 4 C14 4 17 7 17 10.500 C17 14 14 17 10.500 17 C7 17 4 14 4 10.500 C4 7 7 4 10.500 4 Z M15.500 15.500 L20 20")
    val Info = icon("M12 3 C17 3 21 7 21 12 C21 17 17 21 12 21 C7 21 3 17 3 12 C3 7 7 3 12 3 Z M12 11 V16 M12 8 H12.1")
    val Library = icon("M7 3.500 H20.500 V15 H7 Z M7 7 H3.500 V20.500 H17 V15 M8 13.500 L12 9.500 L15 12.500 L17 11 L20 14")
    val Collections = icon("M4 9 H20 V20 H4 Z M6 6 H18 M8 3 H16", true)
    val Chevron = icon("M9 5 L16 12 L9 19")
    val Camera = icon("M3 8 H7 L9 5 H15 L17 8 H21 V19 H3 Z M12 10 C14 10 15.500 11.500 15.500 13.500 C15.500 15.500 14 17 12 17 C10 17 8.500 15.500 8.500 13.500 C8.500 11.500 10 10 12 10 Z")
    val Gear = icon("M12 9 C13.7 9 15 10.3 15 12 C15 13.7 13.7 15 12 15 C10.3 15 9 13.7 9 12 C9 10.3 10.3 9 12 9 Z M10.5 3 H13.5 L14 5.5 L16.5 6.9 L19 6 L20.5 8.6 L18.500 10.300 V13.700 L20.500 15.400 L19 18 L16.500 17.100 L14 18.500 L13.500 21 H10.500 L10 18.500 L7.500 17.100 L5 18 L3.500 15.400 L5.500 13.700 V10.300 L3.500 8.600 L5 6 L7.500 6.900 L10 5.500 Z")
    val Grid = icon("M4 4 H10 V10 H4 Z M14 4 H20 V10 H14 Z M4 14 H10 V20 H4 Z M14 14 H20 V20 H14 Z")
}

@Composable
fun Icon(image: ImageVector, description: String?, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Image(rememberVectorPainter(image), description, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
