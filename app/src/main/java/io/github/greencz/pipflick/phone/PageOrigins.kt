package io.github.greencz.pipflick.phone

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Where the page of a server comes from. Some servers send everybody from http on to https. */
fun getPageOrigins(server: String): Set<String> {
    val url = server.toHttpUrlOrNull() ?: return emptySet()
    val host = if (':' in url.host) "[${url.host}]" else url.host
    val port = if (url.port == HttpUrl.defaultPort(url.scheme)) "" else ":${url.port}"
    return setOf("${url.scheme}://$host$port", "https://$host")
}
