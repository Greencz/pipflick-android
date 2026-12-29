package io.github.greencz.pipflick.notices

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

    private suspend fun post(path: String, body: JsonObject): Boolean = withContext(Dispatchers.IO) {
        try {
            val server = apiClientController.loadSavedServerUser()?.server?.hostname ?: return@withContext false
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
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) Timber.w("The server answered %d", response.code)
                response.isSuccessful
            }
        } catch (e: IOException) {
            Timber.w(e, "The server did not answer")
            false
        }
    }
}
