package vet.buffalo.scanner.animalInfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
    var selectedAge by remember { mutableStateOf(prefillDob) }
    var selectedPregnant by remember { mutableStateOf(prefillPregnant) }

    val scrollState = rememberScrollState()

    // Which field the custom keyboard is typing into
    var activeField by remember { mutableStateOf<String?>(null) }

    val isRescan = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null
    if (!isRescan) {
        LaunchedEffect(Unit) {
            activeField = "tag"
        }
    }

    LaunchedEffect(selectedSex) {
        if (selectedSex == "F") {
            kotlinx.coroutines.delay(250)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    fun save() {
        activeField = null
        onSave(
            tagText.trim().ifBlank { null },
            weightText.toDoubleOrNull()?.takeIf { it > 0.0 },
            selectedSex,
            selectedAge,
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
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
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

                // 4. Age Category
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Age Category", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        listOf("Young", "Adult", "Old").forEach { age ->
                            val isSelected = selectedAge == age
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { selectedAge = if (isSelected) null else age }
                                    .background(
                                        if (isSelected) Primary else Color(0xFFECECEC),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(vertical = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    age,
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) Color.White else Color(0xFF666666)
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
