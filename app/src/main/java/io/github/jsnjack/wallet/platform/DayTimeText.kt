package io.github.jsnjack.wallet.platform

import android.content.Context
import android.text.format.DateUtils
import io.github.jsnjack.wallet.R
import io.github.jsnjack.wallet.core.DayTime
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** "Today 20:30", "Tomorrow", "Fri, 25 Dec 20:30": a date for people, with its time when it has one. */
fun dayTimeText(context: Context, value: DayTime, inSentence: Boolean = false): String {
    val today = LocalDate.now()
    val day = when (value.date) {
        today -> context.getString(if (inSentence) R.string.day_today_in_sentence else R.string.day_today)
        today.plusDays(1) -> context.getString(if (inSentence) R.string.day_tomorrow_in_sentence else R.string.day_tomorrow)
        else -> DateUtils.formatDateTime(
            context,
            value.date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_ALL or
                if (value.date.year == today.year) DateUtils.FORMAT_NO_YEAR else 0,
        )
    }
    return value.time?.let { "$day ${it.format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))}" } ?: day
}
