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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.data.AnimalRecord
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
 * Displays the live weight coming from a connected BLE scale.
 *
 * Drop this anywhere you need a weight field — it handles its own display and
 * notifies the parent of every new reading via [onWeightChange]. The user can
 * tap "Enter manually" to switch to typed input instead.
 *
 * @param liveWeight      Latest weight from scale in kg (e.g. 385.5). Null = waiting for reading.
 * @param onWeightChange  Called with the current weight value whenever it updates.
 * @param onEnterManually Called when user wants to type the weight themselves.
 * @param modifier        Standard Compose modifier.
 */
@Composable
fun ScaleWeightDisplay(
    liveWeight:      Double?,
    onWeightChange:  (Double?) -> Unit,
    onEnterManually: () -> Unit,
    modifier:        Modifier = Modifier
) {
    val hasWeight = liveWeight != null && liveWeight > 0
    val label     = if (hasWeight) "${liveWeight!!.toInt()} kg" else "Reading…"

    LaunchedEffect(liveWeight) {
        onWeightChange(liveWeight)
    }

    Surface(
        shape    = RoundedCornerShape(12.dp),
        color    = GreenSurface,
        border   = BorderStroke(2.dp, GreenAccent),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier            = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment    = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(GreenAccent, CircleShape)
                )
                Text(
                    text          = "LIVE FROM SCALE",
                    fontSize      = 10.sp,
                    fontWeight    = FontWeight.Bold,
                    letterSpacing = 0.8.sp,
                    color         = GreenAccent
                )
            }

            Text(
                text       = label,
                fontSize   = 36.sp,
                fontWeight = FontWeight.ExtraBold,
                color      = if (hasWeight) GreenAccent else LabelColor
            )

            TextButton(
                onClick        = onEnterManually,
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    "Enter manually instead",
                    fontSize = 11.sp,
                    color    = LabelColor
                )
            }
        }
    }
}

/**
 * Full-screen tag entry overlay — flat, no section boxes, no header bar.
 *
 * When [scaleConnected] is true and [activeWeight] is true, [ScaleWeightDisplay]
 * is shown instead of the manual weight field and auto-fills the weight from the
 * live scale reading. The user can still tap "Enter manually" to type instead.
 */
