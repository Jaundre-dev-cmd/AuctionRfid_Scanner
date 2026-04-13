package vet.buffalo.scanner.animalInfo

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val calendarDobFormat = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())

/**
 * Compact custom inline calendar picker.
 * Swipe left/right to change months, tap a day to select it.
 */
@Composable
fun CustomCalendar(
    initialDate: String?,
    onDateSelected: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val initial = remember {
        val cal = Calendar.getInstance()
        if (initialDate != null) {
            try {
                calendarDobFormat.parse(initialDate)?.let { cal.time = it }
            } catch (_: Exception) {
                try {
                    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(initialDate)
                        ?.let { cal.time = it }
                } catch (_: Exception) {}
            }
        }
        cal
    }

    var viewYear  by remember { mutableIntStateOf(initial.get(Calendar.YEAR)) }
    var viewMonth by remember { mutableIntStateOf(initial.get(Calendar.MONTH)) }
    var selectedDay   by remember { mutableIntStateOf(initial.get(Calendar.DAY_OF_MONTH)) }
    var selectedMonth by remember { mutableIntStateOf(initial.get(Calendar.MONTH)) }
    var selectedYear  by remember { mutableIntStateOf(initial.get(Calendar.YEAR)) }

    val today    = remember { Calendar.getInstance() }
    val dayNames = remember { listOf("Mo", "Tu", "We", "Th", "Fr", "Sa", "Su") }

    fun prevMonth() { if (viewMonth == 0) { viewMonth = 11; viewYear-- } else viewMonth-- }
    fun nextMonth() { if (viewMonth == 11) { viewMonth = 0; viewYear++ } else viewMonth++ }

    val monthName = remember(viewYear, viewMonth) {
        val cal = Calendar.getInstance().apply { set(Calendar.YEAR, viewYear); set(Calendar.MONTH, viewMonth) }
        SimpleDateFormat("MMMM yyyy", Locale.getDefault()).format(cal.time)
    }

    val daysInMonth = remember(viewYear, viewMonth) {
        Calendar.getInstance().apply { set(viewYear, viewMonth, 1) }.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    val firstDayOfWeek = remember(viewYear, viewMonth) {
        val dow = Calendar.getInstance().apply { set(viewYear, viewMonth, 1) }.get(Calendar.DAY_OF_WEEK)
        (dow + 5) % 7 // Mon=0 … Sun=6
    }

    val selectedDateStr = remember(selectedDay, selectedMonth, selectedYear) {
        calendarDobFormat.format(
            Calendar.getInstance().apply { set(selectedYear, selectedMonth, selectedDay) }.time
        )
    }

    // Swipe detection state
    var dragTotal by remember { mutableFloatStateOf(0f) }
    val swipeThreshold = 60f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { _, delta -> dragTotal += delta },
                    onDragEnd = {
                        if (dragTotal < -swipeThreshold) nextMonth()
                        else if (dragTotal > swipeThreshold) prevMonth()
                        dragTotal = 0f
                    },
                    onDragCancel = { dragTotal = 0f }
                )
            },
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        // ── Month/year header ─────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = ::prevMonth, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.ChevronLeft, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
            }
            Text(monthName, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
            IconButton(onClick = ::nextMonth, modifier = Modifier.size(30.dp)) {
                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
            }
        }

        // ── Day headers ───────────────────────────────────────────────────
        Row(modifier = Modifier.fillMaxWidth()) {
            dayNames.forEach { name ->
                Text(
                    text = name,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextSecondary
                )
            }
        }

        // ── Day grid ──────────────────────────────────────────────────────
        val rows = (firstDayOfWeek + daysInMonth + 6) / 7
        for (row in 0 until rows) {
            Row(modifier = Modifier.fillMaxWidth()) {
                for (col in 0..6) {
                    val day = row * 7 + col - firstDayOfWeek + 1
                    if (day in 1..daysInMonth) {
                        val isSelected = day == selectedDay && viewMonth == selectedMonth && viewYear == selectedYear
                        val isToday = day == today.get(Calendar.DAY_OF_MONTH) &&
                                viewMonth == today.get(Calendar.MONTH) &&
                                viewYear == today.get(Calendar.YEAR)
                        val isFuture = Calendar.getInstance()
                            .apply { set(viewYear, viewMonth, day, 0, 0, 0); set(Calendar.MILLISECOND, 0) }
                            .after(today)

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .padding(1.dp)
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isSelected -> Primary
                                        isToday    -> Color(0xFFE3F2FD)
                                        else       -> Color.Transparent
                                    }
                                )
                                .then(
                                    if (!isFuture) Modifier.clickable {
                                        selectedDay   = day
                                        selectedMonth = viewMonth
                                        selectedYear  = viewYear
                                    } else Modifier
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = day.toString(),
                                fontSize = 12.sp,
                                fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                                color = when {
                                    isSelected -> Color.White
                                    isFuture   -> Color(0xFFCCCCCC)
                                    isToday    -> Primary
                                    else       -> TextPrimary
                                }
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.weight(1f).aspectRatio(1f))
                    }
                }
            }
        }

        // ── Selected date + swipe hint ────────────────────────────────────
        Text(
            "Selected: $selectedDateStr  ·  swipe to change month",
            fontSize = 10.sp,
            color = TextSecondary,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )

        // ── Action buttons ────────────────────────────────────────────────
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.weight(1f).height(36.dp),
                shape = RoundedCornerShape(8.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("Cancel", fontSize = 13.sp, color = TextSecondary)
            }
            Button(
                onClick = { onDateSelected(selectedDateStr) },
                modifier = Modifier.weight(1f).height(36.dp),
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Primary),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("Confirm", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
