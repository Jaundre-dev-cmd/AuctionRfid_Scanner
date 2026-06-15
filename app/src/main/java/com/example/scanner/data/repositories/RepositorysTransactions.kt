package vet.buffalo.scanner.data.repositories

import android.database.sqlite.SQLiteDatabase

internal inline fun <T> SQLiteDatabase.inTransaction(block: (SQLiteDatabase) -> T): T {
    beginTransaction()
    try {
        val result = block(this)
        setTransactionSuccessful()
        return result
    } finally {
        endTransaction()
    }
}
        