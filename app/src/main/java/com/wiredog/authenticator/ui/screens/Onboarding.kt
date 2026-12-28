package com.wiredog.authenticator.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.BannerKind
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.LogoDog
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.components.bannerBackground
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD
import com.wiredog.authenticator.ui.theme.WDIcon
import kotlinx.coroutines.launch

private enum class Start { WELCOME, LOCK, BACKUP, SETUP }

/** Every optional step can be skipped. */
@Composable
fun OnboardingScreen() {
    val model = LocalModel.current
    val router = LocalRouter.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var step by remember { mutableStateOf(Start.WELCOME) }
    if (step != Start.WELCOME) {
        BackHandler { step = if (step == Start.SETUP) Start.BACKUP else Start.WELCOME }
    }

    Box(Modifier.screenBackground()) {
        when (step) {
            Start.WELCOME -> Box(Modifier.safe()) { Welcome { step = it } }
            Start.LOCK -> Column(Modifier.fillMaxSize().safe()) {
                StepBar(1)
                ActionScreen(actions = {
                    WDButton("Turn on ${DeviceAuth.name(context)}") {
                        scope.launch {
                            if (router.ask("Turn on app lock")) {
                                model.appLock = true
                                step = Start.BACKUP
                            }
                        }
                    }
                    LinkButton("Not now") { step = Start.BACKUP }
                }) {
                    Hero(
                        "Use ${DeviceAuth.name(context)} to open your codes?",
                        "Keeps your codes private if someone picks up your unlocked device.", icon = DeviceAuth.icon(context),
                    )
                }
            }
            Start.BACKUP -> Column(Modifier.fillMaxSize().safe()) {
                StepBar(2)
                ActionScreen(actions = {
                    WDButton("Set up backup") { step = Start.SETUP }
                    LinkButton("Not now") { model.onboarded = true }
                }) {
                    Hero(
                        "Back up your codes",
                        "If you lose this device and have no backup, nobody can get your codes back, including us.",
                        icon = Icon.CLOUD,
                    )
                }
            }
            Start.SETUP -> Box(Modifier.safe()) { BackupSetupSteps(showsSteps = true) { model.onboarded = true } }
        }
    }
}

@Composable
private fun Welcome(go: (Start) -> Unit) {
    val router = LocalRouter.current
    val host = LocalHost.current
    val context = LocalContext.current
    val ownList = LocalConfiguration.current.smallestScreenWidthDp >= 600

    ActionScreen(actions = {
        if (ownList) {
            WDButton("Copy codes from another device") { router.flow = Flow.MoveReceive }
            WDButton("Start with an empty list", kind = ButtonKind.SECONDARY) { go(Start.LOCK) }
        } else {
            WDButton("Get started") { go(if (DeviceAuth.canLock(context)) Start.LOCK else Start.BACKUP) }
            WDButton("Move from my old device", kind = ButtonKind.SECONDARY) { router.flow = Flow.MoveReceive }
        }
        LinkButton("Restore or import") { router.flow = Flow.ImportCodes }
        // Under every way in, since each one is a way of continuing.
        val link = TextLinkStyles(SpanStyle(color = WD.blue))
        val agreement = buildAnnotatedString {
            append("By continuing you agree to the ")
            withLink(LinkAnnotation.Clickable("terms", link) { host.openLink(Links.TERMS) }) { append("Terms") }
            append(" and the ")
            withLink(LinkAnnotation.Clickable("privacy", link) { host.openLink(Links.PRIVACY) }) { append("Privacy Policy") }
            append(".")
        }
        Txt(agreement, 13f, color = WD.text2, align = TextAlign.Center)
    }) {
        LogoDog(154.dp)
        Txt("WireDog\nAuthenticator", 34f, Modifier.semantics { heading() }, weight = FontWeight.Bold, align = TextAlign.Center)
        Txt("Secure 2FA codes.\nNo account needed.", 20f, Modifier.padding(horizontal = 32.dp), align = TextAlign.Center)
        if (ownList) {
            Row(Modifier.padding(horizontal = 20.dp).bannerBackground(BannerKind.INFO), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                WDIcon(Icon.DEVICES, 22f, WD.blue)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt("This device keeps its own list.", 15f, Modifier.fillMaxWidth(), weight = FontWeight.SemiBold)
                    Txt("Codes don't sync between devices yet. You can copy them over from another device.", 15f, color = WD.textSoft)
                }
            }
        }
    }
}
