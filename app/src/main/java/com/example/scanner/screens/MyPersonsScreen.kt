package vet.buffalo.scanner.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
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

@Composable
fun MyPersonsScreen() {
    var persons by remember { mutableStateOf<List<PersonItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        loading = true
        errorMsg = null
        try {
            val resp = withContext(Dispatchers.IO) {
                vet.buffalo.scanner.api.authApi.getUserPersons()
            }
            if (resp.isSuccessful) {
                val body = resp.body()
                val parsed = parsePersons(body)
                persons = parsed
            } else {
                errorMsg = "Failed to load (${resp.code()})"
            }
        } catch (e: Exception) {
            errorMsg = e.message ?: "Network error"
        }
        loading = false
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
                        PersonCard(person)
                    }
                    item { Spacer(modifier = Modifier.height(16.dp)) }
                }
            }
        }
    }
}

@Composable
private fun PersonCard(person: PersonItem) {
    Card(
        modifier = Modifier.fillMaxWidth(),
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
        }
    }
}

private fun parsePersons(body: JsonObject?): List<PersonItem> {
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
        val name = obj.tryString("name", "full_name", "first_name") ?: "Unknown"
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

private fun JsonObject.tryLong(vararg keys: String): Long? {
    for (k in keys) {
        if (!has(k) || get(k).isJsonNull) continue
        try { return get(k).asLong } catch (_: Exception) { }
        try { return get(k).asString.toLongOrNull() } catch (_: Exception) { }
    }
    return null
}
