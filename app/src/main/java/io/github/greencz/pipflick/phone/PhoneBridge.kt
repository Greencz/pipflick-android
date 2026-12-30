package io.github.greencz.pipflick.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.WebView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.greencz.pipflick.home.ContinueWidget
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.NoticeStore
import io.github.greencz.pipflick.notices.PushRegistration
import io.github.greencz.pipflick.notices.WebPush
import io.github.greencz.pipflick.offline.DownloadProgress
import io.github.greencz.pipflick.offline.PlayDownload
import io.github.greencz.pipflick.subtitles.SubtitleLookStore
import io.github.greencz.pipflick.update.AppUpdate
import io.github.greencz.pipflick.update.OfferedApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.add
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jellyfin.mobile.BuildConfig
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.app.AppPreferences
import org.jellyfin.mobile.data.dao.DownloadDao
import org.jellyfin.mobile.downloads.DownloadStatus
import org.jellyfin.mobile.utils.requestPermission
import org.jellyfin.sdk.model.serializer.toUUID
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.util.Locale
import kotlin.coroutines.resume

/**
 * What PipFlick's page may ask of the phone, as `window.PipFlickPhone`.
 *
 * The page posts `{ id, ask, … }` and gets `{ id, answer }` or `{ id, error }`. Only the server's own page can do so. The
 * videos of other sites that are shown inside it cannot.
 */
class PhoneBridge(private val activity: MainActivity, private val scope: CoroutineScope) : KoinComponent {
    private val store: NoticeStore by inject()
    private val poster: NoticePoster by inject()
    private val registration: PushRegistration by inject()
    private val update: AppUpdate by inject()
    private val lock: AppLock by inject()
    private val looks: SubtitleLookStore by inject()
    private val downloads: DownloadDao by inject()
    private val progress: DownloadProgress by inject()
    private val preferences: AppPreferences by inject()
    private val playDownload: PlayDownload by inject()

    @SuppressLint("RequiresFeature")
    fun attach(webView: WebView, server: String) {
        if (!WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) return
        WebViewCompat.addWebMessageListener(webView, NAME, getOrigins(server)) { _, message, _, isMainFrame, reply ->
            if (isMainFrame) onMessage(message, reply)
        }
    }

    /** Some servers send everybody from http on to https. */
    private fun getOrigins(server: String): Set<String> {
        val url = server.toHttpUrlOrNull() ?: return emptySet()
        val host = if (':' in url.host) "[${url.host}]" else url.host
        val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
        return setOf("${url.scheme}://$host$port", "https://$host")
    }

    @SuppressLint("RequiresFeature")
    private fun onMessage(message: WebMessageCompat, reply: JavaScriptReplyProxy) {
        val request = try {
            Json.parseToJsonElement(message.data ?: return).jsonObject
        } catch (_: IllegalArgumentException) {
            return
        }
        val id = request["id"] ?: return
        scope.launch {
            val answer = try {
                val answer = answer(request, reply)
                buildJsonObject {
                    put("id", id)
                    put("answer", answer)
                }
            } catch (e: Exception) {
                Timber.w(e, "The page asked for something that did not work")
                buildJsonObject {
                    put("id", id)
                    put("error", e.message ?: "failed")
                }
            }
            reply.postMessage(answer.toString())
        }
    }

