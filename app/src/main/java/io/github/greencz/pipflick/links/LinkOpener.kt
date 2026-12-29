package io.github.greencz.pipflick.links

import android.content.Intent
import android.net.Uri
import androidx.appcompat.app.AlertDialog
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withStarted
import io.github.greencz.pipflick.home.StartedStore
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.ServerCalls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.mobile.events.ActivityEvent
import org.jellyfin.mobile.events.ActivityEventHandler
import org.jellyfin.mobile.player.interaction.PlayOptions
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.concurrent.TimeUnit

/** Opens what the app was asked to open from outside. */
class LinkOpener(
    private val apiClientController: ApiClientController,
    private val requests: OpenRequests,
    private val events: ActivityEventHandler,
    private val poster: NoticePoster,
    private val calls: ServerCalls,
    private val started: StartedStore,
    httpClient: OkHttpClient,
) {
    private val httpClient = httpClient.newBuilder().callTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS).build()

    fun open(activity: MainActivity, intent: Intent?) {
        intent ?: return
        val item = intent.getStringExtra(EXTRA_PLAY)?.toUUIDOrNull()
        val route = intent.getStringExtra(EXTRA_ROUTE)
        val link = if (intent.action == Intent.ACTION_VIEW) PipLink.parse(intent.dataString) else null
        val shared = if (intent.action == Intent.ACTION_SEND) intent.getStringExtra(Intent.EXTRA_TEXT) else null
        when {
            item != null -> {
                // A button does not take its notification away by itself
                intent.getStringExtra(NoticePoster.EXTRA_TAG)?.let(poster::cancel)
                val notice = intent.getLongExtra(NoticePoster.EXTRA_NOTICE, 0)
                if (notice > 0) activity.lifecycleScope.launch { calls.markRead(notice) }
                activity.lifecycleScope.launch {
                    val options = PlayOptions(listOf(item), null, 0, started.findPlace(item), null, null, false)
                    // They may have left the app meanwhile
                    activity.withStarted { events.emit(ActivityEvent.LaunchNativePlayer(options)) }
                }
            }
            route != null -> {
                intent.getStringExtra(NoticePoster.EXTRA_TAG)?.let(poster::cancel)
                show(activity, route)
            }
            shared != null -> openShared(activity, shared)
            intent.getBooleanExtra(EXTRA_DOWNLOADS, false) -> events.emit(ActivityEvent.OpenDownloads)
            link != null -> activity.lifecycleScope.launch { open(activity, link) }
        }
    }

    /** A link to this app opens. Any other text is something to watch together. */
    private fun openShared(activity: MainActivity, text: String) {
        val link = PipLink.parse(text)
        if (link != null) {
            activity.lifecycleScope.launch { open(activity, link) }
        } else {
            show(activity, "/together?share=${Uri.encode(text.take(MAX_SHARED))}")
        }
    }

    private fun show(activity: MainActivity, route: String?) {
        // The page is below the player and the settings
        with(activity.supportFragmentManager) {
            if (!isStateSaved) popBackStack(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        requests.open(route)
    }

    private suspend fun open(activity: MainActivity, link: PipLink) {
        val current = apiClientController.loadSavedServer()?.hostname
        when {
            current == null -> {
                requests.suggest(link.server)
                requests.open(link.route)
            }
            isSameAddress(current, link.server) || isSameServer(current, link.server) -> show(activity, link.route)
            else -> askToSwitch(activity, current, link)
        }
    }

    /** At home a server often has another address than away from it. */
    private suspend fun isSameServer(one: String, other: String): Boolean = coroutineScope {
        val first = async { getId(one) }
        val second = getId(other)
        second != null && first.await() == second
    }

    private suspend fun getId(server: String): String? = withContext(Dispatchers.IO) {
        try {
            httpClient.newCall(Request.Builder().url("$server/System/Info/Public").build()).execute().use { response ->
                if (!response.isSuccessful) return@withContext null
                Json.parseToJsonElement(response.body?.string().orEmpty()).jsonObject["Id"]?.jsonPrimitive?.contentOrNull
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun askToSwitch(activity: MainActivity, current: String, link: PipLink) {
        AlertDialog.Builder(activity)
            .setTitle(R.string.link_other_server_title)
            .setMessage(activity.getString(R.string.link_other_server_message, getHost(link.server), getHost(current)))
            .setNegativeButton(R.string.link_other_server_stay, null)
            .setPositiveButton(R.string.link_other_server_switch) { _, _ ->
                requests.suggest(link.server)
                requests.open(link.route)
                activity.mainViewModel.resetServer()
            }
            .show()
    }

    private fun getHost(server: String) = server.toHttpUrl().host

    companion object {
        /** A page of PipFlick to open, like `/notifications?open=7`. */
        const val EXTRA_ROUTE = "io.github.greencz.pipflick.ROUTE"

        /** A film or an episode to play. */
        const val EXTRA_PLAY = "io.github.greencz.pipflick.PLAY"

        /** The films that are on this phone. */
        const val EXTRA_DOWNLOADS = "io.github.greencz.pipflick.DOWNLOADS"

        private const val MAX_SHARED = 4000
        private const val TIMEOUT_SECONDS = 6L
    }
}
