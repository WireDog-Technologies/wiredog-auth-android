package com.wiredog.authenticator.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.Transfer
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.AlertPanel
import com.wiredog.authenticator.ui.components.Banner
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.NavBar
import com.wiredog.authenticator.ui.components.ProgressBar
import com.wiredog.authenticator.ui.components.QrCard
import com.wiredog.authenticator.ui.components.ScannerArea
import com.wiredog.authenticator.ui.components.SheetBar
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.wdColumn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    DisposableEffect(Unit) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }
}

private sealed interface SendStep {
    data object Scan : SendStep
    data class Check(val offer: Transfer.Offer) : SendStep
    data class Confirm(val offer: Transfer.Offer) : SendStep
    data class Show(val parts: List<String>) : SendStep
}

/** Moving codes: the old device's side. */
@Composable
fun MoveSendFlow() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf<SendStep>(SendStep.Scan) }
    var tooMany by remember { mutableStateOf(false) }
    KeepScreenOn()

    when (val current = step) {
        SendStep.Scan -> Column(
            Modifier.fillMaxSize().background(WD.scannerBackground).safe(), verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SheetBar("Move to a new device", { router.flow = null }, closeIcon = true)
            if (model.live.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Hero("No codes to move", icon = Icon.QR, color = WD.text2) }
            } else {
                ScannerArea("Scan the code on your new device.", Modifier.weight(1f)) { text ->
                    val offer = Transfer.Offer.parse(text)
                    if (step == SendStep.Scan && offer != null) step = SendStep.Check(offer)
                }
                Banner(
                    BannerKind.WARNING,
                    if (tooMany) "There are too many codes to move this way. Export an encrypted file instead."
                    else "Only scan a device you're holding.",
                    20.dp, Modifier.padding(bottom = 12.dp),
                )
            }
        }
        is SendStep.Check -> Box(Modifier.safe()) {
            ActionScreen(actions = {
                WDButton("Use ${DeviceAuth.name(context)}", icon = DeviceAuth.icon(context)) {
                    scope.launch { if (router.unlock("Move your codes")) step = SendStep.Confirm(current.offer) }
                }
                WDButton("Cancel", kind = ButtonKind.SECONDARY) { router.flow = null }
            }) {
                Hero("Check that it's you", "Your ${lockName(context)} comes first, so nobody else can move your codes.", DeviceAuth.icon(context))
            }
        }
        is SendStep.Confirm -> Box(Modifier.fillMaxSize().background(WD.scannerBackground)) {
            AlertPanel(
                title = "Move ${plural(model.live.size, "code")} to this new device?",
                message = "Only scan a device you're holding. Anyone who gets these codes can use them.",
                confirmTitle = "Move codes",
                onCancel = { router.flow = null },
                onConfirm = {
                    scope.launch {
                        if (!router.stillUnlocked("Move your codes")) return@launch
                        val parts = runCatching { Transfer.parts(model.records, current.offer) }.getOrNull()
                        if (parts != null) {
                            step = SendStep.Show(parts)
                        } else {
                            tooMany = true
                            step = SendStep.Scan
                        }
                    }
                },
            )
        }
        is SendStep.Show -> Box(Modifier.safe()) { MovingPictures(current.parts) { router.flow = null } }
    }
}

private fun lockName(context: android.content.Context) = DeviceAuth.name(context).removePrefix("your ")

@Composable
private fun MovingPictures(parts: List<String>, onDone: () -> Unit) {
    val index by produceState(0, parts) {
        while (true) {
            delay(500)
            value = (value + 1) % maxOf(parts.size, 1)
        }
    }
    // There is no way back from the new device, so the person says when it's finished.
    ActionScreen(actions = { WDButton("Done", kind = ButtonKind.SECONDARY, onClick = onDone) }) {
        Txt("Point your new device here", 24f, weight = FontWeight.Bold, align = TextAlign.Center)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            QrCard(parts[index], 310.dp)
            Txt("Picture ${index + 1} of ${parts.size}", 17f, weight = FontWeight.SemiBold)
        }
        Txt(
            "Keep this up until your new device says it has every code.", 15f, Modifier.padding(horizontal = 40.dp),
            color = WD.textSoft, align = TextAlign.Center,
        )
    }
}

private sealed interface ReceiveStep {
    data object Show : ReceiveStep
    data object Scan : ReceiveStep
    data class Done(val count: Int) : ReceiveStep
    data object Stopped : ReceiveStep
}

