package com.softmasterscol.zintonia.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softmasterscol.zintonia.R

/** Colores de marca de Zintonia (los mismos de la versión web). */
object Z {
    val Bg = Color(0xFF0C0A1A)
    val Surface = Color(0xFF1B1638)
    val Surface2 = Color(0xFF241D4A)
    val Surface3 = Color(0xFF2E2563)
    val Deep = Color(0xFF0F0C22)
    val Purple = Color(0xFF7C3AED)
    val PurpleDark = Color(0xFF4C1D95)
    val Lime = Color(0xFFA3E635)
    val Text = Color(0xFFF3F0FF)
    val Muted = Color(0xFFB9B2D9)
    val Muted2 = Color(0xFF8B84B4)
    val Muted3 = Color(0xFF6E6896)
    val Soft = Color(0xFFA99BFF)
    val Red = Color(0xFFE11D48)
    val Danger = Color(0xFF4A1D2E)
    val Yellow = Color(0xFFFACC15)
    val Line = Color(0x1FB9B2D9)
}

val Inter = FontFamily(
    Font(R.font.inter_400, FontWeight.Normal),
    Font(R.font.inter_600, FontWeight.SemiBold),
    Font(R.font.inter_700, FontWeight.Bold)
)

/** Texto con la fuente de la marca. Tamaños en puntos de una pantalla de 1280 x 720. */
@Composable
fun T(
    text: String,
    size: Int,
    modifier: Modifier = Modifier,
    color: Color = Z.Text,
    weight: FontWeight = FontWeight.Normal,
    maxLines: Int = 1,
    align: TextAlign = TextAlign.Start,
    lineHeight: Float = 0f,
    spacing: Float = 0f
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color, fontSize = size.sp, fontWeight = weight, fontFamily = Inter, textAlign = align,
            lineHeight = if (lineHeight > 0f) (size * lineHeight).sp else TextStyle.Default.lineHeight,
            letterSpacing = spacing.sp
        ),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
fun T(text: AnnotatedString, size: Int, modifier: Modifier = Modifier, color: Color = Z.Text, weight: FontWeight = FontWeight.Normal) {
    BasicText(
        text = text, modifier = modifier,
        style = TextStyle(color = color, fontSize = size.sp, fontWeight = weight, fontFamily = Inter),
        maxLines = 1, overflow = TextOverflow.Ellipsis
    )
}

/** Íconos de línea (los mismos trazos de la versión web). */
object Icons {
    private fun icon(vararg paths: String, fill: Boolean = false): ImageVector {
        val b = ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        for (p in paths) {
            b.addPath(
                pathData = PathParser().parsePathString(p).toNodes(),
                fill = if (fill) SolidColor(Color.White) else null,
                stroke = if (fill) null else SolidColor(Color.White),
                strokeLineWidth = 2f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            )
        }
        return b.build()
    }

    val Search = icon("M18,11 A7,7 0 1,1 4,11 A7,7 0 1,1 18,11", "M20,20 L16.5,16.5")
    val Home = icon("M3,11 L12,3 L21,11", "M5,10 V20 H19 V10")
    val Tv = icon("M5,7 H19 A2,2 0 0 1 21,9 V18 A2,2 0 0 1 19,20 H5 A2,2 0 0 1 3,18 V9 A2,2 0 0 1 5,7 Z", "M8,3 L12,7 L16,3")
    val Star = icon("M12,3 L14.8,8.8 L21,9.7 L16.5,14.1 L17.5,20.3 L12,17.3 L6.5,20.3 L7.5,14.1 L3,9.7 L9.2,8.8 Z")
    val StarFill = icon("M12,3 L14.8,8.8 L21,9.7 L16.5,14.1 L17.5,20.3 L12,17.3 L6.5,20.3 L7.5,14.1 L3,9.7 L9.2,8.8 Z", fill = true)
    val List = icon("M8,6 H21", "M8,12 H21", "M8,18 H21", "M5,6 A1,1 0 1,1 3,6 A1,1 0 1,1 5,6", "M5,12 A1,1 0 1,1 3,12 A1,1 0 1,1 5,12", "M5,18 A1,1 0 1,1 3,18 A1,1 0 1,1 5,18")
    val Layers = icon("M12,3 L21,8 L12,13 L3,8 Z", "M3,13 L12,18 L21,13")
    val Play = icon("M7,4.5 V19.5 L19,12 Z", fill = true)
    val Grid = icon("M3,3 H10 V10 H3 Z", "M14,3 H21 V10 H14 Z", "M3,14 H10 V21 H3 Z", "M14,14 H21 V21 H14 Z")
    val Clock = icon("M21,12 A9,9 0 1,1 3,12 A9,9 0 1,1 21,12", "M12,7 V12 L15,14")
    val Plus = icon("M12,5 V19", "M5,12 H19")
}

@Composable
fun Ico(v: ImageVector, color: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    Image(rememberVectorPainter(v), null, modifier.size(size), colorFilter = ColorFilter.tint(color))
}
