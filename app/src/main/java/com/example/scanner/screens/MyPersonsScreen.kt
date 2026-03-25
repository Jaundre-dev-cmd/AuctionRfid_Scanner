package vet.buffalo.scanner.screens

import android.app.Activity
import android.os.Build
import android.view.View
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
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

@OptIn(ExperimentalMaterial3Api::class)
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
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        // 1. Show cache instantly — skip spinner if data exists
        val cached = withContext(Dispatchers.IO) { scanDb.getCachedPersons() }
        if (cached.isNotEmpty()) {
            persons = cached
            loading = false
        }
        // 2. Refresh from API in background
        try {
            val resp = withContext(Dispatchers.IO) {
                vet.buffalo.scanner.api.authApi.getUserPersons()
            }
            if (resp.isSuccessful) {
                val apiPersons = parsePersons(resp.body())
                persons = apiPersons
                withContext(Dispatchers.IO) { scanDb.cachePersons(apiPersons) }
                errorMsg = null
            } else if (persons.isEmpty()) {
                errorMsg = "Failed to load (${resp.code()})"
            }
        } catch (e: Exception) {
            if (persons.isEmpty()) errorMsg = (e.message ?: "Network error")
        }
        loading = false
    }

    fun loadFarms(person: PersonItem) {
        selectedPerson = person
        farms = emptyList()
        farmsError = null
        scope.launch {
            // 1. Show cached farms instantly — no spinner if data exists
            val cached = withContext(Dispatchers.IO) { scanDb.getCachedFarmsForPerson(person.id) }
            if (cached.isNotEmpty()) {
                farms = cached
                farmsLoading = false
            } else {
                farmsLoading = true
            }
            // 2. Refresh from API in background
            try {
                val resp = withContext(Dispatchers.IO) {
                    vet.buffalo.scanner.api.authApi.getPersonFarms(person.id)
                }
                if (resp.isSuccessful) {
                    val apiFarms = parseFarms(resp.body())
                    farms = apiFarms
                    withContext(Dispatchers.IO) { scanDb.cacheFarmsForPerson(person.id, apiFarms) }
                    farmsError = null
                } else if (farms.isEmpty()) {
                    farmsError = "Failed to load farms (${resp.code()})"
                }
            } catch (e: Exception) {
                if (farms.isEmpty()) farmsError = (e.message ?: "Network error")
            }
            farmsLoading = false
        }
    }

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

    if (selectedPerson != null) {
        ModalBottomSheet(
            onDismissRequest = { selectedPerson = null },
            sheetState = sheetState,
            containerColor = Color.White,
            windowInsets = WindowInsets(0)
        ) {
            val context = LocalContext.current
            DisposableEffect(Unit) {
                val activity = context as? Activity
                activity?.window?.let { window ->
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        WindowInsetsControllerCompat(window, window.decorView).apply {
                            hide(WindowInsetsCompat.Type.systemBars())
                            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        window.decorView.systemUiVisibility = (
                            View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                            or View.SYSTEM_UI_FLAG_FULLSCREEN
                            or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        )
                    }
                }
                onDispose {
                    activity?.window?.let { window ->
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            WindowInsetsControllerCompat(window, window.decorView).apply {
                                hide(WindowInsetsCompat.Type.systemBars())
                                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                            }
                        } else {
                            @Suppress("DEPRECATION")
                            window.decorView.systemUiVisibility = (
                                View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                                or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                                or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                                or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                                or View.SYSTEM_UI_FLAG_FULLSCREEN
                                or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                            )
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            selectedPerson!!.name,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = TextPrimary
                        )
                        Text(
                            "Farms",
                            fontSize = 13.sp,
                            color = TextSecondary
                        )
                    }
                    IconButton(onClick = { selectedPerson = null }) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = Color(0xFFEEEEEE))
                Spacer(modifier = Modifier.height(12.dp))

                when {
                    farmsLoading -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(120.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                CircularProgressIndicator(color = Primary, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
                                Text("Loading farms...", color = TextSecondary, fontSize = 13.sp)
                            }
                        }
                    }
                    farmsError != null -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(farmsError!!, color = Color(0xFFD32F2F), fontSize = 14.sp)
                        }
                    }
                    farms.isEmpty() -> {
                        Box(
                            modifier = Modifier.fillMaxWidth().height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("No farms found for this person", color = TextSecondary, fontSize = 14.sp)
                        }
                    }
                    else -> {
                        Text(
                            "${farms.size} farm${if (farms.size != 1) "s" else ""}",
                            color = TextSecondary,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        farms.forEach { farm ->
                            FarmCard(farm)
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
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

internal fun parsePersons(body: JsonObject?): List<PersonItem> {
    if (body == null) return emptyList()
    val results = mutableListOf<PersonItem>()

    val dataArray = when {
        body.has("data") && body.get("data").isJsonArray -> body.getAsJsonArray("data")
        body.has("data") && body.get("data").isJsonObject -> {
            val dataObj = body.getAsJsonObject("data")
            if (dataObj.has("data") && dataObj.get("data").isJsonArray) dataObj.getAsJsonArray("data")
            else return emptyList()
        }
        body.isJsonArray -> body.asJsonArray
        else -> return emptyList()
    }

    for (element in dataArray) {
        if (!element.isJsonObject) continue
        val obj = element.asJsonObject
        val id = obj.tryLong("id") ?: continue
        val name = obj.tryString("full_name", "name", "first_name") ?: "Unknown"
        val email = obj.tryString("email")
        val phone = obj.tryString("phone", "phone_number", "mobile")
        val role = obj.tryString("role", "position", "type")
        results.add(PersonItem(id = id, name = name, email = email, phone = phone, role = role))
    }
    return results
}

private fun JsonObject.tryString(vararg keys: String): String? {
    for (k in keys) {
        if (!has(k) || get(k).isJsonNull) continue
        try {
            val s = get(k).asString
            if (s.isNotBlank()) return s
        } catch (_: Exception) { }
    }
    return null
}

internal fun parseFarms(body: JsonObject?): List<FarmItem> {
    if (body == null) return emptyList()
    val results = mutableListOf<FarmItem>()
    val dataArray = when {
        body.has("data") && body.get("data").isJsonArray -> body.getAsJsonArray("data")
        body.isJsonArray -> body.asJsonArray
        else -> return emptyList()
    }
    for (element in dataArray) {
        if (!element.isJsonObject) continue
        val wrapper = element.asJsonObject
        // The API wraps each entry in a "bunr" object
        val bunr = if (wrapper.has("bunr") && wrapper.get("bunr").isJsonObject)
            wrapper.getAsJsonObject("bunr")
        else
            wrapper
        val id = bunr.tryLong("id") ?: continue
        val name = bunr.tryString("name") ?: "Unnamed"
        val owner = bunr.tryString("owner")
        val province = bunr.tryString("province")
        // Pull first farm's name/number from the nested farms array
        var farmName: String? = null
        var farmNumber: String? = null
        if (bunr.has("farms") && bunr.get("farms").isJsonArray) {
            val farmsArr = bunr.getAsJsonArray("farms")
            if (farmsArr.size() > 0 && farmsArr[0].isJsonObject) {
                val f = farmsArr[0].asJsonObject
                farmName = f.tryString("farmname")
                farmNumber = f.tryString("farmnr")
            }
        }
        results.add(FarmItem(id = id, name = name, owner = owner, province = province, farmName = farmName, farmNumber = farmNumber))
    }
    return results
}

private fun JsonObject.tryLong(vararg keys: String): Long? {
    for (k in keys) {
        if (!has(k) || get(k).isJsonNull) continue
        try { return get(k).asLong } catch (_: Exception) { }
        try { return get(k).asString.toLongOrNull() } catch (_: Exception) { }
    }
    return null
}
