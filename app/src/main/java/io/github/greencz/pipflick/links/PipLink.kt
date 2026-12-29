package io.github.greencz.pipflick.links

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.net.URLDecoder

/**
 * A link to a place in PipFlick: the address of the server, and the page there.
 *
 * It comes as the address itself (`https://films.example/web/#/invitation?code=…`), or wrapped for this app
 * (`pipflick://open?link=…`), which works for every server.
 */
data class PipLink(val server: String, val route: String?) {
    companion object {
        const val SCHEME = "pipflick"
        private const val WRAPPED = "$SCHEME://open?"
        private const val WEB_FOLDER = "web"
        private const val MAX_LENGTH = 4096

        fun parse(text: String?): PipLink? {
            val trimmed = text?.trim().orEmpty()
            if (trimmed.isEmpty() || trimmed.length > MAX_LENGTH) return null
            if (!trimmed.startsWith(WRAPPED, ignoreCase = true)) return fromAddress(trimmed.toHttpUrlOrNull())

            val link = trimmed.substring(WRAPPED.length).substringBefore('#').split('&')
                .firstOrNull { it.startsWith("link=") }?.removePrefix("link=") ?: return null
            return try {
                fromAddress(URLDecoder.decode(link, "UTF-8").toHttpUrlOrNull())
            } catch (_: IllegalArgumentException) {
                null
            }
        }

        private fun fromAddress(url: HttpUrl?): PipLink? {
            // Nobody signs in through an address, and one with a name in it only looks like another
            if (url == null || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            val folders = url.pathSegments.takeWhile { it != WEB_FOLDER }.filter(String::isNotEmpty)
            val server = url.newBuilder().encodedPath("/").query(null).fragment(null)
                .apply { folders.forEach(::addPathSegment) }.build().toString().trimEnd('/')
            return PipLink(server, url.encodedFragment?.takeIf { it.startsWith("/") && it.length > 1 })
        }
    }
}

/** Whether two addresses are the same server, however they were typed. */
fun isSameAddress(one: String, other: String): Boolean {
    val first = one.toHttpUrlOrNull() ?: return false
    val second = other.toHttpUrlOrNull() ?: return false
    return first.host == second.host && first.port == second.port && first.scheme == second.scheme &&
        first.encodedPath.trimEnd('/') == second.encodedPath.trimEnd('/')
}
