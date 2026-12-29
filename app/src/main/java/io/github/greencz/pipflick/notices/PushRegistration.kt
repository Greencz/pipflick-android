package io.github.greencz.pipflick.notices

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.RemoteException
import androidx.core.os.bundleOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import timber.log.Timber
import java.io.IOException

/**
 * Gets this phone an address that a server can send messages to.
 *
 * Google Play services carry messages for any app that asks with the key of a server, the way a browser does. So every
 * PipFlick server can reach the app with its own key, and nobody needs an account with Google for it.
 */
class PushRegistration(private val context: Context, private val store: NoticeStore) {
    private val lock = Mutex()

    val isAvailable: Boolean
        get() = try {
            context.packageManager.getApplicationInfo(PLAY_SERVICES, 0).enabled
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }

    /** The address for the server with this key. */
    @Throws(IOException::class)
    suspend fun register(serverKey: String): String = lock.withLock {
        store.getOrMakeKeys()
        val token = ask(serverKey, isEnd = false).getString("registration_id")
            ?: throw IOException("Google Play services gave no address")
        val endpoint = ADDRESS + token.removePrefix(TOKEN_PREFIX)
        store.serverKey = serverKey
        store.endpoint = endpoint
        endpoint
    }

    /** After this nothing arrives any more, also when the server does not know yet. */
    suspend fun unregister() = lock.withLock {
        val serverKey = store.serverKey
        store.forget()
        if (serverKey != null) {
            try {
                ask(serverKey, isEnd = true)
            } catch (e: IOException) {
                Timber.w(e, "The address stays, but its messages cannot be read any more")
            }
        }
    }

    private suspend fun ask(serverKey: String, isEnd: Boolean): Bundle {
        val question = bundleOf(
            "scope" to "GCM",
            "sender" to serverKey,
            "subscription" to serverKey,
            "X-subscription" to serverKey,
            "subtype" to SUBTYPE,
            "X-subtype" to SUBTYPE,
            "kid" to KEY_ID,
        )
        if (isEnd) question.putString("delete", "1")

        val answer = CompletableDeferred<Bundle>()
        val connection = Connection(question, answer)
        try {
            val isBound = context.bindService(Intent(REGISTER).setPackage(PLAY_SERVICES), connection, Context.BIND_AUTO_CREATE)
            if (!isBound) throw IOException("Google Play services do not answer")
            val result = withTimeout(TIMEOUT) { answer.await() }
            result.getString("error")?.let { throw IOException("Google Play services: $it") }
            return result
        } catch (e: SecurityException) {
            throw IOException("Google Play services refused", e)
        } catch (e: TimeoutCancellationException) {
            throw IOException("Google Play services do not answer", e)
        } finally {
            // Also when it was refused, a connection has to be let go
            runCatching { context.unbindService(connection) }
        }
    }

    private inner class Connection(
        private val question: Bundle,
        private val answer: CompletableDeferred<Bundle>,
    ) : ServiceConnection {
        private val replies = Messenger(
            Handler(Looper.getMainLooper()) { message ->
                answer.complete(message.data.getBundle("data") ?: Bundle.EMPTY)
                true
            },
        )

        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            val message = Message.obtain().apply {
                what = 1
                arg1 = 1
                replyTo = replies
                data = bundleOf("oneWay" to false, "pkg" to context.packageName, "data" to question)
            }
            try {
                Messenger(binder).send(message)
            } catch (e: RemoteException) {
                answer.completeExceptionally(IOException(e))
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            answer.completeExceptionally(IOException("Google Play services stopped"))
        }
    }

    private companion object {
        const val PLAY_SERVICES = "com.google.android.gms"
        const val REGISTER = "com.google.android.c2dm.intent.REGISTER"
        const val ADDRESS = "https://fcm.googleapis.com/fcm/send/"
        const val SUBTYPE = "wp:pipflick"
        const val KEY_ID = "0:pipflick"

        // The token comes back behind the name it was asked with
        const val TOKEN_PREFIX = "$KEY_ID:"
        const val TIMEOUT = 20_000L
    }
}