/** Moving codes: the new device's side. */
@Composable
fun MoveReceiveFlow() {
    val model = LocalModel.current
    val router = LocalRouter.current
    var step by remember { mutableStateOf<ReceiveStep>(ReceiveStep.Show) }
    var receiver by remember { mutableStateOf(Transfer.Receiver(Transfer.Offer())) }
    var lastPart by remember { mutableStateOf(0L) }
    // The receiver isn't observable, so the screen redraws on this.
    var progress by remember { mutableStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    KeepScreenOn()

    fun finish() {
        model.onboarded = true
        router.flow = null
    }

    fun receive(text: String) {
        if (step != ReceiveStep.Scan || !receiver.accept(text)) return
        lastPart = System.currentTimeMillis()
        progress++
        if (!receiver.isComplete) return
        val records = runCatching { receiver.records() }.getOrNull()
        if (records == null) {
            failed = true
            receiver = Transfer.Receiver(receiver.offer)
            return
        }
        model.addIncoming(records)?.let { step = ReceiveStep.Done(it.added.size + it.alreadyHere.size) }
    }

    when (val current = step) {
        ReceiveStep.Show -> Column(Modifier.fillMaxSize().safe()) {
            NavBar(backTitle = "Back") { router.flow = null }
            ActionScreen(centered = false, actions = { WDButton("Next: scan your old device") { step = ReceiveStep.Scan } }) {
                Txt("Move from my old device", 28f, weight = FontWeight.Bold, align = TextAlign.Center)
                QrCard(receiver.offer.text)
                Txt("Scan this with your old device", 17f, weight = FontWeight.SemiBold)
                Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    NumberedStep(1, "Open WireDog Auth on your old device.")
                    NumberedStep(2, "Go to Settings, then Move to a new device.")
                    NumberedStep(3, "Scan this code.")
                }
                Txt("Works offline. Nothing is sent to us.", 13f, color = WD.text2)
            }
        }
        ReceiveStep.Scan -> {
            BackHandler { step = ReceiveStep.Stopped }
            Column(
                Modifier.fillMaxSize().background(WD.scannerBackground).safe(),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SheetBar("Getting your codes", { step = ReceiveStep.Stopped }, closeIcon = true)
                ScannerArea("", Modifier.weight(1f), onText = ::receive)
                if (progress > 0 && receiver.total > 0) {
                    Txt("${receiver.codesSoFar} of ${receiver.codeCount} codes", 24f, weight = FontWeight.Bold)
                    ProgressBar(receiver.received.toFloat() / receiver.total, Modifier.padding(horizontal = 28.dp))
                }
                val now by produceState(System.currentTimeMillis()) {
                    while (true) {
                        delay(1000)
                        value = System.currentTimeMillis()
                    }
                }
                Txt(
                    if (receiver.total > 0 && now - lastPart > 3000) "The camera lost the picture. Point at your old device again."
                    else "Keep pointing at your old device.",
                    16f, Modifier.padding(horizontal = 32.dp), color = WD.textSoft, align = TextAlign.Center,
                )
                if (failed) Banner(BannerKind.ERROR, "Those codes couldn't be opened. Start again on both devices.", 20.dp)
                WDButton("Cancel", Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), ButtonKind.SECONDARY) {
                    step = ReceiveStep.Stopped
                }
            }
        }
        is ReceiveStep.Done -> Box(Modifier.safe()) {
            ActionScreen(actions = {
                WDButton("See my codes") { finish() }
                if (!model.backup.isOn) {
                    LinkButton("Set up backup") {
                        model.onboarded = true
                        router.openBackupSetup(model.hasSecrets)
                    }
                }
            }) {
                Hero(
                    "${plural(current.count, "code")} moved",
                    "Check one before you erase your old device. Your old device still has its codes too.",
                    Icon.CHECK_CIRCLE, WD.green,
                )
            }
        }
        ReceiveStep.Stopped -> Box(Modifier.safe()) {
            ActionScreen(actions = {
                WDButton("Start again") {
                    receiver = Transfer.Receiver(Transfer.Offer())
                    progress = 0
                    failed = false
                    step = ReceiveStep.Show
                }
                LinkButton("Not now") { router.flow = null }
            }) {
                Hero("Move stopped", "No codes were added to this device. They are all still on your old device.", Icon.CLOSE, WD.text2)
            }
        }
    }
}
