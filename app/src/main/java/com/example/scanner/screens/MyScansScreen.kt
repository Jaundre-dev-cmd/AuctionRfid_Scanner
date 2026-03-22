package vet.buffalo.scanner.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.data.ScanTableRow
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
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
private val COL_SYNC_WT = 120.dp
private val COL_TAG     = 60.dp
private val COL_RFID    = 150.dp
private val COL_VACCINE = 100.dp
private val COL_SEX     = 60.dp
private val COL_DOB     = 90.dp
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
    onExtractAllFiles: () -> Unit = {}
) {
    var selectedTab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFEEEEEE))) {

        // ── Tab selector ─────────────────────────────────────────────────────
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TabButton(
                    label = "Scanned Animals",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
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
            ScannedAnimalsTab(allScans)
        } else {
            AnimalsTab(animals)
        }
    }
}

// ── Tab button ────────────────────────────────────────────────────────────────

@Composable
private fun TabButton(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .then(
                if (selected) Modifier.background(Color.White)
                else Modifier.background(Color(0xFFF0F0F0))
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        TextButton(
            onClick = onClick,
            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
        ) {
            Text(
                text = label,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                color = if (selected) Primary else TextSecondary
            )
        }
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
private fun ScannedAnimalsTab(allScans: List<ScanTableRow>) {
    val hScroll = rememberScrollState()

    if (allScans.isEmpty()) {
        EmptyState("No scanned animals yet.\nStart a session to begin scanning.")
        return
    }

    LazyColumn(modifier = Modifier.fillMaxSize()) {
        stickyHeader { ScannedHeader(hScroll) }
        itemsIndexed(allScans, key = { _, row -> row.scan.id }) { idx, row ->
            ScannedRow(rowNum = idx + 1, row = row, isEven = idx % 2 == 1, hScroll = hScroll)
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
        HCell("Sync/Wt",   COL_SYNC_WT)
        HCell("Tag #",     COL_TAG)
        HCell("RFID",      COL_RFID)
        HCell("Vaccine",   COL_VACCINE)
        HCell("Sex",       COL_SEX)
        HCell("DOB",       COL_DOB)
        HCell("Latitude",  COL_LAT)
        HCell("Longit.",   COL_LNG)
        HCell("Date/Time", COL_DATE)
    }
}

@Composable
private fun ScannedRow(rowNum: Int, row: ScanTableRow, isEven: Boolean, hScroll: ScrollState) {
    val tag = row.scan
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(if (isEven) ROW_EVEN else ROW_ODD),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DCell(rowNum.toString(), COL_NUM, muted = true, center = true)
        SyncAndWeightCell(tag.syncStatus, tag.weight, COL_SYNC_WT)
        DCell(
            tag.visualTagNumber ?: "—", COL_TAG,
            bold  = !tag.visualTagNumber.isNullOrBlank(),
            color = if (!tag.visualTagNumber.isNullOrBlank()) TextPrimary else TextSecondary
        )
        DCell(tag.tagId, COL_RFID, mono = true, size = 11.sp)
        DCell(
            row.vaccineName ?: "—", COL_VACCINE,
            color = if (row.vaccineName != null) Color(0xFF388E3C) else TextSecondary
        )
        DCell(
            when (tag.sex) { "M" -> "Male"; "F" -> "Female"; else -> "—" }, COL_SEX,
            color = when (tag.sex) { "M" -> Color(0xFF1565C0); "F" -> Color(0xFFC2185B); else -> TextSecondary }
        )
        DCell(
            tag.dob?.let { iso ->
                runCatching {
                    val parts = iso.split("-")
                    "${parts[0].takeLast(2)}/${parts[1]}/${parts[2]}"
                }.getOrDefault(iso)
            } ?: "—", COL_DOB,
            color = if (tag.dob != null) Color(0xFF6A1B9A) else TextSecondary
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
private fun SyncAndWeightCell(status: SyncStatus, weight: Double?, colWidth: Dp) {
    val (dotColor, label) = when (status) {
        SyncStatus.SYNCED  -> Color(0xFF2E7D32) to "Synced"
        SyncStatus.PENDING -> Color(0xFF9E9E9E) to "Pending"
        SyncStatus.FAILED  -> Color(0xFFC62828) to "Failed"
    }
    Box(
        modifier = Modifier
            .width(colWidth)
            .padding(horizontal = 6.dp, vertical = 9.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(modifier = Modifier.size(8.dp).background(dotColor, CircleShape))
                Text(
                    text       = label,
                    fontSize   = 9.sp,
                    color      = dotColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 1,
                    overflow   = TextOverflow.Clip
                )
            }
            Text(
                text       = weight?.let { "%.1f kg".format(it) } ?: "—",
                fontSize   = 11.sp,
                color      = if (weight != null) Color(0xFFE65100) else TextSecondary,
                fontWeight = if (weight != null) FontWeight.SemiBold else FontWeight.Normal,
                maxLines   = 1,
                overflow   = TextOverflow.Ellipsis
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
