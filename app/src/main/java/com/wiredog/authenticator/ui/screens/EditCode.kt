package com.wiredog.authenticator.ui.screens

import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.DisposableEffect
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.Base32
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.OtpAuthUri
import com.wiredog.authenticator.core.OtpKind
import com.wiredog.authenticator.core.Website
import com.wiredog.authenticator.core.autoFillSites
import com.wiredog.authenticator.core.automaticWebsites
import com.wiredog.authenticator.services.Clipboard
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.FieldIcon
import com.wiredog.authenticator.ui.components.FieldState
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.QrCard
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.SiteIcon
import com.wiredog.authenticator.ui.components.ToggleRow
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.WDField
import com.wiredog.authenticator.ui.components.blockTouches
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Mono
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.launch

/** `onMayClose` says whether closing now would lose nothing. */
@Composable
fun EditScreen(id: String, onMayClose: (Boolean) -> Unit) {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var draft by remember { mutableStateOf(model.entry(id)) }
    /** What the person put in Website. Null means the one field follows the site's name. */
    var typed by remember { mutableStateOf(draft?.websites?.takeIf { it.isNotEmpty() }) }
    var deleting by remember { mutableStateOf<String?>(null) }
    var revealing by remember { mutableStateOf<Boolean?>(null) }

    /** What the Website field shows until the person changes it. */
    fun followed(entry: Entry): List<String> =
        entry.automaticWebsites.ifEmpty { model.entry(id)?.autoFillSites ?: emptyList() }

    /** The draft as it would be saved. Null while Website holds something that isn't an address. */
    fun edited(): Entry? {
        val entry = draft ?: return null
        val addresses = typed
        if (addresses == null) {
            // A new name the app doesn't know keeps the old name's addresses.
            return if (entry.websites.isEmpty() && entry.automaticWebsites.isEmpty()) entry.copy(websites = followed(entry)) else entry
        }
        val websites = Website.choice(addresses, entry.automaticWebsites) ?: return null
        return entry.copy(websites = websites)
    }

    val edited = edited()
    val hasChanges = draft != null && edited != model.entry(id)
    LaunchedEffect(hasChanges, revealing, deleting) { onMayClose(!hasChanges && revealing == null && deleting == null) }
    // Back never throws away changes: then it takes Cancel or Save.
    if (hasChanges) BackHandler {}

    fun reveal(qr: Boolean) {
        scope.launch { if (router.ask("Show this code's secret")) revealing = qr }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().wdColumn()) {
            SheetBar("Edit", { router.flow = null }, actionTitle = "Save", actionDisabled = edited == null || !hasChanges, onAction = {
                edited?.let(model::save)
                router.flow = null
            })
            val entry = draft ?: return@Column
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { SiteIcon(edited ?: entry, 60.dp) }
                Label("Site")
                WDField(entry.issuer, { draft = entry.copy(issuer = it) }, "Site", capitalization = KeyboardCapitalization.Words)
                Label("Account")
                WDField(
                    entry.account, { draft = entry.copy(account = it) }, "Account",
                    capitalization = KeyboardCapitalization.None, autoCorrect = false,
                )
                if (entry.otpKind == OtpKind.TOTP) {
                    WebsiteFields(typed, followed(entry)) { typed = it }
                }
                ListGroup(Modifier.padding(top = 8.dp), margin = 0.dp) {
                    ToggleRow("Pin to top", entry.pinned, Icon.PIN) { draft = entry.copy(pinned = it) }
                }
                ListGroup(Modifier.padding(top = 8.dp), margin = 0.dp) {
                    ListRow("Show setup key", icon = Icon.KEY) { reveal(false) }
                    ListRow("Show QR code", icon = Icon.QR) { reveal(true) }
                }
                Txt("Both ask for ${DeviceAuth.name(context)} first.", 13f, color = WD.text2)
                Label("Note")
                WDField(entry.note, { draft = entry.copy(note = it) }, "Optional. Only you see it.", singleLine = false)
                ListGroup(Modifier.padding(top = 8.dp), margin = 0.dp) {
                    ListRow("Delete", icon = Icon.TRASH, accessory = null, destructive = true) { deleting = id }
                }
            }
        }
        DeleteConfirmation(deleting, { deleting = null }) { router.flow = null }
        revealing?.let { qr ->
            BackHandler { revealing = null }
            Box(Modifier.fillMaxSize().background(WD.bg).blockTouches()) { RevealScreen(id, qr, padded = false) { revealing = null } }
        }
    }
}

