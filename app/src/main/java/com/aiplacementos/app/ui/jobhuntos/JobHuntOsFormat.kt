package com.aiplacementos.app.ui.jobhuntos

import com.aiplacementos.app.data.remote.MeanDurationMetricDto
import com.aiplacementos.app.data.remote.RateMetricDto
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * How Job Hunt OS screens write times and numbers.
 *
 * Every time arrives as a UTC instant ([com.aiplacementos.app.data.remote.JobHuntTime]) and is
 * shown in the device zone at the moment of rendering, so a student who travels sees their
 * interview at the right local time without anything being re-saved. The zone, locale and
 * "now" are parameters so the rules are testable without a device.
 *
 * Numbers follow the analytics contract: a rate whose denominator is zero is a dash, never 0%
 * -- "nothing to measure" and "measured, and it was zero" are different statements.
 */
object JobHuntOsFormat {
    const val NO_VALUE = "—"

    /** "Today, 3:30 PM", "Tomorrow, 9:00 AM", "Yesterday, 6:15 PM", "Mon 12 Jan, 9:00 AM";
     * the year is added when it is not this year. */
    fun dateTime(
        instant: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
        locale: Locale = Locale.getDefault(),
        now: Instant = Instant.now(),
    ): String {
        val at = instant.atZone(zone)
        val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(at)
        return "${day(at.toLocalDate(), now.atZone(zone).toLocalDate(), locale)}, $time"
    }

    /** "Today", "Tomorrow", "Yesterday", or "Mon 12 Jan" (with the year if not this year). */
    fun day(date: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        today.minusDays(1) -> "Yesterday"
        else -> {
            val pattern = if (date.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
            DateTimeFormatter.ofPattern(pattern, locale).format(date)
        }
    }

    /** [day] for an instant, read in [zone]. */
    fun dayOf(
        instant: Instant,
        zone: ZoneId = ZoneId.systemDefault(),
        now: Instant = Instant.now(),
        locale: Locale = Locale.getDefault(),
    ): String = day(instant.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate(), locale)

    /** "Monday, 12 January" -- the heading over a day of the interview agenda. */
    fun dayHeading(date: LocalDate, today: LocalDate, locale: Locale = Locale.getDefault()): String {
        val full = DateTimeFormatter.ofPattern(
            if (date.year == today.year) "EEEE, d MMMM" else "EEEE, d MMMM yyyy",
            locale,
        ).format(date)
        return when (date) {
            today -> "Today · $full"
            today.plusDays(1) -> "Tomorrow · $full"
            else -> full
        }
    }

    fun date(instant: Instant, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(instant.atZone(zone))

    fun time(instant: Instant, zone: ZoneId = ZoneId.systemDefault(), locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).format(instant.atZone(zone))

    /** "in 5 min", "in 3 hours", "2 days ago", "just now". Coarse on purpose: it sits next to
     * the exact time, and only has to say how near. */
    fun relative(instant: Instant, now: Instant = Instant.now()): String {
        val delta = Duration.between(now, instant)
        val future = !delta.isNegative
        val minutes = abs(delta.toMinutes())
        val phrase = when {
            minutes < 1 -> return "just now"
            minutes < 60 -> "$minutes min"
            minutes < 48 * 60 -> plural((minutes / 60).toInt(), "hour")
            else -> plural((minutes / (24 * 60)).toInt(), "day")
        }
        return if (future) "in $phrase" else "$phrase ago"
    }

    /** "62%" -- or a dash when there was nothing to measure. */
    fun rate(metric: RateMetricDto): String =
        metric.rate?.let { "${(it * 100).roundToInt()}%" } ?: NO_VALUE

    /** "3 of 5 applications". */
    fun fraction(metric: RateMetricDto, noun: String = "application"): String =
        "${metric.numerator} of ${metric.denominator} ${if (metric.denominator == 1) noun else noun + "s"}"

    /** A mean wait: "18 hours", "2.7 days", or a dash with no sample. */
    fun meanWait(metric: MeanDurationMetricDto): String {
        val hours = metric.meanHours ?: return NO_VALUE
        return when {
            hours < 1.0 -> "under an hour"
            hours < 48.0 -> plural(hours.roundToInt(), "hour")
            else -> {
                val days = (hours / 24.0 * 10).roundToInt() / 10.0
                val text = if (days % 1.0 == 0.0) days.toInt().toString() else days.toString()
                "$text days"
            }
        }
    }

    fun plural(count: Int, noun: String): String = "$count ${if (count == 1) noun else noun + "s"}"
}
