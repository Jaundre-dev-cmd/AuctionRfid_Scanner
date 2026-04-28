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
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val TealPrimary   = Color(0xFF2F5B5E)
private val TealSurface   = Color(0xFFE8F4F5)
private val PinkAccent    = Color(0xFFD81B60)
private val PinkSurface   = Color(0xFFFCE4EC)
private val GreenAccent   = Color(0xFF2E7D32)
private val GreenSurface  = Color(0xFFE8F5E9)
private val OrangeAccent  = Color(0xFFE65100)
private val OrangeSurface = Color(0xFFFFF3E0)
private val PageBg        = Color(0xFFF7F9FA)
private val CardBg        = Color(0xFFFFFFFF)
private val LabelColor    = Color(0xFF8A8A8A)
private val InputBorder   = Color(0xFFDDDDDD)
private val InputActiveBg = Color(0xFFF0F8F8)
private val MutedBg       = Color(0xFFF2F2F2)

/**
 * Full-screen tag entry overlay — flat, no section boxes, no header bar.
 */
@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    prefillSex: String? = null,
    prefillDob: String? = null,
    prefillPregnant: Boolean? = null,
    activeAddTag: Boolean = true,
    activeWeight: Boolean = true,
    activeDob: Boolean = false,
    onSave: (visualTagNumber: String?, weight: Double?, sex: String?, dob: String?, isPregnant: Boolean?) -> Unit,
    onDismiss: () -> Unit
) {
    var tagText          by remember { mutableStateOf(prefillVisualNumber) }
    var weightText       by remember {
        mutableStateOf(if (prefillWeight != null && prefillWeight > 0) prefillWeight.toInt().toString() else "")
    }
    var selectedSex      by remember { mutableStateOf(prefillSex) }
    var selectedAgeLabel by remember { mutableStateOf(dobToAgeLabel(prefillDob)) }
    var calculatedDob    by remember { mutableStateOf(prefillDob) }
    var selectedPregnant by remember { mutableStateOf(prefillPregnant) }
    var showCalendar     by remember { mutableStateOf(false) }
    var activeField      by remember { mutableStateOf<String?>(null) }

    val scrollState = rememberScrollState()
    val isRescan    = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null

    // Auto-focus on first open: pick the keyboard for whichever function is active.
    //  - Add Tag selected → focus the TAG field for new scans.
    //  - Weight-only selected → focus WEIGHT, even when prefilled from local history.
    //    The old value stays visible; the user can backspace/delete it before typing.
    //  - Otherwise leave nothing focused (user can still tap any field).
    LaunchedEffect(Unit) {
        activeField = when {
            activeAddTag && !isRescan -> "tag"
            activeWeight -> "weight"
            else         -> null
        }
    }
    LaunchedEffect(selectedSex) {
        if (selectedSex == "F") { kotlinx.coroutines.delay(300); scrollState.animateScrollTo(scrollState.maxValue) }
    }
    LaunchedEffect(calculatedDob) {
        if (calculatedDob != null) { kotlinx.coroutines.delay(200); scrollState.animateScrollTo(scrollState.maxValue) }
    }
    LaunchedEffect(showCalendar) {
        if (showCalendar) { kotlinx.coroutines.delay(300); scrollState.animateScrollTo(scrollState.maxValue) }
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
            .background(PageBg)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {

            // ── Thin close row ────────────────────────────────────────────────
            Row(
                modifier          = Modifier
                    .fillMaxWidth()
                    .background(CardBg)
                    .padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { activeField = null; onDismiss() }) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Close",
                        tint               = LabelColor,
                        modifier           = Modifier.size(20.dp)
                    )
                }
            }
            HorizontalDivider(color = Color(0xFFEEEEEE), thickness = 1.dp)

            // ── Scrollable content ────────────────────────────────────────────
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp)
                    .padding(top = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {

                // ── Tag + Weight ──────────────────────────────────────────────
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    FlatInputField(
                        value    = tagText,
                        label    = "TAG",
                        hint     = "e.g. ZA001",
                        isActive = activeField == "tag",
                        onClick  = { activeField = "tag" },
                        modifier = Modifier.weight(1f)
                    )
                    FlatInputField(
                        value    = weightText,
                        label    = "WEIGHT (kg)",
                        hint     = "0",
                        isActive = activeField == "weight",
                        onClick  = { activeField = "weight" },
                        modifier = Modifier.weight(1f)
                    )
                }

                // ── Sex ───────────────────────────────────────────────────────
                SectionLabel("SEX")
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ToggleChip(
                        label     = "♂  Male",
                        selected  = selectedSex == "M",
                        selColor  = TealPrimary,
                        selBg     = TealSurface,
                        modifier  = Modifier.weight(1f),
                        onClick   = {
                            selectedSex      = if (selectedSex == "M") null else "M"
                            selectedPregnant = null
                        }
                    )
                    ToggleChip(
                        label    = "♀  Female",
                        selected = selectedSex == "F",
                        selColor = PinkAccent,
                        selBg    = PinkSurface,
                        modifier = Modifier.weight(1f),
                        onClick  = {
                            selectedSex      = if (selectedSex == "F") null else "F"
                            if (selectedSex != "F") selectedPregnant = null
                        }
                    )
                }

                // ── Pregnancy (female only) ───────────────────────────────────
                AnimatedVisibility(
                    visible = selectedSex == "F",
                    enter   = expandVertically(tween(320)) + fadeIn(tween(380)),
                    exit    = shrinkVertically(tween(220)) + fadeOut(tween(180))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionLabel("PREGNANCY")
                        Row(
                            modifier              = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ToggleChip(
                                label    = "Pregnant",
                                selected = selectedPregnant == true,
                                selColor = GreenAccent,
                                selBg    = GreenSurface,
                                modifier = Modifier.weight(1f),
                                onClick  = { selectedPregnant = if (selectedPregnant == true) null else true },
                                leadingIcon = Icons.Default.CheckCircle
                            )
                            ToggleChip(
                                label    = "Not Pregnant",
                                selected = selectedPregnant == false,
                                selColor = OrangeAccent,
                                selBg    = OrangeSurface,
                                modifier = Modifier.weight(1f),
                                onClick  = { selectedPregnant = if (selectedPregnant == false) null else false },
                                leadingIcon = Icons.Default.Cancel
                            )
                        }
                    }
                }

                // ── Approx. Age ───────────────────────────────────────────────
                SectionLabel("APPROX. AGE")
                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    approxAgeOptions.forEach { option ->
                        val sel = selectedAgeLabel == option.label
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (sel) TealPrimary else MutedBg)
                                .clickable {
                                    if (sel) {
                                        selectedAgeLabel = null
                                        calculatedDob    = null
                                    } else {
                                        selectedAgeLabel = option.label
                                        calculatedDob    = calculateDob(option)
                                    }
                                    showCalendar = false
                                }
                                .padding(horizontal = 16.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                option.label,
                                fontSize   = 14.sp,
                                fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                                color      = if (sel) Color.White else TextPrimary
                            )
                        }
                    }
                }

                // ── DOB result + optional calendar ────────────────────────────
                AnimatedVisibility(
                    visible = calculatedDob != null,
                    enter   = expandVertically(tween(320)) + fadeIn(tween(380)),
                    exit    = shrinkVertically(tween(220)) + fadeOut(tween(180))
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        // DOB row — tap to open/close calendar
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (showCalendar) TealSurface else CardBg)
                                .border(
                                    width = if (showCalendar) 2.dp else 1.dp,
                                    color = if (showCalendar) TealPrimary else InputBorder,
                                    shape = RoundedCornerShape(12.dp)
                                )
                                .clickable { showCalendar = !showCalendar; activeField = null }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment     = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column {
                                Text(
                                    "Est. Date of Birth",
                                    fontSize = 11.sp,
                                    color    = LabelColor
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    calculatedDob ?: "",
                                    fontSize   = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color      = TealPrimary
                                )
                            }
                            Icon(
                                imageVector        = if (showCalendar) Icons.Default.ExpandLess else Icons.Default.Edit,
                                contentDescription = null,
                                tint               = TealPrimary,
                                modifier           = Modifier.size(18.dp)
                            )
                        }

                        // Inline calendar
                        AnimatedVisibility(
                            visible = showCalendar,
                            enter   = expandVertically(tween(320)) + fadeIn(tween(380)),
                            exit    = shrinkVertically(tween(220)) + fadeOut(tween(180))
                        ) {
                            Surface(
                                shape           = RoundedCornerShape(14.dp),
                                color           = CardBg,
                                shadowElevation = 3.dp,
                                modifier        = Modifier.fillMaxWidth()
                            ) {
                                CustomCalendar(
                                    initialDate    = calculatedDob,
                                    onDateSelected = { date ->
                                        calculatedDob    = date
                                        selectedAgeLabel = dobToAgeLabel(date)
                                        showCalendar     = false
                                    },
                                    onDismiss = { showCalendar = false }
                                )
                            }
                        }
                    }
                }
            }

            // ── Bottom bar ────────────────────────────────────────────────────
            if (activeField == null) {
                HorizontalDivider(color = Color(0xFFEEEEEE), thickness = 1.dp)
                Row(
                    modifier              = Modifier
                        .fillMaxWidth()
                        .background(CardBg)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick  = { onDismiss() },
                        modifier = Modifier.weight(1f).height(48.dp),
                        colors   = ButtonDefaults.textButtonColors(contentColor = LabelColor)
                    ) {
                        Text("Cancel", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    }
                    Button(
                        onClick  = { save() },
                        modifier = Modifier.weight(2f).height(48.dp),
                        shape    = RoundedCornerShape(12.dp),
                        colors   = ButtonDefaults.buttonColors(containerColor = TealPrimary)
                    ) {
                        Text("Save", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // ── Custom keyboard ───────────────────────────────────────────────
            CustomKeyboard(
                visible    = activeField != null,
                mode       = if (activeField == "weight") KeyboardMode.NUMERIC else KeyboardMode.ALPHA,
                onKeyPress = { key ->
                    when (activeField) {
                        "tag"    -> tagText += key
                        "weight" -> {
                            if (key == "." && weightText.contains(".")) return@CustomKeyboard
                            weightText += key
                        }
                    }
                },
                onBackspace = {
                    when (activeField) {
                        "tag"    -> if (tagText.isNotEmpty())    tagText    = tagText.dropLast(1)
                        "weight" -> if (weightText.isNotEmpty()) weightText = weightText.dropLast(1)
                    }
                },
                onDone = {
                    when (activeField) {
                        "tag"    -> activeField = if (activeWeight) "weight" else null
                        "weight" -> activeField = null
                    }
                }
            )
        }
    }
}

// ── Tiny section label ────────────────────────────────────────────────────────

@Composable
private fun SectionLabel(text: String) {
    Text(
        text          = text,
        fontSize      = 11.sp,
        fontWeight    = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color         = LabelColor,
        modifier      = Modifier.padding(start = 2.dp)
    )
}

// ── Flat input field ──────────────────────────────────────────────────────────

@Composable
private fun FlatInputField(
    value    : String,
    label    : String,
    hint     : String,
    isActive : Boolean,
    onClick  : () -> Unit,
    modifier : Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text          = label,
            fontSize      = 11.sp,
            fontWeight    = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color         = if (isActive) TealPrimary else LabelColor,
            modifier      = Modifier.padding(bottom = 5.dp, start = 2.dp)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(if (isActive) InputActiveBg else CardBg)
                .border(
                    width = if (isActive) 2.dp else 1.dp,
                    color = if (isActive) TealPrimary else InputBorder,
                    shape = RoundedCornerShape(10.dp)
                )
                .clickable { onClick() }
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (value.isEmpty()) {
                    Text(hint, color = Color(0xFFCCCCCC), fontSize = 15.sp)
                } else {
                    Text(
                        value,
                        fontSize   = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color      = TextPrimary
                    )
                }
                if (isActive) {
                    Spacer(Modifier.width(1.dp))
                    Box(
                        Modifier
                            .width(2.dp)
                            .height(20.dp)
                            .background(TealPrimary, RoundedCornerShape(1.dp))
                    )
                }
            }
        }
    }
}

