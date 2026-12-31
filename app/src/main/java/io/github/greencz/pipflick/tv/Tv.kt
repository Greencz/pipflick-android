package io.github.greencz.pipflick.tv

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import androidx.core.content.getSystemService

private const val FIRE_TV = "amazon.hardware.fire_tv"

/** Whether this is a TV, or a box or a stick on one. There is a remote control then and nobody touches the screen. */
val Context.isTv: Boolean
    get() = getSystemService<UiModeManager>()?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION ||
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
        packageManager.hasSystemFeature(FIRE_TV)
