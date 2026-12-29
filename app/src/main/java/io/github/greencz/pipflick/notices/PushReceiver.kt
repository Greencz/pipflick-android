package io.github.greencz.pipflick.notices

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.security.GeneralSecurityException

/** Takes the messages. Only Google Play services may call it, see the manifest. */
class PushReceiver : BroadcastReceiver(), KoinComponent {
    private val store: NoticeStore by inject()
    private val poster: NoticePoster by inject()

    override fun onReceive(context: Context, intent: Intent) {
        // Otherwise Play services take it for a message that nobody got
        if (isOrderedBroadcast) resultCode = Activity.RESULT_OK
        val message = intent.getByteArrayExtra("rawData") ?: return
        val keys = store.getKeys() ?: return
        try {
            poster.take(PushPayload.parse(WebPush.open(message, keys.privateKey, keys.publicPoint, keys.secret)))
        } catch (e: GeneralSecurityException) {
            Timber.w(e, "A message that this phone cannot open")
        } catch (e: IllegalArgumentException) {
            Timber.w(e, "A message that this app does not understand")
        }
    }
}
