package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

data class FarmSelection(
    val personId: Long,
    val personName: String,
    val bunrId: Long,
    val bunrName: String,
    val farmName: String?
)

@Composable
fun FarmSelectionScreen(
    onConfirm: (FarmSelection) -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val scanDb = remember { vet.buffalo.scanner.data.ScanDatabaseHelper(context) }

    var step by remember { mutableStateOf(1) } // 1 = pick person, 2 = pick farm

    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var personsLoading by remember { mutableStateOf(true) }
    var personsError by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var selectedPerson by remember { mutableStateOf<PersonItem?>(null) }
    var farms by remember { mutableStateOf<List<FarmItem>>(emptyList()) }
    var farmsLoading by remember { mutableStateOf(false) }
    var farmsError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    // Load persons on launch
    LaunchedEffect(Unit) {
        personsLoading = true
        personsError = null
        try {
            val resp = withContext(Dispatchers.IO) {
                vet.buffalo.scanner.api.authApi.getUserPersons()
            }
            if (resp.isSuccessful) {
                val apiPersons = parsePersons(resp.body())
                persons = apiPersons
                withContext(Dispatchers.IO) { scanDb.cachePersons(apiPersons) }
                personsError = null
            } else {
                val cached = withContext(Dispatchers.IO) { scanDb.getCachedPersons() }
                persons = cached
                personsError = if (cached.isEmpty()) "Failed to load persons (${resp.code()})" else null
            }
        } catch (e: Exception) {
            val cached = withContext(Dispatchers.IO) { scanDb.getCachedPersons() }
            persons = cached
            personsError = if (cached.isEmpty()) (e.message ?: "Network error") else null
        }
        personsLoading = false
    }

    fun loadFarmsFor(person: PersonItem) {
        selectedPerson = person
        farms = emptyList()
        farmsError = null
        farmsLoading = true
        step = 2
        scope.launch {
            try {
                val resp = withContext(Dispatchers.IO) {
                    vet.buffalo.scanner.api.authApi.getPersonFarms(person.id)
                }
                if (resp.isSuccessful) {
                    val apiFarms = parseFarms(resp.body())
                    farms = apiFarms
                    withContext(Dispatchers.IO) { scanDb.cacheFarmsForPerson(person.id, apiFarms) }
                } else {
                    val cached = withContext(Dispatchers.IO) { scanDb.getCachedFarmsForPerson(person.id) }
                    farms = cached
                    farmsError = if (cached.isEmpty()) "Failed to load farms (${resp.code()})" else null
                }
            } catch (e: Exception) {
                val cached = withContext(Dispatchers.IO) { scanDb.getCachedFarmsForPerson(person.id) }
                farms = cached
                farmsError = if (cached.isEmpty()) (e.message ?: "Network error") else null
            }
            farmsLoading = false
        }
    }

    val filteredPersons = if (searchQuery.isBlank()) persons else persons.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
        (it.email?.contains(searchQuery, ignoreCase = true) == true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F5))
    ) {
        // Step indicator
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            StepDot(number = 1, label = "Person", active = step == 1, done = step > 1)
            HorizontalDivider(modifier = Modifier.weight(1f), color = if (step > 1) Primary else Color(0xFFDDDDDD), thickness = 1.5.dp)
            StepDot(number = 2, label = "Farm", active = step == 2, done = false)
        }

        HorizontalDivider(color = Color(0xFFEEEEEE))

        if (step == 1) {
            // ── Step 1: Pick a person ─────────────────────────────────────────
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                placeholder = { Text("Search persons...", color = TextSecondary, fontSize = 14.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp)) },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Primary,
                    unfocusedBorderColor = Color(0xFFDDDDDD),
                    focusedContainerColor = Color.White,
                    unfocusedContainerColor = Color.White
                ),
                shape = RoundedCornerShape(10.dp)
            )

            Box(modifier = Modifier.weight(1f)) {
                when {
                    personsLoading -> CenteredLoader("Loading persons...")
                    personsError != null -> CenteredError(personsError!!)
                    filteredPersons.isEmpty() -> CenteredEmpty(
                        if (searchQuery.isBlank()) "No persons found" else "No results for \"$searchQuery\""
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filteredPersons) { person ->
                            SelectablePersonCard(person = person, onClick = { loadFarmsFor(person) })
                        }
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFEEEEEE))
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text("Skip — no farm assignment", color = TextSecondary, fontSize = 13.sp)
            }

        } else {
            // ── Step 2: Pick a farm from that person ─────────────────────────
            selectedPerson?.let { person ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.White)
                        .clickable { step = 1 }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(Primary.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null, tint = Primary, modifier = Modifier.size(15.dp))
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Selected person", fontSize = 10.sp, color = TextSecondary)
                        Text(person.name, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                    }
                    Text("Change", fontSize = 12.sp, color = Primary, fontWeight = FontWeight.Medium)
                }
                HorizontalDivider(color = Color(0xFFEEEEEE))
            }

            Box(modifier = Modifier.weight(1f)) {
                when {
                    farmsLoading -> CenteredLoader("Loading farms...")
                    farmsError != null -> CenteredError(farmsError!!)
                    farms.isEmpty() -> CenteredEmpty("No farms found for this person")
                    else -> LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(farms) { farm ->
                            SelectableFarmCard(farm = farm, onClick = {
                                val person = selectedPerson ?: return@SelectableFarmCard
                                onConfirm(
                                    FarmSelection(
                                        personId   = person.id,
                                        personName = person.name,
                                        bunrId     = farm.id,
                                        bunrName   = farm.name,
                                        farmName   = farm.farmName
                                    )
                                )
                            })
                        }
                        item { Spacer(modifier = Modifier.height(8.dp)) }
                    }
                }
            }

            HorizontalDivider(color = Color(0xFFEEEEEE))
            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Text("Skip — no farm assignment", color = TextSecondary, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun StepDot(number: Int, label: String, active: Boolean, done: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(if (active || done) Primary else Color(0xFFDDDDDD)),
            contentAlignment = Alignment.Center
        ) {
            if (done) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(11.dp))
            } else {
                Text("$number", color = if (active) Color.White else Color(0xFF999999), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, fontSize = 9.sp, color = if (active || done) Primary else Color(0xFF999999), fontWeight = if (active) FontWeight.Bold else FontWeight.Normal)
    }
}

