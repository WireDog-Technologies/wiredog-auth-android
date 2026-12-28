package com.wiredog.authenticator.app

import android.view.HapticFeedbackConstants
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.fragment.app.FragmentActivity
import com.google.android.play.core.review.ReviewManagerFactory
import com.wiredog.authenticator.BuildConfig
import com.wiredog.authenticator.demo.Demo
import com.wiredog.authenticator.services.DeviceAuth
import com.wiredog.authenticator.ui.screens.RootScreen
import kotlinx.coroutines.launch

val LocalModel = staticCompositionLocalOf<AppModel> { error("No model") }
val LocalRouter = staticCompositionLocalOf<Router> { error("No router") }
val LocalHost = staticCompositionLocalOf<MainActivity> { error("No activity") }

class MainActivity : FragmentActivity() {
    private val app get() = application as App
    private lateinit var model: AppModel
    private val router get() = app.router

    /** Not the clock on the wall, which anyone holding the device can set back. */
    private var leftAt: Long? = null
    /** The app was left while the system prompt was up. */
    private var leftDuringPrompt: Long? = null
    /** A picker or system page the app opened itself. Leaving for it isn't leaving the app. */
    private var external = false

    var failedToUnlock by mutableStateOf(false)
        private set
    /** Covers the codes in the app switcher, where screenshots are allowed and Android can't blank it by itself. */
    var covered by mutableStateOf(false)
        private set

    @OptIn(ExperimentalComposeUiApi::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        // Before anything is drawn, so a list of codes is never captured.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val demo = if (BuildConfig.DEBUG) intent.getStringExtra("screen") else null
        if (demo != null && savedInstanceState == null) app.resetForDemo()
        val first = demo != null || savedInstanceState == null
        model = app.model(demo)
        router.attach(this)
        model.onCopied = {
            if (Build.VERSION.SDK_INT >= 30) window.decorView.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            window.decorView.announceForAccessibility("Copied")
        }
        // Android must not offer to save or fill what is typed here.
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        applyScreenshotPolicy()
        applyOrientation(resources.configuration)
        if (first && leftAt == null && model.appLock && model.onboarded && !model.erasing) router.locked = true
        setContent {
            CompositionLocalProvider(LocalModel provides model, LocalRouter provides router, LocalHost provides this) {
                LaunchedEffect(model.allowScreenshots, model.hideInSwitcher) { applyScreenshotPolicy() }
                // Setup keys and passwords are typed here, so the keyboard is asked not to learn from any field.
                InterceptPlatformTextInput({ request, next ->
                    next.startInputMethod(PlatformTextInputMethodRequest { info ->
                        request.createInputConnection(info).also {
                            info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
                        }
                    })
                }) {
                    RootScreen()
                }
            }
        }
        if (demo != null) Demo.open(demo, model, router) else if (first) offerAutoFill()
    }

    /** As on iOS: phones stay upright, larger screens turn. */
    private fun applyOrientation(configuration: Configuration) {
        requestedOrientation = if (configuration.smallestScreenWidthDp < 600) ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
    }

    /** A foldable changes between the two while open. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyOrientation(newConfig)
    }

    fun applyScreenshotPolicy() {
        if (model.allowScreenshots || model.isDemo) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!model.hideInSwitcher && model.allowScreenshots)
    }

    override fun onStart() {
        super.onStart()
        val since = leftAt
        if (since != null && model.appLock && !model.erasing) {
            // Picking a file takes a while, so it gets at least two minutes before the app locks.
            val delay = if (external) maxOf(model.lockDelay, 120) else model.lockDelay
            if (SystemClock.elapsedRealtime() - since >= delay * 1000L) router.locked = true
        }
        leftAt = null
        external = false
    }

    override fun onResume() {
        super.onResume()
        covered = false
        model.appBecameActive()
        if (!router.locked) model.noteUse()
        if (router.locked && !failedToUnlock && !DeviceAuth.isAsking) window.decorView.post { unlock() }
    }

    override fun onPause() {
        super.onPause()
        if (model.hideInSwitcher && model.allowScreenshots && Build.VERSION.SDK_INT < 33 && !DeviceAuth.isAsking && !external) {
            covered = true
        }
    }

    override fun onStop() {
        super.onStop()
        if (isChangingConfigurations) return
        if (DeviceAuth.isAsking) {
            leftDuringPrompt = SystemClock.elapsedRealtime()
            return
        }
        if (external) {
            if (leftAt == null) leftAt = SystemClock.elapsedRealtime()
            return
        }
        left(SystemClock.elapsedRealtime())
    }

    private fun left(at: Long) {
        if (model.appLock && leftAt == null) leftAt = at
        if (model.appLock && model.lockDelay == 0 && !model.erasing) router.locked = true
        model.revealed = emptySet()
        failedToUnlock = false
        router.leftApp()
    }

    fun unlock() {
        if (!router.locked || DeviceAuth.isAsking) return
        app.scope.launch {
            leftDuringPrompt = null
            if (router.ask("Open your codes")) {
                router.locked = false
                failedToUnlock = false
                model.noteUse()
            } else {
                failedToUnlock = true
                leftDuringPrompt?.let { left(it) }
            }
            leftDuringPrompt = null
        }
    }

    /** Before opening a picker or a system page. */
    fun openingExternal() {
        external = true
    }

    fun openLink(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }

    fun openSystem(intent: Intent) {
        openingExternal()
        runCatching { startActivity(intent) }.onFailure { external = false }
    }

    /**
     * Only after the person has finished something: added a code, or left Settings. Never on opening the app, when
     * they are here for a code and in a hurry. `ReviewGate` decides whether it is time at all.
     */
    fun askForReview() {
        window.decorView.postDelayed({
            if (isFinishing || isDestroyed || router.locked || router.flow != null || router.settingsOpen ||
                router.deleting != null || BuildConfig.DEBUG || !model.takeReviewMoment(BuildConfig.VERSION_NAME)
            ) return@postDelayed
            val manager = ReviewManagerFactory.create(this)
            manager.requestReviewFlow().addOnSuccessListener { manager.launchReviewFlow(this, it) }
        }, 1000)
    }

    fun offerAutoFill() {
        window.decorView.post {
            if (model.onboarded && model.problem == null && router.flow == null && model.takeAutoFillOffer()) {
                router.flow = Flow.AutoFillOffer
            }
        }
    }

    /** Ctrl+N adds a code, as with a keyboard on a tablet. */
    override fun onKeyShortcut(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_N && event.isCtrlPressed && !model.erasing && !router.locked &&
            model.onboarded && model.problem == null
        ) {
            router.flow = Flow.Add(false)
            return true
        }
        return super.onKeyShortcut(keyCode, event)
    }
}
