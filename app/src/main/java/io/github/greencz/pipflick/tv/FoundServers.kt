package io.github.greencz.pipflick.tv

import android.content.Context
import android.provider.Settings
import io.github.greencz.pipflick.welcome.SEARCH_TIME
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.asFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.setup.ConnectionHelper

/** A PipFlick that answered on the network of this TV. */
data class FoundServer(val name: String, val address: String)

/** Everybody on the network hears the question. For tests on a network where that is not wanted, a debug build takes the answers from a setting. */
private const val TEST_SETTING = "pipflick_found"

fun ConnectionHelper.findNearby(context: Context): Flow<FoundServer> {
    val given = if (BuildConfig.DEBUG) Settings.Global.getString(context.contentResolver, TEST_SETTING) else null
    if (given != null) {
        return given.split(';').filter { '|' in it }.map { FoundServer(it.substringBefore('|'), it.substringAfter('|')) }.asFlow()
    }
    return flow {
        withTimeoutOrNull(SEARCH_TIME) {
            discoverServersAsFlow().map { FoundServer(it.name, it.address) }.collect { emit(it) }
        }
    }
}