@Composable
private fun Label(text: String) {
    Txt(text, 14f, Modifier.padding(top = 6.dp), color = WD.textSoft)
}

@Composable
private fun WebsiteFields(typed: List<String>?, followed: List<String>, onChange: (List<String>) -> Unit) {
    // While following the site's name, a site with many addresses shows only the main one.
    val all = typed ?: followed.ifEmpty { listOf("") }
    val shown = typed ?: all.take(1)
    fun isWrong(text: String) = text.isNotBlank() && Website.normalize(text) == null

    Label("Website")
    shown.forEachIndexed { index, text ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WDField(
                text, { new -> if (new != text) onChange(all.mapIndexed { i, old -> if (i == index) new else old }) }, "example.com",
                Modifier.weight(1f), state = if (isWrong(text)) FieldState.INVALID else FieldState.NORMAL,
                keyboard = KeyboardType.Uri, capitalization = KeyboardCapitalization.None, autoCorrect = false,
            )
            if (shown.size > 1) {
                FieldIcon(Icon.CLOSE, "Remove website", 16f, box = 44) { onChange(shown.filterIndexed { i, _ -> i != index }) }
            }
        }
    }
    val wrong = shown.any(::isWrong)
    Txt(
        when {
            wrong -> "Enter a website like example.com."
            shown.all { it.isEmpty() } -> "Add a website so AutoFill can suggest this code."
            shown.size > 1 -> "AutoFill can suggest this code on these websites."
            else -> "AutoFill can suggest this code on this website."
        },
        13f, color = if (wrong) WD.redText else WD.text2,
    )
    if (all.size > shown.size) {
        Txt("Also suggested on ${plural(all.size - shown.size, "more website")}.", 13f, color = WD.text2)
        LinkButton("Show all websites") { onChange(all) }
    }
    if (shown.all { it.isNotEmpty() }) LinkButton("Add another website") { onChange(all + "") }
}

/** One code's QR code or setup key, always after a fresh unlock. */
@Composable
fun RevealScreen(id: String, qr: Boolean, padded: Boolean = true, onClose: () -> Unit) {
    val model = LocalModel.current
    val context = LocalContext.current
    // The unlock was for this visit only.
    val owner = LocalLifecycleOwner.current
    val close by rememberUpdatedState(onClose)
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) close() }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }

    Column((if (padded) Modifier.safe() else Modifier).fillMaxSize().wdColumn()) {
        SheetBar(if (qr) "QR code" else "Setup key", onClose, closeIcon = true)
        val entry = model.entry(id) ?: return@Column
        ActionScreen(actions = {
            if (!qr) {
                WDButton("Copy setup key", kind = ButtonKind.TONAL, icon = Icon.COPY) {
                    Clipboard.copy(context, Base32.encode(entry.secret.bytes))
                }
            }
        }) {
            SiteIcon(entry, 60.dp)
            Txt(entry.title, 24f, weight = FontWeight.Bold, align = TextAlign.Center)
            if (entry.subtitle.isNotEmpty()) Txt(entry.subtitle, 17f, color = WD.text2)
            if (qr) {
                QrCard(OtpAuthUri.string(entry), 260.dp)
            } else {
                Box(
                    Modifier.padding(horizontal = 20.dp).fillMaxWidth().background(WD.card, RoundedCornerShape(12.dp)).padding(20.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Mono(Base32.grouped(entry.secret.bytes), 22f, align = TextAlign.Center)
                }
            }
            Banner(BannerKind.WARNING, "Anyone who sees this can make your codes.", 20.dp)
        }
    }
}
