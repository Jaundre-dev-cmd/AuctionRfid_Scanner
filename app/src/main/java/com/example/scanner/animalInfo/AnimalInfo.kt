package vet.buffalo.scanner.animalInfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clipScrollableContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private val MaleBlue        = Color(0xFF0D47A1) // Dark Blue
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

private val ActionBarHeight = 74.dp
private val ApproxKeyboardHeight = 280.dp

@Composable
fun ScaleWeightDisplay(
    liveWeight: Double?,
    onWeightChange: (Double?) -> Unit,
    onEnterManually: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasWeight = liveWeight != null && liveWeight > 0
    val label = if (hasWeight) "${liveWeight!!.toInt()} kg" else "Reading…"

    LaunchedEffect(liveWeight) {
        onWeightChange(liveWeight)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = GreenSurface,
        border = BorderStroke(1.dp, Color(0xFFB7DDBB)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(GreenAccent, CircleShape)
                )

                Text(
                    text = "LIVE SCALE",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.7.sp,
                    color = GreenAccent
                )
            }

            Text(
                text = label,
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (hasWeight) GreenAccent else LabelColor
            )

            TextButton(
                onClick = onEnterManually,
                contentPadding = PaddingValues(0.dp)
            ) {
                Text(
                    text = "Enter manually instead",
                    fontSize = 11.sp,
                    color = LabelColor
                )
            }
        }
    }
}

