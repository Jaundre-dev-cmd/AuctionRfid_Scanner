package vet.buffalo.scanner.data.state

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import vet.buffalo.scanner.data.repositories.ScanRepository
import vet.buffalo.scanner.screens.PersonItem
import vet.buffalo.scanner.screens.FarmItem

class ScanSessionStateMachine(
    private val scanRepository: ScanRepository
) {
    // The current state of the scanner
    private val _state = MutableStateFlow<ScanSessionState>(ScanSessionState.Idle)
    val state: StateFlow<ScanSessionState> = _state.asStateFlow()

    fun onEvent(event: ScanSessionEvent) {
        val currentState = _state.value
        
        _state.value = when (event) {
            is ScanSessionEvent.OnPersonSelected -> {
                // Transition from Idle to PersonSelected
                if (currentState is ScanSessionState.Idle || currentState is ScanSessionState.PersonSelected) {
                    ScanSessionState.PersonSelected(event.person)
                } else currentState
            }
            
            is ScanSessionEvent.OnFarmSelected -> {
                // Transition from PersonSelected to FarmSelected
                if (currentState is ScanSessionState.PersonSelected) {
                    ScanSessionState.FarmSelected(currentState.person, event.farm)
                } else currentState
            }
            
            is ScanSessionEvent.OnStartSession -> {
                if (currentState is ScanSessionState.FarmSelected) {
                    try {
                        // Create the session in the DB using the Repository
                        val sessionId = scanRepository.createSession(
                            name = event.sessionName,
                            vaccineName = event.vaccineName,
                            personName = currentState.person.name,
                            farmName = currentState.farm.name
                        )
                        ScanSessionState.SessionReady(
                            person = currentState.person,
                            farm = currentState.farm,
                            sessionId = sessionId,
                            sessionName = event.sessionName,
                            vaccineName = event.vaccineName
                        )
                    } catch (e: Exception) {
                        ScanSessionState.Error("Failed to create session: ${e.message}")
                    }
                } else currentState
            }
            
            is ScanSessionEvent.OnTagScanned -> {
                when (currentState) {
                    is ScanSessionState.SessionReady -> {
                        // First tag scanned: Move to active Scanning state
                        ScanSessionState.Scanning(
                            person = currentState.person,
                            farm = currentState.farm,
                            sessionId = currentState.sessionId,
                            lastTagScanned = event.tagId,
                            scanCount = 1
                        )
                    }
                    is ScanSessionState.Scanning -> {
                        // Already scanning: Update the count and last tag using copy()
                        // (Smart-casting ensures copy() is available here)
                        currentState.copy(
                            lastTagScanned = event.tagId,
                            scanCount = currentState.scanCount + 1
                        )
                    }
                    else -> currentState // Ignore tags if not in a ready state
                }
            }
            
            is ScanSessionEvent.OnStopScanning -> {
                ScanSessionState.Idle
            }
            
            is ScanSessionEvent.OnReset -> {
                ScanSessionState.Idle
            }
        }
    }
}
