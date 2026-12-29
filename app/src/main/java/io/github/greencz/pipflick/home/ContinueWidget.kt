package io.github.greencz.pipflick.home

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.greencz.pipflick.links.LinkOpener
import org.jellyfin.mobile.MainActivity
import org.jellyfin.mobile.R
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/** What somebody was watching, on the home screen of the phone. One tap goes on with it. */
class ContinueWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = HomeWork.start(context)

    /** Somebody made it bigger or smaller. */
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) = HomeWork.start(context)

    companion object {
        /** Not every home screen takes a widget from an app. */
        fun canAsk(context: Context): Boolean =
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && AppWidgetManager.getInstance(context).isRequestPinAppWidgetSupported

        /** Android asks where it should go. */
        fun askToAdd(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || !canAsk(context)) return
            AppWidgetManager.getInstance(context).requestPinAppWidget(ComponentName(context, ContinueWidget::class.java), null, null)
        }
    }
}

/** Brings the widget and the shortcuts up to date. */
class HomeWork(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val store: StartedStore by inject()
    private val shortcuts: Shortcuts by inject()

    override suspend fun doWork(): Result {
        val items = store.load() ?: store.getKept()
        shortcuts.update(items)

        val manager = AppWidgetManager.getInstance(applicationContext)
        val ids = manager.getAppWidgetIds(ComponentName(applicationContext, ContinueWidget::class.java))
        if (ids.isEmpty()) return Result.success()
        val pictures = items.associate { it.id to store.loadPicture(it, PICTURE_WIDTH) }
        for (id in ids) {
            val height = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            manager.updateAppWidget(id, draw(items.take((height / ROW_HEIGHT).coerceIn(1, MAX_ROWS)), pictures))
        }
        return Result.success()
    }

    private fun draw(items: List<Started>, pictures: Map<String, Bitmap?>) = RemoteViews(applicationContext.packageName, R.layout.widget_continue).apply {
        removeAllViews(R.id.widget_rows)
        setViewVisibility(R.id.widget_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
        setOnClickPendingIntent(R.id.widget_empty, open("empty") { putExtra(LinkOpener.EXTRA_ROUTE, "/home") })
        for (item in items) {
            val row = RemoteViews(applicationContext.packageName, R.layout.widget_continue_row).apply {
                setTextViewText(R.id.widget_title, item.title)
                setTextViewText(R.id.widget_detail, item.detail)
                setViewVisibility(R.id.widget_detail, if (item.detail == null) View.GONE else View.VISIBLE)
                setProgressBar(R.id.widget_progress, FULL, item.userData.percent.toInt(), false)
                pictures[item.id]?.let { setImageViewBitmap(R.id.widget_picture, it) }
                setContentDescription(R.id.widget_row, applicationContext.getString(R.string.shortcut_continue, item.title))
                setOnClickPendingIntent(R.id.widget_row, open(item.id) { putExtra(LinkOpener.EXTRA_PLAY, item.id) })
            }
            addView(R.id.widget_rows, row)
        }
    }

    private fun open(what: String, change: Intent.() -> Unit): PendingIntent {
        val intent = Intent(applicationContext, MainActivity::class.java).setAction("widget:$what").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).apply(change)
        return PendingIntent.getActivity(applicationContext, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    companion object {
        private const val NAME = "pipflick_home"
        private const val PICTURE_WIDTH = 320
        private const val ROW_HEIGHT = 76
        private const val MAX_ROWS = 4
        private const val FULL = 100

        fun start(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(NAME, ExistingWorkPolicy.REPLACE, OneTimeWorkRequestBuilder<HomeWork>().build())
        }
    }
}
