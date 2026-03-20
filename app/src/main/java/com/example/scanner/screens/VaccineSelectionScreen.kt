package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import vet.buffalo.scanner.api.Medicine
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

@Composable
fun VaccineSelectionScreen(
    onNext: (medicines: List<Medicine>) -> Unit
) {
    var selected by remember { mutableStateOf(setOf<Medicine>()) }
    var medicines by remember { mutableStateOf<List<Medicine>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val scanDb = remember { ScanDatabaseHelper(context) }

    LaunchedEffect(Unit) {
        scope.launch {
            // Try to load from API first
            try {
                val response = authApi.getMedicinesList()
                if (response.isSuccessful) {
                    val apiMedicines = response.body()?.data ?: emptyList()
                    medicines = apiMedicines
                    // Cache the fresh medicines
                    scanDb.cacheMedicines(apiMedicines)
                    errorMessage = null
                } else {
                    // API failed, fall back to cache
                    val cached = scanDb.getCachedMedicines()
                    medicines = cached
                    errorMessage = if (cached.isEmpty()) {
                        "Failed to load medicines (${response.code()})"
                    } else {
                        null // Show cached data silently
                    }
                }
            } catch (e: Exception) {
                // No internet, use cache
                val cached = scanDb.getCachedMedicines()
                medicines = cached
                errorMessage = if (cached.isEmpty()) {
                    "No connection — offline mode with no cached medicines"
                } else {
                    null // Show cached data silently, no error
                }
            } finally {
                isLoading = false
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp)
        ) {
            Text(
                text = "Select Medicine",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            Text(
                text = "Choose one or more medicines for this session",
                fontSize = 12.sp,
                color = TextSecondary
            )
        }

        HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            when {
                isLoading -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Primary, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading medicines...", fontSize = 13.sp, color = TextSecondary)
                    }
                }
                medicines.isEmpty() && errorMessage != null -> {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = errorMessage ?: "",
                            fontSize = 14.sp,
                            color = Color(0xFFC62828),
                            fontWeight = FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(
                            onClick = {
                                isLoading = true
                                errorMessage = null
                                scope.launch {
                                    try {
                                        val response = authApi.getMedicinesList()
                                        if (response.isSuccessful) {
                                            val apiMedicines = response.body()?.data ?: emptyList()
                                            medicines = apiMedicines
                                            scanDb.cacheMedicines(apiMedicines)
                                            errorMessage = null
                                        } else {
                                            errorMessage = "Failed to load medicines (${response.code()})"
                                        }
                                    } catch (e: Exception) {
                                        errorMessage = "No connection — check your internet"
                                    } finally {
                                        isLoading = false
                                    }
                                }
                            }
                        ) {
                            Text("Retry", color = Primary)
                        }
                    }
                }
                medicines.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("No medicines found", fontSize = 14.sp, color = TextSecondary)
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(medicines) { medicine ->
                            val isSelected = selected.any { it.id == medicine.id }
                            MedicineOption(
                                name = medicine.name,
                                isSelected = isSelected,
                                onClick = {
                                    selected = if (isSelected)
                                        selected - medicine
                                    else
                                        selected + medicine
                                }
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)

        Surface(
            modifier = Modifier.fillMaxWidth(),
            color = Color.White
        ) {
            Button(
                onClick = { if (selected.isNotEmpty()) onNext(selected.toList()) },
                enabled = selected.isNotEmpty(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(44.dp),
                shape = RoundedCornerShape(6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Primary,
                    disabledContainerColor = Color(0xFFBDBDBD)
                )
            ) {
                Text(
                    text = when (selected.size) {
                        0    -> "Next"
                        1    -> "Next — ${selected.first().name}"
                        else -> "Next — ${selected.size} medicines selected"
                    },
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
private fun MedicineOption(
    name: String,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isSelected) Color(0xFFE8F0FE) else Color(0xFFFAFAFA))
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) Primary else Color(0xFFE0E0E0),
                shape = RoundedCornerShape(8.dp)
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = name,
            fontSize = 14.sp,
            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (isSelected) Primary else TextPrimary
        )
        if (isSelected) {
            Icon(
                imageVector = Icons.Default.Check,
                contentDescription = null,
                tint = Primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}