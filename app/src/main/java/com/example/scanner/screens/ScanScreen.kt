@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.History

import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.HourglassBottom
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Vaccines
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.KnownRfidTag
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Intent
import android.location.Location
import android.provider.Settings
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ScanScreen(
    scannedTags: SnapshotStateList<ScannedTag>,
    onDeleteTag: (String) -> Unit = {},
    onEditTag: (ScannedTag) -> Unit = {},
    locationState: State<Location?>,
    manualLocationState: State<Pair<Double, Double>?>,
    onSetManualLocation: (lat: Double, lng: Double) -> Unit,
    onClearManualLocation: () -> Unit,
    scannerReady: Boolean,
    selectedVaccine: String = "",
    activeModes: List<String> = emptyList(),
    onRemoveFunction: (String) -> Unit = {},
    onAddFunction: () -> Unit = {},
    onTriggerScan: () -> Unit = {}
) {
    val listState = rememberLazyListState()
    val gpsLocation = locationState.value
    val manual = manualLocationState.value
    val hasLocation = gpsLocation != null || manual != null
    val context = LocalContext.current
    var showManualLocationDialog by remember { mutableStateOf(false) }

    LaunchedEffect(scannedTags.size) {
        if (scannedTags.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFE9E9E9))) {

        // Active session modes bar — single line with scrollable chips + dropdown menu for overflow
        if (selectedVaccine.isNotBlank() || activeModes.isNotEmpty()) {
            var showDropdown by remember { mutableStateOf(false) }
            val allChips = buildList {
                if (selectedVaccine.isNotBlank()) {
                    add(Pair(selectedVaccine, true)) // true = is vaccine
                }
                activeModes.forEach { mode ->
                    add(Pair(mode, false)) // false = not vaccine
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "Active:",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(end = 2.dp)
                )

                // Show first chip inline, rest hidden with dropdown
                if (allChips.isNotEmpty()) {
                    val (firstLabel, firstIsVaccine) = allChips[0]
                    SessionModeChip(
                        label = firstLabel,
                        icon = if (firstIsVaccine) Icons.Default.Vaccines else null,
                        onRemove = {
                            if (firstIsVaccine) onRemoveFunction(firstLabel)
                            else onRemoveFunction(firstLabel)
                        }
                    )
                }

                // Dropdown toggle if there are more chips or to show all
                if (allChips.size > 1) {
                    Box {
                        IconButton(
                            onClick = { showDropdown = !showDropdown },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                Icons.Default.ExpandMore,
                                contentDescription = "Show all functions",
                                tint = Primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showDropdown,
                            onDismissRequest = { showDropdown = false },
                            modifier = Modifier.background(Color.White)
                        ) {
                            allChips.forEach { (label, isVaccine) ->
                                DropdownMenuItem(
                                    text = { Text(label, fontSize = 13.sp) },
                                    onClick = { },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                onRemoveFunction(label)
                                                showDropdown = false
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Remove",
                                                tint = Color(0xFFC62828),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                // + Add function button
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .background(Primary, CircleShape)
                        .clickable { onAddFunction() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = "Add function",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        }

        if (!hasLocation) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TextButton(onClick = { showManualLocationDialog = true }) {
                    Text("Set location manually", fontSize = 12.sp, color = Primary)
                }
            }
        } else if (manual != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                TextButton(
                    onClick = onClearManualLocation,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Clear manual location", fontSize = 11.sp, color = Primary)
                }
            }
        }
        if (showManualLocationDialog) {
            ManualLocationDialog(
                initialLat = manual?.first,
                initialLng = manual?.second,
                onDismiss = { showManualLocationDialog = false },
                onConfirm = { lat, lng ->
                    onSetManualLocation(lat, lng)
                    showManualLocationDialog = false
                }
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(scannedTags.size, key = { index -> scannedTags[index].id }) { index ->
                val tag = scannedTags[index]
                NumberedTagRow(
                    index = index + 1,
                    tag = tag,
                    selectedVaccine = selectedVaccine,
                    onDelete = { onDeleteTag(tag.id) },
                    onEdit = { onEditTag(tag) }
                )
            }
            if (scannedTags.isEmpty()) {
                item {
                    ScannerReadinessCard(scannerReady = scannerReady)
                }
            }
        }

    }
}

@Composable
private fun ScannerReadinessCard(scannerReady: Boolean) {
    val statusText = if (scannerReady) "Scanning Active" else "Scanner Standby"
    val statusSubText = if (scannerReady) {
        "Press the scan button again to stop scanning"
    } else {
        "Press the scan button once to start scanning"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 40.dp, bottom = 20.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = statusText,
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextPrimary
        )
        Text(
            text = statusSubText,
            fontSize = 13.sp,
            color = TextSecondary,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 20.sp
        )
    }
}

private fun formatTagIdForDisplay(tagId: String): String {
    val digits = tagId.replace(" ", "").filter { it.isDigit() }
    if (digits.length < 4) return digits.ifEmpty { tagId }
    return when {
        digits.length >= 12 -> "${digits.take(3)} ${digits.drop(3).take(6)} ${digits.drop(9)}"
        digits.length >= 9 -> "${digits.take(3)} ${digits.drop(3).take(6)} ${digits.drop(9)}"
        digits.length >= 6 -> "${digits.take(3)} ${digits.drop(3)}"
        else -> "${digits.take(3)} ${digits.drop(3)}"
    }
}

private fun formatScanTime(timestamp: Long): String {
    val date = Date(timestamp)
    val today = Date()
    val dayFormat = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())
    return if (dayFormat.format(date) == dayFormat.format(today)) {
        "Today, " + SimpleDateFormat("h:mm a", Locale.getDefault()).format(date)
    } else {
        SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()).format(date)
    }
}

private fun formatLocation(lat: Double?, lng: Double?): String? {
    if (lat == null || lng == null) return null
    return "%.5f, %.5f".format(lat, lng)
}

@Composable
private fun NumberedTagRow(
    index: Int,
    tag: ScannedTag,
    selectedVaccine: String = "",
    onDelete: () -> Unit = {},
    onEdit: () -> Unit = {}
) {
    val locationText = formatLocation(tag.latitude, tag.longitude)
    val syncColor = when (tag.syncStatus) {
        SyncStatus.SYNCED  -> Color(0xFF2E7D32)
        SyncStatus.FAILED  -> Color(0xFFC62828)
        SyncStatus.PENDING -> Color(0xFFF57F17)
    }
    val syncBgColor = when (tag.syncStatus) {
        SyncStatus.SYNCED  -> Color(0xFFE8F5E9)
        SyncStatus.FAILED  -> Color(0xFFFFEBEE)
        SyncStatus.PENDING -> Color(0xFFFFF8E1)
    }
    val syncLabel = when (tag.syncStatus) {
        SyncStatus.SYNCED  -> "Synced"
        SyncStatus.FAILED  -> "Not Synced"
        SyncStatus.PENDING -> "Syncing..."
    }
    val syncIcon = when (tag.syncStatus) {
        SyncStatus.SYNCED  -> Icons.Default.CheckCircle
        SyncStatus.FAILED  -> Icons.Default.ErrorOutline
        SyncStatus.PENDING -> Icons.Default.HourglassBottom
    }

    Card(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
        ) {
            // ── Row 1: tag name + RFID on left, delete button on right ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    if (!tag.visualTagNumber.isNullOrBlank()) {
                        Text(
                            text = "Tag #${tag.visualTagNumber}",
                            fontSize = 20.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = TextPrimary,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                    Text("RFID", fontSize = 10.sp, color = Primary, fontWeight = FontWeight.Medium)
                    Text(
                        text = tag.tagId.replace(" ", ""),
                        fontSize = if (tag.visualTagNumber.isNullOrBlank()) 15.sp else 12.sp,
                        fontWeight = if (tag.visualTagNumber.isNullOrBlank()) FontWeight.Bold else FontWeight.Normal,
                        color = if (tag.visualTagNumber.isNullOrBlank()) TextPrimary else TextSecondary,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    // ── Sync status pill — left side, below RFID ─────────
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = syncBgColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(syncIcon, null, tint = syncColor, modifier = Modifier.size(12.dp))
                            Text(
                                text = syncLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = syncColor
                            )
                        }
                    }
                }
                // ── Delete button — far right ─────────────────────────────
                IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Delete, "Delete", tint = Color(0xFFB71C1C), modifier = Modifier.size(18.dp))
                }
            }

            // ── Row 2: info badges (vaccine, weight) ──────────────────────
            val hasBadges = selectedVaccine.isNotBlank() || tag.weight != null
            if (hasBadges) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (selectedVaccine.isNotBlank()) {
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFE8F5E9)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Vaccines, null, tint = Color(0xFF388E3C), modifier = Modifier.size(13.dp))
                                Text("Vaccinated", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF388E3C))
                            }
                        }
                    }
                    if (tag.weight != null) {
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFFFF3E0)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.MonitorWeight, null, tint = Color(0xFFE65100), modifier = Modifier.size(13.dp))
                                Text("${"%.1f".format(tag.weight)} kg", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE65100))
                            }
                        }
                    }
                }
            }

            // ── Row 3: time + location ────────────────────────────────────
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Default.AccessTime, null, modifier = Modifier.size(12.dp), tint = TextSecondary)
                    Text(formatScanTime(tag.timestamp), fontSize = 11.sp, color = TextSecondary)
                }
                if (locationText != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Default.LocationOn, null, modifier = Modifier.size(12.dp), tint = TextSecondary)
                        Text(locationText, fontSize = 10.sp, color = TextSecondary)
                    }
                }
            }
        }
    }
}


