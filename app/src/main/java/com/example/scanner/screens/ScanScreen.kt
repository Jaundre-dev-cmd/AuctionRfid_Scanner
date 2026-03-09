package vet.buffalo.scanner.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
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
    onClearTags: () -> Unit,
    onSaveScan: () -> Unit,
    locationState: State<Location?>,
    manualLocationState: State<Pair<Double, Double>?>,
    onSetManualLocation: (lat: Double, lng: Double) -> Unit,
    onClearManualLocation: () -> Unit,
    scannerReady: Boolean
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

    Column(modifier = Modifier.fillMaxSize().background(Surface)) {
        if (!hasLocation) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                TextButton(
                    onClick = { context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
                ) {
                    Text("Open location settings", fontSize = 12.sp, color = Primary)
                }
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
                    tag = tag
                )
            }
            if (scannedTags.isEmpty()) {
                item {
                    ScannerReadinessCard(scannerReady = scannerReady)
                }
            }
        }

        HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.White,
            shadowElevation = 8.dp
        ) {
            val bottomBarShape = RoundedCornerShape(6.dp)
            val bottomBarHeight = 48.dp
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onClearTags,
                    modifier = Modifier
                        .weight(1f)
                        .height(bottomBarHeight),
                    shape = bottomBarShape,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Clear all", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                Button(
                    onClick = onSaveScan,
                    modifier = Modifier
                        .weight(1f)
                        .height(bottomBarHeight),
                    shape = bottomBarShape,
                    colors = ButtonDefaults.buttonColors(containerColor = Primary)
                ) {
                    Icon(Icons.Default.Save, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Save scan", fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

@Composable
private fun ScannerReadinessCard(scannerReady: Boolean) {
    val activeColor = if (scannerReady) Color(0xFF2E7D32) else Color(0xFFC62828)
    val activeBg = if (scannerReady) Color(0xFFE8F5E9) else Color(0xFFFFEBEE)
    val statusText = if (scannerReady) "Scanner ready to scan" else "Scanner not ready"
    val statusSubText = if (scannerReady) {
        "Press the device scan button"
    } else {
        "Double-press the scan button to activate"
    }
    val radarTransition = rememberInfiniteTransition(label = "scannerRadar")
    val sweepProgress by radarTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "sweepProgress"
    )
    val centerPulse by radarTransition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "centerPulse"
    )

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 20.dp),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 22.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(126.dp),
                contentAlignment = Alignment.Center
            ) {
                val waveA = sweepProgress
                Box(
                    modifier = Modifier
                        .size((78f + (42f * waveA)).dp)
                        .border(3.dp, activeColor.copy(alpha = (1f - waveA) * 0.60f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size(78.dp)
                        .border(2.dp, activeColor.copy(alpha = 0.55f), CircleShape)
                )
                Box(
                    modifier = Modifier
                        .size((18f * centerPulse).dp)
                        .background(activeColor.copy(alpha = 0.95f), CircleShape)
                )
            }

            Text(
                text = statusText,
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Surface(color = activeBg, shape = RoundedCornerShape(14.dp)) {
                Text(
                    text = if (scannerReady) "READY" else "NOT READY",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = activeColor
                )
            }
            Text(
                text = statusSubText,
                fontSize = 13.sp,
                color = TextSecondary
            )
        }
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
private fun NumberedTagRow(index: Int, tag: ScannedTag) {
    val locationText = formatLocation(tag.latitude, tag.longitude)
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = CardBackground),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        shape = RoundedCornerShape(12.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "RFID ID",
                        fontSize = 12.sp,
                        color = Primary,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = formatTagIdForDisplay(tag.tagId),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        letterSpacing = 0.5.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color(0xFFF0F0F0)
                ) {
                    Text(
                        text = "EAR TAG",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextSecondary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AccessTime,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = TextSecondary
                    )
                    Text(
                        text = formatScanTime(tag.timestamp),
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
                if (locationText != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = TextSecondary
                        )
                        Text(
                            text = locationText,
                            fontSize = 11.sp,
                            color = TextSecondary
                        )
                    }
                }
            }
        }
    }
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
