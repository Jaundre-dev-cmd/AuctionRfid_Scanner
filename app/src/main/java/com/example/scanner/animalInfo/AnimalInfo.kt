package vet.buffalo.scanner.animalInfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Full-screen tag entry overlay.
 *
 * All four fields are always visible and always editable — the user can tap any field
 * and type freely regardless of which session functions are active.
 *
 * [activeWeight] and [activeDob] control only the keyboard "Next" routing:
 * - Tag Number → Weight (if activeWeight) → DOB (if activeDob) → dismiss keyboard
 * This means pressing Next skips fields that aren't part of the active session,
 * while still allowing the user to tap and fill them in manually.
 *
 * Field order: Tag Number → Weight → DOB → Sex.
 */
@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    prefillSex: String? = null,
    prefillDob: String? = null,
    prefillPregnant: Boolean? = null,
    activeWeight: Boolean = true,
    activeDob: Boolean = false,
    onSave: (visualTagNumber: String?, weight: Double?, sex: String?, dob: String?, isPregnant: Boolean?) -> Unit,
    onDismiss: () -> Unit
) {
    var tagText by remember { mutableStateOf(prefillVisualNumber) }
    var weightText by remember {
        mutableStateOf(if (prefillWeight != null && prefillWeight > 0) prefillWeight.toInt().toString() else "")
    }
    var selectedSex by remember { mutableStateOf(prefillSex) }
    var selectedAgeLabel by remember { mutableStateOf(dobToAgeLabel(prefillDob)) }
    var calculatedDob by remember { mutableStateOf(prefillDob) }
    var selectedPregnant by remember { mutableStateOf(prefillPregnant) }
    var showCalendar by remember { mutableStateOf(false) }

    val scrollState = rememberScrollState()

    // Which field the custom keyboard is typing into
    var activeField by remember { mutableStateOf<String?>(null) }

    val isRescan = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null
    if (!isRescan) {
        LaunchedEffect(Unit) {
            activeField = "tag"
        }
    }

    // Smooth scroll down when pregnancy section appears
    LaunchedEffect(selectedSex) {
        if (selectedSex == "F") {
            kotlinx.coroutines.delay(300)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    // Smooth scroll down when an approx age is selected (DOB box appears)
    LaunchedEffect(calculatedDob) {
        if (calculatedDob != null) {
            kotlinx.coroutines.delay(200)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    // Smooth scroll down when calendar opens
    LaunchedEffect(showCalendar) {
        if (showCalendar) {
            kotlinx.coroutines.delay(300)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    fun save() {
        activeField = null
        onSave(
            tagText.trim().ifBlank { null },
            weightText.toDoubleOrNull()?.takeIf { it > 0.0 },
            selectedSex,
            calculatedDob,
            selectedPregnant
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            // ── Top bar ──────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { activeField = null; onDismiss() }) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF424242))
                }
            }
            HorizontalDivider(color = Color(0xFFEEEEEE))

            // ── Scrollable fields ─────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 24.dp)
                    .padding(top = 24.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(28.dp)
            ) {
                // 1. Tag Number + Weight side by side — custom input fields
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Tag field
                    CustomInputField(
                        value = tagText,
                        label = "Tag",
                        isActive = activeField == "tag",
                        onClick = { activeField = "tag" },
                        modifier = Modifier.weight(1f)
                    )
                    // Weight field
                    CustomInputField(
                        value = weightText,
                        label = "Weight kg",
                        isActive = activeField == "weight",
                        onClick = { activeField = "weight" },
                        modifier = Modifier.weight(1f)
                    )
                }

                // 2. Sex
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sex", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val maleSelected = selectedSex == "M"
                        Card(
                            onClick = {
                                selectedSex = if (maleSelected) null else "M"
                                selectedPregnant = null
                            },
                            modifier = Modifier.weight(1f).height(64.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (maleSelected) Primary else Color(0xFFECECEC)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (maleSelected) 4.dp else 0.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("♂", fontSize = 20.sp, color = if (maleSelected) Color.White else Color(0xFF666666))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Male", fontSize = 14.sp,
                                    fontWeight = if (maleSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (maleSelected) Color.White else Color(0xFF666666)
                                )
                            }
                        }
                        val femaleSelected = selectedSex == "F"
                        Card(
                            onClick = {
                                if (femaleSelected) {
                                    selectedSex = null
                                    selectedPregnant = null
                                } else {
                                    selectedSex = "F"
                                }
                            },
                            modifier = Modifier.weight(1f).height(64.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (femaleSelected) Color(0xFFE91E63) else Color(0xFFECECEC)
                            ),
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (femaleSelected) 4.dp else 0.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("♀", fontSize = 20.sp, color = if (femaleSelected) Color.White else Color(0xFF666666))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    "Female", fontSize = 14.sp,
                                    fontWeight = if (femaleSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (femaleSelected) Color.White else Color(0xFF666666)
                                )
                            }
                        }
                    }
                }

                // 3. Pregnancy — slides in directly below Sex when Female is selected
                AnimatedVisibility(
                    visible = selectedSex == "F",
                    enter = expandVertically(animationSpec = tween(350)) + fadeIn(animationSpec = tween(400)),
                    exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(200))
                ) {
                    val pregYes = selectedPregnant == true
                    val pregNo  = selectedPregnant == false
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp, 16.dp)
                                    .background(Color(0xFFC2185B), RoundedCornerShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Pregnancy Status",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFC2185B)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Card(
                                onClick = { selectedPregnant = if (pregYes) null else true },
                                modifier = Modifier.weight(1f).height(60.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (pregYes) Color(0xFFE8F5E9) else Color(0xFFFAFAFA)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = if (pregYes)
                                    androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF2E7D32))
                                else
                                    androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (pregYes) 4.dp else 0.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (pregYes) Color(0xFF2E7D32) else Color(0xFFBDBDBD),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Pregnant",
                                        fontSize = 13.sp,
                                        fontWeight = if (pregYes) FontWeight.Bold else FontWeight.Medium,
                                        color = if (pregYes) Color(0xFF2E7D32) else Color(0xFF757575)
                                    )
                                }
                            }
                            Card(
                                onClick = { selectedPregnant = if (pregNo) null else false },
                                modifier = Modifier.weight(1f).height(60.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (pregNo) Color(0xFFFFF3E0) else Color(0xFFFAFAFA)
                                ),
                                shape = RoundedCornerShape(12.dp),
                                border = if (pregNo)
                                    androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE65100))
                                else
                                    androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (pregNo) 4.dp else 0.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Default.Cancel,
                                        contentDescription = null,
                                        tint = if (pregNo) Color(0xFFE65100) else Color(0xFFBDBDBD),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Not Pregnant",
                                        fontSize = 13.sp,
                                        fontWeight = if (pregNo) FontWeight.Bold else FontWeight.Medium,
                                        color = if (pregNo) Color(0xFFE65100) else Color(0xFF757575)
                                    )
                                }
                            }
                        }
                    }
                }

                // 4. Approx. Age
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "APPROX. AGE",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                        color = TextPrimary
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        approxAgeOptions.forEach { option ->
                            val isSelected = selectedAgeLabel == option.label
                            Box(
                                modifier = Modifier
                                    .clickable {
                                        if (isSelected) {
                                            selectedAgeLabel = null
                                            calculatedDob = null
                                        } else {
                                            selectedAgeLabel = option.label
                                            calculatedDob = calculateDob(option)
                                        }
                                        showCalendar = false
                                    }
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) Primary else Color(0xFFD0D0D0),
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .background(
                                        if (isSelected) Color(0xFFF0F7F7) else Color(0xFFF5F5F5),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    option.label,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Primary else Color(0xFF666666)
                                )
                            }
                        }
                    }

                    // Tappable DOB display — slides in when an approx age is selected
                    AnimatedVisibility(
                        visible = calculatedDob != null,
                        enter = expandVertically(animationSpec = tween(350)) + fadeIn(animationSpec = tween(400)),
                        exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(200))
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        showCalendar = !showCalendar
                                        activeField = null
                                    }
                                    .border(
                                        width = if (showCalendar) 2.dp else 1.dp,
                                        color = Primary,
                                        shape = RoundedCornerShape(10.dp)
                                    )
                                    .background(
                                        if (showCalendar) Color(0xFFE8F5F5) else Color(0xFFF5F9FF),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "Date of Birth",
                                            fontSize = 11.sp,
                                            color = TextSecondary
                                        )
                                        Text(
                                            calculatedDob ?: "",
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Primary
                                        )
                                    }
                                    Text(
                                        if (showCalendar) "Close ▲" else "Edit ▼",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Primary
                                    )
                                }
                            }

                            // Inline calendar slides in below the DOB box
                            AnimatedVisibility(
                                visible = showCalendar,
                                enter = expandVertically(animationSpec = tween(350)) + fadeIn(animationSpec = tween(400)),
                                exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(200))
                            ) {
                                CustomCalendar(
                                    initialDate = calculatedDob,
                                    onDateSelected = { date ->
                                        calculatedDob = date
                                        selectedAgeLabel = dobToAgeLabel(date)
                                        showCalendar = false
                                    },
                                    onDismiss = { showCalendar = false }
                                )
                            }
                        }
                    }
                }
            }

            // ── Bottom action bar — hidden when keyboard is active ────────────
            if (activeField == null) {
                HorizontalDivider(color = Color(0xFFEEEEEE))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { onDismiss() }) {
                        Text("Cancel", fontSize = 15.sp, color = TextSecondary)
                    }
                    Button(
                        onClick = { save() },
                        colors = ButtonDefaults.buttonColors(containerColor = Primary),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(48.dp).widthIn(min = 120.dp)
                    ) {
                        Text("Save", fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }

            // ── Custom keyboard ─────────────────────────────────────────────
            CustomKeyboard(
                visible = activeField != null,
                mode = if (activeField == "weight") KeyboardMode.NUMERIC else KeyboardMode.ALPHA,
                onKeyPress = { key ->
                    when (activeField) {
                        "tag" -> tagText += key
                        "weight" -> {
                            if (key == "." && weightText.contains(".")) return@CustomKeyboard
                            weightText += key
                        }
                    }
                },
                onBackspace = {
                    when (activeField) {
                        "tag" -> if (tagText.isNotEmpty()) tagText = tagText.dropLast(1)
                        "weight" -> if (weightText.isNotEmpty()) weightText = weightText.dropLast(1)
                    }
                },
                onDone = {
                    when (activeField) {
                        "tag" -> activeField = "weight"
                        "weight" -> activeField = null
                    }
                }
            )
        }
    }
}

