package com.youssef.yawmiyat

import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat

/** Full-screen lock: face/fingerprint or the device PIN, per the report's
 *  privacy screen. Nothing else of the app is reachable until it passes. */
class LockActivity : BaseActivity() {

    private var prompting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(MaxWidthFrame.wrap(this, layoutInflater.inflate(R.layout.activity_lock, null), R.dimen.editor_max_w))
        findViewById<Button>(R.id.btnUnlock).setOnClickListener { prompt() }
    }

    override fun onResume() {
        super.onResume()
        if (!prompting) prompt()
    }

    private fun prompt() {
        val bm = BiometricManager.from(this)
        val secure = (getSystemService(KEYGUARD_SERVICE) as? android.app.KeyguardManager)?.isDeviceSecure == true
        if (bm.canAuthenticate() != BiometricManager.BIOMETRIC_SUCCESS && !secure) {
            // no biometric and no device credential: the lock cannot be
            // enforced on this device; settings refuses to enable it, so this
            // is only a defensive path (device lock removed while app locked)
            finish()
            return
        }
        prompting = true
        val p = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    prompting = false
                    LockManager.justUnlocked()
                    finish()
                }

                override fun onAuthenticationError(code: Int, msg: CharSequence) {
                    prompting = false
                    if (code == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL) {
                        Toast.makeText(this@LockActivity, R.string.lock_unavailable, Toast.LENGTH_LONG).show()
                    }
                    // user cancel / failure: stay on the lock screen, the
                    // unlock button starts another attempt
                }
            })
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_title))
            .setSubtitle(getString(R.string.lock_sub))
        @Suppress("DEPRECATION")
        builder.setDeviceCredentialAllowed(true)
        @Suppress("DEPRECATION")
        p.authenticate(builder.build())
    }

    @Deprecated("Back on the lock screen leaves the app instead of bypassing the lock")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }
}
