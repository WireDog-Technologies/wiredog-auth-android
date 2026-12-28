package com.wiredog.authenticator.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.services.BackupStatus
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.LargeTitle
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.NavBar
import com.wiredog.authenticator.ui.components.ToggleRow
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn
import java.util.Date
import kotlinx.coroutines.launch

/** "More from WireDog" is hidden for now. The screen stays, so this brings it back. */
private const val SHOWS_MORE = false

@Composable
fun SettingsHome(wide: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    LaunchedEffect(Unit) { model.refreshAutoFill() }

    fun open(page: Page) {
        router.path = listOf(page)
    }

    /** Only marks a row on a wide screen, where the page shows beside it. */
    fun isOpen(page: Page) = wide && (router.path.firstOrNull() ?: Page.Backup) == page

    val status = model.backup.status
    val (backupIcon, backupColor) = when (status) {
        is BackupStatus.Safe -> Icon.CHECK_CIRCLE to WD.green
        is BackupStatus.OnDevice, is BackupStatus.Unknown -> Icon.PHONE to WD.yellow
        BackupStatus.Failed -> Icon.WARNING to WD.redText
        BackupStatus.Off -> Icon.WARNING to WD.yellow
    }
    val backupLine = when (status) {
        is BackupStatus.Safe -> "Backed up ${whenText(context, status.at)}"
        is BackupStatus.OnDevice -> "Only on this device, ${whenText(context, status.at)}"
        is BackupStatus.Unknown -> "Backed up ${whenText(context, status.at)}, check the folder"
        BackupStatus.Failed -> "Last backup failed"
        BackupStatus.Off -> "Off"
    }

    Box(Modifier.screenBackground().safe()) {
        Column(Modifier.fillMaxSize().wdColumn()) {
            NavBar(backTitle = "Codes", onBack = { router.closeSettings() })
            LargeTitle("Settings")
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                ListGroup {
                    ListRow(
                        "Backup", icon = backupIcon, iconColor = backupColor, subtitle = backupLine,
                        selected = isOpen(Page.Backup),
                    ) { open(Page.Backup) }
                    ListRow(
                        "App lock", icon = Icon.LOCK, value = if (model.appLock) "On" else "Off",
                        selected = isOpen(Page.AppLock),
                    ) { open(Page.AppLock) }
                    if (model.autoFillSupported) {
                        ListRow(
                            "AutoFill", icon = Icon.KEYBOARD, value = model.autoFillOn?.let { if (it) "On" else "Off" },
                            accessory = Icon.ARROW_UP_RIGHT,
                        ) { openAutoFillSettings(host, model.autoFillOn == true) }
                    }
                    ToggleRow("Hide codes until tapped", model.hideCodes, Icon.EYE_OFF) { model.hideCodes = it }
                }
                ListGroup {
                    ListRow("Move to a new device", icon = Icon.DEVICES) { router.flow = Flow.MoveSend }
                    ListRow("Import", icon = Icon.DOWNLOAD, selected = isOpen(Page.Imports)) { open(Page.Imports) }
                    ListRow("Export", icon = Icon.SHARE, selected = isOpen(Page.Export)) { router.openExport() }
                    ListRow("Trash", icon = Icon.TRASH, value = "${model.trash.size}", selected = isOpen(Page.Trash)) { open(Page.Trash) }
                }
                ListGroup {
                    ListRow("Help", icon = Icon.HELP, selected = isOpen(Page.Help)) { open(Page.Help) }
                    if (SHOWS_MORE) ListRow("More from WireDog", icon = Icon.SHIELD, selected = isOpen(Page.More)) { open(Page.More) }
                    ListRow("About", icon = Icon.INFO, selected = isOpen(Page.About)) { open(Page.About) }
                }
                val review = Links.review
                val invite = Links.invite
                if (review != null && invite != null) {
                    ListGroup {
                        ListRow("Rate WireDog Authenticator", icon = Icon.STAR, accessory = Icon.ARROW_UP_RIGHT) { host.openLink(review) }
                        ListRow("Invite your friends", icon = Icon.INVITE, accessory = null) {
                            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(
                                Intent.EXTRA_TEXT,
                                "I use WireDog Authenticator for my 2FA codes. It's free and open source, with no account needed. $invite",
                            )
                            host.openSystem(Intent.createChooser(send, null))
                        }
                    }
                }
                ListGroup {
                    ListRow(
                        "Erase this device", icon = Icon.TRASH, subtitle = "Removes all codes and settings from this app",
                        destructive = true,
                    ) { router.flow = Flow.Erase }
                }
            }
        }
    }
}

