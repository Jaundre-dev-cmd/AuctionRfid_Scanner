package vet.buffalo.scanner.screens

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Pets
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import vet.buffalo.scanner.animalInfo.AddTagDialog
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.models.LinkingParentsViewModel
import vet.buffalo.scanner.ui.theme.Primary
import java.util.UUID

@Composable
fun LinkingParentsScreen(
    viewModel: LinkingParentsViewModel,
    linkableAnimals: List<AnimalRecord>,
    onBack: () -> Unit
) {
    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFF5F5F5))
                .padding(16.dp)
        ) {
            // Header with Back Button
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = Primary)
                }
                Column {
                    Text("Link Mother & Calf", fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Primary)
                    Text(viewModel.selectedFarm?.farmName ?: "No Farm Selected", fontSize = 12.sp, color = Color.Gray)
                }
            }
            
            Spacer(modifier = Modifier.height(20.dp))

            // 1. Mother Box (Slot)
            AnimalLinkBox(
                title = "MOTHER",
                animal = viewModel.mother,
                isActive = viewModel.activeSlot == "mother",
                onClick = { viewModel.activeSlot = "mother" }
            )

            Spacer(modifier = Modifier.height(16.dp))

            // 2. Calf Box (Slot)
            AnimalLinkBox(
                title = "CALF",
                animal = viewModel.calf,
                isActive = viewModel.activeSlot == "calf",
                onClick = { viewModel.activeSlot = "calf" }
            )

            Spacer(modifier = Modifier.weight(1f))

            // 3. Final Link Button
            Button(
                onClick = { viewModel.performLink() },
                enabled = viewModel.mother != null && viewModel.calf != null,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Primary),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Link, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Link Mother & Calf", fontWeight = FontWeight.Bold)
            }
        }

        // 4. The "AnimalInfo" Dialog (Reused for both scans)
        viewModel.showDialogFor?.let { type ->
            val currentAnimal = if (type == "mother") viewModel.mother else viewModel.calf
            AddTagDialog(
                scannedRfidTag = viewModel.pendingTag ?: "",
                linkedAnimal = currentAnimal,
                linkableAnimals = linkableAnimals,
                onSave = { visual, weight, sex, dob, pregnant, notes, uuid ->
                    // Create or update the record
                    val updated = (currentAnimal ?: AnimalRecord(
                        id = uuid ?: UUID.randomUUID().toString(),
                        animalId = null,
                        rfidTag = viewModel.pendingTag,
                        visualTag = visual,
                        name = null,
                        species = "Cattle",
                        breed = null,
                        sex = sex,
                        dateOfBirth = dob,
                        farmId = viewModel.selectedFarm?.bunrId?.toString(),
                        status = "active",
                        lastUpdated = System.currentTimeMillis()
                    )).copy(visualTag = visual, sex = sex, dateOfBirth = dob)
                    
                    viewModel.saveAnimal(updated)
                },
                onDismiss = { viewModel.showDialogFor = null }
            )
        }
    }
}

@Composable
fun AnimalLinkBox(title: String, animal: AnimalRecord?, isActive: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .border(
                width = if (isActive) 2.dp else 0.dp, 
                color = if (isActive) Primary else Color.Transparent, 
                shape = RoundedCornerShape(12.dp)
            ),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title, 
                fontSize = 11.sp, 
                fontWeight = FontWeight.Bold, 
                color = if (isActive) Primary else Color.Gray
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (animal != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Pets, null, tint = Primary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(animal.visualTag ?: "No Visual Tag", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                        Text("RFID: ${animal.rfidTag}", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            } else {
                Text(
                    text = if (isActive) "Scan tag now..." else "Tap to activate", 
                    color = if (isActive) Primary else Color.LightGray,
                    fontSize = 14.sp
                )
            }
        }
    }
}