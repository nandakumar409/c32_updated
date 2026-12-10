package com.classroom32.app.core.security

import android.content.Context
import android.os.SystemClock
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.classroom32.app.core.common.Settings

/**
 * Optional app lock using the system BiometricPrompt. The app never sees biometric data or the device PIN.
 * If no supported authenticator exists, the lock cannot be enabled and an enabled lock auto-releases,
 * so the user is never locked out of their own study data.
 */
class AppLock(private val settings: Settings) {
    var locked: Boolean by mutableStateOf(settings.lockEnabled)
        private set

    private var backgroundedAt = 0L

    fun onBackground() {
        backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        if (!settings.lockEnabled || backgroundedAt == 0L) return
        val away = SystemClock.elapsedRealtime() - backgroundedAt
        if (away >= settings.lockTimeoutSec * 1000L) locked = true
    }

    fun unlock() {
        locked = false
    }

    fun lockNow() {
        if (settings.lockEnabled) locked = true
    }

    /** Returns the strongest authenticator set the device supports, or null if none. */
    fun chooseAuthenticators(ctx: Context): Int? {
        val mgr = BiometricManager.from(ctx)
        val options = listOf(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, BIOMETRIC_STRONG)
        return options.firstOrNull { mgr.canAuthenticate(it) == BiometricManager.BIOMETRIC_SUCCESS }
    }

    fun isAvailable(ctx: Context): Boolean = chooseAuthenticators(ctx) != null

    fun authenticate(activity: FragmentActivity, title: String, onDone: (Boolean) -> Unit) {
        val auth = chooseAuthenticators(activity)
        if (auth == null) {
            onDone(false)
            return
        }
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(activity, executor, object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onDone(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onDone(false)
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setAllowedAuthenticators(auth)
        if ((auth and DEVICE_CREDENTIAL) == 0) info.setNegativeButtonText("Cancel")
        prompt.authenticate(info.build())
    }

    /** Runs [action] right away if the lock is off, otherwise only after a successful re-authentication. */
    fun requireAuth(activity: FragmentActivity, title: String, action: () -> Unit) {
        if (!settings.lockEnabled || !isAvailable(activity)) {
            action()
        } else {
            authenticate(activity, title) { ok -> if (ok) action() }
        }
    }
}
