package com.wiredog.authenticator.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.Base32
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.GoogleMigration
import com.wiredog.authenticator.core.OtpAlgorithm
import com.wiredog.authenticator.core.OtpAuthUri
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.core.Secret
import com.wiredog.authenticator.core.Website
import com.wiredog.authenticator.core.automaticWebsites
import com.wiredog.authenticator.services.Clipboard
import com.wiredog.authenticator.services.Qr
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.CameraState
import com.wiredog.authenticator.ui.components.CodeCard
import com.wiredog.authenticator.ui.components.FieldState
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.ScannerArea
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.WDField
import com.wiredog.authenticator.ui.components.everySecond
import com.wiredog.authenticator.ui.components.listRow
import com.wiredog.authenticator.ui.components.tap
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import com.wiredog.authenticator.ui.theme.monoStyle
import com.wiredog.authenticator.ui.theme.wdColumn
import com.wiredog.authenticator.ui.theme.wdStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface AddStep {
    data object Scan : AddStep
    data object Type : AddStep
    data class Added(val id: String) : AddStep
}

@Composable
fun AddCodeFlow(typing: Boolean) {
    val model = LocalModel.current
    val router = LocalRouter.current
    var step by remember { mutableStateOf<AddStep>(if (typing) AddStep.Type else AddStep.Scan) }
    var problem by remember { mutableStateOf<String?>(null) }
    var duplicate by remember { mutableStateOf<Entry?>(null) }
    var imported by remember { mutableStateOf<ImportSummary?>(null) }

    fun add(entry: Entry) {
        val existing = model.duplicate(entry)
        if (existing != null) {
            duplicate = existing
        } else {
            val added = model.add(entry) ?: return
            router.selected = added.id
            step = AddStep.Added(added.id)
        }
    }

    fun handle(text: String) {
        if (step != AddStep.Scan || duplicate != null || imported != null) return
        val batch = GoogleMigration.parse(text)
        if (batch != null) {
            imported = ImportSummary.add(batch.items, model)
            return
        }
        try {
            add(OtpAuthUri.parse(text))
        } catch (failure: OtpAuthUri.Failure) {
            problem = when (failure.problem) {
                OtpAuthUri.Problem.BAD_KEY -> "That code's setup key is damaged. Ask the website for a new one."
                OtpAuthUri.Problem.UNSUPPORTED -> "This kind of code isn't supported."
                OtpAuthUri.Problem.NOT_A_CODE -> "That QR code isn't for 2FA. Look for one on the site's security page."
            }
        }
    }

    Box(Modifier.screenBackground()) {
        val summary = imported
        if (summary != null) {
            Box(Modifier.safe()) { ImportResultView(summary) { router.flow = null } }
        } else when (val current = step) {
            AddStep.Scan -> AddScanner(problem, ::handle) { if (it != null) problem = it else step = AddStep.Type }
            AddStep.Type -> {
                val back = { if (typing) router.flow = null else step = AddStep.Scan }
                BackHandler { back() }
                Box(Modifier.safe()) { TypeItScreen(back, ::add) }
            }
            is AddStep.Added -> Box(Modifier.safe()) { AddedScreen(current.id) }
        }
        duplicate?.let { entry ->
            val name = listOf(entry.title, entry.subtitle).filter { it.isNotEmpty() }.joinToString(", ")
            AlertPanel(
                title = "You already have this code",
                message = "$name is in your list with the same setup key.",
                confirmTitle = "Show it", cancelTitle = "Scan another", destructive = false,
                onConfirm = {
                    router.selected = entry.id
                    router.flow = null
                },
                onCancel = {
                    duplicate = null
                    step = AddStep.Scan
                },
            )
        }
    }
}

