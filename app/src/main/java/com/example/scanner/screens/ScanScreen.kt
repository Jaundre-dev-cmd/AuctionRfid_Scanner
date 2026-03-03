package com.example.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Nfc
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
import com.example.scanner.ScannedTag
import com.example.scanner.ui.theme.*

@Composable
fun ScanScreen(
    scannedTags: SnapshotStateList<ScannedTag>,
    onClearTags: () -> Unit,
    locationState: State<Location?>,
    manualLocationState: State<Pair<Double, Double>?>,
    onSetManualLocation: (lat: Double, lng: Double) -> Unit,
    onClearManualLocation: () -> Unit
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
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(12.dp)
                    .background(
                        color = if (hasLocation) Color(0xFF2E7D32) else Color(0xFFC62828),
                        shape = CircleShape
                    )
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = when {
                    gpsLocation != null -> "Location ready (GPS)"
                    manual != null -> "Location ready (manual)"
                    else -> "Acquiring location…"
                },
                fontSize = 13.sp,
                color = if (hasLocation) TextSecondary else TextSecondary.copy(alpha = 0.9f)
            )
        }
        if (!hasLocation) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    "No fix yet. Turn on Location and set to High accuracy.",
                    fontSize = 11.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                Text(
                    "First GPS fix can take 1–2 minutes outdoors.",
                    fontSize = 10.sp,
                    color = TextSecondary.copy(alpha = 0.8f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
                TextButton(
                    onClick = {
                        context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                    }
                ) {
                    Text("Open location settings", fontSize = 12.sp, color = Primary)
                }
                Text(
                    "Or set a location manually if GPS never fixes:",
                    fontSize = 10.sp,
                    color = TextSecondary.copy(alpha = 0.8f),
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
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
                Text(
                    "%.5f, %.5f".format(manual.first, manual.second),
                    fontSize = 11.sp,
                    color = TextSecondary,
                    modifier = Modifier.padding(end = 8.dp)
                )
                TextButton(
                    onClick = onClearManualLocation,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("Clear manual", fontSize = 11.sp, color = Primary)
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
        if (scannedTags.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                FilledTonalButton(
                    onClick = onClearTags,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = CardBackground,
                        contentColor = TextPrimary
                    )
                ) {
                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Clear all", fontSize = 14.sp)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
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
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp, horizontal = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Nfc,
                                contentDescription = null,
                                modifier = Modifier.size(56.dp),
                                tint = TextSecondary.copy(alpha = 0.6f)
                            )
                            Text(
                                "Use device scan button",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatTagIdForDisplay(tagId: String): String {
    val digits = tagId.replace(" ", "").filter { it.isDigit() }
    return when {
        digits.length >= 15 -> "${digits.take(3)} ${digits.drop(3)}"
        digits.isNotEmpty() -> digits
        else -> tagId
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
        shape = RoundedCornerShape(10.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Surface(
                    color = Primary.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "%04d".format(index),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Primary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Text(
                    text = formatTagIdForDisplay(tag.tagId),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary,
                    letterSpacing = 0.5.sp,
                    modifier = Modifier.weight(1f)
                )
            }
            if (locationText != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = TextSecondary
                    )
                    Text(
                        text = locationText,
                        fontSize = 12.sp,
                        color = TextSecondary
                    )
                }
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Location unavailable",
                    fontSize = 12.sp,
                    color = TextSecondary.copy(alpha = 0.7f)
                )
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