/** Android asks before changing the AutoFill service, and only it can turn one off. */
fun openAutoFillSettings(host: com.wiredog.authenticator.app.MainActivity, on: Boolean) {
    val ours = Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, Uri.parse("package:${host.packageName}"))
    // Asking again for a service that is already chosen does nothing, so then the settings page opens instead.
    host.openSystem(if (on) Intent(Settings.ACTION_SETTINGS) else ours)
}

/** "Today at 3:12 AM", "Yesterday at 9:00 PM" or "Dec 26, 2026 at 3:12 AM". */
fun whenText(context: android.content.Context, millis: Long): String {
    val time = DateFormat.getTimeFormat(context).format(Date(millis))
    val day = when {
        DateUtils.isToday(millis) -> "Today"
        DateUtils.isToday(millis + DateUtils.DAY_IN_MILLIS) -> "Yesterday"
        else -> DateFormat.getMediumDateFormat(context).format(Date(millis))
    }
    return "$day at $time"
}

/** The bar of a page inside Settings. The first page of the right-hand column has nowhere to go back to. */
@Composable
fun PageBar(title: String = "", back: String = "Settings", root: Boolean = false) {
    val router = LocalRouter.current
    NavBar(title, if (root) null else back, if (root) null else ({ router.back() }))
}

/** A settings page: the bar, then its content. Sheets and alerts go in `overlay`. */
@Composable
fun SettingsPage(
    title: String = "",
    back: String = "Settings",
    root: Boolean = false,
    overlay: @Composable () -> Unit = {},
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Box(Modifier.screenBackground()) {
        Column(Modifier.fillMaxSize().safe().wdColumn()) {
            PageBar(title, back, root)
            content()
        }
        overlay()
    }
}

/** The scrolling body of a settings page. */
@Composable
fun PageBody(spacing: Int = 0, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(spacing.dp), content = content,
    )
}

@Composable
fun BackupSettingsScreen(root: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var turningOff by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }

    SettingsPage("Backup", root = root, overlay = {
        if (turningOff) {
            AlertPanel(
                title = "Turn off backup?",
                message = "New changes won't be backed up. Files already saved stay where they are.",
                confirmTitle = "Turn off",
                onCancel = { turningOff = false },
                onConfirm = {
                    turningOff = false
                    scope.launch { if (router.ask("Turn off backup")) model.backup.turnOff() }
                },
            )
        }
    }) {
        PageBody(12) {
            ListGroup {
                ToggleRow("Back up my codes", model.backup.isOn) { on ->
                    if (on) router.openBackupSetup(model.hasSecrets) else turningOff = true
                }
            }
            if (!model.backup.isOn) {
                Banner(BannerKind.WARNING, "Backup is off. If you lose this device, nobody can get your codes back, including us.")
                WDButton("Set up backup", Modifier.padding(horizontal = 16.dp)) { router.openBackupSetup(model.hasSecrets) }
                return@PageBody
            }
            when (model.backup.status) {
                is BackupStatus.Safe -> Banner(BannerKind.SUCCESS, "This backup survives losing your device.")
                is BackupStatus.OnDevice -> Banner(BannerKind.WARNING, "This backup is only on this device. Save a copy somewhere else too.")
                is BackupStatus.Unknown -> Banner(
                    BannerKind.WARNING, "We can't tell if this backup survives losing your device. Save a copy somewhere else too.",
                )
                BackupStatus.Failed -> Banner(BannerKind.ERROR, "Last backup failed. Your codes are still safe on this device.")
                BackupStatus.Off -> {}
            }
            ListGroup {
                ListRow(
                    "Last backup", icon = Icon.TIMER, iconColor = WD.text2,
                    subtitle = model.backup.lastBackup?.let { whenText(context, it) } ?: "Never", accessory = null,
                )
                ListRow(model.backup.placeName, icon = Icon.CLOUD, subtitle = model.backup.placeDetail) {
                    router.openBackupSetup(model.hasSecrets)
                }
            }
            WDButton("Back up now", Modifier.padding(horizontal = 16.dp), ButtonKind.TONAL, Icon.CLOUD, working = working) {
                working = true
                scope.launch {
                    runCatching { model.backup.write(model.records) }
                    working = false
                }
            }
            ListGroup {
                ListRow("Save a copy", icon = Icon.DOWNLOAD, subtitle = "An extra encrypted file, anywhere you like") {
                    scope.launch {
                        if (router.unlock("Save a copy of your codes")) router.path = listOf(Page.Export, Page.ExportEncrypted)
                    }
                }
                ListRow("Change backup password", icon = Icon.KEY) {
                    scope.launch { if (router.unlock("Change the backup password")) router.flow = Flow.ChangePassword }
                }
            }
        }
    }
}

