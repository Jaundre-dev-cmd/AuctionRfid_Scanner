package vet.buffalo.scanner.screens

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.data.ScanTableRow
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Shared colours ────────────────────────────────────────────────────────────
private val HEADER_BG   = Color(0xFF1A237E)
private val ROW_ODD     = Color.White
private val ROW_EVEN    = Color(0xFFF5F5F5)
private val DIVIDER_CLR = Color(0xFFDDDDDD)

// ── Scanned Animals column widths ─────────────────────────────────────────────
private val COL_NUM     = 36.dp
private val COL_SYNC    = 72.dp
private val COL_MARK    = 90.dp
private val COL_WEIGHT  = 70.dp
private val COL_TAG     = 65.dp
private val COL_RFID    = 150.dp
private val COL_VACCINE = 100.dp
private val COL_SEX     = 60.dp
private val COL_AGE     = 72.dp
private val COL_PREG    = 72.dp
private val COL_LAT     = 108.dp
private val COL_LNG     = 108.dp
private val COL_DATE    = 110.dp

// ── Animals column widths ─────────────────────────────────────────────────────
private val AN_NUM    = 36.dp
private val AN_TAG    = 70.dp
private val AN_RFID   = 150.dp
private val AN_NAME   = 100.dp
private val AN_BREED  = 110.dp
private val AN_SEX    = 46.dp
private val AN_DOB    = 100.dp
private val AN_STATUS = 80.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyScansScreen(
    allScans: List<ScanTableRow> = emptyList(),
    animals: List<AnimalRecord> = emptyList(),
    sessions: List<ScanSession> = emptyList(),
    selectedSessionId: String? = null,
    scansInSelected: List<ScannedTag> = emptyList(),
    onSessionClick: (String) -> Unit = {},
    onBackFromSession: () -> Unit = {},
    onExportSession: (String) -> Unit = {},
    onExtractAllFiles: () -> Unit = {},
    onRetrySync: (ScanTableRow) -> Unit = {}
) {
    var selectedTab by remember { mutableStateOf(0) }
    var showExportDialog by remember { mutableStateOf(false) }
    var exportResult by remember { mutableStateOf<String?>(null) }
    var retryingIds by remember { mutableStateOf(setOf<String>()) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFEEEEEE))) {

        // ── Tab selector ─────────────────────────────────────────────────────
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TabButton(
                    label = "Scanned Animals",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    onLongClick = { showExportDialog = true },
                    modifier = Modifier.weight(1f)
                )
                TabButton(
                    label = "Animals",
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // ── Content ───────────────────────────────────────────────────────────
        if (selectedTab == 0) {
            ScannedAnimalsTab(
                allScans = allScans,
                retryingIds = retryingIds,
                onRetrySync = { row ->
                    retryingIds = retryingIds + row.scan.id
                    onRetrySync(row)
                    // Clear the spinning indicator after 5 s so it doesn't spin forever
                    scope.launch {
                        kotlinx.coroutines.delay(5_000)
                        retryingIds = retryingIds - row.scan.id
                    }
                }
            )
        } else {
            AnimalsTab(animals)
        }
    }

    // ── Export confirmation dialog ────────────────────────────────────────────
    if (showExportDialog) {
        AlertDialog(
            onDismissRequest = { showExportDialog = false },
            icon = {
                Icon(
                    Icons.Default.Download,
                    contentDescription = null,
                    tint = Primary,
                    modifier = Modifier.size(28.dp)
                )
            },
            title = { Text("Download as CSV", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This will save all ${allScans.size} scanned animal record${if (allScans.size != 1) "s" else ""} as a CSV file to your Downloads folder.",
                    color = TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showExportDialog = false
                        scope.launch {
                            val path = withContext(Dispatchers.IO) {
                                exportScannedAnimalsCsv(context, allScans)
                            }
                            exportResult = path ?: "Export failed"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Primary),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text("Download", fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showExportDialog = false }) {
                    Text("Cancel", color = TextSecondary)
                }
            },
            shape = RoundedCornerShape(16.dp)
        )
    }

    // ── Result snackbar ───────────────────────────────────────────────────────
    exportResult?.let { msg ->
        LaunchedEffect(msg) {
            kotlinx.coroutines.delay(4000)
            exportResult = null
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                modifier = Modifier
                    .padding(16.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = if (msg.startsWith("Export failed")) Color(0xFFC62828) else Color(0xFF1B5E20),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (msg.startsWith("Export failed")) "Export failed" else "✓ Saved to Downloads: $msg",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

// ── Tab button ────────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .then(
                if (selected) Modifier.background(Color.White)
                else Modifier.background(Color(0xFFF0F0F0))
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) Primary else TextSecondary
        )
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(if (selected) Primary else Color.Transparent)
        )
    }
}

