package com.aiplacementos.app.data.remote

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit

/**
 * The Job Hunt OS time contract (backend docs/JOB_HUNT_OS_API.md, "Conventions").
 *
 * - The server stores and returns UTC **without** an offset ("2027-01-10T04:00:00"). Read as
 *   local time, that string would be off by the device's whole UTC offset -- five and a half
 *   hours in India -- so [parse] always pins it to UTC.
 * - The server refuses a request timestamp without an offset. [format] always sends UTC with a
 *   "Z": unambiguous, and free of the "+" a query string would decode as a space.
 * - What the student picks is a wall-clock time in their own zone. [fromLocal] resolves it with
 *   that zone's rules for that date, which is what makes "9:00 every day" mean 9:00 on both
 *   sides of a DST change. A wall time inside a spring-forward gap does not exist; java.time
 *   moves it forward by the length of the gap (02:30 -> 03:30), the same instant the platform
 *   clock app would choose. In an autumn overlap the earlier of the two instants is used.
 */
object JobHuntTime {
    private val wire: DateTimeFormatter = DateTimeFormatter.ISO_INSTANT

    /** A server timestamp as an instant, or null for null/blank/unreadable input. Tolerates
     * an offset-bearing value too (e.g. notification created_at), so a future server change to
     * explicit offsets does not break the client. */
    fun parse(value: String?): Instant? {
        if (value.isNullOrBlank()) return null
        return try {
            LocalDateTime.parse(value).toInstant(ZoneOffset.UTC)
        } catch (_: DateTimeParseException) {
            try {
                OffsetDateTime.parse(value).toInstant()
            } catch (_: DateTimeParseException) {
                null
            }
        }
    }

    fun parseMillis(value: String?): Long? = parse(value)?.toEpochMilli()

    /** An instant as a request timestamp: UTC, whole seconds, with a "Z". */
    fun format(instant: Instant): String = wire.format(instant.truncatedTo(ChronoUnit.SECONDS))

    /** The instant a student means by a wall-clock date and time in [zone]. */
    fun fromLocal(date: LocalDate, time: LocalTime, zone: ZoneId = ZoneId.systemDefault()): Instant =
        ZonedDateTime.of(date, time, zone).toInstant()

    /** The wall-clock date and time an instant shows as in [zone]. */
    fun toLocal(instant: Instant, zone: ZoneId = ZoneId.systemDefault()): ZonedDateTime =
        instant.atZone(zone)
}
