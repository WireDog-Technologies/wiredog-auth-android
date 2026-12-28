package com.wiredog.authenticator.ui.screens

import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.ui.components.BottomSheet
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.SiteIcon
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.listRow
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import kotlinx.coroutines.delay

/** Shown over the list on every size of screen: the undo bar and the delete confirmation. */
@Composable
fun CodeOverlays() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val id = router.trashed
    val entry = id?.let { gone -> model.records.firstOrNull { it.id == gone } }
    Box(Modifier.fillMaxSize().safe(), contentAlignment = Alignment.BottomCenter) {
        if (id != null && entry != null) {
            LaunchedEffect(id) {
                delay(6000)
                router.trashed = null
            }
            UndoBar(entry.title) {
                model.putBack(id)
                router.trashed = null
            }
        }
    }
    DeleteConfirmation(router.deleting, { router.deleting = null }) {}
}

@Composable
fun DeleteConfirmation(id: String?, onClose: () -> Unit, then: () -> Unit) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val focus = LocalFocusManager.current
    // The keyboard would cover the sheet's buttons.
    LaunchedEffect(id) { if (id != null) focus.clearFocus() }
    BottomSheet(model.entry(id), onClose) { entry ->
        // On a short screen or with large text the warning scrolls, and the buttons stay.
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SiteIcon(entry, 56.dp)
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt("Delete ${entry.title}?", 22f, Modifier.semantics { heading() }, weight = FontWeight.Bold, align = TextAlign.Center)
                    if (entry.subtitle.isNotEmpty()) Txt(entry.subtitle, 15f, color = WD.text2, align = TextAlign.Center)
                }
            }
            ListGroup {
                Fact(Icon.WARNING, WD.yellow, "Turn off 2FA on ${entry.title} first", "If it is still on, you could be locked out.")
                Fact(Icon.TIMER, WD.text2, "30 days in Trash", "You can put the code back until then.")
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WDButton("Move to Trash", kind = ButtonKind.DESTRUCTIVE, icon = Icon.TRASH) {
                model.moveToTrash(entry.id)
                router.trashed = entry.id
                if (router.selected == entry.id) router.selected = model.live.firstOrNull()?.id
                onClose()
                then()
            }
            WDButton("Cancel", kind = ButtonKind.SECONDARY, onClick = onClose)
        }
    }
}

@Composable
private fun Fact(icon: Icon, color: androidx.compose.ui.graphics.Color, title: String, detail: String) {
    Row(
        Modifier.semantics(mergeDescendants = true) {}.listRow().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        WDIcon(icon, 24f, color)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Txt(title, 16f, weight = FontWeight.SemiBold)
            Txt(detail, 15f, color = WD.textSoft)
        }
    }
}

@Composable
private fun UndoBar(name: String, undo: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp).widthIn(max = WD.columnWidth).fillMaxWidth()
            .background(WD.alertBackground, shape).border(1.dp, WD.outline, shape)
            .padding(start = 14.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        WDIcon(Icon.TRASH, 22f, WD.textSoft)
        Column(Modifier.weight(1f).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
            Txt("$name moved to Trash", 15f, weight = FontWeight.SemiBold, maxLines = 2)
            Txt("Kept for 30 days", 13f, color = WD.text2)
        }
        Row(
            Modifier.tap(onClick = undo).heightIn(min = 44.dp).background(WD.blue, RoundedCornerShape(8.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            WDIcon(Icon.UNDO, 16f, WD.ink)
            Txt("Undo", 15f, color = WD.ink, weight = FontWeight.SemiBold)
        }
    }
}
