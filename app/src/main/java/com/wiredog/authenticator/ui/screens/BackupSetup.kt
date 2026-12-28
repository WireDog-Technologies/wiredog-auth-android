package com.wiredog.authenticator.ui.screens

import com.wiredog.authenticator.ui.theme.monoStyle
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.BackupFile
import com.wiredog.authenticator.core.Passphrase
import com.wiredog.authenticator.services.BackupPlace
import com.wiredog.authenticator.services.Clipboard
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.FieldIcon
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.WDField
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private var wordList: List<String> = emptyList()

/** A new backup or export password: six words made for the user, or their own. */
class PasswordChoice(words: List<String>) {
    val words = Passphrase.make(words)
    var usesOwn by mutableStateOf(false)
    var own by mutableStateOf("")
    var again by mutableStateOf("")

    /** Counted as it will be used: spaces around a password are dropped before it locks anything. */
    val ownLength: Int get() = own.trim().length

    val password: String?
        get() = if (!usesOwn) words.joinToString(" ")
        else own.takeIf { ownLength >= Passphrase.MINIMUM_OWN_LENGTH && own == again }
}

@Composable
fun rememberPasswordChoice(): PasswordChoice {
    val context = LocalContext.current
    return remember {
        if (wordList.isEmpty()) {
            wordList = context.assets.open("wordlist-english.txt").bufferedReader().readLines().filter { it.isNotBlank() }
        }
        PasswordChoice(wordList)
    }
}

/** A new key from a password. Argon2id takes about a second, so it runs off the main thread. */
suspend fun makeKey(password: String): BackupFile.Key? = withContext(Dispatchers.Default) {
    try {
        BackupFile.Key(password)
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }
}

@Composable
private fun WordGrid(words: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        words.chunked(3).forEachIndexed { row, three ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                three.forEachIndexed { column, word ->
                    Row(
                        Modifier.weight(1f).heightIn(min = 34.dp).background(WD.secondary, RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp).semantics(mergeDescendants = true) {},
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Txt("${row * 3 + column + 1}", 11f, color = WD.text2)
                        // Shrinks before it cuts off: every letter of the password has to be readable.
                        BasicText(word, style = monoStyle(14f), maxLines = 1, autoSize = TextAutoSize.StepBased(8.sp, 14.sp))
                    }
                }
            }
        }
    }
}

@Composable
fun PasswordFields(choice: PasswordChoice, title: String, warning: String? = null) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }

    @Composable
    fun field(hint: String, value: String, onValue: (String) -> Unit) {
        WDField(
            value, onValue, hint, keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None,
            autoCorrect = false, visual = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
            trailing = { FieldIcon(if (shown) Icon.EYE_OFF else Icon.EYE, if (shown) "Hide password" else "Show password") { shown = !shown } },
        )
    }

    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Txt(title, 28f, Modifier.semantics { heading() }, weight = FontWeight.Bold)
        if (choice.usesOwn) {
            Txt("Use at least 12 characters. A few random words work well.", 16f, color = WD.textSoft)
            field("Backup password", choice.own) { choice.own = it }
            field("Type it again", choice.again) { choice.again = it }
            if (choice.ownLength >= Passphrase.MINIMUM_OWN_LENGTH) {
                val fine = choice.again.isEmpty() || choice.own == choice.again
                val color = if (fine) WD.green else WD.yellow
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    WDIcon(Icon.CHECK_CIRCLE, 16f, color)
                    Txt(if (fine) "Long enough" else "Long enough. The two don't match yet.", 14f, color = color)
                }
            }
            Banner(
                BannerKind.WARNING,
                warning ?: "WireDog can't recover this password. If you forget it and lose this device, the backup can't be opened.",
                0.dp,
            )
        } else {
            Txt("You need these six words to open your backup.", 16f, color = WD.textSoft)
            WordGrid(choice.words)
            WDButton(if (copied) "Copied" else "Copy password", kind = ButtonKind.TONAL, icon = if (copied) Icon.CHECK else Icon.COPY) {
                Clipboard.copy(context, choice.words.joinToString(" "), 120)
                copied = true
            }
            Banner(
                BannerKind.WARNING,
                warning ?: "WireDog can't recover this password. Save it somewhere safe, like a password manager.", 0.dp,
            )
        }
    }
}

/** The blue bar on the setup screens. */
@Composable
fun StepBar(step: Int) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp)
            .clearAndSetSemantics { contentDescription = "Step $step of 4" },
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for (i in 1..4) Box(Modifier.weight(1f).height(4.dp).background(if (i <= step) WD.blue else WD.secondary, CircleShape))
    }
}

