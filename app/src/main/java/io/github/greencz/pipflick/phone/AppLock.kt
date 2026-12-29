package io.github.greencz.pipflick.phone

import android.app.Activity
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.fragment.app.FragmentActivity
import org.jellyfin.mobile.R

/** Asks for the finger, the face or the PIN of the phone before it shows PipFlick, for whoever turned that on. */
class AppLock(context: Context) {
    private val kept = context.getSharedPreferences("pipflick_lock", Context.MODE_PRIVATE)
    private var leftAt: Long? = null
    private var isOpen = false
    private var isAsking = false
    private var cover: ViewGroup? = null

    var isOn: Boolean
        get() = kept.getBoolean(IS_ON, false)
        private set(value) = kept.edit(commit = true) { putBoolean(IS_ON, value) }

    /** Only with a finger, a face or a PIN on the phone. */
    fun isPossible(context: Context) =
        BiometricManager.from(context).canAuthenticate(ALLOWED) == BiometricManager.BIOMETRIC_SUCCESS

    /** Whoever turns it on or off has to be able to open it. */
    fun change(activity: FragmentActivity, isOn: Boolean, onDone: (Boolean) -> Unit) = ask(activity) { isRight ->
        if (isRight) {
            this.isOn = isOn
            isOpen = true
            hideInOverview(activity)
        }
        onDone(isRight)
    }

    fun onStart(activity: FragmentActivity) {
        hideInOverview(activity)
        val away = leftAt?.let { SystemClock.elapsedRealtime() - it }
        if (away != null && away > MAY_BE_AWAY) isOpen = false
        leftAt = null
        // Without a PIN on the phone any more, nobody could ever get in
        if (!isOn || isOpen || !isPossible(activity)) {
            uncover()
            return
        }
        cover(activity)
        open(activity)
    }

    fun onStop() {
        if (isOpen) leftAt = SystemClock.elapsedRealtime()
    }

    /** The cover belongs to a screen that is gone. */
    fun onDestroy() {
        cover = null
        isAsking = false
    }

    private fun open(activity: FragmentActivity) = ask(activity) { isRight ->
        if (isRight) {
            isOpen = true
            uncover()
        }
    }

    private fun ask(activity: FragmentActivity, onAnswer: (Boolean) -> Unit) {
        if (isAsking) return
        isAsking = true
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = end(true)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = end(false)

            private fun end(isRight: Boolean) {
                isAsking = false
                onAnswer(isRight)
            }
        }
        val question = BiometricPrompt.PromptInfo.Builder()
            .setTitle(activity.getString(R.string.lock_title))
            .setAllowedAuthenticators(ALLOWED)
            .setConfirmationRequired(false)
            .build()
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(question)
    }

    /** The list of open apps would show what is behind the lock. */
    private fun hideInOverview(activity: Activity) = with(activity.window) {
        when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> activity.setRecentsScreenshotEnabled(!isOn)
            // Before Android 13, only together with every other picture of the screen
            isOn -> addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            else -> clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun cover(activity: FragmentActivity) {
        if (cover != null) return
        val density = activity.resources.displayMetrics.density
        fun dp(size: Int) = (size * density).toInt()
        val inside = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            addView(ImageView(activity).apply { setImageResource(R.drawable.pipflick_robin) }, dp(PICTURE), dp(PICTURE))
            addView(
                TextView(activity).apply {
                    setText(R.string.lock_text)
                    setTextColor(ContextCompat.getColor(activity, android.R.color.white))
                    textSize = TEXT_SIZE
                    gravity = Gravity.CENTER
                    setPadding(dp(GAP), dp(GAP), dp(GAP), dp(GAP))
                },
            )
            addView(
                Button(activity).apply {
                    setText(R.string.lock_open)
                    minHeight = dp(BUTTON)
                    setOnClickListener { open(activity) }
                },
            )
        }
        cover = FrameLayout(activity).apply {
            setBackgroundResource(R.color.theme_background)
            // Nothing below may be touched or read out
            isClickable = true
            isFocusable = true
            addView(inside, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        activity.findViewById<ViewGroup>(android.R.id.content).apply {
            for (i in 0 until childCount) getChildAt(i).visibility = ViewGroup.INVISIBLE
            addView(cover)
        }
    }

    private fun uncover() {
        val cover = cover ?: return
        this.cover = null
        (cover.parent as? ViewGroup)?.apply {
            removeView(cover)
            for (i in 0 until childCount) getChildAt(i).visibility = ViewGroup.VISIBLE
        }
    }

    private companion object {
        const val IS_ON = "is_on"
        const val ALLOWED = BIOMETRIC_WEAK or DEVICE_CREDENTIAL

        /** Long enough to answer somebody in another app. */
        const val MAY_BE_AWAY = 60_000L
        const val PICTURE = 112
        const val GAP = 20
        const val BUTTON = 48
        const val TEXT_SIZE = 18f
    }
}