// ── Tab 1: Scanned Animals ────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ScannedAnimalsTab(
    allScans: List<ScanTableRow>,
    retryingIds: Set<String> = emptySet(),
    onRetrySync: (ScanTableRow) -> Unit = {}
) {
    val hScroll = rememberScrollState()

    if (allScans.isEmpty()) {
        EmptyState("No scanned animals yet.\nStart a session to begin scanning.")
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        stickyHeader { ScannedHeader(hScroll) }
        itemsIndexed(allScans, key = { _, row -> row.scan.id }) { idx, row ->
            ScannedRow(
                rowNum = idx + 1,
                row = row,
                isEven = idx % 2 == 1,
                hScroll = hScroll,
                isRetrying = row.scan.id in retryingIds,
                onRetrySync = if (row.scan.syncStatus != SyncStatus.SYNCED) {
                    { onRetrySync(row) }
                } else null
            )
            HorizontalDivider(color = DIVIDER_CLR, thickness = 0.5.dp)
        }
    }
}

@Composable
private fun ScannedHeader(hScroll: ScrollState) {
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(HEADER_BG)
            .fillMaxWidth()
    ) {
        HCell("#",         COL_NUM)
        HCell("Sync",      COL_SYNC)
        HCell("Group",     COL_MARK)
        HCell("Weight",    COL_WEIGHT)
        HCell("Tag #",     COL_TAG)
        HCell("RFID",      COL_RFID)
        HCell("Vaccine",   COL_VACCINE)
        HCell("Sex",       COL_SEX)
        HCell("Age",       COL_AGE)
        HCell("Pregnant",  COL_PREG)
        HCell("Latitude",  COL_LAT)
        HCell("Longit.",   COL_LNG)
        HCell("Date/Time", COL_DATE)
    }
}

@Composable
private fun ScannedRow(
    rowNum: Int,
    row: ScanTableRow,
    isEven: Boolean,
    hScroll: ScrollState,
    isRetrying: Boolean = false,
    onRetrySync: (() -> Unit)? = null
) {
    val tag = row.scan
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(if (isEven) ROW_EVEN else ROW_ODD)
            .then(
                if (onRetrySync != null) Modifier.clickable { onRetrySync() }
                else Modifier
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DCell(rowNum.toString(), COL_NUM, muted = true, center = true)

        // Sync — own column
        SyncStatusCell(tag.syncStatus, COL_SYNC, isRetrying = isRetrying)

        // Mark — own column
        DCell(
            tag.markName ?: "Mark ${tag.markNumber}", COL_MARK,
            color = Color(0xFF6A1B9A),
            size = 11.sp
        )

        // Weight — own column
        DCell(
            tag.weight?.let { "${"%.1f".format(it)} kg" } ?: "—", COL_WEIGHT,
            color = if (tag.weight != null) TextPrimary else TextSecondary,
            size = 11.sp
        )

        DCell(
            tag.visualTagNumber ?: "—", COL_TAG,
            bold  = !tag.visualTagNumber.isNullOrBlank(),
            color = if (!tag.visualTagNumber.isNullOrBlank()) TextPrimary else TextSecondary
        )
        DCell(cleanTagIdForDisplay(tag.tagId), COL_RFID, mono = true, size = 11.sp)
        DCell(
            row.vaccineName ?: "—", COL_VACCINE,
            color = if (row.vaccineName != null) Color(0xFF388E3C) else TextSecondary
        )
        DCell(
            when (tag.sex) { "M" -> "Male"; "F" -> "Female"; else -> "—" }, COL_SEX,
            color = when (tag.sex) { "M" -> Color(0xFF1565C0); "F" -> Color(0xFFC2185B); else -> TextSecondary }
        )
        // Age Category — shows Young/Adult/Old stored in dob field
        DCell(
            tag.dob ?: "—", COL_AGE,
            color = if (tag.dob != null) Color(0xFF6A1B9A) else TextSecondary,
            size = 11.sp
        )
        // Pregnant
        DCell(
            when (tag.isPregnant) { true -> "Yes"; false -> "No"; else -> "—" }, COL_PREG,
            color = when (tag.isPregnant) {
                true  -> Color(0xFFC2185B)
                false -> Color(0xFF388E3C)
                else  -> TextSecondary
            },
            size = 11.sp
        )
        DCell(tag.latitude?.let  { "%.6f".format(it) } ?: "—", COL_LAT, mono = true, size = 11.sp)
        DCell(tag.longitude?.let { "%.6f".format(it) } ?: "—", COL_LNG, mono = true, size = 11.sp)
        DCell(formatDateTime(tag.timestamp), COL_DATE, size = 11.sp)
    }
}

