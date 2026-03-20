@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package vet.buffalo.scanner.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.launch
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Cancel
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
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

        // Active session modes bar — inline expandable panel, no popup so system bars stay hidden
        if (selectedVaccine.isNotBlank() || activeModes.isNotEmpty()) {
            var showExpanded by remember { mutableStateOf(false) }
            val allChips = buildList {
                if (selectedVaccine.isNotBlank()) add(Pair(selectedVaccine, true))
                activeModes.forEach { mode -> add(Pair(mode, false)) }
            }

            Surface(
                color = Color.White,
                shadowElevation = 2.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    // ── Compact header row ───────────────────────────────────────
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Chips inline (first chip always visible)
                        FlowRow(
                            modifier = Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            allChips.forEach { (label, isVaccine) ->
                                SessionModeChip(
                                    label = label,
                                    icon = if (isVaccine) Icons.Default.Vaccines else null,
                                    onRemove = { onRemoveFunction(label) }
                                )
                            }
                        }

                        // Expand/collapse toggle
                        IconButton(
                            onClick = { showExpanded = !showExpanded },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                if (showExpanded) Icons.Default.ExpandMore else Icons.Default.ExpandMore,
                                contentDescription = "Toggle details",
                                tint = Primary,
                                modifier = Modifier
                                    .size(20.dp)
                                    .then(
                                        if (showExpanded)
                                            Modifier.graphicsLayer { rotationZ = 180f }
                                        else Modifier
                                    )
                            )
                        }

                        // + Add button
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .background(Primary, CircleShape)
                                .clickable { onAddFunction() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(16.dp))
                        }
                    }

                    // ── Expandable detail list (NOT a popup — stays in same window) ──
                    AnimatedVisibility(
                        visible = showExpanded,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column {
                            HorizontalDivider(color = Color(0xFFEEEEEE))
                            allChips.forEach { (label, isVaccine) ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        if (isVaccine) Icons.Default.Vaccines else Icons.Default.NoteAdd,
                                        contentDescription = null,
                                        tint = Primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = label,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            onRemoveFunction(label)
                                            if (allChips.size <= 1) showExpanded = false
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Remove",
                                            tint = Color(0xFFC62828),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (allChips.indexOf(Pair(label, isVaccine)) < allChips.size - 1) {
                                    HorizontalDivider(
                                        color = Color(0xFFF5F5F5),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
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
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 80.dp),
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

    // Pulsing alpha for the pending state indicator
    val pendingAlpha by rememberInfiniteTransition(label = "pending").animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label = "pendingAlpha"
    )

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
            // ── Row 1: tag name (left), sync icon + delete button (right) ──
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        text = "Tag #${tag.visualTagNumber ?: tag.tagId.replace(" ", "")}",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = tag.tagId.replace(" ", ""),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Normal,
                        color = TextSecondary,
                        letterSpacing = 0.5.sp,
                        maxLines = 1
                    )
                }
                // ── Sync indicator + Delete button ─────────────────────────
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    // Animated sync status icon
                    AnimatedContent(
                        targetState = tag.syncStatus,
                        transitionSpec = {
                            (fadeIn(tween(300)) + scaleIn(tween(300), initialScale = 0.7f)) togetherWith
                            (fadeOut(tween(200)) + scaleOut(tween(200), targetScale = 0.7f))
                        },
                        label = "syncIcon"
                    ) { status ->
                        when (status) {
                            SyncStatus.SYNCED -> Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = "Synced",
                                tint = Color(0xFF2E7D32),
                                modifier = Modifier.size(18.dp)
                            )
                            SyncStatus.FAILED -> Icon(
                                Icons.Default.Cancel,
                                contentDescription = "Failed",
                                tint = Color(0xFFC62828),
                                modifier = Modifier.size(18.dp)
                            )
                            SyncStatus.PENDING -> Icon(
                                Icons.Default.HourglassBottom,
                                contentDescription = "Syncing",
                                tint = Color(0xFFF57F17),
                                modifier = Modifier.size(18.dp).alpha(pendingAlpha)
                            )
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, "Delete", tint = Color(0xFFB71C1C), modifier = Modifier.size(18.dp))
                    }
                }
            }

            // ── Row 2: sex + vaccine + weight pills ──────────────────────
            val hasVaccine = selectedVaccine.isNotBlank()
            val hasWeight = tag.weight != null
            val hasSex = tag.sex != null
            if (hasSex || hasVaccine || hasWeight) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    // Sex badge
                    if (hasSex) {
                        val isMale = tag.sex == "M"
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isMale) Color(0xFFE3F2FD) else Color(0xFFFCE4EC)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    if (isMale) "♂" else "♀",
                                    fontSize = 11.sp,
                                    color = if (isMale) Color(0xFF1565C0) else Color(0xFFC2185B)
                                )
                                Text(
                                    if (isMale) "Male" else "Female",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isMale) Color(0xFF1565C0) else Color(0xFFC2185B)
                                )
                            }
                        }
                    }

                    // Vaccine badge
                    if (hasVaccine) {
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFE8F5E9)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.Vaccines, null, tint = Color(0xFF388E3C), modifier = Modifier.size(12.dp))
                                Text("Vaccinated", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF388E3C))
                            }
                        }
                    }

                    // Weight badge
                    if (hasWeight) {
                        Surface(shape = RoundedCornerShape(20.dp), color = Color(0xFFFFF3E0)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(Icons.Default.MonitorWeight, null, tint = Color(0xFFE65100), modifier = Modifier.size(12.dp))
                                Text("${tag.weight!!.toInt()} kg", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE65100))
                            }
                        }
                    }
                }
            }

            // ── Row 3: time + location ────────────────────────────────────
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Icon(Icons.Default.AccessTime, null, modifier = Modifier.size(12.dp), tint = TextSecondary)
                    Text(formatScanTime(tag.timestamp), fontSize = 10.sp, color = TextSecondary)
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
 * Full-screen tag entry page — rendered as an overlay in the main Compose window (NOT a Dialog).
 * This avoids all Dialog-window quirks: system bars stay hidden, keyboard dismissal works
 * reliably, and the layout fills the entire screen on every device.
 *
 * Field order: Tag Number → Weight → Sex.
 */
