package com.wiredog.authenticator.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.R
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdColumn

enum class BannerKind(val tint: Color, val iconColor: Color, val icon: Icon) {
    INFO(WD.blue, WD.blue, Icon.INFO),
    WARNING(WD.yellow, WD.yellow, Icon.WARNING),
    ERROR(WD.red, WD.redText, Icon.WARNING),
    SUCCESS(WD.green, WD.green, Icon.CHECK_CIRCLE),
}

fun Modifier.bannerBackground(kind: BannerKind): Modifier {
    val shape = RoundedCornerShape(12.dp)
    return fillMaxWidth().background(kind.tint.copy(alpha = 0.14f), shape)
        .border(1.dp, kind.tint.copy(alpha = 0.45f), shape).padding(horizontal = 14.dp, vertical = 12.dp)
}

@Composable
fun Banner(kind: BannerKind, text: String, margin: Dp = 16.dp, modifier: Modifier = Modifier) {
    Row(
        modifier.padding(horizontal = margin).bannerBackground(kind).semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        WDIcon(kind.icon, 20f, kind.iconColor)
        Txt(text, 14f, Modifier.weight(1f))
    }
}

@Composable
fun Spinner(size: Dp = 22.dp, color: Color = Color.White) {
    val angle by rememberInfiniteTransition(label = "spin").animateFloat(
        0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "angle",
    )
    Canvas(Modifier.size(size)) {
        drawArc(color, angle, 270f, false, style = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round))
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(WD.secondary)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(WD.blue))
    }
}

@Composable
fun LogoDog(height: Dp, modifier: Modifier = Modifier) {
    Image(painterResource(R.drawable.logo_dog), null, modifier.height(height))
}

/** What the app switcher shows instead of codes, and AutoFill while it asks for an unlock. */
@Composable
fun PrivacyCover() {
    Box(Modifier.fillMaxSize().background(WD.bg), contentAlignment = Alignment.Center) { LogoDog(158.dp) }
}

/** Large circle with an icon, used on explanation and empty screens. */
@Composable
fun HeroCircle(icon: Icon, color: Color = WD.blue, background: Color = color.copy(alpha = 0.16f)) {
    Box(Modifier.size(96.dp).background(background, CircleShape), contentAlignment = Alignment.Center) {
        WDIcon(icon, 40f, color)
    }
}

/** Circle, title and explanation, centered. Used by setup, result and problem screens. */
@Composable
fun Hero(title: String, message: String? = null, icon: Icon? = null, color: Color = WD.blue, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) HeroCircle(icon, color, if (color == WD.text2) WD.card else color.copy(alpha = 0.16f))
        Txt(title, 28f, Modifier.semantics { heading() }, weight = FontWeight.Bold, align = TextAlign.Center)
        if (message != null) Txt(message, 17f, color = WD.textSoft, align = TextAlign.Center, lineSpacing = 3f)
    }
}

/** A screen with its content in the middle and buttons at the bottom. Scrolls when the text is large. */
@Composable
fun ActionScreen(
    modifier: Modifier = Modifier,
    centered: Boolean = true,
    actions: @Composable ColumnScope.() -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().wdColumn()) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val full = maxHeight
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = full),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp, if (centered) Alignment.CenterVertically else Alignment.Top),
                content = content,
            )
        }
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            content = actions,
        )
    }
}
