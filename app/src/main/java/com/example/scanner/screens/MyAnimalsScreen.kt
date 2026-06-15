package vet.buffalo.scanner.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import android.content.Intent
import android.net.Uri
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import androidx.compose.ui.graphics.Brush
import vet.buffalo.scanner.animalInfo.CustomKeyboard
import vet.buffalo.scanner.animalInfo.KeyboardMode
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanDatabaseHelper

// ── Colour aliases from shared AppTheme ───────────────────────────────────────
private val PRIMARY_COLOR    = ScanPrimary
private val SECONDARY_COLOR  = ScanSecondary
private val TEXT_LIGHT       = ScanTextLight
private val TEXT_SECONDARY   = ScanTextMuted
private val TEXT_DARK        = ScanTextDark
private val BACKGROUND_LIGHT = ScanBgLight
private val CARD_BG_LIGHT    = ScanCardBg
private val BORDER_LIGHT     = ScanBorder
private val DIVIDER_CLR      = ScanDivider

// ── Root screen ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyAnimalsScreen(
    cacheRepository: vet.buffalo.scanner.data.repositories.CacheRepository,
    animalRepository: vet.buffalo.scanner.data.repositories.AnimalRepository,
    animals: List<AnimalRecord> = emptyList(),
    onBack:  () -> Unit          = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(
                colors = listOf(PRIMARY_COLOR, Color(0xFF3F6F6F))
            ))
    ) {
        PersonsTab(
            cacheRepository = cacheRepository,
            animalRepository = animalRepository,
            onBack = onBack
        )
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// Persons drill-down
// ══════════════════════════════════════════════════════════════════════════════

@Composable
private fun PersonsTab(
    cacheRepository: vet.buffalo.scanner.data.repositories.CacheRepository,
    animalRepository: vet.buffalo.scanner.data.repositories.AnimalRepository,
    onBack: () -> Unit = {}
) {
    val context           = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current

    var persons      by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var allFarmsMap  by remember { mutableStateOf<Map<Long, List<FarmItem>>>(emptyMap()) }
    var loading      by remember { mutableStateOf(true) }
    var searchQuery  by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }

    // Drill-down state
    var selectedPerson by remember { mutableStateOf<PersonItem?>(null) }
    var selectedFarm   by remember { mutableStateOf<FarmItem?>(null) }

    // Back handler: pop drill-down levels before leaving this screen
    BackHandler(enabled = selectedFarm != null) { selectedFarm = null }
    BackHandler(enabled = selectedFarm == null && selectedPerson != null) { selectedPerson = null }
    BackHandler(enabled = selectedFarm == null && selectedPerson == null) { onBack() }

    // Always suppress system keyboard — custom keyboard only
    LaunchedEffect(searchActive) { keyboardController?.hide() }

    // Load persons: cache first, then API refresh
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cached = cacheRepository.getCachedPersons()
            val cachedFarms = cacheRepository.getAllCachedFarms()
            if (cached.isNotEmpty()) {
                persons     = cached
                allFarmsMap = cachedFarms
                loading     = false
            }
        }
        withContext(Dispatchers.IO) {
            try {
                val resp = vet.buffalo.scanner.api.authApi.getUserPersons()
                if (resp.isSuccessful) {
                    val result = parsePersons(resp.body())
                    cacheRepository.cachePersons(result.persons)
                    cacheRepository.cacheAllFarms(result.farmsByPersonId)
                    persons     = result.persons
                    allFarmsMap = result.farmsByPersonId
                }
            } catch (_: Exception) {
                // Offline — cached data is the truth
            }
        }
        loading = false
    }

    // ── Navigation: deepest level first so we can early-return ────────────────

    if (selectedFarm != null && selectedPerson != null) {
        FarmAnimalsPage(
            farm   = selectedFarm!!,
            animalRepository = animalRepository,
            onBack = { selectedFarm = null }
        )
        return
    }

    if (selectedPerson != null) {
        PersonFarmsPage(
            person = selectedPerson!!,
            farms  = allFarmsMap[selectedPerson!!.id] ?: emptyList(),
            onFarmClick = { farm -> selectedFarm = farm },
            onBack = { selectedPerson = null }
        )
        return
    }

    // ── Persons list ──────────────────────────────────────────────────────────
    val filtered = if (searchQuery.isBlank()) persons else persons.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
            it.email?.contains(searchQuery, ignoreCase = true) == true ||
            it.phone?.contains(searchQuery, ignoreCase = true) == true
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF5F5F5))
        ) {
            // Search bar
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .height(50.dp)
                    .border(
                        width = if (searchActive) 2.dp else 1.dp,
                        color = if (searchActive) SECONDARY_COLOR else BORDER_LIGHT,
                        shape = RoundedCornerShape(12.dp)
                    )
                    .background(CARD_BG_LIGHT, RoundedCornerShape(12.dp))
                    .clickable {
                        keyboardController?.hide()
                        searchActive = true
                    }
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = null,
                        tint = if (searchActive) SECONDARY_COLOR else TEXT_SECONDARY,
                        modifier = Modifier.size(18.dp)
                    )
                    if (searchQuery.isEmpty()) {
                        Text("Search persons...", color = TEXT_SECONDARY, fontSize = 14.sp)
                    } else {
                        Text(searchQuery, color = TEXT_DARK, fontSize = 14.sp)
                    }
                }
            }

            when {
                loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = SECONDARY_COLOR, strokeWidth = 3.dp)
                            Text("Loading persons...", color = TEXT_LIGHT, fontSize = 14.sp)
                        }
                    }
                }
                filtered.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (searchQuery.isBlank()) "No persons found" else "No results for \"$searchQuery\"",
                            color = TEXT_LIGHT,
                            fontSize = 14.sp
                        )
                    }
                }
                else -> {
                    Text(
                        "${filtered.size} person${if (filtered.size != 1) "s" else ""}",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        color    = TEXT_LIGHT,
                        fontSize = 12.sp
                    )
                    LazyColumn(
                        modifier        = Modifier.fillMaxSize(),
                        contentPadding  = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(filtered) { _, person ->
                            PersonListCard(person = person, onClick = { selectedPerson = person })
                        }
                        item { Spacer(modifier = Modifier.height(16.dp)) }
                    }
                }
            }
        }

        // Custom alphanumeric keyboard anchored at the bottom
        CustomKeyboard(
            visible   = searchActive,
            mode      = KeyboardMode.ALPHA,
            onKeyPress = { char -> searchQuery += char },
            onBackspace = { if (searchQuery.isNotEmpty()) searchQuery = searchQuery.dropLast(1) },
            onDone    = { searchActive = false },
            modifier  = Modifier.align(Alignment.BottomCenter)
        )
    }
}

