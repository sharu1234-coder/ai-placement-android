package com.aiplacementos.app.data.remote

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The time contract between the server and the device: responses are naive UTC, requests carry
 * an explicit offset, and a student's wall-clock choice becomes one exact instant in their zone
 * -- including on the two days a year the wall clock skips or repeats an hour.
 */
class JobHuntTimeTest {
    private val newYork = ZoneId.of("America/New_York")

    @Test
    fun `a naive response timestamp is read as UTC whatever the device zone`() {
        assertEquals(Instant.parse("2026-12-26T10:00:00Z"), JobHuntTime.parse("2026-12-26T10:00:00"))
        assertEquals(Instant.parse("2026-12-26T10:00:00.123456Z"), JobHuntTime.parse("2026-12-26T10:00:00.123456"))
    }

    @Test
    fun `an offset timestamp is read as the instant it names`() {
        assertEquals(Instant.parse("2026-12-26T04:30:00Z"), JobHuntTime.parse("2026-12-26T10:00:00+05:30"))
        assertEquals(Instant.parse("2026-12-26T10:00:00Z"), JobHuntTime.parse("2026-12-26T10:00:00Z"))
    }

    @Test
    fun `missing or malformed timestamps are null, not a crash`() {
        assertNull(JobHuntTime.parse(null))
        assertNull(JobHuntTime.parse(""))
        assertNull(JobHuntTime.parse("next tuesday"))
    }

    @Test
    fun `a request timestamp is UTC with an explicit Z, to the second`() {
        assertEquals("2026-12-26T10:00:00Z", JobHuntTime.format(Instant.parse("2026-12-26T10:00:00.987Z")))
    }

    @Test
    fun `a wall-clock pick round-trips through the wire unchanged`() {
        val picked = JobHuntTime.fromLocal(LocalDate.of(2026, 12, 28), LocalTime.of(9, 0), ZoneId.of("Asia/Kolkata"))
        assertEquals(Instant.parse("2026-12-28T03:30:00Z"), picked)
        assertEquals(picked, JobHuntTime.parse(JobHuntTime.format(picked)))
        assertEquals(LocalTime.of(9, 0), JobHuntTime.toLocal(picked, ZoneId.of("Asia/Kolkata")).toLocalTime())
    }

    @Test
    fun `a time inside the spring-forward gap moves forward by the gap, never back`() {
        // 2026-03-08 02:30 does not exist in New York: clocks jump from 02:00 to 03:00 EDT.
        val picked = JobHuntTime.fromLocal(LocalDate.of(2026, 3, 8), LocalTime.of(2, 30), newYork)
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), picked)
        assertEquals(LocalTime.of(3, 30), JobHuntTime.toLocal(picked, newYork).toLocalTime())
    }

    @Test
    fun `a time in the repeated fall-back hour takes its first occurrence`() {
        // 2026-11-01 01:30 happens twice in New York; the earlier (EDT, UTC-4) is used.
        val picked = JobHuntTime.fromLocal(LocalDate.of(2026, 11, 1), LocalTime.of(1, 30), newYork)
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), picked)
    }

    @Test
    fun `the same local time on either side of a DST change is a different UTC instant`() {
        val before = JobHuntTime.fromLocal(LocalDate.of(2026, 3, 7), LocalTime.of(9, 0), newYork)
        val after = JobHuntTime.fromLocal(LocalDate.of(2026, 3, 9), LocalTime.of(9, 0), newYork)
        assertEquals(Instant.parse("2026-03-07T14:00:00Z"), before)
        assertEquals(Instant.parse("2026-03-09T13:00:00Z"), after)
    }
}
