package io.github.greencz.pipflick.notices

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import androidx.core.os.bundleOf
import io.github.greencz.pipflick.links.LinkOpener
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R
import java.time.OffsetDateTime
import java.time.format.DateTimeParseException

/** Puts notifications on the screen of the phone, and takes them away again. */
class NoticePoster(private val context: Context, private val store: NoticeStore) {
    private val manager = NotificationManagerCompat.from(context)

    fun take(payload: PushPayload) {
        if (payload.notice == null) cancel(payload.tag) else show(payload)
    }

    /** The poster comes a moment later, unless somebody was faster and put the notification away. */
    fun addPoster(payload: PushPayload, poster: Bitmap) {
        if (manager.activeNotifications.any { it.id == ID && it.tag == payload.tag }) show(payload, poster = poster)
    }

    /** With a [failure], it says that instead. Only the first time makes a sound. */
    fun show(payload: PushPayload, failure: String? = null, poster: Bitmap? = null) {
        val notice = payload.notice ?: return
        if (!mayShow()) return
        val words = NoticeWords(store.texts)
        val (title, body) = words.getHeadline(notice)
        val text = failure ?: body
        val channel = makeChannel(notice.kind, words)
        val art = if (notice.kind in SHARED_KINDS) R.drawable.pipflick_robins else R.drawable.pipflick_robin
        // For a lock screen that hides what is private
        val hidden = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.pipflick_badge)
            .setContentTitle(words.getKind(notice.kind))
            .build()
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.pipflick_badge)
            .setLargeIcon(poster ?: BitmapFactory.decodeResource(context.resources, art))
            .setColor(ContextCompat.getColor(context, R.color.pipflick_purple))
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setCategory(if (notice.kind == "Chat") NotificationCompat.CATEGORY_MESSAGE else NotificationCompat.CATEGORY_SOCIAL)
            .setPriority(if (notice.kind in SHARED_KINDS) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(hidden)
            .setWhen(getTime(notice.date))
            .setShowWhen(true)
            .setAutoCancel(true)
            .setSilent(failure != null || poster != null)
            // The film is on, so only the first of several messages makes a sound
            .setOnlyAlertOnce(payload.tag == WATCHING_TAG)
            .setContentIntent(open(payload.tag, notice))
            .addExtras(bundleOf(EXTRA_IN_BELL to payload.isInBell))
        addButtons(builder, payload, notice)
        try {
            manager.notify(payload.tag, ID, builder.build())
        } catch (_: SecurityException) {
            // Turned off in the settings of Android a moment ago
        }
    }

    /** Somebody wrote to a group whose picture is in the small window. */
    fun showMessage(groupId: String, who: String, text: String) {
        val details = NoticeDetails(targetId = groupId, count = 1, text = text)
        show(PushPayload(WATCHING_TAG, Notice(kind = "Chat", event = "ChatMessage", who = who, details = details)))
    }

    /** Says that there is a newer version of the app. Whether it could. */
    fun showUpdate(version: String) = showUpdate(
        context.getString(R.string.update_title, version),
        context.getString(R.string.update_text),
        "/phone",
    )

    /** Android closes the app to install the newer one, so this is the way back. */
    fun showUpdated(version: String) = showUpdate(
        context.getString(R.string.updated_title, version),
        context.getString(R.string.updated_text),
        "/home",
    )

    private fun showUpdate(title: String, text: String, route: String): Boolean {
        if (!mayShow()) return false
        val id = "pipflick_AppUpdate"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val name = context.getString(R.string.update_channel)
            manager.createNotificationChannel(NotificationChannel(id, name, NotificationManager.IMPORTANCE_LOW))
        }
        val notification = NotificationCompat.Builder(context, id)
            .setSmallIcon(R.drawable.pipflick_badge)
            .setColor(ContextCompat.getColor(context, R.color.pipflick_purple))
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(start(UPDATE_TAG, "open") { putExtra(LinkOpener.EXTRA_ROUTE, route) })
            .build()
        return try {
            manager.notify(UPDATE_TAG, ID, notification)
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun cancel(tag: String) = manager.cancel(tag, ID)

    /** Takes away what was read on another device. */
    fun keepOnly(tags: Set<String>) {
        for (shown in manager.activeNotifications) {
            val tag = shown.tag ?: continue
            if (shown.id == ID && shown.notification.extras.getBoolean(EXTRA_IN_BELL) && tag !in tags) cancel(tag)
        }
    }

    fun cancelAll() {
        for (shown in manager.activeNotifications) if (shown.id == ID) manager.cancel(shown.tag, ID)
    }

    fun mayShow(): Boolean {
        val isGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return isGranted && manager.areNotificationsEnabled()
    }

    /** Android shows a switch for each of these. They get new names when the language changes. */
    fun makeChannels() {
        val words = NoticeWords(store.texts)
        KINDS.forEach { makeChannel(it, words) }
    }

    private fun makeChannel(kind: String, words: NoticeWords): String {
        val id = "pipflick_${kind.ifEmpty { "Other" }}"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val importance = if (kind in SHARED_KINDS) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            manager.createNotificationChannel(NotificationChannel(id, words.getKind(kind), importance))
        }
        return id
    }

    private fun addButtons(builder: NotificationCompat.Builder, payload: PushPayload, notice: Notice) {
        val target = notice.details.targetId ?: return
        fun add(label: Int, action: PendingIntent) = builder.addAction(0, context.getString(label), action)
        when (notice.event) {
            "GroupInvited", "GroupStarted" -> add(R.string.notice_join, open(payload.tag, notice, isJoining = true))
            "ChoiceStarted" -> add(R.string.notice_vote, open(payload.tag, notice))
            "ChatMessage" -> {
                val input = RemoteInput.Builder(NoticeActions.INPUT).setLabel(context.getString(R.string.notice_reply_hint)).build()
                val reply = NotificationCompat.Action.Builder(0, context.getString(R.string.notice_reply), act(NoticeActions.REPLY, payload))
                    .addRemoteInput(input)
                    .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
                    .setAuthenticationRequired(true)
                builder.addAction(reply.build())
            }
            "PlanMade", "PlanChanged" -> {
                add(R.string.notice_come, act(NoticeActions.COME, payload))
                add(R.string.notice_stay, act(NoticeActions.STAY, payload))
            }
            "NewEpisodes" -> if (notice.details.count <= 1) add(R.string.notice_play, play(payload.tag, notice, target))
        }
    }

    private fun open(tag: String, notice: Notice, isJoining: Boolean = false): PendingIntent = start(tag, if (isJoining) "join" else "open") {
        // The small window is that group already, and gets large
        if (tag == WATCHING_TAG) return@start
        // The page there leads on to the right place, marks it as read, and says so when the thing is gone
        val join = if (isJoining) "&join=1" else ""
        putExtra(LinkOpener.EXTRA_ROUTE, if (notice.id > 0) "/notifications?open=${notice.id}$join" else "/notificationsettings")
        putExtra(EXTRA_TAG, tag)
    }

    private fun play(tag: String, notice: Notice, item: String): PendingIntent = start(tag, "play") {
        putExtra(LinkOpener.EXTRA_PLAY, item)
        putExtra(EXTRA_TAG, tag)
        putExtra(EXTRA_NOTICE, notice.id)
    }

    private fun start(tag: String, what: String, change: Intent.() -> Unit): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).setAction("$what:$tag").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(change)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun act(what: String, payload: PushPayload): PendingIntent {
        val intent = Intent(context, NoticeActions::class.java).setAction("$what:${payload.tag}")
            .putExtra(NoticeActions.EXTRA_WHAT, what)
            .putExtra(NoticeActions.EXTRA_NOTICE, NoticeActions.pack(payload))
        val kind = when {
            what != NoticeActions.REPLY -> PendingIntent.FLAG_IMMUTABLE
            // Android writes into it what somebody typed
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> PendingIntent.FLAG_MUTABLE
            else -> 0
        }
        return PendingIntent.getBroadcast(context, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or kind)
    }

    private fun getTime(date: String?): Long = try {
        date?.let { OffsetDateTime.parse(it).toInstant().toEpochMilli() } ?: System.currentTimeMillis()
    } catch (_: DateTimeParseException) {
        System.currentTimeMillis()
    }

    companion object {
        /** The notification a button belongs to, for whoever opens it. */
        const val EXTRA_TAG = "io.github.greencz.pipflick.TAG"
        const val EXTRA_NOTICE = "io.github.greencz.pipflick.NOTICE"

        /** What somebody wrote while the small window hides the chat. */
        const val WATCHING_TAG = "watching_chat"
        private const val EXTRA_IN_BELL = "pipflick.in_bell"
        private const val ID = 100
        private const val UPDATE_TAG = "app_update"

        /** With other people, who may be waiting. */
        private val SHARED_KINDS = setOf("Group", "Plan", "Chat")
        private val KINDS = listOf(
            "Group", "Plan", "Chat", "Request", "NewEpisode", "Friend", "List", "AdminRequest", "AdminDisk", "AdminApps",
        )
    }
}