// ── Person card ───────────────────────────────────────────────────────────────

@Composable
private fun PersonListCard(person: PersonItem, onClick: () -> Unit) {
    Card(
        modifier  = Modifier.fillMaxWidth().clickable { onClick() },
        colors    = CardDefaults.cardColors(containerColor = CARD_BG_LIGHT),
        shape     = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Avatar with initials
            val initials = person.name.split(" ")
                .take(2)
                .mapNotNull { it.firstOrNull()?.uppercase() }
                .joinToString("")
                .ifEmpty { "?" }
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(SECONDARY_COLOR.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Text(initials, color = SECONDARY_COLOR, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    person.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize   = 16.sp,
                    color      = TEXT_DARK,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                if (!person.email.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(person.email, fontSize = 13.sp, color = TEXT_SECONDARY, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View farms",
                tint               = TEXT_SECONDARY,
                modifier           = Modifier.size(20.dp)
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// Level 2 — Farms page for a selected person
// ══════════════════════════════════════════════════════════════════════════════

@Composable
private fun PersonFarmsPage(
    person      : PersonItem,
    farms       : List<FarmItem>,
    onFarmClick : (FarmItem) -> Unit,
    onBack      : () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F5))
    ) {
        // Top bar
        Surface(color = PRIMARY_COLOR, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = "Back", tint = TEXT_LIGHT)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        person.name,
                        fontSize   = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color      = TEXT_LIGHT,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis
                    )
                    Text("Farms", fontSize = 14.sp, color = TEXT_LIGHT.copy(alpha = 0.8f))
                }
            }
        }

        // Content
        when {
            farms.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No farms found for this person", color = TEXT_SECONDARY, fontSize = 14.sp)
                }
            }
            else -> {
                Text(
                    "${farms.size} farm${if (farms.size != 1) "s" else ""}",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color    = TEXT_SECONDARY,
                    fontSize = 12.sp
                )
                LazyColumn(
                    modifier        = Modifier.fillMaxSize(),
                    contentPadding  = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(farms) { _, farm ->
                        FarmListCard(farm = farm, onClick = { onFarmClick(farm) })
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

// ── Farm card ─────────────────────────────────────────────────────────────────

@Composable
private fun FarmListCard(farm: FarmItem, onClick: () -> Unit) {
    Card(
        modifier  = Modifier.fillMaxWidth().clickable { onClick() },
        colors    = CardDefaults.cardColors(containerColor = CARD_BG_LIGHT),
        shape     = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        border    = androidx.compose.foundation.BorderStroke(1.dp, BORDER_LIGHT)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(SECONDARY_COLOR.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Agriculture, contentDescription = null, tint = SECONDARY_COLOR, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    farm.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize   = 15.sp,
                    color      = TEXT_DARK,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                if (!farm.farmName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    val farmLabel = if (!farm.farmNumber.isNullOrBlank()) "${farm.farmName} (${farm.farmNumber})" else farm.farmName
                    Text(farmLabel, fontSize = 13.sp, color = TEXT_DARK, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                }
                if (!farm.owner.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(farm.owner, fontSize = 12.sp, color = TEXT_SECONDARY, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View animals",
                tint               = TEXT_SECONDARY,
                modifier           = Modifier.size(20.dp)
            )
        }
    }
}

// ══════════════════════════════════════════════════════════════════════════════
// Level 3 — Animals page for a selected farm
// ══════════════════════════════════════════════════════════════════════════════

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FarmAnimalsPage(
    farm   : FarmItem,
    animalRepository: vet.buffalo.scanner.data.repositories.AnimalRepository,
    onBack : () -> Unit
) {
    var farmAnimals by remember { mutableStateOf<List<AnimalRecord>>(emptyList()) }
    var loading     by remember { mutableStateOf(true) }

    LaunchedEffect(farm.id) {
        withContext(Dispatchers.IO) {
            // 1. Show cached data immediately — instant, no network needed
            farmAnimals = animalRepository.getAnimalsForFarm(farm.id.toString())
            loading = false

            // 2. Refresh from API using the bunr UUID
            val uuid = farm.bunrUuid
            if (uuid != null) {
                try {
                    val resp = vet.buffalo.scanner.api.authApi.getAnimalsByBunrUuid(uuid)
                    if (resp.isSuccessful) {
                        val fresh = parseAnimals(resp.body())
                        // Clear this farm's cached animals first so any animals
                        // deleted on the server are also removed locally.
                        animalRepository.deleteAnimalsForFarm(farm.id.toString())
                        fresh.forEach { animalRepository.upsertAnimal(it) }
                        farmAnimals = animalRepository.getAnimalsForFarm(farm.id.toString())
                    }
                } catch (_: Exception) {
                    // Offline or server error — keep showing cached data as-is
                }
            }
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F5))
    ) {
        // Top bar
        Surface(color = PRIMARY_COLOR, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = "Back", tint = TEXT_LIGHT)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        farm.name,
                        fontSize   = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color      = TEXT_LIGHT,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis
                    )
                    if (!farm.farmName.isNullOrBlank()) {
                        Text(farm.farmName, fontSize = 14.sp, color = TEXT_LIGHT.copy(alpha = 0.8f))
                    } else {
                        Text("Animals", fontSize = 14.sp, color = TEXT_LIGHT.copy(alpha = 0.8f))
                    }
                }
            }
        }

        // Content
        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = SECONDARY_COLOR, strokeWidth = 3.dp)
                        Text("Loading animals...", color = TEXT_LIGHT, fontSize = 14.sp)
                    }
                }
            }
            farmAnimals.isEmpty() -> {
                val context = LocalContext.current
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                        modifier = Modifier.padding(32.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(CircleShape)
                                .background(SECONDARY_COLOR.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Pets,
                                contentDescription = null,
                                tint     = SECONDARY_COLOR.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            "No animals found on this farm.",
                            color      = TEXT_DARK,
                            textAlign  = TextAlign.Center,
                            fontWeight = FontWeight.SemiBold,
                            fontSize   = 15.sp
                        )
                        Text(
                            "Add your animals on the Buffalo Analytics website and they will appear here automatically.",
                            color      = TEXT_SECONDARY,
                            textAlign  = TextAlign.Center,
                            fontSize   = 13.sp,
                            lineHeight = 20.sp
                        )
                        Button(
                            onClick = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://app.buffalo.vet"))
                                context.startActivity(intent)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = PRIMARY_COLOR),
                            shape  = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                Icons.Default.OpenInBrowser,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Go to Buffalo Analytics", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            else -> {
                Text(
                    "${farmAnimals.size} animal${if (farmAnimals.size != 1) "s" else ""}",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color    = TEXT_SECONDARY,
                    fontSize = 12.sp
                )
                LazyColumn(
                    modifier        = Modifier.fillMaxSize(),
                    contentPadding  = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(farmAnimals, key = { _, a -> a.id }) { _, animal ->
                        AnimalCard(animal)
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

// ── Animal card ───────────────────────────────────────────────────────────────

@Composable
private fun AnimalCard(animal: AnimalRecord) {
        val (statusBg, statusFg) = when (animal.status?.lowercase()) {
            "active"   -> Color(0xFFE8F5E9) to Color(0xFF2E7D32) // Green for active
            "sold"     -> Color(0xFFFFF3E0) to Color(0xFFE65100) // Orange for sold
            "deceased" -> Color(0xFFFFEBEE) to Color(0xFFC62828) // Red for deceased
            "inactive" -> Color(0xFFF0F0F0) to TEXT_DARK          // Light gray for inactive
            else       -> Color(0xFFF0F0F0) to TEXT_DARK
        }

    Card(
        modifier  = Modifier.fillMaxWidth(),
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        shape     = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Animal icon / species initial avatar

            Column(modifier = Modifier.weight(1f)) {
                // Primary label: tag name / visual tag / animal name
                val primaryLabel = when {
                    !animal.visualTag.isNullOrBlank() -> animal.visualTag
                    !animal.name.isNullOrBlank()      -> animal.name
                    else                              -> "Unnamed"
                }
                Text(
                    primaryLabel,
                    fontWeight = FontWeight.Bold,
                    fontSize   = 16.sp,
                    color      = TEXT_DARK,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )

                // RFID number — smaller, below the tag name
                if (!animal.rfidTag.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        animal.rfidTag,
                        fontSize   = 12.sp,
                        color      = TEXT_SECONDARY,
                        fontFamily = FontFamily.Monospace,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis
                    )
                }

            }

            // Status chip
            if (animal.status != null) {
                Spacer(modifier = Modifier.width(8.dp))
                Surface(shape = RoundedCornerShape(20.dp), color = statusBg) {
                    Text(
                        animal.status.replaceFirstChar { it.uppercaseChar() },
                        fontSize   = 10.sp,
                        color      = statusFg,
                        fontWeight = FontWeight.SemiBold,
                        modifier   = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
        }
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun EmptyAnimalsState(message: String) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            message,
            color      = TEXT_SECONDARY,
            textAlign  = TextAlign.Center,
            fontSize   = 14.sp,
            lineHeight = 22.sp
        )
    }
}

// ── Animals streaming JSON parser ─────────────────────────────────────────────
//
// Parses GET /animals/get-animals-by-isolation-id-and-bunr-uuid response.
// Uses Gson's token-based JsonReader so the full response is never buffered in RAM.
// Supported response shapes:
//   • { "data": [ … ] }  — wrapped array
//   • [ … ]              — bare root array

internal fun parseAnimals(body: ResponseBody?): List<AnimalRecord> {
    if (body == null) return emptyList()
    val results = mutableListOf<AnimalRecord>()
    val reader  = JsonReader(body.charStream())
    reader.isLenient = true
    try {
        parseAnimalsRoot(reader, results)
    } catch (e: Exception) {
        android.util.Log.w("ParseAnimals", "Streaming parse error: ${e.message}")
    } finally {
        runCatching { reader.close() }
    }
    return results
}

private fun parseAnimalsRoot(reader: JsonReader, out: MutableList<AnimalRecord>) {
    when (reader.peek()) {
        JsonToken.BEGIN_ARRAY  -> readAnimalArray(reader, out)
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            while (reader.hasNext()) {
                if (reader.nextName() == "data" && reader.peek() == JsonToken.BEGIN_ARRAY) {
                    readAnimalArray(reader, out)
                } else {
                    reader.skipValue()
                }
            }
            reader.endObject()
        }
        else -> {}
    }
}

private fun readAnimalArray(reader: JsonReader, out: MutableList<AnimalRecord>) {
    reader.beginArray()
    while (reader.hasNext()) {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) { reader.skipValue(); continue }
        readAnimalEntry(reader)?.let { out.add(it) }
    }
    reader.endArray()
}

private fun readAnimalEntry(reader: JsonReader): AnimalRecord? {
    var uuid: String?            = null
    var animalId: Long?          = null
    var rfidTag: String?         = null
    var visualTag: String?       = null
    var name: String?            = null
    var species: String?         = null
    var sex: String?             = null
    var dob: String?             = null
    var farmId: String?          = null
    var isolationStatus: String? = null
    var animalNotes: String?     = null
    var groupName: String?       = null

    reader.beginObject()
    while (reader.hasNext()) {
        when (reader.nextName()) {
            "uuid"             -> uuid            = animalReadString(reader)
            "animal_id"        -> animalId        = animalReadLong(reader)
            "name"             -> name            = animalReadString(reader)
            "sex"              -> sex             = normaliseSex(animalReadString(reader))
            "date_of_birth"    -> dob             = animalReadString(reader)
            "farm_id"          -> farmId          = animalReadLong(reader)?.toString()
            "isolation_status" -> isolationStatus = animalReadString(reader)
            "notes"            -> animalNotes     = animalReadString(reader)
            "species"          -> species         = readSpeciesName(reader)
            "animal_tags"      -> rfidTag         = readFirstTagId(reader)
            "external_tags"    -> visualTag       = readFirstExternalTag(reader)
            "group_name"       -> groupName       = animalReadString(reader)
            "mark"             -> groupName       = animalReadString(reader)
            else               -> reader.skipValue()
        }
    }
    reader.endObject()

    val id = uuid ?: return null
    return AnimalRecord(
        id          = id,
        animalId    = animalId,
        rfidTag     = rfidTag,
        visualTag   = visualTag,
        name        = name,
        species     = species,
        breed       = null,
        sex         = sex,
        dateOfBirth = dob,
        farmId      = farmId,
        status      = mapIsolationStatus(isolationStatus),
        lastUpdated = System.currentTimeMillis(),
        notes       = animalNotes,
        groupName   = groupName
    )
}

/** Reads species object and returns common_name. */
private fun readSpeciesName(reader: JsonReader): String? {
    if (reader.peek() != JsonToken.BEGIN_OBJECT) { reader.skipValue(); return null }
    var commonName: String? = null
    reader.beginObject()
    while (reader.hasNext()) {
        if (reader.nextName() == "common_name") commonName = animalReadString(reader)
        else reader.skipValue()
    }
    reader.endObject()
    return commonName
}

/** Reads animal_tags array and returns the first tag_id. */
private fun readFirstTagId(reader: JsonReader): String? {
    if (reader.peek() != JsonToken.BEGIN_ARRAY) { reader.skipValue(); return null }
    var tagId: String? = null
    reader.beginArray()
    if (reader.hasNext() && reader.peek() == JsonToken.BEGIN_OBJECT) {
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "tag_id" && tagId == null) tagId = animalReadString(reader)
            else reader.skipValue()
        }
        reader.endObject()
    }
    while (reader.hasNext()) reader.skipValue()
    reader.endArray()
    return tagId
}

