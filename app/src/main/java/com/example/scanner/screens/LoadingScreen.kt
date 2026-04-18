package vet.buffalo.scanner.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ErrorOutline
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
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp)
                .padding(top = 56.dp, bottom = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {

            // ── Spinning icon ─────────────────────────────────────────────────
            Box(
                contentAlignment = Alignment.Center,
                modifier         = Modifier.size(100.dp)
            ) {
                if (!allDone) {
                    CircularProgressIndicator(
                        modifier     = Modifier.size(100.dp).rotate(rotation),
                        color        = Color(0xFF4DB6AC),
                        strokeWidth  = 3.5.dp,
                        trackColor   = Color.White.copy(alpha = 0.10f)
                    )
                } else {
                    // Static teal ring when done
                    CircularProgressIndicator(
                        progress     = { 1f },
                        modifier     = Modifier.size(100.dp),
                        color        = Color(0xFF4DB6AC),
                        strokeWidth  = 3.5.dp,
                        trackColor   = Color(0xFF4DB6AC).copy(alpha = 0.20f)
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
                            imageVector     = Icons.Default.Check,
                            contentDescription = null,
                            tint            = Color(0xFF4DB6AC),
                            modifier        = Modifier.size(36.dp)
                        )
                    } else {
                        Icon(
                            imageVector     = Icons.Default.CloudSync,
                            contentDescription = null,
                            tint            = Color.White,
                            modifier        = Modifier.size(36.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // ── Title & subtitle ──────────────────────────────────────────────
            Text(
                text       = if (allDone) "Sync Complete" else "Syncing Data",
                color      = Color.White,
                fontSize   = 24.sp,
                fontWeight = FontWeight.Bold,
                textAlign  = TextAlign.Center
            )

            Spacer(Modifier.height(8.dp))

            Text(
                text      = if (allDone)
                    "All data synced successfully"
                else
                    "Please wait while we fetch your data…",
                color     = Color.White.copy(alpha = 0.60f),
                fontSize  = 13.sp,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(32.dp))

            // ── Overall progress bar ──────────────────────────────────────────
            Column(
                modifier            = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White.copy(alpha = 0.07f))
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier                = Modifier.fillMaxWidth(),
                    horizontalArrangement   = Arrangement.SpaceBetween,
                    verticalAlignment       = Alignment.CenterVertically
                ) {
                    Text(
                        "Overall progress",
                        color      = Color.White.copy(alpha = 0.75f),
                        fontSize   = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "$completedCount of $totalCount complete",
                        color    = Color(0xFF4DB6AC),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                LinearProgressIndicator(
                    progress  = { animatedProgress },
                    modifier  = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color      = Color(0xFF4DB6AC),
                    trackColor = Color.White.copy(alpha = 0.12f)
                )

                // Percentage label under bar
                Text(
                    text      = "${(animatedProgress * 100).toInt()}%",
                    color     = Color.White.copy(alpha = 0.50f),
                    fontSize  = 11.sp,
                    modifier  = Modifier.align(Alignment.End)
                )
            }

            Spacer(Modifier.height(20.dp))

            // ── Step cards — each step is its own card ────────────────────────
            Column(
                modifier            = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                steps.forEach { step ->
                    SyncStepCard(step = step, rotation = rotation)
                }
            }

            Spacer(Modifier.height(24.dp))

            // ── Success banner ────────────────────────────────────────────────
            AnimatedVisibility(
                visible = allDone,
                enter   = fadeIn(tween(500)) + slideInVertically(
                    animationSpec    = tween(500, easing = FastOutSlowInEasing),
                    initialOffsetY   = { it / 2 }
                )
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape    = RoundedCornerShape(14.dp),
                    color    = Color(0xFF4DB6AC).copy(alpha = 0.16f)
                ) {
                    Row(
                        modifier              = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                        verticalAlignment     = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier         = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF4DB6AC).copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector     = Icons.Default.Check,
                                contentDescription = null,
                                tint            = Color(0xFF4DB6AC),
                                modifier        = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                "Synced successfully",
                                color      = Color.White,
                                fontSize   = 14.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Redirecting to home…",
                                color    = Color(0xFF4DB6AC),
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

// ── Individual step card (each step gets its own rounded card) ────────────────

@Composable
private fun SyncStepCard(step: SyncStep, rotation: Float) {
    val tealColor   = Color(0xFF4DB6AC)
    val yellowColor = Color(0xFFFDD835)
    val redColor    = Color(0xFFEF5350)

    val bgColor = when (step.status) {
        SyncStepStatus.IN_PROGRESS -> Color.White.copy(alpha = 0.11f)
        SyncStepStatus.DONE        -> tealColor.copy(alpha = 0.10f)
        SyncStepStatus.ERROR       -> redColor.copy(alpha = 0.09f)
        SyncStepStatus.PENDING     -> Color.White.copy(alpha = 0.05f)
    }

    val borderColor = when (step.status) {
        SyncStepStatus.IN_PROGRESS -> yellowColor.copy(alpha = 0.35f)
        SyncStepStatus.DONE        -> tealColor.copy(alpha = 0.40f)
        SyncStepStatus.ERROR       -> redColor.copy(alpha = 0.40f)
        SyncStepStatus.PENDING     -> Color.Transparent
    }

    val labelAlpha by animateFloatAsState(
        targetValue   = if (step.status == SyncStepStatus.PENDING) 0.40f else 1f,
        animationSpec = tween(300),
        label         = "alpha-${step.label}"
    )

    val statusColor = when (step.status) {
        SyncStepStatus.DONE        -> tealColor
        SyncStepStatus.IN_PROGRESS -> yellowColor
        SyncStepStatus.ERROR       -> redColor
        SyncStepStatus.PENDING     -> Color.White.copy(alpha = 0.30f)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape    = RoundedCornerShape(14.dp),
        color    = bgColor,
        border   = androidx.compose.foundation.BorderStroke(
            width = if (step.status == SyncStepStatus.PENDING) 0.dp else 1.dp,
            color = borderColor
        )
    ) {
        Row(
            modifier              = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {

            // ── Left status icon ──────────────────────────────────────────────
            Box(
                modifier         = Modifier.size(36.dp),
                contentAlignment = Alignment.Center
            ) {
                when (step.status) {
                    SyncStepStatus.IN_PROGRESS -> {
                        CircularProgressIndicator(
                            modifier    = Modifier.size(28.dp).rotate(rotation),
                            color       = yellowColor,
                            strokeWidth = 2.5.dp,
                            trackColor  = Color.Transparent
                        )
                    }
                    SyncStepStatus.DONE -> {
                        Box(
                            modifier         = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(tealColor),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector        = Icons.Default.Check,
                                contentDescription = null,
                                tint               = Color.White,
                                modifier           = Modifier.size(16.dp)
                            )
                        }
                    }
                    SyncStepStatus.ERROR -> {
                        Box(
                            modifier         = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(redColor.copy(alpha = 0.20f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector        = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint               = redColor,
                                modifier           = Modifier.size(18.dp)
                            )
                        }
                    }
                    SyncStepStatus.PENDING -> {
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.20f))
                        )
                    }
                }
            }

            // ── Label + detail ────────────────────────────────────────────────
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text       = step.label,
                    color      = Color.White.copy(alpha = labelAlpha),
                    fontSize   = 14.sp,
                    fontWeight = when (step.status) {
                        SyncStepStatus.IN_PROGRESS -> FontWeight.SemiBold
                        SyncStepStatus.DONE        -> FontWeight.Medium
                        else                       -> FontWeight.Normal
                    }
                )
                if (step.detail.isNotBlank()) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text     = step.detail,
                        color    = statusColor,
                        fontSize = 12.sp
                    )
                } else if (step.status == SyncStepStatus.PENDING) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text     = "Waiting…",
                        color    = Color.White.copy(alpha = 0.25f),
                        fontSize = 12.sp
                    )
                }
            }

            // ── Right status badge ────────────────────────────────────────────
            when (step.status) {
                SyncStepStatus.IN_PROGRESS -> StatusBadge("Syncing", yellowColor)
                SyncStepStatus.DONE        -> StatusBadge("Done",    tealColor)
                SyncStepStatus.ERROR       -> StatusBadge("Failed",  redColor)
                SyncStepStatus.PENDING     -> StatusBadge("Pending", Color.White.copy(alpha = 0.25f))
            }
        }
    }
}

@Composable
private fun StatusBadge(label: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.15f)
    ) {
        Text(
            text     = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            color    = color,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold
        )
    }
}