@Composable
private fun SessionModeChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    onRemove: (() -> Unit)? = null
) {
    androidx.compose.material3.Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        color = androidx.compose.ui.graphics.Color(0xFFE8F0FE)
    ) {
        Row(
            modifier = Modifier.padding(
                start = 8.dp,
                end = if (onRemove != null) 4.dp else 8.dp,
                top = 3.dp,
                bottom = 3.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(11.dp)
                )
            }
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Primary
            )
            if (onRemove != null) {
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .background(Primary, CircleShape)
                        .clickable { onRemove() },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = "Remove",
                        tint = Color.White,
                        modifier = Modifier.size(9.dp)
                    )
                }
            }
        }
    }
}

/**
 * Unified single-tile entry dialog — combines tag number and weight into one screen.
 * Fields are shown conditionally based on which modes are active.
 * Keyboard "Next/→" moves focus from tag number to weight automatically.
 */
@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    showTagNumber: Boolean = true,
    showWeight: Boolean = true,
    onSave: (visualTagNumber: String?, weight: Double?) -> Unit,
    onDismiss: () -> Unit
) {
    var tagText by remember { mutableStateOf(prefillVisualNumber) }
    var weightText by remember { mutableStateOf(prefillWeight?.let { "%.1f".format(it) } ?: "") }
    var weightError by remember { mutableStateOf<String?>(null) }
    val weightFocusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) {
        if (!showTagNumber && showWeight) weightFocusRequester.requestFocus()
    }

    fun save() {
        val w = if (showWeight) weightText.trim().replace(",", ".").let {
            if (it.isBlank()) null else it.toDoubleOrNull()
        } else null
        if (showWeight && weightText.isNotBlank() && w == null) {
            weightError = "Enter a valid number"
            return
        }
        focusManager.clearFocus()
        onSave(if (showTagNumber) tagText.trim().ifBlank { null } else null, w)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = when {
                    showTagNumber && showWeight -> "Tag Details"
                    showTagNumber -> "Tag Number"
                    else -> "Weight"
                },
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                if (showTagNumber) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Tag Number",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        OutlinedTextField(
                            value = tagText,
                            onValueChange = { tagText = it },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = if (showWeight) ImeAction.Next else ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { weightFocusRequester.requestFocus() },
                                onDone = { save() }
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("e.g. 5") }
                        )
                    }
                }
                if (showWeight) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            "Weight (kg)",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        OutlinedTextField(
                            value = weightText,
                            onValueChange = { weightText = it; weightError = null },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Decimal,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { save() }),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(weightFocusRequester),
                            placeholder = { Text("e.g. 385.5") },
                            isError = weightError != null,
                            supportingText = weightError?.let { e -> { Text(e, color = Color(0xFFC62828)) } }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { save() },
                colors = ButtonDefaults.buttonColors(containerColor = Primary)
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}

