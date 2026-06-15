package vet.buffalo.scanner.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.DeleteOutline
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.animalInfo.CustomKeyboard
import vet.buffalo.scanner.animalInfo.KeyboardMode
import vet.buffalo.scanner.api.Medicine
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

private enum class AdminField { DOSAGE, ADMINISTERED_BY, SIGNED_BY, NONE }

@Composable
fun AdministeredByScreen(
    cacheRepository: vet.buffalo.scanner.data.repositories.CacheRepository,
    medicines: List<Medicine> = emptyList(),
    initialDosages: List<Double> = emptyList(),
    initialDosage: Double = 0.0,
    initialAdministeredBy: String = "",
    initialAdministeredByPersonId: Long? = null,
    initialSignedBy: String = "",
    initialSignedByPersonId: Long? = null,
    onEditMedicine: () -> Unit = {},
    onDeleteMedicine: (index: Int) -> Unit = {},
    onAllDeleted: () -> Unit = {},
    onNext: (dosages: List<Double>, unit: String, adminId: Long?, adminLabel: String, signedId: Long?, signedLabel: String) -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    // Internal mutable copy so deletions don't require a round-trip to the parent
    val activeMedicines = remember { mutableStateListOf(*medicines.toTypedArray()) }

    // Pager state
    var currentPage by remember { mutableStateOf(0) }
    val totalPages = activeMedicines.size.coerceAtLeast(1)
    val isLastPage = currentPage == totalPages - 1

    // Confirm-delete dialog
    var showDeleteDialog by remember { mutableStateOf(false) }

    // Per-medicine dosage texts — pre-fill from initialDosages or initialDosage (first only)
    val dosageTexts = remember {
        mutableStateListOf<String>().apply {
            repeat(medicines.size.coerceAtLeast(1)) { i ->
                val prefill = initialDosages.getOrNull(i)
                    ?: if (i == 0 && initialDosage > 0) initialDosage else null
                add(prefill?.let {
                    if (it % 1.0 == 0.0) it.toInt().toString() else it.toString()
                } ?: "")
            }
        }
    }

    val dosageUnit = "ml"

    // Shared person fields
    var activeField by remember { mutableStateOf(AdminField.NONE) }
    var administeredBy by remember { mutableStateOf(initialAdministeredBy) }
    var administeredByPersonId by remember { mutableStateOf(initialAdministeredByPersonId) }
    var signedBy by remember { mutableStateOf(initialSignedBy) }
    var signedByPersonId by remember { mutableStateOf(initialSignedByPersonId) }
    var singleDose by remember { mutableStateOf(true) }

    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var personsLoading by remember { mutableStateOf(true) }

    val scrollState = rememberScrollState()

    // Load persons from cache then refresh from API
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cached = cacheRepository.getCachedPersons()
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
                    cacheRepository.cachePersons(result.persons)
                    cacheRepository.cacheAllFarms(result.farmsByPersonId)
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

    val currentMedicineName = activeMedicines.getOrNull(currentPage)?.name ?: ""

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
            if (currentMedicineName.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Primary.copy(alpha = 0.08f))
                        .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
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
                        text = currentMedicineName,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    // Page indicator badge — only shown when there are multiple medicines
                    if (totalPages > 1) {
                        Surface(
                            color = Primary,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = "${currentPage + 1} of $totalPages",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { showDeleteDialog = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Remove vaccine",
                            tint = Color(0xFFE53935),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = { onEditMedicine() },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            Icons.Default.ChevronRight,
                            contentDescription = "Change vaccine",
                            tint = Primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            // ── Delete confirmation dialog ────────────────────────────────────
            if (showDeleteDialog) {
                AlertDialog(
                    onDismissRequest = { showDeleteDialog = false },
                    title = {
                        Text(
                            text = "Remove Vaccine",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                    },
                    text = {
                        Text(
                            text = "Remove \"$currentMedicineName\" from this session?",
                            fontSize = 14.sp,
                            color = TextPrimary
                        )
                    },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showDeleteDialog = false
                                val removeIndex = currentPage
                                activeMedicines.removeAt(removeIndex)
                                if (removeIndex < dosageTexts.size) dosageTexts.removeAt(removeIndex)
                                if (currentPage >= activeMedicines.size && currentPage > 0) {
                                    currentPage--
                                }
                                onDeleteMedicine(removeIndex)
                                if (activeMedicines.isEmpty()) onAllDeleted()
                            }
                        ) {
                            Text(
                                text = "Remove",
                                color = Color(0xFFE53935),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showDeleteDialog = false }) {
                            Text("Cancel", color = TextSecondary)
                        }
                    },
                    shape = RoundedCornerShape(12.dp)
                )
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

                    // Amount input with fixed ml label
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
                            val currentDosageText = dosageTexts.getOrElse(currentPage) { "" }
                            if (currentDosageText.isEmpty()) {
                                Text("0.0", color = Color(0xFFBBBBBB), fontSize = 15.sp)
                            } else {
                                Text(currentDosageText, color = TextPrimary, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                            }
                            if (activeField == AdminField.DOSAGE) {
                                Box(modifier = Modifier.align(Alignment.CenterEnd).width(2.dp).height(18.dp).background(Primary))
                            }
                        }
                        Text(
                            text = "ml",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = TextSecondary
                        )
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

                    Spacer(modifier = Modifier.height(4.dp))

                    // Administered By
                    Text(
                        text = "ADMINISTERED BY",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    CompactPersonSearchField(
                        value = administeredBy,
                        hint = "Search name or ID",
                        isActive = activeField == AdminField.ADMINISTERED_BY,
                        onClick = {
                            if (activeField != AdminField.ADMINISTERED_BY) {
                                administeredBy = ""
                                administeredByPersonId = null
                            }
                            activeField = AdminField.ADMINISTERED_BY
                        }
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

                    Spacer(modifier = Modifier.height(6.dp))

                    // Signed By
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
                    Spacer(modifier = Modifier.height(2.dp))
                    CompactPersonSearchField(
                        value = signedBy,
                        hint = "Search name or ID",
                        isActive = activeField == AdminField.SIGNED_BY,
                        onClick = {
                            if (activeField != AdminField.SIGNED_BY) {
                                signedBy = ""
                                signedByPersonId = null
                            }
                            activeField = AdminField.SIGNED_BY
                        }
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

            // ── Navigation buttons ──────────────────────────────────────────
            if (activeField == AdminField.NONE) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (currentPage > 0) {
                        OutlinedButton(
                            onClick = {
                                currentPage--
                                coroutineScope.launch { scrollState.animateScrollTo(0) }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, Primary),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Primary)
                        ) {
                            Text(
                                text = "← Back",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (isLastPage) {
                                // All pages done — collect dosages and fire onNext
                                val dosages = dosageTexts.map { it.toDoubleOrNull() ?: 0.0 }
                                onNext(dosages, dosageUnit, administeredByPersonId, administeredBy, signedByPersonId, signedBy)
                            } else {
                                // Advance to next medicine
                                currentPage++
                                coroutineScope.launch { scrollState.animateScrollTo(0) }
                            }
                        },
                        modifier = Modifier
                            .weight(if (currentPage > 0) 1.5f else 1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Primary)
                    ) {
                        Text(
                            text = if (isLastPage) "Continue" else "Next →",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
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
                        val current = dosageTexts.getOrElse(currentPage) { "" }
                        if (char == "." && current.contains(".")) return@CustomKeyboard
                        if (currentPage < dosageTexts.size) {
                            dosageTexts[currentPage] = current + char
                        }
                    }
                    AdminField.ADMINISTERED_BY -> administeredBy += char
                    AdminField.SIGNED_BY -> signedBy += char
                    else -> {}
                }
            },
            onBackspace = {
                when (activeField) {
                    AdminField.DOSAGE -> {
                        if (currentPage < dosageTexts.size && dosageTexts[currentPage].isNotEmpty()) {
                            dosageTexts[currentPage] = dosageTexts[currentPage].dropLast(1)
                        }
                    }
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
