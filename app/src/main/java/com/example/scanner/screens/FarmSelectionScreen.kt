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
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

data class FarmSelection(
    val personId: Long,
    val personName: String,
    val bunrId: Long,
    val bunrName: String,
    val farmName: String?
) {
    fun toFarmItem() = FarmItem(
        id = bunrId,
        name = bunrName,
        owner = null,
        province = null,
        farmName = farmName,
        farmNumber = null,
        bunrUuid = null
    )
}

@Composable
fun FarmSelectionScreen(
    cacheRepository: vet.buffalo.scanner.data.repositories.CacheRepository,
    onConfirm: (FarmSelection) -> Unit,
    onSkip: () -> Unit
) {
    val context = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var step by remember { mutableStateOf(1) }

    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var personsLoading by remember { mutableStateOf(true) }
    var personsError by remember { mutableStateOf<String?>(null) }
    var personSearchQuery by remember { mutableStateOf("") }
    var personSearchActive by remember { mutableStateOf(false) }

    var selectedPerson by remember { mutableStateOf<PersonItem?>(null) }
    var farms by remember { mutableStateOf<List<FarmItem>>(emptyList()) }
    var farmsLoading by remember { mutableStateOf(false) }
    var farmsError by remember { mutableStateOf<String?>(null) }
    var farmSearchQuery by remember { mutableStateOf("") }
    var farmSearchActive by remember { mutableStateOf(false) }

    var allFarmsMap by remember { mutableStateOf<Map<Long, List<FarmItem>>>(emptyMap()) }

    val scope = rememberCoroutineScope()

    // Always hide the system keyboard — we use custom keyboard only
    LaunchedEffect(personSearchActive, farmSearchActive) {
        keyboardController?.hide()
    }

    LaunchedEffect(Unit) {
        // 1. Load from cache first — instant, no network needed
        withContext(Dispatchers.IO) {
            val cachedPersons = cacheRepository.getCachedPersons()
            val cachedFarmsMap = cacheRepository.getAllCachedFarms()
            if (cachedPersons.isNotEmpty()) {
                persons = cachedPersons
                allFarmsMap = cachedFarmsMap
                personsLoading = false
            }
        }

        // 2. Try API to refresh
        withContext(Dispatchers.IO) {
            try {
                val resp = vet.buffalo.scanner.api.authApi.getUserPersons()
                if (resp.isSuccessful) {
                    val result = parsePersons(resp.body())
                    cacheRepository.cachePersons(result.persons)
                    cacheRepository.cacheAllFarms(result.farmsByPersonId)
                    persons = result.persons
                    allFarmsMap = result.farmsByPersonId
                }
            } catch (_: Exception) {
                // Offline — cache (even if empty) is the truth; no error needed.
            }
        }
        personsLoading = false
    }

    fun loadFarmsFor(person: PersonItem) {
        selectedPerson = person
        farmsError = null
        farmSearchQuery = ""
        farmSearchActive = false
        step = 2
        farms = allFarmsMap[person.id] ?: emptyList()
    }

    val filteredPersons = if (personSearchQuery.isBlank()) persons else persons.filter {
        it.name.contains(personSearchQuery, ignoreCase = true) ||
            (it.email?.contains(personSearchQuery, ignoreCase = true) == true)
    }

    val filteredFarms = if (farmSearchQuery.isBlank()) farms else farms.filter {
        it.name.contains(farmSearchQuery, ignoreCase = true) ||
            (it.farmName?.contains(farmSearchQuery, ignoreCase = true) == true) ||
            (it.farmNumber?.contains(farmSearchQuery, ignoreCase = true) == true)
    }

    // Which field is driving the custom keyboard
    val keyboardVisible = personSearchActive || farmSearchActive

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF5F5F5))
        ) {
            if (step == 1) {
                // ── Pick a person ──────────────────────────────────────────
                SearchInputField(
                    value = personSearchQuery,
                    hint = "Search persons...",
                    isActive = personSearchActive,
                    onClick = {
                        keyboardController?.hide()
                        personSearchActive = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        personsLoading -> CenteredLoader("Loading persons...")
                        personsError != null -> CenteredError(personsError!!)
                        filteredPersons.isEmpty() -> CenteredEmpty(
                            if (personSearchQuery.isBlank()) "No persons found"
                            else "No results for \"$personSearchQuery\""
                        )
                        else -> LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredPersons) { person ->
                                SelectablePersonCard(person = person, onClick = {
                                    personSearchActive = false
                                    loadFarmsFor(person)
                                })
                            }
                            item { Spacer(modifier = Modifier.height(8.dp)) }
                        }
                    }
                }

                if (!keyboardVisible) {
                    Button(
                        onClick = onSkip,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6D6D6)),
                        shape = RoundedCornerShape(10.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text("Skip — no farm assignment", color = Color(0xFF444444), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }

            } else {
                // ── Pick a farm ────────────────────────────────────────────
                selectedPerson?.let { person ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White)
                            .clickable {
                                farmSearchActive = false
                                step = 1
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Primary.copy(alpha = 0.12f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = Primary, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(person.name, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = TextPrimary)
                            Text("Tap to change person", fontSize = 11.sp, color = TextSecondary)
                        }
                        Text("Change", fontSize = 12.sp, color = Primary, fontWeight = FontWeight.Medium)
                    }
                    HorizontalDivider(color = Color(0xFFEEEEEE))
                }

                SearchInputField(
                    value = farmSearchQuery,
                    hint = "Search farms...",
                    isActive = farmSearchActive,
                    onClick = {
                        keyboardController?.hide()
                        farmSearchActive = true
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                )

                Box(modifier = Modifier.weight(1f)) {
                    when {
                        farmsLoading -> CenteredLoader("Loading farms...")
                        farmsError != null -> CenteredError(farmsError!!)
                        filteredFarms.isEmpty() -> CenteredEmpty(
                            if (farmSearchQuery.isBlank()) "No farms found for this person"
                            else "No results for \"$farmSearchQuery\""
                        )
                        else -> LazyColumn(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filteredFarms) { farm ->
                                SelectableFarmCard(farm = farm, onClick = {
                                    val person = selectedPerson ?: return@SelectableFarmCard
                                    farmSearchActive = false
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

                if (!keyboardVisible) {
                    Button(
                        onClick = onSkip,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD6D6D6)),
                        shape = RoundedCornerShape(10.dp),
                        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp)
                    ) {
                        Text("Skip — no farm assignment", color = Color(0xFF444444), fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }

        // Custom keyboard anchored to the bottom of the screen
        CustomKeyboard(
            visible = keyboardVisible,
            mode = KeyboardMode.ALPHA,
            onKeyPress = { char ->
                if (personSearchActive) personSearchQuery += char
                else if (farmSearchActive) farmSearchQuery += char
            },
            onBackspace = {
                if (personSearchActive && personSearchQuery.isNotEmpty())
                    personSearchQuery = personSearchQuery.dropLast(1)
                else if (farmSearchActive && farmSearchQuery.isNotEmpty())
                    farmSearchQuery = farmSearchQuery.dropLast(1)
            },
            onDone = {
                personSearchActive = false
                farmSearchActive = false
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

/** A tappable search bar that shows the custom keyboard when active. */
@Composable
private fun SearchInputField(
    value: String,
    hint: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .border(
                width = if (isActive) 2.dp else 1.dp,
                color = if (isActive) Primary else Color(0xFFDDDDDD),
                shape = RoundedCornerShape(10.dp)
            )
            .background(Color.White, RoundedCornerShape(10.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Default.Search,
                contentDescription = null,
                tint = if (isActive) Primary else TextSecondary,
                modifier = Modifier.size(18.dp)
            )
            if (value.isEmpty()) {
                Text(hint, color = TextSecondary, fontSize = 14.sp)
            } else {
                Text(value, color = TextPrimary, fontSize = 14.sp)
            }
        }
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