@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    prefillSex: String? = null,
    prefillDob: String? = null,
    prefillPregnant: Boolean? = null,
    prefillNotes: String? = null,
    scannedRfidTag: String = "",
    linkedAnimal: AnimalRecord? = null,
    linkableAnimals: List<AnimalRecord> = emptyList(),
    activeAddTag: Boolean = true,
    activeWeight: Boolean = true,
    activeDob: Boolean = false,
    scaleConnected: Boolean = false,
    liveScaleWeight: Double? = null,
    onSave: (
        visualTagNumber: String?,
        weight: Double?,
        sex: String?,
        dob: String?,
        isPregnant: Boolean?,
        notes: String?,
        animalUuid: String?
    ) -> Unit,
    onSaveWithLinkedAnimal: ((
        visualTagNumber: String?,
        weight: Double?,
        sex: String?,
        dob: String?,
        isPregnant: Boolean?,
        linkedAnimalUuid: String?,
        notes: String?
    ) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var tagText by remember { mutableStateOf(prefillVisualNumber) }

    var weightText by remember {
        mutableStateOf(
            if (prefillWeight != null && prefillWeight > 0) {
                prefillWeight.toInt().toString()
            } else {
                ""
            }
        )
    }

    var selectedSex by remember { mutableStateOf(prefillSex) }
    var selectedAgeLabel by remember { mutableStateOf(dobToAgeLabel(prefillDob)) }
    var calculatedDob by remember { mutableStateOf(prefillDob) }
    var selectedPregnant by remember { mutableStateOf(prefillPregnant) }
    var showCalendar by remember { mutableStateOf(false) }
    var activeField by remember { mutableStateOf<String?>(null) }
    var animalSearch by remember { mutableStateOf("") }
    var notesText by remember { mutableStateOf(prefillNotes ?: "") }

    var useScaleWeight by remember {
        mutableStateOf(scaleConnected && activeWeight && liveScaleWeight != null && liveScaleWeight > 0)
    }

    var manuallyOverridden by remember { mutableStateOf(false) }

    val normalizedScannedRfid = remember(scannedRfidTag) {
        normalizeRfidDigits(scannedRfidTag)
    }

    val autoLinked = remember(linkedAnimal, linkableAnimals, scannedRfidTag) {
        linkedAnimal ?: linkableAnimals.firstOrNull { animal ->
            val rfid = animal.rfidTag ?: return@firstOrNull false
            normalizeRfidDigits(rfid) == normalizedScannedRfid
        }
    }

    var selectedAnimalUuid by remember(autoLinked?.id) {
        mutableStateOf(autoLinked?.id)
    }

    val selectedAnimal = remember(selectedAnimalUuid, linkableAnimals) {
        linkableAnimals.firstOrNull { it.id == selectedAnimalUuid }
    }

    val linkCandidates = remember(linkableAnimals, normalizedScannedRfid) {
        linkableAnimals
            .filter { animal ->
                val rfid = animal.rfidTag
                rfid.isNullOrBlank() || normalizeRfidDigits(rfid) != normalizedScannedRfid
            }
            .sortedBy { (it.visualTag ?: it.name ?: it.id).lowercase() }
    }

    val scrollState = rememberScrollState()
    val keyboardVisible = activeField != null
    val isRescan = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null

    // Guards the sex/dob scroll effects so they do NOT fire during initial load.
    // Set to true after a short delay in LaunchedEffect(Unit), by which time all
    // initial-fill effects have already run without triggering unwanted scrolls.
    var scrollEffectsEnabled by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        activeField = when {
            isRescan -> null
            activeAddTag -> "tag"
            activeWeight -> "weight"
            else -> null
        }
        // Give all initial-fill LaunchedEffects time to run first, then scroll
        // to the top so the user always sees the beginning of the form.
        kotlinx.coroutines.delay(150)
        scrollState.scrollTo(0)
        scrollEffectsEnabled = true
    }

    LaunchedEffect(autoLinked?.id) {
        if (selectedAnimalUuid == null) {
            selectedAnimalUuid = autoLinked?.id
        }
    }

    LaunchedEffect(selectedAnimalUuid, linkableAnimals) {
        val animal = linkableAnimals.firstOrNull { it.id == selectedAnimalUuid }
            ?: return@LaunchedEffect

        if (!animal.visualTag.isNullOrBlank()) {
            tagText = animal.visualTag!!
        }

        if (animal.sex != null) {
            selectedSex = animal.sex
        }

        if (!animal.dateOfBirth.isNullOrBlank()) {
            calculatedDob = animal.dateOfBirth
            selectedAgeLabel = dobToAgeLabel(animal.dateOfBirth)
        }

        if (!animal.notes.isNullOrBlank()) {
            notesText = animal.notes
        }
    }

    LaunchedEffect(liveScaleWeight) {
        if (
            scaleConnected &&
            activeWeight &&
            !manuallyOverridden &&
            liveScaleWeight != null &&
            liveScaleWeight > 0 &&
            weightText.isEmpty()
        ) {
            useScaleWeight = true
        }
    }

    LaunchedEffect(selectedSex) {
        if (!scrollEffectsEnabled) return@LaunchedEffect
        if (selectedSex == "F") {
            kotlinx.coroutines.delay(200)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    LaunchedEffect(calculatedDob) {
        if (!scrollEffectsEnabled) return@LaunchedEffect
        if (calculatedDob != null) {
            kotlinx.coroutines.delay(120)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    LaunchedEffect(showCalendar) {
        if (!scrollEffectsEnabled) return@LaunchedEffect
        if (showCalendar) {
            kotlinx.coroutines.delay(200)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    LaunchedEffect(activeField) {
        when (activeField) {
            "notes" -> {
                kotlinx.coroutines.delay(150)
                // Scroll to a position that keeps the notes field visible but not at the very top.
                // We back off from maxValue by about 120dp to keep it in a better typing position.
                val density = context.resources.displayMetrics.density
                val backOffPx = (120 * density).toInt()
                scrollState.animateScrollTo((scrollState.maxValue - backOffPx).coerceAtLeast(0))
            }

            "animal" -> {
                /*
                 * Do NOT scroll to maxValue here.
                 *
                 * The link-animal field is near the top of the form. Scrolling to the
                 * bottom pushes the active search box down behind the custom keyboard,
                 * which makes the typed text difficult to see. Keeping the scroll near
                 * the top keeps the search input and dropdown visible above the keyboard.
                 */
                kotlinx.coroutines.delay(120)
                scrollState.animateScrollTo(0)
            }
        }
    }

    fun closeKeyboard() {
        activeField = null
        animalSearch = ""
    }

    fun save() {
        closeKeyboard()

        val visualTag = tagText.trim().ifBlank { null }
        val weight = weightText.toDoubleOrNull()?.takeIf { it > 0.0 }
        val notes = notesText.trim().ifBlank { null }

        if (onSaveWithLinkedAnimal != null) {
            onSaveWithLinkedAnimal(
                visualTag,
                weight,
                selectedSex,
                calculatedDob,
                selectedPregnant,
                selectedAnimalUuid,
                notes
            )
        } else {
            onSave(
                visualTag,
                weight,
                selectedSex,
                calculatedDob,
                selectedPregnant,
                notes,
                selectedAnimalUuid
            )
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PageBg)
    ) {
        Column(
            modifier = Modifier.fillMaxSize()
        ) {
            TopCloseBar(
                onClose = {
                    closeKeyboard()
                    onDismiss()
                }
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 16.dp)
                    .padding(
                        top = 14.dp,
                        bottom = if (keyboardVisible) {
                            ApproxKeyboardHeight + 8.dp
                        } else {
                            ActionBarHeight + 22.dp
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = CardBg,
                    border = BorderStroke(1.dp, Color(0xFFE2E6EA)),
                    shadowElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            FlatInputField(
                                value = tagText,
                                label = "TAG",
                                hint = "e.g. ZA001",
                                isActive = activeField == "tag",
                                onClick = {
                                    activeField = "tag"
                                    animalSearch = ""
                                    showCalendar = false
                                },
                                modifier = Modifier.weight(1f),
                                height = 50.dp,
                                cornerRadius = 12.dp
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                FlatInputField(
                                    value = weightText,
                                    label = "WEIGHT",
                                    hint = "kg",
                                    isActive = activeField == "weight",
                                    onClick = {
                                        activeField = "weight"
                                        animalSearch = ""
                                        showCalendar = false
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    height = 50.dp,
                                    cornerRadius = 12.dp
                                )

                                if (scaleConnected && activeWeight) {
                                    val hasReading = liveScaleWeight != null && liveScaleWeight > 0

                                    Button(
                                        onClick = {
                                            if (hasReading) {
                                                weightText = liveScaleWeight!!.toInt().toString()
                                                useScaleWeight = true
                                                manuallyOverridden = false
                                                activeField = null
                                            }
                                        },
                                        enabled = hasReading,
                                        shape = RoundedCornerShape(10.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = GreenAccent,
                                            disabledContainerColor = Color(0xFFB2DFDB)
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 6.dp)
                                            .height(32.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.MonitorWeight,
                                            contentDescription = null,
                                            modifier = Modifier.size(13.dp)
                                        )

                                        Spacer(Modifier.width(5.dp))

                                        Text(
                                            text = if (hasReading) "Use scale" else "Waiting…",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }

                        AnimalDropdownField(
                            selectedAnimal = selectedAnimal,
                            animals = linkCandidates,
                            searchQuery = animalSearch,
                            expanded = activeField == "animal",
                            onOpen = {
                                activeField = "animal"
                                animalSearch = ""
                                showCalendar = false
                            },
                            onSearchChange = { value ->
                                animalSearch = value
                            },
                            onSelectAnimal = { uuid ->
                                selectedAnimalUuid = uuid
                                animalSearch = ""
                                activeField = null
                            },
                            onClear = {
                                selectedAnimalUuid = null
                                animalSearch = ""
                                activeField = null
                            }
                        )

                        if (scaleConnected && activeWeight && useScaleWeight) {
                            ScaleWeightDisplay(
                                liveWeight = liveScaleWeight,
                                onWeightChange = { value ->
                                    if (value != null && value > 0) {
                                        weightText = value.toInt().toString()
                                    }
                                },
                                onEnterManually = {
                                    useScaleWeight = false
                                    manuallyOverridden = true
                                    activeField = "weight"
                                }
                            )
                        }

                        SectionLabel("SEX")

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            ToggleChip(
                                label = "♂  Male",
                                selected = selectedSex == "M",
                                selColor = MaleBlue,
                                selBg = MaleBlue,
                                modifier = Modifier.weight(1f),
                                height = 46.dp,
                                onClick = {
                                    selectedSex = if (selectedSex == "M") null else "M"
                                    selectedPregnant = null
                                }
                            )

                            ToggleChip(
                                label = "♀  Female",
                                selected = selectedSex == "F",
                                selColor = PinkAccent,
                                selBg = PinkSurface,
                                modifier = Modifier.weight(1f),
                                height = 46.dp,
                                onClick = {
                                    selectedSex = if (selectedSex == "F") null else "F"
                                    if (selectedSex != "F") {
                                        selectedPregnant = null
                                    }
                                }
                            )
                        }

                        AnimatedVisibility(
                            visible = selectedSex == "F",
                            enter = expandVertically(tween(260)) + fadeIn(tween(260)),
                            exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SectionLabel("PREGNANCY")

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    ToggleChip(
                                        label = "Pregnant",
                                        selected = selectedPregnant == true,
                                        selColor = GreenAccent,
                                        selBg = GreenSurface,
                                        modifier = Modifier.weight(1f),
                                        height = 44.dp,
                                        onClick = {
                                            selectedPregnant =
                                                if (selectedPregnant == true) null else true
                                        },
                                        leadingIcon = Icons.Default.CheckCircle
                                    )

                                    ToggleChip(
                                        label = "Not Pregnant",
                                        selected = selectedPregnant == false,
                                        selColor = OrangeAccent,
                                        selBg = OrangeSurface,
                                        modifier = Modifier.weight(1f),
                                        height = 44.dp,
                                        onClick = {
                                            selectedPregnant =
                                                if (selectedPregnant == false) null else false
                                        },
                                        leadingIcon = Icons.Default.Cancel
                                    )
                                }
                            }
                        }

                        SectionLabel("APPROX. AGE")

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            approxAgeOptions.take(6).forEach { option ->
                                val selected = selectedAgeLabel == option.label

                                Box(
                                    modifier = Modifier
                                        .height(40.dp)
                                        .widthIn(min = 54.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(
                                            if (selected) TealPrimary else Color(0xFFF7F8F9)
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (selected) TealPrimary else Color(0xFFE0E4E8),
                                            shape = RoundedCornerShape(11.dp)
                                        )
                                        .clickable {
                                            activeField = null

                                            if (selected) {
                                                selectedAgeLabel = null
                                                calculatedDob = null
                                            } else {
                                                selectedAgeLabel = option.label
                                                calculatedDob = calculateDob(option)
                                            }

                                            showCalendar = false
                                        }
                                        .padding(horizontal = 13.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = option.label,
                                        fontSize = 14.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) Color.White else TextPrimary
                                    )
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = calculatedDob != null,
                            enter = expandVertically(tween(260)) + fadeIn(tween(260)),
                            exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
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
                                        .clickable {
                                            activeField = null
                                            animalSearch = ""
                                            showCalendar = !showCalendar
                                        }
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text(
                                            text = "Est. Date of Birth",
                                            fontSize = 10.sp,
                                            color = LabelColor
                                        )

                                        Spacer(Modifier.height(2.dp))

                                        Text(
                                            text = calculatedDob ?: "",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TealPrimary
                                        )
                                    }

                                    Icon(
                                        imageVector = if (showCalendar) Icons.Default.ExpandLess else Icons.Default.Edit,
                                        contentDescription = null,
                                        tint = TealPrimary,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }

                                AnimatedVisibility(
                                    visible = showCalendar,
                                    enter = expandVertically(tween(260)) + fadeIn(tween(260)),
                                    exit = shrinkVertically(tween(200)) + fadeOut(tween(160))
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = CardBg,
                                        shadowElevation = 3.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        CustomCalendar(
                                            initialDate = calculatedDob,
                                            onDateSelected = { date ->
                                                calculatedDob = date
                                                selectedAgeLabel = dobToAgeLabel(date)
                                                showCalendar = false
                                            },
                                            onDismiss = {
                                                showCalendar = false
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        SectionLabel("NOTES")

                        NotesInputField(
                            value = notesText,
                            isActive = activeField == "notes",
                            onClick = {
                                activeField = "notes"
                                animalSearch = ""
                                showCalendar = false
                            }
                        )
                    }
                }
            }
        }

        BottomDock(
            keyboardVisible = keyboardVisible,
            activeField = activeField,
            onKeyPress = { key ->
                when (activeField) {
                    "tag" -> tagText += key

                    "animal" -> animalSearch += key

                    "weight" -> {
                        if (key == "." && weightText.contains(".")) {
                            return@BottomDock
                        }

                        weightText += key
                    }

                    "notes" -> notesText += key
                }
            },
            onBackspace = {
                when (activeField) {
                    "tag" -> {
                        if (tagText.isNotEmpty()) {
                            tagText = tagText.dropLast(1)
                        }
                    }

                    "animal" -> {
                        if (animalSearch.isNotEmpty()) {
                            animalSearch = animalSearch.dropLast(1)
                        }
                    }

                    "weight" -> {
                        if (weightText.isNotEmpty()) {
                            weightText = weightText.dropLast(1)
                        }
                    }

                    "notes" -> {
                        if (notesText.isNotEmpty()) {
                            notesText = notesText.dropLast(1)
                        }
                    }
                }
            },
            onKeyboardDone = {
                closeKeyboard()
            },
            onCancel = {
                closeKeyboard()
                onDismiss()
            },
            onSave = {
                save()
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun TopCloseBar(
    onClose: () -> Unit
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(CardBg)
                .height(52.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color(0xFF777C82),
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        HorizontalDivider(
            color = Color(0xFFE8EBEE),
            thickness = 1.dp
        )
    }
}

@Composable
private fun BottomDock(
    keyboardVisible: Boolean,
    activeField: String?,
    onKeyPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onKeyboardDone: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    // The keyboard floats as an overlay in front of the Save/Cancel bar.
    // The Save/Cancel bar is always at the same fixed position — it never moves.
    Box(modifier = modifier.fillMaxWidth()) {

        // ── Save / Cancel bar — always fixed at the bottom ───────────────────
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            HorizontalDivider(color = Color(0xFFE8EBEE), thickness = 1.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CardBg)
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onCancel,
                    modifier = Modifier.weight(0.85f).height(52.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = LabelColor)
                ) {
                    Text("Cancel", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
                Button(
                    onClick = onSave,
                    modifier = Modifier.weight(1.6f).height(52.dp),
                    shape = RoundedCornerShape(13.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = TealPrimary)
                ) {
                    Text("Save", fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // ── Keyboard — slides up and sits IN FRONT of the Save/Cancel bar ────
        AnimatedVisibility(
            visible = keyboardVisible,
            enter = slideInVertically(
                animationSpec = tween(200),
                initialOffsetY = { it }
            ) + fadeIn(tween(150)),
            exit = slideOutVertically(
                animationSpec = tween(180),
                targetOffsetY = { it }
            ) + fadeOut(tween(120)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
        ) {
            Surface(
                color = Color(0xFFECEFF1),
                shadowElevation = 16.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                CustomKeyboard(
                    visible = true,
                    mode = if (activeField == "weight") KeyboardMode.NUMERIC else KeyboardMode.ALPHA,
                    onKeyPress = onKeyPress,
                    onBackspace = onBackspace,
                    onDone = onKeyboardDone
                )
            }
        }
    }
}

// ── RFID ↔ animal linking ─────────────────────────────────────────────────────

internal fun normalizeRfidDigits(tag: String): String {
    val digits = tag.filter { it.isDigit() }.ifBlank { tag.trim() }
    // FDX-B: scanner may drop the leading '0' (15 digits) while the API keeps it (16 digits).
    // Normalise both to 15 digits so they always compare equal.
    return if (digits.length == 16 && digits.startsWith("0")) digits.drop(1) else digits
}

@Composable
private fun AnimalDropdownField(
    selectedAnimal: AnimalRecord?,
    animals: List<AnimalRecord>,
    searchQuery: String,
    expanded: Boolean,
    onOpen: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectAnimal: (String) -> Unit,
    onClear: () -> Unit
) {
    val filtered = remember(animals, searchQuery) {
        if (searchQuery.isBlank()) {
            animals
        } else {
            animals.filter { animal ->
                val label = animalLabel(animal)

                label.contains(searchQuery, ignoreCase = true) ||
                    animal.name?.contains(searchQuery, ignoreCase = true) == true ||
                    animal.visualTag?.contains(searchQuery, ignoreCase = true) == true ||
                    animal.rfidTag?.contains(searchQuery, ignoreCase = true) == true
            }
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth()
    ) {
        SectionLabel("LINK ANIMAL")

        Spacer(Modifier.height(7.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(if (expanded) InputActiveBg else CardBg)
                .border(
                    width = if (expanded) 2.dp else 1.dp,
                    color = if (expanded) TealPrimary else InputBorder,
                    shape = RoundedCornerShape(13.dp)
                )
                .clickable { onOpen() }
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = if (expanded) TealPrimary else LabelColor,
                modifier = Modifier.size(18.dp)
            )

            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                when {
                    expanded -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = searchQuery.ifBlank { "Search tag or animal name" },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Medium,
                                color = if (searchQuery.isBlank()) Color(0xFFB5BBC0) else TextPrimary
                            )

                            Spacer(Modifier.width(3.dp))

                            Box(
                                modifier = Modifier
                                    .width(2.dp)
                                    .height(18.dp)
                                    .background(
                                        TealPrimary,
                                        RoundedCornerShape(1.dp)
                                    )
                            )
                        }
                    }

                    selectedAnimal != null -> {
                        Text(
                            text = animalLabel(selectedAnimal),
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary,
                            maxLines = 1
                        )

                        val sub = animalSubLabel(selectedAnimal)

                        if (sub.isNotBlank()) {
                            Text(
                                text = sub,
                                fontSize = 10.sp,
                                color = LabelColor,
                                maxLines = 1
                            )
                        }
                    }

                    else -> {
                        Text(
                            text = "Select animal to link",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF737982)
                        )
                    }
                }
            }

            if (selectedAnimal != null && !expanded) {
                TextButton(
                    onClick = onClear,
                    contentPadding = PaddingValues(horizontal = 6.dp)
                ) {
                    Text(
                        text = "Clear",
                        fontSize = 12.sp,
                        color = LabelColor
                    )
                }
            } else {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = LabelColor,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(tween(180)) + fadeIn(tween(150)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(120))
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = CardBg,
                border = BorderStroke(1.dp, Color(0xFFE0E4E8)),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 7.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 220.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    when {
                        animals.isEmpty() -> {
                            DropdownEmptyMessage(
                                text = "No animals available. Sync My Animals first."
                            )
                        }

                        filtered.isEmpty() -> {
                            DropdownEmptyMessage(
                                text = "No match for \"$searchQuery\""
                            )
                        }

                        else -> {
                            filtered.take(12).forEachIndexed { index, animal ->
                                AnimalDropdownRow(
                                    animal = animal,
                                    selected = selectedAnimal?.id == animal.id,
                                    onClick = {
                                        onSelectAnimal(animal.id)
                                    }
                                )

                                if (index < filtered.take(12).lastIndex) {
                                    HorizontalDivider(
                                        color = Color(0xFFF0F2F4),
                                        thickness = 1.dp,
                                        modifier = Modifier.padding(start = 48.dp)
                                    )
                                }
                            }

                            if (filtered.size > 12) {
                                HorizontalDivider(
                                    color = Color(0xFFF0F2F4),
                                    thickness = 1.dp
                                )

                                Text(
                                    text = "Showing first 12 results. Keep typing to narrow search.",
                                    fontSize = 11.sp,
                                    color = LabelColor,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AnimalDropdownRow(
    animal: AnimalRecord,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) TealSurface else CardBg)
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = if (selected) TealPrimary else Color(0xFFF1F3F4),
            modifier = Modifier.size(28.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Pets,
                    contentDescription = null,
                    tint = if (selected) Color.White else LabelColor,
                    modifier = Modifier.size(15.dp)
                )
            }
        }

        Spacer(Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = animalLabel(animal),
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) TealPrimary else TextPrimary,
                maxLines = 1
            )

            val sub = animalSubLabel(animal)

            if (sub.isNotBlank()) {
                Text(
                    text = sub,
                    fontSize = 11.sp,
                    color = LabelColor,
                    maxLines = 1
                )
            }
        }

        if (selected) {
            Icon(
                imageVector = Icons.Default.Link,
                contentDescription = null,
                tint = TealPrimary,
                modifier = Modifier.size(17.dp)
            )
        }
    }
}

@Composable
private fun DropdownEmptyMessage(
    text: String
) {
    Text(
        text = text,
        fontSize = 13.sp,
        color = LabelColor,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
    )
}

private fun animalSubLabel(animal: AnimalRecord): String = buildList {
    if (!animal.visualTag.isNullOrBlank() && !animal.name.isNullOrBlank()) {
        add("Tag: ${animal.visualTag}")
    }

    animal.species?.let { add(it) }

    animal.sex?.let {
        add(
            when (it) {
                "M" -> "Male"
                "F" -> "Female"
                else -> it
            }
        )
    }

    if (!animal.dateOfBirth.isNullOrBlank()) {
        add("DOB: ${animal.dateOfBirth}")
    }

    if (animal.rfidTag.isNullOrBlank()) {
        add("No RFID")
    } else {
        add("RFID linked")
    }
}.joinToString(" · ")

private fun animalLabel(animal: AnimalRecord): String {
    val externalTag = animal.visualTag?.takeIf { it.isNotBlank() }
    val name = animal.name?.takeIf { it.isNotBlank() }

    return when {
        externalTag != null && name != null -> "$externalTag · $name"
        externalTag != null -> externalTag
        name != null -> name
        else -> "Animal ${animal.animalId ?: animal.id.take(8)}"
    }
}

// ── Labels ────────────────────────────────────────────────────────────────────

@Composable
private fun SectionLabel(
    text: String
) {
    Text(
        text = text,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = LabelColor,
        modifier = Modifier.padding(start = 2.dp)
    )
}

// ── Inputs ────────────────────────────────────────────────────────────────────

@Composable
private fun FlatInputField(
    value: String,
    label: String,
    hint: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 50.dp,
    cornerRadius: androidx.compose.ui.unit.Dp = 10.dp
) {
    Column(
        modifier = modifier
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            color = if (isActive) TealPrimary else LabelColor,
            modifier = Modifier.padding(bottom = 5.dp, start = 2.dp)
        )

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .clip(RoundedCornerShape(cornerRadius))
                .background(if (isActive) InputActiveBg else CardBg)
                .border(
                    width = if (isActive) 2.dp else 1.dp,
                    color = if (isActive) TealPrimary else InputBorder,
                    shape = RoundedCornerShape(cornerRadius)
                )
                .clickable { onClick() }
                .padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = hint,
                        color = Color(0xFFCCCCCC),
                        fontSize = 15.sp
                    )
                } else {
                    Text(
                        text = value,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextPrimary
                    )
                }

                if (isActive) {
                    Spacer(Modifier.width(2.dp))

                    Box(
                        modifier = Modifier
                            .width(2.dp)
                            .height(20.dp)
                            .background(
                                TealPrimary,
                                RoundedCornerShape(1.dp)
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun NotesInputField(
    value: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (isActive) InputActiveBg else CardBg)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) TealPrimary else InputBorder,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        contentAlignment = Alignment.TopStart
    ) {
        if (value.isEmpty() && !isActive) {
            Text(
                text = "Add notes…",
                color = Color(0xFFCCCCCC),
                fontSize = 15.sp
            )
        } else {
            Text(
                text = buildAnnotatedString {
                    append(value)
                    if (isActive) {
                        withStyle(style = SpanStyle(color = TealPrimary, fontWeight = FontWeight.Bold)) {
                            append("|")
                        }
                    }
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Normal,
                color = TextPrimary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

// ── Chips ─────────────────────────────────────────────────────────────────────

@Composable
private fun ToggleChip(
    label: String,
    selected: Boolean,
    selColor: Color,
    selBg: Color,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 50.dp,
    onClick: () -> Unit,
    leadingIcon: ImageVector? = null
) {
    Box(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) selBg else MutedBg)
            .border(
                width = 1.dp,
                color = if (selected) selColor.copy(alpha = 0.35f) else Color.Transparent,
                shape = RoundedCornerShape(12.dp)
            )
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIcon != null) {
                Icon(
                    imageVector = leadingIcon,
                    contentDescription = null,
                    tint = if (selected) selColor else LabelColor,
                    modifier = Modifier.size(16.dp)
                )

                Spacer(Modifier.width(6.dp))
            }

            Text(
                text = label,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) selColor else TextPrimary
            )
        }
    }
}

// ── Approx. Age helpers ───────────────────────────────────────────────────────

private data class AgeOption(
    val label: String,
    val weeks: Int = 0,
    val months: Int = 0,
    val years: Int = 0
)

private val approxAgeOptions = listOf(
    AgeOption("1w", weeks = 1),
    AgeOption("1m", months = 1),
    AgeOption("6m", months = 6),
    AgeOption("1y", years = 1),
    AgeOption("18m", months = 18),
    AgeOption("2y", years = 2),
    AgeOption("3y", years = 3),
    AgeOption("5y", years = 5),
    AgeOption("10y", years = 10)
)

private val dobFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

private fun calculateDob(
    option: AgeOption
): String {
    val cal = Calendar.getInstance()

    if (option.years > 0) {
        cal.add(Calendar.YEAR, -option.years)
    }

    if (option.months > 0) {
        cal.add(Calendar.MONTH, -option.months)
    }

    if (option.weeks > 0) {
        cal.add(Calendar.WEEK_OF_YEAR, -option.weeks)
    }

    return dobFormat.format(cal.time)
}

private fun dobToAgeLabel(
    dob: String?
): String? {
    if (dob == null) {
        return null
    }

    val parsed = try {
        dobFormat.parse(dob)
    } catch (_: Exception) {
        null
    } ?: try {
        SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).parse(dob)
    } catch (_: Exception) {
        null
    } ?: return null

    val diffDays = (
        (System.currentTimeMillis() - parsed.time) /
            (1000L * 60 * 60 * 24)
        ).toInt()

    return when {
        diffDays < 14 -> "1w"
        diffDays < 90 -> "1m"
        diffDays < 270 -> "6m"
        diffDays < 410 -> "1y"
        diffDays < 630 -> "18m"
        diffDays < 912 -> "2y"
        diffDays < 1278 -> "3y"
        diffDays < 2190 -> "5y"
        else -> "10y"
    }
}