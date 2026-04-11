package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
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
import vet.buffalo.scanner.api.MedicineType
import vet.buffalo.scanner.api.authApi
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

private fun shouldFilterOutMedicineType(name: String): Boolean {
    val filteredMedicines = listOf(
        "Avian Tuberculin"
    )
    return filteredMedicines.any { name.equals(it, ignoreCase = true) }
}

@Composable
fun MedicineTypeSelectionScreen(
    onTypeSelected: (MedicineType) -> Unit
) {
    var types    by remember { mutableStateOf<List<MedicineType>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var errorMsg  by remember { mutableStateOf<String?>(null) }
    val scope   = rememberCoroutineScope()
    val context = LocalContext.current
    val scanDb  = remember { ScanDatabaseHelper(context) }

    fun loadFromApi() {
        isLoading = true
        errorMsg  = null
        scope.launch {
            try {
                val resp = authApi.searchMedicineType()
                if (resp.isSuccessful) {
                    val fetched = resp.body()?.data?.data ?: emptyList()
                    types = fetched
                        .filter { !shouldFilterOutMedicineType(it.name) }
                        .sortedWith(compareByDescending<MedicineType> { it.isVaccine }.thenBy { it.name.lowercase() })
                    scanDb.cacheMedicineTypes(fetched)
                    errorMsg = null
                } else {
                    if (types.isEmpty()) errorMsg = "Failed to load types (${resp.code()})"
                }
            } catch (e: Exception) {
                if (types.isEmpty()) errorMsg = "No connection — offline mode"
            } finally {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        // Show cached types immediately — vaccines first, then alphabetical
        val cached = scanDb.getCachedMedicineTypes()
        if (cached.isNotEmpty()) {
            types     = cached
                .filter { !shouldFilterOutMedicineType(it.name) }
                .sortedWith(compareByDescending<MedicineType> { it.isVaccine }.thenBy { it.name.lowercase() })
            isLoading = false
        }
        // Refresh in background
        scope.launch {
            try {
                val resp = authApi.searchMedicineType()
                if (resp.isSuccessful) {
                    val fetched = resp.body()?.data?.data ?: emptyList()
                    types = fetched
                        .filter { !shouldFilterOutMedicineType(it.name) }
                        .sortedWith(compareByDescending<MedicineType> { it.isVaccine }.thenBy { it.name.lowercase() })
                    scanDb.cacheMedicineTypes(fetched)
                }
            } catch (_: Exception) { }
            finally { isLoading = false }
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
                .padding(horizontal = 20.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Select Treatment Type",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
        }

        HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)

        Box(modifier = Modifier.fillMaxSize()) {
            when {
                isLoading && types.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        CircularProgressIndicator(color = Primary, modifier = Modifier.size(36.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Loading types...", fontSize = 13.sp, color = TextSecondary)
                    }
                }
                types.isEmpty() && errorMsg != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = errorMsg ?: "",
                            fontSize = 14.sp,
                            color = Color(0xFFC62828),
                            fontWeight = FontWeight.Medium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        OutlinedButton(onClick = { loadFromApi() }) {
                            Text("Retry", color = Primary)
                        }
                    }
                }
                types.isEmpty() -> {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text("No treatment types found", fontSize = 14.sp, color = TextSecondary)
                    }
                }
                else -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(types) { type ->
                            MedicineTypeCard(type = type, onClick = { onTypeSelected(type) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MedicineTypeCard(type: MedicineType, onClick: () -> Unit) {
    val accentColor = when {
        type.isVaccine    -> Color(0xFF1565C0)
        type.isControlled -> Color(0xFF6A1B9A)
        type.name.contains("Supplement", ignoreCase = true)  -> Color(0xFF2E7D32)
        type.name.contains("Hormone",    ignoreCase = true)  -> Color(0xFFE65100)
        type.name.contains("Dip",        ignoreCase = true)  -> Color(0xFF00838F)
        type.name.contains("Deworm",     ignoreCase = true)  -> Color(0xFF558B2F)
        type.name.contains("Tuberculin", ignoreCase = true)  -> Color(0xFF4E342E)
        else -> Primary
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFFFAFAFA))
            .border(1.dp, Color(0xFFE0E0E0), RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Coloured indicator bar
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accentColor)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = type.name,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = TextPrimary
            )
            if (type.type != type.name) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = type.type,
                    fontSize = 12.sp,
                    color = TextSecondary
                )
            }
        }
        // Chevron
        Text(
            text = "›",
            fontSize = 22.sp,
            color = Color(0xFFBDBDBD),
            fontWeight = FontWeight.Light
        )
    }
}