/** Reads external_tags array and returns the first animal_external_tag value. */
private fun readFirstExternalTag(reader: JsonReader): String? {
    if (reader.peek() != JsonToken.BEGIN_ARRAY) { reader.skipValue(); return null }
    var tag: String? = null
    reader.beginArray()
    if (reader.hasNext() && reader.peek() == JsonToken.BEGIN_OBJECT) {
        reader.beginObject()
        while (reader.hasNext()) {
            if (reader.nextName() == "animal_external_tag" && tag == null) tag = animalReadString(reader)
            else reader.skipValue()
        }
        reader.endObject()
    }
    while (reader.hasNext()) reader.skipValue()
    reader.endArray()
    return tag
}

/** Maps API isolation_status to a human-readable status string. */
private fun mapIsolationStatus(raw: String?): String = when (raw?.uppercase()) {
    null, "NO_ISOLATION" -> "active"
    "IN_ISOLATION"       -> "inactive"
    else                 -> raw.lowercase()
}

/** Normalises "male"/"female" → "M"/"F". */
private fun normaliseSex(raw: String?): String? = when (raw?.lowercase()) {
    "male"   -> "M"
    "female" -> "F"
    else     -> raw
}

private fun animalReadString(reader: JsonReader): String? = try {
    when (reader.peek()) {
        JsonToken.NULL   -> { reader.nextNull(); null }
        JsonToken.STRING -> reader.nextString().takeIf { it.isNotBlank() }
        JsonToken.NUMBER -> reader.nextString()
        else             -> { reader.skipValue(); null }
    }
} catch (_: Exception) { null }

private fun animalReadLong(reader: JsonReader): Long? = try {
    when (reader.peek()) {
        JsonToken.NULL   -> { reader.nextNull(); null }
        JsonToken.NUMBER -> reader.nextLong()
        JsonToken.STRING -> reader.nextString().toLongOrNull()
        else             -> { reader.skipValue(); null }
    }
} catch (_: Exception) { null }