@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    prefillSex: String? = null,
    prefillDob: String? = null,
    prefillPregnant: Boolean? = null,
    /** Electronic RFID read from the scanner (not the visual ear number). */
    scannedRfidTag: String = "",
    /** Animal already associated with this RFID in the local farm cache, if any. */
    linkedAnimal: AnimalRecord? = null,
    /** Animals on the selected farm that can be linked to this RFID. */
    linkableAnimals: List<AnimalRecord> = emptyList(),
    activeAddTag: Boolean = true,
    activeWeight: Boolean = true,
    activeDob: Boolean = false,
    scaleConnected: Boolean = false,
    liveScaleWeight: Double? = null,
    onSave: (visualTagNumber: String?, weight: Double?, sex: String?, dob: String?, isPregnant: Boolean?) -> Unit,
    onSaveWithLinkedAnimal: ((
        visualTagNumber: String?,
        weight: Double?,
        sex: String?,
        dob: String?,
        isPregnant: Boolean?,
        linkedAnimalUuid: String?
    ) -> Unit)? = null,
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

    // True while the weight field is being auto-filled from the live scale.
    // Flips to false when the user taps "Enter manually".
    var useScaleWeight      by remember {
        mutableStateOf(scaleConnected && activeWeight && liveScaleWeight != null && liveScaleWeight > 0)
    }
    // Set to true when the user chooses to type manually — stops the scale from
    // overriding their typed value with new readings.
    var manuallyOverridden  by remember { mutableStateOf(false) }

    val showAnimalLinking = scannedRfidTag.isNotBlank()
    val normalizedScannedRfid = remember(scannedRfidTag) { normalizeRfidDigits(scannedRfidTag) }
    val autoLinked = remember(linkedAnimal, linkableAnimals, scannedRfidTag) {
        linkedAnimal ?: linkableAnimals.firstOrNull { animal ->
            val rfid = animal.rfidTag ?: return@firstOrNull false
            normalizeRfidDigits(rfid) == normalizedScannedRfid
        }
    }
    var selectedAnimalUuid by remember(autoLinked?.id) { mutableStateOf(autoLinked?.id) }
    LaunchedEffect(autoLinked?.id) {
        if (selectedAnimalUuid == null) selectedAnimalUuid = autoLinked?.id
    }
    LaunchedEffect(selectedAnimalUuid, linkableAnimals) {
        val animal = linkableAnimals.firstOrNull { it.id == selectedAnimalUuid } ?: return@LaunchedEffect
        if (tagText.isBlank() && !animal.visualTag.isNullOrBlank()) tagText = animal.visualTag!!
        if (selectedSex == null && animal.sex != null) selectedSex = animal.sex
        if (calculatedDob == null && !animal.dateOfBirth.isNullOrBlank()) {
            calculatedDob = animal.dateOfBirth
            selectedAgeLabel = dobToAgeLabel(animal.dateOfBirth)
        }
    }
    val linkCandidates = remember(linkableAnimals, normalizedScannedRfid) {
        linkableAnimals
            .filter { animal ->
                val rfid = animal.rfidTag
                rfid.isNullOrBlank() || normalizeRfidDigits(rfid) != normalizedScannedRfid
            }
            .sortedBy { (it.visualTag ?: it.name ?: it.id).lowercase() }
    }
    val selectedAnimal = remember(selectedAnimalUuid, linkableAnimals) {
        linkableAnimals.firstOrNull { it.id == selectedAnimalUuid }
    }

    // When a live reading arrives and the user hasn't manually overridden,
    // automatically switch to scale mode (catches the case where the dialog
    // opened before the first weight packet arrived from the scale).
    LaunchedEffect(liveScaleWeight) {
        if (scaleConnected && activeWeight && !manuallyOverridden &&
            liveScaleWeight != null && liveScaleWeight > 0 && weightText.isEmpty()) {
            useScaleWeight = true
        }
    }

    val scrollState = rememberScrollState()
    val isRescan    = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null

    // Auto-focus on first open: pick the keyboard for whichever function is active.
    //  - Add Tag selected → focus the TAG field for new scans.
    //  - Weight-only selected → focus WEIGHT, even when prefilled from local history.
    //    The old value stays visible; the user can backspace/delete it before typing.
    //  - Otherwise leave nothing focused (user can still tap any field).
    LaunchedEffect(Unit) {
        activeField = when {
            isRescan     -> null                              // existing tag — don't auto-open any keyboard
            activeAddTag -> "tag"                            // new tag + Add Tag mode → focus TAG
            activeWeight -> "weight"                         // new tag + Weight mode → focus WEIGHT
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
        val visualTag = tagText.trim().ifBlank { null }
        val weight = weightText.toDoubleOrNull()?.takeIf { it > 0.0 }
        if (onSaveWithLinkedAnimal != null) {
            onSaveWithLinkedAnimal(visualTag, weight, selectedSex, calculatedDob, selectedPregnant, selectedAnimalUuid)
        } else {
            onSave(visualTag, weight, selectedSex, calculatedDob, selectedPregnant)
        }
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

                if (showAnimalLinking) {
                    AnimalRfidLinkSection(
                        scannedRfidTag      = scannedRfidTag,
                        selectedAnimal      = selectedAnimal,
                        linkCandidates      = linkCandidates,
                        onSelectAnimal      = { selectedAnimalUuid = it },
                        onUnlink            = { selectedAnimalUuid = null }
                    )
                }

                // ── Tag + Weight ──────────────────────────────────────────────
                Row(
                    modifier              = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment     = Alignment.Top
                ) {
                    FlatInputField(
                        value    = tagText,
                        label    = "TAG",
                        hint     = "e.g. ZA001",
                        isActive = activeField == "tag",
                        onClick  = { activeField = "tag" },
                        modifier = Modifier.weight(1f)
                    )

                    Column(modifier = Modifier.weight(1f)) {
                        FlatInputField(
                            value    = weightText,
                            label    = "WEIGHT (kg)",
                            hint     = "0",
                            isActive = activeField == "weight",
                            onClick  = { activeField = "weight" },
                            modifier = Modifier.fillMaxWidth()
                        )
                        // "Link Weight" button — only shown when scale is connected
                        if (scaleConnected && activeWeight) {
                            val hasReading = liveScaleWeight != null && liveScaleWeight > 0
                            Button(
                                onClick = {
                                    if (hasReading) {
                                        weightText         = liveScaleWeight!!.toInt().toString()
                                        useScaleWeight     = true
                                        manuallyOverridden = false
                                        activeField        = null
                                    }
                                },
                                enabled        = hasReading,
                                shape          = RoundedCornerShape(8.dp),
                                colors         = ButtonDefaults.buttonColors(
                                    containerColor = GreenAccent,
                                    disabledContainerColor = Color(0xFFB2DFDB)
                                ),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                modifier       = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp)
                                    .height(34.dp)
                            ) {
                                Icon(
                                    Icons.Default.MonitorWeight,
                                    contentDescription = null,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    if (hasReading) "Link Weight" else "Waiting…",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                // ── Live weight display (when linked to scale) ─────────────────
                if (scaleConnected && activeWeight && useScaleWeight) {
                    ScaleWeightDisplay(
                        liveWeight     = liveScaleWeight,
                        onWeightChange = { value ->
                            if (value != null && value > 0) weightText = value.toInt().toString()
                        },
                        onEnterManually = {
                            useScaleWeight     = false
                            manuallyOverridden = true
                            activeField        = "weight"
                        }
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
                    // Always close the keyboard on Done — never auto-jump between fields
                    activeField = null
                }
            )
        }
    }
}

// ── RFID ↔ animal linking (farm cache) ────────────────────────────────────────

internal fun normalizeRfidDigits(tag: String): String =
    tag.filter { it.isDigit() }.ifBlank { tag.trim() }

@Composable
private fun AnimalRfidLinkSection(
    scannedRfidTag: String,
    selectedAnimal: AnimalRecord?,
    linkCandidates: List<AnimalRecord>,
    onSelectAnimal: (String) -> Unit,
    onUnlink: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SectionLabel("RFID TAG")
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = MutedBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                scannedRfidTag,
                modifier   = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                fontSize   = 14.sp,
                fontFamily = FontFamily.Monospace,
                color      = TextPrimary
            )
        }

        SectionLabel("LINK TO ANIMAL")
        if (selectedAnimal != null) {
            LinkedAnimalCard(
                animal   = selectedAnimal,
                onUnlink = onUnlink
            )
        } else {
            Text(
                "No animal linked yet. Choose one below to attach this RFID.",
                fontSize = 13.sp,
                color    = LabelColor,
                modifier = Modifier.padding(start = 2.dp)
            )
        }

        if (linkCandidates.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                linkCandidates.take(12).forEach { animal ->
                    val selected = selectedAnimal?.id == animal.id
                    Surface(
                        shape    = RoundedCornerShape(12.dp),
                        color    = if (selected) TealSurface else CardBg,
                        border   = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) TealPrimary else InputBorder
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectAnimal(animal.id) }
                    ) {
                        Row(
                            modifier          = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.Pets,
                                contentDescription = null,
                                tint     = if (selected) TealPrimary else LabelColor,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    animalLabel(animal),
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize   = 15.sp,
                                    color      = TextPrimary
                                )
                                val sub = buildList {
                                    animal.species?.let { add(it) }
                                    animal.sex?.let { add(if (it == "M") "Male" else if (it == "F") "Female" else it) }
                                    if (animal.rfidTag.isNullOrBlank()) add("No RFID")
                                }.joinToString(" · ")
                                if (sub.isNotBlank()) {
                                    Text(sub, fontSize = 12.sp, color = LabelColor)
                                }
                            }
                            if (selected) {
                                Icon(
                                    Icons.Default.Link,
                                    contentDescription = "Linked",
                                    tint     = TealPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        } else if (selectedAnimal == null) {
            Text(
                "No unlinked animals on this farm. Sync animals from My Animals first.",
                fontSize = 12.sp,
                color    = LabelColor
            )
        }
    }
}

@Composable
private fun LinkedAnimalCard(animal: AnimalRecord, onUnlink: () -> Unit) {
    Surface(
        shape  = RoundedCornerShape(12.dp),
        color  = TealSurface,
        border = BorderStroke(2.dp, TealPrimary),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier          = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.Link, null, tint = TealPrimary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    animalLabel(animal),
                    fontWeight = FontWeight.Bold,
                    fontSize   = 15.sp,
                    color      = TealPrimary
                )
                val sub = listOfNotNull(
                    animal.species,
                    animal.rfidTag?.let { "RFID $it" }
                ).joinToString(" · ")
                if (sub.isNotBlank()) {
                    Text(sub, fontSize = 12.sp, color = TextSecondary)
                }
            }
            TextButton(onClick = onUnlink, contentPadding = PaddingValues(horizontal = 8.dp)) {
                Icon(Icons.Default.LinkOff, null, modifier = Modifier.size(16.dp), tint = LabelColor)
                Spacer(Modifier.width(4.dp))
                Text("Unlink", fontSize = 12.sp, color = LabelColor)
            }
        }
    }
}

private fun animalLabel(animal: AnimalRecord): String = when {
    !animal.visualTag.isNullOrBlank() -> animal.visualTag!!
    !animal.name.isNullOrBlank()      -> animal.name!!
    else                              -> "Animal ${animal.animalId ?: animal.id.take(8)}"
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

private val dobFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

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
