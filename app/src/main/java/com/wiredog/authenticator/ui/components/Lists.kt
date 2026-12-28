package com.wiredog.authenticator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdStyle

/** Rounded card of rows. The 1 dp spacing over the border color draws the dividers. */
@Composable
fun ListGroup(modifier: Modifier = Modifier, margin: Dp = 16.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = margin).clip(RoundedCornerShape(12.dp)).background(WD.border),
        verticalArrangement = Arrangement.spacedBy(1.dp), content = content,
    )
}

fun Modifier.listRow(minHeight: Dp = 52.dp, fill: Color = WD.card): Modifier =
    fillMaxWidth().heightIn(min = minHeight).background(fill).padding(horizontal = 14.dp, vertical = 8.dp)

/** 30 dp rounded square behind a row icon. */
@Composable
fun IconTile(icon: Icon, color: Color = WD.blue) {
    Box(Modifier.size(30.dp).background(WD.secondary, RoundedCornerShape(7.dp)), contentAlignment = Alignment.Center) {
        WDIcon(icon, 18f, color)
    }
}

/** A row with an icon, a title, an optional second line, value and chevron. Tappable when it has an action. */
@Composable
fun ListRow(
    title: String,
    modifier: Modifier = Modifier,
    icon: Icon? = null,
    iconColor: Color = WD.blue,
    subtitle: String? = null,
    value: String? = null,
    accessory: Icon? = Icon.CHEVRON_RIGHT,
    destructive: Boolean = false,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    // The open page is highlighted. A picked choice has only its check mark.
    val fill = if (selected && accessory == Icon.CHEVRON_RIGHT) WD.secondary else WD.card
    Row(
        modifier
            .then(if (onClick != null) Modifier.tap(onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { if (selected) this.selected = true }
            .listRow(fill = fill),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconTile(icon, if (destructive) WD.redText else iconColor)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, 17f, color = if (destructive) WD.redText else Color.White)
            if (subtitle != null) Txt(subtitle, 13f, color = WD.text2)
        }
        if (value != null) Txt(value, 16f, color = WD.text2)
        if (accessory != null) WDIcon(accessory, 16f, if (selected) WD.blue else WD.text2)
    }
}

@Composable
fun ToggleRow(title: String, isOn: Boolean, icon: Icon? = null, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.tap(enabled) { onChange(!isOn) }.semantics(mergeDescendants = true) {}.listRow(),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconTile(icon)
        Txt(title, 17f, Modifier.weight(1f))
        WDSwitch(isOn)
    }
}

@Composable
fun SectionHeader(title: String) {
    BasicText(
        title.uppercase(),
        Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 14.dp, bottom = 8.dp).semantics { heading() },
        style = wdStyle(13f, color = WD.text2).copy(letterSpacing = 0.65.sp),
    )
}

@Composable
fun Footnote(text: String, centered: Boolean = false) {
    Txt(
        text, 13f, Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 8.dp), color = WD.text2,
        align = if (centered) TextAlign.Center else TextAlign.Start, lineSpacing = 2f,
    )
}
