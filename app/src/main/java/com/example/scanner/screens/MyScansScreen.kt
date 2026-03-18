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
import vet.buffalo.scanner.data.ScanSession
import vet.buffalo.scanner.data.ScanTableRow
import vet.buffalo.scanner.ui.theme.Primary
import vet.buffalo.scanner.ui.theme.TextPrimary
import vet.buffalo.scanner.ui.theme.TextSecondary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ── Column widths ─────────────────────────────────────────────────────────────
private val COL_NUM     = 36.dp
private val COL_SYNC_WT = 120.dp   // combined: sync status dot + weight
private val COL_TAG     = 60.dp
private val COL_RFID    = 150.dp
private val COL_VACCINE = 100.dp
private val COL_LAT     = 108.dp
private val COL_LNG     = 108.dp
private val COL_DATE    = 110.dp

private val HEADER_BG   = Color(0xFF1A237E)
private val ROW_ODD     = Color.White
private val ROW_EVEN    = Color(0xFFF5F5F5)
private val DIVIDER_CLR = Color(0xFFDDDDDD)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MyScansScreen(
    allScans: List<ScanTableRow> = emptyList(),
    // kept for compat / export
    sessions: List<ScanSession> = emptyList(),
    selectedSessionId: String? = null,
    scansInSelected: List<ScannedTag> = emptyList(),
    onSessionClick: (String) -> Unit = {},
    onBackFromSession: () -> Unit = {},
    onExportSession: (String) -> Unit = {},
    onExtractAllFiles: () -> Unit = {}
) {
    val hScroll = rememberScrollState()

    if (allScans.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                "No saved scans yet.\nStart a session and tap Save.",
                color = TextSecondary,
                textAlign = TextAlign.Center,
                fontSize = 14.sp,
                lineHeight = 22.sp
            )
        }
        return
    }

    Column(modifier = Modifier.fillMaxSize().background(Color(0xFFEEEEEE))) {

        // ── Summary bar ──────────────────────────────────────────────────────
        Surface(color = Color.White, shadowElevation = 2.dp) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "${allScans.size} record${if (allScans.size == 1) "" else "s"} · ${sessions.size} session${if (sessions.size == 1) "" else "s"}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = TextPrimary
                )
                Text("← scroll →", fontSize = 11.sp, color = TextSecondary)
            }
        }

        // ── Table ────────────────────────────────────────────────────────────
        LazyColumn(modifier = Modifier.fillMaxSize()) {

            stickyHeader {
                TableHeader(hScroll)
            }

            itemsIndexed(allScans, key = { _, row -> row.scan.id }) { idx, row ->
                TableRow(
                    rowNum  = idx + 1,
                    row     = row,
                    isEven  = idx % 2 == 1,
                    hScroll = hScroll
                )
                HorizontalDivider(color = DIVIDER_CLR, thickness = 0.5.dp)
            }
        }
    }
}

// ── Header ────────────────────────────────────────────────────────────────────

@Composable
private fun TableHeader(hScroll: ScrollState) {
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(HEADER_BG)
            .fillMaxWidth()
    ) {
        HCell("#",        COL_NUM)
        HCell("Sync/Wt",  COL_SYNC_WT)
        HCell("Tag #",    COL_TAG)
        HCell("RFID",     COL_RFID)
        HCell("Vaccine",  COL_VACCINE)
        HCell("Latitude", COL_LAT)
        HCell("Longit.",  COL_LNG)
        HCell("Date/Time",COL_DATE)
    }
}

@Composable
private fun HCell(label: String, width: Dp) {
    Text(
        text     = label.uppercase(),
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        color    = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 6.dp, vertical = 10.dp)
    )
}

// ── Data row ──────────────────────────────────────────────────────────────────

@Composable
private fun TableRow(rowNum: Int, row: ScanTableRow, isEven: Boolean, hScroll: ScrollState) {
    val tag = row.scan
    Row(
        modifier = Modifier
            .horizontalScroll(hScroll)
            .background(if (isEven) ROW_EVEN else ROW_ODD),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // #
        DCell(rowNum.toString(),  COL_NUM,     muted = true, center = true)
        // Sync status + Weight (combined)
        SyncAndWeightCell(tag.syncStatus, tag.weight, COL_SYNC_WT)
        // Printed tag #
        DCell(
            tag.visualTagNumber ?: "—",
            COL_TAG,
            bold = !tag.visualTagNumber.isNullOrBlank(),
            color = if (!tag.visualTagNumber.isNullOrBlank()) TextPrimary else TextSecondary
        )
        // RFID
        DCell(tag.tagId, COL_RFID, mono = true, size = 11.sp)
        // Vaccine
        DCell(
            row.vaccineName ?: "—",
            COL_VACCINE,
            color = if (row.vaccineName != null) Color(0xFF388E3C) else TextSecondary
        )
        // Latitude
        DCell(tag.latitude?.let  { "%.6f".format(it) } ?: "—", COL_LAT, mono = true, size = 11.sp)
        // Longitude
        DCell(tag.longitude?.let { "%.6f".format(it) } ?: "—", COL_LNG, mono = true, size = 11.sp)
        // Date/time — show scan time, grouped by session date
        DCell(formatDateTime(tag.timestamp), COL_DATE, size = 11.sp)
    }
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

// ── Sync status dot ───────────────────────────────────────────────────────────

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
            // Sync status dot
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(dotColor, CircleShape)
                )
                Text(
                    text       = label,
                    fontSize   = 9.sp,
                    color      = dotColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines   = 1,
                    overflow   = TextOverflow.Clip
                )
            }
            // Weight value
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

@Composable
private fun SyncDot(status: SyncStatus, colWidth: Dp) {
    val (dotColor, label) = when (status) {
        SyncStatus.SYNCED  -> Color(0xFF2E7D32) to "Synced"
        SyncStatus.PENDING -> Color(0xFF9E9E9E) to "Pending"
        SyncStatus.FAILED  -> Color(0xFFC62828) to "Failed"
    }
    Box(
        modifier = Modifier
            .width(colWidth)
            .padding(horizontal = 6.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .background(dotColor, CircleShape)
            )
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

// ── Helpers ───────────────────────────────────────────────────────────────────

private fun formatDateTime(ts: Long): String =
    SimpleDateFormat("d MMM HH:mm", Locale.getDefault()).format(Date(ts))