@Composable
fun AppLockScreen(root: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canLock = DeviceAuth.canLock(context)
    val name = DeviceAuth.name(context)

    SettingsPage("App lock", root = root) {
        PageBody {
            val usable = canLock || model.appLock
            ListGroup {
                ToggleRow("Unlock with $name", model.appLock, DeviceAuth.icon(context), usable) { on ->
                    // Turning it off needs a fresh unlock, and turning it on proves it works.
                    scope.launch { if (router.ask("Change app lock")) model.appLock = on }
                }
                if (model.appLock) {
                    ListRow("Lock", icon = Icon.TIMER, value = lockDelayLabel(model.lockDelay)) { router.open(Page.LockDelay) }
                }
            }
            Footnote(
                when {
                    !canLock -> "Set a screen lock on this device to use app lock."
                    DeviceAuth.hasBiometrics(context) -> "If $name doesn't work, you can use your screen lock."
                    else -> "Uses the same PIN, pattern or password as your device."
                },
            )
            ListGroup {
                // Android blanks the app switcher whenever screenshots are blocked.
                ToggleRow(
                    "Hide codes in the app switcher", model.hideInSwitcher || !model.allowScreenshots, Icon.EYE_OFF,
                    model.allowScreenshots,
                ) { model.hideInSwitcher = it }
            }
            Footnote("Shows a blank screen instead of your codes when you switch apps.")
            ListGroup {
                ToggleRow("Allow screenshots", model.allowScreenshots, Icon.IMAGE) { on ->
                    if (on) scope.launch { if (router.ask("Allow screenshots")) model.allowScreenshots = true }
                    else model.allowScreenshots = false
                }
            }
            Footnote("While this is off, screenshots and screen recording can't capture your codes, and the app switcher is blank.")
        }
    }
}

private val LOCK_DELAYS = listOf(0, 60, 300, 900, 3600)

private fun lockDelayLabel(seconds: Int) = when (seconds) {
    0 -> "Right away"
    60 -> "After 1 minute"
    3600 -> "After 1 hour"
    else -> "After ${seconds / 60} minutes"
}

@Composable
fun LockDelayScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    SettingsPage("Lock", "App lock") {
        PageBody {
            ListGroup {
                LOCK_DELAYS.forEach { seconds ->
                    ListRow(
                        lockDelayLabel(seconds), accessory = if (model.lockDelay == seconds) Icon.CHECK else null,
                        selected = model.lockDelay == seconds,
                    ) {
                        // A longer delay weakens the lock, so it needs a fresh unlock.
                        scope.launch {
                            if (seconds > model.lockDelay && !router.ask("Change app lock")) return@launch
                            model.lockDelay = seconds
                            router.back()
                        }
                    }
                }
            }
            Footnote("Counted from when you leave the app.")
        }
    }
}
