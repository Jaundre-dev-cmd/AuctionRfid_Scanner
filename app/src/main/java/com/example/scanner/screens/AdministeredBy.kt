package vet.buffalo.scanner.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.EventNote
import androidx.compose.material.icons.filled.MedicalServices
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.animalInfo.CustomKeyboard
import vet.buffalo.scanner.animalInfo.KeyboardMode
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

private enum class AdminField { DOSAGE, ADMINISTERED_BY, SIGNED_BY, NONE }

@Composable
fun AdministeredByScreen(
    medicineName: String = "",
    initialDosage: Double = 0.0,
    initialDosageUnit: String = "ml",
    initialAdministeredBy: String = "",
    initialAdministeredByPersonId: Long? = null,
    initialSignedBy: String = "",
    initialSignedByPersonId: Long? = null,
    onNext: (dosage: Double, unit: String, adminId: Long?, adminLabel: String, signedId: Long?, signedLabel: String) -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scanDb = remember { vet.buffalo.scanner.data.ScanDatabaseHelper(context) }

    var activeField by remember { mutableStateOf(AdminField.NONE) }
    var dosageText by remember { mutableStateOf(if (initialDosage > 0) initialDosage.toString() else "") }
    var dosageUnit by remember { mutableStateOf(initialDosageUnit) }
    var administeredBy by remember { mutableStateOf(initialAdministeredBy) }
    var administeredByPersonId by remember { mutableStateOf(initialAdministeredByPersonId) }
    var signedBy by remember { mutableStateOf(initialSignedBy) }
    var signedByPersonId by remember { mutableStateOf(initialSignedByPersonId) }
    var singleDose by remember { mutableStateOf(true) }

    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var personsLoading by remember { mutableStateOf(true) }

    val scrollState = rememberScrollState()

    // Load from cache first, then refresh from API
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cached = scanDb.getCachedPersons()
            if (cached.isNotEmpty()) {
                persons = cached
                personsLoading = false
            }
        }
        try {
            val resp = vet.buffalo.scanner.api.authApi.getUserPersons()
            if (resp.isSuccessful) {
                val result = parsePersons(resp.body())
                withContext(Dispatchers.IO) {
                    scanDb.cachePersons(result.persons)
                    scanDb.cacheAllFarms(result.farmsByPersonId)
                }
                if (result.persons.isNotEmpty()) persons = result.persons
            }
        } catch (_: Exception) { }
        personsLoading = false
    }

    LaunchedEffect(activeField) {
        if (activeField != AdminField.NONE) {
            keyboardController?.hide()
            if (activeField == AdminField.ADMINISTERED_BY || activeField == AdminField.SIGNED_BY) {
                scrollState.animateScrollTo(scrollState.maxValue)
            }
        }
    }

    val adminSuggestions = remember(activeField, administeredBy, persons) {
        if (activeField != AdminField.ADMINISTERED_BY) return@remember emptyList()
        if (administeredBy.isBlank()) persons
        else persons.filter {
            it.name.contains(administeredBy, ignoreCase = true) ||
                it.email?.contains(administeredBy, ignoreCase = true) == true
        }
    }

    val signedSuggestions = remember(activeField, signedBy, persons) {
        if (activeField != AdminField.SIGNED_BY) return@remember emptyList()
        if (signedBy.isBlank()) persons
        else persons.filter {
            it.name.contains(signedBy, ignoreCase = true) ||
                it.email?.contains(signedBy, ignoreCase = true) == true
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF5F7FA))
                .verticalScroll(scrollState)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {

            // ── Medicine header ──────────────────────────────────────────────
            if (medicineName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Primary.copy(alpha = 0.08f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Default.MedicalServices,
                        contentDescription = null,
                        tint = Primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = medicineName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // ── Dosage card ──────────────────────────────────────────────────
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "DOSAGE",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextSecondary,
                            letterSpacing = 0.5.sp
                        )
                        
                        Row(
                            modifier = Modifier.clickable { singleDose = !singleDose },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Checkbox(
                                checked = singleDose,
                                onCheckedChange = { singleDose = it },
                                colors = CheckboxDefaults.colors(checkedColor = Primary),
                                modifier = Modifier.size(24.dp).padding(4.dp)
                            )
                            Text(
                                text = "Single dose",
                                fontSize = 12.sp,
                                color = TextPrimary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Amount field with unit selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = if (activeField == AdminField.DOSAGE) 2.dp else 1.dp,
                                    color = if (activeField == AdminField.DOSAGE) Primary else Color(0xFFE0E4EA),
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .background(if (activeField == AdminField.DOSAGE) Color(0xFFF0F4FF) else Color(0xFFFAFAFA))
                                .clickable { activeField = AdminField.DOSAGE }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (dosageText.isEmpty()) {
                                Text("0.0", color = Color(0xFFBBBBBB), fontSize = 15.sp)
                            } else {
                                Text(dosageText, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                            if (activeField == AdminField.DOSAGE) {
                                Box(modifier = Modifier.align(Alignment.CenterEnd).width(2.dp).height(18.dp).background(Primary))
                            }
                        }
                        
                        // Unit selector (ml / l)
                        Row(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(Color(0xFFF0F0F0))
                                .padding(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("ml", "l").forEach { unit ->
                                val isSelected = dosageUnit == unit
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .width(40.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(if (isSelected) Primary else Color.Transparent)
                                        .clickable { dosageUnit = unit },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = unit,
                                        fontSize = 12.sp,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isSelected) Color.White else TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // ── Personnel card ───────────────────────────────────────────────
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = Color.White,
                shadowElevation = 1.dp
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "PERSONNEL",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextSecondary,
                        letterSpacing = 0.5.sp
                    )

                    Spacer(modifier = Modifier.height(4.dp)) // Reduced spacing

                    // Administered By field
                    Text(
                        text = "ADMINISTERED BY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp)) // Reduced spacing
                    CompactPersonSearchField(
                        value = administeredBy,
                        hint = "Search name or ID",
                        isActive = activeField == AdminField.ADMINISTERED_BY,
                        onClick = { activeField = AdminField.ADMINISTERED_BY }
                    )

                    AnimatedVisibility(
                        visible = activeField == AdminField.ADMINISTERED_BY,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            if (personsLoading) {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Primary, strokeWidth = 2.dp)
                                }
                            } else if (adminSuggestions.isEmpty()) {
                                Text("No persons found", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 4.dp))
                            } else {
                                adminSuggestions.take(4).forEach { person ->
                                    CompactPersonRow(person = person, onClick = {
                                        administeredBy = person.name
                                        administeredByPersonId = person.id
                                        activeField = AdminField.NONE
                                    })
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp)) // Reduced spacing

                    // Signed By field
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SIGNED BY",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            text = "(optional)",
                            fontSize = 10.sp,
                            color = TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp)) // Reduced spacing
                    CompactPersonSearchField(
                        value = signedBy,
                        hint = "Search name or ID",
                        isActive = activeField == AdminField.SIGNED_BY,
                        onClick = { activeField = AdminField.SIGNED_BY }
                    )

                    AnimatedVisibility(
                        visible = activeField == AdminField.SIGNED_BY,
                        enter = expandVertically(),
                        exit = shrinkVertically()
                    ) {
                        Column(modifier = Modifier.padding(top = 4.dp)) {
                            if (personsLoading) {
                                Box(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Primary, strokeWidth = 2.dp)
                                }
                            } else if (signedSuggestions.isEmpty()) {
                                Text("No persons found", fontSize = 12.sp, color = TextSecondary, modifier = Modifier.padding(vertical = 4.dp))
                            } else {
                                signedSuggestions.take(4).forEach { person ->
                                    CompactPersonRow(person = person, onClick = {
                                        signedBy = person.name
                                        signedByPersonId = person.id
                                        activeField = AdminField.NONE
                                    })
                                }
                            }
                        }
                    }
                }
            }

            // ── Continue button ──────────────────────────────────────────────
            if (activeField == AdminField.NONE) {
                Button(
                    onClick = {
                        val dosage = dosageText.toDoubleOrNull() ?: 0.0
                        onNext(dosage, dosageUnit, administeredByPersonId, administeredBy, signedByPersonId, signedBy)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary)
                ) {
                    Text(
                        text = "Continue to Scanning",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            Spacer(modifier = Modifier.height(if (activeField != AdminField.NONE) 250.dp else 20.dp))
        }

        // ── Custom keyboard ────────────────────────────────────────────────
        CustomKeyboard(
            visible = activeField != AdminField.NONE,
            mode = if (activeField == AdminField.DOSAGE) KeyboardMode.NUMERIC else KeyboardMode.ALPHA,
            onKeyPress = { char ->
                when (activeField) {
                    AdminField.DOSAGE -> {
                        if (char == "." && dosageText.contains(".")) return@CustomKeyboard
                        dosageText += char
                    }
                    AdminField.ADMINISTERED_BY -> administeredBy += char
                    AdminField.SIGNED_BY -> signedBy += char
                    else -> {}
                }
            },
            onBackspace = {
                when (activeField) {
                    AdminField.DOSAGE -> if (dosageText.isNotEmpty()) dosageText = dosageText.dropLast(1)
                    AdminField.ADMINISTERED_BY -> if (administeredBy.isNotEmpty()) administeredBy = administeredBy.dropLast(1)
                    AdminField.SIGNED_BY -> if (signedBy.isNotEmpty()) signedBy = signedBy.dropLast(1)
                    else -> {}
                }
            },
            onDone = { activeField = AdminField.NONE },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

@Composable
private fun CompactPersonSearchField(
    value: String,
    hint: String,
    isActive: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .clip(RoundedCornerShape(6.dp))
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) Primary else Color(0xFFE0E4EA),
                shape = RoundedCornerShape(6.dp)
            )
            .background(if (isActive) Color(0xFFF0F4FF) else Color(0xFFFAFAFA))
            .clickable { onClick() }
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            Icons.Default.Search,
            contentDescription = null,
            tint = if (isActive) Primary else Color(0xFFBBBBBB),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = if (value.isEmpty()) hint else value,
            fontSize = 13.sp,
            color = if (value.isEmpty()) Color(0xFFBBBBBB) else TextPrimary,
            fontWeight = if (value.isEmpty()) FontWeight.Normal else FontWeight.Medium,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (isActive) {
            Box(modifier = Modifier.width(2.dp).height(16.dp).background(Primary))
        }
    }
}

@Composable
private fun CompactPersonRow(person: PersonItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(6.dp))
            .background(Color(0xFFF8F9FA))
            .clickable { onClick() }
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val initials = person.name.split(" ").take(2)
            .mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("").ifEmpty { "?" }
        Box(
            modifier = Modifier.size(26.dp).clip(CircleShape).background(Primary.copy(alpha = 0.10f)),
            contentAlignment = Alignment.Center
        ) {
            Text(initials, color = Primary, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!person.email.isNullOrBlank()) {
                Text(person.email, fontSize = 10.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(14.dp))
    }
}
