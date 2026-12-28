package com.wiredog.authenticator.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon

/** A 44 dp minimum touch target for bar buttons. */
@Composable
private fun NavTarget(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable () -> Unit) {
    Box(modifier.defaultMinSize(44.dp, 44.dp).tap(enabled, onClick = onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        content()
    }
}

/** The 48 dp bar of a pushed screen: Android's back arrow, then the title, as on the design's Android board. */
@Composable
fun NavBar(title: String = "", backTitle: String? = null, onBack: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            NavTarget(onBack, Modifier.semantics { contentDescription = backTitle?.let { "Back to $it" } ?: "Back" }) {
                WDIcon(Icon.BACK, 24f, WD.blue)
            }
        }
        // With no title of its own, the bar names the screen it goes back to.
        if (title.isEmpty() && backTitle != null && backTitle != "Back" && onBack != null) {
            Box(Modifier.tap(onClick = onBack).heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) {
                Txt(backTitle, 17f, color = WD.blue, maxLines = 1)
            }
        } else {
            Txt(
                title, 17f, Modifier.padding(start = if (onBack != null) 8.dp else 12.dp).semantics { heading() },
                weight = FontWeight.SemiBold, maxLines = 1,
            )
        }
    }
}

/** Cancel on the left, title, an optional action on the right. */
@Composable
fun SheetBar(
    title: String = "",
    onCancel: () -> Unit,
    /** An X instead of the word, as over the camera. */
    closeIcon: Boolean = false,
    actionTitle: String? = null,
    actionDisabled: Boolean = false,
    onAction: () -> Unit = {},
) {
    Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
        Txt(title, 17f, Modifier.padding(horizontal = 80.dp).semantics { heading() }, weight = FontWeight.SemiBold, maxLines = 1)
        NavTarget(onCancel, Modifier.align(Alignment.CenterStart).semantics { contentDescription = if (closeIcon) "Close" else "Cancel" }) {
            if (closeIcon) WDIcon(Icon.CLOSE, 20f) else Txt("Cancel", 17f, color = WD.blue)
        }
        if (actionTitle != null) {
            NavTarget(onAction, Modifier.align(Alignment.CenterEnd).alpha(if (actionDisabled) 0.4f else 1f), !actionDisabled) {
                Txt(actionTitle, 17f, color = WD.blue, weight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun NavIconButton(icon: Icon, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).tap(onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { WDIcon(icon, 26f, WD.blue) }
}

@Composable
fun LargeTitle(title: String) {
    Txt(
        title, 32f, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp).semantics { heading() },
        weight = FontWeight.Bold,
    )
}
