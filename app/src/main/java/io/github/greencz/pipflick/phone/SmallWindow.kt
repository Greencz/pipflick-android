package io.github.greencz.pipflick.phone

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.pm.PackageManager
import android.os.Build
import android.util.Rational
import androidx.annotation.RequiresApi
import androidx.lifecycle.Lifecycle
import org.jellyfin.mobile.MainActivity
import timber.log.Timber

/**
 * The picture goes on in a small window when somebody leaves the app while the page plays it, which it does in a group. The
 * page then shows nothing but the picture. The player of the app has a small window of its own.
 */
class SmallWindow(private val activity: MainActivity) {
    enum class Mode { SMALL, FULL, CLOSED }

    private var shape: Rational? = null
    private var tellPage: ((Mode) -> Unit)? = null
    private var isSmall = false

    private val isPossible = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

    /** The page has a picture of this size, or none any more. */
    fun onPicture(width: Int, height: Int, tellPage: (Mode) -> Unit) {
        shape = getShape(width, height)
        this.tellPage = tellPage
        // Smoother than going there by hand, and also when somebody swipes up
        if (isPossible && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            activity.setPictureInPictureParams(getParams().setAutoEnterEnabled(shape != null).build())
        }
    }

    fun onUserLeaveHint() {
        if (shape == null || !isPossible || Build.VERSION.SDK_INT !in Build.VERSION_CODES.O until Build.VERSION_CODES.S) return
        enter(activity)
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun enter(activity: Activity) {
        try {
            activity.enterPictureInPictureMode(getParams().build())
        } catch (e: IllegalStateException) {
            Timber.w(e, "Android has no small window now")
        }
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private fun getParams() = PictureInPictureParams.Builder().setAspectRatio(shape ?: DEFAULT)

    fun onModeChanged(isSmall: Boolean) {
        if (isSmall == this.isSmall || (isSmall && shape == null)) return
        this.isSmall = isSmall
        val mode = when {
            isSmall -> Mode.SMALL
            // Android stops the app first when somebody closes the window, and starts it first when they come back
            activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) -> Mode.FULL
            else -> Mode.CLOSED
        }
        tellPage?.invoke(mode)
    }

    companion object {
        private val DEFAULT = Rational(16, 9)

        /** What Android takes, https://developer.android.com/reference/android/app/PictureInPictureParams.Builder#setAspectRatio(android.util.Rational) */
        private val WIDEST = Rational(239, 100)
        private val HIGHEST = Rational(100, 239)

        fun getShape(width: Int, height: Int): Rational? {
            if (width <= 0 || height <= 0) return null
            val shape = Rational(width, height)
            return when {
                shape > WIDEST -> WIDEST
                shape < HIGHEST -> HIGHEST
                else -> shape
            }
        }
    }
}
