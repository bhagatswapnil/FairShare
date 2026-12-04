package com.splitexpense.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ExpenseDatesTest {

    private val kolkata = ZoneId.of("Asia/Kolkata")     // UTC+5:30 — the picker/UTC mismatch shows up here
    private val la = ZoneId.of("America/Los_Angeles")

    private fun at(date: String, time: String, zone: ZoneId) =
        LocalDateTime.parse("${date}T$time").atZone(zone).toInstant().toEpochMilli()

    private fun utcMidnight(date: String) =
        LocalDate.parse(date).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    @Test
    fun pickerMillis_isTheLocalCalendarDay() {
        // 01:00 on 2 Dec in Kolkata is still 1 Dec in UTC — the picker must show 2 Dec.
        assertEquals(utcMidnight("2026-12-02"), pickerMillisFor(at("2026-12-02", "01:00", kolkata), kolkata))
        assertEquals(utcMidnight("2026-12-01"), pickerMillisFor(at("2026-12-01", "23:30", la), la))
    }

    @Test
    fun withPickedDay_changesTheDayAndKeepsTheTime() {
        val original = at("2026-12-02", "21:15", kolkata)
        assertEquals(at("2026-11-28", "21:15", kolkata), withPickedDay(original, utcMidnight("2026-11-28"), kolkata))
        val early = at("2026-12-02", "00:30", la)
        assertEquals(at("2026-12-01", "00:30", la), withPickedDay(early, utcMidnight("2026-12-01"), la))
    }

    @Test
    fun receiptDate_acceptsPlausibleDatesOnly() {
        val now = at("2026-12-02", "14:00", kolkata)
        assertEquals(at("2026-11-30", "14:00", kolkata), receiptDateMillis("2026-11-30", now, kolkata))
        assertEquals(at("2026-12-02", "14:00", kolkata), receiptDateMillis(" 2026-12-02 ", now, kolkata))
        assertNull(receiptDateMillis("2026-12-03", now, kolkata))     // future
        assertNull(receiptDateMillis("2024-06-01", now, kolkata))     // > 1 year old
        assertNull(receiptDateMillis("30/11/2026", now, kolkata))     // wrong format
        assertNull(receiptDateMillis(null, now, kolkata))
    }
}
