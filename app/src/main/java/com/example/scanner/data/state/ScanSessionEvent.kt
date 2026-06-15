package vet.buffalo.scanner.data.state

import vet.buffalo.scanner.screens.PersonItem
import vet.buffalo.scanner.screens.FarmItem

sealed class ScanSessionEvent {
    data class OnPersonSelected(val person: PersonItem) : ScanSessionEvent()
    data class OnFarmSelected(val farm: FarmItem) : ScanSessionEvent()
    data class OnStartSession(val sessionName: String, val vaccineName: String?) : ScanSessionEvent()
    data class OnTagScanned(val tagId: String) : ScanSessionEvent()
    object OnStopScanning : ScanSessionEvent()
    object OnReset : ScanSessionEvent()
}
