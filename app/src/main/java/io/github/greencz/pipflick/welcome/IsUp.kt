package io.github.greencz.pipflick.welcome

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Whether the PipFlick at [server] is ready. While it starts it answers other questions already, but not this one. */
suspend fun OkHttpClient.isUp(server: String): Boolean = withContext(Dispatchers.IO) {
    val url = server.toHttpUrlOrNull()?.newBuilder()?.addPathSegment("health")?.build() ?: return@withContext false
    try {
        newCall(Request.Builder().url(url).build()).execute().use { it.isSuccessful && it.body?.string()?.trim() == "Healthy" }
    } catch (_: IOException) {
        false
    }
}
