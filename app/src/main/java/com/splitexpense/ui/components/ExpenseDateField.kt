package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.splitexpense.ui.theme.*
import com.splitexpense.util.pickerMillisFor
import com.splitexpense.util.withPickedDay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** "Today", "Yesterday", or e.g. "Tue, 1 Dec 2026" for [epochMillis] in the device's zone. */
fun expenseDateLabel(epochMillis: Long, today: LocalDate = LocalDate.now()): String {
    val day = Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (day) {
        today              -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> day.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))
    }
}

/**
 * "DATE" field that opens a date picker. Future days can't be picked. Changing the day keeps the
 * original time of day (see [withPickedDay]) so expenses stay in entry order within a day.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseDateField(date: Long, onDateChange: (Long) -> Unit, modifier: Modifier = Modifier) {
    var showPicker by rememberSaveable { mutableStateOf(false) }

    FairSelectField(
        label = "Date",
        value = expenseDateLabel(date),
        onClick = { showPicker = true },
        onClickLabel = "Change date",
        modifier = modifier.fillMaxWidth(),
        leading = { Icon(Lucide.Calendar, contentDescription = null, tint = MaterialTheme.palette.ink, modifier = Modifier.size(20.dp)) }
    )

    if (showPicker) {
        val todayUtc = remember { pickerMillisFor(System.currentTimeMillis()) }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = pickerMillisFor(date),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
                override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
            }
        )
        val p = MaterialTheme.palette
        val colors = DatePickerDefaults.colors(
            containerColor = p.card,
            titleContentColor = p.ink2,
            headlineContentColor = p.ink,
            weekdayContentColor = p.ink2,
            navigationContentColor = p.ink,
            yearContentColor = p.ink,
            currentYearContentColor = p.ink,
            selectedYearContainerColor = p.action,
            selectedYearContentColor = p.onAction,
            dayContentColor = p.ink,
            disabledDayContentColor = p.ink.copy(alpha = 0.35f),
            selectedDayContainerColor = p.action,
            selectedDayContentColor = p.onAction,
            todayContentColor = p.ink,
            todayDateBorderColor = p.chip,
            dividerColor = p.line,
        )
        DatePickerDialog(
            colors = colors,
            shape = ShapeDialog,
            onDismissRequest = { showPicker = false },
            confirmButton = {
                PillButton("OK", {
                    pickerState.selectedDateMillis?.let { onDateChange(withPickedDay(date, it)) }
                    showPicker = false
                }, size = PillSize.Dialog, modifier = Modifier.padding(end = 8.dp))
            },
            dismissButton = {
                PillButton("Cancel", { showPicker = false }, style = PillStyle.Text, size = PillSize.Dialog)
            }
        ) {
            DatePicker(state = pickerState, showModeToggle = false, colors = colors)
        }
    }
}
