package io.github.greencz.pipflick.scan

import android.app.Activity

/** This build has no scanner. The camera app of the phone reads the same codes. */
object CodeScanner {
    const val IS_AVAILABLE = false

    @Suppress("UNUSED_PARAMETER")
    fun scan(activity: Activity, onFailure: () -> Unit, onText: (String) -> Unit) = onFailure()
}
