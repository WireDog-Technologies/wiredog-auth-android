package com.wiredog.authenticator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontSynthesis
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.Otp
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Mono
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.monoStyle
import kotlinx.coroutines.delay

/** The time, redrawn on each new second. */
@Composable
fun everySecond(): Long {
    val now by produceState(System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1000 - value % 1000)
        }
    }
    return now
}

/** The signature of the app (design board 02). */
@Composable
fun CodeCard(
    entry: Entry,
    now: Long,
    modifier: Modifier = Modifier,
    hidden: Boolean = false,
    copied: Boolean = false,
    selected: Boolean = false,
    /** For counter codes, which have no timer. */
    onNewCode: (() -> Unit)? = null,
    /** A tap on the code itself. Without it the digits take no taps of their own, as in AutoFill. */
    onCopy: (() -> Unit)? = null,
) {
    val timed = entry.otpKind != OtpKind.HOTP
    val seconds = Otp.secondsLeft(now, maxOf(entry.period, 1))
    val soon = timed && seconds <= 5
    val code = entry.code(now)
    // The largest text sizes: everything stacks and nothing is cut off.
    val stacked = LocalDensity.current.fontScale >= 1.6f
    val shape = RoundedCornerShape(12.dp)
    val tappable = if (onCopy != null) Modifier.tap(label = "Copy", onClick = onCopy) else Modifier

    @Composable
    fun icon() {
        if (copied) {
            Box(Modifier.size(36.dp).background(WD.green, CircleShape), contentAlignment = Alignment.Center) {
                WDIcon(Icon.CHECK, 20f, WD.ink, bold = true)
            }
        } else {
            SiteIcon(entry)
        }
    }

    @Composable
    fun title() {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Txt(
                entry.title, 16f, Modifier.weight(1f, fill = false), weight = FontWeight.SemiBold,
                maxLines = if (stacked) Int.MAX_VALUE else 1,
            )
            if (entry.pinned) WDIcon(Icon.PIN, 13f, WD.text2)
        }
    }

    @Composable
    fun digits(modifier: Modifier) {
        val line = with(LocalDensity.current) { (42 * 1.1f).sp.toDp() }
        // Only a usable entry has a sensible number of digits to draw.
        if (hidden && entry.isUsable) {
            Row(
                modifier.heightIn(min = line), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(entry.digits) { i ->
                    Box(Modifier.padding(start = if (i == entry.digits / 2) 10.dp else 0.dp).size(14.dp).background(WD.text2, CircleShape))
                }
            }
        } else if (code != null) {
            val cut = code.length / 2
            val color = if (soon) WD.yellow else Color.White
            val text = buildAnnotatedString {
                append(code.take(cut))
                // The gap between the halves is 0.3 of the size. A space in this font is 0.6 of it.
                withStyle(SpanStyle(fontSize = 0.5.em)) { append(" ") }
                append(code.drop(cut))
            }
            BasicText(
                text, modifier.heightIn(min = line),
                style = monoStyle(42f, color).copy(
                    fontWeight = if (soon) FontWeight.Bold else FontWeight.Normal,
                    fontSynthesis = FontSynthesis.None,
                ),
                maxLines = 1, autoSize = TextAutoSize.StepBased(16.sp, 42.sp),
            )
        } else {
            Box(modifier.heightIn(min = line), contentAlignment = Alignment.CenterStart) {
                Txt("Update the app to use this code", 14f, color = WD.yellow)
            }
        }
    }

    @Composable
    fun trailing() {
        val next = entry.nextCode(now)
        if (copied) {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                WDIcon(Icon.CHECK, 14f, WD.green, bold = true)
                Txt("Copied", 14f, color = WD.green, weight = FontWeight.SemiBold)
            }
        } else if (hidden) {
            Txt("Tap to show", 13f, tappable, color = WD.text2)
        } else if (!timed && onNewCode != null) {
            WDButton("New code", kind = ButtonKind.TONAL, icon = Icon.RETRY, iconSize = 16f, compact = true, onClick = onNewCode)
        } else if (next != null) {
            Column(horizontalAlignment = if (stacked) Alignment.Start else Alignment.End) {
                Txt("Next", 13f, color = WD.text2)
                Mono(Otp.split(next), 15f, color = WD.text2)
            }
        }
    }

    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(WD.card)
            .background(if (copied) WD.green.copy(alpha = 0.14f) else Color.Transparent)
            .border(if (selected && !copied) 2.dp else if (copied) 1.5.dp else 1.dp, if (copied) WD.green else if (selected) WD.blue else WD.border, shape)
            .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 11.dp),
        verticalArrangement = Arrangement.spacedBy(if (stacked) 10.dp else 4.dp),
    ) {
        if (stacked) {
            icon()
            title()
            if (entry.subtitle.isNotEmpty()) Txt(entry.subtitle, 14f, color = WD.text2)
            if (timed) {
                Txt("$seconds seconds left", 14f, color = if (soon) WD.yellow else WD.textSoft, weight = if (soon) FontWeight.Bold else FontWeight.Normal)
            }
            digits(tappable.fillMaxWidth())
            trailing()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                icon()
                Column(Modifier.weight(1f).heightIn(min = 36.dp), verticalArrangement = Arrangement.Center) {
                    title()
                    if (entry.subtitle.isNotEmpty()) Txt(entry.subtitle, 14f, color = WD.text2, maxLines = 1)
                }
                if (timed) {
                    Txt("${seconds}s", 15f, color = if (soon) WD.yellow else WD.textSoft, weight = if (soon) FontWeight.Bold else FontWeight.Normal)
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { digits(tappable) }
                trailing()
            }
        }
        if (timed) CountdownBlocks(seconds, entry.period)
    }
}

/** Six blocks, each a sixth of the code's life. They step once a second, with no animation. */
@Composable
fun CountdownBlocks(seconds: Int, period: Int, height: Dp = 4.dp) {
    val every = maxOf(period, 1)
    val lit = (seconds * 6 + every - 1) / every
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        repeat(6) { i ->
            val color = if (i < lit) (if (seconds <= 5) WD.yellow else WD.blue) else WD.divider
            Box(Modifier.weight(1f).height(height).background(color, CircleShape))
        }
    }
}

/** Site, account, the digits one by one, then the time left. Not announced every second. */
fun spokenLabel(entry: Entry, now: Long, hidden: Boolean): String {
    val parts = mutableListOf(entry.title, entry.subtitle)
    val code = entry.code(now)
    if (hidden) parts.add("Code hidden") else if (code != null) parts.add(code.toList().joinToString(" "))
    if (entry.otpKind != OtpKind.HOTP) parts.add("${Otp.secondsLeft(now, maxOf(entry.period, 1))} seconds left")
    return parts.filter { it.isNotEmpty() }.joinToString(", ")
}
