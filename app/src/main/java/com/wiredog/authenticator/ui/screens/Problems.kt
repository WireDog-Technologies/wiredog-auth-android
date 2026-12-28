package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.LocalModel
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.core.VaultProblem
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.components.ActionScreen
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Hero
import com.wiredog.authenticator.ui.components.LinkButton
import com.wiredog.authenticator.ui.components.LogoDog
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.WD

/** A list that can't be opened is never shown as an empty one. */
@Composable
fun ProblemScreen(problem: VaultProblem) {
    val model = LocalModel.current
    val router = LocalRouter.current
    Box(Modifier.screenBackground().safe()) {
        ActionScreen(actions = {
            if (problem == VaultProblem.CANNOT_OPEN) WDButton("Restore from a backup") { router.flow = Flow.Restore }
            WDButton("Try again", kind = ButtonKind.SECONDARY) { model.load() }
            LinkButton("Get help") { router.flow = Flow.Help }
            if (problem == VaultProblem.CANNOT_OPEN) LinkButton("Erase and start over") { router.flow = Flow.Erase }
        }) {
            when (problem) {
                VaultProblem.NEWER_VERSION -> Hero(
                    "Update the app", "Your codes were saved by a newer version. Nothing has been deleted.", Icon.WARNING, WD.redText,
                )
                VaultProblem.NOT_READY -> Hero(
                    "Unlock your device", "Your codes can be opened once the device is unlocked.", Icon.LOCK, WD.text2,
                )
                else -> Hero(
                    "Your codes can't be opened",
                    "Something is wrong with the list on this device. Nothing has been deleted. You can bring your codes back from a backup.",
                    Icon.WARNING, WD.redText,
                )
            }
        }
    }
}

@Composable
fun LockedScreen(failed: Boolean, unlock: () -> Unit) {
    val context = LocalContext.current
    val name = DeviceAuth.name(context)
    Box(Modifier.screenBackground().safe()) {
        ActionScreen(actions = {
            WDButton(if (failed) "Try $name again" else "Unlock with $name", icon = DeviceAuth.icon(context), onClick = unlock)
            // The system prompt offers the screen lock by itself.
            if (failed && DeviceAuth.hasBiometrics(context)) WDButton("Use screen lock", kind = ButtonKind.SECONDARY, onClick = unlock)
        }) {
            LogoDog(144.dp)
            Hero("Your codes are locked", if (failed) "${name.replaceFirstChar { it.uppercase() }} didn't recognize you. Your codes are safe." else null)
        }
    }
}
