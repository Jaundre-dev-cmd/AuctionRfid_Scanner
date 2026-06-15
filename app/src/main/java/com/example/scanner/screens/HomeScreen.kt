package vet.buffalo.scanner.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccessTime
import androidx.compose.material.icons.filled.Category
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.MonitorWeight
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.People // Changed from FamilyRestroom
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.AppSection
import vet.buffalo.scanner.BuildConfig

@Composable
internal fun HomeMenuScreen(
    onStart: (functions: Set<AppSection>) -> Unit,
    onOpenMyScans: () -> Unit,
    onOpenMyPersons: () -> Unit = {},
    isAddingToSession: Boolean = false,
    currentActiveFunctions: Set<AppSection> = emptySet(),
    onAddToExistingSession: (Set<AppSection>) -> Unit = {},
    onSelectionChanged: (Set<AppSection>) -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var selected by remember { mutableStateOf(setOf<AppSection>()) }

    LaunchedEffect(isAddingToSession) { selected = setOf(); onSelectionChanged(setOf()) }
    LaunchedEffect(selected) { onSelectionChanged(selected) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ScanBgLight)
    ) {
      Column(
        modifier = Modifier
            .weight(1f)
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
      ) {

        if (isAddingToSession) {
            Text(
                "Select a function to add",
                color = ScanTextDark,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }

        // ── Functions ───────────────────────────────────────────────────────────
        if (!isAddingToSession) {
            Text(
                "Functions",
                color = ScanTextDark,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 3.dp)
            )
            HorizontalDivider(color = ScanBorder, thickness = 1.dp)
        }

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val vaccDisabled = isAddingToSession && AppSection.VACCINATION in currentActiveFunctions
                HomeFunctionCard(
                    title = "Vaccinate",
                    icon = Icons.Default.Vaccines,
                    selected = AppSection.VACCINATION in selected,
                    onToggle = {
                        if (!vaccDisabled) selected = if (AppSection.VACCINATION in selected)
                            selected - AppSection.VACCINATION else (selected - AppSection.COUNT) + AppSection.VACCINATION
                    },
                    enabled = !vaccDisabled,
                    modifier = Modifier.weight(1f)
                )
                val weightDisabled = isAddingToSession && AppSection.WEIGHT_IN in currentActiveFunctions
                HomeFunctionCard(
                    title = "Weight In",
                    icon = Icons.Default.MonitorWeight,
                    selected = AppSection.WEIGHT_IN in selected,
                    onToggle = {
                        if (!weightDisabled) selected = if (AppSection.WEIGHT_IN in selected)
                            selected - AppSection.WEIGHT_IN else (selected - AppSection.COUNT) + AppSection.WEIGHT_IN
                    },
                    enabled = !weightDisabled,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val addTagDisabled = isAddingToSession && AppSection.ADD_TAG in currentActiveFunctions
                HomeFunctionCard(
                    title = "Add Tag",
                    icon = Icons.Default.NoteAdd,
                    selected = AppSection.ADD_TAG in selected,
                    onToggle = {
                        if (!addTagDisabled) selected = if (AppSection.ADD_TAG in selected)
                            selected - AppSection.ADD_TAG else (selected - AppSection.COUNT) + AppSection.ADD_TAG
                    },
                    enabled = !addTagDisabled,
                    modifier = Modifier.weight(1f)
                )
                val dobDisabled = isAddingToSession && AppSection.DOB in currentActiveFunctions
                HomeFunctionCard(
                    title = "DOB",
                    icon = Icons.Default.AccessTime,
                    selected = AppSection.DOB in selected,
                    onToggle = {
                        if (!dobDisabled) selected = if (AppSection.DOB in selected)
                            selected - AppSection.DOB else (selected - AppSection.COUNT) + AppSection.DOB
                    },
                    enabled = !dobDisabled,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val groupsDisabled = isAddingToSession && AppSection.GROUPS in currentActiveFunctions
                HomeFunctionCard(
                    title = "Groups",
                    icon = Icons.Default.Category,
                    selected = AppSection.GROUPS in selected,
                    onToggle = {
                        if (!groupsDisabled) selected = if (AppSection.GROUPS in selected)
                            selected - AppSection.GROUPS else (selected - AppSection.COUNT) + AppSection.GROUPS
                    },
                    enabled = !groupsDisabled,
                    modifier = Modifier.weight(1f)
                )
                val countDisabled = isAddingToSession
                HomeFunctionCard(
                    title = "Count",
                    icon = Icons.Default.List,
                    selected = AppSection.COUNT in selected,
                    onToggle = {
                        if (!countDisabled) selected = if (AppSection.COUNT in selected)
                            selected - AppSection.COUNT else setOf(AppSection.COUNT)
                    },
                    enabled = !countDisabled,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                val linkParentsDisabled = isAddingToSession && AppSection.LINK_PARENTS in currentActiveFunctions
                HomeFunctionCard(
                    title = "Link Parents",
                    icon = Icons.Default.People, 
                    selected = AppSection.LINK_PARENTS in selected,
                    onToggle = {
                        if (!linkParentsDisabled) selected = if (AppSection.LINK_PARENTS in selected)
                            selected - AppSection.LINK_PARENTS else (selected - AppSection.COUNT) + AppSection.LINK_PARENTS
                    },
                    enabled = !linkParentsDisabled,
                    modifier = Modifier.weight(1f)
                )
                HomePlaceholderCard(modifier = Modifier.weight(1f))
            }
        } // This brace was missing!

        // ── Data ────────────────────────────────────────────────────────────────
        if (!isAddingToSession) {
            Spacer(modifier = Modifier.height(24.dp))
            Text(
                "Data",
                color = ScanTextDark,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 3.dp)
            )
            HorizontalDivider(color = ScanBorder, thickness = 1.dp)

            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Card(
                        onClick = onOpenMyScans,
                        modifier = Modifier.weight(1f).height(140.dp),
                        colors = CardDefaults.cardColors(containerColor = ScanCardBg),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, ScanPrimary.copy(alpha = 0.3f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .background(ScanBgLight, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.List,
                                    contentDescription = null,
                                    tint = ScanPrimary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Text(
                                "My Scans",
                                color = ScanTextDark,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                    Card(
                        onClick = onOpenMyPersons,
                        modifier = Modifier.weight(1f).height(140.dp),
                        colors = CardDefaults.cardColors(containerColor = ScanCardBg),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.5.dp, ScanPrimary.copy(alpha = 0.3f)),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(58.dp)
                                    .background(ScanBgLight, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Pets,
                                    contentDescription = null,
                                    tint = ScanPrimary,
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                            Text(
                                "My Animals",
                                color = ScanTextDark,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = ScanTextMuted,
            fontSize = 11.sp,
            modifier = Modifier.align(Alignment.CenterHorizontally)
        )
      }

      if (isAddingToSession) {
          if (selected.isNotEmpty()) {
              Button(
                  onClick = { onAddToExistingSession(selected) },
                  modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 16.dp, vertical = 12.dp)
                      .height(52.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = ScanPrimary),
                  shape = RoundedCornerShape(10.dp)
              ) {
                  Text(
                      "Add to Session (${selected.size})",
                      color = ScanTextLight,
                      fontWeight = FontWeight.Bold,
                      fontSize = 15.sp
                  )
              }
          }
      } else if (selected.isNotEmpty()) {
              Button(
                  onClick = { onStart(selected) },
                  modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 16.dp, vertical = 12.dp)
                      .height(52.dp),
                  colors = ButtonDefaults.buttonColors(containerColor = ScanPrimary),
                  shape = RoundedCornerShape(10.dp)
              ) {
                  Text(
                      "Start Session",
                      color = ScanTextLight,
                  fontWeight = FontWeight.Bold,
                  fontSize = 15.sp
              )
          }
      }
    }
}

@Composable
internal fun TopBarStatusPill(label: String, isActive: Boolean) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .background(
                    color = if (isActive) Color(0xFF2E7D32) else Color(0xFFC62828),
                    shape = CircleShape
                )
        )
        Text(
            text = label,
            color = ScanTextMuted,
            fontSize = 9.sp,
            lineHeight = 10.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun HomeFunctionCard(
    title: String,
    icon: ImageVector,
    onToggle: () -> Unit,
    selected: Boolean = false,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Card(
        onClick = onToggle,
        modifier = modifier.height(140.dp).alpha(if (enabled) 1f else 0.38f),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) ScanPrimary else ScanCardBg
        ),
        shape = RoundedCornerShape(12.dp),
        border = if (selected) null else BorderStroke(1.dp, ScanBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = if (selected) 6.dp else 2.dp)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 10.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .background(
                            if (selected) ScanPrimary.copy(alpha = 0.20f) else ScanBgLight,
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) ScanTextLight else ScanPrimary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = title,
                    color = if (selected) ScanTextLight else ScanTextDark,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(22.dp)
                        .background(ScanPrimary.copy(alpha = 0.30f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = ScanTextLight,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
internal fun HomePlaceholderCard(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(140.dp)
            .background(Color(0xFFF8F8F8), RoundedCornerShape(12.dp))
            .border(width = 1.dp, color = Color(0xFFD8D8D8), shape = RoundedCornerShape(12.dp))
    )
}

@Composable
internal fun StatusBar(hasGps: Boolean, hasSignal: Boolean, scanCount: Int) {
    val activeGreen = Color(0xFF2E7D32)
    val activeGreenBg = ScanSecondary.copy(alpha = 0.1f)
    val countBlue = ScanPrimary
    val countBlueBg = ScanPrimary.copy(alpha = 0.1f)
    val labelGray = ScanTextMuted
    Surface(
        color = ScanCardBg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusItem(
                    icon = Icons.Default.LocationOn,
                    iconTint = if (hasGps) activeGreen else labelGray,
                    iconBg = if (hasGps) activeGreenBg else ScanBgLight,
                    label = "GPS",
                    value = if (hasGps) "ACTIVE" else "ACQUIRING",
                    valueColor = if (hasGps) activeGreen else labelGray
                )
                Spacer(modifier = Modifier.width(20.dp))
                StatusItem(
                    icon = Icons.Default.Wifi,
                    iconTint = if (hasSignal) activeGreen else labelGray,
                    iconBg = if (hasSignal) activeGreenBg else ScanBgLight,
                    label = "SIGNAL",
                    value = if (hasSignal) "ONLINE" else "OFFLINE",
                    valueColor = if (hasSignal) activeGreen else labelGray
                )
                Spacer(modifier = Modifier.width(20.dp))
                StatusItem(
                    iconContent = { Text("#", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = countBlue) },
                    iconBg = countBlueBg,
                    label = "COUNT",
                    value = scanCount.toString(),
                    valueColor = ScanTextDark
                )
            }
            HorizontalDivider(color = ScanDivider, thickness = 1.dp)
        }
    }
}

@Composable
private fun StatusItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    iconContent: @Composable (() -> Unit)? = null,
    iconTint: Color = Color.Unspecified,
    iconBg: Color,
    label: String,
    value: String,
    valueColor: Color
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .background(iconBg, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (iconContent != null) {
                iconContent()
            } else if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = iconTint
                )
            }
        }
        Column {
            Text(
                text = label,
                fontSize = 8.sp,
                color = Color(0xFF9E9E9E),
                fontWeight = FontWeight.Medium
            )
            Text(
                text = value,
                fontSize = 11.sp,
                color = valueColor,
                fontWeight = FontWeight.Bold
            )
        }
    }
}