// ── Tab 2: Animals ────────────────────────────────────────────────────────────

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AnimalsTab(animals: List<AnimalRecord>) {
    val hScroll = rememberScrollState()

    if (animals.isEmpty()) {
        EmptyState("No animals loaded yet.\nAnimals will appear here once synced from the server.")
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        stickyHeader { AnimalsHeader(hScroll) }
        itemsIndexed(animals, key = { _, a -> a.id }) { idx, animal ->
            AnimalRow(rowNum = idx + 1, animal = animal, isEven = idx % 2 == 1, hScroll = hScroll)
            HorizontalDivider(color = DIVIDER_CLR, thickness = 0.5.dp)
        }
    }
}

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
        Surface(shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp), color = bg) {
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

// ── Shared cells ──────────────────────────────────────────────────────────────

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

@Composable
private fun SyncStatusCell(status: SyncStatus, colWidth: Dp, isRetrying: Boolean = false) {
    val (dotColor, label) = when {
        isRetrying             -> Color(0xFF1565C0) to "Retrying…"
        status == SyncStatus.SYNCED -> Color(0xFF2E7D32) to "Synced"
        else                   -> Color(0xFF9E9E9E) to "Pending"
    }
    Box(
        modifier = Modifier
            .width(colWidth)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (isRetrying) {
                CircularProgressIndicator(
                    modifier = Modifier.size(8.dp),
                    color = dotColor,
                    strokeWidth = 1.5.dp
                )
            } else {
                Box(modifier = Modifier.size(8.dp).background(dotColor, CircleShape))
            }
            Text(
                text       = label,
                fontSize   = 9.sp,
                color      = dotColor,
                fontWeight = FontWeight.SemiBold,
                maxLines   = 1,
                overflow   = TextOverflow.Clip
            )
        }
    }
}

// ── Empty state ───────────────────────────────────────────────────────────────

@Composable
private fun EmptyState(message: String) {
    Box(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            message,
            color     = TextSecondary,
            textAlign = TextAlign.Center,
            fontSize  = 14.sp,
            lineHeight = 22.sp
        )
    }
}

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun formatDateTime(ts: Long): String =
    SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(ts))

// ── Tag ID normalisation (mirrors MainActivity.normalizeTagNumber) ────────────

/**
 * Returns a clean, display-safe RFID tag number. Strips scanner artifact letters
 * (e.g. 'B', 'C', 'G') and normalises 16-digit FDX-B output to the standard 15-digit
 * format (3-digit country code + 12-digit individual number).
 */
private fun cleanTagIdForDisplay(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    return when (digits.length) {
        15   -> digits
        16   -> if (digits.startsWith("0")) digits.drop(1) else digits.dropLast(1)
        else -> digits.ifEmpty { raw.trim() }
    }
}

// ── CSV export ────────────────────────────────────────────────────────────────

/**
 * Exports all scanned animals to a CSV file in the device's Downloads folder.
 * Returns the filename on success, null on failure.
 * Must be called from a background thread (IO dispatcher).
 */
fun exportScannedAnimalsCsv(context: Context, allScans: List<ScanTableRow>): String? {
    return try {
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val fileName = "scanned_animals_$timestamp.csv"

        val csvContent = buildString {
            // Header row
            appendLine("Row,Sync Status,Visual Tag #,RFID Tag,Vaccine,Sex,Age/DOB,Pregnant,Latitude,Longitude,Date Scanned,Session Date")
            // Data rows
            allScans.forEachIndexed { idx, row ->
                val tag = row.scan
                val syncStatus = tag.syncStatus.name
                val visualTag = csvEscape(tag.visualTagNumber ?: "")
                val rfidTag = csvEscape(cleanTagIdForDisplay(tag.tagId))
                val vaccine = csvEscape(row.vaccineName ?: "")
                val sex = when (tag.sex) { "M" -> "Male"; "F" -> "Female"; else -> "" }
                val dob = csvEscape(tag.dob ?: "")
                val pregnant = when (tag.isPregnant) { true -> "Yes"; false -> "No"; else -> "" }
                val lat = tag.latitude?.let { "%.6f".format(it) } ?: ""
                val lng = tag.longitude?.let { "%.6f".format(it) } ?: ""
                val dateScan = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(tag.timestamp))
                val dateSess = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(Date(row.sessionDate))
                appendLine("${idx + 1},$syncStatus,$visualTag,$rfidTag,$vaccine,$sex,$dob,$pregnant,$lat,$lng,$dateScan,$dateSess")
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // Android 10+ — use MediaStore (no WRITE_EXTERNAL_STORAGE needed)
            val resolver = context.contentResolver
            val contentValues = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "text/csv")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, contentValues)
                ?: return null
            resolver.openOutputStream(uri)?.use { it.write(csvContent.toByteArray()) }
            contentValues.clear()
            contentValues.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, contentValues, null, null)
            fileName
        } else {
            // Android 9 and below — write directly to Downloads folder
            val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            downloadsDir.mkdirs()
            val file = File(downloadsDir, fileName)
            FileWriter(file).use { it.write(csvContent) }
            fileName
        }
    } catch (e: Exception) {
        android.util.Log.e("CsvExport", "Failed to export CSV", e)
        null
    }
}

private fun csvEscape(value: String): String {
    return if (value.contains(',') || value.contains('"') || value.contains('\n')) {
        '"' + value.replace("\"", "\"\"") + '"'
    } else {
        value
    }
}
