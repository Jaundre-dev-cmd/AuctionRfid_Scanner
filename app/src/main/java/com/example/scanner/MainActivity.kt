package com.example.scanner

import android.os.Bundle
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SnapshotStateList
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.scanner.ui.theme.*
import java.util.*

data class ScannedTag(
    val id: String,
    val tagId: String,
    val timestamp: Long = System.currentTimeMillis()
)

class MainActivity : ComponentActivity() {

    private val scannedTags = mutableStateListOf<ScannedTag>()
    private val serialStatusState = mutableStateOf("Opening serial…")
    private lateinit var rfidSerial: RfidSerial

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        rfidSerial = RfidSerial(
            onTag = { addTag(it) },
            onError = { Toast.makeText(this, it, Toast.LENGTH_SHORT).show() },
            onStatus = { serialStatusState.value = it }
        )
        rfidSerial.open()

        setContent {
            ScannerTheme {
                EarTagScannerApp(
                    scannedTags = scannedTags,
                    serialStatusState = serialStatusState,
                    onScanReceived = { addTag(it) },
                    onScanClick = { rfidSerial.triggerScan() }
                )
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN) return true
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        // Physical scan button sends KEYCODE_DPAD_DOWN on release (ACTION_UP) - trigger once per press
        if (keyCode == KeyEvent.KEYCODE_DPAD_DOWN && (event?.repeatCount ?: 0) == 0) {
            rfidSerial.triggerScan()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onDestroy() {
        rfidSerial.close()
        super.onDestroy()
    }

    private fun addTag(tagId: String) {
        val t = tagId.trim()
        if (t.isBlank()) return
        if (scannedTags.any { it.tagId == t }) {
            Toast.makeText(this, "Tag already scanned", Toast.LENGTH_SHORT).show()
            return
        }
        scannedTags.add(0, ScannedTag(id = UUID.randomUUID().toString(), tagId = t))
        Toast.makeText(this, "Tag scanned: $t", Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EarTagScannerApp(
    scannedTags: SnapshotStateList<ScannedTag>,
    serialStatusState: MutableState<String>,
    onScanReceived: (String) -> Unit,
    onScanClick: () -> Unit
) {
    val listState = rememberLazyListState()

    ScannerEffect(onScanReceived = onScanReceived)

    LaunchedEffect(scannedTags.size) {
        if (scannedTags.isNotEmpty()) {
            listState.animateScrollToItem(0)
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(Surface)) {
        // Header like ANIMAL ID: title + subtitle
        TopAppBar(
            title = {
                Column {
                    Text("ANIMAL ID", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                    Text(
                        "animal identification · ISO 11784/85",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.9f)
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = Primary,
                titleContentColor = Color.White
            ),
            actions = {
                if (scannedTags.isNotEmpty()) {
                    IconButton(onClick = { scannedTags.clear() }) {
                        Icon(Icons.Default.Delete, contentDescription = "Clear All", tint = Color.White)
                    }
                }
            }
        )

        // One-line status
        Text(
            text = serialStatusState.value,
            fontSize = 12.sp,
            color = TextSecondary,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
        )

        // Main content: SCAN button left, list right (like reference)
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Prominent vertical SCAN button (like the reference)
            Column(
                modifier = Modifier
                    .width(80.dp)
                    .fillMaxHeight(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onScanClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    contentPadding = PaddingValues(16.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "SCAN",
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
                OutlinedButton(
                    onClick = { scannedTags.clear() },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = TextSecondary)
                ) {
                    Text("Clear", fontSize = 12.sp)
                }
            }

            // List: numbered entries 0001, 0002... with tag ID
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(scannedTags.size, key = { scannedTags[it].id }) { index ->
                    val tag = scannedTags[index]
                    NumberedTagRow(
                        index = index + 1,
                        tagId = tag.tagId
                    )
                }
                if (scannedTags.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Press SCAN to read ear tag",
                                fontSize = 14.sp,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Formats tag ID for display (e.g. "900024101600529" -> "900 024101600529"). */
private fun formatTagIdForDisplay(tagId: String): String {
    val digits = tagId.replace(" ", "").filter { it.isDigit() }
    return when {
        digits.length >= 15 -> "${digits.take(3)} ${digits.drop(3)}"
        digits.isNotEmpty() -> digits
        else -> tagId
    }
}

@Composable
fun NumberedTagRow(index: Int, tagId: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp, horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "%04d".format(index),
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = TextSecondary,
            modifier = Modifier.widthIn(min = 36.dp)
        )
        Text(
            text = formatTagIdForDisplay(tagId),
            fontSize = 16.sp,
            fontWeight = FontWeight.Normal,
            color = TextPrimary,
            letterSpacing = 0.5.sp
        )
    }
}
