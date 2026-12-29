package io.github.greencz.pipflick.update

import android.content.Context
import androidx.core.content.edit
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.greencz.pipflick.notices.NoticePoster
import io.github.greencz.pipflick.notices.NoticeStore
import io.github.greencz.pipflick.notices.PushRegistration
import io.github.greencz.pipflick.notices.ServerCalls
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import timber.log.Timber
import java.io.IOException
import java.util.concurrent.TimeUnit

/** Once a day: tells about a newer version, once each, and keeps the address for notifications working. */
class DailyWork(context: Context, params: WorkerParameters) : CoroutineWorker(context, params), KoinComponent {
    private val update: AppUpdate by inject()
    private val poster: NoticePoster by inject()
    private val store: NoticeStore by inject()
    private val registration: PushRegistration by inject()
    private val calls: ServerCalls by inject()

    override suspend fun doWork(): Result {
        renewAddress()
        val offered = update.find()
        val told = applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        if (offered != null && told.getLong(TOLD, 0) < offered.versionCode && poster.showUpdate(offered.version)) {
            told.edit { putLong(TOLD, offered.versionCode) }
        }
        return Result.success()
    }

    /** Google changes it now and then. The page does the same, but somebody may not open the app for weeks. */
    private suspend fun renewAddress() {
        val serverKey = store.serverKey ?: return
        val old = store.endpoint
        try {
            val new = registration.register(serverKey)
            if (new != old) calls.registerPhone(new, store.getOrMakeKeys())
        } catch (e: IOException) {
            Timber.w(e, "The address for notifications was not renewed")
        }
    }

    companion object {
        private const val NAME = "pipflick_daily"
        private const val FILE = "pipflick_updates"
        private const val TOLD = "told"

        fun schedule(context: Context) {
            val work = PeriodicWorkRequestBuilder<DailyWork>(1, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(NAME, ExistingPeriodicWorkPolicy.KEEP, work)
        }
    }
}
