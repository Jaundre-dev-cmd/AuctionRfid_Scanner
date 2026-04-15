package vet.buffalo.scanner.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import vet.buffalo.scanner.animalInfo.CustomKeyboard
import vet.buffalo.scanner.animalInfo.KeyboardMode
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanDatabaseHelper
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

// ── Shared colours ────────────────────────────────────────────────────────────
private val HEADER_BG   = Color(0xFF1A237E)
private val ROW_ODD     = Color.White
private val ROW_EVEN    = Color(0xFFF5F5F5)
private val DIVIDER_CLR = Color(0xFFDDDDDD)

// ── Animals table column widths ───────────────────────────────────────────────
private val AN_NUM    = 36.dp
private val AN_TAG    = 70.dp
private val AN_RFID   = 150.dp
private val AN_NAME   = 100.dp
private val AN_BREED  = 110.dp
private val AN_SEX    = 46.dp
private val AN_DOB    = 100.dp
private val AN_STATUS = 80.dp

// ── Root screen ───────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyAnimalsScreen(animals: List<AnimalRecord> = emptyList()) {
    // Persons drill-down fills the full screen — no inner tab bar.
    // The top-level "Scanned Animals / Animals" tabs in MyScansScreen handle
    // switching between scan history and this persons-based view.
    PersonsTab()
}

// ══════════════════════════════════════════════════════════════════════════════
// Persons drill-down
// ══════════════════════════════════════════════════════════════════════════════

