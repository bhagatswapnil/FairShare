package com.splitexpense.util

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

// Material3's DatePicker works in UTC-midnight millis for the selected calendar day, while expense
// dates are real instants shown in the device's time zone. These helpers convert between the two.

/** The calendar day of [epochMillis] in [zone], as the picker's UTC-midnight millis. */
fun pickerMillisFor(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long =
    Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        .atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

/**
 * Moves [originalMillis] to the day picked in the date picker ([pickerUtcMillis]), keeping its
 * time of day in [zone] — so re-dating an expense doesn't also scramble its order within the day.
 */
fun withPickedDay(originalMillis: Long, pickerUtcMillis: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val day = Instant.ofEpochMilli(pickerUtcMillis).atZone(ZoneOffset.UTC).toLocalDate()
    val time = Instant.ofEpochMilli(originalMillis).atZone(zone).toLocalTime()
    return day.atTime(time).atZone(zone).toInstant().toEpochMilli()
}

/**
 * A receipt date from Gemini ("YYYY-MM-DD") as an instant on that day at [now]'s time of day, or
 * null if missing, malformed, in the future, or implausibly old (> 1 year) — then the scan keeps today.
 */
fun receiptDateMillis(text: String?, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Long? {
    val day = runCatching { LocalDate.parse(text?.trim().orEmpty()) }.getOrNull() ?: return null
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    if (day.isAfter(today) || day.isBefore(today.minusYears(1))) return null
    val time: LocalTime = Instant.ofEpochMilli(now).atZone(zone).toLocalTime()
    return day.atTime(time).atZone(zone).toInstant().toEpochMilli()
}