/** `onOther` is given a problem to show, or null to type the key instead. */
@Composable
private fun AddScanner(problem: String?, handle: (String) -> Unit, onOther: (String?) -> Unit) {
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val camera = remember { CameraState() }

    fun read(picture: Uri) {
        scope.launch {
            val texts = withContext(Dispatchers.IO) { Qr.read(context, picture) }
            val text = texts.firstOrNull { it.startsWith("otpauth") } ?: texts.firstOrNull()
            if (text != null) handle(text) else onOther("There's no QR code in that picture.")
        }
    }

    val photo = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(::read) }

    Column(Modifier.fillMaxSize().background(WD.scannerBackground).safe(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SheetBar("Add a code", { router.flow = null }, closeIcon = true)
        ScannerArea("Point your camera at the QR code on the website.", Modifier.weight(1f), camera, handle)
        Column(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp).wdColumn(),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (problem != null) Banner(BannerKind.ERROR, problem, 0.dp)
            if (camera.allowed == false) {
                WDButton("Open Settings") {
                    host.openSystem(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)))
                }
            }
            WDButton("Choose a picture", kind = ButtonKind.TONAL, icon = Icon.IMAGE) {
                host.openingExternal()
                photo.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            WDButton("Type the setup key", kind = ButtonKind.TONAL, icon = Icon.EDIT) { onOther(null) }
            WDButton("Paste", kind = ButtonKind.TONAL, icon = Icon.PASTE, compact = true) {
                val item = Clipboard.read(context)
                val uri = item?.uri
                val text = item?.text?.toString()
                when {
                    uri != null -> read(uri)
                    !text.isNullOrBlank() -> handle(text)
                    else -> onOther("There's nothing to paste.")
                }
            }
        }
    }
}

@Composable
private fun Labeled(title: String, field: @Composable () -> Unit) {
    Column(Modifier.padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Txt(title, 14f, color = WD.textSoft)
        field()
    }
}

@Composable
private fun TypeItScreen(onCancel: () -> Unit, onAdd: (Entry) -> Unit) {
    var site by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var key by remember { mutableStateOf("") }
    var advanced by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf(6) }
    var period by remember { mutableStateOf(30) }
    var algorithm by remember { mutableStateOf(OtpAlgorithm.SHA1) }
    var kind by remember { mutableStateOf(OtpKind.TOTP) }
    var counter by remember { mutableStateOf("0") }
    val focus = LocalFocusManager.current

    val decoded = Base32.decode(key)
    val secret = if (Base32.clean(key).length >= 8 && decoded is Base32.Result.Ok) decoded.data else null
    val mistake = (decoded as? Base32.Result.BadCharacter)?.let {
        if (it.character in "0189") "A setup key never has a 0, 1, 8 or 9. Check group ${it.group}."
        else "A setup key has only letters and the numbers 2 to 7. Check group ${it.group}."
    }

    Column(Modifier.fillMaxSize().wdColumn()) {
        SheetBar("Type it in", onCancel)
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Labeled("Site") { WDField(site, { site = it }, "GitHub", capitalization = KeyboardCapitalization.Words) }
            Labeled("Account") {
                WDField(
                    account, { account = it }, "name@example.com", keyboard = KeyboardType.Email,
                    capitalization = KeyboardCapitalization.None, autoCorrect = false,
                )
            }
            Labeled("Setup key") {
                WDField(
                    key, { key = it }, "From the website",
                    state = if (mistake != null) FieldState.INVALID else if (secret != null) FieldState.VALID else FieldState.NORMAL,
                    style = monoStyle(17f),
                    // The password keyboard never learns what is typed. The text stays visible.
                    keyboard = KeyboardType.Password, capitalization = KeyboardCapitalization.Characters, autoCorrect = false,
                    trailing = {
                        if (mistake != null) WDIcon(Icon.WARNING, 18f, WD.redText)
                        else if (secret != null) WDIcon(Icon.CHECK_CIRCLE, 18f, WD.green)
                    },
                )
            }
            if (mistake != null) Banner(BannerKind.ERROR, mistake, 0.dp, Modifier.padding(top = 4.dp))

            Row(
                Modifier.tap { advanced = !advanced }.heightIn(min = 44.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                WDIcon(if (advanced) Icon.CHEVRON_DOWN else Icon.CHEVRON_RIGHT, 14f, WD.blue)
                Txt("Advanced options", 16f, color = WD.blue)
            }
            if (advanced) {
                ListGroup(margin = 0.dp) {
                    Menu("Digits", "$digits", (6..8).toList(), { "$it" }) { digits = it }
                    if (kind == OtpKind.TOTP) {
                        Menu("New code every", "$period seconds", listOf(15, 30, 60, 90), { "$it seconds" }) { period = it }
                    }
                    Menu("Method", algorithm.label, OtpAlgorithm.entries, { it.label }) { algorithm = it }
                    val kindName = { value: OtpKind -> if (value == OtpKind.TOTP) "Time-based" else "Counter-based" }
                    Menu("Type", kindName(kind), OtpKind.entries, kindName) { kind = it }
                    if (kind == OtpKind.HOTP) {
                        Row(Modifier.listRow(), verticalAlignment = Alignment.CenterVertically) {
                            Txt("Counter", 17f)
                            BasicTextField(
                                counter, { counter = it.filter(Char::isDigit) }, Modifier.weight(1f),
                                textStyle = wdStyle(17f, align = TextAlign.End), singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), cursorBrush = SolidColor(WD.blue),
                            )
                        }
                    }
                }
                Txt("Leave these alone unless the website gives you other values.", 13f, Modifier.padding(top = 2.dp), color = WD.text2)
            }
        }
        WDButton(
            "Add code", Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            enabled = secret != null && (site + account).isNotBlank(),
        ) {
            val data = secret ?: return@WDButton
            focus.clearFocus()
            onAdd(
                Entry(
                    issuer = site.trim(), account = account.trim(), secret = Secret(data), kind = kind.value,
                    algorithm = algorithm.value, digits = digits, period = period, counter = counter.toULongOrNull() ?: 0u,
                ),
            )
        }
    }
}

