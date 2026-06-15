package vet.buffalo.scanner.data.state

import vet.buffalo.scanner.screens.PersonItem
import vet.buffalo.scanner.screens.FarmItem

sealed class ScanSessionState {
    object Idle : ScanSessionState()
    
    data class PersonSelected(
        val person: PersonItem
    ) : ScanSessionState()
    
    data class FarmSelected(
        val person: PersonItem,
        val farm: FarmItem
    ) : ScanSessionState()
    
    data class SessionReady(
        val person: PersonItem,
        val farm: FarmItem,
        val sessionId: String,
        val sessionName: String,
        val vaccineName: String?
    ) : ScanSessionState()
    
    data class Scanning(
        val person: PersonItem,
        val farm: FarmItem,
        val sessionId: String,
        val lastTagScanned: String,
        val scanCount: Int
    ) : ScanSessionState()
    
    data class Error(
        val message: String
    ) : ScanSessionState()
}
