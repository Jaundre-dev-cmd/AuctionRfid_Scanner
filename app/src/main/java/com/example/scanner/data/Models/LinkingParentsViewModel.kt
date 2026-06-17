package vet.buffalo.scanner.data.models

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import com.google.gson.Gson
import vet.buffalo.scanner.data.AnimalRecord
import vet.buffalo.scanner.data.repositories.AnimalRepository
import vet.buffalo.scanner.data.repositories.ScanRepository
import vet.buffalo.scanner.ScannedTag
import vet.buffalo.scanner.SyncStatus
import vet.buffalo.scanner.data.ParentInfo
import vet.buffalo.scanner.data.LinkingPayload
import vet.buffalo.scanner.screens.FarmSelection
import java.util.UUID

/**
 * ViewModel for the Link Parents feature.
 * Managed under the data/models package as requested.
 */
class LinkingParentsViewModel(
    private val animalRepository: AnimalRepository,
    private val scanRepository: ScanRepository
) : ViewModel() {

    // --- State ---
    var selectedFarm by mutableStateOf<FarmSelection?>(null)
    var mother by mutableStateOf<AnimalRecord?>(null)
    var calf by mutableStateOf<AnimalRecord?>(null)
    var activeSlot by mutableStateOf("mother") // "mother" or "calf"
    
    var showDialogFor by mutableStateOf<String?>(null)
    var pendingTag by mutableStateOf<String?>(null)

    private var activeSessionId: String? = null

    // --- Actions ---

    /** Sets the active session ID for linking scans */
    fun setSessionId(sessionId: String) {
        activeSessionId = sessionId
    }

    /** Called when a tag is scanned while on the Linking screen */
    fun handleTagScanned(tagId: String) {
        pendingTag = tagId
        val existing = animalRepository.findAnimalByRfidTag(tagId)
        
        if (activeSlot == "mother") mother = existing
        else calf = existing
        
        // Open the AddTagDialog (AnimalInfo experience)
        showDialogFor = activeSlot
    }

    /** Called when the user clicks 'Save' in the AddTagDialog */
    fun saveAnimal(updated: AnimalRecord) {
        if (showDialogFor == "mother") {
            mother = updated
            activeSlot = "calf" // Auto-switch focus to calf for the next scan
        } else {
            calf = updated
        }
        
        // Save the individual animal scan to the buffer immediately
        saveToBuffer(updated)
        
        showDialogFor = null
        pendingTag = null
    }

    private fun saveToBuffer(animal: AnimalRecord) {
        val sessionId = activeSessionId ?: return
        val tag = ScannedTag(
            id = UUID.randomUUID().toString(),
            tagId = animal.rfidTag ?: "",
            visualTagNumber = animal.visualTag,
            sex = animal.sex,
            dob = animal.dateOfBirth,
            timestamp = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING
        )
        scanRepository.saveScan(sessionId, tag)
    }

    /** 
     * This is called when the user clicks the final 'Link Animals' button.
     * It builds the special 'parents' JSON payload for the calf.
     */
    fun performLink() {
        val currentCalf = calf ?: return
        val currentMother = mother ?: return
        val sessionId = activeSessionId ?: return

        // 1. Build the Mother's data using the LinkingModels
        val motherData = ParentInfo(
            rfid = currentMother.rfidTag,
            sex = currentMother.sex,
            species = currentMother.species ?: "Cattle",
            dob = currentMother.dateOfBirth,
            visualTag = currentMother.visualTag
        )

        // 2. Wrap it in the LinkingPayload container
        val payload = LinkingPayload(parents = listOf(motherData))

        // 3. Convert to JSON string
        val jsonString = Gson().toJson(payload)

        // 4. Save the SPECIAL Linking scan for the Calf to the buffer
        val linkScan = ScannedTag(
            id = UUID.randomUUID().toString(),
            tagId = currentCalf.rfidTag ?: "",
            visualTagNumber = currentCalf.visualTag,
            timestamp = System.currentTimeMillis(),
            syncStatus = SyncStatus.PENDING
        )
        
        scanRepository.saveScan(
            sessionId = sessionId,
            scan = linkScan,
            cachedPayload = jsonString // This contains the "parents": [...] array
        )
        
        // 5. Reset the screen for the next pair of animals
        resetSession()
    }

    fun resetSession() {
        mother = null
        calf = null
        activeSlot = "mother"
    }
}