/** Password, folder, result. */
@Composable
fun BackupSetupSteps(showsSteps: Boolean, onDone: () -> Unit) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val scope = rememberCoroutineScope()
    val choice = rememberPasswordChoice()
    var key by remember { mutableStateOf<BackupFile.Key?>(null) }
    var working by remember { mutableStateOf(false) }
    var written by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun write(target: Uri, singleFile: Boolean) {
        val made = key ?: return
        working = true
        error = null
        scope.launch {
            // The person may have left to save the password somewhere.
            if (model.hasSecrets && !router.stillUnlocked("Set up backup")) {
                working = false
                return@launch
            }
            try {
                model.backup.setUp(made, target, singleFile, model.records)
                written = true
            } catch (_: Exception) {
                error = if (singleFile) "Couldn't write that file. Choose another one." else "Couldn't write to that folder. Choose another one."
                written = false
            }
            working = false
        }
    }

    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) write(uri, false)
    }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) write(uri, true)
    }

    fun pickFolder() {
        host.openingExternal()
        runCatching { folder.launch(null) }.onFailure { error = "This device has no folder picker. Use a file instead." }
    }

    fun pickFile() {
        host.openingExternal()
        runCatching { file.launch("WireDog Auth backup.${BackupFile.EXTENSION}") }.onFailure { error = "No app here can save a file." }
    }

    Column(Modifier.fillMaxSize().wdColumn()) {
        if (showsSteps) StepBar(if (written) 4 else 3)
        if (!written) {
            ActionScreen(centered = false, actions = {
                WDButton("Continue", enabled = choice.password != null, working = working) {
                    val password = choice.password ?: return@WDButton
                    working = true
                    error = null
                    scope.launch {
                        key = makeKey(password)
                        working = false
                        if (key != null) pickFolder() else error = "Couldn't prepare the backup on this device. Try again."
                    }
                }
                // Some cloud apps, Google Drive among them, can't be chosen as a folder.
                if (key != null) WDButton("Use a single file instead", kind = ButtonKind.SECONDARY) { pickFile() }
                LinkButton(if (choice.usesOwn) "Make one for me" else "Use my own password") {
                    choice.usesOwn = !choice.usesOwn
                    key = null
                }
            }) {
                PasswordFields(choice, "Your backup password")
                error?.let { Banner(BannerKind.ERROR, it, 20.dp) }
            }
        } else {
            val place = model.backup.place
            val survives = place == BackupPlace.CLOUD
            ActionScreen(actions = {
                val other = if (model.backup.isSingleFile) "Choose another file" else "Choose another folder"
                val again = { if (model.backup.isSingleFile) pickFile() else pickFolder() }
                if (survives) {
                    WDButton("Done", onClick = onDone)
                    LinkButton(other) { again() }
                } else {
                    WDButton(other) { again() }
                    if (!model.backup.isSingleFile) LinkButton("Use a cloud file instead") { pickFile() }
                    else LinkButton("Choose a folder instead") { pickFolder() }
                    LinkButton(if (model.backup.isSingleFile) "Keep this file" else "Keep this folder", onClick = onDone)
                }
            }) {
                when (place) {
                    BackupPlace.CLOUD -> Hero(
                        "This backup survives losing your device", "New codes are backed up by themselves.",
                        icon = Icon.CHECK_CIRCLE, color = WD.green,
                    )
                    BackupPlace.ON_DEVICE -> Hero(
                        if (model.backup.isSingleFile) "This file is on this device" else "This folder is on this device",
                        "If you lose the device, you lose the backup too. Save a copy somewhere else.", icon = Icon.PHONE, color = WD.yellow,
                    )
                    BackupPlace.UNKNOWN -> Hero(
                        if (model.backup.isSingleFile) "Check where this file is stored" else "Check where this folder is stored",
                        "We can't tell if it stays safe when you lose this device. Save a copy somewhere else too.",
                        icon = Icon.WARNING, color = WD.yellow,
                    )
                }
                ListGroup {
                    ListRow(
                        model.backup.placeName, icon = if (survives) Icon.CLOUD else Icon.PHONE,
                        iconColor = if (survives) WD.blue else WD.yellow, subtitle = model.backup.placeDetail, accessory = null,
                    )
                }
                if (!survives) Footnote("Google Drive can't be chosen as a folder. To keep the backup there, use a cloud file.", true)
                error?.let { Banner(BannerKind.ERROR, it, 20.dp) }
            }
        }
    }
}

@Composable
fun BackupSetupFlow() {
    val router = LocalRouter.current
    Column(Modifier.fillMaxSize().safe()) {
        SheetBar("Backup", { router.flow = null })
        BackupSetupSteps(showsSteps = false) { router.flow = null }
    }
}

@Composable
fun ChangePasswordScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val scope = rememberCoroutineScope()
    val choice = rememberPasswordChoice()
    var working by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().safe().wdColumn()) {
        SheetBar("Change password", { router.flow = null })
        ActionScreen(centered = false, actions = {
            WDButton("Use this password", enabled = choice.password != null, working = working) {
                val password = choice.password ?: return@WDButton
                working = true
                failed = false
                scope.launch {
                    if (router.stillUnlocked("Change the backup password")) {
                        val key = makeKey(password)
                        try {
                            model.backup.changeKey(key!!, model.records)
                            router.flow = null
                        } catch (_: Exception) {
                            failed = true
                        }
                    }
                    working = false
                }
            }
            LinkButton(if (choice.usesOwn) "Make one for me" else "Use my own password") { choice.usesOwn = !choice.usesOwn }
        }) {
            PasswordFields(choice, "Your new backup password", "Older backup files still need the old password.")
            if (failed) Banner(BannerKind.ERROR, "Couldn't write the backup. Check the backup folder, then try again.", 20.dp)
        }
    }
}
