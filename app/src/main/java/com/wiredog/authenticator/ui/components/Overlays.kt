package com.wiredog.authenticator.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD

/** Takes every touch, so nothing underneath can be used. */
fun Modifier.blockTouches(onTap: () -> Unit = {}): Modifier = pointerInput(Unit) { detectTapGestures { onTap() } }

/** A bottom sheet over a dimmed screen. It is drawn while `item` isn't null. */
@Composable
fun <T : Any> BottomSheet(item: T?, onClose: () -> Unit, content: @Composable ColumnScope.(T) -> Unit) {
    // Kept while the sheet slides away.
    var last by remember { mutableStateOf(item) }
    if (item != null) last = item
    val focus = LocalFocusManager.current
    if (item != null) {
        BackHandler { onClose() }
        // The keyboard would cover the sheet.
        focus.clearFocus()
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(item != null, enter = fadeIn(tween(220)), exit = fadeOut(tween(220))) {
            Box(Modifier.fillMaxSize().background(WD.scrim).blockTouches(onClose))
        }
        AnimatedVisibility(
            item != null, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(220)) { it }, exit = slideOutVertically(tween(220)) { it },
        ) {
            val shown = last ?: return@AnimatedVisibility
            Column(
                Modifier.statusBarsPadding().widthIn(max = WD.columnWidth).fillMaxWidth()
                    .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(WD.secondary)
                    .blockTouches().semantics { paneTitle = "Sheet" }
                    .padding(top = 8.dp, bottom = 22.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.padding(bottom = 4.dp).size(40.dp, 5.dp).clip(CircleShape).background(WD.outline))
                content(shown)
            }
        }
    }
}

/** The design's centered confirmation: the confirming button first, Cancel last. */
@Composable
fun AlertPanel(
    title: String,
    message: String,
    confirmTitle: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    cancelTitle: String? = "Cancel",
    destructive: Boolean = true,
) {
    BackHandler { onCancel() }
    Box(Modifier.fillMaxSize().background(WD.scrim).blockTouches(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.width(290.dp).clip(RoundedCornerShape(16.dp)).background(WD.alertBackground).semantics { paneTitle = title },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Txt(title, 18f, weight = FontWeight.Bold, align = TextAlign.Center)
                Txt(message, 15f, color = WD.textSoft, align = TextAlign.Center)
            }
            AlertButton(confirmTitle, if (destructive) WD.redText else WD.blue, FontWeight.SemiBold, onConfirm)
            if (cancelTitle != null) AlertButton(cancelTitle, WD.blue, FontWeight.Normal, onCancel)
        }
    }
}

@Composable
private fun AlertButton(title: String, color: Color, weight: FontWeight, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(1.dp).background(WD.border))
    Box(Modifier.fillMaxWidth().heightIn(min = 50.dp).tap(onClick = onClick), contentAlignment = Alignment.Center) {
        Txt(title, 17f, color = color, weight = weight)
    }
}
