package com.wiredog.authenticator.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdStyle

/** A tap with no ripple, as on iOS. */
@Composable
fun Modifier.tap(enabled: Boolean = true, label: String? = null, onClick: () -> Unit): Modifier =
    clickable(remember { MutableInteractionSource() }, null, enabled, onClickLabel = label, role = Role.Button, onClick = onClick)

enum class ButtonKind { PRIMARY, SECONDARY, TONAL, DESTRUCTIVE }

@Composable
fun WDButton(
    title: String,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    icon: Icon? = null,
    iconSize: Float = 20f,
    /** 40 tall, 15 text, hugging its label. */
    compact: Boolean = false,
    enabled: Boolean = true,
    working: Boolean = false,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val shape = RoundedCornerShape(8.dp)
    val content = if (kind == ButtonKind.DESTRUCTIVE) WD.ink else Color.White
    Box(
        modifier
            .then(if (compact) Modifier else Modifier.fillMaxWidth())
            .heightIn(min = if (compact) 40.dp else 50.dp)
            .alpha(if (!enabled) 0.4f else if (pressed) 0.75f else 1f)
            .clip(shape)
            .then(
                when (kind) {
                    ButtonKind.PRIMARY -> Modifier.background(WD.primaryGradient)
                    ButtonKind.SECONDARY -> Modifier.border(1.5.dp, WD.outline, shape)
                    ButtonKind.TONAL -> Modifier.background(WD.secondary)
                    ButtonKind.DESTRUCTIVE -> Modifier.background(WD.red)
                },
            )
            .clickable(source, null, enabled && !working, role = Role.Button, onClick = onClick)
            .padding(horizontal = if (compact) 16.dp else 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (working) {
            Spinner()
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (icon != null) WDIcon(icon, iconSize, content)
                BasicText(
                    title, style = wdStyle(if (compact) 15f else 17f, FontWeight.SemiBold, content),
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Red gradient text link, for quiet choices such as "Not now". */
@Composable
fun LinkButton(title: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(modifier.defaultMinSize(44.dp, 44.dp).tap(onClick = onClick), contentAlignment = Alignment.Center) {
        BasicText(title, style = wdStyle(16f, FontWeight.SemiBold).copy(brush = WD.linkGradient))
    }
}

/** A plain blue text button. */
@Composable
fun BlueButton(title: String, modifier: Modifier = Modifier, size: Float = 16f, onClick: () -> Unit) {
    Box(modifier.defaultMinSize(44.dp, 44.dp).tap(onClick = onClick).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
        Txt(title, size, color = WD.blue)
    }
}

/** The design's 51 x 31 switch. */
@Composable
fun WDSwitch(on: Boolean, modifier: Modifier = Modifier) {
    val x by animateDpAsState(if (on) 22.dp else 2.dp, tween(180), label = "switch")
    Box(
        modifier.size(51.dp, 31.dp).clip(CircleShape).background(if (on) WD.green else WD.divider)
            .semantics { stateDescription = if (on) "On" else "Off" },
    ) {
        Box(Modifier.offset(x = x, y = 2.dp).size(27.dp).clip(CircleShape).background(Color.White))
    }
}

enum class FieldState { NORMAL, VALID, INVALID }

/** A text field in the app's style. The border turns blue while it has the cursor, unless it is valid or invalid. */
@Composable
fun WDField(
    value: String,
    onValue: (String) -> Unit,
    hint: String,
    modifier: Modifier = Modifier,
    state: FieldState = FieldState.NORMAL,
    style: TextStyle = wdStyle(17f),
    keyboard: KeyboardType = KeyboardType.Text,
    capitalization: KeyboardCapitalization = KeyboardCapitalization.Sentences,
    autoCorrect: Boolean = true,
    visual: VisualTransformation = VisualTransformation.None,
    singleLine: Boolean = true,
    maxLines: Int = if (singleLine) 1 else 5,
    actions: KeyboardActions = KeyboardActions.Default,
    focus: FocusRequester? = null,
    onFocus: (Boolean) -> Unit = {},
    trailing: (@Composable () -> Unit)? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val color = when (state) {
        FieldState.INVALID -> WD.red
        FieldState.VALID -> WD.green
        FieldState.NORMAL -> if (focused) WD.blue else WD.border
    }
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier
            .fillMaxWidth()
            .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
            .onFocusChanged { onFocus(it.isFocused) }
            .semantics { contentDescription = hint },
        textStyle = style,
        keyboardOptions = KeyboardOptions(
            capitalization = capitalization, autoCorrectEnabled = autoCorrect, keyboardType = keyboard,
        ),
        keyboardActions = actions,
        singleLine = singleLine,
        maxLines = maxLines,
        visualTransformation = visual,
        interactionSource = source,
        cursorBrush = SolidColor(WD.blue),
        decorationBox = { inner ->
            val shape = RoundedCornerShape(8.dp)
            Row(
                Modifier.fillMaxWidth().heightIn(min = 50.dp).background(WD.secondary, shape).border(1.dp, color, shape)
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f).padding(vertical = 12.dp)) {
                    if (value.isEmpty()) {
                        BasicText(hint, style = style.copy(color = WD.text2), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    inner()
                }
                trailing?.invoke()
            }
        },
    )
}

/** A small round-cornered icon button inside a field or a bar. */
@Composable
fun FieldIcon(icon: Icon, label: String, size: Float = 20f, color: Color = WD.text2, box: Int = 36, onClick: () -> Unit) {
    Box(
        Modifier.size(box.dp).tap(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { WDIcon(icon, size, color) }
}

@Composable
fun SearchField(
    text: String,
    onText: (String) -> Unit,
    focus: FocusRequester,
    focused: Boolean,
    onFocus: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    hint: String? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    BasicTextField(
        value = text,
        onValueChange = onText,
        modifier = modifier.focusRequester(focus).onFocusChanged { onFocus(it.isFocused) },
        textStyle = wdStyle(16f),
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
        cursorBrush = SolidColor(WD.blue),
        decorationBox = { inner ->
            Row(
                Modifier.heightIn(min = 44.dp).background(WD.secondary, shape)
                    .border(1.dp, if (focused) WD.blue else WD.border, shape).padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                WDIcon(Icon.SEARCH, 18f, WD.text2)
                Box(Modifier.weight(1f)) {
                    if (text.isEmpty()) Txt("Search", 16f, color = WD.text2)
                    inner()
                }
                if (text.isNotEmpty()) {
                    FieldIcon(Icon.CLOSE, "Clear search", 16f, box = 32) { onText("") }
                } else if (hint != null) {
                    Txt(hint, 13f, color = WD.text2)
                }
            }
        },
    )
}