@Composable
private fun PersonsTab() {
    val context           = LocalContext.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scanDb            = remember { ScanDatabaseHelper(context) }

    var persons      by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var allFarmsMap  by remember { mutableStateOf<Map<Long, List<FarmItem>>>(emptyMap()) }
    var loading      by remember { mutableStateOf(true) }
    var searchQuery  by remember { mutableStateOf("") }
    var searchActive by remember { mutableStateOf(false) }

    // Drill-down state
    var selectedPerson by remember { mutableStateOf<PersonItem?>(null) }
    var selectedFarm   by remember { mutableStateOf<FarmItem?>(null) }

    // Always suppress system keyboard — custom keyboard only
    LaunchedEffect(searchActive) { keyboardController?.hide() }

    // Load persons: cache first, then API refresh
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val cached = scanDb.getCachedPersons()
            val cachedFarms = scanDb.getAllCachedFarms()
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
                    scanDb.cachePersons(result.persons)
                    scanDb.cacheAllFarms(result.farmsByPersonId)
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
            scanDb = scanDb,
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
                        color = if (searchActive) Primary else Color(0xFFDDDDDD),
                        shape = RoundedCornerShape(12.dp)
                    )
                    .background(Color.White, RoundedCornerShape(12.dp))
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
                        tint = if (searchActive) Primary else TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                    if (searchQuery.isEmpty()) {
                        Text("Search persons...", color = TextSecondary, fontSize = 14.sp)
                    } else {
                        Text(searchQuery, color = TextPrimary, fontSize = 14.sp)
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
                            CircularProgressIndicator(color = Primary, strokeWidth = 3.dp)
                            Text("Loading persons...", color = TextSecondary, fontSize = 14.sp)
                        }
                    }
                }
                filtered.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (searchQuery.isBlank()) "No persons found" else "No results for \"$searchQuery\"",
                            color = TextSecondary,
                            fontSize = 14.sp
                        )
                    }
                }
                else -> {
                    Text(
                        "${filtered.size} person${if (filtered.size != 1) "s" else ""}",
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        color    = TextSecondary,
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
        colors    = CardDefaults.cardColors(containerColor = Color.White),
        shape     = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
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
                    .background(Primary.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Text(initials, color = Primary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    person.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize   = 15.sp,
                    color      = TextPrimary,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                if (!person.email.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(person.email, fontSize = 13.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!person.phone.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(person.phone, fontSize = 13.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (!person.role.isNullOrBlank()) {
                Surface(shape = RoundedCornerShape(6.dp), color = Primary.copy(alpha = 0.1f)) {
                    Text(
                        person.role,
                        modifier   = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize   = 11.sp,
                        color      = Primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View farms",
                tint               = Color(0xFFBDBDBD),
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
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = "Back", tint = Color(0xFF424242))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        person.name,
                        fontSize   = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color      = TextPrimary,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis
                    )
                    Text("Farms", fontSize = 13.sp, color = TextSecondary)
                }
            }
        }

        // Content
        when {
            farms.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No farms found for this person", color = TextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                Text(
                    "${farms.size} farm${if (farms.size != 1) "s" else ""}",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color    = TextSecondary,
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
        colors    = CardDefaults.cardColors(containerColor = Color(0xFFF8F8F8)),
        shape     = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border    = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8E8E8))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Agriculture, contentDescription = null, tint = Primary, modifier = Modifier.size(22.dp))
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    farm.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize   = 14.sp,
                    color      = TextPrimary,
                    maxLines   = 1,
                    overflow   = TextOverflow.Ellipsis
                )
                if (!farm.farmName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    val farmLabel = if (!farm.farmNumber.isNullOrBlank()) "${farm.farmName} (${farm.farmNumber})" else farm.farmName
                    Text(farmLabel, fontSize = 12.sp, color = TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
                }
                if (!farm.owner.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(farm.owner, fontSize = 12.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (!farm.province.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(farm.province, fontSize = 11.sp, color = TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Text(
                "ID ${farm.id}",
                fontSize   = 11.sp,
                color      = Primary,
                fontWeight = FontWeight.Medium,
                modifier   = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Primary.copy(alpha = 0.08f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View animals",
                tint               = Color(0xFFBDBDBD),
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
    scanDb : ScanDatabaseHelper,
    onBack : () -> Unit
) {
    var farmAnimals by remember { mutableStateOf<List<AnimalRecord>>(emptyList()) }
    var loading     by remember { mutableStateOf(true) }

    LaunchedEffect(farm.id) {
        withContext(Dispatchers.IO) {
            // 1. Show cached data immediately — instant, no network needed
            farmAnimals = scanDb.getAnimalsForFarm(farm.id.toString())
            loading = false

            // 2. Refresh from API using the bunr UUID
            val uuid = farm.bunrUuid
            if (uuid != null) {
                try {
                    val resp = vet.buffalo.scanner.api.authApi.getAnimalsByBunrUuid(uuid)
                    if (resp.isSuccessful) {
                        val fresh = parseAnimals(resp.body())
                        fresh.forEach { scanDb.upsertAnimal(it) }
                        farmAnimals = scanDb.getAnimalsForFarm(farm.id.toString())
                    }
                } catch (_: Exception) {
                    // Offline or server error — cached data is the truth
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
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.Close, contentDescription = "Back", tint = Color(0xFF424242))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        farm.name,
                        fontSize   = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color      = TextPrimary,
                        maxLines   = 1,
                        overflow   = TextOverflow.Ellipsis
                    )
                    if (!farm.farmName.isNullOrBlank()) {
                        Text(farm.farmName, fontSize = 13.sp, color = TextSecondary)
                    } else {
                        Text("Animals", fontSize = 13.sp, color = TextSecondary)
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
                        CircularProgressIndicator(color = Primary, strokeWidth = 3.dp)
                        Text("Loading animals...", color = TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            farmAnimals.isEmpty() -> {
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
                                .background(Primary.copy(alpha = 0.08f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Pets,
                                contentDescription = null,
                                tint     = Primary.copy(alpha = 0.5f),
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            "Animals for this farm will appear here once the API is connected.",
                            color      = TextSecondary,
                            textAlign  = TextAlign.Center,
                            fontSize   = 14.sp,
                            lineHeight = 22.sp
                        )
                    }
                }
            }
            else -> {
                Text(
                    "${farmAnimals.size} animal${if (farmAnimals.size != 1) "s" else ""}",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color    = TextSecondary,
                    fontSize = 12.sp
                )
                val hScroll = rememberScrollState()
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    stickyHeader { AnimalsHeader(hScroll) }
                    itemsIndexed(farmAnimals, key = { _, a -> a.id }) { idx, animal ->
                        AnimalRow(rowNum = idx + 1, animal = animal, isEven = idx % 2 == 1, hScroll = hScroll)
                        HorizontalDivider(color = DIVIDER_CLR, thickness = 0.5.dp)
                    }
                }
            }
        }
    }
}

// ── Animals table composables ─────────────────────────────────────────────────

@Composable
private fun AnimalsHeader(hScroll: ScrollState) {
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(HEADER_BG)
            .fillMaxWidth()
    ) {
        HCell("#",       AN_NUM)
        HCell("Tag #",   AN_TAG)
        HCell("RFID",    AN_RFID)
        HCell("Name",    AN_NAME)
        HCell("Breed",   AN_BREED)
        HCell("Sex",     AN_SEX)
        HCell("DOB",     AN_DOB)
        HCell("Status",  AN_STATUS)
    }
}

@Composable
private fun AnimalRow(rowNum: Int, animal: AnimalRecord, isEven: Boolean, hScroll: ScrollState) {
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(if (isEven) ROW_EVEN else ROW_ODD),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DCell(rowNum.toString(), AN_NUM, muted = true, center = true)
        DCell(
            animal.visualTag ?: "—", AN_TAG,
            bold  = !animal.visualTag.isNullOrBlank(),
            color = if (!animal.visualTag.isNullOrBlank()) TextPrimary else TextSecondary
        )
        DCell(animal.rfidTag ?: "—", AN_RFID, mono = true, size = 11.sp)
        DCell(animal.name ?: "—", AN_NAME)
        DCell(animal.breed ?: "—", AN_BREED, size = 11.sp)
        DCell(
            animal.sex ?: "—", AN_SEX, center = true,
            color = when (animal.sex) {
                "M"  -> Color(0xFF1565C0)
                "F"  -> Color(0xFFAD1457)
                else -> TextSecondary
            }
        )
        DCell(animal.dateOfBirth ?: "—", AN_DOB, size = 11.sp)
        StatusChipCell(animal.status, AN_STATUS)
    }
}

@Composable
private fun StatusChipCell(status: String?, colWidth: Dp) {
    val (bg, fg) = when (status?.lowercase()) {
        "active"   -> Color(0xFFE8F5E9) to Color(0xFF2E7D32)
        "sold"     -> Color(0xFFFFF3E0) to Color(0xFFE65100)
        "deceased" -> Color(0xFFFFEBEE) to Color(0xFFC62828)
        "inactive" -> Color(0xFFF5F5F5) to TextSecondary
        else       -> Color(0xFFF5F5F5) to TextSecondary
    }
    Box(
        modifier = Modifier
            .width(colWidth)
            .padding(horizontal = 6.dp, vertical = 7.dp)
    ) {
        Surface(shape = RoundedCornerShape(20.dp), color = bg) {
            Text(
                text       = status?.replaceFirstChar { it.uppercaseChar() } ?: "—",
                fontSize   = 10.sp,
                color      = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 1,
                modifier   = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
            )
        }
    }
}

// ── Shared table cells ────────────────────────────────────────────────────────

@Composable
private fun HCell(label: String, width: Dp) {
    Text(
        text       = label.uppercase(),
        fontSize   = 10.sp,
        fontWeight = FontWeight.Bold,
        color      = Color.White,
        maxLines   = 1,
        overflow   = TextOverflow.Ellipsis,
        modifier   = Modifier
            .width(width)
            .padding(horizontal = 6.dp, vertical = 10.dp)
    )
}

@Composable
private fun DCell(
    text   : String,
    width  : Dp,
    bold   : Boolean = false,
    mono   : Boolean = false,
    muted  : Boolean = false,
    center : Boolean = false,
    color  : Color   = Color.Unspecified,
    size   : androidx.compose.ui.unit.TextUnit = 12.sp
) {
    Text(
        text       = text,
        fontSize   = size,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        fontFamily = if (mono) FontFamily.Monospace else null,
        color      = when {
            color != Color.Unspecified -> color
            muted -> TextSecondary
            else  -> TextPrimary
        },
        maxLines   = 1,
        overflow   = TextOverflow.Ellipsis,
        textAlign  = if (center) TextAlign.Center else TextAlign.Start,
        modifier   = Modifier
            .width(width)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    )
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
            color      = TextSecondary,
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
    var uuid: String?       = null
    var animalId: Long?     = null
    var rfidTag: String?    = null
    var visualTag: String?  = null
    var name: String?       = null
    var species: String?    = null
    var sex: String?        = null
    var dob: String?        = null
    var farmId: String?     = null
    var isolationStatus: String? = null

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
            "species"          -> species         = readSpeciesName(reader)
            "animal_tags"      -> rfidTag         = readFirstTagId(reader)
            "external_tags"    -> visualTag       = readFirstExternalTag(reader)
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
        lastUpdated = System.currentTimeMillis()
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