@Composable
private fun CustomInputField(
    value: String,
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.5.sp,
            color = if (isActive) Primary else TextSecondary,
            modifier = Modifier.padding(bottom = 6.dp, start = 2.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .border(
                    width = if (isActive) 2.dp else 1.dp,
                    color = if (isActive) Primary else Color(0xFFDDDDDD),
                    shape = RoundedCornerShape(10.dp)
                )
                .background(
                    if (isActive) Color(0xFFF5F9FF) else Color.White,
                    RoundedCornerShape(10.dp)
                )
                .clickable { onClick() }
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Text(
                text = value,
                fontSize = 16.sp,
                fontWeight = FontWeight.Normal,
                color = TextPrimary
            )
            // Blinking cursor effect when active and field is empty or has text
            if (isActive) {
                Box(
                    modifier = Modifier
                        .offset(
                            x = if (value.isEmpty()) 0.dp
                            else (value.length * 9.5).dp
                        )
                        .width(1.5.dp)
                        .height(22.dp)
                        .background(Primary)
                )
            }
        }
    }
}

// ── Approx. Age helpers ─────────────────────────────────────────────────────

private data class AgeOption(val label: String, val weeks: Int = 0, val months: Int = 0, val years: Int = 0)

private val approxAgeOptions = listOf(
    AgeOption("1w",  weeks = 1),
    AgeOption("1m",  months = 1),
    AgeOption("6m",  months = 6),
    AgeOption("1y",  years = 1),
    AgeOption("18m", months = 18),
    AgeOption("2y",  years = 2),
    AgeOption("3y",  years = 3),
    AgeOption("5y",  years = 5),
    AgeOption("10y", years = 10)
)

