package com.wiredog.authenticator.ui.screens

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.services.BackupStatus
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.Spinner
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.launch

/** Erase this device. Removes the codes and settings from this app. Backup files are left alone. */
@Composable
fun EraseScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var understood by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    /** Blanks this screen as it closes, so its text doesn't change while the list empties behind it. */
    var started by remember { mutableStateOf(false) }

    fun erase() {
        started = true
        model.beginErase()
        router.reset()
    }

    /** Always a fresh unlock, even with app lock off. A device with no screen lock gets one more question instead. */
    fun confirm() {
        if (!DeviceAuth.canLock(context)) {
            confirming = true
            return
        }
        scope.launch { if (router.ask("Erase all codes on this device")) erase() }
    }

    val live = model.live.size
    val trash = model.trash.size
    val what = when {
        model.problem != null -> "The list on this device can't be opened. Erasing removes it for good, along with this app's settings."
        live + trash == 0 -> "Removes this app's settings from this device. There are no codes to remove."
        trash == 0 -> "Removes ${plural(live, "code")} and this app's settings from this device."
        else -> "Removes ${plural(live, "code")}, $trash more in Trash, and this app's settings from this device."
    }

    Box(Modifier.fillMaxSize().alpha(if (started) 0f else 1f)) {
        Column(Modifier.fillMaxSize().safe().wdColumn()) {
            SheetBar(onCancel = { router.flow = null })
            ActionScreen(centered = false, actions = {
                WDButton("Erase", kind = ButtonKind.DESTRUCTIVE, enabled = understood) { confirm() }
            }) {
                Hero("Erase this device?", what, Icon.TRASH, WD.redText)
                Banner(BannerKind.WARNING, "This doesn't turn off 2FA on your sites. Without a backup or recovery codes, you could be locked out.")
                when (model.backup.status) {
                    BackupStatus.Off -> Banner(BannerKind.WARNING, "Backup is off. Without a backup file, nobody can bring these codes back, including us.")
                    BackupStatus.Failed -> Banner(BannerKind.ERROR, "Your last backup failed, so your newest codes may not be in it.")
                    else -> Banner(BannerKind.INFO, "Your backup files stay where they are. You'll need your backup password to open them.")
                }
                if (model.problem == null && live > 0) {
                    ListGroup {
                        ListRow("Save a backup first", icon = Icon.DOWNLOAD) {
                            router.flow = null
                            router.openExport(encrypted = true)
                        }
                    }
                }
                Row(
                    Modifier.padding(horizontal = 20.dp).tap { understood = !understood }.fillMaxWidth().heightIn(min = 44.dp)
                        .semantics(mergeDescendants = true) { selected = understood },
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val shape = RoundedCornerShape(7.dp)
                    Box(
                        Modifier.size(24.dp).background(if (understood) WD.blue else Color.Transparent, shape)
                            .border(2.dp, if (understood) WD.blue else WD.outline, shape),
                        contentAlignment = Alignment.Center,
                    ) { if (understood) WDIcon(Icon.CHECK, 14f, WD.ink, bold = true) }
                    Txt("I understand these codes will be gone from this device", 16f, Modifier.weight(1f))
                }
            }
        }
        if (confirming) {
            AlertPanel(
                title = "Erase everything now?", message = "This can't be undone.", confirmTitle = "Erase",
                onCancel = { confirming = false },
                onConfirm = {
                    confirming = false
                    erase()
                },
            )
        }
    }
}

/** Does the erasing, right after the person confirms or at the next launch if it was interrupted. */
@Composable
fun ErasingScreen() {
    val model = LocalModel.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { model.finishErase() }
    Box(Modifier.screenBackground().safe(), contentAlignment = Alignment.Center) {
        if (model.eraseFailed) {
            ActionScreen(actions = { WDButton("Try again") { scope.launch { model.finishErase() } } }) {
                Hero("Couldn't erase everything", "Something from this app is still on this device. Try again.", Icon.WARNING, WD.redText)
            }
        } else {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Spinner(32.dp)
                Txt("Erasing", 17f, color = WD.textSoft)
            }
        }
    }
}