/** A row that opens a short list of choices. */
@Composable
private fun <T> Menu(title: String, value: String, choices: List<T>, name: (T) -> String, onPick: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        ListRow(title, value = value) { open = true }
        if (open) {
            Popup(Alignment.TopEnd, IntOffset(-24, 24), { open = false }, PopupProperties(focusable = true)) {
                Column(
                    Modifier.width(220.dp).clip(RoundedCornerShape(12.dp)).background(WD.alertBackground),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    choices.forEach { choice ->
                        Row(
                            Modifier.fillMaxWidth().tap {
                                onPick(choice)
                                open = false
                            }.heightIn(min = 46.dp).padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Txt(name(choice), 16f, Modifier.weight(1f))
                            if (name(choice) == value) WDIcon(Icon.CHECK, 16f, WD.blue)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddedScreen(id: String) {
    val model = LocalModel.current
    val router = LocalRouter.current
    var website by remember { mutableStateOf("") }
    /** Null while the field holds something that isn't an address. */
    val choice = Website.choice(listOf(website), emptyList())
    val entry = model.entry(id)
    /** Only for a site the app doesn't know, and only where AutoFill can use the answer. */
    val asks = entry != null && model.autoFillSupported && entry.otpKind == OtpKind.TOTP && entry.automaticWebsites.isEmpty()

    fun save() {
        val current = model.entry(id) ?: return
        val sites = Website.choice(listOf(website), emptyList()) ?: return
        if (asks && sites != current.websites) model.save(current.copy(websites = sites))
    }

    // Also saved on leaving the app, so it works when the person goes straight to the website.
    val owner = LocalLifecycleOwner.current
    val saveNow by rememberUpdatedState(::save)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) saveNow() }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            saveNow()
        }
    }

    ActionScreen(actions = {
        WDButton("Done", enabled = choice != null) { router.flow = null }
        LinkButton("Copy code") { model.copy(id) }
    }) {
        Hero("Added", "Enter this code on the website to finish.", icon = Icon.CHECK_CIRCLE, color = WD.green)
        if (entry != null) {
            val now = everySecond()
            CodeCard(
                entry, now, Modifier.padding(horizontal = 20.dp), copied = model.copiedId == id,
                onNewCode = { model.nextCounter(id) }, onCopy = { model.copy(id) },
            )
            if (asks) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Txt("Website", 14f, color = WD.textSoft)
                    WDField(
                        website, { website = it }, "Optional, like example.com",
                        state = if (choice == null) FieldState.INVALID else FieldState.NORMAL,
                        keyboard = KeyboardType.Uri, capitalization = KeyboardCapitalization.None, autoCorrect = false,
                        actions = KeyboardActions(onAny = { save() }),
                    )
                    Txt(
                        if (choice == null) "Enter a website like example.com." else "Add a website so AutoFill can suggest this code.",
                        13f, color = if (choice == null) WD.redText else WD.text2,
                    )
                }
            }
        }
    }
}
