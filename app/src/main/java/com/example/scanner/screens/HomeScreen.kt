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
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Vaccines
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import vet.buffalo.scanner.AppSection
import vet.buffalo.scanner.BuildConfig
import vet.buffalo.scanner.ui.theme.Primary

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
            .background(Color(0xFFE9E9E9))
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
                color = Color(0xFF424242),
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
        }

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
                        selected - AppSection.VACCINATION else selected + AppSection.VACCINATION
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
                        selected - AppSection.WEIGHT_IN else selected + AppSection.WEIGHT_IN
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
                        selected - AppSection.ADD_TAG else selected + AppSection.ADD_TAG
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
                        selected - AppSection.DOB else selected + AppSection.DOB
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
                        selected - AppSection.GROUPS else selected + AppSection.GROUPS
                },
                enabled = !groupsDisabled,
                modifier = Modifier.weight(1f)
            )
            if (!isAddingToSession) {
                Card(
                    onClick = onOpenMyScans,
                    modifier = Modifier.weight(1f).height(140.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, Primary.copy(alpha = 0.3f)),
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
                                .background(Color(0xFFF3F3F3), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.List,
                                contentDescription = null,
                                tint = Primary,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                        Text(
                            "My Scans",
                            color = Color.Black,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        if (!isAddingToSession) Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                onClick = onOpenMyPersons,
                modifier = Modifier.weight(1f).height(140.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.5.dp, Primary.copy(alpha = 0.3f)),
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
                            .background(Color(0xFFF3F3F3), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Person,
                            contentDescription = null,
                            tint = Primary,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Text(
                        "My Persons",
                        color = Color.Black,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
        }

        Text(
            text = "v${BuildConfig.VERSION_NAME}",
            color = Color(0xFF9E9E9E),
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
                  colors = ButtonDefaults.buttonColors(containerColor = Primary),
                  shape = RoundedCornerShape(10.dp)
              ) {
                  Text(
                      "Add to Session (${selected.size})",
                      color = Color.White,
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
              colors = ButtonDefaults.buttonColors(containerColor = Primary),
              shape = RoundedCornerShape(10.dp)
          ) {
              Text(
                  "Start Session",
                  color = Color.White,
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
            color = Color(0xFF616161),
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
            containerColor = if (selected) Primary else Color.White
        ),
        shape = RoundedCornerShape(12.dp),
        border = if (selected) null else BorderStroke(1.dp, Color(0xFFEEEEEE)),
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
                            if (selected) Color.White.copy(alpha = 0.20f) else Color(0xFFF3F3F3),
                            CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) Color.White else Primary,
                        modifier = Modifier.size(32.dp)
                    )
                }
                Text(
                    text = title,
                    color = if (selected) Color.White else Color.Black,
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
                        .background(Color.White.copy(alpha = 0.30f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = Color.White,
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
    val activeGreenBg = Color(0xFFE8F5E9)
    val countBlue = Primary
    val countBlueBg = Color(0xFFE3F2FD)
    val labelGray = Color(0xFF9E9E9E)
    Surface(
        color = Color.White,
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
                    iconBg = if (hasGps) activeGreenBg else Color(0xFFF5F5F5),
                    label = "GPS",
                    value = if (hasGps) "ACTIVE" else "ACQUIRING",
                    valueColor = if (hasGps) activeGreen else labelGray
                )
                Spacer(modifier = Modifier.width(20.dp))
                StatusItem(
                    icon = Icons.Default.Wifi,
                    iconTint = if (hasSignal) activeGreen else labelGray,
                    iconBg = if (hasSignal) activeGreenBg else Color(0xFFF5F5F5),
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
                    valueColor = Color(0xFF212121)
                )
            }
            HorizontalDivider(color = Color(0xFFE0E0E0), thickness = 1.dp)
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
