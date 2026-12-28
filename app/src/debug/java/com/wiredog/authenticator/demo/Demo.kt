package com.wiredog.authenticator.demo

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wiredog.authenticator.app.App
import com.wiredog.authenticator.app.AppModel
import com.wiredog.authenticator.app.Flow
import com.wiredog.authenticator.app.Page
import com.wiredog.authenticator.app.Router
import com.wiredog.authenticator.core.Entry
import com.wiredog.authenticator.core.MemoryKeyStore
import com.wiredog.authenticator.core.Secret
import com.wiredog.authenticator.core.VaultStore
import com.wiredog.authenticator.services.SettingsKey
import com.wiredog.authenticator.services.settings
import com.wiredog.authenticator.ui.components.CornerMarks
import com.wiredog.authenticator.ui.components.QrCard
import com.wiredog.authenticator.ui.theme.wdStyle
import java.io.File
import java.util.Calendar

/**
 * Sample data for screenshots and layout checks, in debug builds only:
 * `adb shell am start -S -n com.wiredog.authenticator/.app.MainActivity --es screen codes`
 * with welcome, codes, add, edit, settings, backup or applock. Everything here is made up, and the real list and
 * settings are never touched.
 */
object Demo {
    private const val EDIT_ID = "00000000-0000-4000-8000-000000000001"

    /** The emulator's camera shows a made-up room, so demo mode draws its own. */
    var showsCamera = false
        private set

    fun makeModel(app: App, screen: String): AppModel {
        showsCamera = true
        val prefs = settings(app, "demo")
        prefs.edit().clear().commit()
        val keys = MemoryKeyStore()
        val directory = File(app.cacheDir, "demo").apply {
            deleteRecursively()
            mkdirs()
        }
        val store = VaultStore(directory, keys)
        store.load()
        if (screen != "welcome") {
            store.save(entries())
            prefs.edit().putBoolean(SettingsKey.ONBOARDED, true).putBoolean(SettingsKey.AUTOFILL_OFFERED, true).commit()
        }
        return AppModel(app, store, keys, prefs, app.scope, isDemo = true).also {
            if (screen != "welcome") it.backup.showSample(backupTime())
        }
    }

    fun open(screen: String, model: AppModel, router: Router) {
        when (screen) {
            "add" -> router.flow = Flow.Add(false)
            "edit" -> router.flow = Flow.Edit(EDIT_ID)
            "settings" -> {
                // Set after launch, so the demo doesn't open locked.
                model.appLock = true
                router.openSettings()
                // Two columns show Backup on the right by default, which is its own screenshot.
                if (Resources.getSystem().configuration.screenWidthDp >= 700) router.open(Page.Trash)
            }
            "backup" -> {
                model.appLock = true
                router.openSettings()
                router.open(Page.Backup)
            }
            "applock" -> {
                model.appLock = true
                router.openSettings()
                router.open(Page.AppLock)
            }
        }
    }

    /** A few minutes before the status bar time used for screenshots. */
    private fun backupTime(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 12)
        set(Calendar.MINUTE, 23)
    }.timeInMillis

    /** Stands in for the camera: a made-up website showing a QR code. */
    @Composable
    fun Camera(instruction: String) {
        Box(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF575757), Color(0xFF2E2E2E)))),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(24.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    QrCard("otpauth://totp/Example:alex?secret=JBSWY3DPEHPK3PXP&issuer=Example", 200.dp)
                    CornerMarks()
                }
                BasicText(
                    instruction, Modifier.padding(horizontal = 32.dp),
                    style = wdStyle(17f, align = TextAlign.Center).copy(shadow = Shadow(Color.Black, blurRadius = 12f)),
                )
            }
        }
    }

    private fun entries(): List<Entry> {
        val now = System.currentTimeMillis()
        val day = 86_400_000L
        var position = 0.0
        fun make(issuer: String, account: String, pinned: Boolean = false, id: String? = null, trashedDaysAgo: Int? = null): Entry {
            position += 1
            val entry = Entry(
                issuer = issuer, account = account, pinned = pinned, position = position,
                secret = Secret("demo secret $issuer $account".toByteArray().copyOf(20)),
                trashed = trashedDaysAgo?.let { now - it * day },
            )
            return if (id == null) entry else entry.copy(id = id)
        }
        return listOf(
            make("Google", "alex.rivera@example.com", pinned = true, id = EDIT_ID),
            make("GitHub", "alexrivera", pinned = true),
            make("PayPal", "alex.rivera@example.com"),
            make("Dropbox", "alex.rivera@example.com"),
            make("Discord", "alexr"),
            make("Reddit", "quiet_maple"),
            make("Cloudflare", "alex@example.org"),
            make("Coinbase", "alex.rivera@example.com"),
            make("Instagram", "alex.takes.photos"),
            make("Twitch", "alexplays", trashedDaysAgo = 3),
            make("Steam", "alexr_games", trashedDaysAgo = 12),
        )
    }
}
