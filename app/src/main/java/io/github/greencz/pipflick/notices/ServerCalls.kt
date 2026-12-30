package io.github.greencz.pipflick.notices

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.jellyfin.mobile.app.ApiClientController
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import timber.log.Timber
import java.io.IOException
import java.util.TimeZone

/** What a button of a notification does, without opening the app. Each says whether it worked. */
class ServerCalls(
    private val apiClientController: ApiClientController,
    private val apiClient: ApiClient,
    private val httpClient: OkHttpClient,
) {
    suspend fun sendMessage(groupId: String, text: String) =
        post("/WatchTogether/Groups/$groupId/Messages", buildJsonObject { put("Text", text) })

    suspend fun answerPlan(groupId: String, isComing: Boolean) =
        post("/WatchTogether/Groups/$groupId/Plan/Answer", buildJsonObject { put("IsComing", isComing) })

    suspend fun markRead(noticeId: Long) =
        post("/Notifications/Read", buildJsonObject { putJsonArray("Ids") { add(noticeId) } })

    /** Tells the server where it reaches this phone now. Only while the phone is still in its list. */
    suspend fun registerPhone(endpoint: String, keys: NoticeStore.Keys) = post(
        "/Notifications/Devices",
        buildJsonObject {
            put("Endpoint", endpoint)
            put("PublicKey", WebPush.toText(keys.publicPoint))
            put("Secret", WebPush.toText(keys.secret))
            put("TimeZone", TimeZone.getDefault().id)
            put("OnlyIfKnown", true)
        },
    )

    /** Null when it did not work. */
    suspend fun read(path: String): String? = readBytes(path)?.decodeToString()

    suspend fun readBytes(path: String): ByteArray? = call(path) { get() }

    /** The upper part of a poster as a square, which is what a notification has room for. */
    suspend fun loadPoster(item: String): Bitmap? {
        val bytes = readBytes("/Items/$item/Images/Primary?fillWidth=$POSTER_SIZE&quality=85") ?: return null
        val whole = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val size = minOf(whole.width, whole.height)
        return Bitmap.createBitmap(whole, (whole.width - size) / 2, (whole.height - size) / UPPER_PART, size, size)
    }

    private suspend fun post(path: String, body: JsonObject): Boolean =
        call(path) { post(body.toString().toRequestBody("application/json".toMediaType())) } != null

    private suspend fun call(path: String, change: Request.Builder.() -> Request.Builder): ByteArray? = withContext(Dispatchers.IO) {
        try {
            val server = apiClientController.loadSavedServerUser()?.server?.hostname ?: return@withContext null
            val authorization = AuthorizationHeaderBuilder.buildHeader(
                clientName = apiClient.clientInfo.name,
                clientVersion = apiClient.clientInfo.version,
                deviceId = apiClient.deviceInfo.id,
                deviceName = apiClient.deviceInfo.name,
                accessToken = apiClient.accessToken,
            )
            val request = Request.Builder()
                .url(server.trimEnd('/') + path)
                .header("Authorization", authorization)
                .change()
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) Timber.w("The server answered %d", response.code)
                if (response.isSuccessful) response.body?.bytes() ?: ByteArray(0) else null
            }
        } catch (e: IOException) {
            Timber.w(e, "The server did not answer")
            null
        }
    }

    private companion object {
        const val POSTER_SIZE = 256

        /** Faces are higher up than the middle. */
        const val UPPER_PART = 4
    }
}
