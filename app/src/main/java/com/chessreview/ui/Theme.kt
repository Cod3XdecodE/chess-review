package com.chessreview.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.chessreview.core.Classification

object Palette {
    val Bg = Color(0xFF0B0B0C)
    val Surface = Color(0xFF16171A)
    val SurfaceHigh = Color(0xFF202226)
    val Stroke = Color(0xFF2C2F34)
    val Text = Color(0xFFF2F2F2)
    val TextDim = Color(0xFF9A9DA3)
    val Accent = Color(0xFF81B64C)
    val BoardLight = Color(0xFFEBECD0)
    val BoardDark = Color(0xFF779556)
    val LastMove = Color(0x99F5F682)
    val EvalWhite = Color(0xFFF4F4F4)
    val EvalBlack = Color(0xFF3A3C40)
}

val Classification.uiColor get() = Color(color)

private val scheme = darkColorScheme(
    primary = Palette.Accent,
    onPrimary = Color(0xFF0B0B0C),
    background = Palette.Bg,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextDim,
    outline = Palette.Stroke,
    error = Color(0xFFEE6B5F),
)

private val typography = Typography(
    headlineMedium = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
    titleMedium = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 14.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun ChessReviewTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = scheme, typography = typography, content = content)
}
