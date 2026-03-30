package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Agriculture
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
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
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.ResponseBody
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary

data class PersonItem(
    val id: Long,
    val name: String,
    val email: String?,
    val phone: String?,
    val role: String?
)

data class FarmItem(
    val id: Long,
    val name: String,
    val owner: String?,
    val province: String?,
    val farmName: String?,
    val farmNumber: String?
)

@Composable
fun MyPersonsScreen() {
    val context = LocalContext.current
    val scanDb = remember { vet.buffalo.scanner.data.ScanDatabaseHelper(context) }

    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    var selectedPerson by remember { mutableStateOf<PersonItem?>(null) }
    var farms by remember { mutableStateOf<List<FarmItem>>(emptyList()) }
    var farmsLoading by remember { mutableStateOf(false) }
    var farmsError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val cached = withContext(Dispatchers.IO) { scanDb.getCachedPersons() }
        if (cached.isNotEmpty()) {
            persons = cached
            loading = false
        } else {
            try {
                val resp = withContext(Dispatchers.IO) {
                    vet.buffalo.scanner.api.authApi.getUserPersons()
                }
                if (resp.isSuccessful) {
                    val apiPersons = parsePersons(resp.body())
                    persons = apiPersons
                    withContext(Dispatchers.IO) { scanDb.cachePersons(apiPersons) }
                } else {
                    errorMsg = "Failed to load (${resp.code()})"
                }
            } catch (e: Exception) {
                errorMsg = e.message ?: "Network error"
            }
            loading = false
        }
    }

    fun loadFarms(person: PersonItem) {
        selectedPerson = person
        farms = emptyList()
        farmsError = null
        // Set loading=true BEFORE the coroutine launches so the spinner appears
        // immediately instead of briefly showing "No farms found".
        farmsLoading = true
        scope.launch {
            // Serve from cache if available
            val cached = withContext(Dispatchers.IO) { scanDb.getCachedFarmsForPerson(person.id) }
            if (cached.isNotEmpty()) {
                farms = cached
                farmsLoading = false
                return@launch
            }

            // Live fetch with up to 3 attempts — retries only on 5xx server errors.
            // Parsing runs on the IO dispatcher because it streams the ResponseBody.
            try {
                var apiFarms: List<FarmItem>? = null
                var lastCode = 0
                for (attempt in 1..3) {
                    val (parsed, code) = withContext(Dispatchers.IO) {
                        val resp = vet.buffalo.scanner.api.authApi.getPersonFarms(person.id)
                        if (resp.isSuccessful) {
                            Pair(parseFarms(resp.body()), 0)
                        } else {
                            val c = resp.code()
                            resp.errorBody()?.close()
                            Pair(null, c)
                        }
                    }
                    if (parsed != null) { apiFarms = parsed; break }
                    lastCode = code
                    // Do not retry on 4xx client errors (auth, not-found, etc.)
                    if (code < 500 || attempt == 3) break
                    delay(500L * attempt) // 500 ms, then 1 000 ms
                }
                if (apiFarms != null) {
                    farms = apiFarms
                    withContext(Dispatchers.IO) { scanDb.cacheFarmsForPerson(person.id, apiFarms) }
                } else {
                    farmsError = "Failed to load farms ($lastCode)"
                }
            } catch (e: Exception) {
                farmsError = e.message ?: "Network error"
            }
            farmsLoading = false
        }
    }

    // ── Full-page farms overlay ──────────────────────────────────────────────
    if (selectedPerson != null) {
        FarmsPage(
            person = selectedPerson!!,
            farms = farms,
            farmsLoading = farmsLoading,
            farmsError = farmsError,
            onBack = { selectedPerson = null },
            onRetry = { selectedPerson?.let { loadFarms(it) } }
        )
        return
    }

    // ── Persons list ─────────────────────────────────────────────────────────
    val filtered = if (searchQuery.isBlank()) persons else persons.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
        (it.email?.contains(searchQuery, ignoreCase = true) == true) ||
        (it.phone?.contains(searchQuery, ignoreCase = true) == true)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F5))
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            placeholder = { Text("Search persons...", color = TextSecondary) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = TextSecondary) },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = Primary,
                unfocusedBorderColor = Color(0xFFDDDDDD),
                focusedContainerColor = Color.White,
                unfocusedContainerColor = Color.White
            ),
            shape = RoundedCornerShape(12.dp)
        )

        when {
            loading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        CircularProgressIndicator(color = Primary, strokeWidth = 3.dp)
                        Text("Loading persons...", color = TextSecondary, fontSize = 14.sp)
                    }
                }
            }
            errorMsg != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("⚠", fontSize = 36.sp)
                        Text(errorMsg!!, color = Color(0xFFD32F2F), fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(filtered) { _, person ->
                        PersonCard(person, onClick = { loadFarms(person) })
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun FarmsPage(
    person: PersonItem,
    farms: List<FarmItem>,
    farmsLoading: Boolean,
    farmsError: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit = {}
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF5F5F5))
    ) {
        // ── Top bar ──────────────────────────────────────────────────────────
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
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text("Farms", fontSize = 13.sp, color = TextSecondary)
                }
            }
        }

        // ── Content ──────────────────────────────────────────────────────────
        when {
            farmsLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(color = Primary, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                        Text("Loading farms...", color = TextSecondary, fontSize = 13.sp)
                    }
                }
            }
            farmsError != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            farmsError,
                            color = Color(0xFFD32F2F),
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                        Button(
                            onClick = onRetry,
                            colors = ButtonDefaults.buttonColors(containerColor = Primary)
                        ) {
                            Text("Retry", color = Color.White)
                        }
                    }
                }
            }
            farms.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No farms found for this person", color = TextSecondary, fontSize = 14.sp)
                }
            }
            else -> {
                Text(
                    "${farms.size} farm${if (farms.size != 1) "s" else ""}",
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    color = TextSecondary,
                    fontSize = 12.sp
                )
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(farms) { _, farm ->
                        FarmCard(farm)
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun FarmCard(farm: FarmItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFF8F8F8)),
        shape = RoundedCornerShape(10.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE8E8E8))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Agriculture,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    farm.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                fontSize = 11.sp,
                color = Primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Primary.copy(alpha = 0.08f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun PersonCard(person: PersonItem, onClick: () -> Unit = {}) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        colors = CardDefaults.cardColors(containerColor = Color.White),
        shape = RoundedCornerShape(12.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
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
                Text(
                    initials,
                    color = Primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    person.name,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!person.email.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        person.email,
                        fontSize = 13.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!person.phone.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        person.phone,
                        fontSize = 13.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!person.role.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Primary.copy(alpha = 0.1f)
                ) {
                    Text(
                        person.role,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        color = Primary,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
            Spacer(modifier = Modifier.width(4.dp))
            Icon(
                Icons.Default.ChevronRight,
                contentDescription = "View farms",
                tint = Color(0xFFBDBDBD),
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

// ── Streaming JSON parsers ────────────────────────────────────────────────────
//
// Both parsers use Gson's JsonReader (token-based, SAX-style) so they never
// materialise the full server response as a Java object tree.  Memory usage is
// proportional to the number of results returned, NOT the size of the JSON —
// critical for responses with 400+ persons / farms.
//
// Supported response shapes (all three parsers handle all three):
//   • { "data": [ … ] }            — flat array under "data"
//   • { "data": { "data": [ … ] } } — paginated wrapper
//   • [ … ]                         — bare root array

internal fun parsePersons(body: ResponseBody?): List<PersonItem> {
    if (body == null) return emptyList()
    val results = mutableListOf<PersonItem>()
    val reader = JsonReader(body.charStream())
    reader.isLenient = true
    try {
        parsePersonsRoot(reader, results)
    } catch (e: Exception) {
        android.util.Log.w("ParsePersons", "Streaming parse error: ${e.message}")
    } finally {
        runCatching { reader.close() }
    }
    return results
}

private fun parsePersonsRoot(reader: JsonReader, out: MutableList<PersonItem>) {
    when (reader.peek()) {
        JsonToken.BEGIN_ARRAY  -> readPersonArray(reader, out)
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "data" -> when (reader.peek()) {
                        JsonToken.BEGIN_ARRAY  -> readPersonArray(reader, out)
                        JsonToken.BEGIN_OBJECT -> {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                if (reader.nextName() == "data" && reader.peek() == JsonToken.BEGIN_ARRAY)
                                    readPersonArray(reader, out)
                                else reader.skipValue()
                            }
                            reader.endObject()
                        }
                        else -> reader.skipValue()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        else -> {}
    }
}

private fun readPersonArray(reader: JsonReader, out: MutableList<PersonItem>) {
    reader.beginArray()
    while (reader.hasNext()) {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) { reader.skipValue(); continue }
        reader.beginObject()
        var id: Long? = null
        var fullName: String? = null
        var firstName: String? = null
        var nameField: String? = null
        var email: String? = null
        var phone: String? = null
        var role: String? = null
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "id"                            -> id        = streamReadLong(reader)
                "full_name"                     -> fullName  = streamReadString(reader)
                "name"                          -> nameField = streamReadString(reader)
                "first_name"                    -> firstName = streamReadString(reader)
                "email"                         -> email     = streamReadString(reader)
                "phone", "phone_number", "mobile" ->
                    if (phone == null) phone = streamReadString(reader) else reader.skipValue()
                "role", "position", "type"      ->
                    if (role == null) role = streamReadString(reader) else reader.skipValue()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val name = (fullName ?: nameField ?: firstName)?.takeIf { it.isNotBlank() } ?: "Unknown"
        if (id != null) out.add(PersonItem(id = id, name = name, email = email, phone = phone, role = role))
    }
    reader.endArray()
}

internal fun parseFarms(body: ResponseBody?): List<FarmItem> {
    if (body == null) return emptyList()
    val results = mutableListOf<FarmItem>()
    val reader = JsonReader(body.charStream())
    reader.isLenient = true
    try {
        parseFarmsRoot(reader, results)
    } catch (e: Exception) {
        android.util.Log.w("ParseFarms", "Streaming parse error: ${e.message}")
    } finally {
        runCatching { reader.close() }
    }
    return results
}

private fun parseFarmsRoot(reader: JsonReader, out: MutableList<FarmItem>) {
    when (reader.peek()) {
        JsonToken.BEGIN_ARRAY  -> readFarmArray(reader, out)
        JsonToken.BEGIN_OBJECT -> {
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "data" -> when (reader.peek()) {
                        JsonToken.BEGIN_ARRAY  -> readFarmArray(reader, out)
                        JsonToken.BEGIN_OBJECT -> {
                            reader.beginObject()
                            while (reader.hasNext()) {
                                if (reader.nextName() == "data" && reader.peek() == JsonToken.BEGIN_ARRAY)
                                    readFarmArray(reader, out)
                                else reader.skipValue()
                            }
                            reader.endObject()
                        }
                        else -> reader.skipValue()
                    }
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        else -> {}
    }
}

private fun readFarmArray(reader: JsonReader, out: MutableList<FarmItem>) {
    reader.beginArray()
    while (reader.hasNext()) {
        if (reader.peek() != JsonToken.BEGIN_OBJECT) { reader.skipValue(); continue }
        readFarmEntry(reader)?.let { out.add(it) }
    }
    reader.endArray()
}

private fun readFarmEntry(reader: JsonReader): FarmItem? {
    // Collect both top-level fields and optional "bunr"-wrapped fields.
    // When a "bunr" object is present, its values take priority.
    var topId: Long? = null;     var topName: String? = null;   var topOwner: String? = null
    var topProv: String? = null; var topFarmName: String? = null; var topFarmNr: String? = null
    var bunrId: Long? = null;    var bunrName: String? = null;  var bunrOwner: String? = null
    var bunrProv: String? = null; var bunrFarmName: String? = null; var bunrFarmNr: String? = null

    reader.beginObject()
    while (reader.hasNext()) {
        when (reader.nextName()) {
            "id"       -> topId    = streamReadLong(reader)
            "name"     -> topName  = streamReadString(reader)
            "owner"    -> topOwner = streamReadString(reader)
            "province" -> topProv  = streamReadString(reader)
            "farms"    -> readFirstFarm(reader)?.also { topFarmName = it.first; topFarmNr = it.second }
            "bunr"     -> if (reader.peek() == JsonToken.BEGIN_OBJECT) {
                reader.beginObject()
                while (reader.hasNext()) {
                    when (reader.nextName()) {
                        "id"       -> bunrId    = streamReadLong(reader)
                        "name"     -> bunrName  = streamReadString(reader)
                        "owner"    -> bunrOwner = streamReadString(reader)
                        "province" -> bunrProv  = streamReadString(reader)
                        "farms"    -> readFirstFarm(reader)?.also { bunrFarmName = it.first; bunrFarmNr = it.second }
                        else       -> reader.skipValue()
                    }
                }
                reader.endObject()
            } else reader.skipValue()
            else -> reader.skipValue()
        }
    }
    reader.endObject()

    val id = bunrId ?: topId ?: return null
    return FarmItem(
        id         = id,
        name       = (bunrName ?: topName) ?: "Unnamed",
        owner      = bunrOwner ?: topOwner,
        province   = bunrProv  ?: topProv,
        farmName   = bunrFarmName ?: topFarmName,
        farmNumber = bunrFarmNr   ?: topFarmNr
    )
}

private fun readFirstFarm(reader: JsonReader): Pair<String?, String?>? {
    if (reader.peek() != JsonToken.BEGIN_ARRAY) { reader.skipValue(); return null }
    reader.beginArray()
    var farmName: String? = null; var farmNr: String? = null
    if (reader.hasNext() && reader.peek() == JsonToken.BEGIN_OBJECT) {
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "farmname" -> farmName = streamReadString(reader)
                "farmnr"   -> farmNr   = streamReadString(reader)
                else       -> reader.skipValue()
            }
        }
        reader.endObject()
    }
    while (reader.hasNext()) reader.skipValue()
    reader.endArray()
    return Pair(farmName, farmNr)
}

private fun streamReadString(reader: JsonReader): String? = try {
    when (reader.peek()) {
        JsonToken.NULL   -> { reader.nextNull(); null }
        JsonToken.STRING -> reader.nextString().takeIf { it.isNotBlank() }
        JsonToken.NUMBER -> reader.nextString()
        else             -> { reader.skipValue(); null }
    }
} catch (_: Exception) { null }

private fun streamReadLong(reader: JsonReader): Long? = try {
    when (reader.peek()) {
        JsonToken.NULL   -> { reader.nextNull(); null }
        JsonToken.NUMBER -> reader.nextLong()
        JsonToken.STRING -> reader.nextString().toLongOrNull()
        else             -> { reader.skipValue(); null }
    }
} catch (_: Exception) { null }
