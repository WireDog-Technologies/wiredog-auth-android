package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.theme.Icon

/** Offered once, after the first code is added. */
@Composable
fun AutoFillOfferScreen() {
    val router = LocalRouter.current
    val host = LocalHost.current
    Box(Modifier.safe()) {
        ActionScreen(actions = {
            WDButton("Turn on") {
                openAutoFillSettings(host, false)
                router.flow = null
            }
            LinkButton("Not now") { router.flow = null }
        }) {
            Hero("Turn on AutoFill", "Your codes can appear above the keyboard, so you don't have to copy them.", Icon.KEYBOARD)
            // Android has one AutoFill service at a time, so this is a real trade.
            Footnote(
                "Android uses one AutoFill service at a time. If a password manager fills your passwords, turning this on replaces it.",
                true,
            )
            Footnote("In Chrome, also turn on AutoFill with another service in Chrome's settings.", true)
            Footnote("You can change this later in Settings.", true)
        }
    }
}