@Composable
fun AddTagDialog(
    prefillVisualNumber: String = "",
    prefillWeight: Double? = null,
    prefillSex: String? = null,
    showTagNumber: Boolean = true,
    showWeight: Boolean = true,
    onSave: (visualTagNumber: String?, weight: Double?, sex: String?) -> Unit,
    onDismiss: () -> Unit
) {
    var tagText by remember { mutableStateOf(prefillVisualNumber) }
    var weightText by remember {
        mutableStateOf(if (prefillWeight != null && prefillWeight > 0) prefillWeight.toInt().toString() else "")
    }
    var selectedSex by remember { mutableStateOf(prefillSex) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val weightFocusRequester = remember { FocusRequester() }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun save() {
        dismissKeyboard()
        val w = if (showWeight) weightText.toDoubleOrNull()?.takeIf { it > 0.0 } else null
        onSave(if (showTagNumber) tagText.trim().ifBlank { null } else null, w, selectedSex)
    }

    // Full-screen white surface in the same Compose window as the app —
    // no Dialog window tricks, so system bars stay hidden and keyboard works reliably.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
        ) {
            // ── Top bar ──────────────────────────────────────────────────────
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { dismissKeyboard(); onDismiss() }) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF424242))
                }
                Column(modifier = Modifier.padding(start = 8.dp)) {
                    Text("Tag Details", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = TextPrimary)
                    Text("Enter the animal's information below", fontSize = 13.sp, color = TextSecondary)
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
                // 1. Tag Number
                if (showTagNumber) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Tag Number", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        OutlinedTextField(
                            value = tagText,
                            onValueChange = { tagText = it },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = if (showWeight) ImeAction.Next else ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(
                                onNext = { weightFocusRequester.requestFocus() },
                                onDone = { dismissKeyboard() }
                            ),
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("e.g. 5", color = TextSecondary) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Primary,
                                unfocusedBorderColor = Color(0xFFDDDDDD)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp)
                        )
                    }
                }

                // 2. Weight
                if (showWeight) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Weight (kg)", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                        OutlinedTextField(
                            value = weightText,
                            onValueChange = { weightText = it },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { dismissKeyboard() }),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(weightFocusRequester)
                                .onFocusChanged { state ->
                                    if (state.isFocused) {
                                        // Keyboard is animating in — wait for it to settle,
                                        // then scroll so the weight field sits above it.
                                        coroutineScope.launch {
                                            kotlinx.coroutines.delay(350)
                                            scrollState.animateScrollTo(scrollState.maxValue)
                                        }
                                    }
                                },
                            placeholder = { Text("e.g. 385", color = TextSecondary) },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Primary,
                                unfocusedBorderColor = Color(0xFFDDDDDD)
                            ),
                            shape = RoundedCornerShape(10.dp),
                            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 18.sp)
                        )
                    }
                }

                // 3. Sex
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sex", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val maleSelected = selectedSex == "M"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedSex = if (maleSelected) null else "M" }
                                .background(
                                    if (maleSelected) Primary.copy(alpha = 0.12f) else Color(0xFFF5F5F5),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("♂", fontSize = 32.sp, color = if (maleSelected) Primary else Color(0xFF9E9E9E))
                                Text(
                                    "Male", fontSize = 13.sp,
                                    fontWeight = if (maleSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (maleSelected) Primary else Color(0xFF9E9E9E)
                                )
                            }
                        }
                        val femaleSelected = selectedSex == "F"
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clickable { selectedSex = if (femaleSelected) null else "F" }
                                .background(
                                    if (femaleSelected) Primary.copy(alpha = 0.12f) else Color(0xFFF5F5F5),
                                    RoundedCornerShape(14.dp)
                                )
                                .padding(vertical = 28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("♀", fontSize = 32.sp, color = if (femaleSelected) Primary else Color(0xFF9E9E9E))
                                Text(
                                    "Female", fontSize = 13.sp,
                                    fontWeight = if (femaleSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (femaleSelected) Primary else Color(0xFF9E9E9E)
                                )
                            }
                        }
                    }
                }
            }

            // ── Bottom action bar — always visible ────────────────────────────
            HorizontalDivider(color = Color(0xFFEEEEEE))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { dismissKeyboard(); onDismiss() }) {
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
    }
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
                                text = "Previous weight: ${knownTag.weight!!.toInt()} kg",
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
