package io.github.greencz.pipflick.phone

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.text.format.DateFormat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jellyfin.mobile.R
import java.util.Calendar
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Windows for a day and a time. Those of the page keep the colours of Android, whatever the app looks like.
 *
 * Days are written like 2027-01-02 and times like 20:00, as in the fields of a page.
 */
object PhonePickers {
    /** Nothing when somebody closed it. */
    suspend fun pickTime(activity: Activity, value: String): String? = suspendCancellableCoroutine { continuation ->
        val (hour, minute) = readTime(value) ?: Calendar.getInstance().let { Pair(it[Calendar.HOUR_OF_DAY], it[Calendar.MINUTE]) }
        val dialog = TimePickerDialog(
            activity,
            R.style.PipFlickPicker,
            { _, h, m -> continuation.resume(writeTime(h, m)) },
            hour,
            minute,
            DateFormat.is24HourFormat(activity),
        )
        show(dialog, continuation)
    }

    /** The same for a day, which cannot be before [min]. */
    suspend fun pickDay(activity: Activity, value: String, min: String?): String? = suspendCancellableCoroutine { continuation ->
        val day = readDay(value) ?: Calendar.getInstance()
        val dialog = DatePickerDialog(
            activity,
            R.style.PipFlickPicker,
            { _, y, m, d -> continuation.resume(writeDay(y, m, d)) },
            day[Calendar.YEAR],
            day[Calendar.MONTH],
            day[Calendar.DAY_OF_MONTH],
        )
        min?.let(::readDay)?.let { dialog.datePicker.minDate = it.timeInMillis }
        show(dialog, continuation)
    }

    private fun show(dialog: AlertDialog, continuation: CancellableContinuation<String?>) {
        // It is also closed after somebody picked something, which was answered before
        dialog.setOnDismissListener { if (continuation.isActive) continuation.resume(null) }
        continuation.invokeOnCancellation { dialog.dismiss() }
        dialog.show()
    }

    fun readTime(text: String): Pair<Int, Int>? {
        val (hour, minute) = TIME.matchEntire(text)?.destructured ?: return null
        return Pair(hour.toInt(), minute.toInt())
    }

    fun writeTime(hour: Int, minute: Int): String = String.format(Locale.ROOT, "%02d:%02d", hour, minute)

    /** The start of that day on this phone. */
    fun readDay(text: String): Calendar? {
        val (year, month, day) = DAY.matchEntire(text)?.destructured ?: return null
        return Calendar.getInstance().apply {
            clear()
            set(year.toInt(), month.toInt() - 1, day.toInt())
        }
    }

    /** Months start at zero here, as Android counts them. */
    fun writeDay(year: Int, month: Int, day: Int): String = String.format(Locale.ROOT, "%04d-%02d-%02d", year, month + 1, day)

    /** Some browsers write the seconds too. */
    private val TIME = Regex("([01][0-9]|2[0-3]):([0-5][0-9])(?::.*)?")
    private val DAY = Regex("([0-9]{4})-([0-9]{2})-([0-9]{2})")
}
