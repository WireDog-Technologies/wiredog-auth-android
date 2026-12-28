package com.wiredog.authenticator.ui.theme

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wiredog.authenticator.R

/** Design tokens, with the same names as the iOS app. Dark theme only. */
object WD {
    /** The widest a form or settings screen gets on a tablet. */
    val columnWidth: Dp = 560.dp
    val bg = Color(0xFF0F141A)
    val card = Color(0xFF1A1F29)
    val secondary = Color(0xFF242B36)
    val border = Color(0xFF2B3640)
    val divider = Color(0xFF3A4350)
    val outline = Color(0xFF4A5563)
    val blue = Color(0xFF4A91E3)
    val green = Color(0xFF2ECC71)
    val yellow = Color(0xFFF29C12)
    val red = Color(0xFFE84C3C)
    /** Lighter red for text, so it passes contrast on dark backgrounds. */
    val redText = Color(0xFFFF6B5C)
    val text2 = Color(0xFF8F949F)
    val textSoft = Color(0xFFC9CDD6)
    /** Dark text used on blue, green and yellow fills. */
    val ink = Color(0xFF0B1017)
    val alertBackground = Color(0xFF2A313D)
    val scannerBackground = Color(0xFF05080B)
    val white = Color.White
    val scrim = Color.Black.copy(alpha = 0.6f)

    val primaryGradient = Brush.verticalGradient(
        0f to Color(0xFFFF0000), 0.5f to Color(0xFFE60000), 1f to Color(0xFF690202),
    )
    val linkGradient = Brush.verticalGradient(listOf(Color(0xFFFF5A4A), Color(0xFFFF1F1F)))

    val mono = FontFamily(Font(R.font.iosevka_term_extended))

    /** The seven colors for letter tiles. */
    val tiles = listOf(0xFF6A4BC4, 0xFF2F6F9F, 0xFFA8501C, 0xFF8B3A6B, 0xFF9A5B14, 0xFF1F7A5C, 0xFF5A6372).map { Color(it) }
}

fun wdStyle(
    size: Float,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Color.White,
    lineSpacing: Float = 0f,
    align: TextAlign = TextAlign.Unspecified,
) = TextStyle(
    fontSize = size.sp,
    fontWeight = weight,
    color = color,
    lineHeight = (size * 1.22f + lineSpacing).sp,
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    textAlign = align,
)

/** Codes, setup keys and password words. The font has one weight, so no fake bold is made from it. */
fun monoStyle(size: Float, color: Color = Color.White, align: TextAlign = TextAlign.Unspecified) = TextStyle(
    fontFamily = WD.mono,
    fontSize = size.sp,
    color = color,
    fontSynthesis = FontSynthesis.None,
    textAlign = align,
)

@Composable
fun Txt(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    color: Color = Color.White,
    align: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    lineSpacing: Float = 0f,
) {
    BasicText(
        text, modifier, style = wdStyle(size, weight, color, lineSpacing, align), maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun Txt(
    text: AnnotatedString,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    align: TextAlign = TextAlign.Unspecified,
) {
    BasicText(text, modifier, style = wdStyle(size, color = color, align = align))
}

@Composable
fun Mono(
    text: String,
    size: Float,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    align: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
) {
    BasicText(text, modifier, style = monoStyle(size, color, align), maxLines = maxLines)
}

/** Centers a column of the usual width on large screens. */
fun Modifier.wdColumn(): Modifier = fillMaxWidth().wrapContentWidth().widthIn(max = WD.columnWidth).fillMaxWidth()
