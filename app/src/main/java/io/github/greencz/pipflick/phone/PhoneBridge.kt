package io.github.greencz.pipflick.phone

import android.Manifest
import android.annotation.SuppressLint
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.webkit.WebView
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebMessageCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.NoticeStore
import io.github.greencz.pipflick.notices.PushRegistration
import io.github.greencz.pipflick.notices.WebPush
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.utils.requestPermission
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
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
                val answer = answer(request)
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

    private suspend fun answer(request: JsonObject): JsonElement {
        when (request["ask"]?.jsonPrimitive?.contentOrNull) {
            "push.state" -> return buildJsonObject {
                put("isAvailable", registration.isAvailable)
                put("isAllowed", poster.mayShow())
                put("endpoint", store.endpoint)
            }
            "push.allow" -> return buildJsonObject { put("isAllowed", allowNotifications()) }
            "push.on" -> return turnOn(requireNotNull(request["key"]).jsonPrimitive.content)
            "push.off" -> {
                registration.unregister()
                poster.cancelAll()
            }
            "push.texts" -> {
                store.texts = requireNotNull(request["texts"]).jsonObject.mapValues { it.value.jsonPrimitive.content }
                if (store.endpoint != null) poster.makeChannels()
            }
            "push.keep" -> poster.keepOnly(requireNotNull(request["tags"]).jsonArray.map { it.jsonPrimitive.content }.toSet())
            "push.settings" -> openNotificationSettings()
            else -> throw IllegalArgumentException("unknown")
        }
        return JsonNull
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
    }
}
