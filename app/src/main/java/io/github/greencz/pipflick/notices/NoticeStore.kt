package io.github.greencz.pipflick.notices

import android.content.Context
import androidx.core.content.edit
import kotlinx.serialization.json.Json
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey

/** The keys of this phone, and the words notifications are written with. */
class NoticeStore(context: Context) {
    private val kept = context.getSharedPreferences("pipflick_notices", Context.MODE_PRIVATE)

    /** What a server encrypts its messages with, and what only this phone can open them with. */
    class Keys(val privateKey: ByteArray, val publicPoint: ByteArray, val secret: ByteArray)

    /** The key of the server that may send to this phone. */
    var serverKey: String?
        get() = kept.getString(SERVER_KEY, null)
        set(value) = kept.edit(commit = true) { putString(SERVER_KEY, value) }

    /** What Google knows the address by. */
    var name: String?
        get() = kept.getString(NAME, null)
        set(value) = kept.edit(commit = true) { putString(NAME, value) }

    var endpoint: String?
        get() = kept.getString(ENDPOINT, null)
        set(value) = kept.edit(commit = true) { putString(ENDPOINT, value) }

    /** The page translates them, in the language of whoever signed in. */
    var texts: Map<String, String>
        get() = kept.getString(TEXTS, null)?.let { Json.decodeFromString<Map<String, String>>(it) }.orEmpty()
        set(value) = kept.edit { putString(TEXTS, Json.encodeToString(value)) }

    fun getKeys(): Keys? {
        val privateKey = kept.getString(PRIVATE_KEY, null) ?: return null
        val publicPoint = kept.getString(PUBLIC_POINT, null) ?: return null
        val secret = kept.getString(SECRET, null) ?: return null
        return Keys(WebPush.toBytes(privateKey), WebPush.toBytes(publicPoint), WebPush.toBytes(secret))
    }

    fun getOrMakeKeys(): Keys = getKeys() ?: run {
        val pair = WebPush.makeKeys()
        val made = Keys(
            privateKey = pair.private.encoded,
            publicPoint = WebPush.toPoint(pair.public as ECPublicKey),
            secret = ByteArray(SECRET_SIZE).also { SecureRandom().nextBytes(it) },
        )
        kept.edit(commit = true) {
            putString(PRIVATE_KEY, WebPush.toText(made.privateKey))
            putString(PUBLIC_POINT, WebPush.toText(made.publicPoint))
            putString(SECRET, WebPush.toText(made.secret))
        }
        made
    }

    /** Whatever still arrives after this cannot be read. */
    fun forget() = kept.edit(commit = true) {
        listOf(PRIVATE_KEY, PUBLIC_POINT, SECRET, SERVER_KEY, NAME, ENDPOINT).forEach { remove(it) }
    }

    private companion object {
        const val SERVER_KEY = "server_key"
        const val NAME = "name"
        const val ENDPOINT = "endpoint"
        const val TEXTS = "texts"
        const val PRIVATE_KEY = "private"
        const val PUBLIC_POINT = "public"
        const val SECRET = "secret"
        const val SECRET_SIZE = 16
    }
}
