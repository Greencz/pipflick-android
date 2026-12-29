package io.github.greencz.pipflick.notices

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import org.jellyfin.mobile.R
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** The buttons that answer from the notification itself. */
class NoticeActions : BroadcastReceiver(), KoinComponent {
    private val poster: NoticePoster by inject()
    private val calls: ServerCalls by inject()

    override fun onReceive(context: Context, intent: Intent) {
        val payload = intent.getStringExtra(EXTRA_NOTICE)?.let(PushPayload::parse) ?: return
        val notice = payload.notice ?: return
        val groupId = notice.details.targetId ?: return
        val typed = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(INPUT)?.toString()?.trim().orEmpty()
        val what = intent.getStringExtra(EXTRA_WHAT)
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val isDone = withTimeoutOrNull(TIMEOUT) {
                    when (what) {
                        REPLY -> typed.isNotEmpty() && calls.sendMessage(groupId, typed)
                        COME -> calls.answerPlan(groupId, isComing = true)
                        STAY -> calls.answerPlan(groupId, isComing = false)
                        else -> false
                    }
                } ?: false
                if (isDone) {
                    poster.cancel(payload.tag)
                    withTimeoutOrNull(READ_TIMEOUT) { calls.markRead(notice.id) }
                } else {
                    // Nobody should think that it was sent
                    val failure = if (what == REPLY) R.string.notice_not_sent else R.string.notice_not_answered
                    poster.show(payload, context.getString(failure, typed))
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val EXTRA_WHAT = "what"
        const val EXTRA_NOTICE = "notice"
        const val INPUT = "text"
        const val REPLY = "reply"
        const val COME = "come"
        const val STAY = "stay"

        // Android gives a receiver ten seconds
        private const val TIMEOUT = 7_000L
        private const val READ_TIMEOUT = 2_000L

        fun pack(payload: PushPayload): String = Json.encodeToString(payload)
    }
}
