package vet.buffalo.scanner.animalInfo

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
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
    var dobText by remember {
        mutableStateOf(prefillDob?.let { iso ->
            runCatching {
                val parts = iso.split("-")
                "${parts[0].takeLast(2)}/${parts[1]}/${parts[2]}"
            }.getOrDefault("")
        } ?: "")
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()

    val tagFocusRequester    = remember { FocusRequester() }
    val weightFocusRequester = remember { FocusRequester() }
    val dobFocusRequester    = remember { FocusRequester() }

    val density = LocalDensity.current
    val weightScrollPx = remember(density) { with(density) { 120.dp.roundToPx() } }
    val dobScrollPx    = remember(density) { with(density) { 240.dp.roundToPx() } }

    val isRescan = prefillVisualNumber.isNotBlank() || prefillWeight != null || prefillSex != null
    if (!isRescan) {
        LaunchedEffect(Unit) {
            delay(150)
            tagFocusRequester.requestFocus()
        }
    }

    LaunchedEffect(selectedSex) {
        if (selectedSex == "F") {
            delay(250)
            scrollState.animateScrollTo(scrollState.maxValue)
        }
    }

    fun focusNext(requester: FocusRequester) = requester.requestFocus()

    fun parseDob(text: String): String? {
        val digits = text.filter { it.isDigit() }
        if (digits.length != 6) return null
        val yy = digits.substring(0, 2)
        val mm = digits.substring(2, 4).toIntOrNull() ?: return null
        val dd = digits.substring(4, 6).toIntOrNull() ?: return null
        if (mm < 1 || mm > 12 || dd < 1 || dd > 31) return null
        return "20$yy-%02d-%02d".format(mm, dd)
    }

    fun dismissKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    fun save() {
        dismissKeyboard()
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
                // 1. Tag Number + Weight side by side
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = tagText,
                        onValueChange = { tagText = it },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Next
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusNext(weightFocusRequester) }
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(tagFocusRequester),
                        label = { Text("Tag", fontSize = 13.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Primary,
                            unfocusedBorderColor = Color(0xFFDDDDDD),
                            focusedLabelColor = Primary,
                            unfocusedLabelColor = TextSecondary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp)
                    )
                    OutlinedTextField(
                        value = weightText,
                        onValueChange = { weightText = it },
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { dismissKeyboard() }
                        ),
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .focusRequester(weightFocusRequester),
                        label = { Text("Weight kg", fontSize = 13.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Primary,
                            unfocusedBorderColor = Color(0xFFDDDDDD),
                            focusedLabelColor = Primary,
                            unfocusedLabelColor = TextSecondary
                        ),
                        shape = RoundedCornerShape(10.dp),
                        textStyle = androidx.compose.ui.text.TextStyle(fontSize = 16.sp)
                    )
                }

                // 2. Age Category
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

                // 3. Sex
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Sex", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val maleSelected = selectedSex == "M"
                        val maleColor = Primary
                        Card(
                            onClick = {
                                selectedSex = if (maleSelected) null else "M"
                                selectedPregnant = null
                            },
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(
                                containerColor = if (maleSelected) maleColor else Color(0xFFECECEC)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (maleSelected) 4.dp else 0.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("♂", fontSize = 32.sp, color = if (maleSelected) Color.White else Color(0xFF666666))
                                Text(
                                    "Male", fontSize = 14.sp,
                                    fontWeight = if (maleSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (maleSelected) Color.White else Color(0xFF666666)
                                )
                            }
                        }
                        val femaleSelected = selectedSex == "F"
                        val femaleColor = Color(0xFFE91E63)
                        Card(
                            onClick = {
                                if (femaleSelected) {
                                    selectedSex = null
                                    selectedPregnant = null
                                } else {
                                    selectedSex = "F"
                                }
                            },
                            modifier = Modifier.weight(1f),
                            colors = CardDefaults.cardColors(
                                containerColor = if (femaleSelected) femaleColor else Color(0xFFECECEC)
                            ),
                            shape = RoundedCornerShape(14.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (femaleSelected) 4.dp else 0.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("♀", fontSize = 32.sp, color = if (femaleSelected) Color.White else Color(0xFF666666))
                                Text(
                                    "Female", fontSize = 14.sp,
                                    fontWeight = if (femaleSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (femaleSelected) Color.White else Color(0xFF666666)
                                )
                            }
                        }
                    }
                }

                // 4. Pregnancy — slides in when Female is selected
                AnimatedVisibility(
                    visible = selectedSex == "F",
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    val pregYes = selectedPregnant == true
                    val pregNo  = selectedPregnant == false
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(4.dp, 18.dp)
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
                                modifier = Modifier.weight(1f).height(90.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (pregYes) Color(0xFFE8F5E9) else Color(0xFFFAFAFA)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = if (pregYes)
                                    androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF2E7D32))
                                else
                                    androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (pregYes) 4.dp else 0.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.CheckCircle,
                                        contentDescription = null,
                                        tint = if (pregYes) Color(0xFF2E7D32) else Color(0xFFBDBDBD),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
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
                                modifier = Modifier.weight(1f).height(90.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (pregNo) Color(0xFFFFF3E0) else Color(0xFFFAFAFA)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                border = if (pregNo)
                                    androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE65100))
                                else
                                    androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE0E0E0)),
                                elevation = CardDefaults.cardElevation(defaultElevation = if (pregNo) 4.dp else 0.dp)
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.Cancel,
                                        contentDescription = null,
                                        tint = if (pregNo) Color(0xFFE65100) else Color(0xFFBDBDBD),
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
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
            }

            // ── Bottom action bar ─────────────────────────────────────────────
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
