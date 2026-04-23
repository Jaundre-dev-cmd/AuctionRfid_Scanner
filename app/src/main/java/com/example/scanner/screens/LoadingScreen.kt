package vet.buffalo.scanner.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ── Sync step model ───────────────────────────────────────────────────────────

enum class SyncStepStatus { PENDING, IN_PROGRESS, DONE, ERROR }

data class SyncStep(
    val label: String,
    val detail: String = "",
    val status: SyncStepStatus = SyncStepStatus.PENDING
)

// ── Loading screen ────────────────────────────────────────────────────────────

@Composable
fun LoadingScreen(
    steps: List<SyncStep>,
    allDone: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "spinner")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue  = 360f,
        animationSpec = infiniteRepeatable(
            animation  = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val completedCount  = steps.count { it.status == SyncStepStatus.DONE }
    val totalCount      = steps.size
    val overallProgress = if (totalCount == 0) 0f else completedCount.toFloat() / totalCount.toFloat()

    val animatedProgress by animateFloatAsState(
        targetValue   = overallProgress,
        animationSpec = tween(500, easing = FastOutSlowInEasing),
        label         = "progress"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ScanPrimary,
                        Color(0xFF1C3E40),
                        Color(0xFF0F2527)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier            = Modifier
                .fillMaxWidth()
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {

            // ── Spinning icon ─────────────────────────────────────────────────
            Box(
                contentAlignment = Alignment.Center,
                modifier         = Modifier.size(100.dp)
            ) {
                if (!allDone) {
                    CircularProgressIndicator(
                        modifier    = Modifier.size(100.dp).rotate(rotation),
                        color       = Color(0xFF4DB6AC),
                        strokeWidth = 3.5.dp,
                        trackColor  = Color.White.copy(alpha = 0.10f)
                    )
                } else {
                    CircularProgressIndicator(
                        progress    = { 1f },
                        modifier    = Modifier.size(100.dp),
                        color       = Color(0xFF4DB6AC),
                        strokeWidth = 3.5.dp,
                        trackColor  = Color(0xFF4DB6AC).copy(alpha = 0.20f)
                    )
                }

                Box(
                    modifier         = Modifier
                        .size(74.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (allDone) {
                        Icon(
                            imageVector        = Icons.Default.Check,
                            contentDescription = null,
                            tint               = Color(0xFF4DB6AC),
                            modifier           = Modifier.size(36.dp)
                        )
                    } else {
                        Icon(
                            imageVector        = Icons.Default.CloudSync,
                            contentDescription = null,
                            tint               = Color.White,
                            modifier           = Modifier.size(36.dp)
                        )
                    }
                }
            }

            // ── Title & subtitle ──────────────────────────────────────────────
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text       = if (allDone) "Sync Complete" else "Syncing Data",
                    color      = Color.White,
                    fontSize   = 24.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign  = TextAlign.Center
                )
                Text(
                    text      = if (allDone)
                        "All data synced successfully"
                    else
                        "Please wait while we fetch your data…",
                    color     = Color.White.copy(alpha = 0.60f),
                    fontSize  = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            // ── Progress bar ──────────────────────────────────────────────────
            Column(
                modifier            = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LinearProgressIndicator(
                    progress  = { animatedProgress },
                    modifier  = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color      = Color(0xFF4DB6AC),
                    trackColor = Color.White.copy(alpha = 0.12f)
                )
                Text(
                    text     = "${(animatedProgress * 100).toInt()}%",
                    color    = Color.White.copy(alpha = 0.50f),
                    fontSize = 11.sp,
                    modifier = Modifier.align(Alignment.End)
                )
            }
        }
    }
}

