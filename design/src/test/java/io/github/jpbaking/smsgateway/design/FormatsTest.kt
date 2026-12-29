package io.github.jpbaking.smsgateway.design

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class FormatsTest {
    @Test
    fun writesNumbersAsPeopleReadThem() {
        assertEquals(listOf("0", "9,999", "10K", "12.9K", "150K", "3.4M"), listOf(0L, 9_999, 10_000, 12_900, 150_000, 3_400_000).map(::count))
        assertEquals(listOf("999 B", "1 kB", "3.4 MB", "183 MB", "1.5 GB"), listOf(999L, 1_000, 3_400_000, 183_000_000, 1_500_000_000).map(::bytes))
        assertEquals(listOf("0%", "<0.1%", "0.25%", "0.5%", "1%", "2.5%", "42%"), listOf(0.0, 0.01, 0.25, 0.5, 0.999, 2.5, 42.4).map(::percent))
        assertEquals(listOf("0 texts", "1 text", "2 texts"), listOf(0L, 1, 2).map { many(it, "text") })
    }

    @Test
    fun anAxisEndsAtAPlainNumberAndTextsAreWhole() {
        assertEquals(listOf(2.0, 2.0, 2.0, 4.0, 6.0, 8.0, 30.0, 200.0), listOf(0.0, 1.0, 2.0, 3.0, 5.0, 7.0, 21.0, 101.0).map { axisEnd(it, whole = true) })
        assertEquals(listOf(1.0, 0.5, 5.0, 20.0), listOf(0.0, 0.3, 4.2, 20.0).map { axisEnd(it, whole = false) })
    }

    @Test
    fun namesTheTimeOfAColumn() {
        val zone = ZoneId.of("UTC")
        val time = 1_798_459_200_000 // 2026-12-28, 12:00
        assertEquals(listOf("12:00", "Mon", "Dec 28"), Range.entries.map { it.nameOf(time, long = false, zone) })
        assertEquals(listOf("Mon, 12:00", "Mon, Dec 28", "Mon, Dec 28"), Range.entries.map { it.nameOf(time, long = true, zone) })
    }

    @Test
    fun columnsStartOnTheHourOrAtMidnightAlsoWhereTheClocksChange() {
        val zone = ZoneId.of("Europe/Berlin")
        fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
        // The clocks went forward on March 29, so that day had only 23 hours.
        val week = Range.WEEK.starts(at("2026-03-30T15:20"), zone)
        assertEquals(7, week.size)
        assertEquals(listOf("2026-03-29T00:00", "2026-03-30T00:00").map(::at), week.takeLast(2))
        assertEquals(23 * 3_600_000L, week[6] - week[5])
        val day = Range.DAY.starts(at("2026-07-01T10:59"), zone)
        assertEquals(at("2026-06-30T11:00"), day.first())
        assertEquals(at("2026-07-01T10:00"), day.last())
    }
}
