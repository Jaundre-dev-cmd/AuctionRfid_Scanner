@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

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
import androidx.compose.foundation.layout.IntrinsicSize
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
import androidx.compose.ui.platform.LocalDensity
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
import vet.buffalo.scanner.animalInfo.AddTagDialog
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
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
    showMarkBar: Boolean = false,
    currentMarkNumber: Int = 1,
    currentMarkName: String = "Group 1",
    onPreviousMark: () -> Unit = {},
    onNextMark: () -> Unit = {},
    onRenameMark: (String) -> Unit = {},
    scannerReady: Boolean,
    selectedVaccine: String = "",
    selectedDosage: Double = 1.0,
    selectedDosageUnit: String = "ml",
    administeredBy: String = "",
    signedBy: String = "",
    activeModes: List<String> = emptyList(),
    countTotal: Int? = null,
    countScanned: Int = 0,
    countRemaining: Int = 0,
    countFarmName: String? = null,
    countRemainingTags: List<String> = emptyList(),
    onRemoveFunction: (String) -> Unit = {},
    onAddFunction: () -> Unit = {},
    onEditVaccine: () -> Unit = {},
    onTriggerScan: () -> Unit = {},
    lastScanEvent: Long = 0L
) {
    val listState = rememberLazyListState()
    val gpsLocation = locationState.value
    val hasLocation = gpsLocation != null
    val isCountMode = countTotal != null
    val context = LocalContext.current
    var showRenameMarkDialog by remember { mutableStateOf(false) }
    var renameMarkInput by remember(currentMarkName) { mutableStateOf(currentMarkName) }

    LaunchedEffect(scannedTags.size, lastScanEvent) {
        if (scannedTags.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    // Single shared pulsing alpha used by every PENDING row in the list.
    // Hoisted here so we don't create one infinite animation per row (perf).
    val pendingAlpha by rememberInfiniteTransition(label = "pending").animateFloat(
        initialValue  = 0.35f,
        targetValue   = 1f,
        animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
        label         = "pendingAlpha"
    )

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFE9E9E9))) {

        // Active session modes bar — inline expandable panel, no popup so system bars stay hidden
        if (!isCountMode && (selectedVaccine.isNotBlank() || activeModes.isNotEmpty())) {
            var showExpanded by remember { mutableStateOf(false) }
            var vaccineDetailsExpanded by remember { mutableStateOf(false) }

            // Collapse the panel automatically whenever a new tag is scanned
            LaunchedEffect(lastScanEvent) {
                if (lastScanEvent != 0L) {
                    showExpanded = false
                    vaccineDetailsExpanded = false
                }
            }

            // Helper to format a Double neatly (drops ".0" when it's a whole number)
            fun fmtDosage(v: Double): String =
                if (v % 1.0 == 0.0) v.toInt().toString() else v.toString()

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
                            .clickable { showExpanded = !showExpanded }
                            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "View Active Activities",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = Primary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            Icons.Default.ExpandMore,
                            contentDescription = "Toggle",
                            tint = Primary,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer { rotationZ = if (showExpanded) 180f else 0f }
                        )
                    }

                    // ── Expandable detail panel ──────────────────────────────────
                    AnimatedVisibility(
                        visible = showExpanded,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column {
                            HorizontalDivider(color = Color(0xFFEEEEEE))

                            // ── Vaccine entry (collapsible sub-card) ─────────────
                            if (selectedVaccine.isNotBlank()) {
                                val vaccineNames = selectedVaccine
                                    .split(", ")
                                    .filter { it.isNotBlank() }
                                val vaccineCount = vaccineNames.size
                                val vaccineCountLabel = if (vaccineCount == 1) "1 vaccine" else "$vaccineCount vaccines"

                                // Vaccine header row — tap to expand the list
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { vaccineDetailsExpanded = !vaccineDetailsExpanded }
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Vaccines,
                                        contentDescription = null,
                                        tint = Primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Vaccines",
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = TextPrimary
                                        )
                                        Text(
                                            text = vaccineCountLabel,
                                            fontSize = 11.sp,
                                            color = Primary
                                        )
                                    }
                                    Icon(
                                        Icons.Default.ExpandMore,
                                        contentDescription = "Expand vaccine list",
                                        tint = Primary,
                                        modifier = Modifier
                                            .size(18.dp)
                                            .graphicsLayer { rotationZ = if (vaccineDetailsExpanded) 180f else 0f }
                                    )
                                    IconButton(
                                        onClick = { onEditVaccine() },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Edit,
                                            contentDescription = "Edit vaccine details",
                                            tint = Primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            onRemoveFunction(selectedVaccine)
                                            if (activeModes.isEmpty()) showExpanded = false
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Delete,
                                            contentDescription = "Remove all vaccines",
                                            tint = Color(0xFFC62828),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // ── Expanded: list each vaccine + shared admin info ──
                                AnimatedVisibility(
                                    visible = vaccineDetailsExpanded,
                                    enter = expandVertically(),
                                    exit = shrinkVertically()
                                ) {
                                    Surface(
                                        color = Color(0xFFF5F7FF),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(
                                                start = 16.dp, end = 16.dp, top = 10.dp, bottom = 14.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            // Individual vaccine name rows
                                            vaccineNames.forEachIndexed { idx, name ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Surface(
                                                        color = Primary.copy(alpha = 0.10f),
                                                        shape = androidx.compose.foundation.shape.CircleShape
                                                    ) {
                                                        Text(
                                                            text = "${idx + 1}",
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = Primary,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                    Text(
                                                        text = name,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = TextPrimary,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 2,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Divider before admin info
                                            if (administeredBy.isNotBlank() || signedBy.isNotBlank()) {
                                                HorizontalDivider(
                                                    color = Color(0xFFDDE3F0),
                                                    modifier = Modifier.padding(vertical = 4.dp)
                                                )
                                            }

                                            // Administered by row
                                            if (administeredBy.isNotBlank()) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "Admin by",
                                                        fontSize = 12.sp,
                                                        color = TextSecondary,
                                                        modifier = Modifier.width(80.dp)
                                                    )
                                                    Text(
                                                        text = administeredBy,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextPrimary,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            // Signed by row
                                            if (signedBy.isNotBlank()) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = "Signed by",
                                                        fontSize = 12.sp,
                                                        color = TextSecondary,
                                                        modifier = Modifier.width(80.dp)
                                                    )
                                                    Text(
                                                        text = signedBy,
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = TextPrimary,
                                                        modifier = Modifier.weight(1f),
                                                        maxLines = 1,
                                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (activeModes.isNotEmpty()) {
                                    HorizontalDivider(
                                        color = Color(0xFFF5F5F5),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            // ── Non-vaccine modes ────────────────────────────────
                            activeModes.forEachIndexed { idx, mode ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Icon(
                                        Icons.Default.NoteAdd,
                                        contentDescription = null,
                                        tint = Primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = mode,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = TextPrimary,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = {
                                            onRemoveFunction(mode)
                                            if (selectedVaccine.isBlank() && activeModes.size <= 1) {
                                                showExpanded = false
                                            }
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
                                if (idx < activeModes.size - 1) {
                                    HorizontalDivider(
                                        color = Color(0xFFF5F5F5),
                                        modifier = Modifier.padding(horizontal = 16.dp)
                                    )
                                }
                            }

                            // ── Add Function row ─────────────────────────────────
                            HorizontalDivider(color = Color(0xFFEEEEEE))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAddFunction(); showExpanded = false }
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Default.Add,
                                    contentDescription = null,
                                    tint = Primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Add Function",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Primary
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                        }
                    }
                }
            }
            HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        }


        if (countTotal != null) {
            CountSummaryCard(
                farmName = countFarmName,
                total = countTotal,
                scanned = countScanned,
                remaining = countRemaining,
                remainingTags = countRemainingTags
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(scannedTags.size, key = { index -> scannedTags[index].id }) { index ->
                val tag = scannedTags[index]
                NumberedTagRow(
                    index = index + 1,
                    tag = tag,
                    pendingAlpha = pendingAlpha,
                    isCountMode = isCountMode,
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

        // ── Group navigation bar — only shown when Groups function is active ──
        // All controls require a double-tap to activate (prevents accidental taps).
        if (showMarkBar) {
            Surface(
                color = Color.White,
                shadowElevation = 8.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Previous group — double-tap
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .combinedClickable(
                                onClick = {},
                                onDoubleClick = { if (currentMarkNumber > 1) onPreviousMark() }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.ChevronLeft,
                            contentDescription = "Previous group",
                            tint = if (currentMarkNumber > 1) Primary else Color(0xFFBDBDBD),
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Group name — double-tap to rename
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .combinedClickable(
                                onClick = {},
                                onDoubleClick = { showRenameMarkDialog = true }
                            )
                            .padding(vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = currentMarkName,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            color = Primary,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                        )
                        Text(
                            text = "double-tap to rename",
                            fontSize = 11.sp,
                            color = Color(0xFF9E9E9E),
                            maxLines = 1
                        )
                    }

                    // Next group — double-tap
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .combinedClickable(
                                onClick = {},
                                onDoubleClick = { onNextMark() }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Next group",
                            tint = Primary,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
            }
        }
    }

    // ── Rename group dialog ───────────────────────────────────────────────────
    if (showMarkBar && showRenameMarkDialog) {
        AlertDialog(
            onDismissRequest = { showRenameMarkDialog = false },
            title = { Text("Rename Group $currentMarkNumber", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = renameMarkInput,
                    onValueChange = { renameMarkInput = it },
                    label = { Text("Group name") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = Primary,
                        unfocusedBorderColor = Color(0xFFDDDDDD)
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val name = renameMarkInput.trim().ifBlank { "Group $currentMarkNumber" }
                        onRenameMark(name)
                        showRenameMarkDialog = false
                    }
                ) { Text("Save", color = Primary, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameMarkDialog = false }) {
                    Text("Cancel", color = Color(0xFF666666))
                }
            }
        )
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
private fun CountSummaryCard(
    farmName: String?,
    total: Int,
    scanned: Int,
    remaining: Int,
    remainingTags: List<String>
) {
    var showRemainingDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = farmName?.let { "Counting: $it" } ?: "Counting animals",
                color = TextPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CountStat(label = "Total", value = total, modifier = Modifier.weight(1f))
                CountStat(label = "Scanned", value = scanned, modifier = Modifier.weight(1f))
                CountStat(
                    label = "Left",
                    value = remaining,
                    modifier = Modifier.weight(1f),
                    onClick = { showRemainingDialog = true }
                )
            }
            if (total == 0) {
                Text(
                    text = "No cached animals found for this farm",
                    color = TextSecondary,
                    fontSize = 12.sp
                )
            }
        }
    }

    if (showRemainingDialog) {
        AlertDialog(
            onDismissRequest = { showRemainingDialog = false },
            confirmButton = {
                TextButton(onClick = { showRemainingDialog = false }) {
                    Text("Close")
                }
            },
            title = { Text("Tags left to scan") },
            text = {
                if (remainingTags.isEmpty()) {
                    Text("No tags left to scan.", color = TextSecondary)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        remainingTags.take(80).forEach { tag ->
                            Text(tag, color = TextPrimary, fontSize = 13.sp)
                        }
                        if (remainingTags.size > 80) {
                            Text(
                                "+${remainingTags.size - 80} more",
                                color = TextSecondary,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        )
    }
}

@Composable
private fun CountStat(
    label: String,
    value: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier
            .background(Primary.copy(alpha = 0.08f), RoundedCornerShape(10.dp))
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(label, color = TextSecondary, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        Text(value.toString(), color = Primary, fontSize = 16.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun NumberedTagRow(
    index: Int,
    tag: ScannedTag,
    pendingAlpha: Float,
    isCountMode: Boolean = false,
    onDelete: () -> Unit = {},
    onEdit: () -> Unit = {}
) {
    val locationText = formatLocation(tag.latitude, tag.longitude)

    // Status bar colour — drives the left accent bar on the card.
    // pendingAlpha is hoisted to ScanScreen so all rows share one animation.
    val statusBarColor = if (isCountMode) Primary else when (tag.syncStatus) {
        SyncStatus.SYNCED  -> Color(0xFF2E7D32)
        SyncStatus.FAILED,
        SyncStatus.PENDING -> Color(0xFFF57F17).copy(alpha = pendingAlpha)
    }

    Card(
        onClick = onEdit,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            // ── Coloured left accent bar ─────────────────────────────────
            Box(
                modifier = Modifier
                    .width(5.dp)
                    .fillMaxHeight()
                    .background(
                        statusBarColor,
                        RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp)
                    )
            )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp)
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
                    if (isCountMode) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Counted",
                            tint = Primary,
                            modifier = Modifier.size(18.dp)
                        )
                    } else {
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
                                SyncStatus.FAILED,
                                SyncStatus.PENDING -> Icon(
                                    Icons.Default.HourglassBottom,
                                    contentDescription = "Pending",
                                    tint = Color(0xFFF57F17),
                                    modifier = Modifier.size(18.dp).alpha(pendingAlpha)
                                )
                            }
                        }
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Default.Delete, "Delete", tint = Color(0xFFB71C1C), modifier = Modifier.size(18.dp))
                    }
                }
            }

            // ── Row 2: sex + vaccine + weight + DOB pills ────────────────
            val hasVaccine = tag.vaccineName != null
            val hasWeight = tag.weight != null
            val hasSex = !isCountMode && tag.sex != null
            if (hasSex || hasVaccine || hasWeight) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    // Sex badge
                    if (hasSex) {
                        val isMale = tag.sex == "M"
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isMale) Color(0xFFE3F2FD) else Color(0xFFFCE4EC)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    if (isMale) "♂" else "♀",
                                    fontSize = 10.sp,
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
                        Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFE8F5E9)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.CheckCircle, null, tint = Color(0xFF388E3C), modifier = Modifier.size(11.dp))
                                Text("Vaccinated", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF388E3C))
                            }
                        }
                    }

                    // Weight badge
                    if (hasWeight) {
                        Surface(shape = RoundedCornerShape(6.dp), color = Color(0xFFFFF3E0)) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.MonitorWeight, null, tint = Color(0xFFE65100), modifier = Modifier.size(11.dp))
                                Text("${tag.weight!!.toInt()} kg", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE65100))
                            }
                        }
                    }

                    // DOB is stored but not shown on the card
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
        } // end content Column
        } // end Row (bar + content)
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

// AddTagDialog has been moved to vet.buffalo.scanner.animalInfo.AnimalInfo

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

