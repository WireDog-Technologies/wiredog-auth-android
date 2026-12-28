package com.wiredog.authenticator.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.app.exportDirectory
import com.wiredog.authenticator.core.BackupFile
import com.wiredog.authenticator.core.Importer
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.BlueButton
import com.wiredog.authenticator.ui.components.BottomSheet
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Choice(selected: Boolean, title: String, message: String, icon: Icon, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier.padding(horizontal = 16.dp).tap(onClick = onClick).fillMaxWidth().background(WD.card, shape)
            .border(1.dp, if (selected) WD.blue else WD.border, shape).padding(14.dp)
            .semantics(mergeDescendants = true) { this.selected = selected },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(22.dp).background(if (selected) WD.blue else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                .border(2.dp, if (selected) WD.blue else WD.outline, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) WDIcon(Icon.CHECK, 12f, WD.ink, bold = true) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Txt(title, 16f, weight = FontWeight.SemiBold)
            Txt(message, 14f, color = WD.textSoft)
        }
        WDIcon(icon, 18f, color)
    }
}

/** The unlock happened on the way in. */
@Composable
fun ExportScreen(root: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plain by remember { mutableStateOf(false) }
    var confirming by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var choosingCode by remember { mutableStateOf(false) }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val data = Importer.plainExport(model.records)
        scope.launch {
            saved = writeTo(context, uri, data)
            failed = !saved
        }
    }

    if (saved) {
        ExportSaved(model.live.size, null)
        return
    }
    SettingsPage("Export", root = root, overlay = {
        if (confirming) {
            AlertPanel(
                title = "Save a file anyone can read?",
                message = "Whoever opens it can use your codes. Delete it as soon as your other app has them.",
                confirmTitle = "Save plain file",
                onCancel = { confirming = false },
                onConfirm = {
                    confirming = false
                    scope.launch {
                        if (router.stillUnlocked("Export your codes")) {
                            host.openingExternal()
                            runCatching { save.launch("WireDog codes (not encrypted).txt") }
                        }
                    }
                },
            )
        }
        BottomSheet(if (choosingCode) Unit else null, { choosingCode = false }) {
            Txt("Choose a code", 20f, Modifier.padding(vertical = 12.dp), weight = FontWeight.Bold)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                ListGroup {
                    model.live.forEach { entry ->
                        ListRow(entry.title, subtitle = entry.subtitle.ifEmpty { null }) {
                            choosingCode = false
                            scope.launch { if (router.stillUnlocked("Show this code's secret")) router.flow = Flow.Reveal(entry.id, true) }
                        }
                    }
                }
            }
        }
    }) {
        ActionScreen(centered = false, actions = {
            WDButton("Continue", enabled = model.live.isNotEmpty()) {
                if (plain) confirming = true else router.open(Page.ExportEncrypted)
            }
        }) {
            Choice(!plain, "Encrypted file, recommended", "Needs a password to open. Use it as a backup or to move to another device.", Icon.LOCK, WD.green) { plain = false }
            Choice(plain, "Plain file", "Other apps can read it, and so can anyone who gets it.", Icon.WARNING, WD.yellow) { plain = true }
            ListGroup { ListRow("One code as a QR code", icon = Icon.QR) { choosingCode = true } }
            if (failed) Banner(BannerKind.ERROR, "Couldn't save the file. Choose another place.", 16.dp)
        }
    }
}

private suspend fun writeTo(context: android.content.Context, uri: Uri, data: ByteArray): Boolean = withContext(Dispatchers.IO) {
    runCatching { context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(data) } }.isSuccess
}

@Composable
fun ExportEncryptedScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var ownPassword by remember { mutableStateOf(false) }
    val choice = rememberPasswordChoice()
    var document by remember { mutableStateOf<ByteArray?>(null) }
    var working by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val hasStored = remember { model.backup.storedKey != null }
    val usesBackupKey = !ownPassword && hasStored

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = document
        if (uri == null || data == null) return@rememberLauncherForActivityResult
        scope.launch {
            saved = writeTo(context, uri, data)
            failed = !saved
        }
    }

    if (saved) {
        ExportSaved(model.live.size, document)
        return
    }
    SettingsPage("Encrypted file", "Export") {
        ActionScreen(centered = false, actions = {
            WDButton(
                "Save ${plural(model.live.size, "code")}", icon = Icon.DOWNLOAD, working = working,
                enabled = usesBackupKey || choice.password != null,
            ) {
                working = true
                failed = false
                val records = model.records
                val stored = if (usesBackupKey) model.backup.storedKey else null
                val password = choice.password
                scope.launch {
                    // The person may have left to save the password somewhere.
                    if (router.stillUnlocked("Export your codes")) {
                        val key = stored ?: password?.let { makeKey(it) }
                        val data = key?.let { made -> withContext(Dispatchers.Default) { runCatching { BackupFile.write(records, made) }.getOrNull() } }
                        if (data != null) {
                            document = data
                            host.openingExternal()
                            runCatching { save.launch("WireDog Auth export.${BackupFile.EXTENSION}") }
                        } else {
                            failed = true
                        }
                    }
                    working = false
                }
            }
        }) {
            Txt("Password for this file", 24f, Modifier.fillMaxWidth().padding(horizontal = 20.dp), weight = FontWeight.Bold)
            if (model.backup.isOn && hasStored) {
                ListGroup {
                    ListRow("Use my backup password", icon = Icon.KEY, accessory = if (usesBackupKey) Icon.CHECK else null, selected = usesBackupKey) { ownPassword = false }
                    ListRow("Make a different one", icon = Icon.EDIT, accessory = if (usesBackupKey) null else Icon.CHECK, selected = !usesBackupKey) { ownPassword = true }
                }
            }
            if (usesBackupKey) {
                Banner(BannerKind.INFO, "WireDog can't recover this password. Without it, the file can't be opened.")
            } else {
                PasswordFields(choice, "File password", "WireDog can't recover this password. Without it, the file can't be opened.")
                BlueButton(if (choice.usesOwn) "Make one for me" else "Use my own password") { choice.usesOwn = !choice.usesOwn }
            }
            if (failed) Banner(BannerKind.ERROR, "Couldn't save the file. Choose another place.")
        }
    }
}

/** Only the encrypted file can be shared onward: a plain copy shouldn't be left in temporary storage. */
@Composable
private fun ExportSaved(count: Int, share: ByteArray?) {
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val file = remember { File(exportDirectory(context), "WireDog Auth export.${BackupFile.EXTENSION}") }
    DisposableEffect(Unit) {
        onDispose { file.delete() }
    }
    androidx.activity.compose.BackHandler { router.path = emptyList() }
    Box(Modifier.screenBackground().safe()) {
        ActionScreen(actions = {
            WDButton("Done") { router.path = emptyList() }
            if (share != null) {
                LinkButton("Share it") {
                    runCatching {
                        file.parentFile?.mkdirs()
                        file.writeBytes(share)
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                        val send = Intent(Intent.ACTION_SEND).setType("application/octet-stream")
                            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        host.openSystem(Intent.createChooser(send, null))
                    }
                }
            }
        }) {
            Hero("File saved", "${plural(count, "code")} saved.", Icon.CHECK_CIRCLE, WD.green)
        }
    }
}
