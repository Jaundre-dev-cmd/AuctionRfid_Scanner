package vet.buffalo.scanner.data

import android.content.Context
import vet.buffalo.scanner.auth.SessionManager
import vet.buffalo.scanner.data.repositories.AnimalRepository
import vet.buffalo.scanner.data.repositories.ScanRepository

/**
 * Centralises user-scoping logic for local scan data.
 */
object UserScanFilter {

    private const val FALLBACK_EMAIL = "unknown"

    /** Returns the email of the currently logged-in user, or a safe fallback. */
    fun currentUserEmail(context: Context): String {
        return SessionManager(context).getEmail()?.trim()?.lowercase()
            ?.takeIf { it.isNotBlank() }
            ?: FALLBACK_EMAIL
    }

    fun filterSessionsForUser(
        scanRepository: ScanRepository,
        email: String
    ): List<ScanSession> = scanRepository.getAllSessionsNewestFirst(email)

    fun filterScansForUser(
        scanRepository: ScanRepository,
        email: String
    ): List<ScanTableRow> = scanRepository.getAllScansFlat(email)

    fun filterAnimalsForUser(
        animalRepository: AnimalRepository,
        email: String
    ): List<AnimalRecord> = animalRepository.getAllAnimals()
}
