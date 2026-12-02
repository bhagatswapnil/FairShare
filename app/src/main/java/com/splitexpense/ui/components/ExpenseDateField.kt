package com.splitexpense.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

    Column(modifier) {
        Text("DATE", style = MaterialTheme.typography.labelSmall, color = Text3, letterSpacing = 0.8.sp)
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(Surface3, RoundedCornerShape(10.dp))
                .border(1.dp, Border, RoundedCornerShape(10.dp))
                .clickable(onClickLabel = "Change date", role = Role.Button) { showPicker = true }
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(Icons.Filled.CalendarMonth, contentDescription = null, tint = Text2, modifier = Modifier.size(18.dp))
            Text(
                expenseDateLabel(date),
                style = MaterialTheme.typography.bodyLarge,
                color = Text1,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Filled.ExpandMore, contentDescription = null, tint = Text3, modifier = Modifier.size(18.dp))
        }
    }

    if (showPicker) {
        val todayUtc = remember { pickerMillisFor(System.currentTimeMillis()) }
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = pickerMillisFor(date),
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis <= todayUtc
                override fun isSelectableYear(year: Int) = year <= LocalDate.now().year
            }
        )
        val colors = DatePickerDefaults.colors(
            containerColor = Surface2,
            titleContentColor = Text2,
            headlineContentColor = Text1,
            weekdayContentColor = Text3,
            navigationContentColor = Text1,
            yearContentColor = Text2,
            currentYearContentColor = NeonGreen,
            selectedYearContentColor = Bg,
            selectedYearContainerColor = NeonGreen,
            dayContentColor = Text1,
            disabledDayContentColor = Text3.copy(alpha = 0.4f),
            selectedDayContentColor = Bg,
            selectedDayContainerColor = NeonGreen,
            todayContentColor = NeonGreen,
            todayDateBorderColor = NeonGreen
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            colors = colors,
            confirmButton = {
                TextButton(onClick = {
                    pickerState.selectedDateMillis?.let { onDateChange(withPickedDay(date, it)) }
                    showPicker = false
                }) { Text("OK", color = NeonGreen, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showPicker = false }) { Text("Cancel", color = Text2) }
            }
        ) {
            DatePicker(state = pickerState, colors = colors, showModeToggle = false)
        }
    }
}
