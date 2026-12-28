package com.wiredog.authenticator.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.BuildConfig
import com.wiredog.authenticator.R
import com.wiredog.authenticator.app.LocalHost
import com.wiredog.authenticator.app.LocalRouter
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.ui.components.ButtonKind
import com.wiredog.authenticator.ui.components.Footnote
import com.wiredog.authenticator.ui.components.ListGroup
import com.wiredog.authenticator.ui.components.ListRow
import com.wiredog.authenticator.ui.components.LogoDog
import com.wiredog.authenticator.ui.components.WDButton
import com.wiredog.authenticator.ui.theme.Icon
import com.wiredog.authenticator.ui.theme.Txt
import com.wiredog.authenticator.ui.theme.WD

/** Every outside link the app has. They open in the browser or the store: the app itself makes no requests. */
object Links {
    /** This app's Play listing. While it is null, Settings hides the rows for rating and inviting. */
    private val storeId: String? = null
    /** What an invitation shares. Nothing about the person is in it. */
    val invite = storeId?.let { "https://play.google.com/store/apps/details?id=$it" }
    val review = invite
    const val VPN = "https://play.google.com/store/apps/details?id=com.wiredog.vpn"
    const val WEBSITE = "https://www.wiredogvpn.com"
    const val SOURCE = "https://github.com/WireDog-Technologies/wiredog-auth-android"
    const val PRIVACY = "https://www.wiredogvpn.com/legal/authenticator/privacy"
    const val TERMS = "https://www.wiredogvpn.com/legal/authenticator/terms"
}

/** The only place other products appear. */
@Composable
fun MoreScreen(root: Boolean) {
    val host = LocalHost.current

    @Composable
    fun product(image: Int, name: String, line: String, url: String, button: String) {
        Column(
            Modifier.fillMaxWidth().background(WD.card, RoundedCornerShape(12.dp)).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painterResource(image), null, Modifier.size(44.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Txt(name, 19f, weight = FontWeight.Bold)
                    Txt(line, 13f, color = WD.text2)
                }
            }
            WDButton(button, kind = ButtonKind.SECONDARY) { host.openLink(url) }
        }
    }

    SettingsPage("More from WireDog", root = root) {
        PageBody(12) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                product(R.drawable.logo_dog, "WireDog VPN", "Private browsing on every network", Links.VPN, "Open Play Store")
                product(R.drawable.logo_messenger, "Private Messenger", "No phone number. No spam. No one watching.", Links.WEBSITE, "Open website")
            }
        }
    }
}

@Composable
fun AboutScreen(root: Boolean) {
    val router = LocalRouter.current
    val host = LocalHost.current
    SettingsPage("About", root = root) {
        PageBody(8) {
            Column(
                Modifier.fillMaxWidth().padding(vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LogoDog(80.dp)
                Txt("WireDog Authenticator", 22f, weight = FontWeight.Bold)
                Txt("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", 14f, color = WD.text2)
            }
            ListGroup {
                ListRow("Open source", accessory = Icon.ARROW_UP_RIGHT) { host.openLink(Links.SOURCE) }
                ListRow("Licenses") { router.open(Page.Licenses) }
                ListRow("Privacy policy", accessory = Icon.ARROW_UP_RIGHT) { host.openLink(Links.PRIVACY) }
                ListRow("Terms", accessory = Icon.ARROW_UP_RIGHT) { host.openLink(Links.TERMS) }
            }
            Footnote("Made by WireDog Technologies", true)
        }
    }
}

enum class License(val title: String, val kind: String, val file: String, val page: String) {
    IOSEVKA("Iosevka", "SIL Open Font License 1.1", "license-iosevka", "https://github.com/be5invis/Iosevka"),
    BOUNCYCASTLE("Bouncy Castle", "MIT License", "license-bouncycastle", "https://www.bouncycastle.org"),
    ANDROIDX("AndroidX and Jetpack Compose", "Apache License 2.0", "license-androidx", "https://developer.android.com/jetpack"),
    KOTLIN("Kotlin", "Apache License 2.0", "license-kotlin", "https://github.com/JetBrains/kotlin"),
    ZXING("ZXing", "Apache License 2.0", "license-zxing", "https://github.com/zxing/zxing"),
    REORDERABLE("Reorderable", "Apache License 2.0", "license-reorderable", "https://github.com/Calvin-LL/Reorderable"),
    SIMPLE_ICONS("Simple Icons", "CC0 1.0", "license-simple-icons", "https://github.com/simple-icons/simple-icons"),
    DIRECTORY("2FA Directory", "MIT License", "license-2fa-directory", "https://github.com/2factorauth/twofactorauth"),
    BIP39("BIP-39 word list", "MIT License", "license-bip39", "https://github.com/bitcoin/bips/blob/master/bip-0039.mediawiki"),
}

@Composable
fun LicensesScreen() {
    val router = LocalRouter.current
    SettingsPage("Licenses", "About") {
        PageBody {
            Footnote("WireDog Authenticator is built with these open source projects.")
            ListGroup {
                License.entries.forEach { license ->
                    ListRow(license.title, subtitle = license.kind) { router.open(Page.LicenseText(license)) }
                }
            }
        }
    }
}

@Composable
fun LicenseScreen(license: License) {
    val host = LocalHost.current
    val context = LocalContext.current
    val text = remember(license) {
        runCatching { context.assets.open("licenses/${license.file}.txt").bufferedReader().readText() }.getOrDefault(license.kind)
    }
    SettingsPage(license.title, "Licenses") {
        PageBody(12) {
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Txt(license.kind, 14f, color = WD.text2)
                SelectionContainer {
                    Txt(text, 13f, Modifier.fillMaxWidth().background(WD.card, RoundedCornerShape(12.dp)).padding(14.dp), color = WD.textSoft)
                }
                WDButton("Open project page", kind = ButtonKind.TONAL, icon = Icon.ARROW_UP_RIGHT) { host.openLink(license.page) }
            }
        }
    }
}
