package io.github.greencz.pipflick.phone

import android.app.Activity
import android.content.Intent
import android.provider.CalendarContract

/** The calendar of the phone. Somebody still has to save the event there, so this needs no permission. */
object PhoneCalendar {
    fun getIntent(title: String, start: Long, end: Long, text: String): Intent = Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
        .putExtra(CalendarContract.Events.TITLE, title)
        .putExtra(CalendarContract.Events.DESCRIPTION, text)
        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, start)
        .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, end)

    /** Throws where there is no calendar, and the page says so. */
    fun add(activity: Activity, title: String, start: Long, end: Long, text: String) = activity.startActivity(getIntent(title, start, end, text))
}