@Composable
private fun SelectablePersonCard(person: PersonItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val initials = person.name.split(" ").take(2)
                .mapNotNull { it.firstOrNull()?.uppercase() }.joinToString("").ifEmpty { "?" }
            Box(
                modifier = Modifier.size(38.dp).clip(CircleShape).background(Primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(initials, color = Primary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(person.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!person.email.isNullOrBlank()) {
                    Text(person.email, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun SelectableFarmCard(farm: FarmItem, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8E8E8))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(38.dp).clip(RoundedCornerShape(9.dp)).background(Primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Agriculture, contentDescription = null, tint = Primary, modifier = Modifier.size(20.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(farm.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (!farm.farmName.isNullOrBlank()) {
                    val label = if (!farm.farmNumber.isNullOrBlank()) "${farm.farmName} (${farm.farmNumber})" else farm.farmName
                    Text(label, fontSize = 12.sp, color = TextPrimary, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!farm.province.isNullOrBlank()) {
                    Text(farm.province, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = Color(0xFFBDBDBD), modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CenteredLoader(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(color = Primary, strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            Text(text, color = TextSecondary, fontSize = 14.sp)
        }
    }
}

@Composable
private fun CenteredError(msg: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(msg, color = Color(0xFFD32F2F), fontSize = 14.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun CenteredEmpty(msg: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(msg, color = TextSecondary, fontSize = 14.sp)
    }
}
