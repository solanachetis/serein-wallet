package app.serein.wallet.security

import android.app.Activity
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.serein.wallet.BuildConfig

/** The app lock: fingerprint or the phone's code, on start and after 1 minute in the background. */
object AppLock {
    const val AUTO_LOCK_MS = 60_000L

    var locked by mutableStateOf(false)
        private set
    private var backgroundSince = 0L

    fun coldStart(enabled: Boolean) {
        locked = enabled
    }

    fun wentToBackground() {
        backgroundSince = SystemClock.elapsedRealtime()
    }

    fun cameBack(enabled: Boolean, immediate: Boolean = false) {
        if (enabled && backgroundSince > 0 && (immediate || SystemClock.elapsedRealtime() - backgroundSince >= AUTO_LOCK_MS)) locked = true
        backgroundSince = 0
    }

    fun unlocked() {
        locked = false
    }

    /** Fingerprint, face, or the phone's PIN/pattern/password. */
    private const val AUTHENTICATORS = BIOMETRIC_STRONG or DEVICE_CREDENTIAL

    /** False when the phone has no screen lock at all: then nothing can protect the app. */
    fun canLock(activity: FragmentActivity): Boolean =
        BiometricManager.from(activity).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

    /** Asks for the fingerprint or the phone's code. [onResult] gets true once the person is recognised. */
    fun authenticate(activity: FragmentActivity, title: String, subtitle: String? = null, onResult: (Boolean) -> Unit) {
        if (!canLock(activity)) {
            onResult(false)
            return
        }
        val prompt = BiometricPrompt(
            activity,
            ContextCompat.getMainExecutor(activity),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onResult(true)
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = onResult(false)
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .apply { subtitle?.let { setSubtitle(it) } }
            .setAllowedAuthenticators(AUTHENTICATORS)
            .build()
        prompt.authenticate(info)
    }
}

/**
 * Blocks screenshots and screen recording on sensitive screens, and blanks the app in the recent-apps view.
 * Debug builds keep screenshots on so every screen can be checked from the computer.
 */
object ScreenGuard {
    fun hideFromRecents(activity: Activity) {
        if (!BuildConfig.ALLOW_SCREENSHOTS && Build.VERSION.SDK_INT >= 33) activity.setRecentsScreenshotEnabled(false)
    }

    fun secure(activity: Activity, on: Boolean) {
        if (BuildConfig.ALLOW_SCREENSHOTS) return
        if (on) activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else activity.window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }
}