    private suspend fun answer(request: JsonObject, reply: JavaScriptReplyProxy): JsonElement {
        when (request["ask"]?.jsonPrimitive?.contentOrNull) {
            "appState" -> return getAppState()
            "appUpdate" -> return buildJsonObject { put("isAllowed", startUpdate()) }
            "appLock" -> return buildJsonObject { put("isOn", changeLock(requireNotNull(request["isOn"]?.jsonPrimitive?.booleanOrNull))) }
            "downloadState" -> return getDownloadState(requireNotNull(request["itemId"]).jsonPrimitive.content)
            "downloads" -> return getDownloads(requireNotNull(request["itemIds"]).jsonArray.map { it.jsonPrimitive.content })
            "nextEpisodes" -> preferences.nextEpisodes = requireNotNull(request["count"]).jsonPrimitive.int
            "playDownload" -> return buildJsonObject {
                put("isPlaying", playDownload.play(requireNotNull(request["itemId"]).jsonPrimitive.content.toUUID()))
            }
            "addWidget" -> ContinueWidget.askToAdd(activity)
            "addToCalendar" -> addToCalendar(request)
            "pick" -> return pick(request)
            "picture" -> onPicture(request, reply)
            "subtitleLook" -> looks.keep(requireNotNull(request["look"]).jsonObject.toString())
            "chatMessage" -> onChatMessage(request)
            "pushState" -> return buildJsonObject {
                put("isAvailable", registration.isAvailable)
                put("isAllowed", poster.mayShow())
                put("endpoint", store.endpoint)
            }
            "pushAllow" -> return buildJsonObject { put("isAllowed", allowNotifications()) }
            "pushOn" -> return turnOn(requireNotNull(request["key"]).jsonPrimitive.content)
            "pushOff" -> {
                registration.unregister()
                poster.cancelAll()
            }
            "pushTexts" -> {
                store.texts = requireNotNull(request["texts"]).jsonObject.mapValues { it.value.jsonPrimitive.content }
                if (store.endpoint != null) poster.makeChannels()
            }
            "pushKeep" -> poster.keepOnly(requireNotNull(request["tags"]).jsonArray.map { it.jsonPrimitive.content }.toSet())
            "pushSettings" -> openNotificationSettings()
            else -> throw IllegalArgumentException("unknown")
        }
        return JsonNull
    }

    /** Where the page keeps its picture small, it hears so without asking. */
    @SuppressLint("RequiresFeature")
    private fun onPicture(request: JsonObject, reply: JavaScriptReplyProxy) {
        val width = request["width"]?.jsonPrimitive?.intOrNull ?: 0
        val height = request["height"]?.jsonPrimitive?.intOrNull ?: 0
        activity.fullPage.keepScreenOn(request["isPlaying"]?.jsonPrimitive?.booleanOrNull == true)
        activity.smallWindow.onPicture(width, height) { mode ->
            if (mode != SmallWindow.Mode.SMALL) poster.cancel(NoticePoster.WATCHING_TAG)
            reply.postMessage(buildJsonObject { put("window", mode.name.lowercase(Locale.ROOT)) }.toString())
        }
    }

    private suspend fun pick(request: JsonObject): JsonObject {
        fun get(name: String) = request[name]?.jsonPrimitive?.contentOrNull
        val value = get("value").orEmpty()
        val picked = when (get("kind")) {
            "date" -> PhonePickers.pickDay(activity, value, get("min"))
            "time" -> PhonePickers.pickTime(activity, value)
            else -> throw IllegalArgumentException("unknown")
        }
        return buildJsonObject { put("value", picked) }
    }

    private fun addToCalendar(request: JsonObject) {
        fun get(name: String) = requireNotNull(request[name]).jsonPrimitive
        PhoneCalendar.add(activity, get("title").content, get("start").long, get("end").long, get("text").content)
    }

    /** Only where somebody wants to hear of such things at all. */
    private fun onChatMessage(request: JsonObject) {
        fun get(name: String) = requireNotNull(request[name]).jsonPrimitive.content
        if (store.endpoint != null) poster.showMessage(get("groupId"), get("who"), get("text"))
    }

    private suspend fun getAppState(): JsonObject {
        val offered = update.find()
        val (step, percent) = update.state.value
        return buildJsonObject {
            put("version", BuildConfig.VERSION_NAME)
            put("step", step.name.lowercase(Locale.ROOT))
            put("percent", percent)
            put("canAddWidget", ContinueWidget.canAsk(activity))
            put("canAddToCalendar", true)
            put("canPick", true)
            if (offered == null) put("update", JsonNull) else putJsonObject("update") { putOffered(offered) }
            putJsonObject("lock") {
                put("isPossible", lock.isPossible(activity))
                put("isOn", lock.isOn)
            }
        }
    }

