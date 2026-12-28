package com.wiredog.authenticator.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.BackupError
import com.wiredog.authenticator.core.BackupFile
import com.wiredog.authenticator.core.BackupProblem
import com.wiredog.authenticator.services.readLimited
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.BlueButton
import com.wiredog.authenticator.ui.components.FieldIcon
import com.wiredog.authenticator.ui.components.FieldState
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.NavBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.WDField
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.monoStyle
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface RestoreStep {
    data object Choose : RestoreStep
    data object Password : RestoreStep
    data class Unreadable(val newer: Boolean) : RestoreStep
    data class Done(val added: Int, val here: Int) : RestoreStep
}

/** Nothing here changes or removes a code already on the device. */
@Composable
fun RestoreFlow(onBack: (() -> Unit)? = null) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<RestoreStep>(RestoreStep.Choose) }
    var file by remember { mutableStateOf(ByteArray(0)) }
    var created by remember { mutableStateOf(0L) }
    var password by remember { mutableStateOf("") }
    var shown by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var forgot by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            password = ""
            wrong = false
            step = try {
                val data = withContext(Dispatchers.IO) { context.contentResolver.readLimited(uri, BackupFile.MAX_BYTES) }
                created = BackupFile.inspect(data)
                file = data
                RestoreStep.Password
            } catch (error: Exception) {
                RestoreStep.Unreadable((error as? BackupError)?.problem == BackupProblem.NEWER_VERSION)
            }
        }
    }

    fun choose() {
        host.openingExternal()
        runCatching { picker.launch(arrayOf("*/*")) }
    }

    fun restore() {
        if (password.isEmpty() || working) return
        working = true
        wrong = false
        val data = file
        val secret = password
        scope.launch {
            try {
                val records = withContext(Dispatchers.Default) { BackupFile.read(data, secret) }
                if (model.problem == null || model.setAsideUnreadableList()) {
                    model.addIncoming(records)?.let { step = RestoreStep.Done(it.added.size, it.alreadyHere.size) }
                }
            } catch (error: BackupError) {
                if (error.problem == BackupProblem.WRONG_PASSWORD) wrong = true
                else step = RestoreStep.Unreadable(error.problem == BackupProblem.NEWER_VERSION)
            } catch (_: Exception) {
                step = RestoreStep.Unreadable(false)
            } catch (_: OutOfMemoryError) {
                step = RestoreStep.Unreadable(false)
            }
            working = false
        }
    }

    val back = { if (onBack != null) onBack() else router.flow = null }
    if (onBack != null) BackHandler { back() }

    Box(Modifier.screenBackground()) {
        Column(Modifier.fillMaxSize().wdColumn()) {
            if (step !is RestoreStep.Done) NavBar("Restore", "Back", back)
            when (val current = step) {
                RestoreStep.Choose -> ActionScreen(actions = { WDButton("Choose a file") { choose() } }) {
                    Hero("Choose your backup file", "It's usually in the WireDog Auth folder, or where you saved your backup file.", Icon.FILE)
                }
                RestoreStep.Password -> ActionScreen(centered = false, actions = {
                    WDButton("Restore", enabled = password.isNotEmpty(), working = working) { restore() }
                }) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Txt("Enter your backup password", 24f, weight = FontWeight.Bold)
                        ListGroup(margin = 0.dp) {
                            ListRow("WireDog backup", icon = Icon.FILE, subtitle = whenText(context, created), accessory = null)
                        }
                        WDField(
                            password, { password = it }, "Backup password",
                            state = if (wrong) FieldState.INVALID else FieldState.NORMAL, style = monoStyle(16f),
                            keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.None, autoCorrect = false,
                            visual = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
                            actions = KeyboardActions(onAny = { restore() }),
                            trailing = {
                                FieldIcon(if (shown) Icon.EYE_OFF else Icon.EYE, if (shown) "Hide password" else "Show password") { shown = !shown }
                            },
                        )
                        if (wrong) {
                            Banner(BannerKind.ERROR, "That password doesn't open this file. Check each word for typos.", 0.dp)
                            BlueButton("I forgot my password") { forgot = true }
                        } else {
                            Txt("Type the words in order, with a space between them.", 13f, color = WD.text2)
                        }
                    }
                }
                is RestoreStep.Unreadable -> ActionScreen(actions = { WDButton("Choose another file") { choose() } }) {
                    if (current.newer) {
                        Hero(
                            "Update the app first", "This file was made by a newer version. Your codes on this device haven't changed.",
                            Icon.WARNING, WD.redText,
                        )
                    } else {
                        Hero(
                            "This file can't be read",
                            "It may be damaged or not finished downloading. Your codes on this device haven't changed.",
                            Icon.WARNING, WD.redText,
                        )
                    }
                }
                is RestoreStep.Done -> ActionScreen(actions = {
                    WDButton("See my codes") {
                        model.onboarded = true
                        router.flow = null
                    }
                }) {
                    Hero(
                        "${plural(current.added, "code")} restored",
                        if (current.here > 0) "${current.here} more were already on this device, so they were left alone." else null,
                        Icon.CHECK_CIRCLE, WD.green,
                    )
                }
            }
        }
        if (forgot) {
            AlertPanel(
                title = "Forgot your password?",
                message = "Nobody can open this file without it, not even us. If another device still has your codes, move them from it instead.",
                confirmTitle = "OK", cancelTitle = null, destructive = false,
                onConfirm = { forgot = false }, onCancel = { forgot = false },
            )
        }
    }
}