/**
 * Shown when an RFID tag that already exists in the local master registry is scanned again.
 * Displays the previously stored weight and visual tag number, and lets the user:
 *   - Record Again   — sync the tag to the buffer with the existing (previous) data.
 *   - Update Weight  — enter a new weight before syncing.
 *   - Cancel         — dismiss without recording.
 */
@Composable
fun DuplicateTagDialog(
    knownTag: KnownRfidTag,
    onRecordAgain: () -> Unit,
    onRecordWithNewWeight: (Double?) -> Unit,
    onCancel: () -> Unit
) {
    var showWeightInput by remember { mutableStateOf(false) }
    var weightText by remember { mutableStateOf(knownTag.weight?.let { "%.1f".format(it) } ?: "") }
    var weightError by remember { mutableStateOf<String?>(null) }

    val lastScannedDate = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault())
        .format(Date(knownTag.lastScannedAt))

    AlertDialog(
        onDismissRequest = onCancel,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.History,
                    contentDescription = null,
                    tint = Color(0xFFE65100),
                    modifier = Modifier.size(22.dp)
                )
                Text("Previously Scanned", fontWeight = FontWeight.Bold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFFFF3E0)) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (!knownTag.visualTagNumber.isNullOrBlank()) {
                            Text(
                                text = "Tag #${knownTag.visualTagNumber}",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = TextPrimary
                            )
                        }
                        Text(
                            text = "RFID: ${knownTag.tagId}",
                            fontSize = 12.sp,
                            color = TextSecondary
                        )
                        if (knownTag.weight != null) {
                            Text(
                                text = "Previous weight: ${"%.1f".format(knownTag.weight)} kg",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFFE65100)
                            )
                        } else {
                            Text(
                                text = "No weight recorded yet",
                                fontSize = 13.sp,
                                color = TextSecondary
                            )
                        }
                        Text(
                            text = "Last scanned: $lastScannedDate",
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }

                if (showWeightInput) {
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it; weightError = null },
                        label = { Text("New weight (kg)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        isError = weightError != null,
                        placeholder = { Text("e.g. 385.5") },
                        supportingText = weightError?.let { e -> { Text(e, color = Color(0xFFC62828)) } }
                    )
                } else {
                    Text(
                        text = "This animal was scanned before. Record it again with the same data, or update the weight first.",
                        fontSize = 11.sp,
                        color = TextSecondary
                    )
                    TextButton(
                        onClick = { showWeightInput = true },
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("Update Weight →", fontSize = 12.sp, color = Primary)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (showWeightInput) {
                        val weight = weightText.trim().replace(",", ".")
                            .let { if (it.isBlank()) null else it.toDoubleOrNull() }
                        if (weightText.isNotBlank() && weight == null) {
                            weightError = "Enter a valid number"
                            return@Button
                        }
                        onRecordWithNewWeight(weight)
                    } else {
                        onRecordAgain()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Primary)
            ) {
                Text(if (showWeightInput) "Save & Record" else "Record Again")
            }
        },
        dismissButton = {
            TextButton(
                onClick = if (showWeightInput) {
                    { showWeightInput = false; weightError = null }
                } else {
                    onCancel
                }
            ) {
                Text(if (showWeightInput) "Back" else "Cancel", color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ManualLocationDialog(
    initialLat: Double?,
    initialLng: Double?,
    onDismiss: () -> Unit,
    onConfirm: (lat: Double, lng: Double) -> Unit
) {
    var latText by remember(initialLat) { mutableStateOf(initialLat?.toString() ?: "") }
    var lngText by remember(initialLng) { mutableStateOf(initialLng?.toString() ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Set location manually") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Enter coordinates when GPS is unavailable.", fontSize = 13.sp, color = TextSecondary)
                OutlinedTextField(
                    value = latText,
                    onValueChange = { value -> latText = value; error = null },
                    label = { Text("Latitude") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = lngText,
                    onValueChange = { value -> lngText = value; error = null },
                    label = { Text("Longitude") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = Color(0xFFC62828), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val lat = latText.trim().toDoubleOrNull()
                    val lng = lngText.trim().toDoubleOrNull()
                    when {
                        lat == null || lng == null -> error = "Enter valid numbers"
                        lat < -90 || lat > 90 -> error = "Latitude must be -90 to 90"
                        lng < -180 || lng > 180 -> error = "Longitude must be -180 to 180"
                        else -> onConfirm(lat, lng)
                    }
                }
            ) { Text("Save", color = Primary) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = TextSecondary) }
        }
    )
}
