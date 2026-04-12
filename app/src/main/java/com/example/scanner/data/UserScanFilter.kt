package vet.buffalo.scanner.data

import android.content.Context
import vet.buffalo.scanner.auth.SessionManager

/**
 * Centralises user-scoping logic for local scan data.
 *
 * Every query that surfaces scan data to the UI should go through these
 * helpers so that User A never sees User B's scanned tags.  The data is
 * NOT deleted on logout — it simply becomes invisible until the original
 * user logs back in.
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
        db: ScanDatabaseHelper,
        email: String
    ): List<ScanSession> = db.getAllSessionsNewestFirst(email)

    fun filterScansForUser(
        db: ScanDatabaseHelper,
        email: String
    ): List<ScanTableRow> = db.getAllScansFlat(email)

    fun filterAnimalsForUser(
        db: ScanDatabaseHelper,
        email: String
    ): List<AnimalRecord> = db.getAllAnimals()
}
