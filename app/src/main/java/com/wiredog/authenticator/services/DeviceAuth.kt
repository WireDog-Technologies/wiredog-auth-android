package com.wiredog.authenticator.services

import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.wiredog.authenticator.ui.theme.Icon
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

/** Fingerprint, face or the screen lock. */
object DeviceAuth {
    private const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    /** True while the system prompt is up, so leaving for it doesn't count as leaving the app. */
    var isAsking = false
        private set

    fun canLock(context: Context): Boolean = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

    fun hasBiometrics(context: Context): Boolean =
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    private fun hasFingerprint(context: Context) =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)

    fun name(context: Context): String = when {
        !hasBiometrics(context) -> "your screen lock"
        hasFingerprint(context) -> "fingerprint"
        else -> "face unlock"
    }

    fun icon(context: Context): Icon = when {
        !hasBiometrics(context) -> Icon.PASSCODE
        else -> Icon.FINGERPRINT
    }

    /** The system offers the screen lock by itself when a face or fingerprint fails. */
    suspend fun ask(activity: FragmentActivity, reason: String): Boolean {
        // A device with no screen lock can't be asked. Refusing would lock the user out of their own codes.
        if (!canLock(activity)) return true
        if (isAsking) return false
        isAsking = true
        try {
            return suspendCancellableCoroutine { done ->
                val prompt = BiometricPrompt(
                    activity, ContextCompat.getMainExecutor(activity),
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                            if (done.isActive) done.resume(true)
                        }

                        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                            if (done.isActive) done.resume(false)
                        }
                    },
                )
                prompt.authenticate(
                    BiometricPrompt.PromptInfo.Builder()
                        .setTitle("Unlock WireDog Authenticator")
                        .setSubtitle(reason)
                        .setAllowedAuthenticators(ALLOWED)
                        .setConfirmationRequired(false)
                        .build(),
                )
                done.invokeOnCancellation { prompt.cancelAuthentication() }
            }
        } finally {
            isAsking = false
        }
    }
}