private val dobFormat = SimpleDateFormat("yyyy/MM/dd", Locale.getDefault())

private fun calculateDob(option: AgeOption): String {
    val cal = Calendar.getInstance()
    if (option.years > 0) cal.add(Calendar.YEAR, -option.years)
    if (option.months > 0) cal.add(Calendar.MONTH, -option.months)
    if (option.weeks > 0) cal.add(Calendar.WEEK_OF_YEAR, -option.weeks)
    return dobFormat.format(cal.time)
}

/**
 * Reverse-maps a stored DOB string back to the closest approx-age chip label.
 * Returns null if the date doesn't closely match any option.
 */
private fun dobToAgeLabel(dob: String?): String? {
    if (dob == null) return null
    val parsed = try { dobFormat.parse(dob) } catch (_: Exception) { null }
        ?: try { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dob) } catch (_: Exception) { null }
        ?: return null
    val diffMs = System.currentTimeMillis() - parsed.time
    val diffDays = (diffMs / (1000L * 60 * 60 * 24)).toInt()
    return when {
        diffDays < 14       -> "1w"
        diffDays < 90       -> "1m"
        diffDays < 270      -> "6m"
        diffDays < 410      -> "1y"
        diffDays < 630      -> "18m"
        diffDays < 912      -> "2y"
        diffDays < 1278     -> "3y"
        diffDays < 2190     -> "5y"
        else                -> "10y"
    }
}