// ── Generic toggle chip (sex, pregnancy, age) ─────────────────────────────────

@Composable
private fun ToggleChip(
    label       : String,
    selected    : Boolean,
    selColor    : Color,
    selBg       : Color,
    modifier    : Modifier = Modifier,
    onClick     : () -> Unit,
    leadingIcon : ImageVector? = null
) {
    Box(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) selBg else MutedBg)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment     = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector        = leadingIcon,
                    contentDescription = null,
                    tint               = if (selected) selColor else LabelColor,
                    modifier           = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(6.dp))
            }
            Text(
                text       = label,
                fontSize   = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color      = if (selected) selColor else TextPrimary
            )
        }
    }
}

// ── Approx. Age helpers ───────────────────────────────────────────────────────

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
    if (option.years  > 0) cal.add(Calendar.YEAR,         -option.years)
    if (option.months > 0) cal.add(Calendar.MONTH,        -option.months)
    if (option.weeks  > 0) cal.add(Calendar.WEEK_OF_YEAR, -option.weeks)
    return dobFormat.format(cal.time)
}

private fun dobToAgeLabel(dob: String?): String? {
    if (dob == null) return null
    val parsed = try { dobFormat.parse(dob) } catch (_: Exception) { null }
        ?: try { SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dob) } catch (_: Exception) { null }
        ?: return null
    val diffDays = ((System.currentTimeMillis() - parsed.time) / (1000L * 60 * 60 * 24)).toInt()
    return when {
        diffDays < 14   -> "1w"
        diffDays < 90   -> "1m"
        diffDays < 270  -> "6m"
        diffDays < 410  -> "1y"
        diffDays < 630  -> "18m"
        diffDays < 912  -> "2y"
        diffDays < 1278 -> "3y"
        diffDays < 2190 -> "5y"
        else            -> "10y"
    }
}