    private suspend fun getDownloadState(itemId: String): JsonObject {
        val download = withContext(Dispatchers.IO) { downloads.getDownloadByItemId(itemId.toUUID()) }
        val state = when (download?.status) {
            null, DownloadStatus.CANCELLED -> "none"
            DownloadStatus.QUEUED -> "queued"
            DownloadStatus.DOWNLOADING -> "downloading"
            DownloadStatus.DOWNLOADED -> "downloaded"
            DownloadStatus.ERROR -> "failed"
        }
        return buildJsonObject {
            put("state", state)
            progress.all.value[download?.id]?.let { put("percent", (it * PERCENT).toInt()) }
        }
    }

    /** Which of these are on the phone or on their way, and how much room is left. */
    private suspend fun getDownloads(itemIds: List<String>): JsonObject = withContext(Dispatchers.IO) {
        val byId = itemIds.associateBy { it.toUUID() }
        val taken = byId.keys.chunked(ASKED_AT_ONCE)
            .flatMap { downloads.getDownloadsByItemIds(it) }
            .filter { it.status != DownloadStatus.CANCELLED && it.status != DownloadStatus.ERROR }
        buildJsonObject {
            putJsonArray("taken") { taken.forEach { add(byId.getValue(it.itemId)) } }
            put("free", activity.getExternalFilesDir(null)?.usableSpace ?: 0L)
            put("next", preferences.nextEpisodes)
        }
    }

    private fun JsonObjectBuilder.putOffered(offered: OfferedApp) {
        put("version", offered.version)
        put("news", offered.getNews(Locale.getDefault().language))
    }

    /** Android throws an update away when it has to ask for this in the middle of it, so it comes first. */
    private suspend fun startUpdate(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !update.mayInstall()) {
            activity.startActivity(update.getPermissionScreen())
            // Until somebody comes back from there
            activity.lifecycle.currentStateFlow.first { !it.isAtLeast(Lifecycle.State.RESUMED) }
            activity.lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        }
        val isAllowed = update.mayInstall()
        // Not waited for, the page asks how far it is
        if (isAllowed) activity.lifecycleScope.launch { update.install() }
        return isAllowed
    }

    private suspend fun changeLock(isOn: Boolean): Boolean {
        if (isOn != lock.isOn) suspendCancellableCoroutine { continuation -> lock.change(activity, isOn) { continuation.resume(Unit) } }
        return lock.isOn
    }

    private suspend fun turnOn(serverKey: String): JsonObject {
        val endpoint = registration.register(serverKey)
        val keys = store.getOrMakeKeys()
        poster.makeChannels()
        return buildJsonObject {
            put("endpoint", endpoint)
            put("publicKey", WebPush.toText(keys.publicPoint))
            put("secret", WebPush.toText(keys.secret))
        }
    }

    private suspend fun allowNotifications(): Boolean {
        if (poster.mayShow() || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return poster.mayShow()
        val isGranted = suspendCancellableCoroutine { continuation ->
            activity.requestPermission(Manifest.permission.POST_NOTIFICATIONS) { result ->
                continuation.resume(result[Manifest.permission.POST_NOTIFICATIONS] == PackageManager.PERMISSION_GRANTED)
            }
        }
        return isGranted && poster.mayShow()
    }

    private fun openNotificationSettings() {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, activity.packageName)
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))
        }
        activity.startActivity(intent)
    }

    private companion object {
        const val NAME = "PipFlickPhone"
        const val PERCENT = 100

        /** A question to the database may only have so many parts */
        const val ASKED_AT_ONCE = 500
    }
